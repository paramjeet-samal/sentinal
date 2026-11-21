package com.sentinel.antitheft.security

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.sentinel.antitheft.AlarmLockActivity
import com.sentinel.antitheft.R
import com.sentinel.antitheft.SentinelApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Foreground mediaPlayback Service keeping the anti-theft alarm active until verified PIN disarm.
 */
class SentinelAlarmService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var audioEngine: AlarmAudioEngine
    private var wakeLock: PowerManager.WakeLock? = null
    private var isPlaybackActive: Boolean = false

    override fun onCreate() {
        super.onCreate()
        Log.i(TAG, "onCreate: initializing SentinelAlarmService")
        audioEngine = AlarmAudioEngine(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.i(TAG, "onStartCommand: action=${intent?.action} startId=$startId")
        when (intent?.action) {
            ACTION_DISARM_VERIFIED -> {
                stopAlarmAndSelf()
                return START_NOT_STICKY
            }
            ACTION_START_ALARM, null -> {
                isRunning = true
                val triggerCapture = intent?.getBooleanExtra(EXTRA_CAPTURE_PHOTO, false) ?: false
                val failedAttempts = intent?.getIntExtra(EXTRA_ATTEMPTS, 1) ?: 1
                val incidentId = intent?.getStringExtra(EXTRA_INCIDENT_ID)
                val startedFg = runCatching {
                    startForegroundWithNotification(triggerCapture, failedAttempts, incidentId)
                    true
                }.onFailure { err ->
                    Log.e(TAG, "startForeground(mediaPlayback) failed: ${err.message}", err)
                }.getOrDefault(false)

                if (!startedFg) {
                    isRunning = false
                    stopSelf()
                    return START_NOT_STICKY
                }

                if (!isPlaybackActive) {
                    isPlaybackActive = true
                    beginAlarmPlayback()
                }
            }
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        Log.i(TAG, "onTaskRemoved: app task removed while alarm service active; continuing playback.")
    }

    private fun startForegroundWithNotification(
        triggerCapture: Boolean,
        failedAttempts: Int,
        incidentId: String?
    ) {
        val notification = buildAlarmNotification(
            context = this,
            triggerCapture = triggerCapture,
            failedAttempts = failedAttempts,
            alarmTriggered = true,
            useAudibleFallbackChannel = false,
            incidentId = incidentId
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                ALARM_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(ALARM_NOTIFICATION_ID, notification)
        }
    }

    private fun beginAlarmPlayback() {
        val app = application as? SentinelApplication ?: return
        acquireWakeLock()
        serviceScope.launch {
            val settings = app.container.settingsStore.getSnapshot()
            app.container.settingsStore.setAlarmActive(true)
            Log.i(
                TAG,
                "Starting alarm audio preset=${settings.alarmSoundPreset.name} vol=${settings.alarmVolumeFraction} vibrate=${settings.vibrateOnAlarm}"
            )
            audioEngine.start(
                preset = settings.alarmSoundPreset,
                volumeFraction = settings.alarmVolumeFraction,
                vibrate = settings.vibrateOnAlarm
            )
        }
    }

    private fun stopAlarmAndSelf() {
        Log.i(TAG, "Disarming and stopping SentinelAlarmService")
        isRunning = false
        isPlaybackActive = false
        audioEngine.stop()
        releaseWakeLock()
        val app = application as? SentinelApplication
        serviceScope.launch {
            app?.container?.settingsStore?.setAlarmActive(false)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
            stopSelf()
        }
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
        wakeLock = pm.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "SENTINEL::AntiTheftAlarmWakeLock"
        ).apply {
            acquire(15 * 60 * 1000L) // 15-minute safety ceiling
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
    }

    override fun onDestroy() {
        Log.i(TAG, "onDestroy: SentinelAlarmService destroyed")
        isRunning = false
        isPlaybackActive = false
        audioEngine.stop()
        releaseWakeLock()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val TAG = "SentinelAlarmService"

        @Volatile
        var isRunning: Boolean = false
            private set

        const val ACTION_START_ALARM = "com.sentinel.antitheft.ACTION_START_ALARM"
        const val ACTION_DISARM_VERIFIED = "com.sentinel.antitheft.ACTION_DISARM_VERIFIED"
        const val EXTRA_CAPTURE_PHOTO = "extra_capture_photo"
        const val EXTRA_ATTEMPTS = "extra_attempts"
        const val EXTRA_ALARM_TRIGGERED = "extra_alarm_triggered"
        const val EXTRA_INCIDENT_ID = "extra_incident_id"
        const val ALARM_NOTIFICATION_ID = 7001

        fun buildAlarmNotification(
            context: Context,
            triggerCapture: Boolean,
            failedAttempts: Int,
            alarmTriggered: Boolean = true,
            useAudibleFallbackChannel: Boolean = false,
            incidentId: String? = null
        ): Notification {
            val lockIntent = Intent(context, AlarmLockActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_CAPTURE_PHOTO, triggerCapture)
                putExtra(EXTRA_ATTEMPTS, failedAttempts)
                putExtra(EXTRA_ALARM_TRIGGERED, alarmTriggered)
                if (!incidentId.isNullOrBlank()) {
                    putExtra(EXTRA_INCIDENT_ID, incidentId)
                }
            }
            val fullScreenPendingIntent = PendingIntent.getActivity(
                context,
                7002,
                lockIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val channelId = if (useAudibleFallbackChannel) {
                SentinelApplication.ALARM_FALLBACK_CHANNEL_ID
            } else {
                SentinelApplication.ALARM_CHANNEL_ID
            }

            return NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle(
                    if (alarmTriggered) "SENTINEL Anti-Theft Alarm Active"
                    else "SENTINEL Failed Unlock Detected"
                )
                .setContentText(
                    if (alarmTriggered) {
                        "Failed lock-screen unlock (#$failedAttempts). Tap to enter Security PIN."
                    } else {
                        "Failed lock-screen unlock (#$failedAttempts). Tap to review security alert."
                    }
                )
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(alarmTriggered)
                .setAutoCancel(!alarmTriggered)
                .setContentIntent(fullScreenPendingIntent)
                .setFullScreenIntent(fullScreenPendingIntent, true)
                .apply {
                    if (useAudibleFallbackChannel) {
                        val fallbackSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                        setSound(fallbackSound, AudioManager.STREAM_ALARM)
                        setDefaults(NotificationCompat.DEFAULT_VIBRATE)
                    }
                }
                .build()
        }

        fun startAlarm(
            context: Context,
            triggerCapture: Boolean,
            failedAttempts: Int,
            incidentId: String? = null
        ) {
            val intent = Intent(context, SentinelAlarmService::class.java).apply {
                action = ACTION_START_ALARM
                putExtra(EXTRA_CAPTURE_PHOTO, triggerCapture)
                putExtra(EXTRA_ATTEMPTS, failedAttempts)
                if (!incidentId.isNullOrBlank()) {
                    putExtra(EXTRA_INCIDENT_ID, incidentId)
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopAlarm(context: Context) {
            runCatching {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.cancel(ALARM_NOTIFICATION_ID)
            }
            if (isRunning) {
                runCatching {
                    val intent = Intent(context, SentinelAlarmService::class.java).apply {
                        action = ACTION_DISARM_VERIFIED
                    }
                    context.startService(intent)
                }.onFailure {
                    runCatching { context.stopService(Intent(context, SentinelAlarmService::class.java)) }
                }
            } else {
                runCatching { context.stopService(Intent(context, SentinelAlarmService::class.java)) }
            }
        }
    }
}
