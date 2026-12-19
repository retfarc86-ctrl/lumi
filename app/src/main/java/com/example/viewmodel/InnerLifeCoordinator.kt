package com.example.viewmodel

import android.util.Log
import com.example.data.CompanionProfile
import com.example.data.CompanionRepository
import com.example.data.EpisodicEventKind
import com.example.data.EpisodicTrace
import com.example.data.InitiativeBidKind
import com.example.data.InnerLifeRuntimeState
import com.example.data.InnerMoodState
import com.example.data.LocalPreferencesStore
import com.example.data.LumiMindEngine
import com.example.data.MemoryEchoCue
import com.example.data.PersistedInnerLife
import com.example.data.QuirkKind
import com.example.data.SocialPosture
import com.example.data.SubconsciousContextSnapshot
import com.example.data.TimeOfDayPhase
import com.example.sensory.computeLunarPhase
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Coordinates Lumi's persistent inner life: mood inertia, episodic traces, emergent quirks,
 * initiative bid resolution, and silent background Gemini subconscious reflection with
 * [interactionEpoch] stale-directive protection, session caps, and cooldown guards.
 */
internal class InnerLifeCoordinator(
    private val localPrefs: LocalPreferencesStore,
    private val mindEngine: LumiMindEngine,
    private val scope: CoroutineScope,
    private val currentProfileProvider: () -> CompanionProfile?,
    private val startupAbsenceProvider: () -> Long,
    private val isChargingProvider: () -> Boolean,
    private val isLampActiveProvider: () -> Boolean,
    private val currentTimePhaseProvider: () -> TimeOfDayPhase,
    private val realWorldVisitPhaseProvider: () -> String,
    private val currentWeatherLabelProvider: () -> String,
    private val onStatePersistedSyncAmbient: () -> Unit,
    private val consumePendingPeekEyeContact: () -> Long? = { null }
) {
    private var subconsciousJob: Job? = null
    private var innerLifePersistJob: Job? = null
    private var interactionEpoch: Long = 0L
    private var subconsciousCallsThisSession: Int = 0
    private var lastSubconsciousCallMillis: Long = 0L
    private var hasRunStartupSubconsciousCheck: Boolean = false
    private var lastSubconsciousAttemptFailed: Boolean = false
    private var lastAmbientQuirkSignalMillis: MutableMap<QuirkKind, Long> = mutableMapOf()
    private var hasLoadedInitialInnerLife: Boolean = false
    private var pendingInitialQuietReunionMinutes: Long? = null
    private var lastMusicSessionTraceMillis: Long = 0L
    private var lastNookRestTraceMillis: Long = 0L
    private var lastWakeDisturbedTraceMillis: Long = 0L
    private var lastQuietReunionTraceMillis: Long = 0L

    private val _innerLifeState = MutableStateFlow(InnerLifeRuntimeState())
    val innerLifeState: StateFlow<InnerLifeRuntimeState> = _innerLifeState.asStateFlow()

    fun loadInitialInnerLifeAsync() {
        scope.launch {
            loadInitialInnerLife()
        }
    }

    private suspend fun loadInitialInnerLife() {
        val now = System.currentTimeMillis()
        val persisted = localPrefs.readInnerLife()
        val decayedMood = persisted.mood.decayed(now)
        val decayedQuirks = persisted.quirks.withTimeDecay(now)
        val absence = startupAbsenceProvider()

        // Subtle local continuity before any async AI reflection arrives
        var bootMood = decayedMood
        var bootEcho = deriveLocalMemoryEcho(persisted.recentTraces, now)
        var bootQuirks = decayedQuirks
        if (absence >= 90L) {
            bootMood = bootMood.applyDeltas(
                dReserve = 0.08f,
                dClinginess = 0.05f,
                nowMillis = now
            )
            bootQuirks = bootQuirks.reinforce(QuirkKind.SHY_THRESHOLD, 0.05f, now)
            if (bootEcho == MemoryEchoCue.NONE) {
                bootEcho = MemoryEchoCue.LINGER_BEFORE_APPROACH
            }
        }

        val initialBid = deriveLocalSuggestedBid(
            mood = bootMood,
            timePhase = currentTimePhaseProvider(),
            isCharging = isChargingProvider(),
            lampActive = isLampActiveProvider()
        )
        _innerLifeState.value = InnerLifeRuntimeState(
            mood = bootMood,
            recentTraces = persisted.recentTraces,
            quirks = bootQuirks,
            suggestedBid = initialBid,
            memoryEchoCue = bootEcho,
            memoryEchoNonce = if (bootEcho != MemoryEchoCue.NONE) System.nanoTime() else 0L,
            knockHesitationScale = computeLocalKnockHesitation(bootMood),
            lastAiInferenceMillis = persisted.lastAiInferenceMillis
        )
        hasLoadedInitialInnerLife = true
        persistInnerLifeSnapshot()
        ingestPendingPeekEyeContact()
        pendingInitialQuietReunionMinutes?.let { queuedAbsence ->
            pendingInitialQuietReunionMinutes = null
            recordQuietReunionIfEligible(queuedAbsence)
        }
        requestSubconsciousReflectionIfEligible(reason = "session_reunion", isStartup = true)
    }

    fun onLampActivatedQuietPresence() {
        interactionEpoch++
        _innerLifeState.value = _innerLifeState.value.copy(
            suggestedBid = InitiativeBidKind.QUIET_PRESENCE,
            bidsPausedUntilUserAction = false
        )
    }

    fun consumeMemoryEcho() {
        val cur = _innerLifeState.value
        if (cur.memoryEchoCue != MemoryEchoCue.NONE) {
            _innerLifeState.value = cur.copy(memoryEchoCue = MemoryEchoCue.NONE)
        }
    }

    /**
     * Advances [interactionEpoch] (guarding against stale late-arriving AI posture overwrites),
     * clears idle bid pause, and gently updates mood inertia + episodic traces + quirk seeds.
     */
    fun onUserInteractionPulse(
        eventKind: EpisodicEventKind? = null,
        summary: String = "",
        dClinginess: Float = 0f,
        dPlayfulness: Float = 0f,
        dAbsorption: Float = 0f,
        dSerenity: Float = 0f,
        dReserve: Float = 0f,
        quirkHint: QuirkKind? = null,
        quirkGain: Float = 0f,
        eligibleForReflection: Boolean = false
    ) {
        interactionEpoch++
        val now = System.currentTimeMillis()
        val cur = _innerLifeState.value
        val hasMoodDelta = dClinginess != 0f || dPlayfulness != 0f || dAbsorption != 0f || dSerenity != 0f || dReserve != 0f
        val nextMood = if (hasMoodDelta) {
            cur.mood.applyDeltas(
                dClinginess = dClinginess,
                dPlayfulness = dPlayfulness,
                dAbsorption = dAbsorption,
                dSerenity = dSerenity,
                dReserve = dReserve,
                nowMillis = now
            )
        } else {
            cur.mood.decayed(now)
        }
        val nextQuirks = if (quirkHint != null && quirkGain > 0f) {
            cur.quirks.reinforce(quirkHint, quirkGain, now)
        } else {
            cur.quirks.withTimeDecay(now)
        }
        val nextTraces = if (eventKind != null && summary.isNotBlank()) {
            appendTrace(
                existing = cur.recentTraces,
                trace = EpisodicTrace(
                    kind = eventKind,
                    timestampMillis = now,
                    timePhase = currentTimePhaseProvider(),
                    weatherLabel = currentWeatherLabelProvider(),
                    weight = 0.68f,
                    summary = summary
                )
            )
        } else {
            cur.recentTraces
        }
        _innerLifeState.value = cur.copy(
            mood = nextMood,
            recentTraces = nextTraces,
            quirks = nextQuirks,
            knockHesitationScale = computeLocalKnockHesitation(nextMood),
            bidsPausedUntilUserAction = false
        )
        persistInnerLifeSnapshot()
        if (eligibleForReflection) {
            requestSubconsciousReflectionIfEligible(reason = eventKind?.name ?: "user_care", isStartup = false)
        }
    }

    fun onInitiativeBidTriggered(kind: InitiativeBidKind) {
        val cur = _innerLifeState.value
        if (kind.isActiveBid()) {
            _innerLifeState.value = cur.copy(
                sessionActiveBidsIssued = cur.sessionActiveBidsIssued + 1,
                suggestedBid = InitiativeBidKind.NONE
            )
        }
    }

    fun onInitiativeBidResolved(kind: InitiativeBidKind, accepted: Boolean) {
        val now = System.currentTimeMillis()
        val cur = _innerLifeState.value
        if (accepted) {
            interactionEpoch++
            val nextMood = cur.mood.applyDeltas(
                dClinginess = 0.11f,
                dPlayfulness = if (kind == InitiativeBidKind.INVITE_TRAIL_PLAY || kind == InitiativeBidKind.OFFER_LIGHT_SPECK) 0.10f else 0.04f,
                dSerenity = 0.05f,
                dReserve = -0.14f,
                dAbsorption = -0.06f,
                nowMillis = now
            )
            val label = when (kind) {
                InitiativeBidKind.NUDGE_FOR_PET -> "甘えの合図にやさしく撫でて応えてもらえた"
                InitiativeBidKind.OFFER_LIGHT_SPECK -> "差し出した光の泡を見つけて遊んでくれた"
                InitiativeBidKind.INVITE_TRAIL_PLAY -> "光の軌跡あそびの誘いに一緒に乗ってくれた"
                else -> "静かな時間を一緒に過ごせた"
            }
            val nextTraces = appendTrace(
                cur.recentTraces,
                EpisodicTrace(
                    kind = EpisodicEventKind.BID_ACCEPTED,
                    timestampMillis = now,
                    timePhase = currentTimePhaseProvider(),
                    weatherLabel = currentWeatherLabelProvider(),
                    weight = 0.88f,
                    summary = label
                )
            )
            _innerLifeState.value = cur.copy(
                mood = nextMood,
                recentTraces = nextTraces,
                knockHesitationScale = computeLocalKnockHesitation(nextMood),
                bidsPausedUntilUserAction = false
            )
            persistInnerLifeSnapshot()
            requestSubconsciousReflectionIfEligible(reason = "bid_accepted", isStartup = false)
        } else {
            // Strict idle guard: at most 1 mild reserve raise per session & pause active bids while unattended
            val canRaiseReserve = cur.sessionMissedReserveRaises < InnerLifeRuntimeState.MAX_MISSED_RESERVE_RAISES_PER_SESSION
            val nextMood = if (canRaiseReserve) {
                cur.mood.applyDeltas(
                    dReserve = 0.10f,
                    dAbsorption = 0.06f,
                    dClinginess = -0.04f,
                    nowMillis = now
                )
            } else {
                cur.mood.decayed(now)
            }
            val nextTraces = if (canRaiseReserve) {
                appendTrace(
                    cur.recentTraces,
                    EpisodicTrace(
                        kind = EpisodicEventKind.BID_MISSED,
                        timestampMillis = now,
                        timePhase = currentTimePhaseProvider(),
                        weatherLabel = currentWeatherLabelProvider(),
                        weight = 0.52f,
                        summary = "小さな誘いに気づかれず、そっと隅へ戻った"
                    )
                )
            } else {
                cur.recentTraces
            }
            _innerLifeState.value = cur.copy(
                mood = nextMood,
                recentTraces = nextTraces,
                knockHesitationScale = computeLocalKnockHesitation(nextMood),
                sessionMissedReserveRaises = if (canRaiseReserve) cur.sessionMissedReserveRaises + 1 else cur.sessionMissedReserveRaises,
                bidsPausedUntilUserAction = true
            )
            persistInnerLifeSnapshot()
        }
    }

    fun onAmbientQuirkSignal(kind: QuirkKind, amount: Float = 0.045f) {
        val now = System.currentTimeMillis()
        val last = lastAmbientQuirkSignalMillis[kind] ?: 0L
        if (now - last < 45_000L) return
        lastAmbientQuirkSignalMillis[kind] = now

        val cur = _innerLifeState.value
        val nextQuirks = cur.quirks.reinforce(kind, amount.coerceIn(0.01f, 0.09f), now)
        if (nextQuirks != cur.quirks) {
            _innerLifeState.value = cur.copy(quirks = nextQuirks)
            persistInnerLifeSnapshot()
        }
        if (kind == QuirkKind.AFTERBEAT_SWAY &&
            hasLoadedInitialInnerLife &&
            (now - lastMusicSessionTraceMillis) >= MUSIC_SESSION_TRACE_COOLDOWN_MS
        ) {
            lastMusicSessionTraceMillis = now
            recordEpisodicEvent(
                kind = EpisodicEventKind.MUSIC_SESSION,
                summary = "音楽のリズムに合わせてゆらゆら揺れた",
                weight = 0.72f,
                dPlayfulness = 0.05f,
                dSerenity = 0.03f,
                dAbsorption = -0.02f
            )
        }
    }

    fun ingestPendingPeekEyeContact() {
        if (!hasLoadedInitialInnerLife) return
        val peekTs = consumePendingPeekEyeContact() ?: return
        val now = System.currentTimeMillis()
        if ((now - peekTs) > PEEK_EYE_CONTACT_MAX_AGE_MS) return
        recordEpisodicEvent(
            kind = EpisodicEventKind.PEEK_EYE_CONTACT,
            summary = "別の画面の端からそっと覗いて目が合った",
            weight = 0.74f,
            dClinginess = 0.04f,
            dPlayfulness = 0.05f,
            dReserve = -0.03f,
            quirkHint = QuirkKind.EDGE_TAPPER,
            quirkGain = 0.04f
        )
    }

    fun recordQuietReunionIfEligible(absenceMinutes: Long) {
        if (absenceMinutes < 20L) return
        if (!hasLoadedInitialInnerLife) {
            pendingInitialQuietReunionMinutes = maxOf(pendingInitialQuietReunionMinutes ?: 0L, absenceMinutes)
            return
        }
        val now = System.currentTimeMillis()
        if ((now - lastQuietReunionTraceMillis) < QUIET_REUNION_TRACE_COOLDOWN_MS) return
        lastQuietReunionTraceMillis = now
        val isLong = absenceMinutes >= 90L
        recordEpisodicEvent(
            kind = EpisodicEventKind.QUIET_REUNION,
            summary = if (isLong) "ひさしぶりの再会に、そっと目を輝かせた" else "また会えた気配に、小さく近づいてきた",
            weight = if (isLong) 0.84f else 0.68f,
            dClinginess = if (isLong) 0.06f else 0.04f,
            dSerenity = 0.03f,
            dReserve = if (isLong) 0.02f else -0.04f,
            quirkHint = if (isLong) QuirkKind.SHY_THRESHOLD else null,
            quirkGain = if (isLong) 0.035f else 0f
        )
    }

    fun recordNookRestIfEligible() {
        if (!hasLoadedInitialInnerLife) return
        val now = System.currentTimeMillis()
        if ((now - lastNookRestTraceMillis) < NOOK_REST_TRACE_COOLDOWN_MS) return
        lastNookRestTraceMillis = now
        recordEpisodicEvent(
            kind = EpisodicEventKind.NOOK_REST,
            summary = "お気に入りの隅っこで静かに丸くなっていた",
            weight = 0.66f,
            dSerenity = 0.05f,
            dAbsorption = 0.03f,
            quirkHint = QuirkKind.NOOK_HOP,
            quirkGain = 0.035f
        )
    }

    fun recordWakeDisturbedIfEligible(fromShake: Boolean) {
        if (!hasLoadedInitialInnerLife) return
        val now = System.currentTimeMillis()
        if ((now - lastWakeDisturbedTraceMillis) < WAKE_DISTURBED_TRACE_COOLDOWN_MS) return
        lastWakeDisturbedTraceMillis = now
        recordEpisodicEvent(
            kind = EpisodicEventKind.WAKE_DISTURBED,
            summary = if (fromShake) "急に揺れて目を丸くし、少しびっくりした" else "うたた寝の途中でそっと起こされた",
            weight = if (fromShake) 0.70f else 0.56f,
            dSerenity = -0.04f,
            dAbsorption = -0.05f,
            dReserve = if (fromShake) 0.06f else 0.03f
        )
    }

    fun recordEpisodicEvent(
        kind: EpisodicEventKind,
        summary: String,
        weight: Float,
        dClinginess: Float = 0f,
        dPlayfulness: Float = 0f,
        dAbsorption: Float = 0f,
        dSerenity: Float = 0f,
        dReserve: Float = 0f,
        quirkHint: QuirkKind? = null,
        quirkGain: Float = 0f
    ) {
        val now = System.currentTimeMillis()
        val cur = _innerLifeState.value
        val nextMood = cur.mood.applyDeltas(
            dClinginess = dClinginess,
            dPlayfulness = dPlayfulness,
            dAbsorption = dAbsorption,
            dSerenity = dSerenity,
            dReserve = dReserve,
            nowMillis = now
        )
        val nextQuirks = if (quirkHint != null && quirkGain > 0f) {
            cur.quirks.reinforce(quirkHint, quirkGain, now)
        } else {
            cur.quirks
        }
        val nextTraces = appendTrace(
            cur.recentTraces,
            EpisodicTrace(
                kind = kind,
                timestampMillis = now,
                timePhase = currentTimePhaseProvider(),
                weatherLabel = currentWeatherLabelProvider(),
                weight = weight,
                summary = summary
            )
        )
        _innerLifeState.value = cur.copy(
            mood = nextMood,
            recentTraces = nextTraces,
            quirks = nextQuirks,
            knockHesitationScale = computeLocalKnockHesitation(nextMood)
        )
        persistInnerLifeSnapshot()
    }

    /**
     * Quietly runs the non-verbal backend Gemini interpreter at natural turning points.
     * - Rate-limited: >= 10 min on startup, >= 4 min cooldown in-session, max 3 calls/session.
     * - Stale-directive guard: compares [interactionEpoch] before & after inference so late results
     *   never overwrite a user's active warm interaction with an outdated posture/bid.
     * - Completely silent on offline/errors (zero UI errors, zero spinners).
     */
    fun requestSubconsciousReflectionIfEligible(
        reason: String,
        isStartup: Boolean = false
    ) {
        val now = System.currentTimeMillis()
        if (subconsciousJob?.isActive == true) return

        val cur = _innerLifeState.value
        val allowed = shouldAllowSubconsciousReflection(
            callsThisSession = subconsciousCallsThisSession,
            maxCallsPerSession = MAX_SUBCONSCIOUS_CALLS_PER_SESSION,
            isStartup = isStartup,
            hasRunStartupCheck = hasRunStartupSubconsciousCheck,
            lastAiInferenceMillis = cur.lastAiInferenceMillis,
            lastAttemptMillis = lastSubconsciousCallMillis,
            lastAttemptFailed = lastSubconsciousAttemptFailed,
            nowMillis = now,
            startupMinGapMs = STARTUP_SUBCONSCIOUS_MIN_GAP_MS,
            inSessionCooldownMs = IN_SESSION_SUBCONSCIOUS_COOLDOWN_MS,
            failedRetryCooldownMs = FAILED_SUBCONSCIOUS_RETRY_COOLDOWN_MS
        )
        if (!allowed) return
        if (isStartup) {
            hasRunStartupSubconsciousCheck = true
        }

        val startEpoch = interactionEpoch
        val profile = currentProfileProvider()
        val lunar = computeLunarPhase(now)
        val phase = currentTimePhaseProvider()
        val snapshot = SubconsciousContextSnapshot(
            companionName = profile?.name ?: CompanionRepository.DEFAULT_COMPANION_NAME,
            daysTogether = profile?.daysTogether(now) ?: 1,
            timePhase = phase,
            weatherLabel = currentWeatherLabelProvider(),
            lunarIllumination = lunar.illumination,
            absenceMinutes = startupAbsenceProvider(),
            isCharging = isChargingProvider(),
            lampActive = isLampActiveProvider(),
            currentMood = cur.mood.decayed(now),
            recentTraces = cur.recentTraces,
            activeQuirks = cur.quirks.activeQuirks,
            reason = reason
        )

        lastSubconsciousCallMillis = now

        subconsciousJob = scope.launch {
            try {
                val directive = mindEngine.interpretSubconscious(snapshot)
                subconsciousCallsThisSession++
                lastSubconsciousAttemptFailed = false
                val arrivalNow = System.currentTimeMillis()
                val latest = _innerLifeState.value
                val userActedInMeantime = (interactionEpoch != startEpoch)

                // Always allow gentle mood bias & subtle quirk reinforcement
                val biasScale = if (userActedInMeantime) 0.45f else 1.0f
                val postureToApply = if (userActedInMeantime) null else directive.socialPosture
                val updatedMood = latest.mood.applyDeltas(
                    dClinginess = directive.clinginessDelta * biasScale,
                    dPlayfulness = directive.playfulnessDelta * biasScale,
                    dAbsorption = directive.absorptionDelta * biasScale,
                    dSerenity = directive.serenityDelta * biasScale,
                    dReserve = directive.reserveDelta * biasScale,
                    postureOverride = postureToApply,
                    nowMillis = arrivalNow
                )
                val updatedQuirks = directive.quirkSeedHint?.let { hint ->
                    latest.quirks.reinforce(hint, 0.045f, arrivalNow)
                } ?: latest.quirks

                val quietModeNow = isLampActiveProvider() ||
                    isChargingProvider() ||
                    realWorldVisitPhaseProvider() == TimeOfDayPhase.NIGHT.name
                val resolvedBid = when {
                    userActedInMeantime -> latest.suggestedBid
                    quietModeNow && directive.suggestedBid.isActiveBid() -> InitiativeBidKind.QUIET_PRESENCE
                    else -> directive.suggestedBid
                }
                val resolvedEcho = if (userActedInMeantime || directive.memoryEchoCue == MemoryEchoCue.NONE) {
                    latest.memoryEchoCue
                } else {
                    directive.memoryEchoCue
                }
                val resolvedEchoNonce = if (!userActedInMeantime && directive.memoryEchoCue != MemoryEchoCue.NONE) {
                    System.nanoTime()
                } else {
                    latest.memoryEchoNonce
                }

                _innerLifeState.value = latest.copy(
                    mood = updatedMood,
                    quirks = updatedQuirks,
                    suggestedBid = resolvedBid,
                    memoryEchoCue = resolvedEcho,
                    memoryEchoNonce = resolvedEchoNonce,
                    knockHesitationScale = if (userActedInMeantime) {
                        latest.knockHesitationScale
                    } else {
                        directive.knockHesitationScale
                    },
                    lastAiInferenceMillis = arrivalNow
                )
                persistInnerLifeSnapshot()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastSubconsciousAttemptFailed = true
                lastSubconsciousCallMillis = System.currentTimeMillis()
                // Silent resilience: never show an error banner in the quiet terrarium
                Log.w(TAG, "Silent subconscious reflection skipped (${e.javaClass.simpleName}): ${e.message}")
            }
        }
    }

    private fun deriveLocalMemoryEcho(traces: List<EpisodicTrace>, nowMs: Long): MemoryEchoCue {
        val recent = traces.lastOrNull { (nowMs - it.timestampMillis) <= 20L * 3_600_000L } ?: return MemoryEchoCue.NONE
        return when (recent.kind) {
            EpisodicEventKind.RAINY_LAMP_NIGHT -> MemoryEchoCue.GLANCE_LAMP_SPOT
            EpisodicEventKind.NOOK_REST -> MemoryEchoCue.DRIFT_TO_NOOK
            EpisodicEventKind.BID_MISSED -> MemoryEchoCue.LINGER_BEFORE_APPROACH
            else -> if (recent.weatherLabel.contains("RAIN", ignoreCase = true)) {
                MemoryEchoCue.LOOK_AT_SKY_RAIN
            } else {
                MemoryEchoCue.NONE
            }
        }
    }

    private fun deriveLocalSuggestedBid(
        mood: InnerMoodState,
        timePhase: TimeOfDayPhase,
        isCharging: Boolean,
        lampActive: Boolean
    ): InitiativeBidKind {
        if (lampActive || isCharging || timePhase == TimeOfDayPhase.NIGHT) {
            return InitiativeBidKind.QUIET_PRESENCE
        }
        return when {
            mood.posture == SocialPosture.SEEKING_ATTENTION || mood.clinginess >= 0.64f ->
                InitiativeBidKind.NUDGE_FOR_PET
            mood.playfulness >= 0.62f && mood.reserve < 0.42f ->
                if (Random.nextBoolean()) InitiativeBidKind.INVITE_TRAIL_PLAY else InitiativeBidKind.OFFER_LIGHT_SPECK
            mood.serenity >= 0.68f && mood.playfulness < 0.50f ->
                InitiativeBidKind.QUIET_PRESENCE
            Random.nextFloat() < 0.45f ->
                InitiativeBidKind.OFFER_LIGHT_SPECK
            else -> InitiativeBidKind.NONE
        }
    }

    private fun computeLocalKnockHesitation(mood: InnerMoodState): Float = when (mood.posture) {
        SocialPosture.SELF_ABSORBED -> 1.28f
        SocialPosture.SHY_WAIT -> 1.20f
        SocialPosture.SOFT_SULK -> 1.35f
        SocialPosture.SEEKING_ATTENTION -> 0.72f
        SocialPosture.OPEN_WARM -> 0.92f
    }

    private fun appendTrace(
        existing: List<EpisodicTrace>,
        trace: EpisodicTrace
    ): List<EpisodicTrace> = (existing + trace).takeLast(PersistedInnerLife.MAX_TRACES)

    private fun persistInnerLifeSnapshot() {
        innerLifePersistJob?.cancel()
        innerLifePersistJob = scope.launch {
            val cur = _innerLifeState.value
            val persisted = PersistedInnerLife(
                mood = cur.mood,
                recentTraces = cur.recentTraces,
                quirks = cur.quirks,
                lastAiInferenceMillis = cur.lastAiInferenceMillis
            )
            localPrefs.saveInnerLife(persisted)
        }
        onStatePersistedSyncAmbient()
    }

    companion object {
        private const val TAG = "InnerLifeCoord"
        private const val STARTUP_SUBCONSCIOUS_MIN_GAP_MS = 10L * 60_000L
        private const val IN_SESSION_SUBCONSCIOUS_COOLDOWN_MS = 4L * 60_000L
        private const val FAILED_SUBCONSCIOUS_RETRY_COOLDOWN_MS = 60_000L
        private const val MAX_SUBCONSCIOUS_CALLS_PER_SESSION = 3
        private const val MUSIC_SESSION_TRACE_COOLDOWN_MS = 10L * 60_000L
        private const val NOOK_REST_TRACE_COOLDOWN_MS = 12L * 60_000L
        private const val WAKE_DISTURBED_TRACE_COOLDOWN_MS = 8L * 60_000L
        private const val QUIET_REUNION_TRACE_COOLDOWN_MS = 15L * 60_000L
        private const val PEEK_EYE_CONTACT_MAX_AGE_MS = 24L * 3_600_000L
    }
}

internal fun shouldAllowSubconsciousReflection(
    callsThisSession: Int,
    maxCallsPerSession: Int,
    isStartup: Boolean,
    hasRunStartupCheck: Boolean,
    lastAiInferenceMillis: Long,
    lastAttemptMillis: Long,
    lastAttemptFailed: Boolean,
    nowMillis: Long,
    startupMinGapMs: Long,
    inSessionCooldownMs: Long,
    failedRetryCooldownMs: Long
): Boolean {
    if (callsThisSession >= maxCallsPerSession) return false
    if (isStartup) {
        if (hasRunStartupCheck) return false
        if (lastAiInferenceMillis > 0L && (nowMillis - lastAiInferenceMillis) < startupMinGapMs) {
            return false
        }
    } else {
        val minGap = if (lastAttemptFailed) failedRetryCooldownMs else inSessionCooldownMs
        if (lastAttemptMillis > 0L && (nowMillis - lastAttemptMillis) < minGap) {
            return false
        }
    }
    return true
}
