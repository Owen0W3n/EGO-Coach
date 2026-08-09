package com.example.capstone_project.recognition

enum class AppMode {
    REAL_TIME_TRACKER,
    WORKOUT_ANALYZER,
    WORKOUT_PLANNER,
}

data class RecognizedExercise(
    val id: Int,
    val label: String,
)

data class PreprocessConfig(
    val colorSpace: String,
    val inputDType: String,
    val inputLayout: String,
    val inputShape: LongArray,
    val resizeShortSide: Int,
    val centerCrop: Int,
    val normalizeMean: FloatArray,
    val normalizeStd: FloatArray,
)

data class ModelAssetConfig(
    val modelAssetName: String,
    val labelsAssetName: String,
    val preprocessAssetName: String,
    val exportSummaryAssetName: String,
    val backend: String,
    val precision: String,
    val exercises: List<RecognizedExercise>,
    val preprocessConfig: PreprocessConfig,
    val runtimeVersion: String?,
    val runtimeVersionConfirmed: Boolean,
    val runtimeVersionNote: String?,
)

data class WindowPrediction(
    val startTimestampMs: Long,
    val endTimestampMs: Long,
    val topExercise: RecognizedExercise?,
    val topConfidence: Float,
    val probabilities: FloatArray,
) {
    val isConfident: Boolean
        get() = topExercise != null
}

data class RecognitionDecision(
    val dominantExercise: RecognizedExercise?,
    val confidence: Float,
    val isUnknown: Boolean,
    val reason: String,
)

data class RecognitionResult(
    val decision: RecognitionDecision,
    val windowPredictions: List<WindowPrediction>,
    val analyzedWindowCount: Int,
    val validWindowCount: Int,
    val dominantCoverage: Float,
    val averageWinningConfidence: Float,
    val sampledFrameCount: Int,
    val debugTimeline: List<String>,
)
