package com.kotlin_compose_minimal.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val ColorErrorSurface = androidx.compose.ui.graphics.Color(0xFF3A2420)

private val FieldColors = darkColorScheme(
    primary = Lime,
    onPrimary = Ink,
    primaryContainer = Moss,
    onPrimaryContainer = Lime,
    secondary = Muted,
    onSecondary = Ink,
    secondaryContainer = Raised,
    onSecondaryContainer = Paper,
    tertiary = Warm,
    onTertiary = Ink,
    tertiaryContainer = WarnSurface,
    onTertiaryContainer = Warm,
    background = Ink,
    onBackground = Paper,
    surface = Graphite,
    onSurface = Paper,
    surfaceContainer = Graphite,
    surfaceContainerLow = Ink,
    surfaceContainerHigh = Raised,
    surfaceVariant = Raised,
    onSurfaceVariant = Muted,
    outline = androidx.compose.ui.graphics.Color(0xFF788675),
    outlineVariant = Rule,
    error = Rose,
    onError = Ink,
    errorContainer = ColorErrorSurface,
    onErrorContainer = Rose,
)

@Composable
fun KotlinComposeMinimalTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = FieldColors, typography = FieldTypography, content = content)
}
