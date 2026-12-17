package com.example.ui.creature

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import com.example.data.GroundKeepsakeDrop
import com.example.data.HabitatActivity
import com.example.data.TactileHabitKind
import com.example.sensory.HapticCue
import com.example.sensory.SoundCue
import com.example.sensory.SoundSpatialContext
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/**
 * Modular pointer gesture detector for [LivingCreatureCanvas].
 * Preserves exact gesture priority:
 * 0. Voice-listening silent cancel tap
 * 1. Offered floating luminous bubble tap
 * 2. Resting ground keepsake fragment tap
 * 3. Direct body touch (hug, omnidirectional mochi stretch, petting stroke, double-tap, poke/tickle)
 * 4. Open glass space (0.65s hold-to-charge treat, light trail / fog wipe, double-knock beckon, single tap)
 */
private const val PET_SOUND_STROKE_THRESHOLD_PX = 48f

internal suspend fun PointerInputScope.detectLumiTerrariumGestures(state: LumiTerrariumState) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val downPos = down.position
        val downTimeMs = System.currentTimeMillis()

        state.callbacks.onCanvasInteracted()
        if (state.session.isListeningVoice) {
            state.callbacks.onCancelVoiceListen()
            consumeUntilUp(down.id)
            return@awaitEachGesture
        }
        if (state.environment.isNapping) {
            state.callbacks.onWakeFromNap()
        }

        val r = state.creatureRadius()
        val dropFloorY = state.canvasSize.height * 0.73f

        // Priority 0: Mid-air floating luminous bubble offered during OFFER_LIGHT_SPECK
        val floatingBubblePos = state.innerLifeEngine.offeredBubblePos
        if (floatingBubblePos != null &&
            hypot(downPos.x - floatingBubblePos.x, downPos.y - floatingBubblePos.y) <= state.thresholds.bubbleHitRadiusPx
        ) {
            handleOfferedBubbleTap(state, down.id, downPos)
            return@awaitEachGesture
        }

        // Priority 1: Resting left-side floor keepsake fragment
        val pendingDrop = state.session.groundKeepsake
        val pendingDropPos = pendingDrop?.let { drop ->
            Offset(
                x = state.canvasSize.width.toFloat() * drop.normX.coerceIn(0.14f, 0.34f),
                y = (dropFloorY + state.thresholds.keepsakeFloorOffsetPx)
                    .coerceAtMost(state.canvasSize.height - state.thresholds.keepsakeHitRadiusPx)
            )
        }
        if (pendingDrop != null && pendingDropPos != null &&
            hypot(downPos.x - pendingDropPos.x, downPos.y - pendingDropPos.y) <= maxOf(state.thresholds.keepsakeHitRadiusPx, r * 0.45f)
        ) {
            handleGroundKeepsakeTap(state, down.id, downPos, pendingDrop, pendingDropPos, r)
            return@awaitEachGesture
        }

        // Priority 2 & 3: Direct body touch vs open glass space
        val startedOnBody = hypot(downPos.x - state.posX, downPos.y - state.posY) <= r * 1.48f
        if (startedOnBody) {
            state.beginBodyTouch(downPos, downTimeMs)
        } else {
            state.holdCharge.active = true
            state.holdCharge.startPos = downPos
            state.holdCharge.currentPos = downPos
            state.holdCharge.elapsedSec = 0f
            state.holdCharge.latched = false
        }

        trackActiveGestureLoop(
            state = state,
            pointerId = down.id,
            downPos = downPos,
            startedOnBody = startedOnBody,
            radius = r,
            dropFloorY = dropFloorY
        )
    }
}

private suspend fun AwaitPointerEventScope.consumeUntilUp(pointerId: PointerId) {
    while (true) {
        val event = awaitPointerEvent()
        val change = event.changes.firstOrNull { it.id == pointerId } ?: event.changes.firstOrNull() ?: break
        change.consume()
        if (change.changedToUpIgnoreConsumed() || !change.pressed) break
    }
}

private suspend fun AwaitPointerEventScope.handleOfferedBubbleTap(
    state: LumiTerrariumState,
    pointerId: PointerId,
    downPos: Offset
) {
    var tappedBubble = true
    while (true) {
        val event = awaitPointerEvent()
        val change = event.changes.firstOrNull { it.id == pointerId } ?: event.changes.firstOrNull() ?: break
        if (hypot(change.position.x - downPos.x, change.position.y - downPos.y) > state.thresholds.keepsakeTapSlopPx) {
            tappedBubble = false
        }
        if (change.changedToUpIgnoreConsumed() || !change.pressed) {
            if (tappedBubble &&
                state.innerLifeEngine.tryTapOfferedBubble(change.position, state.thresholds.bubbleHitRadiusPx * 1.25f)
            ) {
                change.consume()
                state.velY -= 140f
                state.squashX = 1.18f
                state.squashY = 0.85f
                state.excitedTimer = maxOf(state.excitedTimer, 1.15f)
                state.triggerHaptic(HapticCue.SURPRISE_POP)
                state.sensoryEngine?.playSound(
                    SoundCue.BUBBLE_POP,
                    SoundSpatialContext(normX = state.normXOf(change.position.x), intensity = 0.65f)
                )
                state.callbacks.onNotifyUserTouchPulse()
            }
            break
        }
    }
}

private suspend fun AwaitPointerEventScope.handleGroundKeepsakeTap(
    state: LumiTerrariumState,
    pointerId: PointerId,
    downPos: Offset,
    pendingDrop: GroundKeepsakeDrop,
    pendingDropPos: Offset,
    radius: Float
) {
    var tappedDrop = true
    while (true) {
        val event = awaitPointerEvent()
        val change = event.changes.firstOrNull { it.id == pointerId } ?: event.changes.firstOrNull() ?: break
        if (hypot(change.position.x - downPos.x, change.position.y - downPos.y) > state.thresholds.keepsakeTapSlopPx) {
            tappedDrop = false
        }
        if (change.changedToUpIgnoreConsumed() || !change.pressed) {
            if (tappedDrop) {
                change.consume()
                state.collectGroundKeepsake(pendingDrop, pendingDropPos, radius)
            }
            break
        }
    }
}

private fun LumiTerrariumState.collectGroundKeepsake(
    pendingDrop: GroundKeepsakeDrop,
    pendingDropPos: Offset,
    radius: Float
) {
    val nowMs = System.currentTimeMillis()
    activePickupArc = KeepsakePickupArcState(
        kind = pendingDrop.kind,
        seed = pendingDrop.seed,
        collectedMillis = nowMs,
        startPos = pendingDropPos
    )
    val glowCol = appearance.livingTint?.haloGlow ?: appearance.auraColor.haloGlow
    spawnRipple(pendingDropPos, 66f, glowCol, 0.48f)
    spawnSymbols(pendingDropPos, 7, glowCol, ParticleShape.SPARKLE, upwardDrift = 52f)
    targetGazeX = ((pendingDropPos.x - posX) / (radius * 1.4f)).coerceIn(-1f, 1f)
    targetGazeY = ((pendingDropPos.y - posY) / (radius * 1.4f)).coerceIn(-1f, 1f)
    if (habitat.activity != HabitatActivity.CORNER_REST &&
        habitat.activity != HabitatActivity.LAMP_COMPANION
    ) {
        velY -= 115f
        petHappyTimer = maxOf(petHappyTimer, 0.9f)
    }
    triggerHaptic(HapticCue.PURR_TICK)
    sensoryEngine?.playKeepsakeTone(
        kind = pendingDrop.kind,
        pitchIndex = pendingDrop.tonePitchIndex.toInt(),
        seed = pendingDrop.seed,
        normX = normXOf(pendingDropPos.x)
    )
    callbacks.onCollectKeepsake(pendingDrop)
}

private suspend fun AwaitPointerEventScope.trackActiveGestureLoop(
    state: LumiTerrariumState,
    pointerId: PointerId,
    downPos: Offset,
    startedOnBody: Boolean,
    radius: Float,
    dropFloorY: Float
) {
    var lastPos = downPos
    var movedBeyondBodySlop = false
    var draggingLightTrail = false

    try {
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == pointerId } ?: event.changes.firstOrNull() ?: break
            val pt = change.position
            val delta = pt - lastPos
            val distFromDown = hypot(pt.x - downPos.x, pt.y - downPos.y)
            lastPos = pt

            if (change.changedToUpIgnoreConsumed() || !change.pressed) {
                if (startedOnBody) {
                    state.handleBodyRelease(pt, movedBeyondBodySlop, radius)
                } else {
                    state.handleOpenSpaceRelease(pt, distFromDown, draggingLightTrail, radius, dropFloorY)
                }
                break
            }

            if (startedOnBody) {
                movedBeyondBodySlop = state.handleBodyMove(
                    change = change,
                    pt = pt,
                    delta = delta,
                    distFromDown = distFromDown,
                    alreadyMovedBeyondSlop = movedBeyondBodySlop,
                    radius = radius
                )
            } else {
                draggingLightTrail = state.handleOpenSpaceMove(
                    change = change,
                    pt = pt,
                    delta = delta,
                    distFromDown = distFromDown,
                    currentlyDraggingTrail = draggingLightTrail
                )
            }
        }
    } finally {
        state.resetActivePointerState()
    }
}

private fun LumiTerrariumState.beginBodyTouch(downPos: Offset, downTimeMs: Long) {
    habitat.wakeFromRest()
    idleSinceLastInteractionSec = 0f
    innerLifeEngine.onDirectTouchStarted(
        posture = session.innerLifeState.mood.posture,
        touchPos = downPos,
        creaturePos = Offset(posX, posY)
    )
    callbacks.onNotifyUserTouchPulse()
    if (innerLifeEngine.tryAcceptPetBid()) {
        petHappyTimer = maxOf(petHappyTimer, 1.4f)
        triggerHaptic(HapticCue.WARM_AFFECTION_PULSE)
        sensoryEngine?.playSound(
            SoundCue.WARM_CHORD,
            SoundSpatialContext(normX = creatureNormX(), intensity = 0.68f)
        )
    }

    if (meltAmount > 0.25f || autoBehavior == AutonomousBehavior.MELT) {
        autoBehavior = AutonomousBehavior.NONE
        autoBehaviorTimer = 0f
        squashX = 0.85f
        squashY = 1.24f
        velY -= 125f
        strainVelE1 -= 2.8f
        triggerHaptic(HapticCue.POKE_BOUNCE)
        sensoryEngine?.playSound(
            SoundCue.MOCHI_BOUNCE,
            SoundSpatialContext(normX = creatureNormX(), intensity = 0.55f)
        )
    }
    activeFinger = downPos
    dragStartPos = downPos
    stretchAnchor = Offset(posX, posY)
    dragStartedOnBody = true
    bodyHoldStartMs = downTimeMs
    bodyHoldMoved = false
    bodyHugTriggered = false
    petStrokeAccum = 0f
    petSoundStrokeAccum = 0f
    lastPetMoveMs = downTimeMs
    smoothedPetSpeedPxPerSec = 0f
    carryingBody = false
    lastStretchHapticLevel = 0
}

private fun LumiTerrariumState.handleBodyRelease(
    pt: Offset,
    movedBeyondBodySlop: Boolean,
    radius: Float
) {
    val aura = appearance.auraColor
    if (carryingBody) {
        val stretchFrac = (hypot(strainE1, strainE2) / 1.35f).coerceIn(0f, 1f)
        strainVelE1 -= strainE1 * 7.8f
        strainVelE2 -= strainE2 * 7.8f
        carryingBody = false
        triggerHaptic(HapticCue.POKE_BOUNCE)
        sensoryEngine?.playSound(
            SoundCue.MOCHI_RELEASE,
            SoundSpatialContext(
                normX = creatureNormX(),
                intensity = 0.35f + stretchFrac * 0.65f,
                pitchScale = 0.93f + stretchFrac * 0.16f
            )
        )
        spawnRipple(Offset(posX, posY), radius * 1.85f, aura.haloGlow, 0.45f)
        spawnSymbols(Offset(posX, posY), 5, aura.haloGlow, ParticleShape.SPARKLE)
    } else if (!movedBeyondBodySlop && !bodyHugTriggered) {
        val now = System.currentTimeMillis()
        pokeStreak = if (now - lastPokeMillis < 550L) pokeStreak + 1 else 1
        lastPokeMillis = now
        if (pokeStreak == 2) {
            callbacks.onDoubleTapGesture()
        } else if (pokeStreak >= 2) {
            tickleTimer = 1.25f
            velY -= 210f
            velX += (if (pokeStreak % 2 == 0) 140f else -140f)
            spawnSymbols(pt, 7, aura.cheekBlush, ParticleShape.NOTE)
            spawnSymbols(Offset(posX, posY - radius * 0.6f), 4, aura.cheekBlush, ParticleShape.HEART)
            triggerHaptic(HapticCue.GIGGLE_BURST)
            sensoryEngine?.playSound(
                SoundCue.SOFT_GIGGLE_FLUTTER,
                SoundSpatialContext(
                    normX = normXOf(pt.x),
                    intensity = (0.48f + (pokeStreak - 2) * 0.14f).coerceIn(0.48f, 1.0f)
                )
            )
        } else {
            val sideDir = if (pt.x >= posX) -1f else 1f
            velX += sideDir * 190f
            velY -= 230f
            squashX = 1.25f
            squashY = 0.77f
            surprisedTimer = 0.55f
            petHappyTimer = 1.1f
            spawnRipple(Offset(posX, posY), radius * 1.75f, aura.haloGlow, 0.45f)
            spawnSymbols(pt, 7, aura.cheekBlush, ParticleShape.HEART)
            triggerHaptic(HapticCue.POKE_BOUNCE)
            sensoryEngine?.playSound(
                SoundCue.MOCHI_BOUNCE,
                SoundSpatialContext(normX = normXOf(pt.x), intensity = 0.55f)
            )
        }
    } else if (petStrokeAccum > 140f) {
        callbacks.onPetCompleted(false)
        callbacks.onRecordTactileNook(
            posX / canvasSize.width.toFloat().coerceAtLeast(1f),
            posY / canvasSize.height.toFloat().coerceAtLeast(1f),
            TactileHabitKind.HEAD_PAT
        )
    }
}

private fun LumiTerrariumState.handleOpenSpaceRelease(
    pt: Offset,
    distFromDown: Float,
    draggingLightTrail: Boolean,
    radius: Float,
    dropFloorY: Float
) {
    val wF = canvasSize.width.toFloat().coerceAtLeast(1f)
    val hF = canvasSize.height.toFloat().coerceAtLeast(1f)
    val aura = appearance.auraColor

    if (holdCharge.active && holdCharge.latched) {
        val dropped = habitat.dropTreatAt(
            pos = holdCharge.currentPos,
            floorY = dropFloorY,
            width = wF,
            fullness = environment.fullness,
            curiosityTrait = appearance.curiosityTrait,
            favoriteTreat = appearance.favoriteTreat,
            livingHabits = session.livingHabits
        )
        spawnRipple(holdCharge.currentPos, 74f, dropped.treat.accentColor, 0.50f)
        spawnSymbols(holdCharge.currentPos, 6, dropped.treat.accentColor, ParticleShape.SPARKLE)
        triggerHaptic(HapticCue.PURR_TICK)
        sensoryEngine?.playSound(
            SoundCue.WATER_DROP,
            SoundSpatialContext(normX = normXOf(holdCharge.currentPos.x), intensity = 0.60f)
        )
        return
    }

    if (draggingLightTrail || distFromDown > thresholds.holdChargeSlopPx) return

    val nowMs = System.currentTimeMillis()
    val inBottomRightZone = pt.x >= canvasSize.width - thresholds.bottomRightKnockExcludePx &&
        pt.y >= canvasSize.height - thresholds.bottomRightKnockExcludePx
    val prevTap = lastEmptyTapPos
    val isDoubleKnock = !inBottomRightZone &&
        prevTap != null &&
        (nowMs - lastEmptyTapMs) in 20L..280L &&
        hypot(pt.x - prevTap.x, pt.y - prevTap.y) <= thresholds.doubleKnockDistSlopPx

    if (isDoubleKnock) {
        lastEmptyTapMs = 0L
        lastEmptyTapPos = null
        idleSinceLastInteractionSec = 0f
        callbacks.onNotifyGlassKnock()
        if (autoBehavior == AutonomousBehavior.MELT || autoBehavior == AutonomousBehavior.DOZING) {
            autoBehavior = AutonomousBehavior.NONE
            autoBehaviorTimer = 0f
        }
        glassState.emitKnockRipple(pt)
        targetGazeX = ((pt.x - posX) / (radius * 1.4f)).coerceIn(-1f, 1f)
        targetGazeY = ((pt.y - posY) / (radius * 1.4f)).coerceIn(-1f, 1f)
        triggerHaptic(HapticCue.GLASS_KNOCK)
        sensoryEngine?.playSound(
            SoundCue.GLASS_KNOCK,
            SoundSpatialContext(
                normX = normXOf(pt.x),
                intensity = if (glassState.weatherFog.hasActiveFog) 0.46f else 0.72f
            )
        )
        val glideImmediately = innerLifeEngine.handleGlassKnock(
            knockPos = pt,
            creaturePos = Offset(posX, posY),
            innerLife = session.innerLifeState,
            currentActivity = habitat.activity
        )
        if (glideImmediately) {
            habitat.triggerKnockBeckon(pos = pt, width = wF, height = hF, radius = radius, floorY = dropFloorY)
            squashX = 0.90f
            squashY = 1.14f
            velY -= 125f
            excitedTimer = maxOf(excitedTimer, 0.95f)
        } else {
            squashX = 0.96f
            squashY = 1.05f
        }
    } else {
        if (!inBottomRightZone) {
            lastEmptyTapMs = nowMs
            lastEmptyTapPos = pt
        }
        targetGazeX = ((pt.x - posX) / (radius * 1.6f)).coerceIn(-1f, 1f)
        targetGazeY = ((pt.y - posY) / (radius * 1.6f)).coerceIn(-1f, 1f)
        if (habitat.activity != HabitatActivity.CORNER_REST &&
            habitat.activity != HabitatActivity.LAMP_COMPANION
        ) {
            velX += ((pt.x - posX) * 0.55f).coerceIn(-180f, 180f)
            velY += ((pt.y - posY) * 0.42f).coerceIn(-130f, 130f)
        }
        spawnRipple(pt, 58f, aura.haloGlow, 0.36f)
        spawnSymbols(pt, 3, aura.haloGlow, ParticleShape.SPARKLE)
        sensoryEngine?.playSound(
            SoundCue.GLASS_TOUCH,
            SoundSpatialContext(
                normX = normXOf(pt.x),
                intensity = if (glassState.weatherFog.hasActiveFog) 0.38f else 0.62f
            )
        )
    }
}

private fun LumiTerrariumState.handleBodyMove(
    change: PointerInputChange,
    pt: Offset,
    delta: Offset,
    distFromDown: Float,
    alreadyMovedBeyondSlop: Boolean,
    radius: Float
): Boolean {
    activeFinger = pt
    var movedBeyondSlop = alreadyMovedBeyondSlop
    if (distFromDown > thresholds.bodyTapSlopPx) {
        movedBeyondSlop = true
        bodyHoldMoved = true
    }
    if (!movedBeyondSlop) return false

    change.consume()
    val anchor = stretchAnchor ?: Offset(posX, posY)
    val distFromAnchor = hypot(pt.x - anchor.x, pt.y - anchor.y)
    val distFromBody = hypot(pt.x - posX, pt.y - posY)
    val startPt = dragStartPos
    val netPullFromStart = if (startPt != null) hypot(pt.x - startPt.x, pt.y - startPt.y) else 0f
    val aura = appearance.auraColor

    if (!carryingBody && (netPullFromStart > radius * 0.85f || distFromAnchor > radius * 1.30f)) {
        carryingBody = true
        lastStretchHapticLevel = 1
        triggerHaptic(HapticCue.PURR_TICK)
        sensoryEngine?.playSound(
            SoundCue.MOCHI_STRETCH_PULL,
            SoundSpatialContext(
                normX = normXOf(pt.x),
                intensity = 0.54f,
                pitchScale = 0.95f
            )
        )
    }

    if (carryingBody) {
        val stretchLevel = when {
            distFromAnchor > radius * 2.25f -> 3
            distFromAnchor > radius * 1.70f -> 2
            else -> 1
        }
        if (stretchLevel > lastStretchHapticLevel) {
            lastStretchHapticLevel = stretchLevel
            triggerHaptic(HapticCue.PURR_TICK)
            sensoryEngine?.playSound(
                SoundCue.MOCHI_STRETCH_PULL,
                SoundSpatialContext(
                    normX = normXOf(pt.x),
                    intensity = 0.32f + stretchLevel * 0.22f,
                    pitchScale = 0.86f + stretchLevel * 0.09f
                )
            )
            spawnSymbols(pt, 2, aura.haloGlow, ParticleShape.SPARKLE)
        }
    } else if (distFromBody <= radius * 1.45f) {
        val strokeDist = hypot(delta.x, delta.y)
        val nowMs = System.currentTimeMillis()
        val dtMs = if (lastPetMoveMs > 0L) (nowMs - lastPetMoveMs).coerceIn(8L, 120L) else 16L
        lastPetMoveMs = nowMs
        val instSpeed = (strokeDist * 1000f) / dtMs.toFloat()
        smoothedPetSpeedPxPerSec = if (smoothedPetSpeedPxPerSec <= 1f) {
            instSpeed
        } else {
            smoothedPetSpeedPxPerSec * 0.65f + instSpeed * 0.35f
        }

        petStrokeAccum += strokeDist
        petSoundStrokeAccum += strokeDist
        if (petSoundStrokeAccum >= PET_SOUND_STROKE_THRESHOLD_PX) {
            petSoundStrokeAccum = 0f
            val speedNorm = ((smoothedPetSpeedPxPerSec - 120f) / 1100f).coerceIn(0f, 1f)
            sensoryEngine?.playSound(
                SoundCue.SOFT_PET_RUSTLE,
                SoundSpatialContext(
                    normX = normXOf(pt.x),
                    intensity = 0.26f + speedNorm * 0.66f,
                    pitchScale = 0.93f + speedNorm * 0.14f
                )
            )
        }
        petHappyTimer = 1.45f
        squashX = 1.11f + sin(timeSec * 36f) * 0.025f
        squashY = 0.90f - sin(timeSec * 36f) * 0.025f
        if (strokeDist > 2f && Random.nextFloat() < 0.35f) {
            spawnSymbols(pt, 2, aura.cheekBlush, ParticleShape.HEART)
        }
        if (strokeDist > 3f) {
            triggerHaptic(HapticCue.PURR_TICK)
        }
        if (petStrokeAccum > 240f) {
            spawnRipple(Offset(posX, posY), radius * 1.95f, aura.cheekBlush, 0.45f)
            sensoryEngine?.playSound(
                SoundCue.LUMI_VOICE_COO,
                SoundSpatialContext(normX = creatureNormX(), intensity = 0.44f)
            )
            callbacks.onPetCompleted(false)
            callbacks.onRecordTactileNook(
                posX / canvasSize.width.toFloat().coerceAtLeast(1f),
                posY / canvasSize.height.toFloat().coerceAtLeast(1f),
                TactileHabitKind.HEAD_PAT
            )
            petStrokeAccum = 0f
        }
    }
    return true
}

private fun LumiTerrariumState.handleOpenSpaceMove(
    change: PointerInputChange,
    pt: Offset,
    delta: Offset,
    distFromDown: Float,
    currentlyDraggingTrail: Boolean
): Boolean {
    val aura = appearance.auraColor
    if (holdCharge.active && !holdCharge.latched) {
        holdCharge.currentPos = pt
        if (distFromDown > thresholds.holdChargeSlopPx) {
            holdCharge.reset()
            isDraggingLightTrail = true
            activeFinger = pt
            habitat.addFingerTrailDot(pt, aura.haloGlow)
            if (innerLifeEngine.tryAcceptTrailBid()) {
                excitedTimer = maxOf(excitedTimer, 1.0f)
                triggerHaptic(HapticCue.PURR_TICK)
                sensoryEngine?.playSound(
                    SoundCue.HAPPY_CHIME,
                    SoundSpatialContext(normX = normXOf(pt.x), intensity = 0.58f)
                )
                callbacks.onNotifyUserTouchPulse()
            }
            wipeCondensationFogIfPresent(pt, checkPeephole = false, strokeSpeed = hypot(delta.x, delta.y))
            return true
        }
        return false
    }

    if (holdCharge.active && holdCharge.latched) {
        holdCharge.currentPos = pt
        return false
    }

    if (currentlyDraggingTrail) {
        change.consume()
        activeFinger = pt
        isDraggingLightTrail = true
        val strokeSpeed = hypot(delta.x, delta.y)
        if (strokeSpeed > 3.5f) {
            habitat.addFingerTrailDot(pt, aura.haloGlow)
            wipeCondensationFogIfPresent(pt, checkPeephole = true, strokeSpeed = strokeSpeed)
        }
        return true
    }
    return false
}

private fun LumiTerrariumState.wipeCondensationFogIfPresent(
    pt: Offset,
    checkPeephole: Boolean,
    strokeSpeed: Float = 12f
) {
    if (!glassState.weatherFog.hasActiveFog) return
    val wF = canvasSize.width.toFloat().coerceAtLeast(1f)
    val hF = canvasSize.height.toFloat().coerceAtLeast(1f)
    val wiped = glassState.weatherFog.wipeAt(pt.x / wF, pt.y / hF)
    if (wiped <= 0.15f) return

    triggerHaptic(HapticCue.FOG_WIPE_TICK)
    sensoryEngine?.playSound(
        SoundCue.FOG_WIPE_SIGH,
        SoundSpatialContext(
            normX = normXOf(pt.x),
            intensity = (wiped / 1.4f).coerceIn(0.28f, 0.95f),
            pitchScale = 0.94f + (strokeSpeed / 44f).coerceIn(0f, 0.14f)
        )
    )
    if (checkPeephole) {
        val totalWiped = glassState.weatherFog.wipedAmountCumulative
        if (totalWiped - lastWipeNoticeMass >= 14f) {
            lastWipeNoticeMass = totalWiped
            glassState.weatherFog.lastWipedNormPos?.let { peepNorm ->
                habitat.triggerWipePeephole(peepNorm)
            }
        }
    }
}

private fun LumiTerrariumState.resetActivePointerState() {
    carryingBody = false
    activeFinger = null
    dragStartPos = null
    stretchAnchor = null
    dragStartedOnBody = false
    bodyHoldStartMs = 0L
    bodyHoldMoved = false
    bodyHugTriggered = false
    isDraggingLightTrail = false
    lastStretchHapticLevel = 0
    petStrokeAccum = 0f
    petSoundStrokeAccum = 0f
    lastPetMoveMs = 0L
    smoothedPetSpeedPxPerSec = 0f
    holdCharge.reset()
    innerLifeEngine.onDirectTouchEnded()
}
