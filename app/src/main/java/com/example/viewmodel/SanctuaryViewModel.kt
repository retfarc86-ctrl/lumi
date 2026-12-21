package com.example.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AuraColor
import com.example.data.CompanionProfile
import com.example.data.CompanionStore
import com.example.data.EpisodicEventKind
import com.example.data.FavoriteNookProfile
import com.example.data.GestureTriggerEvent
import com.example.data.GroundKeepsakeDrop
import com.example.data.GrowthStage
import com.example.data.IncenseOfLightState
import com.example.data.InitiativeBidKind
import com.example.data.InnerLifeRuntimeState
import com.example.data.KeepsakeEntry
import com.example.data.LivingHabitProfile
import com.example.data.LivingTintProfile
import com.example.data.LocalPreferencesStore
import com.example.data.LumiMindEngine
import com.example.data.PeekPreferencesCache
import com.example.data.PlayToy
import com.example.data.QuirkKind
import com.example.data.TactileHabitKind
import com.example.data.TerrariumSheet
import com.example.data.TreatItem
import com.example.data.UiState
import com.example.data.VoiceEmotion
import com.example.data.computeLivingHabits
import com.example.data.computeLivingTint
import com.example.data.formatRecentMemoriesForMind
import com.example.sensory.LiveWeatherSnapshot
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PendingTreatEvent(
    val id: Long = System.nanoTime(),
    val treat: TreatItem
)

data class ReunionCelebrationEvent(
    val id: Long = System.nanoTime(),
    val isLong: Boolean
)

internal fun resolveReunionEligibility(absenceMinutes: Long): Boolean? = when {
    absenceMinutes >= 90L -> true
    absenceMinutes >= 20L -> false
    else -> null
}

/**
 * Slim top-level ViewModel facade for Lumi's non-verbal terrarium sanctuary.
 *
 * Owns Firestore companion/keepsake streams and direct care persistence while delegating
 * specialized responsibilities to:
 * - [SanctuaryPreferencesCoordinator]: local settings, real-world weather cache, ambient sync
 * - [SanctuaryEnvironmentCoordinator]: quiet lamp loop, keepsake drops/collection, autonomous charm
 * - [InnerLifeCoordinator]: mood inertia, episodic traces, quirks, silent Gemini subconscious reflection
 * - [VoiceAndGestureCoordinator]: spoken voice Gemini inference, offline fallback, gesture triggers
 */
class SanctuaryViewModel(
    private val appContext: Context,
    private val repository: CompanionStore,
    private val currentUserId: String,
    private val localPrefs: LocalPreferencesStore = LocalPreferencesStore(appContext),
    private val mindEngine: LumiMindEngine = LumiMindEngine()
) : ViewModel() {

    private var hasEnsuredProfile = false
    private var hasEvaluatedColdStartReunion = false
    private var lastBackgroundedInSessionMillis = 0L
    private var lastPetSyncMillis = 0L
    private var lastPlaySyncMillis = 0L
    private var lastCelebratedStageNumber: Int? = null
    private var evolutionClearJob: Job? = null
    private var reunionClearJob: Job? = null
    private val companionRetryTrigger = MutableStateFlow(0)
    private val keepsakesRetryTrigger = MutableStateFlow(0)

    private val _activeSheet = MutableStateFlow(TerrariumSheet.NONE)
    val activeSheet: StateFlow<TerrariumSheet> = _activeSheet.asStateFlow()

    private val _evolutionCelebrationStage = MutableStateFlow<GrowthStage?>(null)
    val evolutionCelebrationStage: StateFlow<GrowthStage?> = _evolutionCelebrationStage.asStateFlow()

    private val _reunionEvent = MutableStateFlow<ReunionCelebrationEvent?>(null)
    val reunionEvent: StateFlow<ReunionCelebrationEvent?> = _reunionEvent.asStateFlow()

    private val preferencesCoordinator = SanctuaryPreferencesCoordinator(
        appContext = appContext,
        localPrefs = localPrefs,
        scope = viewModelScope
    )

    private val environmentCoordinator: SanctuaryEnvironmentCoordinator = SanctuaryEnvironmentCoordinator(
        repository = repository,
        currentUserId = currentUserId,
        localPrefs = localPrefs,
        scope = viewModelScope,
        startupAbsenceProvider = { preferencesCoordinator.startupAbsenceMinutes.value },
        weatherPreferenceProvider = { preferencesCoordinator.weatherPreference.value },
        currentProfileProvider = { (companionState.value as? UiState.Success)?.data },
        currentTimePhaseProvider = { preferencesCoordinator.currentTimePhase() },
        currentWeatherAmbienceProvider = { preferencesCoordinator.currentWeatherAmbience() },
        currentWeatherLabelProvider = { preferencesCoordinator.currentWeatherLabel() },
        keepsakesProvider = { (keepsakesState.value as? UiState.Success)?.data ?: emptyList() },
        innerMoodProvider = { innerLifeCoordinator.innerLifeState.value.mood }
    )

    private val innerLifeCoordinator: InnerLifeCoordinator = InnerLifeCoordinator(
        localPrefs = localPrefs,
        mindEngine = mindEngine,
        scope = viewModelScope,
        currentProfileProvider = { (companionState.value as? UiState.Success)?.data },
        startupAbsenceProvider = { preferencesCoordinator.startupAbsenceMinutes.value },
        isChargingProvider = { environmentCoordinator.latestIsCharging },
        isLampActiveProvider = { environmentCoordinator.lampActive.value },
        currentTimePhaseProvider = { preferencesCoordinator.currentTimePhase() },
        realWorldVisitPhaseProvider = { preferencesCoordinator.realWorldVisitPhase() },
        currentWeatherLabelProvider = { preferencesCoordinator.currentWeatherLabel() },
        onStatePersistedSyncAmbient = {
            (companionState.value as? UiState.Success)?.data?.let { profile ->
                syncAmbientSnapshot(profile)
            }
        },
        consumePendingPeekEyeContact = { PeekPreferencesCache.consumePendingPeekEyeContact(appContext) }
    )

    private val voiceAndGestureCoordinator = VoiceAndGestureCoordinator(
        appContext = appContext,
        repository = repository,
        currentUserId = currentUserId,
        mindEngine = mindEngine,
        scope = viewModelScope,
        currentProfileProvider = { (companionState.value as? UiState.Success)?.data },
        currentTimePhaseProvider = { preferencesCoordinator.currentTimePhase() },
        realWorldVisitPhaseProvider = { preferencesCoordinator.realWorldVisitPhase() },
        currentWeatherAmbienceProvider = { preferencesCoordinator.currentWeatherAmbience() },
        isChargingProvider = { environmentCoordinator.latestIsCharging },
        batteryPercentProvider = { environmentCoordinator.latestBatteryPercent },
        recentMemoriesProvider = {
            formatRecentMemoriesForMind(innerLifeCoordinator.innerLifeState.value.recentTraces)
        },
        onVoiceInteractionStarted = { innerLifeCoordinator.onUserInteractionPulse() },
        onVoiceEmotionResolved = { emotion ->
            applyVoiceEmotionPulse(emotion)
        }
    )

    // Delegated UI StateFlows
    val startupAbsenceMinutes: StateFlow<Long> = preferencesCoordinator.startupAbsenceMinutes
    val soundEnabled: StateFlow<Boolean> = preferencesCoordinator.soundEnabled
    val soundVolume: StateFlow<Float> = preferencesCoordinator.soundVolume
    val ambientSoundEnabled: StateFlow<Boolean> = preferencesCoordinator.ambientSoundEnabled
    val hapticsEnabled: StateFlow<Boolean> = preferencesCoordinator.hapticsEnabled
    val notificationPeekEnabled: StateFlow<Boolean> = preferencesCoordinator.notificationPeekEnabled
    val allowedPeekPackages: StateFlow<Set<String>> = preferencesCoordinator.allowedPeekPackages
    val realWeatherEnabled: StateFlow<Boolean> = preferencesCoordinator.realWeatherEnabled
    val liveWeather: StateFlow<LiveWeatherSnapshot?> = preferencesCoordinator.liveWeather
    val favoriteNook: StateFlow<FavoriteNookProfile> = preferencesCoordinator.favoriteNook
    val groundKeepsake: StateFlow<GroundKeepsakeDrop?> = preferencesCoordinator.groundKeepsake
    val lampActive: StateFlow<Boolean> = environmentCoordinator.lampActive
    val incenseState: StateFlow<IncenseOfLightState> = environmentCoordinator.incenseState
    val incenseEffectEvent: StateFlow<IncenseEffectEvent?> = environmentCoordinator.incenseEffectEvent
    val localKeepsakeTimestamps: StateFlow<Map<String, Long>> = environmentCoordinator.localKeepsakeTimestamps
    val innerLifeState: StateFlow<InnerLifeRuntimeState> = innerLifeCoordinator.innerLifeState
    val activeVoiceEmotion: StateFlow<VoiceEmotion?> = voiceAndGestureCoordinator.activeVoiceEmotion
    val gestureEvent: StateFlow<GestureTriggerEvent?> = voiceAndGestureCoordinator.gestureEvent

    @OptIn(ExperimentalCoroutinesApi::class)
    val companionState: StateFlow<UiState<CompanionProfile>> = companionRetryTrigger
        .flatMapLatest {
            repository.observeCompanion(currentUserId)
                .map<CompanionProfile?, UiState<CompanionProfile>> { profile ->
                    if (profile == null) {
                        triggerInitialSetupIfNeeded()
                        UiState.Loading
                    } else {
                        syncAmbientSnapshot(profile)
                        checkGrowthStageEvolution(profile)
                        preferencesCoordinator.updateStartupAbsenceFromProfileOnce(profile)
                        evaluateColdStartReunionOnce()
                        environmentCoordinator.onProfileAvailable(profile)
                        UiState.Success(profile)
                    }
                }
                .onStart { emit(UiState.Loading) }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val rootError = firestoreError ?: error
                    Log.w(TAG, "Error observing companion", rootError)
                    emit(UiState.Error(rootError.message ?: "データの読み込みに失敗しました"))
                }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val livingTint: StateFlow<LivingTintProfile?> = combine(
        companionState,
        preferencesCoordinator.rhythmExposure
    ) { state, exposure ->
        val profile = (state as? UiState.Success)?.data ?: return@combine null
        val tint = computeLivingTint(profile, exposure)
        syncAmbientSnapshot(profile, tintOverride = tint)
        tint
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = null
    )

    val livingHabits: StateFlow<LivingHabitProfile> = combine(
        companionState,
        preferencesCoordinator.rhythmExposure
    ) { state, exposure ->
        val profile = (state as? UiState.Success)?.data ?: return@combine LivingHabitProfile()
        computeLivingHabits(profile, exposure)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = LivingHabitProfile()
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    val keepsakesState: StateFlow<UiState<List<KeepsakeEntry>>> = combine(
        companionRetryTrigger,
        keepsakesRetryTrigger
    ) { companionTick, keepsakeTick -> companionTick + keepsakeTick }
        .flatMapLatest {
            repository.observeKeepsakes(currentUserId)
                .map<List<KeepsakeEntry>, UiState<List<KeepsakeEntry>>> { UiState.Success(it) }
                .onStart { emit(UiState.Loading) }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val rootError = firestoreError ?: error
                    Log.w(TAG, "Error observing keepsakes", rootError)
                    emit(UiState.Error(rootError.message ?: "落とし物の読み込みに失敗しました"))
                }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    init {
        viewModelScope.launch {
            lastCelebratedStageNumber = localPrefs.lastCelebratedStage.first()
            (companionState.value as? UiState.Success)?.data?.let { checkGrowthStageEvolution(it) }
        }
        preferencesCoordinator.startSessionObservations()
        innerLifeCoordinator.loadInitialInnerLifeAsync()
        triggerInitialSetupIfNeeded()
    }

    private fun checkGrowthStageEvolution(profile: CompanionProfile) {
        val celebrated = lastCelebratedStageNumber ?: return
        val currentStage = profile.growthStage()
        if (currentStage.stageNumber > celebrated) {
            lastCelebratedStageNumber = currentStage.stageNumber
            _evolutionCelebrationStage.value = currentStage
            evolutionClearJob?.cancel()
            evolutionClearJob = viewModelScope.launch {
                localPrefs.setLastCelebratedStage(currentStage.stageNumber)
                delay(EVOLUTION_CELEBRATION_DURATION_MS)
                if (_evolutionCelebrationStage.value == currentStage) {
                    _evolutionCelebrationStage.value = null
                }
            }
        }
    }

    private fun evaluateColdStartReunionOnce() {
        if (hasEvaluatedColdStartReunion) return
        hasEvaluatedColdStartReunion = true
        val absence = preferencesCoordinator.startupAbsenceMinutes.value
        triggerReunionIfEligible(absenceMinutes = absence, delayMs = 580L)
    }

    private fun triggerReunionIfEligible(absenceMinutes: Long, delayMs: Long) {
        val isLong = resolveReunionEligibility(absenceMinutes) ?: return
        innerLifeCoordinator.recordQuietReunionIfEligible(absenceMinutes)
        reunionClearJob?.cancel()
        reunionClearJob = viewModelScope.launch {
            if (delayMs > 0L) delay(delayMs)
            val event = ReunionCelebrationEvent(isLong = isLong)
            _reunionEvent.value = event
            delay(REUNION_EVENT_DURATION_MS)
            if (_reunionEvent.value?.id == event.id) {
                _reunionEvent.value = null
            }
        }
    }

    private fun triggerInitialSetupIfNeeded() {
        if (hasEnsuredProfile) return
        hasEnsuredProfile = true
        viewModelScope.launch {
            val result = repository.ensureCompanionExists(currentUserId)
            if (result.isFailure) {
                hasEnsuredProfile = false
                Log.w(TAG, "Initial companion cloud sync failed")
            }
        }
    }

    private fun syncAmbientSnapshot(
        profile: CompanionProfile,
        tintOverride: LivingTintProfile? = null
    ) {
        preferencesCoordinator.syncAmbientSnapshot(
            profile = profile,
            innerLife = innerLifeCoordinator.innerLifeState.value,
            currentTint = livingTint.value,
            tintOverride = tintOverride
        )
    }

    fun retryInitialSetup() {
        hasEnsuredProfile = false
        companionRetryTrigger.value += 1
        triggerInitialSetupIfNeeded()
    }

    fun retryKeepsakes() {
        keepsakesRetryTrigger.value += 1
    }

    fun openSheet(sheet: TerrariumSheet) {
        _activeSheet.value = sheet
    }

    fun closeSheet() {
        _activeSheet.value = TerrariumSheet.NONE
    }

    // ---- Preferences, Weather & Lifecycle Delegation ----

    fun onSessionResumed() {
        environmentCoordinator.onSessionResumed()
        innerLifeCoordinator.ingestPendingPeekEyeContact()
        val backgroundedAt = lastBackgroundedInSessionMillis
        if (backgroundedAt > 0L) {
            val awayMinutes = ((System.currentTimeMillis() - backgroundedAt).coerceAtLeast(0L)) / 60_000L
            lastBackgroundedInSessionMillis = 0L
            triggerReunionIfEligible(absenceMinutes = awayMinutes, delayMs = 280L)
        }
    }

    fun onSessionBackgrounded() {
        lastBackgroundedInSessionMillis = System.currentTimeMillis()
        environmentCoordinator.onSessionBackgrounded()
        preferencesCoordinator.onSessionBackgrounded()
    }

    fun toggleSound() = preferencesCoordinator.toggleSound()
    fun setSoundVolume(volume: Float) = preferencesCoordinator.setSoundVolume(volume)
    fun toggleAmbientSound() = preferencesCoordinator.toggleAmbientSound()
    fun toggleHaptics() = preferencesCoordinator.toggleHaptics()
    fun toggleNotificationPeek() = preferencesCoordinator.toggleNotificationPeek()
    fun toggleAllowedPeekPackage(packageName: String) = preferencesCoordinator.toggleAllowedPeekPackage(packageName)
    fun setRealWeatherEnabled(enabled: Boolean) = preferencesCoordinator.setRealWeatherEnabled(enabled)
    fun refreshRealWeatherIfNeeded(force: Boolean = false) = preferencesCoordinator.refreshRealWeatherIfNeeded(force)
    fun recordTactileNook(normX: Float, normY: Float, kind: TactileHabitKind) {
        preferencesCoordinator.recordTactileNook(normX, normY, kind)
        if (kind == TactileHabitKind.CALM_STAY) {
            innerLifeCoordinator.recordNookRestIfEligible()
        }
    }

    fun onWakeDisturbed(fromShake: Boolean) =
        innerLifeCoordinator.recordWakeDisturbedIfEligible(fromShake)

    // ---- Environment, Lamp / Incense of Light & Keepsakes Delegation ----

    fun updateDevicePower(isCharging: Boolean, batteryPercent: Int) =
        environmentCoordinator.updateDevicePower(isCharging, batteryPercent)

    fun toggleLamp() {
        onToolLampTapped()
    }

    fun onToolLampTapped() {
        environmentCoordinator.onToolLampTapped(
            onLampActivated = {
                innerLifeCoordinator.onLampActivatedQuietPresence()
                _activeSheet.value = TerrariumSheet.NONE
            },
            onLampQuirkTick = { quirk, amount ->
                innerLifeCoordinator.onAmbientQuirkSignal(quirk, amount)
            },
            onLampEpisodicMoment = { kind, summary, weight, dSerenity, dReserve, quirkHint, quirkGain ->
                innerLifeCoordinator.recordEpisodicEvent(
                    kind = kind,
                    summary = summary,
                    weight = weight,
                    dSerenity = dSerenity,
                    dReserve = dReserve,
                    quirkHint = quirkHint,
                    quirkGain = quirkGain
                )
            }
        )
    }

    fun igniteIncense() = environmentCoordinator.igniteIncense()

    fun extinguishIncense() = environmentCoordinator.extinguishIncense()

    fun cancelIncenseIfPreBurn() = environmentCoordinator.cancelIncenseIfPreBurn()

    fun swapIncenseKeepsake() = environmentCoordinator.swapIncenseKeepsake()

    fun consumeIncenseEffectEvent(eventId: Long) =
        environmentCoordinator.consumeIncenseEffectEvent(eventId)

    fun setLampActive(active: Boolean) {
        environmentCoordinator.setLampActive(
            active = active,
            onLampActivated = {
                innerLifeCoordinator.onLampActivatedQuietPresence()
                _activeSheet.value = TerrariumSheet.NONE
            },
            onLampQuirkTick = { quirk, amount ->
                innerLifeCoordinator.onAmbientQuirkSignal(quirk, amount)
            },
            onLampEpisodicMoment = { kind, summary, weight, dSerenity, dReserve, quirkHint, quirkGain ->
                innerLifeCoordinator.recordEpisodicEvent(
                    kind = kind,
                    summary = summary,
                    weight = weight,
                    dSerenity = dSerenity,
                    dReserve = dReserve,
                    quirkHint = quirkHint,
                    quirkGain = quirkGain
                )
            }
        )
    }

    fun collectGroundKeepsake(drop: GroundKeepsakeDrop) =
        environmentCoordinator.collectGroundKeepsake(drop)

    // ---- Voice & Gesture Delegation ----

    fun triggerRandomUnlockedGesture() = voiceAndGestureCoordinator.triggerRandomUnlockedGesture()
    fun onSpokenToLumi(utterance: String) = voiceAndGestureCoordinator.onSpokenToLumi(utterance)

    // ---- Inner Life Delegation ----

    fun consumeMemoryEcho() = innerLifeCoordinator.consumeMemoryEcho()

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
    ) = innerLifeCoordinator.onUserInteractionPulse(
        eventKind = eventKind,
        summary = summary,
        dClinginess = dClinginess,
        dPlayfulness = dPlayfulness,
        dAbsorption = dAbsorption,
        dSerenity = dSerenity,
        dReserve = dReserve,
        quirkHint = quirkHint,
        quirkGain = quirkGain,
        eligibleForReflection = eligibleForReflection
    )

    fun onInitiativeBidTriggered(kind: InitiativeBidKind) =
        innerLifeCoordinator.onInitiativeBidTriggered(kind)

    fun onInitiativeBidResolved(kind: InitiativeBidKind, accepted: Boolean) =
        innerLifeCoordinator.onInitiativeBidResolved(kind, accepted)

    fun onAmbientQuirkSignal(kind: QuirkKind, amount: Float = 0.045f) =
        innerLifeCoordinator.onAmbientQuirkSignal(kind, amount)

    fun requestSubconsciousReflectionIfEligible(reason: String, isStartup: Boolean = false) =
        innerLifeCoordinator.requestSubconsciousReflectionIfEligible(reason, isStartup)

    // ---- Direct Care & Profile Persistence ----

    fun onPetSessionCompleted(isHug: Boolean = false) {
        val now = System.currentTimeMillis()
        if (now - lastPetSyncMillis < 2400L) return
        lastPetSyncMillis = now

        val current = (companionState.value as? UiState.Success)?.data ?: return
        val newFullness = current.effectiveFullness(now)
        val happinessBonus = if (isHug) 12 else 8
        val expBonus = if (isHug) 12L else 8L
        val newHappiness = (current.effectiveHappiness(now) + happinessBonus).coerceAtMost(100)
        val newExp = current.bondExp + expBonus
        val newLevel = (newExp / 100L) + 1L
        val newPetCount = current.petCount + 1L
        val newAffection = (current.affectionTrait + if (isHug) 4L else 2L).coerceAtMost(100L)
        val newCalm = (current.calmTrait + if (isHug) 2L else 1L).coerceAtMost(100L)

        onUserInteractionPulse(
            eventKind = EpisodicEventKind.LONG_PET_COMFORT,
            summary = if (isHug) "ゆっくり抱きしめられて安心した" else "やさしく撫でられて心がほぐれた",
            dClinginess = if (isHug) 0.08f else 0.05f,
            dSerenity = if (isHug) 0.07f else 0.04f,
            dReserve = if (isHug) -0.14f else -0.10f,
            dAbsorption = -0.06f,
            quirkHint = null,
            quirkGain = 0f,
            eligibleForReflection = isHug
        )

        viewModelScope.launch {
            val result = repository.recordCareAction(
                userId = currentUserId,
                newFullness = newFullness,
                newHappiness = newHappiness,
                newBondExp = newExp,
                newBondLevel = newLevel,
                newPetCount = newPetCount,
                newFeedCount = current.feedCount,
                newPlayCount = current.playCount,
                newAffectionTrait = newAffection,
                newCalmTrait = newCalm,
                newUsualVisitPhase = preferencesCoordinator.realWorldVisitPhase()
            )
            if (result.isFailure) {
                Log.w(TAG, "Quiet pet sync failed")
            }
        }
    }

    fun onTreatConsumed(treat: TreatItem) {
        val now = System.currentTimeMillis()
        val current = (companionState.value as? UiState.Success)?.data ?: return
        val newFullness = (current.effectiveFullness(now) + treat.fullnessGain).coerceAtMost(100)
        val newHappiness = (current.effectiveHappiness(now) + treat.happinessGain).coerceAtMost(100)
        val newExp = current.bondExp + treat.bondExpGain
        val newLevel = (newExp / 100L) + 1L
        val newFeedCount = current.feedCount + 1L

        val affectionDelta = when (treat) {
            TreatItem.WARM_MILK -> 2L
            TreatItem.PRISM_RAMUNE -> 1L
            else -> 0L
        }
        val curiosityDelta = when (treat) {
            TreatItem.STAR_DROP, TreatItem.PRISM_RAMUNE -> 2L
            else -> 0L
        }
        val calmDelta = when (treat) {
            TreatItem.WARM_MILK -> 3L
            TreatItem.MOON_JELLY -> 2L
            else -> 0L
        }

        val newAffection = (current.affectionTrait + affectionDelta).coerceAtMost(100L)
        val newCuriosity = (current.curiosityTrait + curiosityDelta).coerceAtMost(100L)
        val newCalm = (current.calmTrait + calmDelta).coerceAtMost(100L)

        onUserInteractionPulse(
            dClinginess = if (treat == TreatItem.WARM_MILK) 0.06f else 0.04f,
            dPlayfulness = if (treat == TreatItem.PRISM_RAMUNE || treat == TreatItem.STAR_DROP) 0.06f else 0.02f,
            dSerenity = if (treat == TreatItem.WARM_MILK || treat == TreatItem.MOON_JELLY) 0.07f else 0.03f,
            dReserve = -0.10f,
            dAbsorption = -0.05f,
            eligibleForReflection = true
        )

        viewModelScope.launch {
            val result = repository.recordCareAction(
                userId = currentUserId,
                newFullness = newFullness,
                newHappiness = newHappiness,
                newBondExp = newExp,
                newBondLevel = newLevel,
                newPetCount = current.petCount,
                newFeedCount = newFeedCount,
                newPlayCount = current.playCount,
                newAffectionTrait = newAffection,
                newCuriosityTrait = newCuriosity,
                newCalmTrait = newCalm,
                newFavoriteTreat = treat.name,
                newUsualVisitPhase = preferencesCoordinator.realWorldVisitPhase()
            )
            if (result.isFailure) {
                Log.w(TAG, "Quiet treat sync failed")
            }
        }
    }

    fun onPlayInteractionCompleted(toy: PlayToy) {
        val now = System.currentTimeMillis()
        if (now - lastPlaySyncMillis < 3000L) return
        lastPlaySyncMillis = now

        val current = (companionState.value as? UiState.Success)?.data ?: return
        val newFullness = (current.effectiveFullness(now) - 2).coerceAtLeast(25)
        val newHappiness = (current.effectiveHappiness(now) + 10).coerceAtMost(100)
        val newExp = current.bondExp + 10L
        val newLevel = (newExp / 100L) + 1L
        val newPlayCount = current.playCount + 1L
        val curiosityGain = if (toy == PlayToy.FIREFLY_CHASE) 4L else 3L
        val newCuriosity = (current.curiosityTrait + curiosityGain).coerceAtMost(100L)

        onUserInteractionPulse(
            dClinginess = 0.04f,
            dPlayfulness = if (toy == PlayToy.FIREFLY_CHASE) 0.09f else 0.07f,
            dSerenity = 0.02f,
            dReserve = -0.09f,
            dAbsorption = -0.07f,
            eligibleForReflection = true
        )

        viewModelScope.launch {
            val result = repository.recordCareAction(
                userId = currentUserId,
                newFullness = newFullness,
                newHappiness = newHappiness,
                newBondExp = newExp,
                newBondLevel = newLevel,
                newPetCount = current.petCount,
                newFeedCount = current.feedCount,
                newPlayCount = newPlayCount,
                newCuriosityTrait = newCuriosity,
                newUsualVisitPhase = preferencesCoordinator.realWorldVisitPhase()
            )
            if (result.isFailure) {
                Log.w(TAG, "Quiet play sync failed")
            }
        }
    }

    private fun applyVoiceEmotionPulse(emotion: VoiceEmotion) {
        when (emotion) {
            VoiceEmotion.WARM_AFFECTION -> onUserInteractionPulse(
                dClinginess = 0.08f,
                dPlayfulness = 0.02f,
                dSerenity = 0.05f,
                dReserve = -0.12f,
                dAbsorption = -0.06f,
                eligibleForReflection = true
            )
            VoiceEmotion.CHEERFUL_PLAY, VoiceEmotion.ENCOURAGE_CHEER -> onUserInteractionPulse(
                dClinginess = 0.04f,
                dPlayfulness = 0.09f,
                dSerenity = 0.02f,
                dReserve = -0.10f,
                dAbsorption = -0.06f,
                eligibleForReflection = true
            )
            VoiceEmotion.CURIOUS_WONDER, VoiceEmotion.SURPRISED_DELIGHT -> onUserInteractionPulse(
                dClinginess = 0.03f,
                dPlayfulness = 0.07f,
                dSerenity = 0.01f,
                dReserve = -0.08f,
                dAbsorption = -0.06f,
                eligibleForReflection = true
            )
            VoiceEmotion.GENTLE_COMFORT, VoiceEmotion.SLEEPY_SOOTHE -> onUserInteractionPulse(
                dClinginess = 0.06f,
                dPlayfulness = -0.02f,
                dSerenity = 0.09f,
                dReserve = -0.10f,
                dAbsorption = -0.06f,
                eligibleForReflection = true
            )
        }
    }

    fun updateCompanionProfile(newName: String, newAura: AuraColor) {
        val trimmed = newName.trim()
        if (trimmed.length !in 1..20) return
        viewModelScope.launch {
            val result = repository.updateProfile(currentUserId, trimmed, newAura)
            if (result.isFailure) {
                Log.w(TAG, "Quiet profile update failed")
            }
        }
    }

    companion object {
        private const val TAG = "SanctuaryVM"
        private const val STOP_TIMEOUT_MILLIS = 5000L
        private const val EVOLUTION_CELEBRATION_DURATION_MS = 3_600L
        private const val REUNION_EVENT_DURATION_MS = 3_200L
    }
}
