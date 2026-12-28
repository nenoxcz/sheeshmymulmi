package io.github.nenoxcz.sheeshmymulmi.core

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/**
 * Turns raw accelerometer and gyroscope samples into the two things the dots react to:
 *
 *  - the push of the vehicle, [right] and [forward], in m/s². Gravity is tracked with the
 *    gyroscope and only slowly corrected by the accelerometer, so tilting the phone does not look
 *    like braking. Only the horizontal part is used, so bumps in the road stay out.
 *  - rotation, [sweepRight], [sweepUp] and [twist], in rad/s: how the world outside would slide
 *    across the screen if the phone were a window. A car turning right and a hand turning the
 *    phone right both sweep it to the left.
 *
 * All of it is laid out on the screen as the person sees it. Vectors are in Android's sensor frame
 * (x right, y up, z out of the screen, for the phone's natural orientation).
 */
class MotionEstimator {

    /** Push toward the right edge of the screen. */
    var right = 0.0
        private set

    /** Push away from the person, drawn as up the screen. */
    var forward = 0.0
        private set

    var sweepRight = 0.0
        private set
    var sweepUp = 0.0
        private set

    /** Counterclockwise turning of the phone in the plane of its screen. */
    var twist = 0.0
        private set

    val still get() = right == 0.0 && forward == 0.0 && sweepRight == 0.0 && sweepUp == 0.0 && twist == 0.0

    private var up: Vec3? = null
    private var gyroBias = Vec3.ZERO
    private var hasGyro = false

    private var screenRight = Vec3(1.0, 0.0, 0.0)
    private var screenUp = Vec3(0.0, 1.0, 0.0)
    private var heading: Vec3? = null

    private var lastAccelNs = 0L
    private var lastGyroNs = 0L
    private var age = 0.0

    private var residual = 0.0
    private var pushAge = 0.0
    private var mistaken = false
    private var peak = 0.0
    private var restAge = 0.0
    private var restForce = 9.81
    private var force = 9.81

    private val push = Smoother(2, restHz = 1.0, hzPerUnit = 2.5, maxHz = 6.0)
    private val rotation = Smoother(4, restHz = 1.0, hzPerUnit = 12.0, maxHz = 15.0)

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
        lastAccelNs = 0L
        lastGyroNs = 0L
        age = 0.0
        residual = 0.0
        pushAge = 0.0
        mistaken = false
        peak = 0.0
        restAge = 0.0
        clearOutput()
    }

    fun onGyro(timestampNs: Long, x: Double, y: Double, z: Double) {
        hasGyro = true
        val w = Vec3(x, y, z) - gyroBias
        val last = lastGyroNs
        lastGyroNs = timestampNs
        val before = up ?: return
        if (last == 0L) return
        val dt = (timestampNs - last) * 1e-9
        if (dt <= 0 || dt > MAX_GAP) return
        // A direction fixed in the world turns the other way as seen from the phone.
        val turned = before - (w cross before) * dt
        val u = turned * (1 / turned.length)
        up = u

        // Turning about the vertical sweeps sideways however the phone is held: that is a car's
        // turn. The rest is the phone leaning, seen from the phone itself.
        val spin = w dot u
        val away = w - u * spin
        rotation.step(dt, spin, away dot screenRight, away dot screenUp, away dot OUT)
        val (s, x1, y1, z1) = rotation.value
        // Hands sway all the time while reading; cars only turn on purpose.
        val turn = s * smoothstep(0.015, 0.05, abs(s))
        val lean = smoothstep(0.04, 0.16, Vec3(x1, y1, z1).length)
        val sideways = seenRight(u) * turn
        sweepRight = (sideways dot screenRight) + y1 * lean
        sweepUp = (sideways dot screenUp) - x1 * lean
        twist = z1 * lean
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

        val seenRight = seenRight(u)
        val seenUp = OUT cross seenRight
        updateHeading(u, seenUp)
        val f = heading ?: return
        val r = f cross u
        val onScreen = seenRight * (horizontal dot r) + seenUp * (horizontal dot f)

        val settled = if (age < SETTLE) 0.0 else 1.0
        push.step(dt, (onScreen dot screenRight) * settled, (onScreen dot screenUp) * settled)
        val (pr, pf) = push.value
        val pass = smoothstep(0.07, 0.2, hypot(pr, pf))
        right = pr * pass
        forward = pf * pass
    }

    /**
     * The screen direction that looks "right" to the person. Upright, gravity tells, however far
     * the phone leans; lying flat, nothing does, so the screen's own right edge is used.
     */
    private fun seenRight(u: Vec3): Vec3 {
        val plane = u.flattenedAgainst(OUT)
        val upright = smoothstep(0.2, 0.5, plane.length)
        val blended = screenUp * (1 - upright) + plane * (upright / maxOf(plane.length, 1e-6))
        val seenUp = if (blended.length > 0.1) blended * (1 / blended.length) else screenUp
        return seenUp cross OUT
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
        // What little is left right after a strong push is mostly the tilt it was mistaken for.
        peak = maxOf(residual, peak * (1 - dt / 3))
        val rate = when {
            !hasGyro -> 1 / 2.5
            age < WARM_UP -> 1 / 0.6
            peak > 1 && residual < 0.3 * peak -> 1 / 0.6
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

    private fun clearOutput() {
        push.clear()
        rotation.clear()
        right = 0.0
        forward = 0.0
        sweepRight = 0.0
        sweepUp = 0.0
        twist = 0.0
    }

    private companion object {
        /** Out of the screen, toward the person. */
        val OUT = Vec3(0.0, 0.0, 1.0)

        const val MAX_GAP = 0.5
        const val WARM_UP = 2.0
        const val SETTLE = 0.4
        const val MAX_BIAS = 0.05
    }
}
