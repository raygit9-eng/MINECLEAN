package com.mineclean.utils

import com.mineclean.data.NormRect
import org.opencv.core.Core
import org.opencv.core.Mat

/** Maps between display orientation (what the user sees) and raw coded orientation (what the codec sees). */
object Orientation {
    fun displayToRaw(r: NormRect, rotation: Int): NormRect = when ((rotation % 360 + 360) % 360) {
        90 -> NormRect(r.t, 1f - r.r, r.b, 1f - r.l)
        180 -> NormRect(1f - r.r, 1f - r.b, 1f - r.l, 1f - r.t)
        270 -> NormRect(1f - r.b, r.l, 1f - r.t, r.r)
        else -> r
    }

    /** Returns a NEW Mat: the display-oriented image rotated back to raw orientation. */
    fun displayToRawMat(m: Mat, rotation: Int): Mat {
        val out = Mat()
        when ((rotation % 360 + 360) % 360) {
            90 -> Core.rotate(m, out, Core.ROTATE_90_COUNTERCLOCKWISE)
            180 -> Core.rotate(m, out, Core.ROTATE_180)
            270 -> Core.rotate(m, out, Core.ROTATE_90_CLOCKWISE)
            else -> m.copyTo(out)
        }
        return out
    }
}
