package com.sentinel.antitheft.data

import android.Manifest
import android.app.NotificationManager
import android.app.admin.DeviceAdminInfo
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.work.ExistingWorkPolicy
import com.sentinel.antitheft.AlarmLockActivity
import com.sentinel.antitheft.auth.GmailOAuthManager
import com.sentinel.antitheft.auth.IntruderEmailWorker
import com.sentinel.antitheft.security.AlarmAudioEngine
import com.sentinel.antitheft.security.AlarmSoundPreset
import com.sentinel.antitheft.security.CaptureOutcome
import com.sentinel.antitheft.security.FrontCameraCaptureManager
import com.sentinel.antitheft.security.SecureSettingsStore
import com.sentinel.antitheft.security.SentinelAlarmService
import com.sentinel.antitheft.security.SentinelDeviceAdminReceiver
import com.sentinel.antitheft.security.SentinelProtectionService
import com.sentinel.antitheft.security.SentinelSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.util.UUID

data class SystemPermissionsStatus(
    val isDeviceAdminActive: Boolean,
    val isWatchLoginPolicyGranted: Boolean,
    val isCameraGranted: Boolean,
    val isLocationGranted: Boolean,
    val isNotificationsGranted: Boolean,
    val isFullScreenIntentAllowed: Boolean,
    val isBatteryOptimizationIgnored: Boolean,
    val findMyDeviceReadiness: FindMyDeviceReadiness
)

class SecurityRepository(
    private val context: Context,
    private val eventDao: SecurityEventDao,
    private val pendingIncidentDao: PendingIncidentDao,
    val settingsStore: SecureSettingsStore,
    val oauthManager: GmailOAuthManager,
    val cameraManager: FrontCameraCaptureManager,
    val alarmAudioEngine: AlarmAudioEngine,
    val locationProvider: IncidentLocationProvider
) {
    val settingsFlow: Flow<SentinelSettings> = settingsStore.settingsFlow
    val allEventsFlow: Flow<List<SecurityEventEntity>> = eventDao.observeAllEvents()
    val recentEventsFlow: Flow<List<SecurityEventEntity>> = eventDao.observeRecentEvents(5)
    val pendingEmailCountFlow: Flow<Int> = pendingIncidentDao.observePendingEmailCount()
    val isProtectionServiceRunningFlow: StateFlow<Boolean> = SentinelProtectionService.isRunningFlow

    fun inspectSystemStatus(): SystemPermissionsStatus {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
        val adminComponent = ComponentName(context, SentinelDeviceAdminReceiver::class.java)
        val isAdmin = dpm?.isAdminActive(adminComponent) == true
        val isWatchLoginGranted = isAdmin &&
            dpm?.hasGrantedPolicy(adminComponent, DeviceAdminInfo.USES_POLICY_WATCH_LOGIN) == true

        val isCamera = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

        val isLocation = locationProvider.hasForegroundLocationPermission()

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        val isNotifications = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED && nm?.areNotificationsEnabled() != false
        } else {
            nm?.areNotificationsEnabled() != false
        }

        val isFullScreen = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            nm?.canUseFullScreenIntent() == true
        } else {
            true
        }

        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val isBatteryIgnored = pm?.isIgnoringBatteryOptimizations(context.packageName) == true

        return SystemPermissionsStatus(
            isDeviceAdminActive = isAdmin,
            isWatchLoginPolicyGranted = isWatchLoginGranted,
            isCameraGranted = isCamera,
            isLocationGranted = isLocation,
            isNotificationsGranted = isNotifications,
            isFullScreenIntentAllowed = isFullScreen,
            isBatteryOptimizationIgnored = isBatteryIgnored,
            findMyDeviceReadiness = FindMyDeviceHelper.inspectReadiness(context)
        )
    }

    /**
     * Starts or stops SentinelProtectionService to match user preference and permission state.
     */
    suspend fun syncBackgroundProtectionService(): Boolean {
        val settings = settingsStore.getSnapshot()
        val status = inspectSystemStatus()
        if (!settings.isBackgroundProtectionEnabled) {
            if (SentinelProtectionService.isRunning) {
                SentinelProtectionService.stop(context)
            }
            return false
        }
        if (!status.isNotificationsGranted) {
            Log.w(TAG, "Cannot start SentinelProtectionService: notifications permission not granted.")
            return false
        }
        return if (SentinelProtectionService.isRunning) {
            true
        } else {
            SentinelProtectionService.start(context)
        }
    }

    /**
     * Re-enqueues unfinished Room-persisted security incident emails after app restart,
     * task removal, or device reboot using ExistingWorkPolicy.KEEP so running jobs are untouched.
     */
    suspend fun recoverPendingIncidentsOnStartup(): Int {
        // Prune stale completed records older than 14 days
        val pruneCutoff = System.currentTimeMillis() - 14L * 24L * 60L * 60L * 1000L
        runCatching { pendingIncidentDao.pruneCompletedBefore(pruneCutoff) }

        val unfinished = pendingIncidentDao.getUnfinishedEmailIncidents()
        if (unfinished.isEmpty()) return 0

        val settings = settingsStore.getSnapshot()
        if (!settings.consentEmailDispatch || !settings.hasOAuthToken || settings.recipientEmailAddress.isBlank()) {
            Log.i(TAG, "Skipping startup email recovery for ${unfinished.size} record(s): Gmail/consent unavailable.")
            return 0
        }

        var recovered = 0
        unfinished.forEach { incident ->
            if (incident.emailStatus == EmailDeliveryStatus.SENDING.name) {
                pendingIncidentDao.updateEmailDelivery(
                    incidentId = incident.incidentId,
                    emailStatus = EmailDeliveryStatus.QUEUED.name,
                    processingState = IncidentProcessingState.READY_FOR_EMAIL.name,
                    emailError = incident.emailError,
                    attemptCount = incident.emailAttemptCount,
                    sentAtMillis = null
                )
            }
            runCatching {
                IntruderEmailWorker.enqueueForIncident(
                    context = context,
                    incidentId = incident.incidentId,
                    initialDelaySeconds = 0L,
                    policy = ExistingWorkPolicy.KEEP
                )
                recovered++
            }.onFailure { err ->
                Log.w(TAG, "Failed to re-enqueue pending incident ${incident.incidentId}: ${err.message}")
            }
        }
        return recovered
    }

    /**
     * Owner-triggered manual retry for queued/unfinished Room-persisted email deliveries.
     */
    suspend fun retryPendingEmailsNow(): Int {
        val unfinished = pendingIncidentDao.getUnfinishedEmailIncidents()
        if (unfinished.isEmpty()) return 0
        val settings = settingsStore.getSnapshot()
        if (!settings.consentEmailDispatch || !settings.hasOAuthToken || settings.recipientEmailAddress.isBlank()) {
            return 0
        }
        var enqueued = 0
        unfinished.forEach { incident ->
            pendingIncidentDao.updateEmailDelivery(
                incidentId = incident.incidentId,
                emailStatus = EmailDeliveryStatus.QUEUED.name,
                processingState = IncidentProcessingState.READY_FOR_EMAIL.name,
                emailError = null,
                attemptCount = incident.emailAttemptCount,
                sentAtMillis = null
            )
            runCatching {
                IntruderEmailWorker.enqueueForIncident(
                    context = context,
                    incidentId = incident.incidentId,
                    initialDelaySeconds = 0L,
                    policy = ExistingWorkPolicy.REPLACE
                )
                enqueued++
            }
        }
        return enqueued
    }

    fun buildDeviceAdminActivationIntent(): Intent {
        val adminComponent = ComponentName(context, SentinelDeviceAdminReceiver::class.java)
        return Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
            putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent)
            putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                "SENTINEL uses Android's watch-login policy strictly to detect failed lock-screen password/PIN attempts."
            )
        }
    }

    suspend fun logEvent(
        type: SecurityEventType,
        severity: EventSeverity,
        title: String,
        description: String,
        photoPath: String? = null,
        emailRecipient: String? = null,
        locationSummary: String? = null
    ) {
        eventDao.insertEvent(
            SecurityEventEntity(
                eventType = type.name,
                severity = severity.name,
                title = title,
                description = description,
                photoPath = photoPath,
                emailRecipient = emailRecipient,
                locationSummary = locationSummary
            )
        )
    }

    suspend fun updateSecurityPin(pin: String) {
        settingsStore.saveSecurityPin(pin)
        logEvent(
            type = SecurityEventType.PIN_UPDATED,
            severity = EventSeverity.VERIFIED,
            title = "App Security PIN Updated",
            description = "Security PIN hashed with PBKDF2 and protected in Android Keystore."
        )
    }

    suspend fun verifySecurityPinWithLockout(pin: String): Pair<Boolean, Long> {
        return settingsStore.verifySecurityPinWithLockout(pin)
    }

    suspend fun verifyPinAndDisarmAlarmWithLockout(pin: String): Pair<Boolean, Long> {
        val (valid, cooldownSec) = settingsStore.verifySecurityPinWithLockout(pin)
        if (valid) {
            SentinelAlarmService.stopAlarm(context)
            settingsStore.setAlarmActive(false)
            settingsStore.resetFailedStreak()
            logEvent(
                type = SecurityEventType.ALARM_DISARMED,
                severity = EventSeverity.VERIFIED,
                title = "Anti-Theft Alarm Disarmed",
                description = "Owner verified App Security PIN and silenced the alarm."
            )
        }
        return valid to cooldownSec
    }

    suspend fun fetchCurrentLocationIfConsented(isAppInForeground: Boolean): IncidentLocationResult {
        val settings = settingsStore.getSnapshot()
        if (!settings.consentLocationReporting) {
            return IncidentLocationResult.Unavailable(
                "Location reporting is disabled by device owner consent."
            )
        }
        return locationProvider.fetchIncidentLocation(isAppInForeground = isAppInForeground)
    }

    suspend fun handleCaptureOutcome(
        outcome: CaptureOutcome,
        failedAttempts: Int,
        dispatchEmailIfConsented: Boolean,
        isDiagnosticTest: Boolean = false,
        incidentId: String? = null
    ) {
        val now = System.currentTimeMillis()
        val settings = settingsStore.getSnapshot()
        val locationResult = fetchCurrentLocationIfConsented(isAppInForeground = true)

        val locationSummary = when (locationResult) {
            is IncidentLocationResult.Available -> locationResult.toReadableSummary()
            is IncidentLocationResult.Unavailable -> "Location unavailable: ${locationResult.reason}"
        }
        val alarmStatusText = when {
            isDiagnosticTest -> if (settings.isAlarmActive) "Active (Diagnostic)" else "Standby (Diagnostic test)"
            settings.isAlarmActive || settings.isAlarmEnabled ->
                "Active (${settings.alarmSoundPreset.label} at ${(settings.alarmVolumeFraction * 100).toInt()}%)"
            else -> "Disabled by owner"
        }

        val capturedPhotoPath = (outcome as? CaptureOutcome.Captured)?.filePath
        val cameraStatusNote = when (outcome) {
            is CaptureOutcome.Captured -> "Front camera photo captured and attached."
            is CaptureOutcome.BlockedOrFailed -> outcome.reason
        }

        when (outcome) {
            is CaptureOutcome.Captured -> {
                logEvent(
                    type = if (isDiagnosticTest) SecurityEventType.DIAGNOSTIC_TEST else SecurityEventType.INTRUDER_PHOTO_CAPTURED,
                    severity = if (isDiagnosticTest) EventSeverity.INFO else EventSeverity.CRITICAL,
                    title = if (isDiagnosticTest) "Diagnostic Front Camera Test" else "Intruder Photo Captured",
                    description = "Front camera JPEG saved locally in app-private internal storage.",
                    photoPath = outcome.filePath,
                    locationSummary = if (settings.consentLocationReporting) locationSummary else null
                )
            }
            is CaptureOutcome.BlockedOrFailed -> {
                logEvent(
                    type = SecurityEventType.CAMERA_BLOCKED,
                    severity = EventSeverity.WARNING,
                    title = "Front Camera Capture Blocked",
                    description = outcome.reason,
                    locationSummary = if (settings.consentLocationReporting) locationSummary else null
                )
            }
        }

        val canSendEmail = dispatchEmailIfConsented &&
            settings.consentEmailDispatch &&
            settings.hasOAuthToken &&
            settings.recipientEmailAddress.isNotBlank()

        val effectiveIncidentId = incidentId ?: if (canSendEmail) {
            "inc_${now}_${UUID.randomUUID().toString().take(8)}"
        } else {
            null
        }

        if (effectiveIncidentId != null) {
            val existing = pendingIncidentDao.getById(effectiveIncidentId)
            if (existing != null) {
                // Update capture result on existing durable incident record
                pendingIncidentDao.updateCaptureResult(
                    incidentId = effectiveIncidentId,
                    photoPath = capturedPhotoPath,
                    cameraStatusNote = cameraStatusNote,
                    processingState = IncidentProcessingState.READY_FOR_EMAIL.name
                )
                // Upgrade location with live foreground fix if available, preserving cached coords if live fix failed
                if (locationResult is IncidentLocationResult.Available) {
                    pendingIncidentDao.updateLocation(
                        incidentId = effectiveIncidentId,
                        latitude = locationResult.latitude,
                        longitude = locationResult.longitude,
                        accuracyMeters = locationResult.accuracyMeters,
                        locationTimestampMillis = locationResult.locationTimestampMillis,
                        locationStatusText = if (locationResult.isLastKnownFallback) {
                            "Last known cached location"
                        } else {
                            "Live Fused Location fix"
                        }
                    )
                } else if (existing.latitude == null && existing.longitude == null && locationResult is IncidentLocationResult.Unavailable) {
                    pendingIncidentDao.updateLocation(
                        incidentId = effectiveIncidentId,
                        latitude = null,
                        longitude = null,
                        accuracyMeters = null,
                        locationTimestampMillis = null,
                        locationStatusText = locationResult.reason
                    )
                }
            } else {
                val locAvail = locationResult as? IncidentLocationResult.Available
                val locStatus = when (locationResult) {
                    is IncidentLocationResult.Available ->
                        if (locationResult.isLastKnownFallback) "Last known cached location" else "Live Fused Location fix"
                    is IncidentLocationResult.Unavailable -> locationResult.reason
                }
                pendingIncidentDao.upsert(
                    PendingIncidentEntity(
                        incidentId = effectiveIncidentId,
                        createdAtMillis = now,
                        failedAttempts = failedAttempts,
                        deviceManufacturer = Build.MANUFACTURER.orEmpty(),
                        deviceModel = Build.MODEL.orEmpty(),
                        latitude = locAvail?.latitude,
                        longitude = locAvail?.longitude,
                        accuracyMeters = locAvail?.accuracyMeters,
                        locationTimestampMillis = locAvail?.locationTimestampMillis,
                        locationStatusText = locStatus,
                        photoPath = capturedPhotoPath,
                        cameraStatusNote = cameraStatusNote,
                        alarmStatusText = alarmStatusText,
                        processingState = IncidentProcessingState.READY_FOR_EMAIL.name,
                        emailStatus = if (canSendEmail) EmailDeliveryStatus.QUEUED.name else EmailDeliveryStatus.SKIPPED.name,
                        isTest = isDiagnosticTest,
                        updatedAtMillis = now
                    )
                )
            }

            if (canSendEmail) {
                val latest = pendingIncidentDao.getById(effectiveIncidentId)
                if (latest?.emailStatus != EmailDeliveryStatus.SENT.name) {
                    IntruderEmailWorker.enqueueForIncident(
                        context = context,
                        incidentId = effectiveIncidentId,
                        initialDelaySeconds = 0L,
                        policy = ExistingWorkPolicy.REPLACE
                    )
                }
            }
        }
    }

    suspend fun triggerDiagnosticAlarmTest() {
        val settings = settingsStore.getSnapshot()
        settingsStore.setAlarmActive(true)
        logEvent(
            type = SecurityEventType.ALARM_TRIGGERED,
            severity = EventSeverity.WARNING,
            title = "Owner Triggered Alarm Test",
            description = "Started ${settings.alarmSoundPreset.label} at ${(settings.alarmVolumeFraction * 100).toInt()}% volume."
        )
        SentinelAlarmService.startAlarm(context, triggerCapture = false, failedAttempts = 0)
        runCatching {
            val lockIntent = Intent(context, AlarmLockActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(SentinelAlarmService.EXTRA_CAPTURE_PHOTO, false)
                putExtra(SentinelAlarmService.EXTRA_ATTEMPTS, 0)
                putExtra(SentinelAlarmService.EXTRA_ALARM_TRIGGERED, true)
            }
            context.startActivity(lockIntent)
        }
    }

    fun previewAlarmTone(preset: AlarmSoundPreset, volumeFraction: Float) {
        alarmAudioEngine.start(
            preset = preset,
            volumeFraction = volumeFraction,
            vibrate = false,
            previewDurationMillis = 1800L
        )
    }

    fun stopAlarmTonePreview() {
        alarmAudioEngine.stop()
    }

    suspend fun sendTestSecurityEmail(): Result<Unit> {
        val settings = settingsStore.getSnapshot()
        if (!settings.consentEmailDispatch) {
            return Result.failure(IllegalStateException("Enable explicit email dispatch consent first."))
        }
        if (!settings.hasOAuthToken || settings.recipientEmailAddress.isBlank()) {
            return Result.failure(IllegalStateException("Connect Gmail OAuth 2.0 first."))
        }
        val now = System.currentTimeMillis()
        val incidentId = "test_${now}_${UUID.randomUUID().toString().take(8)}"
        val locationResult = fetchCurrentLocationIfConsented(isAppInForeground = true)
        val locAvail = locationResult as? IncidentLocationResult.Available
        val locStatus = when (locationResult) {
            is IncidentLocationResult.Available ->
                if (locationResult.isLastKnownFallback) "Last known cached location" else "Live Fused Location fix"
            is IncidentLocationResult.Unavailable -> locationResult.reason
        }
        val alarmStatusText = if (settings.isAlarmActive) {
            "Active"
        } else if (settings.isAlarmEnabled) {
            "Armed (standby)"
        } else {
            "Disabled by owner"
        }

        pendingIncidentDao.upsert(
            PendingIncidentEntity(
                incidentId = incidentId,
                createdAtMillis = now,
                failedAttempts = 0,
                deviceManufacturer = Build.MANUFACTURER.orEmpty(),
                deviceModel = Build.MODEL.orEmpty(),
                latitude = locAvail?.latitude,
                longitude = locAvail?.longitude,
                accuracyMeters = locAvail?.accuracyMeters,
                locationTimestampMillis = locAvail?.locationTimestampMillis,
                locationStatusText = locStatus,
                photoPath = null,
                cameraStatusNote = "Verification test email (no camera capture requested).",
                alarmStatusText = alarmStatusText,
                processingState = IncidentProcessingState.READY_FOR_EMAIL.name,
                emailStatus = EmailDeliveryStatus.QUEUED.name,
                isTest = true,
                updatedAtMillis = now
            )
        )
        settingsStore.recordEmailDeliveryStatus("Test email queued via WorkManager")

        IntruderEmailWorker.enqueueForIncident(
            context = context,
            incidentId = incidentId,
            initialDelaySeconds = 0L,
            policy = ExistingWorkPolicy.REPLACE
        )
        return Result.success(Unit)
    }

    suspend fun deleteEvent(event: SecurityEventEntity) {
        event.photoPath?.let { path ->
            val protectedPaths = pendingIncidentDao.getProtectedPendingPhotoPaths().toSet()
            if (path !in protectedPaths) {
                runCatching { File(path).delete() }
            }
        }
        eventDao.deleteEventById(event.id)
    }

    suspend fun clearAllEvents() {
        val protectedPaths = pendingIncidentDao.getProtectedPendingPhotoPaths().toSet()
        val dir = File(context.filesDir, "intruders")
        dir.listFiles()?.forEach { file ->
            if (file.absolutePath !in protectedPaths) {
                runCatching { file.delete() }
            }
        }
        eventDao.clearAllEvents()
    }

    suspend fun pruneExpiredPhotos(retentionDays: Int) {
        if (retentionDays <= 0) return
        val protectedPaths = pendingIncidentDao.getProtectedPendingPhotoPaths().toSet()
        val cutoff = System.currentTimeMillis() - retentionDays * 24L * 60L * 60L * 1000L
        val dir = File(context.filesDir, "intruders")
        dir.listFiles()?.forEach { file ->
            if (file.lastModified() < cutoff && file.absolutePath !in protectedPaths) {
                runCatching { file.delete() }
            }
        }
    }

    companion object {
        private const val TAG = "SentinelRepository"
    }
}
