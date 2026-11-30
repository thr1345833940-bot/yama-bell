package org.yamabell.app
import android.service.quicksettings.*
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import org.yamabell.core.RunState
class BellTile:TileService() {
    override fun onStartListening() { super.onStartListening(); qsTile?.apply { state=if(Control.state(this@BellTile)==RunState.RUNNING) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE; subtitle=Control.stateName(this@BellTile); updateTile() } }
    override fun onClick() { super.onClick(); if(Control.live) Control.send(this,Control.TOGGLE) else {
        // Tile cold start opens an explicit visible activity: avoids newer background-start restrictions.
        val i=Intent(this,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("start_from_tile",true)
        if(Build.VERSION.SDK_INT>=34) startActivityAndCollapse(PendingIntent.getActivity(this,10,i,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)) else { @Suppress("DEPRECATION") startActivityAndCollapse(i) }
    } }
}
