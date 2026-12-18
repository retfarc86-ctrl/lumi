package com.example

import androidx.compose.ui.geometry.Offset
import com.example.data.EpisodicEventKind
import com.example.data.EpisodicTrace
import com.example.data.FavoriteNookProfile
import com.example.data.HabitatActivity
import com.example.data.InitiativeBidKind
import com.example.data.InnerLifeRuntimeState
import com.example.data.TimeOfDayPhase
import com.example.data.WeatherAmbience
import com.example.data.formatRecentMemoriesForMind
import com.example.ui.creature.BidPhase
import com.example.ui.creature.InnerLifeMotionEngine
import com.example.ui.sanctuary.LampIdleStage
import com.example.ui.sanctuary.LampSafetyPolicy
import com.example.viewmodel.resolveLampEpisodicEvent
import com.example.viewmodel.resolveReunionEligibility
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-JVM unit tests covering P0 core-loop fixes:
 * - Conditional lamp episodic logging (RAINY_LAMP_NIGHT vs daytime NOOK_REST)
 * - Lamp idle dim & auto-off safety thresholds
 * - Inner-life episodic memory formatting for Voice AI prompts
 * - Reunion eligibility cutoffs (< 20m, 20..89m, >= 90m)
 * - Bubble chime emission when OFFER_LIGHT_SPECK transitions to OFFERING_WAITING
 */
class P0CoreLoopLogicTest {

    @Test
    fun resolveLampEpisodicEvent_distinguishesRainyNightFromClearDaytime() {
        val rainyNight = resolveLampEpisodicEvent(
            timePhase = TimeOfDayPhase.NIGHT,
            weatherAmbience = WeatherAmbience.GENTLE_RAIN,
            weatherLabel = "RAIN"
        )
        assertEquals(EpisodicEventKind.RAINY_LAMP_NIGHT, rainyNight.kind)
        assertEquals(0.84f, rainyNight.weight, 1e-5f)

        val rainyDay = resolveLampEpisodicEvent(
            timePhase = TimeOfDayPhase.DAY,
            weatherAmbience = WeatherAmbience.GENTLE_RAIN,
            weatherLabel = "RAIN"
        )
        assertEquals(EpisodicEventKind.RAINY_LAMP_NIGHT, rainyDay.kind)

        val stormLabelMorning = resolveLampEpisodicEvent(
            timePhase = TimeOfDayPhase.MORNING,
            weatherAmbience = WeatherAmbience.CLEAR,
            weatherLabel = "STORM"
        )
        assertEquals(EpisodicEventKind.RAINY_LAMP_NIGHT, stormLabelMorning.kind)

        val clearNight = resolveLampEpisodicEvent(
            timePhase = TimeOfDayPhase.NIGHT,
            weatherAmbience = WeatherAmbience.WINTER_SNOW,
            weatherLabel = "WINTER_SNOW"
        )
        assertEquals(EpisodicEventKind.RAINY_LAMP_NIGHT, clearNight.kind)

        val clearDusk = resolveLampEpisodicEvent(
            timePhase = TimeOfDayPhase.DUSK,
            weatherAmbience = WeatherAmbience.SAKURA,
            weatherLabel = "SAKURA"
        )
        assertEquals(EpisodicEventKind.RAINY_LAMP_NIGHT, clearDusk.kind)

        val clearDay = resolveLampEpisodicEvent(
            timePhase = TimeOfDayPhase.DAY,
            weatherAmbience = WeatherAmbience.SAKURA,
            weatherLabel = "SAKURA"
        )
        assertEquals(EpisodicEventKind.NOOK_REST, clearDay.kind)
        assertEquals(0.68f, clearDay.weight, 1e-5f)

        val clearMorning = resolveLampEpisodicEvent(
            timePhase = TimeOfDayPhase.MORNING,
            weatherAmbience = WeatherAmbience.CLEAR,
            weatherLabel = "CLEAR"
        )
        assertEquals(EpisodicEventKind.NOOK_REST, clearMorning.kind)
    }

    @Test
    fun lampSafetyPolicy_resolvesIdleStagesAccurately() {
        assertEquals(LampIdleStage.ACTIVE, LampSafetyPolicy.resolveStage(0L))
        assertEquals(
            LampIdleStage.ACTIVE,
            LampSafetyPolicy.resolveStage(LampSafetyPolicy.SOFT_DIM_IDLE_MS - 1L)
        )
        assertEquals(
            LampIdleStage.SOFT_DIM,
            LampSafetyPolicy.resolveStage(LampSafetyPolicy.SOFT_DIM_IDLE_MS)
        )
        assertEquals(
            LampIdleStage.SOFT_DIM,
            LampSafetyPolicy.resolveStage(LampSafetyPolicy.AUTO_OFF_IDLE_MS - 1L)
        )
        assertEquals(
            LampIdleStage.AUTO_OFF,
            LampSafetyPolicy.resolveStage(LampSafetyPolicy.AUTO_OFF_IDLE_MS)
        )
        assertEquals(
            LampIdleStage.AUTO_OFF,
            LampSafetyPolicy.resolveStage(LampSafetyPolicy.AUTO_OFF_IDLE_MS + 60_000L)
        )
    }

    @Test
    fun formatRecentMemoriesForMind_reversesDeduplicatesDropsBlanksAndCapsAtLimit() {
        val traces = listOf(
            EpisodicTrace(EpisodicEventKind.NOOK_REST, 1L, TimeOfDayPhase.MORNING, "CLEAR", 0.5f, "最初の休み"),
            EpisodicTrace(EpisodicEventKind.LONG_PET_COMFORT, 2L, TimeOfDayPhase.DAY, "CLEAR", 0.6f, "   "),
            EpisodicTrace(EpisodicEventKind.BID_ACCEPTED, 3L, TimeOfDayPhase.DAY, "CLEAR", 0.7f, "光の泡で遊んだ"),
            EpisodicTrace(EpisodicEventKind.MUSIC_SESSION, 4L, TimeOfDayPhase.DUSK, "CLEAR", 0.7f, "音楽で揺れた"),
            EpisodicTrace(EpisodicEventKind.RAINY_LAMP_NIGHT, 5L, TimeOfDayPhase.NIGHT, "RAIN", 0.8f, "雨の灯りを眺めた"),
            EpisodicTrace(EpisodicEventKind.BID_ACCEPTED, 6L, TimeOfDayPhase.NIGHT, "RAIN", 0.8f, "光の泡で遊んだ"),
            EpisodicTrace(EpisodicEventKind.PEEK_EYE_CONTACT, 7L, TimeOfDayPhase.NIGHT, "RAIN", 0.7f, "端から覗いて目が合った")
        )

        val formatted = formatRecentMemoriesForMind(traces)
        assertEquals(
            listOf(
                "端から覗いて目が合った",
                "光の泡で遊んだ",
                "雨の灯りを眺めた",
                "音楽で揺れた"
            ),
            formatted
        )
        assertTrue(formatRecentMemoriesForMind(emptyList()).isEmpty())
    }

    @Test
    fun resolveReunionEligibility_enforcesShortAndLongThresholds() {
        assertNull(resolveReunionEligibility(0L))
        assertNull(resolveReunionEligibility(19L))
        assertEquals(false, resolveReunionEligibility(20L))
        assertEquals(false, resolveReunionEligibility(89L))
        assertEquals(true, resolveReunionEligibility(90L))
        assertEquals(true, resolveReunionEligibility(360L))
    }

    @Test
    fun innerLifeMotionEngine_emitsBubbleChimeWhenOfferLightSpeckOpensWaitingPhase() {
        val engine = InnerLifeMotionEngine()
        val runtime = InnerLifeRuntimeState(suggestedBid = InitiativeBidKind.OFFER_LIGHT_SPECK)
        var t = 0f
        var triggeredBidSeen = false
        var chimeCount = 0

        // Step up to 28s so the initial randomized bid wait (13.5..21s) + 1.55s approach finish
        for (step in 0 until 112) {
            t += 0.25f
            val effect = engine.update(
                dt = 0.25f,
                timeSec = t,
                width = 1080f,
                height = 2400f,
                radius = 160f,
                floorY = 1752f,
                creaturePos = Offset(540f, 1152f),
                timePhase = TimeOfDayPhase.DAY,
                isCharging = false,
                lampActive = false,
                isMusicActive = false,
                isRainOrMistActive = false,
                startupAbsenceMinutes = 0L,
                currentActivity = HabitatActivity.WANDER_DRIFT,
                hasPlacedTreat = false,
                userTouching = false,
                isPettingOrHugging = false,
                favoriteNook = FavoriteNookProfile(),
                innerLife = runtime
            )
            if (effect.triggeredBid == InitiativeBidKind.OFFER_LIGHT_SPECK) {
                triggeredBidSeen = true
            }
            if (effect.emitBubbleChime) {
                chimeCount++
                assertEquals(BidPhase.OFFERING_WAITING, engine.bidPhase)
                assertFalse(engine.offeredBubblePos == null)
            }
            if (chimeCount > 0) break
        }

        assertTrue("Expected OFFER_LIGHT_SPECK bid to trigger", triggeredBidSeen)
        assertEquals("Expected emitBubbleChime to fire once upon entering OFFERING_WAITING", 1, chimeCount)
    }
}
