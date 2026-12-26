package io.github.nenoxcz.sheeshmymulmi.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DotTest {

    @Test fun `flow is the same at 60 and 120 frames per second`() {
        val ends = listOf(60, 120).map { fps ->
            val flow = DotFlow()
            repeat(fps) { flow.step(1.0 / fps, 1.0, -2.0, 1.0) }
            flow.offsetX to flow.offsetY
        }
        assertEquals(ends[0].first, ends[1].first, 1.0)
        assertEquals(ends[0].second, ends[1].second, 1.0)
    }

    @Test fun `flow stops completely so drawing can stop too`() {
        val flow = DotFlow()
        repeat(60) { flow.step(1 / 60.0, 0.0, 3.0, 1.0) }
        repeat(60 * 6) { flow.step(1 / 60.0, 0.0, 0.0, 1.0) }
        assertEquals(false, flow.moving)
        assertEquals(false, flow.step(1 / 60.0, 0.0, 0.0, 1.0))
    }

    @Test fun `dots stay in the edge band and leave the middle free`() {
        for (scattered in listOf(true, false)) for (all in listOf(true, false)) {
            val field = DotField(26.0, 5.0, 60.0, scattered, all)
            var count = 0
            field.forEach(400.0, 800.0, 0.0, 0.0, 400.0, 800.0, 12345.6, -9876.5) { x, y, _, _ ->
                count++
                val side = minOf(x, 400 - x)
                val end = minOf(y, 800 - y)
                assertTrue(side < 60 || all && end < 60)
            }
            assertTrue("count $count", count > 60)
        }
    }

    @Test fun `left and right edges mirror each other at rest`() {
        for (width in listOf(360.0, 393.0, 411.4, 800.0)) {
            val xs = sortedSetOf<Double>()
            DotField(30.0, 5.0, 66.0, scattered = false, allEdges = false)
                .forEach(width, 800.0, 0.0, 0.0, width, 800.0, 0.0, 0.0) { x, _, _, _ -> xs += x.toDouble() }
            assertEquals(xs.first(), width - xs.last(), 0.01)
            assertTrue("not cut off by the edge", xs.first() > 10)
        }
    }

    @Test fun `edge windows together show the same dots as the whole screen`() {
        val field = DotField(26.0, 5.0, 60.0, scattered = true, allEdges = false)
        fun dots(l: Double, r: Double) = buildSet {
            field.forEach(400.0, 800.0, l, 0.0, r, 800.0, 33.0, 71.0) { x, y, _, _ -> add(x to y) }
        }
        assertEquals(dots(0.0, 400.0), dots(0.0, 66.0) + dots(334.0, 400.0))
    }

    @Test fun `moving the sheet carries each dot along instead of reshuffling`() {
        val field = DotField(26.0, 5.0, 60.0, scattered = true, allEdges = false)
        fun ys(offset: Double) = buildList {
            field.forEach(400.0, 800.0, 0.0, 0.0, 60.0, 800.0, 0.0, offset) { x, y, _, _ -> add(x to y) }
        }
        val before = ys(100.0).filter { it.second in 50f..700f }
        val after = ys(103.0)
        assertTrue(before.all { (x, y) -> after.any { it.first == x && kotlin.math.abs(it.second - y - 3) < 0.01 } })
    }
}
