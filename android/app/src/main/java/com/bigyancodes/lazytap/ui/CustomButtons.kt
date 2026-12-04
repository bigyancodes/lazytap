package com.bigyancodes.lazytap.ui

import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height

import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.Role

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bigyancodes.lazytap.LazyTap
import com.bigyancodes.lazytap.data.CustomButton
import com.bigyancodes.lazytap.net.Remote
import com.bigyancodes.lazytap.net.base64

/** Your own buttons: a shortcut, some text to type, or a website to open on the PC. */
@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun CustomButtonsSection(client: Remote) {
    val context = LocalContext.current
    val settings = remember { LazyTap.settings(context) }
    val buttons by settings.customButtons.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<CustomButton?>(null) }
    var adding by remember { mutableStateOf(false) }

    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        buttons.forEach { button ->
            Box(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .combinedClickable(
                        role = Role.Button,
                        onLongClickLabel = "Edit button",
                        onClick = { runCustomButton(context, client, button) },
                        onLongClick = { editing = button },
                    )
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                Text(button.label, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
        OutlinedButton(onClick = { adding = true }, shape = RoundedCornerShape(14.dp)) { Text("＋ Add button") }
    }
    Text(
        if (buttons.isEmpty()) {
            "Make buttons for things you do a lot: a shortcut, text you type often, or a website."
        } else {
            "Long-press a button to change or delete it."
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    if (adding || editing != null) {
        CustomButtonDialog(
            initial = editing,
            onDismiss = {
                adding = false
                editing = null
            },
            onSave = {
                settings.saveButton(it)
                adding = false
                editing = null
            },
            onDelete = { id ->
                settings.removeButton(id)
                editing = null
            },
        )
    }
}

private fun runCustomButton(context: Context, client: Remote, button: CustomButton) {
    when (button.kind) {
        CustomButton.Kind.Shortcut -> client.command("COMBO ${normalizeShortcut(button.value)}")
        CustomButton.Kind.Text -> client.typeText(button.value)
        CustomButton.Kind.Link ->
            if (client.isBasic) {
                Toast.makeText(context, "Opening websites needs the LazyTap app on the PC.", Toast.LENGTH_SHORT).show()
            } else {
                client.command("OPEN ${base64(normalizeUrl(button.value))}")
            }
    }
}

/** "ctrl + shift + t" → "CTRL+SHIFT+T" */
internal fun normalizeShortcut(text: String): String =
    text.uppercase()
        .replace(" ", "")
        .replace("CONTROL", "CTRL")
        .replace("WINDOWS", "WIN")
        .trim('+')

/** "youtube.com" → "https://youtube.com" */
internal fun normalizeUrl(text: String): String {
    val trimmed = text.trim()
    return if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
        trimmed
    } else {
        "https://$trimmed"
    }
}

@Composable
private fun CustomButtonDialog(
    initial: CustomButton?,
    onDismiss: () -> Unit,
    onSave: (CustomButton) -> Unit,
    onDelete: (String) -> Unit,
) {
    var label by remember { mutableStateOf(initial?.label ?: "") }
    var kind by remember { mutableStateOf(initial?.kind ?: CustomButton.Kind.Shortcut) }
    var value by remember { mutableStateOf(initial?.value ?: "") }
    val valid = label.isNotBlank() && value.isNotBlank()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "New button" else "Edit button") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it.take(24) },
                    label = { Text("Button name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CustomButton.Kind.entries.forEach { k ->
                        FilterChip(selected = kind == k, onClick = { kind = k }, label = { Text(k.title) })
                    }
                }
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = { Text(kind.title) },
                    placeholder = { Text(kind.hint) },
                    singleLine = kind != CustomButton.Kind.Text,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = {
                    val cleaned = if (kind == CustomButton.Kind.Shortcut) normalizeShortcut(value) else value
                    onSave(
                        (initial ?: CustomButton(label = label.trim(), kind = kind, value = cleaned))
                            .copy(label = label.trim(), kind = kind, value = cleaned),
                    )
                },
            ) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (initial != null) {
                    TextButton(onClick = { onDelete(initial.id) }) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

/** Send your phone's clipboard to the PC, or fetch the PC's clipboard to your phone. */
@Composable
fun ClipboardSection(client: Remote) {
    val context = LocalContext.current
    val clipboard = remember { context.getSystemService(ClipboardManager::class.java) }

    LaunchedEffect(client) {
        client.pcClipboard.collect { text ->
            if (text.isEmpty()) {
                Toast.makeText(context, "There's no text on the PC's clipboard.", Toast.LENGTH_SHORT).show()
            } else {
                clipboard?.setPrimaryClip(ClipData.newPlainText("From your PC", text))
                // Android 13+ shows its own "Copied" pop-up.
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                    Toast.makeText(context, "Copied from your PC", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalButton(
            onClick = {
                val text = clipboard?.primaryClip?.takeIf { it.itemCount > 0 }
                    ?.getItemAt(0)?.coerceToText(context)?.toString()
                if (text.isNullOrBlank()) {
                    Toast.makeText(context, "Your phone's clipboard is empty.", Toast.LENGTH_SHORT).show()
                } else {
                    client.command("CLIP ${base64(text.take(100_000))}")
                    Toast.makeText(context, "Sent. Press Ctrl+V on the PC to paste.", Toast.LENGTH_SHORT).show()
                }
            },
            modifier = Modifier.weight(1f),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                LtIcon(LtSymbol.Upload, size = 20.dp)
                Spacer(Modifier.height(6.dp))
                Text("Send to PC")
            }
        }
        FilledTonalButton(onClick = { client.command("GETCLIP") }, modifier = Modifier.weight(1f)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                LtIcon(LtSymbol.Download, size = 20.dp)
                Spacer(Modifier.height(6.dp))
                Text("Get from PC")
            }
        }
    }
}
