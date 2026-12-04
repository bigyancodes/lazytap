package com.bigyancodes.lazytap.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bigyancodes.lazytap.R

private data class WelcomePage(val icon: LtSymbol, val title: String, val text: String, val detail: String)
private val Pages = listOf(
    WelcomePage(LtSymbol.Pointer, "Less reaching.\nMore relaxing.", "Your phone is your new favorite remote.", "Move the cursor, type a thought, or find your next track. All without leaving your spot."),
    WelcomePage(LtSymbol.Screen, "Meet your PC's\nnew sidekick.", "A small app. A seamless connection.", "Install LazyTap Agent on Windows from bigyancodes.github.io/lazytap. Or choose Bluetooth mode for a keyboard and mouse with no PC app."),
    WelcomePage(LtSymbol.Qr, "Pair once.\nMake yourself at home.", "One scan, and you're in control.", "Open the QR code from the LazyTap tray icon, keep both devices on the same Wi-Fi, and scan it with your phone."),
)

@Composable
fun WelcomeScreen(onDone: () -> Unit) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    val current = Pages[page]
    val last = page == Pages.lastIndex
    BackHandler(enabled = page > 0) { page-- }
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.lt_logo_mark), null, Modifier.size(36.dp))
            Spacer(Modifier.width(10.dp))
            Text("LazyTap", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton(onClick = onDone) { Text("Skip") }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(24.dp)) {
            Spacer(Modifier.height(12.dp))
            Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(36.dp), modifier = Modifier.fillMaxWidth().height(220.dp)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    if (page == 0) Image(painterResource(R.drawable.lt_logo_mark), null, Modifier.size(112.dp))
                    else LtIcon(current.icon, size = 88.dp)
                    Spacer(Modifier.height(20.dp))
                    Text(if (page == 0) "STAY LAZY. TAP IT." else if (page == 1) "YOUR PHONE + YOUR PC" else "PRIVATE. SIMPLE. YOURS.", style = MaterialTheme.typography.labelSmall)
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(current.title, style = MaterialTheme.typography.displaySmall)
                Text(current.text, style = MaterialTheme.typography.titleMedium)
                Text(current.detail, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Pages.indices.forEach { i ->
                Surface(color = if (i == page) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    shape = RoundedCornerShape(50), modifier = Modifier.width(if (i == page) 24.dp else 6.dp).height(6.dp)) {}
            }
            Spacer(Modifier.weight(1f))
            Text("${page + 1} / ${Pages.size}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Button(onClick = { if (last) onDone() else page++ }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            Text(if (last) "Set up my remote" else "Continue")
            Spacer(Modifier.width(10.dp))
            LtIcon(LtSymbol.Chevron, size = 18.dp)
        }
        if (page > 0) TextButton(onClick = { page-- }, modifier = Modifier.fillMaxWidth()) { Text("Back") }
    }
}
