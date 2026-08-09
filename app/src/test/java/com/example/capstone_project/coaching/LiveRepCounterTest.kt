package com.example.capstone_project.coaching

import com.example.capstone_project.recognition.RecognizedExercise
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

class LiveRepCounterTest {
    private val repCounter = LiveRepCounter()

    private val bicepsCurl = RecognizedExercise(id = 0, label = "barbell biceps curl")
    private val legExtension = RecognizedExercise(id = 1, label = "leg extension")
    private val benchPress = RecognizedExercise(id = 2, label = "bench press")
    private val inclineBenchPress = RecognizedExercise(id = 3, label = "incline bench press")
    private val declineBenchPress = RecognizedExercise(id = 4, label = "decline bench press")
    private val latPulldown = RecognizedExercise(id = 5, label = "lat pulldown")
    private val pullUp = RecognizedExercise(id = 6, label = "pull up")
    private val tricepDips = RecognizedExercise(id = 7, label = "tricep dips")
    private val lateralRaises = RecognizedExercise(id = 8, label = "lateral raises")
    private val hipThrust = RecognizedExercise(id = 9, label = "hip thrust")
    private val plank = RecognizedExercise(id = 10, label = "plank")
    private val unsupportedExercise = RecognizedExercise(id = 11, label = "chest fly machine")

    @Test
    fun `low then high cycle counts exactly once for biceps curl`() {
        val state = applyAngles(
            exercise = bicepsCurl,
            snapshots = listOf(
                armSnapshot(88f),
                armSnapshot(86f),
                armSnapshot(144f),
                armSnapshot(148f),
            ),
        )

        assertEquals(1, state.repCount)
    }

    @Test
    fun `high then low cycle counts exactly once for leg extension`() {
        val state = applyAngles(
            exercise = legExtension,
            snapshots = listOf(
                legSnapshot(160f),
                legSnapshot(158f),
                legSnapshot(112f),
                legSnapshot(108f),
            ),
        )

        assertEquals(1, state.repCount)
    }

    @Test
    fun `repeated low band frames do not double count once the cycle completes`() {
        val state = applyAngles(
            exercise = bicepsCurl,
            snapshots = listOf(
                armSnapshot(88f),
                armSnapshot(86f),
                armSnapshot(84f),
                armSnapshot(82f),
                armSnapshot(145f),
                armSnapshot(148f),
                armSnapshot(150f),
            ),
        )

        assertEquals(1, state.repCount)
    }

    @Test
    fun `repeated high band frames do not double count for high then low profiles`() {
        val state = applyAngles(
            exercise = legExtension,
            snapshots = listOf(
                legSnapshot(160f),
                legSnapshot(158f),
                legSnapshot(162f),
                legSnapshot(161f),
                legSnapshot(110f),
                legSnapshot(108f),
                legSnapshot(106f),
            ),
        )

        assertEquals(1, state.repCount)
    }

    @Test
    fun `starting mid rep does not count until a full cycle completes`() {
        val state = applyAngles(
            exercise = bicepsCurl,
            snapshots = listOf(
                armSnapshot(146f),
                armSnapshot(149f),
                armSnapshot(88f),
                armSnapshot(86f),
                armSnapshot(144f),
                armSnapshot(147f),
            ),
        )

        assertEquals(1, state.repCount)
    }

    @Test
    fun `two frame confirmation prevents one frame threshold spikes from counting`() {
        val state = applyAngles(
            exercise = bicepsCurl,
            snapshots = listOf(
                armSnapshot(88f),
                armSnapshot(120f),
                armSnapshot(145f),
                armSnapshot(148f),
                armSnapshot(88f),
                armSnapshot(86f),
                armSnapshot(145f),
                armSnapshot(148f),
            ),
        )

        assertEquals(1, state.repCount)
    }

    @Test
    fun `pose quality failure pauses counting without resetting the prior half cycle`() {
        var state = RepCounterSessionState()
        state = repCounter.update(
            exercise = bicepsCurl,
            previous = state,
            snapshot = armSnapshot(88f),
        ).sessionState
        state = repCounter.update(
            exercise = bicepsCurl,
            previous = state,
            snapshot = armSnapshot(86f),
        ).sessionState

        val pausedUpdate = repCounter.update(
            exercise = bicepsCurl,
            previous = state,
            snapshot = sparseSnapshot(),
        )

        assertEquals(0, pausedUpdate.sessionState.repCount)
        assertEquals(RepCounterStage.WAITING_FOR_SECOND_THRESHOLD, pausedUpdate.sessionState.stage)
        assertNotNull(pausedUpdate.poseQualityMessage)

        val resumedState = applyAngles(
            exercise = bicepsCurl,
            initialState = pausedUpdate.sessionState,
            snapshots = listOf(
                armSnapshot(145f),
                armSnapshot(148f),
            ),
        )

        assertEquals(1, resumedState.repCount)
    }

    @Test
    fun `plank returns a supported hold seconds profile`() {
        val profile = repCounter.profileFor(plank)

        assertNotNull(profile)
        assertEquals(RepCounterOutputKind.HOLD_SECONDS, profile?.outputKind)
    }

    @Test
    fun `plank timer starts only after two consecutive valid samples`() {
        var state = RepCounterSessionState()

        state = repCounter.update(
            exercise = plank,
            previous = state,
            snapshot = plankSnapshot(90f, timestampMs = 0L),
        ).sessionState
        assertEquals(0, state.repCount)
        assertEquals(1, state.consecutiveTargetFrames)

        state = repCounter.update(
            exercise = plank,
            previous = state,
            snapshot = plankSnapshot(92f, timestampMs = 100L),
        ).sessionState
        assertEquals(0, state.repCount)
        assertEquals(2, state.consecutiveTargetFrames)
    }

    @Test
    fun `plank timer increments in whole seconds while the shoulder angle stays valid`() {
        val state = applyAngles(
            exercise = plank,
            snapshots = listOf(
                plankSnapshot(90f, timestampMs = 0L),
                plankSnapshot(92f, timestampMs = 100L),
                plankSnapshot(88f, timestampMs = 1_100L),
                plankSnapshot(89f, timestampMs = 2_100L),
            ),
        )

        assertEquals(2, state.repCount)
    }

    @Test
    fun `plank timer does not start when elbow angle is outside the valid band`() {
        val state = applyAngles(
            exercise = plank,
            snapshots = listOf(
                plankSnapshot(90f, elbowAngleDegrees = 110f, timestampMs = 0L),
                plankSnapshot(90f, elbowAngleDegrees = 110f, timestampMs = 100L),
                plankSnapshot(90f, elbowAngleDegrees = 110f, timestampMs = 1_100L),
            ),
        )

        assertEquals(0, state.repCount)
        assertEquals(0, state.consecutiveTargetFrames)
    }

    @Test
    fun `plank timer resets when the shoulder angle leaves the valid band`() {
        val state = applyAngles(
            exercise = plank,
            snapshots = listOf(
                plankSnapshot(90f, timestampMs = 0L),
                plankSnapshot(92f, timestampMs = 100L),
                plankSnapshot(89f, timestampMs = 2_100L),
                plankSnapshot(110f, timestampMs = 2_200L),
            ),
        )

        assertEquals(0, state.repCount)
        assertEquals(0, state.consecutiveTargetFrames)
    }

    @Test
    fun `plank timer resets when pose quality is lost`() {
        var state = applyAngles(
            exercise = plank,
            snapshots = listOf(
                plankSnapshot(90f, timestampMs = 0L),
                plankSnapshot(92f, timestampMs = 100L),
                plankSnapshot(89f, timestampMs = 2_100L),
            ),
        )
        assertEquals(2, state.repCount)

        val pausedUpdate = repCounter.update(
            exercise = plank,
            previous = state,
            snapshot = sparseSnapshot(timestampMs = 2_200L),
        )
        state = pausedUpdate.sessionState

        assertEquals(0, state.repCount)
        assertEquals(0, state.consecutiveTargetFrames)
        assertNotNull(pausedUpdate.poseQualityMessage)
    }

    @Test
    fun `bench press returns a supported profile`() {
        val profile = repCounter.profileFor(benchPress)

        assertNotNull(profile)
        assertEquals(RepCounterMetric.ELBOW_ANGLE, profile?.metric)
        assertEquals(RepCounterDirection.HIGH_THEN_LOW, profile?.direction)
        assertEquals(95f, profile?.lowThresholdDegrees)
        assertEquals(150f, profile?.highThresholdDegrees)
    }

    @Test
    fun `incline bench press returns a supported profile`() {
        assertNotNull(repCounter.profileFor(inclineBenchPress))
    }

    @Test
    fun `decline bench press returns a supported profile`() {
        assertNotNull(repCounter.profileFor(declineBenchPress))
    }

    @Test
    fun `lat pulldown returns a supported profile`() {
        val profile = repCounter.profileFor(latPulldown)

        assertNotNull(profile)
        assertEquals(RepCounterMetric.ELBOW_ANGLE, profile?.metric)
        assertEquals(RepCounterDirection.LOW_THEN_HIGH, profile?.direction)
        assertEquals(95f, profile?.lowThresholdDegrees)
        assertEquals(160f, profile?.highThresholdDegrees)
    }

    @Test
    fun `pull up returns a supported profile`() {
        assertNotNull(repCounter.profileFor(pullUp))
    }

    @Test
    fun `tricep dips returns a supported profile`() {
        val profile = repCounter.profileFor(tricepDips)

        assertNotNull(profile)
        assertEquals(RepCounterMetric.ELBOW_ANGLE, profile?.metric)
        assertEquals(RepCounterDirection.LOW_THEN_HIGH, profile?.direction)
        assertEquals(90f, profile?.lowThresholdDegrees)
        assertEquals(140f, profile?.highThresholdDegrees)
    }

    @Test
    fun `lateral raises returns a supported profile`() {
        val profile = repCounter.profileFor(lateralRaises)

        assertNotNull(profile)
        assertEquals(RepCounterMetric.SHOULDER_ANGLE, profile?.metric)
        assertEquals(RepCounterDirection.HIGH_THEN_LOW, profile?.direction)
        assertEquals(30f, profile?.lowThresholdDegrees)
        assertEquals(75f, profile?.highThresholdDegrees)
    }

    @Test
    fun `hip thrust returns a supported profile`() {
        val profile = repCounter.profileFor(hipThrust)

        assertNotNull(profile)
        assertEquals(RepCounterMetric.HIP_ANGLE, profile?.metric)
        assertEquals(RepCounterDirection.HIGH_THEN_LOW, profile?.direction)
        assertEquals(130f, profile?.lowThresholdDegrees)
        assertEquals(160f, profile?.highThresholdDegrees)
    }

    @Test
    fun `high then low cycle counts exactly once for bench press`() {
        val state = applyAngles(
            exercise = benchPress,
            snapshots = listOf(
                armSnapshot(152f),
                armSnapshot(154f),
                armSnapshot(94f),
                armSnapshot(92f),
            ),
        )

        assertEquals(1, state.repCount)
    }

    @Test
    fun `low then high cycle counts exactly once for lat pulldown`() {
        val state = applyAngles(
            exercise = latPulldown,
            snapshots = listOf(
                armSnapshot(94f),
                armSnapshot(92f),
                armSnapshot(162f),
                armSnapshot(164f),
            ),
        )

        assertEquals(1, state.repCount)
    }

    @Test
    fun `low then high cycle counts exactly once for tricep dips`() {
        val state = applyAngles(
            exercise = tricepDips,
            snapshots = listOf(
                armSnapshot(90f),
                armSnapshot(88f),
                armSnapshot(142f),
                armSnapshot(145f),
            ),
        )

        assertEquals(1, state.repCount)
    }

    @Test
    fun `high then low cycle counts exactly once for lateral raises`() {
        val state = applyAngles(
            exercise = lateralRaises,
            snapshots = listOf(
                shoulderSnapshot(78f),
                shoulderSnapshot(80f),
                shoulderSnapshot(25f),
                shoulderSnapshot(22f),
            ),
        )

        assertEquals(1, state.repCount)
    }

    @Test
    fun `high then low cycle counts exactly once for hip thrust`() {
        val state = applyAngles(
            exercise = hipThrust,
            snapshots = listOf(
                hipSnapshot(162f),
                hipSnapshot(164f),
                hipSnapshot(130f),
                hipSnapshot(128f),
            ),
        )

        assertEquals(1, state.repCount)
    }

    @Test
    fun `repeated high band frames do not double count for bench press`() {
        val state = applyAngles(
            exercise = benchPress,
            snapshots = listOf(
                armSnapshot(152f),
                armSnapshot(154f),
                armSnapshot(156f),
                armSnapshot(158f),
                armSnapshot(94f),
                armSnapshot(92f),
                armSnapshot(90f),
            ),
        )

        assertEquals(1, state.repCount)
    }

    @Test
    fun `repeated low band frames do not double count before the high threshold for lat pulldown`() {
        val state = applyAngles(
            exercise = latPulldown,
            snapshots = listOf(
                armSnapshot(94f),
                armSnapshot(92f),
                armSnapshot(90f),
                armSnapshot(88f),
                armSnapshot(162f),
                armSnapshot(164f),
            ),
        )

        assertEquals(1, state.repCount)
    }

    @Test
    fun `repeated low band frames do not double count after a bench press rep completes`() {
        val state = applyAngles(
            exercise = benchPress,
            snapshots = listOf(
                armSnapshot(152f),
                armSnapshot(154f),
                armSnapshot(94f),
                armSnapshot(92f),
                armSnapshot(90f),
                armSnapshot(88f),
            ),
        )

        assertEquals(1, state.repCount)
    }

    @Test
    fun `repeated high band frames do not double count after a lat pulldown rep completes`() {
        val state = applyAngles(
            exercise = latPulldown,
            snapshots = listOf(
                armSnapshot(94f),
                armSnapshot(92f),
                armSnapshot(162f),
                armSnapshot(164f),
                armSnapshot(166f),
                armSnapshot(168f),
            ),
        )

        assertEquals(1, state.repCount)
    }

    @Test
    fun `repeated low band frames do not double count after a tricep dips rep completes`() {
        val state = applyAngles(
            exercise = tricepDips,
            snapshots = listOf(
                armSnapshot(90f),
                armSnapshot(88f),
                armSnapshot(142f),
                armSnapshot(145f),
                armSnapshot(148f),
                armSnapshot(150f),
            ),
        )

        assertEquals(1, state.repCount)
    }

    @Test
    fun `repeated high band frames do not double count for lateral raises`() {
        val state = applyAngles(
            exercise = lateralRaises,
            snapshots = listOf(
                shoulderSnapshot(78f),
                shoulderSnapshot(80f),
                shoulderSnapshot(82f),
                shoulderSnapshot(84f),
                shoulderSnapshot(25f),
                shoulderSnapshot(22f),
            ),
        )

        assertEquals(1, state.repCount)
    }

    @Test
    fun `repeated low band frames do not double count after a hip thrust rep completes`() {
        val state = applyAngles(
            exercise = hipThrust,
            snapshots = listOf(
                hipSnapshot(162f),
                hipSnapshot(164f),
                hipSnapshot(130f),
                hipSnapshot(128f),
                hipSnapshot(126f),
                hipSnapshot(124f),
            ),
        )

        assertEquals(1, state.repCount)
    }

    @Test
    fun `starting low does not count bench press until a full high then low cycle completes`() {
        val state = applyAngles(
            exercise = benchPress,
            snapshots = listOf(
                armSnapshot(94f),
                armSnapshot(92f),
                armSnapshot(152f),
                armSnapshot(154f),
                armSnapshot(94f),
                armSnapshot(92f),
            ),
        )

        assertEquals(1, state.repCount)
    }

    @Test
    fun `starting high does not count tricep dips until a full low then high cycle completes`() {
        val state = applyAngles(
            exercise = tricepDips,
            snapshots = listOf(
                armSnapshot(142f),
                armSnapshot(145f),
                armSnapshot(90f),
                armSnapshot(88f),
                armSnapshot(142f),
                armSnapshot(145f),
            ),
        )

        assertEquals(1, state.repCount)
    }

    @Test
    fun `starting high does not count lat pulldown until a full low then high cycle completes`() {
        val state = applyAngles(
            exercise = latPulldown,
            snapshots = listOf(
                armSnapshot(162f),
                armSnapshot(164f),
                armSnapshot(94f),
                armSnapshot(92f),
                armSnapshot(162f),
                armSnapshot(164f),
            ),
        )

        assertEquals(1, state.repCount)
    }

    @Test
    fun `starting low does not count lateral raises until a full high then low cycle completes`() {
        val state = applyAngles(
            exercise = lateralRaises,
            snapshots = listOf(
                shoulderSnapshot(25f),
                shoulderSnapshot(22f),
                shoulderSnapshot(78f),
                shoulderSnapshot(80f),
                shoulderSnapshot(25f),
                shoulderSnapshot(22f),
            ),
        )

        assertEquals(1, state.repCount)
    }

    @Test
    fun `starting low does not count hip thrust until a full high then low cycle completes`() {
        val state = applyAngles(
            exercise = hipThrust,
            snapshots = listOf(
                hipSnapshot(130f),
                hipSnapshot(128f),
                hipSnapshot(162f),
                hipSnapshot(164f),
                hipSnapshot(130f),
                hipSnapshot(128f),
            ),
        )

        assertEquals(1, state.repCount)
    }

    @Test
    fun `unsupported exercise returns no rep count profile`() {
        assertNull(repCounter.profileFor(unsupportedExercise))
    }

    private fun applyAngles(
        exercise: RecognizedExercise,
        snapshots: List<PoseFeatureSnapshot>,
        initialState: RepCounterSessionState = RepCounterSessionState(),
    ): RepCounterSessionState {
        return snapshots.fold(initialState) { currentState, snapshot ->
            repCounter.update(
                exercise = exercise,
                previous = currentState,
                snapshot = snapshot,
            ).sessionState
        }
    }

    private fun armSnapshot(angleDegrees: Float): PoseFeatureSnapshot {
        val leftShoulderX = 0.36f
        val leftElbowX = 0.46f
        val rightShoulderX = 0.64f
        val rightElbowX = 0.54f
        val shoulderY = 0.40f
        val elbowY = 0.40f
        val forearmLength = 0.10f
        val radians = Math.toRadians(angleDegrees.toDouble())
        val leftWristX = leftElbowX - (forearmLength * cos(radians)).toFloat()
        val leftWristY = elbowY + (forearmLength * sin(radians)).toFloat()
        val rightWristX = rightElbowX + (forearmLength * cos(radians)).toFloat()
        val rightWristY = elbowY + (forearmLength * sin(radians)).toFloat()

        return snapshotOf(
            points = mapOf(
                PoseLandmarkIndex.LEFT_SHOULDER to point(leftShoulderX, shoulderY),
                PoseLandmarkIndex.RIGHT_SHOULDER to point(rightShoulderX, shoulderY),
                PoseLandmarkIndex.LEFT_ELBOW to point(leftElbowX, elbowY),
                PoseLandmarkIndex.RIGHT_ELBOW to point(rightElbowX, elbowY),
                PoseLandmarkIndex.LEFT_WRIST to point(leftWristX, leftWristY),
                PoseLandmarkIndex.RIGHT_WRIST to point(rightWristX, rightWristY),
                PoseLandmarkIndex.LEFT_HIP to point(0.42f, 0.64f),
                PoseLandmarkIndex.RIGHT_HIP to point(0.58f, 0.64f),
            ),
        )
    }

    private fun legSnapshot(angleDegrees: Float): PoseFeatureSnapshot {
        val hipY = 0.58f
        val kneeY = 0.72f
        val lowerLegLength = 0.12f
        val radians = Math.toRadians(angleDegrees.toDouble())
        val ankleDeltaX = (lowerLegLength * sin(radians)).toFloat()
        val ankleDeltaY = (-lowerLegLength * cos(radians)).toFloat()
        val leftKneeX = 0.44f
        val rightKneeX = 0.56f

        return snapshotOf(
            points = mapOf(
                PoseLandmarkIndex.LEFT_SHOULDER to point(0.38f, 0.34f),
                PoseLandmarkIndex.RIGHT_SHOULDER to point(0.62f, 0.34f),
                PoseLandmarkIndex.LEFT_HIP to point(0.44f, hipY),
                PoseLandmarkIndex.RIGHT_HIP to point(0.56f, hipY),
                PoseLandmarkIndex.LEFT_KNEE to point(leftKneeX, kneeY),
                PoseLandmarkIndex.RIGHT_KNEE to point(rightKneeX, kneeY),
                PoseLandmarkIndex.LEFT_ANKLE to point(leftKneeX + ankleDeltaX, kneeY + ankleDeltaY),
                PoseLandmarkIndex.RIGHT_ANKLE to point(rightKneeX + ankleDeltaX, kneeY + ankleDeltaY),
            ),
        )
    }

    private fun plankSnapshot(
        shoulderAngleDegrees: Float,
        elbowAngleDegrees: Float = 90f,
        timestampMs: Long,
    ): PoseFeatureSnapshot {
        val shoulderY = 0.40f
        val hipY = 0.58f
        val kneeY = 0.70f
        val ankleY = 0.82f
        val shoulderToElbowLength = 0.12f
        val radians = Math.toRadians(shoulderAngleDegrees.toDouble())
        val leftShoulderX = 0.36f
        val rightShoulderX = 0.64f
        val leftElbowX = leftShoulderX - (shoulderToElbowLength * sin(radians)).toFloat()
        val leftElbowY = shoulderY + (shoulderToElbowLength * cos(radians)).toFloat()
        val rightElbowX = rightShoulderX + (shoulderToElbowLength * sin(radians)).toFloat()
        val rightElbowY = shoulderY + (shoulderToElbowLength * cos(radians)).toFloat()
        val leftWrist = wristForElbowAngle(
            shoulderX = leftShoulderX,
            shoulderY = shoulderY,
            elbowX = leftElbowX,
            elbowY = leftElbowY,
            elbowAngleDegrees = elbowAngleDegrees,
        )
        val rightWrist = wristForElbowAngle(
            shoulderX = rightShoulderX,
            shoulderY = shoulderY,
            elbowX = rightElbowX,
            elbowY = rightElbowY,
            elbowAngleDegrees = elbowAngleDegrees,
        )

        return snapshotOf(
            timestampMs = timestampMs,
            points = mapOf(
                PoseLandmarkIndex.NOSE to point(0.50f, 0.28f),
                PoseLandmarkIndex.LEFT_SHOULDER to point(leftShoulderX, shoulderY),
                PoseLandmarkIndex.RIGHT_SHOULDER to point(rightShoulderX, shoulderY),
                PoseLandmarkIndex.LEFT_ELBOW to point(leftElbowX, leftElbowY),
                PoseLandmarkIndex.RIGHT_ELBOW to point(rightElbowX, rightElbowY),
                PoseLandmarkIndex.LEFT_WRIST to point(leftWrist.first, leftWrist.second),
                PoseLandmarkIndex.RIGHT_WRIST to point(rightWrist.first, rightWrist.second),
                PoseLandmarkIndex.LEFT_HIP to point(leftShoulderX, hipY),
                PoseLandmarkIndex.RIGHT_HIP to point(rightShoulderX, hipY),
                PoseLandmarkIndex.LEFT_KNEE to point(leftShoulderX, kneeY),
                PoseLandmarkIndex.RIGHT_KNEE to point(rightShoulderX, kneeY),
                PoseLandmarkIndex.LEFT_ANKLE to point(leftShoulderX, ankleY),
                PoseLandmarkIndex.RIGHT_ANKLE to point(rightShoulderX, ankleY),
            ),
        )
    }

    private fun shoulderSnapshot(angleDegrees: Float): PoseFeatureSnapshot {
        val shoulderY = 0.40f
        val hipY = 0.62f
        val shoulderToElbowLength = 0.12f
        val radians = Math.toRadians(angleDegrees.toDouble())
        val leftShoulderX = 0.36f
        val rightShoulderX = 0.64f
        val leftElbowX = leftShoulderX - (shoulderToElbowLength * sin(radians)).toFloat()
        val leftElbowY = shoulderY + (shoulderToElbowLength * cos(radians)).toFloat()
        val rightElbowX = rightShoulderX + (shoulderToElbowLength * sin(radians)).toFloat()
        val rightElbowY = shoulderY + (shoulderToElbowLength * cos(radians)).toFloat()
        val wristExtension = 0.10f
        val leftWristX = leftElbowX + (leftElbowX - leftShoulderX) * (wristExtension / shoulderToElbowLength)
        val leftWristY = leftElbowY + (leftElbowY - shoulderY) * (wristExtension / shoulderToElbowLength)
        val rightWristX = rightElbowX + (rightElbowX - rightShoulderX) * (wristExtension / shoulderToElbowLength)
        val rightWristY = rightElbowY + (rightElbowY - shoulderY) * (wristExtension / shoulderToElbowLength)

        return snapshotOf(
            points = mapOf(
                PoseLandmarkIndex.NOSE to point(0.50f, 0.28f),
                PoseLandmarkIndex.LEFT_SHOULDER to point(leftShoulderX, shoulderY),
                PoseLandmarkIndex.RIGHT_SHOULDER to point(rightShoulderX, shoulderY),
                PoseLandmarkIndex.LEFT_ELBOW to point(leftElbowX, leftElbowY),
                PoseLandmarkIndex.RIGHT_ELBOW to point(rightElbowX, rightElbowY),
                PoseLandmarkIndex.LEFT_WRIST to point(leftWristX, leftWristY),
                PoseLandmarkIndex.RIGHT_WRIST to point(rightWristX, rightWristY),
                PoseLandmarkIndex.LEFT_HIP to point(leftShoulderX, hipY),
                PoseLandmarkIndex.RIGHT_HIP to point(rightShoulderX, hipY),
            ),
        )
    }

    private fun hipSnapshot(angleDegrees: Float): PoseFeatureSnapshot {
        val shoulderY = 0.36f
        val hipY = 0.58f
        val hipToKneeLength = 0.16f
        val radians = Math.toRadians(angleDegrees.toDouble())
        val leftHipX = 0.42f
        val rightHipX = 0.58f
        val leftShoulderX = leftHipX
        val rightShoulderX = rightHipX
        val leftKneeX = leftHipX + (hipToKneeLength * sin(radians)).toFloat()
        val leftKneeY = hipY - (hipToKneeLength * cos(radians)).toFloat()
        val rightKneeX = rightHipX - (hipToKneeLength * sin(radians)).toFloat()
        val rightKneeY = hipY - (hipToKneeLength * cos(radians)).toFloat()
        val ankleDrop = 0.12f

        return snapshotOf(
            points = mapOf(
                PoseLandmarkIndex.NOSE to point(0.50f, 0.24f),
                PoseLandmarkIndex.LEFT_SHOULDER to point(leftShoulderX, shoulderY),
                PoseLandmarkIndex.RIGHT_SHOULDER to point(rightShoulderX, shoulderY),
                PoseLandmarkIndex.LEFT_ELBOW to point(leftShoulderX - 0.04f, 0.46f),
                PoseLandmarkIndex.RIGHT_ELBOW to point(rightShoulderX + 0.04f, 0.46f),
                PoseLandmarkIndex.LEFT_WRIST to point(leftShoulderX - 0.06f, 0.56f),
                PoseLandmarkIndex.RIGHT_WRIST to point(rightShoulderX + 0.06f, 0.56f),
                PoseLandmarkIndex.LEFT_HIP to point(leftHipX, hipY),
                PoseLandmarkIndex.RIGHT_HIP to point(rightHipX, hipY),
                PoseLandmarkIndex.LEFT_KNEE to point(leftKneeX, leftKneeY),
                PoseLandmarkIndex.RIGHT_KNEE to point(rightKneeX, rightKneeY),
                PoseLandmarkIndex.LEFT_ANKLE to point(leftKneeX, leftKneeY + ankleDrop),
                PoseLandmarkIndex.RIGHT_ANKLE to point(rightKneeX, rightKneeY + ankleDrop),
            ),
        )
    }

    private fun wristForElbowAngle(
        shoulderX: Float,
        shoulderY: Float,
        elbowX: Float,
        elbowY: Float,
        elbowAngleDegrees: Float,
    ): Pair<Float, Float> {
        val upperArmVectorX = shoulderX - elbowX
        val upperArmVectorY = shoulderY - elbowY
        val upperArmAngle = atan2(upperArmVectorY, upperArmVectorX)
        val forearmLength = 0.10f
        val elbowRadians = Math.toRadians(elbowAngleDegrees.toDouble())
        val candidateAngles = listOf(
            upperArmAngle + elbowRadians,
            upperArmAngle - elbowRadians,
        )
        val wristAngle = candidateAngles.maxBy { angle ->
            elbowY + (forearmLength * sin(angle)).toFloat()
        }
        val wristX = elbowX + (forearmLength * cos(wristAngle)).toFloat()
        val wristY = elbowY + (forearmLength * sin(wristAngle)).toFloat()
        return wristX to wristY
    }

    private fun sparseSnapshot(): PoseFeatureSnapshot {
        return snapshotOf(
            timestampMs = 0L,
            points = mapOf(
                PoseLandmarkIndex.LEFT_SHOULDER to point(0.45f, 0.40f),
            ),
        )
    }

    private fun sparseSnapshot(timestampMs: Long): PoseFeatureSnapshot {
        return snapshotOf(
            timestampMs = timestampMs,
            points = mapOf(
                PoseLandmarkIndex.LEFT_SHOULDER to point(0.45f, 0.40f),
            ),
        )
    }

    private fun snapshotOf(
        points: Map<Int, PosePoint>,
        timestampMs: Long = 0L,
    ): PoseFeatureSnapshot {
        return PoseFeatureSnapshot(
            observation = PoseObservation(
                points = points,
                worldPoints = emptyMap(),
                timestampMs = timestampMs,
                isTracking = true,
                statusMessage = "locked",
            ),
        )
    }

    private fun point(
        x: Float,
        y: Float,
    ): PosePoint {
        return PosePoint(
            x = x,
            y = y,
            z = 0f,
            visibility = 1f,
            presence = 1f,
        )
    }
}
