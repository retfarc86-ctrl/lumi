package com.example

import com.example.data.KeepsakeKind
import com.example.sensory.AcousticAsset
import com.example.sensory.SensoryFeedbackEngine
import com.example.sensory.SoundCue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Local JVM unit tests verifying Lumi's real-sample SoundPool acoustic design:
 * - Strict acoustic subtraction (routine touches remain silent / haptics only)
 * - Scene-to-asset mapping & max-2-note restraint (no ascending arpeggios)
 * - 7-material Keepsake assignment with ±5% deterministic seed individuality
 * - Perceptual volume scaling & 65% night/lamp environment attenuation
 */
class ExampleUnitTest {

    @Test
    fun subtractedPhysicalCues_resolveToSilence() {
        val silentCues = setOf(
            SoundCue.GLASS_TOUCH,
            SoundCue.MOCHI_BOUNCE,
            SoundCue.SOFT_PET_RUSTLE,
            SoundCue.FOG_WIPE_SIGH,
            SoundCue.SOFT_GIGGLE_FLUTTER,
            SoundCue.DEW_SETTLE,
            SoundCue.DIZZY_SWIRL,
            SoundCue.BUBBLE_FLOAT
        )
        for (cue in silentCues) {
            val recipe = SensoryFeedbackEngine.resolveCueRecipe(cue)
            assertTrue("$cue should be subtracted (silent)", recipe.isEmpty())
        }
    }

    @Test
    fun activeCues_useValidSoundPoolRatesAndNoArpeggioRuns() {
        val silentCues = setOf(
            SoundCue.GLASS_TOUCH,
            SoundCue.MOCHI_BOUNCE,
            SoundCue.SOFT_PET_RUSTLE,
            SoundCue.FOG_WIPE_SIGH,
            SoundCue.SOFT_GIGGLE_FLUTTER,
            SoundCue.DEW_SETTLE,
            SoundCue.DIZZY_SWIRL,
            SoundCue.BUBBLE_FLOAT
        )
        for (cue in SoundCue.entries) {
            if (cue in silentCues) continue
            val recipe = SensoryFeedbackEngine.resolveCueRecipe(cue)
            assertTrue("$cue must emit 1 or 2 notes only (no arpeggios)", recipe.size in 1..2)
            for (note in recipe) {
                assertTrue("$cue baseGain out of bounds: ${note.baseGain}", note.baseGain in 0.25f..1.0f)
                assertTrue("$cue baseRate out of SoundPool bounds: ${note.baseRate}", note.baseRate in 0.55f..1.85f)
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
