package com.sentinel.antitheft.auth

import android.graphics.BitmapFactory
import android.os.Build
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

class GmailApiException(
    val httpCode: Int?,
    message: String,
    val isRetryable: Boolean,
    cause: Throwable? = null
) : Exception(message, cause)

sealed class PhotoValidationResult {
    data class ValidJpeg(val file: File, val width: Int, val height: Int, val bytes: Long) : PhotoValidationResult()
    data class InvalidOrMissing(val reason: String) : PhotoValidationResult()
}

data class IncidentEmailPayload(
    val timestampMillis: Long,
    val failedAttempts: Int,
    val deviceManufacturer: String = Build.MANUFACTURER.orEmpty(),
    val deviceModel: String = Build.MODEL.orEmpty(),
    val latitude: Double? = null,
    val longitude: Double? = null,
    val accuracyMeters: Float? = null,
    val locationTimestampMillis: Long? = null,
    val locationStatusText: String = "Location unavailable",
    val photoFilePath: String? = null,
    val cameraStatusNote: String = "No photo attached.",
    val alarmStatusText: String = "Standby",
    val processingStatusText: String = "Processed",
    val isTestMessage: Boolean = false
)

/**
 * Sends RFC 2822 MIME security alert emails (with validated JPEG photo attachment when present)
 * via the official Gmail REST API using an OAuth 2.0 Bearer token.
 */
class GmailApiClient {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    suspend fun sendSecurityAlertEmail(
        accessToken: String,
        senderEmail: String,
        recipientEmail: String,
        payload: IncidentEmailPayload
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        try {
            val formattedDateTime = formatTimestamp(payload.timestampMillis)
            val subject = if (payload.isTestMessage) TEST_SUBJECT else INCIDENT_SUBJECT

            val photoValidation = validateJpegAttachment(payload.photoFilePath)
            val validPhotoFile = (photoValidation as? PhotoValidationResult.ValidJpeg)?.file
            val effectiveCameraNote = when (photoValidation) {
                is PhotoValidationResult.ValidJpeg ->
                    "${payload.cameraStatusNote} (Verified JPEG ${photoValidation.width}x${photoValidation.height}, ${photoValidation.bytes / 1024} KB)"
                is PhotoValidationResult.InvalidOrMissing -> {
                    if (payload.photoFilePath.isNullOrBlank()) {
                        payload.cameraStatusNote
                    } else {
                        Log.w(TAG, "Skipping invalid photo attachment: ${photoValidation.reason}")
                        "${payload.cameraStatusNote} | Attachment omitted: ${photoValidation.reason}"
                    }
                }
            }

            val bodyText = buildEmailBody(
                formattedDateTime = formattedDateTime,
                payload = payload,
                effectiveCameraNote = effectiveCameraNote
            )

            val mimeRaw = buildMimeMessage(
                from = senderEmail,
                to = recipientEmail,
                subject = subject,
                bodyText = bodyText,
                attachmentFile = validPhotoFile,
                timestampMillis = payload.timestampMillis
            )

            val encodedRaw = Base64.encodeToString(
                mimeRaw,
                Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
            )
            val requestJson = JSONObject().put("raw", encodedRaw).toString()

            val request = Request.Builder()
                .url(GMAIL_SEND_ENDPOINT)
                .addHeader("Authorization", "Bearer $accessToken")
                .addHeader("Content-Type", "application/json")
                .post(requestJson.toRequestBody("application/json".toMediaType()))
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val err = response.body?.string().orEmpty().take(240)
                    val isRetryable = response.code == 429 || response.code >= 500
                    Log.w(TAG, "Gmail API HTTP ${response.code} (retryable=$isRetryable): $err")
                    return@withContext Result.failure(
                        GmailApiException(
                            httpCode = response.code,
                            message = "Gmail API rejected request (${response.code}): $err",
                            isRetryable = isRetryable
                        )
                    )
                }
                Log.i(TAG, "Gmail API sent '$subject' to $recipientEmail (photoAttached=${validPhotoFile != null})")
                Result.success(validPhotoFile != null)
            }
        } catch (ioe: IOException) {
            Log.w(TAG, "Temporary network I/O failure sending Gmail alert: ${ioe.message}")
            Result.failure(
                GmailApiException(
                    httpCode = null,
                    message = "Temporary network error: ${ioe.message ?: "Unable to reach Gmail API"}",
                    isRetryable = true,
                    cause = ioe
                )
            )
        } catch (ex: Exception) {
            Log.e(TAG, "Unexpected error sending Gmail alert", ex)
            Result.failure(
                GmailApiException(
                    httpCode = null,
                    message = ex.message ?: "Unexpected Gmail send error",
                    isRetryable = false,
                    cause = ex
                )
            )
        }
    }

    /**
     * Verifies that the photo path exists, is non-empty, starts with valid JPEG SOI bytes (FF D8),
     * and decodes valid image dimensions. Never fabricates placeholder images and never deletes files.
     */
    internal fun validateJpegAttachment(photoFilePath: String?): PhotoValidationResult {
        if (photoFilePath.isNullOrBlank()) {
            return PhotoValidationResult.InvalidOrMissing("No photo file recorded for this incident.")
        }
        val file = File(photoFilePath)
        if (!file.exists() || !file.isFile) {
            return PhotoValidationResult.InvalidOrMissing("Captured photo file no longer exists on storage.")
        }
        if (!file.canRead()) {
            return PhotoValidationResult.InvalidOrMissing("Captured photo file is not readable.")
        }
        val sizeBytes = file.length()
        if (sizeBytes < 4L) {
            return PhotoValidationResult.InvalidOrMissing("Captured photo file is empty or truncated.")
        }
        if (sizeBytes > MAX_ATTACHMENT_BYTES) {
            return PhotoValidationResult.InvalidOrMissing("Captured photo exceeds Gmail safe attachment limit.")
        }

        val headerOk = runCatching {
            FileInputStream(file).use { fis ->
                val b0 = fis.read()
                val b1 = fis.read()
                b0 == 0xFF && b1 == 0xD8
            }
        }.getOrDefault(false)
        if (!headerOk) {
            return PhotoValidationResult.InvalidOrMissing("Captured photo failed JPEG header validation (corrupted or non-JPEG).")
        }

        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { BitmapFactory.decodeFile(file.absolutePath, opts) }
        if (opts.outWidth <= 0 || opts.outHeight <= 0) {
            return PhotoValidationResult.InvalidOrMissing("Captured photo could not be decoded as a valid image.")
        }

        return PhotoValidationResult.ValidJpeg(
            file = file,
            width = opts.outWidth,
            height = opts.outHeight,
            bytes = sizeBytes
        )
    }

    internal fun buildEmailBody(
        formattedDateTime: String,
        payload: IncidentEmailPayload,
        effectiveCameraNote: String = payload.cameraStatusNote
    ): String = buildString {
        if (payload.isTestMessage) {
            appendLine("SENTINEL Security Alert (Test Verification)")
            appendLine("===========================================")
            appendLine("This is an owner-triggered verification email confirming Gmail OAuth 2.0 delivery.")
        } else {
            appendLine("SENTINEL - SECURITY ALERT")
            appendLine("=========================")
            appendLine("A qualifying failed device lock-screen unlock attempt was detected.")
        }
        appendLine()
        appendLine("INCIDENT DETAILS")
        appendLine("----------------")
        appendLine("Incident Date & Time: $formattedDateTime")
        appendLine("Failed Unlock Attempts: ${payload.failedAttempts}")
        appendLine("Device Manufacturer: ${payload.deviceManufacturer.ifBlank { Build.MANUFACTURER }}")
        appendLine("Device Model: ${payload.deviceModel.ifBlank { Build.MODEL }}")
        appendLine("Android Version: Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        appendLine("Incident Processing Status: ${payload.processingStatusText}")
        appendLine("Alarm Status: ${payload.alarmStatusText}")
        appendLine("Photo Attachment Status: $effectiveCameraNote")
        appendLine()
        appendLine("GPS LOCATION INFORMATION")
        appendLine("------------------------")
        if (payload.latitude != null && payload.longitude != null) {
            val mapsUrl = String.format(
                Locale.US,
                "https://maps.google.com/?q=%.6f,%.6f",
                payload.latitude,
                payload.longitude
            )
            val accuracyStr = payload.accuracyMeters?.let {
                String.format(Locale.US, "±%.1f meters", it)
            } ?: "Unavailable"
            val locTimeStr = payload.locationTimestampMillis?.let {
                formatTimestamp(it)
            } ?: "Unavailable"

            appendLine(String.format(Locale.US, "GPS Coordinates: %.6f, %.6f", payload.latitude, payload.longitude))
            appendLine("Google Maps Link: $mapsUrl")
            appendLine("GPS Accuracy: $accuracyStr")
            appendLine("Location Timestamp: $locTimeStr")
            if (payload.locationStatusText.isNotBlank()) {
                appendLine("Location Source: ${payload.locationStatusText}")
            }
        } else {
            appendLine("GPS Coordinates: Unavailable")
            appendLine("Google Maps Link: Unavailable")
            appendLine("GPS Accuracy: Unavailable")
            appendLine("Location Timestamp: Unavailable")
            appendLine("Reason: ${payload.locationStatusText.ifBlank { "Location unavailable" }}")
        }
        appendLine()
        appendLine("Find My Device Portal: https://www.google.com/android/find/")
        appendLine("Sent directly from your device via Gmail API (OAuth 2.0) — no central server used.")
    }

    internal fun buildMimeMessage(
        from: String,
        to: String,
        subject: String,
        bodyText: String,
        attachmentFile: File?,
        timestampMillis: Long
    ): ByteArray {
        val boundary = "sentinel_boundary_${UUID.randomUUID().toString().replace("-", "")}"
        val builder = StringBuilder()
        builder.append("From: ").append(from).append("\r\n")
        builder.append("To: ").append(to).append("\r\n")
        builder.append("Subject: ").append(subject).append("\r\n")
        builder.append("MIME-Version: 1.0\r\n")

        if (attachmentFile == null) {
            builder.append("Content-Type: text/plain; charset=\"UTF-8\"\r\n\r\n")
            builder.append(bodyText)
            return builder.toString().toByteArray(Charsets.UTF_8)
        }

        val filename = "sentinel_intruder_$timestampMillis.jpg"
        builder.append("Content-Type: multipart/mixed; boundary=\"").append(boundary).append("\"\r\n\r\n")

        builder.append("--").append(boundary).append("\r\n")
        builder.append("Content-Type: text/plain; charset=\"UTF-8\"\r\n")
        builder.append("Content-Transfer-Encoding: 7bit\r\n\r\n")
        builder.append(bodyText).append("\r\n\r\n")

        val imageBase64 = Base64.encodeToString(attachmentFile.readBytes(), Base64.DEFAULT)
        builder.append("--").append(boundary).append("\r\n")
        builder.append("Content-Type: image/jpeg; name=\"").append(filename).append("\"\r\n")
        builder.append("Content-Transfer-Encoding: base64\r\n")
        builder.append("Content-Disposition: attachment; filename=\"").append(filename).append("\"\r\n\r\n")
        builder.append(imageBase64).append("\r\n")
        builder.append("--").append(boundary).append("--\r\n")

        return builder.toString().toByteArray(Charsets.UTF_8)
    }

    private fun formatTimestamp(millis: Long): String {
        return SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US).format(Date(millis))
    }

    companion object {
        private const val TAG = "SentinelGmailApi"
        private const val MAX_ATTACHMENT_BYTES = 18L * 1024L * 1024L // Stay safely under Gmail 25MB raw MIME limit
        const val INCIDENT_SUBJECT = "SENTINEL - Security Alert"
        const val TEST_SUBJECT = "SENTINEL - Security Alert (Test)"
        private const val GMAIL_SEND_ENDPOINT =
            "https://gmail.googleapis.com/gmail/v1/users/me/messages/send"
    }
}
