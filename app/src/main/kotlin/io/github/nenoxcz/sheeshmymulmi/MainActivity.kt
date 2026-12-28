package io.github.nenoxcz.sheeshmymulmi

import android.Manifest
import android.app.Activity
import android.app.Dialog
import android.app.StatusBarManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.FrameLayout
import android.widget.ScrollView
import android.widget.TextView

/** The app's only screen. Its own edges show the dots live, so there is nothing else to preview. */
class MainActivity : Activity() {

    private lateinit var settings: Settings
    private lateinit var ui: Ui
    private lateinit var engine: MotionEngine
    private lateinit var dots: DotsLayer
    private lateinit var power: PowerButton
    private lateinit var state: TextView
    private lateinit var hint: TextView
    private var sheet: Dialog? = null

    /** Set while the person is in system settings after pressing the switch, to finish the job. */
    private var startWhenAllowed = false

    private val settingsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> applySettings() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = Settings(this)
        ui = Ui(this)
        engine = MotionEngine(this) { dots.invalidate() }
        dots = DotsLayer(this, settings, engine)
        startWhenAllowed = savedInstanceState?.getBoolean(START_WHEN_ALLOWED) ?: false

        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            isFillViewport = true
            clipToPadding = false
            addView(content())
        }
        val root = FrameLayout(this).apply {
            addView(dots, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(scroll, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        }
        setContentView(root)
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            val night = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
            val dark = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(if (night) 0 else dark, dark)
            scroll.setOnApplyWindowInsetsListener { v, insets ->
                val b = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                v.setPadding(b.left, b.top, b.right, b.bottom)
                WindowInsets.CONSUMED
            }
        }
    }

    private fun content() = ui.column().apply {
        gravity = Gravity.CENTER_HORIZONTAL
        // Leaves the resting dots their own margin.
        setPadding(ui.dp(46), ui.dp(24), ui.dp(46), ui.dp(24))

        addView(View(context), ui.box(height = 0, weight = 1f))
        power = PowerButton(context) { toggle() }
        addView(power, ui.box(ui.dp(144), ui.dp(144)))
        state = ui.text("", 26f, bold = true).apply { gravity = Gravity.CENTER }
        addView(state, ui.box(top = 28))
        hint = ui.text("", 15f, R.color.ink_soft).apply {
            gravity = Gravity.CENTER
            minLines = 2
        }
        addView(hint, ui.box(top = 8))
        addView(View(context), ui.box(height = 0, weight = 1f))

        addView(
            ui.panel(
                ui.choiceRow(
                    R.string.strength, listOf(R.string.strength_s, R.string.strength_m, R.string.strength_l),
                    settings.strengthStep,
                ) { settings.strengthStep = it },
                ui.switchRow(R.string.big, settings.big) { settings.big = it },
                ui.switchRow(R.string.many, settings.many) { settings.many = it },
                ui.colorRow(
                    R.string.color, Settings.COLORS.toList(), resources.getStringArray(R.array.color_names),
                    settings.colorIndex,
                ) { settings.colorIndex = it },
                ui.linkRow(R.string.tile_add) { addTile() },
            ),
            ui.box(top = 24),
        )
        addView(
            ui.text(getString(R.string.footer), 13f, R.color.ink_soft).apply { gravity = Gravity.CENTER },
            ui.box(WRAP_CONTENT, top = 16),
        )
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(START_WHEN_ALLOWED, startWhenAllowed)
    }

    override fun onResume() {
        super.onResume()
        @Suppress("DEPRECATION")
        engine.setScreenRotation(windowManager.defaultDisplay.rotation)
        settings.listen(settingsListener)
        DotsService.onChanged = { refresh(animate = true) }
        applySettings()
        if (startWhenAllowed) if (canDraw()) turnOn() else show(helpSheet())
        refresh(animate = false)
    }

    override fun onPause() {
        engine.stop()
        settings.unlisten(settingsListener)
        DotsService.onChanged = null
        super.onPause()
    }

    override fun onDestroy() {
        sheet?.dismiss()
        super.onDestroy()
    }

    private fun canDraw() = android.provider.Settings.canDrawOverlays(this)

    private fun applySettings() {
        engine.strength = settings.strength
        dots.reload()
    }

    private fun refresh(animate: Boolean) {
        val on = DotsService.running
        power.show(on, animate)
        with(ui) {
            state.set(getString(if (on) R.string.state_on else R.string.state_off))
            hint.set(
                getString(
                    when {
                        !engine.hasGyroscope -> R.string.hint_no_gyro
                        on -> R.string.hint_on
                        else -> R.string.hint_off
                    },
                ),
            )
        }
        // Once the real dots lie over everything, this screen included, its own would be double.
        dots.visibility = if (on) View.INVISIBLE else View.VISIBLE
        if (on) engine.stop() else engine.start()
    }

    private fun toggle() {
        when {
            DotsService.running -> DotsService.stop(this)
            canDraw() -> turnOn()
            else -> show(permissionSheet())
        }
    }

    private fun turnOn() {
        startWhenAllowed = false
        sheet?.dismiss()
        DotsService.start(this)
        // The dots work without it; the notification is only a second off switch.
        if (Build.VERSION.SDK_INT >= 33 && !settings.askedForNotifications &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            settings.askedForNotifications = true
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
        }
    }

    private fun show(dialog: Dialog) {
        sheet?.dismiss()
        sheet = dialog
        dialog.setOnCancelListener { startWhenAllowed = false }
        dialog.show()
    }

    private fun permissionSheet() =
        ui.sheet(R.string.setup_title, R.string.setup_body, R.string.setup_open to ::askToDraw)

    /** Shown when the person comes back without having switched the permission on. */
    private fun helpSheet() = if (Build.VERSION.SDK_INT >= 33) {
        ui.sheet(
            R.string.restricted_title, R.string.restricted_body,
            R.string.restricted_open to { openSettings(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS) },
            R.string.setup_again to ::askToDraw,
        )
    } else {
        permissionSheet()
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

    private fun addTile() {
        if (Build.VERSION.SDK_INT >= 33) {
            getSystemService(StatusBarManager::class.java).requestAddTileService(
                DotsTile.component(this), getString(R.string.tile_label),
                Icon.createWithResource(this, R.drawable.ic_dots), mainExecutor,
            ) { }
        } else {
            show(ui.sheet(R.string.tile_add, R.string.tile_manual, R.string.ok to {}))
        }
    }

    private companion object {
        const val START_WHEN_ALLOWED = "start_when_allowed"
    }
}
