package com.sentinel.antitheft.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [SecurityEventEntity::class, PendingIncidentEntity::class],
    version = 3,
    exportSchema = false
)
abstract class SentinelDatabase : RoomDatabase() {
    abstract fun securityEventDao(): SecurityEventDao
    abstract fun pendingIncidentDao(): PendingIncidentDao

    companion object {
        @Volatile
        private var INSTANCE: SentinelDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE security_events ADD COLUMN locationSummary TEXT")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `pending_incidents` (
                        `incidentId` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        `failedAttempts` INTEGER NOT NULL,
                        `deviceManufacturer` TEXT NOT NULL,
                        `deviceModel` TEXT NOT NULL,
                        `latitude` REAL,
                        `longitude` REAL,
                        `accuracyMeters` REAL,
                        `locationTimestampMillis` INTEGER,
                        `locationStatusText` TEXT NOT NULL,
                        `photoPath` TEXT,
                        `cameraStatusNote` TEXT NOT NULL,
                        `alarmStatusText` TEXT NOT NULL,
                        `processingState` TEXT NOT NULL,
                        `emailStatus` TEXT NOT NULL,
                        `emailError` TEXT,
                        `emailAttemptCount` INTEGER NOT NULL,
                        `emailSentAtMillis` INTEGER,
                        `isTest` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`incidentId`)
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): SentinelDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    SentinelDatabase::class.java,
                    "sentinel_security.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
