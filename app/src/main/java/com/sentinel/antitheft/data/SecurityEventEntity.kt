package com.sentinel.antitheft.data

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class SecurityEventType {
    WRONG_PASSWORD,
    INTRUDER_PHOTO_CAPTURED,
    CAMERA_BLOCKED,
    EMAIL_SENT,
    EMAIL_FAILED,
    ALARM_TRIGGERED,
    ALARM_DISARMED,
    DEVICE_ADMIN_ENABLED,
    DEVICE_ADMIN_DISABLED,
    PIN_UPDATED,
    GMAIL_CONNECTED,
    GMAIL_DISCONNECTED,
    DIAGNOSTIC_TEST
}

enum class EventSeverity {
    CRITICAL,
    WARNING,
    VERIFIED,
    INFO
}

@Entity(tableName = "security_events")
data class SecurityEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val timestampMillis: Long = System.currentTimeMillis(),
    val eventType: String,
    val severity: String,
    val title: String,
    val description: String,
    val photoPath: String? = null,
    val emailRecipient: String? = null,
    val locationSummary: String? = null
)
