package com.example.capstone_project.video

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.inspector.frame.FrameExtractor
import com.example.capstone_project.recognition.ExerciseRecognitionEngine
import com.example.capstone_project.recognition.RecognitionDecisionEngine
import com.example.capstone_project.recognition.RecognitionResult
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import kotlin.math.max

@OptIn(UnstableApi::class)
class VideoAnalysisEngine(
    private val context: Context,
    private val recognitionEngine: ExerciseRecognitionEngine,
) {
    suspend fun analyzeVideo(uri: Uri): RecognitionResult {
        val durationMs = loadDurationMs(uri)
        if (durationMs <= 0L) {
            return RecognitionDecisionEngine.emptyOfflineResult(
                reason = "The selected video duration could not be read for full-clip sampling.",
            )
        }

        return Executors.newSingleThreadExecutor().asCoroutineDispatcher().use { dispatcher ->
            withContext(dispatcher) {
                val sampledFrameTimestampsMs = mutableListOf<Long>()
                val requestedTimestamps = sampleClipTimestamps(
                    durationMs = durationMs,
                    sampleCount = RecognitionDecisionEngine.OFFLINE_SAMPLE_FRAME_COUNT,
                )
                FrameExtractor.Builder(context, MediaItem.fromUri(uri)).build().use { extractor ->
                    val bitmaps = mutableListOf<Bitmap>()
                    try {
                        requestedTimestamps.forEach { timestampMs ->
                            val frame = extractor.getFrame(timestampMs).get()
                            sampledFrameTimestampsMs += frame.presentationTimeMs
                            bitmaps += frame.bitmap
                        }
                        val clipPrediction = recognitionEngine.analyzeClipSample(
                            frames = bitmaps,
                            clipDurationMs = durationMs,
                        )
                        RecognitionDecisionEngine.decideOffline(
                            clipPrediction = clipPrediction,
                            sampledFrameTimestampsMs = sampledFrameTimestampsMs,
                        )
                    } finally {
                        bitmaps.forEach { bitmap ->
                            if (!bitmap.isRecycled) {
                                bitmap.recycle()
                            }
                        }
                    }
                }
            }
        }
    }

    private suspend fun loadDurationMs(uri: Uri): Long = withContext(kotlinx.coroutines.Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } finally {
            retriever.release()
        }
    }

    private fun sampleClipTimestamps(
        durationMs: Long,
        sampleCount: Int,
    ): List<Long> {
        if (sampleCount <= 0) return emptyList()
        val clipDuration = max(1L, durationMs)
        if (sampleCount == 1) return listOf(0L)

        val maxTimestampMs = max(0L, clipDuration - 1L)
        val interval = maxTimestampMs.toDouble() / (sampleCount - 1).toDouble()
        return List(sampleCount) { index ->
            val rawTimestamp = (interval * index).toLong()
            rawTimestamp.coerceAtMost(maxTimestampMs)
        }
    }
}
