package com.example.sensory

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh
import kotlin.random.Random

internal const val ACOUSTIC_SAMPLE_RATE = 44_100
internal const val TRAILING_SILENCE_MS = 100

/**
 * Three loudness categories so micro-foley, tactile foley, and emotional resonances
 * maintain a consistent, ear-friendly dynamic balance across all device speakers.
 */
internal enum class AcousticLoudnessTier(
    val targetRms: Double,
    val maxPeak: Double
) {
    MICRO_FOLEY(targetRms = 0.16, maxPeak = 0.50),
    STANDARD_FOLEY(targetRms = 0.24, maxPeak = 0.72),
    RESONANCE_KEEPSAKE(targetRms = 0.28, maxPeak = 0.82)
}

internal enum class EarlyReflectionProfile(
    val tapDelaysMs: DoubleArray,
    val tapGains: DoubleArray,
    val wetMix: Double,
    val wetLpfHz: Double,
    val extraTailMs: Int
) {
    /** Ultra-subtle short room cue for foley: avoids metallic comb-filtering or echo. */
    FOLEY_SUBTLE(
        tapDelaysMs = doubleArrayOf(7.2, 14.8, 23.6),
        tapGains = doubleArrayOf(0.55, 0.36, 0.22),
        wetMix = 0.075,
        wetLpfHz = 1650.0,
        extraTailMs = 42
    ),

    /** Gentle darkened spatial depth for glass, porcelain, felt, and keepsake resonance. */
    TERRARIUM_WARM(
        tapDelaysMs = doubleArrayOf(11.4, 22.7, 38.2, 55.8),
        tapGains = doubleArrayOf(0.56, 0.40, 0.28, 0.18),
        wetMix = 0.175,
        wetLpfHz = 1900.0,
        extraTailMs = 85
    )
}

internal data class AcousticRenderOptions(
    val quietEnvironment: Boolean = false,
    val variationSeed: Long = 0L
)

internal data class ModalPartial(
    val ratio: Double,
    val amp: Double,
    val decayRate: Double,
    val phaseOffsetRad: Double = 0.0
)

/**
 * Standard 2nd-order Audio EQ Cookbook Biquad filter (LP / BP / HP)
 * for smooth, artifact-free filtered noise and ear-friendly high-frequency rounding.
 */
internal class BiquadFilter private constructor(
    private val b0: Double,
    private val b1: Double,
    private val b2: Double,
    private val a1: Double,
    private val a2: Double
) {
    private var x1 = 0.0
    private var x2 = 0.0
    private var y1 = 0.0
    private var y2 = 0.0

    fun process(sample: Double): Double {
        val y = b0 * sample + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
        x2 = x1
        x1 = sample
        y2 = y1
        y1 = y
        return y
    }

    fun processInPlace(buffer: DoubleArray, start: Int = 0, endExclusive: Int = buffer.size) {
        val s = start.coerceIn(0, buffer.size)
        val e = endExclusive.coerceIn(s, buffer.size)
        for (i in s until e) {
            buffer[i] = process(buffer[i])
        }
    }

    companion object {
        fun lowPass(cutoffHz: Double, q: Double = 0.707, sampleRate: Int = ACOUSTIC_SAMPLE_RATE): BiquadFilter {
            val fc = cutoffHz.coerceIn(40.0, sampleRate * 0.44)
            val safeQ = q.coerceIn(0.35, 8.0)
            val w0 = 2.0 * PI * fc / sampleRate
            val cosW0 = cos(w0)
            val alpha = sin(w0) / (2.0 * safeQ)
            val a0 = 1.0 + alpha
            return BiquadFilter(
                b0 = ((1.0 - cosW0) * 0.5) / a0,
                b1 = (1.0 - cosW0) / a0,
                b2 = ((1.0 - cosW0) * 0.5) / a0,
                a1 = (-2.0 * cosW0) / a0,
                a2 = (1.0 - alpha) / a0
            )
        }

        fun bandPass(centerHz: Double, q: Double = 1.2, sampleRate: Int = ACOUSTIC_SAMPLE_RATE): BiquadFilter {
            val fc = centerHz.coerceIn(60.0, sampleRate * 0.44)
            val safeQ = q.coerceIn(0.4, 10.0)
            val w0 = 2.0 * PI * fc / sampleRate
            val cosW0 = cos(w0)
            val alpha = sin(w0) / (2.0 * safeQ)
            val a0 = 1.0 + alpha
            return BiquadFilter(
                b0 = alpha / a0,
                b1 = 0.0,
                b2 = -alpha / a0,
                a1 = (-2.0 * cosW0) / a0,
                a2 = (1.0 - alpha) / a0
            )
        }
    }
}

internal fun centsToRatio(cents: Double): Double = 2.0.pow(cents / 1200.0)

internal fun msToSamples(ms: Double): Int = ((ACOUSTIC_SAMPLE_RATE * ms) / 1000.0).toInt().coerceAtLeast(1)

/**
 * Generates deterministic micro-jitter parameters for organic one-of-a-kind playback.
 */
internal data class MicroVariation(
    val pitchMultiplier: Double,
    val lpfMultiplier: Double,
    val attackMultiplier: Double,
    val gainMultiplier: Double,
    val rng: Random
)

internal fun createMicroVariation(
    seed: Long,
    maxCents: Double = 6.5,
    lpfJitterFraction: Double = 0.08,
    attackJitterFraction: Double = 0.14,
    gainJitterFraction: Double = 0.06
): MicroVariation {
    val rng = Random(seed)
    val cents = (rng.nextDouble() * 2.0 - 1.0) * maxCents
    val lpfScale = 1.0 + (rng.nextDouble() * 2.0 - 1.0) * lpfJitterFraction
    val attackScale = 1.0 + (rng.nextDouble() * 2.0 - 1.0) * attackJitterFraction
    val gainScale = 1.0 + (rng.nextDouble() * 2.0 - 1.0) * gainJitterFraction
    return MicroVariation(
        pitchMultiplier = centsToRatio(cents),
        lpfMultiplier = lpfScale,
        attackMultiplier = attackScale,
        gainMultiplier = gainScale,
        rng = rng
    )
}

/**
 * Synthesizes a physical modal strike into [mix]:
 * - Optional short biquad-filtered impact transient (3-15ms) simulating fingertip/nail/felt/water contact
 * - 2-4 damped harmonic or non-harmonic modal resonators with independent decay rates
 * - Optional organic pitch curve (startPitchRatio -> 1.0) for water droplets & elastic membrane bounce
 */
internal fun addModalStrike(
    mix: DoubleArray,
    startMs: Double,
    durationMs: Double,
    baseFreqHz: Double,
    partials: List<ModalPartial>,
    gain: Double,
    attackMs: Double,
    transientMs: Double = 0.0,
    transientCenterHz: Double = 1800.0,
    transientQ: Double = 1.1,
    transientGain: Double = 0.0,
    pitchStartRatio: Double = 1.0,
    pitchCurveRate: Double = 18.0,
    rng: Random
) {
    val startSample = ((ACOUSTIC_SAMPLE_RATE * startMs) / 1000.0).toInt().coerceAtLeast(0)
    val count = msToSamples(durationMs)
    val endSample = min(mix.size, startSample + count)
    if (startSample >= endSample) return

    val attackSamples = msToSamples(attackMs.coerceAtLeast(0.5))
    val transientSamples = if (transientMs > 0.0 && transientGain > 0.0) msToSamples(transientMs) else 0
    val transientFilter = if (transientSamples > 0) {
        BiquadFilter.bandPass(centerHz = transientCenterHz, q = transientQ)
    } else {
        null
    }

    val phases = DoubleArray(partials.size) { idx ->
        partials[idx].phaseOffsetRad
    }

    for (i in startSample until endSample) {
        val local = i - startSample
        val t = local.toDouble() / ACOUSTIC_SAMPLE_RATE

        // Smooth half-cosine attack ramp preserves crispness at 0.5-1.5ms without step click
        val attackEnv = if (local < attackSamples) {
            0.5 - 0.5 * cos(PI * local.toDouble() / attackSamples)
        } else {
            1.0
        }

        val pitchFactor = if (abs(pitchStartRatio - 1.0) > 1e-4) {
            1.0 + (pitchStartRatio - 1.0) * exp(-t * pitchCurveRate)
        } else {
            1.0
        }

        var modalSum = 0.0
        for (pIdx in partials.indices) {
            val partial = partials[pIdx]
            val instFreq = baseFreqHz * partial.ratio * pitchFactor
            phases[pIdx] += 2.0 * PI * instFreq / ACOUSTIC_SAMPLE_RATE
            val decayEnv = exp(-t * partial.decayRate)
            modalSum += sin(phases[pIdx]) * partial.amp * decayEnv
        }

        var transientSample = 0.0
        if (transientFilter != null && local < transientSamples) {
            val u = local.toDouble() / transientSamples
            val rawWhite = rng.nextDouble() * 2.0 - 1.0
            val burstEnv = sin(PI * u).coerceAtLeast(0.0).pow(1.4) * exp(-u * 2.6)
            transientSample = transientFilter.process(rawWhite) * burstEnv * transientGain
        }

        mix[i] += (modalSum * attackEnv + transientSample) * gain
    }
}

/**
 * Synthesizes silky, non-static filtered noise (pet rustle, damp glass wipe, warm air breath)
 * using cascaded 2nd-order biquad bandpass/lowpass filtering and a smooth bell envelope.
 */
internal fun addSilkyNoiseGesture(
    mix: DoubleArray,
    startMs: Double,
    durationMs: Double,
    centerHz: Double,
    q: Double,
    postLpfHz: Double,
    gain: Double,
    bellPower: Double = 1.6,
    rng: Random
) {
    val startSample = ((ACOUSTIC_SAMPLE_RATE * startMs) / 1000.0).toInt().coerceAtLeast(0)
    val count = msToSamples(durationMs)
    val endSample = min(mix.size, startSample + count)
    if (startSample >= endSample) return

    val bp = BiquadFilter.bandPass(centerHz = centerHz, q = q)
    val lp = BiquadFilter.lowPass(cutoffHz = postLpfHz, q = 0.707)

    // Pre-roll filter 16 samples on tiny noise so startup never pops
    repeat(16) {
        lp.process(bp.process((rng.nextDouble() * 2.0 - 1.0) * 0.01))
    }

    val total = (endSample - startSample).coerceAtLeast(1)
    for (i in startSample until endSample) {
        val local = i - startSample
        val u = local.toDouble() / total
        // Raised-cosine / smooth bell envelope (zero hard edges, velvety silk feel)
        val bell = sin(PI * u).coerceAtLeast(0.0).pow(bellPower)
        // Triangular-PDF noise (sum of 2 uniforms) has gentler peaks than raw uniform white noise
        val softNoise = (rng.nextDouble() - rng.nextDouble())
        val shaped = lp.process(bp.process(softNoise)) * bell
        mix[i] += shaped * gain
    }
}

/**
 * Applies a separate darkened early-reflection bus so dry transients remain crisp while
 * the wet reflection path adds subtle, non-metallic terrarium depth.
 */
internal fun applyTerrariumEarlyReflections(
    dry: DoubleArray,
    profile: EarlyReflectionProfile,
    quietEnvironment: Boolean
): DoubleArray {
    val extraSamples = msToSamples(profile.extraTailMs.toDouble())
    val out = DoubleArray(dry.size + extraSamples)
    val wetBus = DoubleArray(out.size)

    for (i in dry.indices) {
        out[i] = dry[i]
    }

    for (tapIdx in profile.tapDelaysMs.indices) {
        val delaySamples = msToSamples(profile.tapDelaysMs[tapIdx])
        val tapGain = profile.tapGains[tapIdx]
        for (i in dry.indices) {
            val dest = i + delaySamples
            if (dest < wetBus.size) {
                wetBus[dest] += dry[i] * tapGain
            }
        }
    }

    // Dedicated dark LPF strictly on the wet reflection bus (prevents tinny comb-filter ring)
    val wetCutoff = if (quietEnvironment) min(profile.wetLpfHz, 1450.0) else profile.wetLpfHz
    BiquadFilter.lowPass(cutoffHz = wetCutoff, q = 0.707).processInPlace(wetBus)

    val effectiveWet = if (quietEnvironment) profile.wetMix * 0.85 else profile.wetMix
    for (i in out.indices) {
        out[i] += wetBus[i] * effectiveWet
    }
    return out
}

/**
 * Final ear-safe mastering pipeline:
 * 1. DC offset removal
 * 2. Master 2nd-order LPF (automatically softened in Night / Lamp mode)
 * 3. Category RMS / peak loudness normalization + gentle tanh soft-limiter
 * 4. Adaptive fade-in (0.5-1.5ms for crisp foley, 3-25ms for soft cues) & 10-16ms fade-out
 * 5. +100ms trailing silence padding for Bluetooth / OS mixer tail safety
 */
internal fun finalizeAcousticBuffer(
    raw: DoubleArray,
    tier: AcousticLoudnessTier,
    masterLpfHz: Double,
    fadeInMs: Double,
    fadeOutMs: Double = 14.0,
    quietEnvironment: Boolean = false,
    extraGainScale: Double = 1.0
): ShortArray {
    if (raw.isEmpty()) return ShortArray(0)

    // 1. Sanitize non-finite samples & remove DC offset
    var sum = 0.0
    for (i in raw.indices) {
        val sample = raw[i]
        val safe = if (sample.isFinite()) sample else 0.0
        raw[i] = safe
        sum += safe
    }
    val mean = sum / raw.size
    for (i in raw.indices) {
        raw[i] -= mean
    }

    // 2. Ear-friendly master 2nd-order LPF (night / lamp mode softens highs gently without losing clarity)
    val effectiveLpfHz = if (quietEnvironment) {
        min(masterLpfHz * 0.80, 2250.0).coerceAtLeast(1100.0)
    } else {
        masterLpfHz.coerceIn(950.0, 4000.0)
    }
    BiquadFilter.lowPass(cutoffHz = effectiveLpfHz, q = 0.707).processInPlace(raw)

    // 3. Measure active RMS & Peak (ignoring trailing near-silence so short impacts normalize accurately)
    var peak = 0.0
    for (s in raw) {
        val a = abs(s)
        if (a > peak) peak = a
    }
    if (peak < 1e-7) {
        return ShortArray(raw.size + msToSamples(TRAILING_SILENCE_MS.toDouble()))
    }

    val rmsFloor = peak * 0.04
    var sqSum = 0.0
    var activeCount = 0
    for (s in raw) {
        if (abs(s) >= rmsFloor) {
            sqSum += s * s
            activeCount++
        }
    }
    val activeRms = if (activeCount > 0) sqrt(sqSum / activeCount) else peak * 0.3

    // Combine RMS targeting with peak ceiling so neither quiet transients nor dense chords clip
    val rmsGain = if (activeRms > 1e-6) tier.targetRms / activeRms else 1.0
    val peakCapGain = tier.maxPeak / peak
    val quietScale = if (quietEnvironment) 0.80 else 1.0 // ~ -2 dB warm softening in night / lamp mode
    val finalGain = min(rmsGain, peakCapGain) * quietScale * extraGainScale

    val fadeInSamples = msToSamples(fadeInMs.coerceIn(0.5, 30.0)).coerceAtMost(raw.size / 2)
    val fadeOutSamples = msToSamples(fadeOutMs.coerceIn(8.0, 40.0)).coerceAtMost(raw.size / 2)

    val silencePadSamples = msToSamples(TRAILING_SILENCE_MS.toDouble())
    val out = ShortArray(raw.size + silencePadSamples)

    for (i in raw.indices) {
        var v = raw[i] * finalGain

        // Smooth adaptive half-cosine fade-in & trailing fade-out (zero edge clicks)
        if (i < fadeInSamples) {
            val env = 0.5 - 0.5 * cos(PI * i.toDouble() / fadeInSamples)
            v *= env
        }
        val fromEnd = raw.size - 1 - i
        if (fromEnd < fadeOutSamples) {
            val env = 0.5 - 0.5 * cos(PI * fromEnd.toDouble() / fadeOutSamples)
            v *= env
        }

        // Gentle soft-clipper guarantees zero harsh digital clipping
        val limited = tanh(v * 1.15) / 1.15
        val clamped = limited.coerceIn(-0.96, 0.96)
        out[i] = (clamped * Short.MAX_VALUE).toInt().toShort()
    }
    // Trailing silence samples remain 0 (preventing Android / Bluetooth tail truncation)
    return out
}

/**
 * Helper to compute natural decay rate for a target T60-like perceptual tail in seconds.
 */
internal fun decayRateForSeconds(tailSec: Double): Double =
    (ln(1000.0) / tailSec.coerceAtLeast(0.03))
