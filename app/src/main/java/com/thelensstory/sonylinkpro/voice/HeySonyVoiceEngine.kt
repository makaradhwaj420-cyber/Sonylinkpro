package com.thelensstory.sonylinkpro.voice

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.thelensstory.sonylinkpro.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.StorageService
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

sealed class VoiceCommand {
    data object ClickPhoto : VoiceCommand()
    data object StartVideo : VoiceCommand()
    data object StopVideo : VoiceCommand()
    data object ZoomIn : VoiceCommand()
    data object ZoomOut : VoiceCommand()
    data object SetMovieMode : VoiceCommand()
    data object SetSqMode : VoiceCommand()
    data object SetPhotoMode : VoiceCommand()
    data object OpenFileTransfer : VoiceCommand()
}

/**
 * Far-Field 100% Offline AI Voice Engine (v19):
 * - Custom AudioRecord + AGC + NoiseSuppressor + Far-Field Adaptive Pre-Amp (up to 3.6x)
 * - DSP Speech-vs-Noise Gate (RMS + Zero-Crossing Rate) blocks breathing hiss & wire scratching
 * - Strict full "hey sony" / "hi sony" wake stability check (no bare "sony" false triggers)
 * - Post-command echo/trailing-word mute window prevents "stop video recording" from re-starting video
 */
class HeySonyVoiceEngine(
    private val context: Context,
    private val onCommand: (VoiceCommand) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var model: Model? = null
    private var audioRecord: AudioRecord? = null
    private var recognizer: Recognizer? = null
    private var agc: AutomaticGainControl? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var captureThread: Thread? = null
    private var mediaPlayer: MediaPlayer? = null
    private var wakeTimeoutJob: Job? = null

    @Volatile private var running = false
    @Volatile private var muteRecognizerUntilMs = 0L
    @Volatile private var wakeExpiresAtMs = 0L
    @Volatile private var lastTriggerMs = 0L
    @Volatile private var lastWakeChimeMs = 0L
    @Volatile private var wakePartialStreak = 0

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening

    private val _isWakeActive = MutableStateFlow(false)
    val isWakeActive: StateFlow<Boolean> = _isWakeActive

    private val _assistantPrompt = MutableStateFlow("How can I help you?")
    val assistantPrompt: StateFlow<String> = _assistantPrompt

    private val _voiceAmplitude = MutableStateFlow(0f)
    val voiceAmplitude: StateFlow<Float> = _voiceAmplitude

    private val _lastHeard = MutableStateFlow("Tap Mic (Offline AI — Say 'Hey Sony')")
    val lastHeard: StateFlow<String> = _lastHeard

    // Includes natural distractor fillers + [unk] so ambient hiss/breathing never gets forced into "hey sony"
    private val commandGrammar =
        "[\"hey sony\", \"hi sony\", " +
            "\"click a photo\", \"click photo\", \"take a photo\", \"take photo\", \"capture photo\", " +
            "\"start video\", \"start recording\", \"start video recording\", \"record video\", " +
            "\"stop video\", \"stop recording\", \"stop video recording\", \"video off\", \"recording off\", \"stop\", " +
            "\"zoom in\", \"zoom out\", \"cancel\", " +
            "\"set the camera to movie mode\", \"movie mode\", \"video mode\", \"switch to movie mode\", " +
            "\"set the camera to s and q mode\", \"s and q mode\", \"slow and quick\", \"slow motion mode\", \"slow motion\", " +
            "\"set the camera to photo mode\", \"photo mode\", \"manual mode\", \"still mode\", \"switch to photo mode\", " +
            "\"set the camera to file transfer mode\", \"file transfer mode\", \"transfer mode\", \"file transfer\", " +
            "\"okay\", \"hello\", \"yes\", \"no\", \"um\", \"uh\", \"hmm\", \"the\", \"a\", \"[unk]\"]"

    fun startListening(continuous: Boolean = true) {
        if (_isListening.value) return
        if (model != null) {
            startFarFieldCapture()
            return
        }
        _lastHeard.value = "Loading Offline AI Voice model..."
        StorageService.unpack(
            context,
            "model-en-in",
            "model",
            { loadedModel ->
                model = loadedModel
                startFarFieldCapture()
            },
            { exception ->
                _isListening.value = false
                _lastHeard.value = "Voice model error: ${exception.message}"
            }
        )
    }

    @SuppressLint("MissingPermission")
    private fun startFarFieldCapture() {
        try {
            stopInternalAudio()

            val sampleRate = 16000
            val minBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4096)

            val recorder = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )

            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                recorder.release()
                _isListening.value = false
                _lastHeard.value = "Mic init failed (Check Microphone permission)"
                return
            }

            runCatching {
                if (AutomaticGainControl.isAvailable()) {
                    agc = AutomaticGainControl.create(recorder.audioSessionId)?.apply { enabled = true }
                }
            }
            runCatching {
                if (NoiseSuppressor.isAvailable()) {
                    noiseSuppressor = NoiseSuppressor.create(recorder.audioSessionId)?.apply { enabled = true }
                }
            }

            val rec = Recognizer(model, sampleRate.toFloat(), commandGrammar)
            audioRecord = recorder
            recognizer = rec
            running = true
            wakePartialStreak = 0

            recorder.startRecording()
            _isListening.value = true
            _lastHeard.value = "Far-Field AI Ready — Say 'Hey Sony'"

            captureThread = Thread({
                val rawBuf = ShortArray(1600) // 100ms chunks at 16kHz
                val boostedBuf = ShortArray(1600)
                val silenceBuf = ShortArray(1600) // all zeros for noise gate
                var adaptiveGain = 2.4f
                var speechHangoverFrames = 0

                while (running) {
                    val read = recorder.read(rawBuf, 0, rawBuf.size)
                    if (read <= 0) continue

                    // 1. Compute RMS energy AND Zero-Crossing Rate (ZCR)
                    // Breathing hiss & fingernail wire scratching have high ZCR (> 0.27) or low energy.
                    var sumSq = 0.0
                    var zeroCrossings = 0
                    for (i in 0 until read) {
                        val s = rawBuf[i].toDouble()
                        sumSq += s * s
                        if (i > 0 && ((rawBuf[i] >= 0 && rawBuf[i - 1] < 0) || (rawBuf[i] < 0 && rawBuf[i - 1] >= 0))) {
                            zeroCrossings++
                        }
                    }
                    val rms = sqrt(sumSq / read).toFloat()
                    val zcr = zeroCrossings.toFloat() / read.toFloat()

                    val isLikelyHumanSpeech = rms >= 155f && zcr in 0.015f..0.27f
                    if (isLikelyHumanSpeech) {
                        speechHangoverFrames = 4 // keep gate open ~400ms for smooth word endings
                    } else if (speechHangoverFrames > 0) {
                        speechHangoverFrames--
                    }

                    val now = System.currentTimeMillis()
                    if (now < muteRecognizerUntilMs) {
                        _voiceAmplitude.value = 0.12f
                        continue
                    }

                    if (_isWakeActive.value && now > wakeExpiresAtMs) {
                        _isWakeActive.value = false
                    }

                    val frameToFeed: ShortArray
                    if (speechHangoverFrames > 0) {
                        val desiredGain = (4200f / rms.coerceAtLeast(155f)).coerceIn(1.1f, 3.6f)
                        adaptiveGain = adaptiveGain * 0.85f + desiredGain * 0.15f
                        for (i in 0 until read) {
                            val scaled = (rawBuf[i] * adaptiveGain) / 32768.0
                            val limited = tanh(scaled * 1.1) * 31500.0
                            boostedBuf[i] = limited.toInt().coerceIn(-32768, 32767).toShort()
                        }
                        _voiceAmplitude.value = ((rms * adaptiveGain) / 9000f).coerceIn(0.08f, 1f)
                        frameToFeed = boostedBuf
                    } else {
                        // Noise/breath/wire-scratch gated out -> feed clean silence so Vosk finalizes & ignores noise
                        _voiceAmplitude.value = 0.06f
                        frameToFeed = silenceBuf
                    }

                    val isFinal = rec.acceptWaveForm(frameToFeed, read)
                    if (isFinal) {
                        val text = extractField(rec.result, "text")
                        wakePartialStreak = 0
                        if (text.isNotEmpty() && text != "[unk]") {
                            handleSpokenText(text, isPartial = false)
                        }
                    } else {
                        val partial = extractField(rec.partialResult, "partial")
                        if (partial.isNotEmpty() && partial != "[unk]") {
                            handleSpokenText(partial, isPartial = true)
                        } else {
                            wakePartialStreak = 0
                        }
                    }
                }
            }, "HeySonyFarFieldMic").apply {
                priority = Thread.MAX_PRIORITY
                start()
            }
        } catch (e: Exception) {
            _isListening.value = false
            _lastHeard.value = "Mic error: ${e.message}"
        }
    }

    fun dismissWakeOverlay() {
        _isWakeActive.value = false
        wakeExpiresAtMs = 0L
        wakeTimeoutJob?.cancel()
    }

    fun stopListening() {
        _isListening.value = false
        _isWakeActive.value = false
        _voiceAmplitude.value = 0f
        wakePartialStreak = 0
        wakeTimeoutJob?.cancel()
        stopInternalAudio()
        _lastHeard.value = "Mic OFF (Tap to start Offline AI)"
    }

    private fun stopInternalAudio() {
        running = false
        runCatching { captureThread?.join(300) }
        captureThread = null
        runCatching { agc?.release() }
        agc = null
        runCatching { noiseSuppressor?.release() }
        noiseSuppressor = null
        runCatching {
            audioRecord?.stop()
            audioRecord?.release()
        }
        audioRecord = null
        runCatching { recognizer?.close() }
        recognizer = null
        runCatching {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null
    }

    private fun extractField(json: String?, key: String): String {
        if (json.isNullOrBlank()) return ""
        return runCatching { JSONObject(json).optString(key, "").lowercase().trim() }.getOrDefault("")
    }

    private fun hasStrictWakePhrase(text: String): Boolean {
        return text.contains("hey sony") || text.contains("hi sony")
    }

    private fun handleSpokenText(text: String, isPartial: Boolean) {
        val now = System.currentTimeMillis()
        _lastHeard.value = if (isPartial) "Hearing: $text" else "Heard: \"$text\""

        val hasWake = hasStrictWakePhrase(text)
        val cmd = parseCommand(text)

        // Case 1: Full one-breath command ("Hey Sony click a photo", "Hey Sony stop video recording")
        if (hasWake && cmd != null) {
            // Wait for final result (or multi-word phrase) so "stop" doesn't split "stop video recording"
            if (isPartial && text.endsWith("stop")) return
            if (now - lastTriggerMs < 2400L) return
            executeVoiceCommand(cmd, now)
            return
        }

        // Case 2: Wake phrase alone ("Hey Sony") -> require Final OR 2 consecutive stable partials (200ms)
        if (hasWake && !_isWakeActive.value && (now - lastWakeChimeMs > 2500L)) {
            if (isPartial) {
                wakePartialStreak++
                if (wakePartialStreak < 2) return
            }
            wakePartialStreak = 0
            lastWakeChimeMs = now
            triggerWakeGreeting()
            runCatching { recognizer?.reset() }
            return
        }

        // Case 3: Wake overlay is ALREADY active (user heard "How can I help you?") -> accept direct command!
        if (_isWakeActive.value && now <= wakeExpiresAtMs) {
            if (text.contains("cancel")) {
                dismissWakeOverlay()
                runCatching { recognizer?.reset() }
                return
            }
            if (cmd != null && (now - lastTriggerMs > 2400L)) {
                // On partial, wait for final if it's just single word "stop" so trailing "video recording" finishes cleanly
                if (isPartial && text == "stop") return
                executeVoiceCommand(cmd, now)
            }
        }
    }

    private fun executeVoiceCommand(cmd: VoiceCommand, now: Long) {
        lastTriggerMs = now
        // Mute recognizer for 1.3s after firing so trailing words (e.g. "video recording" after "stop") NEVER re-trigger!
        muteRecognizerUntilMs = now + 1300L
        wakePartialStreak = 0
        triggerSoftVibration()
        showWakeVisualForCommand(cmd)
        onCommand(cmd)
        runCatching { recognizer?.reset() }
    }

    private fun parseCommand(text: String): VoiceCommand? {
        // Check mode switch commands first so "movie mode" or "file transfer mode" match accurately
        if (text.contains("file transfer") || text.contains("transfer mode")) {
            return VoiceCommand.OpenFileTransfer
        }
        if (text.contains("s and q") || text.contains("slow and quick") || text.contains("slow motion")) {
            return VoiceCommand.SetSqMode
        }
        if (text.contains("movie mode") || text.contains("video mode")) {
            return VoiceCommand.SetMovieMode
        }
        if (text.contains("photo mode") || text.contains("manual mode") || text.contains("still mode")) {
            return VoiceCommand.SetPhotoMode
        }
        // Check STOP / OFF before StartVideo so "stop video recording" or "video off" NEVER triggers StartVideo!
        if (text.contains("stop") || text.contains("video off") || text.contains("recording off")) {
            return VoiceCommand.StopVideo
        }
        if (text.contains("click a photo") || text.contains("click photo") ||
            text.contains("take a photo") || text.contains("take photo") ||
            text.contains("capture photo")
        ) {
            return VoiceCommand.ClickPhoto
        }
        // Require explicit "start" or "record video" (NEVER bare "video" or "recording")
        if (text.contains("start video") || text.contains("start recording") || text.contains("record video")) {
            return VoiceCommand.StartVideo
        }
        if (text.contains("zoom in")) return VoiceCommand.ZoomIn
        if (text.contains("zoom out")) return VoiceCommand.ZoomOut
        return null
    }

    private fun triggerWakeGreeting() {
        triggerSoftVibration()
        _assistantPrompt.value = "How can I help you?"
        _isWakeActive.value = true
        val now = System.currentTimeMillis()
        // Mute mic recognizer for ~1.3s while chime + "How can I help you?" plays
        muteRecognizerUntilMs = now + 1300L
        wakeExpiresAtMs = now + 9500L

        scope.launch {
            playSiriWakeChime()
            playHowCanIHelpYouVoice()
        }

        wakeTimeoutJob?.cancel()
        wakeTimeoutJob = scope.launch {
            delay(1350L)
            if (_isWakeActive.value && _assistantPrompt.value == "How can I help you?") {
                _assistantPrompt.value = "Listening... Say a command"
            }
            delay(8200L)
            _isWakeActive.value = false
        }
    }

    private fun showWakeVisualForCommand(cmd: VoiceCommand) {
        val label = when (cmd) {
            VoiceCommand.ClickPhoto -> "Taking photo..."
            VoiceCommand.StartVideo -> "Starting video recording..."
            VoiceCommand.StopVideo -> "Stopping video recording..."
            VoiceCommand.ZoomIn -> "Zooming in..."
            VoiceCommand.ZoomOut -> "Zooming out..."
            VoiceCommand.SetMovieMode -> "Switching to Movie mode..."
            VoiceCommand.SetSqMode -> "Switching to S&Q mode..."
            VoiceCommand.SetPhotoMode -> "Switching to Photo mode..."
            VoiceCommand.OpenFileTransfer -> "Opening File Transfer mode..."
        }
        _assistantPrompt.value = label
        _isWakeActive.value = true
        wakeExpiresAtMs = System.currentTimeMillis() + 1800L
        wakeTimeoutJob?.cancel()
        wakeTimeoutJob = scope.launch {
            delay(1600L)
            _isWakeActive.value = false
        }
    }

    private fun triggerSoftVibration() {
        runCatching {
            val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator?.hasVibrator() == true) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val timings = longArrayOf(0L, 22L, 42L, 32L)
                    val amps = intArrayOf(0, 90, 0, 145)
                    vibrator.vibrate(VibrationEffect.createWaveform(timings, amps, -1))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(45L)
                }
            }
        }
    }

    private fun playSiriWakeChime() {
        runCatching {
            val sr = 44100
            val durMs = 175
            val n = (sr * durMs) / 1000
            val pcm = ShortArray(n)
            for (i in 0 until n) {
                val t = i.toDouble() / sr
                val note1 = if (t < 0.085) {
                    val env = sin((t / 0.085) * PI) * exp(-t * 16.0)
                    (sin(2.0 * PI * 587.33 * t) + 0.35 * sin(2.0 * PI * 1174.66 * t)) * env
                } else 0.0
                val note2 = if (t >= 0.065) {
                    val t2 = t - 0.065
                    val env = exp(-t2 * 22.0) * (1.0 - exp(-t2 * 180.0))
                    (sin(2.0 * PI * 880.0 * t2) + 0.4 * sin(2.0 * PI * 1760.0 * t2)) * env
                } else 0.0
                pcm[i] = ((note1 + note2) * 12000.0).toInt().coerceIn(-32767, 32767).toShort()
            }
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val fmt = AudioFormat.Builder()
                .setSampleRate(sr)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()
            val track = AudioTrack(attrs, fmt, pcm.size * 2, AudioTrack.MODE_STATIC, AudioManager.AUDIO_SESSION_ID_GENERATE)
            track.write(pcm, 0, pcm.size)
            track.play()
            Thread.sleep(165L)
            track.stop()
            track.release()
        }
    }

    private fun playHowCanIHelpYouVoice() {
        runCatching {
            mediaPlayer?.release()
            val mp = MediaPlayer.create(context, R.raw.hey_sony_reply) ?: return
            mediaPlayer = mp
            mp.setOnCompletionListener {
                runCatching { it.release() }
                if (mediaPlayer === it) mediaPlayer = null
            }
            mp.start()
        }
    }
}
