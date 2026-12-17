package com.example.ui.creature

import com.example.data.CompanionMood
import com.example.data.GrowthStage
import com.example.data.PersonalityArchetype
import com.example.data.SocialPosture
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

internal enum class BodyTouchZone {
    CROWN_HEAD,
    CHEEK,
    BELLY
}

internal fun classifyBodyTouchZone(
    localDx: Float,
    localDy: Float,
    radius: Float
): BodyTouchZone {
    val safeR = radius.coerceAtLeast(1f)
    val nx = localDx / safeR
    val ny = localDy / safeR
    return when {
        ny <= -0.32f && abs(nx) <= 0.78f -> BodyTouchZone.CROWN_HEAD
        abs(nx) >= 0.36f && ny in -0.38f..0.42f -> BodyTouchZone.CHEEK
        else -> BodyTouchZone.BELLY
    }
}

internal data class MotionPersonalityParams(
    val breathCadenceMultiplier: Float = 1f,
    val buoyancyAmplitudeMultiplier: Float = 1f,
    val squishSoftnessMultiplier: Float = 1f,
    val gazeResponsivenessMultiplier: Float = 1f,
    val yawTurnRangeMultiplier: Float = 1f,
    val microSaccadeRateMultiplier: Float = 1f
)

internal fun resolveMotionPersonality(
    stage: GrowthStage,
    archetype: PersonalityArchetype,
    mood: CompanionMood,
    posture: SocialPosture
): MotionPersonalityParams {
    var breath = 1f
    var buoyancy = 1f
    var squish = 1f
    var gaze = 1f
    var yaw = 1f
    var saccade = 1f

    when (stage) {
        GrowthStage.SPROUT -> {
            breath *= 1.07f
            buoyancy *= 0.96f
            squish *= 1.12f
            yaw *= 0.94f
        }
        GrowthStage.GLOW -> {
            breath *= 1.02f
            buoyancy *= 1.03f
            squish *= 1.05f
        }
        GrowthStage.RADIANT -> {
            breath *= 0.96f
            buoyancy *= 1.06f
            gaze *= 1.04f
            yaw *= 1.03f
        }
        GrowthStage.ASTRAL -> {
            breath *= 0.90f
            buoyancy *= 1.12f
            squish *= 0.95f
            yaw *= 1.06f
        }
    }

    when (archetype) {
        PersonalityArchetype.SPROUTING -> {
            gaze *= 1.08f
            saccade *= 1.12f
            squish *= 1.04f
        }
        PersonalityArchetype.AFFECTIONATE -> {
            buoyancy *= 1.06f
            squish *= 1.08f
            gaze *= 1.06f
        }
        PersonalityArchetype.CURIOUS -> {
            gaze *= 1.15f
            yaw *= 1.12f
            saccade *= 1.22f
        }
        PersonalityArchetype.SERENE -> {
            breath *= 0.88f
            gaze *= 0.86f
            saccade *= 0.78f
            squish *= 0.96f
        }
        PersonalityArchetype.HARMONIOUS -> {
            buoyancy *= 1.05f
            yaw *= 1.04f
        }
    }

    when (mood) {
        CompanionMood.PLAYFUL -> {
            breath *= 1.10f
            buoyancy *= 1.10f
            gaze *= 1.10f
            saccade *= 1.12f
        }
        CompanionMood.BLISSFUL -> {
            breath *= 0.95f
            buoyancy *= 1.08f
            squish *= 1.06f
        }
        CompanionMood.HAPPY -> {
            breath *= 1.03f
            buoyancy *= 1.04f
        }
        CompanionMood.CALM -> {
            breath *= 0.92f
            saccade *= 0.86f
        }
        CompanionMood.HUNGRY -> {
            breath *= 1.06f
            buoyancy *= 0.95f
            saccade *= 1.14f
        }
        CompanionMood.SLEEPY -> {
            breath *= 0.82f
            buoyancy *= 0.84f
            squish *= 1.08f
            gaze *= 0.74f
            saccade *= 0.65f
        }
    }

    when (posture) {
        SocialPosture.OPEN_WARM -> {
            gaze *= 1.06f
            yaw *= 1.05f
        }
        SocialPosture.SHY_WAIT -> {
            gaze *= 0.88f
            yaw *= 0.86f
            saccade *= 1.08f
        }
        SocialPosture.SELF_ABSORBED -> {
            breath *= 0.94f
            gaze *= 0.82f
        }
        SocialPosture.SEEKING_ATTENTION -> {
            buoyancy *= 1.06f
            gaze *= 1.12f
            saccade *= 1.10f
        }
        SocialPosture.SOFT_SULK -> {
            breath *= 0.90f
            buoyancy *= 0.86f
            gaze *= 0.78f
            yaw *= 1.08f
        }
    }

    return MotionPersonalityParams(
        breathCadenceMultiplier = breath.coerceIn(0.68f, 1.38f),
        buoyancyAmplitudeMultiplier = buoyancy.coerceIn(0.72f, 1.35f),
        squishSoftnessMultiplier = squish.coerceIn(0.82f, 1.32f),
        gazeResponsivenessMultiplier = gaze.coerceIn(0.65f, 1.40f),
        yawTurnRangeMultiplier = yaw.coerceIn(0.75f, 1.28f),
        microSaccadeRateMultiplier = saccade.coerceIn(0.60f, 1.45f)
    )
}

internal data class YawFaceProjection(
    val yawRad: Float,
    val faceCenterShiftXRatio: Float,
    val featureSpacingScale: Float,
    val leftEyeScaleX: Float,
    val rightEyeScaleX: Float,
    val leftEyeScaleY: Float,
    val rightEyeScaleY: Float,
    val highlightShiftXRatio: Float
)

internal fun computeYawFaceProjection(yawAngleDeg: Float): YawFaceProjection {
    val clampedDeg = yawAngleDeg.coerceIn(-55f, 55f)
    val rad = (clampedDeg * PI / 180.0).toFloat()
    val sinY = sin(rad)
    val cosY = cos(rad)
    val eyeAzimuth = 0.32f
    val baseCos = cos(eyeAzimuth)
    val leftFacing = (cos(rad - eyeAzimuth) / baseCos).coerceIn(0.55f, 1.12f)
    val rightFacing = (cos(rad + eyeAzimuth) / baseCos).coerceIn(0.55f, 1.12f)
    val leftVert = (0.94f + 0.06f * leftFacing).coerceIn(0.92f, 1.03f)
    val rightVert = (0.94f + 0.06f * rightFacing).coerceIn(0.92f, 1.03f)

    return YawFaceProjection(
        yawRad = rad,
        faceCenterShiftXRatio = sinY * 0.36f,
        featureSpacingScale = cosY.coerceIn(0.58f, 1f),
        leftEyeScaleX = leftFacing,
        rightEyeScaleX = rightFacing,
        leftEyeScaleY = leftVert,
        rightEyeScaleY = rightVert,
        highlightShiftXRatio = -sinY * 0.16f
    )
}

internal data class ContourPoint(
    val x: Float,
    val y: Float
)

data class OrganicBodyDeformation(
    val meltAmount: Float = 0f,
    val floorSquishAmount: Float = 0f,
    val wallSquishAmount: Float = 0f,
    val wallSquishSide: Float = 0f,
    val touchIndentAngleRad: Float = 0f,
    val touchIndentStrength: Float = 0f,
    val glassPressAmount: Float = 0f,
    val glassPressDirX: Float = 0f,
    val jigglePhase: Float = 0f,
    val jiggleAmp: Float = 0f,
    val crownPatFlatten: Float = 0f
) {
    val isActive: Boolean
        get() = meltAmount > 0.004f ||
            floorSquishAmount > 0.004f ||
            (wallSquishAmount > 0.004f && abs(wallSquishSide) > 0.1f) ||
            touchIndentStrength > 0.004f ||
            glassPressAmount > 0.004f ||
            jiggleAmp > 0.004f ||
            crownPatFlatten > 0.004f

    companion object {
        val NONE = OrganicBodyDeformation()
    }
}

internal fun computeOrganicContourPoint(
    angleRad: Float,
    radiusX: Float,
    radiusY: Float,
    deformation: OrganicBodyDeformation
): ContourPoint {
    val cosA = cos(angleRad)
    val sinA = sin(angleRad)
    var dx = cosA
    var dy = sinA
    var radialScale = 1f

    val melt = deformation.meltAmount.coerceIn(0f, 1f)
    if (melt > 0.001f) {
        if (sinA > 0f) {
            val bot = sinA.pow(2)
            dy -= melt * 0.13f * bot
            dx *= 1f + melt * 0.14f * bot
        } else {
            dy += melt * 0.05f * (-sinA)
        }
    }

    val floorSquish = deformation.floorSquishAmount.coerceIn(0f, 1f)
    if (floorSquish > 0.001f) {
        if (sinA > 0.1f) {
            val bot = ((sinA - 0.1f) / 0.9f).coerceIn(0f, 1f)
            dy -= floorSquish * 0.14f * bot * bot
        }
        val waistNorm = (sinA - 0.35f) / 0.42f
        val waist = exp(-(waistNorm * waistNorm))
        dx *= 1f + floorSquish * 0.11f * waist
    }

    val wallSquish = deformation.wallSquishAmount.coerceIn(0f, 1f)
    if (wallSquish > 0.001f && abs(deformation.wallSquishSide) > 0.1f) {
        val dir = if (deformation.wallSquishSide > 0f) 1f else -1f
        val sideAlign = (cosA * dir).coerceIn(0f, 1f)
        dx -= dir * wallSquish * 0.13f * sideAlign * sideAlign
        dy *= 1f + wallSquish * 0.06f * (1f - abs(sinA))
    }

    val glassPress = deformation.glassPressAmount.coerceIn(0f, 1f)
    if (glassPress > 0.001f) {
        val dir = if (deformation.glassPressDirX >= 0f) 1f else -1f
        val verticalFocus = (1f - abs(sinA - 0.08f) * 0.45f).coerceIn(0f, 1f)
        val cheekAlign = (cosA * dir).coerceIn(0f, 1f) * verticalFocus
        dx -= dir * glassPress * 0.09f * cheekAlign * cheekAlign
        dy *= 1f + glassPress * 0.04f * cheekAlign
    }

    val indent = deformation.touchIndentStrength.coerceIn(0f, 1f)
    if (indent > 0.001f) {
        val d = angleRad - deformation.touchIndentAngleRad
        val wrapped = atan2(sin(d), cos(d))
        val indentKernel = exp(-(wrapped * wrapped) / 0.15f)
        val shoulderArg = (abs(wrapped) - 0.58f) / 0.22f
        val shoulderKernel = exp(-(shoulderArg * shoulderArg))
        radialScale -= indent * 0.14f * indentKernel
        radialScale += indent * 0.032f * shoulderKernel
    }

    val crownPat = deformation.crownPatFlatten.coerceIn(0f, 1f)
    if (crownPat > 0.001f) {
        if (sinA < -0.15f) {
            val topWeight = ((-sinA - 0.15f) / 0.85f).coerceIn(0f, 1f)
            dy += crownPat * 0.11f * topWeight * topWeight
        }
        dx *= 1f + crownPat * 0.06f * (1f - sinA * sinA)
    }

    val jiggle = deformation.jiggleAmp.coerceIn(0f, 1f)
    if (jiggle > 0.001f) {
        val phase = deformation.jigglePhase
        val ripple = sin(angleRad * 2f + phase) * 0.045f +
            cos(angleRad * 3f - phase * 1.35f) * 0.025f
        radialScale += jiggle * ripple
    }

    val safeScale = radialScale.coerceIn(0.76f, 1.24f)
    return ContourPoint(
        x = dx * safeScale * radiusX,
        y = dy * safeScale * radiusY
    )
}

internal fun computeCorePulseScale(
    baseBreathPulse: Float,
    vocalPulseTimer: Float,
    heartbeatPulseTimer: Float,
    yawnProgress: Float = 0f
): Float {
    val vocalBoost = if (vocalPulseTimer > 0f) {
        val v = (vocalPulseTimer / 0.38f).coerceIn(0f, 1f)
        sin((1f - v) * PI.toFloat()).coerceAtLeast(0f) * 0.13f + v * 0.04f
    } else {
        0f
    }

    val heartBoost = if (heartbeatPulseTimer > 0f) {
        val p = 1f - (heartbeatPulseTimer / 0.62f).coerceIn(0f, 1f)
        val lubArg = (p - 0.16f) / 0.09f
        val dubArg = (p - 0.42f) / 0.11f
        val lub = exp(-(lubArg * lubArg)) * 0.11f
        val dub = exp(-(dubArg * dubArg)) * 0.15f
        lub + dub
    } else {
        0f
    }

    val yawnBoost = if (yawnProgress > 0f) {
        sin(yawnProgress.coerceIn(0f, 1f) * PI.toFloat()).coerceAtLeast(0f) * 0.06f
    } else {
        0f
    }

    return (baseBreathPulse + vocalBoost + heartBoost + yawnBoost).coerceIn(0.85f, 1.38f)
}
