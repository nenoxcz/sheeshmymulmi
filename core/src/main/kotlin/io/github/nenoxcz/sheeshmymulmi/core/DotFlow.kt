package io.github.nenoxcz.sheeshmymulmi.core

import kotlin.math.exp
import kotlin.math.hypot

/**
 * Moves the dots as if they had stayed behind outside the car: they stream against the
 * acceleration while it lasts and glide to a stop when it ends.
 *
 * Units are dp and seconds. Offsets grow to the right and down, like screen coordinates.
 */
class DotFlow {
    var offsetX = 0.0
        private set
    var offsetY = 0.0
        private set
    var velocityX = 0.0
        private set
    var velocityY = 0.0
        private set

    val moving get() = velocityX != 0.0 || velocityY != 0.0

    /** Advances by [dt] seconds. [right] and [forward] are in m/s². Returns true if the dots moved. */
    fun step(dt: Double, right: Double, forward: Double, strength: Double): Boolean {
        val glide = exp(-dt / GLIDE)
        // Exact solution of v' = -gain·a - v/GLIDE, so 60 Hz and 120 Hz screens look the same.
        val push = GAIN * strength * GLIDE * (1 - glide)
        var vx = velocityX * glide - right * push
        var vy = velocityY * glide + forward * push

        val speed = hypot(vx, vy)
        if (speed > MAX_SPEED) {
            vx *= MAX_SPEED / speed
            vy *= MAX_SPEED / speed
        }
        if (speed < REST_SPEED && right == 0.0 && forward == 0.0) {
            vx = 0.0
            vy = 0.0
        }
        val moved = moving || vx != 0.0 || vy != 0.0
        offsetX += (velocityX + vx) / 2 * dt
        offsetY += (velocityY + vy) / 2 * dt
        velocityX = vx
        velocityY = vy
        return moved
    }

    private companion object {
        const val GAIN = 190.0
        const val GLIDE = 0.6
        const val MAX_SPEED = 520.0
        const val REST_SPEED = 1.5
    }
}
