package com.bigyancodes.lazytap.ui

import androidx.compose.foundation.shape.CircleShape

import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.rotate

import androidx.compose.runtime.saveable.rememberSaveableStateHolder

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.BorderStroke

import android.os.SystemClock
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bigyancodes.lazytap.LazyTap
import com.bigyancodes.lazytap.R
import com.bigyancodes.lazytap.net.Remote
import kotlinx.coroutines.delay

private val RemoteSections = listOf(
    "Trackpad" to LtSymbol.Pointer, "Screen" to LtSymbol.Screen, "Media" to LtSymbol.Media,
    "Keyboard" to LtSymbol.Keyboard, "Slides" to LtSymbol.Slides, "Power" to LtSymbol.Power,
)

/** Commands remain blocked while the connection is recovering. */
private class AvailableRemote(private val delegate: Remote, private val recovering: Boolean) : Remote by delegate {
    override fun command(line: String) { if (!recovering && delegate.isConnected) delegate.command(line) }
    override fun move(dx: Float, dy: Float) { if (!recovering && delegate.isConnected) delegate.move(dx, dy) }
    override fun scroll(amount: Float) { if (!recovering && delegate.isConnected) delegate.scroll(amount) }
    override fun typeText(text: String) { if (!recovering && delegate.isConnected) delegate.typeText(text) }
}

@Composable
fun RemoteScreen(client: Remote, title: String, via: String, reconnectAttempt: Int? = null, onOpenSettings: () -> Unit = {}) {
    var section by rememberSaveable { mutableIntStateOf(0) }
    val context = LocalContext.current
    val settings = remember { LazyTap.settings(context) }
    val keepScreenOn by settings.keepScreenOn.collectAsStateWithLifecycle()
    val view = LocalView.current
    val screenState = rememberSaveableStateHolder()
    val recovering = reconnectAttempt != null
    val controls = remember(client, recovering) { AvailableRemote(client, recovering) }
    DisposableEffect(view, keepScreenOn) {
        view.keepScreenOn = keepScreenOn
        onDispose { view.keepScreenOn = false }
    }
    BackHandler(enabled = section != 0) { section = 0 }

    Scaffold(
        modifier = Modifier.fillMaxSize().imePadding(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column(Modifier.statusBarsPadding()) {
                ConnectionHeader(client, title, via, recovering, onOpenSettings)
                SectionNavigation(section) { section = it }
                if (recovering) {
                    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(18.dp), modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                        Row(Modifier.padding(12.dp).semantics { liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            Column(Modifier.weight(1f)) {
                                Text("Reconnecting to your PC", style = MaterialTheme.typography.titleSmall)
                                Text("Attempt $reconnectAttempt · controls paused", style = MaterialTheme.typography.bodySmall)
                            }
                            TextButton(onClick = { client.disconnect() }) { Text("Cancel") }
                        }
                    }
                }
            }
        },
    ) { insets ->
        Box(Modifier.padding(insets).consumeWindowInsets(insets).navigationBarsPadding()
            .padding(horizontal = 16.dp).padding(top = 12.dp, bottom = 8.dp)) {
            Box(Modifier.fillMaxSize().alpha(if (recovering) 0.4f else 1f)
                .then(if (recovering) Modifier.clearAndSetSemantics {} else Modifier)) {
                screenState.SaveableStateProvider("visible-controls/$section") {
                    when (section) {
                        0 -> TrackpadTab(controls)
                        1 -> ScreenTab(controls, via, live = !recovering)
                        2 -> MediaTab(controls, onOpenScreen = { section = 1 }, onOpenTimer = { section = 5 })
                        3 -> KeysTab(controls)
                        4 -> SlidesTab(controls)
                        else -> PowerTab(controls)
                    }
                }
            }
            if (recovering) {
                Box(Modifier.matchParentSize().clearAndSetSemantics { contentDescription = "Remote controls unavailable while reconnecting" }
                    .pointerInput(Unit) { awaitPointerEventScope { while (true) { awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } } } })
            }
        }
    }
}

/** All six sections are visible together, including on narrow phones. */
@Composable
private fun SectionNavigation(selected: Int, onSelect: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        RemoteSections.chunked(3).forEachIndexed { rowIndex, entries ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                entries.forEachIndexed { columnIndex, (label, symbol) ->
                    val index = rowIndex * 3 + columnIndex
                    val active = selected == index
                    Surface(shape = RoundedCornerShape(14.dp),
                        color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                        contentColor = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f).heightIn(min = 56.dp)
                            .selectable(selected = active, role = Role.Tab, onClick = { onSelect(index) })) {
                        Column(Modifier.padding(horizontal = 6.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
                            LtIcon(symbol, size = 18.dp)
                            Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 2)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectionHeader(client: Remote, title: String, via: String, recovering: Boolean, onOpenSettings: () -> Unit) {
    val ping by client.pingMs.collectAsStateWithLifecycle()
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(R.drawable.lt_logo_mark), null, Modifier.size(32.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (recovering) "Reconnecting…" else if (client.isBasic) "Bluetooth keyboard mode" else "$via · ${ping?.let { "$it ms" } ?: "Connected"}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        LtIconButton(LtSymbol.Settings, "Settings", onOpenSettings)
        TextButton(onClick = { client.disconnect() }) { Text("Disconnect", style = MaterialTheme.typography.labelMedium) }
    }
}

// ---------- Trackpad ----------

@Composable
private fun TrackpadTab(client: Remote) {
    val context = LocalContext.current
    val settings = remember { LazyTap.settings(context) }
    val sensitivity by settings.trackpadSpeed.collectAsStateWithLifecycle()
    val invertScroll by settings.invertScroll.collectAsStateWithLifecycle()
    var help by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Trackpad", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            LtIconButton(LtSymbol.Info, "Trackpad gestures", { help = true })
        }
        Trackpad(client, sensitivity, invertScroll, Modifier.weight(1f).fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MouseButton(client, "Left click", "L")
            MouseButton(client, "Right click", "R")
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Speed", style = MaterialTheme.typography.labelLarge)
            Slider(value = sensitivity, onValueChange = { settings.setTrackpadSpeed(it) }, valueRange = 0.5f..3f,
                modifier = Modifier.weight(1f).semantics { contentDescription = "Trackpad sensitivity" })
        }
        Text("Hold a click button to drag. Use two fingers to scroll.", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (help) AlertDialog(onDismissRequest = { help = false }, title = { Text("Trackpad gestures") },
        text = { Text("Move one finger to move the cursor.\n\nTap for a left click. Tap with two fingers for a right click.\n\nSlide two fingers to scroll. Hold Left click while moving your finger to drag.") },
        confirmButton = { TextButton(onClick = { help = false }) { Text("Got it") } })
}

/** Press and hold to drag; tap to click. */
@Composable
private fun RowScope.MouseButton(client: Remote, label: String, button: String) {
    val haptics = LocalHapticFeedback.current
    var pressed by remember { mutableStateOf(false) }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .weight(1f)
            .height(56.dp)
            .semantics { role = Role.Button; onClick(label = label) { client.command("CLICK $button"); true } }
            .clip(RoundedCornerShape(20.dp))
            .background(
                if (pressed) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.primaryContainer,
            )
            .pointerInput(button) {
                detectTapGestures(onPress = {
                    pressed = true
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    client.command("DOWN $button")
                    try {
                        tryAwaitRelease()
                    } finally {
                        client.command("UP $button")
                        pressed = false
                    }
                })
            },
    ) {
        Text(
            label,
            style = MaterialTheme.typography.titleMedium,
            color = if (pressed) MaterialTheme.colorScheme.onPrimary
            else MaterialTheme.colorScheme.onPrimaryContainer,
        )
    }
}

// ---------- Keys ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KeysTab(client: Remote) {
    var text by rememberSaveable { mutableStateOf("") }

    fun send() {
        client.typeText(text)
        text = ""
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
    ) {
        LtSectionTitle("Keyboard", "Type text, use shortcuts or send your clipboard.")
        if (client.isBasic) {
            Text(
                "Bluetooth mode types English letters, numbers and symbols (US keyboard layout).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text("Type here, then Send") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send() }),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Button(onClick = { send() }, enabled = text.isNotEmpty()) { Text("Send") }
        }

        SectionTitle("Keys")
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            KeyChip("Esc") { client.command("KEY ESC") }
            KeyChip("Tab") { client.command("KEY TAB") }
            KeyChip("⌫") { client.command("KEY BACKSPACE") }
            KeyChip("Enter ↵") { client.command("KEY ENTER") }
            KeyChip("Space") { client.command("KEY SPACE") }
            KeyChip("←") { client.command("KEY LEFT") }
            KeyChip("↑") { client.command("KEY UP") }
            KeyChip("↓") { client.command("KEY DOWN") }
            KeyChip("→") { client.command("KEY RIGHT") }
            KeyChip("Win ⊞") { client.command("KEY WIN") }
        }

        SectionTitle("Shortcuts")
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            KeyChip("Alt+Tab") { client.command("COMBO ALT+TAB") }
            KeyChip("Show desktop") { client.command("COMBO WIN+D") }
            KeyChip("Copy") { client.command("COMBO CTRL+C") }
            KeyChip("Paste") { client.command("COMBO CTRL+V") }
            KeyChip("Undo") { client.command("COMBO CTRL+Z") }
            KeyChip("New tab") { client.command("COMBO CTRL+T") }
            KeyChip("Close tab") { client.command("COMBO CTRL+W") }
            KeyChip("Close app") { client.command("COMBO ALT+F4") }
        }

        SectionTitle("My buttons")
        CustomButtonsSection(client)

        if (!client.isBasic) {
            SectionTitle("Clipboard")
            ClipboardSection(client)
            Text(
                "Tip: share a link from any app → \"Send to PC\" opens it on your PC.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(8.dp))
    }
}

// ---------- Slides (presentation mode) ----------

@Composable
private fun SlidesTab(client: Remote) {
    val haptics = LocalHapticFeedback.current
    var startedAt by rememberSaveable { mutableLongStateOf(0L) }
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }

    // While this tab is open, the phone's volume buttons flip slides too.
    DisposableEffect(Unit) {
        LazyTap.slideMode = true
        onDispose { LazyTap.slideMode = false }
    }
    LaunchedEffect(startedAt) {
        while (startedAt > 0) {
            now = SystemClock.elapsedRealtime()
            delay(1_000)
        }
    }

    fun slide(command: String) {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        client.command(command)
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                SectionTitle("Presentation")
                Text(
                    "PowerPoint, Google Slides, Keynote, PDFs. Volume buttons: up = back, down = next.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (startedAt > 0) {
                Text(
                    formatDuration(now - startedAt),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FilledTonalButton(
                onClick = {
                    client.command("KEY F5")
                    startedAt = SystemClock.elapsedRealtime()
                },
                modifier = Modifier.weight(1f),
            ) { Text("▶ Start show") }
            OutlinedButton(
                onClick = {
                    client.command("COMBO SHIFT+F5")
                    if (startedAt == 0L) startedAt = SystemClock.elapsedRealtime()
                },
                modifier = Modifier.weight(1f),
            ) { Text("From this slide") }
        }

        // Big, easy-to-hit buttons: you'll be looking at the audience, not the phone.
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.weight(1f)) {
            SlideButton("‹", "Back", primary = false, modifier = Modifier.weight(1f)) { slide("KEY LEFT") }
            SlideButton("›", "Next", primary = true, modifier = Modifier.weight(2f)) { slide("KEY RIGHT") }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { client.command("KEY B") }, modifier = Modifier.weight(1f)) { Text("Black") }
            OutlinedButton(onClick = { client.command("KEY W") }, modifier = Modifier.weight(1f)) { Text("White") }
            OutlinedButton(
                onClick = {
                    client.command("KEY ESC")
                    startedAt = 0L
                },
                modifier = Modifier.weight(1f),
            ) { Text("End show") }
        }
    }
}

@Composable
private fun SlideButton(
    symbol: String,
    label: String,
    primary: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val container = if (primary) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer
    val content = if (primary) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(28.dp))
            .background(container)
            .clickable(onClick = onClick),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(symbol, fontSize = 72.sp, color = content, fontWeight = FontWeight.Light)
            Text(label, style = MaterialTheme.typography.titleMedium, color = content)
        }
    }
}

private fun formatDuration(ms: Long): String {
    val totalSeconds = (ms / 1_000).coerceAtLeast(0)
    val hours = totalSeconds / 3_600
    val minutes = (totalSeconds % 3_600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds) else "%d:%02d".format(minutes, seconds)
}

// ---------- Power ----------

private enum class PowerAction(val label: String, val command: String, val warning: String?) {
    Lock("Lock", "POWER LOCK", null),
    Sleep("Sleep", "POWER SLEEP", "Put the PC to sleep now? You'll be disconnected."),
    Restart("Restart", "POWER RESTART", "Restart the PC in 30 seconds? Save your work first."),
    Shutdown("Shut down", "POWER SHUTDOWN", "Shut down the PC in 30 seconds? Save your work first."),
}

@Composable
private fun PowerTab(client: Remote) {
    var confirm by remember { mutableStateOf<PowerAction?>(null) }
    var countdownActive by rememberSaveable { mutableStateOf(false) }

    fun perform(action: PowerAction) {
        client.command(action.command)
        if (action == PowerAction.Restart || action == PowerAction.Shutdown) countdownActive = true
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
    ) {
        LtSectionTitle("Power", "Lock, sleep, restart or shut down your PC.")
        if (client.isBasic) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BigButton("🔒", PowerAction.Lock.label) { perform(PowerAction.Lock) }
                BigButton("🌙", PowerAction.Sleep.label, enabled = false) {}
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BigButton("🔄", PowerAction.Restart.label, enabled = false) {}
                BigButton("⏻", PowerAction.Shutdown.label, enabled = false) {}
            }
            Text("Bluetooth keyboard mode can lock the PC. Sleep, Restart, Shut down and timers require a connection to the LazyTap Windows agent.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BigButton("🔒", PowerAction.Lock.label) { perform(PowerAction.Lock) }
                BigButton("🌙", PowerAction.Sleep.label) { confirm = PowerAction.Sleep }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BigButton("🔄", PowerAction.Restart.label) { confirm = PowerAction.Restart }
                BigButton("⏻", PowerAction.Shutdown.label) { confirm = PowerAction.Shutdown }
            }

            if (countdownActive) {
                Button(
                    onClick = {
                        client.command("POWER CANCEL")
                        countdownActive = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                ) {
                    Text("Cancel shutdown / restart", color = MaterialTheme.colorScheme.onError)
                }
            }

            Text(
                "Restart and shut down wait 30 seconds, so you can cancel.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(4.dp))
            TimerCard(client)
        }
    }

    confirm?.let { action ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(action.label) },
            text = { Text(action.warning ?: "") },
            confirmButton = {
                TextButton(onClick = {
                    perform(action)
                    confirm = null
                }) { Text(action.label) }
            },
            dismissButton = {
                TextButton(onClick = { confirm = null }) { Text("Cancel") }
            },
        )
    }
}

/** "Sleep / shut down in N minutes": perfect for falling asleep to a film. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TimerCard(client: Remote) {
    val pcState by client.pcState.collectAsStateWithLifecycle()
    val timer = pcState?.timer
    var action by rememberSaveable { mutableStateOf("SLEEP") }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(timer) {
        while (timer != null) {
            now = System.currentTimeMillis()
            delay(1_000)
        }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionTitle("Timer")
            if (timer != null) {
                val verb = when (timer.action) {
                    "SHUTDOWN" -> "Shutting down"
                    "LOCK" -> "Locking"
                    else -> "Going to sleep"
                }
                Text(
                    "$verb in ${formatDuration(timer.endsAtMs - now)}",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                OutlinedButton(onClick = { client.command("TIMER CANCEL") }, modifier = Modifier.fillMaxWidth()) {
                    Text("Cancel timer")
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = action == "SLEEP", onClick = { action = "SLEEP" }, label = { Text("Sleep") })
                    FilterChip(selected = action == "SHUTDOWN", onClick = { action = "SHUTDOWN" }, label = { Text("Shut down") })
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(15, 30, 45, 60, 90, 120).forEach { minutes ->
                        FilledTonalButton(onClick = { client.command("TIMER $action $minutes") }) {
                            Text(if (minutes < 60) "$minutes min" else "${minutes / 60} h${if (minutes % 60 != 0) " ${minutes % 60}" else ""}")
                        }
                    }
                }
            }
        }
    }
}

// ---------- Shared bits ----------

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun RowScope.BigButton(
    icon: String,
    label: String,
    primary: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val click = {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onClick()
    }
    val modifier = Modifier.weight(1f).heightIn(min = 88.dp)
    val content: @Composable RowScope.() -> Unit = {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            LtIcon(when (icon) {
                "🔒" -> LtSymbol.Lock; "🌙" -> LtSymbol.Moon; "🔄" -> LtSymbol.Refresh; else -> LtSymbol.Power
            }, size = 26.dp)
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
    }
    if (primary) {
        Button(onClick = click, enabled = enabled, modifier = modifier, shape = RoundedCornerShape(24.dp), content = content)
    } else {
        FilledTonalButton(onClick = click, enabled = enabled, modifier = modifier, shape = RoundedCornerShape(24.dp), content = content)
    }
}

@Composable
private fun KeyChip(label: String, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, shape = RoundedCornerShape(14.dp)) { Text(label) }
}
