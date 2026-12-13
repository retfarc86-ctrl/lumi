package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.lumiSensoryDataStore by preferencesDataStore(name = "lumi_sensory_prefs")

data class DailyRhythmStats(
    val todayFocusMinutes: Int = 0,
    val todayFocusSessions: Int = 0,
    val todayBreathingSessions: Int = 0
)

data class AmbientSnapshot(
    val name: String = CompanionRepository.DEFAULT_COMPANION_NAME,
    val auraColor: AuraColor = AuraColor.MOONBEAM,
    val equippedCharm: LightCharm = LightCharm.NONE,
    val mood: CompanionMood = CompanionMood.CALM,
    val timePreference: TimeOfDayPreference = TimeOfDayPreference.AUTO,
    val weatherPreference: WeatherAmbiencePreference = WeatherAmbiencePreference.AUTO,
    val growthStage: GrowthStage = GrowthStage.SPROUT,
    val personality: PersonalityArchetype = PersonalityArchetype.SPROUTING
)

class LocalPreferencesStore(context: Context) {
    private val appContext = context.applicationContext

    private fun currentDateKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    val soundEnabled: Flow<Boolean> = appContext.lumiSensoryDataStore.data.map { prefs ->
        prefs[KEY_SOUND_ENABLED] ?: true
    }

    val hapticsEnabled: Flow<Boolean> = appContext.lumiSensoryDataStore.data.map { prefs ->
        prefs[KEY_HAPTICS_ENABLED] ?: true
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

    suspend fun setSoundEnabled(enabled: Boolean) {
        appContext.lumiSensoryDataStore.edit { prefs ->
            prefs[KEY_SOUND_ENABLED] = enabled
        }
    }

    suspend fun setHapticsEnabled(enabled: Boolean) {
        appContext.lumiSensoryDataStore.edit { prefs ->
            prefs[KEY_HAPTICS_ENABLED] = enabled
        }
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

    fun write(context: Context, snapshot: AmbientSnapshot) {
        context.applicationContext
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
            .apply()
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
        return AmbientSnapshot(
            name = name,
            auraColor = aura,
            equippedCharm = charm,
            mood = mood,
            timePreference = timePref,
            weatherPreference = weatherPref,
            growthStage = stage,
            personality = personality
        )
    }
}
