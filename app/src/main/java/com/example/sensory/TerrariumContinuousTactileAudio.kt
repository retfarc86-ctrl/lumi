package com.example.sensory

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import kotlin.math.PI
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

enum class TactileSurfaceMode {
    GLASS_LIGHT_TRAIL,
    FOG_WIPE,
    BODY_PET,
    BODY_STRETCH
}

internal data class ContinuousTactileInput(
    val mode: TactileSurfaceMode = TactileSurfaceMode.GLASS_LIGHT_TRAIL,
    val normX: Float = 0.5f,
    val speedNorm: Float = 0f,
    val intensity: Float = 0.5f,
    val tension: Float = 0f,
    val active: Boolean = false,
    val masterVolume: Float = SensoryFeedbackEngine.DEFAULT_SOUND_VOLUME,
    val quietEnvironment: Boolean = false,
    val enabled: Boolean = false,
    val updateSeq: Long = 0L
)

/**
 * Pure-Kotlin, zero-allocation 24 kHz stereo continuous tactile DSP synthesizer.
 *
 * Generates seamless finger-glide soundscapes ("スーッ……" on glass/mist and warm velvety
 * dewy-jelly purr/stretch textures on Lumi) modulated continuously by pointer velocity,
 * stereo horizontal position, surface mode, and stretch tension — completely free of
 * periodic sample re-triggering or click artifacts.
 */
internal class TerrariumContinuousTactileSynthesizer(
    val sampleRate: Int = DEFAULT_SAMPLE_RATE
) {
    private val invSampleRate = 1f / sampleRate.toFloat()
    private val twoPi = (2.0 * PI).toFloat()

    // Decorrelated stereo Xorshift32 PRNGs
    private var rngL: Int = 0x1F2E3D4C
    private var rngR: Int = 0x5A6B7C8D

    // Decorrelated stereo Paul-Kellet pink noise filter banks
    private var b0L = 0f; private var b1L = 0f; private var b2L = 0f
    private var b3L = 0f; private var b4L = 0f; private var b5L = 0f; private var b6L = 0f
    private var b0R = 0f; private var b1R = 0f; private var b2R = 0f
    private var b3R = 0f; private var b4R = 0f; private var b5R = 0f; private var b6R = 0f

    // Warm sub-mist low-pass states (L & R)
    private var mistLpL = 0f
    private var mistLpR = 0f
    private val mistLpAlpha = invSampleRate / ((1f / (2f * PI.toFloat() * 330f)) + invSampleRate)

    // Dual staggered Chamberlin SVF states (A = silky core bandpass, B = soft upper air sheen)
    private var svfALpL = 0f; private var svfABpL = 0f
    private var svfALpR = 0f; private var svfABpR = 0f
    private var svfBLpL = 0f; private var svfBBpL = 0f
    private var svfBLpR = 0f; private var svfBBpR = 0f

    // Gentle high-frequency ceiling LP (3150 Hz) + clean speaker DC/rumble HPF (170 Hz)
    private var ceilLpL = 0f
    private var ceilLpR = 0f
    private val ceilLpAlpha = invSampleRate / ((1f / (2f * PI.toFloat() * 3150f)) + invSampleRate)
    private var hpPrevL = 0f; private var hpOutL = 0f
    private var hpPrevR = 0f; private var hpOutR = 0f
    private val hpAlpha = (1f / (2f * PI.toFloat() * 170f)) / ((1f / (2f * PI.toFloat() * 170f)) + invSampleRate)

    // Smoothed modulation & mode crossfade state
    private var initializedParams = false
    private var smoothSpeed = 0f
    private var smoothIntensity = 0f
    private var smoothTension = 0f
    private var smoothPan = 0.5f
    private var smoothMasterScale = 0f

    private var wGlass = 1f
    private var wFog = 0f
    private var wPet = 0f
    private var wStretch = 0f

    var envelopeGain: Float = 0f
        private set

    // Stationary-finger timeout tracking
    private var lastSeenSeq: Long = Long.MIN_VALUE
    private var samplesSinceUpdate: Int = 0
    private val stationaryHoldSamples: Int = (0.120f * sampleRate).toInt().coerceAtLeast(1)

    // Smoothing filter coefficients
    private val speedAttackAlpha = 1f - exp(-invSampleRate / 0.045f)
    private val speedReleaseAlpha = 1f - exp(-invSampleRate / 0.095f)
    private val panAlpha = 1f - exp(-invSampleRate / 0.025f)
    private val modeAlpha = 1f - exp(-invSampleRate / 0.065f)
    private val paramAlpha = 1f - exp(-invSampleRate / 0.035f)
    private val envAlphaIn = 1f - exp(-invSampleRate / 0.038f)
    private val envAlphaOut = 1f - exp(-invSampleRate / 0.058f)

    // Subtle tonal phases
    private var glassHarmPhase1 = 0f
    private var glassHarmPhase2 = 0f
    private var petPurrPhase1 = 0f
    private var petPurrPhase2 = 0f
    private var petModPhase = 0f
    private var stretchResPhase = 0f

    private fun nextUniformL(): Float {
        var x = rngL
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        if (x == 0) x = 0x1F2E3D4C
        rngL = x
        return (x ushr 8) * (2f / 16777215f) - 1f
    }

    private fun nextUniformR(): Float {
        var x = rngR
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        if (x == 0) x = 0x5A6B7C8D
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
        smoothSpeed = 0f
        smoothIntensity = 0f
        smoothTension = 0f
        initializedParams = false
        lastSeenSeq = Long.MIN_VALUE
        samplesSinceUpdate = 0
    }

    /**
     * Renders [frameCount] interleaved stereo PCM16 frames into [outInterleavedPcm].
     * Returns current [envelopeGain] after rendering the block.
     */
    fun renderStereoFrameBuffer(
        outInterleavedPcm: ShortArray,
        frameCount: Int,
        input: ContinuousTactileInput
    ): Float {
        if (input.updateSeq != lastSeenSeq) {
            lastSeenSeq = input.updateSeq
            samplesSinceUpdate = 0
        }

        val masterScale = if (input.enabled) {
            SensoryFeedbackEngine.computeEffectiveStreamVolume(
                userVolume = input.masterVolume,
                baseGain = BASE_OUTPUT_HEADROOM,
                quietEnvironment = input.quietEnvironment
            )
        } else {
            0f
        }

        val clampedNormX = input.normX.coerceIn(0f, 1f)
        val clampedIntensity = input.intensity.coerceIn(0f, 1f)
        val clampedTension = input.tension.coerceIn(0f, 1f)
        val rawSpeed = if (input.active && input.enabled) input.speedNorm.coerceIn(0f, 1f) else 0f

        val targetGlass = if (input.mode == TactileSurfaceMode.GLASS_LIGHT_TRAIL) 1f else 0f
        val targetFog = if (input.mode == TactileSurfaceMode.FOG_WIPE) 1f else 0f
        val targetPet = if (input.mode == TactileSurfaceMode.BODY_PET) 1f else 0f
        val targetStretch = if (input.mode == TactileSurfaceMode.BODY_STRETCH) 1f else 0f

        if (!initializedParams) {
            initializedParams = true
            smoothPan = clampedNormX
            smoothMasterScale = masterScale
            wGlass = targetGlass
            wFog = targetFog
            wPet = targetPet
            wStretch = targetStretch
        } else if (envelopeGain <= 0.0005f && input.active) {
            wGlass = targetGlass
            wFog = targetFog
            wPet = targetPet
            wStretch = targetStretch
            smoothPan = clampedNormX
            if (masterScale > 0f) {
                smoothMasterScale = masterScale
            }
        }

        for (i in 0 until frameCount) {
            samplesSinceUpdate++

            val timedOutStationary = samplesSinceUpdate > stationaryHoldSamples
            val effectiveTargetSpeed = if (input.active && input.enabled && !timedOutStationary) {
                rawSpeed
            } else {
                0f
            }

            val spdAlpha = if (effectiveTargetSpeed > smoothSpeed) speedAttackAlpha else speedReleaseAlpha
            smoothSpeed += (effectiveTargetSpeed - smoothSpeed) * spdAlpha
            if (effectiveTargetSpeed < 0.0005f && smoothSpeed < 0.0005f) {
                smoothSpeed = 0f
            }

            val hasMotion = effectiveTargetSpeed > 0.002f
            val targetEnv = if (input.enabled && input.active && masterScale > 0f && !timedOutStationary && hasMotion) {
                1f
            } else {
                0f
            }
            val envAlpha = if (targetEnv > envelopeGain) envAlphaIn else envAlphaOut
            envelopeGain += (targetEnv - envelopeGain) * envAlpha
            if (targetEnv == 0f && envelopeGain < 0.0002f) {
                envelopeGain = 0f
            }

            smoothIntensity += (clampedIntensity - smoothIntensity) * paramAlpha
            smoothTension += (clampedTension - smoothTension) * paramAlpha
            smoothPan += (clampedNormX - smoothPan) * panAlpha
            if (masterScale > 0f) {
                smoothMasterScale += (masterScale - smoothMasterScale) * paramAlpha
            }

            wGlass += (targetGlass - wGlass) * modeAlpha
            wFog += (targetFog - wFog) * modeAlpha
            wPet += (targetPet - wPet) * modeAlpha
            wStretch += (targetStretch - wStretch) * modeAlpha

            if (envelopeGain <= 0f && smoothSpeed <= 0f) {
                val baseIdx = i shl 1
                outInterleavedPcm[baseIdx] = 0
                outInterleavedPcm[baseIdx + 1] = 0
                continue
            }

            val clampedSpeed = smoothSpeed.coerceIn(0f, 1f)
            val speedCurve = 0.55f * sqrt(clampedSpeed) + 0.45f * clampedSpeed
            val speedGain = speedCurve * (0.55f + 0.45f * smoothIntensity)

            // Surface-specific center frequencies & Q damping (purely velocity/tension modulated)
            val glassFreqA = 560f + speedCurve * 1160f
            val fogFreqA = 430f + speedCurve * 990f
            val petFreqA = 340f + speedCurve * 480f
            val stretchFreqA = 390f + speedCurve * 560f + smoothTension * 190f

            val baseCutoffA = wGlass * glassFreqA + wFog * fogFreqA + wPet * petFreqA + wStretch * stretchFreqA
            val cutoffA = baseCutoffA.coerceIn(240f, 1850f)
            val cutoffB = (cutoffA * 1.72f).coerceIn(320f, 2900f)

            val qInvA = (wGlass * 0.72f + wFog * 0.80f + wPet * 0.92f + wStretch * 0.68f).coerceIn(0.55f, 1.05f)
            val qInvB = (qInvA * 1.08f).coerceIn(0.60f, 1.15f)
            val fA = (2f * sin(PI.toFloat() * cutoffA * invSampleRate)).coerceIn(0.02f, 0.56f)
            val fB = (2f * sin(PI.toFloat() * cutoffB * invSampleRate)).coerceIn(0.03f, 0.78f)

            // 1. Decorrelated stereo pink noise
            val pinkL = nextPinkL(nextUniformL())
            val pinkR = nextPinkR(nextUniformR())

            // Warm low-pass velvet/mist bed (strongest in FOG_WIPE & BODY_PET)
            mistLpL += mistLpAlpha * (pinkL - mistLpL)
            mistLpR += mistLpAlpha * (pinkR - mistLpR)

            // 2. Chamberlin SVF Bandpass A (primary silky body)
            val hpAL = pinkL - svfALpL - qInvA * svfABpL
            svfABpL += fA * hpAL
            svfALpL += fA * svfABpL

            val hpAR = pinkR - svfALpR - qInvA * svfABpR
            svfABpR += fA * hpAR
            svfALpR += fA * svfABpR

            // 3. Chamberlin SVF Bandpass B (velocity-scaled air sheen, muted on BODY_PET for velvet warmth)
            val hpBL = pinkL - svfBLpL - qInvB * svfBBpL
            svfBBpL += fB * hpBL
            svfBLpL += fB * svfBBpL

            val hpBR = pinkR - svfBLpR - qInvB * svfBBpR
            svfBBpR += fB * hpBR
            svfBLpR += fB * svfBBpR

            val airWeight = (wGlass * 0.40f + wFog * 0.26f + wPet * 0.06f + wStretch * 0.16f) * (0.55f + 0.45f * speedCurve)
            val mistWeight = (wGlass * 0.10f + wFog * 0.36f + wPet * 0.44f + wStretch * 0.24f)

            var rawL = svfABpL * 0.88f + svfBBpL * airWeight + mistLpL * mistWeight
            var rawR = svfABpR * 0.88f + svfBBpR * airWeight + mistLpR * mistWeight

            // 4. Gentle high-frequency ceiling rolloff + clean phone-speaker HPF
            ceilLpL += ceilLpAlpha * (rawL - ceilLpL)
            ceilLpR += ceilLpAlpha * (rawR - ceilLpR)

            val dcL = hpAlpha * (hpOutL + ceilLpL - hpPrevL)
            hpPrevL = ceilLpL
            hpOutL = dcL

            val dcR = hpAlpha * (hpOutR + ceilLpR - hpPrevR)
            hpPrevR = ceilLpR
            hpOutR = dcR

            rawL = dcL
            rawR = dcR

            // 5. Whisper-faint tactile resonance harmonics (active only while sliding)
            var tonalSample = 0f
            if (wGlass > 0.005f) {
                glassHarmPhase1 += twoPi * 698.46f * invSampleRate
                if (glassHarmPhase1 >= twoPi) glassHarmPhase1 -= twoPi
                glassHarmPhase2 += twoPi * 1046.50f * invSampleRate
                if (glassHarmPhase2 >= twoPi) glassHarmPhase2 -= twoPi
                val glassHarm = (sin(glassHarmPhase1) + 0.45f * sin(glassHarmPhase2)) *
                    wGlass * (speedCurve * speedCurve) * 0.026f
                tonalSample += glassHarm
            }
            if (wPet > 0.005f) {
                petPurrPhase1 += twoPi * 349.23f * invSampleRate
                if (petPurrPhase1 >= twoPi) petPurrPhase1 -= twoPi
                petPurrPhase2 += twoPi * 523.25f * invSampleRate
                if (petPurrPhase2 >= twoPi) petPurrPhase2 -= twoPi
                petModPhase += twoPi * 22.0f * invSampleRate
                if (petModPhase >= twoPi) petModPhase -= twoPi
                val purrMod = 0.65f + 0.35f * sin(petModPhase)
                val petPurr = (sin(petPurrPhase1) + 0.50f * sin(petPurrPhase2)) *
                    wPet * purrMod * 0.055f
                tonalSample += petPurr
            }
            if (wStretch > 0.005f) {
                val stretchHz = 349.23f + smoothTension * 174.1f
                stretchResPhase += twoPi * stretchHz * invSampleRate
                if (stretchResPhase >= twoPi) stretchResPhase -= twoPi
                val stretchTone = sin(stretchResPhase) * wStretch * (0.35f + 0.65f * smoothTension) * 0.052f
                tonalSample += stretchTone
            }

            val modeGain = wGlass * 0.74f + wFog * 0.86f + wPet * 1.02f + wStretch * 1.06f
            rawL = rawL * 1.10f + tonalSample
            rawR = rawR * 1.10f + tonalSample

            val streamScale = envelopeGain * smoothMasterScale * speedGain * modeGain
            val (panL, panR) = SensoryFeedbackEngine.computeStereoChannelVolumes(
                streamVolume = streamScale.coerceIn(0f, 1f),
                normX = smoothPan
            )

            val outL = tanh((rawL * panL * 1.48f).coerceIn(-2.5f, 2.5f)).coerceIn(-0.98f, 0.98f)
            val outR = tanh((rawR * panR * 1.48f).coerceIn(-2.5f, 2.5f)).coerceIn(-0.98f, 0.98f)

            val baseIdx = i shl 1
            outInterleavedPcm[baseIdx] = (outL * 32767f).toInt().coerceIn(-32767, 32767).toShort()
            outInterleavedPcm[baseIdx + 1] = (outR * 32767f).toInt().coerceIn(-32767, 32767).toShort()
        }

        return envelopeGain
    }

    companion object {
        const val DEFAULT_SAMPLE_RATE = 24_000
        private const val BASE_OUTPUT_HEADROOM = 0.52f
    }
}

/**
 * Low-latency streaming [AudioTrack] host for [TerrariumContinuousTactileSynthesizer].
 *
 * Pre-warms silently on pointer-down via [prepare] for instant zero-lag onset, updates smoothly
 * via [updateMotion] during swipes/pets/stretches, glides cleanly to silence when the finger
 * stops or lifts via [stopMotion], and auto-releases its AudioTrack after idle silence.
 */
internal class TerrariumContinuousTactileAudio {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val stateLock = Any()

    @Volatile
    private var currentInput = ContinuousTactileInput()

    @Volatile
    private var released = false

    private var updateCounter: Long = 0L
    private var streamJob: Job? = null

    fun updateMasterConfig(enabled: Boolean, masterVolume: Float, quietEnvironment: Boolean) {
        synchronized(stateLock) {
            if (released) return
            currentInput = currentInput.copy(
                enabled = enabled,
                masterVolume = masterVolume.coerceIn(0f, 1f),
                quietEnvironment = quietEnvironment,
                active = if (enabled) currentInput.active else false
            )
        }
    }

    fun prepare() {
        synchronized(stateLock) {
            if (released || !currentInput.enabled) return
            if (SensoryFeedbackEngine.computeEffectiveStreamVolume(
                    userVolume = currentInput.masterVolume,
                    baseGain = 1f,
                    quietEnvironment = currentInput.quietEnvironment
                ) <= 0f
            ) {
                return
            }
            if (streamJob == null || streamJob?.isActive != true) {
                startStreamingLocked()
            }
        }
    }

    fun updateMotion(
        mode: TactileSurfaceMode,
        normX: Float,
        speedNorm: Float,
        intensity: Float,
        tension: Float = 0f
    ) {
        synchronized(stateLock) {
            if (released || !currentInput.enabled) return
            val effectiveVol = SensoryFeedbackEngine.computeEffectiveStreamVolume(
                userVolume = currentInput.masterVolume,
                baseGain = 1f,
                quietEnvironment = currentInput.quietEnvironment
            )
            if (effectiveVol <= 0f) return

            updateCounter++
            currentInput = currentInput.copy(
                mode = mode,
                normX = normX.coerceIn(0f, 1f),
                speedNorm = speedNorm.coerceIn(0f, 1f),
                intensity = intensity.coerceIn(0f, 1f),
                tension = tension.coerceIn(0f, 1f),
                active = true,
                updateSeq = updateCounter
            )
            if (streamJob == null || streamJob?.isActive != true) {
                startStreamingLocked()
            }
        }
    }

    fun stopMotion() {
        synchronized(stateLock) {
            if (released) return
            updateCounter++
            currentInput = currentInput.copy(
                active = false,
                speedNorm = 0f,
                tension = 0f,
                updateSeq = updateCounter
            )
        }
    }

    fun release() {
        val jobToCancel: Job?
        synchronized(stateLock) {
            released = true
            updateCounter++
            currentInput = currentInput.copy(
                enabled = false,
                active = false,
                speedNorm = 0f,
                updateSeq = updateCounter
            )
            jobToCancel = streamJob
            streamJob = null
        }
        LumiAudioSessionRegistry.isTactileStreamActive = false
        jobToCancel?.cancel()
        scope.cancel()
    }

    private fun startStreamingLocked() {
        streamJob = scope.launch {
            val synth = TerrariumContinuousTactileSynthesizer(TerrariumContinuousTactileSynthesizer.DEFAULT_SAMPLE_RATE)
            val pcmBuffer = ShortArray(FRAME_CHUNK * 2)
            var track: AudioTrack? = null
            var silentChunks = 0
            val prevPriority = runCatching {
                android.os.Process.getThreadPriority(android.os.Process.myTid())
            }.getOrNull()
            runCatching {
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO)
            }

            try {
                val created = createAudioTrack() ?: return@launch
                track = created
                runCatching { created.play() }.onFailure { err ->
                    Log.w(TAG, "Continuous tactile AudioTrack.play failed", err)
                    return@launch
                }
                LumiAudioSessionRegistry.isTactileStreamActive = true

                while (isActive && !released) {
                    val snapshot = currentInput
                    val envAfter = synth.renderStereoFrameBuffer(
                        outInterleavedPcm = pcmBuffer,
                        frameCount = FRAME_CHUNK,
                        input = snapshot
                    )

                    val written = runCatching {
                        created.write(pcmBuffer, 0, pcmBuffer.size)
                    }.getOrElse { err ->
                        Log.w(TAG, "Continuous tactile AudioTrack.write failed", err)
                        -1
                    }
                    if (written < 0) break

                    if (envAfter < 0.0005f && (!snapshot.active || !snapshot.enabled)) {
                        silentChunks++
                        if (silentChunks >= IDLE_SLEEP_CHUNKS) {
                            pcmBuffer.fill(0)
                            runCatching { created.write(pcmBuffer, 0, pcmBuffer.size) }
                            break
                        }
                    } else {
                        silentChunks = 0
                    }
                }
            } finally {
                LumiAudioSessionRegistry.isTactileStreamActive = false
                if (track != null) {
                    runCatching {
                        track.pause()
                        track.flush()
                        track.release()
                    }
                }
                prevPriority?.let { prio ->
                    runCatching { android.os.Process.setThreadPriority(prio) }
                }
                synchronized(stateLock) {
                    val snapshot = currentInput
                    streamJob = null
                    if (!released && snapshot.enabled && snapshot.active) {
                        startStreamingLocked()
                    }
                }
            }
        }
    }

    private fun createAudioTrack(): AudioTrack? {
        return runCatching {
            val sr = TerrariumContinuousTactileSynthesizer.DEFAULT_SAMPLE_RATE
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
            Log.w(TAG, "Failed to build continuous tactile AudioTrack", err)
        }.getOrNull()
    }

    companion object {
        private const val TAG = "TerrariumTactileAudio"
        private const val FRAME_CHUNK = 256 // ~10.67 ms @ 24 kHz for tactile zero-lag response
        private const val IDLE_SLEEP_CHUNKS = 122 // ~1.30s continuous silence before sleep
    }
}
