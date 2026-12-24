package com.example.ui.creature

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.data.AuraColor
import com.example.data.BreathingGuideUiState
import com.example.data.CompanionMood
import com.example.data.CompanionRhythmTab
import com.example.data.FavoriteNookProfile
import com.example.data.FocusTimerUiState
import com.example.data.GestureTriggerEvent
import com.example.data.GroundKeepsakeDrop
import com.example.data.GrowthStage
import com.example.data.IncenseOfLightState
import com.example.data.InitiativeBidKind
import com.example.data.InkDissolvePulse
import com.example.data.InnerLifeRuntimeState
import com.example.data.LightCharm
import com.example.data.LivingHabitProfile
import com.example.data.LivingTintProfile
import com.example.data.LumiMindUiState
import com.example.data.PersonalityArchetype
import com.example.data.PlayToy
import com.example.data.QuirkKind
import com.example.data.SanctuaryMode
import com.example.data.TactileHabitKind
import com.example.data.TimeOfDayPhase
import com.example.data.TreatItem
import com.example.data.VoiceEmotion
import com.example.data.WeatherAmbience
import com.example.sensory.DeviceSensorState
import com.example.sensory.LiveWeatherSnapshot
import com.example.sensory.LunarPhaseInfo
import com.example.sensory.computeLunarPhase
import com.example.viewmodel.IncenseEffectEvent
import com.example.viewmodel.PendingTreatEvent

internal enum class AutonomousBehavior {
    NONE,
    CURIOUS_PEEK,
    STRETCH,
    HAPPY_SPIN,
    DOZING,
    SOFT_NOD,
    PLAYFUL_WINK,
    DROWSY_BOB,
    MELT,
    YAWN,
    SHIVER_SHAKE,
    COZY_ROLL
}

/**
 * Visual identity & creature traits for [LivingCreatureCanvas].
 */
@Immutable
data class LumiTerrariumAppearance(
    val auraColor: AuraColor,
    val mood: CompanionMood,
    val growthStage: GrowthStage = GrowthStage.SPROUT,
    val personality: PersonalityArchetype = PersonalityArchetype.SPROUTING,
    val equippedCharm: LightCharm = LightCharm.NONE,
    val livingTint: LivingTintProfile? = null,
    val favoriteTreat: TreatItem? = null,
    val affectionTrait: Long = 20L,
    val curiosityTrait: Long = 20L,
    val calmTrait: Long = 20L
)

/**
 * Circadian sky, weather, room sensors, lamp/incense, and rhythm environment state.
 */
@Immutable
data class LumiTerrariumEnvironment(
    val timePhase: TimeOfDayPhase,
    val isNapping: Boolean = false,
    val weatherAmbience: WeatherAmbience = WeatherAmbience.CLEAR,
    val liveWeather: LiveWeatherSnapshot? = null,
    val lunarPhase: LunarPhaseInfo = computeLunarPhase(),
    val deviceState: DeviceSensorState = DeviceSensorState(),
    val lampActive: Boolean = false,
    val incenseState: IncenseOfLightState = IncenseOfLightState(),
    val isDeskMode: Boolean = false,
    val rhythmTab: CompanionRhythmTab = CompanionRhythmTab.CLOCK,
    val focusTimerState: FocusTimerUiState = FocusTimerUiState(),
    val breathingState: BreathingGuideUiState = BreathingGuideUiState(),
    val startupAbsenceMinutes: Long = 0L,
    val fullness: Int = 80
)

/**
 * Interactive session events, voice listening, keepsakes, and inner-life runtime state.
 */
@Immutable
data class LumiTerrariumSession(
    val activeMode: SanctuaryMode = SanctuaryMode.HOME,
    val selectedToy: PlayToy = PlayToy.LIGHT_BALL,
    val pendingTreat: PendingTreatEvent? = null,
    val mindState: LumiMindUiState = LumiMindUiState.Idle,
    val reunionEventId: Long = 0L,
    val reunionIsLong: Boolean = false,
    val isListeningVoice: Boolean = false,
    val voiceLevel: Float = 0f,
    val voiceMissedEventId: Long = 0L,
    val gestureEvent: GestureTriggerEvent? = null,
    val activeVoiceEmotion: VoiceEmotion? = null,
    val evolutionCelebrationStage: GrowthStage? = null,
    val inkDissolvePulse: InkDissolvePulse? = null,
    val groundKeepsake: GroundKeepsakeDrop? = null,
    val incenseEffectEvent: IncenseEffectEvent? = null,
    val livingHabits: LivingHabitProfile = LivingHabitProfile(),
    val favoriteNook: FavoriteNookProfile = FavoriteNookProfile(),
    val innerLifeState: InnerLifeRuntimeState = InnerLifeRuntimeState()
)

/**
 * Grouped event callbacks for [LivingCreatureCanvas].
 */
@Immutable
class LumiTerrariumCallbacks(
    val onPetCompleted: (Boolean) -> Unit = {},
    val onWakeFromNap: () -> Unit = {},
    val onTreatConsumed: (TreatItem) -> Unit = {},
    val onPlayAction: (PlayToy) -> Unit = {},
    val onThoughtBubbleTapped: () -> Unit = {},
    val onDoubleTapGesture: () -> Unit = {},
    val onCanvasInteracted: () -> Unit = {},
    val onCancelVoiceListen: () -> Unit = {},
    val onCollectKeepsake: (GroundKeepsakeDrop) -> Unit = {},
    val onIgniteIncense: () -> Unit = {},
    val onExtinguishIncense: () -> Unit = {},
    val onSwapIncenseKeepsake: () -> Unit = {},
    val onRecordTactileNook: (Float, Float, TactileHabitKind) -> Unit = { _, _, _ -> },
    val onNotifyUserTouchPulse: () -> Unit = {},
    val onNotifyGlassKnock: () -> Unit = {},
    val onInitiativeBidTriggered: (InitiativeBidKind) -> Unit = {},
    val onInitiativeBidResolved: (InitiativeBidKind, Boolean) -> Unit = { _, _ -> },
    val onAmbientQuirkSignal: (QuirkKind, Float) -> Unit = { _, _ -> },
    val onConsumeMemoryEcho: () -> Unit = {},
    val onWakeDisturbed: (Boolean) -> Unit = {}
)

/**
 * Precomputed pixel thresholds derived from [Density] to avoid per-frame dp conversions.
 */
internal data class LumiTerrariumThresholds(
    val density: Float,
    val holdChargeSlopPx: Float,
    val bodyTapSlopPx: Float,
    val keepsakeHitRadiusPx: Float,
    val bubbleHitRadiusPx: Float,
    val incenseIgniteHitRadiusPx: Float,
    val incenseExtinguishHitRadiusPx: Float,
    val incenseKeepsakeHitRadiusPx: Float,
    val incenseHoldSlopPx: Float,
    val keepsakeFloorOffsetPx: Float,
    val keepsakeTapSlopPx: Float,
    val dotTargetInsetPx: Float,
    val bottomRightKnockExcludePx: Float,
    val doubleKnockDistSlopPx: Float
) {
    companion object {
        fun from(density: Density): LumiTerrariumThresholds = with(density) {
            LumiTerrariumThresholds(
                density = this.density,
                holdChargeSlopPx = 24.dp.toPx(),
                bodyTapSlopPx = 14.dp.toPx(),
                keepsakeHitRadiusPx = 48.dp.toPx(),
                bubbleHitRadiusPx = 46.dp.toPx(),
                incenseIgniteHitRadiusPx = 56.dp.toPx(),
                incenseExtinguishHitRadiusPx = 52.dp.toPx(),
                incenseKeepsakeHitRadiusPx = 44.dp.toPx(),
                incenseHoldSlopPx = 28.dp.toPx(),
                keepsakeFloorOffsetPx = 14.dp.toPx(),
                keepsakeTapSlopPx = 36.dp.toPx(),
                dotTargetInsetPx = 38.dp.toPx(),
                bottomRightKnockExcludePx = 92.dp.toPx(),
                doubleKnockDistSlopPx = 64.dp.toPx()
            )
        }
    }
}
