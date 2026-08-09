package com.example.capstone_project.recognition

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.pytorch.executorch.EValue
import org.pytorch.executorch.Module
import org.pytorch.executorch.Tensor
import java.io.File
import kotlin.math.exp
import kotlin.math.max

class ExerciseRecognitionEngine(
    private val context: Context,
) {
    private val loadMutex = Mutex()
    private var module: Module? = null
    private var modelAssetConfig: ModelAssetConfig? = null
    private var cachedModelPath: String? = null

    suspend fun ensureReady(): ModelAssetConfig = withContext(Dispatchers.IO) {
        loadMutex.withLock {
            val existingConfig = modelAssetConfig
            val existingModule = module
            if (existingConfig != null && existingModule != null) {
                return@withLock existingConfig
            }

            val loadedConfig = parseAssetConfig()
            val modelPath = copyAssetToFiles(loadedConfig.modelAssetName).absolutePath
            val loadedModule = Module.load(modelPath, LOAD_MODE_FILE, INFERENCE_THREADS)
            loadedModule.loadMethod(FORWARD_METHOD_NAME)

            cachedModelPath = modelPath
            modelAssetConfig = loadedConfig
            module = loadedModule
            loadedConfig
        }
    }

    suspend fun analyzeWindow(
        frames: List<Bitmap>,
        startTimestampMs: Long,
        endTimestampMs: Long,
    ): WindowPrediction = withContext(Dispatchers.Default) {
        analyzeFrameSequence(
            frames = frames,
            startTimestampMs = startTimestampMs,
            endTimestampMs = endTimestampMs,
        )
    }

    suspend fun analyzeClipSample(
        frames: List<Bitmap>,
        clipDurationMs: Long,
    ): WindowPrediction = withContext(Dispatchers.Default) {
        analyzeFrameSequence(
            frames = frames,
            startTimestampMs = 0L,
            endTimestampMs = clipDurationMs,
        )
    }

    private suspend fun analyzeFrameSequence(
        frames: List<Bitmap>,
        startTimestampMs: Long,
        endTimestampMs: Long,
    ): WindowPrediction {
        val config = ensureReady()
        if (frames.isEmpty()) {
            return WindowPrediction(
                startTimestampMs = startTimestampMs,
                endTimestampMs = endTimestampMs,
                topExercise = null,
                topConfidence = 0f,
                probabilities = FloatArray(config.exercises.size),
            )
        }

        val probabilities = FloatArray(config.exercises.size)
        frames.forEach { bitmap ->
            val frameScores = inferFrame(bitmap, config)
            for (index in probabilities.indices) {
                probabilities[index] += frameScores[index]
            }
        }
        for (index in probabilities.indices) {
            probabilities[index] /= frames.size
        }

        val topIndex = probabilities.indices.maxByOrNull { probabilities[it] }
        val topConfidence = topIndex?.let { probabilities[it] } ?: 0f
        val topExercise = topIndex?.let(config.exercises::get)

        return WindowPrediction(
            startTimestampMs = startTimestampMs,
            endTimestampMs = endTimestampMs,
            topExercise = topExercise,
            topConfidence = topConfidence,
            probabilities = probabilities,
        )
    }

    private suspend fun inferFrame(
        bitmap: Bitmap,
        config: ModelAssetConfig,
    ): FloatArray = withContext(Dispatchers.Default) {
        val inputTensor = preprocessBitmap(bitmap, config.preprocessConfig)
        val inputValue = EValue.from(
            Tensor.fromBlob(inputTensor, config.preprocessConfig.inputShape),
        )
        val outputs = loadMutex.withLock {
            val loadedModule = module ?: error("ExecuTorch module was not initialized.")
            loadedModule.forward(inputValue)
        }
        val rawScores = outputs.firstOrNull()?.toTensor()?.dataAsFloatArray ?: FloatArray(config.exercises.size)
        softmax(rawScores)
    }

    private fun preprocessBitmap(
        source: Bitmap,
        preprocessConfig: PreprocessConfig,
    ): FloatArray {
        val resized = resizeShortSide(source, preprocessConfig.resizeShortSide)
        val cropped = centerCrop(resized, preprocessConfig.centerCrop)

        val width = cropped.width
        val height = cropped.height
        val pixels = IntArray(width * height)
        cropped.getPixels(pixels, 0, width, 0, 0, width, height)

        if (resized !== source) {
            resized.recycle()
        }
        if (cropped !== source && cropped !== resized) {
            cropped.recycle()
        }

        val output = FloatArray(width * height * RGB_CHANNELS)
        var redIndex = 0
        var greenIndex = width * height
        var blueIndex = width * height * 2

        pixels.forEach { pixel ->
            val red = ((pixel shr 16) and 0xFF) / 255f
            val green = ((pixel shr 8) and 0xFF) / 255f
            val blue = (pixel and 0xFF) / 255f

            output[redIndex++] = (red - preprocessConfig.normalizeMean[0]) / preprocessConfig.normalizeStd[0]
            output[greenIndex++] = (green - preprocessConfig.normalizeMean[1]) / preprocessConfig.normalizeStd[1]
            output[blueIndex++] = (blue - preprocessConfig.normalizeMean[2]) / preprocessConfig.normalizeStd[2]
        }
        return output
    }

    private fun resizeShortSide(source: Bitmap, targetShortSide: Int): Bitmap {
        val width = source.width
        val height = source.height
        val scale = if (width < height) {
            targetShortSide.toFloat() / max(1, width)
        } else {
            targetShortSide.toFloat() / max(1, height)
        }

        val scaledWidth = (width * scale).toInt().coerceAtLeast(targetShortSide)
        val scaledHeight = (height * scale).toInt().coerceAtLeast(targetShortSide)
        return Bitmap.createScaledBitmap(source, scaledWidth, scaledHeight, true)
    }

    private fun centerCrop(source: Bitmap, targetSize: Int): Bitmap {
        if (source.width == targetSize && source.height == targetSize) {
            return source
        }

        val left = ((source.width - targetSize) / 2).coerceAtLeast(0)
        val top = ((source.height - targetSize) / 2).coerceAtLeast(0)
        val cropRect = Rect(
            left,
            top,
            (left + targetSize).coerceAtMost(source.width),
            (top + targetSize).coerceAtMost(source.height),
        )
        val output = Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        canvas.drawBitmap(source, cropRect, Rect(0, 0, targetSize, targetSize), null)
        return output
    }

    private fun copyAssetToFiles(assetName: String): File {
        val destination = File(context.filesDir, assetName)
        if (destination.exists() && destination.length() > 0L) {
            return destination
        }

        context.assets.open(assetName).use { input ->
            destination.outputStream().use { output ->
                input.copyTo(output)
            }
        }
        return destination
    }

    private fun parseAssetConfig(): ModelAssetConfig {
        val labelsJson = context.assets.open(LABELS_ASSET_NAME).bufferedReader().use { it.readText() }
        val preprocessJson = context.assets.open(PREPROCESS_ASSET_NAME).bufferedReader().use { it.readText() }
        val exportSummaryJson = context.assets.open(EXPORT_SUMMARY_ASSET_NAME).bufferedReader().use { it.readText() }

        val exercises = JSONArray(labelsJson).let { array ->
            buildList {
                for (index in 0 until array.length()) {
                    add(RecognizedExercise(id = index, label = array.getString(index)))
                }
            }
        }

        val preprocessConfigObject = JSONObject(preprocessJson)
        val preprocessConfig = PreprocessConfig(
            colorSpace = preprocessConfigObject.getString("color_space"),
            inputDType = preprocessConfigObject.getString("input_dtype"),
            inputLayout = preprocessConfigObject.getString("input_layout"),
            inputShape = preprocessConfigObject.getJSONArray("input_shape").toLongArray(),
            resizeShortSide = preprocessConfigObject.getInt("resize_short_side"),
            centerCrop = preprocessConfigObject.getInt("center_crop"),
            normalizeMean = preprocessConfigObject.getJSONArray("normalize_mean").toFloatArray(),
            normalizeStd = preprocessConfigObject.getJSONArray("normalize_std").toFloatArray(),
        )

        val exportSummaryObject = JSONObject(exportSummaryJson)
        return ModelAssetConfig(
            modelAssetName = MODEL_ASSET_NAME,
            labelsAssetName = LABELS_ASSET_NAME,
            preprocessAssetName = PREPROCESS_ASSET_NAME,
            exportSummaryAssetName = EXPORT_SUMMARY_ASSET_NAME,
            backend = exportSummaryObject.optString("android_backend", "unknown"),
            precision = exportSummaryObject.optString("precision", "unknown"),
            exercises = exercises,
            preprocessConfig = preprocessConfig,
            runtimeVersion = exportSummaryObject.optString("executorch_android_runtime_version").ifBlank { null },
            runtimeVersionConfirmed = exportSummaryObject.optBoolean("executorch_android_runtime_version_confirmed", false),
            runtimeVersionNote = exportSummaryObject.optString("executorch_android_runtime_version_note").ifBlank { null },
        )
    }

    private fun softmax(values: FloatArray): FloatArray {
        if (values.isEmpty()) return values
        val maxValue = values.maxOrNull() ?: 0f
        val expValues = FloatArray(values.size)
        var sum = 0.0
        for (index in values.indices) {
            val expValue = exp((values[index] - maxValue).toDouble())
            expValues[index] = expValue.toFloat()
            sum += expValue
        }
        if (sum == 0.0) return FloatArray(values.size)
        for (index in expValues.indices) {
            expValues[index] = (expValues[index] / sum).toFloat()
        }
        return expValues
    }

    companion object {
        const val EXPECTED_EXECUTORCH_RUNTIME_VERSION = "1.2.0"

        private const val FORWARD_METHOD_NAME = "forward"
        private const val LOAD_MODE_FILE = 0
        private const val INFERENCE_THREADS = 2
        private const val RGB_CHANNELS = 3

        private const val MODEL_ASSET_NAME = "exercise_efficientnetv2_s_bench_focus_v1_xnnpack.pte"
        private const val LABELS_ASSET_NAME = "labels.json"
        private const val PREPROCESS_ASSET_NAME = "preprocess_config.json"
        private const val EXPORT_SUMMARY_ASSET_NAME = "export_summary.json"
    }
}

private fun JSONArray.toLongArray(): LongArray = LongArray(length()) { index -> getLong(index) }

private fun JSONArray.toFloatArray(): FloatArray = FloatArray(length()) { index -> getDouble(index).toFloat() }
