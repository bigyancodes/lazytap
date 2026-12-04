package com.bigyancodes.lazytap.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.*

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bigyancodes.lazytap.LazyTap
import com.bigyancodes.lazytap.data.Settings

private const val WEBSITE_URL = "https://bigyancodes.github.io/lazytap/"
private const val ISSUES_URL = "https://github.com/bigyancodes/lazytap/issues"

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(onBack: () -> Unit, onShowWelcome: () -> Unit) {
    val context = LocalContext.current
    val settings = remember { LazyTap.settings(context) }
    val theme by settings.theme.collectAsStateWithLifecycle()
    val haptics by settings.haptics.collectAsStateWithLifecycle()
    val speed by settings.trackpadSpeed.collectAsStateWithLifecycle()
    val invertScroll by settings.invertScroll.collectAsStateWithLifecycle()
    val keepScreenOn by settings.keepScreenOn.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LtIconButton(LtSymbol.Back, "Back", onBack)
            Spacer(Modifier.width(8.dp))
            Text("Settings", style = MaterialTheme.typography.titleLarge)
        }
        LtSectionTitle("Your remote, your way.", "A few thoughtful touches make it feel like yours.")

        SettingsCard("Look") {
            Text("Theme", style = MaterialTheme.typography.bodyLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(
                    Settings.Theme.System to "System",
                    Settings.Theme.Light to "Light",
                    Settings.Theme.Dark to "Dark",
                ).forEach { (value, label) ->
                    FilterChip(selected = theme == value, onClick = { settings.setTheme(value) }, label = { Text(label) })
                }
            }
        }

        SettingsCard("Trackpad") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Speed", style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.width(12.dp))
                Slider(
                    value = speed,
                    onValueChange = { settings.setTrackpadSpeed(it) },
                    valueRange = 0.5f..3f,
                    modifier = Modifier.weight(1f).semantics { contentDescription = "Trackpad sensitivity" },
                )
            }
            SwitchRow(
                title = "Natural scrolling",
                subtitle = "Two-finger scroll moves the page like a touchscreen. Turn off for mouse-wheel direction.",
                checked = !invertScroll,
                onChange = { settings.setInvertScroll(!it) },
            )
        }

        SettingsCard("Feel") {
            SwitchRow(
                title = "Vibration",
                subtitle = "A small buzz when you click and press buttons.",
                checked = haptics,
                onChange = settings::setHaptics,
            )
            SwitchRow(
                title = "Keep screen on",
                subtitle = "While the remote is open, the phone screen doesn't turn off.",
                checked = keepScreenOn,
                onChange = settings::setKeepScreenOn,
            )
        }

        var backgroundHelp by rememberSaveable { mutableStateOf(false) }
        LtToolRow(LtSymbol.Shield, "Background connection", "Keep your remote ready with the screen off.") { backgroundHelp = !backgroundHelp }
        if (backgroundHelp) BackgroundHelpCard()

        SettingsCard("Help") {
            OutlinedButton(onClick = onShowWelcome, modifier = Modifier.fillMaxWidth()) { Text("Show the welcome tour again") }
            OutlinedButton(onClick = { uriHandler.openUri(WEBSITE_URL) }, modifier = Modifier.fillMaxWidth()) {
                Text("Get the PC app")
            }
            OutlinedButton(onClick = { uriHandler.openUri(ISSUES_URL) }, modifier = Modifier.fillMaxWidth()) {
                Text("Report a problem / suggest an idea")
            }
        }

        SettingsCard("About") {
            Text("LazyTap $version", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Text(
                "Stay lazy. Tap it. Free, with no ads, no account and no cloud: your phone talks only to " +
                    "your own PC, encrypted.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
    LtCard {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        content()
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)
        .toggleable(value = checked, role = Role.Switch, onValueChange = onChange).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = null)
    }
}

