package com.example.sensory

import com.example.data.KeepsakeKind
import kotlin.random.Random

/**
 * Pure Kotlin on-device physical acoustic synthesizer for Lumi's glass terrarium.
 * Replaces sterile sine chimes & C-major pentatonic arpeggios with tactile physical foley
 * (thin glass, water droplets, elastic mochi, velvety air, white porcelain, felt warmth)
 * and 7 distinct material voices for the keepsake shelf.
 */
internal object TerrariumAcousticSynth {

    // Warm D-lydian / quartal mid-register pitch set (330Hz - 740Hz): serene, never piercing.
    private val KEEPSAKE_MODAL_FREQS = doubleArrayOf(
        329.63, // E4
        369.99, // F#4
        440.00, // A4
        493.88, // B4
        554.37, // C#5
        587.33, // D5
        659.25, // E5
        739.99  // F#5
    )

    fun synthesizeCue(cue: SoundCue, options: AcousticRenderOptions): ShortArray {
        val mv = createMicroVariation(seed = options.variationSeed)
        val quiet = options.quietEnvironment
        val p = mv.pitchMultiplier
        val lpf = mv.lpfMultiplier
        val atk = mv.attackMultiplier
        val g = mv.gainMultiplier
        val rng = mv.rng

        return when (cue) {
            // =================================================================
            // 1. Physical Foley (non-musical tactile & room phenomena)
            // =================================================================

            SoundCue.GLASS_KNOCK -> {
                val mix = DoubleArray(msToSamples(255.0))
                val glassModes = listOf(
                    ModalPartial(1.00, 0.85, decayRate = 28.0),
                    ModalPartial(2.33, 0.44, decayRate = 48.0),
                    ModalPartial(3.68, 0.18, decayRate = 76.0)
                )
                // Tap 1: lighter fingernail contact on thin terrarium glass
                addModalStrike(
                    mix = mix, startMs = 0.0, durationMs = 95.0,
                    baseFreqHz = 895.0 * p, partials = glassModes, gain = 0.82,
                    attackMs = 0.6 * atk, transientMs = 4.5, transientCenterHz = 2350.0,
                    transientQ = 1.3, transientGain = 0.42, rng = rng
                )
                // Tap 2 (~92ms later): slightly firmer & subtly brighter
                addModalStrike(
                    mix = mix, startMs = 92.0 + (rng.nextDouble() - 0.5) * 8.0, durationMs = 120.0,
                    baseFreqHz = 955.0 * p, partials = glassModes, gain = 1.0,
                    attackMs = 0.55 * atk, transientMs = 5.0, transientCenterHz = 2550.0,
                    transientQ = 1.3, transientGain = 0.50, rng = rng
                )
                renderFinal(
                    mix, AcousticLoudnessTier.STANDARD_FOLEY, EarlyReflectionProfile.FOLEY_SUBTLE,
                    masterLpfHz = 3250.0 * lpf, fadeInMs = 0.6, fadeOutMs = 12.0, quiet = quiet, gainScale = g
                )
            }

            SoundCue.GLASS_TOUCH -> {
                val mix = DoubleArray(msToSamples(120.0))
                val softGlass = listOf(
                    ModalPartial(1.00, 0.90, decayRate = 32.0),
                    ModalPartial(2.38, 0.30, decayRate = 58.0)
                )
                addModalStrike(
                    mix = mix, startMs = 0.0, durationMs = 95.0,
                    baseFreqHz = 675.0 * p, partials = softGlass, gain = 0.95,
                    attackMs = 0.8 * atk, transientMs = 4.2, transientCenterHz = 1650.0,
                    transientQ = 1.1, transientGain = 0.34, rng = rng
                )
                renderFinal(
                    mix, AcousticLoudnessTier.MICRO_FOLEY, EarlyReflectionProfile.FOLEY_SUBTLE,
                    masterLpfHz = 2450.0 * lpf, fadeInMs = 0.8, fadeOutMs = 12.0, quiet = quiet, gainScale = g
                )
            }

            SoundCue.MOCHI_BOUNCE -> {
                val mix = DoubleArray(msToSamples(185.0))
                val elasticMembrane = listOf(
                    ModalPartial(1.00, 1.00, decayRate = 17.5),
                    ModalPartial(1.62, 0.44, decayRate = 29.0),
                    ModalPartial(2.52, 0.24, decayRate = 46.0)
                )
                addModalStrike(
                    mix = mix, startMs = 0.0, durationMs = 155.0,
                    baseFreqHz = 278.0 * p, partials = elasticMembrane, gain = 1.0,
                    attackMs = 1.2 * atk, transientMs = 7.5, transientCenterHz = 760.0,
                    transientQ = 0.9, transientGain = 0.32,
                    pitchStartRatio = 0.68, pitchCurveRate = 22.0, rng = rng
                )
                addSilkyNoiseGesture(
                    mix = mix, startMs = 0.0, durationMs = 34.0,
                    centerHz = 620.0 * lpf, q = 0.95, postLpfHz = 1400.0,
                    gain = 0.22, bellPower = 1.4, rng = rng
                )
                renderFinal(
                    mix, AcousticLoudnessTier.STANDARD_FOLEY, EarlyReflectionProfile.FOLEY_SUBTLE,
                    masterLpfHz = 2050.0 * lpf, fadeInMs = 1.2, fadeOutMs = 14.0, quiet = quiet, gainScale = g
                )
            }

            SoundCue.SOFT_PET_RUSTLE -> {
                val mix = DoubleArray(msToSamples(135.0))
                addSilkyNoiseGesture(
                    mix = mix, startMs = 0.0, durationMs = 86.0,
                    centerHz = 840.0 * lpf, q = 1.10, postLpfHz = 1750.0,
                    gain = 0.90, bellPower = 1.8, rng = rng
                )
                addModalStrike(
                    mix = mix, startMs = 10.0, durationMs = 110.0,
                    baseFreqHz = 330.0 * p,
                    partials = listOf(
                        ModalPartial(1.0, 0.44, decayRate = 18.0),
                        ModalPartial(1.96, 0.16, decayRate = 30.0)
                    ),
                    gain = 0.42, attackMs = 14.0 * atk, rng = rng
                )
                renderFinal(
                    mix, AcousticLoudnessTier.MICRO_FOLEY, EarlyReflectionProfile.FOLEY_SUBTLE,
                    masterLpfHz = 1850.0 * lpf, fadeInMs = 12.0, fadeOutMs = 16.0, quiet = quiet, gainScale = g
                )
            }

            SoundCue.FOG_WIPE_SIGH -> {
                val mix = DoubleArray(msToSamples(125.0))
                addSilkyNoiseGesture(
                    mix = mix, startMs = 0.0, durationMs = 82.0,
                    centerHz = 1120.0 * lpf, q = 1.75, postLpfHz = 1850.0,
                    gain = 0.90, bellPower = 1.9, rng = rng
                )
                renderFinal(
                    mix, AcousticLoudnessTier.MICRO_FOLEY, EarlyReflectionProfile.FOLEY_SUBTLE,
                    masterLpfHz = 1950.0 * lpf, fadeInMs = 16.0, fadeOutMs = 16.0, quiet = quiet, gainScale = g
                )
            }

            SoundCue.SOFT_GIGGLE_FLUTTER -> {
                val mix = DoubleArray(msToSamples(240.0))
                val offsets = doubleArrayOf(0.0, 62.0, 128.0)
                val freqs = doubleArrayOf(395.0, 445.0, 420.0)
                for (i in offsets.indices) {
                    val jitterP = centsToRatio((rng.nextDouble() - 0.5) * 35.0)
                    addModalStrike(
                        mix = mix, startMs = offsets[i], durationMs = 72.0,
                        baseFreqHz = freqs[i] * p * jitterP,
                        partials = listOf(
                            ModalPartial(1.00, 0.85, decayRate = 29.0),
                            ModalPartial(1.88, 0.24, decayRate = 48.0)
                        ),
                        gain = 0.78 + i * 0.09, attackMs = 1.0 * atk,
                        transientMs = 5.0, transientCenterHz = 950.0, transientQ = 1.2, transientGain = 0.26,
                        pitchStartRatio = 0.82, pitchCurveRate = 28.0, rng = rng
                    )
                }
                renderFinal(
                    mix, AcousticLoudnessTier.STANDARD_FOLEY, EarlyReflectionProfile.FOLEY_SUBTLE,
                    masterLpfHz = 2200.0 * lpf, fadeInMs = 1.0, fadeOutMs = 14.0, quiet = quiet, gainScale = g
                )
            }

            SoundCue.DEW_SETTLE -> {
                val mix = DoubleArray(msToSamples(140.0))
                addModalStrike(
                    mix = mix, startMs = 0.0, durationMs = 110.0,
                    baseFreqHz = 615.0 * p,
                    partials = listOf(
                        ModalPartial(1.00, 0.85, decayRate = 22.0),
                        ModalPartial(2.26, 0.24, decayRate = 46.0)
                    ),
                    gain = 0.95, attackMs = 0.8 * atk,
                    transientMs = 3.5, transientCenterHz = 1900.0, transientQ = 1.3, transientGain = 0.30,
                    pitchStartRatio = 0.90, pitchCurveRate = 30.0, rng = rng
                )
                renderFinal(
                    mix, AcousticLoudnessTier.MICRO_FOLEY, EarlyReflectionProfile.FOLEY_SUBTLE,
                    masterLpfHz = 2500.0 * lpf, fadeInMs = 0.8, fadeOutMs = 12.0, quiet = quiet, gainScale = g
                )
            }

            SoundCue.WATER_DROP -> {
                val mix = DoubleArray(msToSamples(175.0))
                // Authentic Rayleigh bubble/water-drop: micro-splash + curved upward cavity resonance
                addModalStrike(
                    mix = mix, startMs = 0.0, durationMs = 135.0,
                    baseFreqHz = 875.0 * p,
                    partials = listOf(
                        ModalPartial(1.00, 1.00, decayRate = 23.0),
                        ModalPartial(2.12, 0.16, decayRate = 54.0)
                    ),
                    gain = 1.0, attackMs = 0.7 * atk,
                    transientMs = 2.8, transientCenterHz = 2100.0, transientQ = 1.2, transientGain = 0.32,
                    pitchStartRatio = 0.54, pitchCurveRate = 26.0, rng = rng
                )
                renderFinal(
                    mix, AcousticLoudnessTier.STANDARD_FOLEY, EarlyReflectionProfile.FOLEY_SUBTLE,
                    masterLpfHz = 2900.0 * lpf, fadeInMs = 0.7, fadeOutMs = 12.0, quiet = quiet, gainScale = g
                )
            }

            SoundCue.TREAT_SIP -> {
                val mix = DoubleArray(msToSamples(290.0))
                addSilkyNoiseGesture(
                    mix = mix, startMs = 0.0, durationMs = 75.0,
                    centerHz = 620.0 * lpf, q = 1.1, postLpfHz = 1300.0,
                    gain = 0.42, bellPower = 1.7, rng = rng
                )
                addModalStrike(
                    mix = mix, startMs = 18.0, durationMs = 240.0,
                    baseFreqHz = 315.0 * p,
                    partials = listOf(
                        ModalPartial(1.00, 0.85, decayRate = 9.5),
                        ModalPartial(1.50, 0.38, decayRate = 12.5),
                        ModalPartial(2.24, 0.12, decayRate = 24.0)
                    ),
                    gain = 0.90, attackMs = 14.0 * atk, rng = rng
                )
                renderFinal(
                    mix, AcousticLoudnessTier.STANDARD_FOLEY, EarlyReflectionProfile.TERRARIUM_WARM,
                    masterLpfHz = 1650.0 * lpf, fadeInMs = 12.0, fadeOutMs = 16.0, quiet = quiet, gainScale = g
                )
            }

            SoundCue.TREAT_NIBBLE -> {
                val mix = DoubleArray(msToSamples(240.0))
                val nibbleModes = listOf(
                    ModalPartial(1.00, 0.82, decayRate = 26.0),
                    ModalPartial(2.44, 0.30, decayRate = 52.0)
                )
                addModalStrike(
                    mix = mix, startMs = 0.0, durationMs = 85.0,
                    baseFreqHz = 530.0 * p, partials = nibbleModes, gain = 0.85,
                    attackMs = 0.8 * atk, transientMs = 4.0, transientCenterHz = 1950.0,
                    transientQ = 1.4, transientGain = 0.42, rng = rng
                )
                addModalStrike(
                    mix = mix, startMs = 74.0, durationMs = 135.0,
                    baseFreqHz = 620.0 * p, partials = nibbleModes, gain = 0.95,
                    attackMs = 0.8 * atk, transientMs = 4.2, transientCenterHz = 2150.0,
                    transientQ = 1.4, transientGain = 0.40, rng = rng
                )
                renderFinal(
                    mix, AcousticLoudnessTier.STANDARD_FOLEY, EarlyReflectionProfile.FOLEY_SUBTLE,
                    masterLpfHz = 2650.0 * lpf, fadeInMs = 0.8, fadeOutMs = 14.0, quiet = quiet, gainScale = g
                )
            }

            SoundCue.DIZZY_SWIRL -> {
                val mix = DoubleArray(msToSamples(320.0))
                addSilkyNoiseGesture(
                    mix = mix, startMs = 0.0, durationMs = 185.0,
                    centerHz = 520.0 * lpf, q = 0.95, postLpfHz = 1150.0,
                    gain = 0.65, bellPower = 1.6, rng = rng
                )
                addModalStrike(
                    mix = mix, startMs = 16.0, durationMs = 240.0,
                    baseFreqHz = 340.0 * p,
                    partials = listOf(
                        ModalPartial(1.00, 0.78, decayRate = 11.0),
                        ModalPartial(1.94, 0.25, decayRate = 22.0)
                    ),
                    gain = 0.72, attackMs = 20.0 * atk,
                    pitchStartRatio = 1.18, pitchCurveRate = 9.0, rng = rng
                )
                renderFinal(
                    mix, AcousticLoudnessTier.STANDARD_FOLEY, EarlyReflectionProfile.FOLEY_SUBTLE,
                    masterLpfHz = 1600.0 * lpf, fadeInMs = 18.0, fadeOutMs = 18.0, quiet = quiet, gainScale = g
                )
            }

            SoundCue.BUBBLE_FLOAT -> {
                val mix = DoubleArray(msToSamples(220.0))
                addModalStrike(
                    mix = mix, startMs = 0.0, durationMs = 185.0,
                    baseFreqHz = 588.0 * p,
                    partials = listOf(
                        ModalPartial(1.00, 0.86, decayRate = 14.0),
                        ModalPartial(2.36, 0.20, decayRate = 32.0)
                    ),
                    gain = 0.92, attackMs = 4.5 * atk,
                    pitchStartRatio = 0.92, pitchCurveRate = 16.0, rng = rng
                )
                renderFinal(
                    mix, AcousticLoudnessTier.MICRO_FOLEY, EarlyReflectionProfile.TERRARIUM_WARM,
                    masterLpfHz = 2450.0 * lpf, fadeInMs = 4.0, fadeOutMs = 15.0, quiet = quiet, gainScale = g
                )
            }

            SoundCue.BUBBLE_POP -> {
                val mix = DoubleArray(msToSamples(130.0))
                addModalStrike(
                    mix = mix, startMs = 0.0, durationMs = 95.0,
                    baseFreqHz = 1160.0 * p,
                    partials = listOf(
                        ModalPartial(1.00, 0.96, decayRate = 34.0),
                        ModalPartial(2.15, 0.22, decayRate = 64.0)
                    ),
                    gain = 1.0, attackMs = 0.6 * atk,
                    transientMs = 3.2, transientCenterHz = 2300.0, transientQ = 1.1, transientGain = 0.45,
                    pitchStartRatio = 0.62, pitchCurveRate = 40.0, rng = rng
                )
                renderFinal(
                    mix, AcousticLoudnessTier.STANDARD_FOLEY, EarlyReflectionProfile.FOLEY_SUBTLE,
                    masterLpfHz = 3050.0 * lpf, fadeInMs = 0.6, fadeOutMs = 12.0, quiet = quiet, gainScale = g
                )
            }

            SoundCue.SOFT_WOOD_BOUNCE -> {
                val mix = DoubleArray(msToSamples(165.0))
                addModalStrike(
                    mix = mix, startMs = 0.0, durationMs = 130.0,
                    baseFreqHz = 525.0 * p,
                    partials = listOf(
                        ModalPartial(1.00, 0.92, decayRate = 21.0),
                        ModalPartial(2.74, 0.30, decayRate = 44.0)
                    ),
                    gain = 1.0, attackMs = 0.9 * atk,
                    transientMs = 4.0, transientCenterHz = 1650.0, transientQ = 1.3, transientGain = 0.38,
                    rng = rng
                )
                renderFinal(
                    mix, AcousticLoudnessTier.STANDARD_FOLEY, EarlyReflectionProfile.FOLEY_SUBTLE,
                    masterLpfHz = 2450.0 * lpf, fadeInMs = 0.9, fadeOutMs = 12.0, quiet = quiet, gainScale = g
                )
            }

            // =================================================================
            // 2. Emotional, Lamp, Voice & Companion Resonances (No Pentatonic Runs)
            // =================================================================

            SoundCue.LAMP_IGNITE -> {
                val mix = DoubleArray(msToSamples(520.0))
                addSilkyNoiseGesture(
                    mix = mix, startMs = 0.0, durationMs = 110.0,
                    centerHz = 540.0 * lpf, q = 0.95, postLpfHz = 1150.0,
                    gain = 0.40, bellPower = 1.7, rng = rng
                )
                // Warm muffled felt 5th + 9th (D4 + A4 + E5, deeply rounded LPF)
                val feltModes = listOf(
                    ModalPartial(1.00, 0.88, decayRate = 4.6),
                    ModalPartial(2.00, 0.16, decayRate = 9.5)
                )
                addModalStrike(mix, 14.0, 470.0, 293.66 * p, feltModes, 0.85, 22.0 * atk, rng = rng)
                addModalStrike(mix, 36.0, 440.0, 440.00 * p, feltModes, 0.60, 24.0 * atk, rng = rng)
                addModalStrike(mix, 64.0, 410.0, 659.25 * p, feltModes, 0.34, 26.0 * atk, rng = rng)
                renderFinal(
                    mix, AcousticLoudnessTier.RESONANCE_KEEPSAKE, EarlyReflectionProfile.TERRARIUM_WARM,
                    masterLpfHz = 1480.0 * lpf, fadeInMs = 22.0, fadeOutMs = 20.0, quiet = quiet, gainScale = g
                )
            }

            SoundCue.LAMP_EXTINGUISH -> {
                val mix = DoubleArray(msToSamples(320.0))
                addSilkyNoiseGesture(
                    mix = mix, startMs = 0.0, durationMs = 95.0,
                    centerHz = 460.0 * lpf, q = 0.9, postLpfHz = 1050.0,
                    gain = 0.45, bellPower = 1.6, rng = rng
                )
                addModalStrike(
                    mix = mix, startMs = 12.0, durationMs = 270.0,
                    baseFreqHz = 329.63 * p,
                    partials = listOf(
                        ModalPartial(1.00, 0.82, decayRate = 8.8),
                        ModalPartial(1.49, 0.24, decayRate = 15.0)
                    ),
                    gain = 0.78, attackMs = 12.0 * atk,
                    pitchStartRatio = 1.06, pitchCurveRate = 8.0, rng = rng
                )
                renderFinal(
                    mix, AcousticLoudnessTier.RESONANCE_KEEPSAKE, EarlyReflectionProfile.TERRARIUM_WARM,
                    masterLpfHz = 1400.0 * lpf, fadeInMs = 12.0, fadeOutMs = 18.0, quiet = quiet, gainScale = g
                )
            }

            SoundCue.WARM_CHORD -> {
                val mix = DoubleArray(msToSamples(520.0))
                val feltWarm = listOf(
                    ModalPartial(1.00, 0.88, decayRate = 5.0),
                    ModalPartial(2.00, 0.18, decayRate = 11.0),
                    ModalPartial(2.96, 0.06, decayRate = 19.0)
                )
                // Cozy root + 5th + soft 9th (D4 + A4 + E5)
                addModalStrike(mix, 0.0, 480.0, 293.66 * p, feltWarm, 0.84, 24.0 * atk, rng = rng)
                addModalStrike(mix, 24.0, 460.0, 440.00 * p, feltWarm, 0.62, 24.0 * atk, rng = rng)
                addModalStrike(mix, 52.0, 430.0, 659.25 * p, feltWarm, 0.32, 26.0 * atk, rng = rng)
                renderFinal(
                    mix, AcousticLoudnessTier.RESONANCE_KEEPSAKE, EarlyReflectionProfile.TERRARIUM_WARM,
                    masterLpfHz = 1850.0 * lpf, fadeInMs = 24.0, fadeOutMs = 20.0, quiet = quiet, gainScale = g
                )
            }

            SoundCue.HAPPY_CHIME -> {
                val mix = DoubleArray(msToSamples(360.0))
                val porcelain = listOf(
                    ModalPartial(1.00, 0.86, decayRate = 9.5),
                    ModalPartial(2.41, 0.22, decayRate = 24.0)
                )
                // Soft muted porcelain 4th (D4 -> G4)
                addModalStrike(
                    mix, 0.0, 220.0, 392.00 * p, porcelain, 0.78, 3.5 * atk,
                    transientMs = 4.0, transientCenterHz = 1550.0, transientQ = 1.2, transientGain = 0.22, rng = rng
                )
                addModalStrike(
                    mix, 88.0, 250.0, 523.25 * p, porcelain, 0.86, 3.5 * atk,
                    transientMs = 4.0, transientCenterHz = 1650.0, transientQ = 1.2, transientGain = 0.22, rng = rng
                )
                renderFinal(
                    mix, AcousticLoudnessTier.RESONANCE_KEEPSAKE, EarlyReflectionProfile.TERRARIUM_WARM,
                    masterLpfHz = 2350.0 * lpf, fadeInMs = 3.5, fadeOutMs = 16.0, quiet = quiet, gainScale = g
                )
            }

            SoundCue.CURIOUS_NOTE -> {
                val mix = DoubleArray(msToSamples(290.0))
                // Single open porcelain-glass note with delicate upward inflection
                addModalStrike(
                    mix = mix, startMs = 0.0, durationMs = 250.0,
                    baseFreqHz = 554.37 * p,
                    partials = listOf(
                        ModalPartial(1.00, 0.88, decayRate = 10.5),
                        ModalPartial(2.36, 0.20, decayRate = 26.0)
                    ),
                    gain = 0.90, attackMs = 4.0 * atk,
                    transientMs = 4.5, transientCenterHz = 1750.0, transientQ = 1.2, transientGain = 0.18,
                    pitchStartRatio = 0.96, pitchCurveRate = 16.0, rng = rng
                )
                renderFinal(
                    mix, AcousticLoudnessTier.RESONANCE_KEEPSAKE, EarlyReflectionProfile.TERRARIUM_WARM,
                    masterLpfHz = 2300.0 * lpf, fadeInMs = 4.0, fadeOutMs = 16.0, quiet = quiet, gainScale = g
                )
            }

            SoundCue.REUNION_BELL -> {
                val mix = DoubleArray(msToSamples(640.0))
                val distantGlass = listOf(
                    ModalPartial(1.00, 0.86, decayRate = 4.0),
                    ModalPartial(2.32, 0.18, decayRate = 11.5),
                    ModalPartial(3.82, 0.06, decayRate = 20.0)
                )
                // Only 2 overlapping tones in open warm 9th (D4 + E5) — zero cliché arpeggio
                addModalStrike(mix, 0.0, 580.0, 369.99 * p, distantGlass, 0.82, 10.0 * atk, rng = rng)
                addModalStrike(mix, 95.0, 520.0, 554.37 * p, distantGlass, 0.70, 12.0 * atk, rng = rng)
                renderFinal(
                    mix, AcousticLoudnessTier.RESONANCE_KEEPSAKE, EarlyReflectionProfile.TERRARIUM_WARM,
                    masterLpfHz = 2250.0 * lpf, fadeInMs = 10.0, fadeOutMs = 22.0, quiet = quiet, gainScale = g
                )
            }

            SoundCue.VOICE_WARM_HARP -> {
                val mix = DoubleArray(msToSamples(580.0))
                val felt = listOf(
                    ModalPartial(1.00, 0.88, decayRate = 4.5),
                    ModalPartial(2.00, 0.16, decayRate = 10.0)
                )
                // Felt-piano gentle suspended 2nd / 9th (D4 + E4 + A4)
                addModalStrike(mix, 0.0, 530.0, 293.66 * p, felt, 0.78, 18.0 * atk, rng = rng)
                addModalStrike(mix, 42.0, 500.0, 329.63 * p, felt, 0.56, 20.0 * atk, rng = rng)
                addModalStrike(mix, 92.0, 460.0, 440.00 * p, felt, 0.64, 18.0 * atk, rng = rng)
                renderFinal(
                    mix, AcousticLoudnessTier.RESONANCE_KEEPSAKE, EarlyReflectionProfile.TERRARIUM_WARM,
                    masterLpfHz = 1850.0 * lpf, fadeInMs = 18.0, fadeOutMs = 22.0, quiet = quiet, gainScale = g
                )
            }

            SoundCue.VOICE_PLAYFUL_MARIMBA -> {
                val mix = DoubleArray(msToSamples(380.0))
                // Muted rosewood marimba bar ratio [1.0, 3.92]
                val marimba = listOf(
                    ModalPartial(1.00, 0.90, decayRate = 11.5),
                    ModalPartial(3.92, 0.16, decayRate = 34.0)
                )
                addModalStrike(
                    mix, 0.0, 210.0, 329.63 * p, marimba, 0.84, 3.0 * atk,
                    transientMs = 5.0, transientCenterHz = 1250.0, transientQ = 1.2, transientGain = 0.25, rng = rng
                )
                addModalStrike(
                    mix, 105.0, 245.0, 440.00 * p, marimba, 0.92, 3.0 * atk,
                    transientMs = 5.0, transientCenterHz = 1380.0, transientQ = 1.2, transientGain = 0.26, rng = rng
                )
                renderFinal(
                    mix, AcousticLoudnessTier.RESONANCE_KEEPSAKE, EarlyReflectionProfile.TERRARIUM_WARM,
                    masterLpfHz = 2150.0 * lpf, fadeInMs = 3.0, fadeOutMs = 16.0, quiet = quiet, gainScale = g
                )
            }

            SoundCue.VOICE_CURIOUS_FIFTH -> {
                val mix = DoubleArray(msToSamples(370.0))
                val porcelain = listOf(
                    ModalPartial(1.00, 0.88, decayRate = 8.5),
                    ModalPartial(2.40, 0.20, decayRate = 22.0)
                )
                addModalStrike(
                    mix, 0.0, 320.0, 440.00 * p, porcelain, 0.84, 4.0 * atk,
                    transientMs = 4.2, transientCenterHz = 1750.0, transientQ = 1.3, transientGain = 0.20,
                    pitchStartRatio = 0.97, pitchCurveRate = 14.0, rng = rng
                )
                addModalStrike(mix, 72.0, 265.0, 659.25 * p, porcelain, 0.44, 9.0 * atk, rng = rng)
                renderFinal(
                    mix, AcousticLoudnessTier.RESONANCE_KEEPSAKE, EarlyReflectionProfile.TERRARIUM_WARM,
                    masterLpfHz = 2300.0 * lpf, fadeInMs = 4.0, fadeOutMs = 18.0, quiet = quiet, gainScale = g
                )
            }

            SoundCue.VOICE_COMFORT_CHORD -> {
                val mix = DoubleArray(msToSamples(620.0))
                val warmLow = listOf(
                    ModalPartial(1.00, 0.90, decayRate = 3.8),
                    ModalPartial(1.99, 0.14, decayRate = 9.0)
                )
                // Deep enveloping C4 + G4 fifth
                addModalStrike(mix, 0.0, 580.0, 261.63 * p, warmLow, 0.86, 22.0 * atk, rng = rng)
                addModalStrike(mix, 48.0, 540.0, 392.00 * p, warmLow, 0.66, 24.0 * atk, rng = rng)
                renderFinal(
                    mix, AcousticLoudnessTier.RESONANCE_KEEPSAKE, EarlyReflectionProfile.TERRARIUM_WARM,
                    masterLpfHz = 1550.0 * lpf, fadeInMs = 22.0, fadeOutMs = 24.0, quiet = quiet, gainScale = g
                )
            }

            SoundCue.VOICE_LULLABY_TRIAD -> {
                val mix = DoubleArray(msToSamples(620.0))
                val softPorcelain = listOf(
                    ModalPartial(1.00, 0.88, decayRate = 4.6),
                    ModalPartial(2.00, 0.12, decayRate = 12.0)
                )
                addSilkyNoiseGesture(
                    mix, 0.0, 120.0, centerHz = 480.0 * lpf, q = 0.9,
                    postLpfHz = 1000.0, gain = 0.24, bellPower = 1.8, rng = rng
                )
                // Gentle descending 2-note lullaby (A4 -> E4)
                addModalStrike(mix, 18.0, 360.0, 440.00 * p, softPorcelain, 0.72, 18.0 * atk, rng = rng)
                addModalStrike(mix, 175.0, 410.0, 329.63 * p, softPorcelain, 0.80, 20.0 * atk, rng = rng)
                renderFinal(
                    mix, AcousticLoudnessTier.RESONANCE_KEEPSAKE, EarlyReflectionProfile.TERRARIUM_WARM,
                    masterLpfHz = 1500.0 * lpf, fadeInMs = 18.0, fadeOutMs = 24.0, quiet = quiet, gainScale = g * 0.88
                )
            }

            SoundCue.VOICE_SURPRISE_SPARKLE -> {
                val mix = DoubleArray(msToSamples(420.0))
                val thinGlass = listOf(
                    ModalPartial(1.00, 0.84, decayRate = 7.4),
                    ModalPartial(2.33, 0.24, decayRate = 16.5)
                )
                addModalStrike(
                    mix, 0.0, 370.0, 587.33 * p, thinGlass, 0.82, 2.5 * atk,
                    transientMs = 3.8, transientCenterHz = 2100.0, transientQ = 1.3, transientGain = 0.20, rng = rng
                )
                addModalStrike(mix, 58.0, 330.0, 739.99 * p, thinGlass, 0.56, 4.0 * atk, rng = rng)
                renderFinal(
                    mix, AcousticLoudnessTier.RESONANCE_KEEPSAKE, EarlyReflectionProfile.TERRARIUM_WARM,
                    masterLpfHz = 2650.0 * lpf, fadeInMs = 2.5, fadeOutMs = 18.0, quiet = quiet, gainScale = g
                )
            }

            SoundCue.VOICE_CHEER_CHIME -> {
                val mix = DoubleArray(msToSamples(460.0))
                val woodPorcelain = listOf(
                    ModalPartial(1.00, 0.86, decayRate = 8.4),
                    ModalPartial(2.58, 0.22, decayRate = 22.0)
                )
                // Buoyant 2-hit 5th + 9th (D4 -> A4 + E5)
                addModalStrike(
                    mix, 0.0, 220.0, 369.99 * p, woodPorcelain, 0.80, 3.5 * atk,
                    transientMs = 4.5, transientCenterHz = 1500.0, transientQ = 1.2, transientGain = 0.24, rng = rng
                )
                addModalStrike(
                    mix, 112.0, 320.0, 493.88 * p, woodPorcelain, 0.86, 3.5 * atk,
                    transientMs = 4.5, transientCenterHz = 1700.0, transientQ = 1.2, transientGain = 0.24, rng = rng
                )
                addModalStrike(mix, 126.0, 300.0, 659.25 * p, woodPorcelain, 0.44, 6.0 * atk, rng = rng)
                renderFinal(
                    mix, AcousticLoudnessTier.RESONANCE_KEEPSAKE, EarlyReflectionProfile.TERRARIUM_WARM,
                    masterLpfHz = 2350.0 * lpf, fadeInMs = 3.5, fadeOutMs = 18.0, quiet = quiet, gainScale = g
                )
            }

            SoundCue.EVOLUTION_FANFARE -> {
                val mix = DoubleArray(msToSamples(860.0))
                val glassHarmonic = listOf(
                    ModalPartial(1.00, 0.86, decayRate = 3.2),
                    ModalPartial(2.00, 0.16, decayRate = 7.5),
                    ModalPartial(2.98, 0.08, decayRate = 13.0)
                )
                // Serene blooming suspended-9th swell (D4 + A4 + E5 + F#5) — calm awe, not a game jingle
                addModalStrike(mix, 0.0, 780.0, 293.66 * p, glassHarmonic, 0.82, 25.0 * atk, rng = rng)
                addModalStrike(mix, 95.0, 700.0, 440.00 * p, glassHarmonic, 0.68, 25.0 * atk, rng = rng)
                addModalStrike(mix, 200.0, 620.0, 659.25 * p, glassHarmonic, 0.50, 26.0 * atk, rng = rng)
                addModalStrike(mix, 310.0, 520.0, 739.99 * p, glassHarmonic, 0.32, 28.0 * atk, rng = rng)
                renderFinal(
                    mix, AcousticLoudnessTier.RESONANCE_KEEPSAKE, EarlyReflectionProfile.TERRARIUM_WARM,
                    masterLpfHz = 2250.0 * lpf, fadeInMs = 25.0, fadeOutMs = 26.0, quiet = quiet, gainScale = g
                )
            }

            SoundCue.FOCUS_COMPLETE_CHIME -> {
                val mix = DoubleArray(msToSamples(760.0))
                val ceramicBowl = listOf(
                    ModalPartial(1.00, 0.90, decayRate = 3.4),
                    ModalPartial(1.003, 0.35, decayRate = 3.8), // gentle bowl beating shimmer
                    ModalPartial(2.42, 0.14, decayRate = 10.5)
                )
                addModalStrike(mix, 0.0, 720.0, 392.00 * p, ceramicBowl, 0.86, 14.0 * atk, rng = rng)
                addModalStrike(mix, 120.0, 600.0, 587.33 * p, ceramicBowl, 0.50, 18.0 * atk, rng = rng)
                renderFinal(
                    mix, AcousticLoudnessTier.RESONANCE_KEEPSAKE, EarlyReflectionProfile.TERRARIUM_WARM,
                    masterLpfHz = 2050.0 * lpf, fadeInMs = 14.0, fadeOutMs = 24.0, quiet = quiet, gainScale = g
                )
            }

            SoundCue.BREATH_INHALE_TONE -> {
                val mix = DoubleArray(msToSamples(460.0))
                addSilkyNoiseGesture(
                    mix, 0.0, 280.0, centerHz = 560.0 * lpf, q = 1.0,
                    postLpfHz = 1200.0, gain = 0.38, bellPower = 1.8, rng = rng
                )
                addModalStrike(
                    mix, 20.0, 410.0, 392.00 * p,
                    listOf(ModalPartial(1.0, 0.72, decayRate = 5.2)),
                    0.65, 25.0 * atk, pitchStartRatio = 0.95, pitchCurveRate = 7.0, rng = rng
                )
                renderFinal(
                    mix, AcousticLoudnessTier.MICRO_FOLEY, EarlyReflectionProfile.TERRARIUM_WARM,
                    masterLpfHz = 1600.0 * lpf, fadeInMs = 24.0, fadeOutMs = 20.0, quiet = quiet, gainScale = g
                )
            }

            SoundCue.BREATH_HOLD_TICK -> {
                val mix = DoubleArray(msToSamples(220.0))
                addModalStrike(
                    mix, 0.0, 190.0, 493.88 * p,
                    listOf(ModalPartial(1.0, 0.80, decayRate = 12.0)),
                    0.75, 10.0 * atk, rng = rng
                )
                renderFinal(
                    mix, AcousticLoudnessTier.MICRO_FOLEY, EarlyReflectionProfile.TERRARIUM_WARM,
                    masterLpfHz = 1650.0 * lpf, fadeInMs = 10.0, fadeOutMs = 16.0, quiet = quiet, gainScale = g
                )
            }

            SoundCue.BREATH_EXHALE_TONE -> {
                val mix = DoubleArray(msToSamples(520.0))
                addSilkyNoiseGesture(
                    mix, 0.0, 340.0, centerHz = 430.0 * lpf, q = 0.95,
                    postLpfHz = 1000.0, gain = 0.42, bellPower = 1.7, rng = rng
                )
                addModalStrike(
                    mix, 18.0, 460.0, 329.63 * p,
                    listOf(ModalPartial(1.0, 0.75, decayRate = 4.8)),
                    0.68, 25.0 * atk, pitchStartRatio = 1.05, pitchCurveRate = 6.5, rng = rng
                )
                renderFinal(
                    mix, AcousticLoudnessTier.MICRO_FOLEY, EarlyReflectionProfile.TERRARIUM_WARM,
                    masterLpfHz = 1450.0 * lpf, fadeInMs = 24.0, fadeOutMs = 22.0, quiet = quiet, gainScale = g
                )
            }

            SoundCue.INK_DROP_RIPPLE -> {
                val mix = DoubleArray(msToSamples(220.0))
                addModalStrike(
                    mix = mix, startMs = 0.0, durationMs = 185.0,
                    baseFreqHz = 575.0 * p,
                    partials = listOf(
                        ModalPartial(1.00, 0.95, decayRate = 17.0),
                        ModalPartial(2.08, 0.14, decayRate = 42.0)
                    ),
                    gain = 0.92, attackMs = 0.8 * atk,
                    transientMs = 3.0, transientCenterHz = 1550.0, transientQ = 1.1, transientGain = 0.25,
                    pitchStartRatio = 0.58, pitchCurveRate = 21.0, rng = rng
                )
                renderFinal(
                    mix, AcousticLoudnessTier.STANDARD_FOLEY, EarlyReflectionProfile.TERRARIUM_WARM,
                    masterLpfHz = 2150.0 * lpf, fadeInMs = 0.8, fadeOutMs = 14.0, quiet = quiet, gainScale = g
                )
            }
        }
    }

    /**
     * Synthesizes a one-of-a-kind physical material voice for each of the 7 KeepsakeKinds,
     * incorporating seed-locked micro-detuning (±8 cents) so every collected fragment
     * on the shelf has its own subtle acoustic individuality.
     */
    fun synthesizeKeepsake(
        kind: KeepsakeKind,
        pitchIndex: Int,
        seed: Long,
        options: AcousticRenderOptions
    ): ShortArray {
        val safeIdx = pitchIndex.coerceIn(0, KEEPSAKE_MODAL_FREQS.lastIndex)
        val seedRng = Random(seed * 2654435761L xor 0x51A7L)
        val seedDetuneCents = (seedRng.nextDouble() * 2.0 - 1.0) * 8.0
        val baseFreq = KEEPSAKE_MODAL_FREQS[safeIdx] * centsToRatio(seedDetuneCents)

        val mv = createMicroVariation(seed = options.variationSeed, maxCents = 3.5)
        val freq = baseFreq * mv.pitchMultiplier
        val lpf = mv.lpfMultiplier
        val atk = mv.attackMultiplier
        val g = mv.gainMultiplier
        val rng = mv.rng
        val quiet = options.quietEnvironment

        return when (kind) {
            KeepsakeKind.DAWN_DEW -> {
                // Liquid resonant drop + clear thin-glass halo
                val mix = DoubleArray(msToSamples(460.0))
                addModalStrike(
                    mix = mix, startMs = 0.0, durationMs = 420.0, baseFreqHz = freq,
                    partials = listOf(
                        ModalPartial(1.00, 0.92, decayRate = 6.8),
                        ModalPartial(2.38, 0.24, decayRate = 16.5)
                    ),
                    gain = 0.95, attackMs = 0.8 * atk,
                    transientMs = 3.2, transientCenterHz = 2100.0, transientQ = 1.2, transientGain = 0.28,
                    pitchStartRatio = 0.82, pitchCurveRate = 28.0, rng = rng
                )
                renderFinal(
                    mix, AcousticLoudnessTier.RESONANCE_KEEPSAKE, EarlyReflectionProfile.TERRARIUM_WARM,
                    masterLpfHz = 2750.0 * lpf, fadeInMs = 0.8, fadeOutMs = 18.0, quiet = quiet, gainScale = g
                )
            }

            KeepsakeKind.NOON_PRISM -> {
                // Blown crystal glass facet: crisp 4ms tap + non-integer glass modes
                val mix = DoubleArray(msToSamples(520.0))
                addModalStrike(
                    mix = mix, startMs = 0.0, durationMs = 480.0, baseFreqHz = freq * 1.12,
                    partials = listOf(
                        ModalPartial(1.00, 0.84, decayRate = 5.4),
                        ModalPartial(2.32, 0.36, decayRate = 12.5),
                        ModalPartial(3.85, 0.15, decayRate = 24.0)
                    ),
                    gain = 0.92, attackMs = 0.6 * atk,
                    transientMs = 4.0, transientCenterHz = 2650.0, transientQ = 1.5, transientGain = 0.32,
                    rng = rng
                )
                renderFinal(
                    mix, AcousticLoudnessTier.RESONANCE_KEEPSAKE, EarlyReflectionProfile.TERRARIUM_WARM,
                    masterLpfHz = 3150.0 * lpf, fadeInMs = 0.6, fadeOutMs = 20.0, quiet = quiet, gainScale = g
                )
            }

            KeepsakeKind.DUSK_PETAL -> {
                // Soft felt-piano / muted wooden bar warmth + gentle 9th undertone
                val mix = DoubleArray(msToSamples(540.0))
                addModalStrike(
                    mix = mix, startMs = 0.0, durationMs = 500.0, baseFreqHz = freq * 0.84,
                    partials = listOf(
                        ModalPartial(1.00, 0.90, decayRate = 5.2),
                        ModalPartial(2.76, 0.16, decayRate = 16.0)
                    ),
                    gain = 0.88, attackMs = 14.0 * atk,
                    transientMs = 8.0, transientCenterHz = 780.0, transientQ = 0.9, transientGain = 0.18,
                    rng = rng
                )
                addModalStrike(
                    mix = mix, startMs = 26.0, durationMs = 460.0, baseFreqHz = freq * 0.84 * 1.122, // soft major 2nd / 9th warmth
                    partials = listOf(ModalPartial(1.00, 0.42, decayRate = 6.2)),
                    gain = 0.55, attackMs = 18.0 * atk, rng = rng
                )
                renderFinal(
                    mix, AcousticLoudnessTier.RESONANCE_KEEPSAKE, EarlyReflectionProfile.TERRARIUM_WARM,
                    masterLpfHz = 1650.0 * lpf, fadeInMs = 14.0, fadeOutMs = 22.0, quiet = quiet, gainScale = g
                )
            }

            KeepsakeKind.MIDNIGHT_STAR -> {
                // Distant white porcelain pinpoint + pure fifth resonance
                val mix = DoubleArray(msToSamples(580.0))
                addModalStrike(
                    mix = mix, startMs = 0.0, durationMs = 540.0, baseFreqHz = freq,
                    partials = listOf(
                        ModalPartial(1.00, 0.86, decayRate = 4.2),
                        ModalPartial(1.50, 0.32, decayRate = 6.8),
                        ModalPartial(2.98, 0.12, decayRate = 15.0)
                    ),
                    gain = 0.90, attackMs = 1.2 * atk,
                    transientMs = 3.8, transientCenterHz = 2150.0, transientQ = 1.4, transientGain = 0.22,
                    rng = rng
                )
                renderFinal(
                    mix, AcousticLoudnessTier.RESONANCE_KEEPSAKE, EarlyReflectionProfile.TERRARIUM_WARM,
                    masterLpfHz = 2500.0 * lpf, fadeInMs = 1.2, fadeOutMs = 24.0, quiet = quiet, gainScale = g
                )
            }

            KeepsakeKind.CHARGE_AMBER -> {
                // Dense amber bead / warm resin click + cozy mid-low body
                val mix = DoubleArray(msToSamples(340.0))
                addModalStrike(
                    mix = mix, startMs = 0.0, durationMs = 300.0, baseFreqHz = freq * 0.78,
                    partials = listOf(
                        ModalPartial(1.00, 0.90, decayRate = 10.2),
                        ModalPartial(1.98, 0.34, decayRate = 18.5),
                        ModalPartial(2.91, 0.18, decayRate = 30.0)
                    ),
                    gain = 0.96, attackMs = 0.7 * atk,
                    transientMs = 4.6, transientCenterHz = 1650.0, transientQ = 1.4, transientGain = 0.42,
                    rng = rng
                )
                renderFinal(
                    mix, AcousticLoudnessTier.RESONANCE_KEEPSAKE, EarlyReflectionProfile.TERRARIUM_WARM,
                    masterLpfHz = 2150.0 * lpf, fadeInMs = 0.7, fadeOutMs = 16.0, quiet = quiet, gainScale = g
                )
            }

            KeepsakeKind.LAMP_EMBER -> {
                // Muted earthenware / warm hearth glow, deeply rounded ~1.35kHz
                val mix = DoubleArray(msToSamples(520.0))
                addSilkyNoiseGesture(
                    mix = mix, startMs = 0.0, durationMs = 85.0,
                    centerHz = 490.0 * lpf, q = 0.95, postLpfHz = 1050.0,
                    gain = 0.28, bellPower = 1.8, rng = rng
                )
                addModalStrike(
                    mix = mix, startMs = 12.0, durationMs = 480.0, baseFreqHz = freq * 0.74,
                    partials = listOf(
                        ModalPartial(1.00, 0.90, decayRate = 5.0),
                        ModalPartial(1.49, 0.36, decayRate = 8.4)
                    ),
                    gain = 0.88, attackMs = 18.0 * atk, rng = rng
                )
                renderFinal(
                    mix, AcousticLoudnessTier.RESONANCE_KEEPSAKE, EarlyReflectionProfile.TERRARIUM_WARM,
                    masterLpfHz = 1380.0 * lpf, fadeInMs = 18.0, fadeOutMs = 22.0, quiet = quiet, gainScale = g
                )
            }

            KeepsakeKind.SEASON_CRYSTAL -> {
                // Frosted sea-glass: dual slightly-detuned modal partials creating organic beating shimmer
                val mix = DoubleArray(msToSamples(560.0))
                addModalStrike(
                    mix = mix, startMs = 0.0, durationMs = 520.0, baseFreqHz = freq,
                    partials = listOf(
                        ModalPartial(1.000, 0.78, decayRate = 4.5),
                        ModalPartial(1.004, 0.56, decayRate = 4.9, phaseOffsetRad = 0.7),
                        ModalPartial(2.640, 0.22, decayRate = 13.5)
                    ),
                    gain = 0.92, attackMs = 0.8 * atk,
                    transientMs = 3.8, transientCenterHz = 2250.0, transientQ = 1.4, transientGain = 0.26,
                    rng = rng
                )
                renderFinal(
                    mix, AcousticLoudnessTier.RESONANCE_KEEPSAKE, EarlyReflectionProfile.TERRARIUM_WARM,
                    masterLpfHz = 2700.0 * lpf, fadeInMs = 0.8, fadeOutMs = 22.0, quiet = quiet, gainScale = g
                )
            }
        }
    }

    private fun renderFinal(
        dry: DoubleArray,
        tier: AcousticLoudnessTier,
        erProfile: EarlyReflectionProfile,
        masterLpfHz: Double,
        fadeInMs: Double,
        fadeOutMs: Double,
        quiet: Boolean,
        gainScale: Double
    ): ShortArray {
        val withRoom = applyTerrariumEarlyReflections(
            dry = dry,
            profile = erProfile,
            quietEnvironment = quiet
        )
        return finalizeAcousticBuffer(
            raw = withRoom,
            tier = tier,
            masterLpfHz = masterLpfHz,
            fadeInMs = fadeInMs,
            fadeOutMs = fadeOutMs,
            quietEnvironment = quiet,
            extraGainScale = gainScale
        )
    }
}
