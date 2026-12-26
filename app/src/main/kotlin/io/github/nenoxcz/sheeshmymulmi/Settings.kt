package io.github.nenoxcz.sheeshmymulmi

import android.content.Context
import android.content.SharedPreferences
import io.github.nenoxcz.sheeshmymulmi.core.DotField

/** Everything the user can choose. Each value is an index into its list of choices. */
class Settings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    enum class Choice(val key: String, val default: Int) {
        PATTERN("pattern", 0),
        EDGES("edges", 0),
        SIZE("size", 1),
        COUNT("count", 1),
        STRENGTH("strength", 1),
        OPACITY("opacity", 1),
        COLOR("color", 0),
        ONLY_MOVING("only_moving", 0),
    }

    operator fun get(c: Choice) = prefs.getInt(c.key, c.default)
    operator fun set(c: Choice, value: Int) = prefs.edit().putInt(c.key, value).apply()

    var askedForNotifications: Boolean
        get() = prefs.getBoolean("asked_notifications", false)
        set(value) = prefs.edit().putBoolean("asked_notifications", value).apply()

    val allEdges get() = this[Choice.EDGES] == 1
    val strength get() = doubleArrayOf(0.55, 1.0, 1.7)[this[Choice.STRENGTH].coerceIn(0, 2)]
    val opacity get() = floatArrayOf(0.45f, 0.75f, 1f)[this[Choice.OPACITY].coerceIn(0, 2)]
    val onlyMoving get() = this[Choice.ONLY_MOVING] == 1

    /** "Automatic" goes by the system's dark mode, since most apps on screen follow it. */
    fun color(night: Boolean) = when (val i = this[Choice.COLOR].coerceIn(0, COLORS.size - 1)) {
        0 -> if (night) 0xFFD5DBE0.toInt() else 0xFF3A4048.toInt()
        else -> COLORS[i]
    }

    fun field(): DotField {
        val radius = doubleArrayOf(3.5, 5.0, 7.0)[this[Choice.SIZE].coerceIn(0, 2)]
        val spacing = doubleArrayOf(40.0, 30.0, 22.0)[this[Choice.COUNT].coerceIn(0, 2)]
        return DotField(
            spacing = maxOf(spacing, radius * 3),
            radius = radius,
            band = 66.0,
            scattered = this[Choice.PATTERN] == 1,
            allEdges = allEdges,
        )
    }

    fun listen(l: SharedPreferences.OnSharedPreferenceChangeListener) = prefs.registerOnSharedPreferenceChangeListener(l)
    fun unlisten(l: SharedPreferences.OnSharedPreferenceChangeListener) = prefs.unregisterOnSharedPreferenceChangeListener(l)

    companion object {
        /** As shown in the settings. The first stands for "automatic". */
        val COLORS = intArrayOf(
            0xFF7F868E.toInt(), 0xFFFFFFFF.toInt(), 0xFF2F7DF6.toInt(), 0xFF12A67C.toInt(),
            0xFFF28C1E.toInt(), 0xFFE8518D.toInt(), 0xFF8A63E8.toInt(),
        )
    }
}
