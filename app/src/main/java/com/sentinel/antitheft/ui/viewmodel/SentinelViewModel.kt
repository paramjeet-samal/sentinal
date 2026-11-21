package com.sentinel.antitheft.ui.viewmodel

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Patterns
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.sentinel.antitheft.auth.OAuthResult
import com.sentinel.antitheft.data.EventSeverity
import com.sentinel.antitheft.data.FindMyDeviceHelper
import com.sentinel.antitheft.data.FindMyDeviceReadiness
import com.sentinel.antitheft.data.IncidentLocationResult
import com.sentinel.antitheft.data.SecurityEventEntity
import com.sentinel.antitheft.data.SecurityEventType
import com.sentinel.antitheft.data.SecurityRepository
import com.sentinel.antitheft.data.SystemPermissionsStatus
import com.sentinel.antitheft.security.AlarmSoundPreset
import com.sentinel.antitheft.security.CaptureOutcome
import com.sentinel.antitheft.security.SentinelSettings
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class EventFilter(val label: String) {
    ALL("All"),
    ALERTS("Alerts"),
    PHOTOS("Photos"),
    EMAIL("Email"),
    SYSTEM("System")
}

data class SentinelUiState(
    val settings: SentinelSettings = SentinelSettings(),
    val systemStatus: SystemPermissionsStatus = SystemPermissionsStatus(
        isDeviceAdminActive = false,
        isWatchLoginPolicyGranted = false,
        isCameraGranted = false,
        isLocationGranted = false,
        isNotificationsGranted = false,
        isFullScreenIntentAllowed = false,
        isBatteryOptimizationIgnored = false,
        findMyDeviceReadiness = FindMyDeviceReadiness(
            isOfficialAppInstalled = false,
            isDeviceLocationEnabled = false
        )
    ),
    val isOAuthClientIdConfigured: Boolean = false,
    val isOAuthInProgress: Boolean = false,
    val isDiagnosticRunning: Boolean = false,
    val isLocationDiagnosticRunning: Boolean = false,
    val lastDiagnosticLocationText: String? = null,
    val pendingEmailCount: Int = 0,
    val isProtectionServiceRunning: Boolean = false,
    val selectedFilter: EventFilter = EventFilter.ALL,
    val readinessScore: Int = 0
)

class SentinelViewModel(
    private val repository: SecurityRepository
) : ViewModel() {

    private val _systemStatus = MutableStateFlow(repository.inspectSystemStatus())
    private val _isOAuthInProgress = MutableStateFlow(false)
    private val _isDiagnosticRunning = MutableStateFlow(false)
    private val _isLocationDiagnosticRunning = MutableStateFlow(false)
    private val _lastDiagnosticLocationText = MutableStateFlow<String?>(null)
    private val _selectedFilter = MutableStateFlow(EventFilter.ALL)

    private val _snackbarMessages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarMessages: SharedFlow<String> = _snackbarMessages.asSharedFlow()

    val uiState: StateFlow<SentinelUiState> = combine(
        repository.settingsFlow,
        _systemStatus,
        _isOAuthInProgress,
        _isDiagnosticRunning,
        _isLocationDiagnosticRunning,
        _lastDiagnosticLocationText,
        repository.pendingEmailCountFlow,
        repository.isProtectionServiceRunningFlow,
        _selectedFilter
    ) { values ->
        val settings = values[0] as SentinelSettings
        val status = values[1] as SystemPermissionsStatus
        val oauthBusy = values[2] as Boolean
        val diagBusy = values[3] as Boolean
        val locDiagBusy = values[4] as Boolean
        val lastDiagLoc = values[5] as String?
        val pendingCount = values[6] as Int
        val protectionRunning = values[7] as Boolean
        val filter = values[8] as EventFilter

        val score = computeReadinessScore(settings, status)
        SentinelUiState(
            settings = settings,
            systemStatus = status,
            isOAuthClientIdConfigured = repository.oauthManager.isClientIdConfigured(),
            isOAuthInProgress = oauthBusy,
            isDiagnosticRunning = diagBusy,
            isLocationDiagnosticRunning = locDiagBusy,
            lastDiagnosticLocationText = lastDiagLoc,
            pendingEmailCount = pendingCount,
            isProtectionServiceRunning = protectionRunning,
            selectedFilter = filter,
            readinessScore = score
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = SentinelUiState(
            systemStatus = _systemStatus.value,
            isOAuthClientIdConfigured = repository.oauthManager.isClientIdConfigured(),
            isProtectionServiceRunning = repository.isProtectionServiceRunningFlow.value
        )
    )

    val allEvents: StateFlow<List<SecurityEventEntity>> = repository.allEventsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val recentEvents: StateFlow<List<SecurityEventEntity>> = repository.recentEventsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    init {
        viewModelScope.launch {
            val settings = repository.settingsStore.getSnapshot()
            repository.pruneExpiredPhotos(settings.autoDeletePhotosDays)
            repository.syncBackgroundProtectionService()
        }
    }

    fun refreshSystemStatus() {
        _systemStatus.value = repository.inspectSystemStatus()
        viewModelScope.launch {
            repository.syncBackgroundProtectionService()
        }
    }

    fun syncBackgroundProtectionService() {
        viewModelScope.launch {
            repository.syncBackgroundProtectionService()
            _systemStatus.value = repository.inspectSystemStatus()
        }
    }

    fun toggleBackgroundProtection(enabled: Boolean) {
        viewModelScope.launch {
            val status = repository.inspectSystemStatus()
            if (enabled && !status.isNotificationsGranted) {
                _snackbarMessages.emit("Enable Notification permission in Setup to run the Background Protection Service.")
                return@launch
            }
            repository.settingsStore.setBackgroundProtectionEnabled(enabled)
            val started = repository.syncBackgroundProtectionService()
            _snackbarMessages.emit(
                if (enabled) {
                    if (started) "Background Protection Service active (survives Recent Apps removal)."
                    else "Background Protection enabled; grant Notifications permission to start."
                } else {
                    "Background Protection Service stopped."
                }
            )
        }
    }

    fun retryPendingEmails() {
        viewModelScope.launch {
            val count = repository.retryPendingEmailsNow()
            if (count > 0) {
                _snackbarMessages.emit("Re-queued $count pending security email(s) via WorkManager.")
            } else {
                _snackbarMessages.emit("No deliverable pending emails (check Gmail OAuth & consent).")
            }
        }
    }

    fun buildDeviceAdminIntent(): Intent = repository.buildDeviceAdminActivationIntent()

    fun setEventFilter(filter: EventFilter) {
        _selectedFilter.value = filter
    }

    fun toggleIntruderCapture(enabled: Boolean) {
        viewModelScope.launch {
            val snapshot = repository.settingsStore.getSnapshot()
            val status = repository.inspectSystemStatus()
            if (enabled && !snapshot.consentCameraCapture) {
                _snackbarMessages.emit("Enable explicit Camera Capture consent in Setup first.")
                return@launch
            }
            if (enabled && !status.isCameraGranted) {
                _snackbarMessages.emit("Grant Camera permission in Setup before enabling Intruder Capture.")
                return@launch
            }
            repository.settingsStore.setIntruderCaptureEnabled(enabled)
        }
    }

    fun toggleAlarmEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val snapshot = repository.settingsStore.getSnapshot()
            if (enabled && !snapshot.isPinConfigured) {
                _snackbarMessages.emit("Set an App Security PIN in Security Settings before arming the alarm.")
                return@launch
            }
            repository.settingsStore.setAlarmEnabled(enabled)
        }
    }

    fun setCameraConsent(granted: Boolean) {
        viewModelScope.launch {
            repository.settingsStore.setCameraConsent(granted)
        }
    }

    fun setEmailConsent(granted: Boolean) {
        viewModelScope.launch {
            repository.settingsStore.setEmailConsent(granted)
        }
    }

    fun setLocationConsent(granted: Boolean) {
        viewModelScope.launch {
            repository.settingsStore.setLocationConsent(granted)
            if (granted && !repository.inspectSystemStatus().isLocationGranted) {
                _snackbarMessages.emit("Consent saved. Grant Location permission above to enable GPS reporting.")
            }
        }
    }

    fun updateRecipientEmail(email: String) {
        viewModelScope.launch {
            val trimmed = email.trim()
            if (trimmed.isNotEmpty() && !Patterns.EMAIL_ADDRESS.matcher(trimmed).matches()) {
                _snackbarMessages.emit("Enter a valid recipient email address (e.g. owner@gmail.com).")
                return@launch
            }
            repository.settingsStore.setRecipientEmail(trimmed)
            _snackbarMessages.emit(
                if (trimmed.isEmpty()) "Recipient reset to connected Gmail account."
                else "Alert recipient email saved securely."
            )
        }
    }

    fun updateSecurityPin(newPin: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.updateSecurityPin(newPin)
            _snackbarMessages.emit("App Security PIN updated in Android Keystore.")
            onDone()
        }
    }

    suspend fun verifyPinWithLockout(pin: String): Pair<Boolean, Long> {
        return repository.verifySecurityPinWithLockout(pin)
    }

    suspend fun verifyAndDisarmAlarmWithLockout(pin: String): Pair<Boolean, Long> {
        val result = repository.verifyPinAndDisarmAlarmWithLockout(pin)
        if (result.first) {
            _snackbarMessages.emit("Alarm disarmed and silenced.")
        }
        return result
    }

    fun setFailedAttemptThreshold(threshold: Int) {
        viewModelScope.launch {
            repository.settingsStore.setFailedAttemptThreshold(threshold)
        }
    }

    fun updateAlarmConfig(
        preset: AlarmSoundPreset,
        volumeFraction: Float,
        vibrate: Boolean,
        strobe: Boolean
    ) {
        viewModelScope.launch {
            repository.settingsStore.updateAlarmConfig(preset, volumeFraction, vibrate, strobe)
        }
    }

    fun previewAlarmTone(preset: AlarmSoundPreset, volumeFraction: Float) {
        repository.previewAlarmTone(preset, volumeFraction)
    }

    fun stopAlarmTonePreview() {
        repository.stopAlarmTonePreview()
    }

    fun setAutoDeleteDays(days: Int) {
        viewModelScope.launch {
            repository.settingsStore.setAutoDeletePhotosDays(days)
            repository.pruneExpiredPhotos(days)
        }
    }

    fun startGmailOAuthFlow(context: Context) {
        viewModelScope.launch {
            _isOAuthInProgress.value = true
            val intent = repository.oauthManager.createAuthorizationIntent()
            if (intent == null) {
                _isOAuthInProgress.value = false
                _snackbarMessages.emit(
                    "GMAIL_OAUTH_CLIENT_ID is not configured. Add it in the AI Studio Secrets panel."
                )
                return@launch
            }
            runCatching {
                context.startActivity(intent)
            }.onFailure {
                _isOAuthInProgress.value = false
                _snackbarMessages.emit("No browser found to handle OAuth sign-in.")
            }
        }
    }

    fun handleOAuthRedirect(uri: Uri) {
        viewModelScope.launch {
            _isOAuthInProgress.value = true
            when (val result = repository.oauthManager.handleRedirectUri(uri)) {
                is OAuthResult.Success -> {
                    repository.logEvent(
                        type = SecurityEventType.GMAIL_CONNECTED,
                        severity = EventSeverity.VERIFIED,
                        title = "Gmail OAuth 2.0 Connected",
                        description = "Authorized Gmail API send access for ${result.emailAddress}.",
                        emailRecipient = result.emailAddress
                    )
                    _snackbarMessages.emit("Connected Gmail: ${result.emailAddress}")
                }
                is OAuthResult.Failure -> {
                    _snackbarMessages.emit(result.reason)
                }
            }
            _isOAuthInProgress.value = false
        }
    }

    fun disconnectGmailOAuth() {
        viewModelScope.launch {
            repository.oauthManager.disconnectAndRevoke()
            repository.logEvent(
                type = SecurityEventType.GMAIL_DISCONNECTED,
                severity = EventSeverity.INFO,
                title = "Gmail OAuth Disconnected",
                description = "Revoked OAuth token and wiped encrypted Gmail session."
            )
            _snackbarMessages.emit("Gmail OAuth disconnected and tokens wiped.")
        }
    }

    fun sendTestSecurityEmail() {
        viewModelScope.launch {
            val result = repository.sendTestSecurityEmail()
            result.onSuccess {
                _snackbarMessages.emit("Test security email queued via WorkManager.")
            }.onFailure { err ->
                _snackbarMessages.emit(err.message ?: "Unable to queue test email.")
            }
        }
    }

    fun runDiagnosticCameraTest(lifecycleOwner: LifecycleOwner) {
        viewModelScope.launch {
            if (_isDiagnosticRunning.value) return@launch
            val settings = repository.settingsStore.getSnapshot()
            if (!settings.consentCameraCapture) {
                _snackbarMessages.emit("Enable Camera Capture consent in Setup before testing.")
                return@launch
            }
            _isDiagnosticRunning.value = true
            val outcome = repository.cameraManager.captureFrontPhoto(lifecycleOwner)
            repository.handleCaptureOutcome(
                outcome = outcome,
                failedAttempts = 0,
                dispatchEmailIfConsented = false,
                isDiagnosticTest = true
            )
            _isDiagnosticRunning.value = false
            _snackbarMessages.emit(
                when (outcome) {
                    is CaptureOutcome.Captured ->
                        "Front camera capture verified & logged."
                    is CaptureOutcome.BlockedOrFailed ->
                        outcome.reason
                }
            )
        }
    }

    fun runLocationDiagnosticTest() {
        viewModelScope.launch {
            if (_isLocationDiagnosticRunning.value) return@launch
            val settings = repository.settingsStore.getSnapshot()
            if (!settings.consentLocationReporting) {
                _snackbarMessages.emit("Enable Location Reporting consent in Setup before testing GPS.")
                return@launch
            }
            _isLocationDiagnosticRunning.value = true
            val result = repository.fetchCurrentLocationIfConsented(isAppInForeground = true)
            _isLocationDiagnosticRunning.value = false
            when (result) {
                is IncidentLocationResult.Available -> {
                    val summary = result.toReadableSummary()
                    _lastDiagnosticLocationText.value = summary
                    repository.logEvent(
                        type = SecurityEventType.DIAGNOSTIC_TEST,
                        severity = EventSeverity.INFO,
                        title = "Diagnostic GPS Location Check",
                        description = "Fused Location Provider returned a valid coordinate fix.",
                        locationSummary = summary
                    )
                    _snackbarMessages.emit("Location verified: $summary")
                }
                is IncidentLocationResult.Unavailable -> {
                    _lastDiagnosticLocationText.value = "Unavailable: ${result.reason}"
                    _snackbarMessages.emit(result.reason)
                }
            }
        }
    }

    fun triggerOwnerAlarmTest() {
        viewModelScope.launch {
            val settings = repository.settingsStore.getSnapshot()
            if (!settings.isPinConfigured) {
                _snackbarMessages.emit("Set an App Security PIN in Security Settings first so you can disarm the alarm.")
                return@launch
            }
            repository.triggerDiagnosticAlarmTest()
        }
    }

    fun launchFindMyDeviceApp(context: Context) {
        if (!FindMyDeviceHelper.openOfficialFindMyDeviceApp(context)) {
            viewModelScope.launch {
                _snackbarMessages.emit("Unable to launch Find My Device or Play Store.")
            }
        }
    }

    fun launchFindMyDeviceWeb(context: Context) {
        if (!FindMyDeviceHelper.openFindMyDeviceWebPortal(context)) {
            viewModelScope.launch {
                _snackbarMessages.emit("No web browser available to open Find My Device.")
            }
        }
    }

    fun openFullScreenIntentSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            runCatching {
                val intent = Intent(
                    Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                    Uri.parse("package:${context.packageName}")
                ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                context.startActivity(intent)
            }.onFailure { openAppDetailsSettings(context) }
        }
    }

    fun openNotificationSettings(context: Context) {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}")
            ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        }
        runCatching {
            context.startActivity(intent)
        }.onFailure {
            openAppDetailsSettings(context)
        }
    }

    fun openBatteryOptimizationSettings(context: Context) {
        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            context.startActivity(intent)
        }.onFailure {
            openAppDetailsSettings(context)
        }
    }

    fun openAppDetailsSettings(context: Context) {
        runCatching {
            val intent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}")
            ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            context.startActivity(intent)
        }
    }

    fun deleteEvent(event: SecurityEventEntity) {
        viewModelScope.launch {
            repository.deleteEvent(event)
        }
    }

    fun clearAllEvents() {
        viewModelScope.launch {
            repository.clearAllEvents()
            _snackbarMessages.emit("Activity log cleared.")
        }
    }

    private fun computeReadinessScore(
        settings: SentinelSettings,
        status: SystemPermissionsStatus
    ): Int {
        var score = 0
        if (status.isDeviceAdminActive) score += 25
        if (settings.isPinConfigured) score += 20
        if (status.isCameraGranted && settings.consentCameraCapture) score += 15
        if (status.isNotificationsGranted) score += 10
        if (settings.hasOAuthToken && settings.consentEmailDispatch) score += 20
        if (status.findMyDeviceReadiness.isDeviceLocationEnabled) score += 5
        if (status.isLocationGranted && settings.consentLocationReporting) score += 5
        return score.coerceIn(0, 100)
    }

    companion object {
        fun provideFactory(repository: SecurityRepository): ViewModelProvider.Factory {
            return object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return SentinelViewModel(repository) as T
                }
            }
        }
    }
}
