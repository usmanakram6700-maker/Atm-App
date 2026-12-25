package com.usman.atmwatcher.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import com.usman.atmwatcher.AtmWatcherApp
import com.usman.atmwatcher.data.settings.WatcherSettings
import com.usman.atmwatcher.model.OverlayState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Persistent status overlay using TYPE_APPLICATION_OVERLAY (SYSTEM_ALERT_WINDOW).
 *
 * Supports two user-selectable modes:
 *  - BORDER: thin colored border around the screen edge (100% click-through).
 *  - DOT: small draggable colored dot in a chosen corner (click-through everywhere outside the dot;
 *    tapping when GRAY/stopped shows "Stopped").
 *
 * Colors update immediately via [com.usman.atmwatcher.domain.MonitoringCoordinator.overlayState]:
 *  - GREEN = last confirmed read normal
 *  - RED   = any open critical alert
 *  - AMBER = open warning (LowCash) or SESSION_NEEDS_ATTENTION
 *  - GRAY  = watcher is stopped
 */
class StatusOverlayService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var windowManager: WindowManager

    private var overlayView: View? = null
    private var currentParams: WindowManager.LayoutParams? = null
    private var currentMode: String? = null
    private var currentCorner: String? = null
    private var currentDotSizeDp: Int = 18
    private var currentState: OverlayState = OverlayState.GRAY

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager

        val app = application as AtmWatcherApp
        scope.launch {
            combine(
                app.monitoringCoordinator.overlayState,
                app.settingsRepository.settingsFlow
            ) { state, settings -> state to settings }
                .collect { (state, settings) ->
                    currentState = state
                    if (!settings.showStatusOverlay || !Settings.canDrawOverlays(this@StatusOverlayService)) {
                        removeOverlayView()
                        stopSelf()
                        return@collect
                    }
                    renderOverlay(state, settings)
                }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        removeOverlayView()
        scope.cancel()
        super.onDestroy()
    }

    private fun renderOverlay(state: OverlayState, settings: WatcherSettings) {
        val colorInt = stateToColor(state)
        val alphaInt = (settings.overlayOpacity.coerceIn(0.2f, 1.0f) * 255).toInt()
        val modeChanged = currentMode != settings.overlayStyle ||
            (settings.overlayStyle == WatcherSettings.OVERLAY_STYLE_DOT &&
                (currentCorner != settings.overlayCorner || currentDotSizeDp != settings.overlayDotSizeDp))

        if (overlayView == null || modeChanged) {
            removeOverlayView()
            currentMode = settings.overlayStyle
            currentCorner = settings.overlayCorner
            currentDotSizeDp = settings.overlayDotSizeDp

            if (settings.overlayStyle == WatcherSettings.OVERLAY_STYLE_BORDER) {
                attachBorderOverlay(colorInt, alphaInt)
            } else {
                attachDotOverlay(colorInt, alphaInt, settings.overlayCorner, settings.overlayDotSizeDp)
            }
        } else {
            when (val v = overlayView) {
                is BorderOverlayView -> v.updateStyle(colorInt, alphaInt)
                is DotOverlayView -> v.updateStyle(colorInt, alphaInt)
            }
        }
    }

    private fun attachBorderOverlay(colorInt: Int, alphaInt: Int) {
        val view = BorderOverlayView(this, colorInt, alphaInt)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }

        try {
            windowManager.addView(view, params)
            overlayView = view
            currentParams = params
        } catch (e: Exception) {
            Log.e(TAG, "Failed to add border overlay", e)
        }
    }

    private fun attachDotOverlay(
        colorInt: Int,
        alphaInt: Int,
        corner: String,
        dotSizeDp: Int
    ) {
        val density = resources.displayMetrics.density
        val sizePx = ((dotSizeDp + 8) * density).toInt()
        val marginPx = (16 * density).toInt()
        val topMarginPx = (44 * density).toInt()

        val gravity = when (corner) {
            WatcherSettings.OVERLAY_CORNER_TOP_LEFT -> Gravity.TOP or Gravity.START
            WatcherSettings.OVERLAY_CORNER_BOTTOM_LEFT -> Gravity.BOTTOM or Gravity.START
            WatcherSettings.OVERLAY_CORNER_BOTTOM_RIGHT -> Gravity.BOTTOM or Gravity.END
            else -> Gravity.TOP or Gravity.END
        }

        val view = DotOverlayView(this, colorInt, alphaInt, dotSizeDp * density)
        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            this.gravity = gravity
            x = marginPx
            y = if (gravity and Gravity.TOP == Gravity.TOP) topMarginPx else marginPx
        }

        // Draggable dot handle; tapping while GRAY shows "Stopped"
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var moved = false

        val invertX = (gravity and Gravity.END) == Gravity.END
        val invertY = (gravity and Gravity.BOTTOM) == Gravity.BOTTOM

        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).toInt()
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (abs(dx) > 6 || abs(dy) > 6) {
                        moved = true
                        params.x = (initialX + if (invertX) -dx else dx).coerceAtLeast(0)
                        params.y = (initialY + if (invertY) -dy else dy).coerceAtLeast(0)
                        runCatching { windowManager.updateViewLayout(view, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved && currentState == OverlayState.GRAY) {
                        Toast.makeText(this, "ATM Watcher: Stopped", Toast.LENGTH_SHORT).show()
                    }
                    true
                }
                else -> false
            }
        }

        try {
            windowManager.addView(view, params)
            overlayView = view
            currentParams = params
        } catch (e: Exception) {
            Log.e(TAG, "Failed to add dot overlay", e)
        }
    }

    private fun removeOverlayView() {
        val v = overlayView ?: return
        runCatching { windowManager.removeView(v) }
        overlayView = null
        currentParams = null
        currentMode = null
    }

    private fun stateToColor(state: OverlayState): Int = when (state) {
        OverlayState.GREEN -> Color.parseColor("#4CAF50")
        OverlayState.RED -> Color.parseColor("#D32F2F")
        OverlayState.AMBER -> Color.parseColor("#F59E0B")
        OverlayState.GRAY -> Color.parseColor("#94A3B8")
    }

    private class BorderOverlayView(
        context: Context,
        colorInt: Int,
        alphaInt: Int
    ) : View(context) {
        private val strokePx = 4f * context.resources.displayMetrics.density
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokePx * 2f
            color = colorInt
            alpha = alphaInt
        }

        fun updateStyle(colorInt: Int, alphaInt: Int) {
            paint.color = colorInt
            paint.alpha = alphaInt
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        }
    }

    private class DotOverlayView(
        context: Context,
        colorInt: Int,
        alphaInt: Int,
        private val dotDiameterPx: Float
    ) : View(context) {
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = colorInt
            alpha = alphaInt
        }
        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f * context.resources.displayMetrics.density
            color = Color.WHITE
            alpha = alphaInt
        }

        fun updateStyle(colorInt: Int, alphaInt: Int) {
            fillPaint.color = colorInt
            fillPaint.alpha = alphaInt
            ringPaint.alpha = alphaInt
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            val cy = height / 2f
            val radius = (dotDiameterPx / 2f).coerceAtMost(minOf(cx, cy) - 2f)
            canvas.drawCircle(cx, cy, radius, fillPaint)
            canvas.drawCircle(cx, cy, radius, ringPaint)
        }
    }

    companion object {
        private const val TAG = "StatusOverlayService"

        fun sync(context: Context, enabled: Boolean) {
            if (enabled && Settings.canDrawOverlays(context)) {
                runCatching {
                    context.startService(Intent(context, StatusOverlayService::class.java))
                }.onFailure {
                    Log.w(TAG, "Unable to start StatusOverlayService: ${it.message}")
                }
            } else {
                context.stopService(Intent(context, StatusOverlayService::class.java))
            }
        }
    }
}
