package io.github.nenoxcz.sheeshmymulmi.core

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * A few dots along the left and right edges: one column on each side at rest. They belong to an
 * endless staggered pattern, so whatever slides off the screen is followed by the next dot, which
 * grows in at the inner border of the band. Units are dp.
 */
class DotField(
    private val width: Double,
    private val height: Double,
    private val radius: Double,
    rowGap: Double,
) {
    fun interface Sink {
        fun dot(x: Float, y: Float, radius: Float)
    }

    /** An odd number of columns, so that both sides show the same rows. */
    private val columns = 2 * max(1, ((width / COLUMN_GAP - 1) / 2).roundToInt()) + 1
    private val rows = max(2, (height / rowGap).roundToInt())
    val columnGap = width / columns
    private val rowGap = height / rows

    /** How far the dots reach in from either edge. */
    val band = columnGap * 1.5

    /**
     * Reports every visible dot that can touch the window from [left] to [right], in coordinates
     * of the whole screen, so the two edge windows line up.
     */
    fun forEach(left: Double, right: Double, offsetX: Double, offsetY: Double, skew: Double, sink: Sink) {
        val firstCol = floor((left - radius - offsetX) / columnGap).toLong()
        val lastCol = floor((right + radius - offsetX) / columnGap).toLong()
        for (col in firstCol..lastCol) {
            val x = (col + 0.5) * columnGap + offsetX
            val r = radius * size(min(x, width - x))
            if (r < 0.3 || x + r < left || x - r > right) continue
            val stagger = if (col and 1L == 0L) 0.5 else 0.0
            val slide = offsetY + if (x < width / 2) -skew else skew
            val firstRow = floor((-radius - slide) / rowGap - stagger).toLong()
            val lastRow = floor((height + radius - slide) / rowGap - stagger).toLong() + 1
            for (row in firstRow..lastRow) {
                val y = (row + stagger) * rowGap + slide
                if (y > -radius && y < height + radius) sink.dot(x.toFloat(), y.toFloat(), r.toFloat())
            }
        }
    }

    /** Full size out to a little past the resting column, nothing where the next column rests. */
    private fun size(fromEdge: Double) = 1 - smoothstep(columnGap * 0.75, band, fromEdge)

    private companion object {
        const val COLUMN_GAP = 44.0
    }
}
