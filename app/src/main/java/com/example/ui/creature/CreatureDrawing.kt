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
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import com.example.data.AuraColor
import com.example.data.GrowthStage
import com.example.data.LightCharm
import com.example.data.LivingTintProfile
import com.example.data.LumiThought
import com.example.data.PersonalityArchetype
import com.example.data.ThoughtSymbol
import com.example.data.TimeOfDayPhase
import com.example.data.TreatItem
import com.example.data.VoiceEmotion
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

enum class FaceExpression {
    IDLE,
    HAPPY_PET,
    EXCITED,
    EATING,
    SLEEPY,
    SURPRISED,
    HUG_BLISS,
    DIZZY,
    YAWNING,
    SHY_BLUSH,
    SOFT_SULK,
    CURIOUS_SPARKLE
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
    val isNightSky = isNapping || timePhase == TimeOfDayPhase.NIGHT
    val bgColors = when {
        isNapping -> listOf(Color(0xFF0E1526), Color(0xFF152038), Color(0xFF1D2B4A))
        timePhase == TimeOfDayPhase.NIGHT -> listOf(Color(0xFF121B30), Color(0xFF1A2642), Color(0xFF233357))
        timePhase == TimeOfDayPhase.MORNING -> listOf(Color(0xFFF5FAFF), Color(0xFFECF6FF), Color(0xFFE2F0FF))
        timePhase == TimeOfDayPhase.DAY -> listOf(Color(0xFFFFFFFF), Color(0xFFF9FBFF), Color(0xFFF0F6FE))
        else -> listOf(Color(0xFFFFF8F2), Color(0xFFFDF0EA), Color(0xFFF9E6EE))
    }

    drawRect(brush = Brush.verticalGradient(colors = bgColors))

    // Upper atmospheric wash (moonlight / sunrise / sunset / airy daylight)
    val skyAccent = when {
        isNapping -> Color(0xFF6B93E8).copy(alpha = 0.24f)
        timePhase == TimeOfDayPhase.NIGHT -> Color(0xFF84A8FF).copy(alpha = 0.26f)
        timePhase == TimeOfDayPhase.MORNING -> Color(0xFF7FD2FF).copy(alpha = 0.20f)
        timePhase == TimeOfDayPhase.DUSK -> Color(0xFFFFA98A).copy(alpha = 0.24f)
        else -> aura.haloGlow.copy(alpha = 0.10f)
    }
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(skyAccent, Color.Transparent),
            center = Offset(size.width * 0.78f, size.height * 0.11f),
            radius = size.minDimension * 0.72f
        ),
        radius = size.minDimension * 0.72f,
        center = Offset(size.width * 0.78f, size.height * 0.11f)
    )

    // Subtle secondary horizon veil for Dusk & Night depth
    if (timePhase == TimeOfDayPhase.DUSK || isNightSky) {
        val horizonColor = if (isNightSky) {
            Color(0xFF4763A8).copy(alpha = 0.18f)
        } else {
            Color(0xFFFFC2D4).copy(alpha = 0.22f)
        }
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(horizonColor, Color.Transparent),
                center = Offset(size.width * 0.18f, size.height * 0.88f),
                radius = size.minDimension * 0.68f
            ),
            radius = size.minDimension * 0.68f,
            center = Offset(size.width * 0.18f, size.height * 0.88f)
        )
    }

    // Soft atmospheric mist trailing behind Lumi (glows warmly against night sky)
    val bloomRadius = size.minDimension * (if (isNightSky) 0.72f else 0.62f)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                aura.haloGlow.copy(alpha = if (isNightSky) 0.30f else 0.14f),
                aura.bodyEdge.copy(alpha = if (isNightSky) 0.12f else 0.05f),
                Color.Transparent
            ),
            center = creatureCenter,
            radius = bloomRadius
        ),
        radius = bloomRadius,
        center = creatureCenter
    )

    // Drifting light motes (crisp soft starlight at night/nap)
    val moteColor = when {
        isNightSky -> Color(0xFFDCEBFF)
        timePhase == TimeOfDayPhase.DUSK -> Color(0xFFFFA58A)
        else -> aura.haloGlow
    }
    val moteBoost = if (isNightSky) 0.74f else 0.36f
    motes.forEach { mote ->
        val mx = ((mote.normX + sin(timeSec * mote.speed * 0.38f + mote.phase) * 0.025f)
            .coerceIn(0f, 1f)) * size.width
        val rawY = (mote.normY - (timeSec * mote.speed * 0.012f)) % 1f
        val my = (if (rawY < 0f) rawY + 1f else rawY) * size.height
        val twinkle = 0.24f + 0.54f * ((sin(timeSec * 1.7f + mote.phase) + 1f) * 0.5f)
        drawCircle(
            color = moteColor.copy(alpha = twinkle * moteBoost),
            radius = mote.sizeDp * density * (if (isNightSky) 1.08f else 1f),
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

private fun buildOrganicContourPath(
    radius: Float,
    deformation: OrganicBodyDeformation
): Path {
    val segments = 32
    val pts = Array(segments) { i ->
        val angle = (i.toFloat() / segments.toFloat()) * (2f * PI.toFloat())
        computeOrganicContourPoint(angle, radius, radius, deformation)
    }
    val path = Path()
    val last = pts[segments - 1]
    val first = pts[0]
    path.moveTo((last.x + first.x) * 0.5f, (last.y + first.y) * 0.5f)
    for (i in 0 until segments) {
        val curr = pts[i]
        val next = pts[(i + 1) % segments]
        path.quadraticTo(
            curr.x,
            curr.y,
            (curr.x + next.x) * 0.5f,
            (curr.y + next.y) * 0.5f
        )
    }
    path.close()
    return path
}

private fun DrawScope.drawDigitalCreatureBodyContents(
    baseRadius: Float,
    effectiveCore: Color,
    effectiveEdge: Color,
    effectiveHalo: Color,
    effectiveCheek: Color,
    gazeOffset: Offset,
    growthStage: GrowthStage,
    personality: PersonalityArchetype,
    timeSec: Float,
    darkGlow: Float,
    corePulseBoost: Float,
    yawHighlightShiftXRatio: Float,
    internalMotes: List<InternalOrbMote>,
    tiltOffset: Offset,
    lampRimDirection: Offset,
    lampRimIntensity: Float,
    organicDeform: OrganicBodyDeformation
) {
    val fillRadius = if (organicDeform.isActive) baseRadius * 1.24f else baseRadius
    // Translucent luminous jelly-glass sphere
    drawCircle(
        brush = Brush.radialGradient(
            colorStops = arrayOf(
                0.0f to effectiveCore,
                0.56f to effectiveCore.copy(alpha = 0.96f),
                0.82f to effectiveEdge.copy(alpha = 0.92f),
                0.96f to effectiveEdge.copy(alpha = 0.85f),
                1.0f to effectiveHalo.copy(alpha = 0.78f)
            ),
            center = Offset(gazeOffset.x * baseRadius * 0.08f, baseRadius * 0.05f),
            radius = baseRadius
        ),
        radius = fillRadius,
        center = Offset.Zero
    )

    // Subsurface luminous core (always softly glowing, intensifies with evolution stage & audio pulses)
    val corePulse = (0.88f + 0.12f * sin(timeSec * 2.4f)) * corePulseBoost
    val coreRadius = baseRadius * when (growthStage) {
        GrowthStage.SPROUT -> 0.36f
        GrowthStage.GLOW -> 0.44f
        GrowthStage.RADIANT -> 0.52f
        GrowthStage.ASTRAL -> 0.60f
    } * corePulse
    val coreCenter = Offset(-gazeOffset.x * baseRadius * 0.08f, baseRadius * 0.22f)
    val coreTint = when (personality) {
        PersonalityArchetype.AFFECTIONATE -> effectiveCheek
        PersonalityArchetype.CURIOUS -> Color(0xFFFFE58F)
        PersonalityArchetype.SERENE -> Color(0xFFD5E4FF)
        PersonalityArchetype.HARMONIOUS -> Color(0xFFE3D7FF)
        PersonalityArchetype.SPROUTING -> Color.White
    }
    val baseCoreWhiteAlpha = when (growthStage) {
        GrowthStage.SPROUT -> 0.22f
        GrowthStage.GLOW -> 0.34f
        GrowthStage.RADIANT -> 0.42f
        GrowthStage.ASTRAL -> 0.50f
    }
    val pulseAlphaLift = (corePulseBoost - 1f).coerceAtLeast(0f) * 0.45f
    val coreWhiteAlpha = (baseCoreWhiteAlpha + darkGlow * 0.10f + pulseAlphaLift).coerceAtMost(0.68f)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.White.copy(alpha = coreWhiteAlpha),
                coreTint.copy(alpha = ((if (growthStage.stageNumber >= 2) 0.24f else 0.14f) + darkGlow * 0.08f + pulseAlphaLift * 0.5f).coerceAtMost(0.44f)),
                Color.Transparent
            ),
            center = coreCenter,
            radius = coreRadius * (1f + darkGlow * 0.08f)
        ),
        radius = coreRadius * (1f + darkGlow * 0.08f),
        center = coreCenter
    )

    // Drifting internal micro-sparkles suspended inside the translucent jelly body (gently sloshed by tilt)
    if (internalMotes.isNotEmpty()) {
        val tiltShiftX = (tiltOffset.x * baseRadius * 0.16f).coerceIn(-baseRadius * 0.20f, baseRadius * 0.20f)
        val tiltShiftY = (tiltOffset.y * baseRadius * 0.12f).coerceIn(-baseRadius * 0.16f, baseRadius * 0.16f)
        internalMotes.forEach { mote ->
            val angle = mote.angleOffset + timeSec * mote.speed
            val orbitR = baseRadius * mote.orbitRadiusRatio
            val rawX = cos(angle) * orbitR - gazeOffset.x * baseRadius * 0.06f + tiltShiftX
            val rawY = sin(angle) * orbitR * 0.82f + baseRadius * 0.08f - gazeOffset.y * baseRadius * 0.04f + tiltShiftY
            val distFromOrigin = hypot(rawX, rawY)
            val maxInnerR = baseRadius * 0.78f
            val clampScale = if (distFromOrigin > maxInnerR && distFromOrigin > 0.01f) maxInnerR / distFromOrigin else 1f
            val mx = rawX * clampScale
            val my = rawY * clampScale
            val twinkle = (0.26f + 0.52f * ((sin(timeSec * 2.2f + mote.phase) + 1f) * 0.5f) + darkGlow * 0.10f)
                .coerceAtMost(0.88f)
            val moteR = baseRadius * mote.sizeRatio
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = twinkle * 0.82f),
                        effectiveHalo.copy(alpha = twinkle * 0.35f),
                        Color.Transparent
                    ),
                    center = Offset(mx, my),
                    radius = moteR * 2.3f
                ),
                radius = moteR * 2.3f,
                center = Offset(mx, my)
            )
        }
    }

    // Subtle lower rim bounce-light reflected up from the luminous sanctuary floor
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.22f),
                effectiveHalo.copy(alpha = 0.12f),
                Color.Transparent
            ),
            center = Offset(gazeOffset.x * baseRadius * 0.08f, baseRadius * 0.68f),
            radius = baseRadius * 0.56f
        ),
        radius = baseRadius * 0.96f,
        center = Offset.Zero
    )

    // Soft diffused top dome highlight (tracks subtle 3D yaw highlight shift)
    val hlShift = yawHighlightShiftXRatio * baseRadius
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.34f),
                Color.White.copy(alpha = 0.07f),
                Color.Transparent
            ),
            center = Offset(-baseRadius * 0.28f + hlShift, -baseRadius * 0.36f),
            radius = baseRadius * 0.72f
        ),
        radius = fillRadius,
        center = Offset.Zero
    )

    // Delicate glossy jelly specular crescent + gem glint on upper-left dome
    val specShift = hlShift * 0.45f
    val specPath = Path().apply {
        moveTo(-baseRadius * 0.54f + specShift, -baseRadius * 0.26f)
        quadraticTo(
            -baseRadius * 0.42f + specShift, -baseRadius * 0.62f,
            -baseRadius * 0.08f + specShift, -baseRadius * 0.66f
        )
    }
    drawPath(
        path = specPath,
        brush = Brush.horizontalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.08f),
                Color.White.copy(alpha = 0.52f),
                Color.White.copy(alpha = 0.12f)
            ),
            startX = -baseRadius * 0.56f + specShift,
            endX = -baseRadius * 0.06f + specShift
        ),
        style = Stroke(width = baseRadius * 0.068f, cap = StrokeCap.Round)
    )
    drawCircle(
        color = Color.White.copy(alpha = 0.62f),
        radius = baseRadius * 0.036f,
        center = Offset(-baseRadius * 0.58f + specShift, -baseRadius * 0.14f)
    )

    // Subtle soft cheek-against-glass cushion contact glow during GLASS_PEEK
    if (organicDeform.glassPressAmount > 0.05f) {
        val dir = if (organicDeform.glassPressDirX >= 0f) 1f else -1f
        val contactCenter = Offset(dir * baseRadius * 0.84f, baseRadius * 0.10f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.32f * organicDeform.glassPressAmount),
                    effectiveCheek.copy(alpha = 0.18f * organicDeform.glassPressAmount),
                    Color.Transparent
                ),
                center = contactCenter,
                radius = baseRadius * 0.44f
            ),
            radius = baseRadius * 0.44f,
            center = contactCenter
        )
    }

    // Warm candlelight rim-light cast onto the side of Lumi facing the quiet lamp
    if (lampRimIntensity > 0.01f && (lampRimDirection.x != 0f || lampRimDirection.y != 0f)) {
        val flicker = 0.88f + 0.12f * sin(timeSec * 3.2f)
        val rimAlpha = (lampRimIntensity * flicker).coerceIn(0f, 1f)
        val rimCenter = Offset(
            lampRimDirection.x * baseRadius * 0.72f,
            lampRimDirection.y * baseRadius * 0.72f
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFFFE7B0).copy(alpha = 0.34f * rimAlpha),
                    Color(0xFFFFC178).copy(alpha = 0.14f * rimAlpha),
                    Color.Transparent
                ),
                center = rimCenter,
                radius = baseRadius * 0.82f
            ),
            radius = fillRadius,
            center = Offset.Zero
        )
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
    floorY: Float,
    growthStage: GrowthStage = GrowthStage.SPROUT,
    personality: PersonalityArchetype = PersonalityArchetype.SPROUTING,
    leftBlinkProgress: Float = blinkProgress,
    rightBlinkProgress: Float = blinkProgress,
    drowsyLidAmount: Float = 0f,
    internalMotes: List<InternalOrbMote> = emptyList(),
    auraFollowOffset: Offset = Offset.Zero,
    stretchAngleDeg: Float = 0f,
    stretchIntensity: Float = 0f,
    pullFaceShift: Offset = Offset.Zero,
    livingTint: LivingTintProfile? = null,
    ambientDarkness: Float = 0f,
    tiltOffset: Offset = Offset.Zero,
    lampRimDirection: Offset = Offset.Zero,
    lampRimIntensity: Float = 0f,
    meltAmount: Float = 0f,
    mannerCalmFactor: Float = 0f,
    yawAngleDeg: Float = 0f,
    faceLagOffset: Offset = Offset.Zero,
    organicDeform: OrganicBodyDeformation = OrganicBodyDeformation.NONE,
    corePulseBoost: Float = 1f,
    yawnOpenAmount: Float = 0f
) {
    val darkGlow = (ambientDarkness.coerceIn(0f, 1f)) * (1f - mannerCalmFactor.coerceIn(0f, 1f) * 0.22f)
    val clampedMelt = meltAmount.coerceIn(0f, 1f)
    val effectiveCore = livingTint?.bodyCore ?: aura.bodyCore
    val effectiveEdge = livingTint?.bodyEdge ?: aura.bodyEdge
    val effectiveHalo = livingTint?.haloGlow ?: aura.haloGlow
    val effectiveCheek = livingTint?.cheekBlush ?: aura.cheekBlush
    val yawProj = computeYawFaceProjection(yawAngleDeg)

    // Directional soft-body stretch factors (volume-preserving along any 360-degree axis)
    val clampedStretch = stretchIntensity.coerceIn(0f, 0.62f)
    val stretchAlong = 1f + clampedStretch
    val stretchPerp = 1f / (1f + clampedStretch * 0.72f)
    val stretchRad = stretchAngleDeg * (PI.toFloat() / 180f)
    val horizStretchExtent = if (clampedStretch > 0.002f) {
        hypot(stretchAlong * cos(stretchRad), stretchPerp * sin(stretchRad))
    } else {
        1f
    }

    // 1. Delicate cool floor shadow: stays anchored under Lumi even during bottom charging sip & widens gently on MELT
    val safeFloorY = maxOf(floorY, (center.y + baseRadius * 0.96f * scaleY).coerceAtMost(size.height * 0.96f))
    val heightAboveFloor = (safeFloorY - center.y).coerceAtLeast(baseRadius * 0.55f)
    val shadowFactor = (1f - ((heightAboveFloor - baseRadius * 1.15f) / (baseRadius * 3.5f))).coerceIn(0.45f, 1.15f)
    val usbEdgeFade = (1f - ((safeFloorY - size.height * 0.85f) / (size.height * 0.13f)).coerceIn(0f, 0.78f))
    val shadowWidth = baseRadius * (1.55f + clampedMelt * 0.42f) * shadowFactor * scaleX * horizStretchExtent
    val shadowHeight = baseRadius * (0.28f - clampedMelt * 0.04f) * shadowFactor
    drawOval(
        brush = Brush.radialGradient(
            colors = listOf(
                effectiveCore.copy(alpha = (0.16f + clampedMelt * 0.05f) * shadowFactor * usbEdgeFade),
                effectiveHalo.copy(alpha = 0.08f * shadowFactor * usbEdgeFade),
                Color.Transparent
            ),
            center = Offset(center.x, safeFloorY),
            radius = shadowWidth * 0.62f
        ),
        topLeft = Offset(center.x - shadowWidth / 2f, safeFloorY - shadowHeight / 2f),
        size = Size(shadowWidth, shadowHeight)
    )

    // Behind-body evolved personality motif & astral constellation rings (Stage 3+, gentle inertia follow)
    val motifCenter = Offset(center.x + auraFollowOffset.x * 0.65f, center.y + auraFollowOffset.y * 0.65f)
    if (growthStage.stageNumber >= GrowthStage.RADIANT.stageNumber) {
        drawEvolutionBackdropMotif(
            center = motifCenter,
            baseRadius = baseRadius,
            aura = aura,
            growthStage = growthStage,
            personality = personality,
            timeSec = timeSec
        )
    }

    withTransform({
        translate(left = center.x, top = center.y)
        rotate(degrees = tiltDeg, pivot = Offset.Zero)
        if (clampedStretch > 0.002f) {
            rotate(degrees = stretchAngleDeg, pivot = Offset.Zero)
            scale(scaleX = stretchAlong, scaleY = stretchPerp, pivot = Offset.Zero)
            rotate(degrees = -stretchAngleDeg, pivot = Offset.Zero)
        }
        scale(scaleX = scaleX, scaleY = scaleY, pivot = Offset.Zero)
    }) {
        // 2. Soft misty outer aura ring (grows slightly deeper & richer with evolution stage)
        val stageHaloScale = when (growthStage) {
            GrowthStage.SPROUT -> 1.0f
            GrowthStage.GLOW -> 1.05f
            GrowthStage.RADIANT -> 1.10f
            GrowthStage.ASTRAL -> 1.16f
        }
        val pulse = (1f + sin(timeSec * 2.0f) * 0.03f) * (1f + (corePulseBoost - 1f) * 0.22f)
        val haloBoost = (if (expression == FaceExpression.HUG_BLISS) 1.38f else 1.24f) * stageHaloScale * (1f + darkGlow * 0.07f)
        val haloPrimaryAlpha = ((if (expression == FaceExpression.HUG_BLISS) 0.36f else 0.26f) + darkGlow * 0.08f).coerceAtMost(0.42f)
        val haloEdgeAlpha = (0.15f + darkGlow * 0.05f).coerceAtMost(0.24f)
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.64f to effectiveHalo.copy(alpha = haloPrimaryAlpha),
                    0.84f to effectiveEdge.copy(alpha = haloEdgeAlpha),
                    1.0f to Color.Transparent
                ),
                center = Offset.Zero,
                radius = baseRadius * haloBoost * pulse
            ),
            radius = baseRadius * haloBoost * pulse,
            center = Offset.Zero
        )

        val rimBrush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = ((if (growthStage.stageNumber >= 3) 0.72f else 0.58f) + darkGlow * 0.06f).coerceAtMost(0.78f)),
                effectiveEdge.copy(alpha = 0.34f + darkGlow * 0.08f),
                Color.White.copy(alpha = 0.28f + darkGlow * 0.06f)
            )
        )
        val rimWidth = if (growthStage == GrowthStage.ASTRAL) 3.2f else 2.6f

        if (organicDeform.isActive) {
            val contourPath = buildOrganicContourPath(baseRadius, organicDeform)
            clipPath(contourPath) {
                drawDigitalCreatureBodyContents(
                    baseRadius = baseRadius,
                    effectiveCore = effectiveCore,
                    effectiveEdge = effectiveEdge,
                    effectiveHalo = effectiveHalo,
                    effectiveCheek = effectiveCheek,
                    gazeOffset = gazeOffset,
                    growthStage = growthStage,
                    personality = personality,
                    timeSec = timeSec,
                    darkGlow = darkGlow,
                    corePulseBoost = corePulseBoost,
                    yawHighlightShiftXRatio = yawProj.highlightShiftXRatio,
                    internalMotes = internalMotes,
                    tiltOffset = tiltOffset,
                    lampRimDirection = lampRimDirection,
                    lampRimIntensity = lampRimIntensity,
                    organicDeform = organicDeform
                )
            }
            drawPath(
                path = contourPath,
                brush = rimBrush,
                style = Stroke(width = rimWidth)
            )
        } else {
            drawDigitalCreatureBodyContents(
                baseRadius = baseRadius,
                effectiveCore = effectiveCore,
                effectiveEdge = effectiveEdge,
                effectiveHalo = effectiveHalo,
                effectiveCheek = effectiveCheek,
                gazeOffset = gazeOffset,
                growthStage = growthStage,
                personality = personality,
                timeSec = timeSec,
                darkGlow = darkGlow,
                corePulseBoost = corePulseBoost,
                yawHighlightShiftXRatio = yawProj.highlightShiftXRatio,
                internalMotes = internalMotes,
                tiltOffset = tiltOffset,
                lampRimDirection = lampRimDirection,
                lampRimIntensity = lampRimIntensity,
                organicDeform = organicDeform
            )
            drawCircle(
                brush = rimBrush,
                radius = baseRadius - 1.5f,
                center = Offset.Zero,
                style = Stroke(width = rimWidth)
            )
        }
    }

    // 4. Spherical 3D face projection (follows soft-body pull & 2nd-order inertia while keeping eyes unified)
    withTransform({
        translate(
            left = center.x + pullFaceShift.x + faceLagOffset.x,
            top = center.y + pullFaceShift.y + faceLagOffset.y
        )
        rotate(degrees = tiltDeg, pivot = Offset.Zero)
        if (clampedStretch > 0.002f) {
            rotate(degrees = stretchAngleDeg, pivot = Offset.Zero)
            scale(
                scaleX = 1f + clampedStretch * 0.36f,
                scaleY = 1f / (1f + clampedStretch * 0.30f),
                pivot = Offset.Zero
            )
            rotate(degrees = -stretchAngleDeg, pivot = Offset.Zero)
        }
        scale(scaleX = scaleX, scaleY = scaleY, pivot = Offset.Zero)
    }) {
        val clampedGazeX = gazeOffset.x.coerceIn(-1f, 1f)
        val clampedGazeY = gazeOffset.y.coerceIn(-1f, 1f)
        val faceCenterX = (clampedGazeX * baseRadius * 0.24f + yawProj.faceCenterShiftXRatio * baseRadius)
            .coerceIn(-baseRadius * 0.44f, baseRadius * 0.44f)
        val faceCenterY = clampedGazeY * baseRadius * 0.26f - baseRadius * 0.12f

        val horizontalCompress = (1f - abs(clampedGazeX) * 0.16f).coerceIn(0.80f, 1f)
        val eyeSpacing = baseRadius * 0.235f * horizontalCompress * yawProj.featureSpacingScale
        val eyeCurveTilt = clampedGazeX * -8f - yawProj.yawRad * 6f

        // Gentle translucent blush glow on affectionate & shy moments
        val effectiveBlush = when (expression) {
            FaceExpression.SHY_BLUSH -> maxOf(blushIntensity, 0.90f)
            FaceExpression.HAPPY_PET, FaceExpression.EATING, FaceExpression.HUG_BLISS -> maxOf(blushIntensity, 0.82f)
            FaceExpression.EXCITED, FaceExpression.YAWNING -> maxOf(blushIntensity, 0.34f)
            else -> blushIntensity * 0.45f
        }
        if (effectiveBlush > 0.08f) {
            val cheekY = faceCenterY + baseRadius * 0.26f
            val baseCheekRX = baseRadius * 0.20f
            val cheekRadiusY = baseRadius * 0.12f
            listOf(-1f, 1f).forEach { dir ->
                val dirScaleX = if (dir < 0f) yawProj.leftEyeScaleX else yawProj.rightEyeScaleX
                val cheekRadiusX = baseCheekRX * dirScaleX
                val cx = faceCenterX + dir * (eyeSpacing + baseRadius * 0.12f * dirScaleX)
                drawOval(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            effectiveCheek.copy(alpha = 0.48f * effectiveBlush),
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
                val baseArcW = baseRadius * 0.24f * horizontalCompress
                val arcHeight = baseRadius * 0.16f
                listOf(-1f, 1f).forEach { dir ->
                    val dirScaleX = if (dir < 0f) yawProj.leftEyeScaleX else yawProj.rightEyeScaleX
                    val arcWidth = baseArcW * dirScaleX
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
                val baseArcW = baseRadius * 0.25f
                val arcHeight = baseRadius * 0.11f
                listOf(-1f, 1f).forEach { dir ->
                    val dirScaleX = if (dir < 0f) yawProj.leftEyeScaleX else yawProj.rightEyeScaleX
                    val arcWidth = baseArcW * dirScaleX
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
                val baseW = baseRadius * 0.14f
                val h = baseRadius * 0.12f
                listOf(-1f, 1f).forEach { dir ->
                    val w = baseW * (if (dir < 0f) yawProj.leftEyeScaleX else yawProj.rightEyeScaleX)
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
                val baseW = baseRadius * 0.22f * horizontalCompress
                listOf(-1f, 1f).forEach { dir ->
                    val w = baseW * (if (dir < 0f) yawProj.leftEyeScaleX else yawProj.rightEyeScaleX)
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

            FaceExpression.YAWNING -> {
                val baseArcW = baseRadius * 0.21f * horizontalCompress
                val arcH = baseRadius * 0.11f
                listOf(-1f, 1f).forEach { dir ->
                    val dirScaleX = if (dir < 0f) yawProj.leftEyeScaleX else yawProj.rightEyeScaleX
                    val arcW = baseArcW * dirScaleX
                    val ex = faceCenterX + dir * eyeSpacing
                    val ey = faceCenterY - baseRadius * 0.02f
                    val eyeArc = Path().apply {
                        moveTo(ex - arcW / 2f, ey + arcH * 0.28f)
                        quadraticTo(ex, ey - arcH * 0.78f, ex + arcW / 2f, ey + arcH * 0.28f)
                    }
                    drawPath(
                        path = eyeArc,
                        color = pureWhite.copy(alpha = 0.94f),
                        style = Stroke(width = baseRadius * 0.084f, cap = StrokeCap.Round)
                    )
                }
                val open = yawnOpenAmount.coerceIn(0f, 1f)
                if (open > 0.05f) {
                    val mouthW = baseRadius * 0.125f * (0.45f + 0.55f * open) * yawProj.featureSpacingScale
                    val mouthH = baseRadius * 0.155f * (0.20f + 0.80f * open)
                    val mouthCenter = Offset(faceCenterX, faceCenterY + baseRadius * 0.26f)
                    drawOval(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                pureWhite.copy(alpha = 0.42f * open),
                                Color.Transparent
                            ),
                            center = mouthCenter,
                            radius = maxOf(mouthW, mouthH) * 1.45f
                        ),
                        topLeft = Offset(mouthCenter.x - mouthW * 1.35f, mouthCenter.y - mouthH * 1.35f),
                        size = Size(mouthW * 2.7f, mouthH * 2.7f)
                    )
                    drawOval(
                        color = pureWhite.copy(alpha = 0.88f * open),
                        topLeft = Offset(mouthCenter.x - mouthW * 0.5f, mouthCenter.y - mouthH * 0.5f),
                        size = Size(mouthW, mouthH)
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
                    FaceExpression.EXCITED, FaceExpression.CURIOUS_SPARKLE -> 0.21f
                    FaceExpression.SOFT_SULK -> 0.20f
                    FaceExpression.SHY_BLUSH -> 0.185f
                    else -> 0.195f
                }
                val basePillHeight = baseRadius * when (expression) {
                    FaceExpression.SURPRISED -> 0.42f
                    FaceExpression.CURIOUS_SPARKLE -> 0.40f
                    FaceExpression.EXCITED -> 0.39f
                    FaceExpression.SHY_BLUSH -> 0.31f
                    FaceExpression.SOFT_SULK -> 0.24f
                    else -> 0.36f
                }
                val isOneEyeWink = abs(leftBlinkProgress - rightBlinkProgress) > 0.42f

                listOf(-1f, 1f).forEach { dir ->
                    val dirScaleX = if (dir < 0f) yawProj.leftEyeScaleX else yawProj.rightEyeScaleX
                    val dirScaleY = if (dir < 0f) yawProj.leftEyeScaleY else yawProj.rightEyeScaleY
                    val eyeBlink = if (dir < 0f) leftBlinkProgress else rightBlinkProgress
                    val combinedClosure = maxOf(eyeBlink, drowsyLidAmount * 0.62f).coerceIn(0f, 1f)
                    val openness = (1f - combinedClosure).coerceIn(0.08f, 1f)
                    val pillHeight = basePillHeight * openness * dirScaleY
                    val ex = faceCenterX + dir * eyeSpacing
                    val sulkShiftY = if (expression == FaceExpression.SOFT_SULK) baseRadius * 0.03f else 0f
                    val ey = faceCenterY - dir * clampedGazeX * baseRadius * 0.03f +
                        drowsyLidAmount * baseRadius * 0.035f + sulkShiftY
                    val edgeProximity = (abs(ex) / baseRadius).coerceIn(0f, 0.85f)
                    val eyeWidth = basePillWidth * (1f - edgeProximity * 0.22f) * dirScaleX
                    val perEyeTilt = eyeCurveTilt + if (expression == FaceExpression.SHY_BLUSH) dir * 5.5f else 0f

                    if (isOneEyeWink && eyeBlink > 0.68f) {
                        // Playful curved wink arc
                        val arcW = baseRadius * 0.22f * horizontalCompress * dirScaleX
                        val arcH = baseRadius * 0.12f
                        val winkPath = Path().apply {
                            moveTo(ex - arcW / 2f, ey + arcH * 0.25f)
                            quadraticTo(ex, ey - arcH * 0.72f, ex + arcW / 2f, ey + arcH * 0.25f)
                        }
                        drawPath(
                            path = winkPath,
                            color = pureWhite,
                            style = Stroke(width = baseRadius * 0.088f, cap = StrokeCap.Round)
                        )
                    } else {
                        withTransform({
                            translate(left = ex, top = ey)
                            rotate(degrees = perEyeTilt, pivot = Offset.Zero)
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
                            if (expression == FaceExpression.SOFT_SULK && openness > 0.35f) {
                                // Delicate relaxed upper eyelid line for an adorable soft sulk
                                drawLine(
                                    color = pureWhite.copy(alpha = 0.92f),
                                    start = Offset(-eyeWidth * 0.54f, -pillHeight * 0.50f),
                                    end = Offset(eyeWidth * 0.54f, -pillHeight * 0.50f - dir * baseRadius * 0.018f),
                                    strokeWidth = baseRadius * 0.055f,
                                    cap = StrokeCap.Round
                                )
                            }
                            if (openness > 0.45f) {
                                if (expression == FaceExpression.CURIOUS_SPARKLE) {
                                    drawFourPointStar(
                                        center = Offset(-eyeWidth * 0.12f + clampedGazeX * eyeWidth * 0.06f, -pillHeight * 0.18f),
                                        size = eyeWidth * 0.38f,
                                        color = effectiveEdge.copy(alpha = 0.44f)
                                    )
                                    drawFourPointStar(
                                        center = Offset(eyeWidth * 0.34f, -pillHeight * 0.34f),
                                        size = eyeWidth * 0.22f,
                                        color = pureWhite.copy(alpha = 0.92f)
                                    )
                                } else {
                                    val glintAlpha = if (growthStage.stageNumber >= GrowthStage.GLOW.stageNumber) 0.34f else 0.20f
                                    drawCircle(
                                        color = aura.bodyEdge.copy(alpha = glintAlpha),
                                        radius = eyeWidth * 0.23f,
                                        center = Offset(
                                            -eyeWidth * 0.14f + clampedGazeX * eyeWidth * 0.08f,
                                            -pillHeight * 0.23f + clampedGazeY * pillHeight * 0.05f
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Foreground orbiting sparkles for evolved stages (Stage 3+, gentle inertia follow)
    if (growthStage.stageNumber >= GrowthStage.RADIANT.stageNumber) {
        drawEvolutionForegroundMotif(
            center = motifCenter,
            baseRadius = baseRadius,
            aura = aura,
            growthStage = growthStage,
            personality = personality,
            timeSec = timeSec
        )
    }
}

private fun DrawScope.drawEvolutionBackdropMotif(
    center: Offset,
    baseRadius: Float,
    aura: AuraColor,
    growthStage: GrowthStage,
    personality: PersonalityArchetype,
    timeSec: Float
) {
    when (personality) {
        PersonalityArchetype.SERENE -> {
            // Crystalline crescent mist ring breathing gently around Lumi
            val ringBreath = 1.24f + sin(timeSec * 1.4f) * 0.045f
            drawCircle(
                brush = Brush.sweepGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color(0xFF9FB8FF).copy(alpha = 0.38f),
                        Color.White.copy(alpha = 0.55f),
                        aura.haloGlow.copy(alpha = 0.30f),
                        Color.Transparent
                    ),
                    center = center
                ),
                radius = baseRadius * ringBreath,
                center = center,
                style = Stroke(width = 2.8f)
            )
        }
        PersonalityArchetype.HARMONIOUS, PersonalityArchetype.SPROUTING -> {
            // Soft pastel prismatic aurora arc behind Lumi
            val rot = timeSec * 14f
            withTransform({
                translate(left = center.x, top = center.y)
                rotate(degrees = rot, pivot = Offset.Zero)
            }) {
                drawOval(
                    brush = Brush.sweepGradient(
                        colors = listOf(
                            aura.bodyEdge.copy(alpha = 0.36f),
                            Color(0xFFC5B8FF).copy(alpha = 0.40f),
                            aura.cheekBlush.copy(alpha = 0.32f),
                            Color(0xFF8BEFD5).copy(alpha = 0.32f),
                            aura.bodyEdge.copy(alpha = 0.36f)
                        ),
                        center = Offset.Zero
                    ),
                    topLeft = Offset(-baseRadius * 1.32f, -baseRadius * 1.18f),
                    size = Size(baseRadius * 2.64f, baseRadius * 2.36f),
                    style = Stroke(width = 3.0f)
                )
            }
        }
        PersonalityArchetype.AFFECTIONATE -> {
            // Warm rosy glow veil
            val bloom = baseRadius * (1.36f + sin(timeSec * 1.8f) * 0.04f)
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.68f to Color.Transparent,
                        0.86f to aura.cheekBlush.copy(alpha = 0.22f),
                        1.0f to Color.Transparent
                    ),
                    center = center,
                    radius = bloom
                ),
                radius = bloom,
                center = center
            )
        }
        PersonalityArchetype.CURIOUS -> {
            // Tilted subtle orbital track for twin spica sparks
            withTransform({
                translate(left = center.x, top = center.y)
                rotate(degrees = -18f, pivot = Offset.Zero)
            }) {
                drawOval(
                    color = aura.bodyEdge.copy(alpha = 0.26f),
                    topLeft = Offset(-baseRadius * 1.38f, -baseRadius * 0.56f),
                    size = Size(baseRadius * 2.76f, baseRadius * 1.12f),
                    style = Stroke(width = 1.8f)
                )
            }
        }
    }

    // Stage 4 (Astral): outer delicate luminous constellation ring
    if (growthStage == GrowthStage.ASTRAL) {
        val outerR = baseRadius * (1.42f + sin(timeSec * 1.5f) * 0.03f)
        drawCircle(
            brush = Brush.sweepGradient(
                colors = listOf(
                    aura.haloGlow.copy(alpha = 0.32f),
                    Color.White.copy(alpha = 0.60f),
                    Color(0xFFFFE599).copy(alpha = 0.38f),
                    aura.bodyEdge.copy(alpha = 0.30f),
                    aura.haloGlow.copy(alpha = 0.32f)
                ),
                center = center
            ),
            radius = outerR,
            center = center,
            style = Stroke(width = 2.0f)
        )
    }
}

private fun DrawScope.drawEvolutionForegroundMotif(
    center: Offset,
    baseRadius: Float,
    aura: AuraColor,
    growthStage: GrowthStage,
    personality: PersonalityArchetype,
    timeSec: Float
) {
    when (personality) {
        PersonalityArchetype.AFFECTIONATE -> {
            // 4 delicate sakura-pink light petals drifting around Lumi
            for (i in 0 until 4) {
                val angle = timeSec * 0.65f + i * (twoPi() / 4f)
                val orbitR = baseRadius * (1.22f + sin(timeSec * 1.8f + i) * 0.08f)
                val px = center.x + cos(angle) * orbitR
                val py = center.y + sin(angle) * orbitR * 0.74f
                val alpha = 0.45f + 0.35f * ((sin(timeSec * 2.2f + i) + 1f) * 0.5f)
                drawMiniHeart(
                    center = Offset(px, py),
                    size = baseRadius * 0.075f,
                    color = aura.cheekBlush.copy(alpha = alpha)
                )
            }
        }
        PersonalityArchetype.CURIOUS -> {
            // Twin luminous spica sparks orbiting briskly
            for (i in 0 until 2) {
                val angle = timeSec * 1.9f + i * PI.toFloat()
                val rawX = cos(angle) * baseRadius * 1.38f
                val rawY = sin(angle) * baseRadius * 0.56f
                val tiltRad = -18f * (PI.toFloat() / 180f)
                val rx = rawX * cos(tiltRad) - rawY * sin(tiltRad)
                val ry = rawX * sin(tiltRad) + rawY * cos(tiltRad)
                val pt = Offset(center.x + rx, center.y + ry)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFFFFE58F).copy(alpha = 0.7f), Color.Transparent),
                        center = pt,
                        radius = baseRadius * 0.18f
                    ),
                    radius = baseRadius * 0.18f,
                    center = pt
                )
                drawFourPointStar(
                    center = pt,
                    size = baseRadius * 0.095f,
                    color = Color.White
                )
            }
        }
        PersonalityArchetype.SERENE -> {
            // Floating peaceful moonlit dew pearl sliding along the crescent ring
            val angle = timeSec * 0.55f - PI.toFloat() * 0.3f
            val pt = Offset(
                center.x + cos(angle) * baseRadius * 1.24f,
                center.y + sin(angle) * baseRadius * 1.24f
            )
            drawCircle(
                color = Color(0xFFAEC5FF).copy(alpha = 0.45f),
                radius = baseRadius * 0.13f,
                center = pt
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.92f),
                radius = baseRadius * 0.055f,
                center = pt
            )
        }
        PersonalityArchetype.HARMONIOUS, PersonalityArchetype.SPROUTING -> {
            // Three gentle prism light beads
            val prismColors = listOf(aura.bodyEdge, Color(0xFFC5B8FF), aura.cheekBlush)
            for (i in 0 until 3) {
                val angle = timeSec * 0.85f + i * (twoPi() / 3f)
                val pt = Offset(
                    center.x + cos(angle) * baseRadius * 1.28f,
                    center.y + sin(angle) * baseRadius * 1.14f
                )
                drawCircle(
                    color = prismColors[i].copy(alpha = 0.55f),
                    radius = baseRadius * 0.095f,
                    center = pt
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.92f),
                    radius = baseRadius * 0.045f,
                    center = pt
                )
            }
        }
    }

    // Stage 4 (Astral): 4 twinkling 4-point astral stars along the outer halo
    if (growthStage == GrowthStage.ASTRAL) {
        for (i in 0 until 4) {
            val angle = -timeSec * 0.45f + i * (twoPi() / 4f) + 0.4f
            val pt = Offset(
                center.x + cos(angle) * baseRadius * 1.42f,
                center.y + sin(angle) * baseRadius * 1.42f
            )
            val twinkle = 0.55f + 0.45f * ((sin(timeSec * 3.4f + i * 1.7f) + 1f) * 0.5f)
            drawFourPointStar(
                center = pt,
                size = baseRadius * (0.065f + 0.035f * twinkle),
                color = Color(0xFFFFF1B8).copy(alpha = 0.92f * twinkle)
            )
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
    val bloomRadius = baseRadius * (1.42f + energy * 0.48f)
    drawCircle(
        brush = Brush.radialGradient(
            colorStops = arrayOf(
                0.55f to aura.haloGlow.copy(alpha = 0.14f + energy * 0.20f),
                0.82f to aura.bodyEdge.copy(alpha = 0.08f + energy * 0.12f),
                1.0f to Color.Transparent
            ),
            center = center,
            radius = bloomRadius
        ),
        radius = bloomRadius,
        center = center
    )

    // Voice-reactive organic undulating acoustic ribbon ring
    val wavePath = Path()
    val segments = 48
    val ribbonBaseR = baseRadius * (1.22f + energy * 0.18f)
    val amp = baseRadius * (0.025f + energy * 0.11f)
    for (s in 0..segments) {
        val theta = (s.toFloat() / segments) * twoPi()
        val harmonic = sin(theta * 5f + timeSec * 5.2f) * 0.6f + cos(theta * 3f - timeSec * 3.8f) * 0.4f
        val r = ribbonBaseR + harmonic * amp
        val px = center.x + cos(theta) * r
        val py = center.y + sin(theta) * r
        if (s == 0) wavePath.moveTo(px, py) else wavePath.lineTo(px, py)
    }
    wavePath.close()
    drawPath(
        path = wavePath,
        brush = Brush.sweepGradient(
            colors = listOf(
                aura.bodyCore.copy(alpha = 0.34f + energy * 0.36f),
                aura.cheekBlush.copy(alpha = 0.28f + energy * 0.34f),
                aura.haloGlow.copy(alpha = 0.34f + energy * 0.36f),
                aura.bodyCore.copy(alpha = 0.34f + energy * 0.36f)
            ),
            center = center
        ),
        style = Stroke(width = 2.6f + energy * 2.2f)
    )

    // 3 gentle concentric porcelain-glass sound-wave rings expanding outward
    for (i in 0 until 3) {
        val phase = ((timeSec * (0.55f + energy * 0.38f)) + i / 3f) % 1f
        val ringRadius = baseRadius * (1.06f + phase * (0.72f + energy * 0.52f))
        val ringAlpha = ((1f - phase) * (0.28f + energy * 0.44f)).coerceIn(0f, 0.74f)
        val strokeWidth = (2.0f + energy * 2.2f) * (1f - phase * 0.45f)
        drawCircle(
            color = if (i % 2 == 0) aura.bodyCore.copy(alpha = ringAlpha) else aura.haloGlow.copy(alpha = ringAlpha),
            radius = ringRadius,
            center = center,
            style = Stroke(width = strokeWidth)
        )
    }
}

fun DrawScope.drawVoiceEmotionAura(
    center: Offset,
    baseRadius: Float,
    emotion: VoiceEmotion,
    intensity: Float,
    timeSec: Float
) {
    val alpha = intensity.coerceIn(0f, 1f)
    if (alpha <= 0.02f) return
    val pulse = 1f + sin(timeSec * 4.2f) * 0.05f
    val glowRadius = baseRadius * (1.62f + (1f - alpha) * 0.25f) * pulse
    drawCircle(
        brush = Brush.radialGradient(
            colorStops = arrayOf(
                0.48f to emotion.accentColor.copy(alpha = 0.24f * alpha),
                0.78f to emotion.accentColor.copy(alpha = 0.11f * alpha),
                1.0f to Color.Transparent
            ),
            center = center,
            radius = glowRadius
        ),
        radius = glowRadius,
        center = center
    )
    drawCircle(
        color = emotion.accentColor.copy(alpha = 0.34f * alpha),
        radius = baseRadius * (1.28f + (1f - alpha) * 0.32f),
        center = center,
        style = Stroke(width = 2.4f * alpha.coerceAtLeast(0.3f))
    )
}

fun DrawScope.drawLightCharm(
    charm: LightCharm,
    center: Offset,
    baseRadius: Float,
    scaleX: Float,
    scaleY: Float,
    tiltDeg: Float,
    aura: AuraColor,
    timeSec: Float,
    inertiaOffset: Offset = Offset.Zero,
    stretchAngleDeg: Float = 0f,
    stretchIntensity: Float = 0f,
    yawAngleDeg: Float = 0f
) {
    if (charm == LightCharm.NONE) return
    val bob = sin(timeSec * 2.8f) * (baseRadius * 0.045f)
    val clampedStretch = stretchIntensity.coerceIn(0f, 0.62f)
    val stretchAlong = 1f + clampedStretch
    val stretchPerp = 1f / (1f + clampedStretch * 0.72f)
    val stretchRad = stretchAngleDeg * (PI.toFloat() / 180f)
    val verticalDomeExtent = if (clampedStretch > 0.002f) {
        hypot(stretchAlong * sin(stretchRad), stretchPerp * cos(stretchRad))
    } else {
        1f
    }
    val domeRideY = -(verticalDomeExtent - 1f) * baseRadius * 0.75f
    val yawRad = (yawAngleDeg.coerceIn(-55f, 55f) * PI / 180.0).toFloat()
    val yawOrbitX = sin(yawRad) * baseRadius * 0.20f
    val yawForeshortenX = cos(yawRad).coerceIn(0.68f, 1f)

    withTransform({
        translate(left = center.x + inertiaOffset.x + yawOrbitX, top = center.y + inertiaOffset.y + domeRideY)
        rotate(degrees = tiltDeg * 0.75f, pivot = Offset.Zero)
        scale(scaleX = ((scaleX + 1f) * 0.5f) * yawForeshortenX, scaleY = (scaleY + 1f) * 0.5f, pivot = Offset.Zero)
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
