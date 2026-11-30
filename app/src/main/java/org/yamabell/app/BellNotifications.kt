package org.yamabell.app

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import org.yamabell.core.RunState

internal object BellNotifications {
    const val ID = 17
    private const val CHANNEL = "bell"

    fun make(context: Context, state: BellState): Notification {
        val local = languageContext(context)
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, local.getString(R.string.channel), NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        val detail = local.getString(R.string.mode_tone_pair, local.getString(state.settings.mode.label()),
            local.getString(state.settings.tone.title))
        return Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.bell)
            .setContentTitle(local.getString(state.statusLabel()))
            .setContentText(detail)
            .setContentIntent(open)
            .setOngoing(state.status == RunState.RUNNING || state.status == RunState.STARTING)
            .apply {
                if (Build.VERSION.SDK_INT >= 31) setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            }
            .setOnlyAlertOnce(true)
            .addAction(Notification.Action.Builder(null, local.getString(state.primaryLabel()),
                Control.pending(context, BellAction.TOGGLE)).build())
            .addAction(Notification.Action.Builder(null, local.getString(R.string.stop),
                Control.pending(context, BellAction.STOP)).build())
            .build()
    }

    fun update(context: Context, state: BellState) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (state.status != RunState.RUNNING && state.status != RunState.PAUSED) {
            manager.cancel(ID)
        } else if (Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            manager.notify(ID, make(context, state))
        }
    }
}
