package io.github.nenoxcz.sheeshmymulmi.core

import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Rotation from the phone's frame to the world's (x right, y forward, z up). */
class Rotation(private val r: Vec3, private val u: Vec3, private val out: Vec3) {
    fun toPhone(world: Vec3) = Vec3(world dot r, world dot u, world dot out)

    companion object {
        /** Lying flat on a lap at 0°, standing upright at 90°; [roll] leans it to its right. */
        fun held(pitchDeg: Double, rollDeg: Double = 0.0, quarterTurns: Int = 0): Rotation {
            val p = pitchDeg * PI / 180
            val right = Vec3(1.0, 0.0, 0.0)
            val up = Vec3(0.0, cos(p), sin(p))
            val out = right cross up
            val a = -rollDeg * PI / 180 + quarterTurns * PI / 2
            // Turning the phone counterclockwise, as the person sees it, about the screen's normal.
            val r = right * cos(a) + up * sin(a)
            val u = up * cos(a) - right * sin(a)
            return Rotation(r, u, out)
        }
    }
}

/** Feeds an estimator what the sensors of a phone in a car would report. */
class DriveSimulator(
    val estimator: MotionEstimator = MotionEstimator(),
    private val rateHz: Int = 50,
    private val noise: Double = 0.04,
    private val gyroBias: Vec3 = Vec3.ZERO,
    private val withGyro: Boolean = true,
) {
    private val random = Random(7)
    private var tick = 0L
    val flow = DotFlow()

    data class Sample(val t: Double, val right: Double, val forward: Double, val vx: Double, val vy: Double)

    fun run(
        seconds: Double,
        hold: (Double) -> Rotation = { Rotation.held(50.0) },
        spin: (Double) -> Vec3 = { Vec3.ZERO },
        carAcceleration: (Double) -> Vec3 = { Vec3.ZERO },
    ): List<Sample> {
        val dt = 1.0 / rateHz
        return List((seconds * rateHz).toInt()) { i ->
            val t = i * dt
            val ns = ++tick * 1_000_000_000L / rateHz
            val w = spin(t) + gyroBias
            if (withGyro) estimator.onGyro(ns, w.x + n() * 0.05, w.y + n() * 0.05, w.z + n() * 0.05)
            val a = hold(t).toPhone(carAcceleration(t) + Vec3(0.0, 0.0, 9.81))
            estimator.onAccel(ns, a.x + n(), a.y + n(), a.z + n())
            flow.step(dt, estimator.right, estimator.forward, 1.0)
            Sample(t, estimator.right, estimator.forward, flow.velocityX, flow.velocityY)
        }
    }

    private fun n() = random.nextGaussian() * noise
}
