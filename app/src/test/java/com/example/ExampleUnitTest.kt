package com.example

import com.example.data.KeepsakeKind
import com.example.sensory.ACOUSTIC_SAMPLE_RATE
import com.example.sensory.AcousticRenderOptions
import com.example.sensory.SoundCue
import com.example.sensory.TRAILING_SILENCE_MS
import com.example.sensory.TerrariumAcousticSynth
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Local JVM unit tests verifying acoustic synthesis invariants (zero clipping,
 * click-free boundary ramps, trailing silence padding, night/lamp attenuation,
 * and distinct material voices across all 7 KeepsakeKinds).
 */
class ExampleUnitTest {
    @Test
    fun allSoundCues_synthesizeCleanlyWithTrailingSilenceAndSafeEdges() {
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

            // Verify audible signal exists and stays strictly below hard clipping
            val dayPeak = dayPcm.maxOf { abs(it.toInt()) }
            val nightPeak = nightPcm.maxOf { abs(it.toInt()) }
            assertTrue("$cue day peak too quiet: $dayPeak", dayPeak in 400..31_800)
            assertTrue("$cue night peak should be softer than day ($nightPeak vs $dayPeak)", nightPeak <= dayPeak)
        }
    }

    @Test
    fun allSevenKeepsakeMaterials_produceDistinctIndividualVoices() {
        val peaks = mutableMapOf<KeepsakeKind, Int>()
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
            assertTrue("$kind peak out of range: $peak", peak in 800..31_800)
            peaks[kind] = peak
            // Simple waveform energy fingerprint to ensure every material renders a distinct timbre
            val sig = pcm.take(8000).fold(0L) { acc, v -> acc * 31L + v }
            signatures.add(sig)
        }
        assertEquals("All 7 keepsake materials should produce unique waveforms", KeepsakeKind.entries.size, signatures.size)
    }
}
