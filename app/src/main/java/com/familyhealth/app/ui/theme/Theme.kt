package com.familyhealth.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp

/** White and light-gray surfaces with black text; color comes from each habit's [Category]. */
object Palette {
    val Bg = Color(0xFFF3F3F5)
    val Card = Color(0xFFFFFFFF)
    val Ink = Color(0xFF111111)
    val Muted = Color(0xFF6B6B70)
    val Faint = Color(0xFF8E8E93)
    val Hairline = Color(0xFFECECEE)
    val Track = Color(0xFFF1F1F3)
    val Field = Color(0xFFF7F7F8)
    val Off = Color(0xFFD4D4D8)
    val SwitchOn = Color(0xFF34C759)
    val Danger = Color(0xFFD70015)
    val Streak = Color(0xFFFF8A00)
    val StreakTint = Color(0xFFFFF3E3)
    val StreakInk = Color(0xFFB45F00)
}

object Type {
    val Title = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Palette.Ink, lineHeight = 29.sp)
    val Section = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Palette.Ink)
    val Body = TextStyle(fontSize = 15.sp, color = Palette.Ink, lineHeight = 22.sp)
    val Label = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
    val Small = TextStyle(fontSize = 13.sp, color = Palette.Muted, lineHeight = 18.sp)
    val Tiny = TextStyle(fontSize = 12.sp, color = Palette.Muted)
    val Number = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Palette.Ink)
}

@Composable
fun HealthyTheme(fontScale: Float = 1f, content: @Composable () -> Unit) {
    val colors = lightColorScheme(
        primary = Palette.Ink,
        onPrimary = Color.White,
        background = Palette.Bg,
        onBackground = Palette.Ink,
        surface = Palette.Card,
        onSurface = Palette.Ink,
        surfaceVariant = Palette.Track,
        onSurfaceVariant = Palette.Muted,
        outline = Palette.Hairline,
    )
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale * fontScale)) {
        MaterialTheme(colorScheme = colors, content = content)
    }
}
