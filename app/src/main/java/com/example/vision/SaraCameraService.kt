package com.example.vision

import android.Manifest
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.example.core.di.SaraRuntimeContainer
import com.example.diagnostics.SaraErrorLogger
import com.example.services.SaraNotificationManager

private const val TAG = "SaraCameraService"

class SaraCameraService : Service(), LifecycleOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = lifecycleRegistry

    private lateinit var cameraVisionManager: CameraVisionManager
    private lateinit var frameBuffer: VisionFrameBuffer

    override fun onCreate() {
        super.onCreate()
        lifecycleRegistry.currentState = Lifecycle.State.CREATED
        val container = SaraRuntimeContainer.getInstance(applicationContext)
        cameraVisionManager = container.cameraVisionManager
        frameBuffer = container.visionFrameBuffer
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START_CAMERA
        if (action == ACTION_STOP_CAMERA) {
            stopBackgroundCamera()
            return START_NOT_STICKY
        }

        val hasCameraPerm = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA,
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasCameraPerm) {
            SaraErrorLogger.warn(TAG, "Cannot start SaraCameraService without CAMERA permission.")
            frameBuffer.setBackgroundCameraActive(false)
            frameBuffer.setCameraError("Camera permission required for background AI vision.")
            stopSelf()
            return START_NOT_STICKY
        }

        val requestedFront = when (action) {
            ACTION_SWITCH_LENS -> !frameBuffer.isFrontCamera.value
            else -> intent?.getBooleanExtra(EXTRA_FRONT_CAMERA, frameBuffer.isFrontCamera.value)
                ?: frameBuffer.isFrontCamera.value
        }

        val notification = SaraNotificationManager.buildCameraVisionNotification(
            context = this,
            isFrontCamera = requestedFront,
            statusDetail = "Live background AI vision active — ask 'Mere saamne kya hai?' anytime",
        )

        val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
        } else {
            0
        }
        runCatching {
            ServiceCompat.startForeground(
                this,
                SaraNotificationManager.NOTIF_ID_CAMERA_VISION,
                notification,
                fgType,
            )
        }.onFailure { err ->
            SaraErrorLogger.error(TAG, "Failed to enter foreground camera mode", err)
            frameBuffer.setBackgroundCameraActive(false)
            stopSelf()
            return START_NOT_STICKY
        }

        lifecycleRegistry.currentState = Lifecycle.State.STARTED
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED
        frameBuffer.setBackgroundCameraActive(true)

        cameraVisionManager.bindCamera(
            lifecycleOwner = this,
            previewView = null,
            useFrontCamera = requestedFront,
            enableTorch = false,
            onError = { err ->
                SaraErrorLogger.error(TAG, "Background camera bind error: $err")
                stopBackgroundCamera()
            },
        )
        return START_STICKY
    }

    private fun stopBackgroundCamera() {
        runCatching { cameraVisionManager.unbindAll() }
        frameBuffer.setBackgroundCameraActive(false)
        frameBuffer.setCameraActive(false)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        runCatching { cameraVisionManager.unbindAll() }
        frameBuffer.setBackgroundCameraActive(false)
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START_CAMERA = "com.example.vision.ACTION_START_CAMERA"
        const val ACTION_SWITCH_LENS = "com.example.vision.ACTION_SWITCH_LENS"
        const val ACTION_STOP_CAMERA = "com.example.vision.ACTION_STOP_CAMERA"
        const val EXTRA_FRONT_CAMERA = "extra_front_camera"

        fun start(context: Context, useFrontCamera: Boolean) {
            val intent = Intent(context, SaraCameraService::class.java).apply {
                action = ACTION_START_CAMERA
                putExtra(EXTRA_FRONT_CAMERA, useFrontCamera)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.startService(
                Intent(context, SaraCameraService::class.java).apply {
                    action = ACTION_STOP_CAMERA
                },
            )
        }
    }
}
