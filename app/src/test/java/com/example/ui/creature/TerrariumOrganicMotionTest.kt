package com.example.ui.creature

import com.example.data.CompanionMood
import com.example.data.GrowthStage
import com.example.data.PersonalityArchetype
import com.example.data.SocialPosture
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TerrariumOrganicMotionTest {

    @Test
    fun classifyBodyTouchZone_distinguishesCrownCheeksAndBellySafely() {
        val radius = 100f
        assertEquals(BodyTouchZone.CROWN_HEAD, classifyBodyTouchZone(0f, -65f, radius))
        assertEquals(BodyTouchZone.CHEEK, classifyBodyTouchZone(-62f, 5f, radius))
        assertEquals(BodyTouchZone.CHEEK, classifyBodyTouchZone(62f, -8f, radius))
        assertEquals(BodyTouchZone.BELLY, classifyBodyTouchZone(0f, 55f, radius))
        assertEquals(BodyTouchZone.BELLY, classifyBodyTouchZone(0f, 0f, radius))

        // Zero or negative radius should never divide by zero or crash
        val safeZone = classifyBodyTouchZone(0f, -20f, 0f)
        assertTrue(safeZone in BodyTouchZone.entries)
    }

    @Test
    fun resolveMotionPersonality_reflectsStageMoodArchetypeAndStaysBounded() {
        val sproutCuriousPlayful = resolveMotionPersonality(
            stage = GrowthStage.SPROUT,
            archetype = PersonalityArchetype.CURIOUS,
            mood = CompanionMood.PLAYFUL,
            posture = SocialPosture.SEEKING_ATTENTION
        )
        val astralSereneSleepy = resolveMotionPersonality(
            stage = GrowthStage.ASTRAL,
            archetype = PersonalityArchetype.SERENE,
            mood = CompanionMood.SLEEPY,
            posture = SocialPosture.SELF_ABSORBED
        )

        assertTrue(sproutCuriousPlayful.squishSoftnessMultiplier > astralSereneSleepy.squishSoftnessMultiplier)
        assertTrue(sproutCuriousPlayful.breathCadenceMultiplier > astralSereneSleepy.breathCadenceMultiplier)
        assertTrue(sproutCuriousPlayful.microSaccadeRateMultiplier > astralSereneSleepy.microSaccadeRateMultiplier)
        assertTrue(sproutCuriousPlayful.gazeResponsivenessMultiplier > astralSereneSleepy.gazeResponsivenessMultiplier)

        val sproutCalm = resolveMotionPersonality(
            stage = GrowthStage.SPROUT,
            archetype = PersonalityArchetype.HARMONIOUS,
            mood = CompanionMood.CALM,
            posture = SocialPosture.OPEN_WARM
        )
        val astralCalm = resolveMotionPersonality(
            stage = GrowthStage.ASTRAL,
            archetype = PersonalityArchetype.HARMONIOUS,
            mood = CompanionMood.CALM,
            posture = SocialPosture.OPEN_WARM
        )
        assertTrue(astralCalm.buoyancyAmplitudeMultiplier > sproutCalm.buoyancyAmplitudeMultiplier)

        for (stage in GrowthStage.entries) {
            for (archetype in PersonalityArchetype.entries) {
                for (mood in CompanionMood.entries) {
                    for (posture in SocialPosture.entries) {
                        val p = resolveMotionPersonality(stage, archetype, mood, posture)
                        assertTrue(p.breathCadenceMultiplier in 0.68f..1.38f)
                        assertTrue(p.buoyancyAmplitudeMultiplier in 0.72f..1.35f)
                        assertTrue(p.squishSoftnessMultiplier in 0.82f..1.32f)
                        assertTrue(p.gazeResponsivenessMultiplier in 0.65f..1.40f)
                        assertTrue(p.yawTurnRangeMultiplier in 0.75f..1.28f)
                        assertTrue(p.microSaccadeRateMultiplier in 0.60f..1.45f)
                    }
                }
            }
        }
    }

    @Test
    fun computeYawFaceProjection_isSymmetricClampedAndForeshortensFarEye() {
        val zero = computeYawFaceProjection(0f)
        assertEquals(0f, zero.yawRad, 1e-5f)
        assertEquals(0f, zero.faceCenterShiftXRatio, 1e-5f)
        assertEquals(1f, zero.featureSpacingScale, 1e-5f)
        assertEquals(1f, zero.leftEyeScaleX, 1e-5f)
        assertEquals(1f, zero.rightEyeScaleX, 1e-5f)
        assertEquals(0f, zero.highlightShiftXRatio, 1e-5f)

        val rightTurn = computeYawFaceProjection(28f)
        val leftTurn = computeYawFaceProjection(-28f)

        assertTrue(rightTurn.faceCenterShiftXRatio > 0f)
        assertTrue(rightTurn.featureSpacingScale < 1f)
        assertTrue(rightTurn.leftEyeScaleX > rightTurn.rightEyeScaleX)

        assertEquals(-rightTurn.faceCenterShiftXRatio, leftTurn.faceCenterShiftXRatio, 1e-5f)
        assertEquals(rightTurn.featureSpacingScale, leftTurn.featureSpacingScale, 1e-5f)
        assertEquals(rightTurn.leftEyeScaleX, leftTurn.rightEyeScaleX, 1e-5f)
        assertEquals(rightTurn.rightEyeScaleX, leftTurn.leftEyeScaleX, 1e-5f)
        assertEquals(-rightTurn.highlightShiftXRatio, leftTurn.highlightShiftXRatio, 1e-5f)

        // Clamps extreme yaw cleanly at +-55 deg
        assertEquals(computeYawFaceProjection(55f), computeYawFaceProjection(140f))
        assertEquals(computeYawFaceProjection(-55f), computeYawFaceProjection(-140f))
    }

    @Test
    fun computeOrganicContourPoint_handlesIdleFloorWallIndentAndMeltCleanly() {
        assertFalse(OrganicBodyDeformation.NONE.isActive)
        val r = 100f
        val pRight = computeOrganicContourPoint(0f, r, r, OrganicBodyDeformation.NONE)
        val pBottom = computeOrganicContourPoint((PI / 2.0).toFloat(), r, r, OrganicBodyDeformation.NONE)
        assertEquals(r, pRight.x, 1e-3f)
        assertEquals(0f, pRight.y, 1e-3f)
        assertEquals(0f, pBottom.x, 1e-3f)
        assertEquals(r, pBottom.y, 1e-3f)

        // Floor squish flattens bottom contact and widens lower waist
        val floorDef = OrganicBodyDeformation(floorSquishAmount = 0.8f)
        assertTrue(floorDef.isActive)
        val floorBottom = computeOrganicContourPoint((PI / 2.0).toFloat(), r, r, floorDef)
        assertTrue(floorBottom.y < r * 0.95f)
        val waistAngle = 0.36f
        val floorWaist = computeOrganicContourPoint(waistAngle, r, r, floorDef)
        assertTrue(floorWaist.x > cos(waistAngle) * r * 1.04f)

        // Right-wall squish flattens right edge while leaving opposite left edge undisturbed
        val wallDef = OrganicBodyDeformation(wallSquishAmount = 0.85f, wallSquishSide = 1f)
        assertTrue(wallDef.isActive)
        val struckRight = computeOrganicContourPoint(0f, r, r, wallDef)
        val freeLeft = computeOrganicContourPoint(PI.toFloat(), r, r, wallDef)
        assertTrue(struckRight.x < r * 0.93f)
        assertEquals(-r, freeLeft.x, 1e-2f)

        // Fingertip dimple indents right at touch angle and stays safely bounded
        val indentDef = OrganicBodyDeformation(touchIndentAngleRad = 0f, touchIndentStrength = 0.9f)
        assertTrue(indentDef.isActive)
        val indented = computeOrganicContourPoint(0f, r, r, indentDef)
        val shoulder = computeOrganicContourPoint(0.58f, r, r, indentDef)
        assertTrue(hypot(indented.x, indented.y) < r * 0.92f)
        assertTrue(hypot(shoulder.x, shoulder.y) > r * 1.005f)

        // Warm melt flattens bottom and widens lower contour
        val meltDef = OrganicBodyDeformation(meltAmount = 0.9f)
        assertTrue(meltDef.isActive)
        val meltBottom = computeOrganicContourPoint((PI / 2.0).toFloat(), r, r, meltDef)
        val meltSlope = computeOrganicContourPoint((PI / 4.0).toFloat(), r, r, meltDef)
        assertTrue(meltBottom.y < r * 0.92f)
        assertTrue(meltSlope.x > cos((PI / 4.0).toFloat()) * r * 1.03f)

        // Jiggle harmonic stays finite and within safe deformation envelope
        val jiggleDef = OrganicBodyDeformation(jigglePhase = 1.2f, jiggleAmp = 0.95f)
        for (i in 0 until 32) {
            val angle = (i / 32f) * (2f * PI.toFloat())
            val pt = computeOrganicContourPoint(angle, r, r, jiggleDef)
            val dist = hypot(pt.x, pt.y)
            assertTrue(dist in (r * 0.75f)..(r * 1.25f))
        }
    }

    @Test
    fun computeCorePulseScale_tracksVocalHeartbeatLubDubYawnAndClamps() {
        assertEquals(1.0f, computeCorePulseScale(1.0f, 0f, 0f, 0f), 1e-5f)

        // Vocal pulse gives crisp smooth bloom
        val vocal = computeCorePulseScale(1.0f, vocalPulseTimer = 0.20f, heartbeatPulseTimer = 0f)
        assertTrue(vocal > 1.05f)

        // Heartbeat lub-dub produces two distinct peaks separated by a valley
        // duration = 0.62s -> p = 0.16 (t = 0.5208), valley p = 0.28 (t = 0.4464), p = 0.42 (t = 0.3596)
        val lubPeak = computeCorePulseScale(1.0f, 0f, heartbeatPulseTimer = 0.5208f)
        val valley = computeCorePulseScale(1.0f, 0f, heartbeatPulseTimer = 0.4464f)
        val dubPeak = computeCorePulseScale(1.0f, 0f, heartbeatPulseTimer = 0.3596f)
        assertTrue(lubPeak > valley + 0.03f)
        assertTrue(dubPeak > valley + 0.05f)
        assertTrue(dubPeak > lubPeak)

        // Yawn peak lifts core scale gently
        val yawnPeak = computeCorePulseScale(1.0f, 0f, 0f, yawnProgress = 0.5f)
        assertTrue(abs(yawnPeak - 1.06f) < 0.01f)

        // Upper clamp guard
        val extreme = computeCorePulseScale(1.30f, 0.20f, 0.36f, 0.5f)
        assertEquals(1.38f, extreme, 1e-5f)
    }
}
