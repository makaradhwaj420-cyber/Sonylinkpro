package com.thelensstory.sonylinkpro.ai

import android.graphics.Bitmap
import android.graphics.RectF
import android.os.SystemClock
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

enum class TrackingAspectMode(val shortLabel: String, val ratio: Float) {
    SHORTS_9_16("Shorts 9:16", 9f / 16f),
    LONG_16_9("Long 16:9", 16f / 9f)
}

enum class TrackingPreviewStyle(val shortLabel: String) {
    REFRAMED("Reframed"),
    DIRECTOR("Director")
}

data class AiTrackingState(
    val enabled: Boolean = false,
    val aspectMode: TrackingAspectMode = TrackingAspectMode.SHORTS_9_16,
    val previewStyle: TrackingPreviewStyle = TrackingPreviewStyle.REFRAMED,
    val lensAutoZoomEnabled: Boolean = true,
    val autoFocusAssistEnabled: Boolean = true,
    val isAiRecording: Boolean = false,
    val aiRecSeconds: Int = 0,
    val subjectLocked: Boolean = false,
    val statusLabel: String = "AI Track Off",
    val faceBoxNorm: RectF? = null,
    val cropRectNorm: RectF = RectF(0f, 0f, 1f, 1f),
    val digitalZoomFactor: Float = 1f,
    val lensZoomSpeed: Int = 0
)

/**
 * 100% Offline On-Device AI Subject Tracker & Auto-Reframer for SonyLink Pro.
 *
 * - Runs bundled ML Kit Face Detection with persistent tracking IDs directly on Sony Live View bitmaps.
 * - Computes smooth EMA-damped center-crop framing for both Shorts (9:16) and Long (16:9).
 * - Automatically adjusts both Sony Power Zoom lens speed (when enabled) and digital crop zoom
 *   as the subject walks farther away or closer to the camera.
 * - Triggers periodic AF-ON focus assist when the subject is acquired or changes distance.
 */
class AiSubjectTracker(
    private val onLensZoomCommand: (Int) -> Unit,
    private val onAutoFocusAssist: () -> Unit
) {
    private val _state = MutableStateFlow(AiTrackingState())
    val state: StateFlow<AiTrackingState> = _state

    private val detector = FaceDetection.getClient(
        FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setMinFaceSize(0.05f)
            .enableTracking()
            .build()
    )

    private val inferenceBusy = AtomicBoolean(false)

    // Smoothed normalized framing parameters
    @Volatile private var smoothCenterX = 0.5f
    @Volatile private var smoothCenterY = 0.5f
    @Volatile private var smoothZoom = 1.0f
    @Volatile private var lockedTrackingId: Int? = null
    @Volatile private var lastFaceSeenMs = 0L
    @Volatile private var lastFaceHeightNorm = 0.24f

    // Rate-limiters for hardware PTP/IP commands
    @Volatile private var lastSentZoomSpeed = 0
    @Volatile private var lastZoomCmdMs = 0L
    @Volatile private var lastAfTriggerMs = 0L
    @Volatile private var lastAfFaceHeight = 0.24f

    fun setEnabled(enabled: Boolean) {
        if (!enabled) {
            stopLensZoomImmediately()
            lockedTrackingId = null
            lastFaceSeenMs = 0L
            smoothCenterX = 0.5f
            smoothCenterY = 0.5f
            smoothZoom = 1.0f
            _state.value = _state.value.copy(
                enabled = false,
                subjectLocked = false,
                statusLabel = "AI Track Off",
                faceBoxNorm = null,
                cropRectNorm = RectF(0f, 0f, 1f, 1f),
                digitalZoomFactor = 1f,
                lensZoomSpeed = 0
            )
        } else {
            smoothCenterX = 0.5f
            smoothCenterY = 0.5f
            smoothZoom = if (_state.value.aspectMode == TrackingAspectMode.LONG_16_9) 1.25f else 1.0f
            _state.value = _state.value.copy(
                enabled = true,
                subjectLocked = false,
                statusLabel = "Searching subject...",
                cropRectNorm = computeCropRect(
                    srcW = 16f,
                    srcH = 9f,
                    targetAspect = _state.value.aspectMode.ratio,
                    centerX = smoothCenterX,
                    centerY = smoothCenterY,
                    zoom = smoothZoom
                )
            )
        }
    }

    fun setAspectMode(mode: TrackingAspectMode) {
        _state.value = _state.value.copy(
            aspectMode = mode,
            cropRectNorm = computeCropRect(
                srcW = 16f,
                srcH = 9f,
                targetAspect = mode.ratio,
                centerX = smoothCenterX,
                centerY = smoothCenterY,
                zoom = smoothZoom
            )
        )
    }

    fun togglePreviewStyle() {
        val next = if (_state.value.previewStyle == TrackingPreviewStyle.REFRAMED) {
            TrackingPreviewStyle.DIRECTOR
        } else {
            TrackingPreviewStyle.REFRAMED
        }
        _state.value = _state.value.copy(previewStyle = next)
    }

    fun toggleLensAutoZoom() {
        val next = !_state.value.lensAutoZoomEnabled
        if (!next) {
            stopLensZoomImmediately()
        }
        _state.value = _state.value.copy(
            lensAutoZoomEnabled = next,
            lensZoomSpeed = if (next) _state.value.lensZoomSpeed else 0
        )
    }

    fun toggleAutoFocusAssist() {
        _state.value = _state.value.copy(
            autoFocusAssistEnabled = !_state.value.autoFocusAssistEnabled
        )
    }

    fun updateRecordingStatus(isRecording: Boolean, seconds: Int = 0) {
        _state.value = _state.value.copy(
            isAiRecording = isRecording,
            aiRecSeconds = seconds
        )
    }

    fun stopLensZoomImmediately() {
        if (lastSentZoomSpeed != 0) {
            lastSentZoomSpeed = 0
            lastZoomCmdMs = SystemClock.elapsedRealtime()
            onLensZoomCommand(0)
        }
    }

    /**
     * Feeds each incoming Sony Live View bitmap to the on-device ML Kit face detector.
     * Drops frames safely if inference is already running so Live View FPS stays fluid.
     */
    fun processLiveFrame(bitmap: Bitmap) {
        val cur = _state.value
        if (!cur.enabled) return
        if (!inferenceBusy.compareAndSet(false, true)) return

        val srcW = bitmap.width.toFloat().coerceAtLeast(1f)
        val srcH = bitmap.height.toFloat().coerceAtLeast(1f)
        val image = InputImage.fromBitmap(bitmap, 0)

        detector.process(image)
            .addOnSuccessListener { faces ->
                handleDetectionResult(faces, srcW, srcH)
            }
            .addOnCompleteListener {
                inferenceBusy.set(false)
            }
    }

    private fun handleDetectionResult(faces: List<Face>, srcW: Float, srcH: Float) {
        val cur = _state.value
        if (!cur.enabled) return

        val now = SystemClock.elapsedRealtime()
        val chosen = pickTargetFace(faces)

        if (chosen != null) {
            val wasLost = !cur.subjectLocked
            lockedTrackingId = chosen.trackingId
            lastFaceSeenMs = now

            val b = chosen.boundingBox
            val normLeft = (b.left / srcW).coerceIn(0f, 1f)
            val normTop = (b.top / srcH).coerceIn(0f, 1f)
            val normRight = (b.right / srcW).coerceIn(0f, 1f)
            val normBottom = (b.bottom / srcH).coerceIn(0f, 1f)
            val faceBox = RectF(normLeft, normTop, normRight, normBottom)

            val faceCenterX = (normLeft + normRight) * 0.5f
            val faceHeight = (normBottom - normTop).coerceIn(0.03f, 0.95f)
            // Place eyes slightly above vertical center (cinematic rule-of-thirds headroom)
            val faceCenterY = ((normTop + normBottom) * 0.5f + faceHeight * 0.28f).coerceIn(0.15f, 0.85f)
            lastFaceHeightNorm = faceHeight

            // 1. Hardware Lens Power Zoom (Sony E PZ 16-50mm) based on subject distance
            val desiredLensSpeed = if (cur.lensAutoZoomEnabled) {
                when {
                    faceHeight < 0.13f -> 3   // Subject is far -> smooth tele zoom in
                    faceHeight < 0.18f -> 2   // Subject walking away -> gentle tele zoom in
                    faceHeight > 0.36f -> -3  // Subject very close -> smooth wide zoom out
                    faceHeight > 0.30f -> -2  // Subject walking closer -> gentle wide zoom out
                    else -> 0                 // Sweet spot (18%..30% of frame) -> hold steady!
                }
            } else {
                0
            }
            dispatchLensZoomIfNeeded(desiredLensSpeed, now)

            // 2. Smart AF-ON Focus Assist when subject is first locked or walks noticeably closer/farther
            if (cur.autoFocusAssistEnabled) {
                val distChanged = abs(faceHeight - lastAfFaceHeight) > 0.06f
                if ((wasLost || distChanged) && (now - lastAfTriggerMs > 2600L)) {
                    lastAfTriggerMs = now
                    lastAfFaceHeight = faceHeight
                    onAutoFocusAssist()
                }
            }

            // 3. Smooth Digital Auto-Zoom + Center-Crop Reframing (Shorts 9:16 & Long 16:9)
            val targetDigitalZoom = when (cur.aspectMode) {
                TrackingAspectMode.SHORTS_9_16 -> {
                    // 9:16 already has huge horizontal pan room inside 16:9; zoom in extra when person is far
                    (0.24f / faceHeight).coerceIn(1.0f, 2.25f)
                }
                TrackingAspectMode.LONG_16_9 -> {
                    // Keep at least 1.25x slight headroom when tracking so left/right panning keeps person dead-center
                    val minZoom = if (faceHeight > 0.34f) 1.0f else 1.25f
                    (0.26f / faceHeight).coerceIn(minZoom, 2.25f)
                }
            }

            // Silky EMA smoothing (fast enough for walking, damped enough for zero jitter)
            val panAlpha = 0.22f
            val zoomAlpha = 0.12f
            smoothCenterX += (faceCenterX - smoothCenterX) * panAlpha
            smoothCenterY += (faceCenterY - smoothCenterY) * panAlpha
            smoothZoom += (targetDigitalZoom - smoothZoom) * zoomAlpha

            val cropRect = computeCropRect(
                srcW = srcW,
                srcH = srcH,
                targetAspect = cur.aspectMode.ratio,
                centerX = smoothCenterX,
                centerY = smoothCenterY,
                zoom = smoothZoom
            )

            val actionTag = when {
                desiredLensSpeed > 0 -> " • ZOOM IN"
                desiredLensSpeed < 0 -> " • ZOOM OUT"
                else -> ""
            }
            _state.value = cur.copy(
                subjectLocked = true,
                statusLabel = "LOCKED • ${"%.1f".format(smoothZoom)}x$actionTag",
                faceBoxNorm = faceBox,
                cropRectNorm = cropRect,
                digitalZoomFactor = smoothZoom,
                lensZoomSpeed = desiredLensSpeed
            )
        } else {
            val lostDuration = now - lastFaceSeenMs
            // Safety: always stop lens zoom motor promptly if subject leaves frame
            if (lostDuration > 450L) {
                dispatchLensZoomIfNeeded(0, now)
            }
            if (lostDuration > 1800L) {
                lockedTrackingId = null
                // Gently return crop window toward center
                smoothCenterX += (0.5f - smoothCenterX) * 0.08f
                smoothCenterY += (0.5f - smoothCenterY) * 0.08f
                smoothZoom += (1.0f - smoothZoom) * 0.08f
            }
            val cropRect = computeCropRect(
                srcW = srcW,
                srcH = srcH,
                targetAspect = cur.aspectMode.ratio,
                centerX = smoothCenterX,
                centerY = smoothCenterY,
                zoom = smoothZoom
            )
            _state.value = cur.copy(
                subjectLocked = false,
                statusLabel = if (lostDuration <= 1800L && lastFaceSeenMs > 0L) "Holding frame..." else "Searching subject...",
                faceBoxNorm = null,
                cropRectNorm = cropRect,
                digitalZoomFactor = smoothZoom,
                lensZoomSpeed = 0
            )
        }
    }

    private fun pickTargetFace(faces: List<Face>): Face? {
        if (faces.isEmpty()) return null
        val curId = lockedTrackingId
        if (curId != null) {
            val matched = faces.firstOrNull { it.trackingId == curId }
            if (matched != null) return matched
        }
        // Otherwise pick the largest (closest) face in frame
        return faces.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() }
    }

    private fun dispatchLensZoomIfNeeded(desiredSpeed: Int, nowMs: Long) {
        if (desiredSpeed == lastSentZoomSpeed) return
        // Always send STOP (0) immediately; rate-limit non-zero speed changes to 220ms
        if (desiredSpeed == 0 || (nowMs - lastZoomCmdMs >= 220L)) {
            lastSentZoomSpeed = desiredSpeed
            lastZoomCmdMs = nowMs
            onLensZoomCommand(desiredSpeed)
        }
    }

    fun release() {
        stopLensZoomImmediately()
        runCatching { detector.close() }
    }

    companion object {
        /**
         * Computes a normalized [0..1] crop rectangle inside the source frame
         * that strictly matches [targetAspect] (e.g., 9:16 or 16:9), applies [zoom],
         * centers on ([centerX], [centerY]), and clamps safely inside frame bounds.
         */
        fun computeCropRect(
            srcW: Float,
            srcH: Float,
            targetAspect: Float,
            centerX: Float,
            centerY: Float,
            zoom: Float
        ): RectF {
            val srcAspect = (srcW / srcH).coerceAtLeast(0.1f)
            val safeZoom = zoom.coerceIn(1.0f, 3.0f)

            val baseW: Float
            val baseH: Float
            if (targetAspect < srcAspect) {
                // Narrower than source (e.g., 9:16 Shorts inside 16:9 camera frame)
                baseH = 1.0f
                baseW = (targetAspect / srcAspect).coerceIn(0.1f, 1.0f)
            } else {
                // Same or wider than source (e.g., 16:9 Long inside 16:9 or 3:2 camera frame)
                baseW = 1.0f
                baseH = (srcAspect / targetAspect).coerceIn(0.1f, 1.0f)
            }

            val cropW = (baseW / safeZoom).coerceIn(0.12f, 1.0f)
            val cropH = (baseH / safeZoom).coerceIn(0.12f, 1.0f)

            val halfW = cropW * 0.5f
            val halfH = cropH * 0.5f
            val cx = centerX.coerceIn(halfW, 1.0f - halfW)
            val cy = centerY.coerceIn(halfH, 1.0f - halfH)

            return RectF(
                (cx - halfW).coerceIn(0f, 1f),
                (cy - halfH).coerceIn(0f, 1f),
                (cx + halfW).coerceIn(0f, 1f),
                (cy + halfH).coerceIn(0f, 1f)
            )
        }

        /**
         * Creates a cropped Bitmap using normalized [cropNorm] coordinates for live Reframed preview.
         */
        fun cropBitmap(source: Bitmap, cropNorm: RectF): Bitmap {
            val w = source.width
            val h = source.height
            if (w <= 4 || h <= 4) return source

            val left = (cropNorm.left * w).toInt().coerceIn(0, w - 2)
            val top = (cropNorm.top * h).toInt().coerceIn(0, h - 2)
            val right = (cropNorm.right * w).toInt().coerceIn(left + 2, w)
            val bottom = (cropNorm.bottom * h).toInt().coerceIn(top + 2, h)
            val cw = (right - left).coerceAtLeast(2)
            val ch = (bottom - top).coerceAtLeast(2)

            return runCatching {
                Bitmap.createBitmap(source, left, top, cw, ch)
            }.getOrDefault(source)
        }
    }
}
