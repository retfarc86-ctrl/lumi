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
import com.example.data.AuraColor
import com.example.data.TimeOfDayPhase
import com.example.sensory.LunarPhaseInfo
import com.example.sensory.computeLunarPhase
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

data class BokehOrb(
    val normX: Float,
    val normY: Float,
    val radiusDp: Float,
    val driftSpeed: Float,
    val phase: Float,
    val depth: Float
)

data class InternalOrbMote(
    val angleOffset: Float,
    val orbitRadiusRatio: Float,
    val speed: Float,
    val sizeRatio: Float,
    val phase: Float
)

data class ShootingStarState(
    var active: Boolean = false,
    var startX: Float = 0.72f,
    var startY: Float = 0.14f,
    var dx: Float = -0.34f,
    var dy: Float = 0.16f,
    var progress: Float = 0f,
    var duration: Float = 0.95f,
    var nextInSec: Float = 5.5f
) {
    fun update(dt: Float, isNightSky: Boolean) {
        if (!isNightSky) {
            active = false
            progress = 0f
            nextInSec = nextInSec.coerceAtMost(4.5f)
            return
        }
        if (active) {
            progress += dt / duration.coerceAtLeast(0.35f)
            if (progress >= 1f) {
                active = false
                progress = 0f
                nextInSec = 7.5f + Random.nextFloat() * 9.5f
            }
        } else {
            nextInSec -= dt
            if (nextInSec <= 0f) {
                active = true
                progress = 0f
                val leftToRight = Random.nextBoolean()
                startX = if (leftToRight) 0.12f + Random.nextFloat() * 0.35f else 0.52f + Random.nextFloat() * 0.36f
                startY = 0.08f + Random.nextFloat() * 0.18f
                val horiz = 0.24f + Random.nextFloat() * 0.18f
                dx = if (leftToRight) horiz else -horiz
                dy = 0.10f + Random.nextFloat() * 0.10f
                duration = 0.78f + Random.nextFloat() * 0.38f
            }
        }
    }
}

fun createDefaultBokehOrbs(): List<BokehOrb> = List(10) { idx ->
    val rng = Random(idx * 211 + 37)
    BokehOrb(
        normX = 0.08f + rng.nextFloat() * 0.84f,
        normY = 0.10f + rng.nextFloat() * 0.76f,
        radiusDp = 14f + rng.nextFloat() * 28f,
        driftSpeed = 0.14f + rng.nextFloat() * 0.26f,
        phase = rng.nextFloat() * (2f * PI.toFloat()),
        depth = 0.35f + rng.nextFloat() * 0.65f
    )
}

fun createDefaultInternalMotes(): List<InternalOrbMote> = List(7) { idx ->
    val rng = Random(idx * 173 + 19)
    InternalOrbMote(
        angleOffset = rng.nextFloat() * (2f * PI.toFloat()),
        orbitRadiusRatio = 0.22f + rng.nextFloat() * 0.44f,
        speed = (if (idx % 2 == 0) 1f else -1f) * (0.28f + rng.nextFloat() * 0.36f),
        sizeRatio = 0.022f + rng.nextFloat() * 0.026f,
        phase = rng.nextFloat() * (2f * PI.toFloat())
    )
}

fun DrawScope.drawPoeticCircadianSky(
    aura: AuraColor,
    timePhase: TimeOfDayPhase,
    isNapping: Boolean,
    timeSec: Float,
    motes: List<AmbientMote>,
    bokehOrbs: List<BokehOrb>,
    creatureCenter: Offset,
    floorY: Float,
    parallaxOffset: Offset = Offset.Zero,
    shootingStar: ShootingStarState? = null,
    ambientDarkness: Float = 0f,
    mannerCalmFactor: Float = 0f,
    lunarPhase: LunarPhaseInfo = computeLunarPhase(),
    showCreatureBloom: Boolean = true
) {
    if (size.width <= 1f || size.height <= 1f) return
    val darkFactor = ambientDarkness.coerceIn(0f, 1f)
    val isNightSky = isNapping || timePhase == TimeOfDayPhase.NIGHT
    val bgColors = when {
        isNapping -> listOf(Color(0xFF0D1424), Color(0xFF141F36), Color(0xFF1C2A48))
        timePhase == TimeOfDayPhase.NIGHT -> listOf(Color(0xFF111A2E), Color(0xFF192642), Color(0xFF233458))
        timePhase == TimeOfDayPhase.MORNING -> listOf(Color(0xFFF3F9FF), Color(0xFFEAF5FF), Color(0xFFE0EEFF))
        timePhase == TimeOfDayPhase.DAY -> listOf(Color(0xFFFFFFFF), Color(0xFFF8FBFF), Color(0xFFEEF5FE))
        else -> listOf(Color(0xFFFFF7F0), Color(0xFFFDEEE8), Color(0xFFF8E3EC))
    }

    drawRect(brush = Brush.verticalGradient(colors = bgColors))

    // Delicate dark-room settling veil (capped at <=16% during daytime so slightly dim rooms never look muddy)
    if (darkFactor > 0.005f) {
        val veilAlpha = if (isNightSky) darkFactor * 0.14f else darkFactor * 0.16f
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF0B1222).copy(alpha = veilAlpha * 1.05f),
                    Color(0xFF111C33).copy(alpha = veilAlpha * 0.85f)
                )
            )
        )
    }

    // Upper atmospheric wash
    val skyCenter = Offset(
        size.width * 0.78f + parallaxOffset.x * 0.45f,
        size.height * 0.12f + parallaxOffset.y * 0.35f
    )
    val skyAccent = when {
        isNapping -> Color(0xFF6B93E8).copy(alpha = 0.22f)
        timePhase == TimeOfDayPhase.NIGHT -> Color(0xFF84A8FF).copy(alpha = 0.24f)
        timePhase == TimeOfDayPhase.MORNING -> Color(0xFF7FD5FF).copy(alpha = 0.22f)
        timePhase == TimeOfDayPhase.DUSK -> Color(0xFFFFA585).copy(alpha = 0.25f)
        else -> aura.haloGlow.copy(alpha = 0.10f)
    }
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(skyAccent, Color.Transparent),
            center = skyCenter,
            radius = size.minDimension * 0.74f
        ),
        radius = size.minDimension * 0.74f,
        center = skyCenter
    )

    // Time-of-day poetic celestial & atmospheric layers
    when {
        isNightSky -> {
            drawNightMoonAndStars(
                timeSec = timeSec,
                isNapping = isNapping,
                parallaxOffset = parallaxOffset,
                shootingStar = shootingStar,
                lunarPhase = lunarPhase
            )
        }

        timePhase == TimeOfDayPhase.MORNING -> {
            drawMorningSunRays(
                timeSec = timeSec,
                parallaxOffset = parallaxOffset
            )
        }

        timePhase == TimeOfDayPhase.DUSK -> {
            drawDuskSilkClouds(
                timeSec = timeSec,
                parallaxOffset = parallaxOffset
            )
        }

        else -> {
            // Subtle horizon warmth for crisp daytime air
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(aura.haloGlow.copy(alpha = 0.08f), Color.Transparent),
                    center = Offset(size.width * 0.18f - parallaxOffset.x * 0.3f, size.height * 0.86f),
                    radius = size.minDimension * 0.65f
                ),
                radius = size.minDimension * 0.65f,
                center = Offset(size.width * 0.18f - parallaxOffset.x * 0.3f, size.height * 0.86f)
            )
        }
    }

    // Soft depth-of-field bokeh light orbs (gentle parallax)
    val bokehColor = when {
        isNightSky -> Color(0xFF9AC0FF)
        timePhase == TimeOfDayPhase.MORNING -> Color(0xFFB5E3FF)
        timePhase == TimeOfDayPhase.DUSK -> Color(0xFFFFC1A6)
        else -> aura.haloGlow
    }
    val bokehAlphaScale = when {
        isNightSky -> 0.10f
        timePhase == TimeOfDayPhase.DUSK -> 0.15f
        timePhase == TimeOfDayPhase.MORNING -> 0.16f
        else -> 0.11f
    }
    bokehOrbs.forEach { orb ->
        val ox = ((orb.normX + sin(timeSec * orb.driftSpeed + orb.phase) * 0.025f) * size.width) +
            parallaxOffset.x * orb.depth
        val oy = ((orb.normY + cos(timeSec * orb.driftSpeed * 0.8f + orb.phase) * 0.018f) * size.height) +
            parallaxOffset.y * orb.depth
        val r = orb.radiusDp * density
        val pulse = 0.65f + 0.35f * sin(timeSec * 0.9f + orb.phase)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = bokehAlphaScale * pulse * 0.65f),
                    bokehColor.copy(alpha = bokehAlphaScale * pulse),
                    Color.Transparent
                ),
                center = Offset(ox, oy),
                radius = r
            ),
            radius = r,
            center = Offset(ox, oy)
        )
    }

    if (showCreatureBloom) {
        // Luminous atmospheric bloom trailing behind Lumi (subtle non-glaring lift in dark rooms)
        val bloomRadius = size.minDimension * ((if (isNightSky) 0.74f else 0.62f) + darkFactor * 0.07f)
        val bloomCoreAlpha = ((if (isNightSky) 0.32f else 0.14f) + darkFactor * 0.08f).coerceAtMost(0.40f)
        val bloomMidAlpha = ((if (isNightSky) 0.12f else 0.05f) + darkFactor * 0.04f).coerceAtMost(0.17f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    aura.haloGlow.copy(alpha = bloomCoreAlpha),
                    aura.bodyEdge.copy(alpha = bloomMidAlpha),
                    Color.Transparent
                ),
                center = creatureCenter,
                radius = bloomRadius
            ),
            radius = bloomRadius,
            center = creatureCenter
        )

        // Subtle luminous floor reflection pool mirroring Lumi's aura (tracks smoothly & fades near USB port)
        val bottomEdgeFade = (1f - ((floorY - size.height * 0.84f) / (size.height * 0.14f)).coerceIn(0f, 1f))
        val poolWidth = size.minDimension * 0.56f
        val poolHeight = size.minDimension * 0.11f
        val poolAlpha = (((if (isNightSky) 0.22f else 0.11f) + darkFactor * 0.06f).coerceAtMost(0.28f)) *
            bottomEdgeFade * (1f - mannerCalmFactor.coerceIn(0f, 1f) * 0.34f)
        if (poolAlpha > 0.008f) {
            drawOval(
                brush = Brush.radialGradient(
                    colors = listOf(
                        aura.haloGlow.copy(alpha = poolAlpha),
                        aura.bodyEdge.copy(alpha = ((if (isNightSky) 0.08f else 0.04f) + darkFactor * 0.025f) * bottomEdgeFade * (1f - mannerCalmFactor.coerceIn(0f, 1f) * 0.34f)),
                        Color.Transparent
                    ),
                    center = Offset(creatureCenter.x, floorY + poolHeight * 0.18f),
                    radius = poolWidth * 0.55f
                ),
                topLeft = Offset(creatureCenter.x - poolWidth / 2f, floorY - poolHeight * 0.32f),
                size = Size(poolWidth, poolHeight)
            )
        }
    }

    val mannerQuietScale = 1f - mannerCalmFactor.coerceIn(0f, 1f) * 0.34f

    // Drifting ambient motes & crisp 4-point starlight twinkles at night
    val moteColor = when {
        isNightSky -> Color(0xFFE3F0FF)
        timePhase == TimeOfDayPhase.DUSK -> Color(0xFFFFAC8E)
        else -> aura.haloGlow
    }
    val nightStarLunarBoost = if (isNightSky) 1f + (1f - lunarPhase.illumination) * 0.24f else 1f
    val moteBoost = (if (isNightSky) 0.78f * nightStarLunarBoost else 0.36f) * mannerQuietScale
    val shimmerRateScale = 1f - mannerCalmFactor.coerceIn(0f, 1f) * 0.35f
    motes.forEachIndexed { idx, mote ->
        val mx = ((mote.normX + sin(timeSec * mote.speed * 0.38f * shimmerRateScale + mote.phase) * 0.025f)
            .coerceIn(0f, 1f)) * size.width + parallaxOffset.x * 0.35f
        val rawY = (mote.normY - (timeSec * mote.speed * 0.011f * shimmerRateScale)) % 1f
        val my = (if (rawY < 0f) rawY + 1f else rawY) * size.height + parallaxOffset.y * 0.25f
        val twinkle = 0.22f + 0.58f * ((sin(timeSec * (1.5f + (idx % 3) * 0.45f) * shimmerRateScale + mote.phase) + 1f) * 0.5f)
        val radiusPx = mote.sizeDp * density * (if (isNightSky) 1.05f else 1f)
        if (isNightSky && idx % 5 == 0 && my < size.height * 0.58f) {
            drawCrispStarSpark(
                center = Offset(mx, my),
                size = radiusPx * 2.2f,
                color = moteColor.copy(alpha = (twinkle * 0.85f * nightStarLunarBoost).coerceAtMost(0.98f))
            )
        } else {
            drawCircle(
                color = moteColor.copy(alpha = twinkle * moteBoost),
                radius = radiusPx,
                center = Offset(mx, my)
            )
        }
    }
}

private fun DrawScope.drawMorningSunRays(
    timeSec: Float,
    parallaxOffset: Offset
) {
    val origin = Offset(
        size.width * 0.90f + parallaxOffset.x * 0.55f,
        -size.height * 0.05f + parallaxOffset.y * 0.30f
    )
    val rayAngles = listOf(124f, 138f, 152f)
    val rayWidths = listOf(size.minDimension * 0.20f, size.minDimension * 0.28f, size.minDimension * 0.16f)
    val rayLength = size.height * 0.92f

    rayAngles.forEachIndexed { idx, baseAngle ->
        val sway = sin(timeSec * (0.42f + idx * 0.14f) + idx * 1.3f) * 2.4f
        val shimmer = 0.72f + 0.28f * sin(timeSec * 0.7f + idx * 2.1f)
        val width = rayWidths[idx]
        withTransform({
            translate(left = origin.x, top = origin.y)
            rotate(degrees = baseAngle + sway, pivot = Offset.Zero)
        }) {
            val rayPath = Path().apply {
                moveTo(0f, -width * 0.18f)
                lineTo(rayLength, -width * 0.78f)
                lineTo(rayLength, width * 0.78f)
                lineTo(0f, width * 0.18f)
                close()
            }
            drawPath(
                path = rayPath,
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color(0xFFFFFFFF).copy(alpha = 0.34f * shimmer),
                        Color(0xFFCDEEFF).copy(alpha = 0.15f * shimmer),
                        Color.Transparent
                    ),
                    startX = 0f,
                    endX = rayLength
                )
            )
        }
    }
}

private fun DrawScope.drawDuskSilkClouds(
    timeSec: Float,
    parallaxOffset: Offset
) {
    // Horizon soft rose glow
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFFFFB7C9).copy(alpha = 0.24f), Color.Transparent),
            center = Offset(size.width * 0.20f - parallaxOffset.x * 0.35f, size.height * 0.86f),
            radius = size.minDimension * 0.72f
        ),
        radius = size.minDimension * 0.72f,
        center = Offset(size.width * 0.20f - parallaxOffset.x * 0.35f, size.height * 0.86f)
    )

    // Slowly drifting silk twilight cloud bands
    val cloud1X = size.width * (0.28f + sin(timeSec * 0.12f) * 0.06f) + parallaxOffset.x * 0.5f
    val cloud1Y = size.height * 0.22f + parallaxOffset.y * 0.35f
    val cloud1W = size.width * 0.76f
    val cloud1H = size.height * 0.13f
    drawOval(
        brush = Brush.radialGradient(
            colors = listOf(
                Color(0xFFFFD8C4).copy(alpha = 0.36f),
                Color(0xFFFFC1CE).copy(alpha = 0.14f),
                Color.Transparent
            ),
            center = Offset(cloud1X, cloud1Y),
            radius = cloud1W * 0.55f
        ),
        topLeft = Offset(cloud1X - cloud1W / 2f, cloud1Y - cloud1H / 2f),
        size = Size(cloud1W, cloud1H)
    )

    val cloud2X = size.width * (0.72f - sin(timeSec * 0.09f + 1.4f) * 0.07f) + parallaxOffset.x * 0.35f
    val cloud2Y = size.height * 0.33f + parallaxOffset.y * 0.28f
    val cloud2W = size.width * 0.68f
    val cloud2H = size.height * 0.11f
    drawOval(
        brush = Brush.radialGradient(
            colors = listOf(
                Color(0xFFFFC8D8).copy(alpha = 0.30f),
                Color(0xFFFFDFC2).copy(alpha = 0.11f),
                Color.Transparent
            ),
            center = Offset(cloud2X, cloud2Y),
            radius = cloud2W * 0.55f
        ),
        topLeft = Offset(cloud2X - cloud2W / 2f, cloud2Y - cloud2H / 2f),
        size = Size(cloud2W, cloud2H)
    )
}

private fun DrawScope.drawNightMoonAndStars(
    timeSec: Float,
    isNapping: Boolean,
    parallaxOffset: Offset,
    shootingStar: ShootingStarState?,
    lunarPhase: LunarPhaseInfo
) {
    // Deep horizon indigo mist
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFF4461A8).copy(alpha = 0.19f), Color.Transparent),
            center = Offset(size.width * 0.16f - parallaxOffset.x * 0.3f, size.height * 0.88f),
            radius = size.minDimension * 0.70f
        ),
        radius = size.minDimension * 0.70f,
        center = Offset(size.width * 0.16f - parallaxOffset.x * 0.3f, size.height * 0.88f)
    )

    // Quiet astronomical moon synchronized with the real synodic lunar cycle
    val moonCenter = Offset(
        size.width * 0.81f + parallaxOffset.x * 0.62f,
        size.height * 0.21f + parallaxOffset.y * 0.45f
    )
    val moonRadius = (size.minDimension * 0.056f).coerceIn(18f, 34f)
    val moonPulse = 0.90f + 0.10f * sin(timeSec * 0.85f)
    val moonAlpha = if (isNapping) 0.78f else 0.92f
    val illum = lunarPhase.illumination.coerceIn(0f, 1f)
    val haloScale = 0.28f + illum * 0.92f

    // Moon halo (expands warmly toward full moon, whispers softly near new moon)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color(0xFFFFF4D2).copy(alpha = (0.28f * haloScale) * moonPulse * moonAlpha),
                Color(0xFFA8C6FF).copy(alpha = (0.11f * haloScale) * moonPulse * moonAlpha),
                Color.Transparent
            ),
            center = moonCenter,
            radius = moonRadius * (3.2f + illum * 1.1f)
        ),
        radius = moonRadius * (3.2f + illum * 1.1f),
        center = moonCenter
    )

    // Subtle earthshine shadow disc behind crescent/half phases
    drawCircle(
        color = Color(0xFF1A2847).copy(alpha = 0.24f * moonAlpha),
        radius = moonRadius * 0.98f,
        center = moonCenter
    )

    val moonTiltDeg = if (lunarPhase.isWaxing) 12f else -14f
    withTransform({
        translate(left = moonCenter.x, top = moonCenter.y)
        rotate(degrees = moonTiltDeg, pivot = Offset.Zero)
    }) {
        val r = moonRadius
        when {
            illum < 0.04f -> {
                // New moon: delicate backlit silver rim with quiet dark core
                drawCircle(
                    color = Color(0xFFDDEAFF).copy(alpha = 0.18f * moonAlpha),
                    radius = r * 0.98f,
                    center = Offset.Zero,
                    style = Stroke(width = 1.25f * density)
                )
            }
            illum > 0.96f -> {
                // Full moon: soft luminous pearl disc
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFFFFDF5).copy(alpha = moonAlpha),
                            Color(0xFFFFEFC4).copy(alpha = moonAlpha * 0.94f),
                            Color(0xFFFFE29E).copy(alpha = moonAlpha * 0.88f)
                        ),
                        center = Offset(-r * 0.18f, -r * 0.18f),
                        radius = r * 1.25f
                    ),
                    radius = r,
                    center = Offset.Zero
                )
            }
            else -> {
                // Exact geometric terminator curve (waxing lit right, waning lit left)
                val c = 0.5522848f
                val dir = if (lunarPhase.isWaxing) 1f else -1f
                val tx = dir * (1f - 2f * illum) * r
                val phasePath = Path().apply {
                    moveTo(0f, -r)
                    cubicTo(dir * c * r, -r, dir * r, -c * r, dir * r, 0f)
                    cubicTo(dir * r, c * r, dir * c * r, r, 0f, r)
                    cubicTo(tx * c, r, tx, c * r, tx, 0f)
                    cubicTo(tx, -c * r, tx * c, -r, 0f, -r)
                    close()
                }
                drawPath(
                    path = phasePath,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFFFFFBF0).copy(alpha = moonAlpha),
                            Color(0xFFFFEAB8).copy(alpha = moonAlpha * 0.92f)
                        ),
                        startY = -r,
                        endY = r
                    )
                )
            }
        }
    }

    // Quiet shooting star gliding across the upper sky
    if (shootingStar != null && shootingStar.active) {
        val p = shootingStar.progress.coerceIn(0f, 1f)
        val fade = sin(p * PI.toFloat()).coerceIn(0f, 1f)
        val headX = (shootingStar.startX + shootingStar.dx * p) * size.width + parallaxOffset.x * 0.5f
        val headY = (shootingStar.startY + shootingStar.dy * p) * size.height + parallaxOffset.y * 0.4f
        val tailFactor = (p - 0.24f).coerceAtLeast(0f)
        val tailX = (shootingStar.startX + shootingStar.dx * tailFactor) * size.width + parallaxOffset.x * 0.5f
        val tailY = (shootingStar.startY + shootingStar.dy * tailFactor) * size.height + parallaxOffset.y * 0.4f
        val segDx = headX - tailX
        val segDy = headY - tailY

        if (p > 0.005f && (segDx * segDx + segDy * segDy) > 1f) {
            drawLine(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color(0xFFCDE2FF).copy(alpha = 0.55f * fade),
                        Color(0xFFFFFFFF).copy(alpha = 0.92f * fade)
                    ),
                    start = Offset(tailX, tailY),
                    end = Offset(headX, headY)
                ),
                start = Offset(tailX, tailY),
                end = Offset(headX, headY),
                strokeWidth = 2.4f * density,
                cap = StrokeCap.Round
            )
            drawCrispStarSpark(
                center = Offset(headX, headY),
                size = 5.5f * density * fade,
                color = Color.White.copy(alpha = 0.95f * fade)
            )
        }
    }
}

private fun DrawScope.drawCrispStarSpark(center: Offset, size: Float, color: Color) {
    val inner = size * 0.22f
    val path = Path().apply {
        moveTo(center.x, center.y - size)
        lineTo(center.x + inner, center.y - inner)
        lineTo(center.x + size, center.y)
        lineTo(center.x + inner, center.y + inner)
        lineTo(center.x, center.y + size)
        lineTo(center.x - inner, center.y + inner)
        lineTo(center.x - size, center.y)
        lineTo(center.x - inner, center.y - inner)
        close()
    }
    drawPath(path = path, color = color)
}
