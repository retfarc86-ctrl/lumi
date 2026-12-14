package com.example.sensory

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.example.data.LumiGesture
import com.example.data.VoiceEmotion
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
    DIZZY_SHAKE,
    WARM_AFFECTION_PULSE,
    PLAYFUL_TRIPLE_TAP,
    CURIOUS_TICK,
    COMFORT_EMBRACE,
    SLEEPY_BREATH,
    SURPRISE_POP,
    EVOLUTION_CRESCENDO,
    BREATH_PHASE_CUE,
    FOCUS_COMPLETE_WAVE,
    CHEER_BOUNCE,
    GLASS_KNOCK,
    FOG_WIPE_TICK
}

enum class SoundCue {
    WATER_DROP,
    WARM_CHORD,
    HAPPY_CHIME,
    BUBBLE_POP,
    CURIOUS_NOTE,
    DIZZY_SWIRL,
    REUNION_BELL,
    VOICE_WARM_HARP,
    VOICE_PLAYFUL_MARIMBA,
    VOICE_CURIOUS_FIFTH,
    VOICE_COMFORT_CHORD,
    VOICE_LULLABY_TRIAD,
    VOICE_SURPRISE_SPARKLE,
    EVOLUTION_FANFARE,
    FOCUS_COMPLETE_CHIME,
    BREATH_INHALE_TONE,
    BREATH_HOLD_TICK,
    BREATH_EXHALE_TONE,
    INK_DROP_RIPPLE,
    VOICE_CHEER_CHIME,
    GLASS_KNOCK
}

/**
 * Generates delicate non-verbal tactile waveforms and crystalline water-drop / chime / harp PCM tones.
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
    private var lastFogWipeHapticMs: Long = 0L
    private var lastKeepsakeToneMs: Long = 0L

    private val vibrator: Vibrator? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            manager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    fun playVoiceEmotionReaction(emotion: VoiceEmotion) {
        when (emotion) {
            VoiceEmotion.WARM_AFFECTION -> {
                playHaptic(HapticCue.WARM_AFFECTION_PULSE)
                playSound(SoundCue.VOICE_WARM_HARP)
            }
            VoiceEmotion.CHEERFUL_PLAY -> {
                playHaptic(HapticCue.PLAYFUL_TRIPLE_TAP)
                playSound(SoundCue.VOICE_PLAYFUL_MARIMBA)
            }
            VoiceEmotion.CURIOUS_WONDER -> {
                playHaptic(HapticCue.CURIOUS_TICK)
                playSound(SoundCue.VOICE_CURIOUS_FIFTH)
            }
            VoiceEmotion.GENTLE_COMFORT -> {
                playHaptic(HapticCue.COMFORT_EMBRACE)
                playSound(SoundCue.VOICE_COMFORT_CHORD)
            }
            VoiceEmotion.SLEEPY_SOOTHE -> {
                playHaptic(HapticCue.SLEEPY_BREATH)
                playSound(SoundCue.VOICE_LULLABY_TRIAD)
            }
            VoiceEmotion.SURPRISED_DELIGHT -> {
                playHaptic(HapticCue.SURPRISE_POP)
                playSound(SoundCue.VOICE_SURPRISE_SPARKLE)
            }
            VoiceEmotion.ENCOURAGE_CHEER -> {
                playHaptic(HapticCue.CHEER_BOUNCE)
                playSound(SoundCue.VOICE_CHEER_CHIME)
            }
        }
    }

    fun playGestureReaction(gesture: LumiGesture, emotion: VoiceEmotion? = null) {
        if (emotion != null) {
            playVoiceEmotionReaction(emotion)
            return
        }
        when (gesture) {
            LumiGesture.CURIOUS_LEAN -> {
                playHaptic(HapticCue.CURIOUS_TICK)
                playSound(SoundCue.VOICE_CURIOUS_FIFTH)
            }
            LumiGesture.NOD_YES -> {
                playHaptic(HapticCue.PURR_TICK)
                playSound(SoundCue.HAPPY_CHIME)
            }
            LumiGesture.SHY_SNUGGLE -> {
                playHaptic(HapticCue.WARM_AFFECTION_PULSE)
                playSound(SoundCue.VOICE_WARM_HARP)
            }
            LumiGesture.TWIRL_DANCE -> {
                playHaptic(HapticCue.PLAYFUL_TRIPLE_TAP)
                playSound(SoundCue.VOICE_PLAYFUL_MARIMBA)
            }
            LumiGesture.STAR_HOP -> {
                playHaptic(HapticCue.SURPRISE_POP)
                playSound(SoundCue.VOICE_SURPRISE_SPARKLE)
            }
            LumiGesture.COMFORT_GLOW -> {
                playHaptic(HapticCue.COMFORT_EMBRACE)
                playSound(SoundCue.VOICE_COMFORT_CHORD)
            }
            LumiGesture.CHEER_BOUNCE -> {
                playHaptic(HapticCue.CHEER_BOUNCE)
                playSound(SoundCue.VOICE_CHEER_CHIME)
            }
        }
    }

    fun playEvolutionCelebration() {
        playHaptic(HapticCue.EVOLUTION_CRESCENDO)
        playSound(SoundCue.EVOLUTION_FANFARE)
    }

    fun playHaptic(cue: HapticCue) {
        if (!hapticsEnabled) return
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return

        val now = System.currentTimeMillis()
        if (cue == HapticCue.PURR_TICK) {
            if (now - lastPurrHapticMs < 115L) return
            lastPurrHapticMs = now
        } else if (cue == HapticCue.FOG_WIPE_TICK) {
            if (now - lastFogWipeHapticMs < 145L) return
            lastFogWipeHapticMs = now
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
                    HapticCue.WARM_AFFECTION_PULSE -> VibrationEffect.createWaveform(
                        longArrayOf(0, 34, 110, 48),
                        intArrayOf(0, 74, 0, 112),
                        -1
                    )
                    HapticCue.PLAYFUL_TRIPLE_TAP -> VibrationEffect.createWaveform(
                        longArrayOf(0, 16, 48, 18, 48, 22),
                        intArrayOf(0, 72, 0, 96, 0, 112),
                        -1
                    )
                    HapticCue.CURIOUS_TICK -> VibrationEffect.createWaveform(
                        longArrayOf(0, 18, 70, 14),
                        intArrayOf(0, 66, 0, 48),
                        -1
                    )
                    HapticCue.COMFORT_EMBRACE -> VibrationEffect.createWaveform(
                        longArrayOf(0, 75, 90, 95),
                        intArrayOf(0, 56, 0, 74),
                        -1
                    )
                    HapticCue.SLEEPY_BREATH -> VibrationEffect.createWaveform(
                        longArrayOf(0, 55, 130, 45),
                        intArrayOf(0, 36, 0, 28),
                        -1
                    )
                    HapticCue.SURPRISE_POP -> VibrationEffect.createWaveform(
                        longArrayOf(0, 24, 52, 32),
                        intArrayOf(0, 110, 0, 88),
                        -1
                    )
                    HapticCue.EVOLUTION_CRESCENDO -> VibrationEffect.createWaveform(
                        longArrayOf(0, 28, 60, 36, 65, 48, 70, 68),
                        intArrayOf(0, 58, 0, 82, 0, 108, 0, 138),
                        -1
                    )
                    HapticCue.BREATH_PHASE_CUE -> VibrationEffect.createOneShot(32L, 38)
                    HapticCue.FOCUS_COMPLETE_WAVE -> VibrationEffect.createWaveform(
                        longArrayOf(0, 36, 95, 44, 110, 58),
                        intArrayOf(0, 60, 0, 88, 0, 118),
                        -1
                    )
                    HapticCue.CHEER_BOUNCE -> VibrationEffect.createWaveform(
                        longArrayOf(0, 18, 62, 20, 62, 26, 70, 32),
                        intArrayOf(0, 76, 0, 96, 0, 112, 0, 88),
                        -1
                    )
                    HapticCue.GLASS_KNOCK -> VibrationEffect.createWaveform(
                        longArrayOf(0, 12, 68, 14),
                        intArrayOf(0, 76, 0, 94),
                        -1
                    )
                    HapticCue.FOG_WIPE_TICK -> VibrationEffect.createOneShot(11L, 26)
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
        val minGapMs = when (cue) {
            SoundCue.BUBBLE_POP -> 75L
            SoundCue.EVOLUTION_FANFARE, SoundCue.FOCUS_COMPLETE_CHIME -> 0L
            else -> 130L
        }
        if (now - lastSoundMs < minGapMs) return
        lastSoundMs = now

        scope.launch {
            runCatching {
                val pcm = synthesizeCue(cue)
                playPcmBuffer(pcm)
            }
        }
    }

    /**
     * Plays a delicate, crystalline pentatonic windchime tone unique to a keepsake fragment.
     * Supports rapid gentle tapping across the wordless shelf with a short 55ms debounce.
     */
    fun playKeepsakeTone(pitchIndex: Int) {
        if (!soundEnabled) return
        val now = System.currentTimeMillis()
        if (now - lastKeepsakeToneMs < 55L) return
        lastKeepsakeToneMs = now

        val safeIdx = pitchIndex.coerceIn(0, KEEPSAKE_BELL_FREQS.lastIndex)
        val baseHz = KEEPSAKE_BELL_FREQS[safeIdx]
        val shimmerHz = baseHz * 1.5 // gentle fifth shimmer overtone

        scope.launch {
            runCatching {
                val pcm = renderSequence(
                    notes = listOf(
                        ToneNote(freqHz = baseHz, startMs = 0, durationMs = 520, gain = 0.16),
                        ToneNote(freqHz = shimmerHz, startMs = 28, durationMs = 420, gain = 0.055)
                    ),
                    totalMs = 560,
                    decayRate = 5.2
                )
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
        SoundCue.VOICE_WARM_HARP -> renderSequence(
            notes = listOf(
                ToneNote(523.25, 0, 280, 0.17),    // C5
                ToneNote(659.25, 65, 280, 0.16),   // E5
                ToneNote(783.99, 130, 300, 0.15),  // G5
                ToneNote(987.77, 195, 320, 0.14),  // B5
                ToneNote(1174.66, 260, 340, 0.11)  // D6
            ),
            totalMs = 610,
            decayRate = 6.2
        )
        SoundCue.VOICE_PLAYFUL_MARIMBA -> renderSequence(
            notes = listOf(
                ToneNote(659.25, 0, 120, 0.21),    // E5
                ToneNote(783.99, 60, 120, 0.20),   // G5
                ToneNote(880.00, 120, 130, 0.20),  // A5
                ToneNote(1046.50, 185, 160, 0.19), // C6
                ToneNote(1318.51, 250, 220, 0.16)  // E6
            ),
            totalMs = 480,
            decayRate = 12.5
        )
        SoundCue.VOICE_CURIOUS_FIFTH -> renderSequence(
            notes = listOf(
                ToneNote(587.33, 0, 150, 0.19),    // D5
                ToneNote(880.00, 85, 170, 0.18),   // A5
                ToneNote(987.77, 175, 230, 0.16)   // B5
            ),
            totalMs = 420,
            decayRate = 8.4
        )
        SoundCue.VOICE_COMFORT_CHORD -> renderSequence(
            notes = listOf(
                ToneNote(392.00, 0, 420, 0.16),    // G4
                ToneNote(493.88, 35, 420, 0.14),   // B4
                ToneNote(587.33, 70, 420, 0.13),   // D5
                ToneNote(880.00, 120, 400, 0.10)   // A5
            ),
            totalMs = 540,
            decayRate = 5.0
        )
        SoundCue.VOICE_LULLABY_TRIAD -> renderSequence(
            notes = listOf(
                ToneNote(880.00, 0, 260, 0.14),    // A5
                ToneNote(739.99, 130, 270, 0.14),  // F#5
                ToneNote(587.33, 260, 360, 0.15)   // D5
            ),
            totalMs = 640,
            decayRate = 5.6
        )
        SoundCue.VOICE_SURPRISE_SPARKLE -> renderSequence(
            notes = listOf(
                ToneNote(783.99, 0, 130, 0.18),    // G5
                ToneNote(987.77, 55, 150, 0.18),   // B5
                ToneNote(1174.66, 110, 180, 0.16), // D6
                ToneNote(1567.98, 170, 260, 0.13)  // G6
            ),
            totalMs = 450,
            decayRate = 9.0
        )
        SoundCue.EVOLUTION_FANFARE -> renderSequence(
            notes = listOf(
                ToneNote(523.25, 0, 280, 0.16),    // C5
                ToneNote(659.25, 75, 290, 0.16),   // E5
                ToneNote(783.99, 150, 310, 0.16),  // G5
                ToneNote(987.77, 225, 330, 0.15),  // B5
                ToneNote(1046.50, 300, 360, 0.16), // C6
                ToneNote(1318.51, 380, 400, 0.14), // E6
                ToneNote(1567.98, 460, 450, 0.12)  // G6
            ),
            totalMs = 930,
            decayRate = 5.2
        )
        SoundCue.FOCUS_COMPLETE_CHIME -> renderSequence(
            notes = listOf(
                ToneNote(523.25, 0, 360, 0.16),    // C5
                ToneNote(659.25, 110, 360, 0.15),  // E5
                ToneNote(783.99, 220, 400, 0.15),  // G5
                ToneNote(1046.50, 340, 520, 0.14)  // C6
            ),
            totalMs = 880,
            decayRate = 4.6
        )
        SoundCue.BREATH_INHALE_TONE -> renderSequence(
            notes = listOf(
                ToneNote(440.00, 0, 360, 0.11),    // A4
                ToneNote(554.37, 120, 380, 0.10)   // C#5
            ),
            totalMs = 520,
            decayRate = 4.5
        )
        SoundCue.BREATH_HOLD_TICK -> renderSequence(
            notes = listOf(
                ToneNote(659.25, 0, 260, 0.09)     // E5 gentle bell
            ),
            totalMs = 280,
            decayRate = 6.5
        )
        SoundCue.BREATH_EXHALE_TONE -> renderSequence(
            notes = listOf(
                ToneNote(523.25, 0, 380, 0.10),    // C5
                ToneNote(392.00, 140, 440, 0.11)   // G4
            ),
            totalMs = 600,
            decayRate = 4.2
        )
        SoundCue.INK_DROP_RIPPLE -> renderGlide(
            startHz = 510.0,
            endHz = 790.0,
            durationMs = 155,
            gain = 0.15
        )
        SoundCue.VOICE_CHEER_CHIME -> renderSequence(
            notes = listOf(
                ToneNote(659.25, 0, 130, 0.19),    // E5
                ToneNote(880.00, 70, 140, 0.20),   // A5
                ToneNote(1174.66, 145, 165, 0.19), // D6
                ToneNote(1318.51, 225, 220, 0.18), // E6
                ToneNote(1760.00, 305, 280, 0.13)  // A6 crystalline sparkle
            ),
            totalMs = 600,
            decayRate = 8.8
        )
        SoundCue.GLASS_KNOCK -> renderSequence(
            notes = listOf(
                ToneNote(1180.0, 0, 48, 0.15),
                ToneNote(2360.0, 0, 32, 0.06),
                ToneNote(1320.0, 92, 54, 0.17),
                ToneNote(2640.0, 92, 36, 0.07)
            ),
            totalMs = 175,
            decayRate = 34.0
        )
    }

    private data class ToneNote(
        val freqHz: Double,
        val startMs: Int,
        val durationMs: Int,
        val gain: Double
    )

    private fun renderSequence(
        notes: List<ToneNote>,
        totalMs: Int,
        decayRate: Double = 9.5
    ): ShortArray {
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
                val decay = exp(-t * decayRate)
                val env = attack * decay
                val fundamental = sin(2.0 * PI * note.freqHz * t)
                val harmonic2 = sin(2.0 * PI * note.freqHz * 2.0 * t) * 0.22
                val harmonic3 = sin(2.0 * PI * note.freqHz * 3.0 * t) * 0.07
                mix[i] += (fundamental + harmonic2 + harmonic3) * env * note.gain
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
        private val KEEPSAKE_BELL_FREQS = doubleArrayOf(
            523.25,  // C5
            587.33,  // D5
            659.25,  // E5
            783.99,  // G5
            880.00,  // A5
            1046.50, // C6
            1174.66, // D6
            1318.51  // E6
        )
    }
}
