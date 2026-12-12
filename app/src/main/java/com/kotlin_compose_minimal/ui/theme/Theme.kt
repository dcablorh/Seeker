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
    primary = Ledger, onPrimary = WhitePaper,
    primaryContainer = Color(0xFFF5E4DA), onPrimaryContainer = Color(0xFF64351F),
    secondary = Color(0xFF8B462D), onSecondary = WhitePaper,
    secondaryContainer = Color(0xFFF1EBE5), onSecondaryContainer = Ledger,
    tertiary = Color(0xFF754517), onTertiary = WhitePaper,
    tertiaryContainer = Color(0xFFF7E9D6), onTertiaryContainer = Color(0xFF603910),
    background = OatPaper, onBackground = Ink,
    surface = WhitePaper, onSurface = Ink, surfaceContainer = WhitePaper,
    surfaceContainerLow = OatPaper, surfaceContainerHigh = Color(0xFFF1EBE5),
    surfaceVariant = Color(0xFFF1EBE5), onSurfaceVariant = Color(0xFF665549),
    outline = Color(0xFF867468), outlineVariant = Color(0xFFE0D6CD),
    error = Color(0xFFA1272C), onError = WhitePaper,
    errorContainer = Color(0xFFF8E4E2), onErrorContainer = Color(0xFF861F25),
)

private val Dark = darkColorScheme(
    primary = Cream, onPrimary = Ledger,
    primaryContainer = Color(0xFF4C3022), onPrimaryContainer = Color(0xFFFFD5BF),
    secondary = CopperOnEspresso, onSecondary = Espresso,
    secondaryContainer = Color(0xFF31241C), onSecondaryContainer = Cream,
    tertiary = Color(0xFFF3C68F), onTertiary = Espresso,
    tertiaryContainer = Color(0xFF3F2A18), onTertiaryContainer = Color(0xFFFFD6A3),
    background = DarkPaper, onBackground = Cream,
    surface = Color(0xFF261B15), onSurface = Cream, surfaceContainer = Color(0xFF261B15),
    surfaceContainerLow = DarkPaper, surfaceContainerHigh = Color(0xFF31241C),
    surfaceVariant = Color(0xFF31241C), onSurfaceVariant = Color(0xFFD2BDAA),
    outline = Color(0xFFA58A78), outlineVariant = Color(0xFF574336),
    error = Color(0xFFFFB4AE), onError = Color(0xFF481611),
    errorContainer = Color(0xFF4B2321), onErrorContainer = Color(0xFFFFC4BC),
)

@Composable
fun KotlinComposeMinimalTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        typography = FieldTypography,
        shapes = Shapes(large = RoundedCornerShape(16.dp)),
        content = content,
    )
}
