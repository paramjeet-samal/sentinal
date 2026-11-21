package com.sentinel.antitheft.security

import android.Manifest
import android.app.NotificationManager
import android.app.admin.DeviceAdminInfo
import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.UserHandle
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import androidx.work.ExistingWorkPolicy
import com.sentinel.antitheft.AlarmLockActivity
import com.sentinel.antitheft.BuildConfig
import com.sentinel.antitheft.SentinelApplication
import com.sentinel.antitheft.auth.IntruderEmailWorker
import com.sentinel.antitheft.data.EmailDeliveryStatus
import com.sentinel.antitheft.data.EventSeverity
import com.sentinel.antitheft.data.IncidentLocationResult
import com.sentinel.antitheft.data.IncidentProcessingState
import com.sentinel.antitheft.data.PendingIncidentEntity
import com.sentinel.antitheft.data.SecurityEventEntity
import com.sentinel.antitheft.data.SecurityEventType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Receives DevicePolicyManager watch-login events (wrong/successful lock-screen password/PIN/pattern).
 *
 * Persists qualifying incidents into Room (`pending_incidents`) immediately so processing,
 * location enrichment, and Gmail WorkManager retries do not depend on an Activity remaining open
 * or SENTINEL staying in Recent Apps.
 */
class SentinelDeviceAdminReceiver : DeviceAdminReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        val extraKeys = intent.extras?.keySet()?.joinToString(",") ?: "none"
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
        val adminComponent = ComponentName(context, SentinelDeviceAdminReceiver::class.java)
        val isAdminActive = runCatching { dpm?.isAdminActive(adminComponent) == true }.getOrDefault(false)
        val watchLoginActive = runCatching {
            isAdminActive && dpm?.hasGrantedPolicy(adminComponent, DeviceAdminInfo.USES_POLICY_WATCH_LOGIN) == true
        }.getOrDefault(false)

        Log.i(
            TAG,
            "STAGE 0 [onReceive] version=${BuildConfig.VERSION_NAME}(${BuildConfig.VERSION_CODE}) " +
                "sdk=${Build.VERSION.SDK_INT} action=$action pkg=${context.packageName} " +
                "component=${adminComponent.flattenToShortString()} " +
                "isAdminActive=$isAdminActive watchLoginGranted=$watchLoginActive " +
                "protectionSvcRunning=${SentinelProtectionService.isRunning} extras=[$extraKeys]"
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            (action == ACTION_PASSWORD_FAILED || action == ACTION_PASSWORD_SUCCEEDED) &&
            !intent.hasExtra(Intent.EXTRA_USER)
        ) {
            Log.w(
                TAG,
                "STAGE 0 [Missing EXTRA_USER] action=$action arrived on API ${Build.VERSION.SDK_INT} without EXTRA_USER; routing directly to 2-arg callback."
            )
            if (action == ACTION_PASSWORD_FAILED) {
                handlePasswordFailed(context, "onReceive(missing EXTRA_USER fallback)")
            } else {
                handlePasswordSucceeded(context, "onReceive(missing EXTRA_USER fallback)")
            }
            return
        }

        super.onReceive(context, intent)
    }

    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
        Log.i(TAG, "STAGE 1 [onEnabled] Device Admin activated by user.")
        val pendingResult = goAsync()
        val app = context.applicationContext as? SentinelApplication
        if (app == null) {
            pendingResult?.finish()
            return
        }
        receiverScope.launch {
            try {
                app.container.eventDao.insertEvent(
                    SecurityEventEntity(
                        eventType = SecurityEventType.DEVICE_ADMIN_ENABLED.name,
                        severity = EventSeverity.VERIFIED.name,
                        title = "Device Admin Protection Enabled",
                        description = "SENTINEL watch-login policy is active and monitoring failed device unlock attempts."
                    )
                )
                val settings = app.container.settingsStore.getSnapshot()
                if (settings.isBackgroundProtectionEnabled) {
                    SentinelProtectionService.start(context)
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to log Device Admin enable event", t)
            } finally {
                pendingResult?.finish()
            }
        }
    }

    override fun onDisabled(context: Context, intent: Intent) {
        super.onDisabled(context, intent)
        Log.w(TAG, "STAGE 1 [onDisabled] Device Admin deactivated by user/system.")
        val pendingResult = goAsync()
        val app = context.applicationContext as? SentinelApplication
        if (app == null) {
            pendingResult?.finish()
            return
        }
        receiverScope.launch {
            try {
                app.container.eventDao.insertEvent(
                    SecurityEventEntity(
                        eventType = SecurityEventType.DEVICE_ADMIN_DISABLED.name,
                        severity = EventSeverity.WARNING.name,
                        title = "Device Admin Protection Disabled",
                        description = "Failed unlock detection is paused until Device Administrator access is restored."
                    )
                )
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to log Device Admin disable event", t)
            } finally {
                pendingResult?.finish()
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    override fun onPasswordFailed(context: Context, intent: Intent, user: UserHandle) {
        // Deliberately do NOT call super.onPasswordFailed(context, intent, user) because
        // AOSP DeviceAdminReceiver delegates the 3-arg method directly to the 2-arg method,
        // which would cause duplicate counting.
        Log.i(TAG, "STAGE 1 [onPasswordFailed 3-arg API 26+] user=$user")
        handlePasswordFailed(context, "onPasswordFailed(Context, Intent, UserHandle)")
    }

    @Deprecated("Deprecated in Java")
    @Suppress("OVERRIDE_DEPRECATION")
    override fun onPasswordFailed(context: Context, intent: Intent) {
        super.onPasswordFailed(context, intent)
        Log.i(TAG, "STAGE 1 [onPasswordFailed 2-arg legacy] sdk=${Build.VERSION.SDK_INT}")
        handlePasswordFailed(context, "onPasswordFailed(Context, Intent)")
    }

    @RequiresApi(Build.VERSION_CODES.O)
    override fun onPasswordSucceeded(context: Context, intent: Intent, user: UserHandle) {
        // Deliberately do NOT call super.onPasswordSucceeded(context, intent, user) to avoid duplicate execution.
        Log.i(TAG, "STAGE 1 [onPasswordSucceeded 3-arg API 26+] user=$user")
        handlePasswordSucceeded(context, "onPasswordSucceeded(Context, Intent, UserHandle)")
    }

    @Deprecated("Deprecated in Java")
    @Suppress("OVERRIDE_DEPRECATION")
    override fun onPasswordSucceeded(context: Context, intent: Intent) {
        super.onPasswordSucceeded(context, intent)
        Log.i(TAG, "STAGE 1 [onPasswordSucceeded 2-arg legacy] sdk=${Build.VERSION.SDK_INT}")
        handlePasswordSucceeded(context, "onPasswordSucceeded(Context, Intent)")
    }

    private fun handlePasswordFailed(context: Context, entryPoint: String) {
        val pendingResult = goAsync()
        val app = context.applicationContext as? SentinelApplication
        if (app == null) {
            Log.e(TAG, "STAGE 2 [Abort] SentinelApplication unavailable in $entryPoint")
            pendingResult?.finish()
            return
        }
        Log.i(TAG, "STAGE 2 [goAsync] Dispatched coroutine from $entryPoint (hasPendingResult=${pendingResult != null})")

        receiverScope.launch {
            try {
                val now = System.currentTimeMillis()
                val incidentId = "inc_${now}_${UUID.randomUUID().toString().take(8)}"
                val settings = app.container.settingsStore.getSnapshot()
                val streak = app.container.settingsStore.incrementFailedStreak()
                val readableTime = SimpleDateFormat("MMM dd, HH:mm:ss", Locale.US).format(Date(now))

                Log.i(
                    TAG,
                    "STAGE 3 [Settings] incidentId=$incidentId streak=$streak threshold=${settings.failedAttemptThreshold} " +
                        "alarmEnabled=${settings.isAlarmEnabled} captureEnabled=${settings.isIntruderCaptureEnabled} " +
                        "camConsent=${settings.consentCameraCapture} locConsent=${settings.consentLocationReporting} " +
                        "emailConsent=${settings.consentEmailDispatch} hasOAuth=${settings.hasOAuthToken} " +
                        "bgProtection=${settings.isBackgroundProtectionEnabled}"
                )

                // Best-effort ensure background protection service stays resident when enabled
                if (settings.isBackgroundProtectionEnabled && !SentinelProtectionService.isRunning) {
                    val started = SentinelProtectionService.start(context)
                    Log.i(TAG, "STAGE 3 [ProtectionSvc] Best-effort restart attempted: started=$started")
                }

                // Log failed unlock attempt IMMEDIATELY before any location IPC
                val wrongPasswordEventId = app.container.eventDao.insertEvent(
                    SecurityEventEntity(
                        timestampMillis = now,
                        eventType = SecurityEventType.WRONG_PASSWORD.name,
                        severity = EventSeverity.CRITICAL.name,
                        title = "Failed Lock-Screen Unlock (#$streak)",
                        description = "Incorrect device PIN/password/pattern detected at $readableTime.",
                        locationSummary = if (settings.consentLocationReporting) {
                            "Checking cached device location..."
                        } else {
                            "Location reporting disabled by owner consent."
                        }
                    )
                )
                Log.i(TAG, "STAGE 4 [Logged] Inserted WRONG_PASSWORD event id=$wrongPasswordEventId")

                val thresholdReached = streak >= settings.failedAttemptThreshold
                Log.i(TAG, "STAGE 5 [Threshold] thresholdReached=$thresholdReached ($streak/${settings.failedAttemptThreshold})")

                var alarmEventId: Long? = null
                val canCapturePhoto = settings.isIntruderCaptureEnabled && settings.consentCameraCapture
                val shouldQueueEmail = settings.consentEmailDispatch &&
                    settings.hasOAuthToken &&
                    settings.recipientEmailAddress.isNotBlank()

                val alarmStatusText = if (settings.isAlarmEnabled) {
                    "Triggered (${settings.alarmSoundPreset.label} at ${(settings.alarmVolumeFraction * 100).toInt()}%)"
                } else {
                    "Disabled by owner"
                }

                if (thresholdReached) {
                    val initialProcessingState = when {
                        settings.isAlarmEnabled -> IncidentProcessingState.ALARM_ACTIVE
                        canCapturePhoto -> IncidentProcessingState.CAPTURE_PENDING
                        else -> IncidentProcessingState.READY_FOR_EMAIL
                    }
                    val initialEmailStatus = if (shouldQueueEmail) {
                        EmailDeliveryStatus.QUEUED
                    } else {
                        EmailDeliveryStatus.SKIPPED
                    }
                    val initialEmailError = when {
                        shouldQueueEmail -> null
                        !settings.consentEmailDispatch -> "Owner email dispatch consent is disabled."
                        else -> "Gmail OAuth is not connected or recipient email is empty."
                    }

                    // Persist durable incident record in Room BEFORE launching services/activities or querying GPS
                    val pendingIncident = PendingIncidentEntity(
                        incidentId = incidentId,
                        createdAtMillis = now,
                        failedAttempts = streak,
                        deviceManufacturer = Build.MANUFACTURER.orEmpty(),
                        deviceModel = Build.MODEL.orEmpty(),
                        locationStatusText = if (settings.consentLocationReporting) {
                            "Checking last known cached location..."
                        } else {
                            "Location reporting is disabled by device owner consent."
                        },
                        cameraStatusNote = if (canCapturePhoto) {
                            "Camera capture unavailable: Android background execution restriction prevented foreground camera window."
                        } else {
                            "Intruder camera capture is disabled or unconsented by owner."
                        },
                        alarmStatusText = alarmStatusText,
                        processingState = initialProcessingState.name,
                        emailStatus = initialEmailStatus.name,
                        emailError = initialEmailError,
                        isTest = false,
                        updatedAtMillis = now
                    )
                    app.container.pendingIncidentDao.upsert(pendingIncident)
                    Log.i(
                        TAG,
                        "STAGE 5 [RoomPersisted] Saved PendingIncidentEntity id=$incidentId state=${initialProcessingState.name} email=${initialEmailStatus.name}"
                    )

                    if (settings.isAlarmEnabled) {
                        app.container.settingsStore.setAlarmActive(true)
                        alarmEventId = app.container.eventDao.insertEvent(
                            SecurityEventEntity(
                                timestampMillis = now,
                                eventType = SecurityEventType.ALARM_TRIGGERED.name,
                                severity = EventSeverity.CRITICAL.name,
                                title = "Anti-Theft Alarm Triggered",
                                description = "Threshold reached ($streak/${settings.failedAttemptThreshold}). Sounding ${settings.alarmSoundPreset.label}."
                            )
                        )
                        Log.i(TAG, "STAGE 6 [Alarm] Inserted ALARM_TRIGGERED id=$alarmEventId; starting alarm pipeline.")
                        triggerAlarmSafely(
                            context = context,
                            triggerCapture = canCapturePhoto,
                            attempts = streak,
                            incidentId = incidentId
                        )
                    } else if (canCapturePhoto) {
                        Log.i(TAG, "STAGE 6 [CameraOnly] Alarm disabled; posting notification & best-effort capture launch.")
                        postFallbackNotification(
                            context = context,
                            triggerCapture = true,
                            attempts = streak,
                            alarmTriggered = false,
                            useAudibleFallbackChannel = false,
                            incidentId = incidentId
                        )
                        launchLockActivityBestEffort(
                            context = context,
                            triggerCapture = true,
                            attempts = streak,
                            alarmTriggered = false,
                            incidentId = incidentId
                        )
                    } else {
                        Log.i(TAG, "STAGE 6 [NoLocalAlert] Both alarm and intruder capture are disabled.")
                    }

                    if (shouldQueueEmail) {
                        val initialDelay = if (canCapturePhoto) {
                            CAMERA_CAPTURE_REPLACE_WINDOW_SEC
                        } else {
                            PRE_LOCATION_EMAIL_GRACE_SEC
                        }
                        Log.i(TAG, "STAGE 7 [EmailPreQueue] Enqueueing WorkManager incidentId=$incidentId delay=${initialDelay}s")
                        enqueueIncidentEmailSafely(
                            context = context,
                            incidentId = incidentId,
                            initialDelaySeconds = initialDelay,
                            policy = ExistingWorkPolicy.REPLACE
                        )
                    } else {
                        Log.i(
                            TAG,
                            "STAGE 7 [EmailSkipped] consentEmail=${settings.consentEmailDispatch} hasOAuth=${settings.hasOAuthToken}"
                        )
                    }
                }

                // Retrieve cached last-known location AFTER immediate logging/persistence/alerting
                val locationResult = if (settings.consentLocationReporting) {
                    runCatching {
                        app.container.locationProvider.fetchIncidentLocation(isAppInForeground = false)
                    }.getOrElse { err ->
                        Log.w(TAG, "STAGE 8 [LocationError] Cached incident location lookup failed", err)
                        IncidentLocationResult.Unavailable(
                            "Location query error: ${err.message ?: "Unknown error"}"
                        )
                    }
                } else {
                    IncidentLocationResult.Unavailable("Location reporting is disabled by owner consent.")
                }

                val locationSummary = when (locationResult) {
                    is IncidentLocationResult.Available -> locationResult.toReadableSummary()
                    is IncidentLocationResult.Unavailable -> "Location unavailable: ${locationResult.reason}"
                }
                Log.i(TAG, "STAGE 8 [LocationResult] $locationSummary")

                runCatching {
                    app.container.eventDao.updateEventLocation(wrongPasswordEventId, locationSummary)
                    if (alarmEventId != null) {
                        app.container.eventDao.updateEventLocation(alarmEventId, locationSummary)
                    }
                }.onFailure { err ->
                    Log.w(TAG, "STAGE 8 [LocationUpdateError] Failed to update incident event location summary", err)
                }

                if (thresholdReached) {
                    // Enrich the persisted Room incident with cached coordinates if foreground capture hasn't already populated fresher ones
                    runCatching {
                        val existing = app.container.pendingIncidentDao.getById(incidentId)
                        val alreadyHasCoords = existing?.latitude != null && existing.longitude != null
                        when (locationResult) {
                            is IncidentLocationResult.Available -> {
                                if (!alreadyHasCoords) {
                                    app.container.pendingIncidentDao.updateLocation(
                                        incidentId = incidentId,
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
                                }
                            }
                            is IncidentLocationResult.Unavailable -> {
                                if (!alreadyHasCoords) {
                                    app.container.pendingIncidentDao.updateLocation(
                                        incidentId = incidentId,
                                        latitude = null,
                                        longitude = null,
                                        accuracyMeters = null,
                                        locationTimestampMillis = null,
                                        locationStatusText = locationResult.reason
                                    )
                                }
                            }
                        }
                    }.onFailure { err ->
                        Log.w(TAG, "STAGE 8 [PendingLocationUpdateError] Failed to persist location to pending_incidents", err)
                    }

                    // If no camera window is pending, dispatch immediately now that location is saved in Room.
                    // When canCapturePhoto is true, leave the 15s fallback window undisturbed so AlarmLockActivity can replace it cleanly.
                    if (shouldQueueEmail && !canCapturePhoto) {
                        val latest = runCatching { app.container.pendingIncidentDao.getById(incidentId) }.getOrNull()
                        if (latest?.emailStatus != EmailDeliveryStatus.SENT.name) {
                            Log.i(TAG, "STAGE 8 [EmailImmediate] Replacing grace job with immediate delivery for $incidentId")
                            enqueueIncidentEmailSafely(
                                context = context,
                                incidentId = incidentId,
                                initialDelaySeconds = 0L,
                                policy = ExistingWorkPolicy.REPLACE
                            )
                        }
                    }
                }
                Log.i(TAG, "STAGE 9 [Complete] Finished handling failed unlock incident #$streak (id=$incidentId).")
            } catch (t: Throwable) {
                Log.e(TAG, "STAGE X [Fatal] Unhandled error processing failed lock-screen attempt", t)
            } finally {
                pendingResult?.finish()
            }
        }
    }

    private fun handlePasswordSucceeded(context: Context, entryPoint: String) {
        val pendingResult = goAsync()
        val app = context.applicationContext as? SentinelApplication
        if (app == null) {
            Log.e(TAG, "SentinelApplication unavailable in $entryPoint")
            pendingResult?.finish()
            return
        }
        receiverScope.launch {
            try {
                app.container.settingsStore.resetFailedStreak()
                Log.i(TAG, "STAGE 2 [ResetStreak] Cleared failed unlock streak via $entryPoint")
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to reset failed unlock streak", t)
            } finally {
                pendingResult?.finish()
            }
        }
    }

    private fun triggerAlarmSafely(
        context: Context,
        triggerCapture: Boolean,
        attempts: Int,
        incidentId: String
    ) {
        val fgsStarted = runCatching {
            SentinelAlarmService.startAlarm(
                context = context,
                triggerCapture = triggerCapture,
                failedAttempts = attempts,
                incidentId = incidentId
            )
            true
        }.onFailure { err ->
            Log.w(TAG, "STAGE 6 [FgsBlocked] Background FGS blocked by Android OS: ${err.message}", err)
        }.getOrDefault(false)

        if (fgsStarted) {
            Log.i(TAG, "STAGE 6 [FgsStarted] SentinelAlarmService started successfully.")
        } else {
            Log.i(TAG, "STAGE 6 [FallbackNotify] Posting audible fallback notification channel.")
            postFallbackNotification(
                context = context,
                triggerCapture = triggerCapture,
                attempts = attempts,
                alarmTriggered = true,
                useAudibleFallbackChannel = true,
                incidentId = incidentId
            )
        }

        // Best-effort Activity launch for devices where BAL is allowed; never relied on as guaranteed.
        launchLockActivityBestEffort(
            context = context,
            triggerCapture = triggerCapture,
            attempts = attempts,
            alarmTriggered = true,
            incidentId = incidentId
        )
    }

    private fun postFallbackNotification(
        context: Context,
        triggerCapture: Boolean,
        attempts: Int,
        alarmTriggered: Boolean,
        useAudibleFallbackChannel: Boolean,
        incidentId: String
    ) {
        runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            if (nm == null) {
                Log.w(TAG, "STAGE 6 [NotifySkipped] NotificationManager unavailable.")
                return
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) {
                    Log.w(TAG, "STAGE 6 [NotifySkipped] POST_NOTIFICATIONS denied; notification suppressed.")
                    return
                }
            }
            if (!nm.areNotificationsEnabled()) {
                Log.w(TAG, "STAGE 6 [NotifySkipped] App notifications disabled in system settings.")
                return
            }
            nm.notify(
                SentinelAlarmService.ALARM_NOTIFICATION_ID,
                SentinelAlarmService.buildAlarmNotification(
                    context = context,
                    triggerCapture = triggerCapture,
                    failedAttempts = attempts,
                    alarmTriggered = alarmTriggered,
                    useAudibleFallbackChannel = useAudibleFallbackChannel,
                    incidentId = incidentId
                )
            )
            Log.i(TAG, "STAGE 6 [NotifyPosted] Posted notification (audibleFallback=$useAudibleFallbackChannel).")
        }.onFailure { err ->
            Log.e(TAG, "STAGE 6 [NotifyError] Failed to post fallback security notification", err)
        }
    }

    private fun launchLockActivityBestEffort(
        context: Context,
        triggerCapture: Boolean,
        attempts: Int,
        alarmTriggered: Boolean,
        incidentId: String
    ) {
        runCatching {
            val intent = Intent(context, AlarmLockActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(SentinelAlarmService.EXTRA_CAPTURE_PHOTO, triggerCapture)
                putExtra(SentinelAlarmService.EXTRA_ATTEMPTS, attempts)
                putExtra(SentinelAlarmService.EXTRA_ALARM_TRIGGERED, alarmTriggered)
                putExtra(SentinelAlarmService.EXTRA_INCIDENT_ID, incidentId)
            }
            context.startActivity(intent)
            Log.i(TAG, "STAGE 6 [ActivityAttempt] Invoked startActivity(AlarmLockActivity); OS BAL may still suppress if backgrounded.")
        }.onFailure { err ->
            Log.w(TAG, "STAGE 6 [ActivityError] Best-effort AlarmLockActivity launch threw: ${err.message}")
        }
    }

    private fun enqueueIncidentEmailSafely(
        context: Context,
        incidentId: String,
        initialDelaySeconds: Long,
        policy: ExistingWorkPolicy
    ) {
        runCatching {
            IntruderEmailWorker.enqueueForIncident(
                context = context,
                incidentId = incidentId,
                initialDelaySeconds = initialDelaySeconds,
                policy = policy
            )
        }.onFailure { err ->
            Log.e(TAG, "STAGE 7 [EmailEnqueueError] Failed to enqueue intruder email job for $incidentId", err)
        }
    }

    companion object {
        const val TAG = "SentinelDeviceAdmin"
        private const val PRE_LOCATION_EMAIL_GRACE_SEC = 4L
        private const val CAMERA_CAPTURE_REPLACE_WINDOW_SEC = 15L
        private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
