package com.mineclean.video

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.mineclean.data.VideoInfo
import kotlin.math.roundToInt

object VideoProbe {
    /** Reads resolution, rotation, FPS, duration, bitrate and audio presence. */
    fun read(ctx: Context, uri: Uri): VideoInfo {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(ctx, uri)
            fun i(k: Int) = r.extractMetadata(k)?.toIntOrNull() ?: 0
            val w = i(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
            val h = i(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
            val rot = i(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
            val dur = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val br = i(MediaMetadataRetriever.METADATA_KEY_BITRATE)
            val frames = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toIntOrNull()
            var fps = if (frames != null && dur > 0) frames * 1000f / dur else 0f
            var hasAudio = false
            val ex = MediaExtractor()
            try {
                ex.setDataSource(ctx, uri, null)
                for (t in 0 until ex.trackCount) {
                    val f = ex.getTrackFormat(t)
                    val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                    if (mime.startsWith("audio/")) hasAudio = true
                    if (mime.startsWith("video/") && fps <= 0f && f.containsKey(MediaFormat.KEY_FRAME_RATE))
                        fps = f.getInteger(MediaFormat.KEY_FRAME_RATE).toFloat()
                }
            } finally { ex.release() }
            if (fps <= 0f) fps = 30f
            require(w > 0 && h > 0 && dur > 0) { "Unreadable video" }
            return VideoInfo(uri, displayName(ctx, uri), w, h, rot, fps, dur, br, hasAudio)
        } finally { r.release() }
    }

    private fun displayName(ctx: Context, uri: Uri): String = try {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: "video.mp4"
    } catch (e: Exception) { "video.mp4" }
}

/** Random-access frame grabber returning display-oriented bitmaps. Thread-safe. */
class FrameSource(ctx: Context, uri: Uri) : AutoCloseable {
    private val r = MediaMetadataRetriever().apply { setDataSource(ctx, uri) }

    @Synchronized
    fun frame(timeMs: Long, maxHeight: Int, exact: Boolean): Bitmap? {
        val opt = if (exact) MediaMetadataRetriever.OPTION_CLOSEST else MediaMetadataRetriever.OPTION_CLOSEST_SYNC
        val src = r.getFrameAtTime(timeMs * 1000, opt) ?: return null
        var out = src
        if (src.height > maxHeight) {
            val w = (src.width * maxHeight.toFloat() / src.height).roundToInt()
            out = Bitmap.createScaledBitmap(src, w, maxHeight, true)
        }
        if (out.config != Bitmap.Config.ARGB_8888) out = out.copy(Bitmap.Config.ARGB_8888, true)
        return out
    }

    override fun close() { try { r.release() } catch (_: Exception) {} }
}
