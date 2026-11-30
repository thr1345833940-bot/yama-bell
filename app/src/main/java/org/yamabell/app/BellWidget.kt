package org.yamabell.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import org.yamabell.core.RunState

class BellWidget : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Control.COMMAND) {
            super.onReceive(context, intent)
            return
        }
        val action = BellAction.entries.firstOrNull { it.name == intent.getStringExtra("action") } ?: return
        val id = intent.getIntExtra("widget_id", AppWidgetManager.INVALID_APPWIDGET_ID)
        val widgetId = id.takeUnless { it == AppWidgetManager.INVALID_APPWIDGET_ID }
        Control.send(context, action, widgetId)
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) render(context, manager, id)
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        render(context, manager, id)
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        for (id in ids) WidgetPreferences.delete(context, id)
    }

    companion object {
        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            for (id in manager.getAppWidgetIds(ComponentName(context, BellWidget::class.java))) {
                render(context, manager, id)
            }
        }

        private fun render(context: Context, manager: AppWidgetManager, id: Int) {
            val views = if (Build.VERSION.SDK_INT >= 31) {
                RemoteViews(mapOf(
                    SizeF(102f, 86f) to layout(context, id, 0),
                    SizeF(196f, 128f) to layout(context, id, 1),
                    SizeF(232f, 182f) to layout(context, id, 2),
                ))
            } else {
                val size = manager.getAppWidgetOptions(id)
                val w = size.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
                val h = size.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
                layout(context, id, if (w >= 232 && h >= 182) 2 else if (w >= 196 && h >= 128) 1 else 0)
            }
            manager.updateAppWidget(id, views)
        }

        private fun layout(context: Context, id: Int, size: Int): RemoteViews {
            val local = languageContext(context)
            val state = Control.state
            val views = RemoteViews(context.packageName, R.layout.widget)
            val running = state.status == RunState.RUNNING
            val settings = state.settings
            views.setTextViewText(R.id.name, local.getString(settings.mode.label()))
            views.setTextViewText(R.id.status, local.getString(state.statusLabel()))
            views.setTextViewText(R.id.toggle, local.getString(state.primaryLabel()))
            views.setTextViewText(R.id.widget_tone, local.getString(settings.tone.title))
            views.setTextViewText(R.id.widget_stop, local.getString(R.string.stop))
            views.setTextViewText(R.id.widget_mode, local.getString(settings.mode.label()))
            views.setTextViewText(R.id.widget_parameter, local.getString(
                if (settings.respondsToMovement) R.string.widget_gain else R.string.seconds,
                if (settings.respondsToMovement) settings.sensitivity + 1 else settings.interval,
            ))
            views.setTextViewText(R.id.widget_rest, local.getString(R.string.rest_short))
            views.setViewVisibility(R.id.widget_stop, if (size > 0) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.widget_controls, if (size > 0) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.widget_extra, if (size > 1) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.widget_rest, if (running && state.restingUntil == 0L) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.widget_rest_clock, if (state.restingUntil != 0L && size > 1) View.VISIBLE else View.GONE)
            if (state.restingUntil != 0L) {
                views.setChronometer(R.id.widget_rest_clock, state.restingUntil, null, true)
                views.setChronometerCountDown(R.id.widget_rest_clock, true)
            }
            bind(views, context, id)
            return views
        }

        private fun bind(views: RemoteViews, context: Context, id: Int) {
            val controls = mapOf(
                R.id.toggle to BellAction.TOGGLE, R.id.widget_stop to BellAction.STOP,
                R.id.widget_tone to BellAction.TONE, R.id.widget_mode to BellAction.MODE,
                R.id.widget_parameter to BellAction.INTERVAL, R.id.widget_louder to BellAction.LOUDER,
                R.id.widget_quieter to BellAction.QUIETER, R.id.widget_rest to BellAction.REST,
            )
            for ((view, action) in controls) views.setOnClickPendingIntent(view, Control.pending(context, action, id))
            val config = Intent(context, WidgetConfigActivity::class.java).setAction(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            views.setOnClickPendingIntent(R.id.widget_open, PendingIntent.getActivity(
                context, id, config, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ))
        }
    }
}

internal object WidgetPreferences {
    private fun preferences(context: Context) = context.getSharedPreferences("widgets", Context.MODE_PRIVATE)
    fun toneMask(context: Context, id: Int): Int = preferences(context).getInt("tone-$id", -1).takeUnless { it == 0 } ?: -1

    fun save(context: Context, id: Int, mask: Int) = preferences(context).edit().putInt("tone-$id", mask).apply()

    fun delete(context: Context, id: Int) = preferences(context).edit().remove("tone-$id").apply()
}
