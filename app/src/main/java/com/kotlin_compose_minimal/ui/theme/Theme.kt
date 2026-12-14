package com.kotlin_compose_minimal.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val Light = lightColorScheme(
    primary = ActionBlue, onPrimary = WhitePaper,
    primaryContainer = Color(0xFFE6F3FE), onPrimaryContainer = Color(0xFF12436C),
    secondary = Color(0xFF615D59), onSecondary = WhitePaper,
    secondaryContainer = Color(0xFFF0EEEB), onSecondaryContainer = Ink,
    tertiary = Color(0xFF754517), onTertiary = WhitePaper,
    tertiaryContainer = Color(0xFFFCEDE0), onTertiaryContainer = Color(0xFF603910),
    background = WarmPaper, onBackground = Ink,
    surface = WhitePaper, onSurface = Ink, surfaceContainer = WhitePaper,
    surfaceContainerLow = WarmPaper, surfaceContainerHigh = Color(0xFFF0EEEB),
    surfaceVariant = Color(0xFFF0EEEB), onSurfaceVariant = Color(0xFF615D59),
    outline = Color(0xFF8B8178), outlineVariant = Color(0xFFDED9D4),
    error = Color(0xFFA1272C), onError = WhitePaper,
    errorContainer = Color(0xFFF8E4E2), onErrorContainer = Color(0xFF861F25),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFA6D1FF), onPrimary = Color(0xFF0B3256),
    primaryContainer = Color(0xFF173854), onPrimaryContainer = Color(0xFFD8EBFF),
    secondary = Color(0xFFCBC3BA), onSecondary = DarkPaper,
    secondaryContainer = Color(0xFF37332F), onSecondaryContainer = LightInk,
    tertiary = Color(0xFFF3C68F), onTertiary = Color(0xFF40270D),
    tertiaryContainer = Color(0xFF402D1D), onTertiaryContainer = Color(0xFFFFD6A3),
    background = DarkPaper, onBackground = LightInk,
    surface = Color(0xFF282623), onSurface = LightInk, surfaceContainer = Color(0xFF282623),
    surfaceContainerLow = DarkPaper, surfaceContainerHigh = Color(0xFF37332F),
    surfaceVariant = Color(0xFF37332F), onSurfaceVariant = Color(0xFFD4CBC2),
    outline = Color(0xFF9E948A), outlineVariant = Color(0xFF504942),
    error = Color(0xFFFFB4AE), onError = Color(0xFF481611),
    errorContainer = Color(0xFF4B2321), onErrorContainer = Color(0xFFFFC4BC),
)

@Composable
fun KotlinComposeMinimalTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        typography = FieldTypography,
        shapes = Shapes(medium = RoundedCornerShape(8.dp), large = RoundedCornerShape(12.dp)),
        content = content,
    )
}
