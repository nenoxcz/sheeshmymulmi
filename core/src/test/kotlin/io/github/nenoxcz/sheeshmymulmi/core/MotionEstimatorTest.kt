package io.github.nenoxcz.sheeshmymulmi.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class MotionEstimatorTest {

    private val braking = Vec3(0.0, -2.5, 0.0)
    private val speedingUp = Vec3(0.0, 2.0, 0.0)
    private val pushRight = Vec3(2.0, 0.0, 0.0)

    private fun pulse(a: Vec3, to: Double = 2.0) = { t: Double -> if (t <= to) a else Vec3.ZERO }
    private fun wave(hz: Double, t: Double) = sin(2 * PI * hz * t)

    // --- Rotation ---

    @Test fun `turning the phone in the hand moves the dots the other way at once`() {
        for (pitch in listOf(0.0, 45.0, 90.0)) for (side in listOf(1.0, -1.0)) {
            val sim = DriveSimulator()
            sim.run(4.0, { Hold.at(pitch) })
            val from = sim.flow.offsetX
            // 30° to the right (or left) in 0.4 s.
            val s = sim.run(1.0, { t -> Hold.at(pitch, yaw = -side * 75 * t.coerceIn(0.0, 0.4)) })
            val moved = s.last().x - from
            assertEquals("pitch $pitch", -side * 220, moved, 45.0)
            val start = s.first { abs(it.x - from) > 5 }.t
            assertTrue("pitch $pitch: visible after $start s", start < 0.09)
        }
    }

    @Test fun `leaning the phone back and forth moves the dots down and up`() {
        val sim = DriveSimulator()
        sim.run(4.0, { Hold.at(40.0) })
        val from = sim.flow.offsetY
        val up = sim.run(1.0, { t -> Hold.at(40 + 75 * t.coerceIn(0.0, 0.4)) }).last().y
        assertEquals("top edge toward the person: the world slides down", 220.0, up - from, 60.0)
        val back = sim.run(1.0, { t -> Hold.at(70 - 75 * t.coerceIn(0.0, 0.4)) }).last().y
        assertEquals(from, back, 60.0)
    }

    @Test fun `turning the phone like a steering wheel skews the sides and evens out again`() {
        val sim = DriveSimulator()
        sim.run(4.0, { Hold.at(90.0) })
        val s = sim.run(8.0, { t -> Hold.at(90.0, roll = 100 * t.coerceIn(0.0, 0.4)) })
        // Clockwise: the world turns counterclockwise, so its right side goes up.
        assertTrue("skew ${s.minOf { it.skew }}", s.minOf { it.skew } < -120)
        assertEquals(0.0, s.last().skew, 0.0)
    }

    @Test fun `a car's turn sweeps with rotation and push together`() {
        for (side in listOf(1.0, -1.0)) {
            val sim = DriveSimulator()
            sim.run(5.0)
            val s = sim.run(3.0, { t -> Hold.at(50.0, yaw = -side * 17 * t) }) { t ->
                val h = -side * 17 * t * PI / 180
                Vec3(cos(h), sin(h), 0.0) * (2.0 * side)
            }
            assertTrue("vx ${s.last().vx}", s.last().vx * side < -260)
            assertTrue("vy ${s.last().vy}", abs(s.last().vy) < 80)
        }
    }

    @Test fun `rotation does not freeze a braking cue`() {
        val sim = DriveSimulator()
        sim.run(5.0)
        val s = sim.run(1.5, { t -> Hold.at(50.0, yaw = 80 * sin(2 * t)) }, pulse(braking))
        assertTrue(s.filter { it.t > 0.5 }.all { hypot(it.right, it.forward) > 1.5 })
    }

    // --- Pushes ---

    @Test fun `parked car gives exactly zero and the dots do not drift`() {
        val sim = DriveSimulator(gyroBias = Vec3(0.004, -0.004, 0.003))
        sim.run(20.0)
        val x = sim.flow.offsetX
        val y = sim.flow.offsetY
        val s = sim.run(120.0)
        assertTrue("moved", s.all { it.speed == 0.0 && it.x == x && it.y == y && it.skew == 0.0 })
    }

    @Test fun `braking is backward and streams the dots up the screen`() {
        val sim = DriveSimulator()
        sim.run(5.0)
        val end = sim.run(2.0, push = pulse(braking)).last()
        assertEquals(-2.5, end.forward, 0.3)
        assertEquals(0.0, end.right, 0.2)
        assertTrue("dots go up, was ${end.vy}", end.vy < -200)
    }

    @Test fun `speeding up streams the dots down the screen`() {
        val sim = DriveSimulator()
        sim.run(5.0)
        val end = sim.run(2.0, push = pulse(speedingUp)).last()
        assertEquals(2.0, end.forward, 0.3)
        assertTrue(end.vy > 160)
    }

    @Test fun `even a gentle push shows`() {
        val sim = DriveSimulator()
        sim.run(5.0)
        val end = sim.run(2.0, push = pulse(Vec3(0.0, 0.4, 0.0))).last()
        assertTrue("vy ${end.vy}", end.vy > 25)
    }

    @Test fun `works the same at any tilt and in every screen rotation`() {
        for (pitch in listOf(0.0, 20.0, 45.0, 70.0, 90.0, 105.0)) for (roll in listOf(-60.0, -20.0, 0.0, 20.0, 60.0)) for (q in 0..3) {
            val sim = DriveSimulator()
            sim.estimator.setScreenRotation(q)
            val hold = { _: Double -> Hold.at(pitch, roll, q) }
            sim.run(5.0, hold)
            val end = sim.run(2.0, hold, pulse(braking)).last()
            val where = "pitch $pitch roll $roll rotation $q"
            // A screen leaning to its right must show "up" leaning to its left, and so on.
            val lean = roll * PI / 180
            assertEquals(where, -2.5, end.forward * cos(lean) - end.right * sin(lean), 0.4)
            assertEquals(where, 0.0, end.right * cos(lean) + end.forward * sin(lean), 0.4)
        }
    }

    @Test fun `cue starts soon after the car does and ends soon after it`() {
        val sim = DriveSimulator()
        sim.run(5.0)
        val s = sim.run(5.0, push = pulse(braking))
        val start = s.first { abs(it.vy) > 20 }.t
        assertTrue("started after $start s", start < 0.16)
        assertTrue("${s.first { it.t >= 3.5 }.vy}", abs(s.first { it.t >= 3.5 }.vy) < 50)
        assertTrue(abs(s.last().vy) < 25)
    }

    @Test fun `long braking is not played backward after the car has stopped`() {
        val sim = DriveSimulator()
        sim.run(5.0)
        assertTrue("shown to the end", sim.run(6.0, push = { braking }).last().forward < -2.0)
        val after = sim.run(20.0).filter { it.t > 3 }
        assertTrue("peak ${after.maxOf { it.speed }}", after.maxOf { abs(it.vy) } < 20)
    }

    @Test fun `very long curve is forgotten soon after it ends`() {
        val sim = DriveSimulator()
        sim.run(5.0)
        sim.run(20.0, push = { pushRight })
        val after = sim.run(20.0).filter { it.t > 5 }
        val push = after.maxOf { hypot(it.right, it.forward) }
        assertTrue("push $push", push < 0.2)
    }

    @Test fun `recovers when started in the middle of braking`() {
        val sim = DriveSimulator()
        sim.run(3.0, push = { braking })
        assertEquals(0.0, sim.run(40.0).last().let { hypot(it.right, it.forward) }, 0.05)
    }

    // --- What must not show ---

    @Test fun `hand tremor does not make the dots jitter`() {
        val sim = DriveSimulator()
        sim.run(5.0)
        val s = sim.run(
            10.0,
            // A quarter of a degree about every axis, and shaking of up to 0.8 m/s².
            { t -> Hold.at(50 + 0.25 * wave(8.0, t), roll = 0.25 * wave(9.0, t), yaw = 0.25 * wave(7.0, t)) },
            { t -> Vec3(0.8 * wave(8.0, t), 0.8 * wave(9.0, t), 0.5 * wave(7.0, t)) },
        )
        // How far the dots go back and forth within any fifth of a second.
        val jitter = s.windowed(20).maxOf { w -> maxOf(w.maxOf { it.x } - w.minOf { it.x }, w.maxOf { it.y } - w.minOf { it.y }) }
        assertTrue("jitter $jitter dp", jitter < 1.0)
    }

    @Test fun `slow swaying of the hand while reading stays calm`() {
        val sim = DriveSimulator()
        sim.run(5.0)
        val s = sim.run(20.0, { t -> Hold.at(50 + 0.8 * wave(0.4, t), roll = 0.8 * wave(0.3, t)) })
        val sway = s.maxOf { it.y } - s.minOf { it.y }
        assertTrue("sway $sway dp", sway < 4)
    }

    @Test fun `bumps in the road do not move the dots`() {
        val sim = DriveSimulator()
        sim.run(5.0)
        val s = sim.run(10.0, push = { t -> Vec3(0.0, 0.0, 3 * wave(1.5, t)) })
        assertTrue("peak ${s.maxOf { it.speed }}", s.maxOf { it.speed } < 8)
    }

    @Test fun `leaning the phone is not mistaken for driving`() {
        val sim = DriveSimulator()
        sim.run(5.0, { Hold.at(30.0) })
        val s = sim.run(4.0, { t -> Hold.at(30.0 + 50 * t.coerceIn(0.0, 0.8)) })
        assertTrue("push ${s.maxOf { hypot(it.right, it.forward) }}", s.maxOf { hypot(it.right, it.forward) } < 0.4)
    }

    @Test fun `braking still shows through tremor and bumps`() {
        val sim = DriveSimulator()
        sim.run(5.0)
        val end = sim.run(2.0, push = { t -> braking + Vec3(0.6 * wave(8.0, t), 0.0, 1.5 * wave(6.0, t)) }).last()
        assertEquals(-2.5, end.forward, 0.6)
    }

    @Test fun `without a gyroscope pushes still work`() {
        val sim = DriveSimulator(withGyro = false)
        sim.run(5.0)
        assertTrue(sim.run(1.0, push = pulse(braking)).last().forward < -1.2)
    }

    @Test fun `result does not depend on the sensor rate`() {
        val ends = listOf(50, 100, 200).map { hz ->
            val sim = DriveSimulator(rateHz = hz)
            sim.run(5.0)
            sim.run(1.5, push = pulse(braking)).last().forward
        }
        assertTrue("$ends", ends.max() - ends.min() < 0.3)
    }
}
