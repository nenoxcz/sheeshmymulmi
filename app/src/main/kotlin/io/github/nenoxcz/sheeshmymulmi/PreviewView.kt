package io.github.nenoxcz.sheeshmymulmi

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View

/** A small page of pretend text with live dots at its edges. */
class PreviewView(context: Context, private val engine: MotionEngine) : View(context) {
    private val density = resources.displayMetrics.density
    private val painter = DotPainter(density)
    private val page = Paint().apply { color = context.getColor(R.color.page) }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.page_line) }
    private val area = RectF()
    private val outline = Path()

    init {
        contentDescription = context.getString(R.string.preview_description)
    }

    fun load(settings: Settings) {
        painter.load(settings, resources.configuration)
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        area.set(0f, 0f, w.toFloat(), h.toFloat())
        outline.reset()
        outline.addRoundRect(area, 20 * density, 20 * density, Path.Direction.CW)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.clipPath(outline)
        canvas.drawPaint(page)
        val left = 72 * density
        val right = width - left
        val gap = 21 * density
        val thick = 9 * density
        var y = 34 * density
        var i = 0
        while (y < height - 26 * density) {
            val end = left + (right - left) * WIDTHS[i++ % WIDTHS.size]
            canvas.drawRoundRect(left, y, end, y + thick, thick / 2, thick / 2, line)
            y += gap
        }
        painter.draw(canvas, area.right, area.bottom, area, engine)
    }

    private companion object {
        val WIDTHS = floatArrayOf(0.6f, 1f, 0.94f, 0.98f, 0.7f, 1f, 0.9f, 0.5f)
    }
}
