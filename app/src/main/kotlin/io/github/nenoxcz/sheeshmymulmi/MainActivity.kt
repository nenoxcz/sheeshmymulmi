package io.github.nenoxcz.sheeshmymulmi

import android.Manifest
import android.app.Activity
import android.app.StatusBarManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.hardware.Sensor
import android.hardware.SensorManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import io.github.nenoxcz.sheeshmymulmi.Settings.Choice

/** The app's only screen: switch, preview, the one needed permission, and looks. */
class MainActivity : Activity() {

    private lateinit var settings: Settings
    private lateinit var ui: Ui
    private lateinit var engine: MotionEngine
    private lateinit var preview: PreviewView
    private lateinit var power: TextView
    private lateinit var state: TextView
    private lateinit var setup: View

    /** Set while the person is in system settings after pressing the switch, to finish the job. */
    private var startWhenAllowed = false

    private val settingsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> applySettings() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = Settings(this)
        ui = Ui(this)
        engine = MotionEngine(this) { preview.invalidate() }
        preview = PreviewView(this, engine)
        startWhenAllowed = savedInstanceState?.getBoolean(START_WHEN_ALLOWED) ?: false

        val page = ui.column().apply {
            setPadding(ui.dp(20), ui.dp(20), ui.dp(20), ui.dp(28))
            addView(ui.text(getString(R.string.app_name), 28f, bold = true))
            addView(ui.body(R.string.tagline, size = 15f), ui.box(top = 2))
            addView(powerCard(), ui.box(top = 18))
            setup = setupCard()
            addView(setup, ui.box(top = 12))
            addView(tileCard(), ui.box(top = 12))
            addView(looksCard(), ui.box(top = 12))
            addView(motionCard(), ui.box(top = 12))
            addView(ui.body(R.string.footer, size = 13f), ui.box(top = 18))
        }
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            clipToPadding = false
            addView(page)
        }
        if (Build.VERSION.SDK_INT >= 35) {
            // From Android 15 the app always draws behind the system bars.
            scroll.setOnApplyWindowInsetsListener { v, insets ->
                val b = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                v.setPadding(b.left, b.top, b.right, b.bottom)
                WindowInsets.CONSUMED
            }
        }
        setContentView(scroll)
        applySettings()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(START_WHEN_ALLOWED, startWhenAllowed)
    }

    override fun onResume() {
        super.onResume()
        @Suppress("DEPRECATION")
        engine.setScreenRotation(windowManager.defaultDisplay.rotation)
        engine.start()
        settings.listen(settingsListener)
        DotsService.onChanged = ::refresh
        if (startWhenAllowed && canDraw()) turnOn()
        refresh()
    }

    override fun onPause() {
        engine.stop()
        settings.unlisten(settingsListener)
        DotsService.onChanged = null
        super.onPause()
    }

    private fun canDraw() = android.provider.Settings.canDrawOverlays(this)

    private fun applySettings() {
        engine.strength = settings.strength
        preview.load(settings)
    }

    private fun refresh() {
        val on = DotsService.running
        power.text = getString(if (on) R.string.turn_off else R.string.turn_on)
        power.setTextColor(getColor(if (on) R.color.ink else R.color.on_accent))
        power.background = ui.pressable(getColor(if (on) R.color.track else R.color.accent), 20)
        val explanation = getString(if (on) R.string.state_on else R.string.state_off)
        state.text = ui.unbroken(explanation)
        state.contentDescription = explanation
        setup.visibility = if (canDraw()) View.GONE else View.VISIBLE
    }

    private fun toggle() {
        when {
            DotsService.running -> DotsService.stop(this)
            canDraw() -> turnOn()
            else -> askToDraw()
        }
    }

    private fun turnOn() {
        startWhenAllowed = false
        DotsService.start(this)
        // The dots work without it; the notification is only a second off switch.
        if (Build.VERSION.SDK_INT >= 33 && !settings.askedForNotifications &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            settings.askedForNotifications = true
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
        }
    }

    private fun askToDraw() {
        startWhenAllowed = true
        openSettings(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
    }

    private fun openSettings(action: String) {
        try {
            startActivity(Intent(action, Uri.fromParts("package", packageName, null)))
        } catch (_: ActivityNotFoundException) {
            startActivity(Intent(android.provider.Settings.ACTION_SETTINGS))
        }
    }

    private fun powerCard() = ui.card().apply {
        addView(preview, ui.box(height = ui.dp(210)))
        addView(ui.text(getString(R.string.demo_title), 13f, R.color.ink_soft), ui.box(top = 12))
        val demos = ui.row()
        listOf(
            R.string.demo_go to Demo.GO, R.string.demo_brake to Demo.BRAKE,
            R.string.demo_left to Demo.LEFT, R.string.demo_right to Demo.RIGHT,
        ).forEachIndexed { i, (label, demo) ->
            val b = ui.button(label, filled = false) {
                engine.play(demo)
                DotsService.activeEngine?.play(demo)
            }
            b.textSize = 14f
            b.setPadding(ui.dp(4), ui.dp(8), ui.dp(4), ui.dp(8))
            demos.addView(b, ui.box(width = 0, weight = 1f, start = if (i == 0) 0 else 6))
        }
        addView(demos, ui.box(top = 6))

        power = ui.button(R.string.turn_on, filled = true) { toggle() }.apply {
            textSize = 18f
            minHeight = ui.dp(60)
        }
        addView(power, ui.box(top = 16))
        state = ui.body(R.string.state_off)
        addView(state, ui.box(top = 10))
        if (getSystemService(SensorManager::class.java).getDefaultSensor(Sensor.TYPE_ACCELEROMETER) == null) {
            addView(ui.text(getString(R.string.no_accelerometer), 14f, bold = true), ui.box(top = 8))
        }
    }

    private fun setupCard() = ui.card(R.color.notice).apply {
        addView(ui.title(R.string.setup_title))
        addView(ui.body(R.string.setup_body, R.color.ink), ui.box(top = 6))
        addView(ui.button(R.string.setup_open, filled = true) { askToDraw() }, ui.box(top = 12))
        if (Build.VERSION.SDK_INT >= 33) {
            addView(ui.body(R.string.restricted_body, R.color.ink), ui.box(top = 16))
            addView(
                ui.button(R.string.restricted_open, filled = false) {
                    startWhenAllowed = true
                    openSettings(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                },
                ui.box(top = 12),
            )
        }
    }

    private fun tileCard() = ui.card().apply {
        addView(ui.title(R.string.tile_title))
        addView(ui.body(R.string.tile_body), ui.box(top = 6))
        if (Build.VERSION.SDK_INT >= 33) {
            addView(
                ui.button(R.string.tile_add, filled = false) {
                    getSystemService(StatusBarManager::class.java).requestAddTileService(
                        DotsTile.component(this@MainActivity),
                        getString(R.string.tile_label),
                        Icon.createWithResource(this@MainActivity, R.drawable.ic_dots),
                        mainExecutor,
                    ) { }
                },
                ui.box(top = 12),
            )
        } else {
            addView(ui.body(R.string.tile_body_manual), ui.box(top = 6))
        }
    }

    private fun looksCard() = ui.card().apply {
        addView(ui.title(R.string.look_title))
        choice(R.string.pattern, Choice.PATTERN, R.string.pattern_even, R.string.pattern_scattered)
        choice(R.string.edges, Choice.EDGES, R.string.edges_sides, R.string.edges_all)
        choice(R.string.size, Choice.SIZE, R.string.size_s, R.string.size_m, R.string.size_l)
        choice(R.string.count, Choice.COUNT, R.string.count_s, R.string.count_m, R.string.count_l)
        choice(R.string.opacity, Choice.OPACITY, R.string.opacity_s, R.string.opacity_m, R.string.opacity_l)
        addView(
            ui.swatches(
                R.string.color, Settings.COLORS, resources.getStringArray(R.array.color_names), settings[Choice.COLOR],
            ) { settings[Choice.COLOR] = it },
            ui.box(top = 12),
        )
    }

    private fun motionCard() = ui.card().apply {
        addView(ui.title(R.string.motion_title))
        choice(R.string.strength, Choice.STRENGTH, R.string.strength_s, R.string.strength_m, R.string.strength_l)
        @Suppress("UseSwitchCompatOrMaterialCode")
        val switch = Switch(context).apply {
            text = getString(R.string.only_moving)
            textSize = 15f
            setTextColor(getColor(R.color.ink))
            minHeight = ui.dp(48)
            isChecked = settings.onlyMoving
            setOnCheckedChangeListener { _, on -> settings[Choice.ONLY_MOVING] = if (on) 1 else 0 }
        }
        addView(switch, ui.box(top = 10))
        addView(ui.body(R.string.only_moving_body))
    }

    private fun LinearLayout.choice(label: Int, choice: Choice, vararg options: Int) = addView(
        ui.choice(label, options.toList(), settings[choice]) { settings[choice] = it },
        ui.box(top = 12),
    )

    private companion object {
        const val START_WHEN_ALLOWED = "start_when_allowed"
    }
}
