package com.example.capture

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import com.example.diagnostics.SaraErrorLogger
import com.example.services.SaraNotificationManager
import kotlinx.coroutines.CompletableDeferred

private const val TAG = "SaraMediaProjectionSvc"

class SaraMediaProjectionService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelfCleanly()
            return START_NOT_STICKY
        }

        val notification = SaraNotificationManager.buildMediaProjectionNotification(this)
        val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        } else {
            0
        }

        runCatching {
            ServiceCompat.startForeground(
                this,
                SaraNotificationManager.NOTIF_ID_PROJECTION,
                notification,
                fgType,
            )
            foregroundReadySignal?.complete(true)
        }.onFailure { e ->
            SaraErrorLogger.error(TAG, "Failed to enter mediaProjection foreground mode", e)
            foregroundReadySignal?.complete(false)
            stopSelf()
        }

        return START_NOT_STICKY
    }

    private fun stopSelfCleanly() {
        runCatching {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
        stopSelf()
    }

    override fun onDestroy() {
        super.onDestroy()
        foregroundReadySignal?.complete(false)
    }

    companion object {
        const val ACTION_START = "com.example.capture.ACTION_START_PROJECTION"
        const val ACTION_STOP = "com.example.capture.ACTION_STOP_PROJECTION"

        @Volatile
        var foregroundReadySignal: CompletableDeferred<Boolean>? = null
    }
}
