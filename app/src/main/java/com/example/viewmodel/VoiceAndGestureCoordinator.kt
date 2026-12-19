package com.example.viewmodel

import android.content.Context
import android.util.Log
import com.example.data.CompanionProfile
import com.example.data.CompanionStore
import com.example.data.GestureTriggerEvent
import com.example.data.LightCharm
import com.example.data.LumiGesture
import com.example.data.LumiMindEngine
import com.example.data.MindContextSnapshot
import com.example.data.TimeOfDayPhase
import com.example.data.VoiceEmotion
import com.example.data.WeatherAmbience
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Coordinates voice-to-Lumi Gemini inference, offline keyword fallback, non-verbal
 * hesitation-delayed gesture & emotion tint reactions, and double-tap gesture triggers.
 */
internal class VoiceAndGestureCoordinator(
    private val appContext: Context,
    private val repository: CompanionStore,
    private val currentUserId: String,
    private val mindEngine: LumiMindEngine,
    private val scope: CoroutineScope,
    private val currentProfileProvider: () -> CompanionProfile?,
    private val currentTimePhaseProvider: () -> TimeOfDayPhase,
    private val realWorldVisitPhaseProvider: () -> String,
    private val currentWeatherAmbienceProvider: () -> WeatherAmbience,
    private val isChargingProvider: () -> Boolean,
    private val batteryPercentProvider: () -> Int,
    private val recentMemoriesProvider: () -> List<String> = { emptyList() },
    private val onVoiceInteractionStarted: () -> Unit = {},
    private val onVoiceEmotionResolved: (VoiceEmotion) -> Unit = {}
) {
    private var mindJob: Job? = null
    private var voiceEmotionFadeJob: Job? = null
    private var lastVoiceSyncMillis: Long = 0L
    private var lastDoubleTapGesture: LumiGesture? = null

    private val _activeVoiceEmotion = MutableStateFlow<VoiceEmotion?>(null)
    val activeVoiceEmotion: StateFlow<VoiceEmotion?> = _activeVoiceEmotion.asStateFlow()

    private val _gestureEvent = MutableStateFlow<GestureTriggerEvent?>(null)
    val gestureEvent: StateFlow<GestureTriggerEvent?> = _gestureEvent.asStateFlow()

    fun triggerRandomUnlockedGesture() {
        val profile = currentProfileProvider() ?: return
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

    fun onSpokenToLumi(utterance: String) {
        val cleanUtterance = utterance.trim().take(140)
        if (cleanUtterance.isEmpty()) return
        onVoiceInteractionStarted()

        val now = System.currentTimeMillis()
        val current = currentProfileProvider()
        if (current != null && now - lastVoiceSyncMillis >= VOICE_CARE_SYNC_COOLDOWN_MS) {
            lastVoiceSyncMillis = now
            val newFullness = current.effectiveFullness(now)
            val newHappiness = (current.effectiveHappiness(now) + 6).coerceAtMost(100)
            val newExp = current.bondExp + 8L
            val newLevel = (newExp / 100L) + 1L
            val newAffection = (current.affectionTrait + 2L).coerceAtMost(100L)
            val newCuriosity = (current.curiosityTrait + 1L).coerceAtMost(100L)

            scope.launch {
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
                    newUsualVisitPhase = realWorldVisitPhaseProvider()
                )
                if (result.isFailure) {
                    Log.w(TAG, "Quiet voice care sync failed")
                }
            }
        }

        if (current != null) {
            triggerVoiceThoughtCycle(profile = current, spokenMessage = cleanUtterance)
        }
    }

    private fun triggerVoiceThoughtCycle(profile: CompanionProfile, spokenMessage: String) {
        val now = System.currentTimeMillis()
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
            timePhase = currentTimePhaseProvider(),
            isNapping = false,
            elapsedMinutesSinceLastCare = elapsedMinutes,
            recentEvent = "飼い主さんがやさしい声で話しかけてくれた",
            recentMemories = recentMemoriesProvider(),
            isCharging = isChargingProvider(),
            batteryPercent = batteryPercentProvider(),
            usualVisitPhase = profile.resolvedUsualVisitPhase(),
            equippedCharmName = if (equippedCharm == LightCharm.NONE) null else appContext.getString(equippedCharm.labelRes),
            spokenMessage = spokenMessage,
            growthStage = profile.growthStage(),
            unlockedGestures = profile.unlockedGestures(),
            weatherAmbience = currentWeatherAmbienceProvider()
        )

        mindJob?.cancel()
        mindJob = scope.launch {
            val unlocked = profile.unlockedGestures()
            try {
                val thought = mindEngine.generateThought(snapshot)
                val chosenGesture = resolveUnlockedVoiceGesture(
                    requested = thought.gestureCue,
                    emotion = thought.voiceEmotion,
                    unlocked = unlocked
                )
                val delayMs = (thought.hesitationSeconds * 1000L).toLong().coerceIn(0L, 900L)
                voiceEmotionFadeJob?.cancel()
                voiceEmotionFadeJob = scope.launch {
                    if (delayMs > 0L) delay(delayMs)
                    _activeVoiceEmotion.value = thought.voiceEmotion
                    thought.voiceEmotion?.let { onVoiceEmotionResolved(it) }
                    _gestureEvent.value = GestureTriggerEvent(
                        gesture = chosenGesture,
                        emotion = thought.voiceEmotion
                    )
                    delay(VOICE_WHISPER_DURATION_MS)
                    _activeVoiceEmotion.value = null
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Inner mind inference timed out", e)
                applyOfflineVoiceFallback(spokenMessage, unlocked)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Inner mind inference failed", e)
                applyOfflineVoiceFallback(spokenMessage, unlocked)
            }
        }
    }

    private fun applyOfflineVoiceFallback(spokenMessage: String, unlocked: List<LumiGesture>) {
        val (emotion, preferredGesture) = classifyOfflineVoiceEmotion(spokenMessage)
        val gesture = resolveUnlockedVoiceGesture(
            requested = preferredGesture,
            emotion = emotion,
            unlocked = unlocked
        )

        // Non-verbal terrarium mode: glow emotion tint briefly without displaying text captions
        voiceEmotionFadeJob?.cancel()
        _activeVoiceEmotion.value = emotion
        onVoiceEmotionResolved(emotion)
        _gestureEvent.value = GestureTriggerEvent(gesture = gesture, emotion = emotion)
        voiceEmotionFadeJob = scope.launch {
            delay(VOICE_WHISPER_DURATION_MS)
            _activeVoiceEmotion.value = null
        }
    }

    companion object {
        private const val TAG = "VoiceGestureCoord"
        private const val VOICE_CARE_SYNC_COOLDOWN_MS = 2_500L
        private const val VOICE_WHISPER_DURATION_MS = 6_800L
    }
}

internal fun resolveUnlockedVoiceGesture(
    requested: LumiGesture?,
    emotion: VoiceEmotion?,
    unlocked: List<LumiGesture>
): LumiGesture {
    if (requested != null && requested in unlocked) return requested
    val preferences = when (emotion) {
        VoiceEmotion.WARM_AFFECTION -> listOf(
            LumiGesture.SHY_SNUGGLE,
            LumiGesture.NOD_YES,
            LumiGesture.CURIOUS_LEAN
        )
        VoiceEmotion.CHEERFUL_PLAY -> listOf(
            LumiGesture.TWIRL_DANCE,
            LumiGesture.STAR_HOP,
            LumiGesture.CHEER_BOUNCE,
            LumiGesture.CURIOUS_LEAN
        )
        VoiceEmotion.CURIOUS_WONDER -> listOf(
            LumiGesture.CURIOUS_LEAN,
            LumiGesture.NOD_YES
        )
        VoiceEmotion.GENTLE_COMFORT, VoiceEmotion.SLEEPY_SOOTHE -> listOf(
            LumiGesture.COMFORT_GLOW,
            LumiGesture.SHY_SNUGGLE,
            LumiGesture.NOD_YES,
            LumiGesture.CURIOUS_LEAN
        )
        VoiceEmotion.SURPRISED_DELIGHT -> listOf(
            LumiGesture.STAR_HOP,
            LumiGesture.CHEER_BOUNCE,
            LumiGesture.CURIOUS_LEAN
        )
        VoiceEmotion.ENCOURAGE_CHEER -> listOf(
            LumiGesture.CHEER_BOUNCE,
            LumiGesture.STAR_HOP,
            LumiGesture.NOD_YES,
            LumiGesture.CURIOUS_LEAN
        )
        null -> listOf(
            LumiGesture.NOD_YES,
            LumiGesture.CURIOUS_LEAN
        )
    }
    return preferences.firstOrNull { it in unlocked }
        ?: unlocked.firstOrNull()
        ?: LumiGesture.CURIOUS_LEAN
}

internal fun classifyOfflineVoiceEmotion(spokenMessage: String): Pair<VoiceEmotion, LumiGesture> {
    val text = spokenMessage.lowercase()
    return when {
        listOf("がんば", "頑張", "勉強", "応援", "よし", "やるか", "いってき", "行ってき", "ファイト", "つかれた", "疲れた", "tired").any { it in text } ->
            VoiceEmotion.ENCOURAGE_CHEER to LumiGesture.CHEER_BOUNCE
        listOf("しんど", "つら", "大変", "悲し", "かなし", "sad").any { it in text } ->
            VoiceEmotion.GENTLE_COMFORT to LumiGesture.COMFORT_GLOW
        listOf("おやすみ", "ねむ", "眠", "寝る", "ねる", "good night", "sleepy").any { it in text } ->
            VoiceEmotion.SLEEPY_SOOTHE to LumiGesture.COMFORT_GLOW
        listOf("すごい", "yay").any { it in text } ->
            VoiceEmotion.SURPRISED_DELIGHT to LumiGesture.STAR_HOP
        listOf("かわい", "好き", "すき", "ありがと", "いい子", "えらい", "ただいま", "おはよう", "hello", "love", "thank").any { it in text } ->
            VoiceEmotion.WARM_AFFECTION to LumiGesture.SHY_SNUGGLE
        listOf("あそぼ", "遊ぼ", "たのし", "楽し", "わーい", "やった", "fun").any { it in text } ->
            VoiceEmotion.CHEERFUL_PLAY to LumiGesture.TWIRL_DANCE
        listOf("?", "？", "なに", "何", "どう", "なんで").any { it in text } ->
            VoiceEmotion.CURIOUS_WONDER to LumiGesture.CURIOUS_LEAN
        else ->
            VoiceEmotion.WARM_AFFECTION to LumiGesture.NOD_YES
    }
}
