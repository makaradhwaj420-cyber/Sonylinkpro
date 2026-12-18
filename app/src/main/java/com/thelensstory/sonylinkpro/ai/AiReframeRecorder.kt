package com.thelensstory.sonylinkpro.ai

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import android.os.Environment
import android.os.SystemClock
import android.provider.MediaStore
import android.view.Surface
import java.io.File
import java.io.FileInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Hardware-accelerated H.264 MP4 recorder that saves the AI-reframed, centered
 * Shorts (9:16, 720x1280) or Long (16:9, 1280x720) Sony Live View feed directly
 * to the phone's Movies/SonyLinkPro gallery folder.
 *
 * Uses Surface input (COLOR_FormatSurface) + Canvas drawBitmap for universal
 * compatibility across MediaTek/Snapdragon/Exynos Android devices.
 */
class AiReframeRecorder(private val context: Context) {

    private var codec: MediaCodec? = null
    private var inputSurface: Surface? = null
    private var muxer: MediaMuxer? = null
    private var trackIndex = -1
    private var muxerStarted = false
    private var tempFile: File? = null
    private var outputFileName: String = ""
    private var outWidth = 720
    private var outHeight = 1280
    private var startTimeMs = 0L
    private val bufferInfo = MediaCodec.BufferInfo()
    private val drawPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val lock = Any()

    @Volatile
    var isRecording: Boolean = false
        private set

    fun start(mode: TrackingAspectMode): Result<String> = synchronized(lock) {
        if (isRecording) return Result.success(outputFileName)
        return try {
            if (mode == TrackingAspectMode.SHORTS_9_16) {
                outWidth = 720
                outHeight = 1280
            } else {
                outWidth = 1280
                outHeight = 720
            }

            val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val tag = if (mode == TrackingAspectMode.SHORTS_9_16) "Shorts" else "Long"
            outputFileName = "SonyLink_AI_${tag}_$ts.mp4"
            val tmp = File(context.cacheDir, outputFileName)
            if (tmp.exists()) tmp.delete()
            tempFile = tmp

            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, outWidth, outHeight).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, 5_000_000)
                setInteger(MediaFormat.KEY_FRAME_RATE, 30)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }

            val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            enc.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val surf = enc.createInputSurface()
            enc.start()

            val mx = MediaMuxer(tmp.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            codec = enc
            inputSurface = surf
            muxer = mx
            trackIndex = -1
            muxerStarted = false
            startTimeMs = SystemClock.elapsedRealtime()
            isRecording = true

            Result.success(outputFileName)
        } catch (e: Exception) {
            cleanupInternal()
            Result.failure(e)
        }
    }

    fun elapsedSeconds(): Int {
        if (!isRecording || startTimeMs == 0L) return 0
        return ((SystemClock.elapsedRealtime() - startTimeMs) / 1000L).toInt().coerceAtLeast(0)
    }

    /**
     * Draws the current Live View frame cropped to [cropNorm] directly onto the encoder Surface.
     */
    fun encodeFrame(source: Bitmap, cropNorm: RectF) = synchronized(lock) {
        if (!isRecording) return
        val surf = inputSurface ?: return
        val w = source.width
        val h = source.height
        if (w <= 4 || h <= 4) return

        try {
            val left = (cropNorm.left * w).toInt().coerceIn(0, w - 2)
            val top = (cropNorm.top * h).toInt().coerceIn(0, h - 2)
            val right = (cropNorm.right * w).toInt().coerceIn(left + 2, w)
            val bottom = (cropNorm.bottom * h).toInt().coerceIn(top + 2, h)

            val srcRect = Rect(left, top, right, bottom)
            val dstRect = Rect(0, 0, outWidth, outHeight)

            val canvas = surf.lockCanvas(null)
            try {
                canvas.drawColor(Color.BLACK)
                canvas.drawBitmap(source, srcRect, dstRect, drawPaint)
            } finally {
                surf.unlockCanvasAndPost(canvas)
            }
            drainEncoder(endOfStream = false)
        } catch (_: Exception) {
        }
    }

    fun stopAndSaveToGallery(): Result<String> = synchronized(lock) {
        if (!isRecording) return Result.failure(IllegalStateException("Not recording"))
        isRecording = false
        return try {
            drainEncoder(endOfStream = true)
            val finishedFile = tempFile
            val savedName = outputFileName
            cleanupInternal()

            if (finishedFile != null && finishedFile.exists() && finishedFile.length() > 1024L) {
                val ok = copyToMoviesGallery(finishedFile, savedName)
                finishedFile.delete()
                if (ok) Result.success(savedName)
                else Result.failure(Exception("Could not save AI video to Gallery"))
            } else {
                finishedFile?.delete()
                Result.failure(Exception("Recording too short"))
            }
        } catch (e: Exception) {
            cleanupInternal()
            tempFile?.delete()
            Result.failure(e)
        }
    }

    private fun drainEncoder(endOfStream: Boolean) {
        val enc = codec ?: return
        val mx = muxer ?: return
        if (endOfStream) {
            runCatching { enc.signalEndOfInputStream() }
        }
        val timeoutUs = if (endOfStream) 10_000L else 0L
        var loops = 0
        while (loops < 60) {
            loops++
            val outputIndex = enc.dequeueOutputBuffer(bufferInfo, timeoutUs)
            when {
                outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) break
                }
                outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (!muxerStarted) {
                        trackIndex = mx.addTrack(enc.outputFormat)
                        mx.start()
                        muxerStarted = true
                    }
                }
                outputIndex >= 0 -> {
                    val encodedData = enc.getOutputBuffer(outputIndex)
                    if (encodedData != null && bufferInfo.size > 0 && muxerStarted) {
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                            encodedData.position(bufferInfo.offset)
                            encodedData.limit(bufferInfo.offset + bufferInfo.size)
                            mx.writeSampleData(trackIndex, encodedData, bufferInfo)
                        }
                    }
                    enc.releaseOutputBuffer(outputIndex, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        break
                    }
                }
            }
        }
    }

    private fun copyToMoviesGallery(srcFile: File, fileName: String): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/SonyLinkPro")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return false
                resolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(srcFile).use { input -> input.copyTo(out) }
                }
                values.clear()
                values.put(MediaStore.Video.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                true
            } else {
                @Suppress("DEPRECATION")
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
                    "SonyLinkPro"
                )
                if (!dir.exists()) dir.mkdirs()
                val dst = File(dir, fileName)
                srcFile.copyTo(dst, overwrite = true)
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun cleanupInternal() {
        runCatching { codec?.stop() }
        runCatching { codec?.release() }
        codec = null
        runCatching { inputSurface?.release() }
        inputSurface = null
        if (muxerStarted) {
            runCatching { muxer?.stop() }
        }
        runCatching { muxer?.release() }
        muxer = null
        muxerStarted = false
        trackIndex = -1
    }
}
