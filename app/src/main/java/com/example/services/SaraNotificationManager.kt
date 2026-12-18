package com.example.services

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R

object SaraNotificationManager {

    const val CHANNEL_VOICE_SERVICE = "sara_voice_service_channel"
    const val CHANNEL_PROJECTION = "sara_projection_channel"
    const val CHANNEL_ALERTS = "sara_alerts_channel"
    const val CHANNEL_CAMERA_VISION = "sara_camera_vision_channel"

    const val NOTIF_ID_VOICE_SERVICE = 1001
    const val NOTIF_ID_PROJECTION = 1002
    const val NOTIF_ID_BOOT_PROMPT = 1003
    const val NOTIF_ID_SCREENSHOT_PROMPT = 1004
    const val NOTIF_ID_CAMERA_VISION = 1005

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val voiceChannel = NotificationChannel(
            CHANNEL_VOICE_SERVICE,
            "SARA Voice & Background Assistant",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Persistent status when SARA background microphone mode is active."
            setShowBadge(false)
        }

        val projectionChannel = NotificationChannel(
            CHANNEL_PROJECTION,
            "SARA Screen Capture",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Active while SARA captures a user-requested screenshot."
            setShowBadge(false)
        }

        val alertsChannel = NotificationChannel(
            CHANNEL_ALERTS,
            "SARA Alerts & Boot Recovery",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Important startup, permission, and diagnostic notifications."
        }

        val cameraChannel = NotificationChannel(
            CHANNEL_CAMERA_VISION,
            "SARA AI Camera Vision",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Active privacy indicator while SARA Front/Back AI Camera Vision is running."
            setShowBadge(false)
        }

        nm.createNotificationChannel(voiceChannel)
        nm.createNotificationChannel(projectionChannel)
        nm.createNotificationChannel(alertsChannel)
        nm.createNotificationChannel(cameraChannel)
    }

    fun buildVoiceServiceNotification(
        context: Context,
        isPaused: Boolean,
        statusDetail: String,
    ): Notification {
        ensureChannels(context)

        val openAppIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val toggleIntent = PendingIntent.getService(
            context,
            1,
            Intent(context, SaraForegroundService::class.java).apply {
                action = if (isPaused) {
                    SaraForegroundService.ACTION_RESUME_LISTENING
                } else {
                    SaraForegroundService.ACTION_PAUSE_LISTENING
                }
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopIntent = PendingIntent.getService(
            context,
            2,
            Intent(context, SaraForegroundService::class.java).apply {
                action = SaraForegroundService.ACTION_STOP_SERVICE
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val title = if (isPaused) {
            "SARA Voice Paused"
        } else {
            "SARA Listening Active (Microphone On)"
        }

        return NotificationCompat.Builder(context, CHANNEL_VOICE_SERVICE)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(statusDetail)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openAppIntent)
            .addAction(
                0,
                if (isPaused) "Resume" else "Pause",
                toggleIntent,
            )
            .addAction(0, "Stop SARA", stopIntent)
            .build()
    }

    fun buildMediaProjectionNotification(context: Context): Notification {
        ensureChannels(context)
        return NotificationCompat.Builder(context, CHANNEL_PROJECTION)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("SARA Screen Capture")
            .setContentText("Capturing your screen for this request...")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    fun buildCameraVisionNotification(
        context: Context,
        isFrontCamera: Boolean,
        statusDetail: String,
    ): Notification {
        ensureChannels(context)

        val openAppIntent = PendingIntent.getActivity(
            context,
            10,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val switchLensIntent = PendingIntent.getService(
            context,
            11,
            Intent().apply {
                setClassName(context.packageName, "com.example.vision.SaraCameraService")
                action = "com.example.vision.ACTION_SWITCH_LENS"
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopCameraIntent = PendingIntent.getService(
            context,
            12,
            Intent().apply {
                setClassName(context.packageName, "com.example.vision.SaraCameraService")
                action = "com.example.vision.ACTION_STOP_CAMERA"
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val lensLabel = if (isFrontCamera) "Front Camera" else "Back Camera"
        return NotificationCompat.Builder(context, CHANNEL_CAMERA_VISION)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("SARA AI Camera Active ($lensLabel)")
            .setContentText(statusDetail)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openAppIntent)
            .addAction(
                0,
                if (isFrontCamera) "Switch Back" else "Switch Front",
                switchLensIntent,
            )
            .addAction(0, "Stop Camera", stopCameraIntent)
            .build()
    }

    fun showBootRecoveryNotification(context: Context) {
        ensureChannels(context)
        val openAppIntent = PendingIntent.getActivity(
            context,
            3,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("SARA Ready After Reboot")
            .setContentText("Android paused background microphone on reboot. Tap to start SARA Voice Mode.")
            .setAutoCancel(true)
            .setContentIntent(openAppIntent)
            .build()

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching { nm.notify(NOTIF_ID_BOOT_PROMPT, notification) }
    }

    fun showScreenshotConsentPromptNotification(context: Context) {
        ensureChannels(context)
        val openAppIntent = PendingIntent.getActivity(
            context,
            4,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Allow Screen Capture in SARA")
            .setContentText("Tap to open SARA and grant MediaProjection consent for your screenshot request.")
            .setAutoCancel(true)
            .setContentIntent(openAppIntent)
            .build()

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching { nm.notify(NOTIF_ID_SCREENSHOT_PROMPT, notification) }
    }
}
