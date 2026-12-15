package com.example.sensory

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.example.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class VoiceListenState(
    val isListening: Boolean = false,
    val partialText: String = "",
    val voiceLevel: Float = 0f
)

/**
 * Main-thread lifecycle-safe wrapper around Android SpeechRecognizer.
 * Streams live voice loudness (RMS dB) and partial transcripts so Lumi can visibly
 * perk up and listen while the user speaks, then forwards the final utterance to Lumi's AI mind.
 */
class VoiceListenerController(
    context: Context,
    private val onResult: (String) -> Unit,
    private val onError: (String) -> Unit
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var manuallyStopped = false

    private val _state = MutableStateFlow(VoiceListenState())
    val state: StateFlow<VoiceListenState> = _state.asStateFlow()

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(appContext)

    fun startListening() {
        mainHandler.post {
            if (!isAvailable()) {
                onError(appContext.getString(R.string.voice_unavailable))
                return@post
            }
            manuallyStopped = false
            ensureRecognizer()
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ja-JP")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ja-JP")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            _state.value = VoiceListenState(isListening = true, partialText = "", voiceLevel = 0.08f)
            runCatching {
                recognizer?.startListening(intent)
            }.onFailure {
                _state.value = VoiceListenState()
                onError(appContext.getString(R.string.voice_unavailable))
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            if (!_state.value.isListening) return@post
            manuallyStopped = true
            runCatching { recognizer?.stopListening() }
            val captured = _state.value.partialText.trim()
            _state.value = VoiceListenState()
            if (captured.isNotEmpty()) {
                onResult(captured)
            }
        }
    }

    /**
     * Immediately and silently cancels active speech listening without forwarding
     * any partial transcript or triggering error callbacks.
     */
    fun cancelListening() {
        mainHandler.post {
            if (!_state.value.isListening) return@post
            manuallyStopped = true
            runCatching { recognizer?.cancel() }
            _state.value = VoiceListenState()
        }
    }

    fun release() {
        mainHandler.post {
            manuallyStopped = true
            runCatching { recognizer?.cancel() }
            runCatching { recognizer?.destroy() }
            recognizer = null
            _state.value = VoiceListenState()
        }
    }

    private fun ensureRecognizer() {
        if (recognizer != null) return
        val instance = SpeechRecognizer.createSpeechRecognizer(appContext)
        instance.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                _state.value = _state.value.copy(isListening = true)
            }

            override fun onBeginningOfSpeech() = Unit

            override fun onRmsChanged(rmsdB: Float) {
                if (!_state.value.isListening) return
                // Typical Android SpeechRecognizer rmsdB ranges roughly from -2f to 10f
                val normalized = ((rmsdB + 2f) / 11f).coerceIn(0f, 1f)
                val smoothed = _state.value.voiceLevel * 0.55f + normalized * 0.45f
                _state.value = _state.value.copy(voiceLevel = smoothed)
            }

            override fun onBufferReceived(buffer: ByteArray?) = Unit

            override fun onEndOfSpeech() {
                _state.value = _state.value.copy(voiceLevel = 0f)
            }

            override fun onError(error: Int) {
                val wasManual = manuallyStopped
                manuallyStopped = false
                val fallbackPartial = _state.value.partialText.trim()
                _state.value = VoiceListenState()
                if (wasManual) return
                if (fallbackPartial.isNotEmpty() &&
                    (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
                ) {
                    onResult(fallbackPartial)
                    return
                }
                val msg = when (error) {
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                        appContext.getString(R.string.voice_permission_denied)
                    SpeechRecognizer.ERROR_NO_MATCH,
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                        appContext.getString(R.string.voice_no_match)
                    SpeechRecognizer.ERROR_CLIENT -> null
                    else -> appContext.getString(R.string.voice_no_match)
                }
                if (msg != null) onError(msg)
            }

            override fun onResults(results: Bundle?) {
                val wasManual = manuallyStopped
                manuallyStopped = false
                if (wasManual) return
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val spoken = matches?.firstOrNull()?.trim().orEmpty()
                val fallback = _state.value.partialText.trim()
                _state.value = VoiceListenState()
                val finalUtterance = spoken.ifEmpty { fallback }
                if (finalUtterance.isNotEmpty()) {
                    onResult(finalUtterance)
                } else {
                    onError(appContext.getString(R.string.voice_no_match))
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                if (!_state.value.isListening) return
                val partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (partial.isNotEmpty()) {
                    _state.value = _state.value.copy(partialText = partial)
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        recognizer = instance
    }
}
