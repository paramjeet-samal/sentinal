package com.sentinel.antitheft

import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sentinel.antitheft.security.CaptureOutcome
import com.sentinel.antitheft.security.SentinelAlarmService
import com.sentinel.antitheft.security.SentinelSettings
import com.sentinel.antitheft.ui.components.NumericPinPad
import com.sentinel.antitheft.ui.theme.SentinelCrimson
import com.sentinel.antitheft.ui.theme.SentinelCrimsonContainer
import com.sentinel.antitheft.ui.theme.SentinelCyan
import com.sentinel.antitheft.ui.theme.SentinelObsidian
import com.sentinel.antitheft.ui.theme.SentinelTextPrimary
import com.sentinel.antitheft.ui.theme.SentinelTextSecondary
import com.sentinel.antitheft.ui.theme.SentinelTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Full-screen lock-screen disarm & foreground intruder photo capture activity.
 * Runs when an incorrect device password triggers the alarm or consented intruder capture.
 */
class AlarmLockActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureLockScreenDisplay()
        enableEdgeToEdge()

        val app = application as SentinelApplication
        val repository = app.container.repository
        val shouldCapturePhoto = intent.getBooleanExtra(SentinelAlarmService.EXTRA_CAPTURE_PHOTO, false)
        val failedAttempts = intent.getIntExtra(SentinelAlarmService.EXTRA_ATTEMPTS, 1)
        val alarmTriggered = intent.getBooleanExtra(SentinelAlarmService.EXTRA_ALARM_TRIGGERED, false)
        val incidentId = intent.getStringExtra(SentinelAlarmService.EXTRA_INCIDENT_ID)
        Log.i(
            TAG,
            "onCreate: incidentId=$incidentId shouldCapturePhoto=$shouldCapturePhoto failedAttempts=$failedAttempts alarmTriggered=$alarmTriggered"
        )

        setContent {
            SentinelTheme {
                // Keep initialValue = null so we never briefly flash the unauthenticated Silence Alarm button
                val settingsState by repository.settingsFlow.collectAsStateWithLifecycle(initialValue = null)
                val settings = settingsState

                if (settings == null) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .background(SentinelObsidian)
                    ) {
                        CircularProgressIndicator(color = SentinelCrimson)
                    }
                    return@SentinelTheme
                }

                val scope = rememberCoroutineScope()
                var pinInput by remember { mutableStateOf("") }
                var errorMessage by remember { mutableStateOf<String?>(null) }
                var cooldownSeconds by remember(settings.pinCooldownUntilMillis) {
                    val remaining = ((settings.pinCooldownUntilMillis - System.currentTimeMillis() + 999L) / 1000L)
                        .coerceAtLeast(0L)
                        .toInt()
                    mutableIntStateOf(remaining)
                }
                var captureStatusText by remember {
                    mutableStateOf(
                        if (shouldCapturePhoto) "Capturing foreground security evidence..."
                        else "Alarm active — verify Security PIN"
                    )
                }

                // Prevent hardware Back button bypass while alarm is active or PIN is configured
                BackHandler(enabled = settings.isAlarmActive || alarmTriggered || settings.isPinConfigured) {}

                // If Android 12+ blocked background FGS start from BroadcastReceiver, start alarm now from foreground
                LaunchedEffect(alarmTriggered, settings.isAlarmEnabled, settings.isAlarmActive) {
                    if ((alarmTriggered || settings.isAlarmActive) &&
                        settings.isAlarmEnabled &&
                        !SentinelAlarmService.isRunning
                    ) {
                        runCatching {
                            SentinelAlarmService.startAlarm(
                                context = this@AlarmLockActivity,
                                triggerCapture = shouldCapturePhoto,
                                failedAttempts = failedAttempts,
                                incidentId = incidentId
                            )
                        }
                    }
                }

                // Perform foreground CameraX capture + live foreground location once Activity is visible & resumed
                LaunchedEffect(shouldCapturePhoto, incidentId) {
                    if (shouldCapturePhoto) {
                        delay(350) // Let Activity surface bind cleanly
                        val outcome = repository.cameraManager.captureFrontPhoto(this@AlarmLockActivity)
                        Log.i(TAG, "Foreground camera outcome for incidentId=$incidentId: $outcome")
                        repository.handleCaptureOutcome(
                            outcome = outcome,
                            failedAttempts = failedAttempts,
                            dispatchEmailIfConsented = true,
                            isDiagnosticTest = false,
                            incidentId = incidentId
                        )
                        captureStatusText = when (outcome) {
                            is CaptureOutcome.Captured ->
                                "Intruder evidence & location recorded for Gmail alert."
                            is CaptureOutcome.BlockedOrFailed ->
                                outcome.reason
                        }
                        if (!settings.isAlarmEnabled && !settings.isAlarmActive && !alarmTriggered) {
                            finish()
                        }
                    }
                }

                LaunchedEffect(cooldownSeconds) {
                    if (cooldownSeconds > 0) {
                        delay(1000)
                        cooldownSeconds -= 1
                    }
                }

                AlarmDisarmContent(
                    strobeEnabled = settings.strobeScreenOnAlarm,
                    isPinConfigured = settings.isPinConfigured,
                    statusText = captureStatusText,
                    pinInput = pinInput,
                    errorMessage = errorMessage,
                    cooldownSeconds = cooldownSeconds,
                    onDigitPress = { digit ->
                        if (cooldownSeconds == 0 && pinInput.length < 6) {
                            errorMessage = null
                            pinInput += digit
                        }
                    },
                    onBackspace = {
                        if (pinInput.isNotEmpty()) pinInput = pinInput.dropLast(1)
                    },
                    onSubmitPin = {
                        scope.launch {
                            val (ok, remainingCooldownSec) = repository.verifyPinAndDisarmAlarmWithLockout(pinInput)
                            if (ok) {
                                finish()
                            } else {
                                pinInput = ""
                                if (remainingCooldownSec > 0L) {
                                    cooldownSeconds = remainingCooldownSec.toInt()
                                    errorMessage = "Too many wrong PIN attempts. Wait ${remainingCooldownSec}s."
                                } else {
                                    errorMessage = "Invalid Security PIN."
                                }
                            }
                        }
                    },
                    onEmergencyUnconfiguredDismiss = {
                        SentinelAlarmService.stopAlarm(this@AlarmLockActivity)
                        finish()
                    }
                )
            }
        }
    }

    private fun configureLockScreenDisplay() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
            val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            km?.requestDismissKeyguard(this, null)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    companion object {
        private const val TAG = "SentinelAlarmLock"
    }
}

@Composable
private fun AlarmDisarmContent(
    strobeEnabled: Boolean,
    isPinConfigured: Boolean,
    statusText: String,
    pinInput: String,
    errorMessage: String?,
    cooldownSeconds: Int,
    onDigitPress: (String) -> Unit,
    onBackspace: () -> Unit,
    onSubmitPin: () -> Unit,
    onEmergencyUnconfiguredDismiss: () -> Unit
) {
    var flashPhase by remember { mutableStateOf(false) }
    LaunchedEffect(strobeEnabled) {
        while (strobeEnabled) {
            delay(500)
            flashPhase = !flashPhase
        }
    }

    val bgColor by animateColorAsState(
        targetValue = if (strobeEnabled && flashPhase) SentinelCrimsonContainer else SentinelObsidian,
        animationSpec = tween(350),
        label = "alarm_strobe_bg"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
            .systemBarsPadding()
            .testTag("alarm_lock_screen")
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .padding(24.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.NotificationsActive,
                contentDescription = "Active security siren",
                tint = SentinelCrimson,
                modifier = Modifier.size(56.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "SENTINEL LOCKDOWN",
                style = MaterialTheme.typography.headlineLarge,
                color = SentinelCrimson,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodyMedium,
                color = SentinelTextSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(16.dp))

            if (!isPinConfigured) {
                Text(
                    text = "No App Security PIN was configured yet.",
                    style = MaterialTheme.typography.titleMedium,
                    color = SentinelTextPrimary
                )
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = onEmergencyUnconfiguredDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = SentinelCyan),
                    modifier = Modifier.testTag("emergency_dismiss_alarm_button")
                ) {
                    Text("Silence Alarm", color = Color(0xFF070B12))
                }
            } else {
                Text(
                    text = if (cooldownSeconds > 0) "COOLDOWN: ${cooldownSeconds}s" else "ENTER APP SECURITY PIN",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (cooldownSeconds > 0) SentinelCrimson else SentinelCyan
                )
                if (errorMessage != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.labelMedium,
                        color = SentinelCrimson
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                NumericPinPad(
                    pinValue = pinInput,
                    onDigitPress = onDigitPress,
                    onBackspace = onBackspace,
                    onSubmit = onSubmitPin,
                    accentColor = SentinelCrimson,
                    enabled = cooldownSeconds == 0
                )
            }
        }
    }
}
