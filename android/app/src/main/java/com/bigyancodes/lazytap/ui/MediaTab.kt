package com.bigyancodes.lazytap.ui

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bigyancodes.lazytap.net.BrightnessInfo
import com.bigyancodes.lazytap.net.MediaInfo
import com.bigyancodes.lazytap.net.Remote
import com.bigyancodes.lazytap.net.VolumeInfo
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private const val SLIDER_SEND_INTERVAL_MS = 50L

@Composable
fun MediaTab(client: Remote, onOpenScreen: () -> Unit = {}, onOpenTimer: () -> Unit = {}) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FullscreenKeys(client)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (client.isBasic) BasicMediaControls(client)
            else LoungeMediaControls(client, onOpenScreen, onOpenTimer)
        }
    }
}

@Composable
private fun LoungeMediaControls(client: Remote, onOpenScreen: () -> Unit, onOpenTimer: () -> Unit) {
    val state by client.pcState.collectAsStateWithLifecycle()
    val artwork by client.artwork.collectAsStateWithLifecycle()
    val media = state?.media
    val brightness = state?.brightness
    val art = artwork?.takeIf { media?.artId != null && it.id == media.artId }?.bitmap

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        CompactNowPlaying(media, art, state != null)
        if (media != null && media.durationMs > 0) SeekBar(client, media, state?.receivedAt ?: 0L)
        PlaybackControls(client, media?.isPlaying, media?.canPrev ?: true, media?.canNext ?: true)
        VolumeCard(client, state?.volume)
        when {
            state == null -> Text("Reading screen brightness…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            brightness?.supported == true -> BrightnessCard(client, brightness)
            else -> LtCard {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    LtIcon(LtSymbol.Sun)
                    Text("Screen brightness is unavailable for this display.", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        AppVolumesCard(client, initiallyExpanded = true)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            LoungeQuickAction(LtSymbol.Moon, "Sleep timer", onOpenTimer, Modifier.weight(1f))
            LoungeQuickAction(LtSymbol.Screen, "PC screen view", onOpenScreen, Modifier.weight(1f))
        }
        Text("Use Fullscreen for your active PC video or player, and Esc to exit. Use the Screen tab to view your desktop.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun CompactNowPlaying(media: MediaInfo?, art: Bitmap?, stateKnown: Boolean) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(76.dp).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
            if (art != null) Image(art.asImageBitmap(), "Album artwork", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else LtIcon(LtSymbol.Media, size = 30.dp)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Now playing", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            Text(if (!stateKnown) "Getting your media…" else media?.title?.takeIf { it.isNotBlank() } ?: "Nothing playing yet",
                style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(media?.artist?.takeIf { it.isNotBlank() }, media?.app?.takeIf { it.isNotBlank() })
                .joinToString(" · ").ifBlank { "Start music or a video on your PC" },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun BasicMediaControls(client: Remote) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Media controls", style = MaterialTheme.typography.headlineSmall)
            Text("Keyboard-style controls for your music and videos.", style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        PlaybackControls(client, playing = null)
        LtCard {
            Text("Volume", style = MaterialTheme.typography.titleMedium)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                TransportButton(LtSymbol.VolumeDown, "Decrease volume") { client.command("VOL DOWN") }
                TransportButton(LtSymbol.Mute, "Toggle mute") { client.command("VOL MUTE") }
                TransportButton(LtSymbol.VolumeUp, "Increase volume") { client.command("VOL UP") }
            }
        }
        LtCard {
            Text("Laptop brightness", style = MaterialTheme.typography.titleMedium)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                OutlinedButton(onClick = { client.command("BRIGHTKEY DOWN") }) { Text("Dimmer") }
                OutlinedButton(onClick = { client.command("BRIGHTKEY UP") }) { Text("Brighter") }
            }
        }
        Text("For album artwork, a seek bar and exact volume, connect through the LazyTap agent on your PC.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun RowScope.LoungeQuickAction(symbol: LtSymbol, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(onClick = onClick, modifier = modifier.heightIn(min = 52.dp), shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            LtIcon(symbol, size = 18.dp)
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun PlaybackControls(client: Remote, playing: Boolean?, canPrev: Boolean = true, canNext: Boolean = true) {
    val haptics = LocalHapticFeedback.current
    fun send(command: String) {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        client.command(command)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        TransportButton(LtSymbol.Rewind, "Back ten seconds", caption = "10s") { send("SEEKBY -10000") }
        TransportButton(LtSymbol.Previous, "Previous track", canPrev) { send("MEDIA PREV") }
        Button(onClick = { send("MEDIA PLAYPAUSE") }, shape = CircleShape,
            contentPadding = PaddingValues(0.dp), modifier = Modifier.size(72.dp)) {
            LtIcon(if (playing == true) LtSymbol.Pause else LtSymbol.Play,
                if (playing == null) "Play or pause" else if (playing) "Pause" else "Play", size = 30.dp)
        }
        TransportButton(LtSymbol.Next, "Next track", canNext) { send("MEDIA NEXT") }
        TransportButton(LtSymbol.Forward, "Forward ten seconds", caption = "10s") { send("SEEKBY 10000") }
    }
}

@Composable
private fun TransportButton(symbol: LtSymbol, description: String, enabled: Boolean = true, caption: String? = null, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(48.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            LtIcon(symbol, description, size = if (caption == null) 24.dp else 19.dp)
            caption?.let { Text(it, style = MaterialTheme.typography.labelSmall) }
        }
    }
}

@Composable
private fun SeekBar(client: Remote, media: MediaInfo, receivedAt: Long) {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(media.isPlaying, receivedAt) {
        now = SystemClock.elapsedRealtime()
        while (media.isPlaying) { delay(500); now = SystemClock.elapsedRealtime() }
    }
    val elapsed = if (media.isPlaying) (now - receivedAt).coerceAtLeast(0) else 0
    val live = (media.positionMs + elapsed).coerceIn(0, media.durationMs)
    var dragging by remember { mutableStateOf<Float?>(null) }
    Column {
        Slider(value = (dragging ?: (live.toFloat() / media.durationMs)).coerceIn(0f, 1f),
            onValueChange = { dragging = it }, onValueChangeFinished = {
                dragging?.let { client.command("SEEK ${(it * media.durationMs).toLong()}") }; dragging = null
            }, enabled = media.canSeek, modifier = Modifier.semantics { contentDescription = "Playback position" })
        Row(Modifier.fillMaxWidth()) {
            Text(formatTime(dragging?.let { (it * media.durationMs).toLong() } ?: live),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            Text(formatTime(media.durationMs), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun VolumeCard(client: Remote, volume: VolumeInfo?) {
    val muted = volume?.muted == true
    LevelCard("Volume", if (muted) LtSymbol.Mute else LtSymbol.Volume, volume?.level, muted,
        onIconClick = { client.command(if (muted) "MUTE OFF" else "MUTE ON") },
        send = { client.command("VOLSET $it") })
}

@Composable
private fun BrightnessCard(client: Remote, brightness: BrightnessInfo) {
    LevelCard("Screen brightness", LtSymbol.Sun, brightness.level, false, send = { client.command("BRIGHT $it") })
}

@Composable
private fun LevelCard(title: String, icon: LtSymbol, level: Int?, muted: Boolean,
    onIconClick: (() -> Unit)? = null, send: (Int) -> Unit) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    var lastSentAt by remember { mutableLongStateOf(0L) }
    val value = dragging ?: ((level ?: 0) / 100f)
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onIconClick != null) {
                    IconButton(onClick = onIconClick, enabled = level != null, modifier = Modifier.size(48.dp)) {
                        LtIcon(icon, if (muted) "Unmute" else "Mute", size = 21.dp)
                    }
                } else LtIcon(icon, modifier = Modifier.padding(12.dp), size = 21.dp)
                Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text(if (level == null && dragging == null) "Waiting…" else "${(value * 100).roundToInt()}%${if (muted) " · muted" else ""}",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Slider(value = value, onValueChange = {
                dragging = it
                val time = SystemClock.uptimeMillis()
                if (time - lastSentAt >= SLIDER_SEND_INTERVAL_MS) { send((it * 100).roundToInt()); lastSentAt = time }
            }, onValueChangeFinished = { dragging?.let { send((it * 100).roundToInt()) }; dragging = null },
                enabled = level != null, modifier = Modifier.semantics { contentDescription = title })
        }
    }
}

@Composable
private fun FullscreenKeys(client: Remote) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedButton(onClick = { client.command("KEY F") }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
            LtIcon(LtSymbol.Expand, size = 18.dp); Spacer(Modifier.width(8.dp)); Text("Fullscreen")
        }
        OutlinedButton(onClick = { client.command("KEY ESC") }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("Esc") }
    }
}

private fun formatTime(ms: Long): String {
    val seconds = (ms / 1_000).coerceAtLeast(0)
    return if (seconds >= 3_600) "%d:%02d:%02d".format(seconds / 3_600, seconds % 3_600 / 60, seconds % 60)
    else "%d:%02d".format(seconds / 60, seconds % 60)
}
