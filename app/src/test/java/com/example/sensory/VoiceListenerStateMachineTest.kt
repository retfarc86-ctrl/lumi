package com.example.sensory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceListenerStateMachineTest {

    @Test
    fun normalSession_emitsSpokenResult_orFallsBackToPartial_orEmitsNoMatch() {
        val machine = VoiceListenStateMachine()

        val s1 = machine.startSession()
        assertTrue(machine.onPartialResult(s1, "おはよ"))
        assertEquals(VoiceSessionAction.EmitResult("おはよう"), machine.onResults(s1, "おはよう"))

        val s2 = machine.startSession()
        assertTrue(machine.onPartialResult(s2, "るみ"))
        assertEquals(VoiceSessionAction.EmitResult("るみ"), machine.onResults(s2, ""))

        val s3 = machine.startSession()
        assertEquals(
            VoiceSessionAction.EmitError(VoiceErrorKind.NO_MATCH),
            machine.onResults(s3, "   ")
        )
    }

    @Test
    fun manualStop_withEmptyPartial_waitsAndEmitsDelayedResults() {
        val machine = VoiceListenStateMachine()
        val session = machine.startSession()

        val stoppingSession = machine.requestStop()
        assertEquals(session, stoppingSession)
        assertFalse(machine.isListeningSession(session))
        assertTrue(machine.isActiveSession(session))

        // Delayed final result must NOT be dropped even though partialText was empty at stop time
        assertEquals(
            VoiceSessionAction.EmitResult("こんにちは"),
            machine.onResults(session, "こんにちは")
        )
    }

    @Test
    fun manualStop_withPartial_refinesOnResults_orFallsBackOnErrorOrTimeout() {
        val machine = VoiceListenStateMachine()

        // Case 1: onResults arrives with final refined text
        val s1 = machine.startSession()
        assertTrue(machine.onPartialResult(s1, "ただい"))
        assertEquals(s1, machine.requestStop())
        assertEquals(VoiceSessionAction.EmitResult("ただいま"), machine.onResults(s1, "ただいま"))

        // Case 2: onError arrives after stop -> falls back to partial silently
        val s2 = machine.startSession()
        assertTrue(machine.onPartialResult(s2, "おやすみ"))
        assertEquals(s2, machine.requestStop())
        assertEquals(
            VoiceSessionAction.EmitResult("おやすみ"),
            machine.onError(s2, VoiceRecognitionError.NO_MATCH)
        )

        // Case 3: stop timeout expires -> falls back to partial
        val s3 = machine.startSession()
        assertTrue(machine.onPartialResult(s3, "またね"))
        assertEquals(s3, machine.requestStop())
        assertEquals(VoiceSessionAction.EmitResult("またね"), machine.onStopTimeout(s3))
    }

    @Test
    fun manualStop_withEmptyPartial_staysSilentOnTimeoutOrErrorOrEmptyResult() {
        val machine = VoiceListenStateMachine()

        val s1 = machine.startSession()
        assertNotNull(machine.requestStop())
        assertEquals(VoiceSessionAction.None, machine.onStopTimeout(s1))

        val s2 = machine.startSession()
        assertNotNull(machine.requestStop())
        assertEquals(
            VoiceSessionAction.None,
            machine.onError(s2, VoiceRecognitionError.SPEECH_TIMEOUT)
        )

        val s3 = machine.startSession()
        assertNotNull(machine.requestStop())
        assertEquals(VoiceSessionAction.None, machine.onResults(s3, ""))
    }

    @Test
    fun cancelListening_suppressesAllSubsequentCallbacks_fromListeningAndStopping() {
        val machine = VoiceListenStateMachine()

        val s1 = machine.startSession()
        assertTrue(machine.onPartialResult(s1, "キャンセル"))
        assertTrue(machine.cancel())
        assertFalse(machine.cancel())
        assertFalse(machine.onPartialResult(s1, "遅延"))
        assertEquals(VoiceSessionAction.Ignored, machine.onResults(s1, "キャンセル"))
        assertEquals(
            VoiceSessionAction.Ignored,
            machine.onError(s1, VoiceRecognitionError.NO_MATCH)
        )
        assertEquals(VoiceSessionAction.Ignored, machine.onStopTimeout(s1))

        val s2 = machine.startSession()
        assertNotNull(machine.requestStop())
        assertTrue(machine.cancel())
        assertEquals(VoiceSessionAction.Ignored, machine.onResults(s2, "遅い結果"))
        assertEquals(VoiceSessionAction.Ignored, machine.onStopTimeout(s2))
    }

    @Test
    fun rapidRestart_ignoresStaleCallbacksFromPreviousSession() {
        val machine = VoiceListenStateMachine()

        val oldSession = machine.startSession()
        assertEquals(oldSession, machine.requestStop())

        val newSession = machine.startSession()
        assertNotEquals(oldSession, newSession)
        assertTrue(machine.isListeningSession(newSession))
        assertFalse(machine.isActiveSession(oldSession))

        // Delayed callbacks from old session must be ignored and must not disturb new session
        assertEquals(VoiceSessionAction.Ignored, machine.onResults(oldSession, "古い結果"))
        assertEquals(
            VoiceSessionAction.Ignored,
            machine.onError(oldSession, VoiceRecognitionError.OTHER)
        )
        assertEquals(VoiceSessionAction.Ignored, machine.onStopTimeout(oldSession))
        assertFalse(machine.onPartialResult(oldSession, "古い途中結果"))
        assertTrue(machine.isListeningSession(newSession))

        assertTrue(machine.onPartialResult(newSession, "新しい"))
        assertEquals(VoiceSessionAction.EmitResult("新しい声"), machine.onResults(newSession, "新しい声"))
    }

    @Test
    fun duplicateCallbacks_afterSessionCompletion_areIgnored() {
        val machine = VoiceListenStateMachine()
        val session = machine.startSession()

        assertEquals(VoiceSessionAction.EmitResult("一回だけ"), machine.onResults(session, "一回だけ"))
        assertEquals(VoiceSessionAction.Ignored, machine.onResults(session, "二回目"))
        assertEquals(
            VoiceSessionAction.Ignored,
            machine.onError(session, VoiceRecognitionError.NO_MATCH)
        )
        assertNull(machine.requestStop())
    }
}
