package com.example.ui.creature

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import com.example.data.BreathingPhase
import com.example.data.CompanionRhythmTab
import com.example.data.LumiGesture
import com.example.data.LumiMindUiState
import com.example.data.MindGazeTarget
import com.example.data.MindIntent
import com.example.data.PlayToy
import com.example.data.SanctuaryMode
import com.example.data.SocialPosture
import com.example.data.TimeOfDayPhase
import com.example.data.TreatItem
import com.example.data.WeatherAmbience
import com.example.sensory.HapticCue
import com.example.sensory.SoundCue
import com.example.sensory.SoundSpatialContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

private fun LumiTerrariumState.motionPersonality(): MotionPersonalityParams =
    resolveMotionPersonality(
        stage = appearance.growthStage,
        archetype = appearance.personality,
        mood = appearance.mood,
        posture = session.innerLifeState.mood.posture
    )

/**
 * Kinematics, gaze, directional soft-body strain, gesture choreography, and blink physics
 * for [LumiTerrariumState]. Split into small functions to keep method bytecode compact.
 */
internal fun LumiTerrariumState.stepPostureFactors(
    dt: Float,
    radius: Float,
    busyWithInteraction: Boolean
) {
    val env = environment
    val dev = env.deviceState

    val targetMelt = when {
        carryingBody || activeFinger != null || session.isListeningVoice -> 0f
        autoBehavior == AutonomousBehavior.MELT && autoBehaviorTimer > 0f -> 1f
        !dev.isCharging && dev.batteryTempC >= 34.0f && !busyWithInteraction -> 0.34f
        else -> 0f
    }
    meltAmount += (targetMelt - meltAmount) * ((if (targetMelt > meltAmount) 1.35f else 5.2f) * dt).coerceAtMost(1f)
    if (meltAmount < 0.004f) meltAmount = 0f

    val targetCold = if (dev.batteryTempC < 22.0f) ((22.0f - dev.batteryTempC) / 6.0f).coerceIn(0f, 1f) else 0f
    tempColdHuddleFactor += (targetCold - tempColdHuddleFactor) * (1.8f * dt).coerceAtMost(1f)

    val targetMuteCurl = if (dev.isVolumeMuted && !busyWithInteraction && !session.isListeningVoice) 1f else 0f
    quietMuteCurlFactor += (targetMuteCurl - quietMuteCurlFactor) * (2.6f * dt).coerceAtMost(1f)

    val targetMusic = if (dev.isMusicActive && !env.isNapping && !env.lampActive) 1f else 0f
    musicGrooveFactor += (targetMusic - musicGrooveFactor) * (3.2f * dt).coerceAtMost(1f)

    val targetManner = if (dev.isMannerMode) 1f else 0f
    mannerCalmFactor += (targetManner - mannerCalmFactor) * (2.2f * dt).coerceAtMost(1f)

    if (volumeGlanceTimer > 0f) {
        volumeGlanceTimer = (volumeGlanceTimer - dt).coerceAtLeast(0f)
    }

    if (musicGrooveFactor > 0.35f && !busyWithInteraction) {
        musicMoteTimer -= dt
        if (musicMoteTimer <= 0f) {
            musicMoteTimer = 0.85f + Random.nextFloat() * 0.62f
            val shape = if (Random.nextFloat() < 0.68f) ParticleShape.NOTE else ParticleShape.SPARKLE
            val sideSign = if (sin(timeSec * 3.8f) >= 0f) 1f else -1f
            spawnSymbols(
                Offset(
                    posX + sideSign * radius * (0.45f + Random.nextFloat() * 0.45f),
                    posY - radius * (0.68f + Random.nextFloat() * 0.22f)
                ),
                1,
                if (shape == ParticleShape.NOTE) {
                    appearance.livingTint?.haloGlow ?: appearance.auraColor.haloGlow
                } else {
                    Color(0xFFFFE599)
                },
                shape,
                upwardDrift = 58f
            )
        }
    }
}

internal fun LumiTerrariumState.computeTargetPositionAndGaze(
    dt: Float,
    home: Offset,
    radius: Float,
    floorY: Float,
    busyWithInteraction: Boolean,
    habitatPose: HabitatTargetPose,
    innerEffect: InnerLifeFrameEffect
): Offset {
    val env = environment
    val app = appearance
    val ses = session
    val dev = env.deviceState
    val isLowBattery = !dev.isCharging && dev.batteryPercent < 20
    val currentThought = (ses.mindState as? LumiMindUiState.Active)?.thought
    val mindEnergyBoost = currentThought?.energyLevel ?: 0.55f
    val calmSlowdown = (1f - ((app.calmTrait - 20L).coerceAtLeast(0L) / 260f)).coerceIn(0.75f, 1.0f)
    val powerSlowdown = when {
        isLowBattery -> 0.72f
        dev.isCharging -> 1.08f
        else -> 1f
    }
    val personality = motionPersonality()
    val floatSpeed = (if (env.isNapping || autoBehavior == AutonomousBehavior.DOZING || env.isDeskMode) {
        1.05f * powerSlowdown
    } else {
        (1.55f + mindEnergyBoost * 0.75f) * calmSlowdown * powerSlowdown
    }) * personality.breathCadenceMultiplier
    val floatAmp = (if (env.isNapping || autoBehavior == AutonomousBehavior.DOZING) {
        radius * 0.04f
    } else {
        radius * (0.07f + mindEnergyBoost * 0.03f) * if (isLowBattery) 0.75f else 1f
    }) * personality.buoyancyAmplitudeMultiplier
    val tiltScale = when {
        env.isNapping -> 0.12f
        env.isDeskMode -> 0.22f
        else -> 1f
    }
    val gravityDriftX = (dev.tiltX * radius * 0.88f * tiltScale)
        .coerceIn(-canvasSize.width * 0.28f, canvasSize.width * 0.28f)
    val gravityDriftY = (dev.tiltY * radius * 0.42f * tiltScale)
        .coerceIn(-canvasSize.height * 0.14f, canvasSize.height * 0.14f)

    val baseAnchorX = habitatPose.targetX
    val baseAnchorY = habitatPose.targetY
    val grooveDamp = (1f - meltAmount * 0.65f) * (if (habitat.offscreenReturnTimer > 0f) 0f else 1f)
    val musicBeatWave = sin(timeSec * 3.8f)
    val musicSwayX = musicBeatWave * radius * 0.19f * musicGrooveFactor * grooveDamp
    val musicHopY = -abs(musicBeatWave) * radius * 0.145f * musicGrooveFactor * grooveDamp
    val meltDropY = (floorY - radius * 0.54f - baseAnchorY).coerceAtLeast(0f) * meltAmount
    val mannerFloatDamp = 1f - mannerCalmFactor * 0.25f

    var targetX = baseAnchorX + gravityDriftX * (if (habitatCozyCurl || meltAmount > 0.3f) 0.24f else 0.72f) + musicSwayX
    var targetY = baseAnchorY + meltDropY + musicHopY +
        gravityDriftY * (if (habitatCozyCurl || meltAmount > 0.3f) 0.20f else 0.65f) +
        sin(timeSec * floatSpeed) * (if (habitatCozyCurl || meltAmount > 0.3f) floatAmp * 0.34f else floatAmp) * mannerFloatDamp

    if (innerEffect.overrideTargetPos != null && activeFinger == null) {
        targetX = innerEffect.overrideTargetPos.x
        targetY = innerEffect.overrideTargetPos.y + sin(timeSec * floatSpeed) * (floatAmp * 0.45f)
    }
    if (activeFinger == null) {
        targetY += innerEffect.extraOffsetY
    }

    val finger = activeFinger
    return when {
        carryingBody && finger != null -> {
            val anchor = stretchAnchor ?: Offset(baseAnchorX, baseAnchorY)
            targetX = (anchor.x + (finger.x - anchor.x) * 0.62f).safeCoerceIn(radius * 0.82f, canvasSize.width - radius * 0.82f)
            targetY = (anchor.y + (finger.y - anchor.y) * 0.62f).safeCoerceIn(canvasSize.height * 0.14f, canvasSize.height * 0.78f)
            targetGazeX = ((finger.x - posX) / (radius * 1.35f)).coerceIn(-1f, 1f)
            targetGazeY = ((finger.y - posY) / (radius * 1.35f)).coerceIn(-1f, 1f)
            Offset(targetX, targetY)
        }
        finger != null && dragStartedOnBody && ses.activeMode != SanctuaryMode.PLAY -> {
            val affectionPull = (0.85f + ((app.affectionTrait - 20L).coerceAtLeast(0L) / 160f)).coerceIn(0.85f, 1.25f)
            val anchor = stretchAnchor ?: Offset(baseAnchorX, baseAnchorY)
            targetX = anchor.x + (finger.x - anchor.x).coerceIn(-radius * affectionPull, radius * affectionPull)
            targetY = anchor.y + (finger.y - anchor.y).coerceIn(-radius * 0.75f, radius * 0.75f)
            targetGazeX = ((finger.x - posX) / (radius * 1.4f)).coerceIn(-1f, 1f)
            targetGazeY = ((finger.y - posY) / (radius * 1.4f)).coerceIn(-1f, 1f)
            Offset(targetX, targetY)
        }
        innerEffect.gazeOverride != null && !ses.isListeningVoice -> {
            val gPt = innerEffect.gazeOverride
            if (hypot(gPt.x - posX, gPt.y - posY) < 4f) {
                targetGazeX = 0f
                targetGazeY = -0.04f
            } else {
                targetGazeX = ((gPt.x - posX) / (radius * 1.65f)).coerceIn(-0.92f, 0.92f)
                targetGazeY = ((gPt.y - posY) / (radius * 1.50f)).coerceIn(-0.85f, 0.75f)
            }
            Offset(targetX, targetY)
        }
        habitatPose.gazeTarget != null && !ses.isListeningVoice -> {
            val gPt = habitatPose.gazeTarget
            targetGazeX = ((gPt.x - posX) / (radius * 1.75f)).coerceIn(-0.92f, 0.92f)
            targetGazeY = ((gPt.y - posY) / (radius * 1.55f)).coerceIn(-0.85f, 0.75f)
            Offset(targetX, targetY)
        }
        else -> resolveSecondaryTargetAndGaze(
            dt = dt,
            home = home,
            radius = radius,
            baseTarget = Offset(targetX, targetY),
            floatSpeed = floatSpeed,
            floatAmp = floatAmp
        )
    }
}

private fun LumiTerrariumState.resolveSecondaryTargetAndGaze(
    dt: Float,
    home: Offset,
    radius: Float,
    baseTarget: Offset,
    floatSpeed: Float,
    floatAmp: Float
): Offset {
    val env = environment
    val ses = session
    var targetX = baseTarget.x
    var targetY = baseTarget.y
    val currentThought = (ses.mindState as? LumiMindUiState.Active)?.thought

    when {
        ses.activeMode == SanctuaryMode.PLAY && ses.selectedToy == PlayToy.LIGHT_BALL && lightBall.active -> {
            val chaseX = (lightBall.x - home.x).coerceIn(-canvasSize.width * 0.30f, canvasSize.width * 0.30f)
            val chaseY = (lightBall.y - home.y).coerceIn(-canvasSize.height * 0.18f, canvasSize.height * 0.18f)
            targetX = home.x + chaseX * 0.74f
            targetY = home.y + chaseY * 0.58f
            targetGazeX = ((lightBall.x - posX) / (radius * 1.9f)).coerceIn(-1f, 1f)
            targetGazeY = ((lightBall.y - posY) / (radius * 1.9f)).coerceIn(-1f, 1f)
        }
        ses.activeMode == SanctuaryMode.PLAY && ses.selectedToy == PlayToy.FIREFLY_CHASE && firefly.active -> {
            targetX = firefly.x.safeCoerceIn(radius * 1.1f, canvasSize.width - radius * 1.1f)
            targetY = firefly.y.safeCoerceIn(canvasSize.height * 0.20f, canvasSize.height * 0.70f)
            targetGazeX = ((firefly.x - posX) / (radius * 1.5f)).coerceIn(-1f, 1f)
            targetGazeY = ((firefly.y - posY) / (radius * 1.5f)).coerceIn(-1f, 1f)
        }
        env.isDeskMode && env.rhythmTab == CompanionRhythmTab.BREATHE && env.breathingState.isRunning -> {
            val breathEased = 0.5f - 0.5f * cos(env.breathingState.phaseProgress.coerceIn(0f, 1f) * PI.toFloat())
            val breathLift = when (env.breathingState.phase) {
                BreathingPhase.INHALE -> -radius * 0.10f * breathEased
                BreathingPhase.HOLD -> -radius * 0.10f
                BreathingPhase.EXHALE -> -radius * 0.10f * (1f - breathEased)
            }
            targetX = home.x
            targetY = home.y + breathLift
            targetGazeX = 0f
            targetGazeY = -0.02f
        }
        env.isDeskMode && clockCuriosityTimer > 0f && !env.isNapping -> {
            val wF = canvasSize.width.toFloat()
            val hF = canvasSize.height.toFloat()
            val lookPt = watercolorWash.latestTrackedDropletPosition(wF, hF)
                ?: Offset(clockCuriosityX * wF, clockCuriosityY * hF)
            targetGazeX = ((lookPt.x - posX) / (radius * 1.85f)).coerceIn(-0.85f, 0.85f)
            targetGazeY = ((lookPt.y - posY) / (radius * 1.55f)).coerceIn(-0.92f, 0.35f)
            targetX = home.x + ((lookPt.x - home.x) * 0.08f).coerceIn(-radius * 0.22f, radius * 0.22f)
            targetY = home.y - radius * 0.13f * clockPeekBoost + sin(timeSec * floatSpeed) * (floatAmp * 0.65f)
        }
        ses.isListeningVoice -> {
            if (!habitatSleepyEyes) {
                targetX = home.x
                targetY = home.y - radius * 0.06f + sin(timeSec * 3.0f) * (radius * 0.03f)
            }
            targetGazeX = 0f
            targetGazeY = -0.06f
        }
        volumeGlanceTimer > 0f && !env.isNapping -> {
            targetGazeX = 0.94f
            targetGazeY = -0.18f
        }
        ses.mindState is LumiMindUiState.Thinking -> {
            targetGazeX = 0.42f
            targetGazeY = -0.35f
        }
        currentThought != null && mindActionTimer > 0f && !env.isNapping -> {
            val adjusted = applyMindThoughtTargetAndGaze(home, radius, targetX, targetY, currentThought)
            targetX = adjusted.x
            targetY = adjusted.y
        }
        autoBehavior == AutonomousBehavior.CURIOUS_PEEK -> {
            targetX = home.x + autoPeekDir * radius * 0.28f
            targetGazeX = autoPeekDir * 0.78f
            targetGazeY = -0.36f
        }
        autoBehavior == AutonomousBehavior.SOFT_NOD -> {
            val nodP = (1f - (autoBehaviorTimer / 1.15f)).coerceIn(0f, 1f)
            val nodWave = sin(nodP * twoPi() * 2f)
            targetY += nodWave * (radius * 0.085f)
            targetGazeX = 0f
            targetGazeY = nodWave * 0.24f
        }
        autoBehavior == AutonomousBehavior.PLAYFUL_WINK -> {
            targetGazeX = winkSide * 0.14f
            targetGazeY = -0.06f
        }
        autoBehavior == AutonomousBehavior.DROWSY_BOB -> {
            val bobP = (1f - (autoBehaviorTimer / 2.6f)).coerceIn(0f, 1f)
            val droop = if (bobP < 0.74f) {
                sin((bobP / 0.74f) * (PI.toFloat() * 0.5f))
            } else {
                val recover = (bobP - 0.74f) / 0.26f
                (1f - recover) * 0.6f - sin(recover * PI.toFloat()) * 0.28f
            }
            targetY += droop * (radius * 0.14f)
            targetGazeX = 0f
            targetGazeY = droop * 0.44f
        }
        autoBehavior == AutonomousBehavior.YAWN -> {
            val yawnP = (1f - (autoBehaviorTimer / 2.25f)).coerceIn(0f, 1f)
            val lift = sin(yawnP * PI.toFloat()).coerceIn(0f, 1f)
            targetY -= lift * (radius * 0.055f)
            targetGazeX = 0f
            targetGazeY = -0.14f * lift
        }
        autoBehavior == AutonomousBehavior.SHIVER_SHAKE -> {
            val shiverP = (1f - (autoBehaviorTimer / 0.95f)).coerceIn(0f, 1f)
            val env = sin(shiverP * PI.toFloat()).coerceIn(0f, 1f)
            targetX += sin(timeSec * 42f) * (radius * 0.055f * env)
            targetGazeX = sin(timeSec * 42f) * 0.18f * env
            targetGazeY = 0.08f
        }
        autoBehavior == AutonomousBehavior.COZY_ROLL -> {
            val rollP = (1f - (autoBehaviorTimer / 1.85f)).coerceIn(0f, 1f)
            val wave = sin(rollP * PI.toFloat()).coerceIn(0f, 1f)
            targetX += cozyRollDir * radius * 0.14f * wave
            targetGazeX = cozyRollDir * 0.35f * wave
            targetGazeY = 0.14f * wave
        }
        else -> updateIdleMicroSaccadeGaze(dt, radius)
    }
    return Offset(targetX, targetY)
}

private fun LumiTerrariumState.applyMindThoughtTargetAndGaze(
    home: Offset,
    radius: Float,
    inX: Float,
    inY: Float,
    thought: com.example.data.LumiThought
): Offset {
    var tx = inX
    var ty = inY
    if (mindHesitationTimer > 0f) {
        targetGazeX = 0.15f * sin(timeSec * 1.6f)
        targetGazeY = -0.08f
        return Offset(tx, ty)
    }
    when (thought.gazeTarget) {
        MindGazeTarget.USER -> {
            targetGazeX = 0f
            targetGazeY = -0.04f
        }
        MindGazeTarget.FEED_DOCK -> {
            targetGazeX = -0.32f
            targetGazeY = 0.76f
            tx = home.x - radius * 0.18f
        }
        MindGazeTarget.PLAY_DOCK -> {
            targetGazeX = 0.36f
            targetGazeY = 0.74f
            tx = home.x + radius * 0.20f
        }
        MindGazeTarget.SKY -> {
            targetGazeX = 0.28f
            targetGazeY = -0.68f
            ty -= radius * 0.14f
        }
        MindGazeTarget.SIDE_PEEK -> {
            targetGazeX = 0.74f
            targetGazeY = -0.22f
            tx = home.x + radius * 0.24f
        }
        MindGazeTarget.SOFT_DOWN -> {
            targetGazeX = 0f
            targetGazeY = 0.36f
        }
    }
    if (thought.intent == MindIntent.SEEK_AFFECTION || thought.intent == MindIntent.HESITATE_THEN_APPROACH) {
        ty -= radius * 0.10f
    }
    return Offset(tx, ty)
}

private fun LumiTerrariumState.updateIdleMicroSaccadeGaze(dt: Float, radius: Float) {
    val env = environment
    val wF = canvasSize.width.toFloat()
    val hF = canvasSize.height.toFloat()

    val curiousWeatherPt = if (!env.isNapping) {
        weatherState.nearestCuriousParticle(
            weather = env.weatherAmbience,
            creatureCenter = Offset(posX, posY),
            width = wF,
            height = hF,
            maxDist = radius * 2.5f
        )
    } else null

    val glassDropPt = if (!env.isNapping) {
        glassState.featuredRaindropOffset(width = wF, height = hF)
    } else null

    if (glassDropPt != null && sin(timeSec * 0.48f) > 0.35f) {
        targetGazeX = ((glassDropPt.x - posX) / (radius * 2.2f)).coerceIn(-0.74f, 0.74f)
        targetGazeY = ((glassDropPt.y - posY) / (radius * 2.2f)).coerceIn(-0.66f, 0.56f)
    } else if (env.weatherAmbience == WeatherAmbience.GENTLE_RAIN && weatherState.rainShieldGlow > 0.45f && !env.isNapping) {
        targetGazeX = sin(timeSec * 1.4f) * 0.16f
        targetGazeY = -0.42f
    } else if (curiousWeatherPt != null && sin(timeSec * 0.55f) > 0.25f) {
        targetGazeX = ((curiousWeatherPt.x - posX) / (radius * 2.1f)).coerceIn(-0.72f, 0.72f)
        targetGazeY = ((curiousWeatherPt.y - posY) / (radius * 2.1f)).coerceIn(-0.68f, 0.52f)
    } else {
        saccadeTimer -= dt
        if (saccadeTimer <= 0f) {
            val prevIdleGazeX = idleGazeX
            val cadenceScale = (1f / motionPersonality().microSaccadeRateMultiplier).coerceIn(0.68f, 1.55f)
            val roll = Random.nextFloat()
            when {
                roll < 0.44f -> {
                    idleGazeX = (Random.nextFloat() - 0.5f) * 0.14f
                    idleGazeY = (Random.nextFloat() - 0.5f) * 0.10f
                    saccadeTimer = (1.6f + Random.nextFloat() * 2.2f) * cadenceScale
                }
                roll < 0.72f -> {
                    idleGazeX = (if (Random.nextBoolean()) 1f else -1f) * (0.34f + Random.nextFloat() * 0.34f)
                    idleGazeY = -0.14f - Random.nextFloat() * 0.26f
                    saccadeTimer = (1.2f + Random.nextFloat() * 1.6f) * cadenceScale
                }
                else -> {
                    idleGazeX = (Random.nextFloat() - 0.5f) * 0.32f
                    idleGazeY = 0.14f + Random.nextFloat() * 0.18f
                    saccadeTimer = (1.3f + Random.nextFloat() * 1.5f) * cadenceScale
                }
            }
            if (abs(idleGazeX - prevIdleGazeX) > 0.36f && !env.isNapping) {
                blinkTimer = minOf(blinkTimer, 0.03f)
            }
        }
        targetGazeX = idleGazeX
        targetGazeY = idleGazeY
    }
}

internal fun LumiTerrariumState.applyGestureKinematics(
    inX: Float,
    inY: Float,
    radius: Float
): Offset {
    val gestureNow = activeGesture
    if (gestureNow == null || gestureTimer <= 0f) return Offset(inX, inY)

    var targetX = inX
    var targetY = inY
    val gestureProgress = if (gestureDuration > 0f) (1f - (gestureTimer / gestureDuration)).coerceIn(0f, 1f) else 0f
    val aura = appearance.auraColor

    when (gestureNow) {
        LumiGesture.NOD_YES -> {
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
                spawnRipple(Offset(posX, posY), radius * 2.1f, aura.haloGlow, 0.48f)
                spawnSymbols(Offset(posX, posY - radius * 0.4f), 8, Color(0xFFFFD873), ParticleShape.SPARKLE, upwardDrift = 85f)
            }
        }
        LumiGesture.COMFORT_GLOW -> {
            targetY += sin(gestureProgress * twoPi()) * (radius * 0.06f)
            targetGazeX = 0f
            targetGazeY = -0.02f
        }
        LumiGesture.TWIRL_DANCE -> {
            targetY -= sin(gestureProgress * PI.toFloat()) * (radius * 0.18f)
        }
        LumiGesture.CHEER_BOUNCE -> {
            val hopCycle = (gestureProgress * 3f) % 1f
            val hopLift = sin(hopCycle * PI.toFloat()).coerceIn(0f, 1f)
            targetY -= hopLift * (radius * 0.44f)
            targetX += sin(gestureProgress * twoPi() * 1.5f) * (radius * 0.10f)
            targetGazeX = 0f
            targetGazeY = -0.10f
            if (gestureProgress >= 0.34f && cheerHopStage < 2) {
                cheerHopStage = 2
                velY -= 240f
                squashX = 0.84f
                squashY = 1.22f
                spawnRipple(Offset(posX, posY), radius * 1.95f, aura.haloGlow, 0.50f)
                spawnSymbols(Offset(posX, posY - radius * 0.45f), 8, Color(0xFFFFD86B), ParticleShape.SPARKLE, upwardDrift = 92f)
            } else if (gestureProgress >= 0.67f && cheerHopStage < 3) {
                cheerHopStage = 3
                velY -= 265f
                squashX = 0.83f
                squashY = 1.24f
                spawnRipple(Offset(posX, posY), radius * 2.25f, Color(0xFFFFD86B), 0.56f)
                spawnSymbols(Offset(posX, posY - radius * 0.5f), 11, Color(0xFFFFD86B), ParticleShape.SPARKLE, upwardDrift = 102f)
                spawnSymbols(Offset(posX, posY - radius * 0.3f), 5, aura.haloGlow, ParticleShape.SPARKLE, upwardDrift = 80f)
            }
        }
    }
    return Offset(targetX, targetY)
}

internal fun LumiTerrariumState.stepBodySpringsAndSquash(
    dt: Float,
    radius: Float,
    target: Offset,
    habitatPose: HabitatTargetPose,
    innerEffect: InnerLifeFrameEffect
) {
    val env = environment
    val ses = session
    val dev = env.deviceState
    val personality = motionPersonality()
    val tiltScale = when {
        env.isNapping -> 0.12f
        env.isDeskMode -> 0.22f
        else -> 1f
    }

    if (jumpAnticipationPending) {
        jumpAnticipationTimer -= dt
        if (jumpAnticipationTimer <= 0f) {
            jumpAnticipationPending = false
            jumpAnticipationTimer = 0f
            velX += jumpAnticipationVelX
            velY += jumpAnticipationVelY
            squashX = 0.89f
            squashY = 1.15f
            triggerSurfaceJiggle(0.40f)
        }
    }

    if (flickGlideTimer > 0f && !carryingBody && activeFinger == null) {
        stepFlickGlideWithWallBounce(dt, radius)
    } else {
        if (carryingBody || activeFinger != null) flickGlideTimer = 0f
        val stiffness = when {
            carryingBody -> 48f
            ses.activeMode == SanctuaryMode.PLAY && ses.selectedToy == PlayToy.FIREFLY_CHASE -> 28f
            innerEffect.overrideStiffness != null && activeFinger == null -> innerEffect.overrideStiffness
            else -> habitatPose.followSpeedStiffness
        }
        val damping = if (carryingBody) 9.5f else 5.8f
        velX += ((target.x - posX) * stiffness - velX * damping) * dt
        velY += ((target.y - posY) * stiffness - velY * damping) * dt
        posX += velX * dt
        posY += velY * dt
    }

    if (!carryingBody && prevVelY > 150f && velY < prevVelY * 0.55f && posY >= canvasSize.height * 0.56f) {
        floorSquishAmount = maxOf(floorSquishAmount, (prevVelY / 520f).coerceIn(0.20f, 0.72f))
        triggerSurfaceJiggle(0.28f)
    }
    prevVelY = velY

    followVelX += ((posX - followX) * 28f - followVelX * 7.2f) * dt
    followVelY += ((posY - followY) * 28f - followVelY * 7.2f) * dt
    followX += followVelX * dt
    followY += followVelY * dt

    val targetParallaxX = (dev.tiltX * 26f * tiltScale).coerceIn(-28f, 28f)
    val targetParallaxY = (dev.tiltY * 18f * tiltScale).coerceIn(-20f, 20f)
    parallaxX += (targetParallaxX - parallaxX) * (5.5f * dt).coerceAtMost(1f)
    parallaxY += (targetParallaxY - parallaxY) * (5.5f * dt).coerceAtMost(1f)

    stepFaceLagAndSoftBodyDecays(dt, radius)

    val (desiredSX, desiredSY) = computeDesiredSquash(innerEffect)
    val squashStiff = 115f / personality.squishSoftnessMultiplier.coerceIn(0.85f, 1.25f)
    val squashDamp = 13.5f
    squashVelX += ((desiredSX - squashX) * squashStiff - squashVelX * squashDamp) * dt
    squashVelY += ((desiredSY - squashY) * squashStiff - squashVelY * squashDamp) * dt
    squashX = (squashX + squashVelX * dt).coerceIn(0.66f, 1.44f)
    squashY = (squashY + squashVelY * dt).coerceIn(0.64f, 1.38f)
}

private fun LumiTerrariumState.stepFlickGlideWithWallBounce(dt: Float, radius: Float) {
    flickGlideTimer = (flickGlideTimer - dt).coerceAtLeast(0f)
    velX *= (1f - 1.85f * dt).coerceAtLeast(0f)
    velY += 160f * dt
    velY *= (1f - 1.45f * dt).coerceAtLeast(0f)
    posX += velX * dt
    posY += velY * dt

    val wF = canvasSize.width.toFloat().coerceAtLeast(radius * 2.5f)
    val hF = canvasSize.height.toFloat().coerceAtLeast(radius * 3f)
    val minX = radius * 1.05f
    val maxX = wF - radius * 1.05f
    val minY = hF * 0.14f
    val maxY = hF * 0.73f - radius * 0.30f

    if (posX <= minX || posX >= maxX) {
        posX = posX.coerceIn(minX, maxX)
        if (abs(velX) > 110f) {
            wallSquishSide = if (posX >= maxX) 1f else -1f
            wallSquishAmount = maxOf(wallSquishAmount, (abs(velX) / 520f).coerceIn(0.32f, 0.90f))
            triggerSurfaceJiggle(0.54f)
            triggerHaptic(HapticCue.POKE_BOUNCE)
            spawnRipple(
                Offset(posX + wallSquishSide * radius * 0.75f, posY),
                radius * 1.5f,
                appearance.auraColor.haloGlow,
                0.36f
            )
            sensoryEngine?.playSound(
                SoundCue.MOCHI_BOUNCE,
                SoundSpatialContext(
                    normX = creatureNormX(),
                    intensity = (abs(velX) / 560f).coerceIn(0.30f, 0.78f),
                    closeToGlass = true
                )
            )
        }
        velX = -velX * 0.58f
    }
    if (posY >= maxY) {
        posY = maxY
        if (velY > 120f) {
            floorSquishAmount = maxOf(floorSquishAmount, (velY / 460f).coerceIn(0.28f, 0.85f))
            triggerSurfaceJiggle(0.40f)
        }
        velY = -velY * 0.42f
    } else if (posY <= minY) {
        posY = minY
        velY = -velY * 0.45f
    }
}

private fun LumiTerrariumState.stepFaceLagAndSoftBodyDecays(dt: Float, radius: Float) {
    val targetLagX = (-velX * 0.015f).coerceIn(-radius * 0.10f, radius * 0.10f)
    val targetLagY = (-velY * 0.013f).coerceIn(-radius * 0.085f, radius * 0.085f)
    val maxLag = radius * 0.13f
    faceLagVelX += ((targetLagX - faceLagX) * 56f - faceLagVelX * 9.0f) * dt
    faceLagVelY += ((targetLagY - faceLagY) * 56f - faceLagVelY * 9.0f) * dt
    faceLagX = (faceLagX + faceLagVelX * dt).coerceIn(-maxLag, maxLag)
    faceLagY = (faceLagY + faceLagVelY * dt).coerceIn(-maxLag, maxLag)

    floorSquishAmount = (floorSquishAmount - dt * 3.8f).coerceAtLeast(0f)
    wallSquishAmount = (wallSquishAmount - dt * 4.0f).coerceAtLeast(0f)
    crownPatAmount = (crownPatAmount - dt * 4.2f).coerceAtLeast(0f)
    jigglePhase = (jigglePhase + dt * 16.5f) % twoPi()
    jiggleAmp = (jiggleAmp - dt * 2.8f).coerceAtLeast(0f)
    if (jiggleAmp < 0.004f) jiggleAmp = 0f

    if (activeFinger == null) {
        touchIndentStrength = (touchIndentStrength - dt * 6.5f).coerceAtLeast(0f)
        cheekNuzzleDir = if (abs(cheekNuzzleDir) < 0.01f) 0f else cheekNuzzleDir * (1f - (3.0f * dt).coerceAtMost(0.9f))
    }
    if (vocalPulseTimer > 0f) vocalPulseTimer = (vocalPulseTimer - dt).coerceAtLeast(0f)
    if (heartbeatPulseTimer > 0f) heartbeatPulseTimer = (heartbeatPulseTimer - dt).coerceAtLeast(0f)
}

private fun LumiTerrariumState.computeDesiredSquash(innerEffect: InnerLifeFrameEffect): Pair<Float, Float> {
    val env = environment
    val ses = session
    val gestureNow = activeGesture
    val gestureProgress = if (gestureNow != null && gestureDuration > 0f) {
        (1f - (gestureTimer / gestureDuration)).coerceIn(0f, 1f)
    } else 0f

    val slowCalmBreath = env.isNapping || autoBehavior == AutonomousBehavior.DOZING || habitatCozyCurl
    val personality = motionPersonality()
    val breathRate = (if (slowCalmBreath) 1.15f else 2.05f) * personality.breathCadenceMultiplier
    val breathAmp = if (slowCalmBreath) 0.044f else 0.025f
    val breathWave = sin(timeSec * breathRate) + 0.24f * sin(timeSec * breathRate * 2f - 0.65f)
    val breath = 1f + breathWave * breathAmp
    val blinkMicroDip = blinkProgress * 0.024f
    var desiredSX = (if (habitatCozyCurl) breath + 0.06f else breath) + blinkMicroDip
    var desiredSY = (if (habitatCozyCurl) (2f - breath) - 0.06f else (2f - breath)) - blinkMicroDip

    when {
        carryingBody -> {
            desiredSX = 1f
            desiredSY = 1f
        }
        jumpAnticipationPending && jumpAnticipationTimer > 0f -> {
            desiredSX = 1.11f
            desiredSY = 0.89f
        }
        env.isDeskMode && env.rhythmTab == CompanionRhythmTab.BREATHE && env.breathingState.isRunning -> {
            val eased = 0.5f - 0.5f * cos(env.breathingState.phaseProgress.coerceIn(0f, 1f) * PI.toFloat())
            val breathScale = when (env.breathingState.phase) {
                BreathingPhase.INHALE -> 0.92f + eased * 0.25f
                BreathingPhase.HOLD -> 1.17f + sin(timeSec * 2.6f) * 0.014f
                BreathingPhase.EXHALE -> 1.17f - eased * 0.25f
            }
            desiredSX = breathScale
            desiredSY = breathScale
        }
        gestureNow == LumiGesture.CURIOUS_LEAN && gestureTimer > 0f -> {
            val leanSwell = 1.07f + sin(gestureProgress * PI.toFloat()) * 0.05f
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
        gestureNow == LumiGesture.CHEER_BOUNCE && gestureTimer > 0f -> {
            val hopWave = sin(((gestureProgress * 3f) % 1f) * PI.toFloat())
            desiredSX = 1.04f - hopWave * 0.14f
            desiredSY = 0.96f + hopWave * 0.18f
        }
        meltAmount > 0.05f -> {
            val slowBreath = sin(timeSec * 1.05f) * 0.018f
            desiredSX = 1f + meltAmount * 0.31f + slowBreath
            desiredSY = 1f - meltAmount * 0.27f - slowBreath
        }
        autoBehavior == AutonomousBehavior.YAWN && autoBehaviorTimer > 0f -> {
            val yawnP = (1f - (autoBehaviorTimer / 2.25f)).coerceIn(0f, 1f)
            val s = sin(yawnP * PI.toFloat()).coerceIn(0f, 1f) * 0.075f
            desiredSX = 1f - s * 0.55f
            desiredSY = 1f + s
        }
        autoBehavior == AutonomousBehavior.SHIVER_SHAKE && autoBehaviorTimer > 0f -> {
            val shiv = sin(timeSec * 44f) * 0.045f
            desiredSX = 1f + shiv
            desiredSY = 1f - shiv
        }
        autoBehavior == AutonomousBehavior.COZY_ROLL && autoBehaviorTimer > 0f -> {
            desiredSX = 1.07f
            desiredSY = 0.94f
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
            desiredSX = 1f
            desiredSY = 1f
        }
        ses.isListeningVoice -> {
            val voicePulse = ses.voiceLevel.coerceIn(0f, 1f) * 0.065f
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
        else -> {
            val musicBounce = cos(timeSec * 7.6f) * 0.068f * musicGrooveFactor
            desiredSX += musicBounce
            desiredSY -= musicBounce
        }
    }

    val huddleShrink = 1f - (tempColdHuddleFactor * 0.065f + quietMuteCurlFactor * 0.075f).coerceAtMost(0.11f)
    desiredSX *= huddleShrink * glassScaleFactor * innerEffect.extraScaleX
    desiredSY *= huddleShrink * glassScaleFactor * innerEffect.extraScaleY
    if (!carryingBody) {
        desiredSX += floorSquishAmount * 0.09f - wallSquishAmount * 0.08f + crownPatAmount * 0.07f
        desiredSY += -floorSquishAmount * 0.08f + wallSquishAmount * 0.07f - crownPatAmount * 0.07f
    }
    if (innerEffect.warmMeltBonus > 0f && !carryingBody) {
        desiredSX += innerEffect.warmMeltBonus * 0.32f
        desiredSY -= innerEffect.warmMeltBonus * 0.24f
    }
    return desiredSX to desiredSY
}

internal fun LumiTerrariumState.stepDirectionalStrainAndTilt(
    dt: Float,
    home: Offset,
    radius: Float,
    habitatPose: HabitatTargetPose,
    innerEffect: InnerLifeFrameEffect
) {
    val env = environment
    val ses = session
    val dev = env.deviceState
    val finger = activeFinger
    var targetE1 = 0f
    var targetE2 = 0f
    var targetPullFaceX = 0f
    var targetPullFaceY = 0f

    if (carryingBody && finger != null) {
        val anchor = stretchAnchor ?: home
        val pullDx = (finger.x - posX) + (finger.x - anchor.x) * 0.28f
        val pullDy = (finger.y - posY) + (finger.y - anchor.y) * 0.28f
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
    } else if (habitat.wakeStretchTimer > 0f) {
        val stretchPhase = sin(((1.35f - habitat.wakeStretchTimer) / 1.35f).coerceIn(0f, 1f) * PI.toFloat())
        targetE1 = (stretchPhase * 0.28f) * cos(PI.toFloat())
    } else if (autoBehavior == AutonomousBehavior.STRETCH && autoBehaviorTimer > 0f) {
        val stretchPhase = sin(((1.45f - autoBehaviorTimer) / 1.45f).coerceIn(0f, 1f) * PI.toFloat())
        val stretchMag = stretchPhase * 0.30f
        targetE1 = stretchMag * cos(2f * autoStretchAngleRad)
        targetE2 = stretchMag * sin(2f * autoStretchAngleRad)
    } else if (meltAmount > 0.05f && !carryingBody && finger == null) {
        targetE1 = 0.22f * meltAmount
        targetPullFaceY = radius * 0.085f * meltAmount
    } else {
        var appliedPreStretch = false
        if (finger != null && dragStartedOnBody && ses.activeMode != SanctuaryMode.PLAY) {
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

    val strainStiff = if (carryingBody) 128f else 158f
    val strainDamp = if (carryingBody) 15.5f else 8.6f
    strainVelE1 += ((targetE1 - strainE1) * strainStiff - strainVelE1 * strainDamp) * dt
    strainVelE2 += ((targetE2 - strainE2) * strainStiff - strainVelE2 * strainDamp) * dt
    strainE1 = (strainE1 + strainVelE1 * dt).coerceIn(-0.62f, 0.62f)
    strainE2 = (strainE2 + strainVelE2 * dt).coerceIn(-0.62f, 0.62f)
    pullFaceX += (targetPullFaceX - pullFaceX) * (12f * dt).coerceAtMost(1f)
    pullFaceY += (targetPullFaceY - pullFaceY) * (12f * dt).coerceAtMost(1f)

    val gestureNow = activeGesture
    val gestureProgress = if (gestureNow != null && gestureDuration > 0f) {
        (1f - (gestureTimer / gestureDuration)).coerceIn(0f, 1f)
    } else 0f

    spinAngleDeg = 0f

    val personality = motionPersonality()
    val targetYawDeg = when {
        gestureNow == LumiGesture.TWIRL_DANCE && gestureTimer > 0f ->
            sin(gestureProgress * twoPi()) * 46f
        autoBehavior == AutonomousBehavior.HAPPY_SPIN && autoBehaviorTimer > 0f -> {
            val sp = (1f - (autoBehaviorTimer / 1.05f)).coerceIn(0f, 1f)
            sin(sp * twoPi()) * 44f
        }
        autoBehavior == AutonomousBehavior.COZY_ROLL && autoBehaviorTimer > 0f -> {
            val rp = (1f - (autoBehaviorTimer / 1.85f)).coerceIn(0f, 1f)
            sin(rp * PI.toFloat()) * 34f * cozyRollDir
        }
        autoBehavior == AutonomousBehavior.SHIVER_SHAKE && autoBehaviorTimer > 0f -> {
            val sp = (1f - (autoBehaviorTimer / 0.95f)).coerceIn(0f, 1f)
            sin(timeSec * 36f) * 14f * sin(sp * PI.toFloat())
        }
        glassPressAmount > 0.05f -> glassPressDirX * 26f * glassPressAmount
        abs(cheekNuzzleDir) > 0.05f -> cheekNuzzleDir * 18f
        ses.innerLifeState.mood.posture == SocialPosture.SOFT_SULK && !carryingBody && activeFinger == null ->
            (if (posX < home.x) -1f else 1f) * 20f
        else -> (gazeX * 24f + (velX * 0.020f).coerceIn(-12f, 12f)) * personality.yawTurnRangeMultiplier
    }
    yawAngleDeg = (yawAngleDeg + (targetYawDeg - yawAngleDeg) * (6.8f * dt).coerceAtMost(1f)).coerceIn(-52f, 52f)

    val currentThought = (ses.mindState as? LumiMindUiState.Active)?.thought
    val extraTilt = when {
        dizzyTimer > 0f -> sin(timeSec * 19f) * 18f * (dizzyTimer / 1.65f).coerceIn(0.25f, 1f)
        gestureNow == LumiGesture.CURIOUS_LEAN && gestureTimer > 0f -> 18f * sin(gestureProgress * PI.toFloat())
        gestureNow == LumiGesture.SHY_SNUGGLE && gestureTimer > 0f -> sin(gestureProgress * twoPi() * 2.5f) * 15f
        gestureNow == LumiGesture.TWIRL_DANCE && gestureTimer > 0f -> sin(gestureProgress * twoPi()) * 9.5f
        gestureNow == LumiGesture.COMFORT_GLOW && gestureTimer > 0f -> sin(gestureProgress * twoPi()) * 7f
        gestureNow == LumiGesture.CHEER_BOUNCE && gestureTimer > 0f -> sin(gestureProgress * twoPi() * 3f) * 13.5f
        reunionTimer > 0f -> sin(timeSec * 11f) * 10f
        tickleTimer > 0f -> sin(timeSec * 28f) * 14f
        autoBehavior == AutonomousBehavior.HAPPY_SPIN && autoBehaviorTimer > 0f -> {
            val sp = (1f - (autoBehaviorTimer / 1.05f)).coerceIn(0f, 1f)
            sin(sp * twoPi()) * 8.5f
        }
        autoBehavior == AutonomousBehavior.YAWN && autoBehaviorTimer > 0f -> {
            val yp = (1f - (autoBehaviorTimer / 2.25f)).coerceIn(0f, 1f)
            sin(yp * PI.toFloat()) * 4.5f
        }
        autoBehavior == AutonomousBehavior.SHIVER_SHAKE && autoBehaviorTimer > 0f -> {
            val sp = (1f - (autoBehaviorTimer / 0.95f)).coerceIn(0f, 1f)
            sin(timeSec * 42f) * 7.5f * sin(sp * PI.toFloat())
        }
        autoBehavior == AutonomousBehavior.COZY_ROLL && autoBehaviorTimer > 0f -> {
            val rp = (1f - (autoBehaviorTimer / 1.85f)).coerceIn(0f, 1f)
            cozyRollDir * sin(rp * PI.toFloat()) * 11f
        }
        autoBehavior == AutonomousBehavior.CURIOUS_PEEK -> autoPeekDir * 13f
        autoBehavior == AutonomousBehavior.PLAYFUL_WINK -> winkSide * 8.5f
        autoBehavior == AutonomousBehavior.DROWSY_BOB -> sin(timeSec * 1.4f) * 6.5f
        abs(cheekNuzzleDir) > 0.05f -> cheekNuzzleDir * 8.5f
        eatingTimer > 0f && eatingTreatKind == TreatItem.PRISM_RAMUNE -> sin(timeSec * 16f) * 14f
        ses.isListeningVoice -> 7.5f + sin(timeSec * 4.5f) * (2.5f + ses.voiceLevel.coerceIn(0f, 1f) * 4.5f)
        volumeGlanceTimer > 0f && !env.isNapping -> 11.5f
        ses.mindState is LumiMindUiState.Thinking || mindHesitationTimer > 0f -> 8.5f
        currentThought != null && mindActionTimer > 0f && currentThought.intent == MindIntent.JOYFUL_WIGGLE ->
            sin(timeSec * 12f) * 11f
        currentThought != null && mindActionTimer > 0f && currentThought.intent == MindIntent.OBSERVE_CURIOUSLY -> 9.5f
        env.isDeskMode && clockCuriosityTimer > 0f && !env.isNapping ->
            (if (clockCuriosityX >= 0.5f) 1f else -1f) * (6.5f + 5.5f * clockPeekBoost)
        musicGrooveFactor > 0.2f && meltAmount < 0.45f && habitat.offscreenReturnTimer <= 0f ->
            sin(timeSec * 3.8f) * 13.5f * musicGrooveFactor
        habitatPose.extraTiltDeg != 0f -> habitatPose.extraTiltDeg
        else -> 0f
    }

    val shyGlance = innerEffect.shyGlanceOffsetX
    if (shyGlance != 0f) {
        targetGazeX = (targetGazeX + shyGlance).coerceIn(-1f, 1f)
    }
    val gazeLerp = (15.5f * personality.gazeResponsivenessMultiplier * dt).coerceAtMost(1f)
    gazeX += (targetGazeX - gazeX) * gazeLerp
    gazeY += (targetGazeY - gazeY) * gazeLerp

    val tiltScale = when {
        env.isNapping -> 0.12f
        env.isDeskMode -> 0.22f
        else -> 1f
    }
    val targetTilt = (velX * 0.015f).coerceIn(-12f, 12f) + extraTilt +
        innerEffect.extraTiltDeg + gazeX * 6.5f + dev.tiltX * 11f * tiltScale
    tiltDeg += (targetTilt - tiltDeg) * (7.2f * dt).coerceAtMost(1f)
}

internal fun LumiTerrariumState.stepBlinkAndDecayTimers(
    dt: Float,
    radius: Float,
    busyWithInteraction: Boolean
) {
    val env = environment
    val ses = session

    val targetDrowsy = when {
        ses.isListeningVoice && (habitatSleepyEyes || env.isNapping || autoBehavior == AutonomousBehavior.DOZING) -> 0.34f
        ses.isListeningVoice -> 0f
        env.isNapping || env.lampActive -> 0.55f
        habitat.sleepyWakeUpTimer > 0f -> 0.40f
        autoBehavior == AutonomousBehavior.DOZING || habitatSleepyEyes ->
            (0.55f - musicGrooveFactor * 0.48f).coerceAtLeast(0.04f)
        meltAmount > 0.45f -> 0.36f * meltAmount
        autoBehavior == AutonomousBehavior.DROWSY_BOB -> 0.48f
        env.timePhase == TimeOfDayPhase.NIGHT && !busyWithInteraction && musicGrooveFactor < 0.25f -> 0.16f
        else -> 0f
    }
    drowsyLidAmount += (targetDrowsy - drowsyLidAmount) * (4.2f * dt).coerceAtMost(1f)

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
                doubleBlinkPending = Random.nextFloat() < 0.26f
                blinkTimer = 2.4f + Random.nextFloat() * 3.4f
            }
        }
    }

    val winkAmount = if (autoBehavior == AutonomousBehavior.PLAYFUL_WINK && autoBehaviorTimer > 0f) {
        val wp = (1f - (autoBehaviorTimer / 0.85f)).coerceIn(0f, 1f)
        sin(wp * PI.toFloat()).coerceIn(0f, 1f)
    } else 0f
    leftBlinkProgress = if (winkAmount > 0.05f && winkSide < 0) maxOf(blinkProgress, winkAmount) else blinkProgress
    rightBlinkProgress = if (winkAmount > 0.05f && winkSide > 0) maxOf(blinkProgress, winkAmount) else blinkProgress

    if (env.isNapping || autoBehavior == AutonomousBehavior.DOZING) {
        zzzEmitTimer -= dt
        if (zzzEmitTimer <= 0f) {
            zzzEmitTimer = 1.65f
            spawnSymbols(
                Offset(posX + radius * 0.55f, posY - radius * 0.72f),
                1,
                appearance.auraColor.bodyCore.copy(alpha = 0.85f),
                ParticleShape.ZZZ,
                upwardDrift = 38f
            )
        }
    }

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
}
