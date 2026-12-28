package io.github.nenoxcz.sheeshmymulmi.core

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.roundToLong

/**
 * Moves the dots as if they were fixed to the world outside. A push makes them stream the other
 * way and glide to a stop; rotation carries them along directly, without any delay of its own.
 *
 * Units are dp and seconds. Offsets grow to the right and down, like screen coordinates.
 */
class DotFlow {
    var offsetX = 0.0
        private set
    var offsetY = 0.0
        private set

    /** How far the dots on the right have slid down, and those on the left up, from twisting. */
    var skew = 0.0
        private set
    var velocityX = 0.0
        private set
    var velocityY = 0.0
        private set

    private var streamX = 0.0
    private var streamY = 0.0

    /**
     * Advances by [dt] seconds. [columnGap] is the distance after which the pattern looks the same
     * again sideways: at rest the dots ease to the nearest such place. Returns true if anything moved.
     */
    fun step(
        dt: Double,
        right: Double, forward: Double,
        sweepRight: Double, sweepUp: Double, twist: Double,
        strength: Double, columnGap: Double,
    ): Boolean {
        val glide = exp(-dt / GLIDE)
        // Exact solution of v' = -PUSH·a - v/GLIDE, so 60 Hz and 120 Hz screens look the same.
        val push = PUSH * strength * GLIDE * (1 - glide)
        streamX = streamX * glide - right * push
        streamY = streamY * glide + forward * push
        val quiet = right == 0.0 && forward == 0.0 && sweepRight == 0.0 && sweepUp == 0.0 && twist == 0.0
        if (quiet && hypot(streamX, streamY) < REST_SPEED) {
            streamX = 0.0
            streamY = 0.0
        }

        var vx = streamX + sweepRight * SWEEP * strength
        val vy = streamY - sweepUp * SWEEP * strength
        val home = (offsetX / columnGap).roundToLong() * columnGap - offsetX
        if (quiet && abs(streamX) < 20) vx += home / HOMING
        val scale = (MAX_SPEED / maxOf(hypot(vx, vy), 1e-9)).coerceAtMost(1.0)

        val before = Triple(offsetX, offsetY, skew)
        offsetX += (velocityX + vx * scale) / 2 * dt
        offsetY += (velocityY + vy * scale) / 2 * dt
        velocityX = vx * scale
        velocityY = vy * scale
        skew = (skew * exp(-dt / UNTWIST) + twist * TWIST * strength * dt).coerceIn(-MAX_SKEW, MAX_SKEW)

        if (quiet && streamX == 0.0 && streamY == 0.0 && abs(home) < 0.2 && abs(skew) < 0.5) {
            offsetX += home
            velocityX = 0.0
            velocityY = 0.0
            skew = 0.0
        }
        return before != Triple(offsetX, offsetY, skew)
    }

    private companion object {
        /** dp per second gained each second, for each m/s². */
        const val PUSH = 190.0
        const val GLIDE = 0.6

        /** dp for each radian: a phone turned by 30° moves the dots about 220 dp. */
        const val SWEEP = 420.0
        const val TWIST = 300.0
        const val UNTWIST = 1.0
        const val MAX_SKEW = 400.0
        const val HOMING = 0.8
        const val MAX_SPEED = 1600.0
        const val REST_SPEED = 1.5
    }
}
