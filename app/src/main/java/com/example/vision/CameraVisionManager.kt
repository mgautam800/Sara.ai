package com.example.vision

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.example.core.model.LanguageMode
import com.example.diagnostics.SaraErrorLogger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

private const val TAG = "CameraVisionManager"

class CameraVisionManager(
    context: Context,
    private val frameBuffer: VisionFrameBuffer,
    private val offlineAnalyzer: OfflineVisionAnalyzer = OfflineVisionAnalyzer(),
) {
    private val appContext = context.applicationContext
    private val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()

    @Volatile
    private var activeCamera: Camera? = null

    @Volatile
    private var activeProvider: ProcessCameraProvider? = null

    @Volatile
    private var lastAnalyzedAtMs: Long = 0L

    @Volatile
    var currentLanguageMode: LanguageMode = LanguageMode.HINGLISH

    fun hasCameraPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.CAMERA,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasCameraHardware(): Boolean {
        val pm = appContext.packageManager
        return pm.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
    }

    fun bindCamera(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView? = null,
        useFrontCamera: Boolean = frameBuffer.isFrontCamera.value,
        enableTorch: Boolean = false,
        onReady: () -> Unit = {},
        onError: (String) -> Unit = {},
    ) {
        if (!hasCameraPermission()) {
            val msg = "Camera permission (CAMERA) allow karein taaki SARA camera dekh sake."
            frameBuffer.setCameraError(msg)
            frameBuffer.setCameraActive(false)
            onError(msg)
            return
        }

        val providerFuture = ProcessCameraProvider.getInstance(appContext)
        providerFuture.addListener(
            {
                runCatching {
                    val provider = providerFuture.get()
                    activeProvider = provider

                    val selector = selectAvailableCamera(provider, useFrontCamera)
                    val resolvedFront = selector == CameraSelector.DEFAULT_FRONT_CAMERA
                    frameBuffer.setFrontCamera(resolvedFront)

                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .apply {
                            setAnalyzer(analysisExecutor) { imageProxy ->
                                processImageProxy(imageProxy, resolvedFront)
                            }
                        }

                    provider.unbindAll()
                    val camera = if (previewView != null) {
                        val preview = Preview.Builder().build().also {
                            it.surfaceProvider = previewView.surfaceProvider
                        }
                        provider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
                    } else {
                        provider.bindToLifecycle(lifecycleOwner, selector, analysis)
                    }

                    activeCamera = camera
                    frameBuffer.setCameraActive(true)
                    frameBuffer.setCameraError(null)
                    if (!resolvedFront && enableTorch && camera.cameraInfo.hasFlashUnit()) {
                        camera.cameraControl.enableTorch(true)
                        frameBuffer.setTorchEnabled(true)
                    } else {
                        frameBuffer.setTorchEnabled(false)
                    }
                    SaraErrorLogger.info(
                        TAG,
                        "Bound CameraX (front=$resolvedFront, preview=${previewView != null})",
                    )
                    onReady()
                }.onFailure { err ->
                    val msg = "Camera start error: ${err.localizedMessage ?: "hardware busy"}"
                    SaraErrorLogger.error(TAG, msg, err)
                    frameBuffer.setCameraError(msg)
                    frameBuffer.setCameraActive(false)
                    onError(msg)
                }
            },
            ContextCompat.getMainExecutor(appContext),
        )
    }

    fun setTorch(enabled: Boolean): Boolean {
        val cam = activeCamera ?: return false
        if (frameBuffer.isFrontCamera.value || !cam.cameraInfo.hasFlashUnit()) {
            frameBuffer.setTorchEnabled(false)
            return false
        }
        cam.cameraControl.enableTorch(enabled)
        frameBuffer.setTorchEnabled(enabled)
        return true
    }

    fun unbindAll() {
        runCatching {
            activeCamera?.cameraControl?.enableTorch(false)
            activeProvider?.unbindAll()
        }
        activeCamera = null
        frameBuffer.setCameraActive(false)
        frameBuffer.setTorchEnabled(false)
    }

    /**
     * Captures a single live frame when user asks a camera question while the camera preview
     * is not already actively streaming.
     */
    suspend fun captureSingleFrame(
        useFrontCamera: Boolean = frameBuffer.isFrontCamera.value,
        languageMode: LanguageMode = currentLanguageMode,
    ): Bitmap? {
        if (!hasCameraPermission()) return null
        if (frameBuffer.hasFreshFrame(maxAgeMs = 2_200L) && frameBuffer.isFrontCamera.value == useFrontCamera) {
            frameBuffer.copyLatestFrame()?.let { return it }
        }

        return withContext(Dispatchers.Main) {
            val captured = CompletableDeferred<Bitmap?>()
            val handledOnce = AtomicBoolean(false)
            val tempOwner = HeadlessCameraLifecycleOwner()
            tempOwner.markStarted()

            val providerFuture = ProcessCameraProvider.getInstance(appContext)
            providerFuture.addListener(
                {
                    runCatching {
                        val provider = providerFuture.get()
                        val selector = selectAvailableCamera(provider, useFrontCamera)
                        val resolvedFront = selector == CameraSelector.DEFAULT_FRONT_CAMERA
                        frameBuffer.setFrontCamera(resolvedFront)

                        val analysis = ImageAnalysis.Builder()
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build()
                            .apply {
                                setAnalyzer(analysisExecutor) { proxy ->
                                    try {
                                        if (handledOnce.compareAndSet(false, true)) {
                                            val bmp = imageProxyToRotatedBitmap(proxy)
                                            if (bmp != null) {
                                                val snap = offlineAnalyzer.analyzeBitmap(bmp, languageMode, resolvedFront)
                                                frameBuffer.updateFrame(bmp, snap)
                                                captured.complete(bmp)
                                            } else {
                                                captured.complete(null)
                                            }
                                        }
                                    } finally {
                                        proxy.close()
                                    }
                                }
                            }

                        provider.unbindAll()
                        provider.bindToLifecycle(tempOwner, selector, analysis)
                    }.onFailure { err ->
                        SaraErrorLogger.error(TAG, "One-shot camera capture failed", err)
                        if (!captured.isCompleted) captured.complete(null)
                    }
                },
                ContextCompat.getMainExecutor(appContext),
            )

            val frame = withTimeoutOrNull(4_500L) { captured.await() }
            runCatching {
                providerFuture.get().unbindAll()
                tempOwner.markStopped()
            }
            frame
        }
    }

    private fun processImageProxy(
        imageProxy: ImageProxy,
        isFrontCamera: Boolean,
    ) {
        try {
            val now = System.currentTimeMillis()
            if (now - lastAnalyzedAtMs < 950L && frameBuffer.latestSnapshot.value != null) {
                return
            }
            lastAnalyzedAtMs = now
            val bmp = imageProxyToRotatedBitmap(imageProxy) ?: return
            val snapshot = offlineAnalyzer.analyzeBitmap(
                bitmap = bmp,
                languageMode = currentLanguageMode,
                isFrontCamera = isFrontCamera,
            )
            frameBuffer.updateFrame(bmp, snapshot)
            bmp.recycle()
        } catch (t: Throwable) {
            SaraErrorLogger.warn(TAG, "Frame analysis skipped: ${t.localizedMessage}")
        } finally {
            imageProxy.close()
        }
    }

    private fun imageProxyToRotatedBitmap(imageProxy: ImageProxy): Bitmap? {
        val raw = runCatching { imageProxy.toBitmap() }.getOrNull() ?: return null
        val degrees = imageProxy.imageInfo.rotationDegrees
        if (degrees == 0) return raw
        val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
        val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
        if (rotated !== raw) {
            raw.recycle()
        }
        return rotated
    }

    private fun selectAvailableCamera(
        provider: ProcessCameraProvider,
        preferFront: Boolean,
    ): CameraSelector {
        val preferred = if (preferFront) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        val fallback = if (preferFront) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
        return when {
            runCatching { provider.hasCamera(preferred) }.getOrDefault(false) -> preferred
            runCatching { provider.hasCamera(fallback) }.getOrDefault(false) -> fallback
            else -> preferred
        }
    }

    private class HeadlessCameraLifecycleOwner : LifecycleOwner {
        private val registry = LifecycleRegistry(this)
        override val lifecycle: Lifecycle get() = registry

        fun markStarted() {
            registry.currentState = Lifecycle.State.CREATED
            registry.currentState = Lifecycle.State.STARTED
            registry.currentState = Lifecycle.State.RESUMED
        }

        fun markStopped() {
            registry.currentState = Lifecycle.State.DESTROYED
        }
    }
}
