package com.sentinel.antitheft.security

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.sentinel.antitheft.MainActivity
import com.sentinel.antitheft.R
import com.sentinel.antitheft.SentinelApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Android-compliant Foreground Service (type: specialUse) that keeps SENTINEL's anti-theft
 * protection monitor resident after the user removes the app from Recent Apps.
 *
 * Displays a transparent, low-distraction ongoing status notification required by Android.
 * Never attempts covert camera capture or OS security bypasses.
 */
class SentinelProtectionService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        Log.i(TAG, "onCreate: initializing SentinelProtectionService")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        Log.i(TAG, "onStartCommand: action=$action startId=$startId")

        if (action == ACTION_STOP_PROTECTION) {
            stopProtectionSelf()
            return START_NOT_STICKY
        }

        val enteredForeground = enterForegroundSafely()
        if (!enteredForeground) {
            Log.e(TAG, "Unable to promote SentinelProtectionService to foreground; stopping safely.")
            _isRunning.value = false
            stopSelf()
            return START_NOT_STICKY
        }

        _isRunning.value = true

        // Recover any unfinished incidents persisted in Room after process restart/reboot
        val app = application as? SentinelApplication
        if (app != null) {
            serviceScope.launch {
                runCatching {
                    val settings = app.container.settingsStore.getSnapshot()
                    if (!settings.isBackgroundProtectionEnabled) {
                        Log.i(TAG, "Background protection disabled in settings; stopping service.")
                        stopProtectionSelf()
                        return@launch
                    }
                    app.container.repository.recoverPendingIncidentsOnStartup()
                }.onFailure { err ->
                    Log.e(TAG, "Error during protection service startup recovery", err)
                }
            }
        }

        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        // Removing SENTINEL from Recent Apps destroys the Activity task, NOT a running Foreground
        // Service (unless the user explicitly Force Stops the app or an aggressive OEM kills it).
        Log.i(
            TAG,
            "onTaskRemoved: app swiped from Recent Apps. SentinelProtectionService remains active (START_STICKY)."
        )
        val app = application as? SentinelApplication ?: return
        serviceScope.launch {
            runCatching {
                app.container.repository.recoverPendingIncidentsOnStartup()
            }.onFailure { err ->
                Log.w(TAG, "Pending incident check during onTaskRemoved failed", err)
            }
        }
    }

    override fun onDestroy() {
        Log.i(TAG, "onDestroy: SentinelProtectionService stopped.")
        _isRunning.value = false
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun enterForegroundSafely(): Boolean {
        return runCatching {
            val notification = buildProtectionNotification(this)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    PROTECTION_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(PROTECTION_NOTIFICATION_ID, notification)
            }
            true
        }.onFailure { err ->
            Log.e(TAG, "startForeground(specialUse) failed: ${err.message}", err)
        }.getOrDefault(false)
    }

    private fun stopProtectionSelf() {
        _isRunning.value = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    companion object {
        private const val TAG = "SentinelProtectionSvc"
        const val ACTION_START_PROTECTION = "com.sentinel.antitheft.ACTION_START_PROTECTION"
        const val ACTION_STOP_PROTECTION = "com.sentinel.antitheft.ACTION_STOP_PROTECTION"
        const val PROTECTION_NOTIFICATION_ID = 7000

        private val _isRunning = MutableStateFlow(false)
        val isRunningFlow: StateFlow<Boolean> = _isRunning.asStateFlow()

        val isRunning: Boolean
            get() = _isRunning.value

        fun hasNotificationPermission(context: Context): Boolean {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            if (nm?.areNotificationsEnabled() == false) return false
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        }

        fun buildProtectionNotification(context: Context): Notification {
            val openAppIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val contentPendingIntent = PendingIntent.getActivity(
                context,
                7005,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            return NotificationCompat.Builder(context, SentinelApplication.PROTECTION_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle(context.getString(R.string.protection_notification_title))
                .setContentText(context.getString(R.string.protection_notification_text))
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setOngoing(true)
                .setSilent(true)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .setContentIntent(contentPendingIntent)
                .build()
        }

        fun start(context: Context): Boolean {
            if (!hasNotificationPermission(context)) {
                Log.w(TAG, "Skipping SentinelProtectionService start: notifications not enabled/granted.")
                return false
            }
            val intent = Intent(context, SentinelProtectionService::class.java).apply {
                action = ACTION_START_PROTECTION
            }
            return runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
                true
            }.onFailure { err ->
                Log.w(TAG, "Unable to start SentinelProtectionService from current state: ${err.message}")
            }.getOrDefault(false)
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, SentinelProtectionService::class.java))
            }.onFailure { err ->
                Log.w(TAG, "Error stopping SentinelProtectionService: ${err.message}")
            }
            _isRunning.value = false
        }
    }
}
