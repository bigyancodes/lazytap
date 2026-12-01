package com.bigyancodes.lazytap.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bigyancodes.lazytap.net.ConnectionState
import com.bigyancodes.lazytap.net.LazyTapClient

private val Tabs = listOf("Trackpad", "Media", "Keys", "Power")

@Composable
fun RemoteScreen(client: LazyTapClient, state: ConnectionState.Connected) {
    var tab by rememberSaveable { mutableIntStateOf(0) }

    // Keep the screen awake while you're using it as a remote.
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Header(client, state)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tabs.forEachIndexed { index, title ->
                FilterChip(
                    selected = tab == index,
                    onClick = { tab = index },
                    label = { Text(title) },
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Box(Modifier.weight(1f)) {
            when (tab) {
                0 -> TrackpadTab(client)
                1 -> MediaTab(client)
                2 -> KeysTab(client)
                else -> PowerTab(client)
            }
        }
    }
}

@Composable
private fun Header(client: LazyTapClient, state: ConnectionState.Connected) {
    val ping by client.pingMs.collectAsStateWithLifecycle()
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) {
            Text(state.pcName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(
                text = "Connected · ${ping?.let { "$it ms" } ?: "measuring…"}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary,
            )
        }
        TextButton(onClick = { client.disconnect() }) { Text("Disconnect") }
    }
}

// ---------- Trackpad ----------

@Composable
private fun TrackpadTab(client: LazyTapClient) {
    var sensitivity by rememberSaveable { mutableFloatStateOf(1.4f) }
    Column(Modifier.fillMaxSize()) {
        Trackpad(client, sensitivity, Modifier.weight(1f).fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MouseButton(client, "Left", "L")
            MouseButton(client, "Right", "R")
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Speed", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.width(12.dp))
            Slider(
                value = sensitivity,
                onValueChange = { sensitivity = it },
                valueRange = 0.5f..3f,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** Press and hold to drag; tap to click. */
@Composable
private fun RowScope.MouseButton(client: LazyTapClient, label: String, button: String) {
    val haptics = LocalHapticFeedback.current
    var pressed by remember { mutableStateOf(false) }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .weight(1f)
            .height(64.dp)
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
                    tryAwaitRelease()
                    client.command("UP $button")
                    pressed = false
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

// ---------- Media ----------

@Composable
private fun MediaTab(client: LazyTapClient) {
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
    ) {
        SectionTitle("Playback")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BigButton("⏮", "Previous") { client.command("MEDIA PREV") }
            BigButton("⏯", "Play / Pause", primary = true) { client.command("MEDIA PLAYPAUSE") }
            BigButton("⏭", "Next") { client.command("MEDIA NEXT") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BigButton("⏪", "Seek back") { client.command("KEY LEFT") }
            BigButton("⛶", "Fullscreen") { client.command("KEY F") }
            BigButton("⏩", "Seek forward") { client.command("KEY RIGHT") }
        }

        SectionTitle("Volume")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BigButton("🔉", "Down") { client.command("VOL DOWN") }
            BigButton("🔇", "Mute") { client.command("VOL MUTE") }
            BigButton("🔊", "Up") { client.command("VOL UP") }
        }

        Text(
            "Tip: your phone's volume buttons also change the PC volume.\n" +
                "Seek and fullscreen use arrow keys and F, which work in YouTube, VLC and most players.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ---------- Keys ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KeysTab(client: LazyTapClient) {
    var text by rememberSaveable { mutableStateOf("") }

    fun send() {
        client.typeText(text)
        text = ""
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
    ) {
        SectionTitle("Type on your PC")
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
    }
}

// ---------- Power ----------

private enum class PowerAction(val label: String, val command: String, val warning: String?) {
    Lock("Lock", "POWER LOCK", null),
    Sleep("Sleep", "POWER SLEEP", "Put the PC to sleep now? You'll be disconnected."),
    Restart("Restart", "POWER RESTART", "Restart the PC in 30 seconds? Save your work first."),
    Shutdown("Shut down", "POWER SHUTDOWN", "Shut down the PC in 30 seconds? Save your work first."),
}

@Composable
private fun PowerTab(client: LazyTapClient) {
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
        SectionTitle("Power")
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
    onClick: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val click = {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onClick()
    }
    val modifier = Modifier.weight(1f).height(88.dp)
    val content: @Composable RowScope.() -> Unit = {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(icon, style = MaterialTheme.typography.headlineSmall)
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
    }
    if (primary) {
        Button(onClick = click, modifier = modifier, shape = RoundedCornerShape(24.dp), content = content)
    } else {
        FilledTonalButton(onClick = click, modifier = modifier, shape = RoundedCornerShape(24.dp), content = content)
    }
}

@Composable
private fun KeyChip(label: String, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, shape = RoundedCornerShape(14.dp)) { Text(label) }
}
