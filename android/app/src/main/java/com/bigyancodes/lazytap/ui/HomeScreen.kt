package com.bigyancodes.lazytap.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.ui.text.style.TextOverflow

import android.content.Context
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bigyancodes.lazytap.LazyTap
import com.bigyancodes.lazytap.R
import com.bigyancodes.lazytap.data.PairedPc
import com.bigyancodes.lazytap.data.PairingStore
import com.bigyancodes.lazytap.net.ConnectionState
import com.bigyancodes.lazytap.net.LazyTapClient
import com.bigyancodes.lazytap.net.PairingLink
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning

private const val NOT_A_LAZYTAP_CODE =
    "That isn't a LazyTap pairing code. On your PC, right-click the LazyTap tray icon → Pair new phone."

@Composable
fun HomeScreen(
    client: LazyTapClient,
    store: PairingStore,
    state: ConnectionState,
    onOpenBluetooth: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    var pcs by remember { mutableStateOf(store.all()) }
    var message by remember { mutableStateOf<String?>(null) }
    var showPasteDialog by remember { mutableStateOf(false) }
    var forgetCandidate by remember { mutableStateOf<PairedPc?>(null) }

    val settings = remember { LazyTap.settings(context) }
    val tipDismissed by settings.backgroundTipDismissed.collectAsStateWithLifecycle()

    val busy = state is ConnectionState.Connecting
    val phoneName = Build.MODEL ?: "Android phone"

    fun startPairing(text: String) {
        val link = PairingLink.parse(text)
        if (link == null) {
            message = NOT_A_LAZYTAP_CODE
            return
        }
        message = null
        client.pair(link, phoneName, store)
    }

    // Reload the list whenever the connection state changes (e.g. after pairing).
    LaunchedEffect(state) { pcs = store.all() }

    // Open the app → connect to your last PC automatically (only once per app launch,
    // so tapping Disconnect doesn't reconnect straight away).
    LaunchedEffect(Unit) {
        if (!LazyTap.autoConnectDone && state is ConnectionState.Disconnected) {
            LazyTap.autoConnectDone = true
            pcs.firstOrNull()?.let { client.connect(it, store) }
        }
    }

    Column(
        Modifier.fillMaxSize().systemBarsPadding().imePadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.lt_logo_mark), null, Modifier.size(36.dp))
            Spacer(Modifier.width(10.dp))
            Text("LazyTap", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            LtIconButton(LtSymbol.Settings, "Settings", onOpenSettings)
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (pcs.isEmpty()) "Your PC.\nWithin reach." else "Ready when\nyou are.",
                style = MaterialTheme.typography.displaySmall)
            Text(if (pcs.isEmpty()) "A trackpad, keyboard and media remote.\nAll from the comfort of your phone."
                else "Choose a computer and settle in.",
                style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        if (busy) {
            LtCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    Text((state as ConnectionState.Connecting).label, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        val error = message ?: (state as? ConnectionState.Failed)?.message
        if (error != null) {
            Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(20.dp)) {
                Row(Modifier.padding(18.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LtIcon(LtSymbol.Info)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Let's get you connected", style = MaterialTheme.typography.titleSmall)
                        Text(error, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        if (pcs.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Your computers", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Text("${pcs.size} saved", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                pcs.forEach { pc ->
                    PcCard(pc, !busy, onConnect = { message = null; client.connect(pc, store) }, onForget = { forgetCandidate = pc })
                }
            }
        } else {
            LtCard {
                Text("A little setup. A lot less reaching.", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                SetupStep("1", "Start the PC app", "Open LazyTap Agent on your Windows PC.")
                SetupStep("2", "Find your QR code", "Right-click the tray icon → Pair new phone.")
                SetupStep("3", "Scan and settle in", "Keep both devices on the same Wi-Fi.")
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                scanQrCode(context, { startPairing(it) }, { message = it })
            }, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                LtIcon(if (pcs.isEmpty()) LtSymbol.Qr else LtSymbol.Plus)
                Spacer(Modifier.width(10.dp))
                Text(if (pcs.isEmpty()) "Pair my PC" else "Add a computer")
            }
            TextButton(onClick = { showPasteDialog = true }, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text("Use a pairing link instead")
            }
        }

        LtToolRow(LtSymbol.Bluetooth, "Just Bluetooth", "Keyboard and mouse. No PC app needed.") {
            if (!busy) onOpenBluetooth()
        }
        if (pcs.isNotEmpty() && BackgroundHelp.isStrictBrand && !tipDismissed) {
            BackgroundHelpCard(onDismiss = { settings.setBackgroundTipDismissed(true) })
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            LtIcon(LtSymbol.Shield, size = 16.dp)
            Spacer(Modifier.width(8.dp))
            Text("Private by design. No account. No cloud.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(8.dp))
    }

    if (showPasteDialog) {
        PasteLinkDialog(
            onDismiss = { showPasteDialog = false },
            onPair = { text ->
                showPasteDialog = false
                startPairing(text)
            },
        )
    }

    forgetCandidate?.let { pc ->
        AlertDialog(
            onDismissRequest = { forgetCandidate = null },
            title = { Text("Forget ${pc.name}?") },
            text = { Text("You'll need to scan a new QR code to use this PC again.") },
            confirmButton = {
                TextButton(onClick = {
                    store.remove(pc.fingerprint)
                    pcs = store.all()
                    forgetCandidate = null
                }) { Text("Forget") }
            },
            dismissButton = {
                TextButton(onClick = { forgetCandidate = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun SetupStep(number: String, title: String, detail: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
        Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(10.dp)) {
            Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) {
                Text(number, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PcCard(pc: PairedPc, enabled: Boolean, onConnect: () -> Unit, onForget: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    LtCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(16.dp)) {
                Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) { LtIcon(LtSymbol.Screen) }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(pc.name, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                LtStatus("Saved computer", active = false)
            }
            Box {
                LtIconButton(LtSymbol.More, "Options for ${pc.name}", { menu = true })
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text("Forget computer") }, enabled = enabled, onClick = { menu = false; onForget() })
                }
            }
        }
        Button(onClick = onConnect, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Text("Connect")
            Spacer(Modifier.width(8.dp))
            LtIcon(LtSymbol.Chevron, size = 18.dp)
        }
    }
}

@Composable
private fun PasteLinkDialog(onDismiss: () -> Unit, onPair: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Paste pairing link") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("On your PC's pairing window, click Copy pairing link and send it to this phone. Then paste it here.")
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = { Text("lazytap://pair?…") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onPair(text) }, enabled = text.isNotBlank()) { Text("Pair") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

/** Google's code scanner: no camera permission needed; the scanner UI is provided by Play services. */
private fun scanQrCode(context: Context, onResult: (String) -> Unit, onError: (String) -> Unit) {
    val options = GmsBarcodeScannerOptions.Builder()
        .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
        .build()
    GmsBarcodeScanning.getClient(context, options)
        .startScan()
        .addOnSuccessListener { barcode ->
            val raw = barcode.rawValue
            if (raw != null) onResult(raw) else onError(NOT_A_LAZYTAP_CODE)
        }
        .addOnFailureListener { e ->
            onError("Couldn't open the QR scanner (${e.message}). Use Paste pairing link instead.")
        }
}
