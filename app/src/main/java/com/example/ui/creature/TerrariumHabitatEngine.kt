package com.example.ui.creature

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import com.example.data.AuraColor
import com.example.data.FavoriteNookProfile
import com.example.data.HabitatActivity
import com.example.data.IncenseOfLightState
import com.example.data.IncensePhase
import com.example.data.LivingHabitProfile
import com.example.data.TimeOfDayPhase
import com.example.data.TreatItem
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

const val HOLD_CHARGE_DURATION_SEC = 0.65f
const val HOLD_CHARGE_VISUAL_DELAY_SEC = 0.19f
const val OFFSCREEN_RETURN_PAUSE_SEC = 0.24f
const val OFFSCREEN_RETURN_GLIDE_SEC = 1.00f
const val OFFSCREEN_RETURN_TOTAL_SEC = OFFSCREEN_RETURN_PAUSE_SEC + OFFSCREEN_RETURN_GLIDE_SEC
private const val INCENSE_DIR_X = 0.23345f // sin(13.5 deg) toward upper-right
private const val INCENSE_DIR_Y = -0.97237f // -cos(13.5 deg)

data class HoldChargeState(
    var active: Boolean = false,
    var startPos: Offset = Offset.Zero,
    var currentPos: Offset = Offset.Zero,
    var elapsedSec: Float = 0f,
    var latched: Boolean = false
) {
    val progress: Float
        get() = (elapsedSec / HOLD_CHARGE_DURATION_SEC).coerceIn(0f, 1f)

    fun reset() {
        active = false
        elapsedSec = 0f
        latched = false
    }
}

data class PlacedTerrariumTreat(
    var x: Float,
    var y: Float,
    var vy: Float,
    val floorY: Float,
    val treat: TreatItem,
    var ageSec: Float = 0f,
    val maxAgeSec: Float = 30f,
    val inspectDurationSec: Float,
    var inspectElapsedSec: Float = 0f,
    val willEat: Boolean,
    var approaching: Boolean = false,
    var landed: Boolean = false,
    var ignored: Boolean = false
)

data class ChargingPortSpark(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var life: Float,
    val maxLife: Float,
    val radius: Float,
    val phase: Float
)

data class FingerLightTrailDot(
    var x: Float,
    var y: Float,
    var life: Float,
    val maxLife: Float,
    val radius: Float,
    val color: Color
)

data class HabitatTargetPose(
    val targetX: Float,
    val targetY: Float,
    val gazeTarget: Offset?,
    val extraTiltDeg: Float,
    val cozyCurl: Boolean,
    val sleepyEyes: Boolean,
    val followSpeedStiffness: Float,
    val moteCaughtEvent: Offset? = null,
    val treatConsumedEvent: PlacedTerrariumTreat? = null,
    val emitLampWatercolor: Boolean = false,
    val glassScaleBoost: Float = 1f,
    val emitGlassPeekBreathNorm: Offset? = null
)

/**
 * Autonomous 6-state Digital Terrarium habitat controller.
 * Keeps Lumi roaming, chasing motes, curling in corners, inspecting dropped treats,
 * sipping light from the charging port, or resting quietly beside the warm lamp.
 */
class TerrariumHabitatState {
    var initialized: Boolean = false
    var activity: HabitatActivity = HabitatActivity.WANDER_DRIFT
    var activityTimer: Float = 0f
    var roamTargetNorm: Offset = Offset(0.5f, 0.48f)
    var cornerSide: Float = -1f // -1f = lower-left, 1f = lower-right (kept clear of bottom-right dot)
    var freeMotePos: Offset = Offset.Zero
    var freeMoteTarget: Offset = Offset.Zero
    var freeMoteActive: Boolean = false
    var freeMotePauseTimer: Float = 0f
    var lampWashTimer: Float = 0f
    var lampActiveIntensity: Float = 0f
    var wakeStretchTimer: Float = 0f
    var startupObserveTimer: Float = 0f
    var offscreenReturnTimer: Float = 0f
    var offscreenReturnEdge: Float = -1f // -1f = left glass edge, 1f = right glass edge
    var offscreenReturnOrigin: Offset = Offset.Zero
    var offscreenReturnDestination: Offset = Offset.Zero
    var offscreenReturnJustArrived: Boolean = false

    // Step 5: Living traces, favorite nook ring, sleepy wake-up, knock beckon, wipe peephole & glass peek
    var nookFloorTracePos: Offset? = null
    var nookFloorTraceTimer: Float = 0f
    var sleepyWakeUpTimer: Float = 0f
    var beckonTargetPos: Offset? = null
    var beckonTimer: Float = 0f
    var wipePeekTargetNorm: Offset? = null
    var wipePeekTimer: Float = 0f
    private var glassPeekElapsed: Float = 0f
    private var glassPeekDuration: Float = 4.8f
    private var glassPeekBreathEmitted: Boolean = false
    private var shadowPlayElapsed: Float = 0f
    private var shadowPlayDuration: Float = 4.2f

    var placedTreat: PlacedTerrariumTreat? = null
    val chargingSparks = mutableListOf<ChargingPortSpark>()
    val fingerTrail = mutableListOf<FingerLightTrailDot>()
    private var chargingSparkTimer: Float = 0f
    private var prevLampActive: Boolean = false

    fun incenseBasePosition(width: Float, height: Float, floorY: Float, density: Float): Offset =
        Offset(
            x = width * 0.42f,
            y = (floorY + 6f * density).coerceAtMost(height - 56f * density)
        )

    fun incenseFullHeight(height: Float, density: Float): Float =
        (height * 0.36f).coerceIn(210f * density, 320f * density)

    fun incenseFullTopPosition(
        width: Float,
        height: Float,
        floorY: Float,
        density: Float
    ): Offset {
        val base = incenseBasePosition(width, height, floorY, density)
        val fullH = incenseFullHeight(height, density)
        return Offset(
            x = base.x + fullH * INCENSE_DIR_X,
            y = base.y + fullH * INCENSE_DIR_Y
        )
    }

    fun incenseTipPosition(
        width: Float,
        height: Float,
        floorY: Float,
        density: Float,
        progress: Float
    ): Offset {
        val base = incenseBasePosition(width, height, floorY, density)
        val fullH = incenseFullHeight(height, density)
        val remaining = (1f - progress.coerceIn(0f, 1f)).coerceAtLeast(0.05f)
        return Offset(
            x = base.x + fullH * remaining * INCENSE_DIR_X,
            y = base.y + fullH * remaining * INCENSE_DIR_Y
        )
    }

    /**
     * Placed slightly right-front of the incense dish (between the dish and Lumi),
     * kept far from the left-side floor drop zone (normX = 0.14..0.34).
     */
    fun incenseKeepsakePosition(width: Float, height: Float, floorY: Float, density: Float): Offset {
        val base = incenseBasePosition(width, height, floorY, density)
        return Offset(
            x = (base.x + 42f * density).coerceAtMost(width * 0.63f),
            y = (base.y + 9f * density).coerceAtMost(height - 46f * density)
        )
    }

    fun lampAnchorPosition(width: Float, height: Float): Offset =
        Offset(width * 0.42f, height * 0.62f)

    fun chargingSipPosition(width: Float, height: Float, radius: Float): Offset =
        Offset(width * 0.50f, (height - radius * 1.48f).coerceIn(height * 0.66f, height * 0.84f))

    fun cornerRestPosition(width: Float, height: Float, radius: Float, floorY: Float): Offset {
        val normX = if (cornerSide < 0f) 0.27f else 0.70f
        val x = (width * normX).safeCoerceIn(radius * 1.15f, width - radius * 1.35f)
        val y = (floorY - radius * 0.20f).safeCoerceIn(height * 0.56f, height * 0.76f)
        return Offset(x, y)
    }

    fun initializeForAbsence(
        absenceMinutes: Long,
        timePhase: TimeOfDayPhase,
        isCharging: Boolean,
        batteryPercent: Int,
        width: Float,
        height: Float,
        radius: Float,
        floorY: Float,
        favoriteNook: FavoriteNookProfile = FavoriteNookProfile()
    ): Offset {
        initialized = true
        cornerSide = if (Random.nextFloat() < 0.62f) -1f else 1f
        offscreenReturnTimer = 0f
        offscreenReturnJustArrived = false
        nookFloorTracePos = null
        nookFloorTraceTimer = 0f
        sleepyWakeUpTimer = 0f
        val isLowBattery = !isCharging && batteryPercent < 20
        val safeNook = favoriteNook.clamped()

        // Priority 1 & 2: Charging sip & night/low-battery/long-absence corner rest always stay intact
        if (isCharging) {
            activity = HabitatActivity.CHARGING_SIP
            activityTimer = 14f
            return chargingSipPosition(width, height, radius)
        }
        if (timePhase == TimeOfDayPhase.NIGHT || isLowBattery || absenceMinutes >= 45L) {
            activity = HabitatActivity.CORNER_REST
            activityTimer = 20f + Random.nextFloat() * 14f
            return cornerRestPosition(width, height, radius, floorY)
        }

        // Learned favorite nook arrival vignette: fading floor warmth trace + optional sleepy wake-up stretch
        if (safeNook.hasLearnedSpot() && Random.nextFloat() < 0.30f) {
            val nookX = (width * safeNook.normX).safeCoerceIn(radius * 1.15f, width - radius * 1.25f)
            val nookY = (height * safeNook.normY).safeCoerceIn(height * 0.30f, floorY - radius * 0.16f)
            nookFloorTracePos = Offset(nookX, floorY)
            nookFloorTraceTimer = 4.6f
            if (absenceMinutes >= 8L && Random.nextFloat() < 0.62f) {
                sleepyWakeUpTimer = 2.0f
                wakeStretchTimer = 1.35f
            }
            activity = HabitatActivity.WANDER_DRIFT
            activityTimer = 7.5f + Random.nextFloat() * 5.0f
            roamTargetNorm = Offset(safeNook.normX, safeNook.normY)
            return Offset(nookX, nookY)
        }

        // Rare "off-screen room continuity" entrance (~1 in 5 opens, slightly higher after brief absence)
        val returnChance = if (absenceMinutes >= 3L) 0.24f else 0.18f
        if (Random.nextFloat() < returnChance) {
            offscreenReturnEdge = if (Random.nextBoolean()) -1f else 1f
            val startY = height * (0.34f + Random.nextFloat() * 0.22f)
            val startX = if (offscreenReturnEdge < 0f) -radius * 0.54f else width + radius * 0.54f
            val destNormX = if (offscreenReturnEdge < 0f) {
                0.35f + Random.nextFloat() * 0.13f
            } else {
                0.52f + Random.nextFloat() * 0.13f
            }
            val destNormY = (startY / height.coerceAtLeast(1f) + (0.47f - startY / height.coerceAtLeast(1f)) * 0.45f)
                .coerceIn(0.36f, 0.55f)
            offscreenReturnOrigin = Offset(startX, startY)
            offscreenReturnDestination = Offset(width * destNormX, height * destNormY)
            offscreenReturnTimer = OFFSCREEN_RETURN_TOTAL_SEC
            activity = HabitatActivity.WANDER_DRIFT
            activityTimer = 7.5f + Random.nextFloat() * 5.0f
            roamTargetNorm = Offset(destNormX, destNormY)
            return offscreenReturnOrigin
        }

        return when {
            absenceMinutes >= 10L -> {
                activity = HabitatActivity.CURIOUS_INSPECT
                startupObserveTimer = 2.6f
                activityTimer = 3.2f
                if (Random.nextFloat() < 0.45f) {
                    sleepyWakeUpTimer = 1.85f
                    wakeStretchTimer = 1.35f
                }
                val nx = if (Random.nextBoolean()) 0.36f else 0.64f
                val ny = 0.42f + Random.nextFloat() * 0.14f
                roamTargetNorm = Offset(nx, ny)
                Offset(width * nx, height * ny)
            }
            Random.nextFloat() < 0.46f -> {
                activity = HabitatActivity.CHASE_MOTE
                activityTimer = 9f + Random.nextFloat() * 7f
                freeMoteActive = true
                freeMotePos = Offset(width * (0.24f + Random.nextFloat() * 0.52f), height * (0.26f + Random.nextFloat() * 0.28f))
                freeMoteTarget = pickRandomMoteTarget(width, height)
                val startX = (freeMotePos.x + (if (Random.nextBoolean()) -1f else 1f) * radius * 1.25f)
                    .safeCoerceIn(radius * 1.1f, width - radius * 1.1f)
                val startY = (freeMotePos.y + radius * 0.45f)
                    .safeCoerceIn(height * 0.24f, floorY - radius * 0.2f)
                Offset(startX, startY)
            }
            else -> {
                activity = HabitatActivity.WANDER_DRIFT
                activityTimer = 7f + Random.nextFloat() * 6f
                roamTargetNorm = pickRandomWanderTarget(safeNook)
                val startX = width * (0.26f + Random.nextFloat() * 0.48f)
                val startY = height * (0.30f + Random.nextFloat() * 0.30f)
                Offset(startX, startY)
            }
        }
    }

    fun wakeFromRest() {
        if (activity == HabitatActivity.CORNER_REST ||
            activity == HabitatActivity.SHADOW_PLAY ||
            activity == HabitatActivity.GLASS_PEEK
        ) {
            activity = HabitatActivity.WANDER_DRIFT
            activityTimer = 9f + Random.nextFloat() * 5f
            wakeStretchTimer = 1.35f
            roamTargetNorm = Offset(0.50f + (Random.nextFloat() - 0.5f) * 0.24f, 0.46f + (Random.nextFloat() - 0.5f) * 0.12f)
        }
    }

    fun triggerKnockBeckon(
        pos: Offset,
        width: Float,
        height: Float,
        radius: Float,
        floorY: Float
    ) {
        if (activity == HabitatActivity.LAMP_COMPANION) return
        val safeX = pos.x.coerceIn(radius * 1.05f, (width - radius * 1.05f).coerceAtLeast(radius * 1.05f))
        val safeY = pos.y.coerceIn(height * 0.22f, (floorY - radius * 0.14f).coerceAtLeast(height * 0.24f))
        beckonTargetPos = Offset(safeX, safeY)
        beckonTimer = 4.2f
        wipePeekTimer = 0f
        offscreenReturnTimer = 0f
        freeMoteActive = false
        activity = HabitatActivity.WANDER_DRIFT
        activityTimer = 7.5f
        roamTargetNorm = Offset(
            (safeX / width.coerceAtLeast(1f)).coerceIn(0.20f, 0.80f),
            (safeY / height.coerceAtLeast(1f)).coerceIn(0.26f, 0.66f)
        )
    }

    fun triggerWipePeephole(normPos: Offset) {
        if (activity == HabitatActivity.LAMP_COMPANION || activity == HabitatActivity.CHARGING_SIP) return
        wipePeekTargetNorm = Offset(
            normPos.x.coerceIn(0.22f, 0.78f),
            normPos.y.coerceIn(0.26f, 0.64f)
        )
        wipePeekTimer = 3.8f
        if (activity == HabitatActivity.CORNER_REST) {
            activity = HabitatActivity.WANDER_DRIFT
            activityTimer = 8f
        }
    }

    fun dropTreatAt(
        pos: Offset,
        floorY: Float,
        width: Float,
        fullness: Int,
        curiosityTrait: Long,
        favoriteTreat: TreatItem?,
        livingHabits: LivingHabitProfile = LivingHabitProfile()
    ): PlacedTerrariumTreat {
        val treatKind = when {
            favoriteTreat != null && Random.nextFloat() < 0.42f -> favoriteTreat
            else -> TreatItem.entries.random()
        }
        // Hidden desire logic: mostly eats when hungry or curious, occasionally ignores when very full
        val eatProbability = when {
            fullness >= 95 -> 0.45f + (curiosityTrait.coerceIn(0L, 100L) / 300f)
            fullness >= 80 -> 0.78f
            else -> 0.96f
        }
        val willEat = Random.nextFloat() < eatProbability
        val clampedX = pos.x.coerceIn(width * 0.12f, width * 0.88f)
        val clampedFloor = floorY.coerceAtLeast(pos.y + 8f)
        val item = PlacedTerrariumTreat(
            x = clampedX,
            y = pos.y.coerceAtMost(clampedFloor),
            vy = 40f,
            floorY = clampedFloor,
            treat = treatKind,
            inspectDurationSec = ((1.25f + Random.nextFloat() * 1.35f) * livingHabits.inspectDelayScale)
                .coerceIn(0.75f, 3.4f),
            willEat = willEat
        )
        placedTreat = item
        if (activity != HabitatActivity.LAMP_COMPANION) {
            activity = HabitatActivity.CURIOUS_INSPECT
            activityTimer = item.inspectDurationSec + 6f
            freeMoteActive = false
        }
        return item
    }

    fun addFingerTrailDot(pos: Offset, color: Color) {
        fingerTrail.add(
            FingerLightTrailDot(
                x = pos.x + (Random.nextFloat() - 0.5f) * 8f,
                y = pos.y + (Random.nextFloat() - 0.5f) * 8f,
                life = 0.65f + Random.nextFloat() * 0.35f,
                maxLife = 1.0f,
                radius = 4.5f + Random.nextFloat() * 5.0f,
                color = color
            )
        )
        while (fingerTrail.size > 34) fingerTrail.removeAt(0)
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
        batteryPercent: Int,
        lampActive: Boolean,
        calmTrait: Long,
        curiosityTrait: Long,
        userTouching: Boolean,
        fingerPos: Offset?,
        isDraggingLightTrail: Boolean,
        livingHabits: LivingHabitProfile = LivingHabitProfile(),
        groundKeepsakePos: Offset? = null,
        favoriteNook: FavoriteNookProfile = FavoriteNookProfile(),
        incenseState: IncenseOfLightState = IncenseOfLightState(),
        incenseIgnitionChargeProgress: Float = 0f,
        density: Float = 2f
    ): HabitatTargetPose {
        val isLowBattery = !isCharging && batteryPercent < 20
        var moteCaught: Offset? = null
        var treatConsumed: PlacedTerrariumTreat? = null
        var emitLampWatercolor = false
        var glassScaleBoost = 1f
        var emitGlassPeekBreathNorm: Offset? = null

        // Update finger trail dots
        val ftIter = fingerTrail.iterator()
        while (ftIter.hasNext()) {
            val dot = ftIter.next()
            dot.life -= dt
            dot.y -= 10f * dt
            if (dot.life <= 0f) ftIter.remove()
        }

        // Lamp / Incense activation glow & periodic quiet watercolor wash timer (NO digits!)
        val incenseActive = incenseState.isSessionActive || lampActive
        val targetLampGlow = when (incenseState.phase) {
            IncensePhase.BURNING -> 1f
            IncensePhase.COMPLETED -> incenseState.completedRemainingFraction.coerceIn(0f, 1f)
            IncensePhase.AWAITING_IGNITION -> 0.40f + incenseIgnitionChargeProgress.coerceIn(0f, 1f) * 0.45f
            IncensePhase.PREPARING -> incenseState.preparingProgress * 0.30f
            IncensePhase.OFF -> if (lampActive) 1f else 0f
        }
        lampActiveIntensity += (targetLampGlow - lampActiveIntensity) * (3.6f * dt).coerceAtMost(1f)
        if (incenseActive && !prevLampActive) {
            lampWashTimer = 0.8f
            activity = HabitatActivity.LAMP_COMPANION
            freeMoteActive = false
        } else if (!incenseActive && prevLampActive) {
            if (activity == HabitatActivity.LAMP_COMPANION) {
                activity = if (isCharging) HabitatActivity.CHARGING_SIP else HabitatActivity.WANDER_DRIFT
                activityTimer = 7f
            }
        }
        prevLampActive = incenseActive

        if (incenseState.isBurning || (incenseState.phase == IncensePhase.OFF && lampActive)) {
            lampWashTimer -= dt
            if (lampWashTimer <= 0f) {
                lampWashTimer = 10.5f + Random.nextFloat() * 4.5f
                emitLampWatercolor = true
            }
        }

        if (wakeStretchTimer > 0f) {
            wakeStretchTimer = (wakeStretchTimer - dt).coerceAtLeast(0f)
        }
        if (sleepyWakeUpTimer > 0f) {
            sleepyWakeUpTimer = (sleepyWakeUpTimer - dt).coerceAtLeast(0f)
        }
        if (nookFloorTraceTimer > 0f) {
            nookFloorTraceTimer = (nookFloorTraceTimer - dt).coerceAtLeast(0f)
            if (nookFloorTraceTimer == 0f) nookFloorTracePos = null
        }
        if (beckonTimer > 0f) {
            beckonTimer = (beckonTimer - dt).coerceAtLeast(0f)
            if (beckonTimer == 0f) beckonTargetPos = null
        }
        if (wipePeekTimer > 0f) {
            wipePeekTimer = (wipePeekTimer - dt).coerceAtLeast(0f)
            if (wipePeekTimer == 0f) wipePeekTargetNorm = null
        }
        if (startupObserveTimer > 0f) {
            startupObserveTimer = (startupObserveTimer - dt).coerceAtLeast(0f)
        }
        offscreenReturnJustArrived = false
        if (offscreenReturnTimer > 0f) {
            if (userTouching || isCharging || lampActive) {
                offscreenReturnTimer = 0f
            } else {
                offscreenReturnTimer = (offscreenReturnTimer - dt).coerceAtLeast(0f)
                if (offscreenReturnTimer == 0f) {
                    offscreenReturnJustArrived = true
                }
            }
        }

        // Charging port rising micro-particles from bottom-center USB edge
        if (isCharging && width > 1f && height > 1f) {
            chargingSparkTimer -= dt
            if (chargingSparkTimer <= 0f && chargingSparks.size < 22) {
                chargingSparkTimer = 0.14f + Random.nextFloat() * 0.18f
                chargingSparks.add(
                    ChargingPortSpark(
                        x = width * 0.5f + (Random.nextFloat() - 0.5f) * 72f,
                        y = height - 4f,
                        vx = (Random.nextFloat() - 0.5f) * 18f,
                        vy = -(48f + Random.nextFloat() * 58f),
                        life = 1.6f + Random.nextFloat() * 1.1f,
                        maxLife = 2.7f,
                        radius = 2.8f + Random.nextFloat() * 3.6f,
                        phase = Random.nextFloat() * (2f * PI.toFloat())
                    )
                )
            }
        }
        val csIter = chargingSparks.iterator()
        while (csIter.hasNext()) {
            val s = csIter.next()
            s.life -= dt
            if (s.life <= 0f) {
                csIter.remove()
            } else {
                // Gently drift upward, curving subtly toward Lumi if sipping nearby
                val dx = creaturePos.x - s.x
                val dy = (creaturePos.y + radius * 0.35f) - s.y
                val dist = hypot(dx, dy)
                if (activity == HabitatActivity.CHARGING_SIP && dist < radius * 2.6f && dist > 10f) {
                    s.vx += (dx / dist) * 55f * dt
                    s.vy += (dy / dist) * 45f * dt
                    if (dist < radius * 0.55f) {
                        s.life = 0f
                    }
                }
                s.x += (s.vx + sin(timeSec * 2.8f + s.phase) * 14f) * dt
                s.y += s.vy * dt
            }
        }

        // Update placed treat gravity, hesitation inspection, and optional consumption
        val treat = placedTreat
        if (treat != null) {
            treat.ageSec += dt
            if (!treat.landed) {
                treat.vy += 680f * dt
                treat.y += treat.vy * dt
                if (treat.y >= treat.floorY) {
                    treat.y = treat.floorY
                    if (abs(treat.vy) > 95f) {
                        treat.vy = -treat.vy * 0.34f
                    } else {
                        treat.vy = 0f
                        treat.landed = true
                    }
                }
            } else if (!treat.ignored) {
                treat.inspectElapsedSec += dt
                if (treat.inspectElapsedSec >= treat.inspectDurationSec) {
                    if (treat.willEat) {
                        treat.approaching = true
                    } else {
                        treat.ignored = true
                        if (activity == HabitatActivity.CURIOUS_INSPECT) {
                            activity = HabitatActivity.WANDER_DRIFT
                            activityTimer = 7f
                            roamTargetNorm = pickRandomWanderTarget()
                        }
                    }
                }
            }

            if (treat.approaching) {
                val distToTreat = hypot(treat.x - creaturePos.x, treat.y - creaturePos.y)
                if (distToTreat < radius * 0.88f) {
                    treatConsumed = treat
                    placedTreat = null
                    activity = if (lampActive) HabitatActivity.LAMP_COMPANION else HabitatActivity.WANDER_DRIFT
                    activityTimer = 8f
                }
            } else if (treat.ageSec >= treat.maxAgeSec) {
                placedTreat = null
            }
        }

        // Determine high-priority state transitions
        when {
            incenseActive -> {
                activity = HabitatActivity.LAMP_COMPANION
                freeMoteActive = false
            }
            treat != null && !treat.ignored && activity != HabitatActivity.CURIOUS_INSPECT -> {
                activity = HabitatActivity.CURIOUS_INSPECT
                freeMoteActive = false
            }
            isCharging && treat == null && !userTouching && activity != HabitatActivity.CHARGING_SIP -> {
                activity = HabitatActivity.CHARGING_SIP
                activityTimer = 18f
                freeMoteActive = false
            }
            !isCharging && activity == HabitatActivity.CHARGING_SIP -> {
                activity = HabitatActivity.WANDER_DRIFT
                activityTimer = 8f
                roamTargetNorm = pickRandomWanderTarget()
            }
            else -> {
                // Organic autonomous transitions when not directly interrupted
                if (!userTouching && (treat == null || treat.ignored)) {
                    activityTimer -= dt
                    if (activityTimer <= 0f) {
                        transitionNextActivity(
                            timePhase = timePhase,
                            isLowBattery = isLowBattery,
                            calmTrait = calmTrait,
                            curiosityTrait = curiosityTrait,
                            livingHabits = livingHabits,
                            favoriteNook = favoriteNook,
                            width = width,
                            height = height
                        )
                    }
                }
            }
        }

        // Update autonomous free mote when in CHASE_MOTE
        if (activity == HabitatActivity.CHASE_MOTE && freeMoteActive) {
            if (freeMotePauseTimer > 0f) {
                freeMotePauseTimer -= dt
            } else {
                val dx = freeMoteTarget.x - freeMotePos.x
                val dy = freeMoteTarget.y - freeMotePos.y
                val d = hypot(dx, dy)
                if (d < 24f) {
                    freeMoteTarget = pickRandomMoteTarget(width, height)
                    freeMotePauseTimer = 0.45f + Random.nextFloat() * 0.7f
                } else {
                    val speed = 130f
                    freeMotePos = Offset(
                        x = freeMotePos.x + (dx / d) * speed * dt + sin(timeSec * 4.4f) * 18f * dt,
                        y = freeMotePos.y + (dy / d) * speed * dt + cos(timeSec * 3.8f) * 14f * dt
                    )
                }
            }
            val catchDist = hypot(freeMotePos.x - creaturePos.x, freeMotePos.y - creaturePos.y)
            if (catchDist < radius * 0.85f) {
                moteCaught = freeMotePos
                freeMoteTarget = pickRandomMoteTarget(width, height)
                freeMotePos = Offset(
                    x = (freeMotePos.x + (if (Random.nextBoolean()) 1f else -1f) * width * 0.26f)
                        .coerceIn(width * 0.16f, width * 0.84f),
                    y = (freeMotePos.y - height * 0.14f)
                        .coerceIn(height * 0.20f, height * 0.56f)
                )
            }
        }

        // Compute target pose from active habitat state
        var targetX = width * roamTargetNorm.x
        var targetY = height * roamTargetNorm.y
        var gazeTarget: Offset? = null
        var extraTiltDeg = 0f
        var cozyCurl = false
        var sleepyEyes = false
        var stiffness = 14f

        when (activity) {
            HabitatActivity.WANDER_DRIFT -> {
                targetX = (width * roamTargetNorm.x + sin(timeSec * 0.42f) * radius * 0.34f)
                    .safeCoerceIn(radius * 1.05f, width - radius * 1.05f)
                targetY = (height * roamTargetNorm.y + cos(timeSec * 0.55f) * radius * 0.22f)
                    .safeCoerceIn(height * 0.20f, floorY - radius * 0.18f)
                // Occasionally glance gently toward an uncollected floor fragment
                if (groundKeepsakePos != null && !userTouching && sin(timeSec * 0.32f) > 0.70f) {
                    gazeTarget = groundKeepsakePos
                    extraTiltDeg = if (groundKeepsakePos.x < creaturePos.x) -6.5f else 6.5f
                }
                stiffness = 11.5f
            }

            HabitatActivity.CHASE_MOTE -> {
                targetX = freeMotePos.x.safeCoerceIn(radius * 1.05f, width - radius * 1.05f)
                targetY = freeMotePos.y.safeCoerceIn(height * 0.20f, floorY - radius * 0.12f)
                gazeTarget = freeMotePos
                stiffness = 21f
            }

            HabitatActivity.CORNER_REST -> {
                val restPos = cornerRestPosition(width, height, radius, floorY)
                targetX = restPos.x
                targetY = restPos.y + sin(timeSec * 1.05f) * (radius * 0.025f)
                cozyCurl = true
                sleepyEyes = true
                extraTiltDeg = cornerSide * -6f
                stiffness = 10f
            }

            HabitatActivity.CURIOUS_INSPECT -> {
                val activeT = placedTreat
                if (activeT != null && !activeT.ignored) {
                    if (activeT.approaching) {
                        targetX = activeT.x
                        targetY = activeT.y - radius * 0.18f
                        gazeTarget = Offset(activeT.x, activeT.y)
                        stiffness = 18.5f
                    } else {
                        // Pause at an observant distance shaped by Lumi's lived closeness habit
                        val side = if (creaturePos.x <= activeT.x) -1f else 1f
                        val inspectDist = radius * (1.55f * livingHabits.approachProximityScale).coerceIn(1.08f, 1.85f)
                        targetX = (activeT.x + side * inspectDist)
                            .safeCoerceIn(radius * 1.05f, width - radius * 1.05f)
                        targetY = (activeT.y - radius * 0.48f)
                            .safeCoerceIn(height * 0.26f, floorY - radius * 0.20f)
                        gazeTarget = Offset(activeT.x, activeT.y)
                        extraTiltDeg = -side * 12.5f
                        stiffness = 14f
                    }
                } else {
                    // Startup reunion observation pause
                    targetX = width * roamTargetNorm.x
                    targetY = height * roamTargetNorm.y + sin(timeSec * 1.3f) * (radius * 0.05f)
                    extraTiltDeg = if (roamTargetNorm.x < 0.5f) 9.5f else -9.5f
                    stiffness = 12f
                }
            }

            HabitatActivity.CHARGING_SIP -> {
                val sipPos = chargingSipPosition(width, height, radius)
                targetX = sipPos.x + sin(timeSec * 0.85f) * (radius * 0.14f)
                targetY = sipPos.y + sin(timeSec * 1.5f) * (radius * 0.045f)
                gazeTarget = Offset(width * 0.5f, height)
                cozyCurl = true
                extraTiltDeg = sin(timeSec * 0.9f) * 4.5f
                stiffness = 13f
            }

            HabitatActivity.LAMP_COMPANION -> {
                val base = incenseBasePosition(width, height, floorY, density)
                val fullH = incenseFullHeight(height, density)
                val tip = incenseTipPosition(width, height, floorY, density, incenseState.burningProgress)
                val besideX = (base.x + maxOf(radius * 1.56f, 102f * density))
                    .safeCoerceIn(radius * 1.15f, width - radius * 1.15f)
                val besideY = (floorY - radius * 0.24f).safeCoerceIn(height * 0.44f, floorY)

                when (incenseState.phase) {
                    IncensePhase.PREPARING -> {
                        val p = incenseState.preparingProgress
                        val shelfPos = Offset(
                            x = (width * 0.78f).safeCoerceIn(radius * 1.15f, width - radius * 1.1f),
                            y = (floorY - radius * 0.22f).safeCoerceIn(height * 0.46f, floorY)
                        )
                        val carryPos = Offset(
                            x = (base.x + radius * 0.52f).safeCoerceIn(radius * 1.15f, width - radius * 1.15f),
                            y = (base.y - radius * 0.52f).safeCoerceIn(height * 0.36f, floorY)
                        )
                        when {
                            p < 0.35f -> {
                                // Glide quietly toward the keepsake shelf edge
                                val t = (p / 0.35f).coerceIn(0f, 1f)
                                val eased = 1f - (1f - t) * (1f - t)
                                targetX = besideX + (shelfPos.x - besideX) * eased
                                targetY = besideY + (shelfPos.y - besideY) * eased
                                gazeTarget = shelfPos
                                extraTiltDeg = 7f * eased
                                stiffness = 14f
                            }
                            p < 0.68f -> {
                                // Carry incense stick & keepsake gently to center-left floor spot
                                val t = ((p - 0.35f) / 0.33f).coerceIn(0f, 1f)
                                val eased = 1f - (1f - t) * (1f - t)
                                targetX = shelfPos.x + (carryPos.x - shelfPos.x) * eased
                                targetY = shelfPos.y + (carryPos.y - shelfPos.y) * eased
                                gazeTarget = base
                                extraTiltDeg = -6f
                                stiffness = 16f
                            }
                            p < 0.82f -> {
                                // Little dip to plant the incense slanted into the dish
                                val t = ((p - 0.68f) / 0.14f).coerceIn(0f, 1f)
                                val dip = sin(t * PI.toFloat())
                                targetX = carryPos.x
                                targetY = carryPos.y + dip * radius * 0.28f
                                gazeTarget = base
                                extraTiltDeg = -9f * dip
                                stiffness = 20f
                            }
                            else -> {
                                // Gently place keepsake at right-front, then step back beside it
                                val t = ((p - 0.82f) / 0.18f).coerceIn(0f, 1f)
                                val eased = 1f - (1f - t) * (1f - t)
                                targetX = carryPos.x + (besideX - carryPos.x) * eased
                                targetY = carryPos.y + (besideY - carryPos.y) * eased
                                gazeTarget = Offset(
                                    base.x + fullH * 0.45f * INCENSE_DIR_X,
                                    base.y + fullH * 0.45f * INCENSE_DIR_Y
                                )
                                extraTiltDeg = -4f
                                stiffness = 14f
                            }
                        }
                    }

                    IncensePhase.AWAITING_IGNITION -> {
                        val charge = incenseIgnitionChargeProgress.coerceIn(0f, 1f)
                        val leanX = -charge * radius * 0.28f
                        val leanY = (tip.y - besideY) * charge * 0.26f
                        targetX = (besideX + leanX).safeCoerceIn(radius * 1.15f, width - radius * 1.15f)
                        targetY = (besideY + leanY).safeCoerceIn(height * 0.42f, floorY)
                        if (charge > 0.02f) {
                            gazeTarget = tip
                            extraTiltDeg = -8.5f - charge * 4f
                        } else {
                            // Alternate gentle glances between the unlit tip and the user
                            val lookAtTip = sin(timeSec * 1.15f) > -0.15f
                            gazeTarget = if (lookAtTip) tip else Offset(targetX, targetY)
                            extraTiltDeg = if (lookAtTip) -7.5f else 2.5f
                        }
                        stiffness = if (charge > 0.02f) 15f else 11f
                    }

                    IncensePhase.BURNING -> {
                        targetX = besideX
                        targetY = besideY + sin(timeSec * 0.9f) * (radius * 0.025f)
                        val smokeCycle = sin(timeSec * 0.42f)
                        gazeTarget = if (smokeCycle > 0.35f) {
                            Offset(tip.x + sin(timeSec * 0.8f) * 14f * density, (tip.y - 82f * density).coerceAtLeast(height * 0.10f))
                        } else {
                            tip
                        }
                        cozyCurl = true
                        sleepyEyes = smokeCycle < 0.22f
                        extraTiltDeg = if (smokeCycle > 0.35f) -3.5f else -6.0f
                        stiffness = 10f
                    }

                    IncensePhase.COMPLETED -> {
                        targetX = besideX
                        targetY = besideY
                        gazeTarget = Offset(
                            base.x + fullH * 0.30f * INCENSE_DIR_X,
                            base.y + fullH * 0.30f * INCENSE_DIR_Y
                        )
                        extraTiltDeg = -3.0f
                        stiffness = 10.5f
                    }

                    IncensePhase.OFF -> {
                        val lamp = lampAnchorPosition(width, height)
                        targetX = (lamp.x + radius * 1.48f).safeCoerceIn(radius * 1.15f, width - radius * 1.25f)
                        targetY = (lamp.y + radius * 0.10f).safeCoerceIn(height * 0.44f, floorY)
                        gazeTarget = lamp
                        cozyCurl = true
                        sleepyEyes = true
                        extraTiltDeg = -5.5f
                        stiffness = 10.5f
                    }
                }
            }

            HabitatActivity.SHADOW_PLAY -> {
                shadowPlayElapsed += dt
                val p = (shadowPlayElapsed / shadowPlayDuration.coerceAtLeast(1f)).coerceIn(0f, 1f)
                // Peer down at own shadow on the floor and do two playful little bobs
                val bob1 = if (p in 0.24f..0.46f) sin(((p - 0.24f) / 0.22f) * PI.toFloat()) else 0f
                val bob2 = if (p in 0.56f..0.78f) sin(((p - 0.56f) / 0.22f) * PI.toFloat()) else 0f
                val bobLift = (bob1 + bob2) * radius * 0.22f
                targetX = (width * roamTargetNorm.x + sin(p * PI.toFloat() * 2f) * radius * 0.14f)
                    .safeCoerceIn(radius * 1.15f, width - radius * 1.15f)
                targetY = (floorY - radius * 0.62f - bobLift)
                    .safeCoerceIn(height * 0.34f, floorY - radius * 0.30f)
                gazeTarget = Offset(targetX, floorY + radius * 0.35f)
                extraTiltDeg = sin(p * PI.toFloat() * 2f) * 8.5f
                stiffness = 15.5f
            }

            HabitatActivity.GLASS_PEEK -> {
                glassPeekElapsed += dt
                val p = (glassPeekElapsed / glassPeekDuration.coerceAtLeast(1f)).coerceIn(0f, 1f)
                // Smoothly drift closer to the front glass, hold briefly with a delicate breath puff, then drift back
                val closeness = when {
                    p < 0.30f -> sin((p / 0.30f) * (PI.toFloat() * 0.5f))
                    p < 0.68f -> 1f
                    else -> cos(((p - 0.68f) / 0.32f) * (PI.toFloat() * 0.5f))
                }.coerceIn(0f, 1f)
                glassScaleBoost = 1f + closeness * 0.115f
                targetX = (width * roamTargetNorm.x).safeCoerceIn(radius * 1.15f, width - radius * 1.15f)
                targetY = (height * roamTargetNorm.y - closeness * radius * 0.08f)
                    .safeCoerceIn(height * 0.26f, floorY - radius * 0.25f)
                gazeTarget = Offset(targetX, targetY) // Direct curious eye contact through front glass
                extraTiltDeg = sin(p * PI.toFloat()) * (if (roamTargetNorm.x < 0.5f) 8.5f else -8.5f)
                stiffness = 12.5f
                if (!glassPeekBreathEmitted && p >= 0.34f) {
                    glassPeekBreathEmitted = true
                    emitGlassPeekBreathNorm = Offset(
                        (creaturePos.x / width.coerceAtLeast(1f)).coerceIn(0.20f, 0.80f),
                        ((creaturePos.y + radius * 0.12f) / height.coerceAtLeast(1f)).coerceIn(0.24f, 0.72f)
                    )
                }
            }
        }

        // Priority curiosity: beckoned by empty-glass double-knock
        val knockPt = beckonTargetPos
        if (knockPt != null && beckonTimer > 0f && !userTouching && !lampActive) {
            val sideOffset = if (creaturePos.x < knockPt.x) -radius * 0.18f else radius * 0.18f
            targetX = (knockPt.x + sideOffset).safeCoerceIn(radius * 1.05f, width - radius * 1.05f)
            targetY = knockPt.y.safeCoerceIn(height * 0.20f, floorY - radius * 0.14f)
            gazeTarget = knockPt
            extraTiltDeg = if (knockPt.x >= creaturePos.x) 9.5f else -9.5f
            cozyCurl = false
            sleepyEyes = false
            glassScaleBoost = maxOf(glassScaleBoost, 1.05f)
            stiffness = 19.5f
        } else {
            // Secondary curiosity: peek curiously through a user-wiped condensation peephole
            val wipeNorm = wipePeekTargetNorm
            if (wipeNorm != null && wipePeekTimer > 0f && !userTouching && !lampActive && !isCharging) {
                val peekPt = Offset(width * wipeNorm.x, height * wipeNorm.y)
                targetX = peekPt.x.safeCoerceIn(radius * 1.10f, width - radius * 1.10f)
                targetY = peekPt.y.safeCoerceIn(height * 0.24f, floorY - radius * 0.18f)
                gazeTarget = peekPt
                extraTiltDeg = if (wipeNorm.x < 0.5f) 10.5f else -10.5f
                cozyCurl = false
                sleepyEyes = false
                glassScaleBoost = maxOf(glassScaleBoost, 1.06f)
                stiffness = 15.5f
            }
        }

        // Always-on finger light trail attraction when awake & curious
        if (isDraggingLightTrail && fingerPos != null &&
            activity != HabitatActivity.LAMP_COMPANION &&
            activity != HabitatActivity.CORNER_REST
        ) {
            val clampedX = fingerPos.x.safeCoerceIn(radius * 1.0f, width - radius * 1.0f)
            val clampedY = fingerPos.y.safeCoerceIn(height * 0.16f, floorY + radius * 0.18f)
            // Gentle living pull: Lumi glides toward the trailing light rather than rigidly teleporting
            targetX = creaturePos.x + (clampedX - creaturePos.x) * 0.86f
            targetY = creaturePos.y + (clampedY - creaturePos.y) * 0.86f
            gazeTarget = fingerPos
            stiffness = 22f
        }

        // Smooth off-screen return glide: brief quiet peek at the edge, then ~1s suuu~tto glide in
        if (offscreenReturnTimer > 0f && !userTouching && !isCharging && !lampActive) {
            val elapsed = (OFFSCREEN_RETURN_TOTAL_SEC - offscreenReturnTimer).coerceAtLeast(0f)
            val glideT = ((elapsed - OFFSCREEN_RETURN_PAUSE_SEC) / OFFSCREEN_RETURN_GLIDE_SEC)
                .coerceIn(0f, 1f)
            val inv = 1f - glideT
            val eased = 1f - inv * inv * inv
            targetX = offscreenReturnOrigin.x + (offscreenReturnDestination.x - offscreenReturnOrigin.x) * eased
            targetY = offscreenReturnOrigin.y + (offscreenReturnDestination.y - offscreenReturnOrigin.y) * eased
            gazeTarget = offscreenReturnDestination
            extraTiltDeg = -offscreenReturnEdge * (9.5f * (1f - glideT * 0.72f))
            cozyCurl = false
            sleepyEyes = false
            stiffness = if (glideT <= 0f) 24f else 17f
        }

        return HabitatTargetPose(
            targetX = targetX,
            targetY = targetY,
            gazeTarget = gazeTarget,
            extraTiltDeg = extraTiltDeg,
            cozyCurl = cozyCurl,
            sleepyEyes = sleepyEyes,
            followSpeedStiffness = stiffness,
            moteCaughtEvent = moteCaught,
            treatConsumedEvent = treatConsumed,
            emitLampWatercolor = emitLampWatercolor,
            glassScaleBoost = glassScaleBoost,
            emitGlassPeekBreathNorm = emitGlassPeekBreathNorm
        )
    }

    private fun transitionNextActivity(
        timePhase: TimeOfDayPhase,
        isLowBattery: Boolean,
        calmTrait: Long,
        curiosityTrait: Long,
        livingHabits: LivingHabitProfile,
        favoriteNook: FavoriteNookProfile,
        width: Float,
        height: Float
    ) {
        val calmBias = ((calmTrait - 20L).coerceAtLeast(0L) / 260f).coerceIn(0f, 0.22f)
        val curiosityBias = ((curiosityTrait - 20L).coerceAtLeast(0L) / 260f).coerceIn(0f, 0.22f)
        val restThreshold = ((0.55f + calmBias) * livingHabits.cornerRestBias).coerceIn(0.38f, 0.78f)
        val chaseThreshold = ((0.26f + curiosityBias) * livingHabits.chaseMoteBias).coerceIn(0.16f, 0.44f)
        val shadowPlayThreshold = (chaseThreshold + 0.14f).coerceAtMost(0.58f)
        val glassPeekBonus = ((favoriteNook.headPatAffinity + favoriteNook.hugAffinity) * 0.06f).coerceIn(0f, 0.06f)
        val glassPeekThreshold = (shadowPlayThreshold + 0.11f + glassPeekBonus).coerceAtMost(0.72f)
        val calmRestThreshold = (glassPeekThreshold + 0.14f * livingHabits.cornerRestBias).coerceIn(0.68f, 0.88f)
        val roll = Random.nextFloat()

        when {
            (isLowBattery || timePhase == TimeOfDayPhase.NIGHT) && roll < restThreshold -> {
                activity = HabitatActivity.CORNER_REST
                cornerSide = if (Random.nextFloat() < 0.65f) -1f else 1f
                activityTimer = 18f + Random.nextFloat() * 14f
                freeMoteActive = false
            }
            roll < chaseThreshold -> {
                activity = HabitatActivity.CHASE_MOTE
                activityTimer = 8f + Random.nextFloat() * 7f
                freeMoteActive = true
                freeMotePos = pickRandomMoteTarget(width, height)
                freeMoteTarget = pickRandomMoteTarget(width, height)
            }
            !isLowBattery && timePhase != TimeOfDayPhase.NIGHT && roll < shadowPlayThreshold -> {
                activity = HabitatActivity.SHADOW_PLAY
                shadowPlayElapsed = 0f
                shadowPlayDuration = 4.0f + Random.nextFloat() * 1.4f
                activityTimer = shadowPlayDuration
                roamTargetNorm = pickRandomWanderTarget(favoriteNook)
                freeMoteActive = false
            }
            !isLowBattery && roll < glassPeekThreshold -> {
                activity = HabitatActivity.GLASS_PEEK
                glassPeekElapsed = 0f
                glassPeekDuration = 4.6f + Random.nextFloat() * 1.2f
                glassPeekBreathEmitted = false
                activityTimer = glassPeekDuration
                roamTargetNorm = Offset(
                    0.34f + Random.nextFloat() * 0.32f,
                    0.38f + Random.nextFloat() * 0.16f
                )
                freeMoteActive = false
            }
            roll < calmRestThreshold -> {
                activity = HabitatActivity.CORNER_REST
                cornerSide = if (Random.nextFloat() < 0.65f) -1f else 1f
                activityTimer = 14f + Random.nextFloat() * 12f
                freeMoteActive = false
            }
            else -> {
                activity = HabitatActivity.WANDER_DRIFT
                activityTimer = 6.5f + Random.nextFloat() * 6.5f
                roamTargetNorm = pickRandomWanderTarget(favoriteNook)
                freeMoteActive = false
            }
        }
    }

    private fun pickRandomWanderTarget(favoriteNook: FavoriteNookProfile = FavoriteNookProfile()): Offset {
        val safeNook = favoriteNook.clamped()
        if (safeNook.hasLearnedSpot() && Random.nextFloat() < 0.34f) {
            return Offset(
                (safeNook.normX + (Random.nextFloat() - 0.5f) * 0.08f)
                    .coerceIn(FavoriteNookProfile.SAFE_MIN_X, FavoriteNookProfile.SAFE_MAX_X),
                (safeNook.normY + (Random.nextFloat() - 0.5f) * 0.07f)
                    .coerceIn(FavoriteNookProfile.SAFE_MIN_Y, FavoriteNookProfile.SAFE_MAX_Y)
            )
        }
        // Deliberately roam off-center (edges, upper sky, calm side alcoves)
        val nx = when (Random.nextInt(4)) {
            0 -> 0.24f + Random.nextFloat() * 0.16f
            1 -> 0.60f + Random.nextFloat() * 0.16f
            2 -> 0.36f + Random.nextFloat() * 0.28f
            else -> 0.28f + Random.nextFloat() * 0.44f
        }
        val ny = 0.28f + Random.nextFloat() * 0.34f
        return Offset(nx, ny)
    }

    private fun pickRandomMoteTarget(width: Float, height: Float): Offset = Offset(
        x = width * (0.16f + Random.nextFloat() * 0.68f),
        y = height * (0.20f + Random.nextFloat() * 0.38f)
    )
}

// ============================================================================
// Minimal Terrarium Canvas Visuals (Zero Cards, Zero Borders, Zero Digits)
// ============================================================================

fun DrawScope.drawChargingPortStream(
    sparks: List<ChargingPortSpark>,
    auraColor: AuraColor,
    isCharging: Boolean,
    timeSec: Float
) {
    if (!isCharging && sparks.isEmpty()) return

    // Soft glowing breath at the bottom-center USB bezel
    if (isCharging) {
        val portCenter = Offset(size.width * 0.5f, size.height)
        val glowR = 82f * density * (0.90f + 0.10f * sin(timeSec * 2.2f))
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFFFE599).copy(alpha = 0.30f),
                    auraColor.haloGlow.copy(alpha = 0.14f),
                    Color.Transparent
                ),
                center = portCenter,
                radius = glowR
            ),
            radius = glowR,
            center = portCenter
        )
    }

    sparks.forEach { s ->
        val ratio = (s.life / s.maxLife).coerceIn(0f, 1f)
        val alpha = sin(ratio * PI.toFloat()).coerceIn(0f, 1f) * 0.85f
        val r = s.radius * density * (0.75f + 0.35f * ratio)
        val tint = lerp(auraColor.haloGlow, Color(0xFFFFE394), 0.62f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = alpha),
                    tint.copy(alpha = alpha * 0.65f),
                    Color.Transparent
                ),
                center = Offset(s.x, s.y),
                radius = r * 2.2f
            ),
            radius = r * 2.2f,
            center = Offset(s.x, s.y)
        )
    }
}

fun DrawScope.drawQuietLampFlame(
    anchor: Offset,
    auraColor: AuraColor,
    timePhase: TimeOfDayPhase,
    timeSec: Float,
    intensity: Float
) {
    if (intensity <= 0.01f) return
    val isDark = timePhase == TimeOfDayPhase.NIGHT
    val swayX = sin(timeSec * 2.1f) * 2.6f * density
    val swayY = cos(timeSec * 1.7f) * 2.0f * density
    val flameCenter = Offset(anchor.x + swayX, anchor.y + swayY)
    val breathe = 0.94f + 0.06f * sin(timeSec * 2.8f)

    // Wide tranquil ambient pool of warm lantern light
    val outerGlowR = 135f * density * breathe * intensity
    drawCircle(
        brush = Brush.radialGradient(
            colorStops = arrayOf(
                0.0f to Color(0xFFFFE3A3).copy(alpha = (if (isDark) 0.30f else 0.22f) * intensity),
                0.42f to Color(0xFFFFC57A).copy(alpha = (if (isDark) 0.14f else 0.10f) * intensity),
                0.80f to auraColor.haloGlow.copy(alpha = 0.04f * intensity),
                1.0f to Color.Transparent
            ),
            center = flameCenter,
            radius = outerGlowR
        ),
        radius = outerGlowR,
        center = flameCenter
    )

    // Subtle grounded floor light reflection beneath the lamp
    val floorGlowY = anchor.y + 42f * density
    val floorW = 72f * density * intensity
    val floorH = 16f * density * intensity
    drawOval(
        brush = Brush.radialGradient(
            colors = listOf(
                Color(0xFFFFD98E).copy(alpha = 0.24f * intensity),
                Color.Transparent
            ),
            center = Offset(anchor.x, floorGlowY),
            radius = floorW * 0.58f
        ),
        topLeft = Offset(anchor.x - floorW * 0.5f, floorGlowY - floorH * 0.5f),
        size = Size(floorW, floorH)
    )

    // Delicate luminous flame-pearl core (no lamp hardware chrome, pure light)
    val coreR = 11f * density * breathe * intensity
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.96f * intensity),
                Color(0xFFFFE6A8).copy(alpha = 0.85f * intensity),
                Color(0xFFFFB86B).copy(alpha = 0.36f * intensity),
                Color.Transparent
            ),
            center = flameCenter,
            radius = coreR * 2.1f
        ),
        radius = coreR * 2.1f,
        center = flameCenter
    )

    // 3 tiny rising warm ember dust motes floating quietly above the candle pearl
    for (i in 0 until 3) {
        val phase = ((timeSec * (0.22f + i * 0.06f)) + i * 0.34f) % 1f
        val driftX = sin(timeSec * (1.2f + i * 0.35f) + i * 2.1f) * (7f + i * 3f) * density
        val emberY = flameCenter.y - (12f + phase * 64f) * density
        val emberAlpha = sin(phase * PI.toFloat()).coerceIn(0f, 1f) * 0.58f * intensity
        val emberR = (1.8f + (1f - phase) * 1.4f) * density
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFFFF4D2).copy(alpha = emberAlpha),
                    Color(0xFFFFC57A).copy(alpha = emberAlpha * 0.45f),
                    Color.Transparent
                ),
                center = Offset(flameCenter.x + driftX, emberY),
                radius = emberR * 2.4f
            ),
            radius = emberR * 2.4f,
            center = Offset(flameCenter.x + driftX, emberY)
        )
    }
}

/**
 * Renders the 25-minute non-verbal "Incense of Light" stick (Sky: Garden of Serenity feel).
 * Uses a reused [smokePath] to stay zero-allocation at 60fps.
 * Displays zero digits, timers, or progress bars — only the quietly receding luminous core.
 */
fun DrawScope.drawIncenseOfLight(
    habitat: TerrariumHabitatState,
    incense: IncenseOfLightState,
    auraColor: AuraColor,
    timePhase: TimeOfDayPhase,
    timeSec: Float,
    floorY: Float,
    creatureCenter: Offset,
    creatureRadius: Float,
    ignitionChargeProgress: Float,
    igniteFloorRippleProgress: Float, // 0f = inactive, 0f..1f expanding
    keepsakeGlowBoost: Float,
    smokePath: Path
) {
    if (!incense.isSessionActive) return
    val isDark = timePhase == TimeOfDayPhase.NIGHT
    val base = habitat.incenseBasePosition(size.width, size.height, floorY, density)
    val fullH = habitat.incenseFullHeight(size.height, density)
    val fullTop = habitat.incenseFullTopPosition(size.width, size.height, floorY, density)
    val tipPos = habitat.incenseTipPosition(size.width, size.height, floorY, density, incense.burningProgress)
    val keepsakePos = habitat.incenseKeepsakePosition(size.width, size.height, floorY, density)

    val keepsake = incense.keepsake
    val palette = keepsake?.let {
        resolveKeepsakeColorPalette(it.resolvedKind(), it.seed, incense.keepsakeCollectedMillis)
    }
    val smokeColor = palette?.halo ?: auraColor.haloGlow
    val washAccent = palette?.mid ?: auraColor.bodyEdge
    val warmEmber = Color(0xFFFFE5A8)

    val globalAlpha = when (incense.phase) {
        IncensePhase.COMPLETED -> incense.completedRemainingFraction.coerceIn(0f, 1f)
        IncensePhase.PREPARING -> (incense.preparingProgress / 0.35f).coerceIn(0.35f, 1f)
        else -> 1f
    }

    // Determine rendered stick anchor while Lumi carries it vs planted slanted in the dish
    val stickBase: Offset
    val stickTop: Offset
    if (incense.phase == IncensePhase.PREPARING && incense.preparingProgress < 0.68f) {
        val holdX = creatureCenter.x - creatureRadius * 0.42f
        val holdY = creatureCenter.y + creatureRadius * 0.38f
        stickBase = Offset(holdX, holdY)
        stickTop = Offset(
            holdX + fullH * 0.72f * INCENSE_DIR_X,
            holdY + fullH * 0.72f * INCENSE_DIR_Y
        )
    } else {
        val slide = if (incense.phase == IncensePhase.PREPARING && incense.preparingProgress in 0.68f..0.82f) {
            val t = ((incense.preparingProgress - 0.68f) / 0.14f).coerceIn(0f, 1f)
            sin(t * PI.toFloat()) * 8f * density
        } else 0f
        stickBase = Offset(base.x - INCENSE_DIR_X * slide, base.y - INCENSE_DIR_Y * slide)
        stickTop = Offset(fullTop.x - INCENSE_DIR_X * slide, fullTop.y - INCENSE_DIR_Y * slide)
    }

    // Quiet translucent stone / frosted-glass incense dish and ash bed once planted
    if (incense.phase != IncensePhase.PREPARING || incense.preparingProgress >= 0.68f) {
        val baseGlowW = 96f * density
        val baseGlowH = 22f * density
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(
                    washAccent.copy(alpha = (if (incense.isBurning) 0.28f else 0.16f) * globalAlpha),
                    Color.Transparent
                ),
                center = base,
                radius = baseGlowW * 0.56f
            ),
            topLeft = Offset(base.x - baseGlowW * 0.5f, base.y - baseGlowH * 0.5f + 2f * density),
            size = Size(baseGlowW, baseGlowH)
        )

        val dishW = 52f * density
        val dishH = 15f * density
        val dishTopLeft = Offset(base.x - dishW * 0.5f, base.y - dishH * 0.5f + 1.5f * density)
        val dishFillColor = if (isDark) Color(0xFF9EA6AD) else Color(0xFFD5D7D4)
        val dishRimColor = if (isDark) Color(0xFFDCE2E8) else Color(0xFFF7F8F6)
        drawOval(
            color = dishFillColor.copy(alpha = (if (isDark) 0.30f else 0.42f) * globalAlpha),
            topLeft = dishTopLeft,
            size = Size(dishW, dishH)
        )
        drawOval(
            color = dishRimColor.copy(alpha = (if (isDark) 0.42f else 0.62f) * globalAlpha),
            topLeft = dishTopLeft,
            size = Size(dishW, dishH),
            style = Stroke(width = 2.2f * density)
        )

        val ashW = 36f * density
        val ashH = 9f * density
        val ashFillColor = if (isDark) Color(0xFFC0BBB4) else Color(0xFFAFA9A1)
        drawOval(
            color = ashFillColor.copy(alpha = (if (isDark) 0.34f else 0.38f) * globalAlpha),
            topLeft = Offset(base.x - ashW * 0.5f, base.y - ashH * 0.5f + 1.0f * density),
            size = Size(ashW, ashH)
        )

        val baseCatchR = 11f * density
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    warmEmber.copy(alpha = (if (incense.isBurning) 0.32f else 0.18f) * globalAlpha),
                    Color.Transparent
                ),
                center = base,
                radius = baseCatchR
            ),
            radius = baseCatchR,
            center = base
        )
    }

    // One-time keepsake-colored ripple across the floor upon ignition
    if (igniteFloorRippleProgress in 0.005f..0.999f) {
        val rEased = 1f - (1f - igniteFloorRippleProgress) * (1f - igniteFloorRippleProgress)
        val rAlpha = (1f - igniteFloorRippleProgress) * 0.44f
        val rw = (52f + rEased * 260f) * density
        val rh = (14f + rEased * 54f) * density
        drawOval(
            color = washAccent.copy(alpha = rAlpha),
            topLeft = Offset(keepsakePos.x - rw * 0.5f, keepsakePos.y - rh * 0.5f),
            size = Size(rw, rh),
            style = Stroke(width = (2.8f - rEased * 1.6f).coerceAtLeast(1.0f) * density)
        )
    }

    // Borrowed keepsake resting at right-front of the incense dish (never consumed)
    val showKeepsake = keepsake != null &&
        (incense.phase != IncensePhase.PREPARING || incense.preparingProgress >= 0.78f)
    if (showKeepsake) {
        val kAppear = if (incense.phase == IncensePhase.PREPARING) {
            ((incense.preparingProgress - 0.78f) / 0.14f).coerceIn(0f, 1f)
        } else {
            globalAlpha
        }
        val kRadius = (15.5f * density) * (0.65f + 0.35f * kAppear)
        drawKeepsakeFragment(
            kind = keepsake.resolvedKind(),
            seed = keepsake.seed,
            collectedMillis = incense.keepsakeCollectedMillis,
            center = keepsakePos,
            baseRadius = kRadius,
            timeSec = timeSec,
            glowBoost = keepsakeGlowBoost + if (incense.isBurning) 0.14f else 0f,
            restingOnFloor = true
        )
    }

    // Incense stick shaft: translucent burnt ash trace & short charred tip above ember, luminous slanted shaft below
    val currentTip = if (incense.phase == IncensePhase.BURNING || incense.phase == IncensePhase.COMPLETED) {
        tipPos
    } else {
        stickTop
    }
    if (incense.isBurning || incense.phase == IncensePhase.COMPLETED) {
        val burntLen = hypot(stickTop.x - currentTip.x, stickTop.y - currentTip.y)
        if (burntLen > 2f * density) {
            // Consumed upper section fades to delicate pale ash-light (outer haze + thin inner trace)
            drawLine(
                color = Color.White.copy(alpha = 0.13f * globalAlpha),
                start = stickTop,
                end = currentTip,
                strokeWidth = 4.8f * density,
                cap = StrokeCap.Round
            )
            drawLine(
                color = Color.White.copy(alpha = 0.21f * globalAlpha),
                start = stickTop,
                end = currentTip,
                strokeWidth = 1.8f * density,
                cap = StrokeCap.Round
            )
        }
        if (incense.burningProgress > 0.015f && burntLen > 1f) {
            // Short soft ash stub right above the glowing ember along the slanted axis
            val stubLen = minOf(18f * density, burntLen)
            val ashStubEnd = Offset(
                x = currentTip.x + INCENSE_DIR_X * stubLen,
                y = currentTip.y + INCENSE_DIR_Y * stubLen
            )
            val ashStubColor = if (isDark) Color(0xFFB5AEA6) else Color(0xFF7A746E)
            drawLine(
                color = ashStubColor.copy(alpha = 0.58f * globalAlpha),
                start = currentTip,
                end = ashStubEnd,
                strokeWidth = 5.0f * density,
                cap = StrokeCap.Round
            )
        }
    }

    val sheathColor = lerp(washAccent, warmEmber, 0.40f)
    drawLine(
        color = sheathColor.copy(alpha = 0.18f * globalAlpha),
        start = currentTip,
        end = stickBase,
        strokeWidth = 16f * density,
        cap = StrokeCap.Round
    )
    drawLine(
        brush = Brush.linearGradient(
            colors = listOf(
                warmEmber.copy(alpha = 0.30f * globalAlpha),
                sheathColor.copy(alpha = 0.26f * globalAlpha),
                auraColor.bodyEdge.copy(alpha = 0.20f * globalAlpha)
            ),
            start = currentTip,
            end = stickBase
        ),
        start = currentTip,
        end = stickBase,
        strokeWidth = 10.5f * density,
        cap = StrokeCap.Round
    )
    drawLine(
        brush = Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.94f * globalAlpha),
                lerp(warmEmber, washAccent, 0.32f).copy(alpha = 0.80f * globalAlpha),
                lerp(auraColor.bodyEdge, warmEmber, 0.40f).copy(alpha = 0.50f * globalAlpha)
            ),
            start = currentTip,
            end = stickBase
        ),
        start = currentTip,
        end = stickBase,
        strokeWidth = 6.8f * density,
        cap = StrokeCap.Round
    )
    drawLine(
        color = Color.White.copy(alpha = 0.62f * globalAlpha),
        start = currentTip,
        end = stickBase,
        strokeWidth = 2.2f * density,
        cap = StrokeCap.Round
    )

    // Tip glow & warm-hold ignition ring / burning ember + delicate dual-pass smoke strand
    val breathe = 0.92f + 0.08f * sin(timeSec * 2.6f)
    when (incense.phase) {
        IncensePhase.OFF,
        IncensePhase.PREPARING -> Unit

        IncensePhase.AWAITING_IGNITION -> {
            val charge = ignitionChargeProgress.coerceIn(0f, 1f)
            val pulse = 0.65f + 0.35f * sin(timeSec * 2.1f)
            val dotR = (12f + charge * 13f) * density
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.62f + charge * 0.36f),
                        warmEmber.copy(alpha = 0.28f * pulse + charge * 0.46f),
                        Color.Transparent
                    ),
                    center = currentTip,
                    radius = dotR * 2.2f
                ),
                radius = dotR * 2.2f,
                center = currentTip
            )
            if (charge > 0.01f) {
                val outerR = (48f - 20f * charge) * density
                drawArc(
                    color = Color.White.copy(alpha = 0.64f + charge * 0.30f),
                    startAngle = -90f,
                    sweepAngle = 360f * charge,
                    useCenter = false,
                    topLeft = Offset(currentTip.x - outerR, currentTip.y - outerR),
                    size = Size(outerR * 2f, outerR * 2f),
                    style = Stroke(width = 2.4f * density, cap = StrokeCap.Round)
                )
            }
        }

        IncensePhase.BURNING, IncensePhase.COMPLETED -> {
            val emberIntensity = if (incense.phase == IncensePhase.COMPLETED) {
                globalAlpha * 0.72f
            } else {
                1f
            }
            val swayX = sin(timeSec * 2.0f) * 1.4f * density
            val emberCenter = Offset(currentTip.x + swayX, currentTip.y)

            // Wide tranquil warm ambient pool radiating gently around the ember
            val poolR = 165f * density * breathe * emberIntensity
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to warmEmber.copy(alpha = (if (isDark) 0.28f else 0.20f) * emberIntensity),
                        0.45f to washAccent.copy(alpha = (if (isDark) 0.14f else 0.11f) * emberIntensity),
                        1.0f to Color.Transparent
                    ),
                    center = emberCenter,
                    radius = poolR
                ),
                radius = poolR,
                center = emberCenter
            )

            // Crisp radiant ember halo + clear white-hot inner core
            val tipR = 14f * density * breathe * (0.65f + 0.35f * emberIntensity)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.98f * emberIntensity),
                        warmEmber.copy(alpha = 0.84f * emberIntensity),
                        washAccent.copy(alpha = 0.30f * emberIntensity),
                        Color.Transparent
                    ),
                    center = emberCenter,
                    radius = tipR * 2.2f
                ),
                radius = tipR * 2.2f,
                center = emberCenter
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.98f * emberIntensity),
                radius = 5.2f * density * (0.70f + 0.30f * emberIntensity),
                center = emberCenter
            )

            // Single curling strand of luminous smoke tinted faintly by the borrowed keepsake (2 passes, 1 reused Path)
            smokePath.reset()
            val smokeHeight = (if (incense.phase == IncensePhase.COMPLETED) 140f else 215f) * density
            val segments = 14
            smokePath.moveTo(emberCenter.x, emberCenter.y - 4f * density)
            for (i in 1..segments) {
                val frac = i.toFloat() / segments.toFloat()
                val sy = emberCenter.y - 4f * density - frac * smokeHeight
                val wave = sin(timeSec * 1.45f - frac * 5.2f) * (7f + frac * 24f) * density +
                    cos(timeSec * 0.92f - frac * 3.1f) * (3.5f + frac * 10f) * density
                smokePath.lineTo(emberCenter.x + wave, sy)
            }
            drawPath(
                path = smokePath,
                brush = Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to smokeColor.copy(alpha = 0.16f * emberIntensity),
                        0.36f to smokeColor.copy(alpha = 0.11f * emberIntensity),
                        0.76f to smokeColor.copy(alpha = 0.05f * emberIntensity),
                        1.0f to Color.Transparent
                    ),
                    startY = emberCenter.y,
                    endY = emberCenter.y - smokeHeight
                ),
                style = Stroke(width = 7.5f * density, cap = StrokeCap.Round)
            )
            drawPath(
                path = smokePath,
                brush = Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to Color.White.copy(alpha = 0.46f * emberIntensity),
                        0.28f to smokeColor.copy(alpha = 0.32f * emberIntensity),
                        0.72f to smokeColor.copy(alpha = 0.15f * emberIntensity),
                        1.0f to Color.Transparent
                    ),
                    startY = emberCenter.y,
                    endY = emberCenter.y - smokeHeight
                ),
                style = Stroke(width = 2.8f * density, cap = StrokeCap.Round)
            )

            // 3 subtle rising motes drifting with the smoke
            for (i in 0 until 3) {
                val phase = ((timeSec * (0.17f + i * 0.045f)) + i * 0.33f) % 1f
                val driftX = sin(timeSec * 1.25f - phase * 4.5f + i * 1.7f) * (9f + phase * 22f) * density
                val my = emberCenter.y - (12f + phase * smokeHeight * 0.85f)
                val alpha = sin(phase * PI.toFloat()).coerceIn(0f, 1f) * 0.46f * emberIntensity
                drawCircle(
                    color = lerp(Color.White, smokeColor, 0.45f).copy(alpha = alpha),
                    radius = (1.8f + (1f - phase) * 1.3f) * density,
                    center = Offset(emberCenter.x + driftX, my)
                )
            }
        }
    }
}

/**
 * Draws a delicate glass-condensation warmth halo beneath a resting or slowly gliding fingertip,
 * evoking touch across a calm glass terrarium wall.
 */
fun DrawScope.drawGlassFingerWarmth(
    fingerPos: Offset,
    auraColor: AuraColor,
    timeSec: Float,
    intensity: Float
) {
    val alpha = intensity.coerceIn(0f, 1f)
    if (alpha <= 0.01f) return
    val pulse = 0.94f + 0.06f * sin(timeSec * 3.4f)
    val outerR = 46f * density * pulse * (0.75f + alpha * 0.25f)
    drawCircle(
        brush = Brush.radialGradient(
            colorStops = arrayOf(
                0.0f to Color.White.copy(alpha = 0.26f * alpha),
                0.42f to auraColor.haloGlow.copy(alpha = 0.16f * alpha),
                0.78f to auraColor.bodyEdge.copy(alpha = 0.06f * alpha),
                1.0f to Color.Transparent
            ),
            center = fingerPos,
            radius = outerR
        ),
        radius = outerR,
        center = fingerPos
    )
    drawCircle(
        color = Color.White.copy(alpha = 0.22f * alpha),
        radius = outerR * 0.52f,
        center = fingerPos,
        style = Stroke(width = 1.15f * density)
    )
}

fun DrawScope.drawFreeAmbientMote(
    pos: Offset,
    active: Boolean,
    auraColor: AuraColor,
    timeSec: Float
) {
    if (!active) return
    val pulse = 0.84f + 0.16f * sin(timeSec * 5.2f)
    val r = 11f * density * pulse
    val glowColor = lerp(auraColor.haloGlow, Color(0xFFFFE89E), 0.55f)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.94f),
                glowColor.copy(alpha = 0.62f),
                Color.Transparent
            ),
            center = pos,
            radius = r * 2.2f
        ),
        radius = r * 2.2f,
        center = pos
    )
}

fun DrawScope.drawFingerLightTrail(
    dots: List<FingerLightTrailDot>
) {
    dots.forEach { dot ->
        val ratio = (dot.life / dot.maxLife).coerceIn(0f, 1f)
        val alpha = ratio * ratio * 0.72f
        val r = dot.radius * density * (0.45f + ratio * 0.55f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = alpha),
                    dot.color.copy(alpha = alpha * 0.65f),
                    Color.Transparent
                ),
                center = Offset(dot.x, dot.y),
                radius = r * 2.1f
            ),
            radius = r * 2.1f,
            center = Offset(dot.x, dot.y)
        )
    }
}

fun DrawScope.drawNookFloorTrace(
    pos: Offset?,
    remainingSec: Float,
    auraColor: AuraColor,
    timeSec: Float
) {
    if (pos == null || remainingSec <= 0.02f) return
    val fade = (remainingSec / 4.6f).coerceIn(0f, 1f)
    val softAlpha = fade * fade * 0.30f
    val pulse = 1f + 0.04f * sin(timeSec * 1.9f)
    val ringW = 94f * density * pulse
    val ringH = 22f * density * pulse
    drawOval(
        brush = Brush.radialGradient(
            colors = listOf(
                auraColor.haloGlow.copy(alpha = softAlpha * 0.65f),
                Color.Transparent
            ),
            center = pos,
            radius = ringW * 0.58f
        ),
        topLeft = Offset(pos.x - ringW * 0.5f, pos.y - ringH * 0.5f),
        size = Size(ringW, ringH)
    )
    drawOval(
        color = Color.White.copy(alpha = softAlpha * 0.72f),
        topLeft = Offset(pos.x - ringW * 0.42f, pos.y - ringH * 0.42f),
        size = Size(ringW * 0.84f, ringH * 0.84f),
        style = Stroke(width = 1.1f * density)
    )
}

fun DrawScope.drawHoldChargeRing(
    charge: HoldChargeState,
    auraColor: AuraColor,
    timeSec: Float
) {
    // 190ms visual delay so quick single taps / tap 1 of a double-knock never flash a charge ring
    if (!charge.active || charge.elapsedSec < HOLD_CHARGE_VISUAL_DELAY_SEC) return
    val visualSpan = (HOLD_CHARGE_DURATION_SEC - HOLD_CHARGE_VISUAL_DELAY_SEC).coerceAtLeast(0.1f)
    val p = ((charge.elapsedSec - HOLD_CHARGE_VISUAL_DELAY_SEC) / visualSpan).coerceIn(0f, 1f)
    if (p < 0.02f) return
    val center = charge.currentPos
    val outerR = (38f - 18f * p) * density
    val latchedPulse = if (charge.latched) 1f + 0.08f * sin(timeSec * 8f) else 1f
    val accent = if (charge.latched) Color(0xFFFFE599) else auraColor.haloGlow

    // Soft gathering light core at fingertip
    val coreR = (6f + 13f * p) * density * latchedPulse
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.28f + 0.65f * p),
                accent.copy(alpha = 0.16f + 0.44f * p),
                Color.Transparent
            ),
            center = center,
            radius = coreR * 2.1f
        ),
        radius = coreR * 2.1f,
        center = center
    )

    // Thin closing hair-line arc showing charge progress
    drawArc(
        color = Color.White.copy(alpha = if (charge.latched) 0.86f else 0.62f),
        startAngle = -90f,
        sweepAngle = 360f * p,
        useCenter = false,
        topLeft = Offset(center.x - outerR * latchedPulse, center.y - outerR * latchedPulse),
        size = Size(outerR * 2f * latchedPulse, outerR * 2f * latchedPulse),
        style = Stroke(width = 1.5f * density, cap = StrokeCap.Round)
    )
}

fun DrawScope.drawPlacedTreat(
    placed: PlacedTerrariumTreat?,
    creatureRadius: Float,
    timeSec: Float
) {
    if (placed == null) return
    val fadeOut = if (placed.ageSec > placed.maxAgeSec - 4f) {
        ((placed.maxAgeSec - placed.ageSec) / 4f).coerceIn(0f, 1f)
    } else {
        1f
    }
    if (fadeOut <= 0.01f) return

    val pos = Offset(placed.x, placed.y)
    // Gentle light reflection on the floor
    val reflW = creatureRadius * 0.56f * fadeOut
    val reflH = reflW * 0.24f
    drawOval(
        brush = Brush.radialGradient(
            colors = listOf(
                placed.treat.accentColor.copy(alpha = 0.30f * fadeOut),
                Color.Transparent
            ),
            center = Offset(placed.x, placed.floorY + 10f * density),
            radius = reflW * 0.6f
        ),
        topLeft = Offset(placed.x - reflW * 0.5f, placed.floorY + 10f * density - reflH * 0.5f),
        size = Size(reflW, reflH)
    )

    val bobY = if (placed.landed) sin(timeSec * 2.4f) * 2.2f * density else 0f
    drawTreatOrb(
        center = Offset(pos.x, pos.y + bobY),
        treat = placed.treat,
        radius = (creatureRadius * 0.19f).coerceIn(14f * density, 24f * density) * (0.75f + 0.25f * fadeOut),
        timeSec = timeSec
    )
}
