package com.foggerz.feature.canvas

import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import com.foggerz.core.common.gif.GifEncoder
import com.foggerz.core.common.video.YuvConverter
import com.foggerz.core.model.ExportPlanner
import com.foggerz.core.model.MediaTypes.DocumentKind
import com.foggerz.core.model.RgbaColor
import java.io.File
import java.io.FileDescriptor
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Hardware H.264 `.mp4` encoder using Android's [MediaCodec] + [MediaMuxer] and
 * [YuvConverter] for BT.601 YUV 4:2:0 plane packing.
 */
class Mp4Encoder private constructor(
    widthPx: Int,
    heightPx: Int,
    fps: Int,
    private val backgroundArgb: Int,
    muxerProvider: () -> MediaMuxer,
) : AutoCloseable {

    // YUV 4:2:0 requires even dimensions.
    val width: Int = (widthPx and 1.inv()).coerceAtLeast(16)
    val height: Int = (heightPx and 1.inv()).coerceAtLeast(16)

    private val codec: MediaCodec
    private val muxer: MediaMuxer
    private val yuvLayout: YuvConverter.Layout
    private val yuvBuffer = ByteArray(YuvConverter.bufferSize(width, height))
    private val bufferInfo = MediaCodec.BufferInfo()
    private var trackIndex = -1
    private var muxerStarted = false
    private var presentationTimeUs = 0L
    private var finished = false

    constructor(
        file: File,
        widthPx: Int,
        heightPx: Int,
        fps: Int,
        backgroundArgb: Int = 0xFFFFFFFF.toInt(),
    ) : this(widthPx, heightPx, fps, backgroundArgb, {
        MediaMuxer(file.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    })

    constructor(
        fd: FileDescriptor,
        widthPx: Int,
        heightPx: Int,
        fps: Int,
        backgroundArgb: Int = 0xFFFFFFFF.toInt(),
    ) : this(widthPx, heightPx, fps, backgroundArgb, {
        MediaMuxer(fd, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    })

    init {
        val mime = MediaFormat.MIMETYPE_VIDEO_AVC
        codec = MediaCodec.createEncoderByType(mime)
        val caps = codec.codecInfo.getCapabilitiesForType(mime)
        val formats = caps.colorFormats.toSet()

        val (colorFormat, layout) = when {
            MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar in formats ->
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar to YuvConverter.Layout.NV12
            MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar in formats ->
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar to YuvConverter.Layout.I420
            else ->
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible to YuvConverter.Layout.NV12
        }
        yuvLayout = layout

        val safeFps = fps.coerceIn(1, 120)
        val bitrate = (width.toLong() * height.toLong() * safeFps * 18L / 100L)
            .coerceIn(500_000L, 25_000_000L)
            .toInt()

        val format = MediaFormat.createVideoFormat(mime, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, colorFormat)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
            setInteger(MediaFormat.KEY_FRAME_RATE, safeFps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()
        muxer = muxerProvider()
    }

    fun addFrame(argb: IntArray, srcWidth: Int, srcHeight: Int, durationMs: Int) {
        require(!finished) { "Mp4Encoder already finished" }
        val sizedArgb = if (srcWidth == width && srcHeight == height) {
            argb
        } else {
            cropOrPadEven(argb, srcWidth, srcHeight, width, height)
        }
        YuvConverter.convert(
            argb = sizedArgb,
            width = width,
            height = height,
            layout = yuvLayout,
            out = yuvBuffer,
            backgroundArgb = backgroundArgb,
        )

        val inIndex = codec.dequeueInputBuffer(TIMEOUT_US)
        if (inIndex >= 0) {
            val inBuf = codec.getInputBuffer(inIndex)!!
            inBuf.clear()
            inBuf.put(yuvBuffer)
            codec.queueInputBuffer(inIndex, 0, yuvBuffer.size, presentationTimeUs, 0)
            presentationTimeUs += durationMs.coerceAtLeast(1) * 1000L
        }
        drain(endOfStream = false)
    }

    fun finish() {
        if (finished) return
        finished = true
        val inIndex = codec.dequeueInputBuffer(TIMEOUT_US)
        if (inIndex >= 0) {
            codec.queueInputBuffer(
                inIndex, 0, 0, presentationTimeUs,
                MediaCodec.BUFFER_FLAG_END_OF_STREAM,
            )
        }
        drain(endOfStream = true)
        runCatching { codec.stop() }
        runCatching { codec.release() }
        if (muxerStarted) {
            runCatching { muxer.stop() }
        }
        runCatching { muxer.release() }
    }

    override fun close() {
        finish()
    }

    private fun drain(endOfStream: Boolean) {
        while (true) {
            val status = codec.dequeueOutputBuffer(bufferInfo, TIMEOUT_US)
            when {
                status == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) break
                }
                status == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (!muxerStarted) {
                        trackIndex = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    }
                }
                status >= 0 -> {
                    val outBuf = codec.getOutputBuffer(status)
                    if (outBuf != null &&
                        (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 &&
                        bufferInfo.size > 0 &&
                        muxerStarted
                    ) {
                        outBuf.position(bufferInfo.offset)
                        outBuf.limit(bufferInfo.offset + bufferInfo.size)
                        muxer.writeSampleData(trackIndex, outBuf, bufferInfo)
                    }
                    codec.releaseOutputBuffer(status, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                }
            }
        }
    }

    private fun cropOrPadEven(
        src: IntArray,
        srcW: Int,
        srcH: Int,
        dstW: Int,
        dstH: Int,
    ): IntArray {
        val dst = IntArray(dstW * dstH) { backgroundArgb }
        val copyW = minOf(srcW, dstW)
        val copyH = minOf(srcH, dstH)
        for (y in 0 until copyH) {
            System.arraycopy(src, y * srcW, dst, y * dstW, copyW)
        }
        return dst
    }

    private companion object {
        const val TIMEOUT_US = 10_000L
    }
}

/**
 * Drives GIF, PNG-sequence ZIP, and H.264 MP4 exports over an [ExportPlanner.ExportPlan].
 */
object ExportManager {

    fun exportGif(
        plan: ExportPlanner.ExportPlan,
        out: OutputStream,
        renderFrame: (frameIndex: Int) -> IntArray,
        onProgress: ((done: Int, total: Int) -> Unit)? = null,
    ) {
        GifEncoder(out, plan.widthPx, plan.heightPx, loop = plan.loop).use { gif ->
            plan.frames.forEachIndexed { i, pf ->
                val argb = renderFrame(pf.frameIndex)
                gif.addFrame(argb, pf.gifDelayCs)
                onProgress?.invoke(i + 1, plan.frameCount)
            }
        }
    }

    fun exportPngSequenceZip(
        plan: ExportPlanner.ExportPlan,
        out: OutputStream,
        renderFrame: (frameIndex: Int) -> IntArray,
        onProgress: ((done: Int, total: Int) -> Unit)? = null,
    ) {
        val zip = ZipOutputStream(out)
        plan.frames.forEachIndexed { i, pf ->
            val argb = renderFrame(pf.frameIndex)
            val entryName = ExportPlanner.frameFileName("frame", i, plan.frameCount, "png")
            zip.putNextEntry(ZipEntry(entryName))
            val bmp = Bitmap.createBitmap(argb, plan.widthPx, plan.heightPx, Bitmap.Config.ARGB_8888)
            bmp.compress(Bitmap.CompressFormat.PNG, 100, zip)
            bmp.recycle()
            zip.closeEntry()
            onProgress?.invoke(i + 1, plan.frameCount)
        }
        zip.finish()
    }

    fun exportMp4(
        plan: ExportPlanner.ExportPlan,
        fd: FileDescriptor,
        backgroundColor: RgbaColor,
        renderFrame: (frameIndex: Int) -> IntArray,
        onProgress: ((done: Int, total: Int) -> Unit)? = null,
    ) {
        Mp4Encoder(
            fd = fd,
            widthPx = plan.widthPx,
            heightPx = plan.heightPx,
            fps = plan.fps,
            backgroundArgb = backgroundColor.toArgb(),
        ).use { mp4 ->
            plan.frames.forEachIndexed { i, pf ->
                val argb = renderFrame(pf.frameIndex)
                mp4.addFrame(argb, plan.widthPx, plan.heightPx, pf.durationMs)
                onProgress?.invoke(i + 1, plan.frameCount)
            }
        }
    }

    fun exportToStream(
        kind: DocumentKind,
        plan: ExportPlanner.ExportPlan,
        out: OutputStream,
        renderFrame: (frameIndex: Int) -> IntArray,
        onProgress: ((done: Int, total: Int) -> Unit)? = null,
    ) {
        when (kind) {
            DocumentKind.GIF -> exportGif(plan, out, renderFrame, onProgress)
            DocumentKind.PNG_SEQUENCE -> exportPngSequenceZip(plan, out, renderFrame, onProgress)
            else -> error("Stream export does not support $kind; use FileDescriptor for MP4")
        }
    }
}
