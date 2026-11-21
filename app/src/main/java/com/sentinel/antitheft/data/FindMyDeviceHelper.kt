package com.sentinel.antitheft.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.provider.Settings

data class FindMyDeviceReadiness(
    val isOfficialAppInstalled: Boolean,
    val isDeviceLocationEnabled: Boolean
)

/**
 * Integrates with Google's official Find My Device ecosystem using Play-compliant
 * explicit package queries and official web/app deep links without claiming private API access.
 */
object FindMyDeviceHelper {
    private const val FIND_MY_DEVICE_PACKAGE = "com.google.android.apps.adm"
    private const val FIND_MY_DEVICE_WEB_URL = "https://www.google.com/android/find/"
    private const val PLAY_STORE_MARKET_URI = "market://details?id=$FIND_MY_DEVICE_PACKAGE"

    fun inspectReadiness(context: Context): FindMyDeviceReadiness {
        val appInstalled = isPackageInstalled(context, FIND_MY_DEVICE_PACKAGE)
        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        val locationEnabled = if (locationManager != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                locationManager.isLocationEnabled
            } else {
                @Suppress("DEPRECATION")
                locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                    locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
            }
        } else {
            false
        }
        return FindMyDeviceReadiness(
            isOfficialAppInstalled = appInstalled,
            isDeviceLocationEnabled = locationEnabled
        )
    }

    fun openOfficialFindMyDeviceApp(context: Context): Boolean {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(FIND_MY_DEVICE_PACKAGE)
        if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)
            return true
        }
        return runCatching {
            val marketIntent = Intent(Intent.ACTION_VIEW, Uri.parse(PLAY_STORE_MARKET_URI)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(marketIntent)
            true
        }.getOrDefault(false)
    }

    fun openFindMyDeviceWebPortal(context: Context): Boolean {
        return runCatching {
            val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(FIND_MY_DEVICE_WEB_URL)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(browserIntent)
            true
        }.getOrDefault(false)
    }

    fun openDeviceLocationSettings(context: Context) {
        runCatching {
            val intent = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    fun openSystemFindMyDeviceSettings(context: Context) {
        val securityIntent = Intent(Settings.ACTION_SECURITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(securityIntent) }
    }

    private fun isPackageInstalled(context: Context, packageName: String): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(0L)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(packageName, 0)
            }
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }
}
