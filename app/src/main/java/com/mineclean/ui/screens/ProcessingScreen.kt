package com.mineclean.ui.screens

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mineclean.export.ExportStage
import com.mineclean.ui.MineCleanViewModel
import com.mineclean.ui.components.Ic
import com.mineclean.ui.components.IconAction
import com.mineclean.ui.theme.Mc
import com.mineclean.utils.fmtEta

@Composable
fun ProcessingScreen(vm: MineCleanViewModel, onHome: () -> Unit) {
    val s by vm.export.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    Column(
        Modifier.fillMaxSize().systemBarsPadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        when {
            s.active -> {
                Box(contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(progress = { s.progress }, Modifier.size(180.dp), color = Mc.Cyan, trackColor = Mc.Outline, strokeWidth = 8.dp)
                    Text("${(s.progress * 100).toInt()}%", fontSize = 34.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(24.dp))
                Text(
                    when (s.stage) {
                        ExportStage.PREPARING -> "Preparing codecs"
                        ExportStage.PROCESSING -> "Tracking and reconstructing controls"
                        ExportStage.FINALIZING -> "Saving to Movies/MineClean"
                    }, fontSize = 16.sp
                )
                Spacer(Modifier.height(6.dp))
                Text("Remaining: ${fmtEta(s.etaMs)}", color = Mc.Muted, fontSize = 14.sp)
                Spacer(Modifier.height(32.dp))
                IconAction(Ic.Close, "Cancel processing", { vm.cancelExport() }, size = 64.dp, container = Mc.Danger.copy(alpha = 0.2f))
            }
            s.resultUri != null -> {
                Text("Done", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Mc.Cyan)
                Text("Saved in Movies/MineClean", color = Mc.Muted, modifier = Modifier.padding(top = 6.dp))
                Spacer(Modifier.height(28.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    IconAction(Ic.Play, "Open exported video", {
                        try {
                            ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(s.resultUri, "video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                        } catch (_: Exception) {}
                    }, size = 64.dp, container = Mc.Cyan.copy(alpha = 0.18f))
                    IconAction(Ic.Check, "Back to home", onHome, size = 64.dp)
                }
            }
            else -> {
                Text(if (s.cancelled) "Export cancelled" else "Export failed", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                s.error?.let { Text(it, color = Mc.Danger, modifier = Modifier.padding(top = 8.dp)) }
                Spacer(Modifier.height(24.dp))
                IconAction(Ic.Back, "Back", onHome, size = 64.dp)
            }
        }
    }
}
