package io.github.nenoxcz.sheeshmymulmi

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.view.View

/** The dots on the app's own screen, exactly as they will lie over other apps. */
@SuppressLint("ViewConstructor")
class DotsLayer(context: Context, private val settings: Settings, private val engine: MotionEngine) : View(context) {
    private var painter: DotPainter? = null

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        alpha = 0.8f
    }

    fun reload() {
        if (width == 0 || height == 0) return
        painter = DotPainter(settings, resources.configuration, resources.displayMetrics.density, width, height)
            .also { engine.columnGap = it.field.columnGap }
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) = reload()

    override fun onDraw(canvas: Canvas) {
        painter?.draw(canvas, 0f, width.toFloat(), engine)
    }
}
