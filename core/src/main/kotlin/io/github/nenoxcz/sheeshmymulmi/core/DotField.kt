package io.github.nenoxcz.sheeshmymulmi.core

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** An endless sheet of dots seen only through a band along the screen's edges. Units are dp. */
class DotField(
    private val spacing: Double,
    private val radius: Double,
    val band: Double,
    private val scattered: Boolean,
    private val allEdges: Boolean,
) {
    fun interface Sink {
        fun dot(x: Float, y: Float, radius: Float, alpha: Float)
    }

    /**
     * Reports every visible dot whose circle can touch the given window. All coordinates are
     * those of the whole [width] × [height] screen, so separate edge windows line up.
     */
    fun forEach(
        width: Double, height: Double,
        left: Double, top: Double, right: Double, bottom: Double,
        offsetX: Double, offsetY: Double,
        sink: Sink,
    ) {
        val reach = radius + spacing * JITTER
        // Stretched a little to fit a whole number of times, so opposite edges mirror each other.
        val gapX = width / max(1.0, (width / spacing).roundToInt().toDouble())
        val gapY = height / max(1.0, (height / spacing).roundToInt().toDouble())
        val firstCol = floor((left - reach - offsetX) / gapX).toLong()
        val lastCol = floor((right + reach - offsetX) / gapX).toLong()
        val firstRow = floor((top - reach - offsetY) / gapY).toLong()
        val lastRow = floor((bottom + reach - offsetY) / gapY).toLong()
        for (row in firstRow..lastRow) for (col in firstCol..lastCol) {
            var x = (col + 0.5) * gapX + offsetX
            var y = (row + 0.5) * gapY + offsetY
            var size = 1.0
            if (scattered) {
                val h = hash(col, row)
                x += (unit(h) - 0.5) * 2 * JITTER * spacing
                y += (unit(h shr 16) - 0.5) * 2 * JITTER * spacing
                size = 0.6 + 0.6 * unit(h shr 32)
            }
            var edge = min(x, width - x)
            if (allEdges) edge = min(edge, min(y, height - y))
            val near = 1 - smoothstep(band * 0.3, band, edge)
            if (near <= 0.02) continue
            val r = radius * size * (0.45 + 0.55 * near)
            if (x + r < left || x - r > right || y + r < top || y - r > bottom) continue
            sink.dot(x.toFloat(), y.toFloat(), r.toFloat(), near.toFloat())
        }
    }

    private fun unit(h: Long) = (h and 0xFFFF) / 65535.0

    private fun hash(a: Long, b: Long): Long {
        var h = a * -0x61c8864680b583ebL + b * -0x3d4d51c2d82b14b1L
        h = (h xor (h ushr 30)) * -0x40a7b892e31b1a47L
        h = (h xor (h ushr 27)) * -0x6b2fb644ecceee15L
        return h xor (h ushr 31)
    }

    private companion object {
        const val JITTER = 0.32
    }
}
