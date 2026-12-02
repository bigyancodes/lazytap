package com.bigyancodes.lazytap.ui

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bigyancodes.lazytap.net.BrightnessInfo
import com.bigyancodes.lazytap.net.Remote
import com.bigyancodes.lazytap.net.MediaInfo
import com.bigyancodes.lazytap.net.VolumeInfo
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** How often sliders send while you drag, so the PC follows your finger without flooding it. */
private const val SLIDER_SEND_INTERVAL_MS = 50L

@Composable
fun MediaTab(client: Remote) {
    if (client.isBasic) BasicMediaControls(client) else FullMediaControls(client)
}

@Composable
private fun FullMediaControls(client: Remote) {
    val state by client.pcState.collectAsStateWithLifecycle()
    val artwork by client.artwork.collectAsStateWithLifecycle()

    val media = state?.media
    val artId = media?.artId
    val art = artwork?.takeIf { artId != null && it.id == artId }?.bitmap

    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
    ) {
        NowPlayingCard(client, media, state?.receivedAt ?: 0L, art)
        VolumeCard(client, state?.volume)
        AppVolumesCard(client)
        state?.brightness?.takeIf { it.supported }?.let { BrightnessCard(client, it) }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { client.command("KEY F") }, modifier = Modifier.weight(1f)) {
                Text("⛶  Fullscreen")
            }
            OutlinedButton(onClick = { client.command("KEY ESC") }, modifier = Modifier.weight(1f)) {
                Text("Esc")
            }
        }
        Text(
            "Works with Spotify, YouTube and Netflix in your browser, Media Player, VLC and other apps " +
                "that show in Windows' media pop-up. Your phone's volume buttons also change the PC volume.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ---------- Bluetooth mode: media keys only ----------

@Composable
private fun BasicMediaControls(client: Remote) {
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
    ) {
        SectionCard {
            Text("Playback", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(12.dp))
            Row(
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                RoundButton("⏮") { client.command("MEDIA PREV") }
                RoundButton("⏪") { client.command("SEEKBY -10000") }
                PlayPauseButton(playing = false, label = "⏯") { client.command("MEDIA PLAYPAUSE") }
                RoundButton("⏩") { client.command("SEEKBY 10000") }
                RoundButton("⏭") { client.command("MEDIA NEXT") }
            }
        }
        SectionCard {
            Text("Volume", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(12.dp))
            Row(
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                RoundButton("🔉") { client.command("VOL DOWN") }
                RoundButton("🔇") { client.command("VOL MUTE") }
                RoundButton("🔊") { client.command("VOL UP") }
            }
        }
        SectionCard {
            Text("Screen brightness (laptops)", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(12.dp))
            Row(
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                RoundButton("🔅") { client.command("BRIGHTKEY DOWN") }
                RoundButton("🔆") { client.command("BRIGHTKEY UP") }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { client.command("KEY F") }, modifier = Modifier.weight(1f)) { Text("⛶  Fullscreen") }
            OutlinedButton(onClick = { client.command("KEY ESC") }, modifier = Modifier.weight(1f)) { Text("Esc") }
        }
        Text(
            "Bluetooth mode sends media keys, like a keyboard's. For now playing, a seek bar and a volume slider, " +
                "install the LazyTap app on your PC.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ---------- Now playing ----------

@Composable
private fun NowPlayingCard(client: Remote, media: MediaInfo?, receivedAt: Long, art: Bitmap?) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Artwork(art)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = media?.title?.ifBlank { null } ?: "Nothing playing",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = listOfNotNull(media?.artist?.ifBlank { null }, media?.app?.ifBlank { null })
                        .joinToString(" · ")
                        .ifEmpty { "Start music or a video on your PC" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (media != null && media.durationMs > 0) {
            Spacer(Modifier.height(8.dp))
            SeekBar(client, media, receivedAt)
        } else {
            Spacer(Modifier.height(16.dp))
        }

        Row(
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            RoundButton("⏮", enabled = media?.canPrev ?: true) { client.command("MEDIA PREV") }
            RoundButton("⏪") { client.command("SEEKBY -10000") }
            PlayPauseButton(playing = media?.isPlaying == true) { client.command("MEDIA PLAYPAUSE") }
            RoundButton("⏩") { client.command("SEEKBY 10000") }
            RoundButton("⏭", enabled = media?.canNext ?: true) { client.command("MEDIA NEXT") }
        }
    }
}

@Composable
private fun Artwork(bitmap: Bitmap?) {
    val modifier = Modifier.size(76.dp).clip(RoundedCornerShape(14.dp))
    if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = "Album art",
            contentScale = ContentScale.Crop,
            modifier = modifier,
        )
    } else {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier.background(MaterialTheme.colorScheme.primaryContainer),
        ) {
            Text("🎵", style = MaterialTheme.typography.headlineMedium)
        }
    }
}

@Composable
private fun SeekBar(client: Remote, media: MediaInfo, receivedAt: Long) {
    // Tick twice a second while playing so the bar moves smoothly between updates from the PC.
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(media.isPlaying, receivedAt) {
        now = SystemClock.elapsedRealtime()
        while (media.isPlaying) {
            delay(500)
            now = SystemClock.elapsedRealtime()
        }
    }

    val elapsed = if (media.isPlaying) (now - receivedAt).coerceAtLeast(0) else 0
    val live = (media.positionMs + elapsed).coerceIn(0, media.durationMs)
    var dragging by remember { mutableStateOf<Float?>(null) }
    val fraction = dragging ?: (live.toFloat() / media.durationMs)

    Slider(
        value = fraction.coerceIn(0f, 1f),
        onValueChange = { dragging = it },
        onValueChangeFinished = {
            dragging?.let { client.command("SEEK ${(it * media.durationMs).toLong()}") }
            dragging = null
        },
        enabled = media.canSeek,
    )
    Row(Modifier.fillMaxWidth()) {
        val shown = dragging?.let { (it * media.durationMs).toLong() } ?: live
        Text(formatTime(shown), style = MaterialTheme.typography.labelSmall)
        Spacer(Modifier.weight(1f))
        Text(formatTime(media.durationMs), style = MaterialTheme.typography.labelSmall)
    }
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun RoundButton(symbol: String, enabled: Boolean = true, onClick: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    FilledTonalButton(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        enabled = enabled,
        shape = CircleShape,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
        modifier = Modifier.size(56.dp),
    ) {
        Text(symbol, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
private fun PlayPauseButton(playing: Boolean, label: String? = null, onClick: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    Button(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        shape = CircleShape,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
        modifier = Modifier.size(72.dp),
    ) {
        Text(label ?: if (playing) "⏸" else "▶", style = MaterialTheme.typography.headlineMedium)
    }
}

// ---------- Volume & brightness ----------

@Composable
private fun VolumeCard(client: Remote, volume: VolumeInfo?) {
    val muted = volume?.muted == true
    LevelCard(
        title = "Volume",
        icon = if (muted || volume?.level == 0) "🔇" else "🔊",
        onIconClick = { client.command(if (muted) "MUTE OFF" else "MUTE ON") },
        level = volume?.level,
        dimmed = muted,
        waitingText = "Waiting for the PC…",
        send = { client.command("VOLSET $it") },
    )
}

@Composable
private fun BrightnessCard(client: Remote, brightness: BrightnessInfo) {
    LevelCard(
        title = "Screen brightness",
        icon = "☀️",
        onIconClick = null,
        level = brightness.level,
        dimmed = false,
        waitingText = "",
        send = { client.command("BRIGHT $it") },
    )
}

/** A card with a 0–100 slider that follows your finger live and then settles on the PC's value. */
@Composable
private fun LevelCard(
    title: String,
    icon: String,
    onIconClick: (() -> Unit)?,
    level: Int?,
    dimmed: Boolean,
    waitingText: String,
    send: (Int) -> Unit,
) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    var lastSentAt by remember { mutableLongStateOf(0L) }
    val value = dragging ?: ((level ?: 0) / 100f)

    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.weight(1f))
            Text(
                if (level == null && dragging == null) "" else "${(value * 100).roundToInt()}%" + if (dimmed) " · muted" else "",
                style = MaterialTheme.typography.labelLarge,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onIconClick != null) {
                TextButton(onClick = onIconClick, enabled = level != null) {
                    Text(icon, style = MaterialTheme.typography.titleLarge)
                }
            } else {
                Text(icon, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 12.dp))
            }
            Slider(
                value = value,
                onValueChange = { v ->
                    dragging = v
                    val t = SystemClock.uptimeMillis()
                    if (t - lastSentAt >= SLIDER_SEND_INTERVAL_MS) {
                        send((v * 100).roundToInt())
                        lastSentAt = t
                    }
                },
                onValueChangeFinished = {
                    dragging?.let { send((it * 100).roundToInt()) }
                    dragging = null
                },
                enabled = level != null,
                modifier = Modifier.weight(1f),
            )
        }
        if (level == null && waitingText.isNotEmpty()) {
            Text(waitingText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ---------- Shared ----------

@Composable
private fun SectionCard(content: @Composable () -> Unit) {
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) { content() }
    }
}

private fun formatTime(ms: Long): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds) else "%d:%02d".format(minutes, seconds)
}
