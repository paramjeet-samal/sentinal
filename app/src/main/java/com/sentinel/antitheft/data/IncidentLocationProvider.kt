package com.sentinel.antitheft.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume

sealed class IncidentLocationResult {
    data class Available(
        val latitude: Double,
        val longitude: Double,
        val accuracyMeters: Float,
        val locationTimestampMillis: Long,
        val isLastKnownFallback: Boolean
    ) : IncidentLocationResult() {
        val googleMapsUrl: String
            get() = String.format(Locale.US, "https://maps.google.com/?q=%.6f,%.6f", latitude, longitude)

        fun toReadableSummary(): String {
            val formattedTime = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US)
                .format(Date(locationTimestampMillis))
            val sourceLabel = if (isLastKnownFallback) "Last Known Cached Fix" else "Live Fused Fix"
            return String.format(
                Locale.US,
                "%.6f, %.6f (±%.1fm) [%s @ %s]",
                latitude,
                longitude,
                accuracyMeters,
                sourceLabel,
                formattedTime
            )
        }

        fun toDetailedEmailBlock(): String {
            val formattedTime = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US)
                .format(Date(locationTimestampMillis))
            val sourceType = if (isLastKnownFallback) {
                "Last known cached location (live GPS/network fix unavailable or background-restricted)"
            } else {
                "Live device location (Fused Location Provider)"
            }
            return buildString {
                appendLine("Source: $sourceType")
                appendLine(String.format(Locale.US, "Latitude: %.6f", latitude))
                appendLine(String.format(Locale.US, "Longitude: %.6f", longitude))
                appendLine(String.format(Locale.US, "Accuracy: ±%.1f meters", accuracyMeters))
                appendLine("Location Timestamp: $formattedTime")
                appendLine("Google Maps: $googleMapsUrl")
            }.trimEnd()
        }
    }

    data class Unavailable(val reason: String) : IncidentLocationResult()
}

/**
 * Retrieves real device location using Google Play Services FusedLocationProviderClient.
 * Respects Android foreground/background location restrictions and never bypasses OS protections.
 */
class IncidentLocationProvider(private val context: Context) {

    private val fusedClient: FusedLocationProviderClient by lazy {
        LocationServices.getFusedLocationProviderClient(context)
    }

    fun hasForegroundLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    fun isDeviceLocationEnabled(): Boolean {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            lm.isLocationEnabled
        } else {
            @Suppress("DEPRECATION")
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun fetchIncidentLocation(isAppInForeground: Boolean): IncidentLocationResult {
        if (!hasForegroundLocationPermission()) {
            return IncidentLocationResult.Unavailable(
                "Location permission (ACCESS_FINE_LOCATION / ACCESS_COARSE_LOCATION) is not granted."
            )
        }
        if (!isDeviceLocationEnabled()) {
            return IncidentLocationResult.Unavailable(
                "Device Location Services (GPS/Network) are turned off."
            )
        }

        // Only request an active live fix when running in a visible foreground component
        if (isAppInForeground) {
            val liveLocation = runCatching {
                val cts = CancellationTokenSource()
                withTimeoutOrNull(LIVE_FIX_TIMEOUT_MS) {
                    try {
                        fusedClient.getCurrentLocation(
                            Priority.PRIORITY_HIGH_ACCURACY,
                            cts.token
                        ).awaitNullable()
                    } finally {
                        cts.cancel()
                    }
                }
            }.getOrElse { err ->
                if (err is SecurityException) {
                    return IncidentLocationResult.Unavailable(
                        "Location blocked by Android OS security restriction: ${err.message}"
                    )
                }
                null
            }

            if (liveLocation != null) {
                return liveLocation.toAvailable(isLastKnownFallback = false)
            }
        }

        // Fallback to cached last known location (respects background restrictions cleanly)
        return try {
            val lastKnown = withTimeoutOrNull(LAST_KNOWN_TIMEOUT_MS) {
                fusedClient.lastLocation.awaitNullable()
            }
            if (lastKnown != null) {
                lastKnown.toAvailable(isLastKnownFallback = true)
            } else {
                IncidentLocationResult.Unavailable(
                    if (isAppInForeground) {
                        "GPS/network fix timed out and no cached last-known location is available."
                    } else {
                        "No cached last-known location available while app is in background."
                    }
                )
            }
        } catch (_: SecurityException) {
            IncidentLocationResult.Unavailable(
                "Location access blocked by Android background location restriction (foreground-only permission granted)."
            )
        } catch (ex: Exception) {
            IncidentLocationResult.Unavailable(
                "Unable to query Fused Location Provider: ${ex.message ?: "Unknown error"}"
            )
        }
    }

    private fun Location.toAvailable(isLastKnownFallback: Boolean): IncidentLocationResult.Available {
        return IncidentLocationResult.Available(
            latitude = latitude,
            longitude = longitude,
            accuracyMeters = if (hasAccuracy()) accuracy else 0f,
            locationTimestampMillis = if (time > 0L) time else System.currentTimeMillis(),
            isLastKnownFallback = isLastKnownFallback
        )
    }

    private suspend fun <T> Task<T>.awaitNullable(): T? = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { result ->
            if (cont.isActive) cont.resume(result)
        }
        addOnFailureListener {
            if (cont.isActive) cont.resume(null)
        }
        addOnCanceledListener {
            if (cont.isActive) cont.resume(null)
        }
    }

    companion object {
        private const val LIVE_FIX_TIMEOUT_MS = 5000L
        private const val LAST_KNOWN_TIMEOUT_MS = 2500L
    }
}
