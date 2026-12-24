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
val GlassDark = Color(0x990D111C)

fun Modifier.neonGlassCard(cornerRadius: Int = 20): Modifier = this
    .clip(RoundedCornerShape(cornerRadius.dp))
    .background(
        Brush.linearGradient(
            listOf(Color(0xB3101828), Color(0x881A1033))
        )
    )
    .border(
        width = 1.2.dp,
        brush = Brush.linearGradient(listOf(NeonCyan.copy(alpha = 0.7f), NeonMagenta.copy(alpha = 0.7f))),
        shape = RoundedCornerShape(cornerRadius.dp)
    )
