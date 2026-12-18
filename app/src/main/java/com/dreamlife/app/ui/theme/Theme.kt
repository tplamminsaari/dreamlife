package com.dreamlife.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Muted pastel palette
private val PastelPurple = Color(0xFFB39DDB)
private val PastelPink = Color(0xFFF8BBD0)
private val PastelBlue = Color(0xFFB3E5FC)
private val PastelGreen = Color(0xFFC8E6C9)
private val SurfaceLight = Color(0xFFFFFBFE)
private val SurfaceDark = Color(0xFF1C1B1F)
private val OnSurfaceLight = Color(0xFF1C1B1F)
private val OnSurfaceDark = Color(0xFFE6E1E5)

private val LightColorScheme = lightColorScheme(
    primary = PastelPurple,
    onPrimary = OnSurfaceLight,
    primaryContainer = PastelPurple.copy(alpha = 0.3f),
    secondary = PastelPink,
    onSecondary = OnSurfaceLight,
    secondaryContainer = PastelPink.copy(alpha = 0.3f),
    tertiary = PastelBlue,
    tertiaryContainer = PastelBlue.copy(alpha = 0.3f),
    background = SurfaceLight,
    onBackground = OnSurfaceLight,
    surface = SurfaceLight,
    onSurface = OnSurfaceLight,
    surfaceVariant = PastelGreen.copy(alpha = 0.2f),
    onSurfaceVariant = OnSurfaceLight,
    outline = PastelPurple.copy(alpha = 0.5f)
)

private val DarkColorScheme = darkColorScheme(
    primary = PastelPurple,
    onPrimary = Color.Black,
    primaryContainer = PastelPurple.copy(alpha = 0.3f),
    secondary = PastelPink,
    onSecondary = Color.Black,
    secondaryContainer = PastelPink.copy(alpha = 0.2f),
    tertiary = PastelBlue,
    tertiaryContainer = PastelBlue.copy(alpha = 0.2f),
    background = SurfaceDark,
    onBackground = OnSurfaceDark,
    surface = SurfaceDark,
    onSurface = OnSurfaceDark,
    surfaceVariant = PastelPurple.copy(alpha = 0.15f),
    onSurfaceVariant = OnSurfaceDark,
    outline = PastelPurple.copy(alpha = 0.4f)
)

@Composable
fun DreamlifeTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = DreamlifeTypography,
        content = content
    )
}
