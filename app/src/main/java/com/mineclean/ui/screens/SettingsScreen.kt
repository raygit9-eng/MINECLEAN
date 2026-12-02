package com.mineclean.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mineclean.settings.*
import com.mineclean.ui.MineCleanViewModel
import com.mineclean.ui.components.Ic
import com.mineclean.ui.components.IconAction
import com.mineclean.ui.theme.Mc

@Composable
private fun StepSetting(title: String, labels: List<String>, index: Int, onChange: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row {
            Text(title, Modifier.weight(1f), fontWeight = FontWeight.Medium)
            Text(labels[index], color = Mc.Cyan, fontSize = 14.sp)
        }
        Slider(
            value = index.toFloat(), onValueChange = { onChange(it.toInt().coerceIn(0, labels.lastIndex)) },
            valueRange = 0f..labels.lastIndex.toFloat(), steps = (labels.size - 2).coerceAtLeast(0),
            colors = SliderDefaults.colors(thumbColor = Mc.Cyan, activeTrackColor = Mc.Cyan, inactiveTrackColor = Mc.Outline)
        )
    }
}

@Composable
fun SettingsScreen(vm: MineCleanViewModel, onBack: () -> Unit) {
    val s by vm.settings.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(20.dp).verticalScroll(rememberScrollState())) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconAction(Ic.Back, "Back", onBack)
            Spacer(Modifier.width(12.dp))
            Text("Settings", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(16.dp))
        val q = OutputQuality.values(); val r = OutputResolution.values(); val f = ExportFps.values()
        val fq = FillQuality.values(); val th = ThemeMode.values()
        StepSetting("Output quality", q.map { it.label }, s.quality.ordinal) { i -> vm.updateSettings { it.copy(quality = q[i]) } }
        StepSetting("Output resolution", r.map { it.label }, s.resolution.ordinal) { i -> vm.updateSettings { it.copy(resolution = r[i]) } }
        StepSetting("Export FPS", f.map { it.label }, s.fps.ordinal) { i -> vm.updateSettings { it.copy(fps = f[i]) } }
        StepSetting("Reconstruction quality", fq.map { it.label }, s.fill.ordinal) { i -> vm.updateSettings { it.copy(fill = fq[i]) } }
        StepSetting("Tracking interval (frames)", listOf("1", "2", "3", "4"), s.trackingStride - 1) { i -> vm.updateSettings { it.copy(trackingStride = i + 1) } }
        StepSetting("Theme", th.map { it.label }, s.theme.ordinal) { i -> vm.updateSettings { it.copy(theme = th[i]) } }
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Hardware acceleration", fontWeight = FontWeight.Medium)
                Text("Hardware H.264 encoder when available", color = Mc.Muted, fontSize = 12.sp)
            }
            Switch(
                checked = s.hardware, onCheckedChange = { c -> vm.updateSettings { it.copy(hardware = c) } },
                colors = SwitchDefaults.colors(checkedTrackColor = Mc.Cyan, checkedThumbColor = Mc.Bg)
            )
        }
        Spacer(Modifier.height(12.dp))
        Text("Defaults keep the original resolution, FPS and bitrate.", color = Mc.Muted, fontSize = 12.sp)
    }
}
