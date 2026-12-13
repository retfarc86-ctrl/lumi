package com.example.ui.creature

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import com.example.data.AuraColor
import com.example.data.LightCharm
import com.example.data.LumiThought
import com.example.data.ThoughtSymbol
import com.example.data.TimeOfDayPhase
import com.example.data.TreatItem
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

enum class FaceExpression {
    IDLE,
    HAPPY_PET,
    EXCITED,
    EATING,
    SLEEPY,
    SURPRISED,
    HUG_BLISS,
    DIZZY
}

enum class ParticleShape {
    DOT,
    HEART,
    NOTE,
    QUESTION,
    ZZZ,
    SPARKLE
}

data class SparkleParticle(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var life: Float,
    var maxLife: Float,
    var radius: Float,
    val color: Color,
    val shape: ParticleShape = ParticleShape.DOT
)

data class AuraRipple(
    val centerX: Float,
    val centerY: Float,
    var radius: Float,
    val maxRadius: Float,
    var alpha: Float,
    val color: Color
)

data class AmbientMote(
    val normX: Float,
    val normY: Float,
    val speed: Float,
    val phase: Float,
    val sizeDp: Float
)

data class BubbleEntity(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var radius: Float,
    val phase: Float,
    val tint: Color
)

data class ActiveTreatAnimation(
    val treat: TreatItem,
    var progress: Float,
    val startX: Float,
    val startY: Float
)

data class LightBallState(
    var x: Float = 0f,
    var y: Float = 0f,
    var vx: Float = 0f,
    var vy: Float = 0f,
    var active: Boolean = false,
    var radius: Float = 36f
)

data class FireflyState(
    var x: Float = 0f,
    var y: Float = 0f,
    var targetX: Float = 0f,
    var targetY: Float = 0f,
    var active: Boolean = false,
    val trail: MutableList<Offset> = mutableListOf()
)

fun DrawScope.drawCircadianBackdrop(
    aura: AuraColor,
    timePhase: TimeOfDayPhase,
    isNapping: Boolean,
    timeSec: Float,
    motes: List<AmbientMote>,
    creatureCenter: Offset
) {
    val bgColors = when {
        isNapping -> listOf(Color(0xFFEAF0FA), Color(0xFFE2EBF8), Color(0xFFD8E4F5))
        timePhase == TimeOfDayPhase.MORNING -> listOf(Color(0xFFF7FBFF), Color(0xFFF0F7FF), Color(0xFFE8F3FF))
        timePhase == TimeOfDayPhase.DAY -> listOf(Color(0xFFFFFFFF), Color(0xFFFAFBFD), Color(0xFFF4F8FE))
        timePhase == TimeOfDayPhase.DUSK -> listOf(Color(0xFFFFFBF6), Color(0xFFFFF5EE), Color(0xFFFDF0F4))
        else -> listOf(Color(0xFFEEF3FB), Color(0xFFE7EEF9), Color(0xFFDEE7F6))
    }

    drawRect(brush = Brush.verticalGradient(colors = bgColors))

    // Subtle upper atmospheric wash tailored to time of day
    val skyAccent = when {
        isNapping -> Color(0xFF8FB4F5).copy(alpha = 0.16f)
        timePhase == TimeOfDayPhase.MORNING -> Color(0xFF8CD5FF).copy(alpha = 0.16f)
        timePhase == TimeOfDayPhase.DUSK -> Color(0xFFFFB997).copy(alpha = 0.18f)
        timePhase == TimeOfDayPhase.NIGHT -> Color(0xFF91A8EB).copy(alpha = 0.16f)
        else -> aura.haloGlow.copy(alpha = 0.08f)
    }
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(skyAccent, Color.Transparent),
            center = Offset(size.width * 0.78f, size.height * 0.10f),
            radius = size.minDimension * 0.65f
        ),
        radius = size.minDimension * 0.65f,
        center = Offset(size.width * 0.78f, size.height * 0.10f)
    )

    // Soft atmospheric mist trailing behind Lumi
    val bloomRadius = size.minDimension * 0.62f
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                aura.haloGlow.copy(alpha = if (isNapping) 0.18f else 0.13f),
                aura.bodyEdge.copy(alpha = 0.05f),
                Color.Transparent
            ),
            center = creatureCenter,
            radius = bloomRadius
        ),
        radius = bloomRadius,
        center = creatureCenter
    )

    // Drifting light motes (brighter soft stars at night/nap)
    val moteColor = when {
        isNapping || timePhase == TimeOfDayPhase.NIGHT -> Color(0xFF7CA6F5)
        timePhase == TimeOfDayPhase.DUSK -> Color(0xFFFFA98E)
        else -> aura.haloGlow
    }
    val moteBoost = if (isNapping || timePhase == TimeOfDayPhase.NIGHT) 0.52f else 0.34f
    motes.forEach { mote ->
        val mx = ((mote.normX + sin(timeSec * mote.speed * 0.38f + mote.phase) * 0.025f)
            .coerceIn(0f, 1f)) * size.width
        val rawY = (mote.normY - (timeSec * mote.speed * 0.012f)) % 1f
        val my = (if (rawY < 0f) rawY + 1f else rawY) * size.height
        val twinkle = 0.22f + 0.50f * ((sin(timeSec * 1.7f + mote.phase) + 1f) * 0.5f)
        drawCircle(
            color = moteColor.copy(alpha = twinkle * moteBoost),
            radius = mote.sizeDp * density,
            center = Offset(mx, my)
        )
    }
}

fun DrawScope.drawAuraRipples(ripples: List<AuraRipple>) {
    ripples.forEach { r ->
        if (r.alpha > 0.01f) {
            drawCircle(
                color = r.color.copy(alpha = r.alpha),
                radius = r.radius,
                center = Offset(r.centerX, r.centerY),
                style = Stroke(width = 3.5f * r.alpha.coerceAtLeast(0.25f))
            )
        }
    }
}

fun DrawScope.drawDigitalCreature(
    center: Offset,
    baseRadius: Float,
    scaleX: Float,
    scaleY: Float,
    tiltDeg: Float,
    gazeOffset: Offset,
    blinkProgress: Float,
    expression: FaceExpression,
    aura: AuraColor,
    blushIntensity: Float,
    timeSec: Float,
    floorY: Float
) {
    // 1. Delicate cool floor shadow
    val heightAboveFloor = (floorY - center.y).coerceAtLeast(baseRadius * 0.6f)
    val shadowFactor = (1f - ((heightAboveFloor - baseRadius * 1.2f) / (baseRadius * 3.5f))).coerceIn(0.45f, 1.15f)
    val shadowWidth = baseRadius * 1.55f * shadowFactor * scaleX
    val shadowHeight = baseRadius * 0.28f * shadowFactor
    drawOval(
        brush = Brush.radialGradient(
            colors = listOf(
                aura.bodyCore.copy(alpha = 0.14f * shadowFactor),
                aura.haloGlow.copy(alpha = 0.07f * shadowFactor),
                Color.Transparent
            ),
            center = Offset(center.x, floorY),
            radius = shadowWidth * 0.62f
        ),
        topLeft = Offset(center.x - shadowWidth / 2f, floorY - shadowHeight / 2f),
        size = Size(shadowWidth, shadowHeight)
    )

    withTransform({
        translate(left = center.x, top = center.y)
        rotate(degrees = tiltDeg, pivot = Offset.Zero)
        scale(scaleX = scaleX, scaleY = scaleY, pivot = Offset.Zero)
    }) {
        // 2. Soft misty outer aura ring
        val pulse = 1f + sin(timeSec * 2.0f) * 0.03f
        val haloBoost = if (expression == FaceExpression.HUG_BLISS) 1.38f else 1.24f
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.66f to aura.haloGlow.copy(alpha = if (expression == FaceExpression.HUG_BLISS) 0.34f else 0.24f),
                    0.84f to aura.bodyEdge.copy(alpha = 0.14f),
                    1.0f to Color.Transparent
                ),
                center = Offset.Zero,
                radius = baseRadius * haloBoost * pulse
            ),
            radius = baseRadius * haloBoost * pulse,
            center = Offset.Zero
        )

        // 3. Translucent luminous jelly-glass sphere
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to aura.bodyCore,
                    0.56f to aura.bodyCore.copy(alpha = 0.96f),
                    0.82f to aura.bodyEdge.copy(alpha = 0.92f),
                    0.96f to aura.bodyEdge.copy(alpha = 0.85f),
                    1.0f to aura.haloGlow.copy(alpha = 0.78f)
                ),
                center = Offset(gazeOffset.x * baseRadius * 0.08f, baseRadius * 0.05f),
                radius = baseRadius
            ),
            radius = baseRadius,
            center = Offset.Zero
        )

        // Soft diffused top highlight
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.26f),
                    Color.White.copy(alpha = 0.04f),
                    Color.Transparent
                ),
                center = Offset(-baseRadius * 0.28f, -baseRadius * 0.34f),
                radius = baseRadius * 0.72f
            ),
            radius = baseRadius,
            center = Offset.Zero
        )

        // Crisp translucent outer rim sheen
        drawCircle(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.52f),
                    aura.bodyEdge.copy(alpha = 0.32f),
                    aura.bodyCore.copy(alpha = 0.26f)
                )
            ),
            radius = baseRadius - 1.5f,
            center = Offset.Zero,
            style = Stroke(width = 2.6f)
        )

        // 4. Spherical 3D face projection
        val clampedGazeX = gazeOffset.x.coerceIn(-1f, 1f)
        val clampedGazeY = gazeOffset.y.coerceIn(-1f, 1f)
        val faceCenterX = clampedGazeX * baseRadius * 0.34f
        val faceCenterY = clampedGazeY * baseRadius * 0.26f - baseRadius * 0.12f

        val horizontalCompress = (1f - abs(clampedGazeX) * 0.20f).coerceIn(0.76f, 1f)
        val eyeSpacing = baseRadius * 0.235f * horizontalCompress
        val eyeCurveTilt = clampedGazeX * -9f

        // Gentle translucent blush glow on affectionate moments
        val effectiveBlush = when (expression) {
            FaceExpression.HAPPY_PET, FaceExpression.EATING, FaceExpression.HUG_BLISS -> maxOf(blushIntensity, 0.82f)
            FaceExpression.EXCITED -> maxOf(blushIntensity, 0.34f)
            else -> blushIntensity * 0.45f
        }
        if (effectiveBlush > 0.08f) {
            val cheekY = faceCenterY + baseRadius * 0.26f
            val cheekRadiusX = baseRadius * 0.20f
            val cheekRadiusY = baseRadius * 0.12f
            listOf(-1f, 1f).forEach { dir ->
                val cx = faceCenterX + dir * (eyeSpacing + baseRadius * 0.12f)
                drawOval(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            aura.cheekBlush.copy(alpha = 0.48f * effectiveBlush),
                            Color.Transparent
                        ),
                        center = Offset(cx, cheekY),
                        radius = cheekRadiusX
                    ),
                    topLeft = Offset(cx - cheekRadiusX, cheekY - cheekRadiusY),
                    size = Size(cheekRadiusX * 2f, cheekRadiusY * 2f)
                )
            }
        }

        val pureWhite = aura.eyeGlow

        when (expression) {
            FaceExpression.HAPPY_PET -> {
                val arcWidth = baseRadius * 0.24f * horizontalCompress
                val arcHeight = baseRadius * 0.16f
                listOf(-1f, 1f).forEach { dir ->
                    val ex = faceCenterX + dir * eyeSpacing
                    val ey = faceCenterY + dir * clampedGazeX * baseRadius * 0.035f
                    val path = Path().apply {
                        moveTo(ex - arcWidth / 2f, ey + arcHeight * 0.3f)
                        quadraticTo(ex, ey - arcHeight * 0.85f, ex + arcWidth / 2f, ey + arcHeight * 0.3f)
                    }
                    drawPath(
                        path = path,
                        color = pureWhite,
                        style = Stroke(width = baseRadius * 0.095f, cap = StrokeCap.Round)
                    )
                }
            }

            FaceExpression.HUG_BLISS -> {
                // Warm peaceful deeply-curved happy closed eyes
                val arcWidth = baseRadius * 0.25f
                val arcHeight = baseRadius * 0.11f
                listOf(-1f, 1f).forEach { dir ->
                    val ex = faceCenterX + dir * eyeSpacing
                    val path = Path().apply {
                        moveTo(ex - arcWidth / 2f, faceCenterY)
                        quadraticTo(ex, faceCenterY - arcHeight, ex + arcWidth / 2f, faceCenterY)
                    }
                    drawPath(
                        path = path,
                        color = pureWhite,
                        style = Stroke(width = baseRadius * 0.095f, cap = StrokeCap.Round)
                    )
                }
            }

            FaceExpression.EATING -> {
                val w = baseRadius * 0.14f
                val h = baseRadius * 0.12f
                listOf(-1f, 1f).forEach { dir ->
                    val ex = faceCenterX + dir * eyeSpacing
                    val path = Path().apply {
                        if (dir < 0f) {
                            moveTo(ex - w * 0.55f, faceCenterY - h)
                            lineTo(ex + w * 0.65f, faceCenterY)
                            lineTo(ex - w * 0.55f, faceCenterY + h)
                        } else {
                            moveTo(ex + w * 0.55f, faceCenterY - h)
                            lineTo(ex - w * 0.65f, faceCenterY)
                            lineTo(ex + w * 0.55f, faceCenterY + h)
                        }
                    }
                    drawPath(
                        path = path,
                        color = pureWhite,
                        style = Stroke(width = baseRadius * 0.09f, cap = StrokeCap.Round)
                    )
                }
            }

            FaceExpression.SLEEPY -> {
                val w = baseRadius * 0.22f * horizontalCompress
                listOf(-1f, 1f).forEach { dir ->
                    val ex = faceCenterX + dir * eyeSpacing
                    val path = Path().apply {
                        moveTo(ex - w / 2f, faceCenterY + baseRadius * 0.02f)
                        quadraticTo(ex, faceCenterY + baseRadius * 0.12f, ex + w / 2f, faceCenterY + baseRadius * 0.02f)
                    }
                    drawPath(
                        path = path,
                        color = pureWhite.copy(alpha = 0.92f),
                        style = Stroke(width = baseRadius * 0.085f, cap = StrokeCap.Round)
                    )
                }
            }

            FaceExpression.DIZZY -> {
                // Cute spinning pure-white swirl eyes after a brisk shake
                val swirlR = baseRadius * 0.145f
                val spinRad = timeSec * 7.5f
                listOf(-1f, 1f).forEach { dir ->
                    val ex = faceCenterX + dir * eyeSpacing
                    val ey = faceCenterY
                    val spiral = Path().apply {
                        val steps = 20
                        for (i in 0..steps) {
                            val t = i.toFloat() / steps
                            val angle = spinRad * dir + t * twoPi() * 1.45f
                            val r = swirlR * (0.18f + t * 0.82f)
                            val px = ex + cos(angle) * r
                            val py = ey + sin(angle) * r
                            if (i == 0) moveTo(px, py) else lineTo(px, py)
                        }
                    }
                    drawPath(
                        path = spiral,
                        color = pureWhite,
                        style = Stroke(width = baseRadius * 0.062f, cap = StrokeCap.Round)
                    )
                }
            }

            else -> {
                val basePillWidth = baseRadius * when (expression) {
                    FaceExpression.SURPRISED -> 0.22f
                    FaceExpression.EXCITED -> 0.21f
                    else -> 0.195f
                }
                val basePillHeight = baseRadius * when (expression) {
                    FaceExpression.SURPRISED -> 0.42f
                    FaceExpression.EXCITED -> 0.39f
                    else -> 0.36f
                }
                val openness = (1f - blinkProgress).coerceIn(0.08f, 1f)
                val pillHeight = basePillHeight * openness

                listOf(-1f, 1f).forEach { dir ->
                    val ex = faceCenterX + dir * eyeSpacing
                    val ey = faceCenterY - dir * clampedGazeX * baseRadius * 0.03f
                    val edgeProximity = (abs(ex) / baseRadius).coerceIn(0f, 0.85f)
                    val eyeWidth = basePillWidth * (1f - edgeProximity * 0.24f)

                    withTransform({
                        translate(left = ex, top = ey)
                        rotate(degrees = eyeCurveTilt, pivot = Offset.Zero)
                    }) {
                        drawRoundRect(
                            color = pureWhite.copy(alpha = 0.26f),
                            topLeft = Offset(-eyeWidth / 2f - 2.5f, -pillHeight / 2f - 2.5f),
                            size = Size(eyeWidth + 5f, pillHeight + 5f),
                            cornerRadius = CornerRadius(eyeWidth, eyeWidth)
                        )
                        drawRoundRect(
                            color = pureWhite,
                            topLeft = Offset(-eyeWidth / 2f, -pillHeight / 2f),
                            size = Size(eyeWidth, pillHeight),
                            cornerRadius = CornerRadius(eyeWidth / 2f, eyeWidth / 2f)
                        )
                    }
                }
            }
        }
    }
}

fun DrawScope.drawChargingShimmer(
    center: Offset,
    baseRadius: Float,
    timeSec: Float
) {
    val goldWarm = Color(0xFFFFD873)
    val champagne = Color(0xFFFFF2C2)
    val pulse = 0.5f + 0.5f * sin(timeSec * 3.1f)

    // Soft warm champagne outer glow ring
    drawCircle(
        brush = Brush.radialGradient(
            colorStops = arrayOf(
                0.68f to Color.Transparent,
                0.86f to goldWarm.copy(alpha = 0.20f + pulse * 0.10f),
                1.0f to Color.Transparent
            ),
            center = center,
            radius = baseRadius * (1.38f + pulse * 0.07f)
        ),
        radius = baseRadius * (1.38f + pulse * 0.07f),
        center = center
    )

    // Rising subtle energy arcs
    val wavePhase = (timeSec * 0.65f) % 1f
    val ringRadius = baseRadius * (1.02f + wavePhase * 0.42f)
    val ringAlpha = (1f - wavePhase) * 0.36f
    drawCircle(
        color = champagne.copy(alpha = ringAlpha),
        radius = ringRadius,
        center = center,
        style = Stroke(width = 2.4f)
    )

    // 5 rising miniature charging motes
    for (i in 0 until 5) {
        val phase = ((timeSec * 0.52f) + i * 0.21f) % 1f
        val angle = -PI.toFloat() * 0.85f + (i / 4f) * PI.toFloat() * 0.7f
        val x = center.x + cos(angle) * baseRadius * (0.95f + sin(timeSec * 2f + i) * 0.12f)
        val y = center.y + baseRadius * 0.65f - phase * baseRadius * 1.85f
        val alpha = sin(phase * PI.toFloat()).coerceIn(0f, 1f) * 0.72f
        drawCircle(
            color = goldWarm.copy(alpha = alpha),
            radius = (2.6f + (i % 2) * 1.4f) * density,
            center = Offset(x, y)
        )
    }
}

fun DrawScope.drawListeningWaves(
    center: Offset,
    baseRadius: Float,
    aura: AuraColor,
    voiceLevel: Float,
    timeSec: Float
) {
    val energy = voiceLevel.coerceIn(0f, 1f)
    // Soft luminous listening bloom that swells with the user's voice
    val bloomRadius = baseRadius * (1.42f + energy * 0.45f)
    drawCircle(
        brush = Brush.radialGradient(
            colorStops = arrayOf(
                0.55f to aura.haloGlow.copy(alpha = 0.14f + energy * 0.18f),
                0.82f to aura.bodyEdge.copy(alpha = 0.08f + energy * 0.10f),
                1.0f to Color.Transparent
            ),
            center = center,
            radius = bloomRadius
        ),
        radius = bloomRadius,
        center = center
    )

    // 3 gentle concentric porcelain-glass sound-wave rings expanding outward
    for (i in 0 until 3) {
        val phase = ((timeSec * (0.55f + energy * 0.35f)) + i / 3f) % 1f
        val ringRadius = baseRadius * (1.06f + phase * (0.68f + energy * 0.48f))
        val ringAlpha = ((1f - phase) * (0.28f + energy * 0.42f)).coerceIn(0f, 0.72f)
        val strokeWidth = (2.0f + energy * 2.2f) * (1f - phase * 0.45f)
        drawCircle(
            color = if (i % 2 == 0) aura.bodyCore.copy(alpha = ringAlpha) else aura.haloGlow.copy(alpha = ringAlpha),
            radius = ringRadius,
            center = center,
            style = Stroke(width = strokeWidth)
        )
    }
}

fun DrawScope.drawLightCharm(
    charm: LightCharm,
    center: Offset,
    baseRadius: Float,
    scaleX: Float,
    scaleY: Float,
    tiltDeg: Float,
    aura: AuraColor,
    timeSec: Float
) {
    if (charm == LightCharm.NONE) return
    val bob = sin(timeSec * 2.8f) * (baseRadius * 0.045f)

    withTransform({
        translate(left = center.x, top = center.y)
        rotate(degrees = tiltDeg * 0.75f, pivot = Offset.Zero)
        scale(scaleX = (scaleX + 1f) * 0.5f, scaleY = (scaleY + 1f) * 0.5f, pivot = Offset.Zero)
    }) {
        when (charm) {
            LightCharm.NONE -> Unit

            LightCharm.DEW_DROP -> {
                val dropCenter = Offset(baseRadius * 0.06f, -baseRadius * 1.24f + bob)
                val r = baseRadius * 0.15f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFF9DE8FF).copy(alpha = 0.45f), Color.Transparent),
                        center = dropCenter,
                        radius = r * 2.2f
                    ),
                    radius = r * 2.2f,
                    center = dropCenter
                )
                val dropPath = Path().apply {
                    moveTo(dropCenter.x, dropCenter.y - r * 1.35f)
                    cubicTo(
                        dropCenter.x + r * 0.95f, dropCenter.y - r * 0.1f,
                        dropCenter.x + r * 0.95f, dropCenter.y + r * 1.05f,
                        dropCenter.x, dropCenter.y + r * 1.05f
                    )
                    cubicTo(
                        dropCenter.x - r * 0.95f, dropCenter.y + r * 1.05f,
                        dropCenter.x - r * 0.95f, dropCenter.y - r * 0.1f,
                        dropCenter.x, dropCenter.y - r * 1.35f
                    )
                    close()
                }
                drawPath(
                    path = dropPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(Color.White, Color(0xFFB5ECFF), aura.haloGlow),
                        startY = dropCenter.y - r * 1.3f,
                        endY = dropCenter.y + r * 1.1f
                    )
                )
                drawPath(
                    path = dropPath,
                    color = Color.White.copy(alpha = 0.85f),
                    style = Stroke(width = 1.8f)
                )
            }

            LightCharm.STAR_CROWN -> {
                val crownY = -baseRadius * 1.18f + bob
                val gold = Color(0xFFFFC95C)
                val softGold = Color(0xFFFFE599)
                drawFourPointStar(
                    center = Offset(0f, crownY - baseRadius * 0.08f),
                    size = baseRadius * 0.19f,
                    color = gold
                )
                drawFourPointStar(
                    center = Offset(-baseRadius * 0.30f, crownY + baseRadius * 0.05f),
                    size = baseRadius * 0.12f,
                    color = softGold
                )
                drawFourPointStar(
                    center = Offset(baseRadius * 0.30f, crownY + baseRadius * 0.05f),
                    size = baseRadius * 0.12f,
                    color = softGold
                )
                // Delicate luminous arc uniting the three stars
                val arc = Path().apply {
                    moveTo(-baseRadius * 0.34f, crownY + baseRadius * 0.12f)
                    quadraticTo(0f, crownY - baseRadius * 0.06f, baseRadius * 0.34f, crownY + baseRadius * 0.12f)
                }
                drawPath(
                    path = arc,
                    color = gold.copy(alpha = 0.58f),
                    style = Stroke(width = 2.2f, cap = StrokeCap.Round)
                )
            }

            LightCharm.CRESCENT_HALO -> {
                val haloY = -baseRadius * 1.24f + bob
                val moonColor = Color(0xFF8AA8FF)
                val glowColor = Color(0xFFD5E1FF)
                // Tilted thin glowing ring
                drawOval(
                    color = glowColor.copy(alpha = 0.72f),
                    topLeft = Offset(-baseRadius * 0.44f, haloY - baseRadius * 0.09f),
                    size = Size(baseRadius * 0.88f, baseRadius * 0.18f),
                    style = Stroke(width = 2.4f)
                )
                // Minimalist floating crescent accent on upper right
                val moonCenter = Offset(baseRadius * 0.36f, haloY - baseRadius * 0.08f)
                val moonR = baseRadius * 0.14f
                drawCircle(color = moonColor, radius = moonR, center = moonCenter)
                drawCircle(
                    color = Color(0xFFF6F9FF),
                    radius = moonR * 0.82f,
                    center = Offset(moonCenter.x + moonR * 0.42f, moonCenter.y - moonR * 0.22f)
                )
            }

            LightCharm.FIREFLY_RING -> {
                // Three delicate golden firefly orbs orbiting gently around Lumi
                for (i in 0 until 3) {
                    val angle = timeSec * 1.45f + i * (twoPi() / 3f)
                    val ox = cos(angle) * baseRadius * 1.28f
                    val oy = sin(angle) * baseRadius * 0.42f - baseRadius * 0.18f
                    val depthAlpha = (0.48f + 0.52f * ((sin(angle) + 1f) * 0.5f)).coerceIn(0.35f, 1f)
                    val orbPos = Offset(ox, oy)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFFFFDE7A).copy(alpha = 0.65f * depthAlpha),
                                Color.Transparent
                            ),
                            center = orbPos,
                            radius = baseRadius * 0.22f
                        ),
                        radius = baseRadius * 0.22f,
                        center = orbPos
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = 0.95f * depthAlpha),
                        radius = baseRadius * 0.06f,
                        center = orbPos
                    )
                }
            }
        }
    }
}

fun DrawScope.drawSparkleParticles(particles: List<SparkleParticle>) {
    particles.forEach { p ->
        val alpha = (p.life / p.maxLife).coerceIn(0f, 1f)
        val center = Offset(p.x, p.y)
        when (p.shape) {
            ParticleShape.HEART -> drawMiniHeart(
                center = center,
                size = p.radius * (0.72f + 0.32f * alpha),
                color = p.color.copy(alpha = alpha * 0.9f)
            )
            ParticleShape.NOTE -> drawMiniNote(
                center = center,
                size = p.radius,
                color = p.color.copy(alpha = alpha * 0.92f)
            )
            ParticleShape.QUESTION -> drawMiniQuestion(
                center = center,
                size = p.radius,
                color = p.color.copy(alpha = alpha * 0.92f)
            )
            ParticleShape.ZZZ -> drawMiniZ(
                center = center,
                size = p.radius * (0.85f + 0.25f * (1f - alpha)),
                color = p.color.copy(alpha = alpha * 0.82f)
            )
            ParticleShape.SPARKLE -> drawFourPointStar(
                center = center,
                size = p.radius * (0.8f + 0.35f * alpha),
                color = p.color.copy(alpha = alpha * 0.95f)
            )
            ParticleShape.DOT -> {
                drawCircle(
                    color = p.color.copy(alpha = alpha * 0.34f),
                    radius = p.radius * 1.85f,
                    center = center
                )
                drawCircle(
                    color = p.color.copy(alpha = alpha * 0.92f),
                    radius = p.radius * 0.78f,
                    center = center
                )
            }
        }
    }
}

private fun DrawScope.drawMiniHeart(center: Offset, size: Float, color: Color) {
    val path = Path().apply {
        moveTo(center.x, center.y + size * 0.45f)
        cubicTo(
            center.x - size * 1.1f, center.y - size * 0.15f,
            center.x - size * 0.6f, center.y - size * 1.0f,
            center.x, center.y - size * 0.25f
        )
        cubicTo(
            center.x + size * 0.6f, center.y - size * 1.0f,
            center.x + size * 1.1f, center.y - size * 0.15f,
            center.x, center.y + size * 0.45f
        )
        close()
    }
    drawPath(path = path, color = color)
}

private fun DrawScope.drawMiniNote(center: Offset, size: Float, color: Color) {
    drawCircle(
        color = color,
        radius = size * 0.34f,
        center = Offset(center.x - size * 0.22f, center.y + size * 0.45f)
    )
    val stem = Path().apply {
        moveTo(center.x + size * 0.08f, center.y + size * 0.42f)
        lineTo(center.x + size * 0.08f, center.y - size * 0.65f)
        quadraticTo(
            center.x + size * 0.65f,
            center.y - size * 0.55f,
            center.x + size * 0.52f,
            center.y - size * 0.08f
        )
    }
    drawPath(
        path = stem,
        color = color,
        style = Stroke(width = size * 0.22f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
}

private fun DrawScope.drawMiniQuestion(center: Offset, size: Float, color: Color) {
    val hook = Path().apply {
        moveTo(center.x - size * 0.38f, center.y - size * 0.35f)
        cubicTo(
            center.x - size * 0.38f, center.y - size * 0.92f,
            center.x + size * 0.48f, center.y - size * 0.92f,
            center.x + size * 0.42f, center.y - size * 0.25f
        )
        cubicTo(
            center.x + size * 0.38f, center.y + size * 0.06f,
            center.x, center.y + size * 0.06f,
            center.x, center.y + size * 0.30f
        )
    }
    drawPath(
        path = hook,
        color = color,
        style = Stroke(width = size * 0.22f, cap = StrokeCap.Round)
    )
    drawCircle(
        color = color,
        radius = size * 0.14f,
        center = Offset(center.x, center.y + size * 0.68f)
    )
}

private fun DrawScope.drawMiniZ(center: Offset, size: Float, color: Color) {
    val path = Path().apply {
        moveTo(center.x - size * 0.42f, center.y - size * 0.42f)
        lineTo(center.x + size * 0.42f, center.y - size * 0.42f)
        lineTo(center.x - size * 0.42f, center.y + size * 0.42f)
        lineTo(center.x + size * 0.42f, center.y + size * 0.42f)
    }
    drawPath(
        path = path,
        color = color,
        style = Stroke(width = size * 0.20f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
}

private fun DrawScope.drawFourPointStar(center: Offset, size: Float, color: Color) {
    val inner = size * 0.26f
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

fun DrawScope.drawFirefly(firefly: FireflyState, timeSec: Float) {
    if (!firefly.active) return
    val trailSize = firefly.trail.size
    firefly.trail.forEachIndexed { idx, pt ->
        val ratio = (idx + 1).toFloat() / trailSize.coerceAtLeast(1)
        drawCircle(
            color = Color(0xFFFFC95C).copy(alpha = ratio * 0.42f),
            radius = 5f + ratio * 11f,
            center = pt
        )
    }
    val pos = Offset(firefly.x, firefly.y)
    val glow = 28f + 6f * sin(timeSec * 12f)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color(0xFFFFE580).copy(alpha = 0.72f),
                Color(0xFF7CE8FF).copy(alpha = 0.24f),
                Color.Transparent
            ),
            center = pos,
            radius = glow
        ),
        radius = glow,
        center = pos
    )
    drawCircle(
        color = Color.White,
        radius = 8.5f,
        center = pos
    )
}

fun DrawScope.drawTreatOrb(
    center: Offset,
    treat: TreatItem,
    radius: Float,
    timeSec: Float
) {
    val glow = radius * (1.75f + 0.15f * sin(timeSec * 8f))
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(treat.accentColor.copy(alpha = 0.38f), Color.Transparent),
            center = center,
            radius = glow
        ),
        radius = glow,
        center = center
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color.White, treat.primaryColor, treat.accentColor),
            center = Offset(center.x - radius * 0.25f, center.y - radius * 0.25f),
            radius = radius * 1.25f
        ),
        radius = radius,
        center = center
    )
    drawCircle(
        color = treat.accentColor.copy(alpha = 0.45f),
        radius = radius,
        center = center,
        style = Stroke(width = 2f)
    )
}

fun DrawScope.drawLightBall(ball: LightBallState, timeSec: Float) {
    if (!ball.active) return
    val center = Offset(ball.x, ball.y)
    val halo = ball.radius * (1.85f + 0.12f * sin(timeSec * 6f))
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color(0xFF429CFF).copy(alpha = 0.32f),
                Color(0xFF8CC5FF).copy(alpha = 0.12f),
                Color.Transparent
            ),
            center = center,
            radius = halo
        ),
        radius = halo,
        center = center
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color(0xFFB3E5FF),
                Color(0xFF4A9EFF),
                Color(0xFF2375FA)
            ),
            center = Offset(center.x - ball.radius * 0.25f, center.y - ball.radius * 0.25f),
            radius = ball.radius * 1.25f
        ),
        radius = ball.radius,
        center = center
    )
}

fun DrawScope.drawBubbles(bubbles: List<BubbleEntity>, timeSec: Float) {
    bubbles.forEach { b ->
        val wobbleX = sin(timeSec * 2.5f + b.phase) * 4f
        val center = Offset(b.x + wobbleX, b.y)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.35f),
                    b.tint.copy(alpha = 0.22f),
                    b.tint.copy(alpha = 0.52f)
                ),
                center = center,
                radius = b.radius
            ),
            radius = b.radius,
            center = center
        )
        drawCircle(
            color = b.tint.copy(alpha = 0.72f),
            radius = b.radius,
            center = center,
            style = Stroke(width = 2.2f)
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.92f),
            radius = b.radius * 0.22f,
            center = Offset(center.x - b.radius * 0.34f, center.y - b.radius * 0.34f)
        )
    }
}

fun thoughtBubbleCenter(creatureCenter: Offset, creatureRadius: Float, timeSec: Float): Offset {
    val bob = sin(timeSec * 2.4f) * 5f
    return Offset(
        x = creatureCenter.x + creatureRadius * 0.96f,
        y = creatureCenter.y - creatureRadius * 1.18f + bob
    )
}

fun DrawScope.drawThoughtBubble(
    creatureCenter: Offset,
    creatureRadius: Float,
    aura: AuraColor,
    isThinking: Boolean,
    thought: LumiThought?,
    favoriteTreat: TreatItem?,
    timeSec: Float
) {
    if (!isThinking && thought == null) return

    val bubblePos = thoughtBubbleCenter(creatureCenter, creatureRadius, timeSec)
    val bubbleRadius = (creatureRadius * 0.34f).coerceIn(28f, 44f)

    // Trailing thought droplets connecting Lumi to the floating cloud
    val dot1 = Offset(
        x = creatureCenter.x + creatureRadius * 0.54f,
        y = creatureCenter.y - creatureRadius * 0.72f + sin(timeSec * 2.4f - 0.6f) * 2.5f
    )
    val dot2 = Offset(
        x = creatureCenter.x + creatureRadius * 0.72f,
        y = creatureCenter.y - creatureRadius * 0.92f + sin(timeSec * 2.4f - 0.3f) * 3.5f
    )

    listOf(dot1 to (bubbleRadius * 0.16f), dot2 to (bubbleRadius * 0.24f)).forEach { (pt, r) ->
        drawCircle(
            color = Color.White.copy(alpha = 0.92f),
            radius = r,
            center = pt
        )
        drawCircle(
            color = aura.bodyEdge.copy(alpha = 0.55f),
            radius = r,
            center = pt,
            style = Stroke(width = 1.6f)
        )
    }

    // Soft outer halo behind cloud
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(aura.haloGlow.copy(alpha = 0.22f), Color.Transparent),
            center = bubblePos,
            radius = bubbleRadius * 1.55f
        ),
        radius = bubbleRadius * 1.55f,
        center = bubblePos
    )

    // Frosted porcelain glass bubble
    drawCircle(
        color = Color.White.copy(alpha = 0.95f),
        radius = bubbleRadius,
        center = bubblePos
    )
    drawCircle(
        color = aura.bodyEdge.copy(alpha = 0.62f),
        radius = bubbleRadius,
        center = bubblePos,
        style = Stroke(width = 2.0f)
    )

    if (isThinking) {
        // Three pulsing thinking orbs
        val spacing = bubbleRadius * 0.38f
        listOf(-1f, 0f, 1f).forEachIndexed { idx, dir ->
            val pulse = 0.45f + 0.55f * ((sin(timeSec * 5.2f - idx * 0.9f) + 1f) * 0.5f)
            drawCircle(
                color = aura.bodyCore.copy(alpha = 0.35f + 0.55f * pulse),
                radius = bubbleRadius * (0.11f + 0.04f * pulse),
                center = Offset(bubblePos.x + dir * spacing, bubblePos.y)
            )
        }
        return
    }

    val activeThought = thought ?: return
    val iconSize = bubbleRadius * 0.48f
    when (activeThought.symbol) {
        ThoughtSymbol.HEART -> drawMiniHeart(
            center = bubblePos,
            size = iconSize * 1.15f,
            color = aura.cheekBlush
        )

        ThoughtSymbol.STAR -> drawFourPointStar(
            center = bubblePos,
            size = iconSize * 1.1f,
            color = Color(0xFFFFB74D)
        )

        ThoughtSymbol.TREAT -> {
            val treatColor = favoriteTreat?.primaryColor ?: Color(0xFFFFE58F)
            val treatAccent = favoriteTreat?.accentColor ?: Color(0xFFFFB84D)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White, treatColor, treatAccent),
                    center = Offset(bubblePos.x - iconSize * 0.22f, bubblePos.y - iconSize * 0.22f),
                    radius = iconSize * 1.1f
                ),
                radius = iconSize * 0.85f,
                center = bubblePos
            )
            drawCircle(
                color = treatAccent.copy(alpha = 0.55f),
                radius = iconSize * 0.85f,
                center = bubblePos,
                style = Stroke(width = 1.8f)
            )
        }

        ThoughtSymbol.PLAY -> {
            drawCircle(
                color = aura.bodyCore,
                radius = iconSize * 0.62f,
                center = bubblePos
            )
            drawCircle(
                color = aura.haloGlow.copy(alpha = 0.7f),
                radius = iconSize * 1.02f,
                center = bubblePos,
                style = Stroke(width = 1.8f)
            )
        }

        ThoughtSymbol.FIREFLY -> {
            val trailPath = Path().apply {
                moveTo(bubblePos.x - iconSize * 0.75f, bubblePos.y + iconSize * 0.45f)
                quadraticTo(
                    bubblePos.x - iconSize * 0.1f,
                    bubblePos.y + iconSize * 0.1f,
                    bubblePos.x + iconSize * 0.45f,
                    bubblePos.y - iconSize * 0.35f
                )
            }
            drawPath(
                path = trailPath,
                color = Color(0xFFFFCA58).copy(alpha = 0.65f),
                style = Stroke(width = 2.4f, cap = StrokeCap.Round)
            )
            drawCircle(
                color = Color(0xFFFFD866).copy(alpha = 0.48f),
                radius = iconSize * 0.55f,
                center = Offset(bubblePos.x + iconSize * 0.45f, bubblePos.y - iconSize * 0.35f)
            )
            drawCircle(
                color = Color(0xFFFFB830),
                radius = iconSize * 0.26f,
                center = Offset(bubblePos.x + iconSize * 0.45f, bubblePos.y - iconSize * 0.35f)
            )
        }

        ThoughtSymbol.MOON -> {
            val moonColor = Color(0xFF7D9BF7)
            drawCircle(
                color = moonColor,
                radius = iconSize * 0.78f,
                center = bubblePos
            )
            drawCircle(
                color = Color.White,
                radius = iconSize * 0.66f,
                center = Offset(bubblePos.x + iconSize * 0.36f, bubblePos.y - iconSize * 0.18f)
            )
        }

        ThoughtSymbol.QUESTION -> drawMiniQuestion(
            center = bubblePos,
            size = iconSize * 1.05f,
            color = aura.bodyCore
        )

        ThoughtSymbol.MUSIC -> drawMiniNote(
            center = bubblePos,
            size = iconSize * 1.08f,
            color = aura.bodyCore
        )

        ThoughtSymbol.SPARKLE -> {
            drawFourPointStar(
                center = Offset(bubblePos.x - iconSize * 0.18f, bubblePos.y - iconSize * 0.08f),
                size = iconSize * 0.82f,
                color = aura.bodyCore
            )
            drawFourPointStar(
                center = Offset(bubblePos.x + iconSize * 0.55f, bubblePos.y + iconSize * 0.42f),
                size = iconSize * 0.42f,
                color = aura.haloGlow
            )
        }

        ThoughtSymbol.REST -> drawMiniZ(
            center = bubblePos,
            size = iconSize * 1.0f,
            color = aura.bodyCore.copy(alpha = 0.85f)
        )
    }
}

fun quadBezierOffset(start: Offset, control: Offset, end: Offset, t: Float): Offset {
    val inv = 1f - t
    val x = inv * inv * start.x + 2f * inv * t * control.x + t * t * end.x
    val y = inv * inv * start.y + 2f * inv * t * control.y + t * t * end.y
    return Offset(x, y)
}

fun randomUnitVector(angleRad: Float): Offset = Offset(cos(angleRad), sin(angleRad))

fun twoPi(): Float = (2.0 * PI).toFloat()
