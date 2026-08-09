package com.example.capstone_project.speech

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.speech.tts.TextToSpeech
import com.example.capstone_project.coaching.LiveTrackerMode
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKittenModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean

private const val NATURAL_MAX_WORDS = 14
private const val NATURAL_MAX_CHARACTERS = 110
private const val DIFFERENT_MESSAGE_COOLDOWN_MS = 3_000L
private const val SAME_MESSAGE_REPEAT_WINDOW_MS = 6_000L
private const val UNSET_LAST_SPOKEN_AT_MS = -1L
private const val KITTEN_MODEL_VERSION = "kitten-nano-en-v0_8-int8"
private const val KITTEN_MODEL_ASSET_DIR = "tts/$KITTEN_MODEL_VERSION"
private const val KITTEN_MODEL_FILE = "model.int8.onnx"
private const val KITTEN_VOICES_FILE = "voices.bin"
private const val KITTEN_TOKENS_FILE = "tokens.txt"
private const val KITTEN_DATA_DIR = "espeak-ng-data"
private const val KITTEN_THREAD_COUNT = 2
private const val KITTEN_SPEED = 1.0f
private const val KITTEN_SILENCE_SCALE = 0.2f
private const val KITTEN_SYNTHESIS_TIMEOUT_MS = 2_500L
private const val KITTEN_CACHE_LIMIT_BYTES = 64L * 1024L * 1024L

enum class VoiceCoachingEngineStatus {
    OFF,
    PREPARING,
    READY,
    FALLBACK,
}

data class KittenVoiceOption(
    val id: Int,
    val label: String,
)

val KITTEN_VOICE_OPTIONS = listOf(
    KittenVoiceOption(0, "Expressive voice 2 - male"),
    KittenVoiceOption(1, "Expressive voice 2 - female"),
    KittenVoiceOption(2, "Expressive voice 3 - male"),
    KittenVoiceOption(3, "Expressive voice 3 - female"),
    KittenVoiceOption(4, "Expressive voice 4 - male"),
    KittenVoiceOption(5, "Expressive voice 4 - female"),
    KittenVoiceOption(6, "Expressive voice 5 - male"),
    KittenVoiceOption(7, "Expressive voice 5 - female"),
)

internal data class KittenTtsModelSettings(
    val modelAssetPath: String = "$KITTEN_MODEL_ASSET_DIR/$KITTEN_MODEL_FILE",
    val voicesAssetPath: String = "$KITTEN_MODEL_ASSET_DIR/$KITTEN_VOICES_FILE",
    val tokensAssetPath: String = "$KITTEN_MODEL_ASSET_DIR/$KITTEN_TOKENS_FILE",
    val threadCount: Int = KITTEN_THREAD_COUNT,
    val speed: Float = KITTEN_SPEED,
    val silenceScale: Float = KITTEN_SILENCE_SCALE,
)

internal object KittenTtsCacheKey {
    fun create(
        text: String,
        speakerId: Int,
        speed: Float = KITTEN_SPEED,
        silenceScale: Float = KITTEN_SILENCE_SCALE,
        modelVersion: String = KITTEN_MODEL_VERSION,
    ): String {
        val source = listOf(modelVersion, speakerId, speed, silenceScale, text.trim())
            .joinToString(separator = "\u0000")
        return MessageDigest.getInstance("SHA-256")
            .digest(source.toByteArray(Charsets.UTF_8))
            .joinToString(separator = "") { byte -> "%02x".format(byte) }
    }
}

internal class KittenGenerationCallback(
    private val shouldContinue: () -> Boolean,
) : Function1<FloatArray, Int> {
    override fun invoke(samples: FloatArray): Int = if (shouldContinue()) 1 else 0
}

enum class LiveCoachingSpeechSource {
    CURRENT_CUE,
    POSE_QUALITY,
    STATUS,
}

data class LiveCoachingSpeechCandidate(
    val source: LiveCoachingSpeechSource,
    val text: String,
    val timestampMs: Long,
)

data class LiveCoachingSpeechState(
    val activeText: String? = null,
    val hasSpokenActiveText: Boolean = false,
    val lastSpokenText: String? = null,
    val lastSpokenAtMs: Long = UNSET_LAST_SPOKEN_AT_MS,
)

data class LiveCoachingSpeechEvaluation(
    val state: LiveCoachingSpeechState,
    val candidate: LiveCoachingSpeechCandidate?,
    val shouldSpeak: Boolean,
)

object LiveCoachingSpeechPolicy {
    fun selectCandidate(
        poseQualityMessage: String?,
        currentCue: String?,
        timestampMs: Long,
    ): LiveCoachingSpeechCandidate? {
        val prioritizedText = when {
            !poseQualityMessage.isNullOrBlank() -> poseQualityMessage.trim()
            !currentCue.isNullOrBlank() -> currentCue.trim()
            else -> null
        } ?: return null

        val source = if (!poseQualityMessage.isNullOrBlank()) {
            LiveCoachingSpeechSource.POSE_QUALITY
        } else {
            LiveCoachingSpeechSource.CURRENT_CUE
        }
        return LiveCoachingSpeechCandidate(
            source = source,
            text = prioritizedText,
            timestampMs = timestampMs,
        )
    }

    fun prepare(
        sessionActive: Boolean,
        trackerMode: LiveTrackerMode,
        isVoiceCoachingEnabled: Boolean,
        candidate: LiveCoachingSpeechCandidate?,
        previous: LiveCoachingSpeechState,
        isCurrentlySpeaking: Boolean,
    ): LiveCoachingSpeechEvaluation {
        val normalizedCandidate = candidate?.normalize()
        val syncedState = previous.syncActive(normalizedCandidate?.text)

        if (
            !sessionActive ||
            trackerMode != LiveTrackerMode.CHOSEN_EXERCISE_COACHING ||
            !isVoiceCoachingEnabled ||
            normalizedCandidate == null
        ) {
            return LiveCoachingSpeechEvaluation(
                state = syncedState,
                candidate = null,
                shouldSpeak = false,
            )
        }

        if (normalizedCandidate.source !in setOf(
                LiveCoachingSpeechSource.CURRENT_CUE,
                LiveCoachingSpeechSource.POSE_QUALITY,
            )
        ) {
            return LiveCoachingSpeechEvaluation(
                state = syncedState,
                candidate = normalizedCandidate,
                shouldSpeak = false,
            )
        }

        if (!isNaturalSpeechCandidate(normalizedCandidate.text)) {
            return LiveCoachingSpeechEvaluation(
                state = syncedState,
                candidate = normalizedCandidate,
                shouldSpeak = false,
            )
        }

        if (syncedState.hasSpokenActiveText || isCurrentlySpeaking) {
            return LiveCoachingSpeechEvaluation(
                state = syncedState,
                candidate = normalizedCandidate,
                shouldSpeak = false,
            )
        }

        if (syncedState.lastSpokenAtMs != UNSET_LAST_SPOKEN_AT_MS) {
            val elapsedSinceLastSpeech = normalizedCandidate.timestampMs - syncedState.lastSpokenAtMs
            if (syncedState.lastSpokenText == normalizedCandidate.text) {
                if (elapsedSinceLastSpeech < SAME_MESSAGE_REPEAT_WINDOW_MS) {
                    return LiveCoachingSpeechEvaluation(
                        state = syncedState,
                        candidate = normalizedCandidate,
                        shouldSpeak = false,
                    )
                }
            } else if (elapsedSinceLastSpeech < DIFFERENT_MESSAGE_COOLDOWN_MS) {
                return LiveCoachingSpeechEvaluation(
                    state = syncedState,
                    candidate = normalizedCandidate,
                    shouldSpeak = false,
                )
            }
        }

        return LiveCoachingSpeechEvaluation(
            state = syncedState,
            candidate = normalizedCandidate,
            shouldSpeak = true,
        )
    }

    fun recordSpoken(
        previous: LiveCoachingSpeechState,
        candidate: LiveCoachingSpeechCandidate,
    ): LiveCoachingSpeechState {
        return previous.copy(
            activeText = candidate.text,
            hasSpokenActiveText = true,
            lastSpokenText = candidate.text,
            lastSpokenAtMs = candidate.timestampMs,
        )
    }

    private fun isNaturalSpeechCandidate(text: String): Boolean {
        if (text.length > NATURAL_MAX_CHARACTERS) return false
        return text
            .split(Regex("\\s+"))
            .count { it.isNotBlank() } <= NATURAL_MAX_WORDS
    }

    private fun LiveCoachingSpeechState.syncActive(text: String?): LiveCoachingSpeechState {
        return when {
            text == null -> copy(
                activeText = null,
                hasSpokenActiveText = false,
            )

            text == activeText -> this

            else -> copy(
                activeText = text,
                hasSpokenActiveText = false,
            )
        }
    }

    private fun LiveCoachingSpeechCandidate.normalize(): LiveCoachingSpeechCandidate? {
        val normalizedText = text.trim()
        return if (normalizedText.isBlank()) {
            null
        } else {
            copy(text = normalizedText)
        }
    }
}

internal class LiveCoachingSpeechController(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val kittenBackend = KittenTtsSpeechBackend(appContext)
    private val fallbackBackend = AndroidTtsFallbackController(appContext)
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { change ->
        if (change == AudioManager.AUDIOFOCUS_LOSS) {
            stopPlayer()
        }
    }

    @Volatile
    private var isOperationInFlight = false
    private var prepareJob: Job? = null
    private var speechJob: Job? = null
    private var synthesisFuture: Future<KittenSynthesisResult>? = null
    private var mediaPlayer: MediaPlayer? = null

    fun prepare(onStatusChanged: (VoiceCoachingEngineStatus) -> Unit) {
        if (kittenBackend.isReady()) {
            onStatusChanged(VoiceCoachingEngineStatus.READY)
            return
        }
        if (prepareJob?.isActive == true) {
            return
        }

        onStatusChanged(VoiceCoachingEngineStatus.PREPARING)
        val future = kittenBackend.prepareAsync()
        prepareJob = scope.launch {
            val ready = withContext(Dispatchers.IO) {
                runCatching { future.get() }.getOrDefault(false)
            }
            onStatusChanged(
                if (ready) VoiceCoachingEngineStatus.READY
                else VoiceCoachingEngineStatus.FALLBACK,
            )
        }
    }

    fun isSpeaking(): Boolean {
        val playerIsSpeaking = runCatching { mediaPlayer?.isPlaying == true }.getOrDefault(false)
        return isOperationInFlight || playerIsSpeaking || fallbackBackend.isSpeaking()
    }

    fun trySpeak(
        text: String,
        speakerId: Int,
        isStillRelevant: () -> Boolean,
        onPlaybackStarted: () -> Unit,
        onStatusChanged: (VoiceCoachingEngineStatus) -> Unit,
    ): Boolean {
        if (text.isBlank() || isSpeaking()) {
            return false
        }

        isOperationInFlight = true
        speechJob = scope.launch {
            try {
                val request = KittenSynthesisRequest(
                    text = text.trim(),
                    speakerId = speakerId,
                )
                val future = kittenBackend.synthesizeAsync(
                    request = request,
                    isStillRelevant = isStillRelevant,
                )
                synthesisFuture = future
                val result = withContext(Dispatchers.IO) {
                    try {
                        future.get(KITTEN_SYNTHESIS_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                    } catch (_: TimeoutException) {
                        kittenBackend.cancelCurrent()
                        future.cancel(true)
                        KittenSynthesisResult.Failure
                    } catch (_: Exception) {
                        KittenSynthesisResult.Failure
                    }
                }

                when (result) {
                    is KittenSynthesisResult.Success -> {
                        if (isStillRelevant()) {
                            if (playFile(result.file)) {
                                onStatusChanged(VoiceCoachingEngineStatus.READY)
                                onPlaybackStarted()
                            } else if (fallbackBackend.trySpeak(request.text)) {
                                onStatusChanged(VoiceCoachingEngineStatus.FALLBACK)
                                onPlaybackStarted()
                            }
                        }
                    }

                    KittenSynthesisResult.Stale -> Unit

                    KittenSynthesisResult.Failure -> {
                        if (isStillRelevant() && fallbackBackend.trySpeak(request.text)) {
                            onStatusChanged(VoiceCoachingEngineStatus.FALLBACK)
                            onPlaybackStarted()
                        }
                    }
                }
            } finally {
                synthesisFuture = null
                isOperationInFlight = false
            }
        }
        return true
    }

    fun stop() {
        kittenBackend.cancelCurrent()
        synthesisFuture?.cancel(true)
        synthesisFuture = null
        speechJob?.cancel()
        speechJob = null
        isOperationInFlight = false
        stopPlayer()
        fallbackBackend.stop()
    }

    fun shutdown() {
        stop()
        prepareJob?.cancel()
        prepareJob = null
        scope.cancel()
        kittenBackend.shutdown()
        fallbackBackend.shutdown()
    }

    private fun playFile(file: File): Boolean {
        stopPlayer()
        val focusResult = audioManager.requestAudioFocus(
            audioFocusListener,
            AudioManager.STREAM_MUSIC,
            AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK,
        )
        if (focusResult != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            return false
        }

        return runCatching {
            MediaPlayer().also { player ->
                player.setAudioAttributes(COACHING_AUDIO_ATTRIBUTES)
                player.setDataSource(file.absolutePath)
                player.setOnCompletionListener {
                    releasePlayer(it)
                }
                player.setOnErrorListener { failedPlayer, _, _ ->
                    releasePlayer(failedPlayer)
                    true
                }
                player.prepare()
                mediaPlayer = player
                player.start()
            }
            true
        }.getOrElse {
            abandonAudioFocus()
            false
        }
    }

    private fun stopPlayer() {
        val player = mediaPlayer
        mediaPlayer = null
        if (player != null) {
            runCatching { player.stop() }
            runCatching { player.release() }
        }
        abandonAudioFocus()
    }

    private fun releasePlayer(player: MediaPlayer) {
        if (mediaPlayer === player) {
            mediaPlayer = null
        }
        runCatching { player.release() }
        abandonAudioFocus()
    }

    private fun abandonAudioFocus() {
        audioManager.abandonAudioFocus(audioFocusListener)
    }

    companion object {
        private val COACHING_AUDIO_ATTRIBUTES = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
    }
}

private data class KittenSynthesisRequest(
    val text: String,
    val speakerId: Int,
)

private sealed interface KittenSynthesisResult {
    data class Success(val file: File) : KittenSynthesisResult
    data object Stale : KittenSynthesisResult
    data object Failure : KittenSynthesisResult
}

private enum class KittenBackendState {
    NEW,
    READY,
    FAILED,
    CLOSED,
}

private class KittenTtsSpeechBackend(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val executor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "ego-kitten-tts").apply { isDaemon = true }
    }
    private val stateLock = Any()
    private val cacheDir = File(appContext.cacheDir, KITTEN_MODEL_VERSION)

    @Volatile
    private var state = KittenBackendState.NEW
    private var offlineTts: OfflineTts? = null
    private var prepareFuture: Future<Boolean>? = null
    private var currentCancellation: AtomicBoolean? = null

    fun isReady(): Boolean = state == KittenBackendState.READY

    fun prepareAsync(): Future<Boolean> = synchronized(stateLock) {
        prepareFuture?.takeIf { !it.isDone } ?: executor.submit(
            Callable { ensureReady() },
        ).also { future ->
            prepareFuture = future
        }
    }

    fun synthesizeAsync(
        request: KittenSynthesisRequest,
        isStillRelevant: () -> Boolean,
    ): Future<KittenSynthesisResult> {
        val cancellation = AtomicBoolean(false)
        currentCancellation = cancellation
        return executor.submit(
            Callable {
                if (!isStillRelevant() || cancellation.get()) {
                    return@Callable KittenSynthesisResult.Stale
                }

                val cacheFile = cacheFileFor(request)
                if (cacheFile.isFile && cacheFile.length() > 0L) {
                    cacheFile.setLastModified(System.currentTimeMillis())
                    return@Callable KittenSynthesisResult.Success(cacheFile)
                }

                if (!ensureReady()) {
                    return@Callable KittenSynthesisResult.Failure
                }

                val engine = offlineTts ?: return@Callable KittenSynthesisResult.Failure
                val generationConfig = GenerationConfig(
                    silenceScale = KITTEN_SILENCE_SCALE,
                    speed = KITTEN_SPEED,
                    sid = request.speakerId,
                )
                val generationCallback = KittenGenerationCallback {
                    !cancellation.get() && isStillRelevant()
                }
                val audio = runCatching {
                    engine.generateWithConfigAndCallback(
                        text = request.text,
                        config = generationConfig,
                        callback = generationCallback,
                    )
                }.getOrNull() ?: return@Callable KittenSynthesisResult.Failure

                if (cancellation.get() || !isStillRelevant()) {
                    return@Callable KittenSynthesisResult.Stale
                }
                if (audio.samples.isEmpty()) {
                    return@Callable KittenSynthesisResult.Failure
                }

                cacheDir.mkdirs()
                val temporaryFile = File(cacheDir, "${cacheFile.name}.tmp.wav")
                temporaryFile.delete()
                if (!audio.save(temporaryFile.absolutePath)) {
                    temporaryFile.delete()
                    return@Callable KittenSynthesisResult.Failure
                }
                temporaryFile.copyTo(cacheFile, overwrite = true)
                temporaryFile.delete()
                pruneCache()
                KittenSynthesisResult.Success(cacheFile)
            },
        )
    }

    fun cancelCurrent() {
        currentCancellation?.set(true)
    }

    fun shutdown() {
        cancelCurrent()
        synchronized(stateLock) {
            if (state == KittenBackendState.CLOSED) return
            state = KittenBackendState.CLOSED
        }
        runCatching {
            executor.submit {
                offlineTts?.release()
                offlineTts = null
            }
        }
        executor.shutdown()
    }

    private fun ensureReady(): Boolean {
        synchronized(stateLock) {
            when (state) {
                KittenBackendState.READY -> return true
                KittenBackendState.FAILED,
                KittenBackendState.CLOSED,
                -> return false

                KittenBackendState.NEW -> Unit
            }
        }

        return runCatching {
            val dataDir = prepareEspeakData()
            val settings = KittenTtsModelSettings()
            val config = OfflineTtsConfig(
                model = OfflineTtsModelConfig(
                    kitten = OfflineTtsKittenModelConfig(
                        model = settings.modelAssetPath,
                        voices = settings.voicesAssetPath,
                        tokens = settings.tokensAssetPath,
                        dataDir = dataDir.absolutePath,
                        lengthScale = 1.0f,
                    ),
                    numThreads = settings.threadCount,
                    debug = false,
                    provider = "cpu",
                ),
                maxNumSentences = 1,
                silenceScale = settings.silenceScale,
            )
            offlineTts = OfflineTts(
                assetManager = appContext.assets,
                config = config,
            )
            synchronized(stateLock) {
                if (state != KittenBackendState.CLOSED) {
                    state = KittenBackendState.READY
                }
            }
            state == KittenBackendState.READY
        }.getOrElse {
            synchronized(stateLock) {
                if (state != KittenBackendState.CLOSED) {
                    state = KittenBackendState.FAILED
                }
            }
            false
        }
    }

    private fun prepareEspeakData(): File {
        val versionDir = File(appContext.noBackupFilesDir, "tts/$KITTEN_MODEL_VERSION")
        val targetDir = File(versionDir, KITTEN_DATA_DIR)
        val completionMarker = File(versionDir, ".assets-ready")
        if (completionMarker.isFile && targetDir.isDirectory) {
            return targetDir
        }

        val stagingDir = File(versionDir.parentFile, "$KITTEN_MODEL_VERSION-staging")
        stagingDir.deleteRecursively()
        val stagingDataDir = File(stagingDir, KITTEN_DATA_DIR)
        copyAssetTree(
            assetPath = "$KITTEN_MODEL_ASSET_DIR/$KITTEN_DATA_DIR",
            destination = stagingDataDir,
        )

        versionDir.deleteRecursively()
        versionDir.mkdirs()
        stagingDataDir.copyRecursively(targetDir, overwrite = true)
        completionMarker.writeText(KITTEN_MODEL_VERSION)
        stagingDir.deleteRecursively()
        return targetDir
    }

    private fun copyAssetTree(
        assetPath: String,
        destination: File,
    ) {
        val children = appContext.assets.list(assetPath).orEmpty()
        if (children.isEmpty()) {
            destination.parentFile?.mkdirs()
            appContext.assets.open(assetPath).use { input ->
                destination.outputStream().use { output -> input.copyTo(output) }
            }
            return
        }

        destination.mkdirs()
        children.forEach { child ->
            copyAssetTree(
                assetPath = "$assetPath/$child",
                destination = File(destination, child),
            )
        }
    }

    private fun cacheFileFor(request: KittenSynthesisRequest): File {
        val key = KittenTtsCacheKey.create(
            text = request.text,
            speakerId = request.speakerId,
        )
        return File(cacheDir, "$key.wav")
    }

    private fun pruneCache() {
        val files = cacheDir.listFiles { file -> file.isFile && file.extension == "wav" }
            ?.sortedByDescending { it.lastModified() }
            .orEmpty()
        var retainedBytes = 0L
        files.forEach { file ->
            retainedBytes += file.length()
            if (retainedBytes > KITTEN_CACHE_LIMIT_BYTES) {
                file.delete()
            }
        }
    }
}

private class AndroidTtsFallbackController(
    context: Context,
) : TextToSpeech.OnInitListener {
    private var textToSpeech: TextToSpeech? = TextToSpeech(context.applicationContext, this)
    private var isReady = false

    override fun onInit(status: Int) {
        val engine = textToSpeech ?: return
        if (status != TextToSpeech.SUCCESS) {
            isReady = false
            return
        }

        engine.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build(),
        )
        engine.setSpeechRate(1.0f)
        engine.setPitch(1.0f)
        isReady = configureLanguage(engine)
    }

    fun isSpeaking(): Boolean = textToSpeech?.isSpeaking == true

    fun trySpeak(text: String): Boolean {
        val engine = textToSpeech ?: return false
        if (!isReady || engine.isSpeaking || text.isBlank()) {
            return false
        }
        return engine.speak(
            text,
            TextToSpeech.QUEUE_FLUSH,
            null,
            "live-coaching-fallback-${System.nanoTime()}",
        ) == TextToSpeech.SUCCESS
    }

    fun stop() {
        textToSpeech?.stop()
    }

    fun shutdown() {
        textToSpeech?.stop()
        textToSpeech?.shutdown()
        textToSpeech = null
        isReady = false
    }

    private fun configureLanguage(engine: TextToSpeech): Boolean {
        return if (engine.supportsLocale(Locale.getDefault())) {
            engine.setLanguage(Locale.getDefault())
            true
        } else if (engine.supportsLocale(Locale.US)) {
            engine.setLanguage(Locale.US)
            true
        } else {
            false
        }
    }

    private fun TextToSpeech.supportsLocale(locale: Locale): Boolean {
        val result = setLanguage(locale)
        return result != TextToSpeech.LANG_MISSING_DATA && result != TextToSpeech.LANG_NOT_SUPPORTED
    }
}
