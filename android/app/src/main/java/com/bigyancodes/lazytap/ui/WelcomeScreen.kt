package com.bigyancodes.lazytap.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.bigyancodes.lazytap.R

private data class WelcomePage(val emoji: String?, val title: String, val text: String)

private val Pages = listOf(
    WelcomePage(
        emoji = null,
        title = "Welcome to LazyTap",
        text = "Your phone becomes a remote for your Windows PC: trackpad, keyboard, music and videos, " +
            "volume, slides and power. Stay on the sofa.",
    ),
    WelcomePage(
        emoji = "💻",
        title = "Put LazyTap on your PC",
        text = "Install LazyTap Agent on your Windows PC (Settings → Get the PC app). " +
            "A purple chair appears next to the clock.\n\n" +
            "No PC app? Bluetooth mode makes your phone a keyboard and mouse for any computer or TV.",
    ),
    WelcomePage(
        emoji = "📷",
        title = "Pair once, then just tap",
        text = "Scan the QR code your PC shows. From then on LazyTap connects by itself, over Wi-Fi " +
            "or Bluetooth, and your music controls show up on the lock screen.",
    ),
)

@Composable
fun WelcomeScreen(onDone: () -> Unit) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    val current = Pages[page]
    val last = page == Pages.lastIndex

    BackHandler(enabled = page > 0) { page-- }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .padding(24.dp),
    ) {
        Row(Modifier.fillMaxWidth()) {
            Spacer(Modifier.weight(1f))
            if (!last) TextButton(onClick = onDone) { Text("Skip") }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) {
            if (current.emoji == null) {
                Image(
                    painter = painterResource(R.drawable.lt_logo_mark),
                    contentDescription = null,
                    modifier = Modifier.size(160.dp),
                )
            } else {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(140.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                ) {
                    Text(current.emoji, style = MaterialTheme.typography.displayMedium)
                }
            }
            Spacer(Modifier.height(32.dp))
            Text(
                current.title,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                current.text,
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // Page dots
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 16.dp)) {
            Pages.indices.forEach { i ->
                Box(
                    Modifier
                        .size(if (i == page) 10.dp else 8.dp)
                        .clip(CircleShape)
                        .background(
                            if (i == page) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f),
                        ),
                )
            }
        }

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (page > 0) TextButton(onClick = { page-- }) { Text("Back") }
            Spacer(Modifier.weight(1f))
            Button(onClick = { if (last) onDone() else page++ }) {
                Text(if (last) "Let's go" else "Next")
            }
            Spacer(Modifier.width(4.dp))
        }
    }
}
