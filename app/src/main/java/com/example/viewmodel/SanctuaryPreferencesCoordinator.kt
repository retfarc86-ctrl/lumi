package com.example.viewmodel

import android.content.Context
import androidx.compose.ui.graphics.toArgb
import com.example.ambient.LumiQuickSettingsTileService
import com.example.data.AmbientSnapshot
import com.example.data.AmbientSnapshotCache
import com.example.data.CompanionProfile
import com.example.data.FavoriteNookProfile
import com.example.data.GroundKeepsakeDrop
import com.example.data.InnerLifeRuntimeState
import com.example.data.LivingTintProfile
import com.example.data.LocalPreferencesStore
import com.example.data.RealWeatherCache
import com.example.data.RhythmExposureProfile
import com.example.data.SanctuaryMode
import com.example.data.TactileHabitKind
import com.example.data.TimeOfDayPhase
import com.example.data.TimeOfDayPreference
import com.example.data.WeatherAmbience
import com.example.data.WeatherAmbiencePreference
import com.example.data.computeLivingTint
import com.example.sensory.LiveWeatherSnapshot
import com.example.sensory.RealWorldWeatherFetcher
import java.util.Calendar
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Manages local sensory/privacy preferences, real-world weather caching & refresh,
 * tactile nook learning, startup absence measurement, and ambient snapshot synchronization
 * for live wallpaper, quiet peek overlay, and Quick Settings tile.
 */
internal class SanctuaryPreferencesCoordinator(
    private val appContext: Context,
    private val localPrefs: LocalPreferencesStore,
    private val scope: CoroutineScope
) {
    private var weatherFetchJob: Job? = null
    private var lastNookRecordMillis: Long = 0L
    private var hasSyncedProfileAbsence: Boolean = false

    private val _startupAbsenceMinutes = MutableStateFlow(computeInitialAbsenceMinutes())
    val startupAbsenceMinutes: StateFlow<Long> = _startupAbsenceMinutes.asStateFlow()

    val soundEnabled: StateFlow<Boolean> = localPrefs.soundEnabled.stateIn(
        scope = scope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = true
    )

    val soundVolume: StateFlow<Float> = localPrefs.soundVolume.stateIn(
        scope = scope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = LocalPreferencesStore.DEFAULT_SOUND_VOLUME
    )

    val ambientSoundEnabled: StateFlow<Boolean> = localPrefs.ambientSoundEnabled.stateIn(
        scope = scope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = true
    )

    val hapticsEnabled: StateFlow<Boolean> = localPrefs.hapticsEnabled.stateIn(
        scope = scope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = true
    )

    val notificationPeekEnabled: StateFlow<Boolean> = localPrefs.notificationPeekEnabled.stateIn(
        scope = scope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = true
    )

    val allowedPeekPackages: StateFlow<Set<String>> = localPrefs.allowedPeekPackages.stateIn(
        scope = scope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptySet()
    )

    val weatherPreference: StateFlow<WeatherAmbiencePreference> = localPrefs.weatherPreference.stateIn(
        scope = scope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = WeatherAmbiencePreference.AUTO
    )

    val realWeatherEnabled: StateFlow<Boolean> = localPrefs.realWeatherEnabled.stateIn(
        scope = scope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = RealWeatherCache.isEnabled(appContext)
    )

    private val _liveWeather = MutableStateFlow<LiveWeatherSnapshot?>(
        RealWeatherCache.readFreshSnapshot(appContext)
    )
    val liveWeather: StateFlow<LiveWeatherSnapshot?> = _liveWeather.asStateFlow()

    val favoriteNook: StateFlow<FavoriteNookProfile> = localPrefs.favoriteNook.stateIn(
        scope = scope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = FavoriteNookProfile()
    )

    val rhythmExposure: StateFlow<RhythmExposureProfile> = localPrefs.rhythmExposure.stateIn(
        scope = scope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = RhythmExposureProfile()
    )

    val groundKeepsake: StateFlow<GroundKeepsakeDrop?> = localPrefs.pendingGroundDrop.stateIn(
        scope = scope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = null
    )

    fun startSessionObservations() {
        scope.launch {
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            localPrefs.recordSessionExposure(TimeOfDayPhase.fromHour(hour))
        }
        scope.launch {
            localPrefs.realWeatherEnabled.collect { enabled ->
                if (!enabled) {
                    _liveWeather.value = null
                } else {
                    refreshRealWeatherIfNeeded(force = false)
                }
            }
        }
    }

    fun updateStartupAbsenceFromProfileOnce(profile: CompanionProfile) {
        if (hasSyncedProfileAbsence) return
        hasSyncedProfileAbsence = true
        val now = System.currentTimeMillis()
        val lastMs = profile.lastInteractionAt?.toDate()?.time ?: now
        val profileAwayMinutes = ((now - lastMs).coerceAtLeast(0L)) / 60_000L
        _startupAbsenceMinutes.value = maxOf(_startupAbsenceMinutes.value, profileAwayMinutes)
    }

    fun onSessionBackgrounded() {
        AmbientSnapshotCache.writeLastExitMillis(appContext, System.currentTimeMillis())
    }

    fun toggleSound() {
        val next = !soundEnabled.value
        scope.launch { localPrefs.setSoundEnabled(next) }
    }

    fun setSoundVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        scope.launch { localPrefs.setSoundVolume(clamped) }
    }

    fun toggleAmbientSound() {
        val next = !ambientSoundEnabled.value
        scope.launch { localPrefs.setAmbientSoundEnabled(next) }
    }

    fun toggleHaptics() {
        val next = !hapticsEnabled.value
        scope.launch { localPrefs.setHapticsEnabled(next) }
    }

    fun toggleNotificationPeek() {
        val next = !notificationPeekEnabled.value
        scope.launch { localPrefs.setNotificationPeekEnabled(next) }
    }

    fun toggleAllowedPeekPackage(packageName: String) {
        if (packageName.isBlank()) return
        val current = allowedPeekPackages.value
        val next = if (packageName in current) current - packageName else current + packageName
        scope.launch { localPrefs.setAllowedPeekPackages(next) }
    }

    fun setRealWeatherEnabled(enabled: Boolean) {
        scope.launch {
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
            _liveWeather.value = null
            if (RealWeatherCache.isEnabled(appContext)) {
                scope.launch { localPrefs.setRealWeatherEnabled(false) }
            }
            return
        }
        if (!force && cached != null && !cached.needsRefresh(nowMs)) return
        if (weatherFetchJob?.isActive == true) return

        weatherFetchJob = scope.launch {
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
        scope.launch {
            localPrefs.recordFavoriteNookSample(normX = normX, normY = normY, kind = kind)
        }
    }

    fun currentTimePhase(): TimeOfDayPhase {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return TimeOfDayPhase.fromHour(hour)
    }

    fun realWorldVisitPhase(): String = currentTimePhase().name

    fun currentWeatherAmbience(pref: WeatherAmbiencePreference = weatherPreference.value): WeatherAmbience {
        val live = _liveWeather.value
        if (realWeatherEnabled.value && live != null && live.isFresh()) {
            return live.condition.toWeatherAmbience()
        }
        val month = Calendar.getInstance().get(Calendar.MONTH)
        return pref.resolve(month)
    }

    fun currentWeatherLabel(): String {
        val live = _liveWeather.value?.takeIf { it.isFresh() }
        return live?.condition?.name ?: currentWeatherAmbience().name
    }

    fun syncAmbientSnapshot(
        profile: CompanionProfile,
        innerLife: InnerLifeRuntimeState,
        currentTint: LivingTintProfile?,
        tintOverride: LivingTintProfile? = null
    ) {
        val mood = profile.deriveMood(SanctuaryMode.HOME)
        val tint = tintOverride ?: currentTint ?: computeLivingTint(profile, rhythmExposure.value)
        localPrefs.saveAmbientSnapshot(
            AmbientSnapshot(
                name = profile.name,
                auraColor = profile.resolvedAura(),
                equippedCharm = profile.resolvedCharm(),
                mood = mood,
                timePreference = TimeOfDayPreference.AUTO,
                weatherPreference = WeatherAmbiencePreference.AUTO,
                growthStage = profile.growthStage(),
                personality = profile.personalityArchetype(),
                dyedBodyCoreArgb = tint.bodyCore.toArgb(),
                dyedBodyEdgeArgb = tint.bodyEdge.toArgb(),
                dyedHaloGlowArgb = tint.haloGlow.toArgb(),
                dyedCheekBlushArgb = tint.cheekBlush.toArgb(),
                socialPosture = innerLife.mood.posture,
                activeQuirks = innerLife.quirks.activeQuirks
            )
        )
        LumiQuickSettingsTileService.requestUpdate(appContext)
    }

    private fun computeInitialAbsenceMinutes(): Long {
        val lastExit = AmbientSnapshotCache.readLastExitMillis(appContext)
        if (lastExit <= 0L) return 0L
        return ((System.currentTimeMillis() - lastExit).coerceAtLeast(0L)) / 60_000L
    }

    companion object {
        internal const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
