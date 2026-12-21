package com.example.ui.creature

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import com.example.data.AuraColor
import com.example.data.BreathingPhase
import com.example.data.TimeOfDayPhase
import com.example.data.WeatherAmbience
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/**
 * Returns a curated watercolor pigment pair (primary, secondary) harmonizing with
 * the current time of day — or shifting from calm cerulean to warm amber as focus deepens.
 */
fun resolveTimeInkPigments(
    timePhase: TimeOfDayPhase,
    isNapping: Boolean,
    isFocusRunning: Boolean,
    focusProgress: Float,
    auraColor: AuraColor
): Pair<Color, Color> {
    if (isFocusRunning) {
        val p = focusProgress.coerceIn(0f, 1f)
        val primary = lerp(Color(0xFF4A94FF), Color(0xFFFFB86B), p)
        val secondary = lerp(Color(0xFF77D4FF), Color(0xFFFFD98A), p)
        return primary to secondary
    }
    return when {
        isNapping -> Color(0xFF5D80D9) to Color(0xFF92B2FF)
        timePhase == TimeOfDayPhase.MORNING -> Color(0xFF66CFFF) to Color(0xFFFFDF94)
        timePhase == TimeOfDayPhase.DAY -> Color(0xFF5EB8FF) to Color(0xFF7BE8D8)
        timePhase == TimeOfDayPhase.DUSK -> Color(0xFFFF9880) to Color(0xFFD0A3FF)
        else -> Color(0xFF6789E6) to auraColor.haloGlow
    }
}

data class WatercolorWashBlob(
    var normX: Float,
    var normY: Float,
    var radiusNorm: Float,
    val targetRadiusNorm: Float,
    var ageSec: Float,
    val maxLifeSec: Float,
    var alpha: Float,
    val targetAlpha: Float,
    val driftVx: Float,
    val driftVy: Float,
    val color: Color,
    val phase: Float
)

data class InkDissolveBloom(
    val normX: Float,
    val normY: Float,
    var progress: Float,
    val durationSec: Float,
    val maxRadiusRatio: Float,
    val primaryColor: Color,
    val secondaryColor: Color,
    val isMajor: Boolean
)

data class FallingInkDroplet(
    var normX: Float,
    var normY: Float,
    var vxNorm: Float,
    var vyNorm: Float,
    var lifeSec: Float,
    val maxLifeSec: Float,
    val radiusDp: Float,
    val swayPhase: Float,
    val color: Color
)

/**
 * Tracks translucent watercolor wash blooms and delicate ink droplets that gradually paint
 * the glass space while the quiet lamp is lit.
 * Strictly bounded and pruned on fade completion so 1–2+ hour lamp sessions stay light and clear.
 */
class WatercolorTimeWashState {
    val washLayers = mutableListOf<WatercolorWashBlob>()
    val activeBlooms = mutableListOf<InkDissolveBloom>()
    val droplets = mutableListOf<FallingInkDroplet>()
    var tintSaturation: Float = 0f
        private set

    fun emitLampWatercolorWash(
        timePhase: TimeOfDayPhase,
        auraColor: AuraColor,
        tintedHalo: Color? = null,
        incensePrimary: Color? = null,
        incenseSecondary: Color? = null
    ) {
        val (basePrimary, baseSecondary) = resolveTimeInkPigments(
            timePhase = timePhase,
            isNapping = false,
            isFocusRunning = false,
            focusProgress = 0f,
            auraColor = auraColor
        )
        val warmLampHint = Color(0xFFFFD89B)
        val primary = if (incensePrimary != null) {
            lerp(basePrimary, incensePrimary, 0.62f)
        } else {
            lerp(basePrimary, tintedHalo ?: warmLampHint, 0.28f)
        }
        val secondary = if (incenseSecondary != null) {
            lerp(baseSecondary, incenseSecondary, 0.62f)
        } else {
            lerp(baseSecondary, warmLampHint, 0.34f)
        }

        // Balanced placement across the glass, clear of extreme edges
        val nx = 0.16f + Random.nextFloat() * 0.68f
        val ny = 0.16f + Random.nextFloat() * 0.54f
        emitInkDissolve(
            normX = nx,
            normY = ny,
            isMajor = true,
            isUserTap = false,
            primaryColor = primary,
            secondaryColor = secondary,
            lampGentle = true
        )
    }

    fun emitInkDissolve(
        normX: Float,
        normY: Float,
        isMajor: Boolean,
        isUserTap: Boolean,
        primaryColor: Color,
        secondaryColor: Color,
        lampGentle: Boolean = false
    ) {
        val chosen = if (Random.nextBoolean()) primaryColor else secondaryColor
        val accent = if (chosen == primaryColor) secondaryColor else primaryColor

        // 1. Immediate organic watercolor bloom expanding outward
        activeBlooms.add(
            InkDissolveBloom(
                normX = normX,
                normY = normY,
                progress = 0f,
                durationSec = if (lampGentle) 3.4f else if (isMajor || isUserTap) 1.55f else 1.15f,
                maxRadiusRatio = if (lampGentle) 0.42f else if (isMajor || isUserTap) 0.44f else 0.24f,
                primaryColor = chosen,
                secondaryColor = accent,
                isMajor = isMajor || isUserTap
            )
        )
        while (activeBlooms.size > MAX_ACTIVE_BLOOMS) activeBlooms.removeAt(0)

        // 2. Bounded translucent wash blob with finite lifetime so background stays luminous and never muddy
        val blobTargetR = if (lampGentle) {
            0.44f + Random.nextFloat() * 0.20f
        } else if (isMajor || isUserTap) {
            0.50f + Random.nextFloat() * 0.22f
        } else {
            0.34f + Random.nextFloat() * 0.18f
        }
        washLayers.add(
            WatercolorWashBlob(
                normX = (normX + (Random.nextFloat() - 0.5f) * 0.14f).coerceIn(0.10f, 0.90f),
                normY = (normY + Random.nextFloat() * 0.08f).coerceIn(0.12f, 0.78f),
                radiusNorm = 0.06f,
                targetRadiusNorm = blobTargetR,
                ageSec = 0f,
                maxLifeSec = if (lampGentle) 48f + Random.nextFloat() * 14f else 42f,
                alpha = 0f,
                targetAlpha = if (lampGentle) 0.14f + Random.nextFloat() * 0.04f else if (isMajor || isUserTap) 0.19f else 0.12f,
                driftVx = (Random.nextFloat() - 0.5f) * 0.012f,
                driftVy = 0.008f + Random.nextFloat() * 0.012f,
                color = chosen,
                phase = Random.nextFloat() * (2f * PI.toFloat())
            )
        )
        // Strict upper bound (<= 5 concurrent washes) to prevent buildup/muddiness over hours
        while (washLayers.size > MAX_WASH_LAYERS) washLayers.removeAt(0)
        val maxSaturation = if (lampGentle) 0.56f else 0.85f
        tintSaturation = (tintSaturation + if (lampGentle) 0.12f else if (isMajor || isUserTap) 0.16f else 0.055f)
            .coerceAtMost(maxSaturation)

        // 3. Delicate falling watercolor ink pearls (bounded <= 24)
        val dropCount = when {
            lampGentle -> 3
            isUserTap -> 6
            isMajor -> 5
            else -> 2
        }
        repeat(dropCount) {
            droplets.add(
                FallingInkDroplet(
                    normX = (normX + (Random.nextFloat() - 0.5f) * 0.10f).coerceIn(0.06f, 0.94f),
                    normY = (normY + Random.nextFloat() * 0.02f).coerceIn(0.08f, 0.82f),
                    vxNorm = (Random.nextFloat() - 0.5f) * 0.024f,
                    vyNorm = 0.036f + Random.nextFloat() * 0.042f,
                    lifeSec = 2.8f + Random.nextFloat() * 1.4f,
                    maxLifeSec = 4.2f,
                    radiusDp = 2.4f + Random.nextFloat() * 2.8f,
                    swayPhase = Random.nextFloat() * (2f * PI.toFloat()),
                    color = if (Random.nextBoolean()) chosen else accent
                )
            )
        }
        while (droplets.size > MAX_DROPLETS) droplets.removeAt(0)
    }

    fun update(dt: Float, isRhythmActive: Boolean) {
        if (!isRhythmActive) {
            tintSaturation = (tintSaturation - dt * 0.25f).coerceAtLeast(0f)
        }

        val wIter = washLayers.iterator()
        while (wIter.hasNext()) {
            val w = wIter.next()
            w.ageSec += dt
            if (w.ageSec >= w.maxLifeSec) {
                wIter.remove()
                continue
            }
            w.radiusNorm += (w.targetRadiusNorm - w.radiusNorm) * (0.42f * dt).coerceAtMost(1f)
            w.normX = (w.normX + w.driftVx * dt).coerceIn(0.06f, 0.94f)
            w.normY = (w.normY + w.driftVy * dt).coerceIn(0.10f, 0.86f)

            // Smooth fade-in over first ~4s and serene fade-out over final ~10s
            val lifeRemaining = (w.maxLifeSec - w.ageSec).coerceAtLeast(0f)
            val fadeOutEnv = (lifeRemaining / 10f).coerceIn(0f, 1f)
            val fadeInEnv = (w.ageSec / 4.0f).coerceIn(0f, 1f)
            val desiredAlpha = if (isRhythmActive) w.targetAlpha * fadeInEnv * fadeOutEnv else 0f
            val rate = if (isRhythmActive) 1.3f else 2.2f
            w.alpha += (desiredAlpha - w.alpha) * (rate * dt).coerceAtMost(1f)
            if ((!isRhythmActive && w.alpha < 0.004f) || (lifeRemaining < 0.25f && w.alpha < 0.004f)) {
                wIter.remove()
            }
        }

        val bIter = activeBlooms.iterator()
        while (bIter.hasNext()) {
            val b = bIter.next()
            b.progress += dt / b.durationSec.coerceAtLeast(0.4f)
            if (b.progress >= 1f) bIter.remove()
        }

        val dIter = droplets.iterator()
        while (dIter.hasNext()) {
            val d = dIter.next()
            d.lifeSec -= dt
            if (d.lifeSec <= 0f) {
                dIter.remove()
            } else {
                d.normX += (d.vxNorm + sin(d.lifeSec * 3.0f + d.swayPhase) * 0.012f) * dt
                d.normY += d.vyNorm * dt
                d.vyNorm *= (1f - 0.16f * dt).coerceAtLeast(0.45f)
            }
        }
    }

    fun latestTrackedDropletPosition(width: Float, height: Float): Offset? {
        val drop = droplets.lastOrNull { it.lifeSec > 0.45f && it.normY < 0.75f } ?: return null
        return Offset(drop.normX * width, drop.normY * height)
    }

    companion object {
        private const val MAX_WASH_LAYERS = 5
        private const val MAX_ACTIVE_BLOOMS = 5
        private const val MAX_DROPLETS = 24
    }
}

fun DrawScope.drawAccumulatingWatercolorWash(
    washState: WatercolorTimeWashState,
    timePhase: TimeOfDayPhase,
    isNapping: Boolean,
    isFocusRunning: Boolean,
    focusProgress: Float,
    auraColor: AuraColor,
    timeSec: Float,
    incensePrimaryColor: Color? = null,
    incenseSecondaryColor: Color? = null
) {
    val isDark = isNapping || timePhase == TimeOfDayPhase.NIGHT
    val (basePrimary, baseSecondary) = resolveTimeInkPigments(
        timePhase = timePhase,
        isNapping = isNapping,
        isFocusRunning = isFocusRunning,
        focusProgress = focusProgress,
        auraColor = auraColor
    )
    val primary = incensePrimaryColor ?: basePrimary
    val secondary = incenseSecondaryColor ?: baseSecondary

    // Gradual incense progress wash filling the sanctuary over the 25-minute burn (zero digits!)
    val clampedProgress = focusProgress.coerceIn(0f, 1f)
    if (isFocusRunning && clampedProgress > 0.002f) {
        val fillAlpha = (0.04f + clampedProgress * (if (isDark) 0.20f else 0.16f)).coerceIn(0f, 0.24f)
        val risingEdge = (1f - (0.28f + clampedProgress * 0.72f)).coerceIn(0f, 1f)
        drawRect(
            brush = Brush.verticalGradient(
                colorStops = arrayOf(
                    0.0f to primary.copy(alpha = fillAlpha * (0.25f + clampedProgress * 0.65f)),
                    risingEdge to secondary.copy(alpha = fillAlpha * 0.55f),
                    1.0f to primary.copy(alpha = fillAlpha * 0.95f)
                )
            )
        )
    }

    // Subtle overall background glaze that deepens gracefully as more blooms dissolve
    if (washState.tintSaturation > 0.01f) {
        val glazeAlpha = washState.tintSaturation * (if (isDark) 0.16f else 0.14f)
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    primary.copy(alpha = glazeAlpha * 0.95f),
                    secondary.copy(alpha = glazeAlpha * 0.65f),
                    Color.Transparent
                )
            )
        )
    }

    // Persistent layered watercolor paint blooms drifting gently across the sky
    washState.washLayers.forEach { blob ->
        if (blob.alpha > 0.004f) {
            val cx = blob.normX * size.width + sin(timeSec * 0.35f + blob.phase) * 14f
            val cy = blob.normY * size.height + cos(timeSec * 0.28f + blob.phase) * 10f
            val r = (blob.radiusNorm * size.minDimension).coerceAtLeast(24f)
            val a = blob.alpha * (if (isDark) 0.92f else 1.0f)
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to blob.color.copy(alpha = a * 0.72f),
                        0.48f to blob.color.copy(alpha = a * 0.42f),
                        0.82f to blob.color.copy(alpha = a * 0.14f),
                        1.0f to Color.Transparent
                    ),
                    center = Offset(cx, cy),
                    radius = r
                ),
                radius = r,
                center = Offset(cx, cy)
            )
        }
    }

    // Expanding watercolor ink blooms right from newly dissolved digits
    washState.activeBlooms.forEach { bloom ->
        val p = bloom.progress.coerceIn(0f, 1f)
        val eased = 1f - (1f - p) * (1f - p)
        val fade = sin(p * PI.toFloat()).coerceIn(0f, 1f) * (1f - p * 0.35f)
        val cx = bloom.normX * size.width
        val cy = bloom.normY * size.height + eased * size.height * 0.035f
        val r = (size.minDimension * (0.045f + eased * bloom.maxRadiusRatio)).coerceAtLeast(16f)

        // Soft diffused pigment cloud
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to bloom.primaryColor.copy(alpha = 0.26f * fade),
                    0.55f to bloom.secondaryColor.copy(alpha = 0.15f * fade),
                    1.0f to Color.Transparent
                ),
                center = Offset(cx, cy),
                radius = r
            ),
            radius = r,
            center = Offset(cx, cy)
        )

        // Delicate capillary watercolor edge ring (the "coffee-ring" pigment border of real ink!)
        drawCircle(
            color = bloom.primaryColor.copy(alpha = (if (bloom.isMajor) 0.34f else 0.22f) * fade),
            radius = r * 0.78f,
            center = Offset(cx, cy),
            style = Stroke(width = (if (bloom.isMajor) 2.6f else 1.8f) * density * (1f - p * 0.5f))
        )
    }

    // Falling watercolor ink droplets
    washState.droplets.forEach { drop ->
        val ratio = (drop.lifeSec / drop.maxLifeSec).coerceIn(0f, 1f)
        val alpha = sin(ratio * PI.toFloat()).coerceIn(0f, 1f) * 0.78f
        val cx = drop.normX * size.width
        val cy = drop.normY * size.height
        val r = drop.radiusDp * density * (0.7f + ratio * 0.45f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = alpha * 0.7f),
                    drop.color.copy(alpha = alpha),
                    Color.Transparent
                ),
                center = Offset(cx, cy),
                radius = r * 2.1f
            ),
            radius = r * 2.1f,
            center = Offset(cx, cy)
        )
    }
}

// ============================================================================
// Seasonal Weather Ambience Engine & Renderer
// ============================================================================

private data class WeatherDrop(
    var normX: Float,
    var normY: Float,
    val speed: Float,
    val drift: Float,
    val sizeScale: Float,
    var angleRad: Float,
    val rotSpeed: Float,
    val phase: Float,
    val colorIndex: Int
)

private data class FloorRainRipple(
    val x: Float,
    val y: Float,
    var progress: Float,
    val maxWidth: Float
)

class SeasonalWeatherState {
    private val drops = List(34) { idx ->
        val rng = Random(idx * 313 + 71)
        WeatherDrop(
            normX = rng.nextFloat(),
            normY = rng.nextFloat(),
            speed = 0.55f + rng.nextFloat() * 0.85f,
            drift = (rng.nextFloat() - 0.5f) * 0.14f,
            sizeScale = 0.65f + rng.nextFloat() * 0.85f,
            angleRad = rng.nextFloat() * (2f * PI.toFloat()),
            rotSpeed = (if (idx % 2 == 0) 1f else -1f) * (0.6f + rng.nextFloat() * 1.3f),
            phase = rng.nextFloat() * (2f * PI.toFloat()),
            colorIndex = idx % 3
        )
    }
    private val rainRipples = mutableListOf<FloorRainRipple>()
    var rainShieldGlow: Float = 0f
        private set

    fun update(
        dt: Float,
        weather: WeatherAmbience,
        width: Float,
        height: Float,
        creatureCenter: Offset,
        creatureRadius: Float,
        floorY: Float
    ) {
        if (weather == WeatherAmbience.CLEAR || width <= 1f || height <= 1f) {
            rainShieldGlow = (rainShieldGlow - dt * 2.2f).coerceAtLeast(0f)
            rainRipples.clear()
            return
        }

        val activeCount = when (weather) {
            WeatherAmbience.GENTLE_RAIN, WeatherAmbience.WINTER_SNOW -> 34
            WeatherAmbience.SAKURA -> 22
            WeatherAmbience.AUTUMN_LEAVES, WeatherAmbience.FIREFLY_BREEZE -> 18
            WeatherAmbience.CLEAR -> 0
        }

        var rainHitDome = false
        for (i in 0 until activeCount) {
            val d = drops[i]
            d.angleRad += d.rotSpeed * dt
            when (weather) {
                WeatherAmbience.GENTLE_RAIN -> {
                    d.normY += d.speed * 0.68f * dt
                    d.normX -= d.speed * 0.11f * dt
                    val px = d.normX * width
                    val py = d.normY * height
                    // Detect gentle splash near Lumi's upper dome -> trigger luminous rain dew-shield!
                    if (hypot(px - creatureCenter.x, py - (creatureCenter.y - creatureRadius * 0.25f)) < creatureRadius * 1.18f &&
                        py < creatureCenter.y
                    ) {
                        rainHitDome = true
                        d.normY = -0.04f - Random.nextFloat() * 0.12f
                        d.normX = Random.nextFloat() * 1.12f
                    } else if (py >= floorY + (d.sizeScale - 0.5f) * 34f || d.normY > 1.02f) {
                        if (rainRipples.size < 12 && Random.nextFloat() < 0.35f) {
                            rainRipples.add(
                                FloorRainRipple(
                                    x = px.coerceIn(24f, width - 24f),
                                    y = floorY + (Random.nextFloat() - 0.4f) * 38f,
                                    progress = 0f,
                                    maxWidth = 34f + Random.nextFloat() * 38f
                                )
                            )
                        }
                        d.normY = -0.05f - Random.nextFloat() * 0.15f
                        d.normX = Random.nextFloat() * 1.15f
                    }
                    if (d.normX < -0.06f) d.normX = 1.06f
                }

                WeatherAmbience.SAKURA -> {
                    d.normY += d.speed * 0.085f * dt
                    d.normX += (0.042f + sin(d.angleRad * 1.1f + d.phase) * 0.032f) * dt
                    if (d.normY > 1.05f) {
                        d.normY = -0.05f
                        d.normX = Random.nextFloat()
                    }
                    if (d.normX > 1.06f) d.normX = -0.04f
                }

                WeatherAmbience.FIREFLY_BREEZE -> {
                    d.normX += (sin(d.angleRad * 0.7f + d.phase) * 0.024f + d.drift * 0.2f) * dt
                    d.normY += (cos(d.angleRad * 0.6f + d.phase) * 0.018f - 0.012f) * dt
                    if (d.normY < 0.06f) d.normY = 0.84f
                    if (d.normY > 0.88f) d.normY = 0.12f
                    if (d.normX < 0.04f) d.normX = 0.96f
                    if (d.normX > 0.96f) d.normX = 0.04f
                }

                WeatherAmbience.AUTUMN_LEAVES -> {
                    d.normY += d.speed * 0.095f * dt
                    d.normX += (sin(d.angleRad * 0.9f + d.phase) * 0.045f + 0.015f) * dt
                    if (d.normY > 1.06f) {
                        d.normY = -0.06f
                        d.normX = Random.nextFloat()
                    }
                    if (d.normX > 1.06f) d.normX = -0.04f
                    if (d.normX < -0.06f) d.normX = 1.04f
                }

                WeatherAmbience.WINTER_SNOW -> {
                    d.normY += d.speed * 0.065f * dt
                    d.normX += sin(d.angleRad * 0.7f + d.phase) * 0.022f * dt
                    if (d.normY > 1.05f) {
                        d.normY = -0.05f
                        d.normX = Random.nextFloat()
                    }
                    if (d.normX > 1.05f) d.normX = -0.03f
                    if (d.normX < -0.05f) d.normX = 1.03f
                }

                WeatherAmbience.CLEAR -> Unit
            }
        }

        val targetShield = if (weather == WeatherAmbience.GENTLE_RAIN && rainHitDome) 1f else 0f
        if (rainHitDome) {
            rainShieldGlow = maxOf(rainShieldGlow, 0.88f)
        } else {
            rainShieldGlow += (targetShield - rainShieldGlow) * (2.4f * dt).coerceAtMost(1f)
        }

        val rIter = rainRipples.iterator()
        while (rIter.hasNext()) {
            val r = rIter.next()
            r.progress += dt * 1.15f
            if (r.progress >= 1f) rIter.remove()
        }
    }

    fun nearestCuriousParticle(
        weather: WeatherAmbience,
        creatureCenter: Offset,
        width: Float,
        height: Float,
        maxDist: Float
    ): Offset? {
        if (weather == WeatherAmbience.CLEAR || weather == WeatherAmbience.GENTLE_RAIN) return null
        var best: Offset? = null
        var bestDist = maxDist
        val limit = if (weather == WeatherAmbience.SAKURA) 22 else 18
        for (i in 0 until limit) {
            val d = drops[i]
            val px = d.normX * width
            val py = d.normY * height
            val dist = hypot(px - creatureCenter.x, py - creatureCenter.y)
            if (dist < bestDist && dist > maxDist * 0.22f) {
                bestDist = dist
                best = Offset(px, py)
            }
        }
        return best
    }

    fun drawWeatherBackdropAndParticles(
        scope: DrawScope,
        weather: WeatherAmbience,
        timePhase: TimeOfDayPhase,
        isNapping: Boolean,
        auraColor: AuraColor,
        creatureCenter: Offset,
        creatureRadius: Float,
        timeSec: Float
    ) {
        if (weather == WeatherAmbience.CLEAR) return
        if (scope.size.width <= 1f || scope.size.height <= 1f) return
        with(scope) {
            val isDark = isNapping || timePhase == TimeOfDayPhase.NIGHT

        when (weather) {
            WeatherAmbience.GENTLE_RAIN -> {
                // Soft cool rain-mist veil
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF8CB6E8).copy(alpha = if (isDark) 0.08f else 0.12f),
                            Color.Transparent,
                            Color(0xFF7CA7E0).copy(alpha = if (isDark) 0.10f else 0.08f)
                        )
                    )
                )

                // Expanding concentric floor puddles / water ripples
                rainRipples.forEach { r ->
                    val p = r.progress.coerceIn(0f, 1f)
                    val alpha = (1f - p) * (if (isDark) 0.42f else 0.34f)
                    val w = r.maxWidth * (0.28f + p * 0.85f)
                    val h = w * 0.24f
                    drawOval(
                        color = (if (isDark) Color(0xFFBBD8FF) else Color(0xFF5D9CEB)).copy(alpha = alpha),
                        topLeft = Offset(r.x - w / 2f, r.y - h / 2f),
                        size = Size(w, h),
                        style = Stroke(width = 1.5f * density * (1f - p * 0.4f))
                    )
                }

                // Slender tilted silver-blue raindrops
                val dropColor = if (isDark) Color(0xFFCFE4FF) else Color(0xFF6FA8EE)
                for (i in 0 until 34) {
                    val d = drops[i]
                    val x = d.normX * size.width
                    val y = d.normY * size.height
                    val len = (11f + d.sizeScale * 12f) * density
                    val dx = -len * 0.16f
                    drawLine(
                        brush = Brush.linearGradient(
                            colors = listOf(Color.Transparent, dropColor.copy(alpha = 0.56f * d.sizeScale)),
                            start = Offset(x - dx, y - len),
                            end = Offset(x, y)
                        ),
                        start = Offset(x - dx, y - len),
                        end = Offset(x, y),
                        strokeWidth = 1.25f * density,
                        cap = StrokeCap.Round
                    )
                }

                // Delicate luminous rain dew-shield umbrella halo shimmering over Lumi's dome!
                val shieldAlpha = (0.18f + rainShieldGlow * 0.42f).coerceIn(0f, 0.65f)
                val arcRadius = creatureRadius * 1.30f
                val arcRectTopLeft = Offset(
                    creatureCenter.x - arcRadius,
                    creatureCenter.y - arcRadius * 1.06f
                )
                drawArc(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.White.copy(alpha = shieldAlpha * 0.92f),
                            auraColor.haloGlow.copy(alpha = shieldAlpha),
                            Color.White.copy(alpha = shieldAlpha * 0.92f),
                            Color.Transparent
                        ),
                        startX = creatureCenter.x - arcRadius,
                        endX = creatureCenter.x + arcRadius
                    ),
                    startAngle = 205f,
                    sweepAngle = 130f,
                    useCenter = false,
                    topLeft = arcRectTopLeft,
                    size = Size(arcRadius * 2f, arcRadius * 1.65f),
                    style = Stroke(width = 3.0f * density, cap = StrokeCap.Round)
                )
            }

            WeatherAmbience.SAKURA -> {
                val petalColors = listOf(
                    Color(0xFFFFC2D6),
                    Color(0xFFFFD8E6),
                    Color(0xFFFFAEC9)
                )
                for (i in 0 until 22) {
                    val d = drops[i]
                    val cx = d.normX * size.width
                    val cy = d.normY * size.height
                    val petalLen = (6.5f + d.sizeScale * 5.2f) * density
                    val petalW = petalLen * (0.48f + 0.18f * sin(d.angleRad * 1.7f))
                    val color = petalColors[d.colorIndex]
                    withTransform({
                        translate(left = cx, top = cy)
                        rotate(degrees = d.angleRad * (180f / PI.toFloat()), pivot = Offset.Zero)
                    }) {
                        val path = Path().apply {
                            moveTo(0f, -petalLen * 0.55f)
                            cubicTo(petalW, -petalLen * 0.35f, petalW * 0.8f, petalLen * 0.45f, 0f, petalLen * 0.62f)
                            cubicTo(-petalW * 0.8f, petalLen * 0.45f, -petalW, -petalLen * 0.35f, 0f, -petalLen * 0.55f)
                            close()
                        }
                        drawPath(
                            path = path,
                            color = color.copy(alpha = if (isDark) 0.72f else 0.84f)
                        )
                    }
                }
            }

            WeatherAmbience.FIREFLY_BREEZE -> {
                for (i in 0 until 18) {
                    val d = drops[i]
                    val cx = d.normX * size.width
                    val cy = d.normY * size.height
                    val glow = 0.25f + 0.75f * ((sin(timeSec * (1.8f + d.sizeScale) + d.phase) + 1f) * 0.5f)
                    val r = (3.4f + d.sizeScale * 4.5f) * density
                    val fireflyColor = if (d.colorIndex == 0) Color(0xFFFFE57F) else Color(0xFFD6FF8F)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.88f * glow),
                                fireflyColor.copy(alpha = (if (isDark) 0.68f else 0.48f) * glow),
                                Color.Transparent
                            ),
                            center = Offset(cx, cy),
                            radius = r * 2.5f
                        ),
                        radius = r * 2.5f,
                        center = Offset(cx, cy)
                    )
                }
            }

            WeatherAmbience.AUTUMN_LEAVES -> {
                val leafColors = listOf(
                    Color(0xFFE8874A),
                    Color(0xFFF2B650),
                    Color(0xFFD96452)
                )
                for (i in 0 until 18) {
                    val d = drops[i]
                    val cx = d.normX * size.width
                    val cy = d.normY * size.height
                    val len = (7.0f + d.sizeScale * 5.8f) * density
                    val w = len * 0.54f
                    val color = leafColors[d.colorIndex]
                    withTransform({
                        translate(left = cx, top = cy)
                        rotate(degrees = d.angleRad * (180f / PI.toFloat()), pivot = Offset.Zero)
                    }) {
                        val leaf = Path().apply {
                            moveTo(0f, -len * 0.65f)
                            quadraticTo(w, -len * 0.1f, 0f, len * 0.65f)
                            quadraticTo(-w, -len * 0.1f, 0f, -len * 0.65f)
                            close()
                        }
                        drawPath(
                            path = leaf,
                            color = color.copy(alpha = if (isDark) 0.72f else 0.82f)
                        )
                    }
                }
            }

            WeatherAmbience.WINTER_SNOW -> {
                val snowTint = if (isDark) Color(0xFFFFFFFF) else Color(0xFFDCEBFF)
                for (i in 0 until 34) {
                    val d = drops[i]
                    val cx = d.normX * size.width
                    val cy = d.normY * size.height
                    val r = (1.8f + d.sizeScale * 3.4f) * density
                    val alpha = (0.38f + d.sizeScale * 0.42f).coerceIn(0.30f, 0.86f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = alpha),
                                snowTint.copy(alpha = alpha * 0.55f),
                                Color.Transparent
                            ),
                            center = Offset(cx, cy),
                            radius = r * 1.8f
                        ),
                        radius = r * 1.8f,
                        center = Offset(cx, cy)
                    )
                }
            }

            WeatherAmbience.CLEAR -> Unit
        }
        }
    }
}

// ============================================================================
// Companion Rhythm Aura Rings (Focus Progress Ring & Synchronized Breath Ring)
// ============================================================================

fun DrawScope.drawFocusCompanionRing(
    center: Offset,
    baseRadius: Float,
    progress: Float,
    isBreak: Boolean,
    auraColor: AuraColor,
    timeSec: Float
) {
    val ringRadius = baseRadius * 1.46f
    val topLeft = Offset(center.x - ringRadius, center.y - ringRadius)
    val arcSize = Size(ringRadius * 2f, ringRadius * 2f)
    val accent = if (isBreak) Color(0xFF66DFBA) else lerp(auraColor.haloGlow, Color(0xFFFFD37A), progress)

    // Quiet frosted track ring
    drawCircle(
        color = accent.copy(alpha = 0.16f),
        radius = ringRadius,
        center = center,
        style = Stroke(width = 3.2f * density)
    )

    // Luminous remaining/elapsed sweep arc
    val sweep = (progress.coerceIn(0f, 1f) * 360f).coerceAtLeast(4f)
    drawArc(
        brush = Brush.sweepGradient(
            colors = listOf(
                accent.copy(alpha = 0.42f),
                Color.White.copy(alpha = 0.88f),
                accent.copy(alpha = 0.92f),
                accent.copy(alpha = 0.42f)
            ),
            center = center
        ),
        startAngle = -90f,
        sweepAngle = sweep,
        useCenter = false,
        topLeft = topLeft,
        size = arcSize,
        style = Stroke(width = 4.2f * density, cap = StrokeCap.Round)
    )

    // Gentle glowing pearl orbiting at the leading edge of the focus arc
    val tipRad = ((-90f + sweep) * (PI.toFloat() / 180f))
    val tip = Offset(
        center.x + cos(tipRad) * ringRadius,
        center.y + sin(tipRad) * ringRadius
    )
    val pulse = 0.85f + 0.15f * sin(timeSec * 3.2f)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color.White, accent.copy(alpha = 0.55f), Color.Transparent),
            center = tip,
            radius = 12f * density * pulse
        ),
        radius = 12f * density * pulse,
        center = tip
    )
}

fun DrawScope.drawBreathingGuideRing(
    center: Offset,
    baseRadius: Float,
    phase: BreathingPhase,
    phaseProgress: Float,
    auraColor: AuraColor,
    timeSec: Float
) {
    val eased = 0.5f - 0.5f * cos(phaseProgress.coerceIn(0f, 1f) * PI.toFloat())
    val expansion = when (phase) {
        BreathingPhase.INHALE -> 1.18f + eased * 0.56f
        BreathingPhase.HOLD -> 1.74f + sin(timeSec * 2.6f) * 0.03f
        BreathingPhase.EXHALE -> 1.74f - eased * 0.56f
    }
    val ringColor = when (phase) {
        BreathingPhase.INHALE -> auraColor.haloGlow
        BreathingPhase.HOLD -> Color(0xFFFFE599)
        BreathingPhase.EXHALE -> Color(0xFF7BE8D8)
    }

    // Dual concentric silky breathing ripples
    for (layer in 0..1) {
        val r = baseRadius * (expansion + layer * 0.16f)
        val alpha = if (layer == 0) 0.44f else 0.22f
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.72f to Color.Transparent,
                    0.92f to ringColor.copy(alpha = alpha * 0.45f),
                    1.0f to Color.Transparent
                ),
                center = center,
                radius = r
            ),
            radius = r,
            center = center
        )
        drawCircle(
            color = Color.White.copy(alpha = alpha * 0.85f),
            radius = r * 0.94f,
            center = center,
            style = Stroke(width = (if (layer == 0) 2.8f else 1.6f) * density)
        )
    }
}
