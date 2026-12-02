package com.mineclean.export

import android.content.ContentValues
import android.content.Context
import android.media.*
import android.net.Uri
import android.os.Environment
import android.os.SystemClock
import android.provider.MediaStore
import com.mineclean.data.ControlRegion
import com.mineclean.data.ControlType
import com.mineclean.data.NormRect
import com.mineclean.data.VideoInfo
import com.mineclean.detection.ControlGeometry
import com.mineclean.inpainting.ControlInpainter
import com.mineclean.settings.AppSettings
import com.mineclean.tracking.RegionTracker
import com.mineclean.utils.Orientation
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Rect
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import java.io.Closeable
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class ExportCancelled : RuntimeException("Export cancelled")
enum class ExportStage { PREPARING, PROCESSING, FINALIZING }
data class ExportProgress(val stage: ExportStage, val fraction: Float, val etaMs: Long?)

/** [reference] is the display-oriented temporal-mean image; the exporter releases it. */
class ExportRequest(val info: VideoInfo, val regions: List<ControlRegion>, val reference: Mat?, val settings: AppSettings) {
    fun release() { reference?.release() }
}

/**
 * Chunk-free streaming pipeline (constant memory): MediaExtractor -> MediaCodec decoder (YUV420 Image)
 * -> track + inpaint control regions on the YUV planes -> optional scale / fps cap -> MediaCodec H.264
 * encoder -> MediaMuxer. Audio is copied untouched (no re-encode) and interleaved by timestamp.
 * Blocking: call from a background thread.
 */
class VideoExporter(private val ctx: Context) {

    fun export(req: ExportRequest, onProgress: (ExportProgress) -> Unit, cancelled: () -> Boolean): Uri {
        val tmp = File(ctx.cacheDir, "mc_${System.currentTimeMillis()}.mp4")
        try {
            Run(req, tmp, onProgress, cancelled).use { it.run() }
            onProgress(ExportProgress(ExportStage.FINALIZING, 1f, null))
            return publish(tmp, req.info.name)
        } finally { tmp.delete() }
    }

    private fun publish(file: File, srcName: String): Uri {
        val base = srcName.substringBeforeLast('.', srcName)
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "${base}_clean_${System.currentTimeMillis() / 1000}.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/MineClean")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val resolver = ctx.contentResolver
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("Cannot create output file")
        resolver.openOutputStream(uri)!!.use { o -> file.inputStream().use { it.copyTo(o) } }
        values.clear(); values.put(MediaStore.Video.Media.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        return uri
    }

    private inner class Run(
        val req: ExportRequest, val outFile: File,
        val onProgress: (ExportProgress) -> Unit, val cancelled: () -> Boolean
    ) : Closeable {
        val info = req.info
        val st = req.settings
        val rawRegions: List<Pair<ControlType, NormRect>> =
            req.regions.filter { it.enabled }.map { it.type to Orientation.displayToRaw(it.rect, info.rotation) }
        var extractor: MediaExtractor? = null
        var audioEx: MediaExtractor? = null
        var decoder: MediaCodec? = null
        var encoder: MediaCodec? = null
        var muxer: MediaMuxer? = null
        val trackers = ArrayList<RegionTracker>()
        val mats = ArrayList<Mat>()
        val inpainter = ControlInpainter(st.fill)
        var muxStarted = false; var vOut = -1; var aOut = -1
        var audioFormat: MediaFormat? = null
        var encDone = false
        val encInfo = MediaCodec.BufferInfo()
        val aInfo = MediaCodec.BufferInfo()
        val aBuf: ByteBuffer = ByteBuffer.allocate(1 shl 20)
        var srcW = 0; var srcH = 0; var outW = 0; var outH = 0

        fun check() { if (cancelled()) throw ExportCancelled() }

        fun run() {
            require(rawRegions.isNotEmpty()) { "No controls selected" }
            onProgress(ExportProgress(ExportStage.PREPARING, 0f, null))
            val ex = MediaExtractor().also { extractor = it; it.setDataSource(ctx, info.uri, null) }
            var vTrack = -1; var aTrack = -1
            for (i in 0 until ex.trackCount) {
                val mime = ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: continue
                if (vTrack < 0 && mime.startsWith("video/")) vTrack = i
                else if (aTrack < 0 && mime.startsWith("audio/")) aTrack = i
            }
            require(vTrack >= 0) { "No video track" }
            val vFormat = ex.getTrackFormat(vTrack)
            val vMime = vFormat.getString(MediaFormat.KEY_MIME)!!
            srcW = vFormat.getInteger(MediaFormat.KEY_WIDTH); srcH = vFormat.getInteger(MediaFormat.KEY_HEIGHT)
            require(srcW % 2 == 0 && srcH % 2 == 0) { "Odd video dimensions are not supported" }
            ex.selectTrack(vTrack)
            if (aTrack >= 0) {
                val ae = MediaExtractor().also { audioEx = it; it.setDataSource(ctx, info.uri, null) }
                ae.selectTrack(aTrack); audioFormat = ae.getTrackFormat(aTrack)
            }

            val shortSide = min(srcW, srcH)
            val target = st.resolution.maxShortSide
            val scale = if (target > 0 && shortSide > target) target.toFloat() / shortSide else 1f
            fun even(v: Float) = max(2, (v.roundToInt() / 2) * 2)
            outW = if (scale == 1f) srcW else even(srcW * scale)
            outH = if (scale == 1f) srcH else even(srcH * scale)
            val targetFps = st.fps.fps
            val outFps = if (targetFps > 0 && targetFps < info.fps) targetFps.toFloat() else info.fps
            val minGapUs = if (targetFps > 0 && targetFps < info.fps) 1_000_000L / targetFps - 1000 else 0L

            val srcBitrate = if (info.bitrate > 0) info.bitrate else (srcW * srcH * info.fps * 0.1f).toInt()
            val bitrate = max(1_000_000, (srcBitrate * st.quality.factor * scale * scale).toInt())
            val outFmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, outW, outH).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                setInteger(MediaFormat.KEY_FRAME_RATE, outFps.roundToInt())
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            val enc = createEncoder(st.hardware).also { encoder = it }
            enc.configure(outFmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            enc.start()

            vFormat.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            val dec = MediaCodec.createDecoderByType(vMime).also { decoder = it }
            dec.configure(vFormat, null, null, 0)
            dec.start()

            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4).also {
                it.setOrientationHint(info.rotation)
            }

            val refRaw = req.reference?.let { Orientation.displayToRawMat(it, info.rotation) }
            if (refRaw != null) { mats += refRaw; rawRegions.forEach { trackers += RegionTracker(refRaw, it.second) } }

            val y = Mat(srcH, srcW, CvType.CV_8UC1); val u = Mat(srcH / 2, srcW / 2, CvType.CV_8UC1)
            val v = Mat(srcH / 2, srcW / 2, CvType.CV_8UC1)
            val yS = Mat(); val uS = Mat(); val vS = Mat()
            mats += listOf(y, u, v, yS, uS, vS)

            val decInfo = MediaCodec.BufferInfo()
            var inputDone = false; var decDone = false
            var frameIdx = 0; var emitted = 0
            var lastEmitted = -1_000_000_000L
            val durationUs = max(1L, info.durationMs * 1000)
            val t0 = SystemClock.elapsedRealtime()

            while (!encDone) {
                check()
                if (!inputDone) {
                    val i = dec.dequeueInputBuffer(0)
                    if (i >= 0) {
                        val n = ex.readSampleData(dec.getInputBuffer(i)!!, 0)
                        if (n < 0) { dec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inputDone = true }
                        else { dec.queueInputBuffer(i, 0, n, ex.sampleTime, 0); ex.advance() }
                    }
                }
                if (!decDone) {
                    val o = dec.dequeueOutputBuffer(decInfo, 2000)
                    if (o >= 0) {
                        val eos = decInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                        val pts = decInfo.presentationTimeUs
                        if (decInfo.size > 0 && pts - lastEmitted >= minGapUs) {
                            ImageYuv.read(dec.getOutputImage(o)!!, y, u, v)
                            dec.releaseOutputBuffer(o, false)
                            processFrame(frameIdx, y, u, v)
                            if (outW != srcW || outH != srcH) {
                                Imgproc.resize(y, yS, Size(outW.toDouble(), outH.toDouble()), 0.0, 0.0, Imgproc.INTER_AREA)
                                Imgproc.resize(u, uS, Size(outW / 2.0, outH / 2.0), 0.0, 0.0, Imgproc.INTER_AREA)
                                Imgproc.resize(v, vS, Size(outW / 2.0, outH / 2.0), 0.0, 0.0, Imgproc.INTER_AREA)
                                submit(pts, yS, uS, vS)
                            } else submit(pts, y, u, v)
                            lastEmitted = pts; emitted++
                            val f = (pts.toFloat() / durationUs).coerceIn(0f, 1f)
                            if (emitted % 4 == 0) {
                                val el = SystemClock.elapsedRealtime() - t0
                                onProgress(ExportProgress(ExportStage.PROCESSING, f, if (f > 0.02f) (el * (1 - f) / f).toLong() else null))
                            }
                        } else dec.releaseOutputBuffer(o, false)
                        frameIdx++
                        if (eos) { decDone = true; sendEos(enc, lastEmitted.coerceAtLeast(0)) }
                    }
                }
                drainEncoder()
            }
            pumpAudio(Long.MAX_VALUE)
        }

        fun processFrame(idx: Int, y: Mat, u: Mat, v: Mat) {
            if (trackers.isNotEmpty() && idx % st.trackingStride == 0) trackers.forEach { it.update(y) }
            val rects = ArrayList<Rect>()
            rawRegions.forEachIndexed { i, (type, r) ->
                val t = trackers.getOrNull(i)
                rects += ControlGeometry.rectsOf(type, r, srcW, srcH, t?.offX ?: 0f, t?.offY ?: 0f)
            }
            inpainter.processYuv(y, u, v, rects)
        }

        fun submit(pts: Long, y: Mat, u: Mat, v: Mat) {
            val enc = encoder!!
            var i: Int
            while (true) {
                check()
                i = enc.dequeueInputBuffer(10_000)
                if (i >= 0) break
                drainEncoder()
            }
            ImageYuv.write(enc.getInputImage(i)!!, y, u, v)
            enc.queueInputBuffer(i, 0, outW * outH * 3 / 2, pts, 0)
        }

        fun sendEos(enc: MediaCodec, pts: Long) {
            var i: Int
            while (true) {
                check()
                i = enc.dequeueInputBuffer(10_000)
                if (i >= 0) break
                drainEncoder()
            }
            enc.queueInputBuffer(i, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
        }

        fun drainEncoder() {
            val enc = encoder!!; val mux = muxer!!
            while (true) {
                val o = enc.dequeueOutputBuffer(encInfo, 0)
                when {
                    o == MediaCodec.INFO_TRY_AGAIN_LATER -> return
                    o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        vOut = mux.addTrack(enc.outputFormat)
                        audioFormat?.let { aOut = mux.addTrack(it) }
                        mux.start(); muxStarted = true
                    }
                    o >= 0 -> {
                        val b = enc.getOutputBuffer(o)!!
                        if (encInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) encInfo.size = 0
                        if (encInfo.size > 0 && muxStarted) {
                            b.position(encInfo.offset); b.limit(encInfo.offset + encInfo.size)
                            mux.writeSampleData(vOut, b, encInfo)
                            pumpAudio(encInfo.presentationTimeUs)
                        }
                        enc.releaseOutputBuffer(o, false)
                        if (encInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) { encDone = true; return }
                    }
                }
            }
        }

        fun pumpAudio(untilUs: Long) {
            val ae = audioEx ?: return
            if (!muxStarted || aOut < 0) return
            while (true) {
                val t = ae.sampleTime
                if (t < 0 || t > untilUs) break
                aBuf.clear()
                val n = ae.readSampleData(aBuf, 0)
                if (n < 0) break
                aInfo.set(0, n, t, if (ae.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                muxer!!.writeSampleData(aOut, aBuf, aInfo)
                ae.advance()
            }
        }

        fun createEncoder(hardware: Boolean): MediaCodec {
            val mime = MediaFormat.MIMETYPE_VIDEO_AVC
            if (!hardware) {
                MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
                    .firstOrNull { it.isEncoder && it.isSoftwareOnly && it.supportedTypes.contains(mime) }
                    ?.let { return MediaCodec.createByCodecName(it.name) }
            }
            return MediaCodec.createEncoderByType(mime)
        }

        override fun close() {
            runCatching { decoder?.stop() }; runCatching { decoder?.release() }
            runCatching { encoder?.stop() }; runCatching { encoder?.release() }
            if (muxStarted) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            runCatching { extractor?.release() }; runCatching { audioEx?.release() }
            trackers.forEach { runCatching { it.close() } }
            mats.forEach { runCatching { it.release() } }
            req.release()
        }
    }
}
