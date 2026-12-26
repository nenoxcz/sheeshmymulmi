package io.github.nenoxcz.sheeshmymulmi

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.TextView

/** The few building blocks the one screen is made of. */
class Ui(private val context: Context) {
    private val density = context.resources.displayMetrics.density
    private val semiBold: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)

    fun dp(v: Int) = (v * density + 0.5f).toInt()

    fun column() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

    fun row() = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    fun box(width: Int = MATCH_PARENT, height: Int = WRAP_CONTENT, weight: Float = 0f, top: Int = 0, start: Int = 0) =
        LinearLayout.LayoutParams(width, height, weight).apply {
            topMargin = dp(top)
            marginStart = dp(start)
        }

    fun shape(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius * density
    }

    fun pressable(color: Int, radius: Int) = RippleDrawable(
        ColorStateList.valueOf(Color.argb(40, 128, 128, 128)), shape(color, radius), shape(Color.WHITE, radius),
    )

    fun card(color: Int = R.color.card) = column().apply {
        background = shape(context.getColor(color), 24)
        setPadding(dp(18), dp(18), dp(18), dp(18))
    }

    fun text(text: CharSequence, size: Float, color: Int = R.color.ink, bold: Boolean = false) = TextView(context).apply {
        this.text = text
        textSize = size
        setTextColor(context.getColor(color))
        if (bold) typeface = semiBold
        setLineSpacing(0f, 1.15f)
    }

    fun title(res: Int) = text(context.getString(res), 17f, bold = true).apply {
        if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
    }

    fun body(res: Int, color: Int = R.color.ink_soft, size: Float = 14f): TextView {
        val plain = context.getString(res)
        return text(unbroken(plain), size, color).apply { contentDescription = plain }
    }

    /** Android breaks Korean lines in the middle of words; invisible word joiners prevent it. */
    fun unbroken(text: String) = text.replace(Regex("(?<=\\S)(?=\\S)"), "\u2060")

    fun button(label: Int, filled: Boolean, onClick: () -> Unit) =
        text(context.getString(label), 15f, if (filled) R.color.on_accent else R.color.ink, bold = true).apply {
            gravity = Gravity.CENTER
            minHeight = dp(48)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = pressable(context.getColor(if (filled) R.color.accent else R.color.track), 16)
            asButton(onClick)
        }

    /** A labelled row of mutually exclusive choices. */
    fun choice(label: Int, options: List<Int>, selected: Int, onSelect: (Int) -> Unit): View {
        val name = context.getString(label)
        val track = row().apply {
            background = shape(context.getColor(R.color.track), 14)
            setPadding(dp(3), dp(3), dp(3), dp(3))
        }
        val items = options.map { text(context.getString(it), 14f).apply { gravity = Gravity.CENTER } }
        fun paint(chosen: Int) = items.forEachIndexed { i, v ->
            val on = i == chosen
            v.isSelected = on
            v.background = if (on) shape(context.getColor(R.color.accent), 11) else null
            v.setTextColor(context.getColor(if (on) R.color.on_accent else R.color.ink))
        }
        items.forEachIndexed { i, v ->
            v.minHeight = dp(42)
            v.contentDescription = "$name ${v.text}"
            v.asButton {
                paint(i)
                onSelect(i)
            }
            track.addView(v, box(width = 0, weight = 1f))
        }
        paint(selected)
        return row().apply {
            addView(text(name, 15f), box(width = dp(64)))
            addView(track, box(width = 0, weight = 1f))
        }
    }

    fun swatches(label: Int, colors: IntArray, names: Array<String>, selected: Int, onSelect: (Int) -> Unit): View {
        val views = colors.map { View(context) }
        fun paint(chosen: Int) = views.forEachIndexed { i, v ->
            v.isSelected = i == chosen
            v.foreground = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.TRANSPARENT)
                if (i == chosen) setStroke(dp(3), context.getColor(R.color.accent))
            }
            v.background = android.graphics.drawable.InsetDrawable(
                GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(colors[i])
                    setStroke(dp(1), context.getColor(R.color.page_line))
                },
                dp(6),
            )
        }
        val line = row()
        views.forEachIndexed { i, v ->
            v.contentDescription = "${context.getString(label)} ${names[i]}"
            v.asButton {
                paint(i)
                onSelect(i)
            }
            val cell = row().apply { gravity = Gravity.CENTER }
            cell.addView(v, box(dp(34), dp(34)))
            line.addView(cell, box(width = 0, height = dp(44), weight = 1f))
        }
        paint(selected)
        return row().apply {
            addView(text(context.getString(label), 15f), box(width = dp(64)))
            addView(line, box(width = 0, weight = 1f))
        }
    }

    private fun View.asButton(onClick: () -> Unit) {
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
        accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: android.view.accessibility.AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = android.widget.Button::class.java.name
            }
        }
    }
}
