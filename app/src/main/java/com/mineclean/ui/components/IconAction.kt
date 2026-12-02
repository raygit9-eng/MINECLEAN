package com.mineclean.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mineclean.R
import com.mineclean.ui.theme.Mc

/** Lucide vector icons (generated as VectorDrawables). No emojis, no text glyphs. */
enum class Ic(@DrawableRes val res: Int) {
    Eraser(R.drawable.ic_eraser), Upload(R.drawable.ic_upload), Download(R.drawable.ic_download),
    Settings(R.drawable.ic_settings), Back(R.drawable.ic_arrow_left), Close(R.drawable.ic_x),
    Play(R.drawable.ic_play), Pause(R.drawable.ic_pause), Scan(R.drawable.ic_scan),
    Crop(R.drawable.ic_crop), Compare(R.drawable.ic_compare), Move(R.drawable.ic_move),
    ShiftKey(R.drawable.ic_shift_key), JumpKey(R.drawable.ic_jump_key), Check(R.drawable.ic_check)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IconAction(
    icon: Ic, description: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, selected: Boolean = false, size: Dp = 48.dp, container: Color? = null
) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(description) } },
        state = rememberTooltipState()
    ) {
        Box(
            modifier.size(size).clip(RoundedCornerShape(14.dp))
                .background(container ?: if (selected) Mc.Cyan.copy(alpha = 0.18f) else Mc.SurfaceHi)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painterResource(icon.res), contentDescription = description,
                tint = when { !enabled -> Mc.Muted.copy(alpha = 0.4f); selected -> Mc.Cyan; else -> Mc.Text },
                modifier = Modifier.size(size * 0.5f)
            )
        }
    }
}
