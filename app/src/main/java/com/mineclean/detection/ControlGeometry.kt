package com.mineclean.detection

import com.mineclean.data.ControlRegion
import com.mineclean.data.ControlType
import com.mineclean.data.NormRect
import org.opencv.core.Rect
import kotlin.math.roundToInt

object ControlGeometry {
    fun rects(region: ControlRegion, w: Int, h: Int, dx: Float = 0f, dy: Float = 0f) =
        rectsOf(region.type, region.rect, w, h, dx, dy)

    /**
     * Pixel rectangles to erase. The D-pad region is the 3x3 bounding box; only its four arm
     * cells are erased (corners show real world and must stay untouched). SHIFT/JUMP are single boxes.
     */
    fun rectsOf(type: ControlType, r: NormRect, w: Int, h: Int, dx: Float, dy: Float): List<Rect> {
        val x0 = (r.l * w + dx).roundToInt().coerceIn(0, w)
        val y0 = (r.t * h + dy).roundToInt().coerceIn(0, h)
        val x1 = (r.r * w + dx).roundToInt().coerceIn(0, w)
        val y1 = (r.b * h + dy).roundToInt().coerceIn(0, h)
        if (x1 - x0 < 3 || y1 - y0 < 3) return emptyList()
        if (type != ControlType.DPAD) return listOf(Rect(x0, y0, x1 - x0, y1 - y0))
        val cw = (x1 - x0) / 3f
        val ch = (y1 - y0) / 3f
        return listOf(1 to 0, 0 to 1, 2 to 1, 1 to 2).map { (cx, cy) ->
            val a = (x0 + cx * cw).roundToInt(); val b = (y0 + cy * ch).roundToInt()
            val c = (x0 + (cx + 1) * cw).roundToInt(); val d = (y0 + (cy + 1) * ch).roundToInt()
            Rect(a, b, c - a, d - b)
        }
    }

    fun centerCell(r: NormRect) = NormRect(r.l + r.w / 3, r.t + r.h / 3, r.l + 2 * r.w / 3, r.t + 2 * r.h / 3)

    /** Default layout measured on a 1612x720 Bedrock Mobile recording; scales with frame height. */
    fun priorLayout(dispW: Int, dispH: Int): Map<ControlType, NormRect> {
        val s = dispH / 720f
        val dpad = NormRect(10f * s / dispW, 322f / 720f, 388f * s / dispW, 700f / 720f)
        val jump = NormRect((dispW - 217f * s) / dispW, 482f / 720f, (dispW - 102f * s) / dispW, 598f / 720f)
        return mapOf(ControlType.DPAD to dpad, ControlType.SHIFT to centerCell(dpad), ControlType.JUMP to jump)
    }
}
