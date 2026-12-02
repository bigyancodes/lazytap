package com.bigyancodes.lazytap.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.bigyancodes.lazytap.LazyTap
import com.bigyancodes.lazytap.MainActivity
import com.bigyancodes.lazytap.R
import com.bigyancodes.lazytap.net.ConnectionState
import com.bigyancodes.lazytap.net.PcState

/**
 * Home-screen widget: what's playing, play/pause, next/previous, volume, mute and lock.
 * While not connected, every button opens LazyTap and connects to your PC.
 */
class RemoteWidget : AppWidgetProvider() {

    companion object {
        private const val ACTION_COMMAND = "com.bigyancodes.lazytap.widget.COMMAND"
        private const val EXTRA_COMMAND = "command"

        private val BUTTONS = listOf(
            R.id.widget_prev to "MEDIA PREV",
            R.id.widget_play to "MEDIA PLAYPAUSE",
            R.id.widget_next to "MEDIA NEXT",
            R.id.widget_vol_down to "VOL DOWN",
            R.id.widget_mute to "VOL MUTE",
            R.id.widget_vol_up to "VOL UP",
            R.id.widget_lock to "POWER LOCK",
        )

        /** Redraws every LazyTap widget (called when the connection or the song changes). */
        fun refreshAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, RemoteWidget::class.java))
            if (ids.isNotEmpty()) render(context, manager, ids)
        }

        /** Changes only when something the widget shows changes. */
        fun key(state: ConnectionState, pc: PcState?): String {
            val media = pc?.media
            return listOf(state::class.simpleName, (state as? ConnectionState.Connected)?.pcName, media?.title, media?.artist, media?.isPlaying)
                .joinToString("|")
        }

        private fun render(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val client = LazyTap.client(context)
            val state = client.state.value
            val media = client.pcState.value?.media?.takeIf { it.title.isNotBlank() }
            val connected = state is ConnectionState.Connected

            val views = RemoteViews(context.packageName, R.layout.widget_remote)
            val (title, subtitle) = when {
                state is ConnectionState.Connected && media != null ->
                    media.title to listOf(media.artist, state.pcName).filter { it.isNotBlank() }.joinToString(" · ")
                state is ConnectionState.Connected -> state.pcName to "Connected · nothing playing"
                state is ConnectionState.Reconnecting -> state.pcName to "Reconnecting…"
                state is ConnectionState.Connecting -> "LazyTap" to "Connecting…"
                else -> "LazyTap" to "Tap to connect to your PC"
            }
            views.setTextViewText(R.id.widget_title, title)
            views.setTextViewText(R.id.widget_subtitle, subtitle)
            views.setTextViewText(R.id.widget_play, if (media?.isPlaying == true) "❚❚" else "▶")

            val open = openAppIntent(context)
            views.setOnClickPendingIntent(R.id.widget_header, open)
            BUTTONS.forEachIndexed { index, (id, command) ->
                views.setOnClickPendingIntent(id, if (connected) commandIntent(context, index, command) else open)
            }
            manager.updateAppWidget(ids, views)
        }

        private fun commandIntent(context: Context, requestCode: Int, command: String): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                requestCode,
                Intent(context, RemoteWidget::class.java)
                    .setAction(ACTION_COMMAND)
                    .putExtra(EXTRA_COMMAND, command),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )

        private fun openAppIntent(context: Context): PendingIntent =
            PendingIntent.getActivity(
                context,
                100,
                Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra(MainActivity.EXTRA_CONNECT, true),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        render(context, appWidgetManager, appWidgetIds)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action != ACTION_COMMAND) return
        val command = intent.getStringExtra(EXTRA_COMMAND) ?: return
        val client = LazyTap.client(context)
        if (client.isConnected) {
            client.command(command)
        } else {
            refreshAll(context) // the app was closed meanwhile: show "Tap to connect" again
        }
    }
}
