package com.mineclean.inpainting

import com.mineclean.settings.FillQuality
import org.opencv.core.*
import org.opencv.imgproc.Imgproc
import org.opencv.photo.Photo
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Reconstructs the world behind the controls with Telea inpainting (OpenCV) restricted to small
 * crops around each control, so cost is independent of video resolution. Mask = exact control cells
 * plus a safety margin for the bevel/shadow, never a solid rectangle fill.
 */
class ControlInpainter(private val quality: FillQuality) {

    class Plan(val crop: Rect, val rects: List<Rect>) {
        fun localMask(): Mat {
            val m = Mat.zeros(crop.height, crop.width, CvType.CV_8UC1)
            for (r in rects) {
                Imgproc.rectangle(
                    m, Point((r.x - crop.x).toDouble(), (r.y - crop.y).toDouble()),
                    Point((r.x + r.width - crop.x - 1).toDouble(), (r.y + r.height - crop.y - 1).toDouble()),
                    Scalar(255.0), -1
                )
            }
            return m
        }
    }

    private fun f4(v: Int) = v / 4 * 4
    private fun c4(v: Int) = (v + 3) / 4 * 4

    fun plan(rects: List<Rect>, fw: Int, fh: Int): List<Plan> {
        if (rects.isEmpty()) return emptyList()
        val margin = max(2, (0.012 * fh).roundToInt())
        val ctx = 12 + (0.02 * fh).roundToInt()
        val boxes = rects.map {
            val x0 = max(0, it.x - margin); val y0 = max(0, it.y - margin)
            val x1 = min(fw, it.x + it.width + margin); val y1 = min(fh, it.y + it.height + margin)
            Rect(x0, y0, x1 - x0, y1 - y0)
        }
        fun near(a: Rect, b: Rect) = a.x - ctx < b.x + b.width && b.x - ctx < a.x + a.width &&
            a.y - ctx < b.y + b.height && b.y - ctx < a.y + a.height
        val groups = ArrayList<MutableList<Rect>>()
        for (b in boxes) {
            val merged = mutableListOf(b)
            val it = groups.iterator()
            while (it.hasNext()) { val g = it.next(); if (g.any { a -> near(a, b) }) { merged.addAll(g); it.remove() } }
            groups.add(merged)
        }
        return groups.map { g ->
            val minX = g.minOf { it.x }; val minY = g.minOf { it.y }
            val maxX = g.maxOf { it.x + it.width }; val maxY = g.maxOf { it.y + it.height }
            val x0 = f4(max(0, minX - ctx)); val y0 = f4(max(0, minY - ctx))
            val x1 = min(c4(maxX + ctx), f4(fw)); val y1 = min(c4(maxY + ctx), f4(fh))
            Plan(Rect(x0, y0, x1 - x0, y1 - y0), g)
        }.filter { it.crop.width >= 8 && it.crop.height >= 8 }
    }

    /** Returns a new BGR Mat of the same size as [crop] with masked pixels reconstructed. */
    fun fillBgr(crop: Mat, mask: Mat): Mat {
        val out = Mat()
        val s = quality.scale
        if (s >= 0.999f) { Photo.inpaint(crop, mask, out, quality.radius, Photo.INPAINT_TELEA); return out }
        val sw = max(8, (crop.cols() * s).roundToInt()).toDouble()
        val sh = max(8, (crop.rows() * s).roundToInt()).toDouble()
        val small = Mat(); val sMask = Mat(); val sOut = Mat(); val up = Mat()
        Imgproc.resize(crop, small, Size(sw, sh), 0.0, 0.0, Imgproc.INTER_AREA)
        Imgproc.resize(mask, sMask, Size(sw, sh), 0.0, 0.0, Imgproc.INTER_NEAREST)
        Photo.inpaint(small, sMask, sOut, quality.radius, Photo.INPAINT_TELEA)
        Imgproc.resize(sOut, up, crop.size(), 0.0, 0.0, Imgproc.INTER_CUBIC)
        crop.copyTo(out)
        up.copyTo(out, mask)
        small.release(); sMask.release(); sOut.release(); up.release()
        return out
    }

    /** In-place on a BGR frame (used for the before/after preview). */
    fun processBgr(bgr: Mat, rects: List<Rect>) {
        for (p in plan(rects, bgr.cols(), bgr.rows())) {
            val roi = bgr.submat(p.crop)
            val mask = p.localMask()
            val src = roi.clone()
            val filled = fillBgr(src, mask)
            filled.copyTo(roi)
            src.release(); filled.release(); mask.release()
        }
    }

    /**
     * In-place on planar YUV420 (full-res Y, half-res U and V). Only masked pixels are rewritten so
     * all other pixels stay bit-exact. Crops are 4-aligned so I420 packing math is exact.
     */
    fun processYuv(y: Mat, u: Mat, v: Mat, rects: List<Rect>) {
        for (p in plan(rects, y.cols(), y.rows())) {
            val cw = p.crop.width; val ch = p.crop.height
            val uvRect = Rect(p.crop.x / 2, p.crop.y / 2, cw / 2, ch / 2)
            val yRoi = y.submat(p.crop); val uRoi = u.submat(uvRect); val vRoi = v.submat(uvRect)
            val yC = yRoi.clone()
            val uC = uRoi.clone().reshape(1, ch / 4)
            val vC = vRoi.clone().reshape(1, ch / 4)
            val stack = Mat(); Core.vconcat(arrayListOf(yC, uC, vC), stack)
            val bgr = Mat(); Imgproc.cvtColor(stack, bgr, Imgproc.COLOR_YUV2BGR_I420)
            val mask = p.localMask()
            val filled = fillBgr(bgr, mask)
            val yuv = Mat(); Imgproc.cvtColor(filled, yuv, Imgproc.COLOR_BGR2YUV_I420)
            val yN = yuv.rowRange(0, ch)
            val uN = yuv.rowRange(ch, ch + ch / 4).reshape(1, ch / 2)
            val vN = yuv.rowRange(ch + ch / 4, ch + ch / 2).reshape(1, ch / 2)
            val maskHalf = Mat()
            Imgproc.resize(mask, maskHalf, Size(cw / 2.0, ch / 2.0), 0.0, 0.0, Imgproc.INTER_NEAREST)
            yN.copyTo(yRoi, mask); uN.copyTo(uRoi, maskHalf); vN.copyTo(vRoi, maskHalf)
            listOf(yC, uC, vC, stack, bgr, mask, filled, yuv, maskHalf).forEach { it.release() }
        }
    }
}
