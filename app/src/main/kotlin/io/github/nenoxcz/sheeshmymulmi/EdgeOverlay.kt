package io.github.nenoxcz.sheeshmymulmi

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.Rect
import android.graphics.RectF
import android.hardware.input.InputManager
import android.os.Build
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import kotlin.math.ceil

/**
 * The windows that lie over other apps: one narrow strip per screen edge.
 *
 * Strips, rather than one window over the whole screen, keep the middle of the screen free of any
 * overlay, which saves power and leaves touches there entirely alone.
 */
class EdgeOverlay(
    private val context: Context,
    private val display: Display,
    private val settings: Settings,
    private val engine: MotionEngine,
) {
    private val windows = context.getSystemService(WindowManager::class.java)
    private val density get() = context.resources.displayMetrics.density
    private var strips = emptyList<Strip>()

    /** Adds the strips, or replaces them after a rotation or a change of settings. */
    fun show() {
        hide()
        val (w, h) = screenSize()
        engine.setScreenRotation(display.rotation)
        val painter = DotPainter(density).apply { load(settings, context.resources.configuration) }
        val t = ceil(settings.field().band * density).toInt().coerceAtMost(minOf(w, h) / 2)
        val parts = buildList {
            add(Rect(0, 0, t, h))
            add(Rect(w - t, 0, w, h))
            if (settings.allEdges) {
                add(Rect(t, 0, w - t, t))
                add(Rect(t, h - t, w - t, h))
            }
        }
        strips = parts.map { Strip(context, painter, RectF(it), w.toFloat(), h.toFloat(), engine) }
        strips.forEachIndexed { i, strip -> windows.addView(strip, params(parts[i])) }
    }

    fun hide() {
        strips.forEach { runCatching { windows.removeViewImmediate(it) } }
        strips = emptyList()
    }

    fun redraw() = strips.forEach { it.invalidate() }

    private fun screenSize(): Pair<Int, Int> {
        if (Build.VERSION.SDK_INT >= 30) {
            val b = windows.maximumWindowMetrics.bounds
            return b.width() to b.height()
        }
        val p = Point()
        @Suppress("DEPRECATION") display.getRealSize(p)
        return p.x to p.y
    }

    @SuppressLint("RtlHardcoded")
    private fun params(part: Rect) = LayoutParams(
        part.width(), part.height(), part.left, part.top,
        LayoutParams.TYPE_APPLICATION_OVERLAY,
        LayoutParams.FLAG_NOT_TOUCHABLE or
            LayoutParams.FLAG_NOT_FOCUSABLE or
            LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            LayoutParams.FLAG_HARDWARE_ACCELERATED,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.LEFT or Gravity.TOP
        title = "MotionDots"
        if (Build.VERSION.SDK_INT >= 28) {
            layoutInDisplayCutoutMode =
                if (Build.VERSION.SDK_INT >= 30) LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                else LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0
        // Since Android 12, touches only pass through an overlay no more opaque than this.
        alpha = if (Build.VERSION.SDK_INT >= 31) {
            context.getSystemService(InputManager::class.java).maximumObscuringOpacityForTouch
        } else {
            0.8f
        }
    }

    @SuppressLint("ViewConstructor")
    private class Strip(
        context: Context,
        private val painter: DotPainter,
        private val part: RectF,
        private val screenWidth: Float,
        private val screenHeight: Float,
        private val engine: MotionEngine,
    ) : View(context) {
        init {
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            if (Build.VERSION.SDK_INT >= 35) requestedFrameRate = REQUESTED_FRAME_RATE_CATEGORY_HIGH
        }

        override fun onDraw(canvas: Canvas) = painter.draw(canvas, screenWidth, screenHeight, part, engine)
    }
}
