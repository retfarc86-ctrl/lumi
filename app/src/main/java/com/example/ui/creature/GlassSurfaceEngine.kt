package com.example.ui.creature

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.example.data.TimeOfDayPhase
import com.example.data.WeatherAmbience
import com.example.sensory.LiveWeatherCondition
import com.example.sensory.LiveWeatherSnapshot
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

data class GlassKnockRipple(
    val x: Float,
    val y: Float,
    var ageSec: Float = 0f,
    val maxAgeSec: Float = 0.96f
)

/**
 * Independent transient breath condensation halo emitted when Lumi approaches the front glass
 * during GLASS_PEEK. Completely decoupled from weather fog and session wipe suppression.
 */
data class GlassPeekBreathPuff(
    val normX: Float,
    val normY: Float,
    var ageSec: Float = 0f,
    val maxAgeSec: Float = 3.6f,
    val radiusRatio: Float = 0.14f
)

data class GlassRaindrop(
    var normX: Float,
    var normY: Float,
    var speedY: Float,
    var radiusDp: Float,
    var slidePauseSec: Float,
    var phase: Float
)

internal fun shouldSeedWeatherFog(
    weatherAmbience: WeatherAmbience,
    liveWeather: LiveWeatherSnapshot?,
    timePhase: TimeOfDayPhase,
    randomRoll: () -> Float = { Random.nextFloat() }
): Boolean = when {
    liveWeather != null && liveWeather.isFresh() -> liveWeather.supportsCondensation(timePhase)
    weatherAmbience == WeatherAmbience.GENTLE_RAIN || weatherAmbience == WeatherAmbience.WINTER_SNOW -> true
    timePhase == TimeOfDayPhase.MORNING -> randomRoll() < 0.34f
    else -> randomRoll() < 0.16f
}

/**
 * Dirty-updated low-resolution offscreen Bitmap condensation layer (80x144, ~45KB)
 * rendered with hardware bilinear filtering for silky-smooth wiping at 60fps.
 */
class WeatherFogLayer {
    private val densityGrid = FloatArray(GRID_W * GRID_H)
    private val pixelBuffer = IntArray(GRID_W * GRID_H)
    private val bitmap: Bitmap = Bitmap.createBitmap(GRID_W, GRID_H, Bitmap.Config.ARGB_8888)
    val imageBitmap: ImageBitmap = bitmap.asImageBitmap()

    var hasActiveFog: Boolean = false
        private set
    var sessionWipedClear: Boolean = false
        private set
    var wipedAmountCumulative: Float = 0f
        private set
    var lastWipedNormPos: Offset? = null
        private set
    var initialTotalMass: Float = 0f
        private set

    private var clearingFadeActive: Boolean = false
    private var clearingFadeMultiplier: Float = 1f
    private var isDirty: Boolean = false
    private var lastToneR: Int = -1
    private var lastToneG: Int = -1
    private var lastToneB: Int = -1
    private var lastMaxAlpha: Float = -1f
    private var initializedForSession: Boolean = false
    private var seededWithLiveWeather: Boolean = false

    fun maybeSeedForSession(
        weatherAmbience: WeatherAmbience,
        liveWeather: LiveWeatherSnapshot?,
        timePhase: TimeOfDayPhase
    ) {
        if (sessionWipedClear || hasActiveFog) return
        val hasFreshLive = liveWeather != null && liveWeather.isFresh()
        if (initializedForSession && !(hasFreshLive && !seededWithLiveWeather)) return
        initializedForSession = true
        if (hasFreshLive) seededWithLiveWeather = true

        val weatherSuggestsFog = shouldSeedWeatherFog(
            weatherAmbience = weatherAmbience,
            liveWeather = liveWeather,
            timePhase = timePhase
        )
        if (!weatherSuggestsFog) return

        // Partial, gentle organic condensation concentrated near glass edges & corners
        val phaseA = Random.nextFloat() * 6.28f
        val phaseB = Random.nextFloat() * 6.28f
        val focusCornerX = if (Random.nextBoolean()) 0.20f else 0.80f
        val focusCornerY = if (Random.nextBoolean()) 0.24f else 0.72f
        val baseStrength = when {
            liveWeather?.condition == LiveWeatherCondition.RAIN || liveWeather?.condition == LiveWeatherCondition.STORM -> 0.88f
            weatherAmbience == WeatherAmbience.GENTLE_RAIN || weatherAmbience == WeatherAmbience.WINTER_SNOW -> 0.84f
            else -> 0.68f
        }

        var mass = 0f
        for (y in 0 until GRID_H) {
            val ny = y.toFloat() / (GRID_H - 1).toFloat()
            val edgeY = ((ny - 0.5f) * 2f).let { it * it }
            for (x in 0 until GRID_W) {
                val nx = x.toFloat() / (GRID_W - 1).toFloat()
                val edgeX = ((nx - 0.5f) * 2f).let { it * it }
                val borderWeight = (edgeX * 0.58f + edgeY * 0.64f).coerceIn(0f, 1.15f)
                val patchDist = hypot(nx - focusCornerX, (ny - focusCornerY) * 1.15f)
                val cornerPatch = (1f - (patchDist / 0.72f)).coerceIn(0f, 1f) * 0.62f
                val cloudWave = (sin(nx * 5.2f + phaseA) * cos(ny * 4.4f + phaseB) + 1f) * 0.5f
                val fineWave = (sin((nx * 9.5f - ny * 7.2f) + phaseB) + 1f) * 0.5f

                // Keep central viewing window delicately misty so Lumi stays clearly recognizable behind the glass
                val raw = (0.14f + borderWeight * 0.42f + cornerPatch + cloudWave * 0.22f + fineWave * 0.09f) *
                    baseStrength
                val value = raw.coerceIn(0f, 0.92f)
                densityGrid[y * GRID_W + x] = value
                mass += value
            }
        }
        initialTotalMass = mass.coerceAtLeast(1f)
        wipedAmountCumulative = 0f
        clearingFadeActive = false
        clearingFadeMultiplier = 1f
        hasActiveFog = mass > 10f
        isDirty = true
    }

    /**
     * Erases fog smoothly beneath the user's finger. Returns how much mist was wiped on this stroke.
     */
    fun wipeAt(normX: Float, normY: Float, radiusNormX: Float = 0.145f): Float {
        if (!hasActiveFog || sessionWipedClear) return 0f
        val cx = (normX.coerceIn(0f, 1f) * (GRID_W - 1))
        val cy = (normY.coerceIn(0f, 1f) * (GRID_H - 1))
        val rx = (radiusNormX * GRID_W).coerceAtLeast(4f)
        val ry = rx * (GRID_W.toFloat() / GRID_H.toFloat()) * 1.0f // circular in screen space (aspect ~9:16)
        // Since bitmap is 80x144 (~9:16), rx in pixels ~= ry in pixels for circular brush on portrait screens
        val radiusCells = rx
        val minX = (cx - radiusCells).toInt().coerceIn(0, GRID_W - 1)
        val maxX = (cx + radiusCells).toInt().coerceIn(0, GRID_W - 1)
        val minY = (cy - radiusCells).toInt().coerceIn(0, GRID_H - 1)
        val maxY = (cy + radiusCells).toInt().coerceIn(0, GRID_H - 1)
        val rSq = radiusCells * radiusCells

        var removed = 0f
        for (y in minY..maxY) {
            val dy = y - cy
            val dySq = dy * dy
            val rowOffset = y * GRID_W
            for (x in minX..maxX) {
                val dx = x - cx
                val dSq = dx * dx + dySq
                if (dSq >= rSq) continue
                val idx = rowOffset + x
                val cur = densityGrid[idx]
                if (cur <= 0.005f) continue
                val t = 1f - sqrt(dSq) / radiusCells
                val smoothFalloff = t * t * (3f - 2f * t)
                val next = (cur * (1f - smoothFalloff * 0.92f)).coerceAtLeast(0f)
                val delta = cur - next
                if (delta > 0.002f) {
                    densityGrid[idx] = next
                    removed += delta
                }
            }
        }

        if (removed > 0.05f) {
            wipedAmountCumulative += removed
            lastWipedNormPos = Offset(normX.coerceIn(0.12f, 0.88f), normY.coerceIn(0.16f, 0.80f))
            isDirty = true

            // Once user wipes ~34% of the misty layer, gently clear the remaining fringes for the session
            if (!clearingFadeActive && wipedAmountCumulative >= initialTotalMass * 0.34f) {
                clearingFadeActive = true
            }
        }
        return removed
    }

    fun currentDensityRatio(): Float {
        if (!hasActiveFog || sessionWipedClear) return 0f
        val remaining = (initialTotalMass - wipedAmountCumulative).coerceAtLeast(0f)
        return (remaining / initialTotalMass.coerceAtLeast(1f) * clearingFadeMultiplier).coerceIn(0f, 1f)
    }

    fun update(
        dt: Float,
        timePhase: TimeOfDayPhase,
        isNapping: Boolean,
        ambientDarkness: Float
    ) {
        if (!hasActiveFog) return

        if (clearingFadeActive) {
            clearingFadeMultiplier = (clearingFadeMultiplier - dt * 0.72f).coerceAtLeast(0f)
            isDirty = true
            if (clearingFadeMultiplier <= 0.005f) {
                hasActiveFog = false
                sessionWipedClear = true
                clearingFadeActive = false
                isDirty = false
                return
            }
        }

        // Adapt mist tint & brightness to night/dark-room so Step 3's dark-room nightlight stays soothing
        val isNight = isNapping || timePhase == TimeOfDayPhase.NIGHT
        val dark = ambientDarkness.coerceIn(0f, 1f)
        val nightBlend = if (isNight) 1f else (dark * 0.85f).coerceIn(0f, 1f)

        val dayR = if (timePhase == TimeOfDayPhase.DUSK) 252 else 236
        val dayG = if (timePhase == TimeOfDayPhase.DUSK) 240 else 245
        val dayB = if (timePhase == TimeOfDayPhase.DUSK) 238 else 255

        // Soft indigo-moonlight tone for night / dark rooms (#9BB4DC)
        val nightR = 156
        val nightG = 180
        val nightB = 222

        val r = (dayR + (nightR - dayR) * nightBlend).roundToInt().coerceIn(0, 255)
        val g = (dayG + (nightG - dayG) * nightBlend).roundToInt().coerceIn(0, 255)
        val b = (dayB + (nightB - dayB) * nightBlend).roundToInt().coerceIn(0, 255)
        val maxAlpha = (0.48f - nightBlend * 0.22f).coerceIn(0.22f, 0.48f) * clearingFadeMultiplier

        if (kotlin.math.abs(r - lastToneR) >= 4 ||
            kotlin.math.abs(g - lastToneG) >= 4 ||
            kotlin.math.abs(b - lastToneB) >= 4 ||
            kotlin.math.abs(maxAlpha - lastMaxAlpha) >= 0.015f
        ) {
            isDirty = true
        }

        if (isDirty) {
            lastToneR = r
            lastToneG = g
            lastToneB = b
            lastMaxAlpha = maxAlpha
            val rgb = (r shl 16) or (g shl 8) or b
            for (i in densityGrid.indices) {
                val a = (densityGrid[i] * maxAlpha * 255f).toInt().coerceIn(0, 255)
                pixelBuffer[i] = (a shl 24) or rgb
            }
            bitmap.setPixels(pixelBuffer, 0, GRID_W, 0, 0, GRID_W, GRID_H)
            isDirty = false
        }
    }

    companion object {
        private const val GRID_W = 80
        private const val GRID_H = 144
    }
}

/**
 * Holds all front-glass physical surface states: dirty-updated weather fog,
 * independent GLASS_PEEK breath puff, double-knock glass ripples, front-glass raindrops,
 * and distant muted storm flash timing.
 */
class GlassSurfaceState {
    val weatherFog = WeatherFogLayer()
    val knockRipples = mutableListOf<GlassKnockRipple>()
    val raindrops = mutableListOf<GlassRaindrop>()
    var breathPuff: GlassPeekBreathPuff? = null
        private set

    var stormFlashAlpha: Float = 0f
        private set
    private var nextStormFlashSec: Float = 11f
    var stormBlinkTrigger: Boolean = false
        private set

    fun emitKnockRipple(pos: Offset) {
        knockRipples.add(GlassKnockRipple(x = pos.x, y = pos.y))
        while (knockRipples.size > 6) knockRipples.removeAt(0)
    }

    /**
     * Emits a delicate transient breath halo on the front glass when Lumi peeks closely.
     * Works independently even if weather condensation was wiped clear this session.
     */
    fun emitGlassPeekBreath(normX: Float, normY: Float) {
        breathPuff = GlassPeekBreathPuff(
            normX = normX.coerceIn(0.18f, 0.82f),
            normY = normY.coerceIn(0.22f, 0.72f),
            ageSec = 0f,
            maxAgeSec = 3.6f,
            radiusRatio = 0.135f
        )
    }

    fun featuredRaindropOffset(width: Float, height: Float): Offset? {
        val drop = raindrops.firstOrNull { it.normY in 0.14f..0.72f && it.slidePauseSec <= 0f }
            ?: return null
        return Offset(drop.normX * width, drop.normY * height)
    }

    fun update(
        dt: Float,
        timePhase: TimeOfDayPhase,
        isNapping: Boolean,
        ambientDarkness: Float,
        weatherAmbience: WeatherAmbience,
        liveWeather: LiveWeatherSnapshot?,
        tiltX: Float
    ) {
        weatherFog.maybeSeedForSession(
            weatherAmbience = weatherAmbience,
            liveWeather = liveWeather,
            timePhase = timePhase
        )
        weatherFog.update(
            dt = dt,
            timePhase = timePhase,
            isNapping = isNapping,
            ambientDarkness = ambientDarkness
        )

        // Update independent GLASS_PEEK breath puff
        val puff = breathPuff
        if (puff != null) {
            puff.ageSec += dt
            if (puff.ageSec >= puff.maxAgeSec) {
                breathPuff = null
            }
        }

        // Update glass knock ripples
        val ripIter = knockRipples.iterator()
        while (ripIter.hasNext()) {
            val r = ripIter.next()
            r.ageSec += dt
            if (r.ageSec >= r.maxAgeSec) ripIter.remove()
        }

        // Update front-glass raindrops on rainy / stormy weather (max 10 subtle drops)
        val isRainy = weatherAmbience == WeatherAmbience.GENTLE_RAIN ||
            (liveWeather?.isFresh() == true &&
                (liveWeather.condition == LiveWeatherCondition.RAIN || liveWeather.condition == LiveWeatherCondition.STORM))
        if (isRainy) {
            while (raindrops.size < MAX_GLASS_RAINDROPS) {
                raindrops.add(
                    GlassRaindrop(
                        normX = 0.08f + Random.nextFloat() * 0.84f,
                        normY = Random.nextFloat() * 0.82f,
                        speedY = 0.032f + Random.nextFloat() * 0.048f,
                        radiusDp = 2.6f + Random.nextFloat() * 3.0f,
                        slidePauseSec = Random.nextFloat() * 2.4f,
                        phase = Random.nextFloat() * 6.28f
                    )
                )
            }
            for (drop in raindrops) {
                if (drop.slidePauseSec > 0f) {
                    drop.slidePauseSec -= dt
                } else {
                    drop.normY += drop.speedY * dt
                    drop.normX = (drop.normX + tiltX * 0.018f * dt + sin(drop.normY * 18f + drop.phase) * 0.003f * dt)
                        .coerceIn(0.05f, 0.95f)
                    if (Random.nextFloat() < 0.015f) {
                        drop.slidePauseSec = 0.45f + Random.nextFloat() * 1.4f
                    }
                    if (drop.normY > 1.04f) {
                        drop.normY = -0.04f - Random.nextFloat() * 0.14f
                        drop.normX = 0.08f + Random.nextFloat() * 0.84f
                        drop.speedY = 0.032f + Random.nextFloat() * 0.052f
                        drop.slidePauseSec = 0.3f + Random.nextFloat() * 1.6f
                    }
                }
            }
        } else if (raindrops.isNotEmpty()) {
            // Gently let existing drops slide off when rain stops
            val iter = raindrops.iterator()
            while (iter.hasNext()) {
                val drop = iter.next()
                drop.normY += 0.12f * dt
                if (drop.normY > 1.05f) iter.remove()
            }
        }

        // Distant, quiet storm shimmer (silent, subtle max ~13% flash every 12-22s)
        stormBlinkTrigger = false
        val isStorm = liveWeather?.isFresh() == true && liveWeather.condition == LiveWeatherCondition.STORM
        if (isStorm) {
            nextStormFlashSec -= dt
            if (nextStormFlashSec <= 0f) {
                stormFlashAlpha = 0.13f
                nextStormFlashSec = 13f + Random.nextFloat() * 11f
                stormBlinkTrigger = true
            }
        }
        if (stormFlashAlpha > 0f) {
            stormFlashAlpha = (stormFlashAlpha - dt * 0.42f).coerceAtLeast(0f)
        }
    }

    companion object {
        private const val MAX_GLASS_RAINDROPS = 10
    }
}

/**
 * Draws the subtle atmospheric real-weather sky veils (overcast cloud wash, distant silent storm flash).
 */
fun DrawScope.drawRealWeatherSkyModifiers(
    liveWeather: LiveWeatherSnapshot?,
    timePhase: TimeOfDayPhase,
    isNapping: Boolean,
    stormFlashAlpha: Float,
    timeSec: Float
) {
    if (size.width <= 1f || size.height <= 1f) return
    val fresh = liveWeather?.takeIf { it.isFresh() } ?: return
    val isNight = isNapping || timePhase == TimeOfDayPhase.NIGHT

    if (fresh.condition == LiveWeatherCondition.CLOUDY || fresh.condition == LiveWeatherCondition.STORM) {
        val veilColor = if (isNight) Color(0xFF1D2C49) else Color(0xFFD5E1F0)
        val veilAlpha = when {
            fresh.condition == LiveWeatherCondition.STORM && isNight -> 0.24f
            fresh.condition == LiveWeatherCondition.STORM -> 0.22f
            isNight -> 0.15f
            else -> 0.18f
        }
        val drift = sin(timeSec * 0.14f) * size.width * 0.04f
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    veilColor.copy(alpha = veilAlpha),
                    veilColor.copy(alpha = veilAlpha * 0.42f),
                    Color.Transparent
                )
            )
        )
        // Soft high overcast silk band
        val bandY = size.height * 0.19f
        val bandW = size.width * 0.92f
        val bandH = size.height * 0.16f
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(
                    (if (isNight) Color(0xFF6B85B3) else Color.White).copy(alpha = veilAlpha * 0.72f),
                    Color.Transparent
                ),
                center = Offset(size.width * 0.5f + drift, bandY),
                radius = bandW * 0.54f
            ),
            topLeft = Offset(size.width * 0.5f + drift - bandW * 0.5f, bandY - bandH * 0.5f),
            size = Size(bandW, bandH)
        )
    }

    if (stormFlashAlpha > 0.004f) {
        val flashCenter = Offset(size.width * 0.72f, size.height * 0.14f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFEAF3FF).copy(alpha = stormFlashAlpha),
                    Color(0xFF9AC0FF).copy(alpha = stormFlashAlpha * 0.45f),
                    Color.Transparent
                ),
                center = flashCenter,
                radius = size.maxDimension * 0.78f
            ),
            radius = size.maxDimension * 0.78f,
            center = flashCenter
        )
    }
}

/**
 * Draws front-glass physical effects above Lumi: translucent raindrops, bilinear weather fog bitmap,
 * independent GLASS_PEEK breath halo, and crisp double-knock glass ripples.
 */
fun DrawScope.drawFrontGlassPhysics(
    glass: GlassSurfaceState,
    timePhase: TimeOfDayPhase,
    isNapping: Boolean,
    ambientDarkness: Float
) {
    if (size.width <= 1f || size.height <= 1f) return
    val isNight = isNapping || timePhase == TimeOfDayPhase.NIGHT
    val darkScale = 1f - (if (isNight) 0.32f else ambientDarkness.coerceIn(0f, 1f) * 0.25f)

    // 1. Translucent front-glass raindrops with delicate specular bead
    if (glass.raindrops.isNotEmpty()) {
        for (drop in glass.raindrops) {
            val cx = drop.normX * size.width
            val cy = drop.normY * size.height
            val r = drop.radiusDp * density
            val dropColor = if (isNight) Color(0xFFBDD4F6) else Color(0xFFEEF6FF)
            // Soft elongated teardrop sheen
            drawOval(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.34f * darkScale),
                        dropColor.copy(alpha = 0.18f * darkScale),
                        Color.Transparent
                    ),
                    center = Offset(cx - r * 0.22f, cy - r * 0.25f),
                    radius = r * 1.45f
                ),
                topLeft = Offset(cx - r, cy - r * 1.28f),
                size = Size(r * 2f, r * 2.56f)
            )
            // Subtle bottom rim refraction
            drawCircle(
                color = Color.White.copy(alpha = 0.28f * darkScale),
                radius = r * 0.34f,
                center = Offset(cx - r * 0.24f, cy - r * 0.36f)
            )
        }
    }

    // 2. Dirty-updated low-resolution condensation bitmap with hardware bilinear filtering
    if (glass.weatherFog.hasActiveFog) {
        val dstW = size.width.roundToInt().coerceAtLeast(1)
        val dstH = size.height.roundToInt().coerceAtLeast(1)
        drawImage(
            image = glass.weatherFog.imageBitmap,
            dstOffset = IntOffset.Zero,
            dstSize = IntSize(dstW, dstH),
            filterQuality = FilterQuality.Low
        )
    }

    // 3. Independent GLASS_PEEK tiny breath puff (decoupled from weather fog)
    val puff = glass.breathPuff
    if (puff != null) {
        val p = (puff.ageSec / puff.maxAgeSec).coerceIn(0f, 1f)
        val env = when {
            p < 0.18f -> p / 0.18f
            else -> {
                val tail = (p - 0.18f) / 0.82f
                (1f - tail) * (1f - tail)
            }
        }
        val puffCenter = Offset(puff.normX * size.width, puff.normY * size.height)
        val puffRadius = (size.minDimension * puff.radiusRatio * (0.78f + p * 0.34f)).coerceAtLeast(1f)
        val puffTint = if (isNight) Color(0xFFA9C3EB) else Color(0xFFF2F7FF)
        val peakAlpha = if (isNight) 0.24f else 0.34f
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to puffTint.copy(alpha = peakAlpha * env),
                    0.52f to puffTint.copy(alpha = peakAlpha * 0.56f * env),
                    1.0f to Color.Transparent
                ),
                center = puffCenter,
                radius = puffRadius
            ),
            radius = puffRadius,
            center = puffCenter
        )
    }

    // 4. Crisp double-knock glass ripples
    for (ripple in glass.knockRipples) {
        val p = (ripple.ageSec / ripple.maxAgeSec).coerceIn(0f, 1f)
        val center = Offset(ripple.x, ripple.y)
        val ringColor = if (isNight) Color(0xFFD6E7FF) else Color(0xFFFFFFFF)
        val fade1 = (1f - p) * (1f - p)
        val r1 = (10f + p * 64f) * density
        drawCircle(
            color = ringColor.copy(alpha = 0.56f * fade1),
            radius = r1,
            center = center,
            style = Stroke(width = (1.6f - 0.8f * p) * density)
        )
        // Secondary knock echo ring slightly delayed
        val p2 = ((p - 0.14f) / 0.86f).coerceIn(0f, 1f)
        if (p2 > 0f) {
            val fade2 = (1f - p2) * (1f - p2)
            val r2 = (8f + p2 * 52f) * density
            drawCircle(
                color = ringColor.copy(alpha = 0.42f * fade2),
                radius = r2,
                center = center,
                style = Stroke(width = (1.3f - 0.6f * p2) * density)
            )
        }
    }
}
