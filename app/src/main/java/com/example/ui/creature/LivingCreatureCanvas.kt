package com.example.ui.creature

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.example.R
import com.example.data.LumiMindUiState
import com.example.sensory.SensoryFeedbackEngine

/**
 * Full-bleed interactive Lumi glass terrarium canvas.
 *
 * Delegates state management to [LumiTerrariumState], 60fps simulation to
 * [LumiTerrariumEnvironmentPhysics.kt] and [LumiTerrariumKinematicsPhysics.kt],
 * gesture recognition to [LumiTerrariumGestures.kt], and layered rendering to
 * [LumiTerrariumDrawing.kt].
 */
@Composable
fun LivingCreatureCanvas(
    appearance: LumiTerrariumAppearance,
    environment: LumiTerrariumEnvironment,
    session: LumiTerrariumSession,
    callbacks: LumiTerrariumCallbacks,
    modifier: Modifier = Modifier,
    sensoryEngine: SensoryFeedbackEngine? = null
) {
    val canvasCd = stringResource(R.string.cd_lumi_canvas)
    val state = rememberLumiTerrariumState(
        appearance = appearance,
        environment = environment,
        session = session,
        callbacks = callbacks,
        sensoryEngine = sensoryEngine
    )

    LumiTerrariumEventEffects(
        state = state,
        environment = environment,
        session = session
    )

    // 60fps Non-Verbal Physics & Autonomous Behavior Loop
    LaunchedEffect(state) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                val dt = if (lastNanos == 0L) 0.016f
                else ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                lastNanos = frameNanos
                state.stepFrame(dt = dt, frameNanos = frameNanos)
            }
        }
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .testTag("living_creature_canvas")
            .semantics { contentDescription = canvasCd }
            .onSizeChanged { state.canvasSize = it }
            .pointerInput(state) { detectLumiTerrariumGestures(state) }
    ) {
        drawLumiTerrarium(state)
    }
}

@Composable
private fun LumiTerrariumEventEffects(
    state: LumiTerrariumState,
    environment: LumiTerrariumEnvironment,
    session: LumiTerrariumSession
) {
    val dev = environment.deviceState
    val activeThoughtId = (session.mindState as? LumiMindUiState.Active)?.thought?.id

    LaunchedEffect(environment.isNapping) { state.onNappingChanged(environment.isNapping) }
    LaunchedEffect(dev.shakeEventId) { state.onShakeEvent(dev.shakeEventId) }
    LaunchedEffect(dev.isCharging) { state.onChargingChanged(dev.isCharging) }
    LaunchedEffect(session.reunionEventId) {
        state.onReunionEvent(session.reunionEventId, session.reunionIsLong)
    }
    LaunchedEffect(activeThoughtId) { state.onMindThoughtChanged(session.mindState) }
    LaunchedEffect(session.voiceMissedEventId) {
        state.onVoiceMissedEvent(session.voiceMissedEventId)
    }
    LaunchedEffect(session.gestureEvent?.id) { state.onGestureTriggered(session.gestureEvent) }
    LaunchedEffect(dev.audioConnectedEventId) { state.onAudioConnectedEvent(dev.audioConnectedEventId) }
    LaunchedEffect(dev.volumeKeyEventId) { state.onVolumeKeyEvent(dev.volumeKeyEventId) }
    LaunchedEffect(session.evolutionCelebrationStage) {
        state.onEvolutionCelebration(session.evolutionCelebrationStage)
    }
    LaunchedEffect(session.pendingTreat?.id) { state.onPendingTreat(session.pendingTreat) }
    LaunchedEffect(session.activeMode, session.selectedToy) {
        state.onModeOrToyChanged(session.activeMode, session.selectedToy)
    }
    LaunchedEffect(session.inkDissolvePulse?.id) { state.onInkDissolvePulse(session.inkDissolvePulse) }
    LaunchedEffect(session.incenseEffectEvent?.id) { state.onIncenseEffectEvent(session.incenseEffectEvent) }
}
