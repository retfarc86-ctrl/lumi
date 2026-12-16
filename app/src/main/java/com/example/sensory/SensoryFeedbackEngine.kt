package com.example.sensory

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.SoundPool
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import com.example.R
import com.example.data.KeepsakeKind
import com.example.data.LumiGesture
import com.example.data.VoiceEmotion
import java.util.EnumMap
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random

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
    // Active Physical / Tactile Moments
    GLASS_KNOCK,
    WATER_DROP,
    TREAT_SIP,
    TREAT_NIBBLE,
    BUBBLE_POP,
    SOFT_WOOD_BOUNCE,
    GLASS_TOUCH,
    MOCHI_BOUNCE,
    MOCHI_RELEASE,
    SOFT_PET_RUSTLE,
    FOG_WIPE_SIGH,
    SOFT_GIGGLE_FLUTTER,
    TREAT_CHARGE_READY,

    // Subtracted Ambient / Device Motion Cues (intentionally silent — haptics only)
    DEW_SETTLE,
    DIZZY_SWIRL,
    BUBBLE_FLOAT,

    // Emotional, Lamp, Voice & Companion Resonances
    LAMP_IGNITE,
    LAMP_EXTINGUISH,
    WARM_CHORD,
    HAPPY_CHIME,
    CURIOUS_NOTE,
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
    VOICE_CHEER_CHIME
}

internal enum class AcousticAsset(val resId: Int) {
    TAP_SOFT(R.raw.lumi_tap_soft),
    TAP_BRIGHT(R.raw.lumi_tap_bright),
    WATER_DROP(R.raw.lumi_water_drop),
    MARIMBA_WARM_LOW(R.raw.lumi_marimba_warm_low),
    MARIMBA_WARM_MID(R.raw.lumi_marimba_warm_mid),
    WOOD_POP(R.raw.lumi_wood_pop),
    PET_RUSTLE(R.raw.lumi_pet_rustle),
    FOG_WIPE(R.raw.lumi_fog_wipe)
}

internal data class AcousticNote(
    val asset: AcousticAsset,
    val baseGain: Float,
    val baseRate: Float = 1.0f,
    val delayMs: Long = 0L,
    val jitterFraction: Float = 0.02f
)

/**
 * Pure-Kotlin cooldown coordinator separating continuous/tactile cue throttling from milestone
 * resonance timing so petting, fog wiping, or single taps never block milestone cues like
 * [SoundCue.WARM_CHORD] or [SoundCue.GLASS_KNOCK].
 */
internal class CueCooldownTracker {
    private val lastIndependentCueMs = EnumMap<SoundCue, Long>(SoundCue::class.java)
    private var lastMilestoneSoundMs: Long = Long.MIN_VALUE

    @Synchronized
    fun tryAcquire(cue: SoundCue, nowMs: Long): Boolean {
        val independentCooldown = independentCooldownMsFor(cue)
        if (independentCooldown != null) {
            val prev = lastIndependentCueMs[cue]
            if (prev != null && nowMs - prev < independentCooldown) {
                return false
            }
            lastIndependentCueMs[cue] = nowMs
            return true
        }

        val minGapMs = milestoneMinGapMsFor(cue)
        if (lastMilestoneSoundMs != Long.MIN_VALUE && nowMs - lastMilestoneSoundMs < minGapMs) {
            return false
        }
        lastMilestoneSoundMs = nowMs
        return true
    }

    companion object {
        internal fun independentCooldownMsFor(cue: SoundCue): Long? = when (cue) {
            SoundCue.SOFT_PET_RUSTLE -> 560L
            SoundCue.FOG_WIPE_SIGH -> 600L
            SoundCue.GLASS_TOUCH -> 180L
            SoundCue.MOCHI_BOUNCE -> 160L
            SoundCue.MOCHI_RELEASE -> 180L
            SoundCue.SOFT_GIGGLE_FLUTTER -> 340L
            SoundCue.TREAT_CHARGE_READY -> 250L
            else -> null
        }

        internal fun milestoneMinGapMsFor(cue: SoundCue): Long = when (cue) {
            SoundCue.BUBBLE_POP, SoundCue.SOFT_WOOD_BOUNCE, SoundCue.WATER_DROP -> 75L
            SoundCue.EVOLUTION_FANFARE,
            SoundCue.FOCUS_COMPLETE_CHIME,
            SoundCue.LAMP_IGNITE,
            SoundCue.LAMP_EXTINGUISH,
            SoundCue.GLASS_KNOCK,
            SoundCue.WARM_CHORD -> 0L
            else -> 115L
        }

        internal fun cooldownMsFor(cue: SoundCue): Long =
            independentCooldownMsFor(cue) ?: milestoneMinGapMsFor(cue)
    }
}

/**
 * Generates delicate non-verbal tactile waveforms and real acoustic SoundPool soundscapes.
 * - Preloads 6 studio-trimmed 44.1kHz PCM WAV assets via [SoundPool] (USAGE_MEDIA, maxStreams = 4).
 * - Applies acoustic subtraction so routine physical touches remain silent (haptics only).
 * - Adds ±1.5–3% micro pitch jitter per strike for natural one-of-a-kind organic presence.
 * - Never requests Android AudioFocus so background music/podcasts keep playing untouched.
 * - Respects silent/vibrate ringer mode over built-in speakers unless headphones/BT are connected.
 * - Automatically softens volume to ~65% when [quietEnvironment] is active (night / lamp).
 */
class SensoryFeedbackEngine(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    var soundEnabled: Boolean = true

    /** User-adjustable master volume scalar (0.0 = silent, 1.0 = full gentle loudness). */
    @Volatile
    var soundVolume: Float = DEFAULT_SOUND_VOLUME

    @Volatile
    var hapticsEnabled: Boolean = true

    /** Set true during nighttime or lamp mode to softly attenuate playback to ~65%. */
    @Volatile
    var quietEnvironment: Boolean = false

    @Volatile
    private var released: Boolean = false

    private val cooldownTracker = CueCooldownTracker()
    private var lastPreviewMs: Long = 0L
    private var lastPurrHapticMs: Long = 0L
    private var lastFogWipeHapticMs: Long = 0L
    private var lastKeepsakeToneMs: Long = 0L

    private val soundIds = ConcurrentHashMap<AcousticAsset, Int>()
    private val loadedSampleIds = ConcurrentHashMap<Int, Boolean>()

    private val soundPool: SoundPool = SoundPool.Builder()
        .setMaxStreams(MAX_SOUND_STREAMS)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()

    private val audioManager: AudioManager? by lazy {
        appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }

    private val vibrator: Vibrator? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            manager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    init {
        soundPool.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0) {
                loadedSampleIds[sampleId] = true
            } else {
                Log.w(TAG, "SoundPool failed to load sampleId=$sampleId status=$status")
            }
        }
        scope.launch(Dispatchers.IO) {
            for (asset in AcousticAsset.entries) {
                if (released) return@launch
                runCatching {
                    val id = soundPool.load(appContext, asset.resId, 1)
                    if (id != 0 && !released) {
                        soundIds[asset] = id
                    }
                }.onFailure { err ->
                    Log.w(TAG, "Failed to queue load for asset=$asset", err)
                }
            }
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
        if (released || !soundEnabled || soundVolume <= MIN_AUDIBLE_VOLUME || !canPlayThroughCurrentAudioRoute()) return
        val recipe = resolveCueRecipe(cue)
        if (recipe.isEmpty()) return

        val now = System.currentTimeMillis()
        if (!cooldownTracker.tryAcquire(cue, now)) return

        playNotes(recipe)
    }

    /**
     * Plays a single clear upright-piano tap confirmation when adjusting volume or enabling sound in Settings.
     */
    fun playVolumePreview() {
        if (released || !soundEnabled || soundVolume <= MIN_AUDIBLE_VOLUME || !canPlayThroughCurrentAudioRoute()) return
        val now = System.currentTimeMillis()
        if (now - lastPreviewMs < 85L) return
        lastPreviewMs = now

        playNotes(
            listOf(
                AcousticNote(
                    asset = AcousticAsset.TAP_SOFT,
                    baseGain = 0.80f,
                    baseRate = 1.00f,
                    delayMs = 0L,
                    jitterFraction = 0.015f
                )
            )
        )
    }

    /**
     * Returns true when built-in speaker playback is currently suppressed because the device
     * is in silent/vibrate ringer mode and no external headphones/Bluetooth output is connected.
     */
    fun isMutedByRingerMode(): Boolean = !canPlayThroughCurrentAudioRoute()

    /**
     * Plays a real acoustic material tone for a collected keepsake fragment,
     * applying its [KeepsakeKind] sample and ±5% deterministic seed individuality.
     */
    fun playKeepsakeTone(
        kind: KeepsakeKind,
        pitchIndex: Int,
        seed: Long = 0L
    ) {
        if (released || !soundEnabled || soundVolume <= MIN_AUDIBLE_VOLUME || !canPlayThroughCurrentAudioRoute()) return
        val now = System.currentTimeMillis()
        if (now - lastKeepsakeToneMs < 55L) return
        lastKeepsakeToneMs = now

        val note = resolveKeepsakeNote(kind = kind, seed = seed, pitchIndex = pitchIndex)
        playNotes(listOf(note))
    }

    /** Backwards-compatible overload when only pitchIndex is supplied. */
    fun playKeepsakeTone(pitchIndex: Int) {
        playKeepsakeTone(kind = KeepsakeKind.SEASON_CRYSTAL, pitchIndex = pitchIndex, seed = pitchIndex.toLong())
    }

    fun release() {
        released = true
        scope.cancel()
        loadedSampleIds.clear()
        runCatching { soundPool.release() }
    }

    private fun playNotes(notes: List<AcousticNote>) {
        if (notes.isEmpty() || released) return
        val userVol = soundVolume
        val isQuiet = quietEnvironment

        for (note in notes) {
            if (note.delayMs <= 0L) {
                triggerSingleNote(note, userVol, isQuiet)
            } else {
                scope.launch {
                    delay(note.delayMs)
                    if (!released && soundEnabled && canPlayThroughCurrentAudioRoute()) {
                        triggerSingleNote(note, soundVolume, quietEnvironment)
                    }
                }
            }
        }
    }

    private fun triggerSingleNote(note: AcousticNote, userVolume: Float, isQuiet: Boolean) {
        val sampleId = soundIds[note.asset] ?: return
        if (loadedSampleIds[sampleId] != true) return

        val streamVolume = computeEffectiveStreamVolume(
            userVolume = userVolume,
            baseGain = note.baseGain,
            quietEnvironment = isQuiet
        )
        if (streamVolume <= 0.005f) return

        val jitterScale = 1.0f + (Random.nextFloat() * 2.0f - 1.0f) * note.jitterFraction
        val finalRate = (note.baseRate * jitterScale).coerceIn(MIN_SOUNDPOOL_RATE, MAX_SOUNDPOOL_RATE)

        runCatching {
            val streamId = soundPool.play(sampleId, streamVolume, streamVolume, 1, 0, finalRate)
            if (streamId == 0) {
                Log.w(TAG, "SoundPool.play returned 0 for asset=${note.asset}")
            }
        }.onFailure { err ->
            Log.w(TAG, "SoundPool.play failed for asset=${note.asset}", err)
        }
    }

    /**
     * Respects device silent/vibrate ringer mode when playing over built-in speakers,
     * while still allowing gentle listening when wired, Bluetooth, or USB headphones are connected.
     * Never requests AudioFocus, leaving background music/podcasts untouched.
     */
    private fun canPlayThroughCurrentAudioRoute(): Boolean {
        val am = audioManager ?: return true
        val ringer = runCatching { am.ringerMode }.getOrDefault(AudioManager.RINGER_MODE_NORMAL)
        if (ringer == AudioManager.RINGER_MODE_NORMAL) return true
        return hasExternalAudioOutput(am)
    }

    private fun hasExternalAudioOutput(am: AudioManager): Boolean {
        val devices = runCatching { am.getDevices(AudioManager.GET_DEVICES_OUTPUTS) }.getOrNull()
            ?: return false
        return devices.any { dev ->
            when (dev.type) {
                AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                AudioDeviceInfo.TYPE_USB_HEADSET,
                AudioDeviceInfo.TYPE_USB_DEVICE,
                AudioDeviceInfo.TYPE_HEARING_AID -> true
                else -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && (
                    dev.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                        dev.type == AudioDeviceInfo.TYPE_BLE_SPEAKER ||
                        dev.type == AudioDeviceInfo.TYPE_BLE_BROADCAST
                    )
            }
        }
    }

    companion object {
        private const val TAG = "SensoryFeedbackEngine"
        const val DEFAULT_SOUND_VOLUME = 0.78f
        internal const val QUIET_ENVIRONMENT_VOLUME_SCALE = 0.65f
        private const val MIN_AUDIBLE_VOLUME = 0.01f
        private const val MAX_SOUND_STREAMS = 6
        private const val MIN_SOUNDPOOL_RATE = 0.50f
        private const val MAX_SOUNDPOOL_RATE = 2.00f

        // Pure acoustic interval ratios (zero cliché pentatonic runs)
        private const val INTERVAL_MAJOR_2ND = 1.12246f
        private const val INTERVAL_PERFECT_4TH = 1.33484f
        private const val INTERVAL_PERFECT_5TH = 1.49831f
        private const val INTERVAL_DESC_WHOLE_TONE = 0.89090f

        internal fun cooldownMsFor(cue: SoundCue): Long =
            CueCooldownTracker.cooldownMsFor(cue)

        /**
         * Perceptual gain mapping for SoundPool volume (0.0f..1.0f):
         * smooth precision at low settings while preserving full dynamic headroom at 100%.
         */
        internal fun computePerceptualVolumeGain(volume: Float): Float {
            val v = volume.coerceIn(0f, 1f)
            if (v <= MIN_AUDIBLE_VOLUME) return 0f
            return (v * v * 0.50f + v * 0.50f).coerceIn(0.02f, 1.0f)
        }

        internal fun computeEffectiveStreamVolume(
            userVolume: Float,
            baseGain: Float,
            quietEnvironment: Boolean
        ): Float {
            val master = computePerceptualVolumeGain(userVolume)
            if (master <= 0f) return 0f
            val quietScale = if (quietEnvironment) QUIET_ENVIRONMENT_VOLUME_SCALE else 1.0f
            return (master * baseGain.coerceIn(0f, 1f) * quietScale).coerceIn(0f, 1.0f)
        }

        /**
         * Maps each [SoundCue] to real studio SoundPool notes (or empty list for intentionally silent cues).
         * Keeps tactile micro-interactions whisper-quiet while preserving clear presence for milestone,
         * Keepsake, and Voice Response cues.
         */
        internal fun resolveCueRecipe(cue: SoundCue): List<AcousticNote> = when (cue) {
            // Subtracted ambient / device motion cues (intentionally silent — haptics only)
            SoundCue.DEW_SETTLE,
            SoundCue.DIZZY_SWIRL,
            SoundCue.BUBBLE_FLOAT -> emptyList()

            // Whisper-quiet tactile physical micro-interactions (independent cooldowns)
            SoundCue.SOFT_PET_RUSTLE -> listOf(
                AcousticNote(AcousticAsset.PET_RUSTLE, baseGain = 0.28f, baseRate = 0.89f, delayMs = 0L, jitterFraction = 0.030f)
            )
            SoundCue.FOG_WIPE_SIGH -> listOf(
                AcousticNote(AcousticAsset.FOG_WIPE, baseGain = 0.20f, baseRate = 0.98f, delayMs = 0L, jitterFraction = 0.025f)
            )
            SoundCue.GLASS_TOUCH -> listOf(
                AcousticNote(AcousticAsset.TAP_SOFT, baseGain = 0.18f, baseRate = 0.94f, delayMs = 0L, jitterFraction = 0.020f)
            )
            SoundCue.MOCHI_BOUNCE -> listOf(
                AcousticNote(AcousticAsset.WOOD_POP, baseGain = 0.24f, baseRate = 0.80f, delayMs = 0L, jitterFraction = 0.025f)
            )
            SoundCue.MOCHI_RELEASE -> listOf(
                AcousticNote(AcousticAsset.WOOD_POP, baseGain = 0.27f, baseRate = 0.88f, delayMs = 0L, jitterFraction = 0.025f)
            )
            SoundCue.SOFT_GIGGLE_FLUTTER -> listOf(
                AcousticNote(AcousticAsset.WOOD_POP, baseGain = 0.21f, baseRate = 1.14f, delayMs = 0L, jitterFraction = 0.025f),
                AcousticNote(AcousticAsset.WOOD_POP, baseGain = 0.16f, baseRate = 1.24f, delayMs = 62L, jitterFraction = 0.025f)
            )
            SoundCue.TREAT_CHARGE_READY -> listOf(
                AcousticNote(AcousticAsset.TAP_SOFT, baseGain = 0.17f, baseRate = 1.08f, delayMs = 0L, jitterFraction = 0.015f)
            )

            // Empty glass double knock: soft tap -> ~90ms later bright tap
            SoundCue.GLASS_KNOCK -> listOf(
                AcousticNote(AcousticAsset.TAP_SOFT, baseGain = 0.44f, baseRate = 1.00f, delayMs = 0L, jitterFraction = 0.02f),
                AcousticNote(AcousticAsset.TAP_BRIGHT, baseGain = 0.58f, baseRate = 1.00f, delayMs = 90L, jitterFraction = 0.02f)
            )

            // Treat drop / bubble pop
            SoundCue.WATER_DROP -> listOf(
                AcousticNote(AcousticAsset.WATER_DROP, baseGain = 0.56f, baseRate = 0.98f, jitterFraction = 0.025f)
            )
            SoundCue.BUBBLE_POP -> listOf(
                AcousticNote(AcousticAsset.WATER_DROP, baseGain = 0.58f, baseRate = 1.12f, jitterFraction = 0.025f)
            )

            // Treat nibble / light ball wood bounce
            SoundCue.TREAT_NIBBLE -> listOf(
                AcousticNote(AcousticAsset.WOOD_POP, baseGain = 0.50f, baseRate = 1.00f, jitterFraction = 0.025f)
            )
            SoundCue.SOFT_WOOD_BOUNCE -> listOf(
                AcousticNote(AcousticAsset.WOOD_POP, baseGain = 0.48f, baseRate = 0.98f, jitterFraction = 0.03f)
            )

            // Subtle cues & nods
            SoundCue.CURIOUS_NOTE -> listOf(
                AcousticNote(AcousticAsset.TAP_SOFT, baseGain = 0.54f, baseRate = 1.00f, jitterFraction = 0.02f)
            )
            SoundCue.HAPPY_CHIME -> listOf(
                AcousticNote(AcousticAsset.TAP_SOFT, baseGain = 0.56f, baseRate = 1.05f, jitterFraction = 0.02f)
            )

            // Hug hold, charging start, lamp ON: warm low + warm mid (or perfect 5th) staggered 38-44ms
            SoundCue.WARM_CHORD -> listOf(
                AcousticNote(AcousticAsset.MARIMBA_WARM_LOW, baseGain = 0.62f, baseRate = 1.00f, delayMs = 0L, jitterFraction = 0.018f),
                AcousticNote(AcousticAsset.MARIMBA_WARM_LOW, baseGain = 0.48f, baseRate = INTERVAL_PERFECT_5TH, delayMs = 42L, jitterFraction = 0.018f)
            )
            SoundCue.TREAT_SIP -> listOf(
                AcousticNote(AcousticAsset.MARIMBA_WARM_LOW, baseGain = 0.60f, baseRate = 1.00f, delayMs = 0L, jitterFraction = 0.018f),
                AcousticNote(AcousticAsset.MARIMBA_WARM_MID, baseGain = 0.46f, baseRate = 1.00f, delayMs = 38L, jitterFraction = 0.018f)
            )
            SoundCue.LAMP_IGNITE -> listOf(
                AcousticNote(AcousticAsset.MARIMBA_WARM_LOW, baseGain = 0.62f, baseRate = 1.00f, delayMs = 0L, jitterFraction = 0.015f),
                AcousticNote(AcousticAsset.MARIMBA_WARM_MID, baseGain = 0.48f, baseRate = 1.00f, delayMs = 44L, jitterFraction = 0.015f)
            )

            // Lamp OFF: very soft, slightly lower warm low marimba single note
            SoundCue.LAMP_EXTINGUISH -> listOf(
                AcousticNote(AcousticAsset.MARIMBA_WARM_LOW, baseGain = 0.36f, baseRate = 0.92f, jitterFraction = 0.015f)
            )

            // Voice emotion responses (slightly clearer presence; strictly 1-2 notes, zero ascending arpeggio)
            SoundCue.VOICE_WARM_HARP -> listOf(
                AcousticNote(AcousticAsset.MARIMBA_WARM_LOW, baseGain = 0.80f, baseRate = 1.00f, delayMs = 0L, jitterFraction = 0.018f),
                AcousticNote(AcousticAsset.MARIMBA_WARM_LOW, baseGain = 0.64f, baseRate = INTERVAL_PERFECT_5TH, delayMs = 44L, jitterFraction = 0.018f)
            )
            SoundCue.VOICE_PLAYFUL_MARIMBA -> listOf(
                AcousticNote(AcousticAsset.MARIMBA_WARM_MID, baseGain = 0.78f, baseRate = 1.00f, delayMs = 0L, jitterFraction = 0.02f),
                AcousticNote(AcousticAsset.TAP_SOFT, baseGain = 0.58f, baseRate = 1.00f, delayMs = 64L, jitterFraction = 0.02f)
            )
            SoundCue.VOICE_CURIOUS_FIFTH -> listOf(
                AcousticNote(AcousticAsset.MARIMBA_WARM_MID, baseGain = 0.80f, baseRate = 1.00f, delayMs = 0L, jitterFraction = 0.018f),
                AcousticNote(AcousticAsset.MARIMBA_WARM_MID, baseGain = 0.60f, baseRate = INTERVAL_MAJOR_2ND, delayMs = 48L, jitterFraction = 0.018f)
            )
            SoundCue.VOICE_COMFORT_CHORD -> listOf(
                AcousticNote(AcousticAsset.MARIMBA_WARM_LOW, baseGain = 0.82f, baseRate = 0.94f, delayMs = 0L, jitterFraction = 0.015f),
                AcousticNote(AcousticAsset.MARIMBA_WARM_LOW, baseGain = 0.62f, baseRate = 0.94f * INTERVAL_PERFECT_4TH, delayMs = 46L, jitterFraction = 0.015f)
            )
            SoundCue.VOICE_LULLABY_TRIAD -> listOf(
                AcousticNote(AcousticAsset.MARIMBA_WARM_LOW, baseGain = 0.72f, baseRate = 1.00f, delayMs = 0L, jitterFraction = 0.015f),
                AcousticNote(AcousticAsset.MARIMBA_WARM_LOW, baseGain = 0.58f, baseRate = INTERVAL_DESC_WHOLE_TONE, delayMs = 88L, jitterFraction = 0.015f)
            )
            SoundCue.VOICE_SURPRISE_SPARKLE -> listOf(
                AcousticNote(AcousticAsset.TAP_SOFT, baseGain = 0.78f, baseRate = 1.00f, delayMs = 0L, jitterFraction = 0.02f),
                AcousticNote(AcousticAsset.TAP_BRIGHT, baseGain = 0.62f, baseRate = 1.06f, delayMs = 42L, jitterFraction = 0.02f)
            )
            SoundCue.VOICE_CHEER_CHIME -> listOf(
                AcousticNote(AcousticAsset.MARIMBA_WARM_LOW, baseGain = 0.80f, baseRate = 1.00f, delayMs = 0L, jitterFraction = 0.02f),
                AcousticNote(AcousticAsset.MARIMBA_WARM_MID, baseGain = 0.70f, baseRate = 1.00f, delayMs = 45L, jitterFraction = 0.02f)
            )

            // Reunion, evolution & focus milestones (serene 2-note resonances)
            SoundCue.REUNION_BELL -> listOf(
                AcousticNote(AcousticAsset.MARIMBA_WARM_LOW, baseGain = 0.74f, baseRate = 1.00f, delayMs = 0L, jitterFraction = 0.018f),
                AcousticNote(AcousticAsset.TAP_SOFT, baseGain = 0.58f, baseRate = 1.00f, delayMs = 52L, jitterFraction = 0.018f)
            )
            SoundCue.EVOLUTION_FANFARE -> listOf(
                AcousticNote(AcousticAsset.MARIMBA_WARM_LOW, baseGain = 0.80f, baseRate = 1.00f, delayMs = 0L, jitterFraction = 0.015f),
                AcousticNote(AcousticAsset.MARIMBA_WARM_MID, baseGain = 0.66f, baseRate = INTERVAL_PERFECT_5TH, delayMs = 50L, jitterFraction = 0.015f)
            )
            SoundCue.FOCUS_COMPLETE_CHIME -> listOf(
                AcousticNote(AcousticAsset.MARIMBA_WARM_LOW, baseGain = 0.72f, baseRate = 1.00f, delayMs = 0L, jitterFraction = 0.015f),
                AcousticNote(AcousticAsset.MARIMBA_WARM_MID, baseGain = 0.56f, baseRate = 1.00f, delayMs = 48L, jitterFraction = 0.015f)
            )

            // Quiet companion rhythm cues
            SoundCue.BREATH_INHALE_TONE -> listOf(
                AcousticNote(AcousticAsset.MARIMBA_WARM_MID, baseGain = 0.42f, baseRate = 1.00f, jitterFraction = 0.015f)
            )
            SoundCue.BREATH_HOLD_TICK -> listOf(
                AcousticNote(AcousticAsset.TAP_SOFT, baseGain = 0.34f, baseRate = 0.96f, jitterFraction = 0.015f)
            )
            SoundCue.BREATH_EXHALE_TONE -> listOf(
                AcousticNote(AcousticAsset.MARIMBA_WARM_LOW, baseGain = 0.42f, baseRate = 0.94f, jitterFraction = 0.015f)
            )
            SoundCue.INK_DROP_RIPPLE -> listOf(
                AcousticNote(AcousticAsset.WATER_DROP, baseGain = 0.46f, baseRate = 0.92f, jitterFraction = 0.02f)
            )
        }

        /**
         * Resolves a collected keepsake fragment to its material acoustic asset with
         * deterministic ±5% seed individuality so each fragment keeps its own distinct voice.
         */
        internal fun resolveKeepsakeNote(
            kind: KeepsakeKind,
            seed: Long,
            pitchIndex: Int = 0
        ): AcousticNote {
            val (asset, materialBaseRate) = when (kind) {
                KeepsakeKind.DAWN_DEW -> AcousticAsset.WATER_DROP to 1.00f
                KeepsakeKind.NOON_PRISM -> AcousticAsset.TAP_BRIGHT to 1.00f
                KeepsakeKind.MIDNIGHT_STAR -> AcousticAsset.TAP_BRIGHT to 0.86f
                KeepsakeKind.DUSK_PETAL -> AcousticAsset.MARIMBA_WARM_LOW to 1.00f
                KeepsakeKind.LAMP_EMBER -> AcousticAsset.MARIMBA_WARM_LOW to 0.88f
                KeepsakeKind.CHARGE_AMBER -> AcousticAsset.WOOD_POP to 0.84f
                KeepsakeKind.SEASON_CRYSTAL -> AcousticAsset.TAP_SOFT to 1.00f
            }

            // Deterministic ±5% individuality locked to the fragment's seed & pitch index
            val seedRng = Random((seed * 2654435761L) xor (pitchIndex.toLong() * 31337L) xor 0x51A7L)
            val seedScale = 1.0f + (seedRng.nextFloat() * 2.0f - 1.0f) * 0.05f
            val finalBaseRate = (materialBaseRate * seedScale).coerceIn(MIN_SOUNDPOOL_RATE, MAX_SOUNDPOOL_RATE)

            return AcousticNote(
                asset = asset,
                baseGain = 0.82f,
                baseRate = finalBaseRate,
                delayMs = 0L,
                jitterFraction = 0.015f
            )
        }
    }
}
