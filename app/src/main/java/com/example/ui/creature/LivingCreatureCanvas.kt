package com.example.ui.creature

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import com.example.R
import com.example.data.AuraColor
import com.example.data.BreathingGuideUiState
import com.example.data.BreathingPhase
import com.example.data.CompanionMood
import com.example.data.CompanionRhythmTab
import com.example.data.FocusTimerUiState
import com.example.data.GestureTriggerEvent
import com.example.data.GrowthStage
import com.example.data.InkDissolvePulse
import com.example.data.LightCharm
import com.example.data.LumiGesture
import com.example.data.LumiMindUiState
import com.example.data.LumiThought
import com.example.data.MindGazeTarget
import com.example.data.MindIntent
import com.example.data.PersonalityArchetype
import com.example.data.PlayToy
import com.example.data.SanctuaryMode
import com.example.data.TimeOfDayPhase
import com.example.data.TreatItem
import com.example.data.VoiceEmotion
import com.example.data.WeatherAmbience
import com.example.sensory.DeviceSensorState
import com.example.sensory.HapticCue
import com.example.sensory.SensoryFeedbackEngine
import com.example.sensory.SoundCue
import com.example.viewmodel.PendingTreatEvent
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

private enum class AutonomousBehavior {
    NONE,
    CURIOUS_PEEK,
    STRETCH,
    HAPPY_SPIN,
    DOZING,
    SOFT_NOD,
    PLAYFUL_WINK,
    DROWSY_BOB
}

@Composable
fun LivingCreatureCanvas(
    auraColor: AuraColor,
    mood: CompanionMood,
    timePhase: TimeOfDayPhase,
    isNapping: Boolean,
    activeMode: SanctuaryMode,
    selectedToy: PlayToy,
    pendingTreat: PendingTreatEvent?,
    onPetCompleted: (Boolean) -> Unit,
    onWakeFromNap: () -> Unit,
    onTreatConsumed: (TreatItem) -> Unit,
    onPlayAction: (PlayToy) -> Unit,
    modifier: Modifier = Modifier,
    previewOnly: Boolean = false,
    mindState: LumiMindUiState = LumiMindUiState.Idle,
    affectionTrait: Long = 20L,
    curiosityTrait: Long = 20L,
    calmTrait: Long = 20L,
    favoriteTreat: TreatItem? = null,
    onThoughtBubbleTapped: () -> Unit = {},
    equippedCharm: LightCharm = LightCharm.NONE,
    deviceState: DeviceSensorState = DeviceSensorState(),
    reunionEventId: Long = 0L,
    reunionIsLong: Boolean = false,
    isDeskMode: Boolean = false,
    sensoryEngine: SensoryFeedbackEngine? = null,
    isListeningVoice: Boolean = false,
    voiceLevel: Float = 0f,
    growthStage: GrowthStage = GrowthStage.SPROUT,
    personality: PersonalityArchetype = PersonalityArchetype.SPROUTING,
    gestureEvent: GestureTriggerEvent? = null,
    activeVoiceEmotion: VoiceEmotion? = null,
    onDoubleTapGesture: () -> Unit = {},
    evolutionCelebrationStage: GrowthStage? = null,
    weatherAmbience: WeatherAmbience = WeatherAmbience.CLEAR,
    rhythmTab: CompanionRhythmTab = CompanionRhythmTab.CLOCK,
    inkDissolvePulse: InkDissolvePulse? = null,
    focusTimerState: FocusTimerUiState = FocusTimerUiState(),
    breathingState: BreathingGuideUiState = BreathingGuideUiState()
) {
    val haptic = LocalHapticFeedback.current
    val canvasCd = stringResource(R.string.cd_lumi_canvas)

    val latestMode by rememberUpdatedState(activeMode)
    val latestToy by rememberUpdatedState(selectedToy)
    val latestMood by rememberUpdatedState(mood)
    val latestTimePhase by rememberUpdatedState(timePhase)
    val latestIsNapping by rememberUpdatedState(isNapping)
    val latestAura by rememberUpdatedState(auraColor)
    val latestMindState by rememberUpdatedState(mindState)
    val latestAffection by rememberUpdatedState(affectionTrait)
    val latestCuriosity by rememberUpdatedState(curiosityTrait)
    val latestCalm by rememberUpdatedState(calmTrait)
    val latestFavoriteTreat by rememberUpdatedState(favoriteTreat)
    val latestDeviceState by rememberUpdatedState(deviceState)
    val latestIsDeskMode by rememberUpdatedState(isDeskMode)
    val latestSensory by rememberUpdatedState(sensoryEngine)
    val latestIsListeningVoice by rememberUpdatedState(isListeningVoice)
    val latestVoiceLevel by rememberUpdatedState(voiceLevel)
    val latestGrowthStage by rememberUpdatedState(growthStage)
    val latestWeather by rememberUpdatedState(weatherAmbience)
    val latestRhythmTab by rememberUpdatedState(rhythmTab)
    val latestFocusState by rememberUpdatedState(focusTimerState)
    val latestBreathingState by rememberUpdatedState(breathingState)
    val latestOnPet by rememberUpdatedState(onPetCompleted)
    val latestOnWake by rememberUpdatedState(onWakeFromNap)
    val latestOnTreatConsumed by rememberUpdatedState(onTreatConsumed)
    val latestOnPlayAction by rememberUpdatedState(onPlayAction)
    val latestOnThoughtBubbleTapped by rememberUpdatedState(onThoughtBubbleTapped)
    val latestOnDoubleTapGesture by rememberUpdatedState(onDoubleTapGesture)

    fun triggerHaptic(cue: HapticCue, fallback: HapticFeedbackType = HapticFeedbackType.TextHandleMove) {
        val engine = latestSensory
        if (engine != null) {
            engine.playHaptic(cue)
        } else {
            haptic.performHapticFeedback(fallback)
        }
    }

    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var frameTick by remember { mutableLongStateOf(0L) }
    var timeSec by remember { mutableFloatStateOf(0f) }

    // Kinematics & 2nd-order jelly spring oscillators
    var posX by remember { mutableFloatStateOf(0f) }
    var posY by remember { mutableFloatStateOf(0f) }
    var velX by remember { mutableFloatStateOf(0f) }
    var velY by remember { mutableFloatStateOf(0f) }
    var squashX by remember { mutableFloatStateOf(1f) }
    var squashY by remember { mutableFloatStateOf(1f) }
    var squashVelX by remember { mutableFloatStateOf(0f) }
    var squashVelY by remember { mutableFloatStateOf(0f) }
    // 360-degree directional soft-body strain spring (e1 = A*cos(2θ), e2 = A*sin(2θ))
    var strainE1 by remember { mutableFloatStateOf(0f) }
    var strainE2 by remember { mutableFloatStateOf(0f) }
    var strainVelE1 by remember { mutableFloatStateOf(0f) }
    var strainVelE2 by remember { mutableFloatStateOf(0f) }
    var pullFaceX by remember { mutableFloatStateOf(0f) }
    var pullFaceY by remember { mutableFloatStateOf(0f) }
    var tiltDeg by remember { mutableFloatStateOf(0f) }
    var spinAngleDeg by remember { mutableFloatStateOf(0f) }
    var gazeX by remember { mutableFloatStateOf(0f) }
    var gazeY by remember { mutableFloatStateOf(0f) }
    var targetGazeX by remember { mutableFloatStateOf(0f) }
    var targetGazeY by remember { mutableFloatStateOf(0f) }
    var saccadeTimer by remember { mutableFloatStateOf(1.8f) }
    var idleGazeX by remember { mutableFloatStateOf(0f) }
    var idleGazeY by remember { mutableFloatStateOf(0f) }

    // Secondary follow-through inertia for charms & aura motifs + subtle sky parallax
    var followX by remember { mutableFloatStateOf(0f) }
    var followY by remember { mutableFloatStateOf(0f) }
    var followVelX by remember { mutableFloatStateOf(0f) }
    var followVelY by remember { mutableFloatStateOf(0f) }
    var parallaxX by remember { mutableFloatStateOf(0f) }
    var parallaxY by remember { mutableFloatStateOf(0f) }

    // Expressive dual-eye blink, double-blink, wink & drowsy half-lid timers
    var blinkTimer by remember { mutableFloatStateOf(2.4f) }
    var blinkProgress by remember { mutableFloatStateOf(0f) }
    var leftBlinkProgress by remember { mutableFloatStateOf(0f) }
    var rightBlinkProgress by remember { mutableFloatStateOf(0f) }
    var doubleBlinkPending by remember { mutableStateOf(false) }
    var winkSide by remember { mutableIntStateOf(1) }
    var drowsyLidAmount by remember { mutableFloatStateOf(0f) }
    var petHappyTimer by remember { mutableFloatStateOf(0f) }
    var eatingTimer by remember { mutableFloatStateOf(0f) }
    var eatingTreatKind by remember { mutableStateOf<TreatItem?>(null) }
    var surprisedTimer by remember { mutableFloatStateOf(0f) }
    var excitedTimer by remember { mutableFloatStateOf(0f) }
    var tickleTimer by remember { mutableFloatStateOf(0f) }
    var hugBlissTimer by remember { mutableFloatStateOf(0f) }
    var dizzyTimer by remember { mutableFloatStateOf(0f) }
    var reunionTimer by remember { mutableFloatStateOf(0f) }
    var carryingBody by remember { mutableStateOf(false) }

    // Multi-tap tickle & omnidirectional stretch drag detection
    var lastPokeMillis by remember { mutableLongStateOf(0L) }
    var pokeStreak by remember { mutableIntStateOf(0) }
    var petStrokeAccum by remember { mutableFloatStateOf(0f) }
    var activeFinger by remember { mutableStateOf<Offset?>(null) }
    var dragStartPos by remember { mutableStateOf<Offset?>(null) }
    var dragStartedOnBody by remember { mutableStateOf(false) }
    var lastStretchHapticLevel by remember { mutableIntStateOf(0) }

    // Autonomous behavior & inner mind deliberation timers
    var autoBehavior by remember { mutableStateOf(AutonomousBehavior.NONE) }
    var autoBehaviorTimer by remember { mutableFloatStateOf(0f) }
    var nextAutoBehaviorIn by remember { mutableFloatStateOf(3.4f) }
    var autoPeekDir by remember { mutableFloatStateOf(1f) }
    var autoStretchAngleRad by remember { mutableFloatStateOf(PI.toFloat() * 0.5f) }
    var zzzEmitTimer by remember { mutableFloatStateOf(1.4f) }
    var mindHesitationTimer by remember { mutableFloatStateOf(0f) }
    var mindActionTimer by remember { mutableFloatStateOf(0f) }
    var activeThoughtRef by remember { mutableStateOf<LumiThought?>(null) }

    // Living gesture choreography & voice-emotion glow timers
    var activeGesture by remember { mutableStateOf<LumiGesture?>(null) }
    var gestureTimer by remember { mutableFloatStateOf(0f) }
    var gestureDuration by remember { mutableFloatStateOf(1f) }
    var gestureEmotionTint by remember { mutableStateOf<VoiceEmotion?>(null) }
    var emotionAuraTimer by remember { mutableFloatStateOf(0f) }
    var starHopSecondTriggered by remember { mutableStateOf(false) }

    // Particles, ripples, toys, poetic sky layers
    val particles = remember { mutableStateListOf<SparkleParticle>() }
    val ripples = remember { mutableStateListOf<AuraRipple>() }
    val bubbles = remember { mutableStateListOf<BubbleEntity>() }
    var activeTreat by remember { mutableStateOf<ActiveTreatAnimation?>(null) }
    val lightBall = remember { LightBallState() }
    val firefly = remember { FireflyState() }
    var bubbleSpawnTimer by remember { mutableFloatStateOf(0f) }
    var bubblePopStreak by remember { mutableIntStateOf(0) }
    var fireflyCatchCooldown by remember { mutableFloatStateOf(0f) }

    val bokehOrbs = remember { createDefaultBokehOrbs() }
    val internalMotes = remember { createDefaultInternalMotes() }
    val shootingStar = remember { ShootingStarState() }
    val watercolorWash = remember { WatercolorTimeWashState() }
    val weatherState = remember { SeasonalWeatherState() }

    // Lumi's living curiosity toward the watercolor ink clock & focus timer
    var clockCuriosityTimer by remember { mutableFloatStateOf(0f) }
    var clockCuriosityX by remember { mutableFloatStateOf(0.5f) }
    var clockCuriosityY by remember { mutableFloatStateOf(0.24f) }
    var clockPeekBoost by remember { mutableFloatStateOf(0f) }
    var lastClockInterestTime by remember { mutableFloatStateOf(-10f) }

    val ambientMotes = remember {
        List(28) { idx ->
            val rng = Random(idx * 97 + 13)
            AmbientMote(
                normX = rng.nextFloat(),
                normY = rng.nextFloat(),
                speed = 0.4f + rng.nextFloat() * 0.9f,
                phase = rng.nextFloat() * twoPi(),
                sizeDp = 1.2f + rng.nextFloat() * 2.2f
            )
        }
    }

    fun homeCenter(): Offset {
        val w = canvasSize.width.toFloat().coerceAtLeast(1f)
        val h = canvasSize.height.toFloat().coerceAtLeast(1f)
        val verticalRatio = when {
            previewOnly -> 0.50f
            latestIsDeskMode -> 0.56f
            latestIsNapping -> 0.54f
            else -> 0.48f
        }
        return Offset(w * 0.5f, h * verticalRatio)
    }

    fun creatureRadius(): Float {
        val minDim = minOf(canvasSize.width, canvasSize.height).toFloat().coerceAtLeast(1f)
        return (minDim * if (previewOnly) 0.26f else 0.225f).coerceIn(72f, 175f)
    }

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
        0 -> PI.toFloat() * 0.5f // Vertical upward stretch
        1 -> 0f // Wide horizontal mochi stretch
        else -> (if (Random.nextBoolean()) 1f else -1f) * (PI.toFloat() * 0.21f) // Playful diagonal stretch
    }

    // Wake-up stretch when leaving nap mode
    var prevNapping by remember { mutableStateOf(isNapping) }
    LaunchedEffect(isNapping) {
        if (prevNapping && !isNapping) {
            autoBehavior = AutonomousBehavior.STRETCH
            autoStretchAngleRad = pickStretchAngleRad()
            autoBehaviorTimer = 1.45f
            spawnSymbols(Offset(posX, posY - creatureRadius() * 0.8f), 6, latestAura.haloGlow, ParticleShape.SPARKLE)
            latestSensory?.playSound(SoundCue.CURIOUS_NOTE)
        }
        prevNapping = isNapping
    }

    // Brisk device shake -> cute dizzy wobble & swirl
    LaunchedEffect(deviceState.shakeEventId) {
        if (deviceState.shakeEventId > 0L && !previewOnly && !latestIsNapping && !latestIsDeskMode) {
            dizzyTimer = 1.65f
            velX += (if (Random.nextBoolean()) 1f else -1f) * 260f
            velY -= 210f
            squashX = 1.24f
            squashY = 0.78f
            spawnRipple(Offset(posX, posY), creatureRadius() * 2.1f, latestAura.haloGlow, 0.52f)
            spawnSymbols(Offset(posX, posY - creatureRadius() * 0.6f), 8, latestAura.haloGlow, ParticleShape.SPARKLE)
            triggerHaptic(HapticCue.DIZZY_SHAKE, HapticFeedbackType.LongPress)
            latestSensory?.playSound(SoundCue.DIZZY_SWIRL)
        }
    }

    // Charging plug-in celebration shimmer
    var prevCharging by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(deviceState.isCharging) {
        val wasCharging = prevCharging
        prevCharging = deviceState.isCharging
        if (wasCharging == false && deviceState.isCharging && !previewOnly) {
            hugBlissTimer = maxOf(hugBlissTimer, 1.4f)
            velY -= 140f
            spawnRipple(Offset(posX, posY), creatureRadius() * 2.4f, Color(0xFFFFD873), 0.58f)
            spawnSymbols(Offset(posX, posY), 10, Color(0xFFFFD873), ParticleShape.SPARKLE, upwardDrift = 85f)
            triggerHaptic(HapticCue.CHARGE_GLOW, HapticFeedbackType.LongPress)
            latestSensory?.playSound(SoundCue.WARM_CHORD)
        }
    }

    // Reunion welcome choreography after being away
    LaunchedEffect(reunionEventId) {
        if (reunionEventId > 0L && !previewOnly) {
            reunionTimer = if (reunionIsLong) 2.4f else 1.5f
            excitedTimer = maxOf(excitedTimer, 1.8f)
            velY -= if (reunionIsLong) 310f else 220f
            squashX = 1.20f
            squashY = 0.82f
            val origin = if (posX == 0f && posY == 0f) homeCenter() else Offset(posX, posY)
            spawnRipple(origin, creatureRadius() * 2.5f, latestAura.cheekBlush, 0.54f)
            spawnSymbols(origin, if (reunionIsLong) 12 else 7, latestAura.cheekBlush, ParticleShape.HEART, upwardDrift = 75f)
            latestSensory?.playSound(SoundCue.REUNION_BELL)
        }
    }

    // React organically when Lumi's AI inner mind forms a new non-verbal thought
    val activeThoughtId = (mindState as? LumiMindUiState.Active)?.thought?.id
    LaunchedEffect(activeThoughtId) {
        val thought = (mindState as? LumiMindUiState.Active)?.thought
        activeThoughtRef = thought
        if (thought != null) {
            mindHesitationTimer = thought.hesitationSeconds
            mindActionTimer = 6.5f
            if (thought.intent == MindIntent.JOYFUL_WIGGLE && thought.hesitationSeconds < 0.3f) {
                velY -= 190f
                spawnRipple(Offset(posX, posY), creatureRadius() * 1.9f, latestAura.haloGlow, 0.42f)
            }
        }
    }

    // Play signature living gesture choreography (from voice response, double-tap, or Growth Chronicle)
    LaunchedEffect(gestureEvent?.id) {
        val ev = gestureEvent ?: return@LaunchedEffect
        if (previewOnly) return@LaunchedEffect
        val origin = if (posX == 0f && posY == 0f) homeCenter() else Offset(posX, posY)
        val r = creatureRadius()
        activeGesture = ev.gesture
        gestureDuration = ev.gesture.durationSec
        gestureTimer = ev.gesture.durationSec
        starHopSecondTriggered = false
        if (ev.emotion != null) {
            gestureEmotionTint = ev.emotion
            emotionAuraTimer = 3.2f
        }
        val accent = ev.emotion?.accentColor ?: latestAura.haloGlow

        if (evolutionCelebrationStage == null) {
            latestSensory?.playGestureReaction(ev.gesture, ev.emotion)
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
                spawnRipple(origin, r * 1.8f, accent, 0.46f)
                spawnSymbols(Offset(origin.x, origin.y - r * 0.6f), 5, accent, ParticleShape.SPARKLE, upwardDrift = 55f)
            }
            LumiGesture.SHY_SNUGGLE -> {
                petHappyTimer = maxOf(petHappyTimer, 1.75f)
                spawnRipple(origin, r * 2.0f, latestAura.cheekBlush, 0.50f)
                spawnSymbols(origin, 8, latestAura.cheekBlush, ParticleShape.HEART, upwardDrift = 58f)
            }
            LumiGesture.TWIRL_DANCE -> {
                excitedTimer = maxOf(excitedTimer, 1.45f)
                velY -= 260f
                spawnRipple(origin, r * 2.2f, accent, 0.52f)
                spawnSymbols(origin, 9, accent, ParticleShape.NOTE, upwardDrift = 72f)
                spawnSymbols(origin, 6, latestAura.haloGlow, ParticleShape.SPARKLE, upwardDrift = 65f)
            }
            LumiGesture.STAR_HOP -> {
                excitedTimer = maxOf(excitedTimer, 1.55f)
                velY -= 310f
                squashX = 0.86f
                squashY = 1.22f
                spawnRipple(origin, r * 2.3f, Color(0xFFFFD873), 0.56f)
                spawnSymbols(origin, 12, Color(0xFFFFD873), ParticleShape.SPARKLE, upwardDrift = 92f)
            }
            LumiGesture.COMFORT_GLOW -> {
                hugBlissTimer = maxOf(hugBlissTimer, 2.15f)
                spawnRipple(origin, r * 2.65f, accent, 0.56f)
                spawnRipple(origin, r * 2.05f, latestAura.cheekBlush, 0.44f)
                spawnSymbols(origin, 8, accent, ParticleShape.HEART, upwardDrift = 48f)
            }
        }
    }

    // Celebratory luminous bloom when Lumi evolves to a new growth stage
    LaunchedEffect(evolutionCelebrationStage) {
        val stage = evolutionCelebrationStage ?: return@LaunchedEffect
        if (previewOnly) return@LaunchedEffect
        val origin = if (posX == 0f && posY == 0f) homeCenter() else Offset(posX, posY)
        val r = creatureRadius()
        excitedTimer = maxOf(excitedTimer, 2.4f)
        velY -= 280f
        spawnRipple(origin, r * 3.1f, Color(0xFFFFD873), 0.68f)
        spawnRipple(origin, r * 2.4f, latestAura.haloGlow, 0.62f)
        spawnSymbols(origin, 18, Color(0xFFFFD873), ParticleShape.SPARKLE, upwardDrift = 105f)
        spawnSymbols(origin, 8, latestAura.cheekBlush, ParticleShape.HEART, upwardDrift = 75f)
        latestSensory?.playEvolutionCelebration()
    }

    // Incoming treat flight
    LaunchedEffect(pendingTreat?.id) {
        val event = pendingTreat ?: return@LaunchedEffect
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

    // Mode & toy resets
    LaunchedEffect(activeMode, selectedToy) {
        if (activeMode != SanctuaryMode.PLAY) {
            lightBall.active = false
            firefly.active = false
            firefly.trail.clear()
            bubbles.clear()
        } else {
            when (selectedToy) {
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
    }

    // React to watercolor ink dissolves emitted when clock/timer digits change or are tapped
    LaunchedEffect(inkDissolvePulse?.id) {
        val pulse = inkDissolvePulse ?: return@LaunchedEffect
        val isFocusRunning = latestRhythmTab == CompanionRhythmTab.FOCUS && latestFocusState.isRunning
        val (primaryInk, secondaryInk) = resolveTimeInkPigments(
            timePhase = latestTimePhase,
            isNapping = latestIsNapping,
            isFocusRunning = isFocusRunning,
            focusProgress = latestFocusState.progressFraction,
            auraColor = latestAura
        )
        watercolorWash.emitInkDissolve(
            normX = pulse.normX,
            normY = pulse.normY,
            isMajor = pulse.isMajorTick,
            isUserTap = pulse.isUserTap,
            primaryColor = primaryInk,
            secondaryColor = secondaryInk
        )

        if (!previewOnly && latestIsDeskMode && !latestIsNapping &&
            !(latestRhythmTab == CompanionRhythmTab.BREATHE && latestBreathingState.isRunning)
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
                    // Calm, non-distracting nod of quiet encouragement when a focus minute dissolves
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
                    // Curious upward peek + head tilt to watch the dissolving digit and falling droplets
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

    // 60fps Non-Verbal Physics & Autonomous Behavior Loop
    LaunchedEffect(Unit) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                val dt = if (lastNanos == 0L) 0.016f
                else ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                lastNanos = frameNanos
                timeSec += dt
                frameTick = frameNanos

                if (canvasSize.width == 0 || canvasSize.height == 0) return@withFrameNanos

                val home = homeCenter()
                val radius = creatureRadius()
                val currentFloorY = canvasSize.height * (if (previewOnly) 0.78f else 0.68f)
                if (posX == 0f && posY == 0f) {
                    posX = home.x
                    posY = home.y
                    followX = home.x
                    followY = home.y
                }

                // Update quiet night shooting stars, watercolor time wash & seasonal weather particles
                shootingStar.update(dt, latestIsNapping || latestTimePhase == TimeOfDayPhase.NIGHT)
                watercolorWash.update(dt, isRhythmActive = latestIsDeskMode)
                weatherState.update(
                    dt = dt,
                    weather = latestWeather,
                    width = canvasSize.width.toFloat(),
                    height = canvasSize.height.toFloat(),
                    creatureCenter = Offset(posX, posY),
                    creatureRadius = radius,
                    floorY = currentFloorY
                )
                if (clockCuriosityTimer > 0f) {
                    clockCuriosityTimer = (clockCuriosityTimer - dt).coerceAtLeast(0f)
                }
                if (clockPeekBoost > 0f) {
                    clockPeekBoost = (clockPeekBoost - dt * 0.55f).coerceAtLeast(0f)
                }

                // Autonomous life behavior scheduler (when idle in HOME mode)
                val busyWithInteraction = activeFinger != null ||
                    activeTreat != null ||
                    eatingTimer > 0f ||
                    petHappyTimer > 0f ||
                    hugBlissTimer > 0f ||
                    tickleTimer > 0f ||
                    latestIsListeningVoice ||
                    latestMode == SanctuaryMode.PLAY

                if (latestIsNapping) {
                    autoBehavior = AutonomousBehavior.DOZING
                    autoBehaviorTimer = 1f
                } else if (busyWithInteraction) {
                    if (autoBehavior == AutonomousBehavior.DOZING ||
                        autoBehavior == AutonomousBehavior.CURIOUS_PEEK ||
                        autoBehavior == AutonomousBehavior.DROWSY_BOB
                    ) {
                        autoBehavior = AutonomousBehavior.NONE
                        autoBehaviorTimer = 0f
                    }
                } else {
                    if (autoBehaviorTimer > 0f) {
                        autoBehaviorTimer = (autoBehaviorTimer - dt).coerceAtLeast(0f)
                        if (autoBehaviorTimer == 0f) {
                            autoBehavior = AutonomousBehavior.NONE
                            nextAutoBehaviorIn = 3.2f + Random.nextFloat() * 3.8f
                        }
                    } else {
                        nextAutoBehaviorIn -= dt
                        if (nextAutoBehaviorIn <= 0f) {
                            val roll = Random.nextFloat()
                            val calmBias = ((latestCalm - 20L).coerceAtLeast(0L) / 220f).coerceIn(0f, 0.22f)
                            val curiosityBias = ((latestCuriosity - 20L).coerceAtLeast(0L) / 220f).coerceIn(0f, 0.22f)
                            when {
                                (latestTimePhase == TimeOfDayPhase.NIGHT || calmBias > 0.14f) && roll < (0.26f + calmBias * 0.6f) -> {
                                    autoBehavior = AutonomousBehavior.DROWSY_BOB
                                    autoBehaviorTimer = 2.6f
                                }
                                (latestTimePhase == TimeOfDayPhase.NIGHT || calmBias > 0.16f) && roll < (0.44f + calmBias) -> {
                                    autoBehavior = AutonomousBehavior.DOZING
                                    autoBehaviorTimer = 4.2f
                                }
                                latestTimePhase == TimeOfDayPhase.MORNING && roll < 0.42f -> {
                                    autoBehavior = AutonomousBehavior.STRETCH
                                    autoStretchAngleRad = pickStretchAngleRad()
                                    autoBehaviorTimer = 1.45f
                                }
                                roll < (0.24f + curiosityBias * 0.5f) -> {
                                    autoBehavior = AutonomousBehavior.SOFT_NOD
                                    autoBehaviorTimer = 1.15f
                                }
                                roll < (0.40f + curiosityBias * 0.6f) -> {
                                    autoBehavior = AutonomousBehavior.PLAYFUL_WINK
                                    winkSide = if (Random.nextBoolean()) 1 else -1
                                    autoBehaviorTimer = 0.85f
                                }
                                roll < (0.62f + curiosityBias) -> {
                                    autoBehavior = AutonomousBehavior.CURIOUS_PEEK
                                    autoPeekDir = if (Random.nextBoolean()) 1f else -1f
                                    autoBehaviorTimer = 2.5f
                                    spawnSymbols(
                                        Offset(posX + autoPeekDir * radius * 0.72f, posY - radius * 0.85f),
                                        1,
                                        latestAura.bodyCore,
                                        ParticleShape.QUESTION,
                                        upwardDrift = 32f
                                    )
                                }
                                roll < 0.82f -> {
                                    autoBehavior = AutonomousBehavior.STRETCH
                                    autoStretchAngleRad = pickStretchAngleRad()
                                    autoBehaviorTimer = 1.45f
                                }
                                else -> {
                                    autoBehavior = AutonomousBehavior.HAPPY_SPIN
                                    autoBehaviorTimer = 0.95f
                                    velY -= 260f
                                    spawnRipple(Offset(posX, posY), radius * 1.95f, latestAura.haloGlow, 0.42f)
                                    spawnSymbols(
                                        Offset(posX, posY - radius * 0.7f),
                                        2,
                                        latestAura.bodyCore,
                                        ParticleShape.NOTE,
                                        upwardDrift = 60f
                                    )
                                }
                            }
                        }
                    }
                }

                // Advance inner mind deliberation -> intentional action
                val prevHesitation = mindHesitationTimer
                if (mindHesitationTimer > 0f) {
                    mindHesitationTimer = (mindHesitationTimer - dt).coerceAtLeast(0f)
                    if (prevHesitation > 0f && mindHesitationTimer == 0f) {
                        val thought = activeThoughtRef
                        if (thought != null && !latestIsNapping) {
                            when (thought.intent) {
                                MindIntent.HESITATE_THEN_APPROACH, MindIntent.SEEK_AFFECTION -> {
                                    velY -= 160f
                                    spawnRipple(Offset(posX, posY), radius * 1.9f, latestAura.cheekBlush, 0.40f)
                                }
                                MindIntent.INVITE_PLAY, MindIntent.JOYFUL_WIGGLE -> {
                                    velY -= 210f
                                    spawnSymbols(Offset(posX, posY - radius * 0.6f), 3, latestAura.bodyCore, ParticleShape.NOTE)
                                }
                                MindIntent.CRAVE_TREAT -> {
                                    velY -= 120f
                                }
                                else -> Unit
                            }
                        }
                    }
                } else if (mindActionTimer > 0f) {
                    mindActionTimer = (mindActionTimer - dt).coerceAtLeast(0f)
                }

                // Target position & gaze
                val dev = latestDeviceState
                val isLowBattery = !dev.isCharging && dev.batteryPercent < 20
                val currentThought = (latestMindState as? LumiMindUiState.Active)?.thought
                val mindEnergyBoost = currentThought?.energyLevel ?: 0.55f
                val calmSlowdown = (1f - ((latestCalm - 20L).coerceAtLeast(0L) / 260f)).coerceIn(0.75f, 1.0f)
                val powerSlowdown = when {
                    isLowBattery -> 0.72f
                    dev.isCharging -> 1.08f
                    else -> 1f
                }
                val floatSpeed = if (latestIsNapping || autoBehavior == AutonomousBehavior.DOZING || latestIsDeskMode) {
                    1.05f * powerSlowdown
                } else {
                    (1.55f + mindEnergyBoost * 0.75f) * calmSlowdown * powerSlowdown
                }
                val floatAmp = if (latestIsNapping || autoBehavior == AutonomousBehavior.DOZING) {
                    radius * 0.04f
                } else {
                    radius * (0.07f + mindEnergyBoost * 0.03f) * if (isLowBattery) 0.75f else 1f
                }
                val tiltScale = when {
                    previewOnly || latestIsNapping -> 0.12f
                    latestIsDeskMode -> 0.22f
                    else -> 1f
                }
                val gravityDriftX = (dev.tiltX * radius * 0.88f * tiltScale)
                    .coerceIn(-canvasSize.width * 0.28f, canvasSize.width * 0.28f)
                val gravityDriftY = (dev.tiltY * radius * 0.42f * tiltScale)
                    .coerceIn(-canvasSize.height * 0.14f, canvasSize.height * 0.14f)
                var targetX = home.x + gravityDriftX
                var targetY = home.y + gravityDriftY + sin(timeSec * floatSpeed) * floatAmp

                val finger = activeFinger
                if (carryingBody && finger != null) {
                    // Elastic mochi tether: Lumi follows ~62% toward your finger while staying softly anchored to home
                    val dxHome = finger.x - home.x
                    val dyHome = finger.y - home.y
                    targetX = (home.x + dxHome * 0.62f).coerceIn(radius * 0.82f, canvasSize.width - radius * 0.82f)
                    targetY = (home.y + dyHome * 0.62f).coerceIn(canvasSize.height * 0.16f, canvasSize.height * 0.72f)
                    targetGazeX = ((finger.x - posX) / (radius * 1.35f)).coerceIn(-1f, 1f)
                    targetGazeY = ((finger.y - posY) / (radius * 1.35f)).coerceIn(-1f, 1f)
                } else if (finger != null && latestMode != SanctuaryMode.PLAY) {
                    val affectionPull = (0.85f + ((latestAffection - 20L).coerceAtLeast(0L) / 160f)).coerceIn(0.85f, 1.25f)
                    val dx = finger.x - home.x
                    val dy = finger.y - home.y
                    targetX = home.x + dx.coerceIn(-radius * affectionPull, radius * affectionPull)
                    targetY = home.y + dy.coerceIn(-radius * 0.75f, radius * 0.75f)
                    targetGazeX = (dx / (radius * 1.4f)).coerceIn(-1f, 1f)
                    targetGazeY = (dy / (radius * 1.4f)).coerceIn(-1f, 1f)
                } else if (latestMode == SanctuaryMode.PLAY && latestToy == PlayToy.LIGHT_BALL && lightBall.active) {
                    val chaseX = (lightBall.x - home.x).coerceIn(-canvasSize.width * 0.30f, canvasSize.width * 0.30f)
                    val chaseY = (lightBall.y - home.y).coerceIn(-canvasSize.height * 0.18f, canvasSize.height * 0.18f)
                    targetX = home.x + chaseX * 0.74f
                    targetY = home.y + chaseY * 0.58f
                    targetGazeX = ((lightBall.x - posX) / (radius * 1.9f)).coerceIn(-1f, 1f)
                    targetGazeY = ((lightBall.y - posY) / (radius * 1.9f)).coerceIn(-1f, 1f)
                } else if (latestMode == SanctuaryMode.PLAY && latestToy == PlayToy.FIREFLY_CHASE && firefly.active) {
                    val fx = firefly.x.coerceIn(radius * 1.1f, canvasSize.width - radius * 1.1f)
                    val fy = firefly.y.coerceIn(canvasSize.height * 0.20f, canvasSize.height * 0.70f)
                    targetX = fx
                    targetY = fy
                    targetGazeX = ((firefly.x - posX) / (radius * 1.5f)).coerceIn(-1f, 1f)
                    targetGazeY = ((firefly.y - posY) / (radius * 1.5f)).coerceIn(-1f, 1f)
                } else if (latestIsDeskMode &&
                    latestRhythmTab == CompanionRhythmTab.BREATHE &&
                    latestBreathingState.isRunning
                ) {
                    // Synchronized serene breathing posture right in the center of the breathing halo
                    val breathEased = 0.5f - 0.5f * cos(latestBreathingState.phaseProgress.coerceIn(0f, 1f) * PI.toFloat())
                    val breathLift = when (latestBreathingState.phase) {
                        BreathingPhase.INHALE -> -radius * 0.10f * breathEased
                        BreathingPhase.HOLD -> -radius * 0.10f
                        BreathingPhase.EXHALE -> -radius * 0.10f * (1f - breathEased)
                    }
                    targetX = home.x
                    targetY = home.y + breathLift
                    targetGazeX = 0f
                    targetGazeY = -0.02f
                } else if (latestIsDeskMode && clockCuriosityTimer > 0f && !latestIsNapping) {
                    // Lumi notices the dissolving ink clock, peeks gently upward, and follows falling ink droplets!
                    val trackedDrop = watercolorWash.latestTrackedDropletPosition(
                        canvasSize.width.toFloat(),
                        canvasSize.height.toFloat()
                    )
                    val lookPt = trackedDrop ?: Offset(
                        clockCuriosityX * canvasSize.width.toFloat(),
                        clockCuriosityY * canvasSize.height.toFloat()
                    )
                    targetGazeX = ((lookPt.x - posX) / (radius * 1.85f)).coerceIn(-0.85f, 0.85f)
                    targetGazeY = ((lookPt.y - posY) / (radius * 1.55f)).coerceIn(-0.92f, 0.35f)
                    targetX = home.x + ((lookPt.x - home.x) * 0.08f).coerceIn(-radius * 0.22f, radius * 0.22f)
                    targetY = home.y - radius * 0.13f * clockPeekBoost + sin(timeSec * floatSpeed) * (floatAmp * 0.65f)
                } else if (latestIsListeningVoice) {
                    // Attentive forward gaze while listening closely to the owner's voice
                    targetX = home.x
                    targetY = home.y - radius * 0.06f + sin(timeSec * 3.0f) * (radius * 0.03f)
                    targetGazeX = 0f
                    targetGazeY = -0.06f
                } else if (latestMindState is LumiMindUiState.Thinking) {
                    // Subtle contemplative upward-sideways gaze while thinking
                    targetGazeX = 0.42f
                    targetGazeY = -0.35f
                } else if (currentThought != null && mindActionTimer > 0f && !latestIsNapping) {
                    if (mindHesitationTimer > 0f) {
                        // Thoughtful hesitation pause: steady gaze observing the user
                        targetGazeX = 0.15f * sin(timeSec * 1.6f)
                        targetGazeY = -0.08f
                    } else {
                        // Intentional gaze & posture driven by Lumi's AI inner mind
                        when (currentThought.gazeTarget) {
                            MindGazeTarget.USER -> {
                                targetGazeX = 0f
                                targetGazeY = -0.04f
                            }
                            MindGazeTarget.FEED_DOCK -> {
                                targetGazeX = -0.32f
                                targetGazeY = 0.76f
                                targetX = home.x - radius * 0.18f
                            }
                            MindGazeTarget.PLAY_DOCK -> {
                                targetGazeX = 0.36f
                                targetGazeY = 0.74f
                                targetX = home.x + radius * 0.20f
                            }
                            MindGazeTarget.SKY -> {
                                targetGazeX = 0.28f
                                targetGazeY = -0.68f
                                targetY -= radius * 0.14f
                            }
                            MindGazeTarget.SIDE_PEEK -> {
                                targetGazeX = 0.74f
                                targetGazeY = -0.22f
                                targetX = home.x + radius * 0.24f
                            }
                            MindGazeTarget.SOFT_DOWN -> {
                                targetGazeX = 0f
                                targetGazeY = 0.36f
                            }
                        }
                        if (currentThought.intent == MindIntent.SEEK_AFFECTION ||
                            currentThought.intent == MindIntent.HESITATE_THEN_APPROACH
                        ) {
                            targetY -= radius * 0.10f
                        }
                    }
                } else if (autoBehavior == AutonomousBehavior.CURIOUS_PEEK) {
                    targetX = home.x + autoPeekDir * radius * 0.28f
                    targetGazeX = autoPeekDir * 0.78f
                    targetGazeY = -0.36f
                } else if (autoBehavior == AutonomousBehavior.SOFT_NOD) {
                    val nodP = (1f - (autoBehaviorTimer / 1.15f)).coerceIn(0f, 1f)
                    val nodWave = sin(nodP * twoPi() * 2f)
                    targetY += nodWave * (radius * 0.085f)
                    targetGazeX = 0f
                    targetGazeY = nodWave * 0.24f
                } else if (autoBehavior == AutonomousBehavior.PLAYFUL_WINK) {
                    targetGazeX = winkSide * 0.14f
                    targetGazeY = -0.06f
                } else if (autoBehavior == AutonomousBehavior.DROWSY_BOB) {
                    val bobP = (1f - (autoBehaviorTimer / 2.6f)).coerceIn(0f, 1f)
                    // Slow heavy droop then gentle startled wake catch
                    val droop = if (bobP < 0.74f) {
                        sin((bobP / 0.74f) * (Math.PI.toFloat() * 0.5f))
                    } else {
                        val recover = (bobP - 0.74f) / 0.26f
                        (1f - recover) * 0.6f - sin(recover * Math.PI.toFloat()) * 0.28f
                    }
                    targetY += droop * (radius * 0.14f)
                    targetGazeX = 0f
                    targetGazeY = droop * 0.44f
                } else {
                    // Weather curiosity: glance at nearby drifting sakura/leaves/fireflies/snow, or up at rain dew-shield
                    val curiousWeatherPt = if (!latestIsNapping && !previewOnly) {
                        weatherState.nearestCuriousParticle(
                            weather = latestWeather,
                            creatureCenter = Offset(posX, posY),
                            width = canvasSize.width.toFloat(),
                            height = canvasSize.height.toFloat(),
                            maxDist = radius * 2.5f
                        )
                    } else null

                    if (latestWeather == WeatherAmbience.GENTLE_RAIN && weatherState.rainShieldGlow > 0.45f && !latestIsNapping) {
                        targetGazeX = sin(timeSec * 1.4f) * 0.16f
                        targetGazeY = -0.42f
                    } else if (curiousWeatherPt != null && sin(timeSec * 0.55f) > 0.25f) {
                        targetGazeX = ((curiousWeatherPt.x - posX) / (radius * 2.1f)).coerceIn(-0.72f, 0.72f)
                        targetGazeY = ((curiousWeatherPt.y - posY) / (radius * 2.1f)).coerceIn(-0.68f, 0.52f)
                    } else {
                        // Lifelike micro-saccades: eyes dart smoothly to natural focal points, then rest
                        saccadeTimer -= dt
                        if (saccadeTimer <= 0f) {
                            val roll = Random.nextFloat()
                            when {
                                roll < 0.44f -> {
                                    // Attentive eye contact with gentle micro-variance
                                    idleGazeX = (Random.nextFloat() - 0.5f) * 0.14f
                                    idleGazeY = (Random.nextFloat() - 0.5f) * 0.10f
                                    saccadeTimer = 1.6f + Random.nextFloat() * 2.2f
                                }
                                roll < 0.72f -> {
                                    // Curious glance sideways / slightly up (e.g., toward moon or sun rays)
                                    idleGazeX = (if (Random.nextBoolean()) 1f else -1f) * (0.34f + Random.nextFloat() * 0.34f)
                                    idleGazeY = -0.14f - Random.nextFloat() * 0.26f
                                    saccadeTimer = 1.2f + Random.nextFloat() * 1.6f
                                }
                                else -> {
                                    // Soft contemplative downward glance
                                    idleGazeX = (Random.nextFloat() - 0.5f) * 0.32f
                                    idleGazeY = 0.14f + Random.nextFloat() * 0.18f
                                    saccadeTimer = 1.3f + Random.nextFloat() * 1.5f
                                }
                            }
                        }
                        targetGazeX = idleGazeX
                        targetGazeY = idleGazeY
                    }
                }

                // Active living gesture choreography kinematics
                val gestureNow = activeGesture
                val gestureProgress = if (gestureNow != null && gestureDuration > 0f) {
                    (1f - (gestureTimer / gestureDuration)).coerceIn(0f, 1f)
                } else {
                    0f
                }
                if (gestureNow != null && gestureTimer > 0f) {
                    when (gestureNow) {
                        LumiGesture.NOD_YES -> {
                            // Two gentle vertical nodding bobs
                            targetY += sin(gestureProgress * twoPi() * 2f) * (radius * 0.16f)
                            targetGazeX = 0f
                            targetGazeY = sin(gestureProgress * twoPi() * 2f) * 0.34f
                        }
                        LumiGesture.CURIOUS_LEAN -> {
                            targetX += radius * 0.14f
                            targetY -= radius * 0.08f
                            targetGazeX = 0.28f
                            targetGazeY = -0.10f
                        }
                        LumiGesture.SHY_SNUGGLE -> {
                            targetX += sin(gestureProgress * twoPi() * 2f) * (radius * 0.14f)
                            targetY += radius * 0.04f
                            targetGazeX = -sin(gestureProgress * twoPi() * 2f) * 0.25f
                            targetGazeY = 0.22f
                        }
                        LumiGesture.STAR_HOP -> {
                            if (!starHopSecondTriggered && gestureProgress >= 0.48f) {
                                starHopSecondTriggered = true
                                velY -= 295f
                                squashX = 0.86f
                                squashY = 1.22f
                                spawnRipple(Offset(posX, posY), radius * 2.1f, latestAura.haloGlow, 0.48f)
                                spawnSymbols(Offset(posX, posY - radius * 0.4f), 8, Color(0xFFFFD873), ParticleShape.SPARKLE, upwardDrift = 85f)
                            }
                        }
                        LumiGesture.COMFORT_GLOW -> {
                            targetY += sin(gestureProgress * twoPi()) * (radius * 0.06f)
                            targetGazeX = 0f
                            targetGazeY = -0.02f
                        }
                        LumiGesture.TWIRL_DANCE -> {
                            targetY -= sin(gestureProgress * Math.PI.toFloat()) * (radius * 0.18f)
                        }
                    }
                }

                // Spring physics
                val stiffness = when {
                    carryingBody -> 48f
                    latestMode == SanctuaryMode.PLAY && latestToy == PlayToy.FIREFLY_CHASE -> 28f
                    else -> 22f
                }
                val damping = if (carryingBody) 9.5f else 6.0f
                velX += ((targetX - posX) * stiffness - velX * damping) * dt
                velY += ((targetY - posY) * stiffness - velY * damping) * dt
                posX += velX * dt
                posY += velY * dt

                // Secondary inertia follow-through for charms & aura rings
                followVelX += ((posX - followX) * 28f - followVelX * 7.2f) * dt
                followVelY += ((posY - followY) * 28f - followVelY * 7.2f) * dt
                followX += followVelX * dt
                followY += followVelY * dt

                // Subtle device-tilt parallax for distant sky depth
                val targetParallaxX = (dev.tiltX * 26f * tiltScale).coerceIn(-28f, 28f)
                val targetParallaxY = (dev.tiltY * 18f * tiltScale).coerceIn(-20f, 20f)
                parallaxX += (targetParallaxX - parallaxX) * (5.5f * dt).coerceAtMost(1f)
                parallaxY += (targetParallaxY - parallaxY) * (5.5f * dt).coerceAtMost(1f)

                // Natural asymmetric breathing curve (smooth inhale, slightly longer serene exhale)
                val breathRate = if (latestIsNapping || autoBehavior == AutonomousBehavior.DOZING) 1.18f else 2.05f
                val breathAmp = if (latestIsNapping || autoBehavior == AutonomousBehavior.DOZING) 0.044f else 0.025f
                val breathWave = sin(timeSec * breathRate) + 0.24f * sin(timeSec * breathRate * 2f - 0.65f)
                val breath = 1f + breathWave * breathAmp
                val blinkMicroDip = blinkProgress * 0.024f
                var desiredSX = breath + blinkMicroDip
                var desiredSY = (2f - breath) - blinkMicroDip

                when {
                    carryingBody -> {
                        // Directional 360-degree stretch is driven by the nematic strain spring below
                        desiredSX = 1f
                        desiredSY = 1f
                    }
                    latestIsDeskMode && latestRhythmTab == CompanionRhythmTab.BREATHE && latestBreathingState.isRunning -> {
                        // Smooth guided breathing expansion & contraction synced with the breathing ring
                        val eased = 0.5f - 0.5f * cos(latestBreathingState.phaseProgress.coerceIn(0f, 1f) * PI.toFloat())
                        val breathScale = when (latestBreathingState.phase) {
                            BreathingPhase.INHALE -> 0.92f + eased * 0.25f
                            BreathingPhase.HOLD -> 1.17f + sin(timeSec * 2.6f) * 0.014f
                            BreathingPhase.EXHALE -> 1.17f - eased * 0.25f
                        }
                        desiredSX = breathScale
                        desiredSY = breathScale
                    }
                    gestureNow == LumiGesture.CURIOUS_LEAN && gestureTimer > 0f -> {
                        val leanSwell = 1.07f + sin(gestureProgress * Math.PI.toFloat()) * 0.05f
                        desiredSX = leanSwell
                        desiredSY = leanSwell
                    }
                    gestureNow == LumiGesture.NOD_YES && gestureTimer > 0f -> {
                        val nodBounce = sin(gestureProgress * twoPi() * 2f) * 0.07f
                        desiredSX = 1f + nodBounce
                        desiredSY = 1f - nodBounce
                    }
                    gestureNow == LumiGesture.SHY_SNUGGLE && gestureTimer > 0f -> {
                        desiredSX = 1.08f
                        desiredSY = 0.94f
                    }
                    gestureNow == LumiGesture.COMFORT_GLOW && gestureTimer > 0f -> {
                        val comfortSwell = 1.11f + sin(timeSec * 3.2f) * 0.035f
                        desiredSX = comfortSwell
                        desiredSY = comfortSwell
                    }
                    autoBehavior == AutonomousBehavior.SOFT_NOD -> {
                        val nodP = (1f - (autoBehaviorTimer / 1.15f)).coerceIn(0f, 1f)
                        val nodSq = sin(nodP * twoPi() * 2f) * 0.045f
                        desiredSX = 1f + nodSq
                        desiredSY = 1f - nodSq
                    }
                    autoBehavior == AutonomousBehavior.DROWSY_BOB -> {
                        desiredSX = breath + 0.035f
                        desiredSY = (2f - breath) - 0.035f
                    }
                    hugBlissTimer > 0f -> {
                        val swell = 1.10f + sin(timeSec * 4.5f) * 0.03f
                        desiredSX = swell
                        desiredSY = swell
                    }
                    tickleTimer > 0f -> {
                        val gig = sin(timeSec * 30f) * 0.11f
                        desiredSX = 1f + gig
                        desiredSY = 1f - gig
                    }
                    autoBehavior == AutonomousBehavior.STRETCH -> {
                        // Autonomous vertical, horizontal, and diagonal stretches use the directional strain spring
                        desiredSX = 1f
                        desiredSY = 1f
                    }
                    latestIsListeningVoice -> {
                        val voicePulse = latestVoiceLevel.coerceIn(0f, 1f) * 0.065f
                        desiredSX = breath + voicePulse
                        desiredSY = (2f - breath) + voicePulse
                    }
                    eatingTimer > 0f -> {
                        when (eatingTreatKind) {
                            TreatItem.MOON_JELLY -> {
                                val jelly = sin(timeSec * 22f) * 0.16f
                                desiredSX = 1f + jelly
                                desiredSY = 1f - jelly
                            }
                            TreatItem.WARM_MILK -> {
                                desiredSX = 1.11f
                                desiredSY = 1.07f
                            }
                            else -> {
                                val munch = sin(timeSec * 24f) * 0.08f
                                desiredSX = 1f + munch
                                desiredSY = 1f - munch
                            }
                        }
                    }
                }

                // 2nd-order damped harmonic spring for organic jelly squash & bounce
                squashVelX += ((desiredSX - squashX) * 115f - squashVelX * 13.5f) * dt
                squashVelY += ((desiredSY - squashY) * 115f - squashVelY * 13.5f) * dt
                squashX = (squashX + squashVelX * dt).coerceIn(0.68f, 1.38f)
                squashY = (squashY + squashVelY * dt).coerceIn(0.68f, 1.38f)

                // 360-degree directional soft-body strain target (finger pull, varied stretches, velocity motion)
                var targetE1 = 0f
                var targetE2 = 0f
                var targetPullFaceX = 0f
                var targetPullFaceY = 0f

                if (carryingBody && finger != null) {
                    val pullDx = (finger.x - posX) + (finger.x - home.x) * 0.28f
                    val pullDy = (finger.y - posY) + (finger.y - home.y) * 0.28f
                    val pullDist = hypot(pullDx, pullDy)
                    if (pullDist > 6f) {
                        val pullAngle = atan2(pullDy, pullDx)
                        val pullMag = ((pullDist / (radius * 2.1f)).coerceIn(0f, 1.38f) * 0.40f).coerceIn(0.08f, 0.54f)
                        targetE1 = pullMag * cos(2f * pullAngle)
                        targetE2 = pullMag * sin(2f * pullAngle)
                        val faceShiftMag = (pullMag * radius * 0.30f).coerceAtMost(radius * 0.16f)
                        targetPullFaceX = cos(pullAngle) * faceShiftMag
                        targetPullFaceY = sin(pullAngle) * faceShiftMag
                    }
                } else if (autoBehavior == AutonomousBehavior.STRETCH && autoBehaviorTimer > 0f) {
                    val stretchPhase = sin(((1.45f - autoBehaviorTimer) / 1.45f).coerceIn(0f, 1f) * PI.toFloat())
                    val stretchMag = stretchPhase * 0.30f
                    targetE1 = stretchMag * cos(2f * autoStretchAngleRad)
                    targetE2 = stretchMag * sin(2f * autoStretchAngleRad)
                } else {
                    var appliedPreStretch = false
                    if (finger != null && dragStartedOnBody && latestMode != SanctuaryMode.PLAY) {
                        val dx = finger.x - posX
                        val dy = finger.y - posY
                        val d = hypot(dx, dy)
                        if (d > radius * 0.32f) {
                            val a = atan2(dy, dx)
                            val m = ((d - radius * 0.32f) / (radius * 1.35f)).coerceIn(0f, 0.20f)
                            targetE1 = m * cos(2f * a)
                            targetE2 = m * sin(2f * a)
                            targetPullFaceX = cos(a) * (m * radius * 0.24f)
                            targetPullFaceY = sin(a) * (m * radius * 0.24f)
                            appliedPreStretch = true
                        }
                    }
                    if (!appliedPreStretch) {
                        val speed = hypot(velX, velY)
                        if (speed > 65f) {
                            val velAngle = atan2(velY, velX)
                            val velMag = ((speed - 65f) / 720f).coerceIn(0f, 0.24f)
                            targetE1 = velMag * cos(2f * velAngle)
                            targetE2 = velMag * sin(2f * velAngle)
                        }
                    }
                }

                // Springy 2nd-order directional recoil: releasing a horizontal stretch naturally boings vertically!
                val strainStiff = if (carryingBody) 128f else 158f
                val strainDamp = if (carryingBody) 15.5f else 8.6f
                strainVelE1 += ((targetE1 - strainE1) * strainStiff - strainVelE1 * strainDamp) * dt
                strainVelE2 += ((targetE2 - strainE2) * strainStiff - strainVelE2 * strainDamp) * dt
                strainE1 = (strainE1 + strainVelE1 * dt).coerceIn(-0.62f, 0.62f)
                strainE2 = (strainE2 + strainVelE2 * dt).coerceIn(-0.62f, 0.62f)
                pullFaceX += (targetPullFaceX - pullFaceX) * (12f * dt).coerceAtMost(1f)
                pullFaceY += (targetPullFaceY - pullFaceY) * (12f * dt).coerceAtMost(1f)

                // Tilt & joyful 360° spin (autonomous or TWIRL_DANCE gesture)
                if (gestureNow == LumiGesture.TWIRL_DANCE && gestureTimer > 0f) {
                    spinAngleDeg = gestureProgress * 360f
                } else if (autoBehavior == AutonomousBehavior.HAPPY_SPIN && autoBehaviorTimer > 0f) {
                    val progress = (1f - (autoBehaviorTimer / 0.95f)).coerceIn(0f, 1f)
                    spinAngleDeg = progress * 360f
                } else {
                    spinAngleDeg = 0f
                }

                val extraTilt = when {
                    dizzyTimer > 0f -> sin(timeSec * 19f) * 18f * (dizzyTimer / 1.65f).coerceIn(0.25f, 1f)
                    gestureNow == LumiGesture.CURIOUS_LEAN && gestureTimer > 0f ->
                        18f * sin(gestureProgress * Math.PI.toFloat())
                    gestureNow == LumiGesture.SHY_SNUGGLE && gestureTimer > 0f ->
                        sin(gestureProgress * twoPi() * 2.5f) * 15f
                    gestureNow == LumiGesture.COMFORT_GLOW && gestureTimer > 0f ->
                        sin(gestureProgress * twoPi()) * 7f
                    reunionTimer > 0f -> sin(timeSec * 11f) * 10f
                    tickleTimer > 0f -> sin(timeSec * 28f) * 14f
                    autoBehavior == AutonomousBehavior.CURIOUS_PEEK -> autoPeekDir * 13f
                    autoBehavior == AutonomousBehavior.PLAYFUL_WINK -> winkSide * 8.5f
                    autoBehavior == AutonomousBehavior.DROWSY_BOB -> sin(timeSec * 1.4f) * 6.5f
                    eatingTimer > 0f && eatingTreatKind == TreatItem.PRISM_RAMUNE -> sin(timeSec * 16f) * 14f
                    latestIsListeningVoice -> 7.5f + sin(timeSec * 4.5f) * (2.5f + latestVoiceLevel.coerceIn(0f, 1f) * 4.5f)
                    latestMindState is LumiMindUiState.Thinking || mindHesitationTimer > 0f -> 8.5f
                    currentThought != null && mindActionTimer > 0f && currentThought.intent == MindIntent.JOYFUL_WIGGLE ->
                        sin(timeSec * 12f) * 11f
                    currentThought != null && mindActionTimer > 0f && currentThought.intent == MindIntent.OBSERVE_CURIOUSLY ->
                        9.5f
                    latestIsDeskMode && clockCuriosityTimer > 0f && !latestIsNapping ->
                        (if (clockCuriosityX >= 0.5f) 1f else -1f) * (6.5f + 5.5f * clockPeekBoost)
                    else -> 0f
                }
                // Lead & Follow: eyes dart swiftly first, body tilt gently follows gaze
                gazeX += (targetGazeX - gazeX) * (15.5f * dt).coerceAtMost(1f)
                gazeY += (targetGazeY - gazeY) * (15.5f * dt).coerceAtMost(1f)

                val gazeLeadTilt = gazeX * 6.5f
                val sensorLean = dev.tiltX * 11f * tiltScale
                val targetTilt = (velX * 0.015f).coerceIn(-12f, 12f) + extraTilt + gazeLeadTilt + sensorLean
                tiltDeg += (targetTilt - tiltDeg) * (7.2f * dt).coerceAtMost(1f)

                // Expressive blink, double-blink, playful wink & drowsy half-lid droop
                val targetDrowsy = when {
                    latestIsNapping || autoBehavior == AutonomousBehavior.DOZING -> 0.55f
                    autoBehavior == AutonomousBehavior.DROWSY_BOB -> 0.48f
                    latestTimePhase == TimeOfDayPhase.NIGHT && !busyWithInteraction -> 0.16f
                    else -> 0f
                }
                drowsyLidAmount += (targetDrowsy - drowsyLidAmount) * (4.2f * dt).coerceAtMost(1f)

                blinkTimer -= dt
                if (blinkTimer <= 0f) {
                    val blinkDuration = 0.20f
                    val elapsed = -blinkTimer
                    if (elapsed < blinkDuration) {
                        val t = (elapsed / blinkDuration).coerceIn(0f, 1f)
                        // Fast crisp close (0..0.38), gentle soft open (0.38..1.0)
                        blinkProgress = if (t < 0.38f) {
                            sin((t / 0.38f) * (Math.PI.toFloat() * 0.5f))
                        } else {
                            cos(((t - 0.38f) / 0.62f) * (Math.PI.toFloat() * 0.5f))
                        }
                    } else {
                        blinkProgress = 0f
                        if (doubleBlinkPending) {
                            doubleBlinkPending = false
                            blinkTimer = 0.13f
                        } else {
                            doubleBlinkPending = Random.nextFloat() < 0.26f
                            blinkTimer = 2.4f + Random.nextFloat() * 3.4f
                        }
                    }
                }

                // Combine blink with occasional playful one-eye wink
                val winkAmount = if (autoBehavior == AutonomousBehavior.PLAYFUL_WINK && autoBehaviorTimer > 0f) {
                    val wp = (1f - (autoBehaviorTimer / 0.85f)).coerceIn(0f, 1f)
                    sin(wp * Math.PI.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
                leftBlinkProgress = if (winkAmount > 0.05f && winkSide < 0) maxOf(blinkProgress, winkAmount) else blinkProgress
                rightBlinkProgress = if (winkAmount > 0.05f && winkSide > 0) maxOf(blinkProgress, winkAmount) else blinkProgress

                // Periodic floating Z when dozing/napping
                if (latestIsNapping || autoBehavior == AutonomousBehavior.DOZING) {
                    zzzEmitTimer -= dt
                    if (zzzEmitTimer <= 0f) {
                        zzzEmitTimer = 1.65f
                        spawnSymbols(
                            Offset(posX + radius * 0.55f, posY - radius * 0.72f),
                            1,
                            latestAura.bodyCore.copy(alpha = 0.85f),
                            ParticleShape.ZZZ,
                            upwardDrift = 38f
                        )
                    }
                }

                // Decay reaction timers
                if (petHappyTimer > 0f) petHappyTimer = (petHappyTimer - dt).coerceAtLeast(0f)
                if (eatingTimer > 0f) {
                    eatingTimer = (eatingTimer - dt).coerceAtLeast(0f)
                    if (eatingTimer == 0f) eatingTreatKind = null
                }
                if (surprisedTimer > 0f) surprisedTimer = (surprisedTimer - dt).coerceAtLeast(0f)
                if (excitedTimer > 0f) excitedTimer = (excitedTimer - dt).coerceAtLeast(0f)
                if (tickleTimer > 0f) tickleTimer = (tickleTimer - dt).coerceAtLeast(0f)
                if (hugBlissTimer > 0f) hugBlissTimer = (hugBlissTimer - dt).coerceAtLeast(0f)
                if (dizzyTimer > 0f) dizzyTimer = (dizzyTimer - dt).coerceAtLeast(0f)
                if (reunionTimer > 0f) reunionTimer = (reunionTimer - dt).coerceAtLeast(0f)
                if (fireflyCatchCooldown > 0f) fireflyCatchCooldown = (fireflyCatchCooldown - dt).coerceAtLeast(0f)
                if (gestureTimer > 0f) {
                    gestureTimer = (gestureTimer - dt).coerceAtLeast(0f)
                    if (gestureTimer == 0f) activeGesture = null
                }
                if (emotionAuraTimer > 0f) {
                    emotionAuraTimer = (emotionAuraTimer - dt).coerceAtLeast(0f)
                    if (emotionAuraTimer == 0f) gestureEmotionTint = null
                }

                // Treat flight + treat-specific non-verbal celebration choreography
                activeTreat?.let { anim ->
                    anim.progress += dt * 1.45f
                    val ctrl = Offset((anim.startX + posX) * 0.5f, minOf(anim.startY, posY) - radius * 1.4f)
                    val tPos = quadBezierOffset(
                        Offset(anim.startX, anim.startY),
                        ctrl,
                        Offset(posX, posY + radius * 0.1f),
                        anim.progress.coerceIn(0f, 1f)
                    )
                    targetGazeX = ((tPos.x - posX) / (radius * 1.5f)).coerceIn(-1f, 1f)
                    targetGazeY = ((tPos.y - posY) / (radius * 1.5f)).coerceIn(-1f, 1f)

                    if (anim.progress >= 1f) {
                        val eaten = anim.treat
                        activeTreat = null
                        eatingTreatKind = eaten
                        eatingTimer = 1.8f
                        triggerHaptic(HapticCue.TREAT_CRUNCH, HapticFeedbackType.LongPress)
                        latestSensory?.playSound(
                            if (eaten == TreatItem.WARM_MILK) SoundCue.WARM_CHORD else SoundCue.HAPPY_CHIME
                        )

                        when (eaten) {
                            TreatItem.STAR_DROP -> {
                                autoBehavior = AutonomousBehavior.HAPPY_SPIN
                                autoBehaviorTimer = 0.95f
                                velY -= 290f
                                spawnRipple(Offset(posX, posY), radius * 2.2f, eaten.accentColor, 0.55f)
                                spawnSymbols(Offset(posX, posY), 14, eaten.accentColor, ParticleShape.SPARKLE)
                            }
                            TreatItem.MOON_JELLY -> {
                                squashX = 1.32f
                                squashY = 0.72f
                                velY -= 210f
                                spawnRipple(Offset(posX, posY), radius * 1.9f, eaten.accentColor, 0.5f)
                                spawnSymbols(Offset(posX, posY), 12, eaten.accentColor, ParticleShape.HEART)
                            }
                            TreatItem.PRISM_RAMUNE -> {
                                velY -= 190f
                                spawnSymbols(Offset(posX, posY), 16, eaten.primaryColor, ParticleShape.NOTE)
                                spawnSymbols(Offset(posX, posY), 10, eaten.accentColor, ParticleShape.SPARKLE)
                            }
                            TreatItem.WARM_MILK -> {
                                hugBlissTimer = 1.9f
                                spawnRipple(Offset(posX, posY), radius * 2.4f, eaten.accentColor, 0.5f)
                                spawnSymbols(Offset(posX, posY), 10, latestAura.cheekBlush, ParticleShape.HEART)
                            }
                        }
                        latestOnTreatConsumed(eaten)
                    }
                }

                // Light Ball physics
                if (latestMode == SanctuaryMode.PLAY && latestToy == PlayToy.LIGHT_BALL && lightBall.active) {
                    val margin = lightBall.radius + 16f
                    val topBound = canvasSize.height * 0.16f
                    val bottomBound = canvasSize.height * 0.72f
                    lightBall.vy += 420f * dt
                    lightBall.x += lightBall.vx * dt
                    lightBall.y += lightBall.vy * dt

                    if (lightBall.x < margin) {
                        lightBall.x = margin
                        lightBall.vx = abs(lightBall.vx) * 0.86f
                    } else if (lightBall.x > canvasSize.width - margin) {
                        lightBall.x = canvasSize.width - margin
                        lightBall.vx = -abs(lightBall.vx) * 0.86f
                    }
                    if (lightBall.y < topBound) {
                        lightBall.y = topBound
                        lightBall.vy = abs(lightBall.vy) * 0.86f
                    } else if (lightBall.y > bottomBound) {
                        lightBall.y = bottomBound
                        lightBall.vy = -abs(lightBall.vy) * 0.82f
                        if (abs(lightBall.vy) < 110f) lightBall.vy = -210f
                    }

                    val dist = hypot(lightBall.x - posX, lightBall.y - posY)
                    val hitDist = radius + lightBall.radius * 0.85f
                    if (dist < hitDist && dist > 1f) {
                        val nx = (lightBall.x - posX) / dist
                        val ny = (lightBall.y - posY) / dist
                        lightBall.x = posX + nx * (hitDist + 4f)
                        lightBall.y = posY + ny * (hitDist + 4f)
                        lightBall.vx = nx * 430f + (Random.nextFloat() - 0.5f) * 140f
                        lightBall.vy = -390f - Random.nextFloat() * 140f
                        squashX = 1.18f
                        squashY = 0.84f
                        excitedTimer = 1.1f
                        spawnRipple(Offset(lightBall.x, lightBall.y), radius * 1.4f, latestAura.haloGlow, 0.45f)
                        spawnSymbols(Offset(lightBall.x, lightBall.y), 8, latestAura.bodyCore, ParticleShape.SPARKLE)
                        triggerHaptic(HapticCue.POKE_BOUNCE)
                        latestSensory?.playSound(SoundCue.HAPPY_CHIME)
                        latestOnPlayAction(PlayToy.LIGHT_BALL)
                    }
                }

                // Firefly Chase physics
                if (latestMode == SanctuaryMode.PLAY && latestToy == PlayToy.FIREFLY_CHASE && firefly.active) {
                    val flutterX = sin(timeSec * 5.2f) * 18f
                    val flutterY = sin(timeSec * 6.8f + 1.2f) * 14f
                    val desiredFx = (firefly.targetX + flutterX).coerceIn(40f, canvasSize.width - 40f)
                    val desiredFy = (firefly.targetY + flutterY).coerceIn(canvasSize.height * 0.16f, canvasSize.height * 0.70f)
                    firefly.x += (desiredFx - firefly.x) * (7.5f * dt).coerceAtMost(1f)
                    firefly.y += (desiredFy - firefly.y) * (7.5f * dt).coerceAtMost(1f)
                    firefly.trail.add(Offset(firefly.x, firefly.y))
                    if (firefly.trail.size > 14) firefly.trail.removeAt(0)

                    val catchDist = hypot(firefly.x - posX, firefly.y - posY)
                    if (catchDist < radius * 0.88f && fireflyCatchCooldown <= 0f) {
                        fireflyCatchCooldown = 1.15f
                        velY -= 250f
                        squashX = 1.22f
                        squashY = 0.80f
                        excitedTimer = 1.1f
                        autoBehavior = AutonomousBehavior.HAPPY_SPIN
                        autoBehaviorTimer = 0.85f
                        spawnRipple(Offset(firefly.x, firefly.y), radius * 1.9f, Color(0xFFFFC95C), 0.55f)
                        spawnSymbols(Offset(firefly.x, firefly.y), 10, Color(0xFFFFC95C), ParticleShape.SPARKLE)
                        triggerHaptic(HapticCue.POKE_BOUNCE)
                        latestSensory?.playSound(SoundCue.HAPPY_CHIME)
                        // Firefly darts playfully to a new spot
                        firefly.targetX = canvasSize.width * (0.18f + Random.nextFloat() * 0.64f)
                        firefly.targetY = canvasSize.height * (0.24f + Random.nextFloat() * 0.38f)
                        latestOnPlayAction(PlayToy.FIREFLY_CHASE)
                    }
                }

                // Bubbles physics
                if (latestMode == SanctuaryMode.PLAY && latestToy == PlayToy.BUBBLES) {
                    bubbleSpawnTimer -= dt
                    if (bubbleSpawnTimer <= 0f && bubbles.size < 8) {
                        bubbleSpawnTimer = 0.85f + Random.nextFloat() * 0.7f
                        val bubbleColors = listOf(
                            Color(0xFF55B6FF),
                            Color(0xFFFF90B3),
                            Color(0xFF9C8CFF),
                            Color(0xFF42D3AC)
                        )
                        bubbles.add(
                            BubbleEntity(
                                x = canvasSize.width * (0.14f + Random.nextFloat() * 0.72f),
                                y = canvasSize.height * 0.76f,
                                vx = (Random.nextFloat() - 0.5f) * 24f,
                                vy = -(65f + Random.nextFloat() * 55f),
                                radius = 34f + Random.nextFloat() * 24f,
                                phase = Random.nextFloat() * twoPi(),
                                tint = bubbleColors.random()
                            )
                        )
                    }
                    val iter = bubbles.iterator()
                    while (iter.hasNext()) {
                        val b = iter.next()
                        b.x += b.vx * dt
                        b.y += b.vy * dt
                        if (b.y < canvasSize.height * 0.12f) iter.remove()
                    }
                }

                // Update ripples
                val rIter = ripples.iterator()
                while (rIter.hasNext()) {
                    val r = rIter.next()
                    r.radius += (r.maxRadius - r.radius) * (3.6f * dt).coerceAtMost(1f)
                    r.alpha -= dt * 0.55f
                    if (r.alpha <= 0.01f) rIter.remove()
                }

                // Update particles
                val pIter = particles.iterator()
                while (pIter.hasNext()) {
                    val p = pIter.next()
                    p.life -= dt
                    if (p.life <= 0f) {
                        pIter.remove()
                    } else {
                        p.x += p.vx * dt
                        p.y += p.vy * dt
                        p.vx *= 0.96f
                        p.vy *= 0.96f
                    }
                }
            }
        }
    }

    val isLowBatteryNow = !deviceState.isCharging && deviceState.batteryPercent < 20
    val isGuidedBreathingNow = isDeskMode && rhythmTab == CompanionRhythmTab.BREATHE && breathingState.isRunning
    val currentExpression = when {
        dizzyTimer > 0f -> FaceExpression.DIZZY
        hugBlissTimer > 0f || isGuidedBreathingNow -> FaceExpression.HUG_BLISS
        eatingTimer > 0f -> if (eatingTreatKind == TreatItem.WARM_MILK) FaceExpression.HUG_BLISS else FaceExpression.EATING
        tickleTimer > 0f || petHappyTimer > 0f -> FaceExpression.HAPPY_PET
        carryingBody || surprisedTimer > 0f -> FaceExpression.SURPRISED
        excitedTimer > 0f || reunionTimer > 0f -> FaceExpression.EXCITED
        latestIsNapping || autoBehavior == AutonomousBehavior.DOZING || latestMood == CompanionMood.SLEEPY || isLowBatteryNow -> FaceExpression.SLEEPY
        else -> FaceExpression.IDLE
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .testTag("living_creature_canvas")
            .semantics { contentDescription = canvasCd }
            .onSizeChanged { canvasSize = it }
            .pointerInput(previewOnly) {
                detectTapGestures(
                    onLongPress = { pressOffset ->
                        if (latestIsNapping) {
                            latestOnWake()
                            return@detectTapGestures
                        }
                        val dist = hypot(pressOffset.x - posX, pressOffset.y - posY)
                        if (dist <= creatureRadius() * 1.45f) {
                            hugBlissTimer = 2.2f
                            petHappyTimer = 2.0f
                            spawnRipple(Offset(posX, posY), creatureRadius() * 2.7f, latestAura.haloGlow, 0.62f)
                            spawnRipple(Offset(posX, posY), creatureRadius() * 1.9f, latestAura.cheekBlush, 0.52f)
                            spawnSymbols(Offset(posX, posY), 10, latestAura.cheekBlush, ParticleShape.HEART, upwardDrift = 55f)
                            triggerHaptic(HapticCue.HEARTBEAT, HapticFeedbackType.LongPress)
                            latestSensory?.playSound(SoundCue.WARM_CHORD)
                            if (!previewOnly) latestOnPet(true)
                        }
                    },
                    onTap = { tapOffset ->
                        if (latestIsNapping) {
                            latestOnWake()
                            triggerHaptic(HapticCue.PURR_TICK)
                            return@detectTapGestures
                        }

                        // Tapping Lumi's floating Thought Bubble gently senses a fresh thought
                        val currentMind = latestMindState
                        if (!previewOnly && !latestIsDeskMode && currentMind is LumiMindUiState.Active) {
                            val bCenter = thoughtBubbleCenter(Offset(posX, posY), creatureRadius(), timeSec)
                            if (hypot(tapOffset.x - bCenter.x, tapOffset.y - bCenter.y) <= creatureRadius() * 0.45f) {
                                spawnSymbols(bCenter, 6, latestAura.haloGlow, ParticleShape.SPARKLE)
                                triggerHaptic(HapticCue.PURR_TICK)
                                latestSensory?.playSound(SoundCue.CURIOUS_NOTE)
                                latestOnThoughtBubbleTapped()
                                return@detectTapGestures
                            }
                        }

                        // Bubbles tap
                        if (!previewOnly && latestMode == SanctuaryMode.PLAY && latestToy == PlayToy.BUBBLES) {
                            val hitIndex = bubbles.indexOfFirst { b ->
                                hypot(tapOffset.x - b.x, tapOffset.y - b.y) <= b.radius * 1.45f
                            }
                            if (hitIndex >= 0) {
                                val popped = bubbles.removeAt(hitIndex)
                                spawnRipple(Offset(popped.x, popped.y), popped.radius * 2.2f, popped.tint, 0.55f)
                                spawnSymbols(Offset(popped.x, popped.y), 10, popped.tint, ParticleShape.SPARKLE)
                                velY -= 165f
                                squashX = 1.14f
                                squashY = 0.87f
                                excitedTimer = 1.0f
                                targetGazeX = ((popped.x - posX) / (creatureRadius() * 1.5f)).coerceIn(-1f, 1f)
                                targetGazeY = ((popped.y - posY) / (creatureRadius() * 1.5f)).coerceIn(-1f, 1f)
                                triggerHaptic(HapticCue.POKE_BOUNCE)
                                latestSensory?.playSound(SoundCue.BUBBLE_POP)
                                bubblePopStreak++
                                if (bubblePopStreak >= 2) {
                                    bubblePopStreak = 0
                                    latestOnPlayAction(PlayToy.BUBBLES)
                                }
                                return@detectTapGestures
                            }
                        }

                        // Light ball toss
                        if (!previewOnly && latestMode == SanctuaryMode.PLAY && latestToy == PlayToy.LIGHT_BALL) {
                            lightBall.active = true
                            lightBall.x = tapOffset.x
                            lightBall.y = tapOffset.y.coerceIn(canvasSize.height * 0.18f, canvasSize.height * 0.68f)
                            lightBall.vx = (posX - tapOffset.x).coerceIn(-360f, 360f) * 1.15f
                            lightBall.vy = -340f
                            excitedTimer = 1.0f
                            spawnSymbols(tapOffset, 6, latestAura.haloGlow, ParticleShape.SPARKLE)
                            triggerHaptic(HapticCue.PURR_TICK)
                            latestSensory?.playSound(SoundCue.WATER_DROP)
                            return@detectTapGestures
                        }

                        // Firefly dart target
                        if (!previewOnly && latestMode == SanctuaryMode.PLAY && latestToy == PlayToy.FIREFLY_CHASE) {
                            firefly.active = true
                            firefly.targetX = tapOffset.x
                            firefly.targetY = tapOffset.y
                            excitedTimer = 1.2f
                            spawnSymbols(tapOffset, 5, Color(0xFFFFC95C), ParticleShape.SPARKLE)
                            triggerHaptic(HapticCue.PURR_TICK)
                            latestSensory?.playSound(SoundCue.CURIOUS_NOTE)
                            return@detectTapGestures
                        }

                        // Poke vs Double-Tap Unlocked Gesture vs rapid Tickle on Lumi
                        val dist = hypot(tapOffset.x - posX, tapOffset.y - posY)
                        if (dist <= creatureRadius() * 1.35f) {
                            val now = System.currentTimeMillis()
                            if (now - lastPokeMillis < 550L) {
                                pokeStreak++
                            } else {
                                pokeStreak = 1
                            }
                            lastPokeMillis = now

                            if (!previewOnly && latestMode == SanctuaryMode.HOME && pokeStreak == 2) {
                                // Double-tap trick: perform an unlocked living gesture!
                                latestOnDoubleTapGesture()
                            } else if (pokeStreak >= 2) {
                                // Rapid triple-tap tickled giggling motion!
                                tickleTimer = 1.25f
                                velY -= 210f
                                velX += (if (pokeStreak % 2 == 0) 140f else -140f)
                                spawnSymbols(tapOffset, 7, latestAura.cheekBlush, ParticleShape.NOTE)
                                spawnSymbols(Offset(posX, posY - creatureRadius() * 0.6f), 4, latestAura.cheekBlush, ParticleShape.HEART)
                                triggerHaptic(HapticCue.GIGGLE_BURST)
                                latestSensory?.playSound(SoundCue.HAPPY_CHIME)
                            } else {
                                // Startled cute hop + bounce
                                val sideDir = if (tapOffset.x >= posX) -1f else 1f
                                velX += sideDir * 190f
                                velY -= 230f
                                squashX = 1.25f
                                squashY = 0.77f
                                surprisedTimer = 0.55f
                                petHappyTimer = 1.1f
                                spawnRipple(Offset(posX, posY), creatureRadius() * 1.75f, latestAura.haloGlow, 0.45f)
                                spawnSymbols(tapOffset, 7, latestAura.cheekBlush, ParticleShape.HEART)
                                triggerHaptic(HapticCue.POKE_BOUNCE)
                                latestSensory?.playSound(SoundCue.WATER_DROP)
                            }
                        } else {
                            // Tap open space -> Lumi glances & drifts curiously toward tap
                            targetGazeX = ((tapOffset.x - posX) / (creatureRadius() * 1.6f)).coerceIn(-1f, 1f)
                            targetGazeY = ((tapOffset.y - posY) / (creatureRadius() * 1.6f)).coerceIn(-1f, 1f)
                            velX += ((tapOffset.x - posX) * 0.75f).coerceIn(-210f, 210f)
                            velY += ((tapOffset.y - posY) * 0.55f).coerceIn(-150f, 150f)
                            spawnRipple(tapOffset, 64f, latestAura.haloGlow, 0.42f)
                            spawnSymbols(tapOffset, 4, latestAura.haloGlow, ParticleShape.SPARKLE)
                            latestSensory?.playSound(SoundCue.CURIOUS_NOTE)
                        }
                    }
                )
            }
            .pointerInput(previewOnly) {
                detectDragGestures(
                    onDragStart = { startOffset ->
                        if (latestIsNapping) {
                            latestOnWake()
                        }
                        activeFinger = startOffset
                        dragStartPos = startOffset
                        dragStartedOnBody = hypot(startOffset.x - posX, startOffset.y - posY) <= creatureRadius() * 1.48f
                        petStrokeAccum = 0f
                        carryingBody = false
                        lastStretchHapticLevel = 0
                    },
                    onDragEnd = {
                        if (carryingBody) {
                            // Elastic directional recoil bounce along the exact pulled axis!
                            strainVelE1 -= strainE1 * 7.8f
                            strainVelE2 -= strainE2 * 7.8f
                            carryingBody = false
                            triggerHaptic(HapticCue.POKE_BOUNCE)
                            latestSensory?.playSound(SoundCue.WATER_DROP)
                            spawnRipple(Offset(posX, posY), creatureRadius() * 1.85f, latestAura.haloGlow, 0.45f)
                            spawnSymbols(Offset(posX, posY), 5, latestAura.haloGlow, ParticleShape.SPARKLE)
                        }
                        activeFinger = null
                        dragStartPos = null
                        dragStartedOnBody = false
                        lastStretchHapticLevel = 0
                        if (!previewOnly && petStrokeAccum > 140f) {
                            latestOnPet(false)
                        }
                        petStrokeAccum = 0f
                    },
                    onDragCancel = {
                        carryingBody = false
                        activeFinger = null
                        dragStartPos = null
                        dragStartedOnBody = false
                        lastStretchHapticLevel = 0
                        petStrokeAccum = 0f
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        val pt = change.position
                        activeFinger = pt

                        if (!previewOnly && latestMode == SanctuaryMode.PLAY && latestToy == PlayToy.LIGHT_BALL) {
                            lightBall.active = true
                            lightBall.x = pt.x
                            lightBall.y = pt.y.coerceIn(canvasSize.height * 0.16f, canvasSize.height * 0.70f)
                            lightBall.vx = dragAmount.x * 22f
                            lightBall.vy = dragAmount.y * 22f
                            return@detectDragGestures
                        }

                        if (!previewOnly && latestMode == SanctuaryMode.PLAY && latestToy == PlayToy.FIREFLY_CHASE) {
                            firefly.active = true
                            firefly.targetX = pt.x
                            firefly.targetY = pt.y
                            excitedTimer = 1.0f
                            return@detectDragGestures
                        }

                        val distFromHome = hypot(pt.x - homeCenter().x, pt.y - homeCenter().y)
                        val distFromBody = hypot(pt.x - posX, pt.y - posY)
                        val startPt = dragStartPos
                        val netPullFromStart = if (startPt != null) hypot(pt.x - startPt.x, pt.y - startPt.y) else 0f

                        // Pulling Lumi outward in ANY direction (left, right, up, down, diagonal) stretches it like soft mochi!
                        if (!carryingBody && dragStartedOnBody &&
                            (netPullFromStart > creatureRadius() * 0.85f || distFromHome > creatureRadius() * 1.30f)
                        ) {
                            carryingBody = true
                            lastStretchHapticLevel = 1
                            triggerHaptic(HapticCue.PURR_TICK)
                        }

                        if (carryingBody) {
                            val stretchLevel = when {
                                distFromHome > creatureRadius() * 2.25f -> 3
                                distFromHome > creatureRadius() * 1.70f -> 2
                                else -> 1
                            }
                            if (stretchLevel > lastStretchHapticLevel) {
                                lastStretchHapticLevel = stretchLevel
                                triggerHaptic(HapticCue.PURR_TICK)
                                spawnSymbols(pt, 2, latestAura.haloGlow, ParticleShape.SPARKLE)
                            }
                        } else if (distFromBody <= creatureRadius() * 1.45f) {
                            val strokeDist = hypot(dragAmount.x, dragAmount.y)
                            petStrokeAccum += strokeDist
                            petHappyTimer = 1.45f
                            // Subtle purring jelly squish
                            squashX = 1.11f + sin(timeSec * 36f) * 0.025f
                            squashY = 0.90f - sin(timeSec * 36f) * 0.025f
                            if (Random.nextFloat() < 0.35f) {
                                spawnSymbols(pt, 2, latestAura.cheekBlush, ParticleShape.HEART)
                            }
                            triggerHaptic(HapticCue.PURR_TICK)
                            if (petStrokeAccum > 240f) {
                                latestSensory?.playSound(SoundCue.WATER_DROP)
                                spawnRipple(Offset(posX, posY), creatureRadius() * 1.95f, latestAura.cheekBlush, 0.45f)
                                if (!previewOnly) latestOnPet(false)
                                petStrokeAccum = 0f
                            }
                        } else if (Random.nextFloat() < 0.25f) {
                            spawnSymbols(pt, 1, latestAura.haloGlow, ParticleShape.DOT)
                        }
                    }
                )
            }
    ) {
        @Suppress("UNUSED_VARIABLE")
        val tick = frameTick

        val center = if (posX == 0f && posY == 0f) Offset(size.width * 0.5f, size.height * 0.48f)
        else Offset(posX, posY)
        val radius = (size.minDimension * if (previewOnly) 0.26f else 0.225f).coerceIn(72f, 175f)
        val floorY = size.height * (if (previewOnly) 0.78f else 0.68f)

        drawPoeticCircadianSky(
            aura = auraColor,
            timePhase = timePhase,
            isNapping = isNapping,
            timeSec = timeSec,
            motes = ambientMotes,
            bokehOrbs = bokehOrbs,
            creatureCenter = center,
            floorY = floorY,
            parallaxOffset = Offset(parallaxX, parallaxY),
            shootingStar = shootingStar
        )

        drawAccumulatingWatercolorWash(
            washState = watercolorWash,
            timePhase = timePhase,
            isNapping = isNapping,
            isFocusRunning = isDeskMode && rhythmTab == CompanionRhythmTab.FOCUS && focusTimerState.isRunning,
            focusProgress = focusTimerState.progressFraction,
            auraColor = auraColor,
            timeSec = timeSec
        )

        weatherState.drawWeatherBackdropAndParticles(
            scope = this,
            weather = weatherAmbience,
            timePhase = timePhase,
            isNapping = isNapping,
            auraColor = auraColor,
            creatureCenter = center,
            creatureRadius = radius,
            timeSec = timeSec
        )

        if (!previewOnly && isDeskMode && rhythmTab == CompanionRhythmTab.FOCUS &&
            (focusTimerState.isRunning || focusTimerState.progressFraction > 0f)
        ) {
            drawFocusCompanionRing(
                center = center,
                baseRadius = radius,
                progress = focusTimerState.progressFraction,
                isBreak = focusTimerState.preset.isBreak,
                auraColor = auraColor,
                timeSec = timeSec
            )
        }

        if (!previewOnly && isDeskMode && rhythmTab == CompanionRhythmTab.BREATHE && breathingState.isRunning) {
            drawBreathingGuideRing(
                center = center,
                baseRadius = radius,
                phase = breathingState.phase,
                phaseProgress = breathingState.phaseProgress,
                auraColor = auraColor,
                timeSec = timeSec
            )
        }

        drawAuraRipples(ripples)

        if (bubbles.isNotEmpty()) {
            drawBubbles(bubbles, timeSec)
        }

        if (deviceState.isCharging && !previewOnly) {
            drawChargingShimmer(
                center = center,
                baseRadius = radius,
                timeSec = timeSec
            )
        }

        if (isListeningVoice && !previewOnly) {
            drawListeningWaves(
                center = center,
                baseRadius = radius,
                aura = auraColor,
                voiceLevel = voiceLevel,
                timeSec = timeSec
            )
        }

        val emotionToGlow = gestureEmotionTint ?: activeVoiceEmotion
        if (!previewOnly && emotionToGlow != null) {
            val intensity = if (emotionAuraTimer > 0f) {
                (emotionAuraTimer / 3.2f).coerceIn(0f, 1f)
            } else {
                0.55f
            }
            drawVoiceEmotionAura(
                center = center,
                baseRadius = radius,
                emotion = emotionToGlow,
                intensity = intensity,
                timeSec = timeSec
            )
        }

        val secondaryLag = Offset(
            x = (followX - center.x).coerceIn(-radius * 0.22f, radius * 0.22f),
            y = (followY - center.y).coerceIn(-radius * 0.22f, radius * 0.22f)
        )

        val totalTiltDeg = tiltDeg + spinAngleDeg
        val currentStretchMag = hypot(strainE1, strainE2)
        val screenStretchAngleDeg = if (currentStretchMag > 0.002f) {
            0.5f * atan2(strainE2, strainE1) * (180f / PI.toFloat())
        } else {
            0f
        }
        val localStretchAngleDeg = screenStretchAngleDeg - totalTiltDeg

        drawDigitalCreature(
            center = center,
            baseRadius = radius,
            scaleX = squashX,
            scaleY = squashY,
            tiltDeg = totalTiltDeg,
            gazeOffset = Offset(gazeX, gazeY),
            blinkProgress = blinkProgress,
            expression = currentExpression,
            aura = auraColor,
            blushIntensity = maxOf(
                (petHappyTimer / 1.45f).coerceIn(0f, 1f),
                (hugBlissTimer / 2.0f).coerceIn(0f, 1f),
                if (weatherAmbience == WeatherAmbience.WINTER_SNOW) 0.24f else 0f
            ),
            timeSec = timeSec,
            floorY = floorY,
            growthStage = latestGrowthStage,
            personality = personality,
            leftBlinkProgress = leftBlinkProgress,
            rightBlinkProgress = rightBlinkProgress,
            drowsyLidAmount = drowsyLidAmount,
            internalMotes = internalMotes,
            auraFollowOffset = secondaryLag,
            stretchAngleDeg = localStretchAngleDeg,
            stretchIntensity = currentStretchMag,
            pullFaceShift = Offset(pullFaceX, pullFaceY)
        )

        if (!previewOnly && equippedCharm != LightCharm.NONE) {
            drawLightCharm(
                charm = equippedCharm,
                center = center,
                baseRadius = radius,
                scaleX = squashX,
                scaleY = squashY,
                tiltDeg = totalTiltDeg,
                aura = auraColor,
                timeSec = timeSec,
                inertiaOffset = Offset(secondaryLag.x * 0.85f, secondaryLag.y * 0.85f),
                stretchAngleDeg = localStretchAngleDeg,
                stretchIntensity = currentStretchMag
            )
        }

        if (!previewOnly && !isDeskMode) {
            drawThoughtBubble(
                creatureCenter = center,
                creatureRadius = radius,
                aura = auraColor,
                isThinking = mindState is LumiMindUiState.Thinking,
                thought = (mindState as? LumiMindUiState.Active)?.thought,
                favoriteTreat = latestFavoriteTreat,
                timeSec = timeSec
            )
        }

        activeTreat?.let { anim ->
            val ctrl = Offset((anim.startX + center.x) * 0.5f, minOf(anim.startY, center.y) - radius * 1.4f)
            val tPos = quadBezierOffset(
                Offset(anim.startX, anim.startY),
                ctrl,
                Offset(center.x, center.y + radius * 0.1f),
                anim.progress.coerceIn(0f, 1f)
            )
            drawTreatOrb(
                center = tPos,
                treat = anim.treat,
                radius = radius * 0.22f * (1f - anim.progress * 0.35f),
                timeSec = timeSec
            )
        }

        drawLightBall(lightBall, timeSec)
        drawFirefly(firefly, timeSec)
        drawSparkleParticles(particles)
    }
}
