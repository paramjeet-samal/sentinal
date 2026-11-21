package com.sentinel.antitheft.security

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.sentinelDataStore: DataStore<Preferences> by preferencesDataStore(name = "sentinel_secure_prefs")

enum class AlarmSoundPreset(val label: String, val description: String) {
    TACTICAL_SIREN("Tactical Siren", "Sweeping dual-frequency security siren"),
    PULSE_KLAXON("Pulse Klaxon", "Sharp rapid-burst industrial klaxon"),
    HIGH_BEACON("High-Pitch Beacon", "Piercing 2.8 kHz acoustic locator tone"),
    SYSTEM_ALARM("Device Alarm Tone", "Uses device's default system alarm ringtone")
}

data class SentinelSettings(
    val isPinConfigured: Boolean = false,
    val isIntruderCaptureEnabled: Boolean = false,
    val isAlarmEnabled: Boolean = true,
    val isAlarmActive: Boolean = false,
    val isBackgroundProtectionEnabled: Boolean = true,
    val consentCameraCapture: Boolean = false,
    val consentEmailDispatch: Boolean = false,
    val consentLocationReporting: Boolean = false,
    val failedAttemptThreshold: Int = 1,
    val currentFailedStreak: Int = 0,
    val alarmSoundPreset: AlarmSoundPreset = AlarmSoundPreset.TACTICAL_SIREN,
    val alarmVolumeFraction: Float = 0.9f,
    val vibrateOnAlarm: Boolean = true,
    val strobeScreenOnAlarm: Boolean = true,
    val connectedGmailAddress: String? = null,
    val recipientEmailAddress: String = "",
    val hasOAuthToken: Boolean = false,
    val lastEmailDeliveryStatus: String = "Not sent yet",
    val lastEmailSentAtMillis: Long? = null,
    val autoDeletePhotosDays: Int = 30,
    val pinVerifyFailures: Int = 0,
    val pinCooldownUntilMillis: Long = 0L
)

data class EncryptedOAuthSession(
    val accessToken: String,
    val refreshToken: String?,
    val expiresAtMillis: Long,
    val emailAddress: String
)

class SecureSettingsStore(
    private val context: Context,
    private val cryptoManager: CryptoManager
) {
    private object Keys {
        val PIN_HASH_ENC = stringPreferencesKey("pin_hash_enc")
        val PIN_SALT_ENC = stringPreferencesKey("pin_salt_enc")
        val INTRUDER_CAPTURE_ENABLED = booleanPreferencesKey("intruder_capture_enabled")
        val ALARM_ENABLED = booleanPreferencesKey("alarm_enabled")
        val ALARM_ACTIVE = booleanPreferencesKey("alarm_active")
        val BACKGROUND_PROTECTION_ENABLED = booleanPreferencesKey("background_protection_enabled")
        val CONSENT_CAMERA = booleanPreferencesKey("consent_camera")
        val CONSENT_EMAIL = booleanPreferencesKey("consent_email")
        val CONSENT_LOCATION = booleanPreferencesKey("consent_location")
        val FAILED_THRESHOLD = intPreferencesKey("failed_threshold")
        val FAILED_STREAK = intPreferencesKey("failed_streak")
        val ALARM_SOUND_PRESET = stringPreferencesKey("alarm_sound_preset")
        val ALARM_VOLUME = floatPreferencesKey("alarm_volume")
        val VIBRATE_ON_ALARM = booleanPreferencesKey("vibrate_on_alarm")
        val STROBE_ON_ALARM = booleanPreferencesKey("strobe_on_alarm")
        val OAUTH_ACCESS_ENC = stringPreferencesKey("oauth_access_enc")
        val OAUTH_REFRESH_ENC = stringPreferencesKey("oauth_refresh_enc")
        val OAUTH_EXPIRES_AT = longPreferencesKey("oauth_expires_at")
        val OAUTH_EMAIL_ENC = stringPreferencesKey("oauth_email_enc")
        val RECIPIENT_EMAIL_ENC = stringPreferencesKey("recipient_email_enc")
        val LAST_EMAIL_STATUS = stringPreferencesKey("last_email_status")
        val LAST_EMAIL_SENT_AT = longPreferencesKey("last_email_sent_at")
        val AUTO_DELETE_DAYS = intPreferencesKey("auto_delete_days")
        val PENDING_PKCE_VERIFIER_ENC = stringPreferencesKey("pending_pkce_verifier_enc")
        val PENDING_PKCE_STATE_ENC = stringPreferencesKey("pending_pkce_state_enc")
        val PIN_VERIFY_FAILURES = intPreferencesKey("pin_verify_failures")
        val PIN_COOLDOWN_UNTIL = longPreferencesKey("pin_cooldown_until")
    }

    val settingsFlow: Flow<SentinelSettings> = context.sentinelDataStore.data.map { prefs ->
        val pinHash = prefs[Keys.PIN_HASH_ENC]
        val connectedEmail = prefs[Keys.OAUTH_EMAIL_ENC]?.let { cryptoManager.decrypt(it) }
        val recipientEmail = prefs[Keys.RECIPIENT_EMAIL_ENC]?.let { cryptoManager.decrypt(it) }
            ?: connectedEmail
            ?: ""
        val presetName = prefs[Keys.ALARM_SOUND_PRESET]
        val preset = AlarmSoundPreset.entries.firstOrNull { it.name == presetName }
            ?: AlarmSoundPreset.TACTICAL_SIREN

        SentinelSettings(
            isPinConfigured = !pinHash.isNullOrBlank(),
            isIntruderCaptureEnabled = prefs[Keys.INTRUDER_CAPTURE_ENABLED] ?: false,
            isAlarmEnabled = prefs[Keys.ALARM_ENABLED] ?: true,
            isAlarmActive = prefs[Keys.ALARM_ACTIVE] ?: false,
            isBackgroundProtectionEnabled = prefs[Keys.BACKGROUND_PROTECTION_ENABLED] ?: true,
            consentCameraCapture = prefs[Keys.CONSENT_CAMERA] ?: false,
            consentEmailDispatch = prefs[Keys.CONSENT_EMAIL] ?: false,
            consentLocationReporting = prefs[Keys.CONSENT_LOCATION] ?: false,
            failedAttemptThreshold = (prefs[Keys.FAILED_THRESHOLD] ?: 1).coerceIn(1, 5),
            currentFailedStreak = prefs[Keys.FAILED_STREAK] ?: 0,
            alarmSoundPreset = preset,
            alarmVolumeFraction = (prefs[Keys.ALARM_VOLUME] ?: 0.9f).coerceIn(0.1f, 1.0f),
            vibrateOnAlarm = prefs[Keys.VIBRATE_ON_ALARM] ?: true,
            strobeScreenOnAlarm = prefs[Keys.STROBE_ON_ALARM] ?: true,
            connectedGmailAddress = connectedEmail,
            recipientEmailAddress = recipientEmail,
            hasOAuthToken = !prefs[Keys.OAUTH_ACCESS_ENC].isNullOrBlank(),
            lastEmailDeliveryStatus = prefs[Keys.LAST_EMAIL_STATUS] ?: "Not sent yet",
            lastEmailSentAtMillis = prefs[Keys.LAST_EMAIL_SENT_AT],
            autoDeletePhotosDays = prefs[Keys.AUTO_DELETE_DAYS] ?: 30,
            pinVerifyFailures = prefs[Keys.PIN_VERIFY_FAILURES] ?: 0,
            pinCooldownUntilMillis = prefs[Keys.PIN_COOLDOWN_UNTIL] ?: 0L
        )
    }

    suspend fun getSnapshot(): SentinelSettings = settingsFlow.first()

    suspend fun saveSecurityPin(pin: String) {
        val (hash, salt) = cryptoManager.hashPin(pin)
        val encHash = cryptoManager.encrypt(hash)
        val encSalt = cryptoManager.encrypt(salt)
        context.sentinelDataStore.edit { prefs ->
            prefs[Keys.PIN_HASH_ENC] = encHash
            prefs[Keys.PIN_SALT_ENC] = encSalt
            prefs[Keys.PIN_VERIFY_FAILURES] = 0
            prefs[Keys.PIN_COOLDOWN_UNTIL] = 0L
        }
    }

    /**
     * Verifies the Security PIN while enforcing persistent brute-force cooldowns.
     */
    suspend fun verifySecurityPinWithLockout(pin: String): Pair<Boolean, Long> {
        val prefs = context.sentinelDataStore.data.first()
        val now = System.currentTimeMillis()
        val cooldownUntil = prefs[Keys.PIN_COOLDOWN_UNTIL] ?: 0L
        if (now < cooldownUntil) {
            return false to ((cooldownUntil - now + 999L) / 1000L)
        }

        val encHash = prefs[Keys.PIN_HASH_ENC] ?: return false to 0L
        val encSalt = prefs[Keys.PIN_SALT_ENC] ?: return false to 0L
        val hash = cryptoManager.decrypt(encHash)
        val salt = cryptoManager.decrypt(encSalt)
        val valid = cryptoManager.verifyPin(pin, hash, salt)

        if (valid) {
            context.sentinelDataStore.edit {
                it[Keys.PIN_VERIFY_FAILURES] = 0
                it[Keys.PIN_COOLDOWN_UNTIL] = 0L
            }
            return true to 0L
        }

        var newCooldownSec = 0L
        context.sentinelDataStore.edit { editPrefs ->
            val failures = (editPrefs[Keys.PIN_VERIFY_FAILURES] ?: 0) + 1
            if (failures >= 5) {
                val until = System.currentTimeMillis() + 30_000L
                editPrefs[Keys.PIN_VERIFY_FAILURES] = 0
                editPrefs[Keys.PIN_COOLDOWN_UNTIL] = until
                newCooldownSec = 30L
            } else {
                editPrefs[Keys.PIN_VERIFY_FAILURES] = failures
            }
        }
        return false to newCooldownSec
    }

    suspend fun setIntruderCaptureEnabled(enabled: Boolean) {
        context.sentinelDataStore.edit { it[Keys.INTRUDER_CAPTURE_ENABLED] = enabled }
    }

    suspend fun setAlarmEnabled(enabled: Boolean) {
        context.sentinelDataStore.edit { it[Keys.ALARM_ENABLED] = enabled }
    }

    suspend fun setAlarmActive(active: Boolean) {
        context.sentinelDataStore.edit { it[Keys.ALARM_ACTIVE] = active }
    }

    suspend fun setBackgroundProtectionEnabled(enabled: Boolean) {
        context.sentinelDataStore.edit { it[Keys.BACKGROUND_PROTECTION_ENABLED] = enabled }
    }

    suspend fun recordEmailDeliveryStatus(statusText: String, sentAtMillis: Long? = null) {
        context.sentinelDataStore.edit { prefs ->
            prefs[Keys.LAST_EMAIL_STATUS] = statusText
            if (sentAtMillis != null) {
                prefs[Keys.LAST_EMAIL_SENT_AT] = sentAtMillis
            }
        }
    }

    suspend fun setCameraConsent(granted: Boolean) {
        context.sentinelDataStore.edit {
            it[Keys.CONSENT_CAMERA] = granted
            if (!granted) {
                it[Keys.INTRUDER_CAPTURE_ENABLED] = false
            }
        }
    }

    suspend fun setEmailConsent(granted: Boolean) {
        context.sentinelDataStore.edit { it[Keys.CONSENT_EMAIL] = granted }
    }

    suspend fun setLocationConsent(granted: Boolean) {
        context.sentinelDataStore.edit { it[Keys.CONSENT_LOCATION] = granted }
    }

    suspend fun setFailedAttemptThreshold(threshold: Int) {
        context.sentinelDataStore.edit { it[Keys.FAILED_THRESHOLD] = threshold.coerceIn(1, 5) }
    }

    suspend fun incrementFailedStreak(): Int {
        var next = 0
        context.sentinelDataStore.edit { prefs ->
            next = (prefs[Keys.FAILED_STREAK] ?: 0) + 1
            prefs[Keys.FAILED_STREAK] = next
        }
        return next
    }

    suspend fun resetFailedStreak() {
        context.sentinelDataStore.edit { it[Keys.FAILED_STREAK] = 0 }
    }

    suspend fun updateAlarmConfig(
        preset: AlarmSoundPreset,
        volumeFraction: Float,
        vibrate: Boolean,
        strobe: Boolean
    ) {
        context.sentinelDataStore.edit { prefs ->
            prefs[Keys.ALARM_SOUND_PRESET] = preset.name
            prefs[Keys.ALARM_VOLUME] = volumeFraction.coerceIn(0.1f, 1.0f)
            prefs[Keys.VIBRATE_ON_ALARM] = vibrate
            prefs[Keys.STROBE_ON_ALARM] = strobe
        }
    }

    suspend fun setAutoDeletePhotosDays(days: Int) {
        context.sentinelDataStore.edit { it[Keys.AUTO_DELETE_DAYS] = days }
    }

    suspend fun setRecipientEmail(email: String) {
        context.sentinelDataStore.edit { prefs ->
            if (email.isBlank()) {
                prefs.remove(Keys.RECIPIENT_EMAIL_ENC)
            } else {
                prefs[Keys.RECIPIENT_EMAIL_ENC] = cryptoManager.encrypt(email.trim())
            }
        }
    }

    suspend fun savePendingPkce(verifier: String, state: String) {
        context.sentinelDataStore.edit { prefs ->
            prefs[Keys.PENDING_PKCE_VERIFIER_ENC] = cryptoManager.encrypt(verifier)
            prefs[Keys.PENDING_PKCE_STATE_ENC] = cryptoManager.encrypt(state)
        }
    }

    suspend fun consumePendingPkce(): Pair<String, String>? {
        val prefs = context.sentinelDataStore.data.first()
        val verifier = prefs[Keys.PENDING_PKCE_VERIFIER_ENC]?.let { cryptoManager.decrypt(it) }
        val state = prefs[Keys.PENDING_PKCE_STATE_ENC]?.let { cryptoManager.decrypt(it) }
        context.sentinelDataStore.edit {
            it.remove(Keys.PENDING_PKCE_VERIFIER_ENC)
            it.remove(Keys.PENDING_PKCE_STATE_ENC)
        }
        return if (verifier != null && state != null) verifier to state else null
    }

    suspend fun saveOAuthSession(session: EncryptedOAuthSession) {
        context.sentinelDataStore.edit { prefs ->
            prefs[Keys.OAUTH_ACCESS_ENC] = cryptoManager.encrypt(session.accessToken)
            if (!session.refreshToken.isNullOrBlank()) {
                prefs[Keys.OAUTH_REFRESH_ENC] = cryptoManager.encrypt(session.refreshToken)
            }
            prefs[Keys.OAUTH_EXPIRES_AT] = session.expiresAtMillis
            prefs[Keys.OAUTH_EMAIL_ENC] = cryptoManager.encrypt(session.emailAddress)
            if (prefs[Keys.RECIPIENT_EMAIL_ENC].isNullOrBlank()) {
                prefs[Keys.RECIPIENT_EMAIL_ENC] = cryptoManager.encrypt(session.emailAddress)
            }
        }
    }

    suspend fun getOAuthSession(): EncryptedOAuthSession? {
        val prefs = context.sentinelDataStore.data.first()
        val access = prefs[Keys.OAUTH_ACCESS_ENC]?.let { cryptoManager.decrypt(it) } ?: return null
        val refresh = prefs[Keys.OAUTH_REFRESH_ENC]?.let { cryptoManager.decrypt(it) }
        val expires = prefs[Keys.OAUTH_EXPIRES_AT] ?: 0L
        val email = prefs[Keys.OAUTH_EMAIL_ENC]?.let { cryptoManager.decrypt(it) } ?: ""
        return EncryptedOAuthSession(
            accessToken = access,
            refreshToken = refresh,
            expiresAtMillis = expires,
            emailAddress = email
        )
    }

    suspend fun clearOAuthSession() {
        context.sentinelDataStore.edit { prefs ->
            prefs.remove(Keys.OAUTH_ACCESS_ENC)
            prefs.remove(Keys.OAUTH_REFRESH_ENC)
            prefs.remove(Keys.OAUTH_EXPIRES_AT)
            prefs.remove(Keys.OAUTH_EMAIL_ENC)
        }
    }
}
