package com.bigyancodes.lazytap.ui

import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.*

import android.os.SystemClock
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bigyancodes.lazytap.net.AppVolume
import com.bigyancodes.lazytap.net.Remote
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private const val MIXER_REFRESH_MS = 2_000L
private const val APP_SLIDER_SEND_MS = 60L

/** The PC's volume mixer: a slider and mute button per app (Spotify, Chrome, games…). */
@Composable
fun AppVolumesCard(client: Remote, initiallyExpanded: Boolean = false) {
    var open by rememberSaveable(initiallyExpanded) { mutableStateOf(initiallyExpanded) }
    val apps by client.mixer.collectAsStateWithLifecycle()

    // Only ask the PC while the list is open.
    LaunchedEffect(open) {
        while (open) {
            client.command("MIXER")
            delay(MIXER_REFRESH_MS)
        }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics { stateDescription = if (open) "Expanded" else "Collapsed" }.clickable(role = Role.Button, onClickLabel = "Toggle app volume mixer") { open = !open },
            ) {
                Text("App volumes", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.weight(1f))
                Text(if (open) "Hide" else "Show", style = MaterialTheme.typography.labelLarge)
            }
            if (open) {
                val list = apps
                when {
                    list == null -> Text("Asking the PC…", style = MaterialTheme.typography.bodySmall)
                    list.isEmpty() -> Text(
                        "No apps are making sound right now. Start something on the PC and it shows up here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    else -> list.forEach { app -> AppVolumeRow(client, app) }
                }
            }
        }
    }
}

@Composable
private fun AppVolumeRow(client: Remote, app: AppVolume) {
    var dragging by remember(app.id) { mutableStateOf<Float?>(null) }
    var lastSentAt by remember(app.id) { mutableLongStateOf(0L) }
    val value = dragging ?: (app.level / 100f)

    fun send(v: Float) = client.command("APPVOL ${app.id} ${(v * 100).roundToInt()}")

    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                app.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (app.active) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).semantics { contentDescription = "Volume for ${app.name}" },
            )
            Text(
                "${(value * 100).roundToInt()}%" + if (app.muted) " · muted" else "",
                style = MaterialTheme.typography.labelLarge,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { client.command("APPMUTE ${app.id} ${if (app.muted) "OFF" else "ON"}") }) {
                LtIcon(if (app.muted || app.level == 0) LtSymbol.Mute else LtSymbol.Volume, if (app.muted) "Unmute ${app.name}" else "Mute ${app.name}")
            }
            Slider(
                value = value,
                onValueChange = { v ->
                    dragging = v
                    val now = SystemClock.uptimeMillis()
                    if (now - lastSentAt >= APP_SLIDER_SEND_MS) {
                        lastSentAt = now
                        send(v)
                    }
                },
                onValueChangeFinished = {
                    dragging?.let(::send)
                    client.command("MIXER")
                    dragging = null
                },
                modifier = Modifier.weight(1f).semantics { contentDescription = "Volume for ${app.name}" },
            )
        }
    }
}
