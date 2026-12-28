package io.github.nenoxcz.sheeshmymulmi.core

import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** How a phone is held: its right, up and out-of-the-screen axes in the world (x right, y forward, z up). */
class Hold(val right: Vec3, val up: Vec3, val out: Vec3) {
    fun toPhone(world: Vec3) = Vec3(world dot right, world dot up, world dot out)

    companion object {
        /**
         * Lying flat on a lap at [pitch] 0°, standing upright at 90°; [roll] leans it to its right
         * and [yaw] turns it, or the car it is in, to the left, all in degrees.
         */
        fun at(pitch: Double, roll: Double = 0.0, quarterTurns: Int = 0, yaw: Double = 0.0): Hold {
            val p = pitch * PI / 180
            val right = Vec3(1.0, 0.0, 0.0)
            val up = Vec3(0.0, cos(p), sin(p))
            val out = right cross up
            val a = -roll * PI / 180 + quarterTurns * PI / 2
            val h = yaw * PI / 180
            fun turn(v: Vec3) = Vec3(v.x * cos(h) - v.y * sin(h), v.x * sin(h) + v.y * cos(h), v.z)
            return Hold(turn(right * cos(a) + up * sin(a)), turn(up * cos(a) - right * sin(a)), turn(out))
        }
    }
}

/** Feeds an estimator what the sensors of a phone in a car would report. */
class DriveSimulator(
    val estimator: MotionEstimator = MotionEstimator(),
    private val rateHz: Int = 100,
    private val noise: Double = 0.04,
    private val gyroBias: Vec3 = Vec3.ZERO,
    private val withGyro: Boolean = true,
) {
    private val random = Random(7)
    private var tick = 0L
    val flow = DotFlow()

    class Sample(
        val t: Double, val right: Double, val forward: Double,
        val x: Double, val y: Double, val skew: Double, val vx: Double, val vy: Double,
    ) {
        val speed get() = hypot(vx, vy)
    }

    /** [push] is the car's acceleration in the world's frame. */
    fun run(
        seconds: Double,
        hold: (Double) -> Hold = { Hold.at(50.0) },
        push: (Double) -> Vec3 = { Vec3.ZERO },
    ): List<Sample> {
        val dt = 1.0 / rateHz
        return List((seconds * rateHz).toInt()) { i ->
            val t = i * dt
            val ns = ++tick * 1_000_000_000L / rateHz
            val now = hold(t)
            if (withGyro) {
                val w = now.toPhone(spin(hold(t - dt), now, dt)) + gyroBias
                estimator.onGyro(ns, w.x + n() * 0.05, w.y + n() * 0.05, w.z + n() * 0.05)
            }
            val a = now.toPhone(push(t) + Vec3(0.0, 0.0, 9.81))
            estimator.onAccel(ns, a.x + n(), a.y + n(), a.z + n())
            val e = estimator
            flow.step(dt, e.right, e.forward, e.sweepRight, e.sweepUp, e.twist, 1.0, 44.0)
            Sample(t, e.right, e.forward, flow.offsetX, flow.offsetY, flow.skew, flow.velocityX, flow.velocityY)
        }
    }

    private fun spin(a: Hold, b: Hold, dt: Double) =
        ((a.right cross b.right) + (a.up cross b.up) + (a.out cross b.out)) * (0.5 / dt)

    private fun n() = random.nextGaussian() * noise
}
