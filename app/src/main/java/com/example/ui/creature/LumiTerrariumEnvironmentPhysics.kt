package com.example.ui.creature

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import com.example.data.CompanionMood
import com.example.data.HabitatActivity
import com.example.data.IncenseOfLightStateMachine
import com.example.data.IncensePhase
import com.example.data.MemoryEchoCue
import com.example.data.MindIntent
import com.example.data.PlayToy
import com.example.data.SanctuaryMode
import com.example.data.TactileHabitKind
import com.example.data.TimeOfDayPhase
import com.example.data.TreatItem
import com.example.data.WeatherAmbience
import com.example.sensory.HapticCue
import com.example.sensory.LiveWeatherCondition
import com.example.sensory.SoundCue
import com.example.sensory.SoundSpatialContext
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/**
 * Top-level 60fps terrarium frame coordinator.
 * Delegates to small, single-responsibility step functions to keep every method compact
 * and well below ART's dex compiler instruction limit.
 */
internal fun LumiTerrariumState.stepFrame(dt: Float, frameNanos: Long) {
    timeSec += dt
    frameTick = frameNanos

    if (canvasSize.width == 0 || canvasSize.height == 0) return

    val home = homeCenter()
    val radius = creatureRadius()
    val currentFloorY = canvasSize.height * 0.73f

    initializeStartPositionIfNeeded(home, radius, currentFloorY)
    stepHoldAndHug(dt, radius)
    stepAtmosphereAndGlass(dt, radius, currentFloorY)

    val (habitatPose, innerEffect) = stepHabitatAndInnerLife(dt, radius, currentFloorY)

    val busyWithInteraction = isBusyWithInteraction()
    stepAutonomousBehaviorAndMind(dt, radius, busyWithInteraction)
    stepPostureFactors(dt, radius, busyWithInteraction)

    val rawTarget = computeTargetPositionAndGaze(
        dt = dt,
        home = home,
        radius = radius,
        floorY = currentFloorY,
        busyWithInteraction = busyWithInteraction,
        habitatPose = habitatPose,
        innerEffect = innerEffect
    )
    val finalTarget = applyGestureKinematics(rawTarget.x, rawTarget.y, radius)

    stepBodySpringsAndSquash(dt, radius, finalTarget, habitatPose, innerEffect)
    stepDirectionalStrainAndTilt(dt, home, radius, habitatPose, innerEffect)
    stepBlinkAndDecayTimers(dt, radius, busyWithInteraction)
    stepTreatToysAndParticles(dt, radius)
}

private fun LumiTerrariumState.initializeStartPositionIfNeeded(
    home: Offset,
    radius: Float,
    floorY: Float
) {
    if (posX != 0f || posY != 0f) return
    val env = environment
    val startPt = habitat.initializeForAbsence(
        absenceMinutes = env.startupAbsenceMinutes,
        timePhase = env.timePhase,
        isCharging = env.deviceState.isCharging,
        batteryPercent = env.deviceState.batteryPercent,
        width = canvasSize.width.toFloat(),
        height = canvasSize.height.toFloat(),
        radius = radius,
        floorY = floorY,
        favoriteNook = session.favoriteNook
    )
    posX = startPt.x
    posY = startPt.y
    followX = startPt.x
    followY = startPt.y
}

private fun LumiTerrariumState.stepHoldAndHug(dt: Float, radius: Float) {
    if (incenseIgnitionCharge.active && !incenseIgnitionCharge.latched) {
        if (environment.incenseState.phase != IncensePhase.AWAITING_IGNITION) {
            incenseIgnitionCharge.reset()
        } else {
            incenseIgnitionCharge.elapsedSec += dt
            if (incenseIgnitionCharge.elapsedSec >= IncenseOfLightStateMachine.IGNITION_HOLD_DURATION_SEC) {
                incenseIgnitionCharge.latched = true
                incenseIgnitionCharge.active = false
                incenseIgnitionCharge.elapsedSec = 0f
                callbacks.onIgniteIncense()
            }
        }
    }

    if (holdCharge.active && !holdCharge.latched) {
        holdCharge.elapsedSec += dt
        if (holdCharge.elapsedSec >= HOLD_CHARGE_DURATION_SEC) {
            holdCharge.latched = true
            triggerHaptic(HapticCue.PURR_TICK)
            sensoryEngine?.playSound(
                SoundCue.TREAT_CHARGE_READY,
                SoundSpatialContext(normX = normXOf(holdCharge.currentPos.x))
            )
        }
    }

    val aura = appearance.auraColor
    if (dragStartedOnBody && !bodyHoldMoved && !bodyHugTriggered && bodyHoldStartMs > 0L) {
        if (System.currentTimeMillis() - bodyHoldStartMs >= 520L) {
            bodyHugTriggered = true
            hugPulseTimer = 1.55f
            habitat.wakeFromRest()
            hugBlissTimer = 2.2f
            petHappyTimer = 2.0f
            spawnRipple(Offset(posX, posY), radius * 2.7f, aura.haloGlow, 0.62f)
            spawnRipple(Offset(posX, posY), radius * 1.9f, aura.cheekBlush, 0.52f)
            spawnSymbols(Offset(posX, posY), 10, aura.cheekBlush, ParticleShape.HEART, upwardDrift = 55f)
            triggerHaptic(HapticCue.HEARTBEAT, HapticFeedbackType.LongPress)
            sensoryEngine?.playSound(
                SoundCue.WARM_CHORD,
                SoundSpatialContext(normX = creatureNormX(), intensity = 0.72f)
            )
            callbacks.onPetCompleted(true)
            callbacks.onRecordTactileNook(
                posX / canvasSize.width.toFloat().coerceAtLeast(1f),
                posY / canvasSize.height.toFloat().coerceAtLeast(1f),
                TactileHabitKind.HUG
            )
        }
    } else if (dragStartedOnBody && !bodyHoldMoved && bodyHugTriggered) {
        hugBlissTimer = maxOf(hugBlissTimer, 0.8f)
        hugPulseTimer -= dt
        if (hugPulseTimer <= 0f) {
            hugPulseTimer = 1.55f
            triggerHeartbeatPulse(0.62f)
            triggerSurfaceJiggle(0.22f)
            spawnRipple(Offset(posX, posY), radius * 2.15f, aura.cheekBlush, 0.36f)
            triggerHaptic(HapticCue.HEARTBEAT)
            sensoryEngine?.playSound(
                SoundCue.HUG_HEARTBEAT_WARM,
                SoundSpatialContext(normX = creatureNormX(), intensity = 0.56f, closeToGlass = true)
            )
        }
    }
}

private fun LumiTerrariumState.stepAtmosphereAndGlass(dt: Float, radius: Float, floorY: Float) {
    val env = environment
    val targetDark = env.deviceState.ambientDarkness.coerceIn(0f, 1f)
    smoothedDarkness += (targetDark - smoothedDarkness) * (0.95f * dt).coerceAtMost(1f)
    if (abs(targetDark - smoothedDarkness) < 0.002f) smoothedDarkness = targetDark

    if (incenseIgniteFloorRippleTimer > 0f) {
        incenseIgniteFloorRippleTimer = (incenseIgniteFloorRippleTimer - dt).coerceAtLeast(0f)
    }
    if (incenseKeepsakeGlowTimer > 0f) {
        incenseKeepsakeGlowTimer = (incenseKeepsakeGlowTimer - dt).coerceAtLeast(0f)
    }

    val warmTouchActive = activeFinger != null && (isDraggingLightTrail || (dragStartedOnBody && !carryingBody))
    if (warmTouchActive) {
        lastWarmFingerPos = activeFinger
        fingerWarmthAlpha += (1f - fingerWarmthAlpha) * (6.0f * dt).coerceAtMost(1f)
    } else {
        fingerWarmthAlpha = (fingerWarmthAlpha - dt * 2.6f).coerceAtLeast(0f)
        if (fingerWarmthAlpha <= 0.005f) lastWarmFingerPos = null
    }

    val incense = env.incenseState
    val incenseBurning = incense.isBurning
    if (incenseBurning) {
        if (!wasLampActive) lampWashTimer = 1.4f
        lampWashTimer -= dt
        if (lampWashTimer <= 0f) {
            val kPalette = incense.keepsake?.let {
                resolveKeepsakeColorPalette(it.resolvedKind(), it.seed, incense.keepsakeCollectedMillis)
            }
            watercolorWash.emitLampWatercolorWash(
                timePhase = env.timePhase,
                auraColor = appearance.auraColor,
                tintedHalo = appearance.livingTint?.haloGlow,
                incensePrimary = kPalette?.mid ?: appearance.auraColor.haloGlow,
                incenseSecondary = kPalette?.rim ?: appearance.auraColor.bodyEdge
            )
            lampWashTimer = 14f + Random.nextFloat() * 4.5f
        }
    } else if (wasLampActive) {
        lampWashTimer = 1.6f
    }
    wasLampActive = incenseBurning

    shootingStar.update(dt, env.isNapping || env.timePhase == TimeOfDayPhase.NIGHT)
    watercolorWash.update(dt, isRhythmActive = env.isDeskMode || incense.isLampAtmosphereActive)
    weatherState.update(
        dt = dt,
        weather = env.weatherAmbience,
        width = canvasSize.width.toFloat(),
        height = canvasSize.height.toFloat(),
        creatureCenter = Offset(posX, posY),
        creatureRadius = radius,
        floorY = floorY
    )

    glassState.update(
        dt = dt,
        timePhase = env.timePhase,
        isNapping = env.isNapping,
        ambientDarkness = smoothedDarkness,
        weatherAmbience = env.weatherAmbience,
        liveWeather = env.liveWeather,
        tiltX = env.deviceState.tiltX
    )
    val fogDensity = glassState.weatherFog.currentDensityRatio()
    if (abs(fogDensity - lastReportedFogDensity) >= 0.04f) {
        lastReportedFogDensity = fogDensity
        sensoryEngine?.updateFogDensity(fogDensity)
    }
    if (glassState.stormBlinkTrigger && !env.isNapping) {
        blinkTimer = 0.02f
        doubleBlinkPending = true
    }

    if (clockCuriosityTimer > 0f) clockCuriosityTimer = (clockCuriosityTimer - dt).coerceAtLeast(0f)
    if (clockPeekBoost > 0f) clockPeekBoost = (clockPeekBoost - dt * 0.55f).coerceAtLeast(0f)

    val runningArc = activePickupArc
    if (runningArc != null) {
        val nextArc = runningArc.copy(elapsedSec = runningArc.elapsedSec + dt)
        activePickupArc = if (nextArc.isFinished) null else nextArc
    }
}

private fun LumiTerrariumState.stepHabitatAndInnerLife(
    dt: Float,
    radius: Float,
    floorY: Float
): Pair<HabitatTargetPose, InnerLifeFrameEffect> {
    val env = environment
    val app = appearance
    val ses = session
    val wF = canvasSize.width.toFloat()
    val hF = canvasSize.height.toFloat()

    val currentGroundDropPos = ses.groundKeepsake?.let { drop ->
        Offset(
            x = wF * drop.normX.coerceIn(0.14f, 0.34f),
            y = (floorY + thresholds.keepsakeFloorOffsetPx).coerceAtMost(canvasSize.height - thresholds.keepsakeHitRadiusPx)
        )
    }

    val ignitionChargeProgress = if (incenseIgnitionCharge.active) {
        (incenseIgnitionCharge.elapsedSec / IncenseOfLightStateMachine.IGNITION_HOLD_DURATION_SEC)
            .coerceIn(0f, 1f)
    } else 0f

    val habitatPose = habitat.update(
        dt = dt,
        timeSec = timeSec,
        width = wF,
        height = hF,
        radius = radius,
        floorY = floorY,
        creaturePos = Offset(posX, posY),
        timePhase = env.timePhase,
        isCharging = env.deviceState.isCharging,
        batteryPercent = env.deviceState.batteryPercent,
        lampActive = env.incenseState.isSessionActive,
        calmTrait = app.calmTrait,
        curiosityTrait = app.curiosityTrait,
        userTouching = activeFinger != null || holdCharge.active || incenseIgnitionCharge.active,
        fingerPos = activeFinger,
        isDraggingLightTrail = isDraggingLightTrail,
        livingHabits = ses.livingHabits,
        groundKeepsakePos = currentGroundDropPos,
        favoriteNook = ses.favoriteNook,
        incenseState = env.incenseState,
        incenseIgnitionChargeProgress = ignitionChargeProgress,
        density = thresholds.density
    )

    val isRainOrMistNow = env.weatherAmbience == WeatherAmbience.GENTLE_RAIN ||
        env.liveWeather?.condition == LiveWeatherCondition.RAIN ||
        env.liveWeather?.condition == LiveWeatherCondition.STORM ||
        glassState.weatherFog.hasActiveFog

    val innerEffect = innerLifeEngine.update(
        dt = dt,
        timeSec = timeSec,
        width = wF,
        height = hF,
        radius = radius,
        floorY = floorY,
        creaturePos = Offset(posX, posY),
        timePhase = env.timePhase,
        isCharging = env.deviceState.isCharging,
        lampActive = env.incenseState.isSessionActive,
        isMusicActive = env.deviceState.isMusicActive,
        isRainOrMistActive = isRainOrMistNow,
        startupAbsenceMinutes = env.startupAbsenceMinutes,
        currentActivity = habitat.activity,
        hasPlacedTreat = habitat.placedTreat != null,
        userTouching = activeFinger != null || holdCharge.active || incenseIgnitionCharge.active,
        isPettingOrHugging = (petHappyTimer > 0f || hugBlissTimer > 0f || petStrokeAccum > 30f),
        favoriteNook = ses.favoriteNook,
        innerLife = ses.innerLifeState
    )

    applyHabitatAndInnerSideEffects(dt, radius, floorY, habitatPose, innerEffect)
    return habitatPose to innerEffect
}

private fun LumiTerrariumState.applyHabitatAndInnerSideEffects(
    dt: Float,
    radius: Float,
    floorY: Float,
    habitatPose: HabitatTargetPose,
    innerEffect: InnerLifeFrameEffect
) {
    val env = environment
    val aura = appearance.auraColor
    val wF = canvasSize.width.toFloat().coerceAtLeast(1f)
    val hF = canvasSize.height.toFloat().coerceAtLeast(1f)

    innerEffect.readyKnockBeckonPos?.let { readyPos ->
        habitat.triggerKnockBeckon(pos = readyPos, width = wF, height = hF, radius = radius, floorY = floorY)
        velY -= 95f
        squashX = 0.93f
        squashY = 1.10f
        triggerSurfaceJiggle(0.28f)
        triggerHaptic(HapticCue.PURR_TICK)
        sensoryEngine?.playSound(
            SoundCue.LUMI_VOICE_CHIRP,
            SoundSpatialContext(normX = creatureNormX(), intensity = 0.38f)
        )
        triggerVocalPulse(0.32f)
    }
    if (innerEffect.emitSoftTapHaptic) triggerHaptic(HapticCue.PURR_TICK)
    if (innerEffect.emitBubbleChime) {
        val bubbleNormX = innerLifeEngine.offeredBubblePos?.let { normXOf(it.x) } ?: creatureNormX()
        sensoryEngine?.playSound(
            SoundCue.CURIOUS_NOTE,
            SoundSpatialContext(normX = bubbleNormX, intensity = 0.48f)
        )
    }
    if (innerEffect.forceDoubleBlink && !env.isNapping) {
        blinkTimer = minOf(blinkTimer, 0.04f)
        doubleBlinkPending = true
    }
    innerEffect.triggeredBid?.let { callbacks.onInitiativeBidTriggered(it) }
    innerEffect.resolvedBid?.let { (kind, accepted) -> callbacks.onInitiativeBidResolved(kind, accepted) }
    innerEffect.ambientQuirkSignal?.let { (kind, gain) -> callbacks.onAmbientQuirkSignal(kind, gain) }
    if (innerLifeEngine.activeMemoryEcho != MemoryEchoCue.NONE &&
        session.innerLifeState.memoryEchoCue != MemoryEchoCue.NONE
    ) {
        callbacks.onConsumeMemoryEcho()
    }

    habitatCozyCurl = habitatPose.cozyCurl || innerEffect.cozyCurlOverride
    habitatSleepyEyes = habitatPose.sleepyEyes

    habitatPose.emitGlassPeekBreathNorm?.let { breathNorm ->
        glassState.emitGlassPeekBreath(breathNorm.x, breathNorm.y)
        sensoryEngine?.playSound(
            SoundCue.LUMI_SOFT_EXHALE,
            SoundSpatialContext(normX = breathNorm.x, intensity = 0.42f, closeToGlass = true)
        )
        triggerVocalPulse(0.42f)
        triggerSurfaceJiggle(0.22f)
    }
    val targetGlassScale = maxOf(habitatPose.glassScaleBoost, innerEffect.glassScaleBoost)
    glassScaleFactor += (targetGlassScale - glassScaleFactor) * (3.6f * dt).coerceAtMost(1f)
    val isGlassPressing = habitat.activity == HabitatActivity.GLASS_PEEK && targetGlassScale > 1.04f
    val targetGlassPress = if (isGlassPressing) {
        ((targetGlassScale - 1f) / 0.14f).coerceIn(0.35f, 1f)
    } else {
        0f
    }
    val pressLerp = (4.2f * dt).coerceAtMost(1f)
    glassPressAmount += (targetGlassPress - glassPressAmount) * pressLerp
    if (isGlassPressing) {
        val dir = if (creatureNormX() >= 0.5f) 1f else -1f
        glassPressDirX += (dir - glassPressDirX) * (5.5f * dt).coerceAtMost(1f)
    }

    if (activeFinger == null && !env.deviceState.isCharging &&
        (habitat.activity == HabitatActivity.WANDER_DRIFT || habitat.activity == HabitatActivity.CORNER_REST)
    ) {
        calmStayAccumSec += dt
        if (calmStayAccumSec >= 24f) {
            calmStayAccumSec = 0f
            callbacks.onRecordTactileNook(posX / wF, posY / hF, TactileHabitKind.CALM_STAY)
        }
    } else {
        calmStayAccumSec = 0f
    }

    if (habitat.offscreenReturnJustArrived) {
        squashX = 1.08f
        squashY = 0.93f
    } else if (habitat.offscreenReturnTimer in 0.25f..0.95f && Random.nextFloat() < dt * 3.8f) {
        spawnSymbols(
            Offset(posX + habitat.offscreenReturnEdge * radius * 0.55f, posY + (Random.nextFloat() - 0.5f) * radius * 0.5f),
            1,
            appearance.livingTint?.haloGlow ?: aura.haloGlow,
            ParticleShape.SPARKLE,
            upwardDrift = 28f
        )
    }

    habitatPose.moteCaughtEvent?.let { caughtPt ->
        velY -= 190f
        squashX = 1.18f
        squashY = 0.84f
        excitedTimer = 0.9f
        spawnRipple(caughtPt, radius * 1.4f, aura.haloGlow, 0.36f)
        spawnSymbols(caughtPt, 5, aura.haloGlow, ParticleShape.SPARKLE)
    }

    habitatPose.treatConsumedEvent?.let { placed ->
        val eaten = placed.treat
        eatingTreatKind = eaten
        eatingTimer = 1.8f
        triggerHaptic(HapticCue.TREAT_CRUNCH, HapticFeedbackType.LongPress)
        sensoryEngine?.playSound(
            if (eaten == TreatItem.WARM_MILK) SoundCue.TREAT_SIP else SoundCue.TREAT_NIBBLE,
            SoundSpatialContext(normX = creatureNormX(), intensity = 0.60f)
        )
        squashX = 1.24f
        squashY = 0.80f
        velY -= 170f
        spawnRipple(Offset(posX, posY), radius * 2.0f, eaten.accentColor, 0.48f)
        spawnSymbols(Offset(posX, posY), 10, eaten.accentColor, ParticleShape.SPARKLE)
        callbacks.onTreatConsumed(eaten)
    }

    if (habitatPose.emitLampWatercolor) {
        val incense = env.incenseState
        val kPalette = incense.keepsake?.let {
            resolveKeepsakeColorPalette(it.resolvedKind(), it.seed, incense.keepsakeCollectedMillis)
        }
        val (basePrimary, baseSecondary) = resolveTimeInkPigments(
            timePhase = env.timePhase,
            isNapping = false,
            isFocusRunning = incense.isBurning,
            focusProgress = incense.burningProgress,
            auraColor = aura
        )
        val tipPos = habitat.incenseTipPosition(wF, hF, floorY, thresholds.density, incense.burningProgress)
        watercolorWash.emitInkDissolve(
            normX = (tipPos.x / wF + (Random.nextFloat() - 0.5f) * 0.25f).coerceIn(0.14f, 0.86f),
            normY = (tipPos.y / hF - 0.16f + (Random.nextFloat() - 0.5f) * 0.18f).coerceIn(0.16f, 0.68f),
            isMajor = true,
            isUserTap = false,
            primaryColor = kPalette?.mid ?: basePrimary,
            secondaryColor = kPalette?.rim ?: baseSecondary,
            lampGentle = true
        )
    }
}

private fun LumiTerrariumState.isBusyWithInteraction(): Boolean =
    activeFinger != null ||
        activeTreat != null ||
        eatingTimer > 0f ||
        petHappyTimer > 0f ||
        hugBlissTimer > 0f ||
        tickleTimer > 0f ||
        session.isListeningVoice ||
        habitatCozyCurl ||
        habitat.placedTreat != null ||
        session.activeMode == SanctuaryMode.PLAY ||
        (activeGesture != null && gestureTimer > 0f)

private fun LumiTerrariumState.stepAutonomousBehaviorAndMind(
    dt: Float,
    radius: Float,
    busyWithInteraction: Boolean
) {
    val env = environment
    val app = appearance
    val aura = app.auraColor

    if (busyWithInteraction || volumeGlanceTimer > 0f) {
        idleSinceLastInteractionSec = 0f
    } else {
        idleSinceLastInteractionSec = (idleSinceLastInteractionSec + dt).coerceAtMost(600f)
    }

    if (env.isNapping) {
        autoBehavior = AutonomousBehavior.DOZING
        autoBehaviorTimer = 1f
        yawnSoundEmitted = false
        shiverDropsEmitted = false
    } else if (busyWithInteraction) {
        if (autoBehavior == AutonomousBehavior.DOZING ||
            autoBehavior == AutonomousBehavior.CURIOUS_PEEK ||
            autoBehavior == AutonomousBehavior.DROWSY_BOB ||
            autoBehavior == AutonomousBehavior.MELT ||
            autoBehavior == AutonomousBehavior.YAWN ||
            autoBehavior == AutonomousBehavior.SHIVER_SHAKE ||
            autoBehavior == AutonomousBehavior.COZY_ROLL
        ) {
            autoBehavior = AutonomousBehavior.NONE
            autoBehaviorTimer = 0f
            yawnSoundEmitted = false
            shiverDropsEmitted = false
        }
    } else if (autoBehaviorTimer > 0f) {
        autoBehaviorTimer = (autoBehaviorTimer - dt).coerceAtLeast(0f)
        stepActiveAutonomousSideEffects(radius)
        if (autoBehaviorTimer == 0f) {
            autoBehavior = AutonomousBehavior.NONE
            yawnSoundEmitted = false
            shiverDropsEmitted = false
            nextAutoBehaviorIn = 3.2f + Random.nextFloat() * 3.8f
        }
    } else {
        nextAutoBehaviorIn -= dt
        if (nextAutoBehaviorIn <= 0f) {
            pickNextAutonomousBehavior(radius)
        }
    }

    val prevHesitation = mindHesitationTimer
    if (mindHesitationTimer > 0f) {
        mindHesitationTimer = (mindHesitationTimer - dt).coerceAtLeast(0f)
        if (prevHesitation > 0f && mindHesitationTimer == 0f) {
            val thought = activeThoughtRef
            if (thought != null && !env.isNapping) {
                when (thought.intent) {
                    MindIntent.HESITATE_THEN_APPROACH, MindIntent.SEEK_AFFECTION -> {
                        velY -= 160f
                        spawnRipple(Offset(posX, posY), radius * 1.9f, aura.cheekBlush, 0.40f)
                    }
                    MindIntent.INVITE_PLAY, MindIntent.JOYFUL_WIGGLE -> {
                        velY -= 210f
                        spawnSymbols(Offset(posX, posY - radius * 0.6f), 3, aura.bodyCore, ParticleShape.NOTE)
                    }
                    MindIntent.CRAVE_TREAT -> velY -= 120f
                    else -> Unit
                }
            }
        }
    } else if (mindActionTimer > 0f) {
        mindActionTimer = (mindActionTimer - dt).coerceAtLeast(0f)
    }
}

private fun LumiTerrariumState.stepActiveAutonomousSideEffects(radius: Float) {
    val aura = appearance.auraColor
    when (autoBehavior) {
        AutonomousBehavior.YAWN -> {
            val elapsed = (2.25f - autoBehaviorTimer).coerceAtLeast(0f)
            if (elapsed >= 0.48f && !yawnSoundEmitted) {
                yawnSoundEmitted = true
                sensoryEngine?.playSound(
                    SoundCue.LUMI_SOFT_EXHALE,
                    SoundSpatialContext(normX = creatureNormX(), intensity = 0.34f)
                )
                triggerVocalPulse(0.45f)
                triggerSurfaceJiggle(0.18f)
                if (!environment.isNapping) {
                    blinkTimer = minOf(blinkTimer, 0.55f)
                    doubleBlinkPending = true
                }
            }
        }
        AutonomousBehavior.SHIVER_SHAKE -> {
            val elapsed = (0.95f - autoBehaviorTimer).coerceAtLeast(0f)
            if (elapsed >= 0.16f && !shiverDropsEmitted) {
                shiverDropsEmitted = true
                triggerSurfaceJiggle(0.68f)
                triggerHaptic(HapticCue.PURR_TICK)
                spawnSymbols(
                    Offset(posX, posY - radius * 0.25f),
                    5,
                    aura.haloGlow,
                    ParticleShape.SPARKLE,
                    upwardDrift = 28f
                )
                spawnRipple(Offset(posX, posY), radius * 1.55f, aura.haloGlow, 0.28f)
            }
        }
        else -> Unit
    }
}

private fun LumiTerrariumState.pickNextAutonomousBehavior(radius: Float) {
    val env = environment
    val app = appearance
    val aura = app.auraColor
    val roll = Random.nextFloat()
    val calmBias = ((app.calmTrait - 20L).coerceAtLeast(0L) / 220f).coerceIn(0f, 0.22f)
    val curiosityBias = ((app.curiosityTrait - 20L).coerceAtLeast(0L) / 220f).coerceIn(0f, 0.22f)
    val isWarmDevice = env.deviceState.batteryTempC >= 32.5f
    val isQuietIdle = idleSinceLastInteractionSec >= 9.5f
    val isCalmPhase = env.timePhase == TimeOfDayPhase.DAY ||
        env.timePhase == TimeOfDayPhase.DUSK ||
        env.timePhase == TimeOfDayPhase.NIGHT
    val isColdOrDamp = tempColdHuddleFactor > 0.24f ||
        env.weatherAmbience == WeatherAmbience.GENTLE_RAIN ||
        env.weatherAmbience == WeatherAmbience.WINTER_SNOW ||
        env.liveWeather?.condition == LiveWeatherCondition.RAIN ||
        env.liveWeather?.condition == LiveWeatherCondition.SNOW ||
        env.liveWeather?.condition == LiveWeatherCondition.STORM ||
        glassState.weatherFog.hasActiveFog
    val isYawnMood = env.timePhase == TimeOfDayPhase.NIGHT ||
        env.timePhase == TimeOfDayPhase.DUSK ||
        env.timePhase == TimeOfDayPhase.MORNING ||
        app.mood == CompanionMood.SLEEPY ||
        calmBias > 0.10f
    val meltChance = when {
        env.deviceState.isMusicActive -> 0f
        isWarmDevice -> 0.44f + calmBias * 0.4f
        isQuietIdle && isCalmPhase -> 0.24f + calmBias * 0.55f
        else -> 0f
    }

    yawnSoundEmitted = false
    shiverDropsEmitted = false

    when {
        !env.deviceState.isCharging && roll < meltChance -> {
            autoBehavior = AutonomousBehavior.MELT
            autoBehaviorTimer = 7.5f + Random.nextFloat() * 4.8f
        }
        isColdOrDamp && roll < 0.32f -> {
            autoBehavior = AutonomousBehavior.SHIVER_SHAKE
            autoBehaviorTimer = 0.95f
        }
        isYawnMood && roll < (0.20f + calmBias * 0.35f) -> {
            autoBehavior = AutonomousBehavior.YAWN
            autoBehaviorTimer = 2.25f
        }
        (env.timePhase == TimeOfDayPhase.NIGHT || calmBias > 0.14f) && roll < (0.34f + calmBias * 0.55f) -> {
            autoBehavior = AutonomousBehavior.DROWSY_BOB
            autoBehaviorTimer = 2.6f
        }
        (env.timePhase == TimeOfDayPhase.NIGHT || calmBias > 0.16f) && roll < (0.48f + calmBias * 0.85f) -> {
            autoBehavior = AutonomousBehavior.DOZING
            autoBehaviorTimer = 4.2f
        }
        env.timePhase == TimeOfDayPhase.MORNING && roll < 0.42f -> {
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
        roll < (0.60f + curiosityBias * 0.85f) -> {
            autoBehavior = AutonomousBehavior.CURIOUS_PEEK
            autoPeekDir = if (Random.nextBoolean()) 1f else -1f
            autoBehaviorTimer = 2.5f
            spawnSymbols(
                Offset(posX + autoPeekDir * radius * 0.72f, posY - radius * 0.85f),
                1,
                aura.bodyCore,
                ParticleShape.QUESTION,
                upwardDrift = 32f
            )
        }
        roll < 0.76f && (isQuietIdle || app.mood == CompanionMood.CALM || app.mood == CompanionMood.BLISSFUL) -> {
            autoBehavior = AutonomousBehavior.COZY_ROLL
            cozyRollDir = if (Random.nextBoolean()) 1f else -1f
            autoBehaviorTimer = 1.85f
        }
        roll < 0.86f -> {
            autoBehavior = AutonomousBehavior.STRETCH
            autoStretchAngleRad = pickStretchAngleRad()
            autoBehaviorTimer = 1.45f
        }
        else -> {
            autoBehavior = AutonomousBehavior.HAPPY_SPIN
            autoBehaviorTimer = 1.05f
            triggerJumpWithAnticipation(impulseY = -260f)
            triggerSurfaceJiggle(0.45f)
            triggerVocalPulse(0.36f)
            spawnRipple(Offset(posX, posY), radius * 1.95f, aura.haloGlow, 0.42f)
            spawnSymbols(
                Offset(posX, posY - radius * 0.7f),
                2,
                aura.bodyCore,
                ParticleShape.NOTE,
                upwardDrift = 60f
            )
        }
    }
}

internal fun LumiTerrariumState.stepTreatToysAndParticles(dt: Float, radius: Float) {
    stepActiveTreatFlight(dt, radius)
    if (session.activeMode == SanctuaryMode.PLAY) {
        when (session.selectedToy) {
            PlayToy.LIGHT_BALL -> stepLightBallToy(dt, radius)
            PlayToy.FIREFLY_CHASE -> stepFireflyToy(dt, radius)
            PlayToy.BUBBLES -> stepBubblesToy(dt)
        }
    }
    stepRipplesAndParticles(dt)
}

private fun LumiTerrariumState.stepActiveTreatFlight(dt: Float, radius: Float) {
    val anim = activeTreat ?: return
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

    if (anim.progress < 1f) return

    val eaten = anim.treat
    activeTreat = null
    eatingTreatKind = eaten
    eatingTimer = 1.8f
    triggerHaptic(HapticCue.TREAT_CRUNCH, HapticFeedbackType.LongPress)
    sensoryEngine?.playSound(
        if (eaten == TreatItem.WARM_MILK) SoundCue.TREAT_SIP else SoundCue.TREAT_NIBBLE,
        SoundSpatialContext(normX = creatureNormX(), intensity = 0.60f)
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
            spawnSymbols(Offset(posX, posY), 10, appearance.auraColor.cheekBlush, ParticleShape.HEART)
        }
    }
    callbacks.onTreatConsumed(eaten)
}

private fun LumiTerrariumState.stepLightBallToy(dt: Float, radius: Float) {
    if (!lightBall.active) return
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
        val impactIntensity = (hypot(lightBall.vx, lightBall.vy) / 580f).coerceIn(0.36f, 1.0f)
        val nx = (lightBall.x - posX) / dist
        val ny = (lightBall.y - posY) / dist
        lightBall.x = posX + nx * (hitDist + 4f)
        lightBall.y = posY + ny * (hitDist + 4f)
        lightBall.vx = nx * 430f + (Random.nextFloat() - 0.5f) * 140f
        lightBall.vy = -390f - Random.nextFloat() * 140f
        squashX = 1.18f
        squashY = 0.84f
        excitedTimer = 1.1f
        spawnRipple(Offset(lightBall.x, lightBall.y), radius * 1.4f, appearance.auraColor.haloGlow, 0.45f)
        spawnSymbols(Offset(lightBall.x, lightBall.y), 8, appearance.auraColor.bodyCore, ParticleShape.SPARKLE)
        triggerHaptic(HapticCue.POKE_BOUNCE)
        sensoryEngine?.playSound(
            SoundCue.SOFT_WOOD_BOUNCE,
            SoundSpatialContext(normX = normXOf(lightBall.x), intensity = impactIntensity)
        )
        callbacks.onPlayAction(PlayToy.LIGHT_BALL)
    }
}

private fun LumiTerrariumState.stepFireflyToy(dt: Float, radius: Float) {
    if (!firefly.active) return
    val flutterX = sin(timeSec * 5.2f) * 18f
    val flutterY = sin(timeSec * 6.8f + 1.2f) * 14f
    val desiredFx = (firefly.targetX + flutterX).safeCoerceIn(40f, canvasSize.width - 40f)
    val desiredFy = (firefly.targetY + flutterY).safeCoerceIn(canvasSize.height * 0.16f, canvasSize.height * 0.70f)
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
        sensoryEngine?.playSound(
            SoundCue.SOFT_WOOD_BOUNCE,
            SoundSpatialContext(normX = normXOf(firefly.x), intensity = 0.62f)
        )
        firefly.targetX = canvasSize.width * (0.18f + Random.nextFloat() * 0.64f)
        firefly.targetY = canvasSize.height * (0.24f + Random.nextFloat() * 0.38f)
        callbacks.onPlayAction(PlayToy.FIREFLY_CHASE)
    }
}

private fun LumiTerrariumState.stepBubblesToy(dt: Float) {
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

private fun LumiTerrariumState.stepRipplesAndParticles(dt: Float) {
    val rIter = ripples.iterator()
    while (rIter.hasNext()) {
        val r = rIter.next()
        r.radius += (r.maxRadius - r.radius) * (3.6f * dt).coerceAtMost(1f)
        r.alpha -= dt * 0.55f
        if (r.alpha <= 0.01f) rIter.remove()
    }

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
