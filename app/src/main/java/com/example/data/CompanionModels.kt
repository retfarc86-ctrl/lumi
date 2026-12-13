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

enum class SanctuaryMode {
    HOME,
    FEED,
    PLAY,
    MEMORIES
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

data class LumiThought(
    val id: Long = System.nanoTime(),
    val symbol: ThoughtSymbol,
    val intent: MindIntent,
    val gazeTarget: MindGazeTarget,
    val energyLevel: Float,
    val hesitationSeconds: Float,
    val quietImpression: String
)

sealed interface LumiMindUiState {
    data object Idle : LumiMindUiState
    data object Thinking : LumiMindUiState
    data class Active(val thought: LumiThought) : LumiMindUiState
    data class Error(val message: String) : LumiMindUiState
}

enum class PersonalityArchetype(@StringRes val labelRes: Int) {
    SPROUTING(R.string.personality_sprouting),
    AFFECTIONATE(R.string.personality_affectionate),
    CURIOUS(R.string.personality_curious),
    SERENE(R.string.personality_serene),
    HARMONIOUS(R.string.personality_harmonious)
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

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
