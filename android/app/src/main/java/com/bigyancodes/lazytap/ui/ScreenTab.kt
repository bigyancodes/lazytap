package com.bigyancodes.lazytap.ui

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Surface

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bigyancodes.lazytap.net.Remote
import com.bigyancodes.lazytap.net.ScreenCursor
import com.bigyancodes.lazytap.net.ScreenFrame
import java.util.Locale
import kotlin.math.abs

/**
 * Picture size and frame rate presets. Bluetooth starts on Data saver.
 * [sharpen]: once the PC's screen stops changing, it sends one extra crisp, full-size picture.
 */
private enum class ScreenQuality(val label: String, val maxWidth: Int, val jpegQuality: Int, val fps: Int, val sharpen: Boolean) {
    Saver("Saver", 800, 45, 8, false),
    Smooth("Smooth", 1280, 60, 20, true),
    HD("HD", 1920, 80, 15, true),
    Ultra("Ultra", 2560, 90, 10, true),
}

private const val MAX_ZOOM = 5f

/**
 * Live view of the PC's screen. Tap the picture to click there, long-press to right-click, tap twice
 * to double-click, pinch to zoom. Streams only while this tab is open and the app is on screen.
 */
@Composable
fun ScreenTab(client: Remote, via: String, live: Boolean) {
    if (client.isBasic) {
        LtCard {
            LtIcon(LtSymbol.Screen, size = 40.dp)
            LtSectionTitle("See the bigger picture", "Screen viewing needs the LazyTap app on your PC. Connect through the Windows agent to see and control your desktop here.")
        }
    } else {
        FullScreenTab(client, via, live)
    }
}

@Composable
private fun FullScreenTab(client: Remote, via: String, live: Boolean) {
    val context = LocalContext.current
    val frame by client.screenFrame.collectAsStateWithLifecycle()
    val cursor by client.screenCursor.collectAsStateWithLifecycle()
    val denied by client.screenDenied.collectAsStateWithLifecycle()

    var quality by rememberSaveable {
        mutableStateOf(if (via == "Bluetooth") ScreenQuality.Saver else ScreenQuality.Smooth)
    }
    var monitor by rememberSaveable { mutableIntStateOf(0) }
    var fullScreen by rememberSaveable { mutableStateOf(false) }
    var showKeyboard by rememberSaveable { mutableStateOf(false) }
    var onScreen by remember { mutableStateOf(true) }

    // Only stream while you can see it (saves the PC's CPU, your data and your battery).
    LifecycleEventEffect(Lifecycle.Event.ON_START) { onScreen = true }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { onScreen = false }
    val bluetooth = via == "Bluetooth"
    LaunchedEffect(live, onScreen, quality, monitor, bluetooth) {
        if (live && onScreen) {
            // Bluetooth carries far less than Wi-Fi: small, fewer pictures keep it responsive.
            val width = if (bluetooth) minOf(quality.maxWidth, 560) else quality.maxWidth
            val jpeg = if (bluetooth) minOf(quality.jpegQuality, 40) else quality.jpegQuality
            val fps = if (bluetooth) minOf(quality.fps, 4) else quality.fps
            val sharpen = if (quality.sharpen && !bluetooth) 1 else 0
            client.command("VIEW START $monitor $width $jpeg $fps $sharpen")
        } else {
            client.command("VIEW STOP")
        }
    }
    DisposableEffect(Unit) { onDispose { client.command("VIEW STOP") } }

    // Frames per second actually arriving, for the status line.
    val arrivals = remember { ArrayDeque<Long>() }
    var fps by remember { mutableIntStateOf(0) }
    LaunchedEffect(frame?.id) {
        val now = SystemClock.uptimeMillis()
        if (frame != null) arrivals.addLast(now)
        while (arrivals.isNotEmpty() && now - arrivals.first() > 2_000) arrivals.removeFirst()
        fps = (arrivals.size + 1) / 2
    }

    val status = when {
        denied -> "Screen viewing is turned off on the PC (LazyTap menu → Allow phones to view the screen)."
        !live -> "Paused"
        frame == null && bluetooth -> "Waiting for the PC's screen… (Bluetooth is slow: use Wi-Fi for a smooth picture)"
        frame == null -> "Waiting for the PC's screen…"
        else -> String.format(Locale.US, "%d fps · %d KB", fps, (frame?.bytes ?: 0) / 1024) +
            if (bluetooth) " · Bluetooth" else ""
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxSize()) {
        // One compact toolbar, so the picture gets as much room as possible.
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            QualityPicker(quality, onPick = { quality = it }, modifier = Modifier.weight(1f))
            val count = frame?.monitorCount ?: 1
            if (count > 1) {
                ToolbarButton(LtSymbol.Screen, "Switch monitor (${monitor + 1} of $count)", label = "${monitor + 1}/$count") {
                    monitor = (monitor + 1) % count
                }
            }
            ToolbarButton(LtSymbol.Keyboard, if (showKeyboard) "Hide keyboard" else "Show keyboard", selected = showKeyboard) {
                showKeyboard = !showKeyboard
            }
            ToolbarButton(LtSymbol.Expand, "Fullscreen", filled = true) { fullScreen = true }
        }

        // ----- The picture -----
        // The frame takes exactly the picture's shape (no big black bars above and below a wide PC
        // screen on a tall phone), centred in the space available.
        val aspect = frame?.let { it.bitmap.width.toFloat() / it.bitmap.height.coerceAtLeast(1) }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(if (aspect != null) Modifier.fillMaxWidth().aspectRatio(aspect) else Modifier.fillMaxSize()) {
                ScreenViewer(
                    client = client,
                    frame = frame,
                    cursor = cursor,
                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp)),
                )
                StatusPill(status, Modifier.align(Alignment.TopStart).padding(10.dp))
            }
        }

        if (showKeyboard) ScreenKeyboard(client)
        Text(
            "Tap: click · Hold: right-click · Pinch: zoom",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.fillMaxWidth(),
        )
    }

    if (fullScreen) {
        FullScreenViewer(
            client = client,
            frame = frame,
            cursor = cursor,
            status = status,
            onClose = { fullScreen = false },
        )
    }
}

/** Saver · Smooth · HD · Ultra as one segmented control. */
@Composable
private fun QualityPicker(selected: ScreenQuality, onPick: (ScreenQuality) -> Unit, modifier: Modifier = Modifier) {
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = modifier.height(44.dp)) {
        Row(Modifier.padding(3.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            ScreenQuality.entries.forEach { q ->
                val active = q == selected
                Surface(
                    onClick = { onPick(q) },
                    shape = RoundedCornerShape(13.dp),
                    color = if (active) MaterialTheme.colorScheme.primary else Color.Transparent,
                    contentColor = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(q.label, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolbarButton(
    symbol: LtSymbol,
    description: String,
    label: String? = null,
    selected: Boolean = false,
    filled: Boolean = false,
    onClick: () -> Unit,
) {
    val container = when {
        filled -> MaterialTheme.colorScheme.primaryContainer
        selected -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainer
    }
    Surface(onClick = onClick, shape = RoundedCornerShape(16.dp), color = container,
        modifier = Modifier.height(44.dp).widthIn(min = 44.dp).semantics { contentDescription = description }) {
        Row(Modifier.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)) {
            LtIcon(symbol, size = 20.dp)
            label?.let { Text(it, style = MaterialTheme.typography.labelLarge) }
        }
    }
}

/** Small see-through label on top of the picture: frame rate, size, sharp picture. */
@Composable
private fun StatusPill(text: String, modifier: Modifier = Modifier) {
    Surface(shape = RoundedCornerShape(50), color = Color.Black.copy(alpha = 0.55f), contentColor = Color.White, modifier = modifier) {
        Text(text, style = MaterialTheme.typography.labelSmall, maxLines = 2,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
    }
}

/** The whole phone screen for the PC's screen, with an optional landscape lock. */
@Composable
private fun FullScreenViewer(
    client: Remote,
    frame: ScreenFrame?,
    cursor: ScreenCursor?,
    status: String,
    onClose: () -> Unit,
) {
    val activity = LocalContext.current.findActivity()
    var landscape by rememberSaveable { mutableStateOf(true) }
    var showKeyboard by rememberSaveable { mutableStateOf(false) }

    DisposableEffect(activity, landscape) {
        activity?.requestedOrientation =
            if (landscape) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        onDispose {
            // Keep the lock while the activity is only being rotated/recreated.
            if (activity != null && !activity.isChangingConfigurations) {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            ScreenViewer(client = client, frame = frame, cursor = cursor, modifier = Modifier.fillMaxSize())
            Column(Modifier.align(Alignment.TopStart).systemBarsPadding().padding(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilledTonalButton(onClick = onClose) { LtIcon(LtSymbol.Close, "Close fullscreen") }
                    FilledTonalButton(onClick = { landscape = !landscape }) { LtIcon(LtSymbol.Refresh, size = 18.dp); Spacer(Modifier.width(6.dp)); Text(if (landscape) "Portrait" else "Landscape") }
                    FilledTonalButton(onClick = { showKeyboard = !showKeyboard }) { LtIcon(LtSymbol.Keyboard, if (showKeyboard) "Hide keyboard" else "Show keyboard") }
                }
                Text(status, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.7f))
            }
            if (showKeyboard) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .systemBarsPadding()
                        .padding(8.dp)
                        .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(16.dp))
                        .padding(8.dp),
                ) { ScreenKeyboard(client) }
            }
        }
    }
}

/**
 * Shows the frames with zoom and pan, the pointer on top, and turns taps into clicks at that spot.
 */
@Composable
private fun ScreenViewer(
    client: Remote,
    frame: ScreenFrame?,
    cursor: ScreenCursor?,
    modifier: Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var lastTapAt by remember { mutableLongStateOf(0L) }
    var lastTapPoint by remember { mutableStateOf(Offset.Zero) }
    var lastTapPc by remember { mutableStateOf<Pair<Float, Float>?>(null) }

    val imageSize = frame?.let { Size(it.bitmap.width.toFloat(), it.bitmap.height.toFloat()) }
    val fitted = imageSize?.let { fitRect(it, boxSize) }
    val center = Offset(boxSize.width / 2f, boxSize.height / 2f)
    val monitor = frame?.monitor ?: 0

    fun clampOffset(value: Offset, s: Float): Offset {
        val maxX = (s - 1f) * boxSize.width / 2f
        val maxY = (s - 1f) * boxSize.height / 2f
        return Offset(value.x.coerceIn(-maxX, maxX), value.y.coerceIn(-maxY, maxY))
    }

    /** Phone point → 0–1 position on the PC monitor, or null outside the picture. */
    fun toPc(point: Offset): Pair<Float, Float>? {
        val rect = fitted ?: return null
        val content = center + (point - center - offset) / scale
        val x = (content.x - rect.left) / rect.width
        val y = (content.y - rect.top) / rect.height
        return if (x in 0f..1f && y in 0f..1f) x to y else null
    }

    fun clickAt(point: Offset, button: String) {
        val now = SystemClock.uptimeMillis()
        val slop = with(density) { 24.dp.toPx() }
        // Two quick taps in the same place → exactly the same PC spot, so Windows sees a double-click.
        val repeatTap = button == "L" && now - lastTapAt < 450 && (point - lastTapPoint).getDistance() < slop
        val pc = (if (repeatTap) lastTapPc else toPc(point)) ?: return
        lastTapAt = now
        lastTapPoint = point
        lastTapPc = pc
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        client.command(String.format(Locale.US, "CLICKAT %d %.4f %.4f %s", monitor, pc.first, pc.second, button))
    }

    Box(
        modifier = modifier
            .background(Color.Black)
            .clipToBounds()
            .onSizeChanged { boxSize = it }
            .pointerInput(boxSize) {
                detectTransformGestures { centroid, pan, zoom, _ ->
                    val newScale = (scale * zoom).coerceIn(1f, MAX_ZOOM)
                    // Keep the spot under your fingers in place while zooming.
                    val newOffset = centroid + pan - center - (centroid - center - offset) * (newScale / scale)
                    scale = newScale
                    offset = clampOffset(newOffset, newScale)
                }
            }
            .pointerInput(frame?.monitor, fitted) {
                detectTapGestures(
                    onTap = { clickAt(it, "L") },
                    onLongPress = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        clickAt(it, "R")
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        if (frame == null) {
            Text("🖥", style = MaterialTheme.typography.displayMedium, color = Color.White.copy(alpha = 0.4f))
        } else {
            Image(
                bitmap = frame.bitmap.asImageBitmap(),
                contentDescription = "Your PC's screen",
                contentScale = ContentScale.Fit,
                // Smooth downscaling keeps small text readable on the phone.
                filterQuality = FilterQuality.High,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    },
            )
            // The pointer, drawn on the phone so it moves smoothly even between pictures.
            if (cursor != null && fitted != null) {
                Canvas(Modifier.fillMaxSize()) {
                    val content = Offset(fitted.left + cursor.x * fitted.width, fitted.top + cursor.y * fitted.height)
                    val p = center + (content - center) * scale + offset
                    val r = 7.dp.toPx()
                    drawCircle(Color.Black.copy(alpha = 0.55f), radius = r + 2.dp.toPx(), center = p)
                    drawCircle(Color.White, radius = r, center = p)
                    drawCircle(Color(0xFF8A16F0), radius = r, center = p, style = Stroke(width = 2.dp.toPx()))
                }
            }
            if (abs(scale - 1f) > 0.01f) {
                TextButton(
                    onClick = {
                        scale = 1f
                        offset = Offset.Zero
                    },
                    modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp)
                        .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(12.dp)),
                ) { Text("1:1", color = Color.White) }
            }
        }
    }
}

/** Where a picture of [image] size sits inside [box] with ContentScale.Fit (before zoom). */
private fun fitRect(image: Size, box: IntSize): Rect? {
    if (box.width == 0 || box.height == 0 || image.width <= 0f || image.height <= 0f) return null
    val imageAspect = image.width / image.height
    val boxAspect = box.width.toFloat() / box.height
    return if (imageAspect > boxAspect) {
        val h = box.width / imageAspect
        Rect(0f, (box.height - h) / 2f, box.width.toFloat(), (box.height + h) / 2f)
    } else {
        val w = box.height * imageAspect
        Rect((box.width - w) / 2f, 0f, (box.width + w) / 2f, box.height.toFloat())
    }
}

/** Typing while you watch: text, Enter, Backspace, Esc, Tab. */
@Composable
private fun ScreenKeyboard(client: Remote) {
    var text by rememberSaveable { mutableStateOf("") }
    fun send() {
        if (text.isNotEmpty()) client.typeText(text)
        text = ""
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text("Type, then Send") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send() }),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(6.dp))
            FilledTonalButton(onClick = { send() }) { Text("Send") }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState()),
        ) {
            listOf("Enter" to "ENTER", "Backspace" to "BACKSPACE", "Esc" to "ESC", "Tab" to "TAB", "Space" to "SPACE")
                .forEach { (label, key) ->
                    OutlinedButton(onClick = { client.command("KEY $key") }) { Text(label) }
                }
        }
    }
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}
