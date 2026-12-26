package io.github.nenoxcz.sheeshmymulmi

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** The on/off switch in quick settings. */
class DotsTile : TileService() {

    override fun onStartListening() = show(DotsService.running)

    override fun onClick() {
        when {
            DotsService.running -> {
                DotsService.stop(this)
                show(false)
            }
            !Settings.canDrawOverlays(this) -> open(MainActivity::class.java)
            else -> try {
                DotsService.start(this)
                show(true)
            } catch (_: IllegalStateException) {
                open(StartActivity::class.java)
            }
        }
    }

    private fun show(on: Boolean) {
        val tile = qsTile ?: return
        tile.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= 29) tile.subtitle = getString(if (on) R.string.on else R.string.off)
        tile.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun open(activity: Class<*>) {
        val intent = Intent(this, activity).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 2, intent, PendingIntent.FLAG_IMMUTABLE))
        } else {
            @Suppress("DEPRECATION") startActivityAndCollapse(intent)
        }
    }

    companion object {
        fun component(context: Context) = ComponentName(context, DotsTile::class.java)

        fun refresh(context: Context) {
            runCatching { requestListeningState(context, component(context)) }
        }
    }
}
