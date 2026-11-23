package com.wearports.ai.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme
import com.wearports.ai.core.Provider

// AMOLED-first palette: true black, warm neutrals, one accent (per provider inside its screens).
object Tokens {
    val Bg = Color(0xFF000000)
    val Surface = Color(0xFF1A1B1D)
    val SurfaceHigh = Color(0xFF26272A)
    val OnSurface = Color(0xFFECEBE8)
    val Muted = Color(0xFFA5A39E)
    val Outline = Color(0xFF45464A)
    val Neutral = Color(0xFFE8DCC4)
    val Error = Color(0xFFF2A7A0)
    val Danger = Color(0xFFB3261E)
}

private fun Color.overBlack(alpha: Float): Color = Color(red * alpha, green * alpha, blue * alpha, 1f)

fun schemeFor(accent: Color) = ColorScheme(
    primary = accent,
    primaryDim = accent.overBlack(0.8f),
    primaryContainer = accent.overBlack(0.24f),
    onPrimary = Color(0xFF0B0B0C),
    onPrimaryContainer = Tokens.OnSurface,
    secondary = Tokens.Neutral,
    secondaryContainer = Tokens.SurfaceHigh,
    onSecondaryContainer = Tokens.OnSurface,
    surfaceContainerLow = Tokens.Surface,
    surfaceContainer = Tokens.Surface,
    surfaceContainerHigh = Tokens.SurfaceHigh,
    onSurface = Tokens.OnSurface,
    onSurfaceVariant = Tokens.Muted,
    outline = Tokens.Outline,
    background = Tokens.Bg,
    onBackground = Tokens.OnSurface,
    error = Tokens.Error,
    errorContainer = Tokens.Danger,
    onErrorContainer = Color.White,
)

@Composable
fun AppTheme(accent: Color = Tokens.Neutral, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = schemeFor(accent), content = content)
}

@Composable
fun ProviderTheme(p: Provider, content: @Composable () -> Unit) = AppTheme(p.accent, content)
