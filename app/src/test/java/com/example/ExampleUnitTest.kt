package com.example

import com.example.data.KeepsakeKind
import com.example.sensory.ACOUSTIC_SAMPLE_RATE
import com.example.sensory.AcousticRenderOptions
import com.example.sensory.BiquadFilter
import com.example.sensory.SensoryFeedbackEngine
import com.example.sensory.SoundCue
import com.example.sensory.TRAILING_SILENCE_MS
import com.example.sensory.TerrariumAcousticSynth
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Local JVM unit tests verifying acoustic synthesis invariants (zero clipping,
 * zero NaN/divergence in biquad filters, click-free boundary ramps, trailing silence padding,
 * audible RMS/peak targets day & night, perceptual volume scaling, and distinct material voices
 * across all 7 KeepsakeKinds).
 */
class ExampleUnitTest {
    @Test
    fun allSoundCues_synthesizeCleanlyWithAudibleLoudnessAndSafeEdges() {
        val silenceSamples = (ACOUSTIC_SAMPLE_RATE * TRAILING_SILENCE_MS) / 1000
        for (cue in SoundCue.entries) {
            val dayPcm = TerrariumAcousticSynth.synthesizeCue(
                cue = cue,
                options = AcousticRenderOptions(quietEnvironment = false, variationSeed = 42L)
            )
            val nightPcm = TerrariumAcousticSynth.synthesizeCue(
                cue = cue,
                options = AcousticRenderOptions(quietEnvironment = true, variationSeed = 42L)
            )

            assertTrue("$cue day buffer too short", dayPcm.size > silenceSamples + 400)
            assertEquals("$cue day start sample must be zero (no click)", 0.toShort(), dayPcm.first())
            assertEquals("$cue night start sample must be zero (no click)", 0.toShort(), nightPcm.first())

            // Verify trailing silence padding is strictly silent for Bluetooth/OS tail protection
            val tailStart = dayPcm.size - silenceSamples
            var tailNonZero = 0
            for (i in tailStart until dayPcm.size) {
                if (dayPcm[i] != 0.toShort()) tailNonZero++
            }
            assertEquals("$cue trailing silence must be zero", 0, tailNonZero)

            // Verify audible signal exists cleanly on phone speakers both day & night without clipping
            val dayPeak = dayPcm.maxOf { abs(it.toInt()) }
            val nightPeak = nightPcm.maxOf { abs(it.toInt()) }
            val dayActiveRms = computeActiveRms(dayPcm, dayPeak)
            val nightActiveRms = computeActiveRms(nightPcm, nightPeak)

            assertTrue("$cue day peak out of audible range: $dayPeak", dayPeak in 4_500..31_800)
            assertTrue("$cue night peak out of audible range: $nightPeak", nightPeak in 3_200..31_800)
            assertTrue("$cue day active RMS too quiet: $dayActiveRms", dayActiveRms >= 1_200.0)
            assertTrue("$cue night active RMS too quiet: $nightActiveRms", nightActiveRms >= 900.0)
            assertTrue("$cue night peak should be softer than day ($nightPeak vs $dayPeak)", nightPeak <= dayPeak)
        }
    }

    @Test
    fun allSevenKeepsakeMaterials_produceDistinctAudibleIndividualVoices() {
        val signatures = mutableSetOf<Long>()
        for (kind in KeepsakeKind.entries) {
            val pcm = TerrariumAcousticSynth.synthesizeKeepsake(
                kind = kind,
                pitchIndex = 3,
                seed = 12345L,
                options = AcousticRenderOptions(quietEnvironment = false, variationSeed = 99L)
            )
            assertEquals("$kind start sample must be zero", 0.toShort(), pcm.first())
            assertEquals("$kind end sample must be zero", 0.toShort(), pcm.last())
            val peak = pcm.maxOf { abs(it.toInt()) }
            val activeRms = computeActiveRms(pcm, peak)
            assertTrue("$kind peak out of audible range: $peak", peak in 6_500..31_800)
            assertTrue("$kind active RMS too quiet: $activeRms", activeRms >= 2_000.0)

            val sig = pcm.take(8000).fold(0L) { acc, v -> acc * 31L + v }
            signatures.add(sig)
        }
        assertEquals(
            "All 7 keepsake materials should produce unique waveforms",
            KeepsakeKind.entries.size,
            signatures.size
        )
    }

    @Test
    fun biquadFilters_remainStrictlyFiniteAndBounded() {
        val rng = Random(777L)
        val cutoffs = listOf(120.0, 500.0, 1650.0, 3900.0, 12_000.0)
        for (fc in cutoffs) {
            val lp = BiquadFilter.lowPass(cutoffHz = fc, q = 0.707)
            val bp = BiquadFilter.bandPass(centerHz = fc, q = 1.8)
            repeat(4096) { idx ->
                val x = if (idx == 0) 1.0 else (rng.nextDouble() * 2.0 - 1.0)
                val yLp = lp.process(x)
                val yBp = bp.process(x)
                assertTrue("LPF produced non-finite output at fc=$fc", yLp.isFinite() && abs(yLp) < 20.0)
                assertTrue("BPF produced non-finite output at fc=$fc", yBp.isFinite() && abs(yBp) < 20.0)
            }
        }
    }

    @Test
    fun perceptualVolumeCurve_isMonotonicAndAudibleAtDefault() {
        assertEquals(0f, SensoryFeedbackEngine.computePerceptualVolumeGain(0f), 1e-5f)
        assertEquals(0f, SensoryFeedbackEngine.computePerceptualVolumeGain(0.005f), 1e-5f)

        val defaultGain = SensoryFeedbackEngine.computePerceptualVolumeGain(SensoryFeedbackEngine.DEFAULT_SOUND_VOLUME)
        assertTrue("Default volume gain should be clearly audible ($defaultGain)", defaultGain in 0.60f..0.85f)

        val maxGain = SensoryFeedbackEngine.computePerceptualVolumeGain(1.0f)
        assertEquals(1.0f, maxGain, 1e-5f)

        var prev = 0f
        for (step in 1..20) {
            val vol = step / 20f
            val g = SensoryFeedbackEngine.computePerceptualVolumeGain(vol)
            assertTrue("Gain must increase monotonically at vol=$vol ($g vs $prev)", g > prev)
            prev = g
        }
    }

    private fun computeActiveRms(pcm: ShortArray, peak: Int): Double {
        if (peak <= 0) return 0.0
        val floor = peak * 0.05
        var sqSum = 0.0
        var count = 0
        for (s in pcm) {
            val v = s.toDouble()
            if (abs(v) >= floor) {
                sqSum += v * v
                count++
            }
        }
        return if (count > 0) sqrt(sqSum / count) else 0.0
    }
}
