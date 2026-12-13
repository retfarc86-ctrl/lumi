package com.example.sensory

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

enum class HapticCue {
    HEARTBEAT,
    PURR_TICK,
    POKE_BOUNCE,
    GIGGLE_BURST,
    TREAT_CRUNCH,
    CHARGE_GLOW,
    DIZZY_SHAKE
}

enum class SoundCue {
    WATER_DROP,
    WARM_CHORD,
    HAPPY_CHIME,
    BUBBLE_POP,
    CURIOUS_NOTE,
    DIZZY_SWIRL,
    REUNION_BELL
}

/**
 * Generates delicate non-verbal tactile waveforms and crystalline water-drop / chime PCM tones.
 * Strictly zero voice or speech synthesis — purely soft living ambiance.
 */
class SensoryFeedbackEngine(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    var soundEnabled: Boolean = true

    @Volatile
    var hapticsEnabled: Boolean = true

    private var lastSoundMs: Long = 0L
    private var lastPurrHapticMs: Long = 0L

    private val vibrator: Vibrator? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            manager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    fun playHaptic(cue: HapticCue) {
        if (!hapticsEnabled) return
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return

        val now = System.currentTimeMillis()
        if (cue == HapticCue.PURR_TICK) {
            if (now - lastPurrHapticMs < 115L) return
            lastPurrHapticMs = now
        }

        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val effect = when (cue) {
                    HapticCue.HEARTBEAT -> VibrationEffect.createWaveform(
                        longArrayOf(0, 40, 120, 56),
                        intArrayOf(0, 82, 0, 122),
                        -1
                    )
                    HapticCue.PURR_TICK -> VibrationEffect.createOneShot(15L, 42)
                    HapticCue.POKE_BOUNCE -> VibrationEffect.createOneShot(22L, 105)
                    HapticCue.GIGGLE_BURST -> VibrationEffect.createWaveform(
                        longArrayOf(0, 16, 42, 18, 42, 20),
                        intArrayOf(0, 74, 0, 96, 0, 80),
                        -1
                    )
                    HapticCue.TREAT_CRUNCH -> VibrationEffect.createWaveform(
                        longArrayOf(0, 24, 68, 30),
                        intArrayOf(0, 92, 0, 118),
                        -1
                    )
                    HapticCue.CHARGE_GLOW -> VibrationEffect.createWaveform(
                        longArrayOf(0, 28, 65, 42),
                        intArrayOf(0, 52, 0, 92),
                        -1
                    )
                    HapticCue.DIZZY_SHAKE -> VibrationEffect.createWaveform(
                        longArrayOf(0, 22, 50, 22, 50, 24),
                        intArrayOf(0, 104, 0, 82, 0, 62),
                        -1
                    )
                }
                vib.vibrate(effect)
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(24L)
            }
        }
    }

    fun playSound(cue: SoundCue) {
        if (!soundEnabled) return
        val now = System.currentTimeMillis()
        val minGapMs = if (cue == SoundCue.BUBBLE_POP) 75L else 130L
        if (now - lastSoundMs < minGapMs) return
        lastSoundMs = now

        scope.launch {
            runCatching {
                val pcm = synthesizeCue(cue)
                playPcmBuffer(pcm)
            }
        }
    }

    fun release() {
        scope.cancel()
    }

    private fun synthesizeCue(cue: SoundCue): ShortArray = when (cue) {
        SoundCue.WATER_DROP -> renderGlide(
            startHz = 620.0,
            endHz = 1140.0,
            durationMs = 105,
            gain = 0.24
        )
        SoundCue.BUBBLE_POP -> renderGlide(
            startHz = 860.0,
            endHz = 1480.0,
            durationMs = 72,
            gain = 0.22
        )
        SoundCue.CURIOUS_NOTE -> renderSequence(
            notes = listOf(
                ToneNote(587.33, 0, 130, 0.20),   // D5
                ToneNote(880.00, 75, 170, 0.18)   // A5
            ),
            totalMs = 250
        )
        SoundCue.HAPPY_CHIME -> renderSequence(
            notes = listOf(
                ToneNote(659.25, 0, 150, 0.20),   // E5
                ToneNote(987.77, 85, 210, 0.20)   // B5
            ),
            totalMs = 300
        )
        SoundCue.WARM_CHORD -> renderSequence(
            notes = listOf(
                ToneNote(523.25, 0, 320, 0.16),   // C5
                ToneNote(783.99, 25, 320, 0.13),  // G5
                ToneNote(1174.66, 55, 310, 0.09)  // D6
            ),
            totalMs = 380
        )
        SoundCue.DIZZY_SWIRL -> renderVibratoGlide(
            startHz = 760.0,
            endHz = 510.0,
            durationMs = 280,
            vibratoHz = 15.0,
            vibratoDepthHz = 42.0,
            gain = 0.20
        )
        SoundCue.REUNION_BELL -> renderSequence(
            notes = listOf(
                ToneNote(523.25, 0, 180, 0.17),   // C5
                ToneNote(659.25, 70, 200, 0.17),  // E5
                ToneNote(783.99, 140, 240, 0.17), // G5
                ToneNote(1046.50, 215, 290, 0.15) // C6
            ),
            totalMs = 510
        )
    }

    private data class ToneNote(
        val freqHz: Double,
        val startMs: Int,
        val durationMs: Int,
        val gain: Double
    )

    private fun renderSequence(notes: List<ToneNote>, totalMs: Int): ShortArray {
        val totalSamples = (SAMPLE_RATE * totalMs) / 1000
        val mix = DoubleArray(totalSamples)
        for (note in notes) {
            val startSample = (SAMPLE_RATE * note.startMs) / 1000
            val count = (SAMPLE_RATE * note.durationMs) / 1000
            val endSample = min(totalSamples, startSample + count)
            val attackSamples = (SAMPLE_RATE * 0.012).toInt().coerceAtLeast(1)
            for (i in startSample until endSample) {
                val localIdx = i - startSample
                val t = localIdx.toDouble() / SAMPLE_RATE
                val attack = min(1.0, localIdx.toDouble() / attackSamples)
                val decay = exp(-t * 9.5)
                val env = attack * decay
                val fundamental = sin(2.0 * PI * note.freqHz * t)
                val harmonic = sin(2.0 * PI * note.freqHz * 2.0 * t) * 0.22
                mix[i] += (fundamental + harmonic) * env * note.gain
            }
        }
        return ShortArray(totalSamples) { i ->
            (mix[i].coerceIn(-0.95, 0.95) * Short.MAX_VALUE).toInt().toShort()
        }
    }

    private fun renderGlide(
        startHz: Double,
        endHz: Double,
        durationMs: Int,
        gain: Double
    ): ShortArray {
        val totalSamples = (SAMPLE_RATE * durationMs) / 1000
        val out = ShortArray(totalSamples)
        var phase = 0.0
        val attackSamples = (SAMPLE_RATE * 0.008).toInt().coerceAtLeast(1)
        for (i in 0 until totalSamples) {
            val progress = i.toDouble() / totalSamples.coerceAtLeast(1)
            val freq = startHz + (endHz - startHz) * progress * progress
            phase += 2.0 * PI * freq / SAMPLE_RATE
            val attack = min(1.0, i.toDouble() / attackSamples)
            val decay = exp(-progress * 4.4) * (1.0 - progress * 0.15)
            val sample = (sin(phase) + sin(phase * 2.0) * 0.14) * attack * decay * gain
            out[i] = (sample.coerceIn(-0.95, 0.95) * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private fun renderVibratoGlide(
        startHz: Double,
        endHz: Double,
        durationMs: Int,
        vibratoHz: Double,
        vibratoDepthHz: Double,
        gain: Double
    ): ShortArray {
        val totalSamples = (SAMPLE_RATE * durationMs) / 1000
        val out = ShortArray(totalSamples)
        var phase = 0.0
        val attackSamples = (SAMPLE_RATE * 0.015).toInt().coerceAtLeast(1)
        for (i in 0 until totalSamples) {
            val t = i.toDouble() / SAMPLE_RATE
            val progress = i.toDouble() / totalSamples.coerceAtLeast(1)
            val baseFreq = startHz + (endHz - startHz) * progress
            val freq = baseFreq + sin(2.0 * PI * vibratoHz * t) * vibratoDepthHz
            phase += 2.0 * PI * freq / SAMPLE_RATE
            val attack = min(1.0, i.toDouble() / attackSamples)
            val decay = (1.0 - progress).coerceAtLeast(0.0) * exp(-progress * 1.8)
            val sample = sin(phase) * attack * decay * gain
            out[i] = (sample.coerceIn(-0.95, 0.95) * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private fun playPcmBuffer(pcm: ShortArray) {
        if (pcm.isEmpty()) return
        val byteSize = pcm.size * 2
        val minBuf = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(byteSize)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()

        try {
            val written = track.write(pcm, 0, pcm.size)
            if (written > 0) {
                track.play()
                val durationMs = ((pcm.size * 1000L) / SAMPLE_RATE) + 45L
                Thread.sleep(durationMs)
            }
        } finally {
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }

    companion object {
        private const val SAMPLE_RATE = 44_100
    }
}
