package com.antigravity.aether.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object AetherColors {
    val ChassisBg = Color(0xFF0C0D10)
    val PanelSurface = Color(0xFF14171D)
    val ElevatedKey = Color(0xFF1B1F27)
    val InsetWell = Color(0xFF08090C)
    val Hairline = Color(0xFF262B36)
    val BoneInk = Color(0xFFF3F1EC)
    val MutedAluminum = Color(0xFF8B93A4)
    val DimSteel = Color(0xFF505766)

    val SignalAmber = Color(0xFFFF6B2C)
    val CryoCyan = Color(0xFF38BDF8)
    val PhosphorMint = Color(0xFF34D399)
    val SolarGold = Color(0xFFFBBF24)
    val CoralPulse = Color(0xFFFB7185)

    val RingPalette = listOf(
        SignalAmber,
        SolarGold,
        PhosphorMint,
        CryoCyan,
        Color(0xFF60A5FA),
        CoralPulse
    )
}

private val AetherColorScheme = darkColorScheme(
    primary = AetherColors.SignalAmber,
    onPrimary = AetherColors.InsetWell,
    secondary = AetherColors.CryoCyan,
    onSecondary = AetherColors.InsetWell,
    background = AetherColors.ChassisBg,
    onBackground = AetherColors.BoneInk,
    surface = AetherColors.PanelSurface,
    onSurface = AetherColors.BoneInk
)

private val AetherTypography = Typography(
    titleMedium = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp,
        letterSpacing = 1.4.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        letterSpacing = 0.8.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        letterSpacing = 0.6.sp
    )
)

@Composable
fun AetherTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AetherColorScheme,
        typography = AetherTypography,
        content = content
    )
}
