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
import com.example.data.IncensePhase
import com.example.data.PlayToy
import com.example.data.TactileHabitKind
import com.example.sensory.HapticCue
import com.example.sensory.SoundCue
import com.example.sensory.SoundSpatialContext
import com.example.sensory.TactileSurfaceMode
import kotlin.math.atan2
import kotlin.math.exp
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

internal suspend fun PointerInputScope.detectLumiTerrariumGestures(state: LumiTerrariumState) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val downPos = down.position
        val downTimeMs = System.currentTimeMillis()
        val downEventTimeMs = if (down.uptimeMillis > 0L) down.uptimeMillis else downTimeMs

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

        // Priority 1: Incense of Light tip (0.95s warm-hold ignite / burning tap extinguish)
        // and borrowed right-front keepsake tap (swap), strictly ahead of floor drop & holdCharge.
        val incense = state.environment.incenseState
        if (incense.phase == IncensePhase.AWAITING_IGNITION || incense.phase == IncensePhase.BURNING) {
            val wF = state.canvasSize.width.toFloat().coerceAtLeast(1f)
            val hF = state.canvasSize.height.toFloat().coerceAtLeast(1f)
            val d = state.thresholds.density
            val tipPos = state.habitat.incenseTipPosition(wF, hF, dropFloorY, d, incense.burningProgress)
            val tipHitR = if (incense.phase == IncensePhase.AWAITING_IGNITION) {
                state.thresholds.incenseIgniteHitRadiusPx
            } else {
                state.thresholds.incenseExtinguishHitRadiusPx
            }
            if (hypot(downPos.x - tipPos.x, downPos.y - tipPos.y) <= tipHitR) {
                if (incense.phase == IncensePhase.AWAITING_IGNITION) {
                    handleIncenseIgnitionHold(state, down.id, downPos)
                } else {
                    handleIncenseTipExtinguishTap(state, down.id, downPos)
                }
                return@awaitEachGesture
            }
            if (incense.keepsake != null) {
                val kPos = state.habitat.incenseKeepsakePosition(wF, hF, dropFloorY, d)
                if (hypot(downPos.x - kPos.x, downPos.y - kPos.y) <= state.thresholds.incenseKeepsakeHitRadiusPx) {
                    handleIncenseKeepsakeSwapTap(state, down.id, downPos, kPos)
                    return@awaitEachGesture
                }
            }
        }

        // Priority 2: Resting left-side floor keepsake fragment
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
            state.beginBodyTouch(downPos, downTimeMs, downEventTimeMs)
        } else {
            state.holdCharge.active = true
            state.holdCharge.startPos = downPos
            state.holdCharge.currentPos = downPos
            state.holdCharge.elapsedSec = 0f
            state.holdCharge.latched = false
            state.lastOpenMoveMs = downEventTimeMs
            state.smoothedSwipeSpeedPxPerSec = 0f
            state.lastFogWipeActiveMs = 0L
            state.sensoryEngine?.prepareContinuousTactile()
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
                state.callbacks.onPlayAction(PlayToy.BUBBLES)
            }
            break
        }
    }
}

private suspend fun AwaitPointerEventScope.handleIncenseIgnitionHold(
    state: LumiTerrariumState,
    pointerId: PointerId,
    downPos: Offset
) {
    state.incenseIgnitionCharge.active = true
    state.incenseIgnitionCharge.startPos = downPos
    state.incenseIgnitionCharge.currentPos = downPos
    state.incenseIgnitionCharge.elapsedSec = 0f
    state.incenseIgnitionCharge.latched = false
    state.triggerHaptic(HapticCue.PURR_TICK)

    try {
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == pointerId } ?: event.changes.firstOrNull() ?: break
            change.consume()
            if (hypot(change.position.x - downPos.x, change.position.y - downPos.y) > state.thresholds.incenseHoldSlopPx) {
                state.incenseIgnitionCharge.reset()
                break
            }
            state.incenseIgnitionCharge.currentPos = change.position
            if (change.changedToUpIgnoreConsumed() || !change.pressed) {
                break
            }
        }
    } finally {
        state.incenseIgnitionCharge.reset()
    }
}

private suspend fun AwaitPointerEventScope.handleIncenseTipExtinguishTap(
    state: LumiTerrariumState,
    pointerId: PointerId,
    downPos: Offset
) {
    var tapped = true
    while (true) {
        val event = awaitPointerEvent()
        val change = event.changes.firstOrNull { it.id == pointerId } ?: event.changes.firstOrNull() ?: break
        change.consume()
        if (hypot(change.position.x - downPos.x, change.position.y - downPos.y) > state.thresholds.keepsakeTapSlopPx) {
            tapped = false
        }
        if (change.changedToUpIgnoreConsumed() || !change.pressed) {
            if (tapped) {
                state.callbacks.onExtinguishIncense()
            }
            break
        }
    }
}

private suspend fun AwaitPointerEventScope.handleIncenseKeepsakeSwapTap(
    state: LumiTerrariumState,
    pointerId: PointerId,
    downPos: Offset,
    keepsakePos: Offset
) {
    var tapped = true
    while (true) {
        val event = awaitPointerEvent()
        val change = event.changes.firstOrNull { it.id == pointerId } ?: event.changes.firstOrNull() ?: break
        change.consume()
        if (hypot(change.position.x - downPos.x, change.position.y - downPos.y) > state.thresholds.keepsakeTapSlopPx) {
            tapped = false
        }
        if (change.changedToUpIgnoreConsumed() || !change.pressed) {
            if (tapped) {
                state.incenseKeepsakeGlowTimer = 0.85f
                state.spawnRipple(keepsakePos, 46f * state.thresholds.density, state.appearance.auraColor.haloGlow, 0.36f)
                state.triggerHaptic(HapticCue.PURR_TICK)
                if (state.autoBehavior == AutonomousBehavior.NONE) {
                    state.autoBehavior = AutonomousBehavior.CURIOUS_PEEK
                    state.autoPeekDir = -1f
                    state.autoBehaviorTimer = 0.9f
                }
                state.callbacks.onSwapIncenseKeepsake()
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

private fun LumiTerrariumState.beginBodyTouch(
    downPos: Offset,
    downTimeMs: Long,
    downEventTimeMs: Long = downTimeMs
) {
    val wasResting = habitat.activity == HabitatActivity.CORNER_REST ||
        autoBehavior == AutonomousBehavior.DOZING
    habitat.wakeFromRest()
    if (wasResting) {
        callbacks.onWakeDisturbed(false)
    }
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
    lastPetMoveMs = downEventTimeMs
    smoothedPetSpeedPxPerSec = 0f
    carryingBody = false
    lastStretchHapticLevel = 0
    val radius = creatureRadius()
    activeTouchZone = classifyBodyTouchZone(downPos.x - posX, downPos.y - posY, radius)
    touchIndentAngleRad = atan2(downPos.y - posY, downPos.x - posX)
    touchIndentStrength = 0.65f
    lastPointerDragVelX = 0f
    lastPointerDragVelY = 0f
    flickGlideTimer = 0f
    when (activeTouchZone) {
        BodyTouchZone.CROWN_HEAD -> crownPatAmount = maxOf(crownPatAmount, 0.42f)
        BodyTouchZone.CHEEK -> cheekNuzzleDir = if (downPos.x >= posX) 1f else -1f
        BodyTouchZone.BELLY -> Unit
    }
    sensoryEngine?.prepareContinuousTactile()
}

private fun LumiTerrariumState.handleBodyRelease(
    pt: Offset,
    movedBeyondBodySlop: Boolean,
    radius: Float
) {
    val aura = appearance.auraColor
    if (carryingBody) {
        sensoryEngine?.stopContinuousTactile()
        val stretchFrac = (hypot(strainE1, strainE2) / 1.35f).coerceIn(0f, 1f)
        strainVelE1 -= strainE1 * 7.8f
        strainVelE2 -= strainE2 * 7.8f
        carryingBody = false
        val flickSpeed = hypot(lastPointerDragVelX, lastPointerDragVelY)
        if (flickSpeed >= 460f) {
            velX = (lastPointerDragVelX * 0.42f).coerceIn(-680f, 680f)
            velY = (lastPointerDragVelY * 0.42f).coerceIn(-620f, 520f)
            flickGlideTimer = 0.72f
            triggerSurfaceJiggle(0.46f)
        } else {
            triggerSurfaceJiggle(0.36f)
        }
        if (stretchFrac >= 0.25f || flickSpeed >= 460f) {
            callbacks.onPlayAction(PlayToy.LIGHT_BALL)
        }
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
        sensoryEngine?.stopContinuousTactile()
        val now = System.currentTimeMillis()
        pokeStreak = if (now - lastPokeMillis < 550L) pokeStreak + 1 else 1
        lastPokeMillis = now
        if (pokeStreak == 2) {
            callbacks.onDoubleTapGesture()
        } else if (pokeStreak >= 2) {
            tickleTimer = 1.25f
            velY -= 210f
            velX += (if (pokeStreak % 2 == 0) 140f else -140f)
            triggerSurfaceJiggle(0.45f)
            triggerVocalPulse(0.36f)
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
            callbacks.onPlayAction(PlayToy.LIGHT_BALL)
        } else {
            when (activeTouchZone) {
                BodyTouchZone.CROWN_HEAD -> {
                    crownPatAmount = 0.85f
                    velY += 65f
                    squashX = 1.15f
                    squashY = 0.86f
                    petHappyTimer = maxOf(petHappyTimer, 1.35f)
                    triggerSurfaceJiggle(0.30f)
                    triggerVocalPulse(0.32f)
                    spawnRipple(Offset(posX, posY), radius * 1.65f, aura.haloGlow, 0.40f)
                    spawnSymbols(pt, 6, aura.cheekBlush, ParticleShape.HEART)
                    triggerHaptic(HapticCue.PURR_TICK)
                    sensoryEngine?.playSound(
                        SoundCue.MOCHI_BOUNCE,
                        SoundSpatialContext(normX = normXOf(pt.x), intensity = 0.36f, pitchScale = 0.90f)
                    )
                    sensoryEngine?.playSound(
                        SoundCue.LUMI_VOICE_COO,
                        SoundSpatialContext(normX = normXOf(pt.x), intensity = 0.36f)
                    )
                }
                BodyTouchZone.CHEEK -> {
                    val side = if (pt.x >= posX) 1f else -1f
                    cheekNuzzleDir = side
                    velX += side * 72f
                    velY -= 90f
                    squashX = 1.12f
                    squashY = 0.90f
                    petHappyTimer = maxOf(petHappyTimer, 1.25f)
                    triggerSurfaceJiggle(0.32f)
                    triggerVocalPulse(0.28f)
                    spawnRipple(Offset(posX, posY), radius * 1.65f, aura.cheekBlush, 0.42f)
                    spawnSymbols(pt, 6, aura.cheekBlush, ParticleShape.HEART)
                    triggerHaptic(HapticCue.POKE_BOUNCE)
                    sensoryEngine?.playSound(
                        SoundCue.MOCHI_BOUNCE,
                        SoundSpatialContext(normX = normXOf(pt.x), intensity = 0.44f, pitchScale = 1.07f)
                    )
                }
                BodyTouchZone.BELLY -> {
                    val sideDir = if (pt.x >= posX) -1f else 1f
                    velX += sideDir * 165f
                    velY -= 210f
                    squashX = 1.20f
                    squashY = 0.81f
                    surprisedTimer = 0.48f
                    petHappyTimer = 1.1f
                    triggerSurfaceJiggle(0.44f)
                    spawnRipple(Offset(posX, posY), radius * 1.75f, aura.haloGlow, 0.45f)
                    spawnSymbols(pt, 7, aura.cheekBlush, ParticleShape.HEART)
                    triggerHaptic(HapticCue.POKE_BOUNCE)
                    sensoryEngine?.playSound(
                        SoundCue.MOCHI_BOUNCE,
                        SoundSpatialContext(normX = normXOf(pt.x), intensity = 0.58f, pitchScale = 0.98f)
                    )
                }
            }
        }
    } else if (petStrokeAccum > 140f) {
        sensoryEngine?.stopContinuousTactile()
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
        val wasResting = habitat.activity == HabitatActivity.CORNER_REST ||
            autoBehavior == AutonomousBehavior.DOZING
        if (autoBehavior == AutonomousBehavior.MELT || autoBehavior == AutonomousBehavior.DOZING) {
            autoBehavior = AutonomousBehavior.NONE
            autoBehaviorTimer = 0f
        }
        if (wasResting) {
            callbacks.onWakeDisturbed(false)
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
    val eventTimeMs = if (change.uptimeMillis > 0L) change.uptimeMillis else System.currentTimeMillis()
    val rawDtMs = if (lastPetMoveMs > 0L) (eventTimeMs - lastPetMoveMs) else 16L
    val strokeDist = hypot(delta.x, delta.y)
    val hasSampleStep = rawDtMs >= 2L || strokeDist > 0.15f
    val dtSec = rawDtMs.coerceIn(4L, 120L) * 0.001f
    if (hasSampleStep) {
        lastPetMoveMs = eventTimeMs
        val instVx = delta.x / dtSec
        val instVy = delta.y / dtSec
        lastPointerDragVelX = lastPointerDragVelX * 0.60f + instVx * 0.40f
        lastPointerDragVelY = lastPointerDragVelY * 0.60f + instVy * 0.40f
    }

    val anchor = stretchAnchor ?: Offset(posX, posY)
    val distFromAnchor = hypot(pt.x - anchor.x, pt.y - anchor.y)
    val distFromBody = hypot(pt.x - posX, pt.y - posY)
    val startPt = dragStartPos
    val netPullFromStart = if (startPt != null) hypot(pt.x - startPt.x, pt.y - startPt.y) else 0f
    val aura = appearance.auraColor

    if (!carryingBody && (netPullFromStart > radius * 0.85f || distFromAnchor > radius * 1.30f)) {
        carryingBody = true
        touchIndentStrength = 0f
        lastStretchHapticLevel = 1
        triggerHaptic(HapticCue.PURR_TICK)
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
            spawnSymbols(pt, 2, aura.haloGlow, ParticleShape.SPARKLE)
        }
        val stretchNorm = ((distFromAnchor - radius * 0.75f) / (radius * 1.75f)).coerceIn(0f, 1f)
        val dragSpeed = hypot(lastPointerDragVelX, lastPointerDragVelY)
        val dragSpeedNorm = ((dragSpeed - 25f) / 950f).coerceIn(0f, 1f)
        sensoryEngine?.updateContinuousTactile(
            mode = TactileSurfaceMode.BODY_STRETCH,
            normX = normXOf(pt.x),
            speedNorm = maxOf(dragSpeedNorm, stretchNorm * 0.20f),
            intensity = 0.35f + stretchNorm * 0.65f,
            tension = stretchNorm
        )
    } else if (distFromBody <= radius * 1.45f) {
        if (hasSampleStep) {
            val instSpeed = if (strokeDist > 0.15f) (strokeDist / dtSec).coerceAtMost(2400f) else 0f
            val petSmoothAlpha = 1f - exp(-dtSec / 0.080f)
            smoothedPetSpeedPxPerSec = if (smoothedPetSpeedPxPerSec <= 1f && instSpeed > 0f) {
                instSpeed.coerceAtMost(900f)
            } else {
                smoothedPetSpeedPxPerSec + (instSpeed - smoothedPetSpeedPxPerSec) * petSmoothAlpha
            }
        }

        activeTouchZone = classifyBodyTouchZone(pt.x - posX, pt.y - posY, radius)
        touchIndentAngleRad = atan2(pt.y - posY, pt.x - posX)
        touchIndentStrength = 0.72f
        when (activeTouchZone) {
            BodyTouchZone.CROWN_HEAD -> crownPatAmount = maxOf(crownPatAmount, 0.55f)
            BodyTouchZone.CHEEK -> cheekNuzzleDir = if (pt.x >= posX) 1f else -1f
            BodyTouchZone.BELLY -> Unit
        }

        petStrokeAccum += strokeDist
        if (strokeDist > 0.18f || smoothedPetSpeedPxPerSec > 14f) {
            val petSpeedNorm = ((smoothedPetSpeedPxPerSec - 14f) / 1100f).coerceIn(0f, 1f)
            sensoryEngine?.updateContinuousTactile(
                mode = TactileSurfaceMode.BODY_PET,
                normX = normXOf(pt.x),
                speedNorm = petSpeedNorm,
                intensity = 0.36f + petSpeedNorm * 0.64f
            )
        } else {
            sensoryEngine?.updateContinuousTactile(
                mode = TactileSurfaceMode.BODY_PET,
                normX = normXOf(pt.x),
                speedNorm = 0f,
                intensity = 0f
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
            triggerVocalPulse(0.34f)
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
    val eventTimeMs = if (change.uptimeMillis > 0L) change.uptimeMillis else System.currentTimeMillis()
    val rawDtMs = if (lastOpenMoveMs > 0L) (eventTimeMs - lastOpenMoveMs) else 16L
    val strokeDist = hypot(delta.x, delta.y)
    if (rawDtMs >= 2L || strokeDist > 0.15f) {
        lastOpenMoveMs = eventTimeMs
        val dtSec = rawDtMs.coerceIn(4L, 120L) * 0.001f
        val instSwipeSpeed = if (strokeDist > 0.15f) (strokeDist / dtSec).coerceAtMost(2400f) else 0f
        val smoothAlpha = 1f - exp(-dtSec / 0.080f)
        smoothedSwipeSpeedPxPerSec = if (smoothedSwipeSpeedPxPerSec <= 1f && instSwipeSpeed > 0f) {
            instSwipeSpeed.coerceAtMost(900f)
        } else {
            smoothedSwipeSpeedPxPerSec + (instSwipeSpeed - smoothedSwipeSpeedPxPerSec) * smoothAlpha
        }
    }

    val wF = canvasSize.width.toFloat().coerceAtLeast(1f)
    val hF = canvasSize.height.toFloat().coerceAtLeast(1f)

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
                callbacks.onPlayAction(PlayToy.FIREFLY_CHASE)
                callbacks.onRecordTactileNook(
                    (pt.x / wF).coerceIn(0f, 1f),
                    (pt.y / hF).coerceIn(0f, 1f),
                    TactileHabitKind.TRAIL
                )
            }
            val wiped = wipeCondensationFogIfPresent(pt, checkPeephole = false)
            emitOpenSpaceSwipeTactile(
                pt = pt,
                eventTimeMs = eventTimeMs,
                wiped = wiped,
                moved = strokeDist > 0.18f
            )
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
        val moved = strokeDist > 0.18f
        val wiped = if (moved) wipeCondensationFogIfPresent(pt, checkPeephole = true) else 0f
        if (strokeDist > 3.5f) {
            habitat.addFingerTrailDot(pt, aura.haloGlow)
        }
        lightTrailPlayAccum += strokeDist
        if (lightTrailPlayAccum >= 260f) {
            lightTrailPlayAccum = 0f
            callbacks.onPlayAction(PlayToy.FIREFLY_CHASE)
            callbacks.onRecordTactileNook(
                (pt.x / wF).coerceIn(0f, 1f),
                (pt.y / hF).coerceIn(0f, 1f),
                TactileHabitKind.TRAIL
            )
        }
        emitOpenSpaceSwipeTactile(
            pt = pt,
            eventTimeMs = eventTimeMs,
            wiped = wiped,
            moved = moved
        )
        return true
    }
    return false
}

private fun LumiTerrariumState.emitOpenSpaceSwipeTactile(
    pt: Offset,
    eventTimeMs: Long,
    wiped: Float,
    moved: Boolean
) {
    if (wiped > 0.05f) {
        lastFogWipeActiveMs = eventTimeMs
    }
    val fogModeActive = wiped > 0.05f ||
        (glassState.weatherFog.hasActiveFog &&
            lastFogWipeActiveMs > 0L &&
            (eventTimeMs - lastFogWipeActiveMs) <= 220L)
    val mode = if (fogModeActive) TactileSurfaceMode.FOG_WIPE else TactileSurfaceMode.GLASS_LIGHT_TRAIL
    if (moved || smoothedSwipeSpeedPxPerSec > 14f) {
        val speedNorm = ((smoothedSwipeSpeedPxPerSec - 14f) / 1550f).coerceIn(0f, 1f)
        val intensity = if (mode == TactileSurfaceMode.FOG_WIPE) {
            0.48f + speedNorm * 0.52f
        } else {
            0.42f + speedNorm * 0.58f
        }
        sensoryEngine?.updateContinuousTactile(
            mode = mode,
            normX = normXOf(pt.x),
            speedNorm = speedNorm,
            intensity = intensity
        )
    } else {
        sensoryEngine?.updateContinuousTactile(
            mode = mode,
            normX = normXOf(pt.x),
            speedNorm = 0f,
            intensity = 0f
        )
    }
}

private fun LumiTerrariumState.wipeCondensationFogIfPresent(
    pt: Offset,
    checkPeephole: Boolean
): Float {
    if (!glassState.weatherFog.hasActiveFog) return 0f
    val wF = canvasSize.width.toFloat().coerceAtLeast(1f)
    val hF = canvasSize.height.toFloat().coerceAtLeast(1f)
    val wiped = glassState.weatherFog.wipeAt(pt.x / wF, pt.y / hF)
    if (wiped <= 0.05f) return 0f

    if (wiped > 0.15f) {
        triggerHaptic(HapticCue.FOG_WIPE_TICK)
    }
    if (checkPeephole) {
        val totalWiped = glassState.weatherFog.wipedAmountCumulative
        if (totalWiped - lastWipeNoticeMass >= 14f) {
            lastWipeNoticeMass = totalWiped
            glassState.weatherFog.lastWipedNormPos?.let { peepNorm ->
                habitat.triggerWipePeephole(peepNorm)
            }
            callbacks.onPlayAction(PlayToy.BUBBLES)
        }
    }
    return wiped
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
    lightTrailPlayAccum = 0f
    lastPetMoveMs = 0L
    smoothedPetSpeedPxPerSec = 0f
    lastOpenMoveMs = 0L
    smoothedSwipeSpeedPxPerSec = 0f
    lastFogWipeActiveMs = 0L
    lastPointerDragVelX = 0f
    lastPointerDragVelY = 0f
    holdCharge.reset()
    sensoryEngine?.stopContinuousTactile()
    innerLifeEngine.onDirectTouchEnded()
}
