package com.example

import androidx.compose.ui.geometry.Offset
import com.example.ambient.PeekStyle
import com.example.ambient.resolveAppPeekStyle
import com.example.ambient.resolvePeekPostureProfile
import com.example.data.FavoriteNookProfile
import com.example.data.HabitatActivity
import com.example.data.InnerLifeRuntimeState
import com.example.data.LumiGesture
import com.example.data.MemoryEchoCue
import com.example.data.SocialPosture
import com.example.data.TimeOfDayPhase
import com.example.data.VoiceEmotion
import com.example.ui.creature.InnerLifeMotionEngine
import com.example.viewmodel.classifyOfflineVoiceEmotion
import com.example.viewmodel.resolveUnlockedVoiceGesture
import com.example.viewmodel.shouldAllowSubconsciousReflection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class P2DepthAndContinuityTest {

    @Test
    fun resolveAppPeekStyle_reflectsNightAndLowBattery() {
        assertEquals(PeekStyle.SHADE_SLEEPY, resolveAppPeekStyle(hourOfDay = 14, isCharging = false, batteryPercent = 15))
        assertEquals(PeekStyle.CURIOUS_EDGE, resolveAppPeekStyle(hourOfDay = 14, isCharging = true, batteryPercent = 15))
        assertEquals(PeekStyle.SHADE_SLEEPY, resolveAppPeekStyle(hourOfDay = 23, isCharging = true, batteryPercent = 90))
        assertEquals(PeekStyle.CURIOUS_EDGE, resolveAppPeekStyle(hourOfDay = 10, isCharging = false, batteryPercent = 80))
    }

    @Test
    fun resolvePeekPostureProfile_modulatesDepthAndHoldDuration() {
        val shy = resolvePeekPostureProfile(SocialPosture.SHY_WAIT, PeekStyle.CURIOUS_EDGE)
        val sulk = resolvePeekPostureProfile(SocialPosture.SOFT_SULK, PeekStyle.CURIOUS_EDGE)
        val seeking = resolvePeekPostureProfile(SocialPosture.SEEKING_ATTENTION, PeekStyle.CURIOUS_EDGE)
        val warmCurious = resolvePeekPostureProfile(SocialPosture.OPEN_WARM, PeekStyle.CURIOUS_EDGE)
        val warmSleepy = resolvePeekPostureProfile(SocialPosture.OPEN_WARM, PeekStyle.SHADE_SLEEPY)

        assertEquals(0.38f, shy.peekDepthRatio, 0.001f)
        assertEquals(-0.55f, shy.holdDurationDeltaSec, 0.001f)
        assertEquals(shy, sulk)
        assertEquals(0.56f, seeking.peekDepthRatio, 0.001f)
        assertEquals(0.55f, seeking.holdDurationDeltaSec, 0.001f)
        assertEquals(0.50f, warmCurious.peekDepthRatio, 0.001f)
        assertEquals(0.44f, warmSleepy.peekDepthRatio, 0.001f)
        assertEquals(0f, warmCurious.holdDurationDeltaSec, 0.001f)
    }

    @Test
    fun resolveUnlockedVoiceGesture_gatesLockedGesturesAndPreservesUnlocked() {
        val sproutUnlocked = listOf(LumiGesture.CURIOUS_LEAN, LumiGesture.CHEER_BOUNCE)
        assertEquals(
            LumiGesture.CHEER_BOUNCE,
            resolveUnlockedVoiceGesture(
                requested = LumiGesture.TWIRL_DANCE,
                emotion = VoiceEmotion.CHEERFUL_PLAY,
                unlocked = sproutUnlocked
            )
        )
        assertEquals(
            LumiGesture.CURIOUS_LEAN,
            resolveUnlockedVoiceGesture(
                requested = LumiGesture.COMFORT_GLOW,
                emotion = VoiceEmotion.SLEEPY_SOOTHE,
                unlocked = sproutUnlocked
            )
        )

        val astralUnlocked = LumiGesture.entries
        assertEquals(
            LumiGesture.COMFORT_GLOW,
            resolveUnlockedVoiceGesture(
                requested = LumiGesture.COMFORT_GLOW,
                emotion = VoiceEmotion.SLEEPY_SOOTHE,
                unlocked = astralUnlocked
            )
        )
        assertEquals(
            LumiGesture.SHY_SNUGGLE,
            resolveUnlockedVoiceGesture(
                requested = null,
                emotion = VoiceEmotion.WARM_AFFECTION,
                unlocked = astralUnlocked
            )
        )
    }

    @Test
    fun classifyOfflineVoiceEmotion_handlesJapaneseAndEnglish() {
        assertEquals(VoiceEmotion.ENCOURAGE_CHEER to LumiGesture.CHEER_BOUNCE, classifyOfflineVoiceEmotion("勉強がんばる"))
        assertEquals(VoiceEmotion.ENCOURAGE_CHEER to LumiGesture.CHEER_BOUNCE, classifyOfflineVoiceEmotion("I am tired today"))
        assertEquals(VoiceEmotion.GENTLE_COMFORT to LumiGesture.COMFORT_GLOW, classifyOfflineVoiceEmotion("少しsadだな"))
        assertEquals(VoiceEmotion.SLEEPY_SOOTHE to LumiGesture.COMFORT_GLOW, classifyOfflineVoiceEmotion("Good night Lumi"))
        assertEquals(VoiceEmotion.SURPRISED_DELIGHT to LumiGesture.STAR_HOP, classifyOfflineVoiceEmotion("Yay!"))
        assertEquals(VoiceEmotion.WARM_AFFECTION to LumiGesture.SHY_SNUGGLE, classifyOfflineVoiceEmotion("ありがとう"))
        assertEquals(VoiceEmotion.WARM_AFFECTION to LumiGesture.SHY_SNUGGLE, classifyOfflineVoiceEmotion("Hello Lumi"))
        assertEquals(VoiceEmotion.CHEERFUL_PLAY to LumiGesture.TWIRL_DANCE, classifyOfflineVoiceEmotion("あそぼ！"))
        assertEquals(VoiceEmotion.CURIOUS_WONDER to LumiGesture.CURIOUS_LEAN, classifyOfflineVoiceEmotion("何してるの？"))
        assertEquals(VoiceEmotion.WARM_AFFECTION to LumiGesture.NOD_YES, classifyOfflineVoiceEmotion("ふーん"))
    }

    @Test
    fun shouldAllowSubconsciousReflection_respectsCapAndFailureBackoff() {
        val now = 1_000_000L
        val startupGap = 10L * 60_000L
        val sessionCooldown = 4L * 60_000L
        val failedBackoff = 60_000L

        assertFalse(
            shouldAllowSubconsciousReflection(
                callsThisSession = 3,
                maxCallsPerSession = 3,
                isStartup = false,
                hasRunStartupCheck = true,
                lastAiInferenceMillis = 0L,
                lastAttemptMillis = 0L,
                lastAttemptFailed = false,
                nowMillis = now,
                startupMinGapMs = startupGap,
                inSessionCooldownMs = sessionCooldown,
                failedRetryCooldownMs = failedBackoff
            )
        )
        assertFalse(
            shouldAllowSubconsciousReflection(
                callsThisSession = 0,
                maxCallsPerSession = 3,
                isStartup = true,
                hasRunStartupCheck = false,
                lastAiInferenceMillis = now - 5L * 60_000L,
                lastAttemptMillis = 0L,
                lastAttemptFailed = false,
                nowMillis = now,
                startupMinGapMs = startupGap,
                inSessionCooldownMs = sessionCooldown,
                failedRetryCooldownMs = failedBackoff
            )
        )
        // Normal cooldown blocks retry at 90s after success
        assertFalse(
            shouldAllowSubconsciousReflection(
                callsThisSession = 1,
                maxCallsPerSession = 3,
                isStartup = false,
                hasRunStartupCheck = true,
                lastAiInferenceMillis = now - 90_000L,
                lastAttemptMillis = now - 90_000L,
                lastAttemptFailed = false,
                nowMillis = now,
                startupMinGapMs = startupGap,
                inSessionCooldownMs = sessionCooldown,
                failedRetryCooldownMs = failedBackoff
            )
        )
        // After a failure, retry is blocked during 60s backoff and allowed once 60s elapsed without burning session cap
        assertFalse(
            shouldAllowSubconsciousReflection(
                callsThisSession = 0,
                maxCallsPerSession = 3,
                isStartup = false,
                hasRunStartupCheck = true,
                lastAiInferenceMillis = 0L,
                lastAttemptMillis = now - 30_000L,
                lastAttemptFailed = true,
                nowMillis = now,
                startupMinGapMs = startupGap,
                inSessionCooldownMs = sessionCooldown,
                failedRetryCooldownMs = failedBackoff
            )
        )
        assertTrue(
            shouldAllowSubconsciousReflection(
                callsThisSession = 0,
                maxCallsPerSession = 3,
                isStartup = false,
                hasRunStartupCheck = true,
                lastAiInferenceMillis = 0L,
                lastAttemptMillis = now - 61_000L,
                lastAttemptFailed = true,
                nowMillis = now,
                startupMinGapMs = startupGap,
                inSessionCooldownMs = sessionCooldown,
                failedRetryCooldownMs = failedBackoff
            )
        )
    }

    @Test
    fun innerLifeMotionEngine_driftToNookMovesWhenCalmAndRespectsQuietGuard() {
        val learnedNook = FavoriteNookProfile(normX = 0.28f, normY = 0.56f, sampleCount = 5)
        val innerLife = InnerLifeRuntimeState(
            memoryEchoCue = MemoryEchoCue.DRIFT_TO_NOOK,
            memoryEchoNonce = 101L
        )

        val calmEngine = InnerLifeMotionEngine()
        val calmEffect = calmEngine.update(
            dt = 0.016f,
            timeSec = 1f,
            width = 1000f,
            height = 2000f,
            radius = 120f,
            floorY = 1460f,
            creaturePos = Offset(500f, 960f),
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
            favoriteNook = learnedNook,
            innerLife = innerLife
        )
        assertNotNull(calmEffect.overrideTargetPos)
        assertEquals(280f, calmEffect.overrideTargetPos!!.x, 1f)
        assertEquals(1120f, calmEffect.overrideTargetPos.y, 1f)
        assertEquals(8.5f, calmEffect.overrideStiffness!!, 0.01f)

        val nightEngine = InnerLifeMotionEngine()
        val nightEffect = nightEngine.update(
            dt = 0.016f,
            timeSec = 1f,
            width = 1000f,
            height = 2000f,
            radius = 120f,
            floorY = 1460f,
            creaturePos = Offset(500f, 960f),
            timePhase = TimeOfDayPhase.NIGHT,
            isCharging = false,
            lampActive = false,
            isMusicActive = false,
            isRainOrMistActive = false,
            startupAbsenceMinutes = 0L,
            currentActivity = HabitatActivity.WANDER_DRIFT,
            hasPlacedTreat = false,
            userTouching = false,
            isPettingOrHugging = false,
            favoriteNook = learnedNook,
            innerLife = innerLife
        )
        assertNull(nightEffect.overrideTargetPos)
        assertNotNull(nightEffect.gazeOverride)

        val lampEngine = InnerLifeMotionEngine()
        val lampEffect = lampEngine.update(
            dt = 0.016f,
            timeSec = 1f,
            width = 1000f,
            height = 2000f,
            radius = 120f,
            floorY = 1460f,
            creaturePos = Offset(500f, 960f),
            timePhase = TimeOfDayPhase.DAY,
            isCharging = false,
            lampActive = true,
            isMusicActive = false,
            isRainOrMistActive = false,
            startupAbsenceMinutes = 0L,
            currentActivity = HabitatActivity.WANDER_DRIFT,
            hasPlacedTreat = false,
            userTouching = false,
            isPettingOrHugging = false,
            favoriteNook = learnedNook,
            innerLife = innerLife
        )
        assertNull(lampEffect.overrideTargetPos)
    }
}
