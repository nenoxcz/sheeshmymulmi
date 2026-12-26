package io.github.nenoxcz.sheeshmymulmi

import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import io.github.nenoxcz.sheeshmymulmi.core.DotField

/** Draws the part of the dot sheet that falls inside one window or view. */
class DotPainter(private val density: Float) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * density
    }

    private lateinit var field: DotField
    private var opacity = 1f

    fun load(settings: Settings, configuration: Configuration) {
        val night = configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val color = settings.color(night)
        field = settings.field()
        opacity = settings.opacity
        fill.color = color
        // The ring is the opposite of the fill, so a dot shows on white and on black alike.
        ring.color = if (Color.luminance(color) > 0.6f) Color.BLACK else Color.WHITE
    }

    /** [part] is the drawn piece of a [width] × [height] screen, all in pixels. */
    fun draw(canvas: Canvas, width: Float, height: Float, part: RectF, engine: MotionEngine) {
        val shown = opacity * engine.visibility
        if (shown <= 0.01f) return
        val d = density.toDouble()
        field.forEach(
            width / d, height / d, part.left / d, part.top / d, part.right / d, part.bottom / d,
            engine.offsetX, engine.offsetY,
        ) { x, y, r, alpha ->
            val cx = x * density - part.left
            val cy = y * density - part.top
            fill.alpha = (255 * shown * alpha).toInt()
            ring.alpha = (165 * shown * alpha).toInt()
            canvas.drawCircle(cx, cy, r * density, fill)
            canvas.drawCircle(cx, cy, r * density, ring)
        }
    }
}
