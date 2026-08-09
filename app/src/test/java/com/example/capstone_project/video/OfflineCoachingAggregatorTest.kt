package com.example.capstone_project.video

import com.example.capstone_project.coaching.CoachingSupportTier
import com.example.capstone_project.recognition.RecognizedExercise
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineCoachingAggregatorTest {
    private val pushUp = RecognizedExercise(14, "push up")

    @Test
    fun mergesConsecutiveIdenticalStatesIntoOneTimelineInterval() {
        val result = OfflineCoachingAggregator.aggregate(
            exercise = pushUp,
            supportTier = CoachingSupportTier.STRONG,
            setupHint = "hint",
            evidenceNote = "note",
            samples = listOf(
                sample(0L, "Please go deeper until your elbows reach about 90 degrees.", OfflineFeedbackKind.CUE),
                sample(200L, "Please go deeper until your elbows reach about 90 degrees.", OfflineFeedbackKind.CUE),
                sample(400L, "Brace your core and keep your hips from sagging.", OfflineFeedbackKind.CUE),
            ),
            clipDurationMs = 600L,
        )

        assertEquals(2, result.timeline.size)
        assertEquals(0L, result.timeline.first().startTimestampMs)
        assertEquals(400L, result.timeline.first().endTimestampMs)
        assertEquals("Brace your core and keep your hips from sagging.", result.timeline.last().message)
    }

    @Test
    fun summaryRanksIssuesByTotalDuration() {
        val result = OfflineCoachingAggregator.aggregate(
            exercise = pushUp,
            supportTier = CoachingSupportTier.STRONG,
            setupHint = "hint",
            evidenceNote = "note",
            samples = listOf(
                sample(0L, "Issue A", OfflineFeedbackKind.CUE),
                sample(200L, "Issue A", OfflineFeedbackKind.CUE),
                sample(400L, "Issue A", OfflineFeedbackKind.CUE),
                sample(600L, "Issue B", OfflineFeedbackKind.CUE),
                sample(800L, "Issue B", OfflineFeedbackKind.CUE),
                sample(1_000L, "Issue C", OfflineFeedbackKind.CUE),
            ),
            clipDurationMs = 1_200L,
        )

        assertEquals(listOf("Issue A", "Issue B", "Issue C"), result.summaryItems.map { it.message })
        assertEquals(listOf(600L, 400L, 200L), result.summaryItems.map { it.totalDurationMs })
    }

    @Test
    fun poseQualityDominantSamplesSurfaceReliabilityWarning() {
        val result = OfflineCoachingAggregator.aggregate(
            exercise = pushUp,
            supportTier = CoachingSupportTier.STRONG,
            setupHint = "hint",
            evidenceNote = "note",
            samples = listOf(
                sample(0L, "Move back until MediaPipe can see your full body before coaching starts.", OfflineFeedbackKind.POSE_QUALITY),
                sample(200L, "Move back until MediaPipe can see your full body before coaching starts.", OfflineFeedbackKind.POSE_QUALITY),
                sample(400L, "Center your body in the frame and keep your full movement visible.", OfflineFeedbackKind.POSE_QUALITY),
                sample(600L, "Good alignment detected. Keep moving with control.", OfflineFeedbackKind.STABLE),
                sample(800L, "Good alignment detected. Keep moving with control.", OfflineFeedbackKind.STABLE),
            ),
            clipDurationMs = 1_000L,
        )

        assertNotNull(result.poseQualityWarning)
        assertTrue(result.summaryHeadline.contains("limited", ignoreCase = true))
    }

    @Test
    fun stableSamplesProduceStableSummaryWhenNoIssuesRepeat() {
        val result = OfflineCoachingAggregator.aggregate(
            exercise = pushUp,
            supportTier = CoachingSupportTier.STRONG,
            setupHint = "hint",
            evidenceNote = "note",
            samples = listOf(
                sample(0L, "Good alignment detected. Keep moving with control.", OfflineFeedbackKind.STABLE),
                sample(200L, "Good alignment detected. Keep moving with control.", OfflineFeedbackKind.STABLE),
            ),
            clipDurationMs = 400L,
        )

        assertEquals("Form looked stable", result.summaryHeadline)
        assertNull(result.poseQualityWarning)
        assertTrue(result.summaryItems.isEmpty())
    }

    private fun sample(
        timestampMs: Long,
        message: String,
        kind: OfflineFeedbackKind,
    ) = OfflineCoachingSample(
        timestampMs = timestampMs,
        message = message,
        kind = kind,
    )
}
