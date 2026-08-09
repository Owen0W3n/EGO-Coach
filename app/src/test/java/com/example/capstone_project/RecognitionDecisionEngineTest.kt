package com.example.capstone_project

import com.example.capstone_project.recognition.RecognitionDecisionEngine
import com.example.capstone_project.recognition.RecognizedExercise
import com.example.capstone_project.recognition.WindowPrediction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecognitionDecisionEngineTest {
    private val squat = RecognizedExercise(18, "squat")
    private val pushUp = RecognizedExercise(14, "push up")
    private val plank = RecognizedExercise(12, "plank")

    @Test
    fun liveWindowConstantsReflectOnePointFiveSecondTuning() {
        assertEquals(1_500L, RecognitionDecisionEngine.WINDOW_DURATION_MS)
        assertEquals(16, RecognitionDecisionEngine.FRAMES_PER_WINDOW)
    }

    @Test
    fun liveDecisionReturnsExerciseWhenTwoOfLastThreeWindowsAgree() {
        val decision = RecognitionDecisionEngine.decideLive(
            predictions = listOf(
                window(label = squat, confidence = 0.32f, startMs = 0L),
                window(label = pushUp, confidence = 0.91f, startMs = 1_500L),
                window(label = squat, confidence = 0.41f, startMs = 3_000L),
            ),
        )

        assertFalse(decision.isUnknown)
        assertEquals("squat", decision.dominantExercise?.label)
        assertTrue(decision.confidence > 0f)
    }

    @Test
    fun liveDecisionFallsBackToUnknownWhenThreeRecentWindowsDoNotReachTwoMatches() {
        val decision = RecognitionDecisionEngine.decideLive(
            predictions = listOf(
                window(label = squat, confidence = 0.81f, startMs = 0L),
                window(label = pushUp, confidence = 0.85f, startMs = 1_500L),
                window(label = plank, confidence = 0.83f, startMs = 3_000L),
            ),
        )

        assertTrue(decision.isUnknown)
        assertNull(decision.dominantExercise)
    }

    @Test
    fun offlineDecisionReturnsTopClassFromClipLevelProbabilityAverage() {
        val result = RecognitionDecisionEngine.decideOffline(
            clipPrediction = window(label = squat, confidence = 0.76f, startMs = 0L),
            sampledFrameTimestampsMs = listOf(0L, 250L, 500L, 750L),
        )

        assertFalse(result.decision.isUnknown)
        assertEquals("squat", result.decision.dominantExercise?.label)
        assertEquals(4, result.sampledFrameCount)
        assertEquals(0.76f, result.averageWinningConfidence)
    }

    @Test
    fun offlineDecisionReturnsUnknownWhenNoClipPredictionIsAvailable() {
        val result = RecognitionDecisionEngine.decideOffline(
            clipPrediction = null,
            sampledFrameTimestampsMs = emptyList(),
        )

        assertTrue(result.decision.isUnknown)
        assertEquals(0, result.sampledFrameCount)
    }

    private fun window(
        label: RecognizedExercise?,
        confidence: Float,
        startMs: Long,
    ): WindowPrediction {
        val probabilities = FloatArray(22)
        label?.let { probabilities[it.id] = confidence }
        return WindowPrediction(
            startTimestampMs = startMs,
            endTimestampMs = startMs + RecognitionDecisionEngine.WINDOW_DURATION_MS,
            topExercise = label,
            topConfidence = confidence,
            probabilities = probabilities,
        )
    }
}
