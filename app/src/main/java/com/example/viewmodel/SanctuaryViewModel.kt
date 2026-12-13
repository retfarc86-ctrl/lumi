package com.example.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.ambient.LumiQuickSettingsTileService
import com.example.data.AmbientSnapshot
import com.example.data.AuraColor
import com.example.data.CompanionMood
import com.example.data.CompanionProfile
import com.example.data.CompanionRepository
import com.example.data.LightCharm
import com.example.data.LocalPreferencesStore
import com.example.data.LumiMindEngine
import com.example.data.LumiMindUiState
import com.example.data.MemoryCategory
import com.example.data.MemoryEntry
import com.example.data.MindContextSnapshot
import com.example.data.PlayToy
import com.example.data.SanctuaryMode
import com.example.data.TimeOfDayPhase
import com.example.data.TimeOfDayPreference
import com.example.data.TreatItem
import com.example.data.UiState
import com.google.firebase.firestore.FirebaseFirestoreException
import java.util.Calendar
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
    private var lastVoiceSyncMillis = 0L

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

    private val _snackbarMessages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val snackbarMessages: SharedFlow<String> = _snackbarMessages.asSharedFlow()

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

    val companionState: StateFlow<UiState<CompanionProfile>> = repository.observeCompanion(currentUserId)
        .map<CompanionProfile?, UiState<CompanionProfile>> { profile ->
            if (profile == null) {
                triggerInitialSetupIfNeeded()
                UiState.Loading
            } else {
                syncAmbientSnapshot(profile)
                if (!hasTriggeredInitialThought) {
                    hasTriggeredInitialThought = true
                    val now = System.currentTimeMillis()
                    val lastMs = profile.lastInteractionAt?.toDate()?.time ?: now
                    val awayMinutes = ((now - lastMs).coerceAtLeast(0L)) / 60_000L
                    if (awayMinutes >= 5L) {
                        _reunionIsLong.value = awayMinutes >= 60L
                        _reunionEventId.value = now
                    }
                    val reunionDesc = when {
                        awayMinutes >= 60L -> "久しぶりに飼い主さんが帰ってきて再会した（約${awayMinutes}分ぶり）"
                        awayMinutes >= 5L -> "少し離れていた飼い主さんとまた会えた"
                        else -> "アプリが開かれて、飼い主さんと顔を合わせた"
                    }
                    triggerThoughtCycle(
                        recentEvent = reunionDesc,
                        force = true,
                        profileOverride = profile
                    )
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
        triggerInitialSetupIfNeeded()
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

    fun setDeskMode(enabled: Boolean) {
        if (enabled) {
            _activeMode.value = SanctuaryMode.HOME
        }
        _isDeskMode.value = enabled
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
        val previousCharging = lastChargingState
        latestIsCharging = isCharging
        latestBatteryPercent = batteryPercent
        lastChargingState = isCharging

        if (previousCharging != null && !previousCharging && isCharging) {
            triggerThoughtCycle(
                recentEvent = "充電ケーブルがつながり、あたたかな光のエネルギーが満ちはじめた",
                force = false
            )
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

    private fun syncAmbientSnapshot(profile: CompanionProfile) {
        val mood = if (_napModeActive.value) {
            CompanionMood.SLEEPY
        } else {
            profile.deriveMood(_activeMode.value)
        }
        localPrefs.saveAmbientSnapshot(
            AmbientSnapshot(
                name = profile.name,
                auraColor = profile.resolvedAura(),
                equippedCharm = profile.resolvedCharm(),
                mood = mood,
                timePreference = _timePreference.value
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
            spokenMessage = spokenMessage
        )

        mindJob?.cancel()
        thoughtAutoFadeJob?.cancel()
        mindJob = viewModelScope.launch {
            _mindState.value = LumiMindUiState.Thinking
            try {
                val thought = mindEngine.generateThought(snapshot)
                _mindState.value = LumiMindUiState.Active(thought)
                if (thought.quietImpression.isNotBlank()) {
                    _lastQuietImpression.value = thought.quietImpression
                    if (showVoiceWhisper) {
                        voiceBannerFadeJob?.cancel()
                        _voiceReactionBanner.value = thought.quietImpression
                        voiceBannerFadeJob = viewModelScope.launch {
                            delay(VOICE_WHISPER_DURATION_MS)
                            _voiceReactionBanner.value = null
                        }
                    }
                }
                thoughtAutoFadeJob = viewModelScope.launch {
                    delay(THOUGHT_DISPLAY_DURATION_MS)
                    val current = _mindState.value
                    if (current is LumiMindUiState.Active && current.thought.id == thought.id) {
                        _mindState.value = LumiMindUiState.Idle
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Inner mind inference timed out", e)
                _mindState.value = LumiMindUiState.Error("ルミの思考の受信がタイムアウトしました。もう一度試してください。")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Inner mind inference failed", e)
                _mindState.value = LumiMindUiState.Error(
                    e.localizedMessage ?: "思考エンジンの呼び出しに失敗しました。"
                )
            }
        }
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
                _snackbarMessages.tryEmit("同期に失敗しました。通信環境をご確認ください。")
                return@launch
            }
            if (newLevel > current.bondLevel) {
                repository.addMemory(
                    userId = currentUserId,
                    category = MemoryCategory.MILESTONE,
                    message = "${current.name}とのなかよし度が Lv.$newLevel にあがった！"
                )
            } else if (newPetCount == 1L || newPetCount % 10L == 0L) {
                val msg = if (isHug) {
                    "${current.name}をそっとぎゅっとして、穏やかな時間を過ごした"
                } else {
                    "${current.name}をたくさんなでて、うっとりごきげんになった"
                }
                repository.addMemory(
                    userId = currentUserId,
                    category = MemoryCategory.PET,
                    message = msg
                )
            }
            triggerThoughtCycle(
                recentEvent = if (isHug) "あたたかくぎゅっと長押しで包まれた" else "やさしくたくさんなでられた",
                force = false
            )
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
                _snackbarMessages.tryEmit("ごはんの記録に失敗しました。")
                return@launch
            }
            if (newLevel > current.bondLevel) {
                repository.addMemory(
                    userId = currentUserId,
                    category = MemoryCategory.MILESTONE,
                    message = "${current.name}とのなかよし度が Lv.$newLevel にあがった！"
                )
            } else if (newFeedCount == 1L || newFeedCount % 3L == 0L) {
                repository.addMemory(
                    userId = currentUserId,
                    category = MemoryCategory.FEED,
                    message = "${current.name}が${treat.memoryVerb}"
                )
            }
            triggerThoughtCycle(
                recentEvent = "${treat.memoryVerb}（味を覚えた）",
                force = false
            )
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
                _snackbarMessages.tryEmit("遊びの記録に失敗しました。")
                return@launch
            }
            val toyDesc = when (toy) {
                PlayToy.LIGHT_BALL -> "ひかり玉"
                PlayToy.BUBBLES -> "しゃぼん玉"
                PlayToy.FIREFLY_CHASE -> "光のホタル追いかけっこ"
            }
            if (newLevel > current.bondLevel) {
                repository.addMemory(
                    userId = currentUserId,
                    category = MemoryCategory.MILESTONE,
                    message = "${current.name}とのなかよし度が Lv.$newLevel にあがった！"
                )
            } else if (newPlayCount == 1L || newPlayCount % 5L == 0L) {
                repository.addMemory(
                    userId = currentUserId,
                    category = MemoryCategory.PLAY,
                    message = "${current.name}と${toyDesc}で楽しく遊んだ"
                )
            }
            triggerThoughtCycle(
                recentEvent = "${toyDesc}で一緒に遊んで楽しかった",
                force = false
            )
        }
    }

    fun updateCompanionProfile(newName: String, newAura: AuraColor) {
        val trimmed = newName.trim()
        if (trimmed.length !in 1..20) {
            _snackbarMessages.tryEmit("名前は1〜20文字で入力してください。")
            return
        }
        viewModelScope.launch {
            val result = repository.updateProfile(currentUserId, trimmed, newAura)
            if (result.isSuccess) {
                _snackbarMessages.tryEmit("プロフィールを更新しました")
            } else {
                _snackbarMessages.tryEmit("プロフィールの更新に失敗しました。")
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

    private companion object {
        const val TAG = "SanctuaryVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
        const val AUTO_THOUGHT_COOLDOWN_MS = 22_000L
        const val THOUGHT_DISPLAY_DURATION_MS = 10_500L
        const val VOICE_WHISPER_DURATION_MS = 6_800L
    }
}
