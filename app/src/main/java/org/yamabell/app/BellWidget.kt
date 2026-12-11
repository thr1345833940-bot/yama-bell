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
import androidx.core.os.BundleCompat
import org.yamabell.core.RunState

internal enum class WidgetSize(val width: Int, val height: Int) {
    COMPACT(102, 86),
    WIDE(132, 86),
    STANDARD(176, 112),
    EXPANDED(232, 172);

    val minimum get() = SizeF(width.toFloat(), height.toFloat())

    companion object {
        fun fit(width: Float, height: Float) =
            entries.lastOrNull { width >= it.width && height >= it.height } ?: COMPACT
    }
}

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
        manager.updateAppWidget(id, views(context, id, options, Control.state))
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
            manager.updateAppWidget(id, views(context, id, manager.getAppWidgetOptions(id), Control.state))
        }

        internal fun views(context: Context, id: Int, options: Bundle, state: BellState): RemoteViews {
            fun layout(size: WidgetSize) = layout(context, id, size, state)
            if (Build.VERSION.SDK_INT >= 31) {
                val sizes = BundleCompat.getParcelableArrayList(options, AppWidgetManager.OPTION_APPWIDGET_SIZES, SizeF::class.java)
                    .orEmpty().filter { it.width > 0f && it.height > 0f }
                val tiers = sizes.map { WidgetSize.fit(it.width, it.height) }.distinct()
                if (tiers.size == 1) return layout(tiers.single())
                if (tiers.size > 1) return responsive(context, id, state)
            }

            val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
            val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
            if (width <= 0 || height <= 0) {
                return if (Build.VERSION.SDK_INT >= 31) responsive(context, id, state) else layout(WidgetSize.COMPACT)
            }
            val maxWidth = maxOf(width, options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH))
            val maxHeight = maxOf(height, options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT))
            val portrait = WidgetSize.fit(width.toFloat(), maxHeight.toFloat())
            val landscape = WidgetSize.fit(maxWidth.toFloat(), height.toFloat())
            return if (portrait == landscape) layout(portrait) else RemoteViews(layout(landscape), layout(portrait))
        }

        @androidx.annotation.RequiresApi(31)
        private fun responsive(context: Context, id: Int, state: BellState) =
            RemoteViews(WidgetSize.entries.associate { it.minimum to layout(context, id, it, state) })

        private fun layout(context: Context, id: Int, size: WidgetSize, state: BellState): RemoteViews {
            val local = languageContext(context)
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
            views.setViewVisibility(R.id.widget_stop, if (size != WidgetSize.COMPACT) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.widget_controls, if (size >= WidgetSize.STANDARD) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.widget_extra, if (size == WidgetSize.EXPANDED) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.widget_rest, if (running && state.restingUntil == 0L) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.widget_rest_clock,
                if (state.restingUntil != 0L && size == WidgetSize.EXPANDED) View.VISIBLE else View.GONE)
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
