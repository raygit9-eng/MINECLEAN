package com.mineclean.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mineclean.ui.MineCleanViewModel
import com.mineclean.ui.components.Ic
import com.mineclean.ui.components.IconAction
import com.mineclean.ui.theme.Mc
import java.text.DateFormat
import java.util.Date

@Composable
fun HomeScreen(vm: MineCleanViewModel, onOpenEditor: () -> Unit, onOpenSettings: () -> Unit, onOpenProcessing: () -> Unit) {
    val ctx = LocalContext.current
    val recents by vm.recents.collectAsStateWithLifecycle()
    val export by vm.export.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) { vm.openVideo(uri); onOpenEditor() }
    }
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(Mc.Cyan.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                Icon(painterResource(Ic.Eraser.res), null, tint = Mc.Cyan, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(12.dp))
            Text("MINECLEAN", fontSize = 22.sp, fontWeight = FontWeight.Black, letterSpacing = 3.sp)
            Spacer(Modifier.weight(1f))
            IconAction(Ic.Settings, "Settings", onOpenSettings)
        }
        Spacer(Modifier.height(24.dp))
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Mc.Surface)
                .border(1.dp, Mc.Outline, RoundedCornerShape(28.dp)).padding(vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            IconAction(Ic.Upload, "Import gameplay video", {
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
            }, size = 72.dp, container = Mc.Cyan.copy(alpha = 0.18f))
            Spacer(Modifier.height(12.dp))
            Text("Import a Minecraft Bedrock recording", color = Mc.Muted, fontSize = 14.sp)
        }
        if (export.active) {
            Spacer(Modifier.height(16.dp))
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Mc.Surface)
                    .border(BorderStroke(1.dp, Mc.Cyan.copy(alpha = 0.5f)), RoundedCornerShape(20.dp))
                    .padding(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Processing  ${(export.progress * 100).toInt()}%", Modifier.weight(1f))
                    IconAction(Ic.Play, "Open progress", onOpenProcessing, size = 40.dp)
                }
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(progress = { export.progress }, Modifier.fillMaxWidth(), color = Mc.Cyan, trackColor = Mc.Outline)
            }
        } else if (export.error != null) {
            Spacer(Modifier.height(16.dp))
            Text("Last export failed: ${export.error}", color = Mc.Danger, fontSize = 13.sp)
        }
        Spacer(Modifier.height(24.dp))
        Text("Recent exports", color = Mc.Muted, fontSize = 13.sp, letterSpacing = 1.sp)
        Spacer(Modifier.height(8.dp))
        if (recents.isEmpty()) Text("Nothing exported yet.", color = Mc.Muted, fontSize = 14.sp)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(recents) { p ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Mc.Surface).padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, maxLines = 1, fontWeight = FontWeight.Medium)
                        Text(
                            "${p.width}x${p.height}  ${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(p.timeMs))}",
                            color = Mc.Muted, fontSize = 12.sp
                        )
                    }
                    IconAction(Ic.Play, "Open exported video", {
                        try {
                            ctx.startActivity(
                                Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(p.outputUri), "video/mp4")
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            )
                        } catch (_: Exception) {}
                    }, size = 40.dp)
                }
            }
        }
    }
}
