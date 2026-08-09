package com.example.capstone_project.ui

import android.app.Application
import android.content.Context
import android.database.Cursor
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.capstone_project.camera.LiveCaptureEvent
import com.example.capstone_project.coaching.CoachingSupportTier
import com.example.capstone_project.coaching.CuePrioritizer
import com.example.capstone_project.coaching.CueState
import com.example.capstone_project.coaching.ExerciseRuleCatalog
import com.example.capstone_project.coaching.LiveAutoPhase
import com.example.capstone_project.coaching.LiveExerciseCoach
import com.example.capstone_project.coaching.LiveRepCounter
import com.example.capstone_project.coaching.LiveTrackerMode
import com.example.capstone_project.coaching.PoseFeatureExtractor
import com.example.capstone_project.coaching.RepCounterOutputKind
import com.example.capstone_project.coaching.RepCounterSessionState
import com.example.capstone_project.mediapipe.PoseTrackingFrame
import com.example.capstone_project.planner.WorkoutPlannerItem
import com.example.capstone_project.planner.WorkoutPlannerRepository
import com.example.capstone_project.planner.WorkoutPlannerSnapshot
import com.example.capstone_project.recognition.AppMode
import com.example.capstone_project.recognition.ExerciseRecognitionEngine
import com.example.capstone_project.recognition.ModelAssetConfig
import com.example.capstone_project.recognition.RecognitionDecisionEngine
import com.example.capstone_project.recognition.RecognitionResult
import com.example.capstone_project.recognition.RecognizedExercise
import com.example.capstone_project.recognition.WindowPrediction
import com.example.capstone_project.speech.LiveCoachingSpeechController
import com.example.capstone_project.speech.LiveCoachingSpeechPolicy
import com.example.capstone_project.speech.LiveCoachingSpeechState
import com.example.capstone_project.speech.KITTEN_VOICE_OPTIONS
import com.example.capstone_project.speech.VoiceCoachingEngineStatus
import com.example.capstone_project.video.OfflineCoachingResult
import com.example.capstone_project.video.VideoAnalysisEngine
import com.example.capstone_project.video.VideoCoachingEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.ArrayDeque

private const val DEFAULT_KITTEN_VOICE_ID = 1

data class ModelStatusUiState(
    val isLoading: Boolean = true,
    val isReady: Boolean = false,
    val errorMessage: String? = null,
    val detailMessage: String = "Loading the on-device exercise recognition model.",
    val loadedClassCount: Int = 0,
)

data class LiveTrackerUiState(
    val trackerMode: LiveTrackerMode = LiveTrackerMode.AUTO_RECOGNITION,
    val availableExercises: List<RecognizedExercise> = emptyList(),
    val selectedExercise: RecognizedExercise? = null,
    val lockedAutoExercise: RecognizedExercise? = null,
    val coachingTier: CoachingSupportTier? = null,
    val setupHint: String? = null,
    val coachingNote: String? = null,
    val currentCue: String? = null,
    val poseQualityMessage: String? = null,
    val isExperimentalExercise: Boolean = false,
    val isSessionActive: Boolean = false,
    val saveRecordingEnabled: Boolean = false,
    val saveRecordingSupported: Boolean = true,
    val isRecording: Boolean = false,
    val isVoiceCoachingEnabled: Boolean = false,
    val voiceCoachingEngineStatus: VoiceCoachingEngineStatus = VoiceCoachingEngineStatus.OFF,
    val selectedKittenVoiceId: Int = DEFAULT_KITTEN_VOICE_ID,
    val dominantLabel: String = "Unknown",
    val confidence: Float = 0f,
    val windowsAnalyzed: Int = 0,
    val repCount: Int = 0,
    val isRepCountingAvailable: Boolean = false,
    val autoPhase: LiveAutoPhase = LiveAutoPhase.RECOGNIZING,
    val repStatusMessage: String? = null,
    val statusMessage: String = "Start a live session to lock one exercise and begin live rep counting.",
    val hardwareMessage: String? = null,
    val savedRecordingName: String? = null,
    val savedRecordingUri: String? = null,
    val errorMessage: String? = null,
)

enum class WorkoutAnalyzerMode {
    AUTO_RECOGNITION,
    CHOSEN_EXERCISE_FEEDBACK,
}

data class WorkoutAnalyzerUiState(
    val analyzerMode: WorkoutAnalyzerMode = WorkoutAnalyzerMode.AUTO_RECOGNITION,
    val availableExercises: List<RecognizedExercise> = emptyList(),
    val selectedExercise: RecognizedExercise? = null,
    val coachingTier: CoachingSupportTier? = null,
    val setupHint: String? = null,
    val coachingNote: String? = null,
    val isExperimentalExercise: Boolean = false,
    val selectedVideoUri: Uri? = null,
    val selectedVideoName: String? = null,
    val isAnalyzing: Boolean = false,
    val result: RecognitionResult? = null,
    val feedbackResult: OfflineCoachingResult? = null,
    val errorMessage: String? = null,
)

data class WorkoutPlannerUiState(
    val plannerDate: String = "",
    val availableExercises: List<RecognizedExercise> = emptyList(),
    val items: List<WorkoutPlannerItem> = emptyList(),
    val isAddingCustomExercise: Boolean = false,
    val customExerciseDraft: String = "",
    val errorMessage: String? = null,
)

data class WorkoutCoachUiState(
    val activeMode: AppMode? = null,
    val modelStatus: ModelStatusUiState = ModelStatusUiState(),
    val liveTracker: LiveTrackerUiState = LiveTrackerUiState(),
    val workoutAnalyzer: WorkoutAnalyzerUiState = WorkoutAnalyzerUiState(),
    val workoutPlanner: WorkoutPlannerUiState = WorkoutPlannerUiState(),
)

class WorkoutCoachViewModel(
    application: Application,
) : AndroidViewModel(application) {
    private val recognitionEngine = ExerciseRecognitionEngine(application)
    private val videoAnalysisEngine = VideoAnalysisEngine(application, recognitionEngine)
    private val videoCoachingEngine = VideoCoachingEngine(application)
    private val workoutPlannerRepository = WorkoutPlannerRepository.fromContext(application)
    private val liveExerciseCoach = LiveExerciseCoach()
    private val liveRepCounter = LiveRepCounter()
    private val _uiState = MutableStateFlow(WorkoutCoachUiState())
    val uiState: StateFlow<WorkoutCoachUiState> = _uiState.asStateFlow()

    private val bufferedLiveFrames = mutableListOf<BufferedLiveFrame>()
    private val recentLivePredictions = ArrayDeque<WindowPrediction>()
    private val liveFrameLock = Any()
    private var liveInferenceJob: Job? = null
    private var analyzerJob: Job? = null
    private var liveInferenceInFlight = false
    private var lastCueState = CueState()
    private var repCounterState = RepCounterSessionState()
    private var lastRepCountProcessedAt = UNSET_REP_TIMESTAMP_MS
    private var liveCoachingSpeechState = LiveCoachingSpeechState()
    private var liveCoachingSpeechController: LiveCoachingSpeechController? = null

    init {
        restoreKittenVoiceSelection()
        syncPlannerSnapshot()
        preloadModel()
    }

    fun openMode(mode: AppMode) {
        if (mode == AppMode.WORKOUT_PLANNER) {
            syncPlannerSnapshot()
        }
        _uiState.update { current -> current.copy(activeMode = mode) }
    }

    fun returnToHome() {
        stopLiveSession()
        analyzerJob?.cancel()
        _uiState.update { current -> current.copy(activeMode = null) }
    }

    fun setLiveTrackerMode(mode: LiveTrackerMode) {
        val currentMode = _uiState.value.liveTracker.trackerMode
        if (mode == currentMode) return

        if (_uiState.value.liveTracker.isSessionActive) {
            stopLiveSession()
        } else {
            clearLiveBuffers()
            lastCueState = CueState()
            resetVoiceCoachingSession(stopSpeaking = true)
        }

        _uiState.update { current ->
            current.copy(
                liveTracker = current.liveTracker.copy(
                    trackerMode = mode,
                    dominantLabel = "Unknown",
                    confidence = 0f,
                    windowsAnalyzed = 0,
                    lockedAutoExercise = null,
                    repCount = 0,
                    isRepCountingAvailable = false,
                    autoPhase = LiveAutoPhase.RECOGNIZING,
                    repStatusMessage = null,
                    currentCue = null,
                    poseQualityMessage = null,
                    errorMessage = null,
                    statusMessage = if (mode == LiveTrackerMode.AUTO_RECOGNITION) {
                        "Start a live session to lock one exercise and begin live rep counting."
                    } else {
                        "Choose one of the 22 exercises, then start a MediaPipe coaching session for real-time suggestions and rep counting where supported."
                    },
                ),
            )
        }
    }

    fun selectLiveExercise(exercise: RecognizedExercise) {
        val profile = ExerciseRuleCatalog.profileFor(exercise)
        val repCountingAvailable = liveRepCounter.profileFor(exercise) != null
        val currentLiveTracker = _uiState.value.liveTracker
        val isActiveChosenExerciseSession =
            currentLiveTracker.isSessionActive && currentLiveTracker.trackerMode == LiveTrackerMode.CHOSEN_EXERCISE_COACHING
        if (isActiveChosenExerciseSession) {
            resetRepCountingSession()
            resetVoiceCoachingSession(stopSpeaking = true)
        }
        lastCueState = CueState()
        _uiState.update { current ->
            val isChosenExerciseMode = current.liveTracker.trackerMode == LiveTrackerMode.CHOSEN_EXERCISE_COACHING
            current.copy(
                liveTracker = current.liveTracker.copy(
                    selectedExercise = exercise,
                    coachingTier = profile.supportTier,
                    setupHint = profile.setupHint,
                    coachingNote = profile.evidenceNote,
                    repCount = if (isChosenExerciseMode) 0 else current.liveTracker.repCount,
                    isRepCountingAvailable = if (isChosenExerciseMode) {
                        repCountingAvailable
                    } else {
                        current.liveTracker.isRepCountingAvailable
                    },
                    repStatusMessage = if (isChosenExerciseMode && repCountingAvailable) {
                        buildRepCountingStatusMessage(exercise, 0)
                    } else if (isChosenExerciseMode) {
                        null
                    } else {
                        current.liveTracker.repStatusMessage
                    },
                    currentCue = null,
                    poseQualityMessage = null,
                    isExperimentalExercise = profile.supportTier == CoachingSupportTier.EXPERIMENTAL,
                    errorMessage = null,
                    statusMessage = if (current.liveTracker.isSessionActive) {
                        if (isChosenExerciseMode) {
                            if (repCountingAvailable) {
                                "Coaching ${exercise.label} live. Rep counting is active for this exercise."
                            } else {
                                "Coaching ${exercise.label} live. Rep counting is not available yet for this exercise."
                            }
                        } else {
                            "Coaching ${exercise.label} live. Keep the recommended camera angle and your full movement visible."
                        }
                    } else {
                        "Selected ${exercise.label}. Start a live coaching session when you are ready."
                    },
                ),
            )
        }
    }

    fun setSaveRecordingEnabled(enabled: Boolean) {
        _uiState.update { current ->
            current.copy(
                liveTracker = current.liveTracker.copy(
                    saveRecordingEnabled = enabled,
                    savedRecordingName = null,
                    savedRecordingUri = null,
                ),
            )
        }
    }

    fun setVoiceCoachingEnabled(enabled: Boolean) {
        if (!enabled) {
            resetVoiceCoachingSession(stopSpeaking = true)
        }

        _uiState.update { current ->
            current.copy(
                liveTracker = current.liveTracker.copy(
                    isVoiceCoachingEnabled = enabled,
                    voiceCoachingEngineStatus = if (enabled) {
                        VoiceCoachingEngineStatus.PREPARING
                    } else {
                        VoiceCoachingEngineStatus.OFF
                    },
                ),
            )
        }

        if (enabled) {
            prepareLiveCoachingSpeechController()
        }
    }

    fun setKittenVoiceId(speakerId: Int) {
        if (KITTEN_VOICE_OPTIONS.none { option -> option.id == speakerId }) return

        resetVoiceCoachingSession(stopSpeaking = true)
        getApplication<Application>()
            .getSharedPreferences(VOICE_PREFERENCES_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KITTEN_VOICE_ID_KEY, speakerId)
            .apply()
        _uiState.update { current ->
            current.copy(
                liveTracker = current.liveTracker.copy(
                    selectedKittenVoiceId = speakerId,
                ),
            )
        }
    }

    fun setWorkoutAnalyzerMode(mode: WorkoutAnalyzerMode) {
        if (_uiState.value.workoutAnalyzer.analyzerMode == mode) return
        analyzerJob?.cancel()

        _uiState.update { current ->
            current.copy(
                workoutAnalyzer = current.workoutAnalyzer.copy(
                    analyzerMode = mode,
                    isAnalyzing = false,
                    result = null,
                    feedbackResult = null,
                    errorMessage = null,
                ),
            )
        }
    }

    fun addPlannerExercise(exercise: RecognizedExercise) {
        updatePlannerFromRepository {
            addSupportedExercise(exercise)
        }
    }

    fun startPlannerCustomExercise() {
        _uiState.update { current ->
            current.copy(
                workoutPlanner = current.workoutPlanner.copy(
                    isAddingCustomExercise = true,
                    customExerciseDraft = "",
                    errorMessage = null,
                ),
            )
        }
    }

    fun updatePlannerCustomExerciseDraft(draft: String) {
        _uiState.update { current ->
            current.copy(
                workoutPlanner = current.workoutPlanner.copy(
                    customExerciseDraft = draft,
                    errorMessage = null,
                ),
            )
        }
    }

    fun dismissPlannerCustomExercise() {
        _uiState.update { current ->
            current.copy(
                workoutPlanner = current.workoutPlanner.copy(
                    isAddingCustomExercise = false,
                    customExerciseDraft = "",
                    errorMessage = null,
                ),
            )
        }
    }

    fun confirmPlannerCustomExercise() {
        val draft = _uiState.value.workoutPlanner.customExerciseDraft
        runCatching {
            workoutPlannerRepository.addCustomExercise(draft)
        }.onSuccess { snapshot ->
            updatePlannerState(
                snapshot = snapshot,
                keepCustomDialogOpen = false,
                customExerciseDraft = "",
                errorMessage = null,
            )
        }.onFailure { error ->
            _uiState.update { current ->
                current.copy(
                    workoutPlanner = current.workoutPlanner.copy(
                        isAddingCustomExercise = true,
                        errorMessage = error.message ?: "Enter an exercise name before adding it to today's planner.",
                    ),
                )
            }
        }
    }

    fun setPlannerItemCompleted(
        itemId: String,
        isCompleted: Boolean,
    ) {
        updatePlannerFromRepository {
            setCompleted(
                itemId = itemId,
                isCompleted = isCompleted,
            )
        }
    }

    fun deletePlannerExercise(itemId: String) {
        updatePlannerFromRepository {
            deleteExercise(itemId)
        }
    }

    fun selectAnalyzerExercise(exercise: RecognizedExercise) {
        val profile = ExerciseRuleCatalog.profileFor(exercise)
        _uiState.update { current ->
            current.copy(
                workoutAnalyzer = current.workoutAnalyzer.copy(
                    selectedExercise = exercise,
                    coachingTier = profile.supportTier,
                    setupHint = profile.setupHint,
                    coachingNote = profile.evidenceNote,
                    isExperimentalExercise = profile.supportTier == CoachingSupportTier.EXPERIMENTAL,
                    feedbackResult = null,
                    errorMessage = null,
                ),
            )
        }
    }

    fun selectAnalyzerVideo(uri: Uri) {
        val selectedVideoName = resolveDisplayName(uri)
        val analyzerMode = _uiState.value.workoutAnalyzer.analyzerMode
        if (analyzerMode == WorkoutAnalyzerMode.AUTO_RECOGNITION) {
            analyzeRecognitionVideo(
                uri = uri,
                selectedVideoName = selectedVideoName,
            )
        } else {
            _uiState.update { current ->
                current.copy(
                    workoutAnalyzer = current.workoutAnalyzer.copy(
                        selectedVideoUri = uri,
                        selectedVideoName = selectedVideoName,
                        result = null,
                        feedbackResult = null,
                        errorMessage = null,
                    ),
                )
            }
        }
    }

    fun analyzeSelectedVideo() {
        val analyzerState = _uiState.value.workoutAnalyzer
        if (analyzerState.analyzerMode == WorkoutAnalyzerMode.AUTO_RECOGNITION) {
            val selectedVideoUri = analyzerState.selectedVideoUri
            if (selectedVideoUri != null) {
                analyzeRecognitionVideo(
                    uri = selectedVideoUri,
                    selectedVideoName = analyzerState.selectedVideoName ?: resolveDisplayName(selectedVideoUri),
                )
            } else {
                _uiState.update { current ->
                    current.copy(
                        workoutAnalyzer = current.workoutAnalyzer.copy(
                            errorMessage = "Choose one workout video before starting the analyzer.",
                        ),
                    )
                }
            }
            return
        }

        val selectedExercise = analyzerState.selectedExercise
        val selectedVideoUri = analyzerState.selectedVideoUri
        when {
            selectedExercise == null -> {
                _uiState.update { current ->
                    current.copy(
                        workoutAnalyzer = current.workoutAnalyzer.copy(
                            errorMessage = "Choose one exercise from the 22-class list before analyzing video feedback.",
                        ),
                    )
                }
            }

            selectedVideoUri == null -> {
                _uiState.update { current ->
                    current.copy(
                        workoutAnalyzer = current.workoutAnalyzer.copy(
                            errorMessage = "Choose one workout video before running chosen-exercise feedback.",
                        ),
                    )
                }
            }

            else -> {
                analyzeChosenExerciseVideo(
                    uri = selectedVideoUri,
                    exercise = selectedExercise,
                    selectedVideoName = analyzerState.selectedVideoName ?: resolveDisplayName(selectedVideoUri),
                )
            }
        }
    }

    fun startLiveSession() {
        val liveTracker = _uiState.value.liveTracker
        if (liveTracker.trackerMode == LiveTrackerMode.CHOSEN_EXERCISE_COACHING && liveTracker.selectedExercise == null) {
            _uiState.update { current ->
                current.copy(
                    liveTracker = current.liveTracker.copy(
                        errorMessage = "Choose one exercise from the 22-class list before starting manual coaching.",
                        statusMessage = "Select an exercise first so MediaPipe knows which coaching rule set to use.",
                    ),
                )
            }
            return
        }

        clearLiveBuffers()
        lastCueState = CueState()
        resetRepCountingSession()
        resetVoiceCoachingSession(stopSpeaking = true)
        val selectedManualExercise = liveTracker.selectedExercise
        val manualRepCountingAvailable =
            liveTracker.trackerMode == LiveTrackerMode.CHOSEN_EXERCISE_COACHING &&
                selectedManualExercise?.let { exercise ->
                    liveRepCounter.profileFor(exercise) != null
                } == true
        val initialRepStatusMessage = if (manualRepCountingAvailable && selectedManualExercise != null) {
            buildRepCountingStatusMessage(selectedManualExercise, 0)
        } else {
            null
        }
        _uiState.update { current ->
            current.copy(
                liveTracker = current.liveTracker.copy(
                    isSessionActive = true,
                    dominantLabel = "Unknown",
                    confidence = 0f,
                    windowsAnalyzed = 0,
                    lockedAutoExercise = null,
                    repCount = 0,
                    isRepCountingAvailable = if (current.liveTracker.trackerMode == LiveTrackerMode.CHOSEN_EXERCISE_COACHING) {
                        manualRepCountingAvailable
                    } else {
                        false
                    },
                    autoPhase = LiveAutoPhase.RECOGNIZING,
                    repStatusMessage = initialRepStatusMessage,
                    currentCue = null,
                    poseQualityMessage = null,
                    errorMessage = null,
                    savedRecordingName = null,
                    savedRecordingUri = null,
                    statusMessage = if (current.liveTracker.trackerMode == LiveTrackerMode.AUTO_RECOGNITION) {
                        "Collecting frames for the first live exercise prediction."
                    } else if (manualRepCountingAvailable) {
                        "MediaPipe coaching is active for ${current.liveTracker.selectedExercise?.label}. Rep counting is ready."
                    } else if (current.liveTracker.trackerMode == LiveTrackerMode.CHOSEN_EXERCISE_COACHING) {
                        "MediaPipe coaching is active for ${current.liveTracker.selectedExercise?.label}. Rep counting is not available yet for this exercise."
                    } else {
                        "MediaPipe coaching is active for ${current.liveTracker.selectedExercise?.label}. Move into frame and keep the key joints visible."
                    },
                ),
            )
        }
    }

    fun stopLiveSession() {
        liveInferenceJob?.cancel()
        liveInferenceJob = null
        synchronized(liveFrameLock) {
            liveInferenceInFlight = false
        }
        clearLiveBuffers()
        lastCueState = CueState()
        resetRepCountingSession()
        resetVoiceCoachingSession(stopSpeaking = true)
        _uiState.update { current ->
            current.copy(
                liveTracker = current.liveTracker.copy(
                    isSessionActive = false,
                    isRecording = false,
                    lockedAutoExercise = null,
                    repCount = 0,
                    isRepCountingAvailable = false,
                    autoPhase = LiveAutoPhase.RECOGNIZING,
                    repStatusMessage = null,
                    currentCue = null,
                    poseQualityMessage = null,
                    statusMessage = when {
                        current.liveTracker.trackerMode == LiveTrackerMode.CHOSEN_EXERCISE_COACHING && current.liveTracker.isRepCountingAvailable -> {
                            "Live coaching and rep counting stopped."
                        }
                        current.liveTracker.trackerMode == LiveTrackerMode.CHOSEN_EXERCISE_COACHING -> "Live coaching stopped."
                        current.liveTracker.windowsAnalyzed == 0 -> "Live session stopped before the first exercise lock."
                        else -> "Live session stopped."
                    },
                ),
            )
        }
    }

    fun onLiveFrameSampled(bitmap: Bitmap, timestampMs: Long) {
        val liveTracker = _uiState.value.liveTracker
        if (
            !liveTracker.isSessionActive ||
            liveTracker.trackerMode != LiveTrackerMode.AUTO_RECOGNITION ||
            liveTracker.autoPhase != LiveAutoPhase.RECOGNIZING
        ) {
            bitmap.recycle()
            return
        }

        synchronized(liveFrameLock) {
            bufferedLiveFrames += BufferedLiveFrame(bitmap, timestampMs)
        }
        drainLiveFrameBufferIfReady()
    }

    fun onLivePoseTracked(frame: PoseTrackingFrame) {
        val liveTracker = _uiState.value.liveTracker
        if (!liveTracker.isSessionActive) {
            return
        }

        if (liveTracker.trackerMode == LiveTrackerMode.AUTO_RECOGNITION) {
            if (liveTracker.autoPhase == LiveAutoPhase.COUNTING) {
                handleLiveRepCounting(frame, liveTracker)
            }
            return
        }

        val selectedExercise = liveTracker.selectedExercise ?: return
        val snapshot = PoseFeatureExtractor.fromFrame(frame)
        if (liveTracker.isRepCountingAvailable) {
            handleChosenExerciseRepCounting(
                frame = frame,
                exercise = selectedExercise,
                snapshot = snapshot,
            )
        }
        val evaluation = liveExerciseCoach.evaluate(
            exercise = selectedExercise,
            snapshot = snapshot,
        )
        val nextCueState = if (evaluation.poseQualityMessage != null) {
            CueState()
        } else {
            CuePrioritizer.choose(lastCueState, evaluation.cue, frame.timestampMs)
        }
        lastCueState = nextCueState

        val currentCue = nextCueState.cue?.message
        val statusMessage = evaluation.poseQualityMessage ?: currentCue ?: evaluation.statusMessage
        maybeSpeakLiveCoachingGuidance(
            liveTracker = liveTracker,
            currentCue = currentCue,
            poseQualityMessage = evaluation.poseQualityMessage,
            timestampMs = frame.timestampMs,
        )

        _uiState.update { current ->
            current.copy(
                liveTracker = current.liveTracker.copy(
                    coachingTier = evaluation.supportTier,
                    setupHint = evaluation.setupHint,
                    coachingNote = evaluation.evidenceNote,
                    currentCue = currentCue,
                    poseQualityMessage = evaluation.poseQualityMessage,
                    isExperimentalExercise = evaluation.isExperimental,
                    statusMessage = statusMessage,
                    errorMessage = null,
                ),
            )
        }
    }

    fun onLiveCaptureEvent(event: LiveCaptureEvent) {
        when (event) {
            is LiveCaptureEvent.SaveAvailability -> {
                _uiState.update { current ->
                    current.copy(
                        liveTracker = current.liveTracker.copy(
                            saveRecordingSupported = event.isSaveAvailable,
                            saveRecordingEnabled = if (event.isSaveAvailable) {
                                current.liveTracker.saveRecordingEnabled
                            } else {
                                false
                            },
                            hardwareMessage = event.message,
                        ),
                    )
                }
            }

            is LiveCaptureEvent.RecordingState -> {
                _uiState.update { current ->
                    current.copy(
                        liveTracker = current.liveTracker.copy(
                            isRecording = event.isRecording,
                            hardwareMessage = event.message ?: current.liveTracker.hardwareMessage,
                        ),
                    )
                }
            }

            is LiveCaptureEvent.RecordingSaved -> {
                _uiState.update { current ->
                    current.copy(
                        liveTracker = current.liveTracker.copy(
                            isRecording = false,
                            savedRecordingName = event.displayName,
                            savedRecordingUri = event.outputUri,
                            hardwareMessage = "Saved the live tracker video locally after the session finished.",
                        ),
                    )
                }
            }
        }
    }

    fun onLiveCameraError(message: String) {
        _uiState.update { current ->
            current.copy(
                liveTracker = current.liveTracker.copy(errorMessage = message),
            )
        }
    }

    private fun analyzeRecognitionVideo(
        uri: Uri,
        selectedVideoName: String,
    ) {
        analyzerJob?.cancel()
        _uiState.update { current ->
            current.copy(
                workoutAnalyzer = current.workoutAnalyzer.copy(
                    selectedVideoUri = uri,
                    isAnalyzing = true,
                    selectedVideoName = selectedVideoName,
                    result = null,
                    feedbackResult = null,
                    errorMessage = null,
                ),
            )
        }

        analyzerJob = viewModelScope.launch {
            try {
                ensureModelReady()
                val result = videoAnalysisEngine.analyzeVideo(uri)
                _uiState.update { current ->
                    current.copy(
                        workoutAnalyzer = current.workoutAnalyzer.copy(
                            isAnalyzing = false,
                            selectedVideoUri = uri,
                            selectedVideoName = selectedVideoName,
                            result = result,
                            feedbackResult = null,
                            errorMessage = null,
                        ),
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _uiState.update { current ->
                    current.copy(
                        workoutAnalyzer = current.workoutAnalyzer.copy(
                            isAnalyzing = false,
                            selectedVideoUri = uri,
                            selectedVideoName = selectedVideoName,
                            result = null,
                            feedbackResult = null,
                            errorMessage = error.message ?: "Unable to analyze the selected workout video.",
                        ),
                    )
                }
            }
        }
    }

    private fun analyzeChosenExerciseVideo(
        uri: Uri,
        exercise: RecognizedExercise,
        selectedVideoName: String,
    ) {
        analyzerJob?.cancel()
        _uiState.update { current ->
            current.copy(
                workoutAnalyzer = current.workoutAnalyzer.copy(
                    selectedVideoUri = uri,
                    isAnalyzing = true,
                    selectedVideoName = selectedVideoName,
                    result = null,
                    feedbackResult = null,
                    errorMessage = null,
                ),
            )
        }

        analyzerJob = viewModelScope.launch {
            try {
                ensureModelReady()
                val feedbackResult = videoCoachingEngine.analyzeVideo(uri, exercise)
                _uiState.update { current ->
                    current.copy(
                        workoutAnalyzer = current.workoutAnalyzer.copy(
                            isAnalyzing = false,
                            selectedVideoUri = uri,
                            selectedVideoName = selectedVideoName,
                            result = null,
                            feedbackResult = feedbackResult,
                            errorMessage = null,
                        ),
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _uiState.update { current ->
                    current.copy(
                        workoutAnalyzer = current.workoutAnalyzer.copy(
                            isAnalyzing = false,
                            selectedVideoUri = uri,
                            selectedVideoName = selectedVideoName,
                            result = null,
                            feedbackResult = null,
                            errorMessage = error.message ?: "Unable to analyze the selected workout video for exercise feedback.",
                        ),
                    )
                }
            }
        }
    }

    private fun preloadModel() {
        viewModelScope.launch {
            try {
                ensureModelReady()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _uiState.update { current ->
                    current.copy(
                        modelStatus = current.modelStatus.copy(
                            isLoading = false,
                            isReady = false,
                            errorMessage = error.message ?: "Unable to load the on-device recognition model.",
                            detailMessage = "Model loading failed before the first recognition session started.",
                        ),
                    )
                }
            }
        }
    }

    private suspend fun ensureModelReady(): ModelAssetConfig {
        val currentStatus = _uiState.value.modelStatus
        if (!currentStatus.isLoading && currentStatus.isReady) {
            return recognitionEngine.ensureReady()
        }

        _uiState.update { current ->
            current.copy(
                modelStatus = current.modelStatus.copy(
                    isLoading = true,
                    detailMessage = "Loading the ExecuTorch model, label map, and preprocessing configuration.",
                    errorMessage = null,
                ),
            )
        }

        val config = recognitionEngine.ensureReady()
        val plannerSnapshot = workoutPlannerRepository.loadForToday()
        _uiState.update { current ->
            val selectedLiveExercise = current.liveTracker.selectedExercise
            val resolvedLiveSelection = selectedLiveExercise?.let { previous ->
                config.exercises.firstOrNull { it.id == previous.id || it.label == previous.label }
            }
            val selectedLiveProfile = resolvedLiveSelection?.let(ExerciseRuleCatalog::profileFor)
            val selectedAnalyzerExercise = current.workoutAnalyzer.selectedExercise
            val resolvedAnalyzerSelection = selectedAnalyzerExercise?.let { previous ->
                config.exercises.firstOrNull { it.id == previous.id || it.label == previous.label }
            }
            val selectedAnalyzerProfile = resolvedAnalyzerSelection?.let(ExerciseRuleCatalog::profileFor)

            current.copy(
                modelStatus = current.modelStatus.copy(
                    isLoading = false,
                    isReady = true,
                    errorMessage = null,
                    loadedClassCount = config.exercises.size,
                    detailMessage = if (config.runtimeVersionConfirmed) {
                        "Model ready with ExecuTorch ${config.runtimeVersion ?: ExerciseRecognitionEngine.EXPECTED_EXECUTORCH_RUNTIME_VERSION}."
                    } else {
                        "Model ready. Export runtime version was not recorded, so the app is pinned to ExecuTorch ${ExerciseRecognitionEngine.EXPECTED_EXECUTORCH_RUNTIME_VERSION}."
                    },
                ),
                liveTracker = current.liveTracker.copy(
                    availableExercises = config.exercises,
                    selectedExercise = resolvedLiveSelection,
                    coachingTier = selectedLiveProfile?.supportTier,
                    setupHint = selectedLiveProfile?.setupHint,
                    coachingNote = selectedLiveProfile?.evidenceNote,
                    isExperimentalExercise = selectedLiveProfile?.supportTier == CoachingSupportTier.EXPERIMENTAL,
                ),
                workoutAnalyzer = current.workoutAnalyzer.copy(
                    availableExercises = config.exercises,
                    selectedExercise = resolvedAnalyzerSelection,
                    coachingTier = selectedAnalyzerProfile?.supportTier,
                    setupHint = selectedAnalyzerProfile?.setupHint,
                    coachingNote = selectedAnalyzerProfile?.evidenceNote,
                    isExperimentalExercise = selectedAnalyzerProfile?.supportTier == CoachingSupportTier.EXPERIMENTAL,
                ),
                workoutPlanner = current.workoutPlanner.copy(
                    plannerDate = plannerSnapshot.plannerDate,
                    items = plannerSnapshot.items,
                    availableExercises = config.exercises,
                ),
            )
        }
        return config
    }

    private fun drainLiveFrameBufferIfReady() {
        val liveTracker = _uiState.value.liveTracker
        if (
            !liveTracker.isSessionActive ||
            liveTracker.trackerMode != LiveTrackerMode.AUTO_RECOGNITION ||
            liveTracker.autoPhase != LiveAutoPhase.RECOGNIZING
        ) {
            return
        }

        val windowFrames = synchronized(liveFrameLock) {
            if (liveInferenceInFlight || bufferedLiveFrames.size < RecognitionDecisionEngine.FRAMES_PER_WINDOW) {
                null
            } else {
                liveInferenceInFlight = true
                bufferedLiveFrames.take(RecognitionDecisionEngine.FRAMES_PER_WINDOW).also {
                    repeat(it.size) { bufferedLiveFrames.removeAt(0) }
                }
            }
        } ?: return

        liveInferenceJob = viewModelScope.launch {
            try {
                ensureModelReady()
                val prediction = recognitionEngine.analyzeWindow(
                    frames = windowFrames.map { it.bitmap },
                    startTimestampMs = windowFrames.first().timestampMs,
                    endTimestampMs = windowFrames.last().timestampMs,
                )
                updateLiveDecision(prediction)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _uiState.update { current ->
                    current.copy(
                        liveTracker = current.liveTracker.copy(
                            errorMessage = error.message ?: "Unable to run live exercise recognition.",
                        ),
                    )
                }
            } finally {
                windowFrames.forEach { frame ->
                    if (!frame.bitmap.isRecycled) {
                        frame.bitmap.recycle()
                    }
                }
                synchronized(liveFrameLock) {
                    liveInferenceInFlight = false
                }
                drainLiveFrameBufferIfReady()
            }
        }
    }

    private fun updateLiveDecision(prediction: WindowPrediction) {
        val liveTracker = _uiState.value.liveTracker
        if (
            !liveTracker.isSessionActive ||
            liveTracker.trackerMode != LiveTrackerMode.AUTO_RECOGNITION ||
            liveTracker.autoPhase != LiveAutoPhase.RECOGNIZING
        ) {
            return
        }

        val topExercise = prediction.topExercise
        if (topExercise == null) {
            _uiState.update { current ->
                current.copy(
                    liveTracker = current.liveTracker.copy(
                        confidence = prediction.topConfidence,
                        windowsAnalyzed = current.liveTracker.windowsAnalyzed + 1,
                        statusMessage = "Collecting frames for the first live exercise prediction.",
                        errorMessage = null,
                    ),
                )
            }
            return
        }

        lastCueState = CueState()
        resetRepCountingSession()
        clearLiveBuffers()
        val repCounterSupported = liveRepCounter.profileFor(topExercise) != null
        val lockedExerciseProfile = ExerciseRuleCatalog.profileFor(topExercise)
        val lockedStatusMessage = if (repCounterSupported) {
            buildRepCountingStatusMessage(topExercise, 0)
        } else {
            buildRepCountingUnavailableMessage(topExercise.label)
        }
        _uiState.update { current ->
            current.copy(
                liveTracker = current.liveTracker.copy(
                    dominantLabel = topExercise.label,
                    confidence = prediction.topConfidence,
                    windowsAnalyzed = current.liveTracker.windowsAnalyzed + 1,
                    lockedAutoExercise = topExercise,
                    repCount = 0,
                    isRepCountingAvailable = repCounterSupported,
                    autoPhase = if (repCounterSupported) {
                        LiveAutoPhase.COUNTING
                    } else {
                        LiveAutoPhase.COUNTING_UNAVAILABLE
                    },
                    repStatusMessage = lockedStatusMessage,
                    coachingTier = lockedExerciseProfile.supportTier,
                    setupHint = lockedExerciseProfile.setupHint,
                    coachingNote = lockedExerciseProfile.evidenceNote,
                    isExperimentalExercise = lockedExerciseProfile.supportTier == CoachingSupportTier.EXPERIMENTAL,
                    currentCue = null,
                    poseQualityMessage = null,
                    statusMessage = lockedStatusMessage,
                    errorMessage = null,
                ),
            )
        }
    }

    private fun handleChosenExerciseRepCounting(
        frame: PoseTrackingFrame,
        exercise: RecognizedExercise,
        snapshot: com.example.capstone_project.coaching.PoseFeatureSnapshot,
    ) {
        if (
            lastRepCountProcessedAt != UNSET_REP_TIMESTAMP_MS &&
            frame.timestampMs - lastRepCountProcessedAt < LIVE_REP_COUNT_SAMPLE_INTERVAL_MS
        ) {
            return
        }

        lastRepCountProcessedAt = frame.timestampMs
        val update = liveRepCounter.update(
            exercise = exercise,
            previous = repCounterState,
            snapshot = snapshot,
        )
        repCounterState = update.sessionState

        _uiState.update { current ->
            current.copy(
                liveTracker = current.liveTracker.copy(
                    repCount = update.sessionState.repCount,
                    repStatusMessage = buildRepCountingStatusMessage(
                        exercise = exercise,
                        repCount = update.sessionState.repCount,
                    ),
                    errorMessage = null,
                ),
            )
        }
    }

    private fun handleLiveRepCounting(
        frame: PoseTrackingFrame,
        liveTracker: LiveTrackerUiState,
    ) {
        val lockedExercise = liveTracker.lockedAutoExercise ?: return
        if (
            lastRepCountProcessedAt != UNSET_REP_TIMESTAMP_MS &&
            frame.timestampMs - lastRepCountProcessedAt < LIVE_REP_COUNT_SAMPLE_INTERVAL_MS
        ) {
            return
        }

        lastRepCountProcessedAt = frame.timestampMs
        val update = liveRepCounter.update(
            exercise = lockedExercise,
            previous = repCounterState,
            snapshot = PoseFeatureExtractor.fromFrame(frame),
        )
        repCounterState = update.sessionState

        val statusMessage = update.poseQualityMessage ?: buildRepCountingStatusMessage(
            exercise = lockedExercise,
            repCount = update.sessionState.repCount,
        )

        _uiState.update { current ->
            current.copy(
                liveTracker = current.liveTracker.copy(
                    repCount = update.sessionState.repCount,
                    repStatusMessage = statusMessage,
                    currentCue = null,
                    poseQualityMessage = update.poseQualityMessage,
                    statusMessage = statusMessage,
                    errorMessage = null,
                ),
            )
        }
    }

    private fun buildRepCountingStatusMessage(
        exercise: RecognizedExercise,
        repCount: Int,
    ): String {
        return if (liveRepCounter.counterOutputKindFor(exercise) == RepCounterOutputKind.HOLD_SECONDS) {
            "Holding ${exercise.label}. Time: ${repCount}s."
        } else {
            "Counting ${exercise.label} reps. Reps: $repCount."
        }
    }

    private fun buildRepCountingUnavailableMessage(exerciseLabel: String): String {
        return "Recognized $exerciseLabel. Rep counting is not available yet for this exercise. Stop the session to reset."
    }

    private fun resetRepCountingSession() {
        repCounterState = RepCounterSessionState()
        lastRepCountProcessedAt = UNSET_REP_TIMESTAMP_MS
    }

    private fun maybeSpeakLiveCoachingGuidance(
        liveTracker: LiveTrackerUiState,
        currentCue: String?,
        poseQualityMessage: String?,
        timestampMs: Long,
    ) {
        val candidate = LiveCoachingSpeechPolicy.selectCandidate(
            poseQualityMessage = poseQualityMessage,
            currentCue = currentCue,
            timestampMs = timestampMs,
        )
        val evaluation = LiveCoachingSpeechPolicy.prepare(
            sessionActive = liveTracker.isSessionActive,
            trackerMode = liveTracker.trackerMode,
            isVoiceCoachingEnabled = liveTracker.isVoiceCoachingEnabled,
            candidate = candidate,
            previous = liveCoachingSpeechState,
            isCurrentlySpeaking = liveCoachingSpeechController?.isSpeaking() == true,
        )
        liveCoachingSpeechState = evaluation.state
        val speechCandidate = evaluation.candidate ?: return
        if (!evaluation.shouldSpeak) {
            return
        }

        val controller = ensureLiveCoachingSpeechController()
        val isStillRelevant = {
            val current = _uiState.value.liveTracker
            val currentCandidate = LiveCoachingSpeechPolicy.selectCandidate(
                poseQualityMessage = current.poseQualityMessage,
                currentCue = current.currentCue,
                timestampMs = speechCandidate.timestampMs,
            )
            current.isSessionActive &&
                current.trackerMode == LiveTrackerMode.CHOSEN_EXERCISE_COACHING &&
                current.isVoiceCoachingEnabled &&
                currentCandidate?.source == speechCandidate.source &&
                currentCandidate.text == speechCandidate.text
        }
        controller.trySpeak(
            text = speechCandidate.text,
            speakerId = liveTracker.selectedKittenVoiceId,
            isStillRelevant = isStillRelevant,
            onPlaybackStarted = {
                if (isStillRelevant()) {
                    liveCoachingSpeechState = LiveCoachingSpeechPolicy.recordSpoken(
                        previous = liveCoachingSpeechState,
                        candidate = speechCandidate,
                    )
                }
            },
            onStatusChanged = ::updateVoiceCoachingEngineStatus,
        )
    }

    private fun ensureLiveCoachingSpeechController(): LiveCoachingSpeechController {
        return liveCoachingSpeechController ?: LiveCoachingSpeechController(
            context = getApplication<Application>().applicationContext,
        ).also { controller ->
            liveCoachingSpeechController = controller
        }
    }

    private fun prepareLiveCoachingSpeechController() {
        ensureLiveCoachingSpeechController().prepare(
            onStatusChanged = ::updateVoiceCoachingEngineStatus,
        )
    }

    private fun updateVoiceCoachingEngineStatus(status: VoiceCoachingEngineStatus) {
        _uiState.update { current ->
            if (!current.liveTracker.isVoiceCoachingEnabled) {
                current
            } else {
                current.copy(
                    liveTracker = current.liveTracker.copy(
                        voiceCoachingEngineStatus = status,
                    ),
                )
            }
        }
    }

    private fun resetVoiceCoachingSession(stopSpeaking: Boolean) {
        liveCoachingSpeechState = LiveCoachingSpeechState()
        if (stopSpeaking) {
            liveCoachingSpeechController?.stop()
        }
    }

    private fun restoreKittenVoiceSelection() {
        val speakerId = getApplication<Application>()
            .getSharedPreferences(VOICE_PREFERENCES_NAME, Context.MODE_PRIVATE)
            .getInt(KITTEN_VOICE_ID_KEY, DEFAULT_KITTEN_VOICE_ID)
            .takeIf { savedId -> KITTEN_VOICE_OPTIONS.any { option -> option.id == savedId } }
            ?: DEFAULT_KITTEN_VOICE_ID
        _uiState.update { current ->
            current.copy(
                liveTracker = current.liveTracker.copy(
                    selectedKittenVoiceId = speakerId,
                ),
            )
        }
    }

    private fun syncPlannerSnapshot() {
        updatePlannerState(
            snapshot = workoutPlannerRepository.loadForToday(),
            keepCustomDialogOpen = false,
            customExerciseDraft = "",
            errorMessage = null,
        )
    }

    private fun updatePlannerFromRepository(
        operation: WorkoutPlannerRepository.() -> WorkoutPlannerSnapshot,
    ) {
        runCatching {
            workoutPlannerRepository.operation()
        }.onSuccess { snapshot ->
            updatePlannerState(
                snapshot = snapshot,
                keepCustomDialogOpen = false,
                customExerciseDraft = "",
                errorMessage = null,
            )
        }.onFailure { error ->
            _uiState.update { current ->
                current.copy(
                    workoutPlanner = current.workoutPlanner.copy(
                        errorMessage = error.message ?: "Unable to update today's workout planner.",
                    ),
                )
            }
        }
    }

    private fun updatePlannerState(
        snapshot: WorkoutPlannerSnapshot,
        keepCustomDialogOpen: Boolean,
        customExerciseDraft: String,
        errorMessage: String?,
    ) {
        _uiState.update { current ->
            current.copy(
                workoutPlanner = current.workoutPlanner.copy(
                    plannerDate = snapshot.plannerDate,
                    items = snapshot.items,
                    isAddingCustomExercise = keepCustomDialogOpen,
                    customExerciseDraft = customExerciseDraft,
                    errorMessage = errorMessage,
                ),
            )
        }
    }

    private fun clearLiveBuffers() {
        synchronized(liveFrameLock) {
            bufferedLiveFrames.forEach { frame ->
                if (!frame.bitmap.isRecycled) {
                    frame.bitmap.recycle()
                }
            }
            bufferedLiveFrames.clear()
            recentLivePredictions.clear()
        }
    }

    private fun resolveDisplayName(uri: Uri): String {
        val contentResolver = getApplication<Application>().contentResolver
        var displayName: String? = null
        val cursor: Cursor? = contentResolver.query(uri, null, null, null, null)
        cursor?.use {
            val nameIndex = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (nameIndex != -1 && it.moveToFirst()) {
                displayName = it.getString(nameIndex)
            }
        }
        return displayName ?: uri.lastPathSegment ?: "Selected workout video"
    }

    private data class BufferedLiveFrame(
        val bitmap: Bitmap,
        val timestampMs: Long,
    )

    override fun onCleared() {
        liveInferenceJob?.cancel()
        analyzerJob?.cancel()
        liveCoachingSpeechController?.shutdown()
        liveCoachingSpeechController = null
        super.onCleared()
    }

    companion object {
        private const val VOICE_PREFERENCES_NAME = "live_voice_coaching"
        private const val KITTEN_VOICE_ID_KEY = "kitten_voice_id"
        private const val UNSET_REP_TIMESTAMP_MS = -1L
        private const val LIVE_REP_COUNT_SAMPLE_INTERVAL_MS =
            (RecognitionDecisionEngine.WINDOW_DURATION_MS + RecognitionDecisionEngine.FRAMES_PER_WINDOW - 1) /
                RecognitionDecisionEngine.FRAMES_PER_WINDOW
    }
}
