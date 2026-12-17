package com.example.sensory

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import com.example.data.TimeOfDayPhase
import com.example.data.WeatherAmbience
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Tracks whether Lumi's own non-focus-requesting procedural ambient AudioTrack stream
 * is actively producing audio so [DeviceEnvironmentMonitor] never mistakes Lumi's own
 * weather/lamp soundscape for external music playback.
 */
internal object LumiAudioSessionRegistry {
    @Volatile
    var isAmbientStreamActive: Boolean = false

    @Volatile
    var isTactileStreamActive: Boolean = false

    val isAnyInternalStreamActive: Boolean
        get() = isAmbientStreamActive || isTactileStreamActive
}

data class AmbientSoundscapeTarget(
    val weatherAmbience: WeatherAmbience = WeatherAmbience.CLEAR,
    val liveWeatherCondition: LiveWeatherCondition? = null,
    val timePhase: TimeOfDayPhase = TimeOfDayPhase.DAY,
    val lampActive: Boolean = false,
    val fogDensity: Float = 0f,
    val masterVolume: Float = SensoryFeedbackEngine.DEFAULT_SOUND_VOLUME,
    val enabled: Boolean = false
)

internal data class AmbientSceneParams(
    val baseGain: Float,
    val cutoffHz: Float,
    val breezeLfoDepth: Float,
    val dropletRatePerSec: Float,
    val lampWarmth: Float,
    val summerShimmer: Float,
    val stormRumble: Float
)

/**
 * Pure-Kotlin, allocation-free 24 kHz stereo DSP synthesizer generating Lumi's quiet ASMR
 * weather, circadian air, lamp warmth, and condensation-filtered glass soundscapes.
 */
internal class TerrariumAmbientSynthesizer(
    val sampleRate: Int = DEFAULT_SAMPLE_RATE
) {
    private val invSampleRate = 1f / sampleRate.toFloat()
    private val twoPi = (2.0 * PI).toFloat()

    // Independent deterministic stereo PRNGs
    private var rngL: Int = 0x13579BDF
    private var rngR: Int = 0x2468ACE1

    // Independent Paul-Kellet pink noise filter banks (L & R)
    private var b0L = 0f; private var b1L = 0f; private var b2L = 0f
    private var b3L = 0f; private var b4L = 0f; private var b5L = 0f; private var b6L = 0f
    private var b0R = 0f; private var b1R = 0f; private var b2R = 0f
    private var b3R = 0f; private var b4R = 0f; private var b5R = 0f; private var b6R = 0f

    // 2-pole low-pass + gentle DC-blocking high-pass states (L & R)
    private var lp1L = 0f; private var lp2L = 0f
    private var lp1R = 0f; private var lp2R = 0f
    private var hpPrevL = 0f; private var hpOutL = 0f
    private var hpPrevR = 0f; private var hpOutR = 0f
    private val hpAlpha = (1f / (2f * PI.toFloat() * 42f)) / ((1f / (2f * PI.toFloat() * 42f)) + invSampleRate)

    // Distant storm low-pass states
    private var stormLpL = 0f
    private var stormLpR = 0f
    private val stormLpAlpha = invSampleRate / ((1f / (2f * PI.toFloat() * 90f)) + invSampleRate)
    private var stormSwellPhase = 0f

    // Smoothed DSP parameters (zero clicks/zipper noise across state changes)
    private var initializedParams = false
    private var smoothGain = 0f
    private var smoothCutoffHz = 480f
    private var smoothBreezeDepth = 0.10f
    private var smoothDropletRate = 0f
    private var smoothLampWarmth = 0f
    private var smoothSummerShimmer = 0f
    private var smoothStormRumble = 0f
    private var smoothMasterScale = 0f
    var envelopeGain: Float = 0f
        private set

    private val paramAlpha = 1f - exp(-invSampleRate / 0.35f)
    private val envAlphaIn = 1f - exp(-invSampleRate / 1.20f)
    private val envAlphaOut = 1f - exp(-invSampleRate / 0.15f)

    // Slow modulation phases
    private var breezePhase = 0f
    private var lampGlowPhase = 0f
    private var lampBreathPhase = 0f
    private var shimmerCarrierPhase = 0f
    private var shimmerCyclePhase = 0f

    // Preallocated 4-voice droplet pool (zero heap allocations during rendering)
    private val dropActive = BooleanArray(MAX_DROPLETS)
    private val dropPhase = FloatArray(MAX_DROPLETS)
    private val dropFreq = FloatArray(MAX_DROPLETS)
    private val dropEnv = FloatArray(MAX_DROPLETS)
    private val dropDecay = FloatArray(MAX_DROPLETS)
    private val dropPanL = FloatArray(MAX_DROPLETS)
    private val dropPanR = FloatArray(MAX_DROPLETS)

    // Preallocated 2-voice warm hearth micro-pop pool
    private val emberActive = BooleanArray(MAX_EMBERS)
    private val emberPhase = FloatArray(MAX_EMBERS)
    private val emberFreq = FloatArray(MAX_EMBERS)
    private val emberEnv = FloatArray(MAX_EMBERS)
    private val emberDecay = FloatArray(MAX_EMBERS)
    private val emberPanL = FloatArray(MAX_EMBERS)
    private val emberPanR = FloatArray(MAX_EMBERS)

    private fun nextUniformL(): Float {
        var x = rngL
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        if (x == 0) x = 0x13579BDF
        rngL = x
        return (x ushr 8) * (2f / 16777215f) - 1f
    }

    private fun nextUniformR(): Float {
        var x = rngR
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        if (x == 0) x = 0x2468ACE1
        rngR = x
        return (x ushr 8) * (2f / 16777215f) - 1f
    }

    private fun nextPinkL(white: Float): Float {
        b0L = 0.99886f * b0L + white * 0.0555179f
        b1L = 0.99332f * b1L + white * 0.0750759f
        b2L = 0.96900f * b2L + white * 0.1538520f
        b3L = 0.86650f * b3L + white * 0.3104856f
        b4L = 0.55000f * b4L + white * 0.5329522f
        b5L = -0.7616f * b5L - white * 0.0168980f
        val pink = (b0L + b1L + b2L + b3L + b4L + b5L + b6L + white * 0.5362f) * 0.11f
        b6L = white * 0.115926f
        return pink
    }

    private fun nextPinkR(white: Float): Float {
        b0R = 0.99886f * b0R + white * 0.0555179f
        b1R = 0.99332f * b1R + white * 0.0750759f
        b2R = 0.96900f * b2R + white * 0.1538520f
        b3R = 0.86650f * b3R + white * 0.3104856f
        b4R = 0.55000f * b4R + white * 0.5329522f
        b5R = -0.7616f * b5R - white * 0.0168980f
        val pink = (b0R + b1R + b2R + b3R + b4R + b5R + b6R + white * 0.5362f) * 0.11f
        b6R = white * 0.115926f
        return pink
    }

    fun resetFadeState() {
        envelopeGain = 0f
        initializedParams = false
    }

    /**
     * Renders [frameCount] interleaved stereo PCM16 frames into [outInterleavedPcm].
     * Returns current [envelopeGain] after the chunk.
     */
    fun renderStereoFrameBuffer(
        outInterleavedPcm: ShortArray,
        frameCount: Int,
        target: AmbientSoundscapeTarget
    ): Float {
        val scene = resolveSceneParams(target)
        val masterGain = if (target.enabled) {
            SensoryFeedbackEngine.computePerceptualVolumeGain(target.masterVolume)
        } else {
            0f
        }
        val targetEnv = if (target.enabled && masterGain > 0f) 1f else 0f

        if (!initializedParams) {
            initializedParams = true
            smoothGain = scene.baseGain
            smoothCutoffHz = scene.cutoffHz
            smoothBreezeDepth = scene.breezeLfoDepth
            smoothDropletRate = scene.dropletRatePerSec
            smoothLampWarmth = scene.lampWarmth
            smoothSummerShimmer = scene.summerShimmer
            smoothStormRumble = scene.stormRumble
            smoothMasterScale = masterGain
        }

        val fogCutScale = 1f - target.fogDensity.coerceIn(0f, 1f) * 0.25f

        for (i in 0 until frameCount) {
            // Smooth all parameters
            smoothGain += (scene.baseGain - smoothGain) * paramAlpha
            smoothCutoffHz += (scene.cutoffHz - smoothCutoffHz) * paramAlpha
            smoothBreezeDepth += (scene.breezeLfoDepth - smoothBreezeDepth) * paramAlpha
            smoothDropletRate += (scene.dropletRatePerSec - smoothDropletRate) * paramAlpha
            smoothLampWarmth += (scene.lampWarmth - smoothLampWarmth) * paramAlpha
            smoothSummerShimmer += (scene.summerShimmer - smoothSummerShimmer) * paramAlpha
            smoothStormRumble += (scene.stormRumble - smoothStormRumble) * paramAlpha
            if (target.enabled && masterGain > 0f) {
                smoothMasterScale += (masterGain - smoothMasterScale) * paramAlpha
            }

            val envAlpha = if (targetEnv > envelopeGain) envAlphaIn else envAlphaOut
            envelopeGain += (targetEnv - envelopeGain) * envAlpha
            if (targetEnv == 0f && envelopeGain < 0.0002f) {
                envelopeGain = 0f
            }

            // Advance slow LFOs
            breezePhase += twoPi * 0.11f * invSampleRate
            if (breezePhase >= twoPi) breezePhase -= twoPi

            val lfoL = sin(breezePhase)
            val lfoR = sin(breezePhase + 1.15f)
            val swayL = 1f + smoothBreezeDepth * lfoL
            val swayR = 1f + smoothBreezeDepth * lfoR
            val modCutoff = (smoothCutoffHz * (1f + smoothBreezeDepth * 0.25f * lfoL))
                .coerceIn(140f, sampleRate * 0.42f)

            val rc = 1f / (twoPi * modCutoff)
            val lpAlpha = invSampleRate / (rc + invSampleRate)

            // 1. Decorrelated stereo pink noise bed through warm 2-pole low-pass + DC blocker
            val whiteL = nextUniformL()
            val whiteR = nextUniformR()
            val pinkL = nextPinkL(whiteL)
            val pinkR = nextPinkR(whiteR)

            lp1L += lpAlpha * (pinkL - lp1L)
            lp2L += lpAlpha * (lp1L - lp2L)
            lp1R += lpAlpha * (pinkR - lp1R)
            lp2R += lpAlpha * (lp1R - lp2R)

            val dcL = hpAlpha * (hpOutL + lp2L - hpPrevL)
            hpPrevL = lp2L
            hpOutL = dcL

            val dcR = hpAlpha * (hpOutR + lp2R - hpPrevR)
            hpPrevR = lp2R
            hpOutR = dcR

            var sampleL = dcL * smoothGain * swayL * 2.1f
            var sampleR = dcR * smoothGain * swayR * 2.1f

            // 2. Distant storm low rumble swell
            if (smoothStormRumble > 0.001f) {
                stormSwellPhase += twoPi * 0.07f * invSampleRate
                if (stormSwellPhase >= twoPi) stormSwellPhase -= twoPi
                val rumbleEnv = 0.55f + 0.45f * sin(stormSwellPhase)
                stormLpL += stormLpAlpha * (pinkL - stormLpL)
                stormLpR += stormLpAlpha * (pinkR - stormLpR)
                val rumbleGain = smoothStormRumble * rumbleEnv * 1.35f
                sampleL += stormLpL * rumbleGain
                sampleR += stormLpR * rumbleGain
            }

            // 3. Glass raindrop plinks
            if (smoothDropletRate > 0.02f) {
                val uProb = (nextUniformL() + 1f) * 0.5f
                if (uProb < smoothDropletRate * invSampleRate) {
                    spawnDroplet(fogCutScale)
                }
            }
            var dropL = 0f
            var dropR = 0f
            for (v in 0 until MAX_DROPLETS) {
                if (!dropActive[v]) continue
                val env = dropEnv[v]
                if (env < 0.001f) {
                    dropActive[v] = false
                    continue
                }
                val ph = dropPhase[v] + twoPi * dropFreq[v] * invSampleRate
                dropPhase[v] = if (ph >= twoPi) ph - twoPi else ph
                val tone = sin(dropPhase[v]) * env
                dropL += tone * dropPanL[v]
                dropR += tone * dropPanR[v]
                dropEnv[v] = env * dropDecay[v]
            }
            sampleL += dropL * fogCutScale
            sampleR += dropR * fogCutScale

            // 4. Lamp warmth (gentle low harmonic glow + subtle hearth micro-pop)
            if (smoothLampWarmth > 0.001f) {
                lampGlowPhase += twoPi * 110f * invSampleRate
                if (lampGlowPhase >= twoPi) lampGlowPhase -= twoPi
                lampBreathPhase += twoPi * 0.17f * invSampleRate
                if (lampBreathPhase >= twoPi) lampBreathPhase -= twoPi
                val breath = 0.72f + 0.28f * sin(lampBreathPhase)
                val warmTone = (sin(lampGlowPhase) + 0.42f * sin(lampGlowPhase * 1.5f)) *
                    smoothLampWarmth * breath * 0.11f
                sampleL += warmTone
                sampleR += warmTone

                val uEmber = (nextUniformR() + 1f) * 0.5f
                if (uEmber < (0.65f * (smoothLampWarmth / 0.11f).coerceIn(0f, 1.2f)) * invSampleRate) {
                    spawnEmber()
                }
            }
            var emberL = 0f
            var emberR = 0f
            for (v in 0 until MAX_EMBERS) {
                if (!emberActive[v]) continue
                val env = emberEnv[v]
                if (env < 0.001f) {
                    emberActive[v] = false
                    continue
                }
                val ph = emberPhase[v] + twoPi * emberFreq[v] * invSampleRate
                emberPhase[v] = if (ph >= twoPi) ph - twoPi else ph
                val pop = sin(emberPhase[v]) * env
                emberL += pop * emberPanL[v]
                emberR += pop * emberPanR[v]
                emberEnv[v] = env * emberDecay[v]
            }
            sampleL += emberL
            sampleR += emberR

            // 5. Summer night firefly shimmer
            if (smoothSummerShimmer > 0.0005f) {
                shimmerCarrierPhase += twoPi * 3600f * invSampleRate
                if (shimmerCarrierPhase >= twoPi) shimmerCarrierPhase -= twoPi
                shimmerCyclePhase += twoPi * 0.34f * invSampleRate
                if (shimmerCyclePhase >= twoPi) shimmerCyclePhase -= twoPi
                val gateRaw = sin(shimmerCyclePhase)
                val gate = if (gateRaw > 0.25f) ((gateRaw - 0.25f) / 0.75f) else 0f
                val am = 0.5f + 0.5f * sin(shimmerCyclePhase * 16f)
                val shimmerSig = sin(shimmerCarrierPhase) * smoothSummerShimmer * gate * am
                sampleL += shimmerSig * 0.80f
                sampleR += shimmerSig * 1.15f
            }

            // Master volume & smooth envelope + gentle soft clip ceiling
            val totalScale = envelopeGain * smoothMasterScale
            val outL = tanh((sampleL * totalScale).coerceIn(-2.5f, 2.5f) * 1.0f).coerceIn(-0.98f, 0.98f)
            val outR = tanh((sampleR * totalScale).coerceIn(-2.5f, 2.5f) * 1.0f).coerceIn(-0.98f, 0.98f)

            val baseIdx = i shl 1
            outInterleavedPcm[baseIdx] = (outL * 32767f).toInt().coerceIn(-32767, 32767).toShort()
            outInterleavedPcm[baseIdx + 1] = (outR * 32767f).toInt().coerceIn(-32767, 32767).toShort()
        }

        return envelopeGain
    }

    private fun spawnDroplet(fogCutScale: Float) {
        for (v in 0 until MAX_DROPLETS) {
            if (!dropActive[v]) {
                val uFreq = (nextUniformL() + 1f) * 0.5f
                val uPan = (nextUniformR() + 1f) * 0.5f
                val uDur = (nextUniformL() + 1f) * 0.5f
                val freq = 1350f + uFreq * 1300f * (0.75f + 0.25f * fogCutScale)
                val tauSec = 0.024f + uDur * 0.032f
                val pan = 0.18f + uPan * 0.64f
                val gain = (0.026f + uDur * 0.022f) * (0.65f + 0.35f * fogCutScale)

                dropActive[v] = true
                dropPhase[v] = 0f
                dropFreq[v] = freq
                dropEnv[v] = gain
                dropDecay[v] = exp(-invSampleRate / tauSec)
                dropPanL[v] = sqrt(1f - pan)
                dropPanR[v] = sqrt(pan)
                return
            }
        }
    }

    private fun spawnEmber() {
        for (v in 0 until MAX_EMBERS) {
            if (!emberActive[v]) {
                val uFreq = (nextUniformR() + 1f) * 0.5f
                val uPan = (nextUniformL() + 1f) * 0.5f
                val freq = 240f + uFreq * 180f
                val pan = 0.25f + uPan * 0.50f

                emberActive[v] = true
                emberPhase[v] = 0f
                emberFreq[v] = freq
                emberEnv[v] = 0.022f
                emberDecay[v] = exp(-invSampleRate / 0.008f)
                emberPanL[v] = sqrt(1f - pan)
                emberPanR[v] = sqrt(pan)
                return
            }
        }
    }

    companion object {
        const val DEFAULT_SAMPLE_RATE = 24_000
        private const val MAX_DROPLETS = 4
        private const val MAX_EMBERS = 2

        internal fun resolveSceneParams(target: AmbientSoundscapeTarget): AmbientSceneParams {
            val isRain = target.liveWeatherCondition == LiveWeatherCondition.RAIN ||
                target.liveWeatherCondition == LiveWeatherCondition.STORM ||
                target.weatherAmbience == WeatherAmbience.GENTLE_RAIN
            val isStorm = target.liveWeatherCondition == LiveWeatherCondition.STORM
            val isSnow = target.liveWeatherCondition == LiveWeatherCondition.SNOW ||
                target.weatherAmbience == WeatherAmbience.WINTER_SNOW

            var baseGain: Float
            var cutoffHz: Float
            var breezeDepth: Float
            var dropletRate = 0f
            var summerShimmer = 0f
            var stormRumble = 0f

            when {
                isRain -> {
                    baseGain = 0.24f
                    cutoffHz = if (isStorm) 1080f else 980f
                    breezeDepth = 0.16f
                    dropletRate = if (isStorm) 7.5f else 5.5f
                    stormRumble = if (isStorm) 0.18f else 0f
                }
                isSnow -> {
                    baseGain = 0.14f
                    cutoffHz = 360f
                    breezeDepth = 0.08f
                }
                target.weatherAmbience == WeatherAmbience.SAKURA -> {
                    baseGain = 0.16f
                    cutoffHz = 620f
                    breezeDepth = 0.28f
                }
                target.weatherAmbience == WeatherAmbience.FIREFLY_BREEZE -> {
                    baseGain = 0.16f
                    cutoffHz = 560f
                    breezeDepth = 0.20f
                    if (target.timePhase == TimeOfDayPhase.DUSK || target.timePhase == TimeOfDayPhase.NIGHT) {
                        summerShimmer = 0.008f
                    }
                }
                target.weatherAmbience == WeatherAmbience.AUTUMN_LEAVES -> {
                    baseGain = 0.17f
                    cutoffHz = 720f
                    breezeDepth = 0.34f
                }
                else -> {
                    when (target.timePhase) {
                        TimeOfDayPhase.MORNING -> {
                            baseGain = 0.12f
                            cutoffHz = 640f
                            breezeDepth = 0.14f
                        }
                        TimeOfDayPhase.DAY -> {
                            baseGain = 0.08f
                            cutoffHz = 480f
                            breezeDepth = 0.10f
                        }
                        TimeOfDayPhase.DUSK -> {
                            baseGain = 0.11f
                            cutoffHz = 420f
                            breezeDepth = 0.12f
                        }
                        TimeOfDayPhase.NIGHT -> {
                            baseGain = 0.10f
                            cutoffHz = 280f
                            breezeDepth = 0.08f
                        }
                    }
                }
            }

            var lampWarmth = 0f
            if (target.lampActive) {
                baseGain *= 0.80f
                cutoffHz *= 0.84f
                lampWarmth = 0.11f
            } else if (target.timePhase == TimeOfDayPhase.NIGHT) {
                baseGain *= 0.78f
                cutoffHz *= 0.85f
            }

            // Condensation fog softens outside air & rain high frequencies; wiping clears them
            val fog = target.fogDensity.coerceIn(0f, 1f)
            cutoffHz *= (1.0f - fog * 0.34f)

            return AmbientSceneParams(
                baseGain = baseGain.coerceIn(0.03f, 0.30f),
                cutoffHz = cutoffHz.coerceIn(140f, 2_200f),
                breezeLfoDepth = breezeDepth.coerceIn(0f, 0.45f),
                dropletRatePerSec = dropletRate,
                lampWarmth = lampWarmth,
                summerShimmer = summerShimmer,
                stormRumble = stormRumble
            )
        }
    }
}

/**
 * Lifecycle-aware streaming [AudioTrack] host for [TerrariumAmbientSynthesizer].
 * Requests zero AudioFocus, pauses with smooth fade-out when disabled/backgrounded/listening,
 * and consumes zero CPU when idle.
 */
internal class TerrariumAmbientSoundscape {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val stateLock = Any()

    @Volatile
    private var currentTarget = AmbientSoundscapeTarget()

    @Volatile
    private var released = false

    private var streamJob: Job? = null

    fun updateTarget(nextTarget: AmbientSoundscapeTarget) {
        synchronized(stateLock) {
            if (released) return
            currentTarget = nextTarget
            val wantsAudio = nextTarget.enabled &&
                SensoryFeedbackEngine.computePerceptualVolumeGain(nextTarget.masterVolume) > 0f
            if (wantsAudio && (streamJob == null || streamJob?.isActive != true)) {
                startStreamingLocked()
            }
        }
    }

    fun release() {
        val jobToCancel: Job?
        synchronized(stateLock) {
            released = true
            currentTarget = currentTarget.copy(enabled = false)
            jobToCancel = streamJob
            streamJob = null
        }
        LumiAudioSessionRegistry.isAmbientStreamActive = false
        jobToCancel?.cancel()
        scope.cancel()
    }

    private fun startStreamingLocked() {
        streamJob = scope.launch {
            val synthesizer = TerrariumAmbientSynthesizer(TerrariumAmbientSynthesizer.DEFAULT_SAMPLE_RATE)
            val pcmBuffer = ShortArray(FRAME_CHUNK * 2)
            var track: AudioTrack? = null
            var fadeOutFrames = 0

            try {
                val created = createAudioTrack() ?: return@launch
                track = created
                runCatching { created.play() }.onFailure { err ->
                    Log.w(TAG, "AudioTrack.play failed", err)
                    return@launch
                }
                LumiAudioSessionRegistry.isAmbientStreamActive = true

                while (isActive && !released) {
                    val snapshot = currentTarget
                    val wantsAudio = snapshot.enabled &&
                        SensoryFeedbackEngine.computePerceptualVolumeGain(snapshot.masterVolume) > 0f

                    val envAfter = synthesizer.renderStereoFrameBuffer(
                        outInterleavedPcm = pcmBuffer,
                        frameCount = FRAME_CHUNK,
                        target = snapshot
                    )

                    val written = runCatching {
                        created.write(pcmBuffer, 0, pcmBuffer.size)
                    }.getOrElse { err ->
                        Log.w(TAG, "AudioTrack.write failed", err)
                        -1
                    }
                    if (written < 0) break

                    if (!wantsAudio) {
                        fadeOutFrames += FRAME_CHUNK
                        if (envAfter < 0.0005f || fadeOutFrames >= MAX_FADE_OUT_FRAMES) {
                            pcmBuffer.fill(0)
                            runCatching { created.write(pcmBuffer, 0, pcmBuffer.size) }
                            break
                        }
                    } else {
                        fadeOutFrames = 0
                    }
                }
            } finally {
                LumiAudioSessionRegistry.isAmbientStreamActive = false
                if (track != null) {
                    runCatching {
                        track.pause()
                        track.flush()
                        track.release()
                    }
                }
                synchronized(stateLock) {
                    val snapshot = currentTarget
                    val stillWantsAudio = !released &&
                        snapshot.enabled &&
                        SensoryFeedbackEngine.computePerceptualVolumeGain(snapshot.masterVolume) > 0f
                    streamJob = null
                    if (stillWantsAudio) {
                        startStreamingLocked()
                    }
                }
            }
        }
    }

    private fun createAudioTrack(): AudioTrack? {
        return runCatching {
            val sr = TerrariumAmbientSynthesizer.DEFAULT_SAMPLE_RATE
            val minBuf = AudioTrack.getMinBufferSize(
                sr,
                AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(FRAME_CHUNK * 4)
            val bufferBytes = maxOf(minBuf, FRAME_CHUNK * 4 * 4)

            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sr)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(bufferBytes)
                .build()
        }.onFailure { err ->
            Log.w(TAG, "Failed to build ambient AudioTrack", err)
        }.getOrNull()
    }

    companion object {
        private const val TAG = "TerrariumAmbientSound"
        private const val FRAME_CHUNK = 1024 // ~42.7ms @ 24kHz
        private const val MAX_FADE_OUT_FRAMES = 40 * FRAME_CHUNK // ~1.7s safety cap
    }
}
