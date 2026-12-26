package br.com.similu.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val SimIluAccentDark = Color(0xFF4C9AFF)
val SimIluAccentLight = Color(0xFF0A66D6)
val SimIluSeriesA = Color(0xFF4C9AFF)
val SimIluSeriesB = Color(0xFFB28DFF)

private val DarkColors = darkColorScheme(
    primary = SimIluAccentDark,
    onPrimary = Color(0xFF0B0B0C),
    primaryContainer = Color.White,
    onPrimaryContainer = Color(0xFF111113),
    secondary = SimIluAccentDark,
    onSecondary = Color(0xFF0B0B0C),
    background = Color(0xFF0B0B0C),
    onBackground = Color(0xFFF4F4F5),
    surface = Color(0xFF161618),
    onSurface = Color(0xFFF4F4F5),
    surfaceVariant = Color(0xFF27272A),
    onSurfaceVariant = Color(0xFFA1A1AA),
    outline = Color(0xFF27272A),
    outlineVariant = Color(0xFF27272A),
    error = Color(0xFFF87171),
    tertiary = Color(0xFFFBBF24)
)

private val LightColors = lightColorScheme(
    primary = SimIluAccentLight,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF111113),
    onPrimaryContainer = Color.White,
    secondary = SimIluAccentLight,
    onSecondary = Color.White,
    background = Color.White,
    onBackground = Color(0xFF111113),
    surface = Color(0xFFF5F5F6),
    onSurface = Color(0xFF111113),
    surfaceVariant = Color(0xFFE4E4E7),
    onSurfaceVariant = Color(0xFF63636B),
    outline = Color(0xFFE4E4E7),
    outlineVariant = Color(0xFFE4E4E7),
    error = Color(0xFFDC2626),
    tertiary = Color(0xFFD97706)
)

fun simIluColorScheme(darkTheme: Boolean) = if (darkTheme) DarkColors else LightColors

@Composable
fun SimIluTheme(
    darkTheme: Boolean,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = simIluColorScheme(darkTheme),
        typography = SimIluTypography,
        shapes = SimIluShapes,
        content = content
    )
}
