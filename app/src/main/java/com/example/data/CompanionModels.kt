package com.example.data

import androidx.annotation.Keep
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import com.example.R
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import kotlin.math.max
import kotlin.math.min

enum class AuraColor(
    @StringRes val labelRes: Int,
    val bodyCore: Color,
    val bodyEdge: Color,
    val eyeGlow: Color,
    val haloGlow: Color,
    val cheekBlush: Color
) {
    MOONBEAM(
        labelRes = R.string.aura_moonbeam,
        bodyCore = Color(0xFF247BFF),
        bodyEdge = Color(0xFF77BDFF),
        eyeGlow = Color(0xFFFFFFFF),
        haloGlow = Color(0xFF5FA8FF),
        cheekBlush = Color(0xFFFF9BB8)
    ),
    SKY_CYAN(
        labelRes = R.string.aura_sky_cyan,
        bodyCore = Color(0xFF0FA8F5),
        bodyEdge = Color(0xFF7BE4FF),
        eyeGlow = Color(0xFFFFFFFF),
        haloGlow = Color(0xFF4FD4FF),
        cheekBlush = Color(0xFFFFA6C1)
    ),
    PEACH_GLOW(
        labelRes = R.string.aura_peach_glow,
        bodyCore = Color(0xFFFF7A9E),
        bodyEdge = Color(0xFFFFBFD1),
        eyeGlow = Color(0xFFFFFFFF),
        haloGlow = Color(0xFFFF98B5),
        cheekBlush = Color(0xFFFF5C8A)
    ),
    LAVENDER(
        labelRes = R.string.aura_lavender,
        bodyCore = Color(0xFF7B6BFF),
        bodyEdge = Color(0xFFC0B6FF),
        eyeGlow = Color(0xFFFFFFFF),
        haloGlow = Color(0xFF9C90FF),
        cheekBlush = Color(0xFFFFA4CB)
    ),
    MINT_DEW(
        labelRes = R.string.aura_mint_dew,
        bodyCore = Color(0xFF22C59B),
        bodyEdge = Color(0xFF8BEFD5),
        eyeGlow = Color(0xFFFFFFFF),
        haloGlow = Color(0xFF56DFBA),
        cheekBlush = Color(0xFFFFA8B8)
    );

    companion object {
        fun fromRaw(raw: String): AuraColor =
            entries.firstOrNull { it.name == raw } ?: MOONBEAM
    }
}

enum class LightCharm(
    @StringRes val labelRes: Int,
    @StringRes val unlockHintRes: Int
) {
    NONE(
        labelRes = R.string.charm_none,
        unlockHintRes = R.string.charm_unlock_default
    ),
    DEW_DROP(
        labelRes = R.string.charm_dew_drop,
        unlockHintRes = R.string.charm_unlock_default
    ),
    STAR_CROWN(
        labelRes = R.string.charm_star_crown,
        unlockHintRes = R.string.charm_unlock_star_crown
    ),
    CRESCENT_HALO(
        labelRes = R.string.charm_crescent_halo,
        unlockHintRes = R.string.charm_unlock_crescent
    ),
    FIREFLY_RING(
        labelRes = R.string.charm_firefly_ring,
        unlockHintRes = R.string.charm_unlock_firefly
    );

    companion object {
        fun fromRaw(raw: String): LightCharm =
            entries.firstOrNull { it.name == raw } ?: NONE
    }
}

enum class MemoryCategory {
    MILESTONE,
    FEED,
    PLAY,
    PET,
    NOTE;

    companion object {
        fun fromRaw(raw: String): MemoryCategory =
            entries.firstOrNull { it.name == raw } ?: NOTE
    }
}

enum class TreatItem(
    @StringRes val nameRes: Int,
    val fullnessGain: Int,
    val happinessGain: Int,
    val bondExpGain: Int,
    val primaryColor: Color,
    val accentColor: Color,
    val memoryVerb: String
) {
    STAR_DROP(
        nameRes = R.string.treat_star_drop,
        fullnessGain = 18,
        happinessGain = 12,
        bondExpGain = 14,
        primaryColor = Color(0xFFFFE58F),
        accentColor = Color(0xFFFFB84D),
        memoryVerb = "ほしのドロップをきらきら味わった"
    ),
    MOON_JELLY(
        nameRes = R.string.treat_moon_jelly,
        fullnessGain = 24,
        happinessGain = 15,
        bondExpGain = 18,
        primaryColor = Color(0xFF8CEEFF),
        accentColor = Color(0xFF5AB8FF),
        memoryVerb = "ぷるぷるのつきみゼリーをおいしく食べた"
    ),
    PRISM_RAMUNE(
        nameRes = R.string.treat_prism_ramune,
        fullnessGain = 14,
        happinessGain = 22,
        bondExpGain = 16,
        primaryColor = Color(0xFFFFB7D5),
        accentColor = Color(0xFFC7A4FF),
        memoryVerb = "にじいろラムネでしゅわっとごきげんになった"
    ),
    WARM_MILK(
        nameRes = R.string.treat_warm_milk,
        fullnessGain = 28,
        happinessGain = 16,
        bondExpGain = 20,
        primaryColor = Color(0xFFFFF5E4),
        accentColor = Color(0xFFFFD1A9),
        memoryVerb = "あったかミルク玉でほっこり満たされた"
    )
}

enum class PlayToy(@StringRes val labelRes: Int) {
    LIGHT_BALL(R.string.toy_light_ball),
    BUBBLES(R.string.toy_bubbles),
    FIREFLY_CHASE(R.string.toy_firefly_chase)
}

enum class TimeOfDayPhase(@StringRes val labelRes: Int) {
    MORNING(R.string.time_morning),
    DAY(R.string.time_day),
    DUSK(R.string.time_dusk),
    NIGHT(R.string.time_night);

    companion object {
        fun fromHour(hourOfDay: Int): TimeOfDayPhase = when (hourOfDay) {
            in 5..10 -> MORNING
            in 11..16 -> DAY
            in 17..20 -> DUSK
            else -> NIGHT
        }
    }
}

enum class TimeOfDayPreference(@StringRes val labelRes: Int) {
    AUTO(R.string.time_auto),
    MORNING(R.string.time_morning),
    DAY(R.string.time_day),
    DUSK(R.string.time_dusk),
    NIGHT(R.string.time_night);

    fun next(): TimeOfDayPreference = entries[(ordinal + 1) % entries.size]

    fun resolvePhase(currentHour: Int): TimeOfDayPhase = when (this) {
        AUTO -> TimeOfDayPhase.fromHour(currentHour)
        MORNING -> TimeOfDayPhase.MORNING
        DAY -> TimeOfDayPhase.DAY
        DUSK -> TimeOfDayPhase.DUSK
        NIGHT -> TimeOfDayPhase.NIGHT
    }
}

enum class WeatherAmbience(@StringRes val labelRes: Int) {
    CLEAR(R.string.weather_clear),
    GENTLE_RAIN(R.string.weather_rain),
    SAKURA(R.string.weather_sakura),
    FIREFLY_BREEZE(R.string.weather_firefly),
    AUTUMN_LEAVES(R.string.weather_autumn),
    WINTER_SNOW(R.string.weather_snow);

    companion object {
        fun fromMonth(monthZeroBased: Int): WeatherAmbience = when (monthZeroBased) {
            in 2..4 -> SAKURA          // Mar - May
            in 5..7 -> FIREFLY_BREEZE  // Jun - Aug
            in 8..10 -> AUTUMN_LEAVES  // Sep - Nov
            else -> WINTER_SNOW        // Dec - Feb
        }
    }
}

enum class WeatherAmbiencePreference(@StringRes val labelRes: Int) {
    AUTO(R.string.weather_auto),
    CLEAR(R.string.weather_clear),
    GENTLE_RAIN(R.string.weather_rain),
    SAKURA(R.string.weather_sakura),
    FIREFLY_BREEZE(R.string.weather_firefly),
    AUTUMN_LEAVES(R.string.weather_autumn),
    WINTER_SNOW(R.string.weather_snow);

    fun resolve(monthZeroBased: Int): WeatherAmbience = when (this) {
        AUTO -> WeatherAmbience.fromMonth(monthZeroBased)
        CLEAR -> WeatherAmbience.CLEAR
        GENTLE_RAIN -> WeatherAmbience.GENTLE_RAIN
        SAKURA -> WeatherAmbience.SAKURA
        FIREFLY_BREEZE -> WeatherAmbience.FIREFLY_BREEZE
        AUTUMN_LEAVES -> WeatherAmbience.AUTUMN_LEAVES
        WINTER_SNOW -> WeatherAmbience.WINTER_SNOW
    }

    companion object {
        fun fromRaw(raw: String): WeatherAmbiencePreference =
            entries.firstOrNull { it.name == raw.uppercase() } ?: AUTO
    }
}

enum class CompanionRhythmTab(@StringRes val labelRes: Int) {
    CLOCK(R.string.rhythm_tab_clock),
    FOCUS(R.string.rhythm_tab_focus),
    BREATHE(R.string.rhythm_tab_breathe)
}

enum class FocusPreset(
    @StringRes val labelRes: Int,
    val minutes: Int,
    val isBreak: Boolean = false
) {
    SHORT_15(R.string.focus_preset_15, 15, false),
    POMODORO_25(R.string.focus_preset_25, 25, false),
    DEEP_45(R.string.focus_preset_45, 45, false),
    BREAK_5(R.string.focus_preset_break, 5, true)
}

data class FocusTimerUiState(
    val preset: FocusPreset = FocusPreset.POMODORO_25,
    val totalSeconds: Int = FocusPreset.POMODORO_25.minutes * 60,
    val remainingSeconds: Int = FocusPreset.POMODORO_25.minutes * 60,
    val isRunning: Boolean = false,
    val completedCelebration: Boolean = false,
    val todayFocusMinutes: Int = 0,
    val todayFocusSessions: Int = 0
) {
    val progressFraction: Float
        get() = if (totalSeconds <= 0) 0f
        else ((totalSeconds - remainingSeconds).toFloat() / totalSeconds.toFloat()).coerceIn(0f, 1f)
}

enum class BreathingPattern(
    @StringRes val labelRes: Int,
    val inhaleSec: Int,
    val holdSec: Int,
    val exhaleSec: Int,
    val defaultCycles: Int = 4
) {
    CALM_4_2_6(R.string.breathe_pattern_calm, 4, 2, 6, 4),
    SLEEP_4_7_8(R.string.breathe_pattern_sleep, 4, 7, 8, 4)
}

enum class BreathingPhase(@StringRes val labelRes: Int) {
    INHALE(R.string.breathe_phase_inhale),
    HOLD(R.string.breathe_phase_hold),
    EXHALE(R.string.breathe_phase_exhale)
}

data class BreathingGuideUiState(
    val pattern: BreathingPattern = BreathingPattern.CALM_4_2_6,
    val isRunning: Boolean = false,
    val phase: BreathingPhase = BreathingPhase.INHALE,
    val phaseProgress: Float = 0f,
    val phaseSecondsLeft: Int = 4,
    val currentCycle: Int = 1,
    val totalCycles: Int = 4,
    val completedCelebration: Boolean = false,
    val todayBreathingSessions: Int = 0
)

data class InkDissolvePulse(
    val id: Long = System.nanoTime(),
    val normX: Float = 0.5f,
    val normY: Float = 0.24f,
    val isMajorTick: Boolean = false,
    val isUserTap: Boolean = false
)

enum class SanctuaryMode {
    HOME,
    FEED,
    PLAY,
    MEMORIES
}

enum class HabitatActivity {
    WANDER_DRIFT,
    CHASE_MOTE,
    CORNER_REST,
    CURIOUS_INSPECT,
    CHARGING_SIP,
    LAMP_COMPANION,
    SHADOW_PLAY,
    GLASS_PEEK
}

enum class TerrariumSheet {
    NONE,
    KEEPSAKE_SHELF,
    SETTINGS,
    PEEK_SETTINGS
}

enum class CompanionMood(@StringRes val labelRes: Int) {
    BLISSFUL(R.string.mood_blissful),
    HAPPY(R.string.mood_happy),
    CALM(R.string.mood_calm),
    HUNGRY(R.string.mood_hungry),
    SLEEPY(R.string.mood_sleepy),
    PLAYFUL(R.string.mood_playful)
}

enum class ThoughtSymbol {
    HEART,
    STAR,
    TREAT,
    PLAY,
    FIREFLY,
    MOON,
    QUESTION,
    MUSIC,
    SPARKLE,
    REST;

    companion object {
        fun fromRaw(raw: String): ThoughtSymbol =
            entries.firstOrNull { it.name == raw.uppercase() } ?: SPARKLE
    }
}

enum class MindIntent {
    OBSERVE_CURIOUSLY,
    SEEK_AFFECTION,
    CRAVE_TREAT,
    INVITE_PLAY,
    HESITATE_THEN_APPROACH,
    DAYDREAM,
    COZY_REST,
    JOYFUL_WIGGLE;

    companion object {
        fun fromRaw(raw: String): MindIntent =
            entries.firstOrNull { it.name == raw.uppercase() } ?: DAYDREAM
    }
}

enum class MindGazeTarget {
    USER,
    FEED_DOCK,
    PLAY_DOCK,
    SKY,
    SIDE_PEEK,
    SOFT_DOWN;

    companion object {
        fun fromRaw(raw: String): MindGazeTarget =
            entries.firstOrNull { it.name == raw.uppercase() } ?: USER
    }
}

enum class GrowthStage(
    val stageNumber: Int,
    val minLevel: Long,
    @StringRes val labelRes: Int,
    @StringRes val descRes: Int
) {
    SPROUT(
        stageNumber = 1,
        minLevel = 1L,
        labelRes = R.string.growth_stage_sprout,
        descRes = R.string.growth_stage_sprout_desc
    ),
    GLOW(
        stageNumber = 2,
        minLevel = 2L,
        labelRes = R.string.growth_stage_glow,
        descRes = R.string.growth_stage_glow_desc
    ),
    RADIANT(
        stageNumber = 3,
        minLevel = 4L,
        labelRes = R.string.growth_stage_radiant,
        descRes = R.string.growth_stage_radiant_desc
    ),
    ASTRAL(
        stageNumber = 4,
        minLevel = 7L,
        labelRes = R.string.growth_stage_astral,
        descRes = R.string.growth_stage_astral_desc
    );

    fun nextStage(): GrowthStage? = entries.getOrNull(ordinal + 1)

    companion object {
        fun fromBondLevel(bondLevel: Long): GrowthStage = when {
            bondLevel >= ASTRAL.minLevel -> ASTRAL
            bondLevel >= RADIANT.minLevel -> RADIANT
            bondLevel >= GLOW.minLevel -> GLOW
            else -> SPROUT
        }

        fun fromRaw(raw: String): GrowthStage =
            entries.firstOrNull { it.name == raw.uppercase() } ?: SPROUT
    }
}

enum class LumiGesture(
    @StringRes val labelRes: Int,
    val requiredStage: GrowthStage,
    val durationSec: Float
) {
    CURIOUS_LEAN(
        labelRes = R.string.gesture_curious_lean,
        requiredStage = GrowthStage.SPROUT,
        durationSec = 1.55f
    ),
    NOD_YES(
        labelRes = R.string.gesture_nod_yes,
        requiredStage = GrowthStage.GLOW,
        durationSec = 1.35f
    ),
    SHY_SNUGGLE(
        labelRes = R.string.gesture_shy_snuggle,
        requiredStage = GrowthStage.GLOW,
        durationSec = 1.75f
    ),
    TWIRL_DANCE(
        labelRes = R.string.gesture_twirl_dance,
        requiredStage = GrowthStage.RADIANT,
        durationSec = 1.45f
    ),
    STAR_HOP(
        labelRes = R.string.gesture_star_hop,
        requiredStage = GrowthStage.RADIANT,
        durationSec = 1.50f
    ),
    COMFORT_GLOW(
        labelRes = R.string.gesture_comfort_glow,
        requiredStage = GrowthStage.ASTRAL,
        durationSec = 2.15f
    ),
    CHEER_BOUNCE(
        labelRes = R.string.gesture_cheer_bounce,
        requiredStage = GrowthStage.SPROUT,
        durationSec = 2.05f
    );

    companion object {
        fun fromRaw(raw: String): LumiGesture? =
            entries.firstOrNull { it.name == raw.uppercase() }
    }
}

enum class VoiceEmotion(
    @StringRes val labelRes: Int,
    val accentColor: Color
) {
    WARM_AFFECTION(
        labelRes = R.string.emotion_warm_affection,
        accentColor = Color(0xFFFF8DAA)
    ),
    CHEERFUL_PLAY(
        labelRes = R.string.emotion_cheerful_play,
        accentColor = Color(0xFFFFC857)
    ),
    CURIOUS_WONDER(
        labelRes = R.string.emotion_curious_wonder,
        accentColor = Color(0xFF4FB8FF)
    ),
    GENTLE_COMFORT(
        labelRes = R.string.emotion_gentle_comfort,
        accentColor = Color(0xFFFFB88C)
    ),
    SLEEPY_SOOTHE(
        labelRes = R.string.emotion_sleepy_soothe,
        accentColor = Color(0xFF9B95FF)
    ),
    SURPRISED_DELIGHT(
        labelRes = R.string.emotion_surprised_delight,
        accentColor = Color(0xFF5CE1C6)
    ),
    ENCOURAGE_CHEER(
        labelRes = R.string.emotion_encourage_cheer,
        accentColor = Color(0xFFFFD86B)
    );

    companion object {
        fun fromRaw(raw: String): VoiceEmotion? =
            entries.firstOrNull { it.name == raw.uppercase() }
    }
}

data class GestureTriggerEvent(
    val id: Long = System.nanoTime(),
    val gesture: LumiGesture,
    val emotion: VoiceEmotion? = null
)

data class LumiThought(
    val id: Long = System.nanoTime(),
    val symbol: ThoughtSymbol,
    val intent: MindIntent,
    val gazeTarget: MindGazeTarget,
    val energyLevel: Float,
    val hesitationSeconds: Float,
    val quietImpression: String,
    val voiceEmotion: VoiceEmotion? = null,
    val gestureCue: LumiGesture? = null
)

sealed interface LumiMindUiState {
    data object Idle : LumiMindUiState
    data object Thinking : LumiMindUiState
    data class Active(val thought: LumiThought) : LumiMindUiState
    data class Error(val message: String) : LumiMindUiState
}

enum class PersonalityArchetype(
    @StringRes val labelRes: Int,
    @StringRes val motifDescRes: Int
) {
    SPROUTING(R.string.personality_sprouting, R.string.evolution_motif_sprouting),
    AFFECTIONATE(R.string.personality_affectionate, R.string.evolution_motif_affectionate),
    CURIOUS(R.string.personality_curious, R.string.evolution_motif_curious),
    SERENE(R.string.personality_serene, R.string.evolution_motif_serene),
    HARMONIOUS(R.string.personality_harmonious, R.string.evolution_motif_harmonious);

    companion object {
        fun fromRaw(raw: String): PersonalityArchetype =
            entries.firstOrNull { it.name == raw.uppercase() } ?: SPROUTING
    }
}

@Keep
@IgnoreExtraProperties
data class CompanionProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "ルミ",
    val auraColor: String = AuraColor.MOONBEAM.name,
    val fullness: Long = 85L,
    val happiness: Long = 85L,
    val bondExp: Long = 0L,
    val bondLevel: Long = 1L,
    val petCount: Long = 0L,
    val feedCount: Long = 0L,
    val playCount: Long = 0L,
    val affectionTrait: Long = 20L,
    val curiosityTrait: Long = 20L,
    val calmTrait: Long = 20L,
    val favoriteTreat: String = "",
    val equippedCharm: String = LightCharm.NONE.name,
    val usualVisitPhase: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val lastInteractionAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun resolvedAura(): AuraColor = AuraColor.fromRaw(auraColor)

    fun resolvedCharm(): LightCharm = LightCharm.fromRaw(equippedCharm)

    fun growthStage(): GrowthStage = GrowthStage.fromBondLevel(bondLevel)

    fun isGestureUnlocked(gesture: LumiGesture): Boolean =
        growthStage().stageNumber >= gesture.requiredStage.stageNumber

    fun unlockedGestures(): List<LumiGesture> =
        LumiGesture.entries.filter { isGestureUnlocked(it) }

    fun levelsUntilNextStage(): Int? {
        val next = growthStage().nextStage() ?: return null
        return (next.minLevel - bondLevel).coerceAtLeast(1L).toInt()
    }

    fun stageProgressFraction(): Float {
        val stage = growthStage()
        val next = stage.nextStage() ?: return 1f
        val spanLevels = (next.minLevel - stage.minLevel).coerceAtLeast(1L)
        val totalSpanExp = spanLevels * 100L
        val currentStageStartExp = (stage.minLevel - 1L) * 100L
        val progressExp = (bondExp - currentStageStartExp).coerceAtLeast(0L)
        return (progressExp.toFloat() / totalSpanExp.toFloat()).coerceIn(0f, 1f)
    }

    fun isCharmUnlocked(charm: LightCharm): Boolean = when (charm) {
        LightCharm.NONE, LightCharm.DEW_DROP -> true
        LightCharm.STAR_CROWN -> bondLevel >= 2L || feedCount >= 3L
        LightCharm.CRESCENT_HALO -> petCount >= 5L || calmTrait >= 28L
        LightCharm.FIREFLY_RING -> playCount >= 3L || curiosityTrait >= 28L
    }

    fun resolvedUsualVisitPhase(): TimeOfDayPhase? =
        TimeOfDayPhase.entries.firstOrNull { it.name == usualVisitPhase }

    fun resolvedFavoriteTreat(): TreatItem? =
        TreatItem.entries.firstOrNull { it.name == favoriteTreat }

    fun personalityArchetype(): PersonalityArchetype {
        val a = affectionTrait.coerceIn(0L, 100L)
        val c = curiosityTrait.coerceIn(0L, 100L)
        val s = calmTrait.coerceIn(0L, 100L)
        val totalGrowth = (a - 20L).coerceAtLeast(0L) +
            (c - 20L).coerceAtLeast(0L) +
            (s - 20L).coerceAtLeast(0L)
        if (totalGrowth < 6L) return PersonalityArchetype.SPROUTING
        val maxVal = maxOf(a, c, s)
        val minVal = minOf(a, c, s)
        if (maxVal - minVal <= 5L) return PersonalityArchetype.HARMONIOUS
        return when (maxVal) {
            a -> PersonalityArchetype.AFFECTIONATE
            c -> PersonalityArchetype.CURIOUS
            else -> PersonalityArchetype.SERENE
        }
    }

    /**
     * Gentle non-punishing time drift: drops softly over hours, never reaches zero distress.
     */
    fun effectiveFullness(nowMillis: Long = System.currentTimeMillis()): Int {
        val lastMs = lastInteractionAt?.toDate()?.time ?: nowMillis
        val elapsedHours = max(0L, nowMillis - lastMs) / 3_600_000.0
        val gentleDrift = (elapsedHours * 3.0).toInt()
        return max(25, min(100, fullness.toInt() - gentleDrift))
    }

    fun effectiveHappiness(nowMillis: Long = System.currentTimeMillis()): Int {
        val lastMs = lastInteractionAt?.toDate()?.time ?: nowMillis
        val elapsedHours = max(0L, nowMillis - lastMs) / 3_600_000.0
        val gentleDrift = (elapsedHours * 2.0).toInt()
        return max(35, min(100, happiness.toInt() - gentleDrift))
    }

    fun isGentlySleepy(nowMillis: Long = System.currentTimeMillis()): Boolean {
        val lastMs = lastInteractionAt?.toDate()?.time ?: nowMillis
        val elapsedHours = max(0L, nowMillis - lastMs) / 3_600_000.0
        return elapsedHours >= 6.0
    }

    fun deriveMood(activeMode: SanctuaryMode, nowMillis: Long = System.currentTimeMillis()): CompanionMood {
        if (activeMode == SanctuaryMode.PLAY) return CompanionMood.PLAYFUL
        val effFull = effectiveFullness(nowMillis)
        val effHappy = effectiveHappiness(nowMillis)
        return when {
            isGentlySleepy(nowMillis) -> CompanionMood.SLEEPY
            effFull < 48 -> CompanionMood.HUNGRY
            effHappy >= 88 && effFull >= 75 -> CompanionMood.BLISSFUL
            effHappy >= 68 -> CompanionMood.HAPPY
            else -> CompanionMood.CALM
        }
    }

    fun daysTogether(nowMillis: Long = System.currentTimeMillis()): Int {
        val startMs = createdAt?.toDate()?.time ?: nowMillis
        val diffDays = max(0L, nowMillis - startMs) / 86_400_000L
        return diffDays.toInt() + 1
    }

    fun levelProgressFraction(): Float {
        val expPerLevel = 100L
        return ((bondExp % expPerLevel).toFloat() / expPerLevel.toFloat()).coerceIn(0f, 1f)
    }
}

@Keep
@IgnoreExtraProperties
data class MemoryEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val category: String = MemoryCategory.NOTE.name,
    val message: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    fun resolvedCategory(): MemoryCategory = MemoryCategory.fromRaw(category)
}

enum class KeepsakeKind {
    DAWN_DEW,
    NOON_PRISM,
    DUSK_PETAL,
    MIDNIGHT_STAR,
    CHARGE_AMBER,
    LAMP_EMBER,
    SEASON_CRYSTAL;

    companion object {
        fun fromRaw(raw: String): KeepsakeKind =
            entries.firstOrNull { it.name == raw.uppercase() } ?: DAWN_DEW
    }
}

@Keep
@IgnoreExtraProperties
data class KeepsakeEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val kind: String = KeepsakeKind.DAWN_DEW.name,
    val seed: Long = 0L,
    val tonePitchIndex: Long = 0L,
    @ServerTimestamp val collectedAt: Timestamp? = null
) {
    fun resolvedKind(): KeepsakeKind = KeepsakeKind.fromRaw(kind)

    fun resolvedCollectedMillis(fallbackMillis: Long): Long =
        collectedAt?.toDate()?.time ?: fallbackMillis
}

data class GroundKeepsakeDrop(
    val kind: KeepsakeKind,
    val seed: Long,
    val tonePitchIndex: Long,
    val normX: Float,
    val droppedAtMillis: Long
)

data class RhythmExposureProfile(
    val morningWeight: Float = 0.25f,
    val dayWeight: Float = 0.25f,
    val duskWeight: Float = 0.25f,
    val nightWeight: Float = 0.25f,
    val lampMinutes: Float = 0f,
    val sessionCount: Int = 0
)

data class LivingTintProfile(
    val bodyCore: Color,
    val bodyEdge: Color,
    val haloGlow: Color,
    val cheekBlush: Color,
    val dyeStrength: Float = 0f
)

data class LivingHabitProfile(
    val inspectDelayScale: Float = 1f,
    val approachProximityScale: Float = 1f,
    val chaseMoteBias: Float = 1f,
    val cornerRestBias: Float = 1f,
    val affectionateBias: Float = 1f
)

enum class TactileHabitKind {
    HEAD_PAT,
    HUG,
    TRAIL,
    CALM_STAY
}

/**
 * Quietly remembers where Lumi feels most comfortable resting or being petted,
 * strictly clamped inside the safe central habitat zone (away from edges, bottom-right dot,
 * and bottom-center charging port).
 */
data class FavoriteNookProfile(
    val normX: Float = 0.48f,
    val normY: Float = 0.48f,
    val sampleCount: Int = 0,
    val headPatAffinity: Float = 0.34f,
    val hugAffinity: Float = 0.33f,
    val trailAffinity: Float = 0.33f
) {
    fun hasLearnedSpot(): Boolean = sampleCount >= 3

    fun clamped(): FavoriteNookProfile = copy(
        normX = normX.coerceIn(SAFE_MIN_X, SAFE_MAX_X),
        normY = normY.coerceIn(SAFE_MIN_Y, SAFE_MAX_Y),
        headPatAffinity = headPatAffinity.coerceIn(0f, 1f),
        hugAffinity = hugAffinity.coerceIn(0f, 1f),
        trailAffinity = trailAffinity.coerceIn(0f, 1f)
    )

    companion object {
        const val SAFE_MIN_X = 0.22f
        const val SAFE_MAX_X = 0.72f
        const val SAFE_MIN_Y = 0.34f
        const val SAFE_MAX_Y = 0.64f
    }
}

private fun blendTintColor(base: Color, target: Color, fraction: Float): Color {
    val t = fraction.coerceIn(0f, 1f)
    return Color(
        red = base.red + (target.red - base.red) * t,
        green = base.green + (target.green - base.green) * t,
        blue = base.blue + (target.blue - base.blue) * t,
        alpha = base.alpha + (target.alpha - base.alpha) * t
    )
}

/**
 * Computes Lumi's gradual living tint from base aura + multi-week circadian rhythm,
 * lamp time, and quiet personality leanings. Strictly capped at <= 28% shift so Lumi's
 * base color always feels natural and subtly refracted rather than sharply overwritten.
 */
fun computeLivingTint(
    profile: CompanionProfile,
    exposure: RhythmExposureProfile,
    nowMillis: Long = System.currentTimeMillis()
): LivingTintProfile {
    val base = profile.resolvedAura()
    val wSum = (exposure.morningWeight + exposure.dayWeight + exposure.duskWeight + exposure.nightWeight)
        .coerceAtLeast(0.001f)
    val wMorning = (exposure.morningWeight / wSum).coerceIn(0f, 1f)
    val wDay = (exposure.dayWeight / wSum).coerceIn(0f, 1f)
    val wDusk = (exposure.duskWeight / wSum).coerceIn(0f, 1f)
    val wNight = (exposure.nightWeight / wSum).coerceIn(0f, 1f)

    // Weighted circadian light color targets
    val morningCore = Color(0xFF7AD9FF)
    val dayCore = Color(0xFF4CC6FF)
    val duskCore = Color(0xFFFFA58A)
    val nightCore = Color(0xFF7B84FF)

    val morningEdge = Color(0xFFD6F4FF)
    val dayEdge = Color(0xFFC4ECFF)
    val duskEdge = Color(0xFFFFD8C4)
    val nightEdge = Color(0xFFC7CCFF)

    val morningHalo = Color(0xFF9EE8FF)
    val dayHalo = Color(0xFF7CD9FF)
    val duskHalo = Color(0xFFFFBD9E)
    val nightHalo = Color(0xFF9DA5FF)

    var targetCore = Color(
        red = morningCore.red * wMorning + dayCore.red * wDay + duskCore.red * wDusk + nightCore.red * wNight,
        green = morningCore.green * wMorning + dayCore.green * wDay + duskCore.green * wDusk + nightCore.green * wNight,
        blue = morningCore.blue * wMorning + dayCore.blue * wDay + duskCore.blue * wDusk + nightCore.blue * wNight,
        alpha = 1f
    )
    var targetEdge = Color(
        red = morningEdge.red * wMorning + dayEdge.red * wDay + duskEdge.red * wDusk + nightEdge.red * wNight,
        green = morningEdge.green * wMorning + dayEdge.green * wDay + duskEdge.green * wDusk + nightEdge.green * wNight,
        blue = morningEdge.blue * wMorning + dayEdge.blue * wDay + duskEdge.blue * wDusk + nightEdge.blue * wNight,
        alpha = 1f
    )
    var targetHalo = Color(
        red = morningHalo.red * wMorning + dayHalo.red * wDay + duskHalo.red * wDusk + nightHalo.red * wNight,
        green = morningHalo.green * wMorning + dayHalo.green * wDay + duskHalo.green * wDusk + nightHalo.green * wNight,
        blue = morningHalo.blue * wMorning + dayHalo.blue * wDay + duskHalo.blue * wDusk + nightHalo.blue * wNight,
        alpha = 1f
    )

    // Soft candle-amber warmth if user often rests together with Lamp mode
    val lampWarmth = (exposure.lampMinutes / 65f).coerceIn(0f, 0.45f)
    if (lampWarmth > 0.01f) {
        targetCore = blendTintColor(targetCore, Color(0xFFFFBE82), lampWarmth)
        targetEdge = blendTintColor(targetEdge, Color(0xFFFFE5BE), lampWarmth)
        targetHalo = blendTintColor(targetHalo, Color(0xFFFFCF96), lampWarmth)
    }

    // Subtle personality refraction
    val affectionBoost = ((profile.affectionTrait - 20L).coerceAtLeast(0L) / 80f).coerceIn(0f, 1f)
    val calmBoost = ((profile.calmTrait - 20L).coerceAtLeast(0L) / 80f).coerceIn(0f, 1f)
    val targetCheek = blendTintColor(
        base.cheekBlush,
        Color(0xFFFF88AC),
        (affectionBoost * 0.45f + wDusk * 0.25f).coerceIn(0f, 0.55f)
    )
    if (calmBoost > 0.05f) {
        targetHalo = blendTintColor(targetHalo, Color(0xFFBAC6FF), calmBoost * 0.22f)
    }

    // Maturity ramps smoothly across days, sessions, and care interactions, capped strictly at 28%
    val daysFactor = ((profile.daysTogether(nowMillis) - 1) / 21f).coerceIn(0f, 1f)
    val sessionFactor = (exposure.sessionCount / 24f).coerceIn(0f, 1f)
    val interactionFactor = ((profile.petCount + profile.feedCount + profile.playCount) / 40f).coerceIn(0f, 1f)
    val lampFactor = (exposure.lampMinutes / 40f).coerceIn(0f, 1f)
    val maturity = (daysFactor * 0.35f + sessionFactor * 0.35f + interactionFactor * 0.18f + lampFactor * 0.12f)
        .coerceIn(0f, 1f)
    val dyeStrength = (0.04f + maturity * 0.24f).coerceIn(0f, 0.28f)

    return LivingTintProfile(
        bodyCore = blendTintColor(base.bodyCore, targetCore, dyeStrength),
        bodyEdge = blendTintColor(base.bodyEdge, targetEdge, dyeStrength * 0.92f),
        haloGlow = blendTintColor(base.haloGlow, targetHalo, dyeStrength * 1.05f),
        cheekBlush = blendTintColor(base.cheekBlush, targetCheek, dyeStrength),
        dyeStrength = dyeStrength
    )
}

/**
 * Computes Lumi's gradual behavioral habits (approach distance, inspection pause,
 * mote chasing vs quiet corner resting) from lived rhythm and traits.
 */
fun computeLivingHabits(
    profile: CompanionProfile,
    exposure: RhythmExposureProfile
): LivingHabitProfile {
    val affection = ((profile.affectionTrait - 20L).coerceAtLeast(0L) / 80f).coerceIn(0f, 1f)
    val curiosity = ((profile.curiosityTrait - 20L).coerceAtLeast(0L) / 80f).coerceIn(0f, 1f)
    val calm = ((profile.calmTrait - 20L).coerceAtLeast(0L) / 80f).coerceIn(0f, 1f)
    val nightAndLamp = ((exposure.nightWeight - 0.25f).coerceAtLeast(0f) * 1.4f +
        (exposure.lampMinutes / 90f).coerceIn(0f, 0.5f)).coerceIn(0f, 1f)

    // Higher affection => shorter shy hesitation and closer approach; higher calm => lingering gaze
    val inspectDelayScale = (1.06f - affection * 0.32f + calm * 0.14f).coerceIn(0.72f, 1.24f)
    val approachProximityScale = (1.08f - affection * 0.34f + calm * 0.08f).coerceIn(0.70f, 1.18f)
    val chaseMoteBias = (0.94f + curiosity * 0.44f - nightAndLamp * 0.16f).coerceIn(0.76f, 1.42f)
    val cornerRestBias = (0.92f + calm * 0.28f + nightAndLamp * 0.24f - curiosity * 0.12f).coerceIn(0.78f, 1.44f)
    val affectionateBias = (0.95f + affection * 0.42f).coerceIn(0.85f, 1.40f)

    return LivingHabitProfile(
        inspectDelayScale = inspectDelayScale,
        approachProximityScale = approachProximityScale,
        chaseMoteBias = chaseMoteBias,
        cornerRestBias = cornerRestBias,
        affectionateBias = affectionateBias
    )
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
