package com.sentinel.antitheft

import android.app.NotificationManager
import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Process
import androidx.core.app.NotificationCompat
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.ExistingWorkPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.sentinel.antitheft.auth.GmailApiClient
import com.sentinel.antitheft.auth.GmailOAuthManager
import com.sentinel.antitheft.auth.IncidentEmailPayload
import com.sentinel.antitheft.auth.IntruderEmailWorker
import com.sentinel.antitheft.auth.PhotoValidationResult
import com.sentinel.antitheft.data.EmailDeliveryStatus
import com.sentinel.antitheft.data.EventSeverity
import com.sentinel.antitheft.data.IncidentLocationProvider
import com.sentinel.antitheft.data.IncidentLocationResult
import com.sentinel.antitheft.data.IncidentProcessingState
import com.sentinel.antitheft.data.PendingIncidentEntity
import com.sentinel.antitheft.data.SecurityEventEntity
import com.sentinel.antitheft.data.SecurityEventType
import com.sentinel.antitheft.data.SentinelDatabase
import com.sentinel.antitheft.security.CryptoManager
import com.sentinel.antitheft.security.SentinelAlarmService
import com.sentinel.antitheft.security.SentinelDeviceAdminReceiver
import com.sentinel.antitheft.security.SentinelProtectionService
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `application id and app name match SENTINEL and com_sentinel_antitheft`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("com.sentinel.antitheft", BuildConfig.APPLICATION_ID)
        assertEquals("com.sentinel.antitheft", context.packageName)
        assertEquals("SENTINEL", context.getString(R.string.app_name))
    }

    @Test
    fun `notification channels register protection channel, silent alarm FGS channel, and audible fallback channel`() {
        val app = ApplicationProvider.getApplicationContext<SentinelApplication>()
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val protectionChannel = nm.getNotificationChannel(SentinelApplication.PROTECTION_CHANNEL_ID)
        val fgsChannel = nm.getNotificationChannel(SentinelApplication.ALARM_CHANNEL_ID)
        val fallbackChannel = nm.getNotificationChannel(SentinelApplication.ALARM_FALLBACK_CHANNEL_ID)

        assertNotNull(protectionChannel)
        assertEquals(NotificationManager.IMPORTANCE_LOW, protectionChannel?.importance)
        assertNull(protectionChannel?.sound)

        assertNotNull(fgsChannel)
        assertNull(fgsChannel?.sound)

        assertNotNull(fallbackChannel)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, fallbackChannel?.importance)
        assertNotNull(fallbackChannel?.sound)

        val protectionNotification = SentinelProtectionService.buildProtectionNotification(app)
        assertEquals(
            SentinelApplication.PROTECTION_CHANNEL_ID,
            NotificationCompat.getChannelId(protectionNotification)
        )

        val fallbackNotification = SentinelAlarmService.buildAlarmNotification(
            context = app,
            triggerCapture = false,
            failedAttempts = 1,
            alarmTriggered = true,
            useAudibleFallbackChannel = true,
            incidentId = "inc_test_1"
        )
        assertEquals(
            SentinelApplication.ALARM_FALLBACK_CHANNEL_ID,
            NotificationCompat.getChannelId(fallbackNotification)
        )
    }

    @Test
    fun `security event dao inserts and observes events with location summary in descending order`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, SentinelDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.securityEventDao()
            dao.insertEvent(
                SecurityEventEntity(
                    timestampMillis = 1000L,
                    eventType = SecurityEventType.WRONG_PASSWORD.name,
                    severity = EventSeverity.CRITICAL.name,
                    title = "Failed Unlock #1",
                    description = "Incorrect PIN entered.",
                    locationSummary = "37.422000, -122.084000 (±12.0m) [Live Fused Fix]"
                )
            )
            dao.insertEvent(
                SecurityEventEntity(
                    timestampMillis = 2000L,
                    eventType = SecurityEventType.ALARM_DISARMED.name,
                    severity = EventSeverity.VERIFIED.name,
                    title = "Alarm Disarmed",
                    description = "Verified PIN entered."
                )
            )

            val events = dao.observeAllEvents().first()
            assertEquals(2, events.size)
            assertEquals("Alarm Disarmed", events.first().title)
            assertEquals(
                "37.422000, -122.084000 (±12.0m) [Live Fused Fix]",
                events.last().locationSummary
            )
            assertTrue(events.last().timestampMillis < events.first().timestampMillis)
        } finally {
            db.close()
        }
    }

    @Test
    fun `pending incident dao persists incident lifecycle, protects pending photos, and marks sent`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, SentinelDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.pendingIncidentDao()
            val id = "inc_durable_1"
            dao.upsert(
                PendingIncidentEntity(
                    incidentId = id,
                    createdAtMillis = 1_700_000_000_000L,
                    failedAttempts = 2,
                    deviceManufacturer = "Google",
                    deviceModel = "Pixel",
                    alarmStatusText = "Triggered (Tactical Siren at 90%)",
                    processingState = IncidentProcessingState.ALARM_ACTIVE.name,
                    emailStatus = EmailDeliveryStatus.QUEUED.name
                )
            )

            dao.updateLocation(
                incidentId = id,
                latitude = 37.421998,
                longitude = -122.084000,
                accuracyMeters = 12.5f,
                locationTimestampMillis = 1_700_000_000_000L,
                locationStatusText = "Last known cached location"
            )
            dao.updateCaptureResult(
                incidentId = id,
                photoPath = "/tmp/intruder_test.jpg",
                cameraStatusNote = "Front camera photo captured and attached.",
                processingState = IncidentProcessingState.READY_FOR_EMAIL.name
            )

            val unfinished = dao.getUnfinishedEmailIncidents()
            assertEquals(1, unfinished.size)
            assertEquals(37.421998, unfinished.first().latitude!!, 0.0001)
            assertEquals("/tmp/intruder_test.jpg", unfinished.first().photoPath)
            assertEquals(1, dao.observePendingEmailCount().first())
            assertEquals(listOf("/tmp/intruder_test.jpg"), dao.getProtectedPendingPhotoPaths())

            dao.updateEmailDelivery(
                incidentId = id,
                emailStatus = EmailDeliveryStatus.SENT.name,
                processingState = IncidentProcessingState.COMPLETED.name,
                emailError = null,
                attemptCount = 1,
                sentAtMillis = 1_700_000_050_000L
            )
            assertEquals(0, dao.getUnfinishedEmailIncidents().size)
            assertEquals(0, dao.observePendingEmailCount().first())
            assertTrue(dao.getProtectedPendingPhotoPaths().isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun `pbkdf2 pin hashing verifies matching pin and rejects wrong pin`() {
        val crypto = CryptoManager()
        val (hash, salt) = crypto.hashPin("4829")
        assertTrue(crypto.verifyPin("4829", hash, salt))
        assertFalse(crypto.verifyPin("0000", hash, salt))
    }

    @Test
    fun `gmail oauth redirect uri uses sentinel package single-slash scheme`() {
        assertEquals("com.sentinel.antitheft:/oauth2redirect", GmailOAuthManager.REDIRECT_URI)
    }

    @Test
    fun `incident location available formats google maps url and detailed email block`() {
        val location = IncidentLocationResult.Available(
            latitude = 37.421998,
            longitude = -122.084000,
            accuracyMeters = 14.5f,
            locationTimestampMillis = 1_700_000_000_000L,
            isLastKnownFallback = false
        )
        assertEquals("https://maps.google.com/?q=37.421998,-122.084000", location.googleMapsUrl)
        val block = location.toDetailedEmailBlock()
        assertTrue(block.contains("Latitude: 37.421998"))
        assertTrue(block.contains("Longitude: -122.084000"))
        assertTrue(block.contains("Accuracy: ±14.5 meters"))
        assertTrue(block.contains("https://maps.google.com/?q=37.421998,-122.084000"))
    }

    @Test
    fun `incident location provider reports unavailable cleanly when permission missing`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val provider = IncidentLocationProvider(context)
        assertFalse(provider.hasForegroundLocationPermission())
        val result = provider.fetchIncidentLocation(isAppInForeground = true)
        assertTrue(result is IncidentLocationResult.Unavailable)
        val unavailable = result as IncidentLocationResult.Unavailable
        assertTrue(unavailable.reason.contains("permission", ignoreCase = true))
    }

    @Test
    fun `gmail api client formats structured incident body with GPS coordinates, maps link, device info, and alarm status`() {
        val client = GmailApiClient()
        val payload = IncidentEmailPayload(
            timestampMillis = 1_700_000_000_000L,
            failedAttempts = 3,
            deviceManufacturer = "Samsung",
            deviceModel = "Galaxy S24",
            latitude = 37.421998,
            longitude = -122.084000,
            accuracyMeters = 14.5f,
            locationTimestampMillis = 1_700_000_000_000L,
            locationStatusText = "Last known cached location",
            photoFilePath = null,
            cameraStatusNote = "Front camera blocked by background restriction.",
            alarmStatusText = "Triggered (Tactical Siren at 90%)",
            processingStatusText = "READY_FOR_EMAIL (delivery attempt #1)",
            isTestMessage = false
        )
        val body = client.buildEmailBody(
            formattedDateTime = "2026-11-18 10:15:00 UTC",
            payload = payload
        )
        assertEquals("SENTINEL - Security Alert", GmailApiClient.INCIDENT_SUBJECT)
        assertTrue(body.contains("Incident Date & Time: 2026-11-18 10:15:00 UTC"))
        assertTrue(body.contains("Failed Unlock Attempts: 3"))
        assertTrue(body.contains("Device Manufacturer: Samsung"))
        assertTrue(body.contains("Device Model: Galaxy S24"))
        assertTrue(body.contains("Alarm Status: Triggered (Tactical Siren at 90%)"))
        assertTrue(body.contains("Photo Attachment Status: Front camera blocked by background restriction."))
        assertTrue(body.contains("GPS Coordinates: 37.421998, -122.084000"))
        assertTrue(body.contains("Google Maps Link: https://maps.google.com/?q=37.421998,-122.084000"))
        assertTrue(body.contains("GPS Accuracy: ±14.5 meters"))
    }

    @Test
    fun `gmail api client validates jpeg attachments and rejects missing or corrupted files without crashing`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val client = GmailApiClient()

        // Missing file
        val missingRes = client.validateJpegAttachment(File(context.cacheDir, "does_not_exist.jpg").absolutePath)
        assertTrue(missingRes is PhotoValidationResult.InvalidOrMissing)

        // Corrupted non-JPEG bytes
        val badFile = File(context.cacheDir, "corrupted.jpg").apply {
            writeBytes(byteArrayOf(0x00, 0x01, 0x02, 0x03, 0x04))
        }
        try {
            val badRes = client.validateJpegAttachment(badFile.absolutePath)
            assertTrue(badRes is PhotoValidationResult.InvalidOrMissing)
            assertTrue((badRes as PhotoValidationResult.InvalidOrMissing).reason.contains("JPEG", ignoreCase = true))
        } finally {
            badFile.delete()
        }

        // Valid JPEG file
        val goodFile = File(context.cacheDir, "valid_test.jpg")
        try {
            val bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
            FileOutputStream(goodFile).use { fos ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 90, fos)
            }
            val goodRes = client.validateJpegAttachment(goodFile.absolutePath)
            assertTrue(goodRes is PhotoValidationResult.ValidJpeg)
            val valid = goodRes as PhotoValidationResult.ValidJpeg
            assertTrue(valid.bytes > 4L)
        } finally {
            goodFile.delete()
        }
    }

    @Test
    fun `device admin receiver logs failed attempt once on API 36, persists Room incident, and triggers alarm without duplicate counting`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<SentinelApplication>()
        if (!WorkManager.isInitialized()) {
            WorkManager.initialize(app, Configuration.Builder().build())
        }

        app.container.eventDao.clearAllEvents()
        app.container.settingsStore.resetFailedStreak()
        app.container.settingsStore.setAlarmEnabled(true)
        app.container.settingsStore.setAlarmActive(false)
        app.container.settingsStore.setFailedAttemptThreshold(1)
        app.container.settingsStore.setCameraConsent(true)
        app.container.settingsStore.setIntruderCaptureEnabled(true)
        app.container.settingsStore.setEmailConsent(false)

        val receiver = SentinelDeviceAdminReceiver()
        val failedIntent = Intent(DeviceAdminReceiver.ACTION_PASSWORD_FAILED).apply {
            putExtra(Intent.EXTRA_USER, Process.myUserHandle())
        }
        receiver.onReceive(app, failedIntent)

        // Wait up to 3s for receiver coroutine to finish Room writes
        var events = emptyList<SecurityEventEntity>()
        repeat(30) {
            events = app.container.eventDao.observeAllEvents().first()
            if (events.any { it.eventType == SecurityEventType.WRONG_PASSWORD.name } &&
                events.any { it.eventType == SecurityEventType.ALARM_TRIGGERED.name }
            ) {
                return@repeat
            }
            delay(100)
        }

        val wrongEvents = events.filter { it.eventType == SecurityEventType.WRONG_PASSWORD.name }
        assertEquals(1, wrongEvents.size)
        assertEquals(1, app.container.settingsStore.getSnapshot().currentFailedStreak)
        assertTrue(app.container.settingsStore.getSnapshot().isAlarmActive)
        assertEquals(1, events.count { it.eventType == SecurityEventType.ALARM_TRIGGERED.name })

        // Verify ACTION_PASSWORD_SUCCEEDED resets streak cleanly
        val okIntent = Intent(DeviceAdminReceiver.ACTION_PASSWORD_SUCCEEDED)
        receiver.onReceive(app, okIntent)
        repeat(20) {
            if (app.container.settingsStore.getSnapshot().currentFailedStreak == 0) return@repeat
            delay(100)
        }
        assertEquals(0, app.container.settingsStore.getSnapshot().currentFailedStreak)
    }

    @Test
    fun `email worker enqueueForIncident uses unique work name so foreground capture replaces delayed fallback without duplicates`() {
        val app = ApplicationProvider.getApplicationContext<SentinelApplication>()
        if (!WorkManager.isInitialized()) {
            WorkManager.initialize(app, Configuration.Builder().build())
        }
        val wm = WorkManager.getInstance(app)
        wm.cancelAllWork().result.get()

        val incidentId = "inc_999999"
        val workName = IntruderEmailWorker.uniqueWorkNameForIncident(incidentId)

        IntruderEmailWorker.enqueueForIncident(
            context = app,
            incidentId = incidentId,
            initialDelaySeconds = 15L,
            policy = ExistingWorkPolicy.REPLACE
        )
        val fallbackInfos = wm.getWorkInfosForUniqueWork(workName).get()
        assertEquals(1, fallbackInfos.size)
        assertEquals(WorkInfo.State.ENQUEUED, fallbackInfos.first().state)

        // Simulate AlarmLockActivity finishing capture and replacing delayed job with immediate delivery
        IntruderEmailWorker.enqueueForIncident(
            context = app,
            incidentId = incidentId,
            initialDelaySeconds = 0L,
            policy = ExistingWorkPolicy.REPLACE
        )
        val replacedInfos = wm.getWorkInfosForUniqueWork(workName).get()
        assertEquals(1, replacedInfos.size)
    }

    @Test
    @Config(sdk = [24])
    fun `device admin receiver handles API 24 failed unlock broadcast without duplicate counting`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<SentinelApplication>()
        app.container.eventDao.clearAllEvents()
        app.container.settingsStore.resetFailedStreak()
        app.container.settingsStore.setAlarmEnabled(false)
        app.container.settingsStore.setEmailConsent(false)
        app.container.settingsStore.setCameraConsent(false)

        val receiver = SentinelDeviceAdminReceiver()
        val failedIntent = Intent(DeviceAdminReceiver.ACTION_PASSWORD_FAILED)
        receiver.onReceive(app, failedIntent)

        var events = emptyList<SecurityEventEntity>()
        repeat(30) {
            events = app.container.eventDao.observeAllEvents().first()
            if (events.any { it.eventType == SecurityEventType.WRONG_PASSWORD.name }) return@repeat
            delay(100)
        }

        val wrongEvents = events.filter { it.eventType == SecurityEventType.WRONG_PASSWORD.name }
        assertEquals(1, wrongEvents.size)
        assertEquals(1, app.container.settingsStore.getSnapshot().currentFailedStreak)
    }

    @Test
    fun `device admin receiver handles API 36 broadcast even when EXTRA_USER is omitted without duplicate counting`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<SentinelApplication>()
        app.container.eventDao.clearAllEvents()
        app.container.settingsStore.resetFailedStreak()
        app.container.settingsStore.setAlarmEnabled(false)
        app.container.settingsStore.setEmailConsent(false)
        app.container.settingsStore.setCameraConsent(false)

        val receiver = SentinelDeviceAdminReceiver()
        val failedIntent = Intent(DeviceAdminReceiver.ACTION_PASSWORD_FAILED)
        receiver.onReceive(app, failedIntent)

        var events = emptyList<SecurityEventEntity>()
        repeat(30) {
            events = app.container.eventDao.observeAllEvents().first()
            if (events.any { it.eventType == SecurityEventType.WRONG_PASSWORD.name }) return@repeat
            delay(100)
        }

        val wrongEvents = events.filter { it.eventType == SecurityEventType.WRONG_PASSWORD.name }
        assertEquals(1, wrongEvents.size)
        assertEquals(1, app.container.settingsStore.getSnapshot().currentFailedStreak)
    }
}
