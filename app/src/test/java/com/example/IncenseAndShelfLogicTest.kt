package com.example

import com.example.data.CompanionMood
import com.example.data.IncenseOfLightState
import com.example.data.IncenseOfLightStateMachine
import com.example.data.IncensePhase
import com.example.data.IncenseTransitionEvent
import com.example.data.InnerMoodState
import com.example.data.KeepsakeEntry
import com.example.data.KeepsakeKind
import com.example.data.TimeOfDayPhase
import com.example.data.WeatherAmbience
import com.example.data.selectWeightedIncenseKeepsake
import com.example.sensory.AcousticAsset
import com.example.sensory.SensoryFeedbackEngine
import com.example.sensory.SoundCue
import com.example.ui.creature.TerrariumHabitatState
import com.example.ui.creature.resolveKeepsakeColorPalette
import com.example.ui.sanctuary.KeepsakeShelfGlissandoController
import com.example.ui.sanctuary.LampIdleStage
import com.example.ui.sanctuary.LampSafetyPolicy
import com.example.ui.sanctuary.shouldCaptureShelfGlissando
import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IncenseAndShelfLogicTest {

    @Test
    fun incenseStateMachine_fullHappyPath_preparesPlantsIgnitesBurnsAndCompletes() {
        val sampleKeepsake = KeepsakeEntry(id = "k1", kind = KeepsakeKind.LAMP_EMBER.name, seed = 42L)
        val start = IncenseOfLightStateMachine.startPreparing(
            current = IncenseOfLightState(),
            chosenKeepsake = sampleKeepsake,
            collectedMillis = 1_700_000_000_000L
        )
        assertEquals(IncensePhase.PREPARING, start.state.phase)
        assertEquals(listOf(IncenseTransitionEvent.STARTED_PREPARING), start.events)

        // Advance before plant moment
        val prePlant = IncenseOfLightStateMachine.tick(start.state, deltaMs = 1_000L, nowElapsedRealtimeMs = 1_000L)
        assertEquals(IncensePhase.PREPARING, prePlant.state.phase)
        assertTrue(prePlant.events.isEmpty())

        // Cross plant moment (1_500ms)
        val planted = IncenseOfLightStateMachine.tick(prePlant.state, deltaMs = 600L, nowElapsedRealtimeMs = 1_600L)
        assertEquals(IncensePhase.PREPARING, planted.state.phase)
        assertEquals(listOf(IncenseTransitionEvent.PLANTED), planted.events)

        // Finish preparing (2_200ms) -> AWAITING_IGNITION
        val ready = IncenseOfLightStateMachine.tick(planted.state, deltaMs = 700L, nowElapsedRealtimeMs = 2_300L)
        assertEquals(IncensePhase.AWAITING_IGNITION, ready.state.phase)
        assertEquals(listOf(IncenseTransitionEvent.READY_FOR_IGNITION), ready.events)

        // Warm-hold ignite -> BURNING
        val ignited = IncenseOfLightStateMachine.ignite(ready.state, nowElapsedRealtimeMs = 5_000L)
        assertEquals(IncensePhase.BURNING, ignited.state.phase)
        assertEquals(0f, ignited.state.burningProgress, 1e-5f)
        assertEquals(listOf(IncenseTransitionEvent.IGNITED), ignited.events)

        // Midpoint at 12.5 minutes -> 50% progress
        val midpoint = IncenseOfLightStateMachine.tick(
            current = ignited.state,
            deltaMs = 1_000L,
            nowElapsedRealtimeMs = 5_000L + IncenseOfLightStateMachine.BURNING_DURATION_MS / 2L,
            isForeground = true
        )
        assertEquals(IncensePhase.BURNING, midpoint.state.phase)
        assertEquals(0.5f, midpoint.state.burningProgress, 1e-4f)

        // Swap keepsake mid-burn must keep startedAtElapsedRealtimeMs intact
        val replacement = KeepsakeEntry(id = "k2", kind = KeepsakeKind.DAWN_DEW.name, seed = 99L)
        val swapped = IncenseOfLightStateMachine.swapKeepsake(
            current = midpoint.state,
            replacement = replacement,
            collectedMillis = 1_700_000_001_000L,
            nonce = 777L
        )
        assertEquals(IncensePhase.BURNING, swapped.state.phase)
        assertEquals("k2", swapped.state.keepsake?.id)
        assertEquals(midpoint.state.startedAtElapsedRealtimeMs, swapped.state.startedAtElapsedRealtimeMs)
        assertEquals(0.5f, swapped.state.burningProgress, 1e-4f)
        assertEquals(listOf(IncenseTransitionEvent.SWAPPED_KEEPSAKE), swapped.events)

        // Passing 25m while backgrounded holds at BURNING 1.0f without prematurely firing COMPLETED
        val bgPast25m = IncenseOfLightStateMachine.tick(
            current = swapped.state,
            deltaMs = 1_000L,
            nowElapsedRealtimeMs = 5_000L + IncenseOfLightStateMachine.BURNING_DURATION_MS + 120_000L,
            isForeground = false
        )
        assertEquals(IncensePhase.BURNING, bgPast25m.state.phase)
        assertEquals(1f, bgPast25m.state.burningProgress, 1e-5f)
        assertTrue(bgPast25m.events.isEmpty())

        // Returning to foreground transitions cleanly into COMPLETED with completion event
        val resumedComplete = IncenseOfLightStateMachine.tick(
            current = bgPast25m.state,
            deltaMs = 0L,
            nowElapsedRealtimeMs = 5_000L + IncenseOfLightStateMachine.BURNING_DURATION_MS + 125_000L,
            isForeground = true
        )
        assertEquals(IncensePhase.COMPLETED, resumedComplete.state.phase)
        assertEquals(1f, resumedComplete.state.completedRemainingFraction, 1e-5f)
        assertEquals(listOf(IncenseTransitionEvent.COMPLETED), resumedComplete.events)

        // After linger completes -> OFF and lastKeepsakeId retained for anti-repeat
        val done = IncenseOfLightStateMachine.tick(
            current = resumedComplete.state,
            deltaMs = 100L,
            nowElapsedRealtimeMs = resumedComplete.state.completedStartedAtMs + IncenseOfLightStateMachine.COMPLETED_LINGER_MS,
            isForeground = true
        )
        assertEquals(IncensePhase.OFF, done.state.phase)
        assertEquals("k2", done.state.lastKeepsakeId)
        assertEquals(listOf(IncenseTransitionEvent.FINISHED_TO_OFF), done.events)
    }

    @Test
    fun incenseStateMachine_timeoutCancelAndExtinguish() {
        val awaiting = IncenseOfLightState(
            phase = IncensePhase.AWAITING_IGNITION,
            awaitingStartedAtMs = 10_000L,
            lastKeepsakeId = "k1"
        )
        // Before timeout stays awaiting
        val stillWaiting = IncenseOfLightStateMachine.tick(
            awaiting,
            deltaMs = 250L,
            nowElapsedRealtimeMs = 10_000L + IncenseOfLightStateMachine.AWAITING_IGNITION_TIMEOUT_MS - 1L
        )
        assertEquals(IncensePhase.AWAITING_IGNITION, stillWaiting.state.phase)

        // At timeout returns to OFF with TIMED_OUT
        val timedOut = IncenseOfLightStateMachine.tick(
            awaiting,
            deltaMs = 250L,
            nowElapsedRealtimeMs = 10_000L + IncenseOfLightStateMachine.AWAITING_IGNITION_TIMEOUT_MS
        )
        assertEquals(IncensePhase.OFF, timedOut.state.phase)
        assertEquals(listOf(IncenseTransitionEvent.TIMED_OUT), timedOut.events)

        // Cancel from PREPARING / AWAITING_IGNITION emits CANCELLED
        val cancelled = IncenseOfLightStateMachine.extinguishOrCancel(awaiting)
        assertEquals(IncensePhase.OFF, cancelled.state.phase)
        assertEquals(listOf(IncenseTransitionEvent.CANCELLED), cancelled.events)

        // Extinguish from BURNING emits EXTINGUISHED
        val burning = IncenseOfLightState(phase = IncensePhase.BURNING, startedAtElapsedRealtimeMs = 1_000L)
        val extinguished = IncenseOfLightStateMachine.extinguishOrCancel(burning)
        assertEquals(IncensePhase.OFF, extinguished.state.phase)
        assertEquals(listOf(IncenseTransitionEvent.EXTINGUISHED), extinguished.events)
    }

    @Test
    fun selectWeightedIncenseKeepsake_handlesEmptyExcludeWeightingAndMonthLockedPalette() {
        assertNull(
            selectWeightedIncenseKeepsake(
                keepsakes = emptyList(),
                phase = TimeOfDayPhase.NIGHT,
                weather = WeatherAmbience.CLEAR,
                mood = CompanionMood.CALM
            )
        )

        val dawn = KeepsakeEntry(id = "dawn", kind = KeepsakeKind.DAWN_DEW.name, seed = 1L)
        val noon = KeepsakeEntry(id = "noon", kind = KeepsakeKind.NOON_PRISM.name, seed = 2L)
        val dusk = KeepsakeEntry(id = "dusk", kind = KeepsakeKind.DUSK_PETAL.name, seed = 3L)
        val night = KeepsakeEntry(id = "night", kind = KeepsakeKind.MIDNIGHT_STAR.name, seed = 4L)
        val ember = KeepsakeEntry(id = "ember", kind = KeepsakeKind.LAMP_EMBER.name, seed = 5L)
        val season = KeepsakeEntry(id = "season", kind = KeepsakeKind.SEASON_CRYSTAL.name, seed = 6L)
        val shelf = listOf(dawn, noon, dusk, night, ember, season)

        // Swap with single item returns null
        assertNull(
            selectWeightedIncenseKeepsake(
                keepsakes = listOf(dawn),
                phase = TimeOfDayPhase.MORNING,
                weather = WeatherAmbience.CLEAR,
                mood = CompanionMood.CALM,
                excludeId = "dawn"
            )
        )

        // Swap with multiple items never returns excludeId across roll range
        for (roll in listOf(0f, 0.25f, 0.5f, 0.75f, 0.99f)) {
            val picked = selectWeightedIncenseKeepsake(
                keepsakes = shelf,
                phase = TimeOfDayPhase.NIGHT,
                weather = WeatherAmbience.GENTLE_RAIN,
                mood = CompanionMood.SLEEPY,
                innerMood = InnerMoodState(serenity = 0.8f),
                excludeId = "night",
                randomRoll = { roll }
            )
            assertNotNull(picked)
            assertNotEquals("night", picked?.id)
        }

        // Morning + rain favors dawn over dusk across a deterministic grid
        var morningDawnCount = 0
        var morningDuskCount = 0
        var duskPetalCount = 0
        var duskDawnCount = 0
        for (i in 0 until 100) {
            val r = i / 100f
            val mPick = selectWeightedIncenseKeepsake(
                keepsakes = listOf(dawn, dusk),
                phase = TimeOfDayPhase.MORNING,
                weather = WeatherAmbience.GENTLE_RAIN,
                mood = CompanionMood.CALM,
                randomRoll = { r }
            )
            if (mPick?.id == "dawn") morningDawnCount++ else morningDuskCount++

            val dPick = selectWeightedIncenseKeepsake(
                keepsakes = listOf(dawn, dusk),
                phase = TimeOfDayPhase.DUSK,
                weather = WeatherAmbience.CLEAR,
                mood = CompanionMood.CALM,
                randomRoll = { r }
            )
            if (dPick?.id == "dusk") duskPetalCount++ else duskDawnCount++
        }
        assertTrue("Expected morning rain to favor DAWN_DEW ($morningDawnCount vs $morningDuskCount)", morningDawnCount > morningDuskCount)
        assertTrue("Expected dusk clear to favor DUSK_PETAL ($duskPetalCount vs $duskDawnCount)", duskPetalCount > duskDawnCount)

        // Month-locked SEASON_CRYSTAL colors must remain locked to collectedMillis month
        fun millisForMonth(monthZeroBased: Int): Long = Calendar.getInstance().apply {
            set(2026, monthZeroBased, 15, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val spring = resolveKeepsakeColorPalette(KeepsakeKind.SEASON_CRYSTAL, seed = 10L, collectedMillis = millisForMonth(3))
        val summer = resolveKeepsakeColorPalette(KeepsakeKind.SEASON_CRYSTAL, seed = 10L, collectedMillis = millisForMonth(6))
        val autumn = resolveKeepsakeColorPalette(KeepsakeKind.SEASON_CRYSTAL, seed = 10L, collectedMillis = millisForMonth(9))
        val winter = resolveKeepsakeColorPalette(KeepsakeKind.SEASON_CRYSTAL, seed = 10L, collectedMillis = millisForMonth(0))
        val springRepeat = resolveKeepsakeColorPalette(KeepsakeKind.SEASON_CRYSTAL, seed = 10L, collectedMillis = millisForMonth(3))

        assertEquals(spring, springRepeat)
        assertNotEquals(spring.mid, summer.mid)
        assertNotEquals(summer.mid, autumn.mid)
        assertNotEquals(autumn.mid, winter.mid)
    }

    @Test
    fun lampSafetyPolicy_suppressesAutoOffWhileBurning() {
        assertEquals(
            LampIdleStage.SOFT_DIM,
            LampSafetyPolicy.resolveStage(
                idleElapsedMillis = LampSafetyPolicy.AUTO_OFF_IDLE_MS + 10_000L,
                suppressAutoOff = true
            )
        )
        assertEquals(
            LampIdleStage.ACTIVE,
            LampSafetyPolicy.resolveStage(
                idleElapsedMillis = LampSafetyPolicy.SOFT_DIM_IDLE_MS - 1L,
                suppressAutoOff = true
            )
        )
        assertEquals(
            LampIdleStage.AUTO_OFF,
            LampSafetyPolicy.resolveStage(LampSafetyPolicy.AUTO_OFF_IDLE_MS)
        )
    }

    @Test
    fun keepsakeShelfGlissando_debouncesSameItemEnforcesMinIntervalAndDetectsScrollDirection() {
        val controller = KeepsakeShelfGlissandoController(minIntervalMs = 75L)

        // First item triggers immediately
        assertTrue(controller.evaluateMove("a", nowMs = 1_000L))
        // Micro-jitter on same item never re-triggers
        assertFalse(controller.evaluateMove("a", nowMs = 1_200L))
        // Moving to item "b" too quickly (< 75ms) is suppressed
        assertFalse(controller.evaluateMove("b", nowMs = 1_050L))
        // Once interval passes (>= 75ms), item "b" rings cleanly
        assertTrue(controller.evaluateMove("b", nowMs = 1_075L))
        // Stepping into gap clears currentItemKey so returning to "b" after interval can re-ring
        assertFalse(controller.evaluateMove(null, nowMs = 1_100L))
        assertFalse(controller.evaluateMove("b", nowMs = 1_120L))
        assertTrue(controller.evaluateMove("b", nowMs = 1_160L))

        // Scroll direction helper
        assertTrue(shouldCaptureShelfGlissando(dx = 2f, dy = 60f, canVerticallyScroll = false))
        assertFalse(shouldCaptureShelfGlissando(dx = 5f, dy = 40f, canVerticallyScroll = true))
        assertTrue(shouldCaptureShelfGlissando(dx = 40f, dy = 10f, canVerticallyScroll = true))
        assertTrue(shouldCaptureShelfGlissando(dx = 30f, dy = 35f, canVerticallyScroll = true))
    }

    @Test
    fun incenseSoundCues_mapToWoodPopAndWarmMarimbaSingleNotes() {
        val plant = SensoryFeedbackEngine.resolveCueRecipe(SoundCue.INCENSE_PLANT)
        assertEquals(1, plant.size)
        assertEquals(AcousticAsset.WOOD_POP, plant.single().asset)

        val complete = SensoryFeedbackEngine.resolveCueRecipe(SoundCue.INCENSE_COMPLETE)
        assertEquals(1, complete.size)
        assertEquals(AcousticAsset.MARIMBA_WARM_LOW, complete.single().asset)
    }

    @Test
    fun incenseGeometry_slantsUpperRightAndShrinksCollinearlyTowardDish() {
        val habitat = TerrariumHabitatState()
        val width = 1080f
        val height = 2400f
        val floorY = height * 0.73f
        val density = 3f

        val base = habitat.incenseBasePosition(width, height, floorY, density)
        val fullTop = habitat.incenseFullTopPosition(width, height, floorY, density)
        val tipStart = habitat.incenseTipPosition(width, height, floorY, density, progress = 0f)
        val tipMid = habitat.incenseTipPosition(width, height, floorY, density, progress = 0.5f)
        val tipLate = habitat.incenseTipPosition(width, height, floorY, density, progress = 0.9f)
        val keepsakePos = habitat.incenseKeepsakePosition(width, height, floorY, density)

        assertEquals(fullTop.x, tipStart.x, 0.01f)
        assertEquals(fullTop.y, tipStart.y, 0.01f)
        // Upper-right slant
        assertTrue("Expected tipStart.x (${tipStart.x}) > base.x (${base.x})", tipStart.x > base.x)
        assertTrue("Expected tipStart.y (${tipStart.y}) < base.y (${base.y})", tipStart.y < base.y)
        // Midpoint lies halfway between base and full tip
        assertEquals((base.x + tipStart.x) * 0.5f, tipMid.x, 0.05f)
        assertEquals((base.y + tipStart.y) * 0.5f, tipMid.y, 0.05f)
        // Progress moves tip down-left toward dish base
        assertTrue(tipMid.x < tipStart.x && tipLate.x < tipMid.x && tipLate.x > base.x)
        assertTrue(tipMid.y > tipStart.y && tipLate.y > tipMid.y && tipLate.y < base.y)
        // Borrowed keepsake stays well right of the left floor-drop safe zone (normX <= 0.34f)
        assertTrue(
            "Expected keepsakePos.x (${keepsakePos.x}) > floorDropMax (${width * 0.34f})",
            keepsakePos.x > width * 0.34f
        )
    }
}
