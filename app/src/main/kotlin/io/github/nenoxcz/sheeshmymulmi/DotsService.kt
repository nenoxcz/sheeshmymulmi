package io.github.nenoxcz.sheeshmymulmi

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.drawable.Icon
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import android.view.Display
import android.view.WindowManager

/** Keeps the dots over other apps for as long as they are switched on. */
class DotsService : Service() {

    private lateinit var settings: Settings
    private lateinit var engine: MotionEngine
    private lateinit var display: Display
    private lateinit var overlay: EdgeOverlay
    private var ready = false
    private var shape = Triple(0, 0, 0)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!goForeground() || !android.provider.Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!ready) {
            try {
                setUp()
            } catch (e: WindowManager.BadTokenException) {
                Log.w(TAG, "Overlay permission is gone", e)
                stopSelf()
                return START_NOT_STICKY
            }
        }
        return START_STICKY
    }

    private fun goForeground() = try {
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification())
        }
        true
    } catch (e: IllegalStateException) {
        // The system restarted the service while the app may not run in the foreground.
        Log.w(TAG, "Not allowed to run in the foreground", e)
        false
    }

    private fun setUp() {
        settings = Settings(this)
        val displays = getSystemService(DisplayManager::class.java)
        display = displays.getDisplay(Display.DEFAULT_DISPLAY)
        val windowContext =
            if (Build.VERSION.SDK_INT >= 30) {
                createDisplayContext(display).createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
            } else {
                this
            }
        engine = MotionEngine(this) { overlay.redraw() }
        overlay = EdgeOverlay(windowContext, display, settings, engine)
        applySettings()
        overlay.show()
        shape = currentShape()

        settings.listen(settingsListener)
        displays.registerDisplayListener(displayListener, Handler(Looper.getMainLooper()))
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        // Only the system can send these three, so the receiver needs no export flag.
        registerReceiver(screenReceiver, filter)
        ready = true
        running = true
        followScreen()
        notifyChanged(this)
    }

    override fun onDestroy() {
        if (ready) {
            unregisterReceiver(screenReceiver)
            getSystemService(DisplayManager::class.java).unregisterDisplayListener(displayListener)
            settings.unlisten(settingsListener)
            engine.stop()
            overlay.hide()
        }
        ready = false
        running = false
        activeEngine = null
        notifyChanged(this)
        super.onDestroy()
    }

    override fun dump(fd: java.io.FileDescriptor?, writer: java.io.PrintWriter, args: Array<out String>?) {
        writer.println(if (ready) "dots ${engine.describe()}" else "dots not ready")
    }

    private fun applySettings() {
        engine.strength = settings.strength
        engine.onlyMoving = settings.onlyMoving
    }

    /** Sensors run only while the screen is on and unlocked: that is when the dots can be seen. */
    private fun followScreen() {
        val on = getSystemService(PowerManager::class.java).isInteractive
        val locked = getSystemService(KeyguardManager::class.java).isKeyguardLocked
        if (on && !locked) engine.start() else engine.stop()
        activeEngine = engine
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = followScreen()
    }

    private val settingsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        applySettings()
        replaceOverlay()
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(id: Int) = Unit
        override fun onDisplayRemoved(id: Int) = Unit
        override fun onDisplayChanged(id: Int) {
            // Also fires for every change of brightness or refresh rate.
            if (id != Display.DEFAULT_DISPLAY || currentShape() == shape) return
            shape = currentShape()
            replaceOverlay()
        }
    }

    /** Dark mode may have changed, and with it the automatic color. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        if (ready) replaceOverlay()
    }

    private fun replaceOverlay() {
        try {
            overlay.show()
        } catch (e: WindowManager.BadTokenException) {
            Log.w(TAG, "Overlay permission is gone", e)
            stopSelf()
        }
    }

    private fun currentShape(): Triple<Int, Int, Int> {
        val m = android.graphics.Point()
        @Suppress("DEPRECATION") display.getRealSize(m)
        return Triple(m.x, m.y, display.rotation)
    }

    private fun notification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.channel_name), NotificationManager.IMPORTANCE_LOW)
                .apply { setShowBadge(false) },
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, DotsService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_dots)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(getString(R.string.notification_text))
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, R.drawable.ic_dots), getString(R.string.turn_off), stop,
                ).build(),
            )
            .build()
    }

    companion object {
        private const val TAG = "DotsService"
        private const val CHANNEL = "dots"
        private const val NOTIFICATION_ID = 1
        private const val ACTION_STOP = "stop"

        var running = false
            private set

        /** The engine drawing over other apps, for the app's own screen to play demos on. */
        var activeEngine: MotionEngine? = null
            private set

        /** Called on the main thread whenever [running] changes. */
        var onChanged: (() -> Unit)? = null

        private fun notifyChanged(context: Context) {
            onChanged?.invoke()
            DotsTile.refresh(context)
        }

        /** Throws IllegalStateException when Android does not allow a start from the background. */
        fun start(context: Context) {
            context.startForegroundService(Intent(context, DotsService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, DotsService::class.java))
        }
    }
}
