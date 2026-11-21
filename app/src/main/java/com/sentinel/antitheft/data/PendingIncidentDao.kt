package com.sentinel.antitheft.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PendingIncidentDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(incident: PendingIncidentEntity)

    @Query("SELECT * FROM pending_incidents WHERE incidentId = :incidentId LIMIT 1")
    suspend fun getById(incidentId: String): PendingIncidentEntity?

    @Query(
        """
        SELECT * FROM pending_incidents
        WHERE emailStatus IN ('PENDING', 'QUEUED', 'SENDING')
        ORDER BY createdAtMillis ASC
        """
    )
    suspend fun getUnfinishedEmailIncidents(): List<PendingIncidentEntity>

    @Query(
        """
        SELECT COUNT(*) FROM pending_incidents
        WHERE emailStatus IN ('PENDING', 'QUEUED', 'SENDING')
        """
    )
    fun observePendingEmailCount(): Flow<Int>

    @Query(
        """
        SELECT photoPath FROM pending_incidents
        WHERE photoPath IS NOT NULL AND emailStatus IN ('PENDING', 'QUEUED', 'SENDING')
        """
    )
    suspend fun getProtectedPendingPhotoPaths(): List<String>

    @Query(
        """
        UPDATE pending_incidents
        SET latitude = :latitude,
            longitude = :longitude,
            accuracyMeters = :accuracyMeters,
            locationTimestampMillis = :locationTimestampMillis,
            locationStatusText = :locationStatusText,
            updatedAtMillis = :updatedAtMillis
        WHERE incidentId = :incidentId
        """
    )
    suspend fun updateLocation(
        incidentId: String,
        latitude: Double?,
        longitude: Double?,
        accuracyMeters: Float?,
        locationTimestampMillis: Long?,
        locationStatusText: String,
        updatedAtMillis: Long = System.currentTimeMillis()
    )

    @Query(
        """
        UPDATE pending_incidents
        SET photoPath = :photoPath,
            cameraStatusNote = :cameraStatusNote,
            processingState = :processingState,
            updatedAtMillis = :updatedAtMillis
        WHERE incidentId = :incidentId
        """
    )
    suspend fun updateCaptureResult(
        incidentId: String,
        photoPath: String?,
        cameraStatusNote: String,
        processingState: String,
        updatedAtMillis: Long = System.currentTimeMillis()
    )

    @Query(
        """
        UPDATE pending_incidents
        SET emailStatus = :emailStatus,
            processingState = :processingState,
            emailError = :emailError,
            emailAttemptCount = :attemptCount,
            emailSentAtMillis = :sentAtMillis,
            updatedAtMillis = :updatedAtMillis
        WHERE incidentId = :incidentId
        """
    )
    suspend fun updateEmailDelivery(
        incidentId: String,
        emailStatus: String,
        processingState: String,
        emailError: String?,
        attemptCount: Int,
        sentAtMillis: Long?,
        updatedAtMillis: Long = System.currentTimeMillis()
    )

    @Query("DELETE FROM pending_incidents WHERE createdAtMillis < :cutoffMillis AND emailStatus IN ('SENT', 'SKIPPED', 'FAILED')")
    suspend fun pruneCompletedBefore(cutoffMillis: Long)
}
