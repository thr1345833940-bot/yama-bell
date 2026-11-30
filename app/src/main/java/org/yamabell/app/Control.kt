package org.yamabell.app

import android.app.*
import android.appwidget.AppWidgetManager
import android.content.*
import android.os.Build
import android.service.quicksettings.TileService
import org.yamabell.core.*

object Control {
    const val ACTION = "org.yamabell.app.STATE"
    const val TOGGLE = "toggle"; const val STOP = "stop"; const val MODE = "mode"; const val TONE = "tone"; const val APPLY = "apply"
    val toneIds = intArrayOf(R.raw.brass,R.raw.cow,R.raw.bright,R.raw.chime,R.raw.retro)
    val toneNames = intArrayOf(R.string.brass,R.string.cow,R.string.bright,R.string.chime,R.string.retro)
    @Volatile var state = RunState.STOPPED
    @Volatile var live = false
    fun prefs(c: Context) = c.getSharedPreferences("settings",Context.MODE_PRIVATE)
    fun state(c: Context): RunState = if(live) state else if(prefs(c).getBoolean("active",false)) RunState.INTERRUPTED else state
    fun mode(c: Context) = Mode.entries[prefs(c).getInt("mode",0).coerceIn(0,2)]
    fun tone(c: Context) = prefs(c).getInt("tone",0).coerceIn(0,toneIds.lastIndex)
    fun stateName(c: Context) = c.getString(when(state(c)) { RunState.RUNNING->R.string.running; RunState.PAUSED->R.string.paused; RunState.STOPPED->R.string.stopped; RunState.INTERRUPTED->R.string.interrupted })
    fun modeName(c: Context) = c.getString(when(mode(c)) { Mode.MOTION->R.string.motion; Mode.TIMER->R.string.timer; Mode.MELODY->R.string.melody })
    fun toggleName(c: Context) = c.getString(when(state(c)) { RunState.RUNNING->R.string.pause; RunState.PAUSED->R.string.resume; else->R.string.start })
    fun send(c: Context, cmd: String) {
        if (!live && cmd != TOGGLE) {
            when(cmd) {
                MODE -> prefs(c).edit().putInt("mode",(mode(c).ordinal+1)%3).apply()
                TONE -> prefs(c).edit().putInt("tone",(tone(c)+1)%toneIds.size).apply()
                STOP -> { state=RunState.STOPPED; prefs(c).edit().putBoolean("active",false).apply() }
            }
            refresh(c); return
        }
        val intent=Intent(c,BellService::class.java).setAction(cmd)
        try { if(live) c.startService(intent) else c.startForegroundService(intent) }
        catch(e:RuntimeException) { android.widget.Toast.makeText(c,R.string.failed,android.widget.Toast.LENGTH_LONG).show(); refresh(c) }
    }
    fun pending(c: Context, cmd: String): PendingIntent = PendingIntent.getBroadcast(c,cmd.hashCode(),Intent(c,BellWidget::class.java).setAction("org.yamabell.app.COMMAND").putExtra("cmd",cmd).setData(android.net.Uri.parse("yamabell://command/$cmd")),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    fun refresh(c: Context) {
        BellWidget.updateAll(c)
        TileService.requestListeningState(c,ComponentName(c,BellTile::class.java))
        c.sendBroadcast(Intent(ACTION).setPackage(c.packageName))
    }
}
