package com.bigyancodes.lazytap.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.VolumeProvider
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.IBinder
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.bigyancodes.lazytap.LazyTap
import com.bigyancodes.lazytap.MainActivity
import com.bigyancodes.lazytap.R
import com.bigyancodes.lazytap.net.Artwork
import com.bigyancodes.lazytap.net.ConnectionState
import com.bigyancodes.lazytap.net.LazyTapClient
import com.bigyancodes.lazytap.net.PcState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Keeps the PC connection alive while LazyTap is in the background, and shows what's playing on the
 * PC as a media notification: in the notification shade, on the lock screen and in Quick Settings,
 * with play/pause, next, previous and seek. While it runs, the phone's volume buttons can change the
 * PC's volume even with the screen off (when the PC is playing).
 *
 * Started by the app when it connects; stops itself when the connection ends.
 */
class RemoteService : Service() {

    companion object {
        private const val TAG = "LazyTapService"
        private const val CHANNEL_ID = "connection"
        private const val NOTIFICATION_ID = 47
        private const val ACTION_PLAY_PAUSE = "com.bigyancodes.lazytap.action.PLAY_PAUSE"
        private const val ACTION_NEXT = "com.bigyancodes.lazytap.action.NEXT"
        private const val ACTION_PREV = "com.bigyancodes.lazytap.action.PREV"
        private const val ACTION_DISCONNECT = "com.bigyancodes.lazytap.action.DISCONNECT"
        private const val CUSTOM_DISCONNECT = "disconnect"
        private const val CUSTOM_BACK_10 = "back10"
        private const val CUSTOM_FORWARD_10 = "forward10"

        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, RemoteService::class.java))
            } catch (e: Exception) {
                // e.g. Android refusing a start from the background; the remote still works in the app.
                Log.w(TAG, "Couldn't start the background connection: ${e.message}")
            }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var client: LazyTapClient
    private lateinit var session: MediaSession
    private var volumeProvider: VolumeProvider? = null
    private var lastNotificationKey: String? = null
    private var stopped = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        client = LazyTap.client(this)
        createChannel()
        session = MediaSession(this, "LazyTap").apply {
            setCallback(sessionCallback)
            setSessionActivity(openAppIntent())
        }

        // Android needs the notification within a few seconds of starting.
        val first = buildNotification(title = "LazyTap", text = "Connected to your PC", art = null, playing = false)
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            first,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
        )

        scope.launch {
            combine(client.state, client.pcState, client.artwork) { state, pc, art -> Triple(state, pc, art) }
                .collect { (state, pc, art) -> render(state, pc, art) }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            null -> {
                // (Re)started by the app: make sure we're in the foreground again.
                stopped = false
                lastNotificationKey = null
                ServiceCompat.startForeground(
                    this,
                    NOTIFICATION_ID,
                    buildNotification(title = "LazyTap", text = "Connected to your PC", art = null, playing = false),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
                )
                render(client.state.value, client.pcState.value, client.artwork.value)
            }
            ACTION_PLAY_PAUSE -> client.command("MEDIA PLAYPAUSE")
            ACTION_NEXT -> client.command("MEDIA NEXT")
            ACTION_PREV -> client.command("MEDIA PREV")
            ACTION_DISCONNECT -> client.disconnect()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        session.isActive = false
        session.release()
        super.onDestroy()
    }

    // ---------- What the phone shows ----------

    private fun render(state: ConnectionState, pc: PcState?, art: Artwork?) {
        val pcName: String
        val reconnecting: Boolean
        when (state) {
            is ConnectionState.Connected -> {
                pcName = state.pcName
                reconnecting = false
            }
            is ConnectionState.Reconnecting -> {
                pcName = state.pcName
                reconnecting = true
            }
            else -> {
                stopEverything()
                return
            }
        }

        val media = pc?.media?.takeIf { it.title.isNotBlank() }
        val playing = media?.isPlaying == true
        val artId = media?.artId
        val artBitmap = if (art != null && artId != null && art.id == artId) art.bitmap else null

        val title = when {
            reconnecting -> pcName
            media != null -> media.title
            else -> pcName
        }
        val text = when {
            reconnecting -> "Reconnecting…"
            media != null -> listOf(media.artist, media.app).filter { it.isNotBlank() }.joinToString(" · ")
                .ifEmpty { pcName }
            else -> "Connected · nothing playing"
        }

        // Media session: lock screen, Quick Settings player, Bluetooth car displays…
        session.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, text)
                .putString(MediaMetadata.METADATA_KEY_ALBUM, media?.album.orEmpty())
                .putLong(MediaMetadata.METADATA_KEY_DURATION, media?.takeIf { it.canSeek }?.durationMs ?: 0L)
                .apply { if (artBitmap != null) putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, artBitmap) }
                .build(),
        )

        var actions = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS
        if (media != null && media.canSeek && media.durationMs > 0) actions = actions or PlaybackState.ACTION_SEEK_TO
        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(actions)
                .setState(
                    if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                    media?.positionMs ?: 0L,
                    if (playing) 1f else 0f,
                    pc?.receivedAt ?: android.os.SystemClock.elapsedRealtime(),
                )
                .addCustomAction(
                    PlaybackState.CustomAction.Builder(CUSTOM_BACK_10, "Back 10 seconds", R.drawable.ic_rewind).build(),
                )
                .addCustomAction(
                    PlaybackState.CustomAction.Builder(CUSTOM_FORWARD_10, "Forward 10 seconds", R.drawable.ic_fast_forward).build(),
                )
                .addCustomAction(
                    PlaybackState.CustomAction.Builder(CUSTOM_DISCONNECT, "Disconnect", R.drawable.ic_close).build(),
                )
                .build(),
        )
        session.isActive = true

        // The phone's volume buttons → the PC's volume (exact 0–100).
        pc?.volume?.let { volume ->
            val provider = volumeProvider ?: object : VolumeProvider(VolumeProvider.VOLUME_CONTROL_ABSOLUTE, 100, volume.level) {
                override fun onSetVolumeTo(level: Int) {
                    currentVolume = level.coerceIn(0, 100)
                    client.command("VOLSET $currentVolume")
                }

                override fun onAdjustVolume(direction: Int) {
                    val next = (currentVolume + direction * 5).coerceIn(0, 100)
                    if (next != currentVolume) {
                        currentVolume = next
                        client.command("VOLSET $next")
                    }
                }
            }.also {
                volumeProvider = it
                session.setPlaybackToRemote(it)
            }
            if (provider.currentVolume != volume.level) provider.currentVolume = volume.level
        }

        // Only rebuild the notification when something visible changed.
        val key = listOf(title, text, playing, artBitmap?.generationId, reconnecting).joinToString("|")
        if (key != lastNotificationKey) {
            lastNotificationKey = key
            getSystemService(NotificationManager::class.java)
                ?.notify(NOTIFICATION_ID, buildNotification(title, text, artBitmap, playing))
        }
    }

    private fun stopEverything() {
        if (stopped) return
        stopped = true
        session.isActive = false
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun buildNotification(title: String, text: String, art: Bitmap?, playing: Boolean): Notification =
        Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_lazytap)
            .setContentTitle(title)
            .setContentText(text)
            .setLargeIcon(art)
            .setContentIntent(openAppIntent())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setColor(0xFF8A16F0.toInt())
            .addAction(action(R.drawable.ic_skip_previous, "Previous", ACTION_PREV))
            .addAction(
                if (playing) action(R.drawable.ic_pause, "Pause", ACTION_PLAY_PAUSE)
                else action(R.drawable.ic_play, "Play", ACTION_PLAY_PAUSE),
            )
            .addAction(action(R.drawable.ic_skip_next, "Next", ACTION_NEXT))
            .addAction(action(R.drawable.ic_close, "Disconnect", ACTION_DISCONNECT))
            .setStyle(
                Notification.MediaStyle()
                    .setMediaSession(session.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2),
            )
            .build()

    private fun action(icon: Int, label: String, intentAction: String): Notification.Action {
        val intent = Intent(this, RemoteService::class.java).setAction(intentAction)
        val pending = PendingIntent.getService(
            this,
            intentAction.hashCode(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return Notification.Action.Builder(Icon.createWithResource(this, icon), label, pending).build()
    }

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel),
            NotificationManager.IMPORTANCE_LOW, // no sound, no pop-up
        ).apply {
            description = getString(R.string.notification_channel_description)
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
    }

    // ---------- Buttons on the lock screen / notification / headphones ----------

    private val sessionCallback = object : MediaSession.Callback() {
        override fun onPlay() = client.command("MEDIA PLAYPAUSE")
        override fun onPause() = client.command("MEDIA PLAYPAUSE")
        override fun onSkipToNext() = client.command("MEDIA NEXT")
        override fun onSkipToPrevious() = client.command("MEDIA PREV")
        override fun onFastForward() = client.command("SEEKBY 10000")
        override fun onRewind() = client.command("SEEKBY -10000")
        override fun onSeekTo(pos: Long) = client.command("SEEK $pos")

        override fun onCustomAction(action: String, extras: android.os.Bundle?) {
            when (action) {
                CUSTOM_BACK_10 -> client.command("SEEKBY -10000")
                CUSTOM_FORWARD_10 -> client.command("SEEKBY 10000")
                CUSTOM_DISCONNECT -> client.disconnect()
            }
        }
    }
}
