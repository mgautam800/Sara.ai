package com.example.services

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.example.core.automation.SaraOverlayState
import com.example.diagnostics.SaraErrorLogger

private const val TAG = "SaraOverlayRenderer"

/**
 * Renders SARA's visual screen markers ([1], [2], [3]...), animated-style target highlight boxes,
 * and a compact floating hands-free instruction pill using Android's TYPE_ACCESSIBILITY_OVERLAY
 * (requires only user-enabled AccessibilityService — zero SYSTEM_ALERT_WINDOW needed).
 */
class SaraAccessibilityOverlayManager(
    private val context: Context,
    private val onTriggerVoiceClick: () -> Unit,
    private val onToggleMarkersClick: () -> Unit,
    private val onStopTaskClick: () -> Unit,
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var markerCanvasView: MarkerCanvasOverlayView? = null
    private var hudPillContainer: LinearLayout? = null
    private var hudStatusText: TextView? = null
    private var hudMarkersButton: TextView? = null
    private var isAttached = false

    fun attachIfNeeded() {
        if (isAttached) return
        runCatching {
            val canvasView = MarkerCanvasOverlayView(context)
            val canvasParams = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.START
            }
            windowManager.addView(canvasView, canvasParams)
            markerCanvasView = canvasView

            val density = context.resources.displayMetrics.density
            val isLargeScreen = context.resources.configuration.smallestScreenWidthDp >= 600
            val pill = buildHudPill(density, isLargeScreen)
            val pillParams = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                y = ((if (isLargeScreen) 24 else 42) * density).toInt()
            }
            windowManager.addView(pill, pillParams)
            hudPillContainer = pill
            isAttached = true
        }.onFailure { e ->
            SaraErrorLogger.warn(TAG, "Overlay attach deferred/failed: ${e.localizedMessage}")
            detach()
        }
    }

    fun render(state: SaraOverlayState) {
        runCatching {
            val showAnyVisual = state.isOverlayEnabled && !state.isSecuredWindow &&
                (state.isTaskActive || state.showNumberedMarkers || state.activeTarget != null ||
                    state.guidanceBanner.isNotBlank() || state.showPersistentVoicePill)

            if (!showAnyVisual) {
                markerCanvasView?.visibility = View.GONE
                hudPillContainer?.visibility = View.GONE
                return
            }

            attachIfNeeded()
            val showCanvas = state.showNumberedMarkers || state.activeTarget != null
            markerCanvasView?.visibility = if (showCanvas) View.VISIBLE else View.GONE
            if (showCanvas) {
                markerCanvasView?.updateState(state)
            }

            val showPill = state.isTaskActive || state.showNumberedMarkers ||
                state.guidanceBanner.isNotBlank() || state.showPersistentVoicePill
            hudPillContainer?.visibility = if (showPill) View.VISIBLE else View.GONE

            val bannerText = when {
                state.guidanceBanner.isNotBlank() -> state.guidanceBanner
                state.showNumberedMarkers -> "Numbers (${state.markers.size}) • Say 'Number 1 dabao'"
                state.showPersistentVoicePill -> "Voice Control Ready"
                else -> "SARA Active"
            }
            hudStatusText?.text = "SARA • $bannerText"
            hudMarkersButton?.text = if (state.showNumberedMarkers) "Hide #" else "Show #"
        }.onFailure { e ->
            SaraErrorLogger.warn(TAG, "Overlay render skipped: ${e.localizedMessage}")
        }
    }

    fun detach() {
        runCatching { markerCanvasView?.let { windowManager.removeViewImmediate(it) } }
        runCatching { hudPillContainer?.let { windowManager.removeViewImmediate(it) } }
        markerCanvasView = null
        hudPillContainer = null
        hudStatusText = null
        hudMarkersButton = null
        isAttached = false
    }

    private fun buildHudPill(density: Float, isLargeScreen: Boolean): LinearLayout {
        val scale = if (isLargeScreen) 1.15f else 1.0f
        val padH = (12 * density * scale).toInt()
        val padV = (7 * density * scale).toInt()
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(padH, padV, padH, padV)
            background = GradientDrawable().apply {
                setColor(Color.argb(232, 14, 19, 34))
                cornerRadius = 24f * density * scale
                setStroke((1.2f * density).toInt(), Color.argb(210, 0, 229, 255))
            }
            visibility = View.GONE
        }

        val statusTv = TextView(context).apply {
            text = "SARA"
            setTextColor(Color.WHITE)
            textSize = if (isLargeScreen) 13f else 12f
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            setPadding(0, 0, (10 * density).toInt(), 0)
        }
        hudStatusText = statusTv
        root.addView(statusTv)

        val voiceBtn = TextView(context).apply {
            text = "Voice"
            setTextColor(Color.WHITE)
            textSize = if (isLargeScreen) 12f else 11f
            typeface = Typeface.DEFAULT_BOLD
            setPadding((9 * density).toInt(), (4 * density).toInt(), (9 * density).toInt(), (4 * density).toInt())
            background = GradientDrawable().apply {
                setColor(Color.rgb(108, 71, 255))
                cornerRadius = 14f * density
            }
            setOnClickListener { onTriggerVoiceClick() }
        }
        root.addView(voiceBtn)

        val spacerVoice = View(context).apply {
            layoutParams = LinearLayout.LayoutParams((6 * density).toInt(), 1)
        }
        root.addView(spacerVoice)

        val markersBtn = TextView(context).apply {
            text = "Show #"
            setTextColor(Color.BLACK)
            textSize = if (isLargeScreen) 12f else 11f
            typeface = Typeface.DEFAULT_BOLD
            setPadding((9 * density).toInt(), (4 * density).toInt(), (9 * density).toInt(), (4 * density).toInt())
            background = GradientDrawable().apply {
                setColor(Color.rgb(0, 229, 255))
                cornerRadius = 14f * density
            }
            setOnClickListener { onToggleMarkersClick() }
        }
        hudMarkersButton = markersBtn
        root.addView(markersBtn)

        val spacer = View(context).apply {
            layoutParams = LinearLayout.LayoutParams((6 * density).toInt(), 1)
        }
        root.addView(spacer)

        val stopBtn = TextView(context).apply {
            text = "Stop"
            setTextColor(Color.WHITE)
            textSize = if (isLargeScreen) 12f else 11f
            typeface = Typeface.DEFAULT_BOLD
            setPadding((9 * density).toInt(), (4 * density).toInt(), (9 * density).toInt(), (4 * density).toInt())
            background = GradientDrawable().apply {
                setColor(Color.rgb(220, 38, 75))
                cornerRadius = 14f * density
            }
            setOnClickListener { onStopTaskClick() }
        }
        root.addView(stopBtn)

        return root
    }

    private class MarkerCanvasOverlayView(context: Context) : View(context) {
        private var overlayState = SaraOverlayState()
        private val density = context.resources.displayMetrics.density
        private val isLargeScreen = context.resources.configuration.smallestScreenWidthDp >= 600

        private val boxStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f * density
            color = Color.argb(175, 0, 229, 255)
        }
        private val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(240, 108, 71, 255)
        }
        private val badgeEditableBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(240, 16, 185, 129)
        }
        private val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = (if (isLargeScreen) 13.5f else 12f) * density
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        private val targetStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3.2f * density
            color = Color.rgb(0, 229, 255)
        }
        private val targetFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(38, 0, 229, 255)
        }
        private val calloutBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(235, 10, 15, 28)
        }
        private val calloutTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(0, 229, 255)
            textSize = (if (isLargeScreen) 13.5f else 12.5f) * density
            typeface = Typeface.DEFAULT_BOLD
        }

        fun updateState(state: SaraOverlayState) {
            overlayState = state
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val state = overlayState
            if (!state.isOverlayEnabled || state.isSecuredWindow) return

            val radius = 8f * density
            val badgeRadius = (if (isLargeScreen) 14f else 12f) * density

            if (state.showNumberedMarkers) {
                state.markers.forEach { item ->
                    val rect = RectF(
                        item.bounds.left.toFloat(),
                        item.bounds.top.toFloat(),
                        item.bounds.right.toFloat(),
                        item.bounds.bottom.toFloat(),
                    )
                    canvas.drawRoundRect(rect, radius, radius, boxStrokePaint)
                    val cx = (rect.left + badgeRadius).coerceIn(badgeRadius, width - badgeRadius)
                    val cy = (rect.top + badgeRadius).coerceIn(badgeRadius, height - badgeRadius)
                    canvas.drawCircle(
                        cx,
                        cy,
                        badgeRadius,
                        if (item.isEditable) badgeEditableBgPaint else badgeBgPaint,
                    )
                    val textY = cy - (badgeTextPaint.descent() + badgeTextPaint.ascent()) / 2f
                    canvas.drawText(item.number.toString(), cx, textY, badgeTextPaint)
                }
            }

            state.activeTarget?.let { target ->
                val rect = RectF(
                    target.bounds.left.toFloat(),
                    target.bounds.top.toFloat(),
                    target.bounds.right.toFloat(),
                    target.bounds.bottom.toFloat(),
                )
                canvas.drawRoundRect(rect, radius, radius, targetFillPaint)
                canvas.drawRoundRect(rect, radius, radius, targetStrokePaint)

                val caption = "→ ${target.stepInstruction.take(44)}"
                val textWidth = calloutTextPaint.measureText(caption)
                val padX = 10f * density
                val boxH = 26f * density
                val calloutTop = if (rect.top > boxH + 16f * density) {
                    rect.top - boxH - 6f * density
                } else {
                    (rect.bottom + 6f * density).coerceAtMost(height - boxH - 8f * density)
                }
                val calloutLeft = rect.left.coerceIn(8f * density, (width - textWidth - 2 * padX - 8f * density).coerceAtLeast(8f * density))
                val calloutRect = RectF(calloutLeft, calloutTop, calloutLeft + textWidth + 2 * padX, calloutTop + boxH)
                canvas.drawRoundRect(calloutRect, 12f * density, 12f * density, calloutBgPaint)
                canvas.drawRoundRect(calloutRect, 12f * density, 12f * density, boxStrokePaint)
                val textBaseline = calloutRect.centerY() - (calloutTextPaint.descent() + calloutTextPaint.ascent()) / 2f
                canvas.drawText(caption, calloutRect.left + padX, textBaseline, calloutTextPaint)
            }
        }
    }
}
