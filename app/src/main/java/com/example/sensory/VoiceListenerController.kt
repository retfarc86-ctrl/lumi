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

internal enum class VoiceErrorKind {
    PERMISSION_DENIED,
    NO_MATCH
}

internal enum class VoiceRecognitionError {
    PERMISSION_DENIED,
    NO_MATCH,
    SPEECH_TIMEOUT,
    CLIENT,
    OTHER
}

internal sealed interface VoiceSessionAction {
    data object Ignored : VoiceSessionAction
    data object None : VoiceSessionAction
    data class EmitResult(val text: String) : VoiceSessionAction
    data class EmitError(val kind: VoiceErrorKind) : VoiceSessionAction
}

/**
 * Pure Kotlin state machine for speech recognition sessions.
 * Uses a monotonically increasing session ID so delayed callbacks from cancelled,
 * timed-out, or superseded sessions can never corrupt newer sessions.
 */
internal class VoiceListenStateMachine {
    private enum class Phase {
        IDLE,
        LISTENING,
        STOPPING
    }

    private var phase: Phase = Phase.IDLE
    private var activeSessionId: Long = 0L
    private var partialText: String = ""

    fun startSession(): Long {
        activeSessionId += 1L
        phase = Phase.LISTENING
        partialText = ""
        return activeSessionId
    }

    fun failStart(sessionId: Long): Boolean {
        if (phase != Phase.LISTENING || activeSessionId != sessionId) return false
        phase = Phase.IDLE
        partialText = ""
        activeSessionId += 1L
        return true
    }

    fun isListeningSession(sessionId: Long): Boolean =
        phase == Phase.LISTENING && activeSessionId == sessionId

    fun isActiveSession(sessionId: Long): Boolean =
        phase != Phase.IDLE && activeSessionId == sessionId

    fun requestStop(): Long? {
        if (phase != Phase.LISTENING) return null
        phase = Phase.STOPPING
        return activeSessionId
    }

    fun cancel(): Boolean {
        if (phase == Phase.IDLE) return false
        activeSessionId += 1L
        phase = Phase.IDLE
        partialText = ""
        return true
    }

    fun onPartialResult(sessionId: Long, text: String): Boolean {
        if (!isActiveSession(sessionId)) return false
        val trimmed = text.trim()
        if (trimmed.isNotEmpty()) {
            partialText = trimmed
        }
        return phase == Phase.LISTENING && trimmed.isNotEmpty()
    }

    fun onResults(sessionId: Long, spokenText: String): VoiceSessionAction {
        if (!isActiveSession(sessionId)) return VoiceSessionAction.Ignored
        val wasStopping = phase == Phase.STOPPING
        val fallback = partialText.trim()
        phase = Phase.IDLE
        partialText = ""
        activeSessionId += 1L
        val finalUtterance = spokenText.trim().ifEmpty { fallback }
        return when {
            finalUtterance.isNotEmpty() -> VoiceSessionAction.EmitResult(finalUtterance)
            wasStopping -> VoiceSessionAction.None
            else -> VoiceSessionAction.EmitError(VoiceErrorKind.NO_MATCH)
        }
    }

    fun onError(sessionId: Long, error: VoiceRecognitionError): VoiceSessionAction {
        if (!isActiveSession(sessionId)) return VoiceSessionAction.Ignored
        val wasStopping = phase == Phase.STOPPING
        val fallback = partialText.trim()
        phase = Phase.IDLE
        partialText = ""
        activeSessionId += 1L
        if (wasStopping) {
            return if (fallback.isNotEmpty()) {
                VoiceSessionAction.EmitResult(fallback)
            } else {
                VoiceSessionAction.None
            }
        }
        if (fallback.isNotEmpty() &&
            (error == VoiceRecognitionError.NO_MATCH || error == VoiceRecognitionError.SPEECH_TIMEOUT)
        ) {
            return VoiceSessionAction.EmitResult(fallback)
        }
        return when (error) {
            VoiceRecognitionError.PERMISSION_DENIED ->
                VoiceSessionAction.EmitError(VoiceErrorKind.PERMISSION_DENIED)
            VoiceRecognitionError.CLIENT ->
                VoiceSessionAction.None
            VoiceRecognitionError.NO_MATCH,
            VoiceRecognitionError.SPEECH_TIMEOUT,
            VoiceRecognitionError.OTHER ->
                VoiceSessionAction.EmitError(VoiceErrorKind.NO_MATCH)
        }
    }

    fun onStopTimeout(sessionId: Long): VoiceSessionAction {
        if (phase != Phase.STOPPING || activeSessionId != sessionId) {
            return VoiceSessionAction.Ignored
        }
        val fallback = partialText.trim()
        phase = Phase.IDLE
        partialText = ""
        activeSessionId += 1L
        return if (fallback.isNotEmpty()) {
            VoiceSessionAction.EmitResult(fallback)
        } else {
            VoiceSessionAction.None
        }
    }
}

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
    private val sessionMachine = VoiceListenStateMachine()
    private var stopTimeoutRunnable: Runnable? = null

    private val _state = MutableStateFlow(VoiceListenState())
    val state: StateFlow<VoiceListenState> = _state.asStateFlow()

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(appContext)

    fun startListening() {
        mainHandler.post {
            if (!isAvailable()) {
                onError(appContext.getString(R.string.voice_unavailable))
                return@post
            }
            clearStopTimeout()
            val sessionId = sessionMachine.startSession()
            val instance = ensureRecognizer()
            instance.setRecognitionListener(createRecognitionListener(sessionId))
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ja-JP")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ja-JP")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            _state.value = VoiceListenState(isListening = true, partialText = "", voiceLevel = 0.08f)
            runCatching {
                instance.startListening(intent)
            }.onFailure {
                if (sessionMachine.failStart(sessionId)) {
                    _state.value = VoiceListenState()
                    onError(appContext.getString(R.string.voice_unavailable))
                }
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            val sessionId = sessionMachine.requestStop() ?: return@post
            _state.value = VoiceListenState()
            clearStopTimeout()
            val timeoutRunnable = Runnable { handleStopTimeout(sessionId) }
            stopTimeoutRunnable = timeoutRunnable
            mainHandler.postDelayed(timeoutRunnable, STOP_RESULT_TIMEOUT_MS)
            runCatching {
                recognizer?.stopListening()
            }.onFailure {
                handleStopTimeout(sessionId)
            }
        }
    }

    /**
     * Immediately and silently cancels active speech listening without forwarding
     * any partial transcript or triggering error callbacks.
     */
    fun cancelListening() {
        mainHandler.post {
            clearStopTimeout()
            val hadActive = sessionMachine.cancel()
            _state.value = VoiceListenState()
            if (hadActive) {
                runCatching { recognizer?.cancel() }
            }
        }
    }

    fun release() {
        mainHandler.post {
            clearStopTimeout()
            sessionMachine.cancel()
            runCatching { recognizer?.cancel() }
            runCatching { recognizer?.destroy() }
            recognizer = null
            _state.value = VoiceListenState()
        }
    }

    private fun clearStopTimeout() {
        stopTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        stopTimeoutRunnable = null
    }

    private fun handleStopTimeout(sessionId: Long) {
        clearStopTimeout()
        val action = sessionMachine.onStopTimeout(sessionId)
        if (action is VoiceSessionAction.Ignored) return
        runCatching { recognizer?.cancel() }
        _state.value = VoiceListenState()
        dispatchAction(action)
    }

    private fun dispatchAction(action: VoiceSessionAction) {
        when (action) {
            is VoiceSessionAction.EmitResult -> onResult(action.text)
            is VoiceSessionAction.EmitError -> {
                val msg = when (action.kind) {
                    VoiceErrorKind.PERMISSION_DENIED ->
                        appContext.getString(R.string.voice_permission_denied)
                    VoiceErrorKind.NO_MATCH ->
                        appContext.getString(R.string.voice_no_match)
                }
                onError(msg)
            }
            VoiceSessionAction.None,
            VoiceSessionAction.Ignored -> Unit
        }
    }

    private fun ensureRecognizer(): SpeechRecognizer {
        return recognizer ?: SpeechRecognizer.createSpeechRecognizer(appContext).also {
            recognizer = it
        }
    }

    private fun createRecognitionListener(sessionId: Long): RecognitionListener =
        object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                if (!sessionMachine.isListeningSession(sessionId)) return
                _state.value = _state.value.copy(isListening = true)
            }

            override fun onBeginningOfSpeech() = Unit

            override fun onRmsChanged(rmsdB: Float) {
                if (!sessionMachine.isListeningSession(sessionId)) return
                // Typical Android SpeechRecognizer rmsdB ranges roughly from -2f to 10f
                val normalized = ((rmsdB + 2f) / 11f).coerceIn(0f, 1f)
                val smoothed = _state.value.voiceLevel * 0.55f + normalized * 0.45f
                _state.value = _state.value.copy(voiceLevel = smoothed)
            }

            override fun onBufferReceived(buffer: ByteArray?) = Unit

            override fun onEndOfSpeech() {
                if (!sessionMachine.isListeningSession(sessionId)) return
                _state.value = _state.value.copy(voiceLevel = 0f)
            }

            override fun onError(error: Int) {
                val mapped = when (error) {
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                        VoiceRecognitionError.PERMISSION_DENIED
                    SpeechRecognizer.ERROR_NO_MATCH ->
                        VoiceRecognitionError.NO_MATCH
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                        VoiceRecognitionError.SPEECH_TIMEOUT
                    SpeechRecognizer.ERROR_CLIENT ->
                        VoiceRecognitionError.CLIENT
                    else ->
                        VoiceRecognitionError.OTHER
                }
                val action = sessionMachine.onError(sessionId, mapped)
                if (action is VoiceSessionAction.Ignored) return
                clearStopTimeout()
                _state.value = VoiceListenState()
                dispatchAction(action)
            }

            override fun onResults(results: Bundle?) {
                val spoken = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                val action = sessionMachine.onResults(sessionId, spoken)
                if (action is VoiceSessionAction.Ignored) return
                clearStopTimeout()
                _state.value = VoiceListenState()
                dispatchAction(action)
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (sessionMachine.onPartialResult(sessionId, partial)) {
                    _state.value = _state.value.copy(partialText = partial)
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        }

    companion object {
        private const val STOP_RESULT_TIMEOUT_MS = 1_500L
    }
}
