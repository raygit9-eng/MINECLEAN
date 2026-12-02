package com.mineclean.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mineclean.data.*
import com.mineclean.detection.ControlDetector
import com.mineclean.detection.ControlGeometry
import com.mineclean.export.ExportCoordinator
import com.mineclean.export.ExportRequest
import com.mineclean.inpainting.ControlInpainter
import com.mineclean.settings.AppSettings
import com.mineclean.settings.SettingsRepository
import com.mineclean.video.FrameSource
import com.mineclean.video.VideoProbe
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc

data class EditorUi(
    val info: VideoInfo? = null,
    val regions: List<ControlRegion> = emptyList(),
    val detecting: Boolean = false,
    val detectProgress: Float = 0f,
    val message: String? = null,
    val compare: Pair<Bitmap, Bitmap>? = null,
    val selected: ControlType? = null,
    val editMode: Boolean = false
)

class MineCleanViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx = app.applicationContext
    private val settingsRepo = SettingsRepository(ctx)
    val settings: StateFlow<AppSettings> = settingsRepo.flow.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())
    private val recentStore = RecentStore(ctx)
    val recents = MutableStateFlow(recentStore.load())
    val export = ExportCoordinator.state
    val editor = MutableStateFlow(EditorUi())

    private var frames: FrameSource? = null
    private var reference: Mat? = null
    private var detectJob: Job? = null

    init {
        viewModelScope.launch {
            export.map { it.resultUri }.distinctUntilChanged().collect { if (it != null) recents.value = recentStore.load() }
        }
    }

    fun updateSettings(block: (AppSettings) -> AppSettings) { viewModelScope.launch { settingsRepo.update(block) } }

    fun openVideo(uri: Uri) {
        detectJob?.cancel()
        editor.value = EditorUi(detecting = true)
        detectJob = viewModelScope.launch {
            try {
                val info = withContext(Dispatchers.IO) { VideoProbe.read(ctx, uri) }
                frames?.close()
                frames = withContext(Dispatchers.IO) { FrameSource(ctx, uri) }
                val prior = ControlGeometry.priorLayout(info.displayWidth, info.displayHeight)
                editor.value = EditorUi(
                    info = info, detecting = true,
                    regions = ControlType.values().map { ControlRegion(it, prior[it]!!, true, DetectionSource.PRIOR_LAYOUT) }
                )
                runDetection(info)
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) { editor.value = EditorUi(message = "Cannot read this video: ${e.message}") }
        }
    }

    fun redetect() {
        val info = editor.value.info ?: return
        detectJob?.cancel()
        detectJob = viewModelScope.launch {
            editor.update { it.copy(detecting = true, detectProgress = 0f, compare = null) }
            runDetection(info)
        }
    }

    private suspend fun runDetection(info: VideoInfo) {
        val fs = frames ?: return
        val res = ControlDetector(fs).detect(info) { p -> editor.update { it.copy(detectProgress = p) } }
        reference?.release(); reference = res.reference
        val fallback = res.regions.filter { it.source == DetectionSource.PRIOR_LAYOUT }.map { it.type }
        val msg = if (fallback.isEmpty()) "All controls detected from the footage."
        else "Used the default layout for: " + fallback.joinToString { it.name.lowercase() } + ". Check the overlay and adjust manually."
        editor.update { it.copy(regions = res.regions, detecting = false, message = msg) }
    }

    fun toggle(type: ControlType) = editor.update { s ->
        s.copy(regions = s.regions.map { if (it.type == type) it.copy(enabled = !it.enabled) else it }, compare = null)
    }

    fun setEditMode(on: Boolean) = editor.update { it.copy(editMode = on) }
    fun select(type: ControlType?) = editor.update { it.copy(selected = type) }

    fun updateRect(type: ControlType, rect: NormRect) = editor.update { s ->
        s.copy(regions = s.regions.map { if (it.type == type) it.copy(rect = rect, source = DetectionSource.MANUAL) else it })
    }

    fun toggleCompare(positionMs: Long) {
        if (editor.value.compare != null) { editor.update { it.copy(compare = null) }; return }
        buildCompare(positionMs)
    }

    fun buildCompare(positionMs: Long) {
        val fs = frames ?: return
        val regions = editor.value.regions.filter { it.enabled }
        val quality = settings.value.fill
        viewModelScope.launch {
            val pair = withContext(Dispatchers.Default) {
                val before = fs.frame(positionMs, 720, true) ?: return@withContext null
                val after = Bitmap.createBitmap(before.width, before.height, Bitmap.Config.ARGB_8888)
                val rgba = Mat(); val bgr = Mat()
                Utils.bitmapToMat(before, rgba)
                Imgproc.cvtColor(rgba, bgr, Imgproc.COLOR_RGBA2BGR)
                val rects = regions.flatMap { ControlGeometry.rects(it, before.width, before.height) }
                ControlInpainter(quality).processBgr(bgr, rects)
                Imgproc.cvtColor(bgr, rgba, Imgproc.COLOR_BGR2RGBA)
                Utils.matToBitmap(rgba, after)
                rgba.release(); bgr.release()
                before to after
            }
            editor.update { it.copy(compare = pair) }
        }
    }

    fun startExport() {
        val s = editor.value
        val info = s.info ?: return
        val regions = s.regions.filter { it.enabled }
        if (regions.isEmpty() || ExportCoordinator.state.value.active) return
        ExportCoordinator.start(ctx, ExportRequest(info, regions, reference?.clone(), settings.value))
    }

    fun cancelExport() = ExportCoordinator.cancel()

    override fun onCleared() { frames?.close(); reference?.release() }
}
