package com.example

import com.example.data.CompanionMood
import com.example.data.GrowthStage
import com.example.data.PersonalityArchetype
import com.example.data.SocialPosture
import com.example.data.TimeOfDayPhase
import com.example.data.WeatherAmbience
import com.example.sensory.AmbientSoundscapeTarget
import com.example.sensory.ContinuousTactileInput
import com.example.sensory.LumiAcousticProfile
import com.example.sensory.SensoryFeedbackEngine
import com.example.sensory.SoundCue
import com.example.sensory.SoundSpatialContext
import com.example.sensory.TactileSurfaceMode
import com.example.sensory.TerrariumAmbientSynthesizer
import com.example.sensory.TerrariumContinuousTactileSynthesizer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-JVM unit tests verifying Lumi's spatial stereo panning, velocity/mood/growth dynamics,
 * and procedural 24kHz stereo ambient DSP synthesizer.
 */
class TerrariumAudioUpgradeTest {

    @Test
    fun stereoChannelVolumes_preserveSymmetryBiasAndPeakRatio() {
        for (vol in listOf(0.2f, 0.5f, 0.8f, 1.0f)) {
            val (centerL, centerR) = SensoryFeedbackEngine.computeStereoChannelVolumes(vol, 0.5f)
            assertEquals("Center L should equal volume=$vol", vol, centerL, 1e-5f)
            assertEquals("Center R should equal volume=$vol", vol, centerR, 1e-5f)
        }

        val (leftL, leftR) = SensoryFeedbackEngine.computeStereoChannelVolumes(0.75f, 0.0f)
        assertTrue("Left edge ($leftL) should be louder than right ($leftR)", leftL > leftR)

        val (nearLeftL, nearLeftR) = SensoryFeedbackEngine.computeStereoChannelVolumes(0.75f, 0.15f)
        assertTrue("Near-left ($nearLeftL) should be louder than right ($nearLeftR)", nearLeftL > nearLeftR)

        val (rightL, rightR) = SensoryFeedbackEngine.computeStereoChannelVolumes(0.75f, 1.0f)
        assertTrue("Right edge ($rightR) should be louder than left ($rightL)", rightR > rightL)

        val (nearRightL, nearRightR) = SensoryFeedbackEngine.computeStereoChannelVolumes(0.75f, 0.85f)
        assertTrue("Near-right ($nearRightR) should be louder than left ($nearRightL)", nearRightR > nearRightL)

        // Full volume clamping preserves L/R ratio
        val (halfL, halfR) = SensoryFeedbackEngine.computeStereoChannelVolumes(0.50f, 0.0f)
        val (fullL, fullR) = SensoryFeedbackEngine.computeStereoChannelVolumes(1.00f, 0.0f)
        assertTrue("Full volume L <= 1.0", fullL <= 1.0f)
        assertTrue("Full volume R <= 1.0", fullR <= 1.0f)
        assertEquals("L/R ratio preserved at 100% volume", halfL / halfR, fullL / fullR, 1e-3f)

        // Extreme out-of-range normX safely clamped without NaN
        val (clampNegL, clampNegR) = SensoryFeedbackEngine.computeStereoChannelVolumes(0.8f, -5f)
        val (clampPosL, clampPosR) = SensoryFeedbackEngine.computeStereoChannelVolumes(0.8f, 99f)
        assertFalse(clampNegL.isNaN() || clampNegR.isNaN())
        assertFalse(clampPosL.isNaN() || clampPosR.isNaN())
        assertEquals(clampNegL, clampPosR, 1e-5f)
        assertEquals(clampNegR, clampPosL, 1e-5f)
    }

    @Test
    fun dynamicModifiers_reflectIntensityClosenessGrowthPersonalityMoodAndMaterialInvariance() {
        val neutralProfile = LumiAcousticProfile()

        // Intensity monotonicity
        val soft = SensoryFeedbackEngine.computeDynamicModifiers(
            SoundCue.SOFT_PET_RUSTLE,
            SoundSpatialContext(intensity = 0.0f),
            neutralProfile
        )
        val mid = SensoryFeedbackEngine.computeDynamicModifiers(
            SoundCue.SOFT_PET_RUSTLE,
            SoundSpatialContext(intensity = 0.5f),
            neutralProfile
        )
        val strong = SensoryFeedbackEngine.computeDynamicModifiers(
            SoundCue.SOFT_PET_RUSTLE,
            SoundSpatialContext(intensity = 1.0f),
            neutralProfile
        )
        assertTrue("Gain must increase with intensity", soft.gainScale < mid.gainScale && mid.gainScale < strong.gainScale)

        // Close-to-glass intimacy boost
        val farMod = SensoryFeedbackEngine.computeDynamicModifiers(
            SoundCue.LUMI_SOFT_EXHALE,
            SoundSpatialContext(intensity = 0.5f, closeToGlass = false),
            neutralProfile
        )
        val nearMod = SensoryFeedbackEngine.computeDynamicModifiers(
            SoundCue.LUMI_SOFT_EXHALE,
            SoundSpatialContext(intensity = 0.5f, closeToGlass = true),
            neutralProfile
        )
        assertTrue("Close-to-glass should boost gain slightly", nearMod.gainScale > farMod.gainScale)

        // Growth stage pitch progression: SPROUT > GLOW > RADIANT > ASTRAL
        val sproutRate = SensoryFeedbackEngine.computeDynamicModifiers(
            SoundCue.LUMI_VOICE_COO,
            SoundSpatialContext(),
            neutralProfile.copy(growthStage = GrowthStage.SPROUT)
        ).rateScale
        val glowRate = SensoryFeedbackEngine.computeDynamicModifiers(
            SoundCue.LUMI_VOICE_COO,
            SoundSpatialContext(),
            neutralProfile.copy(growthStage = GrowthStage.GLOW)
        ).rateScale
        val radiantRate = SensoryFeedbackEngine.computeDynamicModifiers(
            SoundCue.LUMI_VOICE_COO,
            SoundSpatialContext(),
            neutralProfile.copy(growthStage = GrowthStage.RADIANT)
        ).rateScale
        val astralRate = SensoryFeedbackEngine.computeDynamicModifiers(
            SoundCue.LUMI_VOICE_COO,
            SoundSpatialContext(),
            neutralProfile.copy(growthStage = GrowthStage.ASTRAL)
        ).rateScale
        assertTrue(
            "Growth stage vocal pitch must warm downward ($sproutRate > $glowRate > $radiantRate > $astralRate)",
            sproutRate > glowRate && glowRate > radiantRate && radiantRate > astralRate
        )

        // Personality cadence: CURIOUS faster than SERENE
        val curiousDelay = SensoryFeedbackEngine.computeDynamicModifiers(
            SoundCue.VOICE_CURIOUS_FIFTH,
            SoundSpatialContext(),
            neutralProfile.copy(personality = PersonalityArchetype.CURIOUS)
        ).delayScale
        val sereneDelay = SensoryFeedbackEngine.computeDynamicModifiers(
            SoundCue.VOICE_CURIOUS_FIFTH,
            SoundSpatialContext(),
            neutralProfile.copy(personality = PersonalityArchetype.SERENE)
        ).delayScale
        assertTrue("CURIOUS cadence ($curiousDelay) should be brisker than SERENE ($sereneDelay)", curiousDelay < sereneDelay)

        // Sleepy / shy softening
        val awakeMod = SensoryFeedbackEngine.computeDynamicModifiers(
            SoundCue.VOICE_WARM_HARP,
            SoundSpatialContext(),
            neutralProfile.copy(mood = CompanionMood.CALM, socialPosture = SocialPosture.OPEN_WARM)
        )
        val sleepyMod = SensoryFeedbackEngine.computeDynamicModifiers(
            SoundCue.VOICE_WARM_HARP,
            SoundSpatialContext(),
            neutralProfile.copy(mood = CompanionMood.SLEEPY)
        )
        val shyMod = SensoryFeedbackEngine.computeDynamicModifiers(
            SoundCue.VOICE_WARM_HARP,
            SoundSpatialContext(),
            neutralProfile.copy(socialPosture = SocialPosture.SHY_WAIT, reserve = 0.50f)
        )
        assertTrue("Sleepy gain should soften", sleepyMod.gainScale < awakeMod.gainScale)
        assertTrue("Sleepy delay should lengthen", sleepyMod.delayScale > awakeMod.delayScale)
        assertTrue("Shy gain should soften", shyMod.gainScale < awakeMod.gainScale)
        assertTrue("Shy delay should lengthen", shyMod.delayScale > awakeMod.delayScale)

        // Material invariance: GLASS_KNOCK, WATER_DROP, FOG_WIPE_SIGH ignore creature growth/personality/mood
        for (materialCue in listOf(SoundCue.GLASS_KNOCK, SoundCue.WATER_DROP, SoundCue.FOG_WIPE_SIGH)) {
            val a = SensoryFeedbackEngine.computeDynamicModifiers(
                materialCue,
                SoundSpatialContext(),
                LumiAcousticProfile(
                    growthStage = GrowthStage.SPROUT,
                    personality = PersonalityArchetype.CURIOUS,
                    mood = CompanionMood.PLAYFUL,
                    socialPosture = SocialPosture.SEEKING_ATTENTION
                )
            )
            val b = SensoryFeedbackEngine.computeDynamicModifiers(
                materialCue,
                SoundSpatialContext(),
                LumiAcousticProfile(
                    growthStage = GrowthStage.ASTRAL,
                    personality = PersonalityArchetype.SERENE,
                    mood = CompanionMood.SLEEPY,
                    socialPosture = SocialPosture.SOFT_SULK
                )
            )
            assertEquals("$materialCue must remain invariant to creature profile", a, b)
        }
    }

    @Test
    fun ambientSynthesizer_rendersBoundedDecorrelatedStereoAcrossAllScenesAndFadesCleanly() {
        val chunkFrames = 1024
        val buf = ShortArray(chunkFrames * 2)

        // 1. All 48 WeatherAmbience x TimeOfDayPhase x lampActive scenes produce bounded non-NaN audio
        for (weather in WeatherAmbience.entries) {
            for (phase in TimeOfDayPhase.entries) {
                for (lamp in listOf(false, true)) {
                    val synth = TerrariumAmbientSynthesizer()
                    val target = AmbientSoundscapeTarget(
                        weatherAmbience = weather,
                        timePhase = phase,
                        lampActive = lamp,
                        fogDensity = 0.35f,
                        masterVolume = 0.85f,
                        enabled = true
                    )
                    var env = 0f
                    repeat(20) {
                        env = synth.renderStereoFrameBuffer(buf, chunkFrames, target)
                    }
                    assertTrue("Envelope must ramp up for $weather/$phase/lamp=$lamp", env > 0.25f)
                    var sumSq = 0.0
                    for (s in buf) {
                        val norm = s / 32768.0
                        assertTrue("Sample bounded below full scale", abs(norm) < 0.99)
                        sumSq += norm * norm
                    }
                    assertTrue("Active scene $weather/$phase/lamp=$lamp must emit audible energy", sumSq > 0.0)
                }
            }
        }

        // 2. Genuine stereo L/R decorrelation on rain/sakura scene
        val stereoSynth = TerrariumAmbientSynthesizer()
        val stereoTarget = AmbientSoundscapeTarget(
            weatherAmbience = WeatherAmbience.GENTLE_RAIN,
            timePhase = TimeOfDayPhase.DUSK,
            masterVolume = 0.85f,
            enabled = true
        )
        repeat(45) {
            stereoSynth.renderStereoFrameBuffer(buf, chunkFrames, stereoTarget)
        }
        var sumL2 = 0.0
        var sumR2 = 0.0
        var sumLR = 0.0
        for (i in 0 until chunkFrames) {
            val l = buf[i * 2] / 32768.0
            val r = buf[i * 2 + 1] / 32768.0
            sumL2 += l * l
            sumR2 += r * r
            sumLR += l * r
        }
        val corr = sumLR / (sqrt(sumL2 * sumR2) + 1e-12)
        assertTrue("Stereo L/R correlation ($corr) should show genuine decorrelation (< 0.85)", corr < 0.85)

        // 3. Smooth fade-out reaches silence (< 0.0005f) and near-zero PCM
        val offTarget = stereoTarget.copy(enabled = false)
        var finalEnv = 1f
        repeat(35) { // ~1.49s @ 24kHz
            finalEnv = stereoSynth.renderStereoFrameBuffer(buf, chunkFrames, offTarget)
        }
        assertTrue("Fade-out envelope ($finalEnv) must drop below 0.0005f", finalEnv < 0.0005f)
        val peakAfterFade = buf.maxOf { abs(it.toInt()) }
        assertTrue("PCM after fade-out ($peakAfterFade) must be silent", peakAfterFade <= 2)
    }

    @Test
    fun ambientSynthesizer_rainLouderThanNightClear_fogDampsHighs_andLampAddsWarmLowGlow() {
        val chunkFrames = 1024
        val buf = ShortArray(chunkFrames * 2)

        fun renderAndMeasure(target: AmbientSoundscapeTarget, chunks: Int = 55): Pair<Double, Double> {
            val synth = TerrariumAmbientSynthesizer()
            repeat(chunks - 8) {
                synth.renderStereoFrameBuffer(buf, chunkFrames, target)
            }
            var sumSq = 0.0
            var hfDiffSq = 0.0
            var count = 0
            repeat(8) {
                synth.renderStereoFrameBuffer(buf, chunkFrames, target)
                var prevL = 0.0
                for (i in 0 until chunkFrames) {
                    val l = buf[i * 2] / 32768.0
                    sumSq += l * l
                    if (i > 0) {
                        val d = l - prevL
                        hfDiffSq += d * d
                    }
                    prevL = l
                    count++
                }
            }
            return sqrt(sumSq / count) to (hfDiffSq / count)
        }

        val (rainRms, rainHfNoFog) = renderAndMeasure(
            AmbientSoundscapeTarget(
                weatherAmbience = WeatherAmbience.GENTLE_RAIN,
                timePhase = TimeOfDayPhase.DAY,
                fogDensity = 0.0f,
                masterVolume = 0.85f,
                enabled = true
            )
        )
        val (nightClearRms, _) = renderAndMeasure(
            AmbientSoundscapeTarget(
                weatherAmbience = WeatherAmbience.CLEAR,
                timePhase = TimeOfDayPhase.NIGHT,
                fogDensity = 0.0f,
                masterVolume = 0.85f,
                enabled = true
            )
        )
        assertTrue("GENTLE_RAIN RMS ($rainRms) must exceed NIGHT CLEAR RMS ($nightClearRms)", rainRms > nightClearRms)

        val (_, rainHfWithFog) = renderAndMeasure(
            AmbientSoundscapeTarget(
                weatherAmbience = WeatherAmbience.GENTLE_RAIN,
                timePhase = TimeOfDayPhase.DAY,
                fogDensity = 1.0f,
                masterVolume = 0.85f,
                enabled = true
            )
        )
        assertTrue(
            "Condensation fog (hf=$rainHfWithFog) must damp high frequencies vs clear glass (hf=$rainHfNoFog)",
            rainHfWithFog < rainHfNoFog * 0.85
        )

        // Verify lamp adds warm 110Hz + 165Hz harmonic glow under night clear
        fun measureLampHarmonicEnergy(lampActive: Boolean): Double {
            val synth = TerrariumAmbientSynthesizer()
            val target = AmbientSoundscapeTarget(
                weatherAmbience = WeatherAmbience.CLEAR,
                timePhase = TimeOfDayPhase.NIGHT,
                lampActive = lampActive,
                masterVolume = 0.90f,
                enabled = true
            )
            repeat(55) {
                synth.renderStereoFrameBuffer(buf, chunkFrames, target)
            }
            var totalToneEnergy = 0.0
            for (freq in listOf(110.0, 165.0)) {
                var re = 0.0
                var im = 0.0
                for (i in 0 until chunkFrames) {
                    val x = buf[i * 2] / 32768.0
                    val angle = 2.0 * PI * freq * i / synth.sampleRate.toDouble()
                    re += x * cos(angle)
                    im -= x * sin(angle)
                }
                totalToneEnergy += (re * re + im * im) / (chunkFrames * chunkFrames)
            }
            return totalToneEnergy
        }

        val offEnergy = measureLampHarmonicEnergy(lampActive = false)
        val onEnergy = measureLampHarmonicEnergy(lampActive = true)
        assertTrue(
            "Lamp ON warm low-end harmonic energy ($onEnergy) must exceed Lamp OFF ($offEnergy)",
            onEnergy > offEnergy * 2.0
        )
    }

    @Test
    fun continuousTactileSynth_producesUnbrokenBoundedEnergyAcrossAllModes() {
        val chunkFrames = 256
        val buf = ShortArray(chunkFrames * 2)

        for (mode in TactileSurfaceMode.entries) {
            val synth = TerrariumContinuousTactileSynthesizer()
            var seq = 1L
            val rmsPerChunk = mutableListOf<Double>()

            repeat(18) { step ->
                val env = synth.renderStereoFrameBuffer(
                    outInterleavedPcm = buf,
                    frameCount = chunkFrames,
                    input = ContinuousTactileInput(
                        mode = mode,
                        normX = 0.5f,
                        speedNorm = 0.65f,
                        intensity = 0.72f,
                        tension = if (mode == TactileSurfaceMode.BODY_STRETCH) 0.6f else 0f,
                        active = true,
                        masterVolume = 0.85f,
                        quietEnvironment = false,
                        enabled = true,
                        updateSeq = seq++
                    )
                )
                if (step >= 6) {
                    assertTrue("Envelope must remain active for $mode", env > 0.50f)
                    var sumSq = 0.0
                    for (s in buf) {
                        val norm = s / 32768.0
                        assertTrue("Sample bounded below full scale for $mode", abs(norm) < 0.99)
                        sumSq += norm * norm
                    }
                    val chunkRms = sqrt(sumSq / buf.size)
                    assertTrue("No dead silent gap allowed during continuous $mode stroke", chunkRms > 0.002)
                    rmsPerChunk.add(chunkRms)
                }
            }

            val minRms = rmsPerChunk.min()
            val maxRms = rmsPerChunk.max()
            assertTrue(
                "Continuous $mode RMS should be smooth without burst dropouts (min=$minRms, max=$maxRms)",
                minRms > maxRms * 0.28
            )
        }
    }

    @Test
    fun continuousTactileSynth_scalesLoudnessAndBrightnessWithVelocity() {
        val chunkFrames = 256
        val buf = ShortArray(chunkFrames * 2)

        fun measureSpeedStats(mode: TactileSurfaceMode, speedNorm: Float): Pair<Double, Double> {
            val synth = TerrariumContinuousTactileSynthesizer()
            var seq = 1L
            var sumSq = 0.0
            var hfDiffSq = 0.0
            var samples = 0
            repeat(20) { step ->
                synth.renderStereoFrameBuffer(
                    buf,
                    chunkFrames,
                    ContinuousTactileInput(
                        mode = mode,
                        normX = 0.5f,
                        speedNorm = speedNorm,
                        intensity = 0.45f + speedNorm * 0.45f,
                        active = true,
                        masterVolume = 0.85f,
                        enabled = true,
                        updateSeq = seq++
                    )
                )
                if (step >= 8) {
                    var prevL = 0.0
                    for (i in 0 until chunkFrames) {
                        val l = buf[i * 2] / 32768.0
                        sumSq += l * l
                        if (i > 0) {
                            val d = l - prevL
                            hfDiffSq += d * d
                        }
                        prevL = l
                        samples++
                    }
                }
            }
            val rms = sqrt(sumSq / samples)
            val normalizedHf = (hfDiffSq / samples) / (sumSq / samples + 1e-12)
            return rms to normalizedHf
        }

        for (mode in listOf(TactileSurfaceMode.GLASS_LIGHT_TRAIL, TactileSurfaceMode.FOG_WIPE)) {
            val (slowRms, slowBright) = measureSpeedStats(mode, speedNorm = 0.18f)
            val (fastRms, fastBright) = measureSpeedStats(mode, speedNorm = 0.92f)
            assertTrue("Fast swipe RMS ($fastRms) must exceed slow ($slowRms) for $mode", fastRms > slowRms * 1.4)
            assertTrue("Fast swipe spectral slope ($fastBright) must exceed slow ($slowBright) for $mode", fastBright > slowBright)
        }
    }

    @Test
    fun continuousTactileSynth_tracksStereoPanAndFadesCleanlyWhenStationaryOrStopped() {
        val chunkFrames = 256
        val buf = ShortArray(chunkFrames * 2)

        fun measureSideRms(normX: Float): Pair<Double, Double> {
            val synth = TerrariumContinuousTactileSynthesizer()
            var seq = 1L
            var sumL2 = 0.0
            var sumR2 = 0.0
            repeat(18) { step ->
                synth.renderStereoFrameBuffer(
                    buf,
                    chunkFrames,
                    ContinuousTactileInput(
                        mode = TactileSurfaceMode.GLASS_LIGHT_TRAIL,
                        normX = normX,
                        speedNorm = 0.70f,
                        intensity = 0.75f,
                        active = true,
                        masterVolume = 0.85f,
                        enabled = true,
                        updateSeq = seq++
                    )
                )
                if (step >= 8) {
                    for (i in 0 until chunkFrames) {
                        val l = buf[i * 2] / 32768.0
                        val r = buf[i * 2 + 1] / 32768.0
                        sumL2 += l * l
                        sumR2 += r * r
                    }
                }
            }
            return sqrt(sumL2) to sqrt(sumR2)
        }

        val (leftL, leftR) = measureSideRms(0.08f)
        assertTrue("Left pan L ($leftL) must exceed R ($leftR)", leftL > leftR * 1.15)

        val (rightL, rightR) = measureSideRms(0.92f)
        assertTrue("Right pan R ($rightR) must exceed L ($rightL)", rightR > rightL * 1.15)

        // Stationary pointer timeout: frozen updateSeq past ~95ms fades smoothly toward zero
        val synth = TerrariumContinuousTactileSynthesizer()
        repeat(10) { step ->
            synth.renderStereoFrameBuffer(
                buf,
                chunkFrames,
                ContinuousTactileInput(
                    mode = TactileSurfaceMode.FOG_WIPE,
                    normX = 0.5f,
                    speedNorm = 0.80f,
                    intensity = 0.80f,
                    active = true,
                    masterVolume = 0.85f,
                    enabled = true,
                    updateSeq = step.toLong() + 1L
                )
            )
        }
        val activePeak = buf.maxOf { abs(it.toInt()) }
        assertTrue("Active swipe peak ($activePeak) must be clearly audible", activePeak > 200)

        var stationaryEnv = 1f
        repeat(35) { // ~373ms with frozen updateSeq
            stationaryEnv = synth.renderStereoFrameBuffer(
                buf,
                chunkFrames,
                ContinuousTactileInput(
                    mode = TactileSurfaceMode.FOG_WIPE,
                    normX = 0.5f,
                    speedNorm = 0.80f,
                    intensity = 0.80f,
                    active = true,
                    masterVolume = 0.85f,
                    enabled = true,
                    updateSeq = 10L
                )
            )
        }
        assertTrue("Stationary timeout must decay envelope ($stationaryEnv < 0.02)", stationaryEnv < 0.02f)

        // Lift / active=false fades completely to silent PCM
        var liftEnv = 1f
        repeat(50) {
            liftEnv = synth.renderStereoFrameBuffer(
                buf,
                chunkFrames,
                ContinuousTactileInput(
                    mode = TactileSurfaceMode.FOG_WIPE,
                    normX = 0.5f,
                    speedNorm = 0f,
                    intensity = 0f,
                    active = false,
                    masterVolume = 0.85f,
                    enabled = true,
                    updateSeq = 11L
                )
            )
        }
        assertTrue("Lifted finger envelope ($liftEnv) must drop below 0.0005f", liftEnv < 0.0005f)
        val silentPeak = buf.maxOf { abs(it.toInt()) }
        assertTrue("Released finger PCM ($silentPeak) must reach silence", silentPeak <= 2)
    }

    @Test
    fun continuousTactileSynth_crossfadesModesCleanlyWithoutClicks() {
        val chunkFrames = 256
        val buf = ShortArray(chunkFrames * 2)
        val synth = TerrariumContinuousTactileSynthesizer()
        var seq = 1L
        var prevSample = 0
        var maxJump = 0

        repeat(24) { step ->
            val mode = if (step < 12) TactileSurfaceMode.FOG_WIPE else TactileSurfaceMode.GLASS_LIGHT_TRAIL
            synth.renderStereoFrameBuffer(
                buf,
                chunkFrames,
                ContinuousTactileInput(
                    mode = mode,
                    normX = 0.35f + step * 0.015f,
                    speedNorm = 0.72f,
                    intensity = 0.75f,
                    active = true,
                    masterVolume = 0.85f,
                    enabled = true,
                    updateSeq = seq++
                )
            )
            for (i in 0 until chunkFrames) {
                val sample = buf[i * 2].toInt()
                val jump = abs(sample - prevSample)
                if (jump > maxJump) maxJump = jump
                prevSample = sample
            }
        }
        assertTrue("Crossfade sample-to-sample jump ($maxJump) must stay smooth with zero click spikes", maxJump < 6500)
    }

    @Test
    fun continuousTactileSynth_singleUnbrokenSwipeGlidesSmoothlyThroughSpeedChangesAndStaysDelicate() {
        val chunkFrames = 256 // ~10.67 ms @ 24 kHz
        val buf = ShortArray(chunkFrames * 2)
        val synth = TerrariumContinuousTactileSynthesizer()
        var seq = 1L

        var prevSample = 0
        var maxJump = 0

        data class WindowAccum(var sumSq: Double = 0.0, var hfDiffSq: Double = 0.0, var samples: Int = 0) {
            fun add(sampleNorm: Double, prevSampleNorm: Double?) {
                sumSq += sampleNorm * sampleNorm
                if (prevSampleNorm != null) {
                    val d = sampleNorm - prevSampleNorm
                    hfDiffSq += d * d
                }
                samples++
            }

            fun rms(): Double = sqrt(sumSq / samples.coerceAtLeast(1))
            fun spectralSlope(): Double = (hfDiffSq / samples.coerceAtLeast(1)) / ((sumSq / samples.coerceAtLeast(1)) + 1e-12)
        }

        val slow1 = WindowAccum()
        val fast = WindowAccum()
        val slow2 = WindowAccum()
        val medium = WindowAccum()

        // 120 chunks (~1.28s): slow (0..29) -> fast (30..59) -> slow (60..89) -> medium (90..119)
        for (step in 0 until 120) {
            val speedNorm = when (step / 30) {
                0 -> 0.16f
                1 -> 0.90f
                2 -> 0.18f
                else -> 0.55f
            }
            val env = synth.renderStereoFrameBuffer(
                outInterleavedPcm = buf,
                frameCount = chunkFrames,
                input = ContinuousTactileInput(
                    mode = TactileSurfaceMode.GLASS_LIGHT_TRAIL,
                    normX = (0.15f + (step / 120f) * 0.70f).coerceIn(0f, 1f),
                    speedNorm = speedNorm,
                    intensity = 0.42f + speedNorm * 0.58f,
                    active = true,
                    masterVolume = 0.85f,
                    quietEnvironment = false,
                    enabled = true,
                    updateSeq = seq++
                )
            )

            if (step >= 12) {
                assertTrue(
                    "Continuous swipe envelope must stay unbroken above 0.90f without dropouts/re-attacks (step=$step, env=$env)",
                    env > 0.90f
                )
            }

            val targetAccum = when (step) {
                in 14..29 -> slow1
                in 44..59 -> fast
                in 74..89 -> slow2
                in 104..119 -> medium
                else -> null
            }

            var prevNormL: Double? = null
            for (i in 0 until chunkFrames) {
                val sampleInt = buf[i * 2].toInt()
                val jump = abs(sampleInt - prevSample)
                if (jump > maxJump) maxJump = jump
                prevSample = sampleInt

                val normL = sampleInt / 32768.0
                targetAccum?.add(normL, prevNormL)
                prevNormL = normL
            }
        }

        val slow1Rms = slow1.rms()
        val fastRms = fast.rms()
        val slow2Rms = slow2.rms()
        val mediumRms = medium.rms()

        assertTrue("Slow swipe RMS ($slow1Rms) must stay soft and delicate (< 0.045)", slow1Rms < 0.045)
        assertTrue("Second slow swipe RMS ($slow2Rms) must stay soft and delicate (< 0.045)", slow2Rms < 0.045)
        assertTrue("Fast swipe RMS ($fastRms) must remain delicate without harsh loudness (< 0.14)", fastRms < 0.14)

        assertTrue("Fast swipe RMS ($fastRms) must clearly exceed slow1 ($slow1Rms)", fastRms > slow1Rms * 1.8)
        assertTrue("Decelerating to slow2 ($slow2Rms) must smoothly quiet down vs fast ($fastRms)", fastRms > slow2Rms * 1.8)
        assertTrue("Medium swipe ($mediumRms) must sit smoothly between slow2 ($slow2Rms) and fast ($fastRms)", mediumRms > slow2Rms * 1.3 && mediumRms < fastRms * 0.85)

        assertTrue("Fast swipe spectral slope (${fast.spectralSlope()}) must exceed slow1 (${slow1.spectralSlope()})", fast.spectralSlope() > slow1.spectralSlope())
        assertTrue("Fast swipe spectral slope (${fast.spectralSlope()}) must exceed slow2 (${slow2.spectralSlope()})", fast.spectralSlope() > slow2.spectralSlope())
        assertTrue("Smooth velocity-swept swipe max sample jump ($maxJump) must stay below 4500", maxJump < 4500)
    }
}
