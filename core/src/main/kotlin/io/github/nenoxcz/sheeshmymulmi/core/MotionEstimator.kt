package io.github.nenoxcz.sheeshmymulmi.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.min

/**
 * Turns raw accelerometer and gyroscope samples into the vehicle's horizontal acceleration
 * as the person holding the phone feels it, in m/s², laid out on the screen: [forward] points
 * up the screen and [right] to its right, turned to match if the screen itself leans sideways.
 *
 * How it separates the vehicle from everything else:
 *  - Gravity: "up" is tracked with the gyroscope and only slowly corrected by the
 *    accelerometer, so tilting the phone does not look like acceleration.
 *  - Bumps: only the horizontal part is used.
 *  - Hand shake: a low-pass filter keeps the slow pushes of a car and drops tremor. Fast
 *    rotation (nobody's car pitches at 90°/s) closes a gate until the hand is calm again.
 *  - Noise: a soft dead zone makes a standing car read exactly zero.
 *
 * Vectors are in Android's sensor frame (x right, y up, z out of the screen, for the phone's
 * natural orientation). [setScreenRotation] maps them to what is currently right and up.
 */
class MotionEstimator {

    var right = 0.0
        private set
    var forward = 0.0
        private set

    private var up: Vec3? = null
    private var gyroBias = Vec3.ZERO
    private var spin = Vec3.ZERO
    private var hasGyro = false

    private var screenRight = Vec3(1.0, 0.0, 0.0)
    private var screenUp = Vec3(0.0, 1.0, 0.0)
    private var heading: Vec3? = null

    private var lastAccelNs = 0L
    private var lastGyroNs = 0L
    private var age = 0.0

    private var gate = 1.0
    private var residual = 0.0
    private var pushAge = 0.0
    private var mistaken = false
    private var restAge = 0.0
    private var restForce = 9.81
    private var force = 9.81
    private var shake = 0.0
    private var r1 = 0.0
    private var f1 = 0.0
    private var r2 = 0.0
    private var f2 = 0.0

    /** [quarterTurns] is the value of Android's Display.getRotation(): 0, 1, 2 or 3. */
    fun setScreenRotation(quarterTurns: Int) {
        val (r, u) = when (quarterTurns and 3) {
            1 -> Vec3(0.0, -1.0, 0.0) to Vec3(1.0, 0.0, 0.0)
            2 -> Vec3(-1.0, 0.0, 0.0) to Vec3(0.0, -1.0, 0.0)
            3 -> Vec3(0.0, 1.0, 0.0) to Vec3(-1.0, 0.0, 0.0)
            else -> Vec3(1.0, 0.0, 0.0) to Vec3(0.0, 1.0, 0.0)
        }
        if (r == screenRight) return
        screenRight = r
        screenUp = u
        heading = null
        clearOutput()
    }

    fun reset() {
        up = null
        heading = null
        spin = Vec3.ZERO
        lastAccelNs = 0L
        lastGyroNs = 0L
        age = 0.0
        gate = 1.0
        residual = 0.0
        pushAge = 0.0
        mistaken = false
        restAge = 0.0
        shake = 0.0
        clearOutput()
    }

    fun onGyro(timestampNs: Long, x: Double, y: Double, z: Double) {
        hasGyro = true
        val w = Vec3(x, y, z) - gyroBias
        spin = w
        val last = lastGyroNs
        lastGyroNs = timestampNs
        val u = up ?: return
        if (last == 0L) return
        val dt = (timestampNs - last) * 1e-9
        if (dt <= 0 || dt > MAX_GAP) return
        // A direction fixed in the world turns the other way as seen from the phone.
        val turned = u - (w cross u) * dt
        up = turned * (1 / turned.length)
    }

    fun onAccel(timestampNs: Long, x: Double, y: Double, z: Double) {
        val a = Vec3(x, y, z)
        if (a.length < 1.0) return
        val measuredUp = a * (1 / a.length)

        val last = lastAccelNs
        lastAccelNs = timestampNs
        val dt = (timestampNs - last) * 1e-9
        val known = up
        if (known == null || last == 0L || dt <= 0 || dt > MAX_GAP) {
            up = measuredUp
            age = 0.0
            force = a.length
            clearOutput()
            return
        }
        age += dt

        val horizontal = a.flattenedAgainst(known)
        residual += (horizontal.length - residual) * min(1.0, dt / 0.4)
        force += (a.length - force) * min(1.0, dt / 0.5)
        val u = correctUp(known, measuredUp, dt)

        // The screen direction that looks "up" to the person. Upright, gravity tells, however far
        // the phone leans; lying flat, nothing does, so the screen's own top edge is used.
        val plane = u.flattenedAgainst(OUT)
        val upright = smoothstep(0.2, 0.5, plane.length)
        val blended = screenUp * (1 - upright) + plane * (upright / maxOf(plane.length, 1e-6))
        val seenUp = if (blended.length > 0.1) blended * (1 / blended.length) else screenUp
        val seenRight = seenUp cross OUT

        updateHeading(u, seenUp)
        val f = heading ?: return
        val r = f cross u
        val feltRight = horizontal dot r
        val feltForward = horizontal dot f
        val onScreen = seenRight * feltRight + seenUp * feltForward
        val rawRight = onScreen dot screenRight
        val rawForward = onScreen dot screenUp

        updateGate(u, hypot(rawRight - r2, rawForward - f2), dt)

        val k = 1 - exp(-2 * PI * CUTOFF_HZ * dt)
        r1 += (rawRight * gate - r1) * k
        f1 += (rawForward * gate - f1) * k
        r2 += (r1 - r2) * k
        f2 += (f1 - f2) * k

        val size = hypot(r2, f2)
        val pass = smoothstep(DEAD_ZONE, DEAD_ZONE * 3, size)
        right = r2 * pass
        forward = f2 * pass
    }

    /**
     * Pulls the tracked "up" toward the accelerometer: steadily at rest, hardly at all during a
     * push, because a long braking would otherwise be learned as a tilt and played backward when
     * the car stops.
     */
    private fun correctUp(u: Vec3, measured: Vec3, dt: Double): Vec3 {
        if (residual < 0.15) {
            restAge += dt
            restForce += (force - restForce) * min(1.0, dt / min(5.0, restAge))
        }
        pushAge = if (residual > 0.3) pushAge + dt else 0.0
        // A real push adds to gravity, so the total grows; a wrongly tracked tilt leaves it as it was.
        val expected = residual * residual / (2 * restForce)
        if (residual > 0.9) mistaken = restAge > 1 && force - restForce < 0.35 * expected
        if (residual < 0.2) mistaken = false
        val rate = when {
            !hasGyro -> 1 / 2.5
            age < WARM_UP -> 1 / 0.6
            else -> {
                val pushed = if (mistaken) 1 / 0.8 else if (pushAge < 10) 1 / 60.0 else 1 / 6.0
                0.5 + (pushed - 0.5) * smoothstep(0.15, 0.4, residual)
            }
        }
        val error = u cross measured
        if (hasGyro && age > WARM_UP && residual < 0.3) {
            val b = gyroBias + error * (0.05 * dt)
            gyroBias = Vec3(
                b.x.coerceIn(-MAX_BIAS, MAX_BIAS),
                b.y.coerceIn(-MAX_BIAS, MAX_BIAS),
                b.z.coerceIn(-MAX_BIAS, MAX_BIAS),
            )
        }
        val next = u + (error cross u) * min(1.0, dt * rate)
        return (next * (1 / next.length)).also { up = it }
    }

    /**
     * "Forward" is where the person looks past the phone: the top edge when it lies flat, the
     * back of the phone when it stands upright, and a blend in between.
     */
    private fun updateHeading(u: Vec3, seenUp: Vec3) {
        val f = (seenUp - OUT).flattenedAgainst(u)
        val n = f.length
        if (n > 0.35 || heading == null && n > 1e-3) {
            heading = f * (1 / n)
        } else {
            heading?.flattenedAgainst(u)?.let { if (it.length > 1e-3) heading = it * (1 / it.length) }
        }
    }

    private fun updateGate(u: Vec3, jitter: Double, dt: Double) {
        shake += (jitter - shake) * min(1.0, dt / 0.25)
        val yaw = abs(spin dot u)
        val tilt = spin.flattenedAgainst(u).length
        val target = (1 - smoothstep(0.5, 1.5, tilt)) *
            (1 - smoothstep(1.2, 2.5, yaw)) *
            (1 - smoothstep(2.5, 5.0, shake)) *
            (if (age < SETTLE) 0.0 else 1.0)
        gate = if (target < gate) target else gate + (target - gate) * min(1.0, dt / 0.35)
    }

    private fun clearOutput() {
        r1 = 0.0
        f1 = 0.0
        r2 = 0.0
        f2 = 0.0
        right = 0.0
        forward = 0.0
    }

    private companion object {
        /** Out of the screen, toward the person. */
        val OUT = Vec3(0.0, 0.0, 1.0)

        const val MAX_GAP = 0.5
        const val CUTOFF_HZ = 1.6
        const val DEAD_ZONE = 0.12
        const val WARM_UP = 2.0
        const val SETTLE = 0.4
        const val MAX_BIAS = 0.05
    }
}
