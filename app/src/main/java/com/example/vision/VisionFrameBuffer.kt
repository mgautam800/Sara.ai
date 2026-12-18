package com.example.vision

import android.graphics.Bitmap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.max

class VisionFrameBuffer {

    private val lock = Any()

    @Volatile
    private var latestBitmap: Bitmap? = null

    private val _isCameraActive = MutableStateFlow(false)
    val isCameraActive: StateFlow<Boolean> = _isCameraActive.asStateFlow()

    private val _isBackgroundCameraActive = MutableStateFlow(false)
    val isBackgroundCameraActive: StateFlow<Boolean> = _isBackgroundCameraActive.asStateFlow()

    private val _isFrontCamera = MutableStateFlow(false)
    val isFrontCamera: StateFlow<Boolean> = _isFrontCamera.asStateFlow()

    private val _isTorchEnabled = MutableStateFlow(false)
    val isTorchEnabled: StateFlow<Boolean> = _isTorchEnabled.asStateFlow()

    private val _latestSnapshot = MutableStateFlow<OfflineVisionSnapshot?>(null)
    val latestSnapshot: StateFlow<OfflineVisionSnapshot?> = _latestSnapshot.asStateFlow()

    private val _lastCaptureTimestampMs = MutableStateFlow(0L)
    val lastCaptureTimestampMs: StateFlow<Long> = _lastCaptureTimestampMs.asStateFlow()

    private val _cameraError = MutableStateFlow<String?>(null)
    val cameraError: StateFlow<String?> = _cameraError.asStateFlow()

    fun updateFrame(
        bitmap: Bitmap,
        snapshot: OfflineVisionSnapshot,
    ) {
        val scaled = scaleForVision(bitmap, maxSide = 960)
        synchronized(lock) {
            val prev = latestBitmap
            latestBitmap = scaled
            if (prev != null && prev !== scaled && !prev.isRecycled) {
                prev.recycle()
            }
        }
        _latestSnapshot.value = snapshot
        _lastCaptureTimestampMs.value = System.currentTimeMillis()
        _cameraError.value = null
    }

    fun copyLatestFrame(): Bitmap? {
        synchronized(lock) {
            val bmp = latestBitmap ?: return null
            if (bmp.isRecycled) return null
            return bmp.copy(Bitmap.Config.ARGB_8888, false)
        }
    }

    fun hasFreshFrame(maxAgeMs: Long = 3_000L): Boolean {
        val ts = _lastCaptureTimestampMs.value
        return ts > 0L && (System.currentTimeMillis() - ts) <= maxAgeMs && latestBitmap != null
    }

    fun setCameraActive(active: Boolean) {
        _isCameraActive.value = active
        if (!active) {
            _isTorchEnabled.value = false
        }
    }

    fun setBackgroundCameraActive(active: Boolean) {
        _isBackgroundCameraActive.value = active
    }

    fun setFrontCamera(front: Boolean) {
        _isFrontCamera.value = front
        if (front) {
            _isTorchEnabled.value = false
        }
    }

    fun setTorchEnabled(enabled: Boolean) {
        _isTorchEnabled.value = enabled
    }

    fun setCameraError(message: String?) {
        _cameraError.value = message
    }

    fun clearFrames() {
        synchronized(lock) {
            val prev = latestBitmap
            latestBitmap = null
            if (prev != null && !prev.isRecycled) {
                prev.recycle()
            }
        }
        _latestSnapshot.value = null
        _lastCaptureTimestampMs.value = 0L
    }

    private fun scaleForVision(src: Bitmap, maxSide: Int): Bitmap {
        val longest = max(src.width, src.height)
        if (longest <= maxSide) {
            return src.copy(Bitmap.Config.ARGB_8888, false)
        }
        val ratio = maxSide.toFloat() / longest.toFloat()
        val w = (src.width * ratio).toInt().coerceAtLeast(1)
        val h = (src.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, w, h, true)
    }
}
