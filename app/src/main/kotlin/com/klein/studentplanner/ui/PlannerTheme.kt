package com.klein.studentplanner.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF164B42),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD8EEE4),
    onPrimaryContainer = Color(0xFF12392F),
    secondary = Color(0xFF456456),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD8EEE4),
    onSecondaryContainer = Color(0xFF12392F),
    background = Color(0xFFF3F8F5),
    onBackground = Color(0xFF172E28),
    surface = Color(0xFFFBFDFB),
    surfaceDim = Color(0xFFE5E8E7),
    surfaceContainerHigh = Color(0xFFE9F2EC),
    surfaceContainerHighest = Color(0xFFDCE7E1),
    onSurface = Color(0xFF172E28),
    surfaceVariant = Color(0xFFDCE7E1),
    onSurfaceVariant = Color(0xFF3B5149),
    outline = Color(0xFF687B73),
    outlineVariant = Color(0xFFCBD9D1),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFA3D8C6),
    onPrimary = Color(0xFF08382C),
    primaryContainer = Color(0xFF204F42),
    onPrimaryContainer = Color(0xFFD2F4E6),
    secondary = Color(0xFFA9C9B9),
    onSecondary = Color(0xFF15362A),
    secondaryContainer = Color(0xFF294A3D),
    onSecondaryContainer = Color(0xFFD2F4E6),
    background = Color(0xFF101A16),
    onBackground = Color(0xFFE0EEE7),
    surface = Color(0xFF182620),
    surfaceDim = Color(0xFF343837),
    surfaceContainerHigh = Color(0xFF25372E),
    surfaceContainerHighest = Color(0xFF31433B),
    onSurface = Color(0xFFE0EEE7),
    surfaceVariant = Color(0xFF31433B),
    onSurfaceVariant = Color(0xFFBBCDC4),
    outline = Color(0xFF899D93),
    outlineVariant = Color(0xFF394F44),
)

@Composable
internal fun PlannerTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) DarkColors else LightColors, content = content)
}
