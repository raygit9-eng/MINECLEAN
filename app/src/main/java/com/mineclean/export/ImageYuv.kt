package com.mineclean.export

import android.media.Image
import org.opencv.core.Mat

/** Copies between MediaCodec flexible-YUV420 Images and planar OpenCV Mats (Y, U, V). */
object ImageYuv {
    fun read(img: Image, y: Mat, u: Mat, v: Mat) {
        readPlane(img.planes[0], y)
        readPlane(img.planes[1], u)
        readPlane(img.planes[2], v)
    }

    fun write(img: Image, y: Mat, u: Mat, v: Mat) {
        writePlane(img.planes[0], y)
        writePlane(img.planes[1], u)
        writePlane(img.planes[2], v)
    }

    private fun readPlane(p: Image.Plane, dst: Mat) {
        val w = dst.cols(); val h = dst.rows()
        val tmp = ByteArray(w * h)
        val b = p.buffer; val rs = p.rowStride; val ps = p.pixelStride
        b.rewind()
        if (ps == 1) {
            if (rs == w) b.get(tmp, 0, w * h)
            else for (r in 0 until h) { b.position(r * rs); b.get(tmp, r * w, w) }
        } else {
            val row = ByteArray(rs)
            for (r in 0 until h) {
                b.position(r * rs)
                b.get(row, 0, minOf(rs, b.remaining()))
                for (c in 0 until w) tmp[r * w + c] = row[c * ps]
            }
        }
        dst.put(0, 0, tmp)
    }

    private fun writePlane(p: Image.Plane, src: Mat) {
        val w = src.cols(); val h = src.rows()
        val tmp = ByteArray(w * h)
        src.get(0, 0, tmp)
        val b = p.buffer; val rs = p.rowStride; val ps = p.pixelStride
        b.rewind()
        if (ps == 1) {
            if (rs == w) b.put(tmp, 0, w * h)
            else for (r in 0 until h) { b.position(r * rs); b.put(tmp, r * w, w) }
        } else {
            for (r in 0 until h) for (c in 0 until w) b.put(r * rs + c * ps, tmp[r * w + c])
        }
    }
}
