package com.bigyancodes.lazytap.ui

import androidx.compose.ui.text.style.TextOverflow

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bigyancodes.lazytap.hid.BondedComputer
import com.bigyancodes.lazytap.hid.HidRemote
import com.bigyancodes.lazytap.hid.HidState

/** Set up and start the zero-install Bluetooth keyboard/mouse mode. */
@Composable
fun BluetoothModeScreen(hid: HidRemote, onBack: () -> Unit) {
    val state by hid.state.collectAsStateWithLifecycle()
    var computers by remember { mutableStateOf(hid.bondedComputers()) }
    var permissionMessage by remember { mutableStateOf<String?>(null) }
    var pendingAddress by remember { mutableStateOf<String?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        if (results.values.all { it }) {
            permissionMessage = null
            computers = hid.bondedComputers()
            hid.start(pendingAddress)
        } else {
            permissionMessage = "LazyTap needs the Nearby devices permission to act as a Bluetooth keyboard."
        }
    }

    // Makes this phone visible so the computer can find it in "Add a device".
    val visibleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { }

    fun startMode(address: String? = null) {
        pendingAddress = address
        if (hid.hasPermissions()) hid.start(address) else permissionLauncher.launch(hid.requiredPermissions)
    }

    LaunchedEffect(state) { computers = hid.bondedComputers() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        TextButton(onClick = {
            if (state !is HidState.Connected) hid.stop()
            onBack()
        }) { LtIcon(LtSymbol.Back, size = 18.dp); Spacer(Modifier.width(8.dp)); Text("Back") }

        LtIcon(LtSymbol.Bluetooth, size = 40.dp)
        LtSectionTitle("No PC app? No problem.", "A keyboard, trackpad and media remote. Just Bluetooth.")
        Text(
            "Your phone becomes a Bluetooth keyboard, mouse and media remote. " +
                "Works on any PC, Mac, TV or tablet that supports Bluetooth keyboards — nothing to install.",
            style = MaterialTheme.typography.bodyLarge,
        )
        Text(
            "Includes: trackpad, typing (English letters), shortcuts, play/pause, next/previous, volume and lock. " +
                "For now playing, the volume slider, sleep and shut down, use the LazyTap app on your PC.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        permissionMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }

        when (val s = state) {
            HidState.Off, is HidState.Failed -> {
                if (s is HidState.Failed) Text(s.message, color = MaterialTheme.colorScheme.error)
                if (!hid.isSupported) {
                    Text("This phone doesn't support Bluetooth keyboard mode.", color = MaterialTheme.colorScheme.error)
                } else {
                    Button(onClick = { startMode() }, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                        Text("Start Bluetooth mode", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }

            HidState.Starting, is HidState.Connecting -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(12.dp))
                Text(if (s is HidState.Connecting) "Connecting to ${s.name}…" else "Starting…")
            }

            HidState.WaitingForComputer -> {
                StepCard(
                    "First time with this computer",
                    "1. Tap Make phone visible below.\n" +
                        "2. On the computer: Settings → Bluetooth & devices → Add device → Bluetooth.\n" +
                        "3. Pick this phone and accept the code on both screens.\n" +
                        "The remote opens by itself once it's connected.",
                )
                Button(
                    onClick = {
                        visibleLauncher.launch(
                            Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE)
                                .putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120),
                        )
                    },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) { Text("Make phone visible (2 minutes)") }

                OutlinedButton(onClick = { hid.stop() }, modifier = Modifier.fillMaxWidth()) {
                    Text("Stop Bluetooth mode")
                }
            }

            is HidState.Connected -> Text("Connected to ${s.name}")
        }

        if (computers.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text("Computers you've paired before", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            computers.forEach { computer ->
                ComputerRow(
                    computer = computer,
                    enabled = state !is HidState.Starting && state !is HidState.Connecting,
                    onConnect = { startMode(computer.address) },
                )
            }
            Text(
                "Tip: if connecting fails, remove the phone from the computer's Bluetooth list and pair again.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StepCard(title: String, body: String) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text(body, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun ComputerRow(computer: BondedComputer, enabled: Boolean, onConnect: () -> Unit) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
        ) {
            LtIcon(LtSymbol.Screen)
            Spacer(Modifier.width(12.dp))
            Text(computer.name, style = MaterialTheme.typography.titleMedium, maxLines = 2,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Button(onClick = onConnect, enabled = enabled) { Text("Connect") }
        }
    }
}
