package com.example.capture

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.content.ContextCompat
import com.example.diagnostics.SaraErrorLogger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG = "MediaProjectionMgr"

sealed interface CaptureOutcome {
    data class Success(val screenshot: CapturedScreenshot) : CaptureOutcome
    data class Failure(val reason: String) : CaptureOutcome
}

class SaraMediaProjectionManager(
    context: Context,
    private val repository: ScreenshotRepository,
) {
    private val appContext = context.applicationContext

    fun createConsentIntent(): Intent {
        val sysManager = appContext.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        return sysManager.createScreenCaptureIntent()
    }

    /**
     * Captures a single screenshot from a fresh Android MediaProjection consent result.
     * On Android 14/15, tokens are strictly single-session and never reused.
     */
    suspend fun captureSingleFrame(
        resultCode: Int,
        consentData: Intent?,
    ): CaptureOutcome = withContext(Dispatchers.Main) {
        if (resultCode != Activity.RESULT_OK || consentData == null) {
            return@withContext CaptureOutcome.Failure(
                "Screen capture permission was cancelled or denied by the user.",
            )
        }

        val readySignal = CompletableDeferred<Boolean>()
        SaraMediaProjectionService.foregroundReadySignal = readySignal

        val startSvcIntent = Intent(appContext, SaraMediaProjectionService::class.java).apply {
            action = SaraMediaProjectionService.ACTION_START
        }

        val serviceStarted = runCatching {
            ContextCompat.startForegroundService(appContext, startSvcIntent)
            true
        }.getOrElse { e ->
            SaraErrorLogger.error(TAG, "Unable to start SaraMediaProjectionService", e)
            false
        }

        if (!serviceStarted) {
            SaraMediaProjectionService.foregroundReadySignal = null
            return@withContext CaptureOutcome.Failure(
                "Android blocked starting the screen capture foreground service.",
            )
        }

        val isForegroundReady = withTimeoutOrNull(3500L) { readySignal.await() } == true
        SaraMediaProjectionService.foregroundReadySignal = null

        if (!isForegroundReady) {
            stopProjectionService()
            return@withContext CaptureOutcome.Failure(
                "Screen capture foreground service could not become active in time.",
            )
        }

        var projection: MediaProjection? = null
        var virtualDisplay: VirtualDisplay? = null
        var imageReader: ImageReader? = null

        try {
            val sysManager = appContext.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projection = sysManager.getMediaProjection(resultCode, consentData)
                ?: return@withContext CaptureOutcome.Failure(
                    "Android did not return an active MediaProjection session.",
                )

            val mainHandler = Handler(Looper.getMainLooper())
            projection.registerCallback(
                object : MediaProjection.Callback() {
                    override fun onStop() {
                        SaraErrorLogger.info(TAG, "MediaProjection session stopped by Android.")
                    }
                },
                mainHandler,
            )

            val (width, height, densityDpi) = readDisplayDimensions()
            imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
            virtualDisplay = projection.createVirtualDisplay(
                "SARA_ScreenCapture",
                width,
                height,
                densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                imageReader.surface,
                null,
                mainHandler,
            )

            // Wait briefly for compositor to render a frame into ImageReader
            var capturedBitmap: Bitmap? = null
            for (attempt in 0 until 12) {
                delay(140)
                val image = imageReader.acquireLatestImage()
                if (image != null) {
                    capturedBitmap = imageToBitmap(image, width, height)
                    image.close()
                    if (capturedBitmap != null) break
                }
            }

            if (capturedBitmap == null) {
                return@withContext CaptureOutcome.Failure(
                    "No frame captured. Protected or secure windows prevent Android screen capture.",
                )
            }

            val saved = repository.saveBitmapToPicturesSara(capturedBitmap)
            capturedBitmap.recycle()

            if (saved == null) {
                CaptureOutcome.Failure("Screenshot image was captured but failed to save to Pictures/SARA.")
            } else {
                CaptureOutcome.Success(saved)
            }
        } catch (e: SecurityException) {
            SaraErrorLogger.error(TAG, "MediaProjection SecurityException", e)
            CaptureOutcome.Failure(
                "Screen capture rejected by Android security policy: ${e.localizedMessage ?: "SecurityException"}",
            )
        } catch (e: Exception) {
            SaraErrorLogger.error(TAG, "MediaProjection capture failed", e)
            CaptureOutcome.Failure(
                "Screen capture failed: ${e.localizedMessage ?: "Unexpected display capture error"}",
            )
        } finally {
            runCatching { virtualDisplay?.release() }
            runCatching { imageReader?.close() }
            runCatching { projection?.stop() }
            stopProjectionService()
        }
    }

    private fun stopProjectionService() {
        runCatching {
            appContext.stopService(Intent(appContext, SaraMediaProjectionService::class.java))
        }
    }

    @Suppress("DEPRECATION")
    private fun readDisplayDimensions(): Triple<Int, Int, Int> {
        val wm = appContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            val density = appContext.resources.displayMetrics.densityDpi
            Triple(bounds.width().coerceAtLeast(360), bounds.height().coerceAtLeast(640), density)
        } else {
            val metrics = DisplayMetrics()
            wm.defaultDisplay.getRealMetrics(metrics)
            Triple(metrics.widthPixels.coerceAtLeast(360), metrics.heightPixels.coerceAtLeast(640), metrics.densityDpi)
        }
    }

    private fun imageToBitmap(image: android.media.Image, width: Int, height: Int): Bitmap? {
        val planes = image.planes
        if (planes.isEmpty()) return null
        val buffer = planes[0].buffer
        val pixelStride = planes[0].pixelStride
        val rowStride = planes[0].rowStride
        val rowPadding = rowStride - pixelStride * width
        val paddedBitmap = Bitmap.createBitmap(
            width + rowPadding / pixelStride,
            height,
            Bitmap.Config.ARGB_8888,
        )
        paddedBitmap.copyPixelsFromBuffer(buffer)
        return if (paddedBitmap.width == width) {
            paddedBitmap
        } else {
            Bitmap.createBitmap(paddedBitmap, 0, 0, width, height).also {
                paddedBitmap.recycle()
            }
        }
    }
}
