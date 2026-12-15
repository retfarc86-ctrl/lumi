package com.example.sensory

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import com.example.data.KeepsakeKind
import com.example.data.LumiGesture
import com.example.data.VoiceEmotion
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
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
    // Physical Foley
    GLASS_KNOCK,
    GLASS_TOUCH,
    MOCHI_BOUNCE,
    SOFT_PET_RUSTLE,
    FOG_WIPE_SIGH,
    SOFT_GIGGLE_FLUTTER,
    DEW_SETTLE,
    WATER_DROP,
    TREAT_SIP,
    TREAT_NIBBLE,
    DIZZY_SWIRL,
    BUBBLE_FLOAT,
    BUBBLE_POP,
    SOFT_WOOD_BOUNCE,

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

/**
 * Generates delicate non-verbal tactile waveforms and physical modal/foley PCM soundscapes.
 * - Zero external audio assets; all synthesis runs on-device via [TerrariumAcousticSynth].
 * - Never requests Android AudioFocus so background music/podcasts keep playing untouched.
 * - Automatically silences speaker playback when ringer mode is SILENT/VIBRATE unless an
 *   external audio output (wired/Bluetooth/USB headphones) is connected.
 * - Automatically softens highs and loudness when [quietEnvironment] is active (night/lamp).
 */
class SensoryFeedbackEngine(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeTrackSemaphore = Semaphore(permits = MAX_CONCURRENT_TRACKS)
    private val variationCounter = AtomicLong(1L)

    @Volatile
    var soundEnabled: Boolean = true

    /** User-adjustable master volume scalar (0.0 = silent, 1.0 = full gentle loudness). */
    @Volatile
    var soundVolume: Float = DEFAULT_SOUND_VOLUME

    @Volatile
    var hapticsEnabled: Boolean = true

    /** Set true during nighttime or lamp mode to softly roll off highs and lower volume (~-2 dB). */
    @Volatile
    var quietEnvironment: Boolean = false

    private var lastSoundMs: Long = 0L
    private var lastPreviewMs: Long = 0L
    private var lastPurrHapticMs: Long = 0L
    private var lastFogWipeHapticMs: Long = 0L
    private var lastKeepsakeToneMs: Long = 0L

    private data class FoleyCacheKey(val cue: SoundCue, val quiet: Boolean)
    private data class KeepsakeCacheKey(
        val kind: KeepsakeKind,
        val pitchIndex: Int,
        val seed: Long,
        val quiet: Boolean
    )

    private val cacheLock = Any()
    private val foleyVariantPool = HashMap<FoleyCacheKey, Array<ShortArray?>>()
    private val lastFoleyVariantIdx = HashMap<FoleyCacheKey, Int>()
    private val keepsakeLruCache = object : LinkedHashMap<KeepsakeCacheKey, ShortArray>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<KeepsakeCacheKey, ShortArray>?): Boolean =
            size > MAX_KEEPSAKE_CACHE_ENTRIES
    }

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
        if (!soundEnabled || soundVolume <= MIN_AUDIBLE_VOLUME || !canPlayThroughCurrentAudioRoute()) return
        val now = System.currentTimeMillis()
        val minGapMs = when (cue) {
            SoundCue.BUBBLE_POP, SoundCue.GLASS_TOUCH, SoundCue.SOFT_WOOD_BOUNCE -> 75L
            SoundCue.EVOLUTION_FANFARE, SoundCue.FOCUS_COMPLETE_CHIME,
            SoundCue.LAMP_IGNITE, SoundCue.LAMP_EXTINGUISH -> 0L
            else -> 125L
        }
        if (now - lastSoundMs < minGapMs) return
        lastSoundMs = now

        val isQuiet = quietEnvironment
        scope.launch {
            runCatching {
                val pcm = resolveCueBuffer(cue, isQuiet)
                playPcmBuffer(pcm)
            }.onFailure { err ->
                Log.w(TAG, "Failed to play sound cue=$cue", err)
            }
        }
    }

    /**
     * Plays a single porcelain preview tone when adjusting volume or enabling sound in Settings.
     */
    fun playVolumePreview() {
        if (!soundEnabled || soundVolume <= MIN_AUDIBLE_VOLUME || !canPlayThroughCurrentAudioRoute()) return
        val now = System.currentTimeMillis()
        if (now - lastPreviewMs < 90L) return
        lastPreviewMs = now

        val isQuiet = quietEnvironment
        scope.launch {
            runCatching {
                val pcm = resolveCueBuffer(SoundCue.CURIOUS_NOTE, isQuiet)
                playPcmBuffer(pcm)
            }.onFailure { err ->
                Log.w(TAG, "Failed to play volume preview", err)
            }
        }
    }

    /**
     * Returns true when built-in speaker playback is currently suppressed because the device
     * is in silent/vibrate ringer mode and no external headphones/Bluetooth output is connected.
     */
    fun isMutedByRingerMode(): Boolean = !canPlayThroughCurrentAudioRoute()

    /**
     * Plays a material-specific acoustic tone for a collected keepsake fragment,
     * incorporating its [KeepsakeKind] material timbre, modal pitch, and seed individuality.
     */
    fun playKeepsakeTone(
        kind: KeepsakeKind,
        pitchIndex: Int,
        seed: Long = 0L
    ) {
        if (!soundEnabled || soundVolume <= MIN_AUDIBLE_VOLUME || !canPlayThroughCurrentAudioRoute()) return
        val now = System.currentTimeMillis()
        if (now - lastKeepsakeToneMs < 55L) return
        lastKeepsakeToneMs = now

        val isQuiet = quietEnvironment
        scope.launch {
            runCatching {
                val key = KeepsakeCacheKey(kind, pitchIndex, seed, isQuiet)
                val cached = synchronized(cacheLock) { keepsakeLruCache[key] }?.takeIf { isAudiblePcm(it) }
                val pcm = cached ?: TerrariumAcousticSynth.synthesizeKeepsake(
                    kind = kind,
                    pitchIndex = pitchIndex,
                    seed = seed,
                    options = AcousticRenderOptions(
                        quietEnvironment = isQuiet,
                        variationSeed = (seed * 31L) xor (pitchIndex * 131L) xor (if (isQuiet) 0x9E37L else 0x1337L)
                    )
                ).also { rendered ->
                    if (isAudiblePcm(rendered)) {
                        synchronized(cacheLock) {
                            keepsakeLruCache[key] = rendered
                        }
                    }
                }
                playPcmBuffer(pcm)
            }.onFailure { err ->
                Log.w(TAG, "Failed to play keepsake tone kind=$kind", err)
            }
        }
    }

    /** Backwards-compatible overload when only pitchIndex is supplied. */
    fun playKeepsakeTone(pitchIndex: Int) {
        playKeepsakeTone(kind = KeepsakeKind.SEASON_CRYSTAL, pitchIndex = pitchIndex, seed = pitchIndex.toLong())
    }

    fun release() {
        scope.cancel()
        synchronized(cacheLock) {
            foleyVariantPool.clear()
            lastFoleyVariantIdx.clear()
            keepsakeLruCache.clear()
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

    private fun resolveCueBuffer(cue: SoundCue, isQuiet: Boolean): ShortArray {
        if (cue !in CACHED_FOLEY_CUES) {
            val seed = System.nanoTime() xor (variationCounter.getAndIncrement() * 0x9E3779B97F4A7C15UL.toLong())
            return TerrariumAcousticSynth.synthesizeCue(
                cue = cue,
                options = AcousticRenderOptions(quietEnvironment = isQuiet, variationSeed = seed)
            )
        }

        val key = FoleyCacheKey(cue, isQuiet)
        val slotIndex: Int
        val existing: ShortArray?
        synchronized(cacheLock) {
            val pool = foleyVariantPool.getOrPut(key) { arrayOfNulls(FOLEY_VARIANTS_PER_CUE) }
            val prev = lastFoleyVariantIdx[key] ?: -1
            var pick = Random.nextInt(FOLEY_VARIANTS_PER_CUE)
            if (pick == prev) {
                pick = (pick + 1 + Random.nextInt(FOLEY_VARIANTS_PER_CUE - 1)) % FOLEY_VARIANTS_PER_CUE
            }
            lastFoleyVariantIdx[key] = pick
            slotIndex = pick
            existing = pool[pick]
        }

        if (existing != null && isAudiblePcm(existing)) return existing

        val variantSeed = (cue.ordinal.toLong() * 1009L) + (slotIndex.toLong() * 7919L) + (if (isQuiet) 31337L else 17L)
        val synthesized = TerrariumAcousticSynth.synthesizeCue(
            cue = cue,
            options = AcousticRenderOptions(quietEnvironment = isQuiet, variationSeed = variantSeed)
        )
        if (isAudiblePcm(synthesized)) {
            synchronized(cacheLock) {
                val pool = foleyVariantPool.getOrPut(key) { arrayOfNulls(FOLEY_VARIANTS_PER_CUE) }
                pool[slotIndex] = synthesized
            }
        }
        return synthesized
    }

    private fun isAudiblePcm(pcm: ShortArray): Boolean {
        if (pcm.isEmpty()) return false
        for (sample in pcm) {
            if (sample >= MIN_AUDIBLE_PCM_SAMPLE || sample <= -MIN_AUDIBLE_PCM_SAMPLE) {
                return true
            }
        }
        return false
    }

    private suspend fun playPcmBuffer(pcm: ShortArray) {
        if (!isAudiblePcm(pcm)) return
        val userVol = soundVolume.coerceIn(0f, 1f)
        if (userVol <= MIN_AUDIBLE_VOLUME) return
        if (!activeTrackSemaphore.tryAcquire()) return

        var track: AudioTrack? = null
        try {
            val rawByteSize = pcm.size * 2
            val halMinBuf = AudioTrack.getMinBufferSize(
                ACOUSTIC_SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            val rawTargetBytes = if (halMinBuf > 0) maxOf(halMinBuf, rawByteSize) else rawByteSize
            val alignedBufferBytes = if (rawTargetBytes % 2 == 0) rawTargetBytes else rawTargetBytes + 1
            val playbackBuffer = if (alignedBufferBytes > rawByteSize) {
                pcm.copyOf(alignedBufferBytes / 2)
            } else {
                pcm
            }

            val builtTrack = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(ACOUSTIC_SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(alignedBufferBytes)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            track = builtTrack

            // In MODE_STATIC, a freshly constructed AudioTrack starts in STATE_NO_STATIC_DATA
            // and transitions to STATE_INITIALIZED only AFTER write() loads the static PCM frames.
            if (builtTrack.state == AudioTrack.STATE_UNINITIALIZED) {
                Log.w(TAG, "AudioTrack creation returned STATE_UNINITIALIZED (bufBytes=$alignedBufferBytes)")
                return
            }

            val written = builtTrack.write(playbackBuffer, 0, playbackBuffer.size)
            if (written <= 0 || builtTrack.state != AudioTrack.STATE_INITIALIZED) {
                Log.w(TAG, "AudioTrack static write failed (written=$written, state=${builtTrack.state})")
                return
            }

            val perceptualGain = computePerceptualVolumeGain(userVol)
            builtTrack.setVolume(perceptualGain)
            builtTrack.play()

            // Buffer already includes +100ms trailing silence; add +300ms margin for OS/Bluetooth latency
            val durationMs = ((playbackBuffer.size * 1000L) / ACOUSTIC_SAMPLE_RATE) + BLUETOOTH_TAIL_MARGIN_MS
            delay(durationMs)
        } finally {
            track?.let {
                runCatching { it.stop() }
                runCatching { it.release() }
            }
            activeTrackSemaphore.release()
        }
    }

    companion object {
        private const val TAG = "SensoryFeedbackEngine"
        const val DEFAULT_SOUND_VOLUME = 0.78f
        private const val MIN_AUDIBLE_VOLUME = 0.01f
        private const val MIN_AUDIBLE_PCM_SAMPLE = 32
        private const val MAX_CONCURRENT_TRACKS = 3
        private const val FOLEY_VARIANTS_PER_CUE = 3
        private const val MAX_KEEPSAKE_CACHE_ENTRIES = 16
        private const val BLUETOOTH_TAIL_MARGIN_MS = 300L

        /**
         * Perceptual gain mapping for AudioTrack.setVolume (0.0f..1.0f):
         * provides smooth precision at quiet settings while reaching full 1.0f headroom at max.
         */
        internal fun computePerceptualVolumeGain(volume: Float): Float {
            val v = volume.coerceIn(0f, 1f)
            if (v <= MIN_AUDIBLE_VOLUME) return 0f
            return (v * v * 0.50f + v * 0.50f).coerceIn(0.02f, 1.0f)
        }

        private val CACHED_FOLEY_CUES = setOf(
            SoundCue.GLASS_KNOCK,
            SoundCue.GLASS_TOUCH,
            SoundCue.MOCHI_BOUNCE,
            SoundCue.SOFT_PET_RUSTLE,
            SoundCue.FOG_WIPE_SIGH,
            SoundCue.SOFT_GIGGLE_FLUTTER,
            SoundCue.DEW_SETTLE,
            SoundCue.WATER_DROP,
            SoundCue.BUBBLE_POP,
            SoundCue.SOFT_WOOD_BOUNCE
        )
    }
}
