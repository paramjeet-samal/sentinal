package com.sentinel.antitheft

import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.util.Log
import com.sentinel.antitheft.auth.GmailApiClient
import com.sentinel.antitheft.auth.GmailOAuthManager
import com.sentinel.antitheft.data.IncidentLocationProvider
import com.sentinel.antitheft.data.PendingIncidentDao
import com.sentinel.antitheft.data.SecurityEventDao
import com.sentinel.antitheft.data.SecurityRepository
import com.sentinel.antitheft.data.SentinelDatabase
import com.sentinel.antitheft.security.AlarmAudioEngine
import com.sentinel.antitheft.security.CryptoManager
import com.sentinel.antitheft.security.FrontCameraCaptureManager
import com.sentinel.antitheft.security.SecureSettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(context: Context) {
    private val database: SentinelDatabase = SentinelDatabase.getInstance(context)
    val eventDao: SecurityEventDao = database.securityEventDao()
    val pendingIncidentDao: PendingIncidentDao = database.pendingIncidentDao()
    val cryptoManager: CryptoManager = CryptoManager()
    val settingsStore: SecureSettingsStore = SecureSettingsStore(context, cryptoManager)
    val oauthManager: GmailOAuthManager = GmailOAuthManager(settingsStore)
    val gmailApiClient: GmailApiClient = GmailApiClient()
    val cameraManager: FrontCameraCaptureManager = FrontCameraCaptureManager(context)
    val alarmAudioEngine: AlarmAudioEngine = AlarmAudioEngine(context)
    val locationProvider: IncidentLocationProvider = IncidentLocationProvider(context)

    val repository: SecurityRepository = SecurityRepository(
        context = context,
        eventDao = eventDao,
        pendingIncidentDao = pendingIncidentDao,
        settingsStore = settingsStore,
        oauthManager = oauthManager,
        cameraManager = cameraManager,
        alarmAudioEngine = alarmAudioEngine,
        locationProvider = locationProvider
    )
}

class SentinelApplication : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        createNotificationChannels()
        appScope.launch {
            runCatching {
                val recovered = container.repository.recoverPendingIncidentsOnStartup()
                if (recovered > 0) {
                    Log.i(TAG, "Recovered $recovered unfinished pending incident(s) on process start.")
                }
            }.onFailure { err ->
                Log.w(TAG, "Startup pending incident recovery skipped: ${err.message}")
            }
        }
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

            val protectionChannel = NotificationChannel(
                PROTECTION_CHANNEL_ID,
                getString(R.string.protection_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.protection_channel_description)
                setShowBadge(false)
                enableVibration(false)
                setSound(null, null)
                lockscreenVisibility = Notification.VISIBILITY_PRIVATE
            }

            val alarmChannel = NotificationChannel(
                ALARM_CHANNEL_ID,
                getString(R.string.alarm_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = getString(R.string.alarm_channel_description)
                enableVibration(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                setSound(
                    null,
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
                )
            }

            val fallbackSoundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val fallbackAudioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()

            val alarmFallbackChannel = NotificationChannel(
                ALARM_FALLBACK_CHANNEL_ID,
                getString(R.string.alarm_fallback_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = getString(R.string.alarm_fallback_channel_description)
                enableVibration(true)
                vibrationPattern = longArrayOf(0L, 500L, 250L, 500L)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                setSound(fallbackSoundUri, fallbackAudioAttributes)
            }

            val securityChannel = NotificationChannel(
                SECURITY_CHANNEL_ID,
                getString(R.string.security_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = getString(R.string.security_channel_description)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }

            nm.createNotificationChannel(protectionChannel)
            nm.createNotificationChannel(alarmChannel)
            nm.createNotificationChannel(alarmFallbackChannel)
            nm.createNotificationChannel(securityChannel)
        }
    }

    companion object {
        private const val TAG = "SentinelApp"
        const val PROTECTION_CHANNEL_ID = "sentinel_protection_channel"
        const val ALARM_CHANNEL_ID = "sentinel_alarm_channel"
        const val ALARM_FALLBACK_CHANNEL_ID = "sentinel_alarm_fallback_channel_v2"
        const val SECURITY_CHANNEL_ID = "sentinel_security_channel"
    }
}
