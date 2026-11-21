package com.sentinel.antitheft.security

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.sentinel.antitheft.SentinelApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Re-initializes SENTINEL's protection service (when enabled by owner and permitted by Android)
 * and re-enqueues unfinished Room-persisted incident email deliveries after a device reboot
 * or app package replacement.
 *
 * Note: Android blocks receivers after a user Force Stop until the user manually relaunches
 * the app, and locks Credential-Encrypted storage until the first unlock after reboot (Direct Boot).
 */
class SentinelBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }

        Log.i(TAG, "onReceive: action=$action")
        val pendingResult = goAsync()
        val app = context.applicationContext as? SentinelApplication
        if (app == null) {
            Log.e(TAG, "SentinelApplication unavailable in SentinelBootReceiver")
            pendingResult?.finish()
            return
        }

        receiverScope.launch {
            try {
                val repo = app.container.repository
                val settings = app.container.settingsStore.getSnapshot()
                val status = repo.inspectSystemStatus()

                Log.i(
                    TAG,
                    "Boot recovery state: adminActive=${status.isDeviceAdminActive} " +
                        "watchLogin=${status.isWatchLoginPolicyGranted} " +
                        "bgProtectionEnabled=${settings.isBackgroundProtectionEnabled} " +
                        "notifGranted=${status.isNotificationsGranted}"
                )

                // Resume any unfinished Room-persisted incident emails via WorkManager
                val recoveredCount = repo.recoverPendingIncidentsOnStartup()
                Log.i(TAG, "Recovered $recoveredCount pending incident email(s) after $action.")

                // Restart specialUse protection foreground service when enabled & permitted
                if (settings.isBackgroundProtectionEnabled && status.isDeviceAdminActive) {
                    val started = SentinelProtectionService.start(context)
                    Log.i(TAG, "SentinelProtectionService start after $action: started=$started")
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Boot/update recovery failed (e.g. Direct Boot locked or OS restriction)", t)
            } finally {
                pendingResult?.finish()
            }
        }
    }

    companion object {
        private const val TAG = "SentinelBootReceiver"
        private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
