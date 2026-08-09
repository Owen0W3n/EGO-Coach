package com.example.capstone_project.coaching

import com.example.capstone_project.mediapipe.PoseTrackingFrame
import com.example.capstone_project.recognition.RecognizedExercise
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.max
import kotlin.math.sqrt

enum class LiveTrackerMode {
    AUTO_RECOGNITION,
    CHOSEN_EXERCISE_COACHING,
}

enum class CoachingSupportTier {
    STRONG,
    EXPERIMENTAL,
}

enum class BodySide {
    LEFT,
    RIGHT,
}

enum class ExerciseFamily {
    BICEPS_CURL,
    BENCH_PRESS,
    CHEST_FLY_MACHINE,
    DEADLIFT,
    HIP_THRUST,
    LAT_PULL,
    LATERAL_RAISE,
    LEG_EXTENSION,
    LEG_RAISE,
    PLANK,
    PULL_UP,
    PUSH_UP,
    ROMANIAN_DEADLIFT,
    RUSSIAN_TWIST,
    SHOULDER_PRESS,
    SQUAT,
    T_BAR_ROW,
    TRICEP_DIPS,
    TRICEP_PUSHDOWN,
}

data class PosePoint(
    val x: Float,
    val y: Float,
    val z: Float,
    val visibility: Float,
    val presence: Float,
)

data class WorldPosePoint(
    val x: Float,
    val y: Float,
    val z: Float,
    val visibility: Float,
    val presence: Float,
)

data class PoseObservation(
    val points: Map<Int, PosePoint>,
    val worldPoints: Map<Int, WorldPosePoint>,
    val timestampMs: Long,
    val isTracking: Boolean,
    val statusMessage: String,
)

data class ExerciseCue(
    val id: String,
    val message: String,
    val priority: Int,
)

data class CoachingEvaluation(
    val supportTier: CoachingSupportTier,
    val setupHint: String,
    val evidenceNote: String,
    val cue: ExerciseCue?,
    val poseQualityMessage: String?,
    val statusMessage: String,
    val isExperimental: Boolean,
)

data class ExerciseCoachProfile(
    val family: ExerciseFamily,
    val supportTier: CoachingSupportTier,
    val requiredLandmarks: Set<Int>,
    val setupHint: String,
    val evidenceNote: String,
)

data class PoseQualityAssessment(
    val isReady: Boolean,
    val message: String,
)

data class CueState(
    val cue: ExerciseCue? = null,
    val shownAtMs: Long = 0L,
)

data class PoseFeatureSnapshot(
    val observation: PoseObservation,
) {
    fun point(index: Int): PosePoint? = observation.points[index]

    fun worldPoint(index: Int): WorldPosePoint? = observation.worldPoints[index]

    fun isVisible(index: Int, minScore: Float = DEFAULT_VISIBILITY_THRESHOLD): Boolean {
        val point = point(index) ?: return false
        return point.visibility >= minScore && point.presence >= minScore
    }

    fun visibility(index: Int): Float = point(index)?.let { minOf(it.visibility, it.presence) } ?: 0f

    fun angle(a: Int, b: Int, c: Int): Float? {
        val first = point(a) ?: return null
        val middle = point(b) ?: return null
        val last = point(c) ?: return null

        val vector1X = first.x - middle.x
        val vector1Y = first.y - middle.y
        val vector2X = last.x - middle.x
        val vector2Y = last.y - middle.y

        val magnitude1 = sqrt(vector1X * vector1X + vector1Y * vector1Y)
        val magnitude2 = sqrt(vector2X * vector2X + vector2Y * vector2Y)
        if (magnitude1 <= EPSILON || magnitude2 <= EPSILON) {
            return null
        }

        val cosine = ((vector1X * vector2X) + (vector1Y * vector2Y)) / (magnitude1 * magnitude2)
        return Math.toDegrees(acos(cosine.coerceIn(-1f, 1f).toDouble())).toFloat()
    }

    fun angleForSide(
        leftTriplet: Triple<Int, Int, Int>,
        rightTriplet: Triple<Int, Int, Int>,
        minScore: Float = DEFAULT_VISIBILITY_THRESHOLD,
    ): Float? {
        val left = if (isVisible(leftTriplet.first, minScore) && isVisible(leftTriplet.second, minScore) && isVisible(leftTriplet.third, minScore)) {
            angle(leftTriplet.first, leftTriplet.second, leftTriplet.third)
        } else {
            null
        }
        val right = if (isVisible(rightTriplet.first, minScore) && isVisible(rightTriplet.second, minScore) && isVisible(rightTriplet.third, minScore)) {
            angle(rightTriplet.first, rightTriplet.second, rightTriplet.third)
        } else {
            null
        }
        return when {
            left != null && right != null -> (left + right) / 2f
            left != null -> left
            else -> right
        }
    }

    fun horizontalDistance(a: Int, b: Int): Float? {
        val first = point(a) ?: return null
        val second = point(b) ?: return null
        return abs(first.x - second.x)
    }

    fun verticalDistance(a: Int, b: Int): Float? {
        val first = point(a) ?: return null
        val second = point(b) ?: return null
        return abs(first.y - second.y)
    }

    fun averageX(vararg indexes: Int): Float? = average(indexes.toList()) { index -> point(index)?.x }

    fun averageY(vararg indexes: Int): Float? = average(indexes.toList()) { index -> point(index)?.y }

    fun midpoint(indexA: Int, indexB: Int): Pair<Float, Float>? {
        val first = point(indexA) ?: return null
        val second = point(indexB) ?: return null
        return ((first.x + second.x) / 2f) to ((first.y + second.y) / 2f)
    }

    fun torsoAngleFromVertical(side: BodySide): Float? {
        val shoulderIndex = if (side == BodySide.LEFT) PoseLandmarkIndex.LEFT_SHOULDER else PoseLandmarkIndex.RIGHT_SHOULDER
        val hipIndex = if (side == BodySide.LEFT) PoseLandmarkIndex.LEFT_HIP else PoseLandmarkIndex.RIGHT_HIP
        val shoulder = point(shoulderIndex) ?: return null
        val hip = point(hipIndex) ?: return null
        val deltaX = shoulder.x - hip.x
        val deltaY = shoulder.y - hip.y
        val magnitude = sqrt(deltaX * deltaX + deltaY * deltaY)
        if (magnitude <= EPSILON) return null
        val verticalAlignment = abs(deltaY) / magnitude
        return Math.toDegrees(acos(verticalAlignment.coerceIn(0f, 1f).toDouble())).toFloat()
    }

    fun hipLineAngle(side: BodySide): Float? {
        val shoulderIndex = if (side == BodySide.LEFT) PoseLandmarkIndex.LEFT_SHOULDER else PoseLandmarkIndex.RIGHT_SHOULDER
        val hipIndex = if (side == BodySide.LEFT) PoseLandmarkIndex.LEFT_HIP else PoseLandmarkIndex.RIGHT_HIP
        val ankleIndex = if (side == BodySide.LEFT) PoseLandmarkIndex.LEFT_ANKLE else PoseLandmarkIndex.RIGHT_ANKLE
        return angle(shoulderIndex, hipIndex, ankleIndex)
    }

    fun kneeValgus(side: BodySide): Float? {
        val kneeIndex = if (side == BodySide.LEFT) PoseLandmarkIndex.LEFT_KNEE else PoseLandmarkIndex.RIGHT_KNEE
        val ankleIndex = if (side == BodySide.LEFT) PoseLandmarkIndex.LEFT_ANKLE else PoseLandmarkIndex.RIGHT_ANKLE
        val hipIndex = if (side == BodySide.LEFT) PoseLandmarkIndex.LEFT_HIP else PoseLandmarkIndex.RIGHT_HIP
        val knee = point(kneeIndex) ?: return null
        val ankle = point(ankleIndex) ?: return null
        val hip = point(hipIndex) ?: return null
        return abs((knee.x - ankle.x) - (hip.x - knee.x))
    }

    fun bodyCenterX(): Float? = averageX(
        PoseLandmarkIndex.LEFT_SHOULDER,
        PoseLandmarkIndex.RIGHT_SHOULDER,
        PoseLandmarkIndex.LEFT_HIP,
        PoseLandmarkIndex.RIGHT_HIP,
    )

    fun bodyCenterY(): Float? = averageY(
        PoseLandmarkIndex.LEFT_SHOULDER,
        PoseLandmarkIndex.RIGHT_SHOULDER,
        PoseLandmarkIndex.LEFT_HIP,
        PoseLandmarkIndex.RIGHT_HIP,
    )

    private fun average(indexes: List<Int>, selector: (Int) -> Float?): Float? {
        val values = indexes.mapNotNull(selector)
        if (values.isEmpty()) return null
        return values.sum() / values.size.toFloat()
    }
}

object PoseFeatureExtractor {
    fun fromFrame(frame: PoseTrackingFrame): PoseFeatureSnapshot {
        return PoseFeatureSnapshot(frame.toObservation())
    }
}

object PoseQualityGate {
    fun assess(
        profile: ExerciseCoachProfile,
        snapshot: PoseFeatureSnapshot,
    ): PoseQualityAssessment {
        if (!snapshot.observation.isTracking) {
            return PoseQualityAssessment(
                isReady = false,
                message = "Move back until MediaPipe can see your full body before coaching starts.",
            )
        }

        val visibleRequired = profile.requiredLandmarks.count { snapshot.isVisible(it) }
        val minimumVisible = max(2, (profile.requiredLandmarks.size * 0.6f).toInt())
        if (visibleRequired < minimumVisible) {
            return PoseQualityAssessment(
                isReady = false,
                message = "Keep the main joints for ${profile.family.displayName()} visible so the app can coach this exercise.",
            )
        }

        val centerX = snapshot.bodyCenterX()
        val centerY = snapshot.bodyCenterY()
        if (centerX == null || centerY == null) {
            return PoseQualityAssessment(
                isReady = false,
                message = "Center your body in the frame so the app can keep tracking your motion.",
            )
        }

        if (centerX !in 0.12f..0.88f || centerY !in 0.12f..0.88f) {
            return PoseQualityAssessment(
                isReady = false,
                message = "Center your body in the frame and keep your full movement visible.",
            )
        }

        return PoseQualityAssessment(
            isReady = true,
            message = "Pose quality is good enough for live coaching.",
        )
    }
}

object ExerciseRuleCatalog {
    fun profileFor(exercise: RecognizedExercise): ExerciseCoachProfile {
        return when (exercise.label) {
            "barbell biceps curl",
            "hammer curl",
            -> ExerciseCoachProfile(
                family = ExerciseFamily.BICEPS_CURL,
                supportTier = CoachingSupportTier.STRONG,
                requiredLandmarks = upperBodyArmLandmarks(),
                setupHint = "Place the front camera at chest height with your full upper body and elbows visible.",
                evidenceNote = "Strong V3 exercise. Coaching focuses on elbow range of motion and elbow drift.",
            )

            "bench press",
            "decline bench press",
            "incline bench press",
            -> ExerciseCoachProfile(
                family = ExerciseFamily.BENCH_PRESS,
                supportTier = CoachingSupportTier.EXPERIMENTAL,
                requiredLandmarks = torsoAndArmLandmarks(),
                setupHint = "Use the front camera from a front-side angle so your shoulders, elbows, and wrists stay visible.",
                evidenceNote = "Experimental V3 exercise. Front-camera occlusion from the bench and bar path can reduce reliability.",
            )

            "chest fly machine",
            -> ExerciseCoachProfile(
                family = ExerciseFamily.CHEST_FLY_MACHINE,
                supportTier = CoachingSupportTier.EXPERIMENTAL,
                requiredLandmarks = torsoAndArmLandmarks(),
                setupHint = "Place the front camera slightly to the side so the machine does not hide your elbows and wrists.",
                evidenceNote = "Experimental V3 exercise. Coaching uses shoulder and elbow surrogates rather than machine handle tracking.",
            )

            "deadlift",
            -> ExerciseCoachProfile(
                family = ExerciseFamily.DEADLIFT,
                supportTier = CoachingSupportTier.EXPERIMENTAL,
                requiredLandmarks = hingeLandmarks(),
                setupHint = "Use a diagonal front angle that keeps your shoulders, hips, knees, and ankles visible through the hinge.",
                evidenceNote = "Experimental V3 exercise. Coaching is limited to posture and hinge surrogates.",
            )

            "hip thrust",
            -> ExerciseCoachProfile(
                family = ExerciseFamily.HIP_THRUST,
                supportTier = CoachingSupportTier.EXPERIMENTAL,
                requiredLandmarks = floorExerciseLandmarks(),
                setupHint = "Place the front camera low and slightly off-center so your shoulders, hips, knees, and ankles stay visible.",
                evidenceNote = "Experimental V3 exercise. Bench and floor occlusion can reduce reliability.",
            )

            "lat pulldown",
            -> ExerciseCoachProfile(
                family = ExerciseFamily.LAT_PULL,
                supportTier = CoachingSupportTier.EXPERIMENTAL,
                requiredLandmarks = torsoAndArmLandmarks(),
                setupHint = "Use a front-side angle that keeps the bar path, elbows, and shoulders visible despite the machine frame.",
                evidenceNote = "Experimental V3 exercise. Machine hardware and seated posture can hide joints.",
            )

            "lateral raises",
            -> ExerciseCoachProfile(
                family = ExerciseFamily.LATERAL_RAISE,
                supportTier = CoachingSupportTier.STRONG,
                requiredLandmarks = torsoAndArmLandmarks(),
                setupHint = "Place the front camera at chest height with both shoulders, elbows, and wrists visible.",
                evidenceNote = "Strong V3 exercise. Coaching focuses on shoulder-height reach and elbow bend.",
            )

            "leg extension",
            -> ExerciseCoachProfile(
                family = ExerciseFamily.LEG_EXTENSION,
                supportTier = CoachingSupportTier.STRONG,
                requiredLandmarks = lowerBodyLandmarks(),
                setupHint = "Angle the front camera to keep your seated knee and ankle visible through the full extension.",
                evidenceNote = "Strong V3 exercise. Coaching focuses on start depth and near-straight extension without locking.",
            )

            "leg raises",
            -> ExerciseCoachProfile(
                family = ExerciseFamily.LEG_RAISE,
                supportTier = CoachingSupportTier.STRONG,
                requiredLandmarks = floorExerciseLandmarks(),
                setupHint = "Place the front camera low enough to keep your hips, knees, ankles, and shoulders visible.",
                evidenceNote = "Strong V3 exercise. Coaching focuses on leg height and knee bend.",
            )

            "plank",
            -> ExerciseCoachProfile(
                family = ExerciseFamily.PLANK,
                supportTier = CoachingSupportTier.STRONG,
                requiredLandmarks = floorExerciseLandmarks(),
                setupHint = "Use a front-side angle that clearly shows the line from your shoulders through your hips and ankles.",
                evidenceNote = "Strong V3 exercise. Coaching focuses on body-line alignment and hip position.",
            )

            "pull up",
            -> ExerciseCoachProfile(
                family = ExerciseFamily.PULL_UP,
                supportTier = CoachingSupportTier.EXPERIMENTAL,
                requiredLandmarks = torsoAndArmLandmarks(),
                setupHint = "Use a front-side angle with the bar overhead and both elbows clearly visible during the pull.",
                evidenceNote = "Experimental V3 exercise. Overhead position and bar occlusion can reduce reliability.",
            )

            "push up",
            -> ExerciseCoachProfile(
                family = ExerciseFamily.PUSH_UP,
                supportTier = CoachingSupportTier.STRONG,
                requiredLandmarks = floorExerciseLandmarks(),
                setupHint = "Use a front-side angle so your elbows, shoulders, hips, knees, and ankles stay visible through the full rep.",
                evidenceNote = "Strong V3 exercise. Coaching focuses on elbow depth and trunk alignment.",
            )

            "romanian deadlift",
            -> ExerciseCoachProfile(
                family = ExerciseFamily.ROMANIAN_DEADLIFT,
                supportTier = CoachingSupportTier.EXPERIMENTAL,
                requiredLandmarks = hingeLandmarks(),
                setupHint = "Use a diagonal front angle that keeps your torso, hips, knees, and ankles visible during the hip hinge.",
                evidenceNote = "Experimental V3 exercise. Coaching focuses on hinge posture and slight knee flexion.",
            )

            "russian twist",
            -> ExerciseCoachProfile(
                family = ExerciseFamily.RUSSIAN_TWIST,
                supportTier = CoachingSupportTier.STRONG,
                requiredLandmarks = torsoAndArmLandmarks() + lowerBodyLandmarks(),
                setupHint = "Place the front camera low enough to keep your shoulders, hips, knees, and ankles visible during the twist.",
                evidenceNote = "Strong V3 exercise. Coaching focuses on torso lean and controlled rotation.",
            )

            "shoulder press",
            -> ExerciseCoachProfile(
                family = ExerciseFamily.SHOULDER_PRESS,
                supportTier = CoachingSupportTier.STRONG,
                requiredLandmarks = torsoAndArmLandmarks(),
                setupHint = "Place the front camera at chest height with your elbows, wrists, and head visible overhead.",
                evidenceNote = "Strong V3 exercise. Coaching focuses on stacked forearms and overhead finish.",
            )

            "squat",
            -> ExerciseCoachProfile(
                family = ExerciseFamily.SQUAT,
                supportTier = CoachingSupportTier.STRONG,
                requiredLandmarks = lowerBodyLandmarks() + setOf(
                    PoseLandmarkIndex.LEFT_SHOULDER,
                    PoseLandmarkIndex.RIGHT_SHOULDER,
                ),
                setupHint = "Place the front camera far enough away to keep your shoulders, hips, knees, and ankles visible through the full squat.",
                evidenceNote = "Strong V3 exercise. Coaching focuses on depth, knee tracking, and torso position.",
            )

            "t bar row",
            -> ExerciseCoachProfile(
                family = ExerciseFamily.T_BAR_ROW,
                supportTier = CoachingSupportTier.EXPERIMENTAL,
                requiredLandmarks = hingeLandmarks() + setOf(
                    PoseLandmarkIndex.LEFT_ELBOW,
                    PoseLandmarkIndex.RIGHT_ELBOW,
                    PoseLandmarkIndex.LEFT_WRIST,
                    PoseLandmarkIndex.RIGHT_WRIST,
                ),
                setupHint = "Use a diagonal front angle that keeps your torso hinge and elbows visible despite the machine or handle.",
                evidenceNote = "Experimental V3 exercise. Coaching focuses on hinge posture and elbow path.",
            )

            "tricep dips",
            -> ExerciseCoachProfile(
                family = ExerciseFamily.TRICEP_DIPS,
                supportTier = CoachingSupportTier.EXPERIMENTAL,
                requiredLandmarks = torsoAndArmLandmarks(),
                setupHint = "Use a front-side angle that keeps your shoulders, elbows, and wrists visible during the dip.",
                evidenceNote = "Experimental V3 exercise. Coaching focuses on elbow depth and shoulder position.",
            )

            "tricep pushdown",
            -> ExerciseCoachProfile(
                family = ExerciseFamily.TRICEP_PUSHDOWN,
                supportTier = CoachingSupportTier.STRONG,
                requiredLandmarks = torsoAndArmLandmarks(),
                setupHint = "Place the front camera at chest height so your shoulders, elbows, and wrists stay visible at your sides.",
                evidenceNote = "Strong V3 exercise. Coaching focuses on elbow extension and elbow control.",
            )

            else -> ExerciseCoachProfile(
                family = ExerciseFamily.SQUAT,
                supportTier = CoachingSupportTier.EXPERIMENTAL,
                requiredLandmarks = lowerBodyLandmarks(),
                setupHint = "Keep your full body visible so the app can coach the selected exercise.",
                evidenceNote = "Fallback profile. Additional calibration is still needed for this exercise.",
            )
        }
    }

    private fun upperBodyArmLandmarks(): Set<Int> = setOf(
        PoseLandmarkIndex.LEFT_SHOULDER,
        PoseLandmarkIndex.RIGHT_SHOULDER,
        PoseLandmarkIndex.LEFT_ELBOW,
        PoseLandmarkIndex.RIGHT_ELBOW,
        PoseLandmarkIndex.LEFT_WRIST,
        PoseLandmarkIndex.RIGHT_WRIST,
        PoseLandmarkIndex.LEFT_HIP,
        PoseLandmarkIndex.RIGHT_HIP,
    )

    private fun torsoAndArmLandmarks(): Set<Int> = upperBodyArmLandmarks() + setOf(
        PoseLandmarkIndex.NOSE,
    )

    private fun lowerBodyLandmarks(): Set<Int> = setOf(
        PoseLandmarkIndex.LEFT_HIP,
        PoseLandmarkIndex.RIGHT_HIP,
        PoseLandmarkIndex.LEFT_KNEE,
        PoseLandmarkIndex.RIGHT_KNEE,
        PoseLandmarkIndex.LEFT_ANKLE,
        PoseLandmarkIndex.RIGHT_ANKLE,
    )

    private fun floorExerciseLandmarks(): Set<Int> = torsoAndArmLandmarks() + lowerBodyLandmarks()

    private fun hingeLandmarks(): Set<Int> = lowerBodyLandmarks() + setOf(
        PoseLandmarkIndex.LEFT_SHOULDER,
        PoseLandmarkIndex.RIGHT_SHOULDER,
        PoseLandmarkIndex.NOSE,
    )
}

class LiveExerciseCoach {
    fun evaluate(
        exercise: RecognizedExercise,
        snapshot: PoseFeatureSnapshot,
    ): CoachingEvaluation {
        val profile = ExerciseRuleCatalog.profileFor(exercise)
        val quality = PoseQualityGate.assess(profile, snapshot)
        if (!quality.isReady) {
            return CoachingEvaluation(
                supportTier = profile.supportTier,
                setupHint = profile.setupHint,
                evidenceNote = profile.evidenceNote,
                cue = null,
                poseQualityMessage = quality.message,
                statusMessage = quality.message,
                isExperimental = profile.supportTier == CoachingSupportTier.EXPERIMENTAL,
            )
        }

        val cue = when (profile.family) {
            ExerciseFamily.BICEPS_CURL -> bicepsCurlCue(snapshot)
            ExerciseFamily.BENCH_PRESS -> benchPressCue(snapshot)
            ExerciseFamily.CHEST_FLY_MACHINE -> chestFlyCue(snapshot)
            ExerciseFamily.DEADLIFT -> deadliftCue(snapshot)
            ExerciseFamily.HIP_THRUST -> hipThrustCue(snapshot)
            ExerciseFamily.LAT_PULL -> latPullCue(snapshot)
            ExerciseFamily.LATERAL_RAISE -> lateralRaiseCue(snapshot)
            ExerciseFamily.LEG_EXTENSION -> legExtensionCue(snapshot)
            ExerciseFamily.LEG_RAISE -> legRaiseCue(snapshot)
            ExerciseFamily.PLANK -> plankCue(snapshot)
            ExerciseFamily.PULL_UP -> pullUpCue(snapshot)
            ExerciseFamily.PUSH_UP -> pushUpCue(snapshot)
            ExerciseFamily.ROMANIAN_DEADLIFT -> romanianDeadliftCue(snapshot)
            ExerciseFamily.RUSSIAN_TWIST -> russianTwistCue(snapshot)
            ExerciseFamily.SHOULDER_PRESS -> shoulderPressCue(snapshot)
            ExerciseFamily.SQUAT -> squatCue(snapshot)
            ExerciseFamily.T_BAR_ROW -> tBarRowCue(snapshot)
            ExerciseFamily.TRICEP_DIPS -> tricepDipsCue(snapshot)
            ExerciseFamily.TRICEP_PUSHDOWN -> tricepPushdownCue(snapshot)
        }

        val statusMessage = cue?.message ?: if (profile.supportTier == CoachingSupportTier.EXPERIMENTAL) {
            "Experimental coaching is active. Keep the recommended camera angle and use cues as low-confidence guidance."
        } else {
            "Good alignment detected. Keep moving with control."
        }

        return CoachingEvaluation(
            supportTier = profile.supportTier,
            setupHint = profile.setupHint,
            evidenceNote = profile.evidenceNote,
            cue = cue,
            poseQualityMessage = null,
            statusMessage = statusMessage,
            isExperimental = profile.supportTier == CoachingSupportTier.EXPERIMENTAL,
        )
    }

    private fun bicepsCurlCue(snapshot: PoseFeatureSnapshot): ExerciseCue? {
        val elbowAngle = snapshot.angleForSide(LEFT_ELBOW_ANGLE, RIGHT_ELBOW_ANGLE) ?: return null
        val elbowDrift = max(
            snapshot.horizontalDistance(PoseLandmarkIndex.LEFT_ELBOW, PoseLandmarkIndex.LEFT_HIP) ?: 0f,
            snapshot.horizontalDistance(PoseLandmarkIndex.RIGHT_ELBOW, PoseLandmarkIndex.RIGHT_HIP) ?: 0f,
        )
        return when {
            elbowDrift > 0.20f -> cue("curl_elbows_in", "Keep your elbows closer to your ribs during the curl.", 1)
            elbowAngle > 95f && elbowAngle < 150f -> cue("curl_finish", "Curl higher so your elbows bend more at the top.", 2)
            else -> null
        }
    }

    private fun benchPressCue(snapshot: PoseFeatureSnapshot): ExerciseCue? {
        val elbowAngle = snapshot.angleForSide(LEFT_ELBOW_ANGLE, RIGHT_ELBOW_ANGLE) ?: return null
        return when {
            elbowAngle > 100f && elbowAngle < 145f -> cue("bench_depth", "Lower with control until your elbows reach about 90 degrees if that feels comfortable.", 1)
            else -> null
        }
    }

    private fun chestFlyCue(snapshot: PoseFeatureSnapshot): ExerciseCue? {
        val elbowAngle = snapshot.angleForSide(LEFT_ELBOW_ANGLE, RIGHT_ELBOW_ANGLE) ?: return null
        return if (elbowAngle > 170f) {
            cue("fly_soft_elbows", "Keep a slight bend in your elbows and hold that shape through the fly.", 1)
        } else {
            null
        }
    }

    private fun deadliftCue(snapshot: PoseFeatureSnapshot): ExerciseCue? {
        val torsoAngle = bestTorsoAngle(snapshot) ?: return null
        return if (torsoAngle > 65f) {
            cue("deadlift_chest", "Keep your chest taller and hinge from the hips instead of folding through the upper body.", 1)
        } else {
            null
        }
    }

    private fun hipThrustCue(snapshot: PoseFeatureSnapshot): ExerciseCue? {
        val hipAngle = snapshot.hipLineAngle(bestVisibleSide(snapshot, hipsAndAnkles()) ?: return null) ?: return null
        val kneeAngle = snapshot.angleForSide(LEFT_KNEE_ANGLE, RIGHT_KNEE_ANGLE) ?: return null
        return when {
            hipAngle < 160f -> cue("hip_thrust_height", "Drive your hips higher until your torso and thighs are closer to a straight line.", 1)
            kneeAngle < 75f || kneeAngle > 110f -> cue("hip_thrust_foot_position", "Adjust your foot position so your knees stay around 90 degrees at the top.", 2)
            else -> null
        }
    }

    private fun latPullCue(snapshot: PoseFeatureSnapshot): ExerciseCue? {
        val elbowAngle = snapshot.angleForSide(LEFT_ELBOW_ANGLE, RIGHT_ELBOW_ANGLE) ?: return null
        return if (elbowAngle > 120f) {
            cue("lat_pull_elbows", "Drive your elbows down toward your sides and finish the pull with more control.", 1)
        } else {
            null
        }
    }

    private fun lateralRaiseCue(snapshot: PoseFeatureSnapshot): ExerciseCue? {
        val elbowAngle = snapshot.angleForSide(LEFT_ELBOW_ANGLE, RIGHT_ELBOW_ANGLE) ?: return null
        val averageElbowY = snapshot.averageY(PoseLandmarkIndex.LEFT_ELBOW, PoseLandmarkIndex.RIGHT_ELBOW) ?: return null
        val averageShoulderY = snapshot.averageY(PoseLandmarkIndex.LEFT_SHOULDER, PoseLandmarkIndex.RIGHT_SHOULDER) ?: return null
        return when {
            elbowAngle > 165f -> cue("lateral_raise_bend", "Keep a slight bend in your elbows instead of locking your arms.", 1)
            averageElbowY > averageShoulderY + 0.04f -> cue("lateral_raise_height", "Raise until your elbows reach shoulder height with control.", 2)
            else -> null
        }
    }

    private fun legExtensionCue(snapshot: PoseFeatureSnapshot): ExerciseCue? {
        val kneeAngle = snapshot.angleForSide(LEFT_KNEE_ANGLE, RIGHT_KNEE_ANGLE) ?: return null
        return when {
            kneeAngle < 155f -> cue("leg_extension_finish", "Extend closer to straight at the top, but do not lock your knee.", 1)
            kneeAngle > 120f -> cue("leg_extension_start", "Start each rep with a deeper bend so your knee begins closer to 90 degrees.", 2)
            else -> null
        }
    }

    private fun legRaiseCue(snapshot: PoseFeatureSnapshot): ExerciseCue? {
        val side = bestVisibleSide(snapshot, hipsAndAnkles()) ?: return null
        val hipAngle = snapshot.angle(
            if (side == BodySide.LEFT) PoseLandmarkIndex.LEFT_SHOULDER else PoseLandmarkIndex.RIGHT_SHOULDER,
            if (side == BodySide.LEFT) PoseLandmarkIndex.LEFT_HIP else PoseLandmarkIndex.RIGHT_HIP,
            if (side == BodySide.LEFT) PoseLandmarkIndex.LEFT_ANKLE else PoseLandmarkIndex.RIGHT_ANKLE,
        ) ?: return null
        val kneeAngle = snapshot.angleForSide(LEFT_KNEE_ANGLE, RIGHT_KNEE_ANGLE) ?: return null
        return when {
            kneeAngle < 160f -> cue("leg_raise_knees", "Keep your legs straighter as you raise them.", 1)
            hipAngle > 95f -> cue("leg_raise_height", "Lift your legs higher and control the top position.", 2)
            else -> null
        }
    }

    private fun plankCue(snapshot: PoseFeatureSnapshot): ExerciseCue? {
        val side = bestVisibleSide(snapshot, floorBodyLine()) ?: return null
        val hipAngle = snapshot.hipLineAngle(side) ?: return null
        val shoulderIndex = if (side == BodySide.LEFT) PoseLandmarkIndex.LEFT_SHOULDER else PoseLandmarkIndex.RIGHT_SHOULDER
        val hipIndex = if (side == BodySide.LEFT) PoseLandmarkIndex.LEFT_HIP else PoseLandmarkIndex.RIGHT_HIP
        val shoulderY = snapshot.point(shoulderIndex)?.y ?: return null
        val hipY = snapshot.point(hipIndex)?.y ?: return null
        return when {
            hipAngle < 165f && hipY < shoulderY - 0.04f -> cue("plank_hips_high", "Lower your hips slightly so your body forms a straighter line.", 1)
            hipAngle < 165f && hipY > shoulderY + 0.05f -> cue("plank_hips_low", "Lift your hips slightly and brace your core to avoid sagging.", 1)
            else -> null
        }
    }

    private fun pullUpCue(snapshot: PoseFeatureSnapshot): ExerciseCue? {
        val elbowAngle = snapshot.angleForSide(LEFT_ELBOW_ANGLE, RIGHT_ELBOW_ANGLE) ?: return null
        return if (elbowAngle > 120f) {
            cue("pull_up_finish", "Pull your elbows down and back with more control before lowering again.", 1)
        } else {
            null
        }
    }

    private fun pushUpCue(snapshot: PoseFeatureSnapshot): ExerciseCue? {
        val elbowAngle = snapshot.angleForSide(LEFT_ELBOW_ANGLE, RIGHT_ELBOW_ANGLE) ?: return null
        val side = bestVisibleSide(snapshot, floorBodyLine()) ?: return null
        val hipAngle = snapshot.hipLineAngle(side) ?: return null
        val shoulderIndex = if (side == BodySide.LEFT) PoseLandmarkIndex.LEFT_SHOULDER else PoseLandmarkIndex.RIGHT_SHOULDER
        val hipIndex = if (side == BodySide.LEFT) PoseLandmarkIndex.LEFT_HIP else PoseLandmarkIndex.RIGHT_HIP
        val shoulderY = snapshot.point(shoulderIndex)?.y ?: return null
        val hipY = snapshot.point(hipIndex)?.y ?: return null
        return when {
            hipAngle < 165f && hipY > shoulderY + 0.05f -> cue("push_up_hips_low", "Brace your core and keep your hips from sagging.", 1)
            hipAngle < 165f && hipY < shoulderY - 0.04f -> cue("push_up_hips_high", "Lower your hips slightly to keep a straighter push-up line.", 1)
            elbowAngle > 95f && elbowAngle < 145f -> cue("push_up_depth", "Please go deeper until your elbows reach about 90 degrees.", 2)
            else -> null
        }
    }

    private fun romanianDeadliftCue(snapshot: PoseFeatureSnapshot): ExerciseCue? {
        val torsoAngle = bestTorsoAngle(snapshot) ?: return null
        val kneeAngle = snapshot.angleForSide(LEFT_KNEE_ANGLE, RIGHT_KNEE_ANGLE) ?: return null
        return when {
            kneeAngle < 145f -> cue("rdl_knee_bend", "Keep only a slight knee bend and hinge more through the hips.", 1)
            torsoAngle > 70f -> cue("rdl_neutral_spine", "Keep your chest up and spine neutral while the hips move back.", 2)
            else -> null
        }
    }

    private fun russianTwistCue(snapshot: PoseFeatureSnapshot): ExerciseCue? {
        val torsoAngle = bestTorsoAngle(snapshot) ?: return null
        return if (torsoAngle < 30f) {
            cue("russian_twist_lean", "Lean back a little more and keep your spine long while you rotate.", 1)
        } else {
            null
        }
    }

    private fun shoulderPressCue(snapshot: PoseFeatureSnapshot): ExerciseCue? {
        val elbowAngle = snapshot.angleForSide(LEFT_ELBOW_ANGLE, RIGHT_ELBOW_ANGLE) ?: return null
        val wristStackError = max(
            snapshot.horizontalDistance(PoseLandmarkIndex.LEFT_WRIST, PoseLandmarkIndex.LEFT_ELBOW) ?: 0f,
            snapshot.horizontalDistance(PoseLandmarkIndex.RIGHT_WRIST, PoseLandmarkIndex.RIGHT_ELBOW) ?: 0f,
        )
        return when {
            wristStackError > 0.12f -> cue("shoulder_press_stack", "Keep your wrists stacked more directly over your elbows.", 1)
            elbowAngle < 155f -> cue("shoulder_press_finish", "Press higher and finish with straighter arms overhead.", 2)
            else -> null
        }
    }

    private fun squatCue(snapshot: PoseFeatureSnapshot): ExerciseCue? {
        val kneeAngle = snapshot.angleForSide(LEFT_KNEE_ANGLE, RIGHT_KNEE_ANGLE) ?: return null
        val torsoAngle = bestTorsoAngle(snapshot) ?: return null
        val valgus = listOfNotNull(
            snapshot.kneeValgus(BodySide.LEFT),
            snapshot.kneeValgus(BodySide.RIGHT),
        ).maxOrNull() ?: 0f
        return when {
            kneeAngle < 165f && kneeAngle > 105f -> cue("squat_depth", "Go deeper until your squat reaches a stronger bottom position.", 1)
            valgus > 0.08f -> cue("squat_knees", "Keep your knees tracking over your toes as you squat.", 2)
            torsoAngle > 28f -> cue("squat_chest", "Keep your chest taller and avoid leaning too far forward.", 3)
            else -> null
        }
    }

    private fun tBarRowCue(snapshot: PoseFeatureSnapshot): ExerciseCue? {
        val torsoAngle = bestTorsoAngle(snapshot) ?: return null
        return if (torsoAngle > 65f) {
            cue("t_bar_row_hinge", "Hold a stronger hip hinge and keep your chest from dropping during the row.", 1)
        } else {
            null
        }
    }

    private fun tricepDipsCue(snapshot: PoseFeatureSnapshot): ExerciseCue? {
        val elbowAngle = snapshot.angleForSide(LEFT_ELBOW_ANGLE, RIGHT_ELBOW_ANGLE) ?: return null
        return when {
            elbowAngle < 90f -> cue("dips_depth", "Do not drop lower than about 90 degrees at the elbow.", 1)
            elbowAngle > 130f -> cue("dips_finish", "Lower with more control so you reach a fuller dip range.", 2)
            else -> null
        }
    }

    private fun tricepPushdownCue(snapshot: PoseFeatureSnapshot): ExerciseCue? {
        val elbowAngle = snapshot.angleForSide(LEFT_ELBOW_ANGLE, RIGHT_ELBOW_ANGLE) ?: return null
        val elbowDrift = max(
            snapshot.horizontalDistance(PoseLandmarkIndex.LEFT_ELBOW, PoseLandmarkIndex.LEFT_HIP) ?: 0f,
            snapshot.horizontalDistance(PoseLandmarkIndex.RIGHT_ELBOW, PoseLandmarkIndex.RIGHT_HIP) ?: 0f,
        )
        return when {
            elbowDrift > 0.16f -> cue("pushdown_elbows", "Keep your elbows tucked closer to your sides.", 1)
            elbowAngle < 165f -> cue("pushdown_finish", "Finish by straightening your elbows more at the bottom.", 2)
            else -> null
        }
    }

    private fun bestTorsoAngle(snapshot: PoseFeatureSnapshot): Float? {
        val left = snapshot.torsoAngleFromVertical(BodySide.LEFT)
        val right = snapshot.torsoAngleFromVertical(BodySide.RIGHT)
        return when {
            left != null && right != null -> (left + right) / 2f
            left != null -> left
            else -> right
        }
    }

    private fun bestVisibleSide(
        snapshot: PoseFeatureSnapshot,
        requiredIndexes: Set<Int>,
    ): BodySide? {
        val leftVisibility = requiredIndexes.filter { it.isLeftSideIndex() }.sumOf { snapshot.visibility(it).toDouble() }
        val rightVisibility = requiredIndexes.filter { it.isRightSideIndex() }.sumOf { snapshot.visibility(it).toDouble() }
        return when {
            leftVisibility <= 0.0 && rightVisibility <= 0.0 -> null
            leftVisibility >= rightVisibility -> BodySide.LEFT
            else -> BodySide.RIGHT
        }
    }

    private fun hipsAndAnkles(): Set<Int> = setOf(
        PoseLandmarkIndex.LEFT_SHOULDER,
        PoseLandmarkIndex.RIGHT_SHOULDER,
        PoseLandmarkIndex.LEFT_HIP,
        PoseLandmarkIndex.RIGHT_HIP,
        PoseLandmarkIndex.LEFT_ANKLE,
        PoseLandmarkIndex.RIGHT_ANKLE,
    )

    private fun floorBodyLine(): Set<Int> = hipsAndAnkles()

    private fun cue(
        id: String,
        message: String,
        priority: Int,
    ): ExerciseCue = ExerciseCue(id = id, message = message, priority = priority)
}

object CuePrioritizer {
    private const val SWITCH_COOLDOWN_MS = 1_200L

    fun choose(
        previousState: CueState,
        candidate: ExerciseCue?,
        timestampMs: Long,
    ): CueState {
        val previousCue = previousState.cue
        if (candidate == null) {
            return if (previousCue != null && timestampMs - previousState.shownAtMs < SWITCH_COOLDOWN_MS) {
                previousState
            } else {
                CueState()
            }
        }

        if (previousCue == null) {
            return CueState(candidate, timestampMs)
        }

        if (previousCue.id == candidate.id) {
            return CueState(candidate, previousState.shownAtMs)
        }

        return if (timestampMs - previousState.shownAtMs >= SWITCH_COOLDOWN_MS) {
            CueState(candidate, timestampMs)
        } else {
            previousState
        }
    }
}

fun PoseTrackingFrame.toObservation(): PoseObservation {
    val normalizedPoints = landmarks.mapIndexed { index, landmark ->
        index to PosePoint(
            x = landmark.x(),
            y = landmark.y(),
            z = landmark.z(),
            visibility = landmark.visibility().orElse(1f),
            presence = landmark.presence().orElse(1f),
        )
    }.toMap()
    val worldPointsMap = worldLandmarks.mapIndexed { index, landmark ->
        index to WorldPosePoint(
            x = landmark.x(),
            y = landmark.y(),
            z = landmark.z(),
            visibility = landmark.visibility().orElse(1f),
            presence = landmark.presence().orElse(1f),
        )
    }.toMap()
    return PoseObservation(
        points = normalizedPoints,
        worldPoints = worldPointsMap,
        timestampMs = timestampMs,
        isTracking = isTracking,
        statusMessage = statusMessage,
    )
}

object PoseLandmarkIndex {
    const val NOSE = 0
    const val LEFT_SHOULDER = 11
    const val RIGHT_SHOULDER = 12
    const val LEFT_ELBOW = 13
    const val RIGHT_ELBOW = 14
    const val LEFT_WRIST = 15
    const val RIGHT_WRIST = 16
    const val LEFT_HIP = 23
    const val RIGHT_HIP = 24
    const val LEFT_KNEE = 25
    const val RIGHT_KNEE = 26
    const val LEFT_ANKLE = 27
    const val RIGHT_ANKLE = 28
}

private fun ExerciseFamily.displayName(): String = name.lowercase().replace('_', ' ')

private fun Int.isLeftSideIndex(): Boolean = this in setOf(
    PoseLandmarkIndex.LEFT_SHOULDER,
    PoseLandmarkIndex.LEFT_ELBOW,
    PoseLandmarkIndex.LEFT_WRIST,
    PoseLandmarkIndex.LEFT_HIP,
    PoseLandmarkIndex.LEFT_KNEE,
    PoseLandmarkIndex.LEFT_ANKLE,
)

private fun Int.isRightSideIndex(): Boolean = this in setOf(
    PoseLandmarkIndex.RIGHT_SHOULDER,
    PoseLandmarkIndex.RIGHT_ELBOW,
    PoseLandmarkIndex.RIGHT_WRIST,
    PoseLandmarkIndex.RIGHT_HIP,
    PoseLandmarkIndex.RIGHT_KNEE,
    PoseLandmarkIndex.RIGHT_ANKLE,
)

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

private const val DEFAULT_VISIBILITY_THRESHOLD = 0.55f
private const val EPSILON = 1e-5f
