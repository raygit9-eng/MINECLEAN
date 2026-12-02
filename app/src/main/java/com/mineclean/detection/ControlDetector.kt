package com.mineclean.detection

import com.mineclean.data.*
import com.mineclean.video.FrameSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.opencv.android.Utils
import org.opencv.core.*
import org.opencv.imgproc.Imgproc
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

class DetectionResult(val regions: List<ControlRegion>, val reference: Mat?)

/**
 * Detects Bedrock Mobile touch controls by temporal-stability analysis: sample frames across the
 * video, compute per-pixel standard deviation, and look (inside search windows where each control
 * lives) for compact static blobs with the right size, aspect ratio and shape. The D-pad must show
 * the cross layout (corner cells of its 3x3 box are NOT static). Falls back to a prior layout.
 */
class ControlDetector(private val frames: FrameSource) {
    companion object { const val ANALYSIS_H = 360 }

    suspend fun detect(info: VideoInfo, samples: Int = 24, onProgress: (Float) -> Unit = {}): DetectionResult =
        withContext(Dispatchers.Default) {
            val ah = ANALYSIS_H
            val aw = (ah.toFloat() * info.displayWidth / info.displayHeight).roundToInt()
            val sum = Mat.zeros(ah, aw, CvType.CV_32F)
            val sumSq = Mat.zeros(ah, aw, CvType.CV_32F)
            val rgba = Mat(); val gray = Mat()
            var n = 0
            for (i in 0 until samples) {
                ensureActive()
                val t = (info.durationMs * (i + 0.5) / samples).toLong()
                val bmp = frames.frame(t, ah, false)
                if (bmp != null) {
                    Utils.bitmapToMat(bmp, rgba)
                    Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
                    if (gray.cols() != aw || gray.rows() != ah) Imgproc.resize(gray, gray, Size(aw.toDouble(), ah.toDouble()))
                    Imgproc.accumulate(gray, sum)
                    Imgproc.accumulateSquare(gray, sumSq)
                    n++
                    bmp.recycle()
                }
                onProgress((i + 1f) / samples)
            }
            rgba.release(); gray.release()
            val prior = ControlGeometry.priorLayout(info.displayWidth, info.displayHeight)
            fun priorRegions() = listOf(
                ControlRegion(ControlType.DPAD, prior[ControlType.DPAD]!!, true, DetectionSource.PRIOR_LAYOUT),
                ControlRegion(ControlType.SHIFT, prior[ControlType.SHIFT]!!, true, DetectionSource.PRIOR_LAYOUT),
                ControlRegion(ControlType.JUMP, prior[ControlType.JUMP]!!, true, DetectionSource.PRIOR_LAYOUT)
            )
            if (n < 6) { sum.release(); sumSq.release(); return@withContext DetectionResult(priorRegions(), null) }

            val mean = Mat(); Core.divide(sum, Scalar.all(n.toDouble()), mean)
            val ex2 = Mat(); Core.divide(sumSq, Scalar.all(n.toDouble()), ex2)
            val m2 = Mat(); Core.multiply(mean, mean, m2)
            val variance = Mat(); Core.subtract(ex2, m2, variance)
            Core.max(variance, Scalar.all(0.0), variance)
            val std = Mat(); Core.sqrt(variance, std)
            val meanU8 = Mat(); mean.convertTo(meanU8, CvType.CV_8U)
            listOf(sum, sumSq, mean, ex2, m2, variance).forEach { it.release() }

            val dpadBox = findDpad(std, aw, ah)
            val jumpBox = findJump(std, aw, ah)
            std.release()

            val out = ArrayList<ControlRegion>()
            if (dpadBox != null) {
                out += ControlRegion(ControlType.DPAD, dpadBox.first, true, DetectionSource.STATIC_ANALYSIS, dpadBox.second)
                out += ControlRegion(ControlType.SHIFT, ControlGeometry.centerCell(dpadBox.first), true, DetectionSource.STATIC_ANALYSIS, dpadBox.second)
            } else {
                out += ControlRegion(ControlType.DPAD, prior[ControlType.DPAD]!!, true, DetectionSource.PRIOR_LAYOUT)
                out += ControlRegion(ControlType.SHIFT, prior[ControlType.SHIFT]!!, true, DetectionSource.PRIOR_LAYOUT)
            }
            out += if (jumpBox != null) ControlRegion(ControlType.JUMP, jumpBox.first, true, DetectionSource.STATIC_ANALYSIS, jumpBox.second)
            else ControlRegion(ControlType.JUMP, prior[ControlType.JUMP]!!, true, DetectionSource.PRIOR_LAYOUT)
            DetectionResult(out, meanU8)
        }

    private class Cand(val rect: Rect, val area: Int)

    private fun staticBlobs(std: Mat, roi: Rect, ah: Int): Pair<Mat, List<Cand>> {
        val sub = std.submat(roi)
        val thr = (Core.mean(sub).`val`[0] * 0.5).coerceIn(3.0, 14.0)
        val bin = Mat(); Imgproc.threshold(sub, bin, thr, 255.0, Imgproc.THRESH_BINARY_INV)
        val bin8 = Mat(); bin.convertTo(bin8, CvType.CV_8U); bin.release()
        val kc = max(3, (ah * 0.02).roundToInt())
        val k1 = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(kc.toDouble(), kc.toDouble()))
        Imgproc.morphologyEx(bin8, bin8, Imgproc.MORPH_CLOSE, k1)
        val k2 = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0))
        Imgproc.morphologyEx(bin8, bin8, Imgproc.MORPH_OPEN, k2)
        val labels = Mat(); val stats = Mat(); val cent = Mat()
        val cnt = Imgproc.connectedComponentsWithStats(bin8, labels, stats, cent)
        val list = ArrayList<Cand>()
        for (i in 1 until cnt) {
            val x = stats.get(i, Imgproc.CC_STAT_LEFT)[0].toInt()
            val y = stats.get(i, Imgproc.CC_STAT_TOP)[0].toInt()
            val w = stats.get(i, Imgproc.CC_STAT_WIDTH)[0].toInt()
            val h = stats.get(i, Imgproc.CC_STAT_HEIGHT)[0].toInt()
            val a = stats.get(i, Imgproc.CC_STAT_AREA)[0].toInt()
            list += Cand(Rect(x, y, w, h), a)
        }
        labels.release(); stats.release(); cent.release()
        return bin8 to list
    }

    /** Returns normalized rect + confidence, or null. */
    private fun findDpad(std: Mat, aw: Int, ah: Int): Pair<NormRect, Float>? {
        val roi = Rect(0, (ah * 0.30).toInt(), (aw * 0.30).toInt(), ah - (ah * 0.30).toInt())
        val (bin, cands) = staticBlobs(std, roi, ah)
        try {
            var best: Cand? = null; var bestConf = 0f
            for (c in cands) {
                val w = c.rect.width.toFloat(); val h = c.rect.height.toFloat()
                if (h < 0.30f * ah || h > 0.80f * ah || w < 0.30f * ah || w > 0.80f * ah) continue
                if (w / h < 0.75f || w / h > 1.35f) continue
                val fill = c.area / (w * h)
                if (fill < 0.45f) continue
                // cross check: corner cells of the 3x3 box must mostly be non-static
                val cw = c.rect.width / 3; val ch = c.rect.height / 3
                if (cw < 2 || ch < 2) continue
                var corner = 0f
                for ((cx, cy) in listOf(0 to 0, 2 to 0, 0 to 2, 2 to 2)) {
                    val cell = bin.submat(Rect(c.rect.x + cx * cw, c.rect.y + cy * ch, cw, ch))
                    corner += Core.countNonZero(cell).toFloat() / (cw * ch)
                }
                corner /= 4f
                if (corner > 0.45f) continue
                if (best == null || c.area > best.area) { best = c; bestConf = (1f - corner).coerceIn(0f, 1f) * fill.coerceAtMost(1f) }
            }
            val b = best ?: return null
            return NormRect(
                (roi.x + b.rect.x).toFloat() / aw, (roi.y + b.rect.y).toFloat() / ah,
                (roi.x + b.rect.x + b.rect.width).toFloat() / aw, (roi.y + b.rect.y + b.rect.height).toFloat() / ah
            ) to bestConf
        } finally { bin.release() }
    }

    private fun findJump(std: Mat, aw: Int, ah: Int): Pair<NormRect, Float>? {
        val x0 = (aw * 0.72).toInt(); val y0 = (ah * 0.35).toInt()
        val roi = Rect(x0, y0, aw - x0, (ah * 0.60).toInt())
        val (bin, cands) = staticBlobs(std, roi, ah)
        try {
            var best: Cand? = null; var conf = 0f
            for (c in cands) {
                val w = c.rect.width.toFloat(); val h = c.rect.height.toFloat()
                if (h < 0.10f * ah || h > 0.38f * ah || w < 0.10f * ah || w > 0.38f * ah) continue
                if (abs(w / h - 1f) > 0.43f) continue
                val fill = c.area / (w * h)
                if (fill < 0.55f) continue
                if (best == null || c.area > best.area) { best = c; conf = fill.coerceAtMost(1f) }
            }
            val b = best ?: return null
            return NormRect(
                (roi.x + b.rect.x).toFloat() / aw, (roi.y + b.rect.y).toFloat() / ah,
                (roi.x + b.rect.x + b.rect.width).toFloat() / aw, (roi.y + b.rect.y + b.rect.height).toFloat() / ah
            ) to conf
        } finally { bin.release() }
    }
}
