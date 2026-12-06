package net.damoon.launcher.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Night = Color(0xFF0E1020)
private val NightSurface = Color(0xFF181B33)
private val Moon = Color(0xFF8C7CFF)

private val colors = darkColorScheme(
    primary = Moon,
    onPrimary = Color.White,
    secondary = Color(0xFFB8AEFF),
    background = Night,
    onBackground = Color(0xFFE8E6FF),
    surface = NightSurface,
    onSurface = Color(0xFFE8E6FF),
    surfaceVariant = Color(0xFF23264A),
    onSurfaceVariant = Color(0xFFC4C2E0),
    surfaceContainer = NightSurface,
    surfaceContainerHigh = Color(0xFF20233F),
    error = Color(0xFFFF8A8A),
)

@Composable
fun DamoonTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, content = content)
}
