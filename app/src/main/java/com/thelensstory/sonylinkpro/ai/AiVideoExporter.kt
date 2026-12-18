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
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.view.Surface
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * Full-Quality Offline AI Auto-Reframe Video Exporter (Shorts 9:16 & Long 16:9).
 *
 * Works on REAL Sony camera MP4 files (1080p / 4K) picked from the phone Gallery:
 * 1. Scans the video with bundled offline ML Kit Face Detection to build a smooth,
 *    jitter-free pan + zoom trajectory keeping the subject centered.
 * 2. Exports crisp 1080x1920 (Shorts 9:16) or 1920x1080 (Long 16:9) H.264 MP4
 *    at high bitrate (12 Mbps) AND copies the ORIGINAL audio track 1:1 (zero audio loss!).
 */
class AiVideoExporter(private val context: Context) {

    private data class TrackKeyframe(
        val timeUs: Long,
        val cropNorm: RectF
    )

    private val detector = FaceDetection.getClient(
        FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setMinFaceSize(0.05f)
            .enableTracking()
            .build()
    )

    suspend fun exportReframedVideo(
        sourceUri: Uri,
        aspectMode: TrackingAspectMode,
        onProgress: (stage: String, progress: Float) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        val outW = if (aspectMode == TrackingAspectMode.SHORTS_9_16) 1080 else 1920
        val outH = if (aspectMode == TrackingAspectMode.SHORTS_9_16) 1920 else 1080

        val retriever = MediaMetadataRetriever()
        var encoder: MediaCodec? = null
        var inputSurface: Surface? = null
        var muxer: MediaMuxer? = null
        var audioExtractor: MediaExtractor? = null
        var muxerStarted = false
        var tempFile: File? = null

        try {
            onProgress("Reading Sony video info...", 0.03f)
            retriever.setDataSource(context, sourceUri)

            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                ?: return@withContext Result.failure(Exception("Could not read video duration"))
            val rawW = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 1920
            val rawH = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 1080
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            val srcW = if (rotation == 90 || rotation == 270) rawH.toFloat() else rawW.toFloat()
            val srcH = if (rotation == 90 || rotation == 270) rawW.toFloat() else rawH.toFloat()
            val durationUs = durationMs * 1000L

            if (durationMs < 400L) {
                return@withContext Result.failure(Exception("Video is too short"))
            }

            // Cap export fps adaptively so long 4K clips stay smooth & responsive on mobile
            val targetFps = when {
                durationMs <= 20_000L -> 25
                durationMs <= 45_000L -> 20
                else -> 15
            }

            // =================================================================
            // PASS 1: Fast Offline AI Face Tracking Scan (every 200ms)
            // =================================================================
            val scanStepUs = 200_000L
            val keyframes = ArrayList<TrackKeyframe>()
            var smoothCx = 0.5f
            var smoothCy = 0.5f
            var smoothZoom = if (aspectMode == TrackingAspectMode.LONG_16_9) 1.25f else 1.0f
            var lockedId: Int? = null
            var lastSeenUs = -1L

            val totalScans = (durationUs / scanStepUs).coerceAtLeast(1L)
            var scanIdx = 0L
            var tUs = 0L
            while (tUs <= durationUs) {
                val frame = retriever.getFrameAtTime(tUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                if (frame != null) {
                    val faces: List<Face> = runCatching {
                        val img = InputImage.fromBitmap(frame, 0)
                        Tasks.await(detector.process(img))
                    }.getOrDefault(emptyList())

                    val chosen = if (lockedId != null) {
                        faces.firstOrNull { it.trackingId == lockedId }
                            ?: faces.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() }
                    } else {
                        faces.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() }
                    }

                    if (chosen != null) {
                        lockedId = chosen.trackingId
                        lastSeenUs = tUs
                        val b = chosen.boundingBox
                        val fw = frame.width.toFloat().coerceAtLeast(1f)
                        val fh = frame.height.toFloat().coerceAtLeast(1f)
                        val normLeft = (b.left / fw).coerceIn(0f, 1f)
                        val normTop = (b.top / fh).coerceIn(0f, 1f)
                        val normRight = (b.right / fw).coerceIn(0f, 1f)
                        val normBottom = (b.bottom / fh).coerceIn(0f, 1f)

                        val cx = (normLeft + normRight) * 0.5f
                        val faceH = (normBottom - normTop).coerceIn(0.03f, 0.95f)
                        val cy = ((normTop + normBottom) * 0.5f + faceH * 0.25f).coerceIn(0.15f, 0.85f)

                        val targetZoom = when (aspectMode) {
                            TrackingAspectMode.SHORTS_9_16 -> (0.24f / faceH).coerceIn(1.0f, 2.25f)
                            TrackingAspectMode.LONG_16_9 -> {
                                val minZ = if (faceH > 0.34f) 1.0f else 1.25f
                                (0.26f / faceH).coerceIn(minZ, 2.25f)
                            }
                        }
                        smoothCx += (cx - smoothCx) * 0.28f
                        smoothCy += (cy - smoothCy) * 0.28f
                        smoothZoom += (targetZoom - smoothZoom) * 0.18f
                    } else if (lastSeenUs >= 0 && (tUs - lastSeenUs) > 1_500_000L) {
                        lockedId = null
                        smoothCx += (0.5f - smoothCx) * 0.10f
                        smoothCy += (0.5f - smoothCy) * 0.10f
                        smoothZoom += (1.0f - smoothZoom) * 0.10f
                    }
                    frame.recycle()
                }
                val rect = AiSubjectTracker.computeCropRect(
                    srcW = srcW,
                    srcH = srcH,
                    targetAspect = aspectMode.ratio,
                    centerX = smoothCx,
                    centerY = smoothCy,
                    zoom = smoothZoom
                )
                keyframes.add(TrackKeyframe(tUs, rect))
                scanIdx++
                val pct = 0.05f + (scanIdx.toFloat() / totalScans.toFloat()).coerceIn(0f, 1f) * 0.35f
                onProgress("AI Tracking subject... ${(pct * 100).toInt()}%", pct)
                tUs += scanStepUs
            }

            // =================================================================
            // PASS 2: Crisp 1080p Export + Original Audio Track Copy (1:1)
            // =================================================================
            val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val tag = if (aspectMode == TrackingAspectMode.SHORTS_9_16) "Shorts_9x16" else "Long_16x9"
            val outputName = "SonyLink_AI_HD_${tag}_$ts.mp4"
            val tmp = File(context.cacheDir, outputName)
            if (tmp.exists()) tmp.delete()
            tempFile = tmp

            val vFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, outW, outH).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, 12_000_000)
                setInteger(MediaFormat.KEY_FRAME_RATE, targetFps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }

            val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            enc.configure(vFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val surf = enc.createInputSurface()
            enc.start()
            encoder = enc
            inputSurface = surf

            val mx = MediaMuxer(tmp.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = mx

            // Prepare original audio extractor (verbatim copy = zero quality loss!)
            val ext = MediaExtractor()
            ext.setDataSource(context, sourceUri, null)
            audioExtractor = ext
            var audioSrcTrack = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until ext.trackCount) {
                val f = ext.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    audioSrcTrack = i
                    audioFormat = f
                    break
                }
            }
            if (audioSrcTrack >= 0) {
                ext.selectTrack(audioSrcTrack)
            }

            val bufferInfo = MediaCodec.BufferInfo()
            var videoMuxTrack = -1
            var audioMuxTrack = -1
            val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
            val dstRect = Rect(0, 0, outW, outH)

            fun drainVideo(endOfStream: Boolean) {
                if (endOfStream) runCatching { enc.signalEndOfInputStream() }
                val timeoutUs = if (endOfStream) 10_000L else 0L
                var tries = 0
                while (tries < 80) {
                    tries++
                    val idx = enc.dequeueOutputBuffer(bufferInfo, timeoutUs)
                    when {
                        idx == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!endOfStream) break
                        idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (!muxerStarted) {
                                videoMuxTrack = mx.addTrack(enc.outputFormat)
                                if (audioFormat != null) {
                                    audioMuxTrack = mx.addTrack(audioFormat)
                                }
                                mx.start()
                                muxerStarted = true
                            }
                        }
                        idx >= 0 -> {
                            val encoded = enc.getOutputBuffer(idx)
                            if (encoded != null && bufferInfo.size > 0 && muxerStarted) {
                                if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                                    encoded.position(bufferInfo.offset)
                                    encoded.limit(bufferInfo.offset + bufferInfo.size)
                                    mx.writeSampleData(videoMuxTrack, encoded, bufferInfo)
                                }
                            }
                            enc.releaseOutputBuffer(idx, false)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                        }
                    }
                }
            }

            val frameIntervalUs = 1_000_000L / targetFps.toLong()
            val totalOutFrames = (durationUs / frameIntervalUs).coerceAtLeast(1L)
            var outIdx = 0L
            var curTimeUs = 0L
            while (curTimeUs <= durationUs) {
                val frame = retriever.getFrameAtTime(curTimeUs, MediaMetadataRetriever.OPTION_CLOSEST)
                if (frame != null) {
                    val cropNorm = interpolateCrop(keyframes, curTimeUs)
                    val fw = frame.width
                    val fh = frame.height
                    val left = (cropNorm.left * fw).toInt().coerceIn(0, (fw - 2).coerceAtLeast(0))
                    val top = (cropNorm.top * fh).toInt().coerceIn(0, (fh - 2).coerceAtLeast(0))
                    val right = (cropNorm.right * fw).toInt().coerceIn(left + 2, fw)
                    val bottom = (cropNorm.bottom * fh).toInt().coerceIn(top + 2, fh)
                    val srcRect = Rect(left, top, right, bottom)

                    val canvas = surf.lockCanvas(null)
                    try {
                        canvas.drawColor(Color.BLACK)
                        canvas.drawBitmap(frame, srcRect, dstRect, paint)
                    } finally {
                        surf.unlockCanvasAndPost(canvas)
                    }
                    frame.recycle()
                    drainVideo(endOfStream = false)
                }
                outIdx++
                val pct = 0.40f + (outIdx.toFloat() / totalOutFrames.toFloat()).coerceIn(0f, 1f) * 0.50f
                onProgress("Exporting HD AI Video... ${(pct * 100).toInt()}%", pct)
                curTimeUs += frameIntervalUs
            }

            drainVideo(endOfStream = true)

            // Copy original audio samples verbatim (zero re-encoding!)
            if (muxerStarted && audioMuxTrack >= 0) {
                onProgress("Adding original Sony audio...", 0.93f)
                val maxBufSize = audioFormat?.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) ?: (256 * 1024)
                val audioBuf = ByteBuffer.allocate(maxBufSize.coerceAtLeast(256 * 1024))
                val audioInfo = MediaCodec.BufferInfo()
                ext.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                while (true) {
                    val sampleSize = ext.readSampleData(audioBuf, 0)
                    if (sampleSize < 0) break
                    val sampleTime = ext.sampleTime
                    if (sampleTime > durationUs + 200_000L) break
                    audioInfo.offset = 0
                    audioInfo.size = sampleSize
                    audioInfo.presentationTimeUs = sampleTime
                    audioInfo.flags = ext.sampleFlags
                    mx.writeSampleData(audioMuxTrack, audioBuf, audioInfo)
                    ext.advance()
                }
            }

            if (muxerStarted) {
                runCatching { mx.stop() }
                muxerStarted = false
            }
            runCatching { mx.release() }
            muxer = null
            runCatching { enc.stop() }
            runCatching { enc.release() }
            encoder = null
            runCatching { surf.release() }
            inputSurface = null

            onProgress("Saving to Gallery...", 0.98f)
            val saved = saveMp4ToGallery(tmp, outputName)
            tmp.delete()
            if (saved) {
                onProgress("Saved!", 1f)
                Result.success(outputName)
            } else {
                Result.failure(Exception("Could not save exported video to Gallery"))
            }
        } catch (e: Exception) {
            tempFile?.delete()
            Result.failure(Exception(e.message ?: "AI Video Export failed"))
        } finally {
            runCatching { retriever.release() }
            runCatching { audioExtractor?.release() }
            runCatching { encoder?.stop() }
            runCatching { encoder?.release() }
            runCatching { inputSurface?.release() }
            if (muxerStarted) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
        }
    }

    private fun interpolateCrop(keys: List<TrackKeyframe>, timeUs: Long): RectF {
        if (keys.isEmpty()) return RectF(0f, 0f, 1f, 1f)
        if (timeUs <= keys.first().timeUs) return keys.first().cropNorm
        if (timeUs >= keys.last().timeUs) return keys.last().cropNorm

        for (i in 0 until keys.size - 1) {
            val a = keys[i]
            val b = keys[i + 1]
            if (timeUs in a.timeUs..b.timeUs) {
                val span = (b.timeUs - a.timeUs).coerceAtLeast(1L).toFloat()
                val f = ((timeUs - a.timeUs).toFloat() / span).coerceIn(0f, 1f)
                return RectF(
                    a.cropNorm.left + (b.cropNorm.left - a.cropNorm.left) * f,
                    a.cropNorm.top + (b.cropNorm.top - a.cropNorm.top) * f,
                    a.cropNorm.right + (b.cropNorm.right - a.cropNorm.right) * f,
                    a.cropNorm.bottom + (b.cropNorm.bottom - a.cropNorm.bottom) * f
                )
            }
        }
        return keys.last().cropNorm
    }

    private fun saveMp4ToGallery(srcFile: File, fileName: String): Boolean {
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
                srcFile.copyTo(File(dir, fileName), overwrite = true)
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    fun release() {
        runCatching { detector.close() }
    }
}
