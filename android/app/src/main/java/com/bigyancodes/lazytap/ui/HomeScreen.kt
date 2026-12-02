package com.bigyancodes.lazytap.ui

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
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
    ) {
        Spacer(Modifier.height(24.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(
                painter = painterResource(R.drawable.lt_logo_mark),
                contentDescription = null,
                modifier = Modifier.size(64.dp),
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "LazyTap",
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = "Stay lazy. Tap it.",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            TextButton(onClick = onOpenSettings) {
                Text("⚙", style = MaterialTheme.typography.headlineSmall)
            }
        }
        Spacer(Modifier.height(32.dp))

        // ----- Status -----
        when (state) {
            is ConnectionState.Connecting -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(12.dp))
                Text(state.label, style = MaterialTheme.typography.bodyLarge)
            }
            is ConnectionState.Failed -> Text(
                state.message,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
            else -> Unit
        }
        message?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        if (busy || state is ConnectionState.Failed || message != null) Spacer(Modifier.height(16.dp))

        // ----- Paired PCs -----
        if (pcs.isEmpty()) {
            Text("Let's pair your PC", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text(
                "1. On your PC, start LazyTap Agent. A QR code appears.\n" +
                    "   (Already running? Right-click the purple tray icon → Pair new phone.)\n" +
                    "2. Tap Scan QR code below and point your camera at it.\n" +
                    "3. Keep your phone and PC on the same Wi-Fi.",
                style = MaterialTheme.typography.bodyLarge,
            )
        } else {
            Text("Your PCs", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(8.dp))
            pcs.forEach { pc ->
                PcCard(
                    pc = pc,
                    enabled = !busy,
                    onConnect = {
                        message = null
                        client.connect(pc, store)
                    },
                    onForget = { forgetCandidate = pc },
                )
                Spacer(Modifier.height(12.dp))
            }
        }

        Spacer(Modifier.height(24.dp))

        Button(
            onClick = {
                scanQrCode(
                    context = context,
                    onResult = { startPairing(it) },
                    onError = { message = it },
                )
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().height(56.dp),
        ) {
            Text(if (pcs.isEmpty()) "Scan QR code" else "Pair another PC", style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = { showPasteDialog = true },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().height(48.dp),
        ) {
            Text("Paste pairing link instead")
        }

        Spacer(Modifier.height(24.dp))
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp)) {
                Text("No LazyTap on that computer?", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Use your phone as a Bluetooth keyboard, mouse and media remote on any PC, Mac or TV. Nothing to install.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedButton(onClick = onOpenBluetooth, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Text("Bluetooth mode")
                }
            }
        }

        Spacer(Modifier.height(24.dp))
        Text(
            "🔒 Everything stays on your Wi-Fi or Bluetooth and is encrypted. No account, no cloud.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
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
private fun PcCard(pc: PairedPc, enabled: Boolean, onConnect: () -> Unit, onForget: () -> Unit) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 16.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text("💻  ${pc.name}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    pc.hosts.firstOrNull() ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = onForget, enabled = enabled) { Text("Forget") }
            Button(onClick = onConnect, enabled = enabled) { Text("Connect") }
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
