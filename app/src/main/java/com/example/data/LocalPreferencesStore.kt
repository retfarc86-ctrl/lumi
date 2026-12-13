package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.lumiSensoryDataStore by preferencesDataStore(name = "lumi_sensory_prefs")

data class DailyRhythmStats(
    val todayFocusMinutes: Int = 0,
    val todayFocusSessions: Int = 0,
    val todayBreathingSessions: Int = 0
)

data class KeepsakePacingState(
    val dayKey: String = "",
    val dropsToday: Int = 0,
    val lastDropMillis: Long = 0L,
    val hasEverDropped: Boolean = false
)

data class AmbientSnapshot(
    val name: String = CompanionRepository.DEFAULT_COMPANION_NAME,
    val auraColor: AuraColor = AuraColor.MOONBEAM,
    val equippedCharm: LightCharm = LightCharm.NONE,
    val mood: CompanionMood = CompanionMood.CALM,
    val timePreference: TimeOfDayPreference = TimeOfDayPreference.AUTO,
    val weatherPreference: WeatherAmbiencePreference = WeatherAmbiencePreference.AUTO,
    val growthStage: GrowthStage = GrowthStage.SPROUT,
    val personality: PersonalityArchetype = PersonalityArchetype.SPROUTING,
    val dyedBodyCoreArgb: Int? = null,
    val dyedBodyEdgeArgb: Int? = null,
    val dyedHaloGlowArgb: Int? = null,
    val dyedCheekBlushArgb: Int? = null
)

class LocalPreferencesStore(context: Context) {
    private val appContext = context.applicationContext

    fun currentDateKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    val soundEnabled: Flow<Boolean> = appContext.lumiSensoryDataStore.data.map { prefs ->
        prefs[KEY_SOUND_ENABLED] ?: true
    }

    val hapticsEnabled: Flow<Boolean> = appContext.lumiSensoryDataStore.data.map { prefs ->
        prefs[KEY_HAPTICS_ENABLED] ?: true
    }

    val notificationPeekEnabled: Flow<Boolean> = appContext.lumiSensoryDataStore.data.map { prefs ->
        prefs[KEY_PEEK_NOTIFICATION_ENABLED] ?: true
    }

    val allowedPeekPackages: Flow<Set<String>> = appContext.lumiSensoryDataStore.data.map { prefs ->
        prefs[KEY_PEEK_ALLOWED_PACKAGES] ?: emptySet()
    }

    val lastCelebratedStage: Flow<Int> = appContext.lumiSensoryDataStore.data.map { prefs ->
        prefs[KEY_LAST_CELEBRATED_STAGE] ?: GrowthStage.SPROUT.stageNumber
    }

    val weatherPreference: Flow<WeatherAmbiencePreference> = appContext.lumiSensoryDataStore.data.map { prefs ->
        WeatherAmbiencePreference.fromRaw(prefs[KEY_WEATHER_PREF] ?: WeatherAmbiencePreference.AUTO.name)
    }

    val dailyRhythmStats: Flow<DailyRhythmStats> = appContext.lumiSensoryDataStore.data.map { prefs ->
        val today = currentDateKey()
        if (prefs[KEY_RHYTHM_DATE] == today) {
            DailyRhythmStats(
                todayFocusMinutes = prefs[KEY_TODAY_FOCUS_MINUTES] ?: 0,
                todayFocusSessions = prefs[KEY_TODAY_FOCUS_SESSIONS] ?: 0,
                todayBreathingSessions = prefs[KEY_TODAY_BREATHE_SESSIONS] ?: 0
            )
        } else {
            DailyRhythmStats()
        }
    }

    val rhythmExposure: Flow<RhythmExposureProfile> = appContext.lumiSensoryDataStore.data.map { prefs ->
        RhythmExposureProfile(
            morningWeight = prefs[KEY_EMA_MORNING] ?: 0.25f,
            dayWeight = prefs[KEY_EMA_DAY] ?: 0.25f,
            duskWeight = prefs[KEY_EMA_DUSK] ?: 0.25f,
            nightWeight = prefs[KEY_EMA_NIGHT] ?: 0.25f,
            lampMinutes = prefs[KEY_LAMP_MINUTES_TOTAL] ?: 0f,
            sessionCount = prefs[KEY_RHYTHM_SESSION_COUNT] ?: 0
        )
    }

    val pendingGroundDrop: Flow<GroundKeepsakeDrop?> = appContext.lumiSensoryDataStore.data.map { prefs ->
        val kindRaw = prefs[KEY_GROUND_DROP_KIND] ?: return@map null
        val seed = prefs[KEY_GROUND_DROP_SEED] ?: return@map null
        val pitch = prefs[KEY_GROUND_DROP_PITCH] ?: 0L
        val normX = (prefs[KEY_GROUND_DROP_NORM_X] ?: 0.22f).coerceIn(0.14f, 0.34f)
        val droppedAt = prefs[KEY_GROUND_DROP_MILLIS] ?: System.currentTimeMillis()
        GroundKeepsakeDrop(
            kind = KeepsakeKind.fromRaw(kindRaw),
            seed = seed.coerceIn(0L, 999_999L),
            tonePitchIndex = pitch.coerceIn(0L, 7L),
            normX = normX,
            droppedAtMillis = droppedAt
        )
    }

    suspend fun readKeepsakePacing(): KeepsakePacingState {
        val prefs = appContext.lumiSensoryDataStore.data.first()
        val today = currentDateKey()
        val storedDay = prefs[KEY_KEEPSAKE_DAY_KEY].orEmpty()
        return KeepsakePacingState(
            dayKey = today,
            dropsToday = if (storedDay == today) prefs[KEY_KEEPSAKE_DROPS_TODAY] ?: 0 else 0,
            lastDropMillis = prefs[KEY_KEEPSAKE_LAST_DROP_MILLIS] ?: 0L,
            hasEverDropped = prefs[KEY_KEEPSAKE_HAS_DROPPED] ?: false
        )
    }

    suspend fun readLastAutoCharmChangeMillis(): Long {
        val prefs = appContext.lumiSensoryDataStore.data.first()
        return prefs[KEY_LAST_AUTO_CHARM_CHANGE_MILLIS] ?: 0L
    }

    suspend fun recordAutoCharmChangeMillis(epochMillis: Long = System.currentTimeMillis()) {
        appContext.lumiSensoryDataStore.edit { prefs ->
            prefs[KEY_LAST_AUTO_CHARM_CHANGE_MILLIS] = epochMillis
        }
    }

    suspend fun savePendingGroundDrop(drop: GroundKeepsakeDrop?) {
        appContext.lumiSensoryDataStore.edit { prefs ->
            if (drop == null) {
                prefs.remove(KEY_GROUND_DROP_KIND)
                prefs.remove(KEY_GROUND_DROP_SEED)
                prefs.remove(KEY_GROUND_DROP_PITCH)
                prefs.remove(KEY_GROUND_DROP_NORM_X)
                prefs.remove(KEY_GROUND_DROP_MILLIS)
            } else {
                prefs[KEY_GROUND_DROP_KIND] = drop.kind.name
                prefs[KEY_GROUND_DROP_SEED] = drop.seed.coerceIn(0L, 999_999L)
                prefs[KEY_GROUND_DROP_PITCH] = drop.tonePitchIndex.coerceIn(0L, 7L)
                prefs[KEY_GROUND_DROP_NORM_X] = drop.normX.coerceIn(0.14f, 0.34f)
                prefs[KEY_GROUND_DROP_MILLIS] = drop.droppedAtMillis
            }
        }
    }

    suspend fun recordKeepsakeDropped(drop: GroundKeepsakeDrop) {
        val today = currentDateKey()
        appContext.lumiSensoryDataStore.edit { prefs ->
            val sameDay = prefs[KEY_KEEPSAKE_DAY_KEY] == today
            prefs[KEY_KEEPSAKE_DAY_KEY] = today
            prefs[KEY_KEEPSAKE_DROPS_TODAY] = (if (sameDay) prefs[KEY_KEEPSAKE_DROPS_TODAY] ?: 0 else 0) + 1
            prefs[KEY_KEEPSAKE_LAST_DROP_MILLIS] = drop.droppedAtMillis
            prefs[KEY_KEEPSAKE_HAS_DROPPED] = true
            prefs[KEY_GROUND_DROP_KIND] = drop.kind.name
            prefs[KEY_GROUND_DROP_SEED] = drop.seed.coerceIn(0L, 999_999L)
            prefs[KEY_GROUND_DROP_PITCH] = drop.tonePitchIndex.coerceIn(0L, 7L)
            prefs[KEY_GROUND_DROP_NORM_X] = drop.normX.coerceIn(0.14f, 0.34f)
            prefs[KEY_GROUND_DROP_MILLIS] = drop.droppedAtMillis
        }
    }

    suspend fun recordSessionExposure(phase: TimeOfDayPhase) {
        appContext.lumiSensoryDataStore.edit { prefs ->
            val alpha = 0.14f
            val m0 = prefs[KEY_EMA_MORNING] ?: 0.25f
            val d0 = prefs[KEY_EMA_DAY] ?: 0.25f
            val du0 = prefs[KEY_EMA_DUSK] ?: 0.25f
            val n0 = prefs[KEY_EMA_NIGHT] ?: 0.25f

            val m1 = m0 * (1f - alpha) + if (phase == TimeOfDayPhase.MORNING) alpha else 0f
            val d1 = d0 * (1f - alpha) + if (phase == TimeOfDayPhase.DAY) alpha else 0f
            val du1 = du0 * (1f - alpha) + if (phase == TimeOfDayPhase.DUSK) alpha else 0f
            val n1 = n0 * (1f - alpha) + if (phase == TimeOfDayPhase.NIGHT) alpha else 0f
            val sum = (m1 + d1 + du1 + n1).coerceAtLeast(0.001f)

            prefs[KEY_EMA_MORNING] = m1 / sum
            prefs[KEY_EMA_DAY] = d1 / sum
            prefs[KEY_EMA_DUSK] = du1 / sum
            prefs[KEY_EMA_NIGHT] = n1 / sum
            prefs[KEY_RHYTHM_SESSION_COUNT] = ((prefs[KEY_RHYTHM_SESSION_COUNT] ?: 0) + 1).coerceAtMost(10_000)
        }
    }

    suspend fun recordLampMinutes(deltaMinutes: Float) {
        if (deltaMinutes <= 0f) return
        appContext.lumiSensoryDataStore.edit { prefs ->
            val current = prefs[KEY_LAMP_MINUTES_TOTAL] ?: 0f
            prefs[KEY_LAMP_MINUTES_TOTAL] = (current + deltaMinutes).coerceAtMost(100_000f)
        }
    }

    suspend fun setSoundEnabled(enabled: Boolean) {
        appContext.lumiSensoryDataStore.edit { prefs ->
            prefs[KEY_SOUND_ENABLED] = enabled
        }
    }

    suspend fun setHapticsEnabled(enabled: Boolean) {
        appContext.lumiSensoryDataStore.edit { prefs ->
            prefs[KEY_HAPTICS_ENABLED] = enabled
        }
        PeekPreferencesCache.writeHapticsEnabled(appContext, enabled)
    }

    suspend fun setNotificationPeekEnabled(enabled: Boolean) {
        appContext.lumiSensoryDataStore.edit { prefs ->
            prefs[KEY_PEEK_NOTIFICATION_ENABLED] = enabled
        }
        PeekPreferencesCache.writeNotificationPeekEnabled(appContext, enabled)
    }

    suspend fun setAllowedPeekPackages(packages: Set<String>) {
        appContext.lumiSensoryDataStore.edit { prefs ->
            prefs[KEY_PEEK_ALLOWED_PACKAGES] = packages
        }
        PeekPreferencesCache.writeAllowedPackages(appContext, packages)
    }

    suspend fun setLastCelebratedStage(stageNumber: Int) {
        appContext.lumiSensoryDataStore.edit { prefs ->
            prefs[KEY_LAST_CELEBRATED_STAGE] = stageNumber
        }
    }

    suspend fun setWeatherPreference(pref: WeatherAmbiencePreference) {
        appContext.lumiSensoryDataStore.edit { prefs ->
            prefs[KEY_WEATHER_PREF] = pref.name
        }
    }

    suspend fun recordFocusCompletion(minutes: Int) {
        val today = currentDateKey()
        appContext.lumiSensoryDataStore.edit { prefs ->
            val sameDay = prefs[KEY_RHYTHM_DATE] == today
            prefs[KEY_RHYTHM_DATE] = today
            prefs[KEY_TODAY_FOCUS_MINUTES] = (if (sameDay) prefs[KEY_TODAY_FOCUS_MINUTES] ?: 0 else 0) + minutes
            prefs[KEY_TODAY_FOCUS_SESSIONS] = (if (sameDay) prefs[KEY_TODAY_FOCUS_SESSIONS] ?: 0 else 0) + 1
            if (!sameDay) prefs[KEY_TODAY_BREATHE_SESSIONS] = 0
        }
    }

    suspend fun recordBreathingCompletion() {
        val today = currentDateKey()
        appContext.lumiSensoryDataStore.edit { prefs ->
            val sameDay = prefs[KEY_RHYTHM_DATE] == today
            prefs[KEY_RHYTHM_DATE] = today
            prefs[KEY_TODAY_BREATHE_SESSIONS] = (if (sameDay) prefs[KEY_TODAY_BREATHE_SESSIONS] ?: 0 else 0) + 1
            if (!sameDay) {
                prefs[KEY_TODAY_FOCUS_MINUTES] = 0
                prefs[KEY_TODAY_FOCUS_SESSIONS] = 0
            }
        }
    }

    fun saveAmbientSnapshot(snapshot: AmbientSnapshot) {
        AmbientSnapshotCache.write(appContext, snapshot)
    }

    companion object {
        private val KEY_SOUND_ENABLED = booleanPreferencesKey("sound_enabled")
        private val KEY_HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
        private val KEY_LAST_CELEBRATED_STAGE = intPreferencesKey("last_celebrated_stage")
        private val KEY_WEATHER_PREF = stringPreferencesKey("weather_pref")
        private val KEY_RHYTHM_DATE = stringPreferencesKey("rhythm_date_key")
        private val KEY_TODAY_FOCUS_MINUTES = intPreferencesKey("today_focus_minutes")
        private val KEY_TODAY_FOCUS_SESSIONS = intPreferencesKey("today_focus_sessions")
        private val KEY_TODAY_BREATHE_SESSIONS = intPreferencesKey("today_breathe_sessions")

        // Gradual living dyeing EMA keys
        private val KEY_EMA_MORNING = floatPreferencesKey("ema_morning_weight")
        private val KEY_EMA_DAY = floatPreferencesKey("ema_day_weight")
        private val KEY_EMA_DUSK = floatPreferencesKey("ema_dusk_weight")
        private val KEY_EMA_NIGHT = floatPreferencesKey("ema_night_weight")
        private val KEY_LAMP_MINUTES_TOTAL = floatPreferencesKey("lamp_minutes_total")
        private val KEY_RHYTHM_SESSION_COUNT = intPreferencesKey("rhythm_session_count")

        // Quiet keepsake drop pacing & pending floor drop keys
        private val KEY_KEEPSAKE_DAY_KEY = stringPreferencesKey("keepsake_day_key")
        private val KEY_KEEPSAKE_DROPS_TODAY = intPreferencesKey("keepsake_drops_today")
        private val KEY_KEEPSAKE_LAST_DROP_MILLIS = longPreferencesKey("keepsake_last_drop_millis")
        private val KEY_KEEPSAKE_HAS_DROPPED = booleanPreferencesKey("keepsake_has_dropped")
        private val KEY_GROUND_DROP_KIND = stringPreferencesKey("ground_drop_kind")
        private val KEY_GROUND_DROP_SEED = longPreferencesKey("ground_drop_seed")
        private val KEY_GROUND_DROP_PITCH = longPreferencesKey("ground_drop_pitch")
        private val KEY_GROUND_DROP_NORM_X = floatPreferencesKey("ground_drop_norm_x")
        private val KEY_GROUND_DROP_MILLIS = longPreferencesKey("ground_drop_millis")

        // Autonomous mood-based charm pacing
        private val KEY_LAST_AUTO_CHARM_CHANGE_MILLIS = longPreferencesKey("last_auto_charm_change_millis")

        // Out-of-app peek preferences (notification shade ON by default, allowed apps empty by default)
        private val KEY_PEEK_NOTIFICATION_ENABLED = booleanPreferencesKey("peek_notification_enabled")
        private val KEY_PEEK_ALLOWED_PACKAGES = stringSetPreferencesKey("peek_allowed_packages")
    }
}

/**
 * Lightweight synchronous snapshot cache used by TileService and WallpaperService
 * so Android system surfaces can render Lumi's latest appearance without blocking.
 */
object AmbientSnapshotCache {
    private const val PREFS_NAME = "lumi_ambient_snapshot"
    private const val KEY_NAME = "name"
    private const val KEY_AURA = "aura"
    private const val KEY_CHARM = "charm"
    private const val KEY_MOOD = "mood"
    private const val KEY_TIME_PREF = "time_pref"
    private const val KEY_WEATHER_PREF = "weather_pref"
    private const val KEY_GROWTH_STAGE = "growth_stage"
    private const val KEY_PERSONALITY = "personality"
    private const val KEY_LAST_EXIT_MILLIS = "last_exit_millis"
    private const val KEY_DYED_CORE_ARGB = "dyed_core_argb"
    private const val KEY_DYED_EDGE_ARGB = "dyed_edge_argb"
    private const val KEY_DYED_HALO_ARGB = "dyed_halo_argb"
    private const val KEY_DYED_CHEEK_ARGB = "dyed_cheek_argb"

    fun writeLastExitMillis(context: Context, epochMillis: Long = System.currentTimeMillis()) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_EXIT_MILLIS, epochMillis)
            .apply()
    }

    fun readLastExitMillis(context: Context): Long {
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_EXIT_MILLIS, 0L)
    }

    fun write(context: Context, snapshot: AmbientSnapshot) {
        val editor = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_NAME, snapshot.name)
            .putString(KEY_AURA, snapshot.auraColor.name)
            .putString(KEY_CHARM, snapshot.equippedCharm.name)
            .putString(KEY_MOOD, snapshot.mood.name)
            .putString(KEY_TIME_PREF, snapshot.timePreference.name)
            .putString(KEY_WEATHER_PREF, snapshot.weatherPreference.name)
            .putString(KEY_GROWTH_STAGE, snapshot.growthStage.name)
            .putString(KEY_PERSONALITY, snapshot.personality.name)
        if (snapshot.dyedBodyCoreArgb != null &&
            snapshot.dyedBodyEdgeArgb != null &&
            snapshot.dyedHaloGlowArgb != null &&
            snapshot.dyedCheekBlushArgb != null
        ) {
            editor.putInt(KEY_DYED_CORE_ARGB, snapshot.dyedBodyCoreArgb)
            editor.putInt(KEY_DYED_EDGE_ARGB, snapshot.dyedBodyEdgeArgb)
            editor.putInt(KEY_DYED_HALO_ARGB, snapshot.dyedHaloGlowArgb)
            editor.putInt(KEY_DYED_CHEEK_ARGB, snapshot.dyedCheekBlushArgb)
        } else {
            editor.remove(KEY_DYED_CORE_ARGB)
            editor.remove(KEY_DYED_EDGE_ARGB)
            editor.remove(KEY_DYED_HALO_ARGB)
            editor.remove(KEY_DYED_CHEEK_ARGB)
        }
        editor.apply()
    }

    fun read(context: Context): AmbientSnapshot {
        val prefs = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val name = prefs.getString(KEY_NAME, CompanionRepository.DEFAULT_COMPANION_NAME)
            ?.takeIf { it.isNotBlank() }
            ?: CompanionRepository.DEFAULT_COMPANION_NAME
        val aura = AuraColor.fromRaw(prefs.getString(KEY_AURA, AuraColor.MOONBEAM.name).orEmpty())
        val charm = LightCharm.fromRaw(prefs.getString(KEY_CHARM, LightCharm.NONE.name).orEmpty())
        val moodRaw = prefs.getString(KEY_MOOD, CompanionMood.CALM.name).orEmpty()
        val mood = CompanionMood.entries.firstOrNull { it.name == moodRaw } ?: CompanionMood.CALM
        val timePrefRaw = prefs.getString(KEY_TIME_PREF, TimeOfDayPreference.AUTO.name).orEmpty()
        val timePref = TimeOfDayPreference.entries.firstOrNull { it.name == timePrefRaw }
            ?: TimeOfDayPreference.AUTO
        val weatherPref = WeatherAmbiencePreference.fromRaw(
            prefs.getString(KEY_WEATHER_PREF, WeatherAmbiencePreference.AUTO.name).orEmpty()
        )
        val stage = GrowthStage.fromRaw(prefs.getString(KEY_GROWTH_STAGE, GrowthStage.SPROUT.name).orEmpty())
        val personality = PersonalityArchetype.fromRaw(
            prefs.getString(KEY_PERSONALITY, PersonalityArchetype.SPROUTING.name).orEmpty()
        )
        val hasDyed = prefs.contains(KEY_DYED_CORE_ARGB) &&
            prefs.contains(KEY_DYED_EDGE_ARGB) &&
            prefs.contains(KEY_DYED_HALO_ARGB) &&
            prefs.contains(KEY_DYED_CHEEK_ARGB)
        return AmbientSnapshot(
            name = name,
            auraColor = aura,
            equippedCharm = charm,
            mood = mood,
            timePreference = timePref,
            weatherPreference = weatherPref,
            growthStage = stage,
            personality = personality,
            dyedBodyCoreArgb = if (hasDyed) prefs.getInt(KEY_DYED_CORE_ARGB, 0) else null,
            dyedBodyEdgeArgb = if (hasDyed) prefs.getInt(KEY_DYED_EDGE_ARGB, 0) else null,
            dyedHaloGlowArgb = if (hasDyed) prefs.getInt(KEY_DYED_HALO_ARGB, 0) else null,
            dyedCheekBlushArgb = if (hasDyed) prefs.getInt(KEY_DYED_CHEEK_ARGB, 0) else null
        )
    }
}

/**
 * Synchronous lightweight cache for out-of-app AccessibilityService peek preferences,
 * rate-limiting cooldowns, and daily caps (zero DataStore blocking in event callbacks).
 */
object PeekPreferencesCache {
    private const val PREFS_NAME = "lumi_peek_prefs"
    private const val KEY_NOTIFICATION_PEEK_ENABLED = "notification_peek_enabled"
    private const val KEY_ALLOWED_PACKAGES = "allowed_packages"
    private const val KEY_HAPTICS_ENABLED = "haptics_enabled"
    private const val KEY_LAST_APP_PEEK_MS = "last_app_peek_ms"
    private const val KEY_APP_PEEK_COOLDOWN_MS = "app_peek_cooldown_ms"
    private const val KEY_SHADE_PEEK_DATE = "shade_peek_date"
    private const val KEY_SHADE_PEEKS_TODAY = "shade_peeks_today"
    private const val KEY_LAST_SHADE_PEEK_MS = "last_shade_peek_ms"

    private const val DEFAULT_APP_COOLDOWN_MS = 25L * 60L * 1000L // 25 min default within 20-40 min band

    fun isNotificationPeekEnabled(context: Context): Boolean =
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_NOTIFICATION_PEEK_ENABLED, true)

    fun writeNotificationPeekEnabled(context: Context, enabled: Boolean) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_NOTIFICATION_PEEK_ENABLED, enabled)
            .apply()
    }

    fun isHapticsEnabled(context: Context): Boolean =
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_HAPTICS_ENABLED, true)

    fun writeHapticsEnabled(context: Context, enabled: Boolean) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_HAPTICS_ENABLED, enabled)
            .apply()
    }

    fun readAllowedPackages(context: Context): Set<String> =
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getStringSet(KEY_ALLOWED_PACKAGES, emptySet())
            ?.toSet()
            ?: emptySet()

    fun writeAllowedPackages(context: Context, packages: Set<String>) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(KEY_ALLOWED_PACKAGES, packages.toSet())
            .apply()
    }

    fun canTriggerAppPeek(context: Context, nowMs: Long = System.currentTimeMillis()): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val lastMs = prefs.getLong(KEY_LAST_APP_PEEK_MS, 0L)
        if (lastMs <= 0L) return true
        val cooldown = prefs.getLong(KEY_APP_PEEK_COOLDOWN_MS, DEFAULT_APP_COOLDOWN_MS)
            .coerceIn(20L * 60L * 1000L, 40L * 60L * 1000L)
        return (nowMs - lastMs) >= cooldown
    }

    fun recordAppPeekTriggered(
        context: Context,
        nextCooldownMs: Long,
        nowMs: Long = System.currentTimeMillis()
    ) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_APP_PEEK_MS, nowMs)
            .putLong(KEY_APP_PEEK_COOLDOWN_MS, nextCooldownMs.coerceIn(20L * 60L * 1000L, 40L * 60L * 1000L))
            .apply()
    }

    fun canTriggerShadePeekToday(
        context: Context,
        maxPerDay: Int = 2,
        minGapMs: Long = 35L * 60L * 1000L,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMs))
        val storedDay = prefs.getString(KEY_SHADE_PEEK_DATE, "")
        val countToday = if (storedDay == today) prefs.getInt(KEY_SHADE_PEEKS_TODAY, 0) else 0
        if (countToday >= maxPerDay) return false
        val lastMs = prefs.getLong(KEY_LAST_SHADE_PEEK_MS, 0L)
        if (lastMs > 0L && (nowMs - lastMs) < minGapMs) return false
        return true
    }

    fun recordShadePeekTriggered(context: Context, nowMs: Long = System.currentTimeMillis()) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMs))
        val sameDay = prefs.getString(KEY_SHADE_PEEK_DATE, "") == today
        val nextCount = (if (sameDay) prefs.getInt(KEY_SHADE_PEEKS_TODAY, 0) else 0) + 1
        prefs.edit()
            .putString(KEY_SHADE_PEEK_DATE, today)
            .putInt(KEY_SHADE_PEEKS_TODAY, nextCount)
            .putLong(KEY_LAST_SHADE_PEEK_MS, nowMs)
            .apply()
    }
}

