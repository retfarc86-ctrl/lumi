package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.lumiSensoryDataStore by preferencesDataStore(name = "lumi_sensory_prefs")

data class AmbientSnapshot(
    val name: String = CompanionRepository.DEFAULT_COMPANION_NAME,
    val auraColor: AuraColor = AuraColor.MOONBEAM,
    val equippedCharm: LightCharm = LightCharm.NONE,
    val mood: CompanionMood = CompanionMood.CALM,
    val timePreference: TimeOfDayPreference = TimeOfDayPreference.AUTO
)

class LocalPreferencesStore(context: Context) {
    private val appContext = context.applicationContext

    val soundEnabled: Flow<Boolean> = appContext.lumiSensoryDataStore.data.map { prefs ->
        prefs[KEY_SOUND_ENABLED] ?: true
    }

    val hapticsEnabled: Flow<Boolean> = appContext.lumiSensoryDataStore.data.map { prefs ->
        prefs[KEY_HAPTICS_ENABLED] ?: true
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

    fun saveAmbientSnapshot(snapshot: AmbientSnapshot) {
        AmbientSnapshotCache.write(appContext, snapshot)
    }

    companion object {
        private val KEY_SOUND_ENABLED = booleanPreferencesKey("sound_enabled")
        private val KEY_HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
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

    fun write(context: Context, snapshot: AmbientSnapshot) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_NAME, snapshot.name)
            .putString(KEY_AURA, snapshot.auraColor.name)
            .putString(KEY_CHARM, snapshot.equippedCharm.name)
            .putString(KEY_MOOD, snapshot.mood.name)
            .putString(KEY_TIME_PREF, snapshot.timePreference.name)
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
        return AmbientSnapshot(
            name = name,
            auraColor = aura,
            equippedCharm = charm,
            mood = mood,
            timePreference = timePref
        )
    }
}
