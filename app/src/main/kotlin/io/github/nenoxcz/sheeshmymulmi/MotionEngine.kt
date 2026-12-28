package io.github.nenoxcz.sheeshmymulmi

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Choreographer
import io.github.nenoxcz.sheeshmymulmi.core.DotFlow
import io.github.nenoxcz.sheeshmymulmi.core.MotionEstimator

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

    val hasGyroscope get() = gyroscope != null

    var strength = 1.0

    /** The distance between the pattern's columns, in dp. */
    var columnGap = 44.0
        set(value) {
            field = value
            requestFrame()
        }

    val offsetX get() = flow.offsetX
    val offsetY get() = flow.offsetY
    val skew get() = flow.skew

    private var running = false
    private var framePending = false
    private var lastFrameNs = 0L

    fun start() {
        if (running) return
        running = true
        lastFrameNs = 0L
        estimator.reset()
        gyroscope?.let { sensors.registerListener(this, it, SAMPLE_US) }
        accelerometer?.let { sensors.registerListener(this, it, SAMPLE_US) }
        requestFrame()
    }

    fun stop() {
        if (!running) return
        running = false
        sensors.unregisterListener(this)
        Choreographer.getInstance().removeFrameCallback(frame)
        framePending = false
    }

    fun setScreenRotation(rotation: Int) = estimator.setScreenRotation(rotation)

    override fun onSensorChanged(event: SensorEvent) {
        val x = event.values[0].toDouble()
        val y = event.values[1].toDouble()
        val z = event.values[2].toDouble()
        when (event.sensor.type) {
            Sensor.TYPE_GYROSCOPE -> estimator.onGyro(event.timestamp, x, y, z)
            Sensor.TYPE_ACCELEROMETER -> estimator.onAccel(event.timestamp, x, y, z)
        }
        if (!estimator.still) requestFrame()
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    /** For `adb shell dumpsys activity service`, which the emulator test reads. */
    fun describe() = ("sensors=$running right=%.2f forward=%.2f sweepRight=%.2f sweepUp=%.2f twist=%.2f " +
        "vx=%.1f vy=%.1f x=%.1f y=%.1f skew=%.1f frame=$framePending").format(
        java.util.Locale.ROOT, estimator.right, estimator.forward,
        estimator.sweepRight, estimator.sweepUp, estimator.twist,
        flow.velocityX, flow.velocityY, flow.offsetX, flow.offsetY, flow.skew,
    )

    private val frame = Choreographer.FrameCallback { now -> onVsync(now) }

    private fun requestFrame() {
        if (!running || framePending) return
        framePending = true
        Choreographer.getInstance().postFrameCallback(frame)
    }

    private fun onVsync(now: Long) {
        framePending = false
        if (!running) return
        // The first frame after a rest has no time step yet; one at 60 Hz is close enough.
        val dt = if (lastFrameNs == 0L) 1 / 60.0 else ((now - lastFrameNs) * 1e-9).coerceIn(0.0, 0.05)
        lastFrameNs = now
        val e = estimator
        val moved = flow.step(
            dt, e.right, e.forward, e.sweepRight, e.sweepUp, e.twist, strength, columnGap,
        )
        onFrame()
        if (moved || !e.still) requestFrame() else lastFrameNs = 0L
    }

    private companion object {
        const val SAMPLE_US = 10_000
    }
}
