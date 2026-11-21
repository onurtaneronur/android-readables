package com.adaptedclassics.reader.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Colours from the website: warm paper, ink, rust accent, green for the original and wine for the adaptation. */
@Immutable
data class ReaderColors(
    val original: Color,
    val adaptation: Color,
    val line: Color,
    val muted: Color,
    val tag: Color,
    val onTag: Color,
)

private val LightReader = ReaderColors(
    original = Color(0xFF4C7A5A),
    adaptation = Color(0xFF8A2D3B),
    line = Color(0xFFE4DCCF),
    muted = Color(0xFF6A6158),
    tag = Color(0xFFF1E8DA),
    onTag = Color(0xFF5B3A24),
)

private val DarkReader = ReaderColors(
    original = Color(0xFF8DBE99),
    adaptation = Color(0xFFD98A96),
    line = Color(0xFF3A342F),
    muted = Color(0xFFB3A99D),
    tag = Color(0xFF3A2E25),
    onTag = Color(0xFFEBD3BC),
)

val LocalReaderColors = staticCompositionLocalOf { LightReader }

private val Light = lightColorScheme(
    primary = Color(0xFF8A4B2D),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFF1E8DA),
    onPrimaryContainer = Color(0xFF5B3A24),
    secondaryContainer = Color(0xFFF1E8DA),
    onSecondaryContainer = Color(0xFF5B3A24),
    background = Color(0xFFFAF6EF),
    onBackground = Color(0xFF2B2723),
    surface = Color(0xFFFAF6EF),
    onSurface = Color(0xFF2B2723),
    surfaceVariant = Color(0xFFF1E8DA),
    onSurfaceVariant = Color(0xFF6A6158),
    surfaceContainerLowest = Color(0xFFFFFDF8),
    surfaceContainerLow = Color(0xFFFFFDF8),
    surfaceContainer = Color(0xFFF6F0E6),
    surfaceContainerHigh = Color(0xFFF3ECE0),
    outline = Color(0xFFCFC4B4),
    outlineVariant = Color(0xFFE4DCCF),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFE0A47F),
    onPrimary = Color(0xFF3B1F10),
    primaryContainer = Color(0xFF5B3A24),
    onPrimaryContainer = Color(0xFFF6DCC9),
    secondaryContainer = Color(0xFF3A2E25),
    onSecondaryContainer = Color(0xFFEBD3BC),
    background = Color(0xFF1C1917),
    onBackground = Color(0xFFECE5DA),
    surface = Color(0xFF1C1917),
    onSurface = Color(0xFFECE5DA),
    surfaceVariant = Color(0xFF2E2925),
    onSurfaceVariant = Color(0xFFB3A99D),
    surfaceContainerLowest = Color(0xFF181513),
    surfaceContainerLow = Color(0xFF231F1C),
    surfaceContainer = Color(0xFF26221F),
    surfaceContainerHigh = Color(0xFF2E2925),
    outline = Color(0xFF5A524B),
    outlineVariant = Color(0xFF3A342F),
)

@Composable
fun ClassicsTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    androidx.compose.runtime.CompositionLocalProvider(
        LocalReaderColors provides if (dark) DarkReader else LightReader,
    ) {
        MaterialTheme(colorScheme = if (dark) Dark else Light, content = content)
    }
}
