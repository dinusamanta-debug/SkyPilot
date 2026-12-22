package com.skypilot.agent.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object SkyColors {
    val Background = Color(0xFF0B0F17)
    val Surface = Color(0xFF131A27)
    val SurfaceHigh = Color(0xFF1B2435)
    val Border = Color(0xFF26334D)
    val Primary = Color(0xFF38BDF8)
    val Secondary = Color(0xFF818CF8)
    val Emerald = Color(0xFF10B981)
    val Amber = Color(0xFFF59E0B)
    val Danger = Color(0xFFEF4444)
    val TextPrimary = Color(0xFFF8FAFC)
    val TextMuted = Color(0xFF94A3B8)
}

private val SkyDarkScheme = darkColorScheme(
    primary = SkyColors.Primary,
    onPrimary = Color(0xFF062033),
    secondary = SkyColors.Secondary,
    onSecondary = Color.White,
    background = SkyColors.Background,
    onBackground = SkyColors.TextPrimary,
    surface = SkyColors.Surface,
    onSurface = SkyColors.TextPrimary,
    surfaceVariant = SkyColors.SurfaceHigh,
    onSurfaceVariant = SkyColors.TextMuted,
    error = SkyColors.Danger,
    onError = Color.White,
    outline = SkyColors.Border
)

private val SkyTypography = Typography(
    headlineLarge = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp, color = SkyColors.TextPrimary),
    headlineSmall = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = SkyColors.TextPrimary),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = SkyColors.TextPrimary),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, color = SkyColors.TextPrimary),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, color = SkyColors.TextMuted),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = SkyColors.TextPrimary)
)

@Composable
fun SkyPilotTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SkyDarkScheme,
        typography = SkyTypography,
        content = content
    )
}
