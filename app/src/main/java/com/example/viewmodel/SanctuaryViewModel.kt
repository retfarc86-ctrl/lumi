package com.example.viewmodel

import android.content.Context
import android.util.Log
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.ambient.LumiQuickSettingsTileService
import com.example.data.AmbientSnapshot
import com.example.data.AmbientSnapshotCache
import com.example.data.AuraColor
import com.example.data.BreathingGuideUiState
import com.example.data.BreathingPattern
import com.example.data.BreathingPhase
import com.example.data.CompanionMood
import com.example.data.CompanionProfile
import com.example.data.CompanionRepository
import com.example.data.CompanionRhythmTab
import com.example.data.DailyRhythmStats
import com.example.data.FavoriteNookProfile
import com.example.data.FocusPreset
import com.example.data.FocusTimerUiState
import com.example.data.GestureTriggerEvent
import com.example.data.GroundKeepsakeDrop
import com.example.data.GrowthStage
import com.example.data.InkDissolvePulse
import com.example.data.KeepsakeEntry
import com.example.data.KeepsakeKind
import com.example.data.LightCharm
import com.example.data.LivingHabitProfile
import com.example.data.LivingTintProfile
import com.example.data.LocalPreferencesStore
import com.example.data.LumiGesture
import com.example.data.LumiMindEngine
import com.example.data.LumiMindUiState
import com.example.data.MemoryCategory
import com.example.data.MemoryEntry
import com.example.data.MindContextSnapshot
import com.example.data.PlayToy
import com.example.data.RealWeatherCache
import com.example.data.RhythmExposureProfile
import com.example.data.SanctuaryMode
import com.example.data.TactileHabitKind
import com.example.data.TimeOfDayPhase
import com.example.data.TimeOfDayPreference
import com.example.data.TreatItem
import com.example.data.UiState
import com.example.data.VoiceEmotion
import com.example.data.WeatherAmbience
import com.example.data.WeatherAmbiencePreference
import com.example.data.computeLivingHabits
import com.example.data.computeLivingTint
import com.example.data.EmergentQuirkProfile
import com.example.data.EpisodicEventKind
import com.example.data.EpisodicTrace
import com.example.data.InitiativeBidKind
import com.example.data.InnerLifeRuntimeState
import com.example.data.InnerMoodState
import com.example.data.MemoryEchoCue
import com.example.data.PersistedInnerLife
import com.example.data.QuirkKind
import com.example.data.SocialPosture
import com.example.data.SubconsciousContextSnapshot
import com.example.sensory.LiveWeatherSnapshot
import com.example.sensory.RealWorldWeatherFetcher
import com.example.sensory.computeLunarPhase
import com.google.firebase.firestore.FirebaseFirestoreException
import java.util.Calendar
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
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

class SanctuaryViewModel(
    private val appContext: Context,
    private val repository: CompanionRepository,
    private val currentUserId: String,
    private val localPrefs: LocalPreferencesStore = LocalPreferencesStore(appContext),
    private val mindEngine: LumiMindEngine = LumiMindEngine()
) : ViewModel() {

    private var hasEnsuredProfile = false
    private var hasTriggeredInitialThought = false
    private var lastPetSyncMillis = 0L
    private var lastPlaySyncMillis = 0L
    private var lastAutoThoughtMillis = 0L
    private var lastChargingState: Boolean? = null
    private var latestIsCharging: Boolean = false
    private var latestBatteryPercent: Int = 85
    private var napRecoveryJob: Job? = null
    private var mindJob: Job? = null
    private var thoughtAutoFadeJob: Job? = null
    private var voiceBannerFadeJob: Job? = null
    private var focusTimerJob: Job? = null
    private var breathingGuideJob: Job? = null
    private var lampExposureJob: Job? = null
    private var lastVoiceSyncMillis = 0L
    private var lastCelebratedStageNumber: Int? = null
    private var lastDoubleTapGesture: LumiGesture? = null
    private var hasEvaluatedSessionDrop = false
    private var hasEvaluatedSessionCharm = false
    private var weatherFetchJob: Job? = null
    private var lastNookRecordMillis: Long = 0L
    private var subconsciousJob: Job? = null
    private var innerLifePersistJob: Job? = null
    private var interactionEpoch: Long = 0L
    private var subconsciousCallsThisSession: Int = 0
    private var lastSubconsciousCallMillis: Long = 0L
    private var hasRunStartupSubconsciousCheck: Boolean = false
    private var lastAmbientQuirkSignalMillis: MutableMap<QuirkKind, Long> = mutableMapOf()
    private val companionRetryTrigger = MutableStateFlow(0)

    private val _activeMode = MutableStateFlow(SanctuaryMode.HOME)
    val activeMode: StateFlow<SanctuaryMode> = _activeMode.asStateFlow()

    private val _selectedToy = MutableStateFlow(PlayToy.LIGHT_BALL)
    val selectedToy: StateFlow<PlayToy> = _selectedToy.asStateFlow()

    private val _timePreference = MutableStateFlow(TimeOfDayPreference.AUTO)
    val timePreference: StateFlow<TimeOfDayPreference> = _timePreference.asStateFlow()

    private val _napModeActive = MutableStateFlow(false)
    val napModeActive: StateFlow<Boolean> = _napModeActive.asStateFlow()

    private val _isDeskMode = MutableStateFlow(false)
    val isDeskMode: StateFlow<Boolean> = _isDeskMode.asStateFlow()

    private val _lampActive = MutableStateFlow(false)
    val lampActive: StateFlow<Boolean> = _lampActive.asStateFlow()

    private val _activeSheet = MutableStateFlow(com.example.data.TerrariumSheet.NONE)
    val activeSheet: StateFlow<com.example.data.TerrariumSheet> = _activeSheet.asStateFlow()

    private val _startupAbsenceMinutes = MutableStateFlow(computeInitialAbsenceMinutes())
    val startupAbsenceMinutes: StateFlow<Long> = _startupAbsenceMinutes.asStateFlow()

    private val _rhythmTab = MutableStateFlow(CompanionRhythmTab.CLOCK)
    val rhythmTab: StateFlow<CompanionRhythmTab> = _rhythmTab.asStateFlow()

    private val _focusTimerState = MutableStateFlow(FocusTimerUiState())
    val focusTimerState: StateFlow<FocusTimerUiState> = _focusTimerState.asStateFlow()

    private val _breathingState = MutableStateFlow(BreathingGuideUiState())
    val breathingState: StateFlow<BreathingGuideUiState> = _breathingState.asStateFlow()

    private val _inkDissolvePulse = MutableStateFlow<InkDissolvePulse?>(null)
    val inkDissolvePulse: StateFlow<InkDissolvePulse?> = _inkDissolvePulse.asStateFlow()

    private val _rhythmAudioCue = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val rhythmAudioCue: SharedFlow<String> = _rhythmAudioCue.asSharedFlow()

    private val _reunionEventId = MutableStateFlow(0L)
    val reunionEventId: StateFlow<Long> = _reunionEventId.asStateFlow()

    private val _reunionIsLong = MutableStateFlow(false)
    val reunionIsLong: StateFlow<Boolean> = _reunionIsLong.asStateFlow()

    private val _pendingTreat = MutableStateFlow<PendingTreatEvent?>(null)
    val pendingTreat: StateFlow<PendingTreatEvent?> = _pendingTreat.asStateFlow()

    private val _mindState = MutableStateFlow<LumiMindUiState>(LumiMindUiState.Idle)
    val mindState: StateFlow<LumiMindUiState> = _mindState.asStateFlow()

    private val _lastQuietImpression = MutableStateFlow<String?>(null)
    val lastQuietImpression: StateFlow<String?> = _lastQuietImpression.asStateFlow()

    private val _voiceReactionBanner = MutableStateFlow<String?>(null)
    val voiceReactionBanner: StateFlow<String?> = _voiceReactionBanner.asStateFlow()

    private val _activeVoiceEmotion = MutableStateFlow<VoiceEmotion?>(null)
    val activeVoiceEmotion: StateFlow<VoiceEmotion?> = _activeVoiceEmotion.asStateFlow()

    private val _gestureEvent = MutableStateFlow<GestureTriggerEvent?>(null)
    val gestureEvent: StateFlow<GestureTriggerEvent?> = _gestureEvent.asStateFlow()

    private val _evolutionCelebrationStage = MutableStateFlow<GrowthStage?>(null)
    val evolutionCelebrationStage: StateFlow<GrowthStage?> = _evolutionCelebrationStage.asStateFlow()

    private val _snackbarMessages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val snackbarMessages: SharedFlow<String> = _snackbarMessages.asSharedFlow()

    // Client-side timestamp fallback map so newly collected keepsakes resolve MM.dd & season
    // immediately even before FieldValue.serverTimestamp() finishes syncing from the server.
    private val _localKeepsakeTimestamps = MutableStateFlow<Map<String, Long>>(emptyMap())
    val localKeepsakeTimestamps: StateFlow<Map<String, Long>> = _localKeepsakeTimestamps.asStateFlow()

    private fun computeInitialAbsenceMinutes(): Long {
        val lastExit = AmbientSnapshotCache.readLastExitMillis(appContext)
        if (lastExit <= 0L) return 0L
        return ((System.currentTimeMillis() - lastExit).coerceAtLeast(0L)) / 60_000L
    }

    val soundEnabled: StateFlow<Boolean> = localPrefs.soundEnabled.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = true
    )

    val soundVolume: StateFlow<Float> = localPrefs.soundVolume.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = LocalPreferencesStore.DEFAULT_SOUND_VOLUME
    )

    val hapticsEnabled: StateFlow<Boolean> = localPrefs.hapticsEnabled.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = true
    )

    val notificationPeekEnabled: StateFlow<Boolean> = localPrefs.notificationPeekEnabled.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = true
    )

    val allowedPeekPackages: StateFlow<Set<String>> = localPrefs.allowedPeekPackages.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptySet()
    )

    val weatherPreference: StateFlow<WeatherAmbiencePreference> = localPrefs.weatherPreference.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = WeatherAmbiencePreference.AUTO
    )

    val realWeatherEnabled: StateFlow<Boolean> = localPrefs.realWeatherEnabled.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = RealWeatherCache.isEnabled(appContext)
    )

    private val _liveWeather = MutableStateFlow<LiveWeatherSnapshot?>(
        RealWeatherCache.readFreshSnapshot(appContext)
    )
    val liveWeather: StateFlow<LiveWeatherSnapshot?> = _liveWeather.asStateFlow()

    val favoriteNook: StateFlow<FavoriteNookProfile> = localPrefs.favoriteNook.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = FavoriteNookProfile()
    )

    private val _innerLifeState = MutableStateFlow(InnerLifeRuntimeState())
    val innerLifeState: StateFlow<InnerLifeRuntimeState> = _innerLifeState.asStateFlow()

    val dailyRhythmStats: StateFlow<DailyRhythmStats> = localPrefs.dailyRhythmStats.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = DailyRhythmStats()
    )

    val rhythmExposure: StateFlow<RhythmExposureProfile> = localPrefs.rhythmExposure.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = RhythmExposureProfile()
    )

    val groundKeepsake: StateFlow<GroundKeepsakeDrop?> = localPrefs.pendingGroundDrop.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = null
    )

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
                        if (!hasTriggeredInitialThought) {
                            hasTriggeredInitialThought = true
                            val now = System.currentTimeMillis()
                            val lastMs = profile.lastInteractionAt?.toDate()?.time ?: now
                            val profileAwayMinutes = ((now - lastMs).coerceAtLeast(0L)) / 60_000L
                            val effectiveAway = maxOf(_startupAbsenceMinutes.value, profileAwayMinutes)
                            _startupAbsenceMinutes.value = effectiveAway
                        }
                        if (!hasEvaluatedSessionDrop) {
                            hasEvaluatedSessionDrop = true
                            evaluateKeepsakeDropIfEligible()
                        }
                        if (!hasEvaluatedSessionCharm) {
                            hasEvaluatedSessionCharm = true
                            evaluateAutonomousCharmMood(profile)
                        }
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
        rhythmExposure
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
        rhythmExposure
    ) { state, exposure ->
        val profile = (state as? UiState.Success)?.data ?: return@combine LivingHabitProfile()
        computeLivingHabits(profile, exposure)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = LivingHabitProfile()
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    val keepsakesState: StateFlow<UiState<List<KeepsakeEntry>>> = companionRetryTrigger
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

    @OptIn(ExperimentalCoroutinesApi::class)
    val memoriesState: StateFlow<UiState<List<MemoryEntry>>> = companionRetryTrigger
        .flatMapLatest {
            repository.observeMemories(currentUserId)
                .map<List<MemoryEntry>, UiState<List<MemoryEntry>>> { UiState.Success(it) }
                .onStart { emit(UiState.Loading) }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val rootError = firestoreError ?: error
                    Log.w(TAG, "Error observing memories", rootError)
                    emit(UiState.Error(rootError.message ?: "思い出の読み込みに失敗しました"))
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
        viewModelScope.launch {
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            localPrefs.recordSessionExposure(TimeOfDayPhase.fromHour(hour))
        }
        viewModelScope.launch {
            localPrefs.dailyRhythmStats.collect { stats ->
                _focusTimerState.value = _focusTimerState.value.copy(
                    todayFocusMinutes = stats.todayFocusMinutes,
                    todayFocusSessions = stats.todayFocusSessions
                )
                _breathingState.value = _breathingState.value.copy(
                    todayBreathingSessions = stats.todayBreathingSessions
                )
            }
        }
        viewModelScope.launch {
            localPrefs.realWeatherEnabled.collect { enabled ->
                if (!enabled) {
                    _liveWeather.value = null
                } else {
                    refreshRealWeatherIfNeeded(force = false)
                }
            }
        }
        viewModelScope.launch {
            loadInitialInnerLife()
        }
        triggerInitialSetupIfNeeded()
    }

    private fun checkGrowthStageEvolution(profile: CompanionProfile) {
        val celebrated = lastCelebratedStageNumber ?: return
        val currentStage = profile.growthStage()
        if (currentStage.stageNumber > celebrated) {
            // Silently record growth stage without celebratory modal popups or diary text
            lastCelebratedStageNumber = currentStage.stageNumber
            viewModelScope.launch {
                localPrefs.setLastCelebratedStage(currentStage.stageNumber)
            }
        }
    }

    fun dismissEvolutionCelebration() {
        val stage = _evolutionCelebrationStage.value
        _evolutionCelebrationStage.value = null
        if (stage != null) {
            lastCelebratedStageNumber = maxOf(lastCelebratedStageNumber ?: 1, stage.stageNumber)
            viewModelScope.launch {
                localPrefs.setLastCelebratedStage(stage.stageNumber)
            }
        }
    }

    fun triggerGesture(gesture: LumiGesture, emotion: VoiceEmotion? = null) {
        _gestureEvent.value = GestureTriggerEvent(gesture = gesture, emotion = emotion)
    }

    fun triggerRandomUnlockedGesture() {
        val profile = (companionState.value as? UiState.Success)?.data ?: return
        val unlocked = profile.unlockedGestures()
        if (unlocked.isEmpty()) return
        val candidates = if (unlocked.size > 1) {
            unlocked.filterNot { it == lastDoubleTapGesture }
        } else {
            unlocked
        }
        val chosen = candidates.random()
        lastDoubleTapGesture = chosen
        _gestureEvent.value = GestureTriggerEvent(gesture = chosen, emotion = null)
    }

    fun previewGestureFromChronicle(gesture: LumiGesture, returnToHome: Boolean) {
        val profile = (companionState.value as? UiState.Success)?.data ?: return
        if (!profile.isGestureUnlocked(gesture)) {
            _snackbarMessages.tryEmit(
                appContext.getString(
                    R.string.growth_gesture_locked_hint,
                    gesture.requiredStage.stageNumber,
                    gesture.requiredStage.minLevel.toInt()
                )
            )
            return
        }
        if (returnToHome) {
            selectMode(SanctuaryMode.HOME)
            viewModelScope.launch {
                delay(220L)
                _gestureEvent.value = GestureTriggerEvent(gesture = gesture, emotion = null)
            }
        } else {
            _gestureEvent.value = GestureTriggerEvent(gesture = gesture, emotion = null)
        }
    }

    private fun triggerInitialSetupIfNeeded() {
        if (hasEnsuredProfile) return
        hasEnsuredProfile = true
        viewModelScope.launch {
            val result = repository.ensureCompanionExists(currentUserId)
            if (result.isFailure) {
                hasEnsuredProfile = false
                _snackbarMessages.tryEmit("クラウドとの初期同期に失敗しました。")
            }
        }
    }

    fun retryInitialSetup() {
        hasEnsuredProfile = false
        companionRetryTrigger.value += 1
        triggerInitialSetupIfNeeded()
    }

    fun selectMode(mode: SanctuaryMode) {
        if (mode != SanctuaryMode.HOME && _napModeActive.value) {
            stopNapMode(recordRest = false)
        }
        if (mode != SanctuaryMode.HOME && _isDeskMode.value) {
            _isDeskMode.value = false
        }
        _activeMode.value = mode
        (companionState.value as? UiState.Success)?.data?.let { syncAmbientSnapshot(it) }
    }

    fun onSessionBackgrounded() {
        AmbientSnapshotCache.writeLastExitMillis(appContext, System.currentTimeMillis())
    }

    fun toggleLamp() {
        setLampActive(!_lampActive.value)
    }

    fun setLampActive(active: Boolean) {
        _lampActive.value = active
        lampExposureJob?.cancel()
        lampExposureJob = null
        if (active) {
            interactionEpoch++
            _innerLifeState.value = _innerLifeState.value.copy(
                suggestedBid = InitiativeBidKind.QUIET_PRESENCE,
                bidsPausedUntilUserAction = false
            )
            _activeSheet.value = com.example.data.TerrariumSheet.NONE
            lampExposureJob = viewModelScope.launch {
                var elapsedSec = 0
                while (_lampActive.value) {
                    delay(15_000L)
                    elapsedSec += 15
                    if (elapsedSec % 30 == 0) {
                        localPrefs.recordLampMinutes(0.5f)
                        onAmbientQuirkSignal(QuirkKind.LANTERN_KEEPER, 0.055f)
                    }
                    if (elapsedSec == 45) {
                        evaluateKeepsakeDropIfEligible(isLampMoment = true)
                        recordEpisodicEvent(
                            kind = EpisodicEventKind.RAINY_LAMP_NIGHT,
                            summary = "静かな灯りのそばでゆっくり過ごした",
                            weight = 0.78f,
                            dSerenity = 0.09f,
                            dReserve = -0.05f,
                            quirkHint = QuirkKind.LANTERN_KEEPER,
                            quirkGain = 0.07f
                        )
                    }
                    if (elapsedSec == 90) {
                        (companionState.value as? UiState.Success)?.data?.let { profile ->
                            evaluateAutonomousCharmMood(profile, isLampMoment = true)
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
        viewModelScope.launch {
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
        val nowMs = System.currentTimeMillis()
        val allocatedId = repository.allocateKeepsakeId(currentUserId)
        // Register local fallback timestamp BEFORE Firestore write so pending/offline
        // snapshots immediately resolve MM.dd and locked SEASON_CRYSTAL month cleanly.
        _localKeepsakeTimestamps.value = _localKeepsakeTimestamps.value + (allocatedId to nowMs)

        viewModelScope.launch {
            localPrefs.savePendingGroundDrop(null)
            val result = repository.addKeepsake(
                userId = currentUserId,
                kind = drop.kind,
                seed = drop.seed,
                tonePitchIndex = drop.tonePitchIndex,
                documentId = allocatedId
            )
            if (result.isFailure) {
                Log.w(TAG, "Quiet keepsake save failed")
            }
        }
    }

    fun openSheet(sheet: com.example.data.TerrariumSheet) {
        _activeSheet.value = sheet
    }

    fun closeSheet() {
        _activeSheet.value = com.example.data.TerrariumSheet.NONE
    }

    fun toggleNotificationPeek() {
        val next = !notificationPeekEnabled.value
        viewModelScope.launch {
            localPrefs.setNotificationPeekEnabled(next)
        }
    }

    fun toggleAllowedPeekPackage(packageName: String) {
        if (packageName.isBlank()) return
        val current = allowedPeekPackages.value
        val next = if (packageName in current) current - packageName else current + packageName
        viewModelScope.launch {
            localPrefs.setAllowedPeekPackages(next)
        }
    }

    fun setRealWeatherEnabled(enabled: Boolean) {
        viewModelScope.launch {
            localPrefs.setRealWeatherEnabled(enabled)
            if (!enabled) {
                weatherFetchJob?.cancel()
                _liveWeather.value = null
            } else {
                refreshRealWeatherIfNeeded(force = true)
            }
        }
    }

    fun refreshRealWeatherIfNeeded(force: Boolean = false) {
        val nowMs = System.currentTimeMillis()
        if (!RealWeatherCache.isEnabled(appContext)) {
            _liveWeather.value = null
            return
        }

        // Enforce 3.5h hard cache TTL immediately so stale weather never lingers
        val cached = RealWeatherCache.readRawSnapshot(appContext)
        _liveWeather.value = cached?.takeIf { it.isFresh(nowMs) }

        if (!RealWorldWeatherFetcher.hasCoarseLocationPermission(appContext)) {
            return
        }
        if (!force && cached != null && !cached.needsRefresh(nowMs)) {
            return
        }
        if (weatherFetchJob?.isActive == true) return

        weatherFetchJob = viewModelScope.launch {
            val fetched = RealWorldWeatherFetcher.fetchCurrentWeather(appContext)
            if (fetched != null && RealWeatherCache.isEnabled(appContext)) {
                RealWeatherCache.writeSnapshot(appContext, fetched)
                _liveWeather.value = fetched
            } else {
                // Silent fallback: keep fresh cache if valid, else fall back to seasonal ambience
                _liveWeather.value = RealWeatherCache.readFreshSnapshot(appContext)
            }
        }
    }

    fun recordTactileNook(normX: Float, normY: Float, kind: TactileHabitKind) {
        val nowMs = System.currentTimeMillis()
        val minGap = if (kind == TactileHabitKind.CALM_STAY) 20_000L else 2_400L
        if (nowMs - lastNookRecordMillis < minGap) return
        lastNookRecordMillis = nowMs
        viewModelScope.launch {
            localPrefs.recordFavoriteNookSample(normX = normX, normY = normY, kind = kind)
        }
    }

    fun setDeskMode(enabled: Boolean) {
        if (enabled) {
            _activeMode.value = SanctuaryMode.HOME
            if (_napModeActive.value) stopNapMode(recordRest = false)
        } else {
            pauseFocusTimer()
            stopBreathingGuide()
        }
        _isDeskMode.value = enabled
    }

    fun selectRhythmTab(tab: CompanionRhythmTab) {
        if (tab != CompanionRhythmTab.BREATHE && _breathingState.value.isRunning) {
            stopBreathingGuide()
        }
        _rhythmTab.value = tab
    }

    fun emitInkDissolvePulse(
        normX: Float,
        normY: Float,
        isMajorTick: Boolean,
        isUserTap: Boolean = false
    ) {
        _inkDissolvePulse.value = InkDissolvePulse(
            normX = normX.coerceIn(0.12f, 0.88f),
            normY = normY.coerceIn(0.12f, 0.55f),
            isMajorTick = isMajorTick,
            isUserTap = isUserTap
        )
        if (isUserTap) {
            _rhythmAudioCue.tryEmit(CUE_INK_DROP)
        }
    }

    fun selectWeatherPreference(pref: WeatherAmbiencePreference) {
        viewModelScope.launch {
            localPrefs.setWeatherPreference(pref)
            (companionState.value as? UiState.Success)?.data?.let { syncAmbientSnapshot(it, pref) }
            val resolved = currentWeatherAmbience(pref)
            val weatherDesc = appContext.getString(resolved.labelRes)
            triggerThoughtCycle(recentEvent = "空間のお天気が「${weatherDesc}」に変わった", force = false)
        }
    }

    fun currentWeatherAmbience(pref: WeatherAmbiencePreference = weatherPreference.value): WeatherAmbience {
        val live = _liveWeather.value
        if (realWeatherEnabled.value && live != null && live.isFresh()) {
            return live.condition.toWeatherAmbience()
        }
        val month = Calendar.getInstance().get(Calendar.MONTH)
        return pref.resolve(month)
    }

    // ---- Focus Companion Timer ----

    fun selectFocusPreset(preset: FocusPreset) {
        focusTimerJob?.cancel()
        val secs = preset.minutes * 60
        _focusTimerState.value = _focusTimerState.value.copy(
            preset = preset,
            totalSeconds = secs,
            remainingSeconds = secs,
            isRunning = false,
            completedCelebration = false
        )
    }

    fun toggleFocusTimer() {
        val current = _focusTimerState.value
        if (current.isRunning) {
            pauseFocusTimer()
        } else {
            startFocusTimer()
        }
    }

    fun startFocusTimer() {
        val current = _focusTimerState.value
        val startSecs = if (current.remainingSeconds <= 0 || current.completedCelebration) {
            current.preset.minutes * 60
        } else {
            current.remainingSeconds
        }
        _focusTimerState.value = current.copy(
            totalSeconds = current.preset.minutes * 60,
            remainingSeconds = startSecs,
            isRunning = true,
            completedCelebration = false
        )
        focusTimerJob?.cancel()
        focusTimerJob = viewModelScope.launch {
            while (_focusTimerState.value.isRunning && _focusTimerState.value.remainingSeconds > 0) {
                delay(1000L)
                val next = (_focusTimerState.value.remainingSeconds - 1).coerceAtLeast(0)
                _focusTimerState.value = _focusTimerState.value.copy(remainingSeconds = next)
                if (next == 0) {
                    onFocusTimerCompleted(_focusTimerState.value.preset)
                }
            }
        }
    }

    fun pauseFocusTimer() {
        focusTimerJob?.cancel()
        focusTimerJob = null
        _focusTimerState.value = _focusTimerState.value.copy(isRunning = false)
    }

    fun resetFocusTimer() {
        focusTimerJob?.cancel()
        focusTimerJob = null
        val preset = _focusTimerState.value.preset
        _focusTimerState.value = _focusTimerState.value.copy(
            totalSeconds = preset.minutes * 60,
            remainingSeconds = preset.minutes * 60,
            isRunning = false,
            completedCelebration = false
        )
    }

    private suspend fun onFocusTimerCompleted(preset: FocusPreset) {
        _focusTimerState.value = _focusTimerState.value.copy(
            isRunning = false,
            completedCelebration = true
        )
        _rhythmAudioCue.tryEmit(CUE_FOCUS_COMPLETE)
        _gestureEvent.value = GestureTriggerEvent(
            gesture = if (preset.isBreak) LumiGesture.COMFORT_GLOW else LumiGesture.STAR_HOP,
            emotion = if (preset.isBreak) VoiceEmotion.GENTLE_COMFORT else VoiceEmotion.SURPRISED_DELIGHT
        )
        if (!preset.isBreak) {
            localPrefs.recordFocusCompletion(preset.minutes)
            val now = System.currentTimeMillis()
            val current = (companionState.value as? UiState.Success)?.data
            if (current != null) {
                val expGain = (preset.minutes / 5L).coerceIn(3L, 12L) * 4L
                val newExp = current.bondExp + expGain
                val newLevel = (newExp / 100L) + 1L
                val newCalm = (current.calmTrait + 3L).coerceAtMost(100L)
                val newHappy = (current.effectiveHappiness(now) + 12).coerceAtMost(100)
                val result = repository.recordCareAction(
                    userId = currentUserId,
                    newFullness = current.effectiveFullness(now),
                    newHappiness = newHappy,
                    newBondExp = newExp,
                    newBondLevel = newLevel,
                    newPetCount = current.petCount,
                    newFeedCount = current.feedCount,
                    newPlayCount = current.playCount,
                    newCalmTrait = newCalm,
                    newUsualVisitPhase = realWorldVisitPhase()
                )
                if (result.isSuccess) {
                    repository.addMemory(
                        userId = currentUserId,
                        category = MemoryCategory.MILESTONE,
                        message = "${current.name}と一緒に${preset.minutes}分の集中タイムをやりきった！"
                    )
                }
            }
        }
    }

    // ---- Guided Deep Breathing ----

    fun selectBreathingPattern(pattern: BreathingPattern) {
        stopBreathingGuide()
        _breathingState.value = _breathingState.value.copy(
            pattern = pattern,
            phase = BreathingPhase.INHALE,
            phaseProgress = 0f,
            phaseSecondsLeft = pattern.inhaleSec,
            currentCycle = 1,
            totalCycles = pattern.defaultCycles,
            completedCelebration = false
        )
    }

    fun toggleBreathingGuide() {
        if (_breathingState.value.isRunning) {
            stopBreathingGuide()
        } else {
            startBreathingGuide()
        }
    }

    private fun startBreathingGuide() {
        val pattern = _breathingState.value.pattern
        breathingGuideJob?.cancel()
        _breathingState.value = _breathingState.value.copy(
            isRunning = true,
            phase = BreathingPhase.INHALE,
            phaseProgress = 0f,
            phaseSecondsLeft = pattern.inhaleSec,
            currentCycle = 1,
            totalCycles = pattern.defaultCycles,
            completedCelebration = false
        )
        breathingGuideJob = viewModelScope.launch {
            val phases = listOf(
                BreathingPhase.INHALE to pattern.inhaleSec,
                BreathingPhase.HOLD to pattern.holdSec,
                BreathingPhase.EXHALE to pattern.exhaleSec
            )
            val stepMs = 50L
            for (cycle in 1..pattern.defaultCycles) {
                for ((phase, durationSec) in phases) {
                    if (!_breathingState.value.isRunning) return@launch
                    val cue = when (phase) {
                        BreathingPhase.INHALE -> CUE_BREATH_INHALE
                        BreathingPhase.HOLD -> CUE_BREATH_HOLD
                        BreathingPhase.EXHALE -> CUE_BREATH_EXHALE
                    }
                    _rhythmAudioCue.tryEmit(cue)
                    val totalMs = durationSec * 1000L
                    var elapsedMs = 0L
                    while (elapsedMs < totalMs && _breathingState.value.isRunning) {
                        val frac = (elapsedMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
                        val secsLeft = ((totalMs - elapsedMs + 999L) / 1000L).toInt().coerceAtLeast(1)
                        _breathingState.value = _breathingState.value.copy(
                            phase = phase,
                            phaseProgress = frac,
                            phaseSecondsLeft = secsLeft,
                            currentCycle = cycle
                        )
                        delay(stepMs)
                        elapsedMs += stepMs
                    }
                }
            }
            if (_breathingState.value.isRunning) {
                onBreathingCompleted()
            }
        }
    }

    fun stopBreathingGuide() {
        breathingGuideJob?.cancel()
        breathingGuideJob = null
        val pattern = _breathingState.value.pattern
        _breathingState.value = _breathingState.value.copy(
            isRunning = false,
            phase = BreathingPhase.INHALE,
            phaseProgress = 0f,
            phaseSecondsLeft = pattern.inhaleSec
        )
    }

    private suspend fun onBreathingCompleted() {
        _breathingState.value = _breathingState.value.copy(
            isRunning = false,
            phase = BreathingPhase.EXHALE,
            phaseProgress = 1f,
            completedCelebration = true
        )
        _rhythmAudioCue.tryEmit(CUE_FOCUS_COMPLETE)
        _gestureEvent.value = GestureTriggerEvent(
            gesture = LumiGesture.COMFORT_GLOW,
            emotion = VoiceEmotion.SLEEPY_SOOTHE
        )
        localPrefs.recordBreathingCompletion()
        val now = System.currentTimeMillis()
        val current = (companionState.value as? UiState.Success)?.data
        if (current != null) {
            val newExp = current.bondExp + 10L
            val newLevel = (newExp / 100L) + 1L
            val newCalm = (current.calmTrait + 4L).coerceAtMost(100L)
            val newHappy = (current.effectiveHappiness(now) + 10).coerceAtMost(100)
            val result = repository.recordCareAction(
                userId = currentUserId,
                newFullness = current.effectiveFullness(now),
                newHappiness = newHappy,
                newBondExp = newExp,
                newBondLevel = newLevel,
                newPetCount = current.petCount,
                newFeedCount = current.feedCount,
                newPlayCount = current.playCount,
                newCalmTrait = newCalm,
                newUsualVisitPhase = realWorldVisitPhase()
            )
            if (result.isSuccess) {
                repository.addMemory(
                    userId = currentUserId,
                    category = MemoryCategory.NOTE,
                    message = "${current.name}と深呼吸して、こころをゆっくり整えた"
                )
            }
        }
    }

    fun toggleSound() {
        val next = !soundEnabled.value
        viewModelScope.launch {
            localPrefs.setSoundEnabled(next)
        }
    }

    fun setSoundVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        viewModelScope.launch {
            localPrefs.setSoundVolume(clamped)
        }
    }

    fun toggleHaptics() {
        val next = !hapticsEnabled.value
        viewModelScope.launch {
            localPrefs.setHapticsEnabled(next)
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

    fun selectCharm(charm: LightCharm) {
        val current = (companionState.value as? UiState.Success)?.data ?: return
        if (!current.isCharmUnlocked(charm)) {
            val hint = appContext.getString(charm.unlockHintRes)
            _snackbarMessages.tryEmit(appContext.getString(R.string.charm_locked_message, hint))
            return
        }
        if (current.resolvedCharm() == charm) return
        viewModelScope.launch {
            val result = repository.updateCharm(currentUserId, charm)
            if (result.isSuccess) {
                triggerThoughtCycle(
                    recentEvent = "新しい光チャーム（${appContext.getString(charm.labelRes)}）を身につけてうれしそう",
                    force = false
                )
            } else {
                _snackbarMessages.tryEmit("チャームの変更に失敗しました。")
            }
        }
    }

    private fun evaluateAutonomousCharmMood(
        profile: CompanionProfile,
        isLampMoment: Boolean = false
    ) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val lastChangeMs = localPrefs.readLastAutoCharmChangeMillis()
            val isFirstChoice = lastChangeMs <= 0L
            val elapsed = (now - lastChangeMs).coerceAtLeast(0L)
            val eligible = when {
                isFirstChoice -> true
                isLampMoment -> elapsed >= AUTO_CHARM_LAMP_COOLDOWN_MS
                _startupAbsenceMinutes.value >= 20L -> elapsed >= AUTO_CHARM_ABSENCE_COOLDOWN_MS
                else -> elapsed >= AUTO_CHARM_COOLDOWN_MS
            }
            if (!eligible) return@launch

            val cal = Calendar.getInstance()
            val phase = _timePreference.value.resolvePhase(cal.get(Calendar.HOUR_OF_DAY))
            val weather = weatherPreference.value.resolve(cal.get(Calendar.MONTH))
            val mood = profile.deriveMood(SanctuaryMode.HOME, now)
            val currentCharm = profile.resolvedCharm()

            val weights = linkedMapOf(
                LightCharm.NONE to 24f,
                LightCharm.DEW_DROP to 14f,
                LightCharm.STAR_CROWN to 14f,
                LightCharm.CRESCENT_HALO to 14f,
                LightCharm.FIREFLY_RING to 14f
            )

            fun boost(charm: LightCharm, delta: Float) {
                weights[charm] = (weights[charm] ?: 0f) + delta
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
                CompanionMood.HUNGRY -> {
                    boost(LightCharm.NONE, 18f)
                }
            }

            if (isLampMoment) {
                boost(LightCharm.CRESCENT_HALO, 20f)
                boost(LightCharm.FIREFLY_RING, 18f)
                boost(LightCharm.NONE, 10f)
            }

            // Gentle anti-repeat nudge so Lumi organically wears, swaps, or removes charms
            val repeatFactor = if (isFirstChoice && currentCharm == LightCharm.NONE) 0.35f else 0.55f
            weights[currentCharm] = (weights[currentCharm] ?: 1f) * repeatFactor

            val totalWeight = weights.values.sum().coerceAtLeast(1f)
            var cursor = Random.nextFloat() * totalWeight
            var chosen = currentCharm
            for ((charm, weight) in weights) {
                cursor -= weight
                if (cursor <= 0f) {
                    chosen = charm
                    break
                }
            }

            localPrefs.recordAutoCharmChangeMillis(now)
            if (chosen != currentCharm) {
                val result = repository.updateCharm(currentUserId, chosen)
                if (result.isFailure) {
                    Log.w(TAG, "Quiet autonomous charm update failed")
                }
            }
        }
    }

    fun selectToy(toy: PlayToy) {
        _selectedToy.value = toy
    }

    fun cycleTimePreference() {
        _timePreference.value = _timePreference.value.next()
        (companionState.value as? UiState.Success)?.data?.let { syncAmbientSnapshot(it) }
        val phase = currentTimePhase()
        triggerThoughtCycle(recentEvent = "空間の気配が${phase.name}に変わった", force = false)
    }

    fun currentTimePhase(): TimeOfDayPhase {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return _timePreference.value.resolvePhase(hour)
    }

    private fun realWorldVisitPhase(): String {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return TimeOfDayPhase.fromHour(hour).name
    }

    private fun syncAmbientSnapshot(
        profile: CompanionProfile,
        weatherOverride: WeatherAmbiencePreference? = null,
        tintOverride: LivingTintProfile? = null
    ) {
        val mood = if (_napModeActive.value) {
            CompanionMood.SLEEPY
        } else {
            profile.deriveMood(_activeMode.value)
        }
        val tint = tintOverride ?: livingTint.value ?: computeLivingTint(profile, rhythmExposure.value)
        val inner = _innerLifeState.value
        localPrefs.saveAmbientSnapshot(
            AmbientSnapshot(
                name = profile.name,
                auraColor = profile.resolvedAura(),
                equippedCharm = profile.resolvedCharm(),
                mood = mood,
                timePreference = TimeOfDayPreference.AUTO,
                weatherPreference = weatherOverride ?: WeatherAmbiencePreference.AUTO,
                growthStage = profile.growthStage(),
                personality = profile.personalityArchetype(),
                dyedBodyCoreArgb = tint.bodyCore.toArgb(),
                dyedBodyEdgeArgb = tint.bodyEdge.toArgb(),
                dyedHaloGlowArgb = tint.haloGlow.toArgb(),
                dyedCheekBlushArgb = tint.cheekBlush.toArgb(),
                socialPosture = inner.mood.posture,
                activeQuirks = inner.quirks.activeQuirks
            )
        )
        LumiQuickSettingsTileService.requestUpdate(appContext)
    }

    fun senseInnerMindNow() {
        val event = if (_napModeActive.value) {
            "すやすや眠りながら、静かな夢を見ている"
        } else {
            "飼い主さんがじっとこちらを見守ってくれている"
        }
        triggerThoughtCycle(recentEvent = event, force = true)
    }

    fun dismissMindError() {
        if (_mindState.value is LumiMindUiState.Error) {
            _mindState.value = LumiMindUiState.Idle
        }
    }

    fun notifyVoiceMessage(message: String) {
        if (message.isNotBlank()) {
            _snackbarMessages.tryEmit(message)
        }
    }

    fun onSpokenToLumi(utterance: String) {
        val cleanUtterance = utterance.trim().take(140)
        if (cleanUtterance.isEmpty()) return

        if (_napModeActive.value) {
            stopNapMode(recordRest = false)
        }

        val now = System.currentTimeMillis()
        val current = (companionState.value as? UiState.Success)?.data
        if (current != null && now - lastVoiceSyncMillis >= 2500L) {
            lastVoiceSyncMillis = now
            val newFullness = current.effectiveFullness(now)
            val newHappiness = (current.effectiveHappiness(now) + 6).coerceAtMost(100)
            val newExp = current.bondExp + 8L
            val newLevel = (newExp / 100L) + 1L
            val newAffection = (current.affectionTrait + 2L).coerceAtMost(100L)
            val newCuriosity = (current.curiosityTrait + 1L).coerceAtMost(100L)

            viewModelScope.launch {
                val result = repository.recordCareAction(
                    userId = currentUserId,
                    newFullness = newFullness,
                    newHappiness = newHappiness,
                    newBondExp = newExp,
                    newBondLevel = newLevel,
                    newPetCount = current.petCount,
                    newFeedCount = current.feedCount,
                    newPlayCount = current.playCount,
                    newAffectionTrait = newAffection,
                    newCuriosityTrait = newCuriosity,
                    newUsualVisitPhase = realWorldVisitPhase()
                )
                if (result.isSuccess && newLevel > current.bondLevel) {
                    repository.addMemory(
                        userId = currentUserId,
                        category = MemoryCategory.MILESTONE,
                        message = "${current.name}とのなかよし度が Lv.$newLevel にあがった！"
                    )
                }
            }
        }

        triggerThoughtCycle(
            recentEvent = "飼い主さんがやさしい声で話しかけてくれた",
            force = true,
            spokenMessage = cleanUtterance,
            showVoiceWhisper = true
        )
    }

    private fun triggerThoughtCycle(
        recentEvent: String,
        force: Boolean,
        profileOverride: CompanionProfile? = null,
        spokenMessage: String? = null,
        showVoiceWhisper: Boolean = false
    ) {
        val now = System.currentTimeMillis()
        if (!force && now - lastAutoThoughtMillis < AUTO_THOUGHT_COOLDOWN_MS) {
            return
        }
        val profile = profileOverride ?: (companionState.value as? UiState.Success)?.data ?: return
        lastAutoThoughtMillis = now

        val recentMemoryTexts = (memoriesState.value as? UiState.Success)?.data
            ?.take(4)
            ?.map { it.message }
            ?: emptyList()
        val lastCareMs = profile.lastInteractionAt?.toDate()?.time ?: now
        val elapsedMinutes = ((now - lastCareMs).coerceAtLeast(0L)) / 60_000L

        val equippedCharm = profile.resolvedCharm()
        val snapshot = MindContextSnapshot(
            companionName = profile.name,
            bondLevel = profile.bondLevel,
            daysTogether = profile.daysTogether(now),
            fullness = profile.effectiveFullness(now),
            happiness = profile.effectiveHappiness(now),
            affectionTrait = profile.affectionTrait,
            curiosityTrait = profile.curiosityTrait,
            calmTrait = profile.calmTrait,
            favoriteTreatName = profile.resolvedFavoriteTreat()?.name,
            timePhase = currentTimePhase(),
            isNapping = _napModeActive.value,
            elapsedMinutesSinceLastCare = elapsedMinutes,
            recentEvent = recentEvent,
            recentMemories = recentMemoryTexts,
            isCharging = latestIsCharging,
            batteryPercent = latestBatteryPercent,
            usualVisitPhase = profile.resolvedUsualVisitPhase(),
            equippedCharmName = if (equippedCharm == LightCharm.NONE) null else appContext.getString(equippedCharm.labelRes),
            spokenMessage = spokenMessage,
            growthStage = profile.growthStage(),
            unlockedGestures = profile.unlockedGestures(),
            weatherAmbience = currentWeatherAmbience()
        )

        mindJob?.cancel()
        thoughtAutoFadeJob?.cancel()
        mindJob = viewModelScope.launch {
            _mindState.value = LumiMindUiState.Thinking
            try {
                val thought = mindEngine.generateThought(snapshot)
                // Keep inner mind completely non-verbal: drive only gesture + subtle emotional tint
                _mindState.value = LumiMindUiState.Idle
                if (showVoiceWhisper || thought.gestureCue != null) {
                    val chosenGesture = thought.gestureCue ?: fallbackGestureForEmotion(thought.voiceEmotion)
                    val delayMs = (thought.hesitationSeconds * 1000L).toLong().coerceIn(0L, 900L)
                    voiceBannerFadeJob?.cancel()
                    voiceBannerFadeJob = viewModelScope.launch {
                        if (delayMs > 0L) delay(delayMs)
                        _activeVoiceEmotion.value = if (showVoiceWhisper) thought.voiceEmotion else null
                        _gestureEvent.value = GestureTriggerEvent(
                            gesture = chosenGesture,
                            emotion = if (showVoiceWhisper) thought.voiceEmotion else null
                        )
                        if (showVoiceWhisper) {
                            delay(VOICE_WHISPER_DURATION_MS)
                            _activeVoiceEmotion.value = null
                        }
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Inner mind inference timed out", e)
                if (showVoiceWhisper && !spokenMessage.isNullOrBlank()) {
                    applyOfflineVoiceFallback(spokenMessage)
                } else {
                    _mindState.value = LumiMindUiState.Idle
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Inner mind inference failed", e)
                if (showVoiceWhisper && !spokenMessage.isNullOrBlank()) {
                    applyOfflineVoiceFallback(spokenMessage)
                } else {
                    _mindState.value = LumiMindUiState.Idle
                }
            }
        }
    }

    private fun showVoiceWhisperBanner(impression: String, emotion: VoiceEmotion?) {
        // Non-verbal terrarium mode: glow emotion tint briefly without displaying text captions
        voiceBannerFadeJob?.cancel()
        _voiceReactionBanner.value = null
        _activeVoiceEmotion.value = emotion
        voiceBannerFadeJob = viewModelScope.launch {
            delay(VOICE_WHISPER_DURATION_MS)
            _activeVoiceEmotion.value = null
        }
    }

    private fun fallbackGestureForEmotion(emotion: VoiceEmotion?): LumiGesture = when (emotion) {
        VoiceEmotion.WARM_AFFECTION -> LumiGesture.SHY_SNUGGLE
        VoiceEmotion.CHEERFUL_PLAY -> LumiGesture.TWIRL_DANCE
        VoiceEmotion.CURIOUS_WONDER -> LumiGesture.CURIOUS_LEAN
        VoiceEmotion.GENTLE_COMFORT -> LumiGesture.COMFORT_GLOW
        VoiceEmotion.SLEEPY_SOOTHE -> LumiGesture.COMFORT_GLOW
        VoiceEmotion.SURPRISED_DELIGHT -> LumiGesture.STAR_HOP
        VoiceEmotion.ENCOURAGE_CHEER -> LumiGesture.CHEER_BOUNCE
        null -> LumiGesture.NOD_YES
    }

    private fun applyOfflineVoiceFallback(spokenMessage: String) {
        val text = spokenMessage.lowercase()
        val (emotion, gesture, whisper) = when {
            listOf("がんば", "頑張", "勉強", "応援", "よし", "やるか", "いってき", "行ってき", "ファイト", "つかれた", "疲れた").any { it in text } -> Triple(
                VoiceEmotion.ENCOURAGE_CHEER,
                LumiGesture.CHEER_BOUNCE,
                "ぱちぱちと小さな光を弾ませて、そっと応援している"
            )
            listOf("しんど", "つら", "大変", "悲し", "かなし").any { it in text } -> Triple(
                VoiceEmotion.GENTLE_COMFORT,
                LumiGesture.COMFORT_GLOW,
                "声のぬくもりを感じて、そっと光輪で寄り添っている"
            )
            listOf("おやすみ", "ねむ", "眠", "寝る", "ねる").any { it in text } -> Triple(
                VoiceEmotion.SLEEPY_SOOTHE,
                LumiGesture.COMFORT_GLOW,
                "おだやかな声に包まれて、やすらかに揺れている"
            )
            listOf("かわい", "好き", "すき", "ありがと", "いい子", "えらい", "ただいま").any { it in text } -> Triple(
                VoiceEmotion.WARM_AFFECTION,
                LumiGesture.SHY_SNUGGLE,
                "あたたかい言葉に、頬をほんのり染めて喜んでいる"
            )
            listOf("あそぼ", "遊ぼ", "たのし", "楽し", "わーい", "やった").any { it in text } -> Triple(
                VoiceEmotion.CHEERFUL_PLAY,
                LumiGesture.TWIRL_DANCE,
                "はずむ声につられて、くるりと嬉しそうに踊っている"
            )
            listOf("?", "？", "なに", "何", "どう", "なんで").any { it in text } -> Triple(
                VoiceEmotion.CURIOUS_WONDER,
                LumiGesture.CURIOUS_LEAN,
                "ふしぎそうに首をかしげて、じっと耳を澄ましている"
            )
            else -> Triple(
                VoiceEmotion.WARM_AFFECTION,
                LumiGesture.NOD_YES,
                "やさしい声を受けとめて、こくっと小さくうなずいている"
            )
        }
        _mindState.value = LumiMindUiState.Idle
        _lastQuietImpression.value = whisper
        showVoiceWhisperBanner(whisper, emotion)
        _gestureEvent.value = GestureTriggerEvent(gesture = gesture, emotion = emotion)
    }

    fun toggleNapMode() {
        if (_napModeActive.value) {
            stopNapMode(recordRest = true)
            triggerThoughtCycle(recentEvent = "お昼寝からすっきり目覚めて伸びをした", force = false)
        } else {
            _activeMode.value = SanctuaryMode.HOME
            _napModeActive.value = true
            napRecoveryJob?.cancel()
            napRecoveryJob = viewModelScope.launch {
                delay(5000L)
                if (_napModeActive.value) {
                    applyGentleNapRecovery()
                }
            }
            triggerThoughtCycle(recentEvent = "おやすみランプが灯って、うとうと眠くなってきた", force = false)
        }
    }

    fun wakeFromNap() {
        if (_napModeActive.value) {
            stopNapMode(recordRest = false)
            triggerThoughtCycle(recentEvent = "そっと触れられて、お昼寝から目を覚ました", force = false)
        }
    }

    private fun stopNapMode(recordRest: Boolean) {
        _napModeActive.value = false
        napRecoveryJob?.cancel()
        napRecoveryJob = null
        if (recordRest) {
            viewModelScope.launch {
                applyGentleNapRecovery()
            }
        }
    }

    private suspend fun applyGentleNapRecovery() {
        val now = System.currentTimeMillis()
        val current = (companionState.value as? UiState.Success)?.data ?: return
        val newFullness = (current.effectiveFullness(now) + 4).coerceAtMost(100)
        val newHappiness = (current.effectiveHappiness(now) + 9).coerceAtMost(100)
        val newExp = current.bondExp + 6L
        val newLevel = (newExp / 100L) + 1L
        val newCalm = (current.calmTrait + 3L).coerceAtMost(100L)

        val result = repository.recordCareAction(
            userId = currentUserId,
            newFullness = newFullness,
            newHappiness = newHappiness,
            newBondExp = newExp,
            newBondLevel = newLevel,
            newPetCount = current.petCount,
            newFeedCount = current.feedCount,
            newPlayCount = current.playCount,
            newCalmTrait = newCalm,
            newUsualVisitPhase = realWorldVisitPhase()
        )
        if (result.isSuccess && newLevel > current.bondLevel) {
            repository.addMemory(
                userId = currentUserId,
                category = MemoryCategory.MILESTONE,
                message = "${current.name}とのなかよし度が Lv.$newLevel にあがった！"
            )
        }
    }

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
                newUsualVisitPhase = realWorldVisitPhase()
            )
            if (result.isFailure) {
                Log.w(TAG, "Quiet pet sync failed")
                return@launch
            }
        }
    }

    fun launchTreat(treat: TreatItem) {
        _pendingTreat.value = PendingTreatEvent(treat = treat)
    }

    fun onTreatConsumed(treat: TreatItem) {
        _pendingTreat.value = null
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
                newUsualVisitPhase = realWorldVisitPhase()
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
                newUsualVisitPhase = realWorldVisitPhase()
            )
            if (result.isFailure) {
                Log.w(TAG, "Quiet play sync failed")
            }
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

    fun addUserMemoryNote(note: String) {
        val trimmed = note.trim()
        if (trimmed.length !in 1..140) {
            _snackbarMessages.tryEmit("メモは1〜140文字で入力してください。")
            return
        }
        viewModelScope.launch {
            val result = repository.addMemory(currentUserId, MemoryCategory.NOTE, trimmed)
            if (result.isSuccess) {
                _snackbarMessages.tryEmit("思い出を残しました")
                triggerThoughtCycle(recentEvent = "飼い主さんが新しい思い出を残してくれた", force = false)
            } else {
                _snackbarMessages.tryEmit("思い出の保存に失敗しました。")
            }
        }
    }

    fun deleteMemory(memoryId: String) {
        viewModelScope.launch {
            val result = repository.deleteMemory(currentUserId, memoryId)
            if (result.isFailure) {
                _snackbarMessages.tryEmit("思い出の削除に失敗しました。")
            }
        }
    }

    // =========================================================================
    // Step 6: Inner Life (Mood Inertia, Episodic Traces, Emergent Quirks & Silent AI)
    // =========================================================================

    private suspend fun loadInitialInnerLife() {
        val now = System.currentTimeMillis()
        val persisted = localPrefs.readInnerLife()
        val decayedMood = persisted.mood.decayed(now)
        val decayedQuirks = persisted.quirks.withTimeDecay(now)
        val absence = _startupAbsenceMinutes.value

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
            timePhase = currentTimePhase(),
            isCharging = latestIsCharging,
            lampActive = _lampActive.value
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
        persistInnerLifeSnapshot()
        requestSubconsciousReflectionIfEligible(reason = "session_reunion", isStartup = true)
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

    fun consumeMemoryEcho() {
        val cur = _innerLifeState.value
        if (cur.memoryEchoCue != MemoryEchoCue.NONE) {
            _innerLifeState.value = cur.copy(memoryEchoCue = MemoryEchoCue.NONE)
        }
    }

    /**
     * Advances interactionEpoch (guarding against stale late-arriving AI posture overwrites),
     * clears idle bid pause, gently updates mood inertia + episodic traces + quirk seeds.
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
        val nextMood = if (dClinginess != 0f || dPlayfulness != 0f || dAbsorption != 0f || dSerenity != 0f || dReserve != 0f) {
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
                    timePhase = currentTimePhase(),
                    weatherLabel = currentWeatherLabel(),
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
                    timePhase = currentTimePhase(),
                    weatherLabel = currentWeatherLabel(),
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
                        timePhase = currentTimePhase(),
                        weatherLabel = currentWeatherLabel(),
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
    }

    private fun recordEpisodicEvent(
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
                timePhase = currentTimePhase(),
                weatherLabel = currentWeatherLabel(),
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
     * - Stale-directive guard: compares interactionEpoch before & after inference so late results
     *   never overwrite a user's active warm interaction with an outdated posture/bid.
     * - Completely silent on offline/errors (zero UI errors, zero spinners).
     */
    fun requestSubconsciousReflectionIfEligible(
        reason: String,
        isStartup: Boolean = false
    ) {
        val now = System.currentTimeMillis()
        if (subconsciousCallsThisSession >= MAX_SUBCONSCIOUS_CALLS_PER_SESSION) return
        if (subconsciousJob?.isActive == true) return

        val cur = _innerLifeState.value
        if (isStartup) {
            if (hasRunStartupSubconsciousCheck) return
            hasRunStartupSubconsciousCheck = true
            if (cur.lastAiInferenceMillis > 0L && (now - cur.lastAiInferenceMillis) < STARTUP_SUBCONSCIOUS_MIN_GAP_MS) {
                return
            }
        } else {
            if (lastSubconsciousCallMillis > 0L && (now - lastSubconsciousCallMillis) < IN_SESSION_SUBCONSCIOUS_COOLDOWN_MS) {
                return
            }
        }

        val startEpoch = interactionEpoch
        val profile = (companionState.value as? UiState.Success)?.data
        val lunar = computeLunarPhase(now)
        val phase = currentTimePhase()
        val snapshot = SubconsciousContextSnapshot(
            companionName = profile?.name ?: CompanionRepository.DEFAULT_COMPANION_NAME,
            daysTogether = profile?.daysTogether(now) ?: 1,
            timePhase = phase,
            weatherLabel = currentWeatherLabel(),
            lunarIllumination = lunar.illumination,
            absenceMinutes = _startupAbsenceMinutes.value,
            isCharging = latestIsCharging,
            lampActive = _lampActive.value,
            currentMood = cur.mood.decayed(now),
            recentTraces = cur.recentTraces,
            activeQuirks = cur.quirks.activeQuirks,
            reason = reason
        )

        subconsciousCallsThisSession++
        lastSubconsciousCallMillis = now

        subconsciousJob = viewModelScope.launch {
            try {
                val directive = mindEngine.interpretSubconscious(snapshot)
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

                val quietModeNow = _lampActive.value || latestIsCharging || realWorldVisitPhase() == TimeOfDayPhase.NIGHT.name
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
                // Silent resilience: never show an error banner in the quiet terrarium
                Log.w(TAG, "Silent subconscious reflection skipped (${e.javaClass.simpleName}): ${e.message}")
            }
        }
    }

    private fun appendTrace(
        existing: List<EpisodicTrace>,
        trace: EpisodicTrace
    ): List<EpisodicTrace> = (existing + trace).takeLast(PersistedInnerLife.MAX_TRACES)

    private fun currentWeatherLabel(): String {
        val live = _liveWeather.value?.takeIf { it.isFresh() }
        return live?.condition?.name ?: currentWeatherAmbience().name
    }

    private fun persistInnerLifeSnapshot() {
        innerLifePersistJob?.cancel()
        innerLifePersistJob = viewModelScope.launch {
            val cur = _innerLifeState.value
            val persisted = PersistedInnerLife(
                mood = cur.mood,
                recentTraces = cur.recentTraces,
                quirks = cur.quirks,
                lastAiInferenceMillis = cur.lastAiInferenceMillis
            )
            localPrefs.saveInnerLife(persisted)
        }
        (companionState.value as? UiState.Success)?.data?.let { profile ->
            syncAmbientSnapshot(profile)
        }
    }

    companion object {
        private const val TAG = "SanctuaryVM"
        private const val STOP_TIMEOUT_MILLIS = 5000L
        private const val AUTO_THOUGHT_COOLDOWN_MS = 22_000L
        private const val THOUGHT_DISPLAY_DURATION_MS = 10_500L
        private const val VOICE_WHISPER_DURATION_MS = 6_800L
        private const val MAX_KEEPSAKE_DROPS_PER_DAY = 2
        private const val KEEPSAKE_DROP_COOLDOWN_MS = 4L * 3_600_000L
        private const val AUTO_CHARM_COOLDOWN_MS = 3L * 3_600_000L
        private const val AUTO_CHARM_ABSENCE_COOLDOWN_MS = 45L * 60_000L
        private const val AUTO_CHARM_LAMP_COOLDOWN_MS = 60L * 60_000L
        private const val STARTUP_SUBCONSCIOUS_MIN_GAP_MS = 10L * 60_000L
        private const val IN_SESSION_SUBCONSCIOUS_COOLDOWN_MS = 4L * 60_000L
        private const val MAX_SUBCONSCIOUS_CALLS_PER_SESSION = 3

        const val CUE_FOCUS_COMPLETE = "focus_complete"
        const val CUE_BREATH_INHALE = "breath_inhale"
        const val CUE_BREATH_HOLD = "breath_hold"
        const val CUE_BREATH_EXHALE = "breath_exhale"
        const val CUE_INK_DROP = "ink_drop"
    }
}
