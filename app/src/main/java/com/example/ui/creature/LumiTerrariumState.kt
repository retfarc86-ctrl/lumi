package com.example.ui.creature

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntSize
import com.example.data.CompanionMood
import com.example.data.CompanionRhythmTab
import com.example.data.GestureTriggerEvent
import com.example.data.GrowthStage
import com.example.data.IncenseTransitionEvent
import com.example.data.InkDissolvePulse
import com.example.data.LumiGesture
import com.example.data.LumiMindUiState
import com.example.data.LumiThought
import com.example.data.MindIntent
import com.example.data.PlayToy
import com.example.data.SanctuaryMode
import com.example.data.SocialPosture
import com.example.data.TreatItem
import com.example.data.VoiceEmotion
import com.example.sensory.HapticCue
import com.example.sensory.SensoryFeedbackEngine
import com.example.sensory.SoundCue
import com.example.sensory.SoundSpatialContext
import com.example.viewmodel.IncenseEffectEvent
import com.example.viewmodel.PendingTreatEvent
import kotlin.math.PI
import kotlin.random.Random

/**
 * Centralized state holder for [LivingCreatureCanvas].
 *
 * Keeps all physics kinematics, particles, ripples, habitat AI, glass physics, and gesture
 * working variables as plain properties with a single [frameTick] state observed exclusively
 * inside the Canvas draw lambda, eliminating per-frame Compose recompositions and keeping
 * compiled Composable bytecode compact.
 */
@Stable
internal class LumiTerrariumState(
    initialAppearance: LumiTerrariumAppearance,
    initialEnvironment: LumiTerrariumEnvironment,
    initialSession: LumiTerrariumSession,
    initialCallbacks: LumiTerrariumCallbacks,
    initialSensoryEngine: SensoryFeedbackEngine?,
    initialHaptic: HapticFeedback,
    initialThresholds: LumiTerrariumThresholds
) {
    var appearance: LumiTerrariumAppearance = initialAppearance
    var environment: LumiTerrariumEnvironment = initialEnvironment
    var session: LumiTerrariumSession = initialSession
    var callbacks: LumiTerrariumCallbacks = initialCallbacks
    var sensoryEngine: SensoryFeedbackEngine? = initialSensoryEngine
    var haptic: HapticFeedback = initialHaptic
    var thresholds: LumiTerrariumThresholds = initialThresholds

    var canvasSize: IntSize = IntSize.Zero
    var frameTick by mutableLongStateOf(0L)
    var timeSec: Float = 0f

    // Kinematics & 2nd-order jelly spring oscillators
    var posX: Float = 0f
    var posY: Float = 0f
    var velX: Float = 0f
    var velY: Float = 0f
    var squashX: Float = 1f
    var squashY: Float = 1f
    var squashVelX: Float = 0f
    var squashVelY: Float = 0f
    // 360-degree directional soft-body strain spring (e1 = A*cos(2θ), e2 = A*sin(2θ))
    var strainE1: Float = 0f
    var strainE2: Float = 0f
    var strainVelE1: Float = 0f
    var strainVelE2: Float = 0f
    var pullFaceX: Float = 0f
    var pullFaceY: Float = 0f
    var tiltDeg: Float = 0f
    var spinAngleDeg: Float = 0f
    var gazeX: Float = 0f
    var gazeY: Float = 0f
    var targetGazeX: Float = 0f
    var targetGazeY: Float = 0f
    var saccadeTimer: Float = 1.8f
    var idleGazeX: Float = 0f
    var idleGazeY: Float = 0f

    // Secondary follow-through inertia for charms & aura motifs + subtle sky parallax
    var followX: Float = 0f
    var followY: Float = 0f
    var followVelX: Float = 0f
    var followVelY: Float = 0f
    var parallaxX: Float = 0f
    var parallaxY: Float = 0f

    // Expressive dual-eye blink, double-blink, wink & drowsy half-lid timers
    var blinkTimer: Float = 2.4f
    var blinkProgress: Float = 0f
    var leftBlinkProgress: Float = 0f
    var rightBlinkProgress: Float = 0f
    var doubleBlinkPending: Boolean = false
    var winkSide: Int = 1
    var drowsyLidAmount: Float = 0f
    var petHappyTimer: Float = 0f
    var eatingTimer: Float = 0f
    var eatingTreatKind: TreatItem? = null
    var surprisedTimer: Float = 0f
    var excitedTimer: Float = 0f
    var tickleTimer: Float = 0f
    var hugBlissTimer: Float = 0f
    var dizzyTimer: Float = 0f
    var reunionTimer: Float = 0f
    var carryingBody: Boolean = false

    // Multi-tap tickle, omnidirectional stretch drag, & forgiving open-space hold-to-charge treat
    var lastPokeMillis: Long = 0L
    var pokeStreak: Int = 0
    var petStrokeAccum: Float = 0f
    var petSoundStrokeAccum: Float = 0f
    var lightTrailPlayAccum: Float = 0f
    private var lastHandledReunionEventId: Long = 0L
    private var lastHandledVoiceMissedEventId: Long = 0L
    var lastPetMoveMs: Long = 0L
    var smoothedPetSpeedPxPerSec: Float = 0f
    var lastOpenMoveMs: Long = 0L
    var smoothedSwipeSpeedPxPerSec: Float = 0f
    var lastFogWipeActiveMs: Long = 0L
    var activeFinger: Offset? = null
    var dragStartPos: Offset? = null
    var stretchAnchor: Offset? = null
    var dragStartedOnBody: Boolean = false
    var bodyHoldStartMs: Long = 0L
    var bodyHoldMoved: Boolean = false
    var bodyHugTriggered: Boolean = false
    var isDraggingLightTrail: Boolean = false
    var lastStretchHapticLevel: Int = 0
    val holdCharge: HoldChargeState = HoldChargeState()
    val incenseIgnitionCharge: HoldChargeState = HoldChargeState()
    val incenseSmokePath: Path = Path()
    var incenseIgniteFloorRippleTimer: Float = 0f
    var incenseKeepsakeGlowTimer: Float = 0f
    var lastHandledIncenseEventId: Long = 0L
    val habitat: TerrariumHabitatState = TerrariumHabitatState()
    var habitatCozyCurl: Boolean = false
    var habitatSleepyEyes: Boolean = false
    var activePickupArc: KeepsakePickupArcState? = null

    // Step 3 sensory state: dark-room nightlight smoothing, lamp auto-watercolor pacing & glass warmth
    var smoothedDarkness: Float = 0f
    var lampWashTimer: Float = 1.6f
    var wasLampActive: Boolean = false
    var hugPulseTimer: Float = 0f
    var fingerWarmthAlpha: Float = 0f
    var lastWarmFingerPos: Offset? = null

    // Autonomous behavior & inner mind deliberation timers
    var autoBehavior: AutonomousBehavior = AutonomousBehavior.NONE
    var autoBehaviorTimer: Float = 0f
    var nextAutoBehaviorIn: Float = 3.4f
    var autoPeekDir: Float = 1f
    var autoStretchAngleRad: Float = PI.toFloat() * 0.5f
    var zzzEmitTimer: Float = 1.4f
    var mindHesitationTimer: Float = 0f
    var mindActionTimer: Float = 0f
    var activeThoughtRef: LumiThought? = null

    // Step 4 sensory & body motion states: natural melt, cheer hops, audio/music, volume keys, manner mode
    var meltAmount: Float = 0f
    var idleSinceLastInteractionSec: Float = 0f
    var cheerHopStage: Int = 0
    var volumeGlanceTimer: Float = 0f
    var quietMuteCurlFactor: Float = 0f
    var tempColdHuddleFactor: Float = 0f
    var musicGrooveFactor: Float = 0f
    var musicMoteTimer: Float = 1.4f
    var mannerCalmFactor: Float = 0f

    // Step 5 & 6: Front-glass physics, double-knock beckon tracking, fog wipe curiosity & inner-life controller
    val glassState: GlassSurfaceState = GlassSurfaceState()
    val innerLifeEngine: InnerLifeMotionEngine = InnerLifeMotionEngine()
    var lastEmptyTapMs: Long = 0L
    var lastEmptyTapPos: Offset? = null
    var lastWipeNoticeMass: Float = 0f
    var lastReportedFogDensity: Float = -1f
    var glassScaleFactor: Float = 1f
    var calmStayAccumSec: Float = 0f

    // Organic living motion: 3D yaw, 2nd-order face inertia, jump anticipation, soft-body contour, pulses
    var yawAngleDeg: Float = 0f
    var faceLagX: Float = 0f
    var faceLagY: Float = 0f
    var faceLagVelX: Float = 0f
    var faceLagVelY: Float = 0f
    var jumpAnticipationTimer: Float = 0f
    var jumpAnticipationVelX: Float = 0f
    var jumpAnticipationVelY: Float = 0f
    var jumpAnticipationPending: Boolean = false
    var prevVelY: Float = 0f
    var floorSquishAmount: Float = 0f
    var wallSquishSide: Float = 0f
    var wallSquishAmount: Float = 0f
    var jigglePhase: Float = 0f
    var jiggleAmp: Float = 0f
    var activeTouchZone: BodyTouchZone = BodyTouchZone.BELLY
    var touchIndentAngleRad: Float = 0f
    var touchIndentStrength: Float = 0f
    var crownPatAmount: Float = 0f
    var cheekNuzzleDir: Float = 0f
    var flickGlideTimer: Float = 0f
    var lastPointerDragVelX: Float = 0f
    var lastPointerDragVelY: Float = 0f
    var glassPressAmount: Float = 0f
    var glassPressDirX: Float = 0f
    var vocalPulseTimer: Float = 0f
    var heartbeatPulseTimer: Float = 0f
    var yawnSoundEmitted: Boolean = false
    var shiverDropsEmitted: Boolean = false
    var cozyRollDir: Float = 1f

    // Living gesture choreography & voice-emotion glow timers
    var activeGesture: LumiGesture? = null
    var gestureTimer: Float = 0f
    var gestureDuration: Float = 1f
    var gestureEmotionTint: VoiceEmotion? = null
    var emotionAuraTimer: Float = 0f
    var starHopSecondTriggered: Boolean = false

    // Particles, ripples, toys, poetic sky layers
    val particles: MutableList<SparkleParticle> = ArrayList(32)
    val ripples: MutableList<AuraRipple> = ArrayList(12)
    val bubbles: MutableList<BubbleEntity> = ArrayList(10)
    var activeTreat: ActiveTreatAnimation? = null
    val lightBall: LightBallState = LightBallState()
    val firefly: FireflyState = FireflyState()
    var bubbleSpawnTimer: Float = 0f
    var bubblePopStreak: Int = 0
    var fireflyCatchCooldown: Float = 0f

    val bokehOrbs: List<BokehOrb> = createDefaultBokehOrbs()
    val internalMotes: List<InternalOrbMote> = createDefaultInternalMotes()
    val shootingStar: ShootingStarState = ShootingStarState()
    val watercolorWash: WatercolorTimeWashState = WatercolorTimeWashState()
    val weatherState: SeasonalWeatherState = SeasonalWeatherState()

    // Lumi's living curiosity toward the watercolor ink clock & focus timer
    var clockCuriosityTimer: Float = 0f
    var clockCuriosityX: Float = 0.5f
    var clockCuriosityY: Float = 0.24f
    var clockPeekBoost: Float = 0f
    var lastClockInterestTime: Float = -10f

    // Edge-detection memory for event LaunchedEffects
    var prevNapping: Boolean = initialEnvironment.isNapping
    var prevCharging: Boolean? = null

    val ambientMotes: List<AmbientMote> = List(28) { idx ->
        val rng = Random(idx * 97 + 13)
        AmbientMote(
            normX = rng.nextFloat(),
            normY = rng.nextFloat(),
            speed = 0.4f + rng.nextFloat() * 0.9f,
            phase = rng.nextFloat() * twoPi(),
            sizeDp = 1.2f + rng.nextFloat() * 2.2f
        )
    }

    fun syncInputs(
        appearance: LumiTerrariumAppearance,
        environment: LumiTerrariumEnvironment,
        session: LumiTerrariumSession,
        callbacks: LumiTerrariumCallbacks,
        sensoryEngine: SensoryFeedbackEngine?,
        haptic: HapticFeedback,
        thresholds: LumiTerrariumThresholds
    ) {
        this.appearance = appearance
        this.environment = environment
        this.session = session
        this.callbacks = callbacks
        this.sensoryEngine = sensoryEngine
        this.haptic = haptic
        this.thresholds = thresholds
    }

    fun triggerHaptic(cue: HapticCue, fallback: HapticFeedbackType = HapticFeedbackType.TextHandleMove) {
        val engine = sensoryEngine
        if (engine != null) {
            engine.playHaptic(cue)
        } else {
            haptic.performHapticFeedback(fallback)
        }
    }

    fun homeCenter(): Offset {
        val w = canvasSize.width.toFloat().coerceAtLeast(1f)
        val h = canvasSize.height.toFloat().coerceAtLeast(1f)
        val verticalRatio = when {
            environment.isDeskMode -> 0.56f
            environment.isNapping -> 0.54f
            else -> 0.48f
        }
        return Offset(w * 0.5f, h * verticalRatio)
    }

    fun creatureRadius(): Float {
        val minDim = minOf(canvasSize.width, canvasSize.height).toFloat().coerceAtLeast(1f)
        return (minDim * 0.225f).coerceIn(72f, 175f)
    }

    fun currentOrigin(): Offset = if (posX == 0f && posY == 0f) homeCenter() else Offset(posX, posY)

    fun normXOf(x: Float): Float {
        val w = canvasSize.width.toFloat()
        return if (w > 1f) (x / w).coerceIn(0f, 1f) else 0.5f
    }

    fun creatureNormX(): Float = normXOf(currentOrigin().x)

    fun spawnRipple(origin: Offset, maxRadius: Float, color: Color, initialAlpha: Float = 0.55f) {
        ripples.add(
            AuraRipple(
                centerX = origin.x,
                centerY = origin.y,
                radius = creatureRadius() * 0.85f,
                maxRadius = maxRadius,
                alpha = initialAlpha,
                color = color
            )
        )
        while (ripples.size > 10) ripples.removeAt(0)
    }

    fun spawnSymbols(
        origin: Offset,
        count: Int,
        baseColor: Color,
        shape: ParticleShape = ParticleShape.DOT,
        upwardDrift: Float = 65f
    ) {
        repeat(count) {
            val angle = Random.nextFloat() * twoPi()
            val speed = if (shape == ParticleShape.ZZZ || shape == ParticleShape.QUESTION) {
                25f + Random.nextFloat() * 35f
            } else {
                55f + Random.nextFloat() * 170f
            }
            val dir = randomUnitVector(angle)
            val chosenShape = if (shape != ParticleShape.DOT && Random.nextFloat() < 0.65f) {
                shape
            } else {
                ParticleShape.DOT
            }
            particles.add(
                SparkleParticle(
                    x = origin.x + (Random.nextFloat() - 0.5f) * 28f,
                    y = origin.y + (Random.nextFloat() - 0.5f) * 24f,
                    vx = dir.x * speed,
                    vy = dir.y * speed - upwardDrift,
                    life = 0.85f + Random.nextFloat() * 0.55f,
                    maxLife = 1.4f,
                    radius = when (chosenShape) {
                        ParticleShape.DOT -> 4f + Random.nextFloat() * 4f
                        ParticleShape.SPARKLE -> 9f + Random.nextFloat() * 5f
                        else -> 11f + Random.nextFloat() * 5f
                    },
                    color = baseColor,
                    shape = chosenShape
                )
            )
        }
        while (particles.size > 95) particles.removeAt(0)
    }

    fun pickStretchAngleRad(): Float = when (Random.nextInt(3)) {
        0 -> PI.toFloat() * 0.5f
        1 -> 0f
        else -> (if (Random.nextBoolean()) 1f else -1f) * (PI.toFloat() * 0.21f)
    }

    fun triggerVocalPulse(durationSec: Float = 0.36f) {
        vocalPulseTimer = maxOf(vocalPulseTimer, durationSec)
    }

    fun triggerHeartbeatPulse(durationSec: Float = 0.62f) {
        heartbeatPulseTimer = maxOf(heartbeatPulseTimer, durationSec)
    }

    fun triggerSurfaceJiggle(amplitude: Float = 0.42f) {
        jiggleAmp = maxOf(jiggleAmp, amplitude).coerceIn(0f, 1f)
    }

    fun triggerJumpWithAnticipation(
        impulseY: Float,
        impulseX: Float = 0f,
        crouchSec: Float = 0.085f
    ) {
        if (!jumpAnticipationPending) {
            jumpAnticipationTimer = crouchSec.coerceIn(0.05f, 0.14f)
            jumpAnticipationVelX = impulseX
            jumpAnticipationVelY = impulseY
            jumpAnticipationPending = true
        } else {
            velX += impulseX
            velY += impulseY
            triggerSurfaceJiggle(0.42f)
        }
    }

    fun resolveCurrentExpression(): FaceExpression {
        val dev = environment.deviceState
        val isLowBatteryNow = !dev.isCharging && dev.batteryPercent < 20
        val isGuidedBreathingNow = environment.isDeskMode &&
            environment.rhythmTab == CompanionRhythmTab.BREATHE &&
            environment.breathingState.isRunning
        val posture = session.innerLifeState.mood.posture
        return when {
            dizzyTimer > 0f -> FaceExpression.DIZZY
            autoBehavior == AutonomousBehavior.YAWN && autoBehaviorTimer > 0f -> FaceExpression.YAWNING
            hugBlissTimer > 0f || isGuidedBreathingNow -> FaceExpression.HUG_BLISS
            eatingTimer > 0f -> if (eatingTreatKind == TreatItem.WARM_MILK) FaceExpression.HUG_BLISS else FaceExpression.EATING
            activeGesture == LumiGesture.SHY_SNUGGLE && gestureTimer > 0f -> FaceExpression.SHY_BLUSH
            tickleTimer > 0f || petHappyTimer > 0f -> FaceExpression.HAPPY_PET
            carryingBody || surprisedTimer > 0f -> FaceExpression.SURPRISED
            excitedTimer > 0f || reunionTimer > 0f -> FaceExpression.EXCITED
            (activeTouchZone == BodyTouchZone.CHEEK && touchIndentStrength > 0.12f) ||
                innerLifeEngine.shyTuckTimer > 0f -> FaceExpression.SHY_BLUSH
            session.isListeningVoice -> FaceExpression.IDLE
            environment.isNapping || autoBehavior == AutonomousBehavior.DOZING ||
                habitatSleepyEyes || appearance.mood == CompanionMood.SLEEPY || isLowBatteryNow -> FaceExpression.SLEEPY
            posture == SocialPosture.SOFT_SULK -> FaceExpression.SOFT_SULK
            posture == SocialPosture.SHY_WAIT && idleSinceLastInteractionSec < 5.5f -> FaceExpression.SHY_BLUSH
            autoBehavior == AutonomousBehavior.CURIOUS_PEEK ||
                clockCuriosityTimer > 0f ||
                habitat.wipePeekTimer > 0f ||
                (activeGesture == LumiGesture.CURIOUS_LEAN && gestureTimer > 0f) -> FaceExpression.CURIOUS_SPARKLE
            else -> FaceExpression.IDLE
        }
    }

    fun onNappingChanged(isNapping: Boolean) {
        if (prevNapping && !isNapping) {
            autoBehavior = AutonomousBehavior.STRETCH
            autoStretchAngleRad = pickStretchAngleRad()
            autoBehaviorTimer = 1.45f
            spawnSymbols(Offset(posX, posY - creatureRadius() * 0.8f), 6, appearance.auraColor.haloGlow, ParticleShape.SPARKLE)
            sensoryEngine?.playSound(
                SoundCue.CURIOUS_NOTE,
                SoundSpatialContext(normX = creatureNormX(), intensity = 0.50f)
            )
        }
        prevNapping = isNapping
    }

    fun onShakeEvent(shakeEventId: Long) {
        if (shakeEventId > 0L && !environment.isNapping && !environment.isDeskMode) {
            callbacks.onWakeDisturbed(true)
            dizzyTimer = 1.65f
            velX += (if (Random.nextBoolean()) 1f else -1f) * 260f
            velY -= 210f
            squashX = 1.24f
            squashY = 0.78f
            spawnRipple(Offset(posX, posY), creatureRadius() * 2.1f, appearance.auraColor.haloGlow, 0.52f)
            spawnSymbols(Offset(posX, posY - creatureRadius() * 0.6f), 8, appearance.auraColor.haloGlow, ParticleShape.SPARKLE)
            triggerHaptic(HapticCue.DIZZY_SHAKE, HapticFeedbackType.LongPress)
        }
    }

    fun onChargingChanged(isCharging: Boolean) {
        val wasCharging = prevCharging
        prevCharging = isCharging
        if (wasCharging == false && isCharging) {
            hugBlissTimer = maxOf(hugBlissTimer, 1.4f)
            velY -= 140f
            spawnRipple(Offset(posX, posY), creatureRadius() * 2.4f, Color(0xFFFFD873), 0.58f)
            spawnSymbols(Offset(posX, posY), 10, Color(0xFFFFD873), ParticleShape.SPARKLE, upwardDrift = 85f)
            triggerHaptic(HapticCue.CHARGE_GLOW, HapticFeedbackType.LongPress)
            sensoryEngine?.playSound(
                SoundCue.WARM_CHORD,
                SoundSpatialContext(normX = creatureNormX(), intensity = 0.65f)
            )
        }
    }

    fun onIncenseEffectEvent(ev: IncenseEffectEvent?) {
        ev ?: return
        if (ev.id == lastHandledIncenseEventId) return
        lastHandledIncenseEventId = ev.id
        val wF = canvasSize.width.toFloat().coerceAtLeast(1f)
        val hF = canvasSize.height.toFloat().coerceAtLeast(1f)
        val floorY = hF * 0.73f
        val d = thresholds.density
        val base = habitat.incenseBasePosition(wF, hF, floorY, d)
        val tip = habitat.incenseTipPosition(wF, hF, floorY, d, environment.incenseState.burningProgress)
        val kPos = habitat.incenseKeepsakePosition(wF, hF, floorY, d)
        val keepsakePalette = ev.keepsake?.let {
            resolveKeepsakeColorPalette(it.resolvedKind(), it.seed, ev.collectedMillis)
        }
        val accent = keepsakePalette?.mid ?: appearance.auraColor.haloGlow

        when (ev.event) {
            IncenseTransitionEvent.PLANTED -> {
                squashX = 1.12f
                squashY = 0.89f
                spawnRipple(base, 54f * d, Color(0xFFFFE5A8), 0.36f)
                spawnSymbols(base, 4, Color(0xFFFFE5A8), ParticleShape.SPARKLE, upwardDrift = 28f)
            }
            IncenseTransitionEvent.IGNITED -> {
                autoBehavior = AutonomousBehavior.SOFT_NOD
                autoBehaviorTimer = 1.15f
                incenseIgniteFloorRippleTimer = 1.6f
                incenseKeepsakeGlowTimer = 1.2f
                triggerVocalPulse(0.28f)
                spawnRipple(tip, 68f * d, Color(0xFFFFE5A8), 0.48f)
                spawnSymbols(tip, 6, accent, ParticleShape.SPARKLE, upwardDrift = 52f)
            }
            IncenseTransitionEvent.EXTINGUISHED -> {
                incenseIgniteFloorRippleTimer = 0f
                spawnSymbols(tip, 9, keepsakePalette?.halo ?: appearance.auraColor.haloGlow, ParticleShape.DOT, upwardDrift = 58f)
                spawnRipple(tip, 44f * d, Color.White.copy(alpha = 0.8f), 0.28f)
            }
            IncenseTransitionEvent.COMPLETED -> {
                autoBehavior = AutonomousBehavior.STRETCH
                autoStretchAngleRad = pickStretchAngleRad()
                autoBehaviorTimer = 1.55f
                spawnRipple(kPos, 78f * d, accent, 0.38f)
                spawnSymbols(base, 6, Color(0xFFFFE5A8), ParticleShape.SPARKLE, upwardDrift = 48f)
            }
            IncenseTransitionEvent.SWAPPED_KEEPSAKE -> {
                autoBehavior = AutonomousBehavior.CURIOUS_PEEK
                autoPeekDir = -1f
                autoBehaviorTimer = 1.25f
                incenseKeepsakeGlowTimer = 1.0f
                spawnRipple(kPos, 56f * d, accent, 0.44f)
                spawnSymbols(kPos, 5, accent, ParticleShape.SPARKLE, upwardDrift = 36f)
            }
            IncenseTransitionEvent.CANCELLED,
            IncenseTransitionEvent.TIMED_OUT -> {
                incenseIgnitionCharge.reset()
                incenseIgniteFloorRippleTimer = 0f
            }
            else -> Unit
        }
    }

    fun onReunionEvent(reunionEventId: Long, isLong: Boolean) {
        if (reunionEventId <= 0L || reunionEventId == lastHandledReunionEventId) return
        lastHandledReunionEventId = reunionEventId
        reunionTimer = if (isLong) 2.4f else 1.5f
        excitedTimer = maxOf(excitedTimer, 1.8f)
        triggerJumpWithAnticipation(impulseY = if (isLong) -310f else -220f)
        triggerSurfaceJiggle(if (isLong) 0.50f else 0.38f)
        triggerVocalPulse(if (isLong) 0.44f else 0.36f)
        val origin = currentOrigin()
        spawnRipple(origin, creatureRadius() * 2.5f, appearance.auraColor.cheekBlush, 0.54f)
        spawnSymbols(origin, if (isLong) 12 else 7, appearance.auraColor.cheekBlush, ParticleShape.HEART, upwardDrift = 75f)
        sensoryEngine?.playSound(
            SoundCue.REUNION_BELL,
            SoundSpatialContext(normX = creatureNormX(), intensity = if (isLong) 0.85f else 0.58f)
        )
    }

    fun onVoiceMissedEvent(eventId: Long) {
        if (eventId <= 0L || eventId == lastHandledVoiceMissedEventId) return
        lastHandledVoiceMissedEventId = eventId
        if (!environment.isNapping) {
            autoBehavior = AutonomousBehavior.CURIOUS_PEEK
            autoPeekDir = if (Random.nextBoolean()) 1f else -1f
            autoBehaviorTimer = 1.65f
        }
        blinkTimer = minOf(blinkTimer, 0.05f)
        doubleBlinkPending = true
        triggerSurfaceJiggle(0.24f)
        val origin = currentOrigin()
        val r = creatureRadius()
        spawnRipple(origin, r * 1.45f, appearance.auraColor.haloGlow, 0.30f)
        spawnSymbols(
            Offset(origin.x + autoPeekDir * r * 0.45f, origin.y - r * 0.72f),
            2,
            appearance.auraColor.haloGlow,
            ParticleShape.QUESTION,
            upwardDrift = 34f
        )
        triggerHaptic(HapticCue.CURIOUS_TICK)
        sensoryEngine?.playSound(
            SoundCue.LUMI_SOFT_EXHALE,
            SoundSpatialContext(normX = creatureNormX(), intensity = 0.28f)
        )
        triggerVocalPulse(0.28f)
    }

    fun onMindThoughtChanged(mindState: LumiMindUiState) {
        val thought = (mindState as? LumiMindUiState.Active)?.thought
        activeThoughtRef = thought
        if (thought != null) {
            mindHesitationTimer = thought.hesitationSeconds
            mindActionTimer = 6.5f
            if (thought.intent == MindIntent.JOYFUL_WIGGLE && thought.hesitationSeconds < 0.3f) {
                velY -= 190f
                spawnRipple(Offset(posX, posY), creatureRadius() * 1.9f, appearance.auraColor.haloGlow, 0.42f)
            }
        }
    }

    fun onGestureTriggered(ev: GestureTriggerEvent?) {
        ev ?: return
        val origin = currentOrigin()
        val r = creatureRadius()
        val aura = appearance.auraColor
        activeGesture = ev.gesture
        gestureDuration = ev.gesture.durationSec
        gestureTimer = ev.gesture.durationSec
        starHopSecondTriggered = false
        if (ev.emotion != null) {
            gestureEmotionTint = ev.emotion
            emotionAuraTimer = 3.2f
        }
        val accent = ev.emotion?.accentColor ?: aura.haloGlow

        if (session.evolutionCelebrationStage == null) {
            sensoryEngine?.playGestureReaction(
                gesture = ev.gesture,
                emotion = ev.emotion,
                spatial = SoundSpatialContext(normX = creatureNormX(), intensity = 0.68f)
            )
            triggerVocalPulse(0.38f)
        }

        when (ev.gesture) {
            LumiGesture.CURIOUS_LEAN -> {
                velY -= 110f
                spawnRipple(origin, r * 1.7f, accent, 0.44f)
                spawnSymbols(Offset(origin.x + r * 0.52f, origin.y - r * 0.72f), 2, accent, ParticleShape.QUESTION, upwardDrift = 36f)
            }
            LumiGesture.NOD_YES -> {
                velY += 130f
                petHappyTimer = maxOf(petHappyTimer, 1.1f)
                triggerSurfaceJiggle(0.34f)
                spawnRipple(origin, r * 1.8f, accent, 0.46f)
                spawnSymbols(Offset(origin.x, origin.y - r * 0.6f), 5, accent, ParticleShape.SPARKLE, upwardDrift = 55f)
            }
            LumiGesture.SHY_SNUGGLE -> {
                petHappyTimer = maxOf(petHappyTimer, 1.75f)
                triggerSurfaceJiggle(0.28f)
                spawnRipple(origin, r * 2.0f, aura.cheekBlush, 0.50f)
                spawnSymbols(origin, 8, aura.cheekBlush, ParticleShape.HEART, upwardDrift = 58f)
            }
            LumiGesture.TWIRL_DANCE -> {
                excitedTimer = maxOf(excitedTimer, 1.45f)
                triggerJumpWithAnticipation(impulseY = -260f)
                triggerSurfaceJiggle(0.45f)
                spawnRipple(origin, r * 2.2f, accent, 0.52f)
                spawnSymbols(origin, 9, accent, ParticleShape.NOTE, upwardDrift = 72f)
                spawnSymbols(origin, 6, aura.haloGlow, ParticleShape.SPARKLE, upwardDrift = 65f)
            }
            LumiGesture.STAR_HOP -> {
                excitedTimer = maxOf(excitedTimer, 1.55f)
                triggerJumpWithAnticipation(impulseY = -310f)
                triggerSurfaceJiggle(0.48f)
                spawnRipple(origin, r * 2.3f, Color(0xFFFFD873), 0.56f)
                spawnSymbols(origin, 12, Color(0xFFFFD873), ParticleShape.SPARKLE, upwardDrift = 92f)
            }
            LumiGesture.COMFORT_GLOW -> {
                hugBlissTimer = maxOf(hugBlissTimer, 2.15f)
                triggerHeartbeatPulse(0.62f)
                spawnRipple(origin, r * 2.65f, accent, 0.56f)
                spawnRipple(origin, r * 2.05f, aura.cheekBlush, 0.44f)
                spawnSymbols(origin, 8, accent, ParticleShape.HEART, upwardDrift = 48f)
            }
            LumiGesture.CHEER_BOUNCE -> {
                cheerHopStage = 1
                excitedTimer = maxOf(excitedTimer, 2.05f)
                triggerJumpWithAnticipation(impulseY = -265f)
                triggerSurfaceJiggle(0.46f)
                spawnRipple(origin, r * 2.0f, Color(0xFFFFD86B), 0.54f)
                spawnSymbols(origin, 9, Color(0xFFFFD86B), ParticleShape.SPARKLE, upwardDrift = 90f)
                spawnSymbols(origin, 5, aura.haloGlow, ParticleShape.SPARKLE, upwardDrift = 72f)
            }
        }
    }

    fun onAudioConnectedEvent(eventId: Long) {
        if (eventId <= 0L) return
        val origin = currentOrigin()
        val r = creatureRadius()
        val aura = appearance.auraColor
        if (autoBehavior == AutonomousBehavior.MELT) {
            autoBehavior = AutonomousBehavior.NONE
            autoBehaviorTimer = 0f
        }
        velY -= 220f
        squashX = 0.86f
        squashY = 1.20f
        excitedTimer = maxOf(excitedTimer, 1.35f)
        triggerHaptic(HapticCue.POKE_BOUNCE)
        spawnRipple(origin, r * 1.95f, aura.haloGlow, 0.48f)
        spawnSymbols(origin, 5, aura.haloGlow, ParticleShape.NOTE, upwardDrift = 68f)
        spawnSymbols(origin, 4, Color(0xFFFFD86B), ParticleShape.SPARKLE, upwardDrift = 78f)
    }

    fun onVolumeKeyEvent(eventId: Long) {
        if (eventId <= 0L) return
        volumeGlanceTimer = 2.4f
        idleSinceLastInteractionSec = 0f
        if (autoBehavior == AutonomousBehavior.MELT) {
            autoBehavior = AutonomousBehavior.NONE
            autoBehaviorTimer = 0f
        }
        squashX = 1.07f
        squashY = 0.94f
    }

    fun onEvolutionCelebration(stage: GrowthStage?) {
        stage ?: return
        val origin = currentOrigin()
        val r = creatureRadius()
        val aura = appearance.auraColor
        excitedTimer = maxOf(excitedTimer, 2.4f)
        triggerJumpWithAnticipation(impulseY = -280f)
        triggerSurfaceJiggle(0.52f)
        triggerVocalPulse(0.48f)
        spawnRipple(origin, r * 3.1f, Color(0xFFFFD873), 0.68f)
        spawnRipple(origin, r * 2.4f, aura.haloGlow, 0.62f)
        spawnSymbols(origin, 18, Color(0xFFFFD873), ParticleShape.SPARKLE, upwardDrift = 105f)
        spawnSymbols(origin, 8, aura.cheekBlush, ParticleShape.HEART, upwardDrift = 75f)
        sensoryEngine?.playEvolutionCelebration(
            SoundSpatialContext(normX = creatureNormX(), intensity = 0.90f)
        )
    }

    fun onPendingTreat(event: PendingTreatEvent?) {
        event ?: return
        val w = canvasSize.width.toFloat().coerceAtLeast(300f)
        val h = canvasSize.height.toFloat().coerceAtLeast(400f)
        activeTreat = ActiveTreatAnimation(
            treat = event.treat,
            progress = 0f,
            startX = w * (0.28f + Random.nextFloat() * 0.44f),
            startY = h * 0.78f
        )
        excitedTimer = 1.2f
    }

    fun onModeOrToyChanged(mode: SanctuaryMode, toy: PlayToy) {
        if (mode != SanctuaryMode.PLAY) {
            lightBall.active = false
            firefly.active = false
            firefly.trail.clear()
            bubbles.clear()
            return
        }
        when (toy) {
            PlayToy.LIGHT_BALL -> {
                bubbles.clear()
                firefly.active = false
                firefly.trail.clear()
                if (!lightBall.active && canvasSize.width > 0) {
                    lightBall.x = canvasSize.width * 0.74f
                    lightBall.y = canvasSize.height * 0.30f
                    lightBall.vx = -220f
                    lightBall.vy = -120f
                    lightBall.active = true
                }
            }
            PlayToy.BUBBLES -> {
                lightBall.active = false
                firefly.active = false
                firefly.trail.clear()
            }
            PlayToy.FIREFLY_CHASE -> {
                lightBall.active = false
                bubbles.clear()
                if (canvasSize.width > 0) {
                    firefly.x = canvasSize.width * 0.75f
                    firefly.y = canvasSize.height * 0.34f
                    firefly.targetX = firefly.x
                    firefly.targetY = firefly.y
                    firefly.active = true
                    firefly.trail.clear()
                }
            }
        }
    }

    fun onInkDissolvePulse(pulse: InkDissolvePulse?) {
        pulse ?: return
        val env = environment
        val isFocusRunning = env.rhythmTab == CompanionRhythmTab.FOCUS && env.focusTimerState.isRunning
        val (primaryInk, secondaryInk) = resolveTimeInkPigments(
            timePhase = env.timePhase,
            isNapping = env.isNapping,
            isFocusRunning = isFocusRunning,
            focusProgress = env.focusTimerState.progressFraction,
            auraColor = appearance.auraColor
        )
        watercolorWash.emitInkDissolve(
            normX = pulse.normX,
            normY = pulse.normY,
            isMajor = pulse.isMajorTick,
            isUserTap = pulse.isUserTap,
            primaryColor = primaryInk,
            secondaryColor = secondaryInk
        )

        if (env.isDeskMode && !env.isNapping &&
            !(env.rhythmTab == CompanionRhythmTab.BREATHE && env.breathingState.isRunning)
        ) {
            when {
                pulse.isUserTap -> {
                    clockCuriosityX = pulse.normX
                    clockCuriosityY = pulse.normY
                    clockCuriosityTimer = 2.8f
                    clockPeekBoost = 1.0f
                    lastClockInterestTime = timeSec
                    velY -= 145f
                    squashX = 1.14f
                    squashY = 0.88f
                    if (canvasSize.width > 0) {
                        spawnSymbols(
                            Offset(posX + creatureRadius() * 0.45f, posY - creatureRadius() * 0.85f),
                            3,
                            primaryInk,
                            ParticleShape.SPARKLE,
                            upwardDrift = 48f
                        )
                    }
                }
                isFocusRunning && pulse.isMajorTick -> {
                    clockCuriosityX = pulse.normX
                    clockCuriosityY = pulse.normY
                    clockCuriosityTimer = 1.6f
                    clockPeekBoost = 0.25f
                    lastClockInterestTime = timeSec
                    if (autoBehavior == AutonomousBehavior.NONE) {
                        autoBehavior = AutonomousBehavior.SOFT_NOD
                        autoBehaviorTimer = 1.15f
                    }
                }
                pulse.isMajorTick || (timeSec - lastClockInterestTime > 6.5f && Random.nextFloat() < 0.42f) -> {
                    clockCuriosityX = pulse.normX
                    clockCuriosityY = pulse.normY
                    clockCuriosityTimer = if (pulse.isMajorTick) 3.4f else 2.2f
                    clockPeekBoost = if (pulse.isMajorTick) 0.92f else 0.42f
                    lastClockInterestTime = timeSec
                    if (pulse.isMajorTick && canvasSize.width > 0) {
                        spawnSymbols(
                            Offset(posX + creatureRadius() * 0.52f, posY - creatureRadius() * 0.88f),
                            1,
                            primaryInk,
                            ParticleShape.QUESTION,
                            upwardDrift = 30f
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun rememberLumiTerrariumState(
    appearance: LumiTerrariumAppearance,
    environment: LumiTerrariumEnvironment,
    session: LumiTerrariumSession,
    callbacks: LumiTerrariumCallbacks,
    sensoryEngine: SensoryFeedbackEngine?
): LumiTerrariumState {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val thresholds = remember(density) { LumiTerrariumThresholds.from(density) }
    val state = remember {
        LumiTerrariumState(
            initialAppearance = appearance,
            initialEnvironment = environment,
            initialSession = session,
            initialCallbacks = callbacks,
            initialSensoryEngine = sensoryEngine,
            initialHaptic = haptic,
            initialThresholds = thresholds
        )
    }
    state.syncInputs(
        appearance = appearance,
        environment = environment,
        session = session,
        callbacks = callbacks,
        sensoryEngine = sensoryEngine,
        haptic = haptic,
        thresholds = thresholds
    )
    return state
}
