package com.example.capstone_project.video

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.inspector.frame.FrameExtractor
import com.example.capstone_project.coaching.CoachingSupportTier
import com.example.capstone_project.coaching.CuePrioritizer
import com.example.capstone_project.coaching.CueState
import com.example.capstone_project.coaching.ExerciseRuleCatalog
import com.example.capstone_project.coaching.LiveExerciseCoach
import com.example.capstone_project.coaching.PoseFeatureExtractor
import com.example.capstone_project.mediapipe.createPoseLandmarker
import com.example.capstone_project.mediapipe.toTrackingFrame
import com.example.capstone_project.recognition.RecognizedExercise
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import kotlin.math.max

enum class OfflineFeedbackKind {
    CUE,
    POSE_QUALITY,
    STABLE,
}

data class OfflineCoachingSummaryItem(
    val message: String,
    val totalDurationMs: Long,
    val kind: OfflineFeedbackKind,
)

data class OfflineTimelineEntry(
    val startTimestampMs: Long,
    val endTimestampMs: Long,
    val message: String,
    val kind: OfflineFeedbackKind,
)

data class OfflineCoachingResult(
    val exercise: RecognizedExercise,
    val supportTier: CoachingSupportTier,
    val setupHint: String,
    val evidenceNote: String,
    val isExperimental: Boolean,
    val summaryHeadline: String,
    val summarySupporting: String,
    val summaryItems: List<OfflineCoachingSummaryItem>,
    val timeline: List<OfflineTimelineEntry>,
    val analyzedSampleCount: Int,
    val poorPoseSampleRatio: Float,
    val poseQualityWarning: String?,
)

@OptIn(UnstableApi::class)
class VideoCoachingEngine(
    private val context: Context,
) {
    private val liveExerciseCoach = LiveExerciseCoach()

    suspend fun analyzeVideo(
        uri: Uri,
        exercise: RecognizedExercise,
    ): OfflineCoachingResult {
        val durationMs = loadDurationMs(uri)
        if (durationMs <= 0L) {
            throw IllegalStateException("The selected video duration could not be read for exercise feedback.")
        }

        val profile = ExerciseRuleCatalog.profileFor(exercise)
        val requestedTimestamps = sampleClipTimestamps(durationMs)
        if (requestedTimestamps.isEmpty()) {
            throw IllegalStateException("The selected video did not provide any timestamps for coaching analysis.")
        }

        return Executors.newSingleThreadExecutor().asCoroutineDispatcher().use { dispatcher ->
            withContext(dispatcher) {
                createPoseLandmarker(context, RunningMode.VIDEO).use { poseLandmarker ->
                    FrameExtractor.Builder(context, MediaItem.fromUri(uri)).build().use { extractor ->
                        val samples = mutableListOf<OfflineCoachingSample>()
                        var cueState = CueState()

                        requestedTimestamps.forEach { timestampMs ->
                            runCatching {
                                extractor.getFrame(timestampMs).get()
                            }.onSuccess { frame ->
                                val bitmap = frame.bitmap
                                try {
                                    val trackingFrame = detectPoseFrame(
                                        poseLandmarker = poseLandmarker,
                                        bitmap = bitmap,
                                        timestampMs = frame.presentationTimeMs,
                                    )
                                    val evaluation = liveExerciseCoach.evaluate(
                                        exercise = exercise,
                                        snapshot = PoseFeatureExtractor.fromFrame(trackingFrame),
                                    )
                                    val sample = when {
                                        evaluation.poseQualityMessage != null -> {
                                            cueState = CueState()
                                            OfflineCoachingSample(
                                                timestampMs = frame.presentationTimeMs,
                                                message = evaluation.poseQualityMessage,
                                                kind = OfflineFeedbackKind.POSE_QUALITY,
                                            )
                                        }

                                        else -> {
                                            cueState = CuePrioritizer.choose(
                                                previousState = cueState,
                                                candidate = evaluation.cue,
                                                timestampMs = frame.presentationTimeMs,
                                            )
                                            val chosenCue = cueState.cue
                                            if (chosenCue != null) {
                                                OfflineCoachingSample(
                                                    timestampMs = frame.presentationTimeMs,
                                                    message = chosenCue.message,
                                                    kind = OfflineFeedbackKind.CUE,
                                                )
                                            } else {
                                                OfflineCoachingSample(
                                                    timestampMs = frame.presentationTimeMs,
                                                    message = evaluation.statusMessage,
                                                    kind = OfflineFeedbackKind.STABLE,
                                                )
                                            }
                                        }
                                    }
                                    samples += sample
                                } finally {
                                    if (!bitmap.isRecycled) {
                                        bitmap.recycle()
                                    }
                                }
                            }
                        }

                        if (samples.isEmpty()) {
                            throw IllegalStateException("No video frames could be analyzed for chosen-exercise feedback.")
                        }

                        OfflineCoachingAggregator.aggregate(
                            exercise = exercise,
                            supportTier = profile.supportTier,
                            setupHint = profile.setupHint,
                            evidenceNote = profile.evidenceNote,
                            samples = samples.sortedBy { it.timestampMs },
                            clipDurationMs = durationMs,
                        )
                    }
                }
            }
        }
    }

    private suspend fun loadDurationMs(uri: Uri): Long = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } finally {
            retriever.release()
        }
    }

    private fun detectPoseFrame(
        poseLandmarker: PoseLandmarker,
        bitmap: Bitmap,
        timestampMs: Long,
    ) = BitmapImageBuilder(bitmap).build().let { mpImage ->
        try {
            poseLandmarker.detectForVideo(mpImage, timestampMs).toTrackingFrame()
        } finally {
            mpImage.close()
        }
    }

    private fun sampleClipTimestamps(durationMs: Long): List<Long> {
        val clipDuration = max(1L, durationMs)
        val maxTimestampMs = max(0L, clipDuration - 1L)
        val denseSampleCount = ((maxTimestampMs / SAMPLE_INTERVAL_MS) + 1L).toInt()

        return if (denseSampleCount <= MAX_ANALYZED_SAMPLES) {
            List(denseSampleCount) { index ->
                (index.toLong() * SAMPLE_INTERVAL_MS).coerceAtMost(maxTimestampMs)
            }
        } else {
            if (MAX_ANALYZED_SAMPLES == 1) {
                listOf(0L)
            } else {
                val interval = maxTimestampMs.toDouble() / (MAX_ANALYZED_SAMPLES - 1).toDouble()
                List(MAX_ANALYZED_SAMPLES) { index ->
                    (interval * index).toLong().coerceAtMost(maxTimestampMs)
                }
            }
        }
    }

    companion object {
        private const val SAMPLE_INTERVAL_MS = 200L
        private const val MAX_ANALYZED_SAMPLES = 600
    }
}

internal data class OfflineCoachingSample(
    val timestampMs: Long,
    val message: String,
    val kind: OfflineFeedbackKind,
)

internal object OfflineCoachingAggregator {
    fun aggregate(
        exercise: RecognizedExercise,
        supportTier: CoachingSupportTier,
        setupHint: String,
        evidenceNote: String,
        samples: List<OfflineCoachingSample>,
        clipDurationMs: Long,
    ): OfflineCoachingResult {
        if (samples.isEmpty()) {
            throw IllegalArgumentException("Offline coaching aggregation requires at least one sample.")
        }

        val expandedTimeline = samples.mapIndexed { index, sample ->
            val nextTimestamp = samples.getOrNull(index + 1)?.timestampMs ?: clipDurationMs
            val safeEndTimestamp = max(sample.timestampMs, nextTimestamp)
            OfflineTimelineEntry(
                startTimestampMs = sample.timestampMs,
                endTimestampMs = safeEndTimestamp,
                message = sample.message,
                kind = sample.kind,
            )
        }

        val mergedTimeline = expandedTimeline.fold(mutableListOf<OfflineTimelineEntry>()) { acc, entry ->
            val previous = acc.lastOrNull()
            if (previous != null && previous.kind == entry.kind && previous.message == entry.message) {
                acc[acc.lastIndex] = previous.copy(endTimestampMs = max(previous.endTimestampMs, entry.endTimestampMs))
            } else {
                acc += entry
            }
            acc
        }

        val summaryItems = mergedTimeline
            .filter { it.kind != OfflineFeedbackKind.STABLE }
            .groupBy { it.kind to it.message }
            .map { (groupKey, entries) ->
                OfflineCoachingSummaryItem(
                    message = groupKey.second,
                    totalDurationMs = entries.sumOf { max(1L, it.endTimestampMs - it.startTimestampMs) },
                    kind = groupKey.first,
                )
            }
            .sortedByDescending { it.totalDurationMs }
            .take(3)

        val poorPoseSampleRatio = samples.count { it.kind == OfflineFeedbackKind.POSE_QUALITY }.toFloat() / samples.size.toFloat()
        val poseQualityWarning = if (poorPoseSampleRatio > POSE_QUALITY_WARNING_THRESHOLD) {
            "Pose quality was unreliable in more than 40% of the sampled timestamps. Re-record with your full body centered in frame for stronger feedback."
        } else {
            null
        }

        val summaryHeadline: String
        val summarySupporting: String
        if (poseQualityWarning != null) {
            summaryHeadline = "Feedback reliability is limited"
            summarySupporting = poseQualityWarning
        } else if (summaryItems.isEmpty()) {
            summaryHeadline = "Form looked stable"
            summarySupporting = "No repeated coaching cue stood out for ${exercise.label} in the sampled frames."
        } else {
            summaryHeadline = summaryItems.first().message
            summarySupporting = "These were the most sustained coaching issues across the sampled video for ${exercise.label}."
        }

        return OfflineCoachingResult(
            exercise = exercise,
            supportTier = supportTier,
            setupHint = setupHint,
            evidenceNote = evidenceNote,
            isExperimental = supportTier == CoachingSupportTier.EXPERIMENTAL,
            summaryHeadline = summaryHeadline,
            summarySupporting = summarySupporting,
            summaryItems = summaryItems,
            timeline = mergedTimeline,
            analyzedSampleCount = samples.size,
            poorPoseSampleRatio = poorPoseSampleRatio,
            poseQualityWarning = poseQualityWarning,
        )
    }

    private const val POSE_QUALITY_WARNING_THRESHOLD = 0.4f
}
