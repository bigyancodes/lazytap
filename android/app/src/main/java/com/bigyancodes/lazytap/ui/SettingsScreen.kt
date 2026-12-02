package com.bigyancodes.lazytap.ui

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

private const val GITHUB_URL = "https://github.com/bigyancodes/lazytap"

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
            TextButton(onClick = onBack) { Text("← Back") }
            Spacer(Modifier.width(4.dp))
            Text("Settings", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        }

        SettingsCard("Look") {
            Text("Theme", style = MaterialTheme.typography.bodyLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    Settings.Theme.System to "Like my phone",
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
                    modifier = Modifier.weight(1f),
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

        SettingsCard("Help") {
            OutlinedButton(onClick = onShowWelcome, modifier = Modifier.fillMaxWidth()) { Text("Show the welcome tour again") }
            OutlinedButton(onClick = { uriHandler.openUri(GITHUB_URL) }, modifier = Modifier.fillMaxWidth()) {
                Text("Get the PC app / report a problem")
            }
        }

        SettingsCard("About") {
            Text("LazyTap $version", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Text(
                "Stay lazy. Tap it. No ads, no account, no cloud: your phone talks only to your own PC, encrypted.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

