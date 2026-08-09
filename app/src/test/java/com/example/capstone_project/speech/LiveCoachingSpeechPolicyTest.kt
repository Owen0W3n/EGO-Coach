package com.example.capstone_project.speech

import com.example.capstone_project.coaching.LiveTrackerMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveCoachingSpeechPolicyTest {
    @Test
    fun `current cue under natural limits is eligible for speech`() {
        val evaluation = LiveCoachingSpeechPolicy.prepare(
            sessionActive = true,
            trackerMode = LiveTrackerMode.CHOSEN_EXERCISE_COACHING,
            isVoiceCoachingEnabled = true,
            candidate = LiveCoachingSpeechPolicy.selectCandidate(
                poseQualityMessage = null,
                currentCue = "Keep your elbows closer to your ribs during the curl.",
                timestampMs = 1_000L,
            ),
            previous = LiveCoachingSpeechState(),
            isCurrentlySpeaking = false,
        )

        assertTrue(evaluation.shouldSpeak)
        assertEquals(
            LiveCoachingSpeechSource.CURRENT_CUE,
            evaluation.candidate?.source,
        )
    }

    @Test
    fun `long coaching text is skipped for audio`() {
        val evaluation = LiveCoachingSpeechPolicy.prepare(
            sessionActive = true,
            trackerMode = LiveTrackerMode.CHOSEN_EXERCISE_COACHING,
            isVoiceCoachingEnabled = true,
            candidate = LiveCoachingSpeechPolicy.selectCandidate(
                poseQualityMessage = null,
                currentCue = "Keep your elbows tucked under your shoulders, brace your core, stay controlled through the bottom, and finish the push with a stronger lockout.",
                timestampMs = 1_000L,
            ),
            previous = LiveCoachingSpeechState(),
            isCurrentlySpeaking = false,
        )

        assertFalse(evaluation.shouldSpeak)
        assertEquals(
            "Keep your elbows tucked under your shoulders, brace your core, stay controlled through the bottom, and finish the push with a stronger lockout.",
            evaluation.candidate?.text,
        )
    }

    @Test
    fun `pose quality message is prioritized over current cue`() {
        val candidate = LiveCoachingSpeechPolicy.selectCandidate(
            poseQualityMessage = "Move back until MediaPipe can see your full body before coaching starts.",
            currentCue = "Keep your elbows closer to your ribs during the curl.",
            timestampMs = 1_000L,
        )

        assertEquals(
            LiveCoachingSpeechSource.POSE_QUALITY,
            candidate?.source,
        )
        assertEquals(
            "Move back until MediaPipe can see your full body before coaching starts.",
            candidate?.text,
        )
    }

    @Test
    fun `generic status source is never spoken`() {
        val evaluation = LiveCoachingSpeechPolicy.prepare(
            sessionActive = true,
            trackerMode = LiveTrackerMode.CHOSEN_EXERCISE_COACHING,
            isVoiceCoachingEnabled = true,
            candidate = LiveCoachingSpeechCandidate(
                source = LiveCoachingSpeechSource.STATUS,
                text = "MediaPipe coaching is active for squat.",
                timestampMs = 1_000L,
            ),
            previous = LiveCoachingSpeechState(),
            isCurrentlySpeaking = false,
        )

        assertFalse(evaluation.shouldSpeak)
    }

    @Test
    fun `same message does not repeat inside the repeat window after it clears`() {
        val firstCandidate = LiveCoachingSpeechPolicy.selectCandidate(
            poseQualityMessage = null,
            currentCue = "Keep your elbows closer to your ribs during the curl.",
            timestampMs = 1_000L,
        )!!
        val spokenState = LiveCoachingSpeechPolicy.recordSpoken(
            previous = LiveCoachingSpeechState(),
            candidate = firstCandidate,
        )
        val clearedState = LiveCoachingSpeechPolicy.prepare(
            sessionActive = true,
            trackerMode = LiveTrackerMode.CHOSEN_EXERCISE_COACHING,
            isVoiceCoachingEnabled = true,
            candidate = null,
            previous = spokenState,
            isCurrentlySpeaking = false,
        ).state

        val repeatEvaluation = LiveCoachingSpeechPolicy.prepare(
            sessionActive = true,
            trackerMode = LiveTrackerMode.CHOSEN_EXERCISE_COACHING,
            isVoiceCoachingEnabled = true,
            candidate = LiveCoachingSpeechPolicy.selectCandidate(
                poseQualityMessage = null,
                currentCue = "Keep your elbows closer to your ribs during the curl.",
                timestampMs = 6_500L,
            ),
            previous = clearedState,
            isCurrentlySpeaking = false,
        )

        assertFalse(repeatEvaluation.shouldSpeak)
    }

    @Test
    fun `same active cue is not spoken continuously`() {
        val firstCandidate = LiveCoachingSpeechPolicy.selectCandidate(
            poseQualityMessage = null,
            currentCue = "Keep your elbows closer to your ribs during the curl.",
            timestampMs = 1_000L,
        )!!
        val spokenState = LiveCoachingSpeechPolicy.recordSpoken(
            previous = LiveCoachingSpeechState(),
            candidate = firstCandidate,
        )

        val repeatedEvaluation = LiveCoachingSpeechPolicy.prepare(
            sessionActive = true,
            trackerMode = LiveTrackerMode.CHOSEN_EXERCISE_COACHING,
            isVoiceCoachingEnabled = true,
            candidate = LiveCoachingSpeechPolicy.selectCandidate(
                poseQualityMessage = null,
                currentCue = "Keep your elbows closer to your ribs during the curl.",
                timestampMs = 20_000L,
            ),
            previous = spokenState,
            isCurrentlySpeaking = false,
        )

        assertFalse(repeatedEvaluation.shouldSpeak)
    }

    @Test
    fun `different messages do not speak inside the cooldown`() {
        val firstCandidate = LiveCoachingSpeechPolicy.selectCandidate(
            poseQualityMessage = null,
            currentCue = "Keep your elbows closer to your ribs during the curl.",
            timestampMs = 1_000L,
        )!!
        val spokenState = LiveCoachingSpeechPolicy.recordSpoken(
            previous = LiveCoachingSpeechState(),
            candidate = firstCandidate,
        )
        val clearedState = LiveCoachingSpeechPolicy.prepare(
            sessionActive = true,
            trackerMode = LiveTrackerMode.CHOSEN_EXERCISE_COACHING,
            isVoiceCoachingEnabled = true,
            candidate = null,
            previous = spokenState,
            isCurrentlySpeaking = false,
        ).state

        val nextEvaluation = LiveCoachingSpeechPolicy.prepare(
            sessionActive = true,
            trackerMode = LiveTrackerMode.CHOSEN_EXERCISE_COACHING,
            isVoiceCoachingEnabled = true,
            candidate = LiveCoachingSpeechPolicy.selectCandidate(
                poseQualityMessage = "Move back until MediaPipe can see your full body before coaching starts.",
                currentCue = null,
                timestampMs = 3_500L,
            ),
            previous = clearedState,
            isCurrentlySpeaking = false,
        )

        assertFalse(nextEvaluation.shouldSpeak)
    }

    @Test
    fun `disabled voice coaching blocks speech`() {
        val evaluation = LiveCoachingSpeechPolicy.prepare(
            sessionActive = true,
            trackerMode = LiveTrackerMode.CHOSEN_EXERCISE_COACHING,
            isVoiceCoachingEnabled = false,
            candidate = LiveCoachingSpeechPolicy.selectCandidate(
                poseQualityMessage = null,
                currentCue = "Keep your elbows closer to your ribs during the curl.",
                timestampMs = 1_000L,
            ),
            previous = LiveCoachingSpeechState(),
            isCurrentlySpeaking = false,
        )

        assertFalse(evaluation.shouldSpeak)
    }

    @Test
    fun `auto recognition mode blocks speech`() {
        val evaluation = LiveCoachingSpeechPolicy.prepare(
            sessionActive = true,
            trackerMode = LiveTrackerMode.AUTO_RECOGNITION,
            isVoiceCoachingEnabled = true,
            candidate = LiveCoachingSpeechPolicy.selectCandidate(
                poseQualityMessage = null,
                currentCue = "Keep your elbows closer to your ribs during the curl.",
                timestampMs = 1_000L,
            ),
            previous = LiveCoachingSpeechState(),
            isCurrentlySpeaking = false,
        )

        assertFalse(evaluation.shouldSpeak)
    }

    @Test
    fun `no coaching candidate clears the active speech state`() {
        val state = LiveCoachingSpeechState(
            activeText = "Keep your elbows closer to your ribs during the curl.",
            hasSpokenActiveText = true,
            lastSpokenText = "Keep your elbows closer to your ribs during the curl.",
            lastSpokenAtMs = 1_000L,
        )

        val evaluation = LiveCoachingSpeechPolicy.prepare(
            sessionActive = true,
            trackerMode = LiveTrackerMode.CHOSEN_EXERCISE_COACHING,
            isVoiceCoachingEnabled = true,
            candidate = null,
            previous = state,
            isCurrentlySpeaking = false,
        )

        assertNull(evaluation.state.activeText)
        assertFalse(evaluation.state.hasSpokenActiveText)
        assertEquals(1_000L, evaluation.state.lastSpokenAtMs)
    }
}
