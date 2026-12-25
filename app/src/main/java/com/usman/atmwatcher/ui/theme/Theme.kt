package com.usman.atmwatcher.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// UBL ATM Monitoring visual palette
val UblBlue = Color(0xFF0077C0)
val UblBlueDark = Color(0xFF005B96)
val UblGreen = Color(0xFF4CAF50)
val UblGreenDark = Color(0xFF2E7D32)
val EmeraldGreen = UblGreen
val AmberWarning = Color(0xFFF59E0B)
val CrimsonCritical = Color(0xFFD32F2F)
val CassetteGold = Color(0xFFFFC107)
val CassetteBlue = Color(0xFF3B82F6)
val SurfaceBg = Color(0xFFF5F7FA)

private val UblLightColorScheme = lightColorScheme(
    primary = UblBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0F2FE),
    onPrimaryContainer = Color(0xFF003B63),
    secondary = UblGreen,
    onSecondary = Color.White,
    tertiary = AmberWarning,
    error = CrimsonCritical,
    onError = Color.White,
    background = Color.White,
    surface = Color.White,
    surfaceVariant = Color(0xFFF1F5F9),
    onBackground = Color(0xFF1E293B),
    onSurface = Color(0xFF1E293B),
    onSurfaceVariant = Color(0xFF475569)
)

@Composable
fun AtmWatcherTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = UblLightColorScheme,
        content = content
    )
}
