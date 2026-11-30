package org.yamabell.app
import android.appwidget.*
import android.content.*
import android.widget.RemoteViews
import android.os.Bundle

class BellWidget:AppWidgetProvider() {
    override fun onReceive(context:Context,intent:Intent) {
        if(intent.action=="org.yamabell.app.COMMAND") { intent.getStringExtra("cmd")?.takeIf { it in listOf(Control.TOGGLE,Control.STOP,Control.MODE,Control.TONE) }?.let { Control.send(context,it) }; return }
        super.onReceive(context,intent)
    }
    override fun onUpdate(c:Context,m:AppWidgetManager,ids:IntArray) { ids.forEach { update(c,m,it) } }
    override fun onAppWidgetOptionsChanged(c:Context,m:AppWidgetManager,id:Int,options:Bundle) { update(c,m,id) }
    companion object {
        fun updateAll(c:Context) { val m=AppWidgetManager.getInstance(c); m.getAppWidgetIds(ComponentName(c,BellWidget::class.java)).forEach { update(c,m,it) } }
        private fun update(c:Context,m:AppWidgetManager,id:Int) {
            val v=RemoteViews(c.packageName,R.layout.widget)
            v.setTextViewText(R.id.summary,"${Control.stateName(c)} · ${Control.modeName(c)}\n${c.getString(Control.toneNames[Control.tone(c)])}")
            v.setTextViewText(R.id.toggle,Control.toggleName(c))
            for((view,command) in listOf(R.id.toggle to Control.TOGGLE,R.id.stop to Control.STOP,R.id.mode to Control.MODE,R.id.tone to Control.TONE)) v.setOnClickPendingIntent(view,Control.pending(c,command))
            m.updateAppWidget(id,v)
        }
    }
}
