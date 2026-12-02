package com.mineclean.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

object Mc {
    val Bg = Color(0xFF0B0D10)
    val Surface = Color(0xFF14181D)
    val SurfaceHi = Color(0xFF1B2027)
    val Outline = Color(0xFF2A313A)
    val Cyan = Color(0xFF22D3EE)
    val Muted = Color(0xFF8A94A3)
    val Text = Color(0xFFE6EAF0)
    val Danger = Color(0xFFFF6B6B)
}

@Composable
fun MineCleanTheme(amoled: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Mc.Cyan, onPrimary = Color(0xFF00262D),
            background = if (amoled) Color.Black else Mc.Bg, onBackground = Mc.Text,
            surface = Mc.Surface, onSurface = Mc.Text,
            surfaceVariant = Mc.SurfaceHi, onSurfaceVariant = Mc.Muted,
            outline = Mc.Outline, error = Mc.Danger
        ),
        typography = Typography(),
        shapes = Shapes(small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(24.dp)),
        content = content
    )
}
