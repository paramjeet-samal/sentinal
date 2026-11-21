package com.sentinel.antitheft.data

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class IncidentProcessingState {
    DETECTED,
    ALARM_ACTIVE,
    CAPTURE_PENDING,
    READY_FOR_EMAIL,
    COMPLETED,
    FAILED
}

enum class EmailDeliveryStatus {
    PENDING,
    QUEUED,
    SENDING,
    SENT,
    SKIPPED,
    FAILED
}

/**
 * Durable Room record tracking each qualifying lock-screen security incident across
 * Recent Apps dismissal, process recreation, offline periods, and device reboots.
 */
@Entity(tableName = "pending_incidents")
data class PendingIncidentEntity(
    @PrimaryKey val incidentId: String,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val failedAttempts: Int = 1,
    val deviceManufacturer: String = "",
    val deviceModel: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val accuracyMeters: Float? = null,
    val locationTimestampMillis: Long? = null,
    val locationStatusText: String = "Location pending",
    val photoPath: String? = null,
    val cameraStatusNote: String = "Camera capture not attempted.",
    val alarmStatusText: String = "Standby",
    val processingState: String = IncidentProcessingState.DETECTED.name,
    val emailStatus: String = EmailDeliveryStatus.PENDING.name,
    val emailError: String? = null,
    val emailAttemptCount: Int = 0,
    val emailSentAtMillis: Long? = null,
    val isTest: Boolean = false,
    val updatedAtMillis: Long = System.currentTimeMillis()
)
