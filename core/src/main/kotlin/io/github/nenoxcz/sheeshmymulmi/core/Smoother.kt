package io.github.nenoxcz.sheeshmymulmi.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp

/**
 * A low-pass filter that opens up while something is really moving: tremor, which keeps changing
 * direction, is held back, and a push or a turn, which does not, comes through almost at once.
 */
internal class Smoother(size: Int, private val restHz: Double, private val hzPerUnit: Double, private val maxHz: Double) {
    private val trend = DoubleArray(size)
    private val first = DoubleArray(size)
    val value = DoubleArray(size)

    fun step(dt: Double, vararg input: Double) {
        var steady = 0.0
        for (i in value.indices) {
            trend[i] += (input[i] - trend[i]) * share(TREND_HZ, dt)
            steady = maxOf(steady, abs(trend[i]))
        }
        val k = share((restHz + hzPerUnit * steady).coerceAtMost(maxHz), dt)
        for (i in value.indices) {
            first[i] += (input[i] - first[i]) * k
            value[i] += (first[i] - value[i]) * k
        }
    }

    fun clear() {
        trend.fill(0.0)
        first.fill(0.0)
        value.fill(0.0)
    }

    private fun share(hz: Double, dt: Double) = 1 - exp(-2 * PI * hz * dt)

    private companion object {
        const val TREND_HZ = 2.0
    }
}
