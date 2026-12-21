package com.example.viewmodel

import android.util.Log
import com.example.data.CompanionMood
import com.example.data.CompanionProfile
import com.example.data.CompanionStore
import com.example.data.EpisodicEventKind
import com.example.data.GroundKeepsakeDrop
import com.example.data.KeepsakeKind
import com.example.data.LightCharm
import com.example.data.LocalPreferencesStore
import com.example.data.QuirkKind
import com.example.data.SanctuaryMode
import com.example.data.TimeOfDayPhase
import com.example.data.WeatherAmbience
import com.example.data.WeatherAmbiencePreference
import java.util.Calendar
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

internal data class LampEpisodicDescriptor(
    val kind: EpisodicEventKind,
    val summary: String,
    val weight: Float
)

internal fun resolveLampEpisodicEvent(
    timePhase: TimeOfDayPhase,
    weatherAmbience: WeatherAmbience,
    weatherLabel: String
): LampEpisodicDescriptor {
    val isRainy = weatherAmbience == WeatherAmbience.GENTLE_RAIN ||
        weatherLabel.contains("RAIN", ignoreCase = true) ||
        weatherLabel.contains("STORM", ignoreCase = true)
    val isNightOrDusk = timePhase == TimeOfDayPhase.NIGHT || timePhase == TimeOfDayPhase.DUSK
    return when {
        isRainy && isNightOrDusk -> LampEpisodicDescriptor(
            kind = EpisodicEventKind.RAINY_LAMP_NIGHT,
            summary = "雨の夜、静かな灯りのそばでゆっくり過ごした",
            weight = 0.84f
        )
        isRainy -> LampEpisodicDescriptor(
            kind = EpisodicEventKind.RAINY_LAMP_NIGHT,
            summary = "雨音を聞きながら、あたたかな灯りのそばで過ごした",
            weight = 0.78f
        )
        isNightOrDusk -> LampEpisodicDescriptor(
            kind = EpisodicEventKind.RAINY_LAMP_NIGHT,
            summary = "夜の静かな灯りのそばで穏やかに過ごした",
            weight = 0.76f
        )
        else -> LampEpisodicDescriptor(
            kind = EpisodicEventKind.NOOK_REST,
            summary = "やわらかな灯りをともして静かにひと休みした",
            weight = 0.68f
        )
    }
}

internal fun selectWeightedCharm(
    phase: TimeOfDayPhase,
    weather: WeatherAmbience,
    mood: CompanionMood,
    currentCharm: LightCharm,
    unlockedCharms: Set<LightCharm>,
    isFirstChoice: Boolean,
    isLampMoment: Boolean,
    randomRoll: () -> Float = { Random.nextFloat() }
): LightCharm {
    val candidates = LightCharm.entries.filter { it in unlockedCharms }.ifEmpty { listOf(LightCharm.NONE) }
    val weights = linkedMapOf<LightCharm, Float>()
    for (charm in candidates) {
        weights[charm] = if (charm == LightCharm.NONE) 24f else 14f
    }

    fun boost(charm: LightCharm, delta: Float) {
        if (charm in weights) {
            weights[charm] = (weights[charm] ?: 0f) + delta
        }
    }

    when (phase) {
        TimeOfDayPhase.MORNING -> {
            boost(LightCharm.DEW_DROP, 24f)
            boost(LightCharm.NONE, 10f)
        }
        TimeOfDayPhase.DAY -> {
            boost(LightCharm.NONE, 14f)
            boost(LightCharm.DEW_DROP, 12f)
            boost(LightCharm.STAR_CROWN, 14f)
        }
        TimeOfDayPhase.DUSK -> {
            boost(LightCharm.FIREFLY_RING, 24f)
            boost(LightCharm.CRESCENT_HALO, 14f)
        }
        TimeOfDayPhase.NIGHT -> {
            boost(LightCharm.CRESCENT_HALO, 26f)
            boost(LightCharm.STAR_CROWN, 14f)
        }
    }

    when (weather) {
        WeatherAmbience.GENTLE_RAIN -> boost(LightCharm.DEW_DROP, 26f)
        WeatherAmbience.FIREFLY_BREEZE -> boost(LightCharm.FIREFLY_RING, 24f)
        WeatherAmbience.WINTER_SNOW -> {
            boost(LightCharm.STAR_CROWN, 16f)
            boost(LightCharm.CRESCENT_HALO, 12f)
        }
        WeatherAmbience.SAKURA -> {
            boost(LightCharm.DEW_DROP, 10f)
            boost(LightCharm.STAR_CROWN, 10f)
        }
        WeatherAmbience.AUTUMN_LEAVES -> {
            boost(LightCharm.FIREFLY_RING, 10f)
            boost(LightCharm.CRESCENT_HALO, 10f)
        }
        WeatherAmbience.CLEAR -> boost(LightCharm.NONE, 8f)
    }

    when (mood) {
        CompanionMood.BLISSFUL, CompanionMood.PLAYFUL -> {
            boost(LightCharm.STAR_CROWN, 18f)
            boost(LightCharm.FIREFLY_RING, 14f)
        }
        CompanionMood.HAPPY -> {
            boost(LightCharm.DEW_DROP, 10f)
            boost(LightCharm.STAR_CROWN, 10f)
        }
        CompanionMood.SLEEPY -> {
            boost(LightCharm.CRESCENT_HALO, 18f)
            boost(LightCharm.NONE, 14f)
        }
        CompanionMood.CALM -> {
            boost(LightCharm.NONE, 12f)
            boost(LightCharm.CRESCENT_HALO, 10f)
            boost(LightCharm.DEW_DROP, 8f)
        }
        CompanionMood.HUNGRY -> boost(LightCharm.NONE, 18f)
    }

    if (isLampMoment) {
        boost(LightCharm.CRESCENT_HALO, 20f)
        boost(LightCharm.FIREFLY_RING, 18f)
        boost(LightCharm.NONE, 10f)
    }

    // Gentle anti-repeat nudge so Lumi organically wears, swaps, or removes charms
    if (currentCharm in weights) {
        val repeatFactor = if (isFirstChoice && currentCharm == LightCharm.NONE) 0.35f else 0.55f
        weights[currentCharm] = (weights[currentCharm] ?: 1f) * repeatFactor
    }

    val totalWeight = weights.values.sum().coerceAtLeast(1f)
    var cursor = randomRoll().coerceIn(0f, 1f) * totalWeight
    for ((charm, weight) in weights) {
        cursor -= weight
        if (cursor <= 0f) return charm
    }
    return candidates.last()
}

/**
 * Manages quiet lamp exposure loops, autonomous keepsake drops & collection,
 * charging power transitions, and autonomous charm mood selection.
 */
internal class SanctuaryEnvironmentCoordinator(
    private val repository: CompanionStore,
    private val currentUserId: String,
    private val localPrefs: LocalPreferencesStore,
    private val scope: CoroutineScope,
    private val startupAbsenceProvider: () -> Long,
    private val weatherPreferenceProvider: () -> WeatherAmbiencePreference,
    private val currentProfileProvider: () -> CompanionProfile?,
    private val currentTimePhaseProvider: () -> TimeOfDayPhase = { TimeOfDayPhase.NIGHT },
    private val currentWeatherAmbienceProvider: () -> WeatherAmbience = {
        weatherPreferenceProvider().resolve(Calendar.getInstance().get(Calendar.MONTH))
    },
    private val currentWeatherLabelProvider: () -> String = { WeatherAmbience.CLEAR.name }
) {
    private var lastChargingState: Boolean? = null
    var latestIsCharging: Boolean = false
        private set
    var latestBatteryPercent: Int = 85
        private set

    private var lampExposureJob: Job? = null
    private var hasEvaluatedSessionDrop = false
    private var hasEvaluatedSessionCharm = false
    private var inFlightKeepsakeDropMillis: Long? = null

    private val _lampActive = MutableStateFlow(false)
    val lampActive: StateFlow<Boolean> = _lampActive.asStateFlow()

    // Client-side timestamp fallback map so newly collected keepsakes resolve MM.dd & season
    // immediately even before FieldValue.serverTimestamp() finishes syncing from the server.
    private val _localKeepsakeTimestamps = MutableStateFlow<Map<String, Long>>(emptyMap())
    val localKeepsakeTimestamps: StateFlow<Map<String, Long>> = _localKeepsakeTimestamps.asStateFlow()

    fun onProfileAvailable(profile: CompanionProfile) {
        if (!hasEvaluatedSessionDrop) {
            hasEvaluatedSessionDrop = true
            evaluateKeepsakeDropIfEligible()
        }
        if (!hasEvaluatedSessionCharm) {
            hasEvaluatedSessionCharm = true
            evaluateAutonomousCharmMood(profile)
        }
    }

    fun updateDevicePower(isCharging: Boolean, batteryPercent: Int) {
        val wasCharging = lastChargingState
        latestIsCharging = isCharging
        latestBatteryPercent = batteryPercent
        lastChargingState = isCharging
        if (wasCharging == false && isCharging) {
            evaluateKeepsakeDropIfEligible(isChargingMoment = true)
        }
    }

    fun toggleLamp(
        onLampActivated: () -> Unit,
        onLampQuirkTick: (QuirkKind, Float) -> Unit,
        onLampEpisodicMoment: (EpisodicEventKind, String, Float, Float, Float, QuirkKind, Float) -> Unit
    ) {
        setLampActive(
            active = !_lampActive.value,
            onLampActivated = onLampActivated,
            onLampQuirkTick = onLampQuirkTick,
            onLampEpisodicMoment = onLampEpisodicMoment
        )
    }

    fun setLampActive(
        active: Boolean,
        onLampActivated: () -> Unit,
        onLampQuirkTick: (QuirkKind, Float) -> Unit,
        onLampEpisodicMoment: (EpisodicEventKind, String, Float, Float, Float, QuirkKind, Float) -> Unit
    ) {
        _lampActive.value = active
        lampExposureJob?.cancel()
        lampExposureJob = null
        if (!active) return

        onLampActivated()
        lampExposureJob = scope.launch {
            var elapsedSec = 0
            while (_lampActive.value) {
                delay(15_000L)
                elapsedSec += 15
                if (elapsedSec % 30 == 0) {
                    localPrefs.recordLampMinutes(0.5f)
                    onLampQuirkTick(QuirkKind.LANTERN_KEEPER, 0.055f)
                }
                if (elapsedSec == 45) {
                    evaluateKeepsakeDropIfEligible(isLampMoment = true)
                    val episodic = resolveLampEpisodicEvent(
                        timePhase = currentTimePhaseProvider(),
                        weatherAmbience = currentWeatherAmbienceProvider(),
                        weatherLabel = currentWeatherLabelProvider()
                    )
                    onLampEpisodicMoment(
                        episodic.kind,
                        episodic.summary,
                        episodic.weight,
                        0.09f,
                        -0.05f,
                        QuirkKind.LANTERN_KEEPER,
                        0.07f
                    )
                }
                if (elapsedSec == 90) {
                    currentProfileProvider()?.let { profile ->
                        evaluateAutonomousCharmMood(profile, isLampMoment = true)
                    }
                }
            }
        }
    }

    fun evaluateKeepsakeDropIfEligible(
        isLampMoment: Boolean = false,
        isChargingMoment: Boolean = false
    ) {
        scope.launch {
            // Never overwrite an uncollected floor keepsake
            val existingPending = localPrefs.pendingGroundDrop.first()
            if (existingPending != null) return@launch

            val pacing = localPrefs.readKeepsakePacing()
            val now = System.currentTimeMillis()
            // Quiet pacing: at most 1–2 drops per day with ~4h breathing space between drops
            if (pacing.dropsToday >= MAX_KEEPSAKE_DROPS_PER_DAY) return@launch
            if (pacing.hasEverDropped && (now - pacing.lastDropMillis) < KEEPSAKE_DROP_COOLDOWN_MS) {
                return@launch
            }

            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            val phase = TimeOfDayPhase.fromHour(hour)
            val kind = when {
                isLampMoment -> KeepsakeKind.LAMP_EMBER
                (isChargingMoment || latestIsCharging) && Random.nextFloat() < 0.65f -> KeepsakeKind.CHARGE_AMBER
                Random.nextFloat() < 0.24f -> KeepsakeKind.SEASON_CRYSTAL
                else -> when (phase) {
                    TimeOfDayPhase.MORNING -> KeepsakeKind.DAWN_DEW
                    TimeOfDayPhase.DAY -> KeepsakeKind.NOON_PRISM
                    TimeOfDayPhase.DUSK -> KeepsakeKind.DUSK_PETAL
                    TimeOfDayPhase.NIGHT -> KeepsakeKind.MIDNIGHT_STAR
                }
            }

            // Strictly place on left-side floor safe zone (14%..34% X), completely clear
            // of the bottom-right corner dot trigger and bottom-center USB charging stream.
            val safeNormX = 0.14f + Random.nextFloat() * 0.20f
            val drop = GroundKeepsakeDrop(
                kind = kind,
                seed = Random.nextLong(0L, 1_000_000L),
                tonePitchIndex = Random.nextLong(0L, 8L),
                normX = safeNormX,
                droppedAtMillis = now
            )
            localPrefs.recordKeepsakeDropped(drop)
        }
    }

    fun collectGroundKeepsake(drop: GroundKeepsakeDrop) {
        if (inFlightKeepsakeDropMillis == drop.droppedAtMillis) return
        inFlightKeepsakeDropMillis = drop.droppedAtMillis

        val nowMs = System.currentTimeMillis()
        val allocatedId = repository.allocateKeepsakeId(currentUserId)
        // Register local fallback timestamp BEFORE Firestore write so pending/offline
        // snapshots immediately resolve MM.dd and locked SEASON_CRYSTAL month cleanly.
        _localKeepsakeTimestamps.value = _localKeepsakeTimestamps.value + (allocatedId to nowMs)

        scope.launch {
            try {
                localPrefs.savePendingGroundDrop(null)
                val result = repository.addKeepsake(
                    userId = currentUserId,
                    kind = drop.kind,
                    seed = drop.seed,
                    tonePitchIndex = drop.tonePitchIndex,
                    documentId = allocatedId
                )
                if (result.isFailure) {
                    Log.w(TAG, "Quiet keepsake save failed; restoring floor drop")
                    _localKeepsakeTimestamps.value = _localKeepsakeTimestamps.value - allocatedId
                    if (localPrefs.pendingGroundDrop.first() == null) {
                        localPrefs.savePendingGroundDrop(drop)
                    }
                }
            } finally {
                if (inFlightKeepsakeDropMillis == drop.droppedAtMillis) {
                    inFlightKeepsakeDropMillis = null
                }
            }
        }
    }

    private fun evaluateAutonomousCharmMood(
        profile: CompanionProfile,
        isLampMoment: Boolean = false
    ) {
        scope.launch {
            val now = System.currentTimeMillis()
            val lastChangeMs = localPrefs.readLastAutoCharmChangeMillis()
            val isFirstChoice = lastChangeMs <= 0L
            val elapsed = (now - lastChangeMs).coerceAtLeast(0L)
            val eligible = when {
                isFirstChoice -> true
                isLampMoment -> elapsed >= AUTO_CHARM_LAMP_COOLDOWN_MS
                startupAbsenceProvider() >= 20L -> elapsed >= AUTO_CHARM_ABSENCE_COOLDOWN_MS
                else -> elapsed >= AUTO_CHARM_COOLDOWN_MS
            }
            if (!eligible) return@launch

            val cal = Calendar.getInstance()
            val phase = TimeOfDayPhase.fromHour(cal.get(Calendar.HOUR_OF_DAY))
            val weather = currentWeatherAmbienceProvider()
            val mood = profile.deriveMood(SanctuaryMode.HOME, now)
            val currentCharm = profile.resolvedCharm()
            val unlockedCharms = LightCharm.entries.filterTo(mutableSetOf()) { profile.isCharmUnlocked(it) }

            val chosen = selectWeightedCharm(
                phase = phase,
                weather = weather,
                mood = mood,
                currentCharm = currentCharm,
                unlockedCharms = unlockedCharms,
                isFirstChoice = isFirstChoice,
                isLampMoment = isLampMoment
            )

            localPrefs.recordAutoCharmChangeMillis(now)
            if (chosen != currentCharm) {
                val result = repository.updateCharm(currentUserId, chosen)
                if (result.isFailure) {
                    Log.w(TAG, "Quiet autonomous charm update failed")
                }
            }
        }
    }

    companion object {
        private const val TAG = "SanctuaryEnv"
        private const val MAX_KEEPSAKE_DROPS_PER_DAY = 2
        private const val KEEPSAKE_DROP_COOLDOWN_MS = 4L * 3_600_000L
        private const val AUTO_CHARM_COOLDOWN_MS = 3L * 3_600_000L
        private const val AUTO_CHARM_ABSENCE_COOLDOWN_MS = 45L * 60_000L
        private const val AUTO_CHARM_LAMP_COOLDOWN_MS = 60L * 60_000L
    }
}
