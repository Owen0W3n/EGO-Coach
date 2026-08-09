package com.example.capstone_project.recognition

object RecognitionDecisionEngine {
    const val WINDOW_DURATION_MS = 1_500L
    const val FRAMES_PER_WINDOW = 16
    const val OFFLINE_SAMPLE_FRAME_COUNT = 16
    private const val LIVE_RECENT_WINDOWS = 3
    private const val LIVE_REQUIRED_MATCHING_WINDOWS = 2

    fun decideLive(predictions: List<WindowPrediction>): RecognitionDecision {
        if (predictions.size < LIVE_RECENT_WINDOWS) {
            return RecognitionDecision(
                dominantExercise = null,
                confidence = 0f,
                isUnknown = true,
                reason = "Collecting at least three recent windows for a live decision.",
            )
        }

        val lastWindows = predictions.takeLast(LIVE_RECENT_WINDOWS)
        val groupedByExercise = lastWindows
            .filter { it.topExercise != null }
            .groupBy { it.topExercise!!.id }
        val candidateGroup = groupedByExercise.maxByOrNull { (_, windows) -> windows.size }?.value.orEmpty()
        val candidate = candidateGroup.firstOrNull()?.topExercise
        if (candidate == null) {
            return RecognitionDecision(
                dominantExercise = null,
                confidence = 0f,
                isUnknown = true,
                reason = "No supported exercise was recognized across the recent live windows.",
            )
        }

        if (candidateGroup.size < LIVE_REQUIRED_MATCHING_WINDOWS) {
            return RecognitionDecision(
                dominantExercise = null,
                confidence = candidateGroup.map { it.topConfidence }.average().toFloat(),
                isUnknown = true,
                reason = "Waiting for at least two of the last three windows to agree on the same exercise.",
            )
        }

        val averageConfidence = candidateGroup.map { it.topConfidence }.average().toFloat()
        return RecognitionDecision(
            dominantExercise = candidate,
            confidence = averageConfidence,
            isUnknown = false,
            reason = "At least two of the last three live windows agreed on the same exercise.",
        )
    }

    fun emptyOfflineResult(
        reason: String = "No analyzable frames were produced from the selected video.",
    ): RecognitionResult {
        return RecognitionResult(
            decision = RecognitionDecision(
                dominantExercise = null,
                confidence = 0f,
                isUnknown = true,
                reason = reason,
            ),
            windowPredictions = emptyList(),
            analyzedWindowCount = 0,
            validWindowCount = 0,
            dominantCoverage = 0f,
            averageWinningConfidence = 0f,
            sampledFrameCount = 0,
            debugTimeline = emptyList(),
        )
    }

    fun decideOffline(
        clipPrediction: WindowPrediction?,
        sampledFrameTimestampsMs: List<Long>,
    ): RecognitionResult {
        if (clipPrediction == null || sampledFrameTimestampsMs.isEmpty()) {
            return emptyOfflineResult()
        }

        val sampledFrameCount = sampledFrameTimestampsMs.size
        val recognizedExercise = clipPrediction.topExercise
        val decision = if (recognizedExercise != null) {
            RecognitionDecision(
                dominantExercise = recognizedExercise,
                confidence = clipPrediction.topConfidence,
                isUnknown = false,
                reason = "The uploaded video was analyzed by uniformly sampling $sampledFrameCount frames across the full clip, applying softmax per frame, averaging probabilities, and selecting the top class.",
            )
        } else {
            RecognitionDecision(
                dominantExercise = null,
                confidence = 0f,
                isUnknown = true,
                reason = "The uploaded video was sampled uniformly across the full clip, but no supported exercise class was produced.",
            )
        }

        val label = recognizedExercise?.label ?: "unknown"
        val debugTimeline = sampledFrameTimestampsMs.mapIndexed { index, timestampMs ->
            "Sample ${index + 1}: ${timestampMs} ms"
        } + "Clip average: $label (${(clipPrediction.topConfidence * 100).toInt()}%)"

        return RecognitionResult(
            decision = decision,
            windowPredictions = listOf(clipPrediction),
            analyzedWindowCount = 1,
            validWindowCount = if (recognizedExercise != null) 1 else 0,
            dominantCoverage = if (recognizedExercise != null) 1f else 0f,
            averageWinningConfidence = clipPrediction.topConfidence,
            sampledFrameCount = sampledFrameCount,
            debugTimeline = debugTimeline,
        )
    }
}
