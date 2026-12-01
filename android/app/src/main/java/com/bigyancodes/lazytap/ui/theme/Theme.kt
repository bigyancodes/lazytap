package com.bigyancodes.lazytap.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val LazyPurple = Color(0xFF6C4DF6)
private val LazyPurpleLight = Color(0xFFB4A5FF)
private val LazyMint = Color(0xFF3DDBB4)

private val DarkColors = darkColorScheme(
    primary = LazyPurpleLight,
    onPrimary = Color(0xFF22125F),
    primaryContainer = Color(0xFF3B2A99),
    secondary = LazyMint,
    background = Color(0xFF121018),
    surface = Color(0xFF121018),
    surfaceVariant = Color(0xFF26222F),
)

private val LightColors = lightColorScheme(
    primary = LazyPurple,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE6DEFF),
    secondary = Color(0xFF00876B),
    surfaceVariant = Color(0xFFECE7F4),
)

@Composable
fun LazyTapTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    // Off by default so LazyTap keeps its own purple brand colours.
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colors = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColors
        else -> LightColors
    }
    MaterialTheme(colorScheme = colors, content = content)
}
