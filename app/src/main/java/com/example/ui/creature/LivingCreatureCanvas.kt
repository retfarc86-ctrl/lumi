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
import com.example.data.CompanionMood
import com.example.data.LightCharm
import com.example.data.LumiMindUiState
import com.example.data.LumiThought
import com.example.data.MindGazeTarget
import com.example.data.MindIntent
import com.example.data.PlayToy
import com.example.data.SanctuaryMode
import com.example.data.TimeOfDayPhase
import com.example.data.TreatItem
import com.example.sensory.DeviceSensorState
import com.example.sensory.HapticCue
import com.example.sensory.SensoryFeedbackEngine
import com.example.sensory.SoundCue
import com.example.viewmodel.PendingTreatEvent
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

private enum class AutonomousBehavior {
    NONE,
    CURIOUS_PEEK,
    STRETCH,
    HAPPY_SPIN,
    DOZING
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
    voiceLevel: Float = 0f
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
    val latestOnPet by rememberUpdatedState(onPetCompleted)
    val latestOnWake by rememberUpdatedState(onWakeFromNap)
    val latestOnTreatConsumed by rememberUpdatedState(onTreatConsumed)
    val latestOnPlayAction by rememberUpdatedState(onPlayAction)
    val latestOnThoughtBubbleTapped by rememberUpdatedState(onThoughtBubbleTapped)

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

    // Kinematics
    var posX by remember { mutableFloatStateOf(0f) }
    var posY by remember { mutableFloatStateOf(0f) }
    var velX by remember { mutableFloatStateOf(0f) }
    var velY by remember { mutableFloatStateOf(0f) }
    var squashX by remember { mutableFloatStateOf(1f) }
    var squashY by remember { mutableFloatStateOf(1f) }
    var tiltDeg by remember { mutableFloatStateOf(0f) }
    var spinAngleDeg by remember { mutableFloatStateOf(0f) }
    var gazeX by remember { mutableFloatStateOf(0f) }
    var gazeY by remember { mutableFloatStateOf(0f) }
    var targetGazeX by remember { mutableFloatStateOf(0f) }
    var targetGazeY by remember { mutableFloatStateOf(0f) }

    // Blink & non-verbal reaction timers
    var blinkTimer by remember { mutableFloatStateOf(2.6f) }
    var blinkProgress by remember { mutableFloatStateOf(0f) }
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

    // Multi-tap tickle detection
    var lastPokeMillis by remember { mutableLongStateOf(0L) }
    var pokeStreak by remember { mutableIntStateOf(0) }
    var petStrokeAccum by remember { mutableFloatStateOf(0f) }
    var activeFinger by remember { mutableStateOf<Offset?>(null) }

    // Autonomous behavior & inner mind deliberation timers
    var autoBehavior by remember { mutableStateOf(AutonomousBehavior.NONE) }
    var autoBehaviorTimer by remember { mutableFloatStateOf(0f) }
    var nextAutoBehaviorIn by remember { mutableFloatStateOf(4.2f) }
    var autoPeekDir by remember { mutableFloatStateOf(1f) }
    var zzzEmitTimer by remember { mutableFloatStateOf(1.4f) }
    var mindHesitationTimer by remember { mutableFloatStateOf(0f) }
    var mindActionTimer by remember { mutableFloatStateOf(0f) }
    var activeThoughtRef by remember { mutableStateOf<LumiThought?>(null) }

    // Particles, ripples, toys
    val particles = remember { mutableStateListOf<SparkleParticle>() }
    val ripples = remember { mutableStateListOf<AuraRipple>() }
    val bubbles = remember { mutableStateListOf<BubbleEntity>() }
    var activeTreat by remember { mutableStateOf<ActiveTreatAnimation?>(null) }
    val lightBall = remember { LightBallState() }
    val firefly = remember { FireflyState() }
    var bubbleSpawnTimer by remember { mutableFloatStateOf(0f) }
    var bubblePopStreak by remember { mutableIntStateOf(0) }
    var fireflyCatchCooldown by remember { mutableFloatStateOf(0f) }

    val ambientMotes = remember {
        List(26) { idx ->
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

    // Wake-up stretch when leaving nap mode
    var prevNapping by remember { mutableStateOf(isNapping) }
    LaunchedEffect(isNapping) {
        if (prevNapping && !isNapping) {
            autoBehavior = AutonomousBehavior.STRETCH
            autoBehaviorTimer = 1.4f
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
                if (posX == 0f && posY == 0f) {
                    posX = home.x
                    posY = home.y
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
                    if (autoBehavior == AutonomousBehavior.DOZING || autoBehavior == AutonomousBehavior.CURIOUS_PEEK) {
                        autoBehavior = AutonomousBehavior.NONE
                        autoBehaviorTimer = 0f
                    }
                } else {
                    if (autoBehaviorTimer > 0f) {
                        autoBehaviorTimer = (autoBehaviorTimer - dt).coerceAtLeast(0f)
                        if (autoBehaviorTimer == 0f) {
                            autoBehavior = AutonomousBehavior.NONE
                            nextAutoBehaviorIn = 3.5f + Random.nextFloat() * 4.0f
                        }
                    } else {
                        nextAutoBehaviorIn -= dt
                        if (nextAutoBehaviorIn <= 0f) {
                            val roll = Random.nextFloat()
                            val calmBias = ((latestCalm - 20L).coerceAtLeast(0L) / 220f).coerceIn(0f, 0.22f)
                            val curiosityBias = ((latestCuriosity - 20L).coerceAtLeast(0L) / 220f).coerceIn(0f, 0.22f)
                            when {
                                (latestTimePhase == TimeOfDayPhase.NIGHT || calmBias > 0.14f) && roll < (0.38f + calmBias) -> {
                                    autoBehavior = AutonomousBehavior.DOZING
                                    autoBehaviorTimer = 4.2f
                                }
                                latestTimePhase == TimeOfDayPhase.MORNING && roll < 0.45f -> {
                                    autoBehavior = AutonomousBehavior.STRETCH
                                    autoBehaviorTimer = 1.5f
                                }
                                roll < (0.34f + curiosityBias) -> {
                                    autoBehavior = AutonomousBehavior.CURIOUS_PEEK
                                    autoPeekDir = if (Random.nextBoolean()) 1f else -1f
                                    autoBehaviorTimer = 2.6f
                                    spawnSymbols(
                                        Offset(posX + autoPeekDir * radius * 0.72f, posY - radius * 0.85f),
                                        1,
                                        latestAura.bodyCore,
                                        ParticleShape.QUESTION,
                                        upwardDrift = 32f
                                    )
                                }
                                roll < 0.68f -> {
                                    autoBehavior = AutonomousBehavior.STRETCH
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
                    targetX = finger.x.coerceIn(radius, canvasSize.width - radius)
                    targetY = finger.y.coerceIn(canvasSize.height * 0.16f, canvasSize.height * 0.72f)
                    targetGazeX = ((home.x - posX) / (radius * 2f)).coerceIn(-0.8f, 0.8f)
                    targetGazeY = 0.25f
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
                } else {
                    val cyclePhase = (timeSec % 9.5f)
                    when {
                        cyclePhase < 3.0f -> {
                            targetGazeX = 0f
                            targetGazeY = 0f
                        }
                        cyclePhase < 5.2f -> {
                            targetGazeX = 0.62f
                            targetGazeY = -0.32f
                        }
                        cyclePhase < 7.2f -> {
                            targetGazeX = -0.52f
                            targetGazeY = -0.18f
                        }
                        else -> {
                            targetGazeX = 0.14f
                            targetGazeY = 0.16f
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

                // Breathing & choreography squash-stretch
                val breathRate = if (latestIsNapping || autoBehavior == AutonomousBehavior.DOZING) 1.25f else 2.2f
                val breathAmp = if (latestIsNapping || autoBehavior == AutonomousBehavior.DOZING) 0.045f else 0.024f
                val breath = 1f + sin(timeSec * breathRate) * breathAmp
                var desiredSX = breath
                var desiredSY = 2f - breath

                when {
                    carryingBody -> {
                        desiredSX = 0.87f
                        desiredSY = 1.18f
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
                        val stretchPhase = sin(((1.45f - autoBehaviorTimer) / 1.45f).coerceIn(0f, 1f) * Math.PI.toFloat())
                        desiredSX = 1f - stretchPhase * 0.16f
                        desiredSY = 1f + stretchPhase * 0.24f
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

                squashX += (desiredSX - squashX) * (10f * dt).coerceAtMost(1f)
                squashY += (desiredSY - squashY) * (10f * dt).coerceAtMost(1f)

                // Tilt & joyful 360° spin
                if (autoBehavior == AutonomousBehavior.HAPPY_SPIN && autoBehaviorTimer > 0f) {
                    val progress = (1f - (autoBehaviorTimer / 0.95f)).coerceIn(0f, 1f)
                    spinAngleDeg = progress * 360f
                } else {
                    spinAngleDeg = 0f
                }

                val extraTilt = when {
                    dizzyTimer > 0f -> sin(timeSec * 19f) * 18f * (dizzyTimer / 1.65f).coerceIn(0.25f, 1f)
                    reunionTimer > 0f -> sin(timeSec * 11f) * 10f
                    tickleTimer > 0f -> sin(timeSec * 28f) * 14f
                    autoBehavior == AutonomousBehavior.CURIOUS_PEEK -> autoPeekDir * 13f
                    eatingTimer > 0f && eatingTreatKind == TreatItem.PRISM_RAMUNE -> sin(timeSec * 16f) * 14f
                    latestIsListeningVoice -> 7.5f + sin(timeSec * 4.5f) * (2.5f + latestVoiceLevel.coerceIn(0f, 1f) * 4.5f)
                    latestMindState is LumiMindUiState.Thinking || mindHesitationTimer > 0f -> 8.5f
                    currentThought != null && mindActionTimer > 0f && currentThought.intent == MindIntent.JOYFUL_WIGGLE ->
                        sin(timeSec * 12f) * 11f
                    currentThought != null && mindActionTimer > 0f && currentThought.intent == MindIntent.OBSERVE_CURIOUSLY ->
                        9.5f
                    else -> 0f
                }
                val sensorLean = dev.tiltX * 11f * tiltScale
                val targetTilt = (velX * 0.015f).coerceIn(-12f, 12f) + extraTilt + sensorLean
                tiltDeg += (targetTilt - tiltDeg) * (9f * dt).coerceAtMost(1f)

                // Smooth gaze
                gazeX += (targetGazeX - gazeX) * (9.5f * dt).coerceAtMost(1f)
                gazeY += (targetGazeY - gazeY) * (9.5f * dt).coerceAtMost(1f)

                // Blink cycle
                blinkTimer -= dt
                if (blinkTimer <= 0f) {
                    val blinkDuration = 0.18f
                    val elapsed = -blinkTimer
                    if (elapsed < blinkDuration) {
                        blinkProgress = sin((elapsed / blinkDuration) * Math.PI.toFloat())
                    } else {
                        blinkProgress = 0f
                        blinkTimer = 2.6f + Random.nextFloat() * 3.4f
                    }
                }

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
    val currentExpression = when {
        dizzyTimer > 0f -> FaceExpression.DIZZY
        hugBlissTimer > 0f -> FaceExpression.HUG_BLISS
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

                        // Poke vs rapid Tickle on Lumi
                        val dist = hypot(tapOffset.x - posX, tapOffset.y - posY)
                        if (dist <= creatureRadius() * 1.35f) {
                            val now = System.currentTimeMillis()
                            if (now - lastPokeMillis < 650L) {
                                pokeStreak++
                            } else {
                                pokeStreak = 1
                            }
                            lastPokeMillis = now

                            if (pokeStreak >= 2) {
                                // Tickled giggling motion!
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
                        petStrokeAccum = 0f
                        carryingBody = false
                    },
                    onDragEnd = {
                        if (carryingBody) {
                            // Elastic landing bounce on release!
                            squashX = 1.22f
                            squashY = 0.80f
                            carryingBody = false
                            spawnRipple(Offset(posX, posY), creatureRadius() * 1.8f, latestAura.haloGlow, 0.42f)
                        }
                        activeFinger = null
                        if (!previewOnly && petStrokeAccum > 140f) {
                            latestOnPet(false)
                        }
                        petStrokeAccum = 0f
                    },
                    onDragCancel = {
                        carryingBody = false
                        activeFinger = null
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

                        // Pulling Lumi far upward/sideways gently picks it up!
                        if (distFromBody <= creatureRadius() * 1.4f && distFromHome > creatureRadius() * 1.55f && dragAmount.y < -2f) {
                            carryingBody = true
                        }

                        if (!carryingBody && distFromBody <= creatureRadius() * 1.45f) {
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
                        } else if (!carryingBody && Random.nextFloat() < 0.25f) {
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

        drawCircadianBackdrop(
            aura = auraColor,
            timePhase = timePhase,
            isNapping = isNapping,
            timeSec = timeSec,
            motes = ambientMotes,
            creatureCenter = center
        )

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

        drawDigitalCreature(
            center = center,
            baseRadius = radius,
            scaleX = squashX,
            scaleY = squashY,
            tiltDeg = tiltDeg + spinAngleDeg,
            gazeOffset = Offset(gazeX, gazeY),
            blinkProgress = blinkProgress,
            expression = currentExpression,
            aura = auraColor,
            blushIntensity = maxOf(
                (petHappyTimer / 1.45f).coerceIn(0f, 1f),
                (hugBlissTimer / 2.0f).coerceIn(0f, 1f)
            ),
            timeSec = timeSec,
            floorY = floorY
        )

        if (!previewOnly && equippedCharm != LightCharm.NONE) {
            drawLightCharm(
                charm = equippedCharm,
                center = center,
                baseRadius = radius,
                scaleX = squashX,
                scaleY = squashY,
                tiltDeg = tiltDeg + spinAngleDeg,
                aura = auraColor,
                timeSec = timeSec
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
