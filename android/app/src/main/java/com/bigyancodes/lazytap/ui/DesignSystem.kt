package com.bigyancodes.lazytap.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** One consistent outline icon set, without another runtime dependency. */
enum class LtSymbol(val path: String) {
    Pointer("M5 3 L19 12 L12 13 L9 20 Z"),
    Screen("M4 4 H20 V16 H4 Z M9 21 H15 M12 16 V21"),
    Media("M9 18 V5 L20 3 V16 M9 9 L20 7 M9 18 C9 21 3 22 3 19 C3 16 9 15 9 18 M20 16 C20 19 14 20 14 17 C14 14 20 13 20 16"),
    Keyboard("M3 5 H21 V19 H3 Z M6 9 H7 M11 9 H12 M16 9 H17 M6 12 H7 M11 12 H12 M16 12 H17 M7 16 H17"),
    More("M5 12 H5.1 M12 12 H12.1 M19 12 H19.1"),
    Grid("M3 3 H9 V9 H3 Z M15 3 H21 V9 H15 Z M3 15 H9 V21 H3 Z M15 15 H21 V21 H15 Z"),
    Settings("M4 6 H20 M4 12 H20 M4 18 H20 M8 3 V9 M16 9 V15 M9 15 V21"),
    Back("M14 5 L7 12 L14 19 M7 12 H21"),
    Chevron("M9 5 L16 12 L9 19"),
    Plus("M12 5 V19 M5 12 H19"),
    Qr("M3 3 H9 V9 H3 Z M15 3 H21 V9 H15 Z M3 15 H9 V21 H3 Z M15 15 H18 V18 H21 V21 H15 Z M21 12 V14 M12 3 V6 M12 10 H14 M3 12 H7 M12 18 V21"),
    Bluetooth("M7 7 L17 17 L12 21 V3 L17 7 L7 17"),
    Power("M12 3 V12 M6 5.5 A8 8 0 1 0 18 5.5"),
    Lock("M6 10 H18 V21 H6 Z M8 10 V7 A4 4 0 0 1 16 7 V10 M12 14 V17"),
    Moon("M20.5 13 A9 9 0 0 1 11 3 A9 9 0 1 0 20.5 13 Z"),
    Refresh("M20 10 A8 8 0 0 0 6 6 L3 9 M3 4 V9 H8 M4 14 A8 8 0 0 0 18 18 L21 15 M16 15 H21 V20"),
    Play("M8 4 L20 12 L8 20 Z"),
    Pause("M8 4 V20 M16 4 V20"),
    Previous("M6 5 V19 M19 5 L9 12 L19 19 Z"),
    Next("M18 5 V19 M5 5 L15 12 L5 19 Z"),
    Rewind("M11 6 L3 12 L11 18 Z M21 6 L13 12 L21 18 Z"),
    Forward("M3 6 L11 12 L3 18 Z M13 6 L21 12 L13 18 Z"),
    VolumeDown("M3 9 H7 L12 5 V19 L7 15 H3 Z M16 12 H22"),
    VolumeUp("M3 9 H7 L12 5 V19 L7 15 H3 Z M16 12 H22 M19 9 V15"),
    Volume("M3 9 H7 L12 5 V19 L7 15 H3 Z M16 8 A6 6 0 0 1 16 16 M19 5 A10 10 0 0 1 19 19"),
    Mute("M3 9 H7 L12 5 V19 L7 15 H3 Z M17 9 L22 14 M22 9 L17 14"),
    Sun("M16 12 A4 4 0 1 1 8 12 A4 4 0 1 1 16 12 M12 2 V4 M12 20 V22 M2 12 H4 M20 12 H22 M5 5 L6.5 6.5 M17.5 17.5 L19 19 M5 19 L6.5 17.5 M17.5 6.5 L19 5"),
    Close("M6 6 L18 18 M18 6 L6 18"),
    Shield("M12 3 L21 7 V12 C21 17 16 20 12 22 C8 20 3 17 3 12 V7 Z M8 12 L11 15 L16 9"),
    Check("M5 12 L10 17 L20 6"),
    Slides("M3 4 H21 M5 4 V16 H19 V4 M12 16 V21 M8 21 L12 18 L16 21 M9 8 L15 11 L9 14 Z"),
    Timer("M9 2 H15 M12 2 V5 M18 5 L20 3 M20 13 A8 8 0 1 1 4 13 A8 8 0 1 1 20 13 M12 9 V13 L15 15"),
    Expand("M9 3 H3 V9 M15 3 H21 V9 M3 15 V21 H9 M15 21 H21 V15"),
    Info("M21 12 A9 9 0 1 1 3 12 A9 9 0 1 1 21 12 M12 11 V17 M12 7 H12.01"),
    Mouse("M6 10 V15 A6 6 0 0 0 18 15 V10 A6 6 0 0 0 6 10 Z M12 4 V10 M6 10 H18"),
    Upload("M12 16 V3 M7 8 L12 3 L17 8 M4 15 V21 H20 V15"),
    Download("M12 3 V16 M7 11 L12 16 L17 11 M4 15 V21 H20 V15"),
    Link("M10 14 L14 10 M8 16 L6 18 A4 4 0 0 1 1 13 L6 8 A4 4 0 0 1 12 8 M12 16 A4 4 0 0 0 18 16 L23 11 A4 4 0 0 0 18 6 L16 8"),
}

private val vectors = LtSymbol.entries.associateWith { symbol ->
    ImageVector.Builder(symbol.name, 24.dp, 24.dp, 24f, 24f).apply {
        addPath(pathData = PathParser().parsePathString(symbol.path).toNodes(),
            fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    }.build()
}

@Composable
fun LtIcon(symbol: LtSymbol, description: String? = null, modifier: Modifier = Modifier, size: Dp = 24.dp) {
    Icon(imageVector = vectors.getValue(symbol), contentDescription = description, modifier = modifier.size(size))
}

@Composable
fun LtIconButton(symbol: LtSymbol, description: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = onClick, modifier = modifier.size(48.dp)) { LtIcon(symbol, description) }
}

@Composable
fun LtCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
fun LtSectionTitle(title: String, subtitle: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        subtitle?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
fun LtStatus(text: String, active: Boolean = true) {
    val color = if (active) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Surface(color = color, shape = RoundedCornerShape(50), modifier = Modifier.size(6.dp)) {}
        Text(text, style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun LtToolRow(symbol: LtSymbol, title: String, description: String, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { LtIcon(symbol) }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LtIcon(LtSymbol.Chevron, size = 18.dp)
        }
    }
}
