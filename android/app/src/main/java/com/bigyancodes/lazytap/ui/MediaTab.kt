package com.bigyancodes.lazytap.ui

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.ui.draw.blur
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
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

/** How much bigger than its real size a cover may be drawn before it starts to look soft. */
private const val MAX_ART_STRETCH = 1.5f

@Composable
fun MediaTab(client: Remote, onOpenScreen: () -> Unit = {}, onOpenTimer: () -> Unit = {}) {
    if (client.isBasic) BasicMediaControls(client)
    else LoungeMediaControls(client, onOpenScreen, onOpenTimer)
}

@Composable
private fun LoungeMediaControls(client: Remote, onOpenScreen: () -> Unit, onOpenTimer: () -> Unit) {
    val state by client.pcState.collectAsStateWithLifecycle()
    val artwork by client.artwork.collectAsStateWithLifecycle()
    val media = state?.media
    val brightness = state?.brightness
    val art = artwork?.takeIf { media?.artId != null && it.id == media.artId }?.bitmap

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        NowPlayingCard(client, media, art, state != null, state?.receivedAt ?: 0L)
        VolumeCard(client, state?.volume)
        FullscreenKeys(client)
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
        AppVolumesCard(client)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            LoungeQuickAction(LtSymbol.Moon, "Sleep timer", onOpenTimer, Modifier.weight(1f))
            LoungeQuickAction(LtSymbol.Screen, "PC screen view", onOpenScreen, Modifier.weight(1f))
        }
        Spacer(Modifier.height(4.dp))
    }
}

/**
 * The big "now playing" card: artwork, title, seek bar and play controls, tinted with the
 * artwork's own colour.
 */
@Composable
private fun NowPlayingCard(client: Remote, media: MediaInfo?, art: Bitmap?, stateKnown: Boolean, receivedAt: Long) {
    val fallback = MaterialTheme.colorScheme.primaryContainer
    val artColor = remember(art) { art?.let { vividAverageColor(it) } }
    val tint by animateColorAsState(artColor ?: fallback, animationSpec = tween(600), label = "artwork colour")
    val surface = MaterialTheme.colorScheme.surface
    Surface(shape = RoundedCornerShape(32.dp), color = surface, modifier = Modifier.fillMaxWidth()) {
      Box {
        // Behind everything: the artwork itself, heavily blurred. Blur hides low resolution, so even a
        // tiny browser thumbnail fills the card with its colours and still looks good (Android 12+).
        if (art != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Image(
                art.asImageBitmap(), null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize().blur(48.dp).alpha(0.7f),
            )
        }
        Column(
            Modifier
                .background(Brush.verticalGradient(listOf(tint.copy(alpha = 0.35f), surface.copy(alpha = 0.55f), surface)))
                .padding(horizontal = 20.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Square album covers stay square; wide video thumbnails (YouTube, Netflix…) keep their
            // shape instead of being cut off at the sides.
            val aspect = art?.let { (it.width.toFloat() / it.height.coerceAtLeast(1)).coerceIn(1f, 1.85f) } ?: 1f
            val wide = aspect > 1.2f
            // Never stretch a cover far beyond its real pixels: many apps give Windows only ~300 px
            // covers, which look blurry when blown up to fill the card.
            val density = LocalDensity.current
            val sharpLimit = art?.let { with(density) { (it.width * MAX_ART_STRETCH).toDp() } } ?: 300.dp
            val maxWidth = minOf(if (wide) 480.dp else 260.dp, maxOf(sharpLimit, 112.dp))
            Surface(
                shape = RoundedCornerShape(if (wide) 20.dp else 26.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                shadowElevation = 10.dp,
                modifier = Modifier
                    // The size limit must come first: after fillMaxWidth it would be ignored.
                    .widthIn(max = maxWidth)
                    .fillMaxWidth()
                    .aspectRatio(aspect),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Crossfade(targetState = art, animationSpec = tween(400), label = "artwork") { bitmap ->
                        if (bitmap != null) {
                            Image(bitmap.asImageBitmap(), "Album artwork", Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop, filterQuality = FilterQuality.High)
                        } else {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                LtIcon(LtSymbol.Media, size = 56.dp, modifier = Modifier.alpha(0.6f))
                            }
                        }
                    }
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    if (!stateKnown) "Getting your media…" else media?.title?.takeIf { it.isNotBlank() } ?: "Nothing playing",
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    listOfNotNull(media?.artist?.takeIf { it.isNotBlank() }, media?.app?.takeIf { it.isNotBlank() })
                        .joinToString(" · ").ifBlank { "Play music or a video on your PC" },
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (media != null && media.durationMs > 0) SeekBar(client, media, receivedAt)
            PlaybackControls(client, media?.isPlaying, media?.canPrev ?: true, media?.canNext ?: true)
        }
      }
    }
}

/** The artwork's average colour, made a little more vivid so the card doesn't look muddy. */
private fun vividAverageColor(bitmap: Bitmap): Color? = runCatching {
    val pixel = Bitmap.createScaledBitmap(bitmap, 1, 1, true).getPixel(0, 0)
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(pixel, hsv)
    hsv[1] = (hsv[1] * 1.4f).coerceIn(0.25f, 0.85f)
    hsv[2] = hsv[2].coerceIn(0.45f, 0.9f)
    Color(android.graphics.Color.HSVToColor(hsv))
}.getOrNull()

@Composable
private fun BasicMediaControls(client: Remote) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Media controls", style = MaterialTheme.typography.headlineSmall)
            Text("Keyboard-style controls for your music and videos.", style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        PlaybackControls(client, playing = null)
        FullscreenKeys(client)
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
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        TransportButton(LtSymbol.Rewind, "Back ten seconds", caption = "10s") { send("SEEKBY -10000") }
        TransportButton(LtSymbol.Previous, "Previous track", canPrev, large = true) { send("MEDIA PREV") }
        val scale by animateFloatAsState(if (playing == true) 1f else 0.94f, label = "play button")
        FilledIconButton(
            onClick = { send("MEDIA PLAYPAUSE") },
            shape = CircleShape,
            modifier = Modifier.size(76.dp).graphicsLayer { scaleX = scale; scaleY = scale },
        ) {
            LtIcon(if (playing == true) LtSymbol.Pause else LtSymbol.Play,
                if (playing == null) "Play or pause" else if (playing) "Pause" else "Play", size = 32.dp)
        }
        TransportButton(LtSymbol.Next, "Next track", canNext, large = true) { send("MEDIA NEXT") }
        TransportButton(LtSymbol.Forward, "Forward ten seconds", caption = "10s") { send("SEEKBY 10000") }
    }
}

@Composable
private fun TransportButton(
    symbol: LtSymbol,
    description: String,
    enabled: Boolean = true,
    caption: String? = null,
    large: Boolean = false,
    onClick: () -> Unit,
) {
    if (large) {
        FilledTonalIconButton(onClick = onClick, enabled = enabled, shape = CircleShape, modifier = Modifier.size(56.dp)) {
            LtIcon(symbol, description, size = 24.dp)
        }
    } else {
        IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(48.dp)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                LtIcon(symbol, description, size = if (caption == null) 24.dp else 18.dp)
                caption?.let { Text(it, style = MaterialTheme.typography.labelSmall) }
            }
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

/** Video helpers: make the PC's player fullscreen (F) or leave fullscreen (Esc). */
@Composable
private fun FullscreenKeys(client: Remote) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        VideoKey(LtSymbol.Expand, "Fullscreen", Modifier.weight(1f)) { client.command("KEY F") }
        VideoKey(LtSymbol.Close, "Exit (Esc)", Modifier.weight(1f)) { client.command("KEY ESC") }
    }
}

@Composable
private fun VideoKey(symbol: LtSymbol, label: String, modifier: Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.heightIn(min = 52.dp)) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            LtIcon(symbol, size = 18.dp)
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

private fun formatTime(ms: Long): String {
    val seconds = (ms / 1_000).coerceAtLeast(0)
    return if (seconds >= 3_600) "%d:%02d:%02d".format(seconds / 3_600, seconds % 3_600 / 60, seconds % 60)
    else "%d:%02d".format(seconds / 60, seconds % 60)
}
