package com.example.capstone_project.coaching

import com.example.capstone_project.recognition.RecognizedExercise

private const val UNSET_HOLD_START_MS = -1L

enum class LiveAutoPhase {
    RECOGNIZING,
    COUNTING,
    COUNTING_UNAVAILABLE,
}

enum class RepCounterDirection {
    LOW_THEN_HIGH,
    HIGH_THEN_LOW,
}

enum class RepCounterOutputKind {
    REPS,
    HOLD_SECONDS,
}

enum class RepCounterStage {
    WAITING_FOR_FIRST_THRESHOLD,
    WAITING_FOR_SECOND_THRESHOLD,
}

data class RepCounterProfile(
    val metric: RepCounterMetric,
    val secondaryMetric: RepCounterMetric? = null,
    val outputKind: RepCounterOutputKind = RepCounterOutputKind.REPS,
    val direction: RepCounterDirection,
    val lowThresholdDegrees: Float,
    val highThresholdDegrees: Float,
)

data class RepCounterSessionState(
    val repCount: Int = 0,
    val stage: RepCounterStage = RepCounterStage.WAITING_FOR_FIRST_THRESHOLD,
    val consecutiveTargetFrames: Int = 0,
    val holdStartedAtMs: Long = UNSET_HOLD_START_MS,
)

data class RepCounterUpdate(
    val sessionState: RepCounterSessionState,
    val poseQualityMessage: String? = null,
)

enum class RepCounterMetric {
    ELBOW_ANGLE,
    KNEE_ANGLE,
    SHOULDER_ANGLE,
    HIP_ANGLE,
}

private enum class RepCounterBand {
    LOW,
    HIGH,
    MIDDLE,
}

class LiveRepCounter {
    fun profileFor(exercise: RecognizedExercise): RepCounterProfile? {
        return when (exercise.label) {
            "barbell biceps curl",
            "hammer curl",
            -> RepCounterProfile(
                metric = RepCounterMetric.ELBOW_ANGLE,
                direction = RepCounterDirection.LOW_THEN_HIGH,
                lowThresholdDegrees = 90f,
                highThresholdDegrees = 140f,
            )

            "push up",
            -> RepCounterProfile(
                metric = RepCounterMetric.ELBOW_ANGLE,
                direction = RepCounterDirection.LOW_THEN_HIGH,
                lowThresholdDegrees = 95f,
                highThresholdDegrees = 150f,
            )

            "bench press",
            "incline bench press",
            "decline bench press",
            -> RepCounterProfile(
                metric = RepCounterMetric.ELBOW_ANGLE,
                direction = RepCounterDirection.HIGH_THEN_LOW,
                lowThresholdDegrees = 95f,
                highThresholdDegrees = 150f,
            )

            "lat pulldown",
            "pull up",
            -> RepCounterProfile(
                metric = RepCounterMetric.ELBOW_ANGLE,
                direction = RepCounterDirection.LOW_THEN_HIGH,
                lowThresholdDegrees = 95f,
                highThresholdDegrees = 160f,
            )

            "tricep dips",
            -> RepCounterProfile(
                metric = RepCounterMetric.ELBOW_ANGLE,
                direction = RepCounterDirection.LOW_THEN_HIGH,
                lowThresholdDegrees = 90f,
                highThresholdDegrees = 140f,
            )

            "lateral raises",
            -> RepCounterProfile(
                metric = RepCounterMetric.SHOULDER_ANGLE,
                direction = RepCounterDirection.HIGH_THEN_LOW,
                lowThresholdDegrees = 30f,
                highThresholdDegrees = 75f,
            )

            "hip thrust",
            -> RepCounterProfile(
                metric = RepCounterMetric.HIP_ANGLE,
                direction = RepCounterDirection.HIGH_THEN_LOW,
                lowThresholdDegrees = 130f,
                highThresholdDegrees = 160f,
            )

            "plank",
            -> RepCounterProfile(
                metric = RepCounterMetric.SHOULDER_ANGLE,
                secondaryMetric = RepCounterMetric.ELBOW_ANGLE,
                outputKind = RepCounterOutputKind.HOLD_SECONDS,
                direction = RepCounterDirection.LOW_THEN_HIGH,
                lowThresholdDegrees = 81f,
                highThresholdDegrees = 99f,
            )

            "squat",
            -> RepCounterProfile(
                metric = RepCounterMetric.KNEE_ANGLE,
                direction = RepCounterDirection.LOW_THEN_HIGH,
                lowThresholdDegrees = 105f,
                highThresholdDegrees = 155f,
            )

            "leg extension",
            -> RepCounterProfile(
                metric = RepCounterMetric.KNEE_ANGLE,
                direction = RepCounterDirection.HIGH_THEN_LOW,
                lowThresholdDegrees = 115f,
                highThresholdDegrees = 155f,
            )

            "shoulder press",
            "tricep pushdown",
            -> RepCounterProfile(
                metric = RepCounterMetric.ELBOW_ANGLE,
                direction = RepCounterDirection.HIGH_THEN_LOW,
                lowThresholdDegrees = 110f,
                highThresholdDegrees = 165f,
            )

            else -> null
        }
    }

    fun counterOutputKindFor(exercise: RecognizedExercise): RepCounterOutputKind? {
        return profileFor(exercise)?.outputKind
    }

    fun update(
        exercise: RecognizedExercise,
        previous: RepCounterSessionState,
        snapshot: PoseFeatureSnapshot,
    ): RepCounterUpdate {
        val profile = profileFor(exercise) ?: return RepCounterUpdate(sessionState = previous)
        val quality = PoseQualityGate.assess(ExerciseRuleCatalog.profileFor(exercise), snapshot)
        if (!quality.isReady) {
            return RepCounterUpdate(
                sessionState = if (profile.outputKind == RepCounterOutputKind.HOLD_SECONDS) {
                    previous.resetHoldState()
                } else {
                    previous
                },
                poseQualityMessage = quality.message,
            )
        }

        val angleDegrees = profile.metric.read(snapshot) ?: return RepCounterUpdate(
            sessionState = if (profile.outputKind == RepCounterOutputKind.HOLD_SECONDS) {
                previous.resetHoldState()
            } else {
                previous
            },
        )
        val secondaryAngleDegrees = profile.secondaryMetric?.read(snapshot)
        if (profile.secondaryMetric != null && secondaryAngleDegrees == null) {
            return RepCounterUpdate(
                sessionState = if (profile.outputKind == RepCounterOutputKind.HOLD_SECONDS) {
                    previous.resetHoldState()
                } else {
                    previous
                },
            )
        }

        return when (profile.outputKind) {
            RepCounterOutputKind.REPS -> updateRepCycle(
                profile = profile,
                previous = previous,
                angleDegrees = angleDegrees,
            )

            RepCounterOutputKind.HOLD_SECONDS -> updateHoldCounter(
                profile = profile,
                previous = previous,
                angleDegrees = angleDegrees,
                secondaryAngleDegrees = secondaryAngleDegrees,
                timestampMs = snapshot.observation.timestampMs,
            )
        }
    }

    private fun updateRepCycle(
        profile: RepCounterProfile,
        previous: RepCounterSessionState,
        angleDegrees: Float,
    ): RepCounterUpdate {
        val currentBand = profile.bandFor(angleDegrees)
        val expectedBand = profile.expectedBandFor(previous.stage)
        val consecutiveTargetFrames = if (currentBand == expectedBand) {
            previous.consecutiveTargetFrames + 1
        } else {
            0
        }

        if (consecutiveTargetFrames < REQUIRED_CONFIRMATION_FRAMES) {
            return RepCounterUpdate(
                sessionState = previous.copy(consecutiveTargetFrames = consecutiveTargetFrames),
            )
        }

        val nextState = if (previous.stage == RepCounterStage.WAITING_FOR_FIRST_THRESHOLD) {
            previous.copy(
                stage = RepCounterStage.WAITING_FOR_SECOND_THRESHOLD,
                consecutiveTargetFrames = 0,
                holdStartedAtMs = UNSET_HOLD_START_MS,
            )
        } else {
            previous.copy(
                repCount = previous.repCount + 1,
                stage = RepCounterStage.WAITING_FOR_FIRST_THRESHOLD,
                consecutiveTargetFrames = 0,
                holdStartedAtMs = UNSET_HOLD_START_MS,
            )
        }

        return RepCounterUpdate(sessionState = nextState)
    }

    private fun updateHoldCounter(
        profile: RepCounterProfile,
        previous: RepCounterSessionState,
        angleDegrees: Float,
        secondaryAngleDegrees: Float?,
        timestampMs: Long,
    ): RepCounterUpdate {
        if (!profile.isWithinHoldBand(angleDegrees, secondaryAngleDegrees)) {
            return RepCounterUpdate(sessionState = previous.resetHoldState())
        }

        val holdStartedAtMs = if (
            previous.consecutiveTargetFrames == 0 ||
            previous.holdStartedAtMs == UNSET_HOLD_START_MS
        ) {
            timestampMs
        } else {
            previous.holdStartedAtMs
        }
        val consecutiveTargetFrames = previous.consecutiveTargetFrames + 1
        if (consecutiveTargetFrames < REQUIRED_CONFIRMATION_FRAMES) {
            return RepCounterUpdate(
                sessionState = previous.copy(
                    repCount = 0,
                    consecutiveTargetFrames = consecutiveTargetFrames,
                    holdStartedAtMs = holdStartedAtMs,
                    stage = RepCounterStage.WAITING_FOR_FIRST_THRESHOLD,
                ),
            )
        }

        val elapsedSeconds = ((timestampMs - holdStartedAtMs).coerceAtLeast(0L) / 1_000L).toInt()
        return RepCounterUpdate(
            sessionState = previous.copy(
                repCount = elapsedSeconds,
                consecutiveTargetFrames = consecutiveTargetFrames,
                holdStartedAtMs = holdStartedAtMs,
                stage = RepCounterStage.WAITING_FOR_FIRST_THRESHOLD,
            ),
        )
    }

    private fun RepCounterMetric.read(snapshot: PoseFeatureSnapshot): Float? {
        return when (this) {
            RepCounterMetric.ELBOW_ANGLE -> snapshot.angleForSide(LEFT_ELBOW_ANGLE, RIGHT_ELBOW_ANGLE)
            RepCounterMetric.KNEE_ANGLE -> snapshot.angleForSide(LEFT_KNEE_ANGLE, RIGHT_KNEE_ANGLE)
            RepCounterMetric.SHOULDER_ANGLE -> snapshot.angleForSide(LEFT_SHOULDER_ANGLE, RIGHT_SHOULDER_ANGLE)
            RepCounterMetric.HIP_ANGLE -> snapshot.angleForSide(LEFT_HIP_ANGLE, RIGHT_HIP_ANGLE)
        }
    }

    private fun RepCounterProfile.bandFor(angleDegrees: Float): RepCounterBand {
        return when {
            angleDegrees <= lowThresholdDegrees -> RepCounterBand.LOW
            angleDegrees >= highThresholdDegrees -> RepCounterBand.HIGH
            else -> RepCounterBand.MIDDLE
        }
    }

    private fun RepCounterProfile.isWithinHoldBand(
        angleDegrees: Float,
        secondaryAngleDegrees: Float?,
    ): Boolean {
        val primaryInBand = angleDegrees in lowThresholdDegrees..highThresholdDegrees
        val secondaryInBand = secondaryAngleDegrees?.let {
            it in lowThresholdDegrees..highThresholdDegrees
        } ?: true
        return primaryInBand && secondaryInBand
    }

    private fun RepCounterProfile.expectedBandFor(stage: RepCounterStage): RepCounterBand {
        return when (direction) {
            RepCounterDirection.LOW_THEN_HIGH -> {
                if (stage == RepCounterStage.WAITING_FOR_FIRST_THRESHOLD) RepCounterBand.LOW else RepCounterBand.HIGH
            }

            RepCounterDirection.HIGH_THEN_LOW -> {
                if (stage == RepCounterStage.WAITING_FOR_FIRST_THRESHOLD) RepCounterBand.HIGH else RepCounterBand.LOW
            }
        }
    }

    companion object {
        private const val REQUIRED_CONFIRMATION_FRAMES = 2

        private val LEFT_ELBOW_ANGLE = Triple(
            PoseLandmarkIndex.LEFT_SHOULDER,
            PoseLandmarkIndex.LEFT_ELBOW,
            PoseLandmarkIndex.LEFT_WRIST,
        )

        private val RIGHT_ELBOW_ANGLE = Triple(
            PoseLandmarkIndex.RIGHT_SHOULDER,
            PoseLandmarkIndex.RIGHT_ELBOW,
            PoseLandmarkIndex.RIGHT_WRIST,
        )

        private val LEFT_SHOULDER_ANGLE = Triple(
            PoseLandmarkIndex.LEFT_ELBOW,
            PoseLandmarkIndex.LEFT_SHOULDER,
            PoseLandmarkIndex.LEFT_HIP,
        )

        private val RIGHT_SHOULDER_ANGLE = Triple(
            PoseLandmarkIndex.RIGHT_ELBOW,
            PoseLandmarkIndex.RIGHT_SHOULDER,
            PoseLandmarkIndex.RIGHT_HIP,
        )

        private val LEFT_KNEE_ANGLE = Triple(
            PoseLandmarkIndex.LEFT_HIP,
            PoseLandmarkIndex.LEFT_KNEE,
            PoseLandmarkIndex.LEFT_ANKLE,
        )

        private val RIGHT_KNEE_ANGLE = Triple(
            PoseLandmarkIndex.RIGHT_HIP,
            PoseLandmarkIndex.RIGHT_KNEE,
            PoseLandmarkIndex.RIGHT_ANKLE,
        )

        private val LEFT_HIP_ANGLE = Triple(
            PoseLandmarkIndex.LEFT_KNEE,
            PoseLandmarkIndex.LEFT_HIP,
            PoseLandmarkIndex.LEFT_SHOULDER,
        )

        private val RIGHT_HIP_ANGLE = Triple(
            PoseLandmarkIndex.RIGHT_KNEE,
            PoseLandmarkIndex.RIGHT_HIP,
            PoseLandmarkIndex.RIGHT_SHOULDER,
        )
    }
}

private fun RepCounterSessionState.resetHoldState(): RepCounterSessionState {
    return copy(
        repCount = 0,
        stage = RepCounterStage.WAITING_FOR_FIRST_THRESHOLD,
        consecutiveTargetFrames = 0,
        holdStartedAtMs = -1L,
    )
}
