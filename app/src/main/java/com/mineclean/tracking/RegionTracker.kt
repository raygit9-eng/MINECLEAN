package com.mineclean.tracking

import com.mineclean.data.NormRect
import org.opencv.core.*
import org.opencv.imgproc.Imgproc
import java.io.Closeable
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Per-control temporal tracker. The template is the gradient-magnitude of the control taken from the
 * temporal MEAN image (which averages the moving world away and keeps the static button sharp).
 * Each frame, the template is matched in a small window around the expected position at analysis
 * scale; the offset is dead-banded and exponentially smoothed so masks never flicker. If the match is
 * weak (pressed button, notification overlay...), the previous offset is held.
 */
class RegionTracker(reference: Mat, private val base: NormRect) : Closeable {
    private val refH = reference.rows()
    private val refW = reference.cols()
    private var tpl: Mat? = null
    var offX = 0f; private set
    var offY = 0f; private set

    init {
        val l = (base.l * refW).roundToInt().coerceIn(0, refW - 2)
        val t = (base.t * refH).roundToInt().coerceIn(0, refH - 2)
        val r = (base.r * refW).roundToInt().coerceIn(l + 1, refW)
        val b = (base.b * refH).roundToInt().coerceIn(t + 1, refH)
        if (r - l >= 12 && b - t >= 12) tpl = gradient(reference.submat(Rect(l, t, r - l, b - t)))
    }

    /** [y] is the full-resolution luma plane in raw orientation. */
    fun update(y: Mat) {
        val t = tpl ?: return
        val fw = y.cols(); val fh = y.rows()
        val f = refH.toDouble() / fh
        val pad = (0.05 * fh).roundToInt()
        val bx = (base.l * fw).roundToInt(); val by = (base.t * fh).roundToInt()
        val bw = (base.w * fw).roundToInt(); val bh = (base.h * fh).roundToInt()
        val wx = bx - pad; val wy = by - pad; val ww = bw + 2 * pad; val wh = bh + 2 * pad
        if (wx < 0 || wy < 0 || wx + ww > fw || wy + wh > fh) return
        val small = Mat()
        Imgproc.resize(y.submat(Rect(wx, wy, ww, wh)), small, Size(), f, f, Imgproc.INTER_AREA)
        if (small.cols() < t.cols() || small.rows() < t.rows()) { small.release(); return }
        val g = gradient(small)
        val res = Mat()
        Imgproc.matchTemplate(g, t, res, Imgproc.TM_CCOEFF_NORMED)
        val mm = Core.minMaxLoc(res)
        if (!mm.maxVal.isNaN() && mm.maxVal > 0.45) {
            var dx = mm.maxLoc.x - pad * f
            var dy = mm.maxLoc.y - pad * f
            if (abs(dx) <= 1.0) dx = 0.0
            if (abs(dy) <= 1.0) dy = 0.0
            offX = 0.6f * offX + 0.4f * (dx / f).toFloat()
            offY = 0.6f * offY + 0.4f * (dy / f).toFloat()
        }
        small.release(); g.release(); res.release()
    }

    private fun gradient(src: Mat): Mat {
        val f = Mat(); src.convertTo(f, CvType.CV_32F)
        val gx = Mat(); val gy = Mat()
        Imgproc.Sobel(f, gx, CvType.CV_32F, 1, 0, 3)
        Imgproc.Sobel(f, gy, CvType.CV_32F, 0, 1, 3)
        val mag = Mat(); Core.magnitude(gx, gy, mag)
        f.release(); gx.release(); gy.release()
        return mag
    }

    override fun close() { tpl?.release(); tpl = null }
}
