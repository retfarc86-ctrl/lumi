package com.example.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.exp
import kotlin.math.pow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Relational stance shaping how Lumi receives user stimuli without ever becoming harsh or broken.
 */
enum class SocialPosture {
    OPEN_WARM,
    SHY_WAIT,
    SELF_ABSORBED,
    SEEKING_ATTENTION,
    SOFT_SULK;

    companion object {
        fun fromRaw(raw: String): SocialPosture =
            entries.firstOrNull { it.name == raw.uppercase(Locale.US) } ?: OPEN_WARM
    }
}

/**
 * Unprompted wordless bids Lumi can initiate toward the user when inner drives align.
 */
enum class InitiativeBidKind {
    NONE,
    NUDGE_FOR_PET,
    OFFER_LIGHT_SPECK,
    INVITE_TRAIL_PLAY,
    QUIET_PRESENCE;

    fun isActiveBid(): Boolean =
        this == NUDGE_FOR_PET || this == OFFER_LIGHT_SPECK || this == INVITE_TRAIL_PLAY

    companion object {
        fun fromRaw(raw: String): InitiativeBidKind =
            entries.firstOrNull { it.name == raw.uppercase(Locale.US) } ?: NONE
    }
}

/**
 * Subtle non-verbal gaze / drift callbacks evoking past lived moments without showing any words.
 */
enum class MemoryEchoCue {
    NONE,
    GLANCE_LAMP_SPOT,
    LOOK_AT_SKY_RAIN,
    DRIFT_TO_NOOK,
    LINGER_BEFORE_APPROACH;

    companion object {
        fun fromRaw(raw: String): MemoryEchoCue =
            entries.firstOrNull { it.name == raw.uppercase(Locale.US) } ?: NONE
    }
}

/**
 * Seven latent behavioral quirk seeds. Up to two crystallize organically over days/weeks
 * via daily-capped accumulation and gently decay (~17-day half-life) so quirks can evolve
 * if the owner's lifestyle shifts.
 */
enum class QuirkKind {
    MOON_GAZER,
    RAIN_COUNTER,
    LANTERN_KEEPER,
    EDGE_TAPPER,
    AFTERBEAT_SWAY,
    NOOK_HOP,
    SHY_THRESHOLD;

    companion object {
        fun fromRaw(raw: String): QuirkKind? =
            entries.firstOrNull { it.name == raw.uppercase(Locale.US) }
    }
}

/**
 * Non-verbal episodic events logged into Lumi's rolling 12-entry subconscious memory buffer.
 */
enum class EpisodicEventKind {
    BID_ACCEPTED,
    BID_MISSED,
    LONG_PET_COMFORT,
    RAINY_LAMP_NIGHT,
    MUSIC_SESSION,
    QUIET_REUNION,
    WAKE_DISTURBED,
    NOOK_REST,
    GLASS_KNOCK_RESPONDED,
    PEEK_EYE_CONTACT;

    companion object {
        fun fromRaw(raw: String): EpisodicEventKind =
            entries.firstOrNull { it.name == raw.uppercase(Locale.US) } ?: QUIET_REUNION
    }
}

data class EpisodicTrace(
    val kind: EpisodicEventKind,
    val timestampMillis: Long,
    val timePhase: TimeOfDayPhase,
    val weatherLabel: String,
    val weight: Float,
    val summary: String
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("kind", kind.name)
        put("ts", timestampMillis)
        put("phase", timePhase.name)
        put("weather", weatherLabel.take(24))
        put("weight", weight.coerceIn(0.1f, 1f).toDouble())
        put("summary", summary.take(80))
    }

    companion object {
        fun fromJson(obj: JSONObject): EpisodicTrace? = runCatching {
            EpisodicTrace(
                kind = EpisodicEventKind.fromRaw(obj.optString("kind", "")),
                timestampMillis = obj.optLong("ts", 0L),
                timePhase = TimeOfDayPhase.entries.firstOrNull {
                    it.name == obj.optString("phase", "")
                } ?: TimeOfDayPhase.DAY,
                weatherLabel = obj.optString("weather", "CLEAR"),
                weight = obj.optDouble("weight", 0.5).toFloat().coerceIn(0.1f, 1f),
                summary = obj.optString("summary", "").take(80)
            )
        }.getOrNull()
    }
}

/**
 * Continuous 5-axis mood vector with multi-hour inertia and derived relational posture.
 */
data class InnerMoodState(
    val clinginess: Float = 0.48f,
    val playfulness: Float = 0.48f,
    val absorption: Float = 0.36f,
    val serenity: Float = 0.56f,
    val reserve: Float = 0.22f,
    val posture: SocialPosture = SocialPosture.OPEN_WARM,
    val lastUpdatedMillis: Long = 0L
) {
    fun clamped(): InnerMoodState = copy(
        clinginess = clinginess.coerceIn(0.05f, 0.96f),
        playfulness = playfulness.coerceIn(0.05f, 0.96f),
        absorption = absorption.coerceIn(0.05f, 0.96f),
        serenity = serenity.coerceIn(0.05f, 0.96f),
        reserve = reserve.coerceIn(0.04f, 0.85f)
    )

    /**
     * Gentle multi-hour inertia decay back toward Lumi's calm homeostatic center.
     * Half-life ~5.5 hours for normal moods and ~3.2 hours for reserve so sulkiness never lingers harshly.
     */
    fun decayed(nowMillis: Long = System.currentTimeMillis()): InnerMoodState {
        if (lastUpdatedMillis <= 0L) return copy(lastUpdatedMillis = nowMillis).clamped()
        val elapsedHours = ((nowMillis - lastUpdatedMillis).coerceAtLeast(0L) / 3_600_000.0).toFloat()
        if (elapsedHours < 0.05f) return clamped()

        val mainKeep = exp(-elapsedHours * 0.125f)
        val reserveKeep = exp(-elapsedHours * 0.22f)

        fun drift(v: Float, base: Float, keep: Float): Float = base + (v - base) * keep

        val next = InnerMoodState(
            clinginess = drift(clinginess, 0.46f, mainKeep),
            playfulness = drift(playfulness, 0.46f, mainKeep),
            absorption = drift(absorption, 0.38f, mainKeep),
            serenity = drift(serenity, 0.56f, mainKeep),
            reserve = drift(reserve, 0.18f, reserveKeep),
            posture = posture,
            lastUpdatedMillis = nowMillis
        ).clamped()
        return next.copy(posture = next.deriveNaturalPosture())
    }

    fun deriveNaturalPosture(): SocialPosture = when {
        reserve >= 0.64f -> SocialPosture.SOFT_SULK
        reserve >= 0.45f -> SocialPosture.SHY_WAIT
        absorption >= 0.66f && clinginess < 0.60f -> SocialPosture.SELF_ABSORBED
        clinginess >= 0.68f && reserve < 0.36f -> SocialPosture.SEEKING_ATTENTION
        else -> SocialPosture.OPEN_WARM
    }

    fun applyDeltas(
        dClinginess: Float = 0f,
        dPlayfulness: Float = 0f,
        dAbsorption: Float = 0f,
        dSerenity: Float = 0f,
        dReserve: Float = 0f,
        postureOverride: SocialPosture? = null,
        nowMillis: Long = System.currentTimeMillis()
    ): InnerMoodState {
        val base = decayed(nowMillis)
        val shifted = base.copy(
            clinginess = base.clinginess + dClinginess,
            playfulness = base.playfulness + dPlayfulness,
            absorption = base.absorption + dAbsorption,
            serenity = base.serenity + dSerenity,
            reserve = base.reserve + dReserve,
            lastUpdatedMillis = nowMillis
        ).clamped()
        return shifted.copy(posture = postureOverride ?: shifted.deriveNaturalPosture())
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("cling", clinginess.toDouble())
        put("play", playfulness.toDouble())
        put("absorb", absorption.toDouble())
        put("serene", serenity.toDouble())
        put("reserve", reserve.toDouble())
        put("posture", posture.name)
        put("ts", lastUpdatedMillis)
    }

    companion object {
        fun fromJson(obj: JSONObject?): InnerMoodState {
            if (obj == null) return InnerMoodState()
            return InnerMoodState(
                clinginess = obj.optDouble("cling", 0.48).toFloat(),
                playfulness = obj.optDouble("play", 0.48).toFloat(),
                absorption = obj.optDouble("absorb", 0.36).toFloat(),
                serenity = obj.optDouble("serene", 0.56).toFloat(),
                reserve = obj.optDouble("reserve", 0.22).toFloat(),
                posture = SocialPosture.fromRaw(obj.optString("posture", SocialPosture.OPEN_WARM.name)),
                lastUpdatedMillis = obj.optLong("ts", 0L)
            ).clamped()
        }
    }
}

/**
 * Emergent personal quirks profile:
 * - Daily gain cap (+0.22/day/seed) paces crystallization to ~5-7 days for 1st quirk, ~10-14 days for 2nd.
 * - Gentle time decay (0.96^days, ~17-day half-life) allows quirks to slowly shift over weeks if lifestyle changes.
 * - Hysteresis (promote >= 1.00, demote < 0.55) prevents flickering swaps.
 */
data class EmergentQuirkProfile(
    val scores: Map<QuirkKind, Float> = emptyMap(),
    val dailyGainDayKey: String = "",
    val dailyGains: Map<QuirkKind, Float> = emptyMap(),
    val lastDecayEpochDay: Long = 0L,
    val activeQuirks: List<QuirkKind> = emptyList()
) {
    fun withTimeDecay(nowMillis: Long = System.currentTimeMillis()): EmergentQuirkProfile {
        val currentEpochDay = nowMillis / MILLIS_PER_DAY
        if (lastDecayEpochDay <= 0L) {
            return copy(lastDecayEpochDay = currentEpochDay)
        }
        val elapsedDays = (currentEpochDay - lastDecayEpochDay).coerceIn(0L, 120L)
        if (elapsedDays <= 0L) return this

        val decayFactor = DAILY_DECAY_RETENTION.toDouble().pow(elapsedDays.toDouble()).toFloat()
        val decayedScores = scores.mapValues { (_, v) -> (v * decayFactor).coerceIn(0f, MAX_SEED_SCORE) }
        return copy(
            scores = decayedScores,
            lastDecayEpochDay = currentEpochDay
        ).recomputeActiveQuirks()
    }

    fun reinforce(
        kind: QuirkKind,
        rawDelta: Float,
        nowMillis: Long = System.currentTimeMillis()
    ): EmergentQuirkProfile {
        if (rawDelta <= 0f) return this
        val decayed = withTimeDecay(nowMillis)
        val todayKey = formatDayKey(nowMillis)
        val currentDailyGains = if (decayed.dailyGainDayKey == todayKey) decayed.dailyGains else emptyMap()
        val gainedToday = currentDailyGains[kind] ?: 0f
        val remainingCap = (DAILY_GAIN_CAP - gainedToday).coerceAtLeast(0f)
        val effectiveDelta = rawDelta.coerceAtMost(remainingCap)
        if (effectiveDelta <= 0.0001f) {
            return if (decayed.dailyGainDayKey != todayKey) {
                decayed.copy(dailyGainDayKey = todayKey, dailyGains = emptyMap())
            } else {
                decayed
            }
        }
        val updatedScores = decayed.scores.toMutableMap()
        updatedScores[kind] = ((updatedScores[kind] ?: 0f) + effectiveDelta).coerceIn(0f, MAX_SEED_SCORE)
        val updatedDaily = currentDailyGains.toMutableMap()
        updatedDaily[kind] = (gainedToday + effectiveDelta).coerceAtMost(DAILY_GAIN_CAP)

        return decayed.copy(
            scores = updatedScores,
            dailyGainDayKey = todayKey,
            dailyGains = updatedDaily
        ).recomputeActiveQuirks()
    }

    private fun recomputeActiveQuirks(): EmergentQuirkProfile {
        // Keep existing active quirks unless they decayed below the hysteresis demotion floor (0.55)
        val retained = activeQuirks
            .distinct()
            .filter { (scores[it] ?: 0f) >= DEMOTE_THRESHOLD }
            .toMutableList()

        // Promote highest-scoring candidates >= 1.00 up to MAX_ACTIVE_QUIRKS (2)
        val candidates = QuirkKind.entries
            .filter { it !in retained && (scores[it] ?: 0f) >= PROMOTE_THRESHOLD }
            .sortedByDescending { scores[it] ?: 0f }

        for (candidate in candidates) {
            if (retained.size < MAX_ACTIVE_QUIRKS) {
                retained.add(candidate)
            } else {
                // Allow a strongly dominant new lifestyle quirk (+0.32 ahead) to gently replace the weakest old one
                val weakest = retained.minByOrNull { scores[it] ?: 0f } ?: break
                val weakestScore = scores[weakest] ?: 0f
                val candScore = scores[candidate] ?: 0f
                if (candScore >= weakestScore + REPLACE_MARGIN) {
                    retained.remove(weakest)
                    retained.add(candidate)
                }
            }
        }
        return copy(activeQuirks = retained.take(MAX_ACTIVE_QUIRKS))
    }

    fun toJson(): JSONObject = JSONObject().apply {
        val scoresObj = JSONObject()
        scores.forEach { (k, v) -> scoresObj.put(k.name, v.toDouble()) }
        put("scores", scoresObj)
        put("dayKey", dailyGainDayKey)
        val dailyObj = JSONObject()
        dailyGains.forEach { (k, v) -> dailyObj.put(k.name, v.toDouble()) }
        put("daily", dailyObj)
        put("decayDay", lastDecayEpochDay)
        val activeArr = JSONArray()
        activeQuirks.forEach { activeArr.put(it.name) }
        put("active", activeArr)
    }

    companion object {
        const val DAILY_GAIN_CAP = 0.22f
        const val PROMOTE_THRESHOLD = 1.00f
        const val DEMOTE_THRESHOLD = 0.55f
        const val REPLACE_MARGIN = 0.34f
        const val MAX_SEED_SCORE = 1.65f
        const val MAX_ACTIVE_QUIRKS = 2
        const val DAILY_DECAY_RETENTION = 0.96f // Half-life ~17 days
        private const val MILLIS_PER_DAY = 86_400_000L

        private fun formatDayKey(epochMillis: Long): String =
            SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(epochMillis))

        fun fromJson(obj: JSONObject?): EmergentQuirkProfile {
            if (obj == null) return EmergentQuirkProfile()
            val scores = mutableMapOf<QuirkKind, Float>()
            obj.optJSONObject("scores")?.let { sObj ->
                QuirkKind.entries.forEach { kind ->
                    if (sObj.has(kind.name)) {
                        scores[kind] = sObj.optDouble(kind.name, 0.0).toFloat().coerceIn(0f, MAX_SEED_SCORE)
                    }
                }
            }
            val daily = mutableMapOf<QuirkKind, Float>()
            obj.optJSONObject("daily")?.let { dObj ->
                QuirkKind.entries.forEach { kind ->
                    if (dObj.has(kind.name)) {
                        daily[kind] = dObj.optDouble(kind.name, 0.0).toFloat().coerceIn(0f, DAILY_GAIN_CAP)
                    }
                }
            }
            val active = mutableListOf<QuirkKind>()
            obj.optJSONArray("active")?.let { arr ->
                for (i in 0 until arr.length()) {
                    QuirkKind.fromRaw(arr.optString(i, ""))?.let { active.add(it) }
                }
            }
            return EmergentQuirkProfile(
                scores = scores,
                dailyGainDayKey = obj.optString("dayKey", ""),
                dailyGains = daily,
                lastDecayEpochDay = obj.optLong("decayDay", 0L),
                activeQuirks = active.distinct().take(MAX_ACTIVE_QUIRKS)
            )
        }
    }
}

/**
 * Pure non-verbal behavioral blueprint emitted by the silent backend Gemini interpreter.
 * Contains zero user-facing text strings.
 */
data class SubconsciousDirective(
    val clinginessDelta: Float = 0f,
    val playfulnessDelta: Float = 0f,
    val absorptionDelta: Float = 0f,
    val serenityDelta: Float = 0f,
    val reserveDelta: Float = 0f,
    val socialPosture: SocialPosture = SocialPosture.OPEN_WARM,
    val suggestedBid: InitiativeBidKind = InitiativeBidKind.NONE,
    val memoryEchoCue: MemoryEchoCue = MemoryEchoCue.NONE,
    val quirkSeedHint: QuirkKind? = null,
    val knockHesitationScale: Float = 1.0f
)

/**
 * Persisted inner life bundle stored locally in DataStore for seamless cross-session continuity.
 */
data class PersistedInnerLife(
    val mood: InnerMoodState = InnerMoodState(),
    val recentTraces: List<EpisodicTrace> = emptyList(),
    val quirks: EmergentQuirkProfile = EmergentQuirkProfile(),
    val lastAiInferenceMillis: Long = 0L
) {
    fun toJsonString(): String = JSONObject().apply {
        put("mood", mood.toJson())
        val traceArr = JSONArray()
        recentTraces.takeLast(MAX_TRACES).forEach { traceArr.put(it.toJson()) }
        put("traces", traceArr)
        put("quirks", quirks.toJson())
        put("lastAiMs", lastAiInferenceMillis)
    }.toString()

    companion object {
        const val MAX_TRACES = 12

        fun fromJsonString(raw: String?): PersistedInnerLife {
            if (raw.isNullOrBlank()) return PersistedInnerLife()
            return runCatching {
                val root = JSONObject(raw)
                val mood = InnerMoodState.fromJson(root.optJSONObject("mood"))
                val traces = mutableListOf<EpisodicTrace>()
                root.optJSONArray("traces")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        arr.optJSONObject(i)?.let { EpisodicTrace.fromJson(it) }?.let { traces.add(it) }
                    }
                }
                val quirks = EmergentQuirkProfile.fromJson(root.optJSONObject("quirks"))
                PersistedInnerLife(
                    mood = mood,
                    recentTraces = traces.takeLast(MAX_TRACES),
                    quirks = quirks,
                    lastAiInferenceMillis = root.optLong("lastAiMs", 0L)
                )
            }.getOrDefault(PersistedInnerLife())
        }
    }
}

/**
 * Live observable inner-life state consumed by SanctuaryScreen and LivingCreatureCanvas.
 */
data class InnerLifeRuntimeState(
    val mood: InnerMoodState = InnerMoodState(),
    val recentTraces: List<EpisodicTrace> = emptyList(),
    val quirks: EmergentQuirkProfile = EmergentQuirkProfile(),
    val suggestedBid: InitiativeBidKind = InitiativeBidKind.NONE,
    val memoryEchoCue: MemoryEchoCue = MemoryEchoCue.NONE,
    val memoryEchoNonce: Long = 0L,
    val knockHesitationScale: Float = 1.0f,
    val sessionMissedReserveRaises: Int = 0,
    val sessionActiveBidsIssued: Int = 0,
    val bidsPausedUntilUserAction: Boolean = false,
    val lastAiInferenceMillis: Long = 0L
) {
    fun canIssueActiveBid(): Boolean =
        !bidsPausedUntilUserAction && sessionActiveBidsIssued < MAX_ACTIVE_BIDS_PER_SESSION

    companion object {
        const val MAX_ACTIVE_BIDS_PER_SESSION = 2
        const val MAX_MISSED_RESERVE_RAISES_PER_SESSION = 1
    }
}

fun formatRecentMemoriesForMind(traces: List<EpisodicTrace>, limit: Int = 4): List<String> =
    traces.asReversed()
        .map { it.summary.trim() }
        .filter { it.isNotEmpty() }
        .distinct()
        .take(limit.coerceAtLeast(0))
