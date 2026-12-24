package com.example

import com.example.data.KeepsakeKind
import com.example.sensory.AcousticAsset
import com.example.sensory.CueCooldownTracker
import com.example.sensory.SensoryFeedbackEngine
import com.example.sensory.SoundCue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Local JVM unit tests verifying Lumi's real-sample SoundPool acoustic design:
 * - Selective acoustic subtraction (ambient/device-motion cues remain silent / haptics only)
 * - Whisper-quiet tactile physical cue recipes, asset mappings & max-2-note restraint
 * - Independent cooldown isolation so continuous physical cues never block milestone sounds
 * - 7-material Keepsake assignment with ±5% deterministic seed individuality
 * - Perceptual volume scaling & 65% night/lamp environment attenuation
 */
class SensoryAcousticDesignTest {

    @Test
    fun subtractedPhysicalCues_resolveToSilence() {
        val silentCues = setOf(
            SoundCue.DEW_SETTLE,
            SoundCue.DIZZY_SWIRL,
            SoundCue.BUBBLE_FLOAT
        )
        for (cue in silentCues) {
            val recipe = SensoryFeedbackEngine.resolveCueRecipe(cue)
            assertTrue("$cue should remain subtracted (silent)", recipe.isEmpty())
        }
        val actualSilentCues = SoundCue.entries.filter {
            SensoryFeedbackEngine.resolveCueRecipe(it).isEmpty()
        }.toSet()
        assertEquals("Only DEW_SETTLE, DIZZY_SWIRL, and BUBBLE_FLOAT should be silent", silentCues, actualSilentCues)
    }

    @Test
    fun activeCues_useValidSoundPoolRatesAndNoArpeggioRuns() {
        val silentCues = setOf(
            SoundCue.DEW_SETTLE,
            SoundCue.DIZZY_SWIRL,
            SoundCue.BUBBLE_FLOAT
        )
        val expressiveLayerCues = setOf(
            SoundCue.VOICE_WARM_HARP,
            SoundCue.VOICE_PLAYFUL_MARIMBA,
            SoundCue.VOICE_COMFORT_CHORD,
            SoundCue.VOICE_LULLABY_TRIAD,
            SoundCue.VOICE_CHEER_CHIME,
            SoundCue.REUNION_BELL
        )
        val restoredAndNewTactileCues = setOf(
            SoundCue.SOFT_PET_RUSTLE,
            SoundCue.FOG_WIPE_SIGH,
            SoundCue.GLASS_TOUCH,
            SoundCue.MOCHI_BOUNCE,
            SoundCue.MOCHI_RELEASE,
            SoundCue.MOCHI_STRETCH_PULL,
            SoundCue.SOFT_GIGGLE_FLUTTER,
            SoundCue.TREAT_CHARGE_READY,
            SoundCue.HUG_HEARTBEAT_WARM,
            SoundCue.LUMI_VOICE_COO,
            SoundCue.LUMI_VOICE_CHIRP,
            SoundCue.LUMI_SOFT_EXHALE
        )
        for (cue in restoredAndNewTactileCues) {
            val recipe = SensoryFeedbackEngine.resolveCueRecipe(cue)
            assertTrue("$cue must be active with 1 or 2 notes", recipe.size in 1..2)
        }

        for (cue in SoundCue.entries) {
            if (cue in silentCues) continue
            val recipe = SensoryFeedbackEngine.resolveCueRecipe(cue)
            val maxAllowedNotes = if (cue in expressiveLayerCues) 3 else 2
            assertTrue("$cue must emit 1..$maxAllowedNotes notes only (no arpeggios)", recipe.size in 1..maxAllowedNotes)
            for (note in recipe) {
                assertTrue("$cue baseGain out of bounds: ${note.baseGain}", note.baseGain in 0.15f..1.0f)
                assertTrue("$cue baseRate out of SoundPool bounds: ${note.baseRate}", note.baseRate in 0.50f..2.00f)
                assertTrue("$cue jitterFraction out of bounds", note.jitterFraction in 0.01f..0.035f)
            }
        }

        // Verify signature scene mappings
        val knock = SensoryFeedbackEngine.resolveCueRecipe(SoundCue.GLASS_KNOCK)
        assertEquals(2, knock.size)
        assertEquals(AcousticAsset.TAP_SOFT, knock[0].asset)
        assertEquals(AcousticAsset.TAP_BRIGHT, knock[1].asset)
        assertEquals(90L, knock[1].delayMs)

        val bubblePop = SensoryFeedbackEngine.resolveCueRecipe(SoundCue.BUBBLE_POP)
        assertEquals(AcousticAsset.WATER_DROP, bubblePop.single().asset)
        assertEquals(1.12f, bubblePop.single().baseRate, 0.01f)

        val lampOff = SensoryFeedbackEngine.resolveCueRecipe(SoundCue.LAMP_EXTINGUISH)
        assertEquals(AcousticAsset.MARIMBA_WARM_LOW, lampOff.single().asset)
        assertEquals(0.92f, lampOff.single().baseRate, 0.01f)

        // Verify tactile micro-cue details
        val glassTouch = SensoryFeedbackEngine.resolveCueRecipe(SoundCue.GLASS_TOUCH).single()
        assertEquals(AcousticAsset.TAP_SOFT, glassTouch.asset)
        assertTrue("GLASS_TOUCH must be noticeably quieter than GLASS_KNOCK", glassTouch.baseGain < knock[0].baseGain)

        val mochiBounce = SensoryFeedbackEngine.resolveCueRecipe(SoundCue.MOCHI_BOUNCE).single()
        val mochiRelease = SensoryFeedbackEngine.resolveCueRecipe(SoundCue.MOCHI_RELEASE).single()
        val mochiStretch = SensoryFeedbackEngine.resolveCueRecipe(SoundCue.MOCHI_STRETCH_PULL).single()
        assertEquals(AcousticAsset.MOCHI_SQUISH, mochiBounce.asset)
        assertEquals(AcousticAsset.MOCHI_SQUISH, mochiRelease.asset)
        assertEquals(AcousticAsset.MOCHI_SQUISH, mochiStretch.asset)
        assertTrue("MOCHI_RELEASE should bounce slightly higher than MOCHI_BOUNCE", mochiRelease.baseRate > mochiBounce.baseRate)

        val giggle = SensoryFeedbackEngine.resolveCueRecipe(SoundCue.SOFT_GIGGLE_FLUTTER)
        assertEquals(2, giggle.size)
        assertEquals(AcousticAsset.VOICE_CHIRP, giggle[0].asset)
        assertEquals(AcousticAsset.MOCHI_SQUISH, giggle[1].asset)
        assertEquals(68L, giggle[1].delayMs)

        val treatReady = SensoryFeedbackEngine.resolveCueRecipe(SoundCue.TREAT_CHARGE_READY).single()
        assertEquals(AcousticAsset.TAP_SOFT, treatReady.asset)
        assertEquals(0.17f, treatReady.baseGain, 1e-4f)
        assertEquals(1.08f, treatReady.baseRate, 1e-4f)

        val hugPulse = SensoryFeedbackEngine.resolveCueRecipe(SoundCue.HUG_HEARTBEAT_WARM).single()
        assertEquals(AcousticAsset.PURR_WARM, hugPulse.asset)
        assertEquals(AcousticAsset.VOICE_COO, SensoryFeedbackEngine.resolveCueRecipe(SoundCue.LUMI_VOICE_COO).single().asset)
        assertEquals(AcousticAsset.VOICE_CHIRP, SensoryFeedbackEngine.resolveCueRecipe(SoundCue.LUMI_VOICE_CHIRP).single().asset)
        assertEquals(AcousticAsset.SOFT_SIGH, SensoryFeedbackEngine.resolveCueRecipe(SoundCue.LUMI_SOFT_EXHALE).single().asset)
    }

    @Test
    fun softPetRustle_usesPetRustleAssetWithEffectiveRateInCalmFeltRange() {
        val recipe = SensoryFeedbackEngine.resolveCueRecipe(SoundCue.SOFT_PET_RUSTLE)
        assertEquals(1, recipe.size)
        val note = recipe.single()
        assertEquals(AcousticAsset.PET_RUSTLE, note.asset)
        assertEquals(0.28f, note.baseGain, 1e-4f)

        val minEffectiveRate = note.baseRate * (1f - note.jitterFraction)
        val maxEffectiveRate = note.baseRate * (1f + note.jitterFraction)
        assertTrue("Min effective rate $minEffectiveRate should be in 0.86..0.92", minEffectiveRate in 0.86f..0.92f)
        assertTrue("Max effective rate $maxEffectiveRate should be in 0.86..0.92", maxEffectiveRate in 0.86f..0.92f)
    }

    @Test
    fun fogWipeSigh_usesFogWipeAssetWithExpectedCooldownRange() {
        val recipe = SensoryFeedbackEngine.resolveCueRecipe(SoundCue.FOG_WIPE_SIGH)
        assertEquals(1, recipe.size)
        val note = recipe.single()
        assertEquals(AcousticAsset.FOG_WIPE, note.asset)
        assertEquals(0.20f, note.baseGain, 1e-4f)
        assertEquals(0.98f, note.baseRate, 1e-4f)

        val cooldown = SensoryFeedbackEngine.cooldownMsFor(SoundCue.FOG_WIPE_SIGH)
        assertTrue("FOG_WIPE_SIGH cooldown ($cooldown ms) should be within 500..650ms", cooldown in 500L..650L)
    }

    @Test
    fun independentCooldowns_neverBlockMilestoneCuesWhileThrottlingContinuousCues() {
        val tracker = CueCooldownTracker()

        // Petting triggers at t=1000ms
        assertTrue(tracker.tryAcquire(SoundCue.SOFT_PET_RUSTLE, 1_000L))
        // 50ms later, milestone cues (WARM_CHORD, GLASS_KNOCK, HAPPY_CHIME) must NOT be blocked
        assertTrue("WARM_CHORD must not be blocked 50ms after SOFT_PET_RUSTLE", tracker.tryAcquire(SoundCue.WARM_CHORD, 1_050L))
        assertTrue("GLASS_KNOCK must not be blocked 50ms after SOFT_PET_RUSTLE", tracker.tryAcquire(SoundCue.GLASS_KNOCK, 1_050L))
        // Repeated SOFT_PET_RUSTLE 200ms later (< 560ms) must be throttled
        assertFalse("SOFT_PET_RUSTLE must be suppressed 200ms after previous strike", tracker.tryAcquire(SoundCue.SOFT_PET_RUSTLE, 1_200L))
        // Once 560ms passes, SOFT_PET_RUSTLE is allowed again
        assertTrue("SOFT_PET_RUSTLE should resume at +560ms", tracker.tryAcquire(SoundCue.SOFT_PET_RUSTLE, 1_560L))

        // Fog wipe triggers at t=2000ms
        assertTrue(tracker.tryAcquire(SoundCue.FOG_WIPE_SIGH, 2_000L))
        // 50ms later, non-priority milestone cue (HAPPY_CHIME) and priority cues must NOT be blocked
        assertTrue("HAPPY_CHIME must not be blocked 50ms after FOG_WIPE_SIGH", tracker.tryAcquire(SoundCue.HAPPY_CHIME, 2_050L))
        assertTrue("GLASS_KNOCK must not be blocked 50ms after FOG_WIPE_SIGH", tracker.tryAcquire(SoundCue.GLASS_KNOCK, 2_050L))
        assertTrue("WARM_CHORD must not be blocked 50ms after FOG_WIPE_SIGH", tracker.tryAcquire(SoundCue.WARM_CHORD, 2_050L))
        // Repeated FOG_WIPE_SIGH 200ms later (< 600ms) must be throttled
        assertFalse("FOG_WIPE_SIGH must be suppressed 200ms after previous strike", tracker.tryAcquire(SoundCue.FOG_WIPE_SIGH, 2_200L))
        // Once 600ms passes, FOG_WIPE_SIGH is allowed again
        assertTrue("FOG_WIPE_SIGH should resume at +600ms", tracker.tryAcquire(SoundCue.FOG_WIPE_SIGH, 2_600L))

        // Single glass tap followed 70ms later by double-knock must never block GLASS_KNOCK
        assertTrue(tracker.tryAcquire(SoundCue.GLASS_TOUCH, 3_000L))
        assertTrue(tracker.tryAcquire(SoundCue.GLASS_KNOCK, 3_070L))
        assertFalse(tracker.tryAcquire(SoundCue.GLASS_TOUCH, 3_100L))
        assertTrue(tracker.tryAcquire(SoundCue.GLASS_TOUCH, 3_180L))

        // Living creature & mochi stretch cues also run on independent cooldowns
        assertTrue(tracker.tryAcquire(SoundCue.LUMI_VOICE_COO, 4_000L))
        assertTrue(tracker.tryAcquire(SoundCue.WARM_CHORD, 4_020L))
        assertFalse(tracker.tryAcquire(SoundCue.LUMI_VOICE_COO, 4_400L))
        assertTrue(tracker.tryAcquire(SoundCue.LUMI_VOICE_COO, 4_680L))

        assertTrue(tracker.tryAcquire(SoundCue.HUG_HEARTBEAT_WARM, 5_000L))
        assertTrue(tracker.tryAcquire(SoundCue.GLASS_KNOCK, 5_020L))
        assertFalse(tracker.tryAcquire(SoundCue.HUG_HEARTBEAT_WARM, 5_600L))
        assertTrue(tracker.tryAcquire(SoundCue.HUG_HEARTBEAT_WARM, 6_100L))

        // Verify exact configured cooldowns for tactile & living cues and WARM_CHORD priority
        assertEquals(560L, SensoryFeedbackEngine.cooldownMsFor(SoundCue.SOFT_PET_RUSTLE))
        assertEquals(600L, SensoryFeedbackEngine.cooldownMsFor(SoundCue.FOG_WIPE_SIGH))
        assertEquals(180L, SensoryFeedbackEngine.cooldownMsFor(SoundCue.GLASS_TOUCH))
        assertEquals(160L, SensoryFeedbackEngine.cooldownMsFor(SoundCue.MOCHI_BOUNCE))
        assertEquals(180L, SensoryFeedbackEngine.cooldownMsFor(SoundCue.MOCHI_RELEASE))
        assertEquals(210L, SensoryFeedbackEngine.cooldownMsFor(SoundCue.MOCHI_STRETCH_PULL))
        assertEquals(340L, SensoryFeedbackEngine.cooldownMsFor(SoundCue.SOFT_GIGGLE_FLUTTER))
        assertEquals(250L, SensoryFeedbackEngine.cooldownMsFor(SoundCue.TREAT_CHARGE_READY))
        assertEquals(1_100L, SensoryFeedbackEngine.cooldownMsFor(SoundCue.HUG_HEARTBEAT_WARM))
        assertEquals(900L, SensoryFeedbackEngine.cooldownMsFor(SoundCue.LUMI_SOFT_EXHALE))
        assertEquals(680L, SensoryFeedbackEngine.cooldownMsFor(SoundCue.LUMI_VOICE_COO))
        assertEquals(420L, SensoryFeedbackEngine.cooldownMsFor(SoundCue.LUMI_VOICE_CHIRP))
        assertEquals(0L, SensoryFeedbackEngine.cooldownMsFor(SoundCue.WARM_CHORD))
    }

    @Test
    fun allSevenKeepsakeMaterials_mapToAssignedSamplesWithSeedIndividuality() {
        val expectedAssets = mapOf(
            KeepsakeKind.DAWN_DEW to AcousticAsset.WATER_DROP,
            KeepsakeKind.NOON_PRISM to AcousticAsset.TAP_BRIGHT,
            KeepsakeKind.MIDNIGHT_STAR to AcousticAsset.TAP_BRIGHT,
            KeepsakeKind.DUSK_PETAL to AcousticAsset.MARIMBA_WARM_LOW,
            KeepsakeKind.LAMP_EMBER to AcousticAsset.MARIMBA_WARM_LOW,
            KeepsakeKind.CHARGE_AMBER to AcousticAsset.WOOD_POP,
            KeepsakeKind.SEASON_CRYSTAL to AcousticAsset.TAP_SOFT
        )

        for ((kind, expectedAsset) in expectedAssets) {
            val noteA = SensoryFeedbackEngine.resolveKeepsakeNote(kind = kind, seed = 101L, pitchIndex = 2)
            val noteB = SensoryFeedbackEngine.resolveKeepsakeNote(kind = kind, seed = 909L, pitchIndex = 2)
            val noteARepeat = SensoryFeedbackEngine.resolveKeepsakeNote(kind = kind, seed = 101L, pitchIndex = 2)

            assertEquals("$kind asset mismatch", expectedAsset, noteA.asset)
            assertEquals("$kind seed rate should be deterministic", noteA.baseRate, noteARepeat.baseRate, 1e-6f)
            assertNotEquals("$kind different seeds should yield individual rates", noteA.baseRate, noteB.baseRate)
            assertTrue("$kind keepsake gain should be clearly audible", noteA.baseGain >= 0.78f)
        }

        // Midnight Star should sit lower than Noon Prism on average
        val prism = SensoryFeedbackEngine.resolveKeepsakeNote(KeepsakeKind.NOON_PRISM, seed = 42L)
        val star = SensoryFeedbackEngine.resolveKeepsakeNote(KeepsakeKind.MIDNIGHT_STAR, seed = 42L)
        assertTrue("Midnight Star (${star.baseRate}) should be lower than Noon Prism (${prism.baseRate})", star.baseRate < prism.baseRate)
    }

    @Test
    fun volumeCurveAndQuietEnvironmentAttenuation_scaleAccurately() {
        assertEquals(0f, SensoryFeedbackEngine.computePerceptualVolumeGain(0f), 1e-5f)
        assertEquals(0f, SensoryFeedbackEngine.computePerceptualVolumeGain(0.005f), 1e-5f)
        assertEquals(1.0f, SensoryFeedbackEngine.computePerceptualVolumeGain(1.0f), 1e-5f)

        val dayVol = SensoryFeedbackEngine.computeEffectiveStreamVolume(
            userVolume = SensoryFeedbackEngine.DEFAULT_SOUND_VOLUME,
            baseGain = 0.80f,
            quietEnvironment = false
        )
        val nightVol = SensoryFeedbackEngine.computeEffectiveStreamVolume(
            userVolume = SensoryFeedbackEngine.DEFAULT_SOUND_VOLUME,
            baseGain = 0.80f,
            quietEnvironment = true
        )
        assertEquals(dayVol * SensoryFeedbackEngine.QUIET_ENVIRONMENT_VOLUME_SCALE, nightVol, 1e-4f)

        var prev = 0f
        for (step in 1..20) {
            val vol = step / 20f
            val g = SensoryFeedbackEngine.computePerceptualVolumeGain(vol)
            assertTrue("Gain must increase monotonically at vol=$vol", g > prev)
            prev = g
        }
    }
}
