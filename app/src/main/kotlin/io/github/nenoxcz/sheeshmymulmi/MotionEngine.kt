package io.github.nenoxcz.sheeshmymulmi

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import android.view.Choreographer
import io.github.nenoxcz.sheeshmymulmi.core.DotFlow
import io.github.nenoxcz.sheeshmymulmi.core.MotionEstimator

/** A movement to act out, so the dots can be seen without sitting in a car. */
enum class Demo(val right: Double, val forward: Double) {
    GO(0.0, 2.2), BRAKE(0.0, -2.8), LEFT(-2.2, 0.0), RIGHT(2.2, 0.0)
}

/**
 * Sensors in, dot positions out. Frames are only requested while something on screen changes,
 * so a car standing at a light costs no drawing at all. Main thread only.
 */
class MotionEngine(context: Context, private val onFrame: () -> Unit) : SensorEventListener {

    private val sensors = context.getSystemService(SensorManager::class.java)
    private val accelerometer = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val gyroscope = sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private val estimator = MotionEstimator()
    private val flow = DotFlow()

    var strength = 1.0
    var onlyMoving = false
        set(value) {
            field = value
            lastMotionMs = SystemClock.uptimeMillis()
            requestFrame()
        }

    val offsetX get() = flow.offsetX
    val offsetY get() = flow.offsetY

    /** 0 when hidden for lack of motion, 1 when fully shown. */
    var visibility = 1f
        private set

    private var running = false
    private var framePending = false
    private var lastFrameNs = 0L
    private var lastMotionMs = 0L
    private var demo: Demo? = null
    private var demoStartMs = 0L

    fun start() {
        if (running) return
        running = true
        estimator.reset()
        lastMotionMs = SystemClock.uptimeMillis()
        accelerometer?.let { sensors.registerListener(this, it, SAMPLE_US) }
        gyroscope?.let { sensors.registerListener(this, it, SAMPLE_US) }
        requestFrame()
    }

    fun stop() {
        if (!running) return
        running = false
        sensors.unregisterListener(this)
        Choreographer.getInstance().removeFrameCallback(frame)
        framePending = false
        demo = null
    }

    fun setScreenRotation(rotation: Int) = estimator.setScreenRotation(rotation)

    fun play(d: Demo) {
        demo = d
        demoStartMs = SystemClock.uptimeMillis()
        requestFrame()
    }

    override fun onSensorChanged(event: SensorEvent) {
        val x = event.values[0].toDouble()
        val y = event.values[1].toDouble()
        val z = event.values[2].toDouble()
        when (event.sensor.type) {
            Sensor.TYPE_GYROSCOPE -> estimator.onGyro(event.timestamp, x, y, z)
            Sensor.TYPE_ACCELEROMETER -> {
                estimator.onAccel(event.timestamp, x, y, z)
                if (estimator.right != 0.0 || estimator.forward != 0.0) requestFrame()
            }
        }
    }

    /** For `adb shell dumpsys activity service`, which the emulator test reads. */
    fun describe() = "sensors=$running right=%.2f forward=%.2f vx=%.1f vy=%.1f x=%.1f y=%.1f visible=%.2f frame=$framePending"
        .format(
            java.util.Locale.ROOT, estimator.right, estimator.forward,
            flow.velocityX, flow.velocityY, flow.offsetX, flow.offsetY, visibility,
        )

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private val frame = Choreographer.FrameCallback { now -> onVsync(now) }

    private fun requestFrame() {
        if (!running || framePending) return
        framePending = true
        // Replaces the delayed frame that would have hidden resting dots, if one is waiting.
        Choreographer.getInstance().removeFrameCallback(frame)
        Choreographer.getInstance().postFrameCallback(frame)
    }

    private fun onVsync(now: Long) {
        framePending = false
        if (!running) return
        val dt = if (lastFrameNs == 0L) 0.0 else ((now - lastFrameNs) * 1e-9).coerceIn(0.0, 0.05)
        lastFrameNs = now

        var right = estimator.right
        var forward = estimator.forward
        val uptime = SystemClock.uptimeMillis()
        demo?.let {
            val t = (uptime - demoStartMs) / 1000.0
            if (t < DEMO_SECONDS) {
                val ramp = minOf(1.0, t / 0.3, (DEMO_SECONDS - t) / 0.3)
                right += it.right * ramp
                forward += it.forward * ramp
            } else {
                demo = null
            }
        }
        // The first frame after a rest has no time step yet, so a push alone must keep frames coming.
        val moved = flow.step(dt, right, forward, strength)
        val active = moved || right != 0.0 || forward != 0.0 || demo != null
        if (active) lastMotionMs = uptime

        val idleMs = uptime - lastMotionMs
        val target = if (onlyMoving && idleMs > HIDE_AFTER_MS) 0f else 1f
        val before = visibility
        visibility = if (target > visibility) minOf(target, visibility + (dt / 0.3).toFloat())
        else maxOf(target, visibility - (dt / 1.2).toFloat())

        onFrame()

        if (active || visibility != target || visibility != before) {
            requestFrame()
        } else {
            lastFrameNs = 0L
            if (onlyMoving && visibility > 0f) {
                Choreographer.getInstance().postFrameCallbackDelayed(frame, HIDE_AFTER_MS - idleMs + 20)
            }
        }
    }

    private companion object {
        const val SAMPLE_US = 20_000
        const val HIDE_AFTER_MS = 12_000L
        const val DEMO_SECONDS = 2.0
    }
}
