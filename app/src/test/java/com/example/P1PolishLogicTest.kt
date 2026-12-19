package com.example

import com.example.ambient.LumiCanvasFaceStyle
import com.example.ambient.TILE_SLEEPY_ABSENCE_MS
import com.example.ambient.resolveTileDisplayMood
import com.example.ambient.resolveWallpaperFaceStyle
import com.example.data.CompanionMood
import com.example.data.LightCharm
import com.example.data.TimeOfDayPhase
import com.example.data.WeatherAmbience
import com.example.sensory.LiveWeatherCondition
import com.example.sensory.LiveWeatherSnapshot
import com.example.ui.creature.shouldSeedWeatherFog
import com.example.viewmodel.selectWeightedCharm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class P1PolishLogicTest {

    @Test
    fun selectWeightedCharm_neverSelectsLockedCharm() {
        val unlocked = setOf(LightCharm.NONE, LightCharm.DEW_DROP)
        val rolls = listOf(0f, 0.1f, 0.25f, 0.49f, 0.5f, 0.75f, 0.99f, 1.0f)
        for (phase in TimeOfDayPhase.entries) {
            for (weather in WeatherAmbience.entries) {
                for (roll in rolls) {
                    val chosen = selectWeightedCharm(
                        phase = phase,
                        weather = weather,
                        mood = CompanionMood.BLISSFUL,
                        currentCharm = LightCharm.NONE,
                        unlockedCharms = unlocked,
                        isFirstChoice = true,
                        isLampMoment = true,
                        randomRoll = { roll }
                    )
                    assertTrue("Locked charm selected: $chosen", chosen in unlocked)
                }
            }
        }
    }

    @Test
    fun selectWeightedCharm_emptyUnlockedFallsBackToNone() {
        val chosen = selectWeightedCharm(
            phase = TimeOfDayPhase.NIGHT,
            weather = WeatherAmbience.GENTLE_RAIN,
            mood = CompanionMood.HAPPY,
            currentCharm = LightCharm.STAR_CROWN,
            unlockedCharms = emptySet(),
            isFirstChoice = false,
            isLampMoment = false,
            randomRoll = { 0.5f }
        )
        assertEquals(LightCharm.NONE, chosen)
    }

    @Test
    fun shouldSeedWeatherFog_prefersFreshLiveWeatherOverSeasonalAmbience() {
        val now = System.currentTimeMillis()
        val freshRain = LiveWeatherSnapshot(
            condition = LiveWeatherCondition.RAIN,
            temperatureC = 14f,
            humidityPercent = 82,
            isDay = true,
            fetchedAtMillis = now
        )
        val freshClear = LiveWeatherSnapshot(
            condition = LiveWeatherCondition.CLEAR,
            temperatureC = 22f,
            humidityPercent = 45,
            isDay = true,
            fetchedAtMillis = now
        )
        val staleRain = LiveWeatherSnapshot(
            condition = LiveWeatherCondition.RAIN,
            temperatureC = 12f,
            humidityPercent = 88,
            isDay = true,
            fetchedAtMillis = now - 5L * 3_600_000L
        )

        assertTrue(shouldSeedWeatherFog(WeatherAmbience.CLEAR, freshRain, TimeOfDayPhase.DAY) { 0.99f })
        assertFalse(shouldSeedWeatherFog(WeatherAmbience.GENTLE_RAIN, freshClear, TimeOfDayPhase.DAY) { 0.0f })
        assertTrue(shouldSeedWeatherFog(WeatherAmbience.GENTLE_RAIN, staleRain, TimeOfDayPhase.DAY) { 0.99f })
        assertTrue(shouldSeedWeatherFog(WeatherAmbience.CLEAR, null, TimeOfDayPhase.MORNING) { 0.30f })
        assertFalse(shouldSeedWeatherFog(WeatherAmbience.CLEAR, null, TimeOfDayPhase.MORNING) { 0.50f })
        assertTrue(shouldSeedWeatherFog(WeatherAmbience.CLEAR, null, TimeOfDayPhase.DAY) { 0.10f })
        assertFalse(shouldSeedWeatherFog(WeatherAmbience.CLEAR, null, TimeOfDayPhase.DAY) { 0.25f })
    }

    @Test
    fun resolveWallpaperFaceStyle_respectsPriorityAndBattery() {
        assertEquals(
            LumiCanvasFaceStyle.HAPPY_PET,
            resolveWallpaperFaceStyle(
                happyTimer = 0.4f,
                isCharging = false,
                batteryPercent = 10,
                isNight = true,
                isCornerRest = true,
                isMusicActive = false
            )
        )
        assertEquals(
            LumiCanvasFaceStyle.SLEEPY,
            resolveWallpaperFaceStyle(
                happyTimer = 0f,
                isCharging = false,
                batteryPercent = 15,
                isNight = false,
                isCornerRest = false,
                isMusicActive = true
            )
        )
        assertEquals(
            LumiCanvasFaceStyle.IDLE,
            resolveWallpaperFaceStyle(
                happyTimer = 0f,
                isCharging = true,
                batteryPercent = 15,
                isNight = false,
                isCornerRest = false,
                isMusicActive = false
            )
        )
        assertEquals(
            LumiCanvasFaceStyle.SLEEPY,
            resolveWallpaperFaceStyle(
                happyTimer = 0f,
                isCharging = false,
                batteryPercent = 80,
                isNight = true,
                isCornerRest = true,
                isMusicActive = false
            )
        )
        assertEquals(
            LumiCanvasFaceStyle.IDLE,
            resolveWallpaperFaceStyle(
                happyTimer = 0f,
                isCharging = false,
                batteryPercent = 80,
                isNight = true,
                isCornerRest = true,
                isMusicActive = true
            )
        )
    }

    @Test
    fun resolveTileDisplayMood_reflectsAbsenceAndNightCalm() {
        val now = 1_700_000_000_000L
        assertEquals(
            CompanionMood.SLEEPY,
            resolveTileDisplayMood(
                snapshotMood = CompanionMood.HAPPY,
                lastExitMillis = now - TILE_SLEEPY_ABSENCE_MS,
                hourOfDay = 14,
                nowMillis = now
            )
        )
        assertEquals(
            CompanionMood.CALM,
            resolveTileDisplayMood(
                snapshotMood = CompanionMood.PLAYFUL,
                lastExitMillis = now - 10 * 60_000L,
                hourOfDay = 23,
                nowMillis = now
            )
        )
        assertEquals(
            CompanionMood.PLAYFUL,
            resolveTileDisplayMood(
                snapshotMood = CompanionMood.PLAYFUL,
                lastExitMillis = now - 10 * 60_000L,
                hourOfDay = 14,
                nowMillis = now
            )
        )
        assertEquals(
            CompanionMood.HAPPY,
            resolveTileDisplayMood(
                snapshotMood = CompanionMood.HAPPY,
                lastExitMillis = 0L,
                hourOfDay = 2,
                nowMillis = now
            )
        )
    }
}
