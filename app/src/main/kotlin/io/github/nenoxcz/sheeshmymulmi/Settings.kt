package io.github.nenoxcz.sheeshmymulmi

import android.content.Context
import android.content.SharedPreferences
import io.github.nenoxcz.sheeshmymulmi.core.DotField

/** The few things the user can choose. */
class Settings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("look", Context.MODE_PRIVATE)

    var big: Boolean
        get() = prefs.getBoolean("big", false)
        set(value) = prefs.edit().putBoolean("big", value).apply()

    var many: Boolean
        get() = prefs.getBoolean("many", false)
        set(value) = prefs.edit().putBoolean("many", value).apply()

    /** 0 gentle, 1 normal, 2 strong. */
    var strengthStep: Int
        get() = prefs.getInt("strength", 1).coerceIn(0, 2)
        set(value) = prefs.edit().putInt("strength", value).apply()

    /** An index into [COLORS]. */
    var colorIndex: Int
        get() = prefs.getInt("color", 0).coerceIn(0, COLORS.size - 1)
        set(value) = prefs.edit().putInt("color", value).apply()

    var askedForNotifications: Boolean
        get() = prefs.getBoolean("asked_notifications", false)
        set(value) = prefs.edit().putBoolean("asked_notifications", value).apply()

    val strength get() = doubleArrayOf(0.5, 1.0, 1.7)[strengthStep]

    /** "Automatic" goes by the system's dark mode, since most apps on screen follow it. */
    fun color(night: Boolean) = when (colorIndex) {
        0 -> if (night) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
        else -> COLORS[colorIndex]
    }

    /** The dot pattern for a screen of this size in dp. */
    fun field(width: Double, height: Double) =
        DotField(width, height, radius = if (big) 8.5 else 6.0, rowGap = if (many) 125.0 else 215.0)

    fun listen(l: SharedPreferences.OnSharedPreferenceChangeListener) = prefs.registerOnSharedPreferenceChangeListener(l)
    fun unlisten(l: SharedPreferences.OnSharedPreferenceChangeListener) = prefs.unregisterOnSharedPreferenceChangeListener(l)

    companion object {
        /** The first stands for "automatic". */
        val COLORS = intArrayOf(
            0, 0xFF2F7DF6.toInt(), 0xFF14A97F.toInt(), 0xFFF2871E.toInt(), 0xFFE94B8A.toInt(),
        )
    }
}
