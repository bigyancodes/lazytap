package com.bigyancodes.lazytap.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val LazyPurple = Color(0xFF8A4BD0)
val LazyInk = Color(0xFF2D2135)
val LazyLavender = Color(0xFFF2EAF5)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFCAA7F2), onPrimary = Color(0xFF3D1B58),
    primaryContainer = Color(0xFF45304F), onPrimaryContainer = Color(0xFFF5E5FB),
    secondary = Color(0xFF8FD8BD), onSecondary = Color(0xFF06392A),
    // Tonal buttons, selected chips and slider tracks use these: soft purple to match the brand.
    // Green (secondary) stays only for "connected" status.
    secondaryContainer = Color(0xFF3B2D49), onSecondaryContainer = Color(0xFFEBDDF7),
    background = Color(0xFF19141F), onBackground = Color(0xFFF8EFFA),
    surface = Color(0xFF241D2C), onSurface = Color(0xFFF8EFFA),
    surfaceVariant = Color(0xFF302638), onSurfaceVariant = Color(0xFFBEADC8),
    surfaceContainerLowest = Color(0xFF19141F), surfaceContainerLow = Color(0xFF201925),
    surfaceContainer = Color(0xFF2B2233), surfaceContainerHigh = Color(0xFF352A3E),
    surfaceContainerHighest = Color(0xFF3E3148),
    outline = Color(0xFF8F7B9D), outlineVariant = Color(0xFF44334D),
)
private val LightColors = lightColorScheme(
    primary = LazyPurple, onPrimary = Color.White,
    primaryContainer = Color(0xFFEEDDFA), onPrimaryContainer = Color(0xFF47255D),
    secondary = Color(0xFF326F5A), onSecondary = Color.White,
    secondaryContainer = Color(0xFFEFE3F8), onSecondaryContainer = Color(0xFF47255D),
    background = Color(0xFFFBF8FC), onBackground = LazyInk,
    surface = Color.White, onSurface = LazyInk,
    surfaceVariant = LazyLavender, onSurfaceVariant = Color(0xFF7C6B86),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFFBF6FD),
    surfaceContainer = Color(0xFFF0E8F4), surfaceContainerHigh = Color(0xFFEAE0F0),
    surfaceContainerHighest = Color(0xFFE4D8EB),
    outline = Color(0xFF907F9A), outlineVariant = Color(0xFFE8DFED),
)
private val AppTypography = Typography(
    displaySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 36.sp, lineHeight = 42.sp, letterSpacing = (-1.2).sp),
    headlineLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 38.sp, letterSpacing = (-0.7).sp),
    headlineMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-0.5).sp),
    headlineSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, lineHeight = 30.sp, letterSpacing = (-0.4).sp),
    titleLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp, letterSpacing = (-0.3).sp),
    titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 23.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 16.sp, lineHeight = 25.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 14.sp, lineHeight = 22.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 12.sp, lineHeight = 18.sp),
)

@Composable
fun LazyTapTheme(darkTheme: Boolean = isSystemInDarkTheme(), dynamicColor: Boolean = false, content: @Composable () -> Unit) {
    val colors = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(LocalContext.current) else dynamicLightColorScheme(LocalContext.current)
        }
        darkTheme -> DarkColors
        else -> LightColors
    }
    MaterialTheme(colorScheme = colors, typography = AppTypography,
        shapes = Shapes(small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(18.dp), large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(30.dp)),
        content = content)
}
