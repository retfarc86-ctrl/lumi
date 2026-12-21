package com.example.ui.creature

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.example.data.HabitatActivity
import com.example.data.IncenseOfLightStateMachine
import com.example.data.IncensePhase
import com.example.data.LightCharm
import com.example.data.WeatherAmbience
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Modular Canvas drawing pipeline for [LivingCreatureCanvas].
 * Preserves the exact z-order of every visual layer while decomposing each layer
 * into compact helper methods.
 */
internal fun DrawScope.drawLumiTerrarium(state: LumiTerrariumState) {
    if (size.width <= 1f || size.height <= 1f) return

    @Suppress("UNUSED_VARIABLE")
    val tick = state.frameTick

    val center = if (state.posX == 0f && state.posY == 0f) {
        Offset(size.width * 0.5f, size.height * 0.48f)
    } else {
        Offset(state.posX, state.posY)
    }
    val radius = (size.minDimension * 0.225f).coerceIn(72f, 175f)
    val baseFloorY = size.height * 0.73f
    val effectiveFloorY = maxOf(
        baseFloorY,
        (center.y + radius * 0.96f * state.squashY).coerceAtMost(size.height * 0.95f)
    )

    drawBackdropAndHabitatLayer(state, center, radius, baseFloorY, effectiveFloorY)
    drawRipplesAndAurasLayer(state, center, radius)
    drawCreatureAndCharmLayer(state, center, radius, baseFloorY, effectiveFloorY)
    drawForegroundKeepsakesAndGlassLayer(state, radius, baseFloorY)
    drawSparkleParticles(state.particles)
}

private fun DrawScope.drawBackdropAndHabitatLayer(
    state: LumiTerrariumState,
    center: Offset,
    radius: Float,
    baseFloorY: Float,
    effectiveFloorY: Float
) {
    val env = state.environment
    val aura = state.appearance.auraColor
    val incense = env.incenseState
    val keepsakePalette = incense.keepsake?.let {
        resolveKeepsakeColorPalette(it.resolvedKind(), it.seed, incense.keepsakeCollectedMillis)
    }
    val washActive = incense.isLampAtmosphereActive
    val washProgress = when (incense.phase) {
        IncensePhase.BURNING -> incense.burningProgress
        IncensePhase.COMPLETED -> incense.completedRemainingFraction.coerceIn(0f, 1f)
        else -> 0f
    }

    drawPoeticCircadianSky(
        aura = aura,
        timePhase = env.timePhase,
        isNapping = env.isNapping,
        timeSec = state.timeSec,
        motes = state.ambientMotes,
        bokehOrbs = state.bokehOrbs,
        creatureCenter = center,
        floorY = effectiveFloorY,
        parallaxOffset = Offset(state.parallaxX, state.parallaxY),
        shootingStar = state.shootingStar,
        ambientDarkness = state.smoothedDarkness,
        mannerCalmFactor = state.mannerCalmFactor,
        lunarPhase = env.lunarPhase
    )

    drawRealWeatherSkyModifiers(
        liveWeather = env.liveWeather,
        timePhase = env.timePhase,
        isNapping = env.isNapping,
        stormFlashAlpha = state.glassState.stormFlashAlpha,
        timeSec = state.timeSec
    )

    drawAccumulatingWatercolorWash(
        washState = state.watercolorWash,
        timePhase = env.timePhase,
        isNapping = env.isNapping,
        isFocusRunning = washActive,
        focusProgress = washProgress,
        auraColor = aura,
        timeSec = state.timeSec,
        incensePrimaryColor = if (washActive) (keepsakePalette?.mid ?: aura.haloGlow) else null,
        incenseSecondaryColor = if (washActive) (keepsakePalette?.rim ?: aura.bodyEdge) else null
    )

    state.weatherState.drawWeatherBackdropAndParticles(
        scope = this,
        weather = env.weatherAmbience,
        timePhase = env.timePhase,
        isNapping = env.isNapping,
        auraColor = aura,
        creatureCenter = center,
        creatureRadius = radius,
        timeSec = state.timeSec
    )

    drawNookFloorTrace(
        pos = state.habitat.nookFloorTracePos,
        remainingSec = state.habitat.nookFloorTraceTimer,
        auraColor = aura,
        timeSec = state.timeSec
    )
    drawChargingPortStream(
        sparks = state.habitat.chargingSparks,
        auraColor = aura,
        isCharging = env.deviceState.isCharging,
        timeSec = state.timeSec
    )
    val ignitionProgress = if (state.incenseIgnitionCharge.active) {
        (state.incenseIgnitionCharge.elapsedSec / IncenseOfLightStateMachine.IGNITION_HOLD_DURATION_SEC)
            .coerceIn(0f, 1f)
    } else 0f
    val floorRippleProgress = if (state.incenseIgniteFloorRippleTimer > 0f) {
        (1f - (state.incenseIgniteFloorRippleTimer / 1.6f)).coerceIn(0f, 1f)
    } else 0f
    drawIncenseOfLight(
        habitat = state.habitat,
        incense = incense,
        auraColor = aura,
        timePhase = env.timePhase,
        timeSec = state.timeSec,
        floorY = baseFloorY,
        creatureCenter = center,
        creatureRadius = radius,
        ignitionChargeProgress = ignitionProgress,
        igniteFloorRippleProgress = floorRippleProgress,
        keepsakeGlowBoost = (state.incenseKeepsakeGlowTimer / 1.2f).coerceIn(0f, 1f),
        smokePath = state.incenseSmokePath
    )
    drawFreeAmbientMote(
        pos = state.habitat.freeMotePos,
        active = state.habitat.freeMoteActive && state.habitat.activity == HabitatActivity.CHASE_MOTE,
        auraColor = aura,
        timeSec = state.timeSec
    )
}

private fun DrawScope.drawRipplesAndAurasLayer(
    state: LumiTerrariumState,
    center: Offset,
    radius: Float
) {
    val env = state.environment
    val ses = state.session
    val aura = state.appearance.auraColor

    drawAuraRipples(state.ripples)
    drawFingerLightTrail(state.habitat.fingerTrail)

    val warmFinger = state.lastWarmFingerPos
    if (warmFinger != null && state.fingerWarmthAlpha > 0.01f) {
        drawGlassFingerWarmth(
            fingerPos = warmFinger,
            auraColor = aura,
            timeSec = state.timeSec,
            intensity = state.fingerWarmthAlpha
        )
    }

    if (env.deviceState.isCharging) {
        drawChargingShimmer(
            center = center,
            baseRadius = radius,
            timeSec = state.timeSec
        )
    }

    if (ses.isListeningVoice) {
        drawListeningWaves(
            center = center,
            baseRadius = radius,
            aura = aura,
            voiceLevel = ses.voiceLevel,
            timeSec = state.timeSec
        )
    }

    val emotionToGlow = state.gestureEmotionTint ?: ses.activeVoiceEmotion
    if (emotionToGlow != null) {
        val intensity = if (state.emotionAuraTimer > 0f) {
            (state.emotionAuraTimer / 3.2f).coerceIn(0f, 1f)
        } else {
            0.55f
        }
        drawVoiceEmotionAura(
            center = center,
            baseRadius = radius,
            emotion = emotionToGlow,
            intensity = intensity,
            timeSec = state.timeSec
        )
    }
}

private fun DrawScope.drawCreatureAndCharmLayer(
    state: LumiTerrariumState,
    center: Offset,
    radius: Float,
    baseFloorY: Float,
    effectiveFloorY: Float
) {
    val app = state.appearance
    val env = state.environment

    val secondaryLag = Offset(
        x = (state.followX - center.x).coerceIn(-radius * 0.22f, radius * 0.22f),
        y = (state.followY - center.y).coerceIn(-radius * 0.22f, radius * 0.22f)
    )
    val totalTiltDeg = state.tiltDeg + state.spinAngleDeg
    val currentStretchMag = hypot(state.strainE1, state.strainE2)
    val screenStretchAngleDeg = if (currentStretchMag > 0.002f) {
        0.5f * atan2(state.strainE2, state.strainE1) * (180f / PI.toFloat())
    } else 0f
    val localStretchAngleDeg = screenStretchAngleDeg - totalTiltDeg

    val lampAnchorPos = if (env.incenseState.isSessionActive) {
        state.habitat.incenseTipPosition(
            width = size.width,
            height = size.height,
            floorY = baseFloorY,
            density = density,
            progress = env.incenseState.burningProgress
        )
    } else {
        state.habitat.lampAnchorPosition(size.width, size.height)
    }
    val lampDx = lampAnchorPos.x - center.x
    val lampDy = lampAnchorPos.y - center.y
    val lampDist = hypot(lampDx, lampDy).coerceAtLeast(1f)
    val lampRimDir = Offset(lampDx / lampDist, lampDy / lampDist)

    val localIndentAngle = state.touchIndentAngleRad - totalTiltDeg * (PI.toFloat() / 180f)
    val organicDeform = OrganicBodyDeformation(
        meltAmount = state.meltAmount,
        floorSquishAmount = state.floorSquishAmount,
        wallSquishAmount = state.wallSquishAmount,
        wallSquishSide = state.wallSquishSide,
        touchIndentAngleRad = localIndentAngle,
        touchIndentStrength = state.touchIndentStrength,
        glassPressAmount = state.glassPressAmount,
        glassPressDirX = state.glassPressDirX,
        jigglePhase = state.jigglePhase,
        jiggleAmp = state.jiggleAmp,
        crownPatFlatten = state.crownPatAmount
    )
    val yawnProgress = if (state.autoBehavior == AutonomousBehavior.YAWN && state.autoBehaviorTimer > 0f) {
        (1f - (state.autoBehaviorTimer / 2.25f)).coerceIn(0f, 1f)
    } else 0f
    val yawnOpenAmount = sin(yawnProgress * PI.toFloat()).coerceIn(0f, 1f)
    val corePulseBoost = computeCorePulseScale(
        baseBreathPulse = 1f,
        vocalPulseTimer = state.vocalPulseTimer,
        heartbeatPulseTimer = state.heartbeatPulseTimer,
        yawnProgress = yawnProgress
    )

    drawDigitalCreature(
        center = center,
        baseRadius = radius,
        scaleX = state.squashX,
        scaleY = state.squashY,
        tiltDeg = totalTiltDeg,
        gazeOffset = Offset(state.gazeX, state.gazeY),
        blinkProgress = state.blinkProgress,
        expression = state.resolveCurrentExpression(),
        aura = app.auraColor,
        blushIntensity = maxOf(
            (state.petHappyTimer / 1.45f).coerceIn(0f, 1f),
            (state.hugBlissTimer / 2.0f).coerceIn(0f, 1f),
            if (env.weatherAmbience == WeatherAmbience.WINTER_SNOW) 0.24f else 0f,
            if (abs(state.cheekNuzzleDir) > 0.05f) 0.72f else 0f
        ),
        timeSec = state.timeSec,
        floorY = effectiveFloorY,
        growthStage = app.growthStage,
        personality = app.personality,
        leftBlinkProgress = state.leftBlinkProgress,
        rightBlinkProgress = state.rightBlinkProgress,
        drowsyLidAmount = state.drowsyLidAmount,
        internalMotes = state.internalMotes,
        auraFollowOffset = secondaryLag,
        stretchAngleDeg = localStretchAngleDeg,
        stretchIntensity = currentStretchMag,
        pullFaceShift = Offset(state.pullFaceX, state.pullFaceY),
        livingTint = app.livingTint,
        ambientDarkness = state.smoothedDarkness,
        tiltOffset = Offset(env.deviceState.tiltX, env.deviceState.tiltY),
        lampRimDirection = lampRimDir,
        lampRimIntensity = state.habitat.lampActiveIntensity,
        meltAmount = state.meltAmount,
        mannerCalmFactor = state.mannerCalmFactor,
        yawAngleDeg = state.yawAngleDeg,
        faceLagOffset = Offset(state.faceLagX, state.faceLagY),
        organicDeform = organicDeform,
        corePulseBoost = corePulseBoost,
        yawnOpenAmount = yawnOpenAmount
    )

    if (app.equippedCharm != LightCharm.NONE) {
        drawLightCharm(
            charm = app.equippedCharm,
            center = center,
            baseRadius = radius,
            scaleX = state.squashX,
            scaleY = state.squashY,
            tiltDeg = totalTiltDeg,
            aura = app.auraColor,
            timeSec = state.timeSec,
            inertiaOffset = Offset(secondaryLag.x * 0.85f, secondaryLag.y * 0.85f),
            stretchAngleDeg = localStretchAngleDeg,
            stretchIntensity = currentStretchMag,
            yawAngleDeg = state.yawAngleDeg
        )
    }
}

private fun DrawScope.drawForegroundKeepsakesAndGlassLayer(
    state: LumiTerrariumState,
    radius: Float,
    baseFloorY: Float
) {
    val env = state.environment
    val aura = state.appearance.auraColor
    val thresholds = state.thresholds

    val floorDrop = state.session.groundKeepsake
    if (floorDrop != null) {
        val dropCenter = Offset(
            x = size.width * floorDrop.normX.coerceIn(0.14f, 0.34f),
            y = (baseFloorY + thresholds.keepsakeFloorOffsetPx).coerceAtMost(size.height - thresholds.keepsakeHitRadiusPx)
        )
        drawKeepsakeFragment(
            kind = floorDrop.kind,
            seed = floorDrop.seed,
            collectedMillis = floorDrop.droppedAtMillis,
            center = dropCenter,
            baseRadius = (radius * 0.165f).coerceIn(13f * thresholds.density, 21f * thresholds.density),
            timeSec = state.timeSec,
            glowBoost = 0f,
            restingOnFloor = true
        )
    }

    val pickupArc = state.activePickupArc
    if (pickupArc != null) {
        drawKeepsakePickupArc(
            arc = pickupArc,
            targetPos = Offset(size.width - thresholds.dotTargetInsetPx, size.height - thresholds.dotTargetInsetPx),
            timeSec = state.timeSec
        )
    }

    drawPlacedTreat(
        placed = state.habitat.placedTreat,
        creatureRadius = radius,
        timeSec = state.timeSec
    )

    drawOfferedLightBubble(
        engine = state.innerLifeEngine,
        auraColor = aura,
        timeSec = state.timeSec,
        ambientDarkness = state.smoothedDarkness,
        mannerCalmFactor = state.mannerCalmFactor
    )

    drawFrontGlassPhysics(
        glass = state.glassState,
        timePhase = env.timePhase,
        isNapping = env.isNapping,
        ambientDarkness = state.smoothedDarkness
    )

    drawHoldChargeRing(
        charge = state.holdCharge,
        auraColor = aura,
        timeSec = state.timeSec
    )
}
