package com.example.viewmodel

import android.os.SystemClock
import android.util.Log
import com.example.data.CompanionMood
import com.example.data.CompanionProfile
import com.example.data.CompanionStore
import com.example.data.EpisodicEventKind
import com.example.data.GroundKeepsakeDrop
import com.example.data.IncenseOfLightState
import com.example.data.IncenseOfLightStateMachine
import com.example.data.IncensePhase
import com.example.data.IncenseTransitionEvent
import com.example.data.InnerMoodState
import com.example.data.KeepsakeEntry
import com.example.data.KeepsakeKind
import com.example.data.LightCharm
import com.example.data.LocalPreferencesStore
import com.example.data.QuirkKind
import com.example.data.SanctuaryMode
import com.example.data.TimeOfDayPhase
import com.example.data.WeatherAmbience
import com.example.data.WeatherAmbiencePreference
import com.example.data.selectWeightedIncenseKeepsake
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

data class IncenseEffectEvent(
    val id: Long = System.nanoTime(),
    val event: IncenseTransitionEvent,
    val keepsake: KeepsakeEntry? = null,
    val collectedMillis: Long = 0L
)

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
    private val currentWeatherLabelProvider: () -> String = { WeatherAmbience.CLEAR.name },
    private val keepsakesProvider: () -> List<KeepsakeEntry> = { emptyList() },
    private val innerMoodProvider: () -> InnerMoodState = { InnerMoodState() },
    private val elapsedRealtimeProvider: () -> Long = { SystemClock.elapsedRealtime() }
) {
    private var lastChargingState: Boolean? = null
    var latestIsCharging: Boolean = false
        private set
    var latestBatteryPercent: Int = 85
        private set

    private var incenseLoopJob: Job? = null
    private var isForegroundResumed: Boolean = true
    private var burnSideEffectElapsedSec: Int = 0
    private var burnEpisodicLogged: Boolean = false
    private var burnCharmEvaluated: Boolean = false
    private var lastOnLampActivated: (() -> Unit)? = null
    private var lastOnLampQuirkTick: ((QuirkKind, Float) -> Unit)? = null
    private var lastOnLampEpisodicMoment: ((EpisodicEventKind, String, Float, Float, Float, QuirkKind, Float) -> Unit)? = null
    private var hasEvaluatedSessionDrop = false
    private var hasEvaluatedSessionCharm = false
    private var inFlightKeepsakeDropMillis: Long? = null

    private val _incenseState = MutableStateFlow(IncenseOfLightState())
    val incenseState: StateFlow<IncenseOfLightState> = _incenseState.asStateFlow()

    private val _incenseEffectEvent = MutableStateFlow<IncenseEffectEvent?>(null)
    val incenseEffectEvent: StateFlow<IncenseEffectEvent?> = _incenseEffectEvent.asStateFlow()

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

    fun onSessionBackgrounded() {
        isForegroundResumed = false
    }

    fun onSessionResumed() {
        isForegroundResumed = true
        val cur = _incenseState.value
        if (cur.phase == IncensePhase.BURNING || cur.phase == IncensePhase.AWAITING_IGNITION || cur.phase == IncensePhase.COMPLETED) {
            val result = IncenseOfLightStateMachine.tick(
                current = cur,
                deltaMs = 0L,
                nowElapsedRealtimeMs = elapsedRealtimeProvider(),
                isForeground = true
            )
            applyIncenseResult(result.state, result.events)
            if (result.state.isSessionActive && incenseLoopJob?.isActive != true) {
                startIncenseLoop()
            }
        }
    }

    fun consumeIncenseEffectEvent(eventId: Long) {
        if (_incenseEffectEvent.value?.id == eventId) {
            _incenseEffectEvent.value = null
        }
    }

    fun toggleLamp(
        onLampActivated: () -> Unit,
        onLampQuirkTick: (QuirkKind, Float) -> Unit,
        onLampEpisodicMoment: (EpisodicEventKind, String, Float, Float, Float, QuirkKind, Float) -> Unit
    ) {
        onToolLampTapped(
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
        lastOnLampActivated = onLampActivated
        lastOnLampQuirkTick = onLampQuirkTick
        lastOnLampEpisodicMoment = onLampEpisodicMoment
        if (active) {
            if (_incenseState.value.phase == IncensePhase.OFF) {
                onToolLampTapped(onLampActivated, onLampQuirkTick, onLampEpisodicMoment)
            }
        } else {
            val cur = _incenseState.value
            if (cur.isSessionActive) {
                val res = IncenseOfLightStateMachine.extinguishOrCancel(cur)
                applyIncenseResult(res.state, res.events)
                stopIncenseLoop()
            }
        }
    }

    fun onToolLampTapped(
        onLampActivated: () -> Unit,
        onLampQuirkTick: (QuirkKind, Float) -> Unit,
        onLampEpisodicMoment: (EpisodicEventKind, String, Float, Float, Float, QuirkKind, Float) -> Unit
    ) {
        lastOnLampActivated = onLampActivated
        lastOnLampQuirkTick = onLampQuirkTick
        lastOnLampEpisodicMoment = onLampEpisodicMoment
        val cur = _incenseState.value
        if (cur.phase == IncensePhase.OFF) {
            val chosen = selectKeepsakeForIncense(previousId = cur.lastKeepsakeId, excludeId = null)
            val collectedMillis = resolveKeepsakeCollectedMillis(chosen)
            val res = IncenseOfLightStateMachine.startPreparing(cur, chosen, collectedMillis)
            applyIncenseResult(res.state, res.events)
            onLampActivated()
            startIncenseLoop()
        } else {
            val res = IncenseOfLightStateMachine.extinguishOrCancel(cur)
            applyIncenseResult(res.state, res.events)
            stopIncenseLoop()
        }
    }

    fun cancelIncenseIfPreBurn() {
        val cur = _incenseState.value
        if (cur.phase == IncensePhase.PREPARING || cur.phase == IncensePhase.AWAITING_IGNITION) {
            val res = IncenseOfLightStateMachine.extinguishOrCancel(cur)
            applyIncenseResult(res.state, res.events)
            stopIncenseLoop()
        }
    }

    fun igniteIncense() {
        val cur = _incenseState.value
        if (cur.phase != IncensePhase.AWAITING_IGNITION) return
        burnSideEffectElapsedSec = 0
        burnEpisodicLogged = false
        burnCharmEvaluated = false
        val res = IncenseOfLightStateMachine.ignite(cur, elapsedRealtimeProvider())
        applyIncenseResult(res.state, res.events)
        lastOnLampActivated?.invoke()
        startIncenseLoop()
    }

    fun extinguishIncense() {
        val cur = _incenseState.value
        if (cur.phase != IncensePhase.BURNING) return
        val res = IncenseOfLightStateMachine.extinguishOrCancel(cur)
        applyIncenseResult(res.state, res.events)
        stopIncenseLoop()
    }

    fun swapIncenseKeepsake() {
        val cur = _incenseState.value
        if (cur.phase != IncensePhase.AWAITING_IGNITION && cur.phase != IncensePhase.BURNING) return
        val excludeId = cur.keepsake?.id?.takeIf { it.isNotBlank() }
        val replacement = selectKeepsakeForIncense(
            previousId = excludeId ?: cur.lastKeepsakeId,
            excludeId = excludeId
        )
        if (replacement != null) {
            val collectedMillis = resolveKeepsakeCollectedMillis(replacement)
            val res = IncenseOfLightStateMachine.swapKeepsake(
                current = cur,
                replacement = replacement,
                collectedMillis = collectedMillis,
                nonce = System.nanoTime()
            )
            applyIncenseResult(res.state, res.events)
        }
    }

    private fun selectKeepsakeForIncense(
        previousId: String?,
        excludeId: String?
    ): KeepsakeEntry? {
        val keepsakes = keepsakesProvider()
        if (keepsakes.isEmpty()) return null
        val profile = currentProfileProvider()
        val nowMs = System.currentTimeMillis()
        val mood = profile?.deriveMood(SanctuaryMode.HOME, nowMs) ?: CompanionMood.CALM
        return selectWeightedIncenseKeepsake(
            keepsakes = keepsakes,
            phase = currentTimePhaseProvider(),
            weather = currentWeatherAmbienceProvider(),
            mood = mood,
            innerMood = innerMoodProvider(),
            isCharging = latestIsCharging,
            previousId = previousId,
            excludeId = excludeId
        )
    }

    private fun resolveKeepsakeCollectedMillis(entry: KeepsakeEntry?): Long {
        if (entry == null) return 0L
        val fallback = _localKeepsakeTimestamps.value[entry.id] ?: System.currentTimeMillis()
        return entry.resolvedCollectedMillis(fallback)
    }

    private fun applyIncenseResult(
        nextState: IncenseOfLightState,
        events: List<IncenseTransitionEvent>
    ) {
        _incenseState.value = nextState
        _lampActive.value = nextState.isLampAtmosphereActive
        for (ev in events) {
            if (ev == IncenseTransitionEvent.NONE ||
                ev == IncenseTransitionEvent.STARTED_PREPARING ||
                ev == IncenseTransitionEvent.READY_FOR_IGNITION ||
                ev == IncenseTransitionEvent.FINISHED_TO_OFF
            ) {
                continue
            }
            _incenseEffectEvent.value = IncenseEffectEvent(
                event = ev,
                keepsake = nextState.keepsake,
                collectedMillis = nextState.keepsakeCollectedMillis
            )
            if (ev == IncenseTransitionEvent.COMPLETED) {
                // Reward drop for finishing the full 25 minutes
                evaluateKeepsakeDropIfEligible(isLampMoment = true)
            }
        }
    }

    private fun stopIncenseLoop() {
        incenseLoopJob?.cancel()
        incenseLoopJob = null
    }

    private fun startIncenseLoop() {
        incenseLoopJob?.cancel()
        incenseLoopJob = scope.launch {
            var lastTickElapsedMs = elapsedRealtimeProvider()
            var sideEffectAccumMs = 0L
            while (_incenseState.value.isSessionActive) {
                val curPhase = _incenseState.value.phase
                val stepDelayMs = when (curPhase) {
                    IncensePhase.PREPARING -> 50L
                    IncensePhase.AWAITING_IGNITION -> 250L
                    IncensePhase.BURNING -> 1_000L
                    IncensePhase.COMPLETED -> 100L
                    IncensePhase.OFF -> break
                }
                delay(stepDelayMs)
                val nowMs = elapsedRealtimeProvider()
                val deltaMs = (nowMs - lastTickElapsedMs).coerceAtLeast(0L)
                lastTickElapsedMs = nowMs

                val before = _incenseState.value
                val res = IncenseOfLightStateMachine.tick(
                    current = before,
                    deltaMs = deltaMs,
                    nowElapsedRealtimeMs = nowMs,
                    isForeground = isForegroundResumed
                )
                applyIncenseResult(res.state, res.events)

                if (before.phase == IncensePhase.BURNING && res.state.phase == IncensePhase.BURNING && isForegroundResumed) {
                    sideEffectAccumMs += deltaMs
                    while (sideEffectAccumMs >= 15_000L) {
                        sideEffectAccumMs -= 15_000L
                        burnSideEffectElapsedSec += 15
                        if (burnSideEffectElapsedSec % 30 == 0) {
                            localPrefs.recordLampMinutes(0.5f)
                            lastOnLampQuirkTick?.invoke(QuirkKind.LANTERN_KEEPER, 0.055f)
                        }
                        if (!burnEpisodicLogged && burnSideEffectElapsedSec >= 45) {
                            burnEpisodicLogged = true
                            val episodic = resolveLampEpisodicEvent(
                                timePhase = currentTimePhaseProvider(),
                                weatherAmbience = currentWeatherAmbienceProvider(),
                                weatherLabel = currentWeatherLabelProvider()
                            )
                            lastOnLampEpisodicMoment?.invoke(
                                episodic.kind,
                                episodic.summary,
                                episodic.weight,
                                0.09f,
                                -0.05f,
                                QuirkKind.LANTERN_KEEPER,
                                0.07f
                            )
                        }
                        if (!burnCharmEvaluated && burnSideEffectElapsedSec >= 90) {
                            burnCharmEvaluated = true
                            currentProfileProvider()?.let { profile ->
                                evaluateAutonomousCharmMood(profile, isLampMoment = true)
                            }
                        }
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
