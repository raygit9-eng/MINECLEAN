package com.mineclean.data

import android.net.Uri

enum class ControlType { DPAD, SHIFT, JUMP }

/** Rectangle in normalized [0,1] frame coordinates. */
data class NormRect(val l: Float, val t: Float, val r: Float, val b: Float) {
    val w get() = r - l
    val h get() = b - t
    fun contains(x: Float, y: Float) = x in l..r && y in t..b
    fun translate(dx: Float, dy: Float) = NormRect(l + dx, t + dy, r + dx, b + dy)
}

enum class DetectionSource { STATIC_ANALYSIS, PRIOR_LAYOUT, MANUAL }

data class ControlRegion(
    val type: ControlType,
    val rect: NormRect,
    val enabled: Boolean = true,
    val source: DetectionSource,
    val confidence: Float = 0f
)

/** width/height are the coded (raw) size; rotation is the container rotation hint. */
data class VideoInfo(
    val uri: Uri, val name: String, val width: Int, val height: Int, val rotation: Int,
    val fps: Float, val durationMs: Long, val bitrate: Int, val hasAudio: Boolean
) {
    val displayWidth get() = if (rotation % 180 == 0) width else height
    val displayHeight get() = if (rotation % 180 == 0) height else width
}

data class RecentProject(val name: String, val outputUri: String, val timeMs: Long, val width: Int, val height: Int)
