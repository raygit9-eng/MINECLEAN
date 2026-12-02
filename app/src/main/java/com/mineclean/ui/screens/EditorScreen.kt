package com.mineclean.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.mineclean.data.*
import com.mineclean.detection.ControlGeometry
import com.mineclean.ui.EditorUi
import com.mineclean.ui.MineCleanViewModel
import com.mineclean.ui.components.Ic
import com.mineclean.ui.components.IconAction
import com.mineclean.ui.theme.Mc
import com.mineclean.utils.fmtTime
import kotlinx.coroutines.delay

@Composable
fun EditorScreen(vm: MineCleanViewModel, onBack: () -> Unit, onExport: () -> Unit) {
    val ui by vm.editor.collectAsStateWithLifecycle()
    val info = ui.info
    if (info == null) {
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(20.dp)) {
            IconAction(Ic.Back, "Back", onBack)
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (ui.message != null) Text(ui.message!!, color = Mc.Danger) else CircularProgressIndicator(color = Mc.Cyan)
            }
        }
    } else EditorContent(vm, ui, info, onBack, onExport)
}

@OptIn(UnstableApi::class)
@Composable
private fun EditorContent(vm: MineCleanViewModel, ui: EditorUi, info: VideoInfo, onBack: () -> Unit, onExport: () -> Unit) {
    val ctx = LocalContext.current
    val player = remember(info.uri) {
        ExoPlayer.Builder(ctx).build().apply { setMediaItem(MediaItem.fromUri(info.uri)); prepare(); playWhenReady = false }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    var playing by remember { mutableStateOf(false) }
    var position by remember { mutableLongStateOf(0L) }
    LaunchedEffect(player) {
        while (true) { playing = player.isPlaying; if (playing) position = player.currentPosition; delay(150) }
    }
    val notif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.startExport(); onExport() }
    fun doExport() {
        player.pause()
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notif.launch(Manifest.permission.POST_NOTIFICATIONS) else { vm.startExport(); onExport() }
    }

    Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconAction(Ic.Back, "Back", onBack)
            Spacer(Modifier.width(12.dp))
            Text(info.name, Modifier.weight(1f), maxLines = 1, fontWeight = FontWeight.Medium)
            IconAction(Ic.Download, "Export video without controls", ::doExport,
                enabled = !ui.detecting && ui.regions.any { it.enabled }, container = Mc.Cyan.copy(alpha = 0.18f))
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "${info.displayWidth}x${info.displayHeight}  ${"%.0f".format(info.fps)} fps  ${fmtTime(info.durationMs)}" +
                if (info.hasAudio) "  audio" else "",
            color = Mc.Muted, fontSize = 12.sp
        )
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(
                Modifier.heightIn(max = 340.dp).fillMaxWidth()
                    .aspectRatio(info.displayWidth.toFloat() / info.displayHeight)
                    .clip(RoundedCornerShape(18.dp)).background(Color.Black)
            ) {
                val cmp = ui.compare
                if (cmp != null) ComparePreview(cmp.first, cmp.second)
                else {
                    AndroidView(factory = { PlayerView(it).apply { useController = false; this.player = player } }, modifier = Modifier.fillMaxSize())
                    RegionOverlay(ui.regions, ui.editMode, ui.selected, vm::select, vm::updateRect)
                }
                if (ui.detecting) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(progress = { ui.detectProgress }, color = Mc.Cyan)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Slider(
            value = position.toFloat(), valueRange = 0f..info.durationMs.toFloat(),
            onValueChange = { position = it.toLong(); player.seekTo(position) },
            onValueChangeFinished = { if (ui.compare != null) vm.buildCompare(position) },
            colors = SliderDefaults.colors(thumbColor = Mc.Cyan, activeTrackColor = Mc.Cyan, inactiveTrackColor = Mc.Outline)
        )
        Text("${fmtTime(position)} / ${fmtTime(info.durationMs)}", color = Mc.Muted, fontSize = 12.sp)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            IconAction(if (playing) Ic.Pause else Ic.Play, if (playing) "Pause" else "Play", {
                if (player.isPlaying) player.pause() else { if (ui.compare != null) vm.toggleCompare(position); player.play() }
            })
            IconAction(Ic.Scan, "Detect controls automatically", { vm.redetect() }, enabled = !ui.detecting)
            IconAction(Ic.Crop, "Adjust regions manually", { vm.setEditMode(!ui.editMode) }, selected = ui.editMode, enabled = ui.compare == null)
            IconAction(Ic.Compare, "Before and after", { player.pause(); vm.toggleCompare(position) }, selected = ui.compare != null, enabled = !ui.detecting)
        }
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            ui.regions.forEach { r ->
                val (ic, label) = when (r.type) {
                    ControlType.DPAD -> Ic.Move to "Movement D-pad"
                    ControlType.SHIFT -> Ic.ShiftKey to "Shift button"
                    ControlType.JUMP -> Ic.JumpKey to "Jump button"
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    IconAction(ic, "Toggle removal of $label", { vm.toggle(r.type) }, selected = r.enabled, size = 56.dp)
                    Text(label, fontSize = 11.sp, color = if (r.enabled) Mc.Text else Mc.Muted, modifier = Modifier.padding(top = 4.dp))
                    Text(
                        when (r.source) {
                            DetectionSource.STATIC_ANALYSIS -> "detected"
                            DetectionSource.PRIOR_LAYOUT -> "default layout"
                            DetectionSource.MANUAL -> "manual"
                        }, fontSize = 10.sp, color = Mc.Muted
                    )
                }
            }
        }
        ui.message?.let { Text(it, color = Mc.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp)) }
    }
}

@Composable
private fun ComparePreview(before: Bitmap, after: Bitmap) {
    var split by remember { mutableFloatStateOf(0.5f) }
    Canvas(
        Modifier.fillMaxSize().pointerInput(Unit) {
            detectHorizontalDragGestures { change, _ -> split = (change.position.x / size.width).coerceIn(0f, 1f) }
        }
    ) {
        val dst = IntSize(size.width.toInt(), size.height.toInt())
        drawImage(after.asImageBitmap(), dstSize = dst)
        clipRect(0f, 0f, size.width * split, size.height) { drawImage(before.asImageBitmap(), dstSize = dst) }
        drawLine(Mc.Cyan, Offset(size.width * split, 0f), Offset(size.width * split, size.height), 3.dp.toPx())
    }
}

@Composable
private fun RegionOverlay(
    regions: List<ControlRegion>, editMode: Boolean, selected: ControlType?,
    onSelect: (ControlType?) -> Unit, onChange: (ControlType, NormRect) -> Unit
) {
    val cur by rememberUpdatedState(regions)
    var active by remember { mutableStateOf<ControlType?>(null) }
    var resizing by remember { mutableStateOf(false) }
    Canvas(
        Modifier.fillMaxSize().pointerInput(editMode) {
            if (!editMode) return@pointerInput
            detectDragGestures(
                onDragStart = { p ->
                    val w = size.width.toFloat(); val h = size.height.toFloat()
                    val hit = cur.filter { it.enabled && it.rect.contains(p.x / w, p.y / h) }.minByOrNull { it.rect.w * it.rect.h }
                    active = hit?.type; onSelect(hit?.type)
                    resizing = hit != null && p.x / w > hit.rect.r - 28.dp.toPx() / w && p.y / h > hit.rect.b - 28.dp.toPx() / h
                },
                onDragEnd = { active = null }, onDragCancel = { active = null }
            ) { change, drag ->
                change.consume()
                val a = active ?: return@detectDragGestures
                val r = cur.first { it.type == a }.rect
                val dx = drag.x / size.width; val dy = drag.y / size.height
                onChange(a, if (resizing) NormRect(r.l, r.t, (r.r + dx).coerceAtLeast(r.l + 0.02f), (r.b + dy).coerceAtLeast(r.t + 0.02f)) else r.translate(dx, dy))
            }
        }
    ) {
        val w = size.width.toInt(); val h = size.height.toInt()
        for (reg in regions) {
            val c = if (reg.enabled) Mc.Cyan else Mc.Muted.copy(alpha = 0.5f)
            for (r in ControlGeometry.rects(reg, w, h)) {
                drawRect(c.copy(alpha = 0.22f), Offset(r.x.toFloat(), r.y.toFloat()), Size(r.width.toFloat(), r.height.toFloat()))
            }
            val b = reg.rect
            val sel = editMode && selected == reg.type
            drawRect(c, Offset(b.l * w, b.t * h), Size(b.w * w, b.h * h), style = Stroke((if (sel) 3.dp else 1.5.dp).toPx()))
            if (sel) drawRect(c, Offset(b.r * w - 12.dp.toPx(), b.b * h - 12.dp.toPx()), Size(12.dp.toPx(), 12.dp.toPx()))
        }
    }
}
