package com.vaultscope.client.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** The VaultScope purple from the logo. */
val BrandPurple = Color(0xFF5201F5)

private val Light = lightColorScheme(
    primary = BrandPurple,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE7DEFF),
    onPrimaryContainer = Color(0xFF1D0061),
    inversePrimary = Color(0xFFCDBDFF),
    secondary = Color(0xFF605C71),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE6DFF9),
    onSecondaryContainer = Color(0xFF1C192B),
    tertiary = Color(0xFF7D5260),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFD8E4),
    onTertiaryContainer = Color(0xFF31111D),
    background = Color(0xFFFDF7FF),
    onBackground = Color(0xFF1C1B20),
    surface = Color(0xFFFDF7FF),
    onSurface = Color(0xFF1C1B20),
    surfaceVariant = Color(0xFFE6E0EC),
    onSurfaceVariant = Color(0xFF48454E),
    surfaceTint = BrandPurple,
    outline = Color(0xFF79757F),
    outlineVariant = Color(0xFFCAC4CF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF8F2FA),
    surfaceContainer = Color(0xFFF2ECF4),
    surfaceContainerHigh = Color(0xFFECE6EE),
    surfaceContainerHighest = Color(0xFFE6E1E9),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFCDBDFF),
    onPrimary = Color(0xFF34009B),
    primaryContainer = Color(0xFF4B13D6),
    onPrimaryContainer = Color(0xFFE7DEFF),
    inversePrimary = BrandPurple,
    secondary = Color(0xFFCAC3DC),
    onSecondary = Color(0xFF322E41),
    secondaryContainer = Color(0xFF484459),
    onSecondaryContainer = Color(0xFFE6DFF9),
    tertiary = Color(0xFFEFB8C8),
    onTertiary = Color(0xFF4A2532),
    tertiaryContainer = Color(0xFF633B48),
    onTertiaryContainer = Color(0xFFFFD8E4),
    background = Color(0xFF141218),
    onBackground = Color(0xFFE6E1E9),
    surface = Color(0xFF141218),
    onSurface = Color(0xFFE6E1E9),
    surfaceVariant = Color(0xFF48454E),
    onSurfaceVariant = Color(0xFFCAC4CF),
    surfaceTint = Color(0xFFCDBDFF),
    outline = Color(0xFF938F99),
    outlineVariant = Color(0xFF48454E),
    surfaceContainerLowest = Color(0xFF0F0D13),
    surfaceContainerLow = Color(0xFF1D1B20),
    surfaceContainer = Color(0xFF211F26),
    surfaceContainerHigh = Color(0xFF2B2930),
    surfaceContainerHighest = Color(0xFF36343B),
)

@Composable
fun VaultScopeTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}

/** Semantic status colours. The text of a status always carries its meaning; colour only reinforces it. */
enum class Tone { Good, Warning, Bad, Neutral }

val Tone.color: Color
    @Composable get() {
        val dark = isSystemInDarkTheme()
        val scheme: ColorScheme = MaterialTheme.colorScheme
        return when (this) {
            Tone.Good -> if (dark) Color(0xFF81C995) else Color(0xFF1E8E3E)
            Tone.Warning -> if (dark) Color(0xFFFFB74D) else Color(0xFFB26A00)
            Tone.Bad -> scheme.error
            Tone.Neutral -> scheme.outline
        }
    }
