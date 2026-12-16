package com.thelensstory.sonylinkpro.voice

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import org.vosk.android.StorageService

sealed class VoiceCommand {
    data object ClickPhoto : VoiceCommand()
    data object StartVideo : VoiceCommand()
    data object StopVideo : VoiceCommand()
}

/**
 * 100% Built-in Offline AI Voice Engine powered by Vosk (Indian-English model bundled inside APK).
 * Works completely offline while connected to Sony Camera Wi-Fi — zero internet, zero blinking loop!
 */
class HeySonyVoiceEngine(
    private val context: Context,
    private val onCommand: (VoiceCommand) -> Unit
) : RecognitionListener {

    private var model: Model? = null
    private var speechService: SpeechService? = null
    private var lastTriggerMs: Long = 0L

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening

    private val _lastHeard = MutableStateFlow("Tap Mic (100% Offline AI — 'Hey Sony, click a photo')")
    val lastHeard: StateFlow<String> = _lastHeard

    // Focused grammar for ultra-fast, high-accuracy offline recognition from 5-10m
    private val commandGrammar = "[\"hey sony\", \"sony\", \"click a photo\", \"click photo\", \"take photo\", \"photo\", \"start video\", \"start recording\", \"start video recording\", \"stop video\", \"stop recording\", \"stop\", \"[unk]\"]"

    fun startListening(continuous: Boolean = true) {
        if (_isListening.value) return
        if (model != null) {
            startSpeechService()
            return
        }
        _lastHeard.value = "Loading Offline AI Voice model (1-time)..."
        StorageService.unpack(
            context,
            "model-en-in",
            "model",
            { loadedModel ->
                model = loadedModel
                startSpeechService()
            },
            { exception ->
                _isListening.value = false
                _lastHeard.value = "Voice model load error: ${exception.message}"
            }
        )
    }

    private fun startSpeechService() {
        try {
            speechService?.stop()
            speechService?.shutdown()
            val rec = Recognizer(model, 16000.0f, commandGrammar)
            val svc = SpeechService(rec, 16000.0f)
            speechService = svc
            svc.startListening(this)
            _isListening.value = true
            _lastHeard.value = "Offline AI Ready — bolo 'Hey Sony, click a photo'"
        } catch (e: Exception) {
            _isListening.value = false
            _lastHeard.value = "Mic error: ${e.message} (Check Mic permission)"
        }
    }

    fun stopListening() {
        _isListening.value = false
        runCatching {
            speechService?.stop()
            speechService?.shutdown()
        }
        speechService = null
        _lastHeard.value = "Mic OFF (Tap to start Offline AI)"
    }

    override fun onPartialResult(hypothesis: String?) {
        val text = extractField(hypothesis, "partial")
        if (text.isNotEmpty() && text != "[unk]") {
            _lastHeard.value = "Hearing: $text"
        }
    }

    override fun onResult(hypothesis: String?) {
        val text = extractField(hypothesis, "text")
        if (text.isNotEmpty() && text != "[unk]") {
            _lastHeard.value = "Command: \"$text\""
            parseAndDispatch(text)
        }
    }

    override fun onFinalResult(hypothesis: String?) {
        val text = extractField(hypothesis, "text")
        if (text.isNotEmpty() && text != "[unk]") {
            parseAndDispatch(text)
        }
    }

    override fun onError(exception: Exception?) {
        _isListening.value = false
        _lastHeard.value = "Voice error: ${exception?.message ?: "unknown"}"
    }

    override fun onTimeout() {
        // Keep listening calmly
    }

    private fun extractField(json: String?, key: String): String {
        if (json.isNullOrBlank()) return ""
        return runCatching { JSONObject(json).optString(key, "").lowercase().trim() }.getOrDefault("")
    }

    private fun parseAndDispatch(text: String) {
        val now = System.currentTimeMillis()
        if (now - lastTriggerMs < 1500L) return // Prevent double-trigger

        val hasWake = text.contains("sony") || text.contains("hey")
        if (!hasWake) return

        when {
            text.contains("photo") || text.contains("click") -> {
                lastTriggerMs = now
                onCommand(VoiceCommand.ClickPhoto)
            }
            text.contains("stop") -> {
                lastTriggerMs = now
                onCommand(VoiceCommand.StopVideo)
            }
            text.contains("start") || text.contains("video") || text.contains("recording") -> {
                lastTriggerMs = now
                onCommand(VoiceCommand.StartVideo)
            }
        }
    }
}
