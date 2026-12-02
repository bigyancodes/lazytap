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

/** Brand colours from the LazyTap logo. */
val LazyPurple = Color(0xFF8A16F0)
val LazyInk = Color(0xFF1D0548)
val LazyLavender = Color(0xFFF1EBFD)
private val LazyPurpleLight = Color(0xFFC79BFF)
private val LazyMint = Color(0xFF3DDBB4)

private val DarkColors = darkColorScheme(
    primary = LazyPurpleLight,
    onPrimary = Color(0xFF3A0070),
    primaryContainer = Color(0xFF5A10A8),
    onPrimaryContainer = Color(0xFFF1E4FF),
    secondary = LazyMint,
    background = Color(0xFF120B1E),
    surface = Color(0xFF120B1E),
    surfaceVariant = Color(0xFF241A35),
    onSurfaceVariant = Color(0xFFCFC2E3),
)

private val LightColors = lightColorScheme(
    primary = LazyPurple,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEEDCFF),
    onPrimaryContainer = Color(0xFF2C0055),
    secondary = Color(0xFF00876B),
    background = Color(0xFFFCFAFF),
    surface = Color(0xFFFCFAFF),
    onBackground = LazyInk,
    onSurface = LazyInk,
    surfaceVariant = LazyLavender,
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
