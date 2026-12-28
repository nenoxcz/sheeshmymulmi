package io.github.nenoxcz.sheeshmymulmi

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View

/** The one big switch. */
@SuppressLint("ViewConstructor")
class PowerButton(context: Context, onClick: () -> Unit) : View(context) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glyph = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private var glow = 0f
    private var on = false

    init {
        asControl("android.widget.ToggleButton", { on }, onClick)
    }

    fun show(on: Boolean, animate: Boolean) {
        contentDescription = context.getString(if (on) R.string.turn_off else R.string.turn_on)
        if (this.on == on && (glow == 1f) == on) return
        this.on = on
        ValueAnimator.ofFloat(glow, if (on) 1f else 0f).setDuration(if (animate) 220L else 0L).apply {
            addUpdateListener {
                glow = it.animatedValue as Float
                invalidate()
            }
        }.start()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> press(0.95f)
            // Always, since a quick tap ends before the button has begun to shrink.
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> press(1f)
        }
        return super.onTouchEvent(event)
    }

    private fun press(scale: Float) {
        animate().scaleX(scale).scaleY(scale).setDuration(110).start()
    }

    override fun onDraw(canvas: Canvas) {
        val c = width / 2f
        fill.color = mix(context.getColor(R.color.panel), context.getColor(R.color.accent), glow)
        canvas.drawCircle(c, c, c, fill)
        val r = width * 0.17f
        glyph.color = mix(context.getColor(R.color.ink), context.getColor(R.color.on_accent), glow)
        glyph.strokeWidth = width * 0.042f
        val y = c + r * 0.12f
        canvas.drawArc(c - r, y - r, c + r, y + r, -55f, 290f, false, glyph)
        canvas.drawLine(c, y - r * 1.25f, c, y - r * 0.15f, glyph)
    }
}
