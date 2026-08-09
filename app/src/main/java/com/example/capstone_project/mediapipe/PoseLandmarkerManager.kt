package com.example.capstone_project.mediapipe

import android.content.Context
import android.graphics.Bitmap
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.framework.image.MPImage
import com.google.mediapipe.tasks.components.containers.Landmark
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarkerResult

data class PoseTrackingFrame(
    val landmarks: List<NormalizedLandmark> = emptyList(),
    val worldLandmarks: List<Landmark> = emptyList(),
    val timestampMs: Long = 0L,
    val isTracking: Boolean = false,
    val statusMessage: String = "MediaPipe pose tracker is ready.",
)

class PoseLandmarkerManager(
    context: Context,
    private val onPoseTracked: (PoseTrackingFrame) -> Unit,
    private val onError: (String) -> Unit,
) : AutoCloseable {
    private val poseLandmarker: PoseLandmarker

    init {
        poseLandmarker = createPoseLandmarker(
            context = context,
            runningMode = RunningMode.LIVE_STREAM,
            resultListener = this::handleResult,
            errorListener = this::handleError,
        )
    }

    fun trackPoseAsync(
        bitmap: Bitmap,
        timestampMs: Long,
    ) {
        val mpImage = BitmapImageBuilder(bitmap).build()
        poseLandmarker.detectAsync(mpImage, timestampMs)
    }

    private fun handleResult(
        result: PoseLandmarkerResult,
        inputImage: MPImage,
    ) {
        inputImage.close()
        onPoseTracked(result.toTrackingFrame())
    }

    private fun handleError(error: RuntimeException) {
        onError(error.message ?: "MediaPipe pose tracking failed on this frame.")
    }

    override fun close() {
        poseLandmarker.close()
    }

    companion object {
        internal const val MODEL_ASSET_NAME = "pose_landmarker_lite.task"
        internal const val MIN_DETECTION_CONFIDENCE = 0.5f
        internal const val MIN_PRESENCE_CONFIDENCE = 0.5f
        internal const val MIN_TRACKING_CONFIDENCE = 0.5f
    }
}

internal fun createPoseLandmarker(
    context: Context,
    runningMode: RunningMode,
    resultListener: ((PoseLandmarkerResult, MPImage) -> Unit)? = null,
    errorListener: ((RuntimeException) -> Unit)? = null,
): PoseLandmarker {
    val baseOptions = BaseOptions.builder()
        .setModelAssetPath(PoseLandmarkerManager.MODEL_ASSET_NAME)
        .build()

    val optionsBuilder = PoseLandmarker.PoseLandmarkerOptions.builder()
        .setBaseOptions(baseOptions)
        .setRunningMode(runningMode)
        .setNumPoses(1)
        .setMinPoseDetectionConfidence(PoseLandmarkerManager.MIN_DETECTION_CONFIDENCE)
        .setMinPosePresenceConfidence(PoseLandmarkerManager.MIN_PRESENCE_CONFIDENCE)
        .setMinTrackingConfidence(PoseLandmarkerManager.MIN_TRACKING_CONFIDENCE)
        .setOutputSegmentationMasks(false)

    if (runningMode == RunningMode.LIVE_STREAM) {
        if (resultListener != null) {
            optionsBuilder.setResultListener { result, inputImage ->
                resultListener(result, inputImage)
            }
        }
        if (errorListener != null) {
            optionsBuilder.setErrorListener { error ->
                errorListener(error)
            }
        }
    }

    return PoseLandmarker.createFromOptions(context, optionsBuilder.build())
}

internal fun PoseLandmarkerResult.toTrackingFrame(): PoseTrackingFrame {
    val landmarks = landmarks().firstOrNull().orEmpty()
    val worldLandmarks = worldLandmarks().firstOrNull().orEmpty()
    return if (landmarks.isEmpty()) {
        PoseTrackingFrame(
            timestampMs = timestampMs(),
            isTracking = false,
            statusMessage = "MediaPipe pose tracker did not find a full body in frame.",
        )
    } else {
        PoseTrackingFrame(
            landmarks = landmarks,
            worldLandmarks = worldLandmarks,
            timestampMs = timestampMs(),
            isTracking = true,
            statusMessage = "MediaPipe pose tracker is locked on the person in frame.",
        )
    }
}
