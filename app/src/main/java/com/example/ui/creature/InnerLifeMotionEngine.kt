package com.example.ui.creature

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import com.example.data.AuraColor
import com.example.data.FavoriteNookProfile
import com.example.data.HabitatActivity
import com.example.data.InitiativeBidKind
import com.example.data.InnerLifeRuntimeState
import com.example.data.MemoryEchoCue
import com.example.data.QuirkKind
import com.example.data.SocialPosture
import com.example.data.TimeOfDayPhase
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

enum class BidPhase {
    IDLE,
    APPROACHING,
    OFFERING_WAITING,
    ACCEPTED_JOY,
    FADING_AWAY
}

data class BidNudgeRipple(
    val center: Offset,
    var ageSec: Float = 0f,
    val maxAgeSec: Float = 1.45f,
    val maxRadiusPx: Float
)

data class BubblePopSpark(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var life: Float,
    val maxLife: Float,
    val radius: Float
)

data class EdgeTapRipple(
    val center: Offset,
    var ageSec: Float = 0f,
    val maxAgeSec: Float = 1.05f,
    val maxRadiusPx: Float
)

data class InnerLifeFrameEffect(
    val overrideTargetPos: Offset? = null,
    val overrideStiffness: Float? = null,
    val gazeOverride: Offset? = null,
    val extraTiltDeg: Float = 0f,
    val extraScaleX: Float = 1f,
    val extraScaleY: Float = 1f,
    val extraOffsetY: Float = 0f,
    val glassScaleBoost: Float = 1f,
    val shyGlanceOffsetX: Float = 0f,
    val forceDoubleBlink: Boolean = false,
    val warmMeltBonus: Float = 0f,
    val cozyCurlOverride: Boolean = false,
    val readyKnockBeckonPos: Offset? = null,
    val emitSoftTapHaptic: Boolean = false,
    val emitBubbleChime: Boolean = false,
    val triggeredBid: InitiativeBidKind? = null,
    val resolvedBid: Pair<InitiativeBidKind, Boolean>? = null,
    val ambientQuirkSignal: Pair<QuirkKind, Float>? = null
)

/**
 * Step 6 runtime motion & inner-life controller layered gently over TerrariumHabitatState.
 * Handles mood-modulated knock hesitation, immediate 0.4s shy tuck on direct touch,
 * unprompted bids (floating luminous bubble, pet nudge, trail invite, quiet presence),
 * memory echo glances, and emergent personal quirk rituals.
 */
class InnerLifeMotionEngine {
    // 1. Knock hesitation ("ほどよく気まぐれ" pause before gliding over)
    var pendingKnockPos: Offset? = null
    var knockHesitationTimer: Float = 0f
    var knockLookTimer: Float = 0f
    var lastKnockDirectionSign: Float = 0f

    // 2. Immediate 0.4s shy tuck on direct touch (never delays 360-degree jelly physics!)
    var shyTuckTimer: Float = 0f
    var shyGlanceSign: Float = 1f
    var activeTouchDurationSec: Float = 0f
    var shyMeltedIntoWarmth: Boolean = false

    // 3. Unprompted initiative bids
    var activeBidKind: InitiativeBidKind = InitiativeBidKind.NONE
    var bidPhase: BidPhase = BidPhase.IDLE
    var bidPhaseTimer: Float = 0f
    var idleUnattendedSec: Float = 0f
    var nextBidWaitSec: Float = 13.5f + Random.nextFloat() * 7.5f
    var bidTargetPos: Offset = Offset.Zero
    var offeredBubblePos: Offset? = null
    var offeredBubbleAnchor: Offset = Offset.Zero
    var offeredBubbleAgeSec: Float = 0f
    val bidNudgeRipples = mutableListOf<BidNudgeRipple>()
    val bubblePopSparks = mutableListOf<BubblePopSpark>()

    // 4. Memory echo glance on arrival
    private var lastHandledEchoNonce: Long = 0L
    var activeMemoryEcho: MemoryEchoCue = MemoryEchoCue.NONE
    var memoryEchoTimer: Float = 0f

    // 5. Emergent personal quirk rituals
    var activeQuirkRitual: QuirkKind? = null
    var quirkRitualElapsed: Float = 0f
    var quirkRitualDuration: Float = 0f
    var quirkCooldownSec: Float = 14f + Random.nextFloat() * 8f
    var edgeTapStep: Int = 0
    val edgeTapRipples = mutableListOf<EdgeTapRipple>()
    var afterbeatSwayTimer: Float = 0f
    private var prevMusicActive: Boolean = false
    private var musicActiveSec: Float = 0f
    private var rainObserveSec: Float = 0f
    private var nightMoonSec: Float = 0f
    private var quietEdgeSec: Float = 0f
    var nookHopTimer: Float = 0f
    private var wasNearNook: Boolean = false
    var shyThresholdBlinkTimer: Float = 0f
    private var hasEvaluatedReunionQuirk: Boolean = false

    fun onDirectTouchStarted(
        posture: SocialPosture,
        touchPos: Offset,
        creaturePos: Offset
    ) {
        activeTouchDurationSec = 0f
        shyMeltedIntoWarmth = false
        idleUnattendedSec = 0f
        // Immediate physical shy tuck (0.42s) — never stalls 360° stretch physics
        if (posture == SocialPosture.SHY_WAIT || posture == SocialPosture.SOFT_SULK) {
            shyTuckTimer = 0.42f
            shyGlanceSign = if (touchPos.x >= creaturePos.x) -1f else 1f
        } else {
            shyTuckTimer = 0f
        }
        // Cancel pending knock hesitation since user is touching Lumi directly
        pendingKnockPos = null
        knockHesitationTimer = 0f
        // Cancel quirk ritual gracefully
        if (activeQuirkRitual != null) {
            activeQuirkRitual = null
            quirkRitualElapsed = 0f
        }
    }

    fun onDirectTouchEnded() {
        activeTouchDurationSec = 0f
        shyMeltedIntoWarmth = false
    }

    /**
     * Evaluates an empty-glass double-knock through Lumi's current inner state.
     * Returns true if Lumi should glide immediately, or false if Lumi pauses briefly
     * (0.8-1.6s) while immediately glancing & tilting toward the knock.
     */
    fun handleGlassKnock(
        knockPos: Offset,
        creaturePos: Offset,
        innerLife: InnerLifeRuntimeState,
        currentActivity: HabitatActivity
    ): Boolean {
        idleUnattendedSec = 0f
        val dirSign = if (knockPos.x >= creaturePos.x) 1f else -1f

        // Second knock toward the same side while hesitating immediately melts hesitation
        if (pendingKnockPos != null && knockHesitationTimer > 0f && dirSign == lastKnockDirectionSign) {
            pendingKnockPos = null
            knockHesitationTimer = 0f
            knockLookTimer = 0f
            return true
        }

        val posture = innerLife.mood.posture
        val absorbedNow = currentActivity == HabitatActivity.SHADOW_PLAY ||
            currentActivity == HabitatActivity.CHASE_MOTE ||
            currentActivity == HabitatActivity.GLASS_PEEK ||
            innerLife.mood.absorption >= 0.64f

        val shouldPause = when {
            posture == SocialPosture.SEEKING_ATTENTION -> false
            posture == SocialPosture.SELF_ABSORBED || posture == SocialPosture.SHY_WAIT || posture == SocialPosture.SOFT_SULK -> true
            absorbedNow && Random.nextFloat() < 0.62f -> true
            else -> false
        }

        if (!shouldPause) {
            pendingKnockPos = null
            knockHesitationTimer = 0f
            return true
        }

        val baseDelay = when (posture) {
            SocialPosture.SOFT_SULK -> 1.25f + Random.nextFloat() * 0.35f
            SocialPosture.SELF_ABSORBED -> 0.95f + Random.nextFloat() * 0.50f
            else -> 0.82f + Random.nextFloat() * 0.45f
        }
        pendingKnockPos = knockPos
        knockHesitationTimer = (baseDelay * innerLife.knockHesitationScale).coerceIn(0.80f, 1.60f)
        knockLookTimer = knockHesitationTimer + 0.45f
        lastKnockDirectionSign = dirSign
        return false
    }

    /**
     * Checks if a tap hit the floating mid-air luminous bubble offered during OFFER_LIGHT_SPECK.
     */
    fun tryTapOfferedBubble(tapPos: Offset, hitRadiusPx: Float): Boolean {
        val bubble = offeredBubblePos ?: return false
        if (activeBidKind != InitiativeBidKind.OFFER_LIGHT_SPECK || bidPhase != BidPhase.OFFERING_WAITING) {
            return false
        }
        val dist = hypot(tapPos.x - bubble.x, tapPos.y - bubble.y)
        if (dist > hitRadiusPx) return false

        // Burst the floating bubble into gentle luminous sparks
        for (i in 0 until 14) {
            val angle = (i.toFloat() / 14f) * (2f * PI.toFloat()) + Random.nextFloat() * 0.35f
            val speed = 42f + Random.nextFloat() * 92f
            bubblePopSparks.add(
                BubblePopSpark(
                    x = bubble.x,
                    y = bubble.y,
                    vx = cos(angle) * speed,
                    vy = sin(angle) * speed - 22f,
                    life = 0.55f + Random.nextFloat() * 0.40f,
                    maxLife = 0.95f,
                    radius = 2.8f + Random.nextFloat() * 3.4f
                )
            )
        }
        offeredBubblePos = null
        bidPhase = BidPhase.ACCEPTED_JOY
        bidPhaseTimer = 1.35f
        idleUnattendedSec = 0f
        return true
    }

    fun tryAcceptPetBid(): Boolean {
        if (activeBidKind == InitiativeBidKind.NUDGE_FOR_PET &&
            (bidPhase == BidPhase.OFFERING_WAITING || bidPhase == BidPhase.APPROACHING)
        ) {
            bidPhase = BidPhase.ACCEPTED_JOY
            bidPhaseTimer = 1.25f
            idleUnattendedSec = 0f
            return true
        }
        return false
    }

    fun tryAcceptTrailBid(): Boolean {
        if (activeBidKind == InitiativeBidKind.INVITE_TRAIL_PLAY &&
            (bidPhase == BidPhase.OFFERING_WAITING || bidPhase == BidPhase.APPROACHING)
        ) {
            bidPhase = BidPhase.ACCEPTED_JOY
            bidPhaseTimer = 1.10f
            idleUnattendedSec = 0f
            return true
        }
        return false
    }

    fun update(
        dt: Float,
        timeSec: Float,
        width: Float,
        height: Float,
        radius: Float,
        floorY: Float,
        creaturePos: Offset,
        timePhase: TimeOfDayPhase,
        isCharging: Boolean,
        lampActive: Boolean,
        isMusicActive: Boolean,
        isRainOrMistActive: Boolean,
        startupAbsenceMinutes: Long,
        currentActivity: HabitatActivity,
        hasPlacedTreat: Boolean,
        userTouching: Boolean,
        isPettingOrHugging: Boolean,
        favoriteNook: FavoriteNookProfile,
        innerLife: InnerLifeRuntimeState
    ): InnerLifeFrameEffect {
        var overrideTargetPos: Offset? = null
        var overrideStiffness: Float? = null
        var gazeOverride: Offset? = null
        var extraTiltDeg = 0f
        var extraScaleX = 1f
        var extraScaleY = 1f
        var extraOffsetY = 0f
        var glassScaleBoost = 1f
        var shyGlanceOffsetX = 0f
        var forceDoubleBlink = false
        var warmMeltBonus = 0f
        var cozyCurlOverride = false
        var readyKnockBeckonPos: Offset? = null
        var emitSoftTapHaptic = false
        var emitBubbleChime = false
        var triggeredBid: InitiativeBidKind? = null
        var resolvedBid: Pair<InitiativeBidKind, Boolean>? = null
        var ambientQuirkSignal: Pair<QuirkKind, Float>? = null

        val activeQuirks = innerLife.quirks.activeQuirks
        val quietGuardActive = lampActive || isCharging ||
            timePhase == TimeOfDayPhase.NIGHT ||
            currentActivity == HabitatActivity.CORNER_REST ||
            hasPlacedTreat

        // Update transient particles & ripples
        val rIter = bidNudgeRipples.iterator()
        while (rIter.hasNext()) {
            val r = rIter.next()
            r.ageSec += dt
            if (r.ageSec >= r.maxAgeSec) rIter.remove()
        }
        val eIter = edgeTapRipples.iterator()
        while (eIter.hasNext()) {
            val r = eIter.next()
            r.ageSec += dt
            if (r.ageSec >= r.maxAgeSec) eIter.remove()
        }
        val bIter = bubblePopSparks.iterator()
        while (bIter.hasNext()) {
            val s = bIter.next()
            s.life -= dt
            if (s.life <= 0f) {
                bIter.remove()
            } else {
                s.x += s.vx * dt
                s.y += s.vy * dt
                s.vx *= (1f - 2.2f * dt).coerceAtLeast(0.8f)
                s.vy *= (1f - 2.0f * dt).coerceAtLeast(0.8f)
            }
        }

        // 1. Immediate direct-touch shy tuck -> warm melt
        if (userTouching) {
            idleUnattendedSec = 0f
            activeTouchDurationSec += dt
            if (shyTuckTimer > 0f) {
                shyTuckTimer = (shyTuckTimer - dt).coerceAtLeast(0f)
                val p = (shyTuckTimer / 0.42f).coerceIn(0f, 1f)
                val tuckWave = sin(p * PI.toFloat())
                extraScaleX *= (1f - tuckWave * 0.065f)
                extraScaleY *= (1f - tuckWave * 0.045f)
                shyGlanceOffsetX = shyGlanceSign * tuckWave * 0.52f
                extraTiltDeg += shyGlanceSign * tuckWave * 5.5f
            } else if (isPettingOrHugging && activeTouchDurationSec > 0.55f) {
                val posture = innerLife.mood.posture
                warmMeltBonus = when (posture) {
                    SocialPosture.SEEKING_ATTENTION -> 0.14f
                    SocialPosture.SHY_WAIT, SocialPosture.SOFT_SULK -> {
                        shyMeltedIntoWarmth = true
                        0.12f
                    }
                    SocialPosture.OPEN_WARM -> 0.06f
                    SocialPosture.SELF_ABSORBED -> 0.02f
                }
            }
        } else {
            shyTuckTimer = (shyTuckTimer - dt * 2.2f).coerceAtLeast(0f)
            idleUnattendedSec += dt
        }

        // 2. Knock hesitation countdown (immediate gaze + head tilt, delayed glide)
        val knockPt = pendingKnockPos
        if (knockPt != null && knockHesitationTimer > 0f) {
            knockHesitationTimer = (knockHesitationTimer - dt).coerceAtLeast(0f)
            gazeOverride = knockPt
            extraTiltDeg += if (knockPt.x >= creaturePos.x) 9.5f else -9.5f
            if (knockHesitationTimer <= 0f) {
                readyKnockBeckonPos = knockPt
                pendingKnockPos = null
            }
        } else if (knockLookTimer > 0f) {
            knockLookTimer = (knockLookTimer - dt).coerceAtLeast(0f)
        }

        // 3. Memory echo callback on arrival (plays once per nonce)
        if (innerLife.memoryEchoNonce != 0L &&
            innerLife.memoryEchoNonce != lastHandledEchoNonce &&
            innerLife.memoryEchoCue != MemoryEchoCue.NONE
        ) {
            lastHandledEchoNonce = innerLife.memoryEchoNonce
            activeMemoryEcho = innerLife.memoryEchoCue
            memoryEchoTimer = 3.4f
        }
        if (memoryEchoTimer > 0f && !userTouching && pendingKnockPos == null && bidPhase == BidPhase.IDLE) {
            memoryEchoTimer = (memoryEchoTimer - dt).coerceAtLeast(0f)
            when (activeMemoryEcho) {
                MemoryEchoCue.GLANCE_LAMP_SPOT -> {
                    gazeOverride = Offset(width * 0.30f, height * 0.62f)
                    extraTiltDeg += -6.5f
                }
                MemoryEchoCue.LOOK_AT_SKY_RAIN -> {
                    gazeOverride = Offset(width * 0.56f, height * 0.12f)
                    extraTiltDeg += 5.5f
                }
                MemoryEchoCue.DRIFT_TO_NOOK -> {
                    val safeNook = favoriteNook.clamped()
                    gazeOverride = Offset(width * safeNook.normX, height * safeNook.normY)
                    if (favoriteNook.hasLearnedSpot() && !quietGuardActive && width > 1f && height > 1f) {
                        overrideTargetPos = Offset(
                            (width * safeNook.normX).safeCoerceIn(radius * 1.15f, width - radius * 1.15f),
                            (height * safeNook.normY).safeCoerceIn(height * 0.28f, floorY - radius * 0.16f)
                        )
                        overrideStiffness = 8.5f
                    }
                }
                MemoryEchoCue.LINGER_BEFORE_APPROACH -> {
                    if (memoryEchoTimer in 1.6f..2.3f) forceDoubleBlink = true
                }
                MemoryEchoCue.NONE -> Unit
            }
            if (memoryEchoTimer <= 0f) {
                activeMemoryEcho = MemoryEchoCue.NONE
            }
        }

        // 4. Unprompted initiative bids (strictly guarded during lamp / charging / night / rest / idle pause)
        if (quietGuardActive && activeBidKind.isActiveBid() && bidPhase != BidPhase.IDLE && bidPhase != BidPhase.ACCEPTED_JOY) {
            // Gracefully withdraw any active bid if user turns on lamp, plugs in charger, or night falls
            activeBidKind = InitiativeBidKind.NONE
            bidPhase = BidPhase.IDLE
            offeredBubblePos = null
        }

        if (bidPhase == BidPhase.IDLE) {
            if (!quietGuardActive &&
                !userTouching &&
                pendingKnockPos == null &&
                activeQuirkRitual == null &&
                innerLife.canIssueActiveBid() &&
                idleUnattendedSec >= nextBidWaitSec &&
                width > 1f && height > 1f
            ) {
                val chosen = chooseActiveBid(innerLife)
                if (chosen.isActiveBid()) {
                    activeBidKind = chosen
                    bidPhase = BidPhase.APPROACHING
                    bidPhaseTimer = if (chosen == InitiativeBidKind.INVITE_TRAIL_PLAY) 2.2f else 1.55f
                    bidTargetPos = Offset(
                        (width * (0.44f + (Random.nextFloat() - 0.5f) * 0.18f)).safeCoerceIn(radius * 1.2f, width - radius * 1.2f),
                        (height * (0.44f + (Random.nextFloat() - 0.5f) * 0.10f)).safeCoerceIn(height * 0.28f, floorY - radius * 0.45f)
                    )
                    offeredBubblePos = null
                    nextBidWaitSec = 26f + Random.nextFloat() * 14f
                    triggeredBid = chosen
                } else {
                    // Quiet presence: gentle nudge closer without asking for attention or triggering BID_MISSED
                    nextBidWaitSec = 22f + Random.nextFloat() * 12f
                }
            }
        } else {
            bidPhaseTimer = (bidPhaseTimer - dt).coerceAtLeast(0f)
            when (bidPhase) {
                BidPhase.APPROACHING -> {
                    when (activeBidKind) {
                        InitiativeBidKind.NUDGE_FOR_PET -> {
                            overrideTargetPos = bidTargetPos
                            overrideStiffness = 13.5f
                            glassScaleBoost = maxOf(glassScaleBoost, 1.07f)
                            extraTiltDeg += if (bidTargetPos.x < width * 0.5f) 8f else -8f
                            if (bidPhaseTimer <= 0f) {
                                bidPhase = BidPhase.OFFERING_WAITING
                                bidPhaseTimer = 8.8f
                                bidNudgeRipples.add(
                                    BidNudgeRipple(
                                        center = creaturePos,
                                        maxRadiusPx = radius * 1.65f
                                    )
                                )
                                emitSoftTapHaptic = true
                            }
                        }
                        InitiativeBidKind.OFFER_LIGHT_SPECK -> {
                            overrideTargetPos = bidTargetPos
                            overrideStiffness = 13.5f
                            val side = if (bidTargetPos.x < width * 0.5f) 1f else -1f
                            // Floating mid-air anchor clearly above the floor (never confused with floor keepsake!)
                            offeredBubbleAnchor = Offset(
                                (bidTargetPos.x + side * radius * 1.22f).safeCoerceIn(radius * 0.9f, width - radius * 0.9f),
                                (bidTargetPos.y - radius * 0.34f).safeCoerceIn(height * 0.22f, floorY - radius * 0.78f)
                            )
                            offeredBubbleAgeSec = 0f
                            if (bidPhaseTimer <= 0f) {
                                bidPhase = BidPhase.OFFERING_WAITING
                                bidPhaseTimer = 9.4f
                                offeredBubbleAgeSec = 0.016f
                                offeredBubblePos = offeredBubbleAnchor
                                emitBubbleChime = true
                            }
                        }
                        InitiativeBidKind.INVITE_TRAIL_PLAY -> {
                            // Cheerful mini figure-8 dance before pausing to invite finger trail
                            val danceP = 1f - (bidPhaseTimer / 2.2f).coerceIn(0f, 1f)
                            val theta = danceP * (2f * PI.toFloat())
                            val loopX = bidTargetPos.x + sin(theta) * radius * 0.85f
                            val loopY = bidTargetPos.y + sin(theta * 2f) * radius * 0.36f
                            overrideTargetPos = Offset(
                                loopX.safeCoerceIn(radius * 1.1f, width - radius * 1.1f),
                                loopY.safeCoerceIn(height * 0.24f, floorY - radius * 0.35f)
                            )
                            overrideStiffness = 22f
                            extraTiltDeg += cos(theta) * 11f
                            if (bidPhaseTimer <= 0f) {
                                bidPhase = BidPhase.OFFERING_WAITING
                                bidPhaseTimer = 8.4f
                            }
                        }
                        else -> {
                            bidPhase = BidPhase.IDLE
                            activeBidKind = InitiativeBidKind.NONE
                        }
                    }
                }

                BidPhase.OFFERING_WAITING -> {
                    when (activeBidKind) {
                        InitiativeBidKind.NUDGE_FOR_PET -> {
                            overrideTargetPos = bidTargetPos
                            overrideStiffness = 11f
                            glassScaleBoost = maxOf(glassScaleBoost, 1.095f)
                            extraTiltDeg += sin(timeSec * 1.4f) * 4.5f + 6.5f
                            gazeOverride = creaturePos // warm eye contact through glass
                        }
                        InitiativeBidKind.OFFER_LIGHT_SPECK -> {
                            offeredBubbleAgeSec += dt
                            overrideTargetPos = bidTargetPos
                            overrideStiffness = 11f
                            val floatX = offeredBubbleAnchor.x + sin(timeSec * 1.85f) * (radius * 0.11f)
                            val floatY = offeredBubbleAnchor.y + cos(timeSec * 2.3f) * (radius * 0.14f)
                            offeredBubblePos = Offset(floatX, floatY)
                            // Glance gently between the floating bubble and the user
                            gazeOverride = if (sin(timeSec * 1.1f) > 0f) offeredBubblePos else creaturePos
                            extraTiltDeg += if (floatX >= creaturePos.x) 7.5f else -7.5f
                        }
                        InitiativeBidKind.INVITE_TRAIL_PLAY -> {
                            overrideTargetPos = bidTargetPos
                            overrideStiffness = 12f
                            val hop = abs(sin(timeSec * 3.8f)) * radius * 0.08f
                            extraOffsetY -= hop
                            extraTiltDeg += sin(timeSec * 2.4f) * 8.5f
                            gazeOverride = creaturePos
                        }
                        else -> Unit
                    }

                    if (bidPhaseTimer <= 0f) {
                        // Gracefully fade out & notify missed bid (guarded to max 1 reserve bump/session)
                        val missedKind = activeBidKind
                        offeredBubblePos = null
                        bidPhase = BidPhase.FADING_AWAY
                        bidPhaseTimer = 1.6f
                        resolvedBid = missedKind to false
                    }
                }

                BidPhase.ACCEPTED_JOY -> {
                    val hopWave = sin(((1.35f - bidPhaseTimer) / 1.35f).coerceIn(0f, 1f) * PI.toFloat() * 2f)
                    extraOffsetY -= abs(hopWave) * radius * 0.18f
                    extraScaleX *= (1f + hopWave * 0.055f)
                    extraScaleY *= (1f - hopWave * 0.045f)
                    extraTiltDeg += hopWave * 9f
                    if (bidPhaseTimer <= 0f) {
                        val doneKind = activeBidKind
                        activeBidKind = InitiativeBidKind.NONE
                        bidPhase = BidPhase.IDLE
                        resolvedBid = doneKind to true
                    }
                }

                BidPhase.FADING_AWAY -> {
                    // Subtle bashful glance down as Lumi drifts back
                    gazeOverride = Offset(creaturePos.x, floorY + radius * 0.45f)
                    extraTiltDeg += -5f
                    if (bidPhaseTimer <= 0f) {
                        activeBidKind = InitiativeBidKind.NONE
                        bidPhase = BidPhase.IDLE
                    }
                }

                BidPhase.IDLE -> Unit
            }
        }

        // 5. Emergent personal quirk signals & lived rituals
        // 5a. Music Afterbeat tracking & AFTERBEAT_SWAY quirk signal
        if (isMusicActive) {
            musicActiveSec += dt
            if (musicActiveSec >= 18f) {
                musicActiveSec = 0f
                ambientQuirkSignal = QuirkKind.AFTERBEAT_SWAY to 0.045f
            }
        } else {
            if (prevMusicActive && QuirkKind.AFTERBEAT_SWAY in activeQuirks) {
                afterbeatSwayTimer = 42f
            }
            musicActiveSec = 0f
        }
        prevMusicActive = isMusicActive

        if (afterbeatSwayTimer > 0f && !isMusicActive && !userTouching) {
            afterbeatSwayTimer = (afterbeatSwayTimer - dt).coerceAtLeast(0f)
            val fade = (afterbeatSwayTimer / 42f).coerceIn(0f, 1f)
            extraTiltDeg += sin(timeSec * 2.8f) * 5.2f * fade
            extraOffsetY -= abs(sin(timeSec * 2.8f)) * radius * 0.032f * fade
        }

        // 5b. Rain, night moon, and quiet idle ambient signals
        if (isRainOrMistActive && !userTouching) {
            rainObserveSec += dt
            if (rainObserveSec >= 24f) {
                rainObserveSec = 0f
                ambientQuirkSignal = ambientQuirkSignal ?: (QuirkKind.RAIN_COUNTER to 0.045f)
            }
        }
        if (timePhase == TimeOfDayPhase.NIGHT && !userTouching) {
            nightMoonSec += dt
            if (nightMoonSec >= 24f) {
                nightMoonSec = 0f
                ambientQuirkSignal = ambientQuirkSignal ?: (QuirkKind.MOON_GAZER to 0.045f)
            }
        }
        if (idleUnattendedSec > 18f && !isMusicActive && !lampActive && !isCharging) {
            quietEdgeSec += dt
            if (quietEdgeSec >= 28f) {
                quietEdgeSec = 0f
                ambientQuirkSignal = ambientQuirkSignal ?: (QuirkKind.EDGE_TAPPER to 0.04f)
            }
        }

        // 5c. NOOK_HOP quirk: little joyful settle hop when arriving at learned favorite nook
        if (favoriteNook.hasLearnedSpot() && width > 1f && height > 1f) {
            val safeNook = favoriteNook.clamped()
            val nookDist = hypot(creaturePos.x - width * safeNook.normX, creaturePos.y - height * safeNook.normY)
            val isNearNook = nookDist < radius * 0.55f
            if (isNearNook && !wasNearNook && !userTouching) {
                if (QuirkKind.NOOK_HOP in activeQuirks) {
                    nookHopTimer = 0.55f
                }
                ambientQuirkSignal = ambientQuirkSignal ?: (QuirkKind.NOOK_HOP to 0.04f)
            }
            wasNearNook = isNearNook
        }
        if (nookHopTimer > 0f) {
            nookHopTimer = (nookHopTimer - dt).coerceAtLeast(0f)
            val hp = 1f - (nookHopTimer / 0.55f).coerceIn(0f, 1f)
            val hopArc = sin(hp * PI.toFloat())
            extraOffsetY -= hopArc * radius * 0.22f
            extraScaleX *= (1f - hopArc * 0.05f)
            extraScaleY *= (1f + hopArc * 0.07f)
        }

        // 5d. SHY_THRESHOLD quirk: gentle double-blink pause on reunion after absence
        if (!hasEvaluatedReunionQuirk) {
            hasEvaluatedReunionQuirk = true
            if (startupAbsenceMinutes >= 20L && QuirkKind.SHY_THRESHOLD in activeQuirks) {
                shyThresholdBlinkTimer = 2.4f
            }
        }
        if (shyThresholdBlinkTimer > 0f && !userTouching) {
            shyThresholdBlinkTimer = (shyThresholdBlinkTimer - dt).coerceAtLeast(0f)
            if (shyThresholdBlinkTimer in 1.2f..1.85f) {
                forceDoubleBlink = true
            }
        }

        // 5e. Periodic active quirk rituals (MOON_GAZER, RAIN_COUNTER, LANTERN_KEEPER, EDGE_TAPPER)
        if (activeQuirkRitual == null) {
            if (activeQuirks.isNotEmpty() &&
                !userTouching &&
                bidPhase == BidPhase.IDLE &&
                pendingKnockPos == null &&
                !isCharging &&
                !lampActive &&
                !hasPlacedTreat &&
                currentActivity == HabitatActivity.WANDER_DRIFT
            ) {
                quirkCooldownSec -= dt
                if (quirkCooldownSec <= 0f) {
                    val eligible = activeQuirks.filter { q ->
                        when (q) {
                            QuirkKind.MOON_GAZER -> timePhase == TimeOfDayPhase.NIGHT
                            QuirkKind.RAIN_COUNTER -> isRainOrMistActive
                            QuirkKind.LANTERN_KEEPER -> timePhase == TimeOfDayPhase.NIGHT || timePhase == TimeOfDayPhase.DUSK
                            QuirkKind.EDGE_TAPPER -> true
                            else -> false
                        }
                    }
                    if (eligible.isNotEmpty()) {
                        val picked = eligible.random()
                        activeQuirkRitual = picked
                        quirkRitualElapsed = 0f
                        quirkRitualDuration = when (picked) {
                            QuirkKind.MOON_GAZER -> 4.6f
                            QuirkKind.RAIN_COUNTER -> 4.2f
                            QuirkKind.LANTERN_KEEPER -> 5.2f
                            QuirkKind.EDGE_TAPPER -> 4.4f
                            else -> 3.5f
                        }
                        edgeTapStep = 0
                    }
                    quirkCooldownSec = 24f + Random.nextFloat() * 16f
                }
            }
        } else {
            quirkRitualElapsed += dt
            val p = (quirkRitualElapsed / quirkRitualDuration.coerceAtLeast(1f)).coerceIn(0f, 1f)
            when (activeQuirkRitual) {
                QuirkKind.MOON_GAZER -> {
                    val moonPos = Offset(width * 0.81f, height * 0.21f)
                    val theta = p * (2f * PI.toFloat())
                    overrideTargetPos = Offset(
                        (width * 0.56f + cos(theta) * radius * 0.58f).safeCoerceIn(radius * 1.15f, width - radius * 1.15f),
                        (height * 0.36f + sin(theta) * radius * 0.34f).safeCoerceIn(height * 0.24f, floorY - radius * 0.35f)
                    )
                    overrideStiffness = 11.5f
                    gazeOverride = moonPos
                    extraTiltDeg += sin(theta) * 7.5f
                }
                QuirkKind.RAIN_COUNTER -> {
                    val dropY = height * (0.14f + p * 0.56f)
                    val dropX = width * 0.62f
                    gazeOverride = Offset(dropX, dropY)
                    extraTiltDeg += if (p > 0.72f) 11f else 4f
                }
                QuirkKind.LANTERN_KEEPER -> {
                    val lampSpot = Offset(width * 0.32f, height * 0.62f)
                    overrideTargetPos = Offset(
                        (lampSpot.x + radius * 0.75f).safeCoerceIn(radius * 1.15f, width - radius * 1.15f),
                        (lampSpot.y).safeCoerceIn(height * 0.40f, floorY - radius * 0.16f)
                    )
                    overrideStiffness = 10f
                    gazeOverride = lampSpot
                    cozyCurlOverride = p in 0.30f..0.85f
                    extraTiltDeg += -5.5f
                }
                QuirkKind.EDGE_TAPPER -> {
                    val tapX = (radius * 1.08f).coerceAtMost(width * 0.32f)
                    val tapY = height * 0.46f
                    overrideTargetPos = Offset(tapX, tapY)
                    overrideStiffness = 13f
                    gazeOverride = Offset(0f, tapY)
                    if (edgeTapStep == 0 && p >= 0.42f) {
                        edgeTapStep = 1
                        edgeTapRipples.add(EdgeTapRipple(center = Offset(tapX - radius * 0.72f, tapY), maxRadiusPx = radius * 0.78f))
                        emitSoftTapHaptic = true
                    } else if (edgeTapStep == 1 && p >= 0.62f) {
                        edgeTapStep = 2
                        edgeTapRipples.add(EdgeTapRipple(center = Offset(tapX - radius * 0.72f, tapY), maxRadiusPx = radius * 0.88f))
                        emitSoftTapHaptic = true
                    }
                    extraTiltDeg += -7.5f
                }
                else -> Unit
            }
            if (quirkRitualElapsed >= quirkRitualDuration) {
                activeQuirkRitual = null
                quirkRitualElapsed = 0f
            }
        }

        return InnerLifeFrameEffect(
            overrideTargetPos = overrideTargetPos,
            overrideStiffness = overrideStiffness,
            gazeOverride = gazeOverride,
            extraTiltDeg = extraTiltDeg,
            extraScaleX = extraScaleX,
            extraScaleY = extraScaleY,
            extraOffsetY = extraOffsetY,
            glassScaleBoost = glassScaleBoost,
            shyGlanceOffsetX = shyGlanceOffsetX,
            forceDoubleBlink = forceDoubleBlink,
            warmMeltBonus = warmMeltBonus,
            cozyCurlOverride = cozyCurlOverride,
            readyKnockBeckonPos = readyKnockBeckonPos,
            emitSoftTapHaptic = emitSoftTapHaptic,
            emitBubbleChime = emitBubbleChime,
            triggeredBid = triggeredBid,
            resolvedBid = resolvedBid,
            ambientQuirkSignal = ambientQuirkSignal
        )
    }

    private fun chooseActiveBid(innerLife: InnerLifeRuntimeState): InitiativeBidKind {
        if (innerLife.suggestedBid.isActiveBid()) {
            return innerLife.suggestedBid
        }
        val m = innerLife.mood
        return when {
            m.posture == SocialPosture.SEEKING_ATTENTION || m.clinginess >= 0.62f ->
                InitiativeBidKind.NUDGE_FOR_PET
            m.playfulness >= 0.58f && m.reserve < 0.45f ->
                if (Random.nextBoolean()) InitiativeBidKind.INVITE_TRAIL_PLAY else InitiativeBidKind.OFFER_LIGHT_SPECK
            m.reserve >= 0.48f ->
                InitiativeBidKind.OFFER_LIGHT_SPECK
            Random.nextFloat() < 0.50f ->
                InitiativeBidKind.OFFER_LIGHT_SPECK
            else -> InitiativeBidKind.NUDGE_FOR_PET
        }
    }
}

/**
 * Renders the mid-air floating translucent luminous bubble for OFFER_LIGHT_SPECK.
 * Visually unmistakable from floor-resting faceted crystal keepsakes: round, airy, hovering,
 * with a pearlescent core and subtle shimmering dual rim.
 */
fun DrawScope.drawOfferedLightBubble(
    engine: InnerLifeMotionEngine,
    auraColor: AuraColor,
    timeSec: Float,
    ambientDarkness: Float,
    mannerCalmFactor: Float
) {
    if (size.width <= 1f || size.height <= 1f) return
    val quietScale = (1f - mannerCalmFactor * 0.25f) * (1f - ambientDarkness * 0.16f)

    // 1. Nudge ripples (gentle beckoning ring during NUDGE_FOR_PET)
    engine.bidNudgeRipples.forEach { r ->
        val p = (r.ageSec / r.maxAgeSec).coerceIn(0f, 1f)
        val eased = 1f - (1f - p) * (1f - p)
        val alpha = (1f - p) * (1f - p) * 0.34f * quietScale
        drawCircle(
            color = auraColor.haloGlow.copy(alpha = alpha),
            radius = (r.maxRadiusPx * (0.35f + eased * 0.65f)).coerceAtLeast(1f),
            center = r.center,
            style = Stroke(width = (2.0f * (1f - p * 0.5f)) * density)
        )
    }

    // 2. Edge-tapper quirk tiny double ripples near glass bezel
    engine.edgeTapRipples.forEach { r ->
        val p = (r.ageSec / r.maxAgeSec).coerceIn(0f, 1f)
        val eased = 1f - (1f - p) * (1f - p)
        val alpha = (1f - p) * (1f - p) * 0.38f * quietScale
        drawCircle(
            color = Color.White.copy(alpha = alpha * 0.85f),
            radius = (r.maxRadiusPx * (0.14f + eased * 0.86f)).coerceAtLeast(1f),
            center = r.center,
            style = Stroke(width = (1.6f * (1f - p * 0.45f)) * density)
        )
    }

    // 3. Floating luminous bubble (mid-air, round, pearlescent)
    val bubble = engine.offeredBubblePos
    if (bubble != null && engine.activeBidKind == InitiativeBidKind.OFFER_LIGHT_SPECK) {
        val fadeIn = (engine.offeredBubbleAgeSec / 0.45f).coerceIn(0f, 1f)
        val pulse = 0.92f + 0.08f * sin(timeSec * 3.4f)
        val baseR = 16.5f * density * pulse * fadeIn
        if (fadeIn > 0.01f && baseR > 0.5f) {
            val tint = lerp(auraColor.haloGlow, Color(0xFFFFF4D6), 0.35f)
            val haloR = (baseR * 2.45f).coerceAtLeast(1f)
            val sphereGradR = (baseR * 1.15f).coerceAtLeast(1f)

            // Outer airy halo
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        tint.copy(alpha = 0.34f * fadeIn * quietScale),
                        auraColor.bodyEdge.copy(alpha = 0.14f * fadeIn * quietScale),
                        Color.Transparent
                    ),
                    center = bubble,
                    radius = haloR
                ),
                radius = haloR,
                center = bubble
            )

            // Translucent floating bubble sphere
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.92f * fadeIn * quietScale),
                        tint.copy(alpha = 0.52f * fadeIn * quietScale),
                        auraColor.bodyEdge.copy(alpha = 0.24f * fadeIn * quietScale)
                    ),
                    center = Offset(bubble.x - baseR * 0.26f, bubble.y - baseR * 0.26f),
                    radius = sphereGradR
                ),
                radius = baseR,
                center = bubble
            )

            // Delicate iridescent bubble rim
            drawCircle(
                color = Color.White.copy(alpha = 0.58f * fadeIn * quietScale),
                radius = baseR * 0.96f,
                center = bubble,
                style = Stroke(width = 1.15f * density)
            )

            // Tiny crescent specular catchlight
            drawCircle(
                color = Color.White.copy(alpha = 0.85f * fadeIn * quietScale),
                radius = baseR * 0.22f,
                center = Offset(bubble.x - baseR * 0.32f, bubble.y - baseR * 0.32f)
            )
        }
    }

    // 4. Pop sparkles when the user taps the offered bubble
    engine.bubblePopSparks.forEach { s ->
        val ratio = (s.life / s.maxLife).coerceIn(0f, 1f)
        val alpha = ratio * ratio * 0.92f * quietScale
        val sparkR = (s.radius * density * 2.2f).coerceAtLeast(1f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = alpha),
                    auraColor.haloGlow.copy(alpha = alpha * 0.55f),
                    Color.Transparent
                ),
                center = Offset(s.x, s.y),
                radius = sparkR
            ),
            radius = sparkR,
            center = Offset(s.x, s.y)
        )
    }
}

internal fun Float.safeCoerceIn(minVal: Float, maxVal: Float): Float =
    if (minVal <= maxVal) coerceIn(minVal, maxVal) else (minVal + maxVal) * 0.5f
