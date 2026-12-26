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
    private val turningRight = Vec3(2.0, 0.0, 0.0)

    private fun pulse(a: Vec3, from: Double = 0.0, to: Double = 2.0) =
        { t: Double -> if (t in from..to) a else Vec3.ZERO }

    private fun List<DriveSimulator.Sample>.peakSpeed() = maxOf { hypot(it.vx, it.vy) }

    @Test fun `parked car gives exactly zero and the dots do not drift`() {
        val sim = DriveSimulator(gyroBias = Vec3(0.004, -0.004, 0.003))
        sim.run(10.0)
        val before = sim.flow.offsetX to sim.flow.offsetY
        val s = sim.run(120.0)
        assertEquals(0.0, s.maxOf { hypot(it.right, it.forward) }, 0.0)
        assertEquals(before, sim.flow.offsetX to sim.flow.offsetY)
    }

    @Test fun `braking is backward and streams the dots up the screen`() {
        val sim = DriveSimulator()
        sim.run(5.0)
        val end = sim.run(2.0, carAcceleration = pulse(braking)).last()
        assertEquals(-2.5, end.forward, 0.4)
        assertEquals(0.0, end.right, 0.2)
        assertTrue("dots go up, was ${end.vy}", end.vy < -150)
    }

    @Test fun `speeding up streams the dots down the screen`() {
        val sim = DriveSimulator()
        sim.run(5.0)
        val end = sim.run(2.0, carAcceleration = pulse(speedingUp)).last()
        assertEquals(2.0, end.forward, 0.35)
        assertTrue(end.vy > 120)
    }

    @Test fun `right turn streams the dots left and left turn streams them right`() {
        for (side in listOf(1.0, -1.0)) {
            val sim = DriveSimulator()
            sim.run(5.0)
            val yaw = Rotation.held(50.0).toPhone(Vec3(0.0, 0.0, -0.3 * side))
            val end = sim.run(2.0, spin = { yaw }, carAcceleration = pulse(turningRight * side)).last()
            assertEquals(2.0 * side, end.right, 0.35)
            assertTrue(end.vx * side < -120)
        }
    }

    @Test fun `works the same at any tilt and in every screen rotation`() {
        for (pitch in listOf(0.0, 20.0, 45.0, 70.0, 90.0, 105.0)) for (roll in listOf(-60.0, -20.0, 0.0, 20.0, 60.0)) for (q in 0..3) {
            val sim = DriveSimulator()
            sim.estimator.setScreenRotation(q)
            val hold = { _: Double -> Rotation.held(pitch, roll, q) }
            sim.run(5.0, hold)
            val end = sim.run(2.0, hold, carAcceleration = pulse(braking)).last()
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
        val s = sim.run(5.0, carAcceleration = pulse(braking))
        val start = s.first { abs(it.vy) > 20 }.t
        assertTrue("started after $start s", start < 0.25)
        assertTrue(abs(s.first { it.t >= 3.5 }.vy) < 45)
        assertTrue(abs(s.last().vy) < 25)
    }

    @Test fun `hand tremor hardly moves the dots`() {
        val sim = DriveSimulator()
        sim.run(5.0)
        val s = sim.run(10.0, carAcceleration = { t ->
            Vec3(0.8 * sin(2 * PI * 8 * t), 0.8 * sin(2 * PI * 9 * t), 0.5 * sin(2 * PI * 7 * t))
        })
        assertTrue("peak ${s.peakSpeed()}", s.peakSpeed() < 8)
    }

    @Test fun `bumps in the road do not move the dots`() {
        val sim = DriveSimulator()
        sim.run(5.0)
        val s = sim.run(10.0, carAcceleration = { t -> Vec3(0.0, 0.0, 3 * sin(2 * PI * 1.5 * t)) })
        assertTrue("peak ${s.peakSpeed()}", s.peakSpeed() < 8)
    }

    @Test fun `tilting the phone by hand is not mistaken for driving`() {
        val sim = DriveSimulator()
        sim.run(5.0, { Rotation.held(30.0) })
        // 40° in 0.8 s, about the phone's x axis.
        val rate = 50.0
        val s = sim.run(
            4.0,
            hold = { t -> Rotation.held(30.0 + rate * t.coerceAtMost(0.8)) },
            spin = { t -> if (t <= 0.8) Vec3(rate * PI / 180, 0.0, 0.0) else Vec3.ZERO },
        )
        assertTrue("peak ${s.peakSpeed()}", s.peakSpeed() < 40)
    }

    @Test fun `braking still shows through tremor and bumps`() {
        val sim = DriveSimulator()
        sim.run(5.0)
        val end = sim.run(2.0, carAcceleration = { t ->
            braking + Vec3(0.6 * sin(2 * PI * 8 * t), 0.0, 1.5 * sin(2 * PI * 6 * t))
        }).last()
        assertEquals(-2.5, end.forward, 0.6)
    }

    @Test fun `long braking is not played backward after the car has stopped`() {
        val sim = DriveSimulator()
        sim.run(5.0)
        sim.run(6.0, carAcceleration = { braking })
        val after = sim.run(20.0).filter { it.t > 3 }
        assertTrue("peak ${after.peakSpeed()}", after.peakSpeed() < 20)
        assertTrue("shown to the end", DriveSimulator().run {
            run(5.0)
            run(6.0, carAcceleration = { braking }).last().forward < -2.0
        })
    }

    @Test fun `very long curve is forgotten soon after it ends`() {
        val sim = DriveSimulator()
        sim.run(5.0)
        sim.run(20.0, carAcceleration = { turningRight })
        val after = sim.run(20.0).filter { it.t > 5 }
        assertTrue("peak ${after.peakSpeed()}", after.peakSpeed() < 20)
        assertTrue("last ${after.last()}", hypot(after.last().vx, after.last().vy) < 10)
    }

    @Test fun `long motorway curve keeps showing for several seconds`() {
        val sim = DriveSimulator()
        sim.run(5.0)
        val s = sim.run(6.0, carAcceleration = { turningRight })
        assertTrue("still ${s.last().right}", s.last().right > 1.0)
    }

    @Test fun `recovers when started in the middle of braking`() {
        val sim = DriveSimulator()
        sim.run(3.0, carAcceleration = { braking })
        val s = sim.run(40.0)
        assertEquals(0.0, hypot(s.last().right, s.last().forward), 0.05)
    }

    @Test fun `works without a gyroscope`() {
        val sim = DriveSimulator(withGyro = false)
        sim.run(5.0)
        val s = sim.run(1.0, carAcceleration = pulse(braking))
        assertTrue(s.last().forward < -1.2)
    }

    @Test fun `result does not depend on the sensor rate`() {
        val ends = listOf(50, 100, 200).map { hz ->
            val sim = DriveSimulator(rateHz = hz)
            sim.run(5.0)
            sim.run(1.5, carAcceleration = pulse(braking)).last().forward
        }
        assertTrue("$ends", ends.max() - ends.min() < 0.3)
    }
}
