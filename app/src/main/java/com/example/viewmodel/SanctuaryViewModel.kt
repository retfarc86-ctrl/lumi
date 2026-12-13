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
import com.example.data.RhythmExposureProfile
import com.example.data.SanctuaryMode
import com.example.data.TimeOfDayPhase
import com.example.data.TimeOfDayPreference
import com.example.data.TreatItem
import com.example.data.UiState
import com.example.data.VoiceEmotion
import com.example.data.WeatherAmbience
import com.example.data.WeatherAmbiencePreference
import com.example.data.computeLivingHabits
import com.example.data.computeLivingTint
import com.google.firebase.firestore.FirebaseFirestoreException
import java.util.Calendar
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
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
import kotlinx.coroutines.flow.map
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

    val companionState: StateFlow<UiState<CompanionProfile>> = repository.observeCompanion(currentUserId)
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
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing companion", rootError)
            emit(UiState.Error(rootError.message ?: "データの読み込みに失敗しました"))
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

    val keepsakesState: StateFlow<UiState<List<KeepsakeEntry>>> = repository.observeKeepsakes(currentUserId)
        .map<List<KeepsakeEntry>, UiState<List<KeepsakeEntry>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing keepsakes", rootError)
            emit(UiState.Error(rootError.message ?: "落とし物の読み込みに失敗しました"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val memoriesState: StateFlow<UiState<List<MemoryEntry>>> = repository.observeMemories(currentUserId)
        .map<List<MemoryEntry>, UiState<List<MemoryEntry>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing memories", rootError)
            emit(UiState.Error(rootError.message ?: "思い出の読み込みに失敗しました"))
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
            _activeSheet.value = com.example.data.TerrariumSheet.NONE
            lampExposureJob = viewModelScope.launch {
                var elapsedSec = 0
                while (_lampActive.value) {
                    delay(15_000L)
                    elapsedSec += 15
                    if (elapsedSec % 30 == 0) {
                        localPrefs.recordLampMinutes(0.5f)
                    }
                    if (elapsedSec == 45) {
                        evaluateKeepsakeDropIfEligible(isLampMoment = true)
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
                dyedCheekBlushArgb = tint.cheekBlush.toArgb()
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
                    viewModelScope.launch {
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

        const val CUE_FOCUS_COMPLETE = "focus_complete"
        const val CUE_BREATH_INHALE = "breath_inhale"
        const val CUE_BREATH_HOLD = "breath_hold"
        const val CUE_BREATH_EXHALE = "breath_exhale"
        const val CUE_INK_DROP = "ink_drop"
    }
}
