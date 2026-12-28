package io.github.nenoxcz.sheeshmymulmi.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class DotTest {

    private class Dot(val x: Double, val y: Double, val r: Double)

    private fun DotField.dots(width: Double, x: Double = 0.0, y: Double = 0.0, skew: Double = 0.0, from: Double = 0.0) = buildList {
        forEach(from, width, x, y, skew) { dx, dy, r -> add(Dot(dx.toDouble(), dy.toDouble(), r.toDouble())) }
    }

    @Test fun `at rest a few whole dots stand in one column on each side`() {
        for ((w, h) in listOf(360.0 to 780.0, 393.0 to 852.0, 411.4 to 914.0)) {
            val dots = DotField(w, h, 6.0, 210.0).dots(w)
            val (left, right) = dots.partition { it.x < w / 2 }
            assertEquals("$w", 4, left.size)
            assertEquals(1, left.map { it.x }.distinct().size)
            assertTrue(left.all { abs(it.r - 6) < 0.01 && it.x > 15 })
            assertEquals(left.map { it.y }, right.map { it.y })
            assertEquals(left[0].x, w - right[0].x, 0.01)
        }
    }

    @Test fun `the middle of the screen stays free however the dots move`() {
        val field = DotField(400.0, 800.0, 8.5, 130.0)
        for (i in 0..200) for (d in field.dots(400.0, i * 3.7, i * -11.3, i * 1.9)) {
            assertTrue(minOf(d.x, 400 - d.x) < field.band)
        }
        assertTrue(field.band < 75)
    }

    @Test fun `dots move smoothly and never pop in or out`() {
        val field = DotField(400.0, 800.0, 6.0, 210.0)
        var before = field.dots(400.0)
        for (i in 1..400) {
            val now = field.dots(400.0, i * 1.0, i * 0.7)
            for (d in now) {
                val known = before.any { abs(d.x - it.x - 1) < 0.01 && abs(d.y - it.y - 0.7) < 0.01 }
                val entering = d.r < 0.6 || d.x < 1 || d.y < 1
                assertTrue("dot at ${d.x}, ${d.y} r ${d.r}", known || entering)
            }
            before = now
        }
    }

    private fun DotFlow.go(fps: Int, seconds: Double, right: Double = 0.0, forward: Double = 0.0, sweep: Double = 0.0) {
        repeat((fps * seconds).toInt()) { step(1.0 / fps, right, forward, sweep, 0.0, 0.0, 1.0, 44.0) }
    }

    @Test fun `flow is the same at 60 and 120 frames per second`() {
        val ends = listOf(60, 120).map { fps -> DotFlow().apply { go(fps, 1.0, 1.0, -2.0, 0.5) } }
        assertEquals(ends[0].offsetX, ends[1].offsetX, 1.5)
        assertEquals(ends[0].offsetY, ends[1].offsetY, 1.5)
    }

    @Test fun `flow comes to rest in a tidy place, so drawing can stop too`() {
        val flow = DotFlow()
        flow.go(60, 0.8, right = 2.0, forward = 1.0)
        flow.go(60, 8.0)
        assertFalse(flow.step(1 / 60.0, 0.0, 0.0, 0.0, 0.0, 0.0, 1.0, 44.0))
        assertEquals(0.0, abs(flow.offsetX) % 44.0, 1e-6)
    }
}
