package com.sentinel.antitheft.auth

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.sentinel.antitheft.SentinelApplication
import com.sentinel.antitheft.data.EmailDeliveryStatus
import com.sentinel.antitheft.data.EventSeverity
import com.sentinel.antitheft.data.IncidentProcessingState
import com.sentinel.antitheft.data.SecurityEventEntity
import com.sentinel.antitheft.data.SecurityEventType
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.TimeUnit

/**
 * Reliable WorkManager job that delivers persisted Room security incidents via Gmail OAuth 2.0.
 *
 * - Reads durable incident records from Room (`pending_incidents`) so alerts survive Recent Apps
 *   removal, process recreation, offline periods, and device reboots.
 * - Prevents duplicate email delivery via unique work names + Room `SENT` state + in-process mutex.
 * - Retries temporary network/rate-limit/5xx failures using exponential backoff.
 * - Never deletes the original incident photo before successful processing.
 */
class IntruderEmailWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = sendMutex.withLock {
        val app = applicationContext as? SentinelApplication ?: return Result.failure()
        val incidentId = inputData.getString(KEY_INCIDENT_ID)
        if (incidentId.isNullOrBlank()) {
            Log.e(TAG, "IntruderEmailWorker invoked without KEY_INCIDENT_ID; aborting.")
            return Result.failure()
        }

        val pendingDao = app.container.pendingIncidentDao
        val incident = pendingDao.getById(incidentId)
        if (incident == null) {
            Log.w(TAG, "Pending incident $incidentId not found in Room; skipping.")
            return Result.success()
        }

        // Duplicate prevention guard: never re-send an already delivered incident
        if (incident.emailStatus == EmailDeliveryStatus.SENT.name) {
            Log.i(TAG, "Duplicate email prevented: incident $incidentId already marked SENT.")
            return Result.success()
        }

        val settings = app.container.settingsStore.getSnapshot()
        val nextAttempt = incident.emailAttemptCount + 1

        // Enforce owner's explicit consent before any outbound upload
        if (!settings.consentEmailDispatch) {
            val reason = "Owner email dispatch consent is disabled."
            Log.w(TAG, "Incident $incidentId skipped: $reason")
            pendingDao.updateEmailDelivery(
                incidentId = incidentId,
                emailStatus = EmailDeliveryStatus.SKIPPED.name,
                processingState = IncidentProcessingState.COMPLETED.name,
                emailError = reason,
                attemptCount = nextAttempt,
                sentAtMillis = null
            )
            app.container.settingsStore.recordEmailDeliveryStatus("Skipped (email consent disabled)")
            app.container.eventDao.insertEvent(
                SecurityEventEntity(
                    eventType = SecurityEventType.EMAIL_FAILED.name,
                    severity = EventSeverity.WARNING.name,
                    title = "Email Alert Skipped (No Consent)",
                    description = "Intruder alert email was blocked because owner email dispatch consent is disabled."
                )
            )
            return Result.failure()
        }

        val recipient = settings.recipientEmailAddress.trim()
        if (recipient.isEmpty() || !settings.hasOAuthToken) {
            val reason = "Gmail OAuth is not connected or recipient email is empty."
            Log.w(TAG, "Incident $incidentId not sent: $reason")
            pendingDao.updateEmailDelivery(
                incidentId = incidentId,
                emailStatus = EmailDeliveryStatus.FAILED.name,
                processingState = IncidentProcessingState.FAILED.name,
                emailError = reason,
                attemptCount = nextAttempt,
                sentAtMillis = null
            )
            app.container.settingsStore.recordEmailDeliveryStatus("Failed (Gmail not connected)")
            app.container.eventDao.insertEvent(
                SecurityEventEntity(
                    eventType = SecurityEventType.EMAIL_FAILED.name,
                    severity = EventSeverity.WARNING.name,
                    title = "Email Alert Not Sent (Gmail Unconfigured)",
                    description = "Connect Gmail via OAuth 2.0 in Settings or Setup to dispatch security emails."
                )
            )
            return Result.failure()
        }

        pendingDao.updateEmailDelivery(
            incidentId = incidentId,
            emailStatus = EmailDeliveryStatus.SENDING.name,
            processingState = IncidentProcessingState.READY_FOR_EMAIL.name,
            emailError = null,
            attemptCount = nextAttempt,
            sentAtMillis = null
        )
        app.container.settingsStore.recordEmailDeliveryStatus("Sending alert (attempt #$nextAttempt)...")

        // Enforce explicit camera consent even on queued/rebooted retries
        val authorizedPhotoPath = if (settings.consentCameraCapture) incident.photoPath else null
        val effectiveCameraNote = if (!settings.consentCameraCapture && incident.photoPath != null) {
            "Photo attachment omitted because camera capture consent is disabled."
        } else {
            incident.cameraStatusNote
        }

        // Enforce explicit location consent even on queued/rebooted retries
        val hasLocationConsent = settings.consentLocationReporting
        val effectiveLocationSummary = if (hasLocationConsent && incident.latitude != null && incident.longitude != null) {
            String.format(
                java.util.Locale.US,
                "%.6f, %.6f (%s)",
                incident.latitude,
                incident.longitude,
                incident.locationStatusText
            )
        } else if (hasLocationConsent) {
            incident.locationStatusText
        } else {
            null
        }

        val tokenResult = app.container.oauthManager.getValidAccessToken()
        val (accessToken, senderEmail) = tokenResult.getOrElse { err ->
            val retryable = (err as? OAuthTokenException)?.isRetryable ?: false
            val errMsg = err.message ?: "Unable to obtain valid OAuth access token."
            if (retryable && runAttemptCount < MAX_RETRIES) {
                Log.w(TAG, "Temporary OAuth refresh error for $incidentId (attempt $runAttemptCount); scheduling retry: $errMsg")
                pendingDao.updateEmailDelivery(
                    incidentId = incidentId,
                    emailStatus = EmailDeliveryStatus.QUEUED.name,
                    processingState = IncidentProcessingState.READY_FOR_EMAIL.name,
                    emailError = errMsg,
                    attemptCount = nextAttempt,
                    sentAtMillis = null
                )
                app.container.settingsStore.recordEmailDeliveryStatus("Retrying after network error...")
                return Result.retry()
            }
            Log.e(TAG, "Permanent OAuth token failure for $incidentId: $errMsg")
            pendingDao.updateEmailDelivery(
                incidentId = incidentId,
                emailStatus = EmailDeliveryStatus.FAILED.name,
                processingState = IncidentProcessingState.FAILED.name,
                emailError = errMsg,
                attemptCount = nextAttempt,
                sentAtMillis = null
            )
            app.container.settingsStore.recordEmailDeliveryStatus("Failed: $errMsg")
            app.container.eventDao.insertEvent(
                SecurityEventEntity(
                    eventType = SecurityEventType.EMAIL_FAILED.name,
                    severity = EventSeverity.WARNING.name,
                    title = "Gmail OAuth Token Refresh Failed",
                    description = errMsg,
                    emailRecipient = recipient,
                    locationSummary = effectiveLocationSummary
                )
            )
            return Result.failure()
        }

        val payload = IncidentEmailPayload(
            timestampMillis = incident.createdAtMillis,
            failedAttempts = incident.failedAttempts,
            deviceManufacturer = incident.deviceManufacturer,
            deviceModel = incident.deviceModel,
            latitude = if (hasLocationConsent) incident.latitude else null,
            longitude = if (hasLocationConsent) incident.longitude else null,
            accuracyMeters = if (hasLocationConsent) incident.accuracyMeters else null,
            locationTimestampMillis = if (hasLocationConsent) incident.locationTimestampMillis else null,
            locationStatusText = if (hasLocationConsent) {
                incident.locationStatusText
            } else {
                "Location reporting is disabled by device owner consent."
            },
            photoFilePath = authorizedPhotoPath,
            cameraStatusNote = effectiveCameraNote,
            alarmStatusText = incident.alarmStatusText,
            processingStatusText = "${incident.processingState} (delivery attempt #$nextAttempt)",
            isTestMessage = incident.isTest
        )

        val sendResult = app.container.gmailApiClient.sendSecurityAlertEmail(
            accessToken = accessToken,
            senderEmail = senderEmail,
            recipientEmail = recipient,
            payload = payload
        )

        return sendResult.fold(
            onSuccess = { photoWasAttached ->
                val sentNow = System.currentTimeMillis()
                pendingDao.updateEmailDelivery(
                    incidentId = incidentId,
                    emailStatus = EmailDeliveryStatus.SENT.name,
                    processingState = IncidentProcessingState.COMPLETED.name,
                    emailError = null,
                    attemptCount = nextAttempt,
                    sentAtMillis = sentNow
                )
                val statusLabel = if (incident.isTest) {
                    "Delivered (test email)"
                } else if (photoWasAttached) {
                    "Delivered with photo attachment"
                } else {
                    "Delivered (no photo attachment)"
                }
                app.container.settingsStore.recordEmailDeliveryStatus(
                    statusText = statusLabel,
                    sentAtMillis = sentNow
                )
                app.container.eventDao.insertEvent(
                    SecurityEventEntity(
                        eventType = SecurityEventType.EMAIL_SENT.name,
                        severity = EventSeverity.VERIFIED.name,
                        title = if (incident.isTest) "Test Security Email Sent" else "Intruder Alert Email Sent",
                        description = "Dispatched security report${if (photoWasAttached) " with verified JPEG photo" else " (no photo)"} to $recipient.",
                        photoPath = if (photoWasAttached) authorizedPhotoPath else null,
                        emailRecipient = recipient,
                        locationSummary = effectiveLocationSummary
                    )
                )
                Log.i(TAG, "Successfully delivered incident $incidentId to $recipient (photoAttached=$photoWasAttached)")
                Result.success()
            },
            onFailure = { error ->
                val retryable = (error as? GmailApiException)?.isRetryable ?: true
                val errMsg = error.message ?: "Failed to send alert via Gmail REST API."
                if (retryable && runAttemptCount < MAX_RETRIES) {
                    Log.w(TAG, "Retryable Gmail error for $incidentId (attempt $runAttemptCount): $errMsg")
                    pendingDao.updateEmailDelivery(
                        incidentId = incidentId,
                        emailStatus = EmailDeliveryStatus.QUEUED.name,
                        processingState = IncidentProcessingState.READY_FOR_EMAIL.name,
                        emailError = errMsg,
                        attemptCount = nextAttempt,
                        sentAtMillis = null
                    )
                    app.container.settingsStore.recordEmailDeliveryStatus("Queued for retry (network/API unavailable)")
                    Result.retry()
                } else {
                    Log.e(TAG, "Permanent Gmail failure for $incidentId: $errMsg")
                    pendingDao.updateEmailDelivery(
                        incidentId = incidentId,
                        emailStatus = EmailDeliveryStatus.FAILED.name,
                        processingState = IncidentProcessingState.FAILED.name,
                        emailError = errMsg,
                        attemptCount = nextAttempt,
                        sentAtMillis = null
                    )
                    app.container.settingsStore.recordEmailDeliveryStatus("Failed: $errMsg")
                    app.container.eventDao.insertEvent(
                        SecurityEventEntity(
                            eventType = SecurityEventType.EMAIL_FAILED.name,
                            severity = EventSeverity.WARNING.name,
                            title = "Gmail Alert Delivery Failed",
                            description = errMsg,
                            photoPath = authorizedPhotoPath,
                            emailRecipient = recipient,
                            locationSummary = effectiveLocationSummary
                        )
                    )
                    Result.failure()
                }
            }
        )
    }

    companion object {
        private const val TAG = "SentinelEmailWorker"
        private const val MAX_RETRIES = 6
        private const val KEY_INCIDENT_ID = "incident_id"
        private val sendMutex = Mutex()

        fun uniqueWorkNameForIncident(incidentId: String): String =
            "sentinel_incident_email_$incidentId"

        fun enqueueForIncident(
            context: Context,
            incidentId: String,
            initialDelaySeconds: Long = 0L,
            policy: ExistingWorkPolicy = ExistingWorkPolicy.REPLACE
        ) {
            val data = Data.Builder()
                .putString(KEY_INCIDENT_ID, incidentId)
                .build()

            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = OneTimeWorkRequestBuilder<IntruderEmailWorker>()
                .setInputData(data)
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
                .apply {
                    if (initialDelaySeconds > 0L) {
                        setInitialDelay(initialDelaySeconds, TimeUnit.SECONDS)
                    }
                }
                .build()

            val workName = uniqueWorkNameForIncident(incidentId)
            WorkManager.getInstance(context).enqueueUniqueWork(workName, policy, request)
            Log.i(TAG, "Enqueued WorkManager job name=$workName policy=$policy delay=${initialDelaySeconds}s")
        }
    }
}
