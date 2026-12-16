package com.example.ui.creature

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.example.R
import com.example.data.AuraColor
import com.example.data.GrowthStage
import com.example.data.PersonalityArchetype
import com.example.data.TimeOfDayPhase
import com.example.sensory.LunarPhaseInfo
import com.example.sensory.computeLunarPhase
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Lightweight state holder for [AuthPreviewOrbCanvas].
 * Stores animation kinematics as plain properties and exposes a single [frameTick]
 * read only inside [Canvas] so the sign-in screen never triggers Compose recompositions
 * during idle breathing and gaze animation.
 */
@Stable
private class AuthPreviewOrbState {
    var frameTick by mutableLongStateOf(0L)

    var timeSec: Float = 0f
    var gazeX: Float = 0f
    var gazeY: Float = 0f
    var idleGazeX: Float = 0f
    var idleGazeY: Float = 0f
    var saccadeTimer: Float = 2.1f
    var tiltDeg: Float = 0f

    var blinkTimer: Float = 2.4f
    var blinkProgress: Float = 0f
    var doubleBlinkPending: Boolean = false
    var blushIntensity: Float = 0f

    val bokehOrbs: List<BokehOrb> = createDefaultBokehOrbs()
    val internalMotes: List<InternalOrbMote> = createDefaultInternalMotes()
    val shootingStar: ShootingStarState = ShootingStarState()
    val ambientMotes: List<AmbientMote> = List(24) { idx ->
        val rng = Random(idx * 97 + 13)
        AmbientMote(
            normX = rng.nextFloat(),
            normY = rng.nextFloat(),
            speed = 0.4f + rng.nextFloat() * 0.9f,
            phase = rng.nextFloat() * twoPi(),
            sizeDp = 1.2f + rng.nextFloat() * 2.2f
        )
    }

    fun step(dt: Float, frameNanos: Long, isNight: Boolean, isBlissful: Boolean) {
        timeSec += dt
        frameTick = frameNanos

        shootingStar.update(dt, isNight)

        // Slow, gentle micro-saccades for calm living presence
        saccadeTimer -= dt
        if (saccadeTimer <= 0f) {
            val roll = Random.nextFloat()
            when {
                roll < 0.48f -> {
                    idleGazeX = (Random.nextFloat() - 0.5f) * 0.14f
                    idleGazeY = (Random.nextFloat() - 0.5f) * 0.10f
                    saccadeTimer = 2.0f + Random.nextFloat() * 2.2f
                }
                roll < 0.76f -> {
                    idleGazeX = (if (Random.nextBoolean()) 1f else -1f) * (0.28f + Random.nextFloat() * 0.28f)
                    idleGazeY = -0.10f - Random.nextFloat() * 0.22f
                    saccadeTimer = 1.5f + Random.nextFloat() * 1.8f
                }
                else -> {
                    idleGazeX = (Random.nextFloat() - 0.5f) * 0.28f
                    idleGazeY = 0.12f + Random.nextFloat() * 0.14f
                    saccadeTimer = 1.6f + Random.nextFloat() * 1.6f
                }
            }
        }

        val gazeAlpha = (6.5f * dt).coerceAtMost(1f)
        gazeX += (idleGazeX - gazeX) * gazeAlpha
        gazeY += (idleGazeY - gazeY) * gazeAlpha

        val targetTilt = gazeX * 6.5f
        tiltDeg += (targetTilt - tiltDeg) * (5.2f * dt).coerceAtMost(1f)

        // Smooth blush glow when signing in / awakening
        val targetBlush = if (isBlissful) 0.28f else 0f
        blushIntensity += (targetBlush - blushIntensity) * (3.2f * dt).coerceAtMost(1f)

        // Natural blink & occasional double-blink
        blinkTimer -= dt
        if (blinkTimer <= 0f) {
            val blinkDuration = 0.20f
            val elapsed = -blinkTimer
            if (elapsed < blinkDuration) {
                val t = (elapsed / blinkDuration).coerceIn(0f, 1f)
                blinkProgress = if (t < 0.38f) {
                    sin((t / 0.38f) * (PI.toFloat() * 0.5f))
                } else {
                    cos(((t - 0.38f) / 0.62f) * (PI.toFloat() * 0.5f))
                }
            } else {
                blinkProgress = 0f
                if (doubleBlinkPending) {
                    doubleBlinkPending = false
                    blinkTimer = 0.13f
                } else {
                    doubleBlinkPending = Random.nextFloat() < 0.24f
                    blinkTimer = 2.6f + Random.nextFloat() * 3.4f
                }
            }
        }
    }
}

/**
 * Dedicated lightweight preview-only orb Composable for the sign-in screen.
 * Reproduces Lumi's translucent Moonbeam orb, circadian sky backdrop, gentle breathing,
 * slow gaze movement, and subtle drifting light motes without mounting full terrarium
 * physics, habitat AI, glass condensation, weather engines, or gesture detectors.
 */
@Composable
fun AuthPreviewOrbCanvas(
    timePhase: TimeOfDayPhase,
    auraColor: AuraColor = AuraColor.MOONBEAM,
    isBlissful: Boolean = false,
    lunarPhase: LunarPhaseInfo = remember { computeLunarPhase() },
    modifier: Modifier = Modifier
) {
    val state = remember { AuthPreviewOrbState() }
    val canvasCd = stringResource(R.string.cd_lumi_canvas)

    LaunchedEffect(timePhase, isBlissful) {
        var lastNanos = 0L
        val isNight = timePhase == TimeOfDayPhase.NIGHT
        while (true) {
            withFrameNanos { frameNanos ->
                val dt = if (lastNanos == 0L) 0.016f
                else ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                lastNanos = frameNanos
                state.step(dt = dt, frameNanos = frameNanos, isNight = isNight, isBlissful = isBlissful)
            }
        }
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .testTag("auth_preview_orb_canvas")
            .semantics { contentDescription = canvasCd }
    ) {
        if (size.width <= 1f || size.height <= 1f) return@Canvas

        @Suppress("UNUSED_VARIABLE")
        val tick = state.frameTick

        val radius = (size.minDimension * 0.26f).coerceIn(72f, 175f)
        val floatOffsetY = sin(state.timeSec * 1.95f) * (radius * 0.085f)
        val center = Offset(size.width * 0.5f, size.height * 0.50f + floatOffsetY)
        val floorY = size.height * 0.78f

        // Natural asymmetric breathing curve matching Sanctuary idle rhythm
        val breathWave = sin(state.timeSec * 2.05f) + 0.24f * sin(state.timeSec * 4.10f - 0.65f)
        val breath = 1f + breathWave * 0.025f
        val blinkMicroDip = state.blinkProgress * 0.024f
        val scaleX = breath + blinkMicroDip
        val scaleY = (2f - breath) - blinkMicroDip

        drawPoeticCircadianSky(
            aura = auraColor,
            timePhase = timePhase,
            isNapping = false,
            timeSec = state.timeSec,
            motes = state.ambientMotes,
            bokehOrbs = state.bokehOrbs,
            creatureCenter = center,
            floorY = floorY,
            shootingStar = state.shootingStar,
            lunarPhase = lunarPhase
        )

        drawDigitalCreature(
            center = center,
            baseRadius = radius,
            scaleX = scaleX,
            scaleY = scaleY,
            tiltDeg = state.tiltDeg,
            gazeOffset = Offset(state.gazeX, state.gazeY),
            blinkProgress = state.blinkProgress,
            expression = FaceExpression.IDLE,
            aura = auraColor,
            blushIntensity = state.blushIntensity,
            timeSec = state.timeSec,
            floorY = floorY,
            growthStage = GrowthStage.SPROUT,
            personality = PersonalityArchetype.SPROUTING,
            leftBlinkProgress = state.blinkProgress,
            rightBlinkProgress = state.blinkProgress,
            internalMotes = state.internalMotes
        )
    }
}
