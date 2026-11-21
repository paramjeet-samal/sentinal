package com.sentinel.antitheft.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SecurityEventDao {
    @Query("SELECT * FROM security_events ORDER BY timestampMillis DESC")
    fun observeAllEvents(): Flow<List<SecurityEventEntity>>

    @Query("SELECT * FROM security_events ORDER BY timestampMillis DESC LIMIT :limit")
    fun observeRecentEvents(limit: Int): Flow<List<SecurityEventEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEvent(event: SecurityEventEntity): Long

    @Query("UPDATE security_events SET locationSummary = :locationSummary WHERE id = :eventId")
    suspend fun updateEventLocation(eventId: Long, locationSummary: String)

    @Query("DELETE FROM security_events WHERE id = :eventId")
    suspend fun deleteEventById(eventId: Long)

    @Query("DELETE FROM security_events")
    suspend fun clearAllEvents()
}
