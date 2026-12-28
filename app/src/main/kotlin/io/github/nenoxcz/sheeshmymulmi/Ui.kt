package io.github.nenoxcz.sheeshmymulmi

import android.animation.ValueAnimator
import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import android.widget.TextView

/** The few building blocks the one screen is made of. */
class Ui(private val context: Context) {
    private val density = context.resources.displayMetrics.density
    private val medium: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)

    fun dp(v: Int) = (v * density + 0.5f).toInt()
    fun color(res: Int) = context.getColor(res)

    fun column() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

    fun row() = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    fun box(width: Int = MATCH_PARENT, height: Int = WRAP_CONTENT, weight: Float = 0f, top: Int = 0) =
        LinearLayout.LayoutParams(width, height, weight).apply { topMargin = dp(top) }

    fun shape(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius * density
    }

    private fun ripple(content: GradientDrawable?, radius: Int) =
        RippleDrawable(ColorStateList.valueOf(0x22808080), content, shape(Color.WHITE, radius))

    fun text(text: String, size: Float, color: Int = R.color.ink, bold: Boolean = false) = TextView(context).apply {
        set(text)
        textSize = size
        setTextColor(color(color))
        if (bold) typeface = medium
        setLineSpacing(0f, 1.2f)
    }

    /** Android breaks Korean lines in the middle of words; invisible word joiners prevent it. */
    fun TextView.set(plain: String) {
        text = plain.replace(Regex("(?<=\\S)(?=\\S)"), "\u2060")
        contentDescription = plain
    }

    fun button(label: Int, filled: Boolean, onClick: () -> Unit) =
        text(context.getString(label), 16f, if (filled) R.color.on_accent else R.color.ink, bold = true).apply {
            gravity = Gravity.CENTER
            minHeight = dp(52)
            background = ripple(shape(color(if (filled) R.color.accent else R.color.track), 16), 16)
            asControl("android.widget.Button", onClick = onClick)
        }

    private fun optionRow(label: Int) = row().apply {
        minimumHeight = dp(56)
        setPadding(dp(18), 0, dp(14), 0)
        addView(text(context.getString(label), 16f), box(width = 0, weight = 1f))
    }

    fun switchRow(label: Int, checked: Boolean, onChange: (Boolean) -> Unit): View {
        val knob = Knob(context, density, color(R.color.accent), color(R.color.knob_off), checked)
        return optionRow(label).apply {
            addView(knob, box(dp(50), dp(30)))
            background = ripple(null, 0)
            contentDescription = context.getString(label)
            asControl("android.widget.Switch", { knob.checked }) {
                knob.checked = !knob.checked
                onChange(knob.checked)
            }
        }
    }

    fun choiceRow(label: Int, options: List<Int>, selected: Int, onSelect: (Int) -> Unit): View {
        val name = context.getString(label)
        val track = row().apply {
            background = shape(color(R.color.track), 11)
            setPadding(dp(2), dp(2), dp(2), dp(2))
        }
        val items = options.map { text(context.getString(it), 14f).apply { gravity = Gravity.CENTER } }
        fun paint(chosen: Int) = items.forEachIndexed { i, v ->
            v.isSelected = i == chosen
            v.background = if (i == chosen) shape(color(R.color.thumb), 9) else null
            v.typeface = if (i == chosen) medium else Typeface.DEFAULT
        }
        items.forEachIndexed { i, v ->
            v.contentDescription = "$name ${context.getString(options[i])}"
            v.asControl("android.widget.RadioButton") {
                paint(i)
                onSelect(i)
            }
            track.addView(v, box(dp(52), dp(34)))
        }
        paint(selected)
        return optionRow(label).apply { addView(track, box(WRAP_CONTENT)) }
    }

    fun colorRow(label: Int, colors: List<Int>, names: Array<String>, selected: Int, onSelect: (Int) -> Unit): View {
        val line = row()
        val views = colors.map { c -> Swatch(context, density, c, color(R.color.ink)) }
        views.forEachIndexed { i, v ->
            v.isSelected = i == selected
            v.contentDescription = "${context.getString(label)} ${names[i]}"
            v.asControl("android.widget.RadioButton") {
                views.forEach { it.isSelected = it === v }
                onSelect(i)
            }
            line.addView(v, box(dp(38), dp(44)))
        }
        return optionRow(label).apply { addView(line, box(WRAP_CONTENT)) }
    }

    fun linkRow(label: Int, onClick: () -> Unit): View = optionRow(label).apply {
        addView(text("›", 22f, R.color.ink_soft).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }, box(WRAP_CONTENT))
        background = ripple(null, 0)
        contentDescription = context.getString(label)
        asControl("android.widget.Button", onClick = onClick)
    }

    /** Rows in one rounded panel with hairlines between them. */
    fun panel(vararg rows: View) = column().apply {
        background = shape(color(R.color.panel), 20)
        clipToOutline = true
        rows.forEachIndexed { i, r ->
            if (i > 0) {
                val line = View(context).apply { setBackgroundColor(color(R.color.hairline)) }
                addView(line, box(height = 1).apply { marginStart = dp(18) })
            }
            addView(r, box())
        }
    }

    /** A card that slides up from the bottom, with a title, a text and buttons under each other. */
    fun sheet(title: Int, body: Int, vararg buttons: Pair<Int, () -> Unit>): Dialog {
        val dialog = Dialog(context, R.style.Sheet)
        val card = column().apply {
            background = shape(color(R.color.sheet), 28)
            setPadding(dp(24), dp(26), dp(24), dp(20))
            addView(text(context.getString(title), 20f, bold = true))
            addView(text(context.getString(body), 16f, R.color.ink_soft), box(top = 10))
            buttons.forEachIndexed { i, (label, action) ->
                val b = button(label, filled = i == 0) {
                    dialog.dismiss()
                    action()
                }
                addView(b, box(top = if (i == 0) 24 else 10))
            }
        }
        val frame = column().apply {
            setPadding(dp(12), 0, dp(12), dp(28))
            addView(card, box())
        }
        dialog.setContentView(frame)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.BOTTOM)
            setLayout(MATCH_PARENT, WRAP_CONTENT)
        }
        return dialog
    }
}

fun View.asControl(role: String, checked: (() -> Boolean)? = null, onClick: () -> Unit) {
    isClickable = true
    isFocusable = true
    setOnClickListener { onClick() }
    accessibilityDelegate = object : View.AccessibilityDelegate() {
        override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(host, info)
            info.className = role
            checked?.let {
                info.isCheckable = true
                @Suppress("DEPRECATION")
                info.isChecked = it()
            }
        }
    }
}

/** The moving part of an on/off switch. */
private class Knob(context: Context, private val density: Float, private val on: Int, private val off: Int, start: Boolean) :
    View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var place = if (start) 1f else 0f

    var checked = start
        set(value) {
            field = value
            ValueAnimator.ofFloat(place, if (value) 1f else 0f).setDuration(160).apply {
                addUpdateListener {
                    place = it.animatedValue as Float
                    invalidate()
                }
            }.start()
        }

    override fun onDraw(canvas: Canvas) {
        val r = height / 2f
        paint.color = mix(off, on, place)
        canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), r, r, paint)
        paint.color = Color.WHITE
        canvas.drawCircle(r + (width - 2 * r) * place, r, r - 3 * density, paint)
    }
}

/** A color to pick; one that is 0 stands for "automatic" and shows both shades. */
private class Swatch(context: Context, private val density: Float, private val shade: Int, private val ink: Int) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun setSelected(selected: Boolean) {
        super.setSelected(selected)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = 10 * density
        paint.style = Paint.Style.FILL
        if (shade == 0) {
            paint.color = Color.BLACK
            canvas.drawArc(cx - r, cy - r, cx + r, cy + r, 90f, 180f, true, paint)
            paint.color = Color.WHITE
            canvas.drawArc(cx - r, cy - r, cx + r, cy + r, 270f, 180f, true, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = density
            paint.color = 0xFF9AA0A0.toInt()
            canvas.drawCircle(cx, cy, r, paint)
        } else {
            paint.color = shade
            canvas.drawCircle(cx, cy, r, paint)
        }
        if (isSelected) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2 * density
            paint.color = ink
            canvas.drawCircle(cx, cy, r + 4 * density, paint)
        }
    }
}

fun mix(a: Int, b: Int, t: Float): Int {
    fun part(shift: Int) = ((a ushr shift and 255) + ((b ushr shift and 255) - (a ushr shift and 255)) * t).toInt() shl shift
    return part(24) or part(16) or part(8) or part(0)
}
