package io.github.nenoxcz.sheeshmymulmi.core

import kotlin.math.sqrt

data class Vec3(val x: Double, val y: Double, val z: Double) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun times(k: Double) = Vec3(x * k, y * k, z * k)
    infix fun dot(o: Vec3) = x * o.x + y * o.y + z * o.z
    infix fun cross(o: Vec3) = Vec3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    val length get() = sqrt(this dot this)

    /** This vector with its part along the unit vector [n] taken out. */
    fun flattenedAgainst(n: Vec3) = this - n * (this dot n)

    companion object {
        val ZERO = Vec3(0.0, 0.0, 0.0)
    }
}

internal fun smoothstep(from: Double, to: Double, value: Double): Double {
    val t = ((value - from) / (to - from)).coerceIn(0.0, 1.0)
    return t * t * (3 - 2 * t)
}
