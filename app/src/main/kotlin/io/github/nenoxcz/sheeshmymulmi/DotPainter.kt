package io.github.nenoxcz.sheeshmymulmi

import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import io.github.nenoxcz.sheeshmymulmi.core.DotField

/** Draws the dots that fall inside one window or view of a [width] × [height] pixel screen. */
class DotPainter(settings: Settings, configuration: Configuration, private val density: Float, width: Int, height: Int) {
    val field: DotField = settings.field(width / density.toDouble(), height / density.toDouble())

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)

    /** A hairline in the opposite shade, so a black dot does not vanish on a black photo. */
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = density
    }

    init {
        val night = configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        fill.color = settings.color(night)
        rim.color = if (Color.luminance(fill.color) > 0.6f) Color.BLACK else Color.WHITE
        rim.alpha = 70
    }

    /** [left] and [right] bound the drawn part of the screen, in pixels. */
    fun draw(canvas: Canvas, left: Float, right: Float, engine: MotionEngine) =
        field.forEach(
            left / density.toDouble(), right / density.toDouble(), engine.offsetX, engine.offsetY, engine.skew,
        ) { x, y, r ->
            canvas.drawCircle(x * density - left, y * density, r * density, fill)
            canvas.drawCircle(x * density - left, y * density, (r + 0.5f) * density, rim)
        }
}
