package com.example.capstone_project

import com.example.capstone_project.coaching.BodySide
import com.example.capstone_project.coaching.CoachingSupportTier
import com.example.capstone_project.coaching.CuePrioritizer
import com.example.capstone_project.coaching.CueState
import com.example.capstone_project.coaching.ExerciseCue
import com.example.capstone_project.coaching.ExerciseRuleCatalog
import com.example.capstone_project.coaching.LiveExerciseCoach
import com.example.capstone_project.coaching.PoseFeatureSnapshot
import com.example.capstone_project.coaching.PoseLandmarkIndex
import com.example.capstone_project.coaching.PoseObservation
import com.example.capstone_project.coaching.PosePoint
import com.example.capstone_project.coaching.PoseQualityGate
import com.example.capstone_project.recognition.RecognizedExercise
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveExerciseCoachTest {
    private val coach = LiveExerciseCoach()

    @Test
    fun poseFeatureSnapshotComputesJointAngleFromLandmarks() {
        val snapshot = snapshotOf(
            mapOf(
                PoseLandmarkIndex.LEFT_SHOULDER to point(0.30f, 0.40f),
                PoseLandmarkIndex.LEFT_ELBOW to point(0.40f, 0.40f),
                PoseLandmarkIndex.LEFT_WRIST to point(0.45f, 0.4866f),
            ),
        )

        val elbowAngle = snapshot.angle(
            PoseLandmarkIndex.LEFT_SHOULDER,
            PoseLandmarkIndex.LEFT_ELBOW,
            PoseLandmarkIndex.LEFT_WRIST,
        )

        assertNotNull(elbowAngle)
        assertTrue(elbowAngle!! in 118f..122f)
    }

    @Test
    fun poseQualityGateRejectsFramesMissingRequiredLandmarks() {
        val pushUp = RecognizedExercise(14, "push up")
        val profile = ExerciseRuleCatalog.profileFor(pushUp)
        val quality = PoseQualityGate.assess(
            profile = profile,
            snapshot = snapshotOf(
                mapOf(
                    PoseLandmarkIndex.LEFT_SHOULDER to point(0.25f, 0.40f),
                    PoseLandmarkIndex.RIGHT_SHOULDER to point(0.45f, 0.40f),
                ),
            ),
        )

        assertFalse(quality.isReady)
        assertTrue(quality.message.contains("visible", ignoreCase = true))
    }

    @Test
    fun strongTierPushUpShowsDepthCueWhenElbowsStayAboveNinetyDegrees() {
        val pushUp = RecognizedExercise(14, "push up")
        val evaluation = coach.evaluate(
            exercise = pushUp,
            snapshot = snapshotOf(
                mapOf(
                    PoseLandmarkIndex.NOSE to point(0.34f, 0.30f),
                    PoseLandmarkIndex.LEFT_SHOULDER to point(0.30f, 0.40f),
                    PoseLandmarkIndex.RIGHT_SHOULDER to point(0.36f, 0.40f),
                    PoseLandmarkIndex.LEFT_ELBOW to point(0.40f, 0.40f),
                    PoseLandmarkIndex.RIGHT_ELBOW to point(0.46f, 0.40f),
                    PoseLandmarkIndex.LEFT_WRIST to point(0.45f, 0.4866f),
                    PoseLandmarkIndex.RIGHT_WRIST to point(0.51f, 0.4866f),
                    PoseLandmarkIndex.LEFT_HIP to point(0.50f, 0.40f),
                    PoseLandmarkIndex.RIGHT_HIP to point(0.56f, 0.40f),
                    PoseLandmarkIndex.LEFT_KNEE to point(0.60f, 0.40f),
                    PoseLandmarkIndex.RIGHT_KNEE to point(0.66f, 0.40f),
                    PoseLandmarkIndex.LEFT_ANKLE to point(0.70f, 0.40f),
                    PoseLandmarkIndex.RIGHT_ANKLE to point(0.76f, 0.40f),
                ),
            ),
        )

        assertEquals(CoachingSupportTier.STRONG, evaluation.supportTier)
        assertFalse(evaluation.isExperimental)
        assertNotNull(evaluation.cue)
        assertTrue(evaluation.cue!!.message.contains("go deeper", ignoreCase = true))
    }

    @Test
    fun experimentalBenchPressUsesExperimentalTierAndDepthCue() {
        val benchPress = RecognizedExercise(1, "bench press")
        val evaluation = coach.evaluate(
            exercise = benchPress,
            snapshot = snapshotOf(
                mapOf(
                    PoseLandmarkIndex.LEFT_SHOULDER to point(0.30f, 0.44f),
                    PoseLandmarkIndex.RIGHT_SHOULDER to point(0.38f, 0.44f),
                    PoseLandmarkIndex.LEFT_ELBOW to point(0.40f, 0.44f),
                    PoseLandmarkIndex.RIGHT_ELBOW to point(0.48f, 0.44f),
                    PoseLandmarkIndex.LEFT_WRIST to point(0.45f, 0.5266f),
                    PoseLandmarkIndex.RIGHT_WRIST to point(0.53f, 0.5266f),
                    PoseLandmarkIndex.LEFT_HIP to point(0.50f, 0.58f),
                    PoseLandmarkIndex.RIGHT_HIP to point(0.58f, 0.58f),
                ),
            ),
        )

        assertEquals(CoachingSupportTier.EXPERIMENTAL, evaluation.supportTier)
        assertTrue(evaluation.isExperimental)
        assertNotNull(evaluation.cue)
        assertTrue(evaluation.cue!!.message.contains("90 degrees", ignoreCase = true))
    }

    @Test
    fun cuePrioritizerKeepsCurrentCueUntilCooldownExpires() {
        val previous = CueState(
            cue = ExerciseCue(
                id = "first",
                message = "Keep your chest tall.",
                priority = 1,
            ),
            shownAtMs = 0L,
        )

        val kept = CuePrioritizer.choose(
            previousState = previous,
            candidate = ExerciseCue(
                id = "second",
                message = "Drive your elbows down.",
                priority = 1,
            ),
            timestampMs = 500L,
        )
        val switched = CuePrioritizer.choose(
            previousState = previous,
            candidate = ExerciseCue(
                id = "second",
                message = "Drive your elbows down.",
                priority = 1,
            ),
            timestampMs = 1_300L,
        )

        assertEquals("first", kept.cue?.id)
        assertEquals("second", switched.cue?.id)
    }

    @Test
    fun torsoAngleFromVerticalTreatsStraightStandingBodyAsNeutral() {
        val snapshot = snapshotOf(
            mapOf(
                PoseLandmarkIndex.LEFT_SHOULDER to point(0.40f, 0.30f),
                PoseLandmarkIndex.LEFT_HIP to point(0.40f, 0.55f),
            ),
        )

        val torsoAngle = snapshot.torsoAngleFromVertical(BodySide.LEFT)

        assertNotNull(torsoAngle)
        assertTrue(torsoAngle!! < 2f)
    }

    private fun snapshotOf(points: Map<Int, PosePoint>): PoseFeatureSnapshot {
        return PoseFeatureSnapshot(
            observation = PoseObservation(
                points = points,
                worldPoints = emptyMap(),
                timestampMs = 1_000L,
                isTracking = true,
                statusMessage = "ready",
            ),
        )
    }

    private fun point(
        x: Float,
        y: Float,
        visibility: Float = 1f,
        presence: Float = 1f,
    ): PosePoint = PosePoint(
        x = x,
        y = y,
        z = 0f,
        visibility = visibility,
        presence = presence,
    )
}
