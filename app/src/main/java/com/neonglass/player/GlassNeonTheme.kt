package com.neonglass.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val NeonCyan = Color(0xFF00F5FF)
val NeonMagenta = Color(0xFFFF00E5)
val NeonGreen = Color(0xFF00E676)
val GlassDark = Color(0xB80D111C)
val GlassBorderBrush = Brush.linearGradient(
    listOf(NeonCyan.copy(alpha = 0.78f), NeonMagenta.copy(alpha = 0.78f))
)

fun Modifier.neonGlassCard(cornerRadius: Int = 18): Modifier = this
    .clip(RoundedCornerShape(cornerRadius.dp))
    .background(
        Brush.linearGradient(
            listOf(Color(0xC4101828), Color(0xAA1A1033))
        )
    )
    .border(
        width = 1.2.dp,
        brush = GlassBorderBrush,
        shape = RoundedCornerShape(cornerRadius.dp)
    )

fun Modifier.neonGlassPill(borderColor: Color = NeonCyan): Modifier = this
    .clip(RoundedCornerShape(12.dp))
    .background(Color(0x99101828))
    .border(1.dp, borderColor.copy(alpha = 0.7f), RoundedCornerShape(12.dp))

fun parseHexColor(hex: String): Color =
    runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(Color.White)
