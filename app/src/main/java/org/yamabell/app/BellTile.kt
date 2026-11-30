package org.yamabell.app

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import org.yamabell.core.RunState

class BellTile : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        val snapshot = Control.state
        qsTile?.apply {
            state = when (snapshot.status) {
                RunState.STARTING -> Tile.STATE_UNAVAILABLE
                RunState.RUNNING -> Tile.STATE_ACTIVE
                else -> Tile.STATE_INACTIVE
            }
            val local = languageContext(this@BellTile)
            label = local.getString(R.string.app_name)
            subtitle = local.getString(snapshot.statusLabel())
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        when (Control.state.status) {
            RunState.RUNNING -> Control.send(this, BellAction.TOGGLE)
            RunState.STARTING -> Unit
            else -> {
                val intent = Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra(EXTRA_TILE_START, true)
                if (Build.VERSION.SDK_INT >= 34) {
                    startActivityAndCollapse(PendingIntent.getActivity(this, 23, intent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
                } else {
                    launchOnLegacyAndroid(intent)
                }
            }
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    @Suppress("DEPRECATION")
    private fun launchOnLegacyAndroid(intent: Intent) {
        // The PendingIntent overload was introduced in Android 14.
        if (Build.VERSION.SDK_INT < 34) startActivityAndCollapse(intent)
    }

    companion object { const val EXTRA_TILE_START = "start_from_tile" }
}
