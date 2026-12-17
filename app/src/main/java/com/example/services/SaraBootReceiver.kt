package com.example.services

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.local.SaraPreferencesStore
import com.example.diagnostics.SaraErrorLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

private const val TAG = "SaraBootReceiver"

class SaraBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val prefs = SaraPreferencesStore(context.applicationContext).getSnapshot()
                SaraErrorLogger.info(TAG, "Received $action; notifyOnBoot=${prefs.notifyOnBoot}")
                if (prefs.notifyOnBoot) {
                    // Android 14/15 prohibits silently starting microphone FGS from BOOT_COMPLETED.
                    // Restore safe state and notify user to tap when ready.
                    SaraNotificationManager.showBootRecoveryNotification(context.applicationContext)
                }
            } catch (e: Exception) {
                SaraErrorLogger.error(TAG, "Boot recovery check failed", e)
            } finally {
                runCatching { pendingResult?.finish() }
            }
        }
    }
}
