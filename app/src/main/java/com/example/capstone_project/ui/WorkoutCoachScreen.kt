package com.example.capstone_project.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.capstone_project.BuildConfig
import com.example.capstone_project.camera.LiveCaptureEvent
import com.example.capstone_project.camera.LiveCameraPreview
import com.example.capstone_project.coaching.CoachingSupportTier
import com.example.capstone_project.coaching.LiveAutoPhase
import com.example.capstone_project.coaching.LiveTrackerMode
import com.example.capstone_project.mediapipe.PoseTrackingFrame
import com.example.capstone_project.planner.WorkoutPlannerItem
import com.example.capstone_project.recognition.AppMode
import com.example.capstone_project.recognition.RecognitionResult
import com.example.capstone_project.recognition.RecognizedExercise
import com.example.capstone_project.speech.KITTEN_VOICE_OPTIONS
import com.example.capstone_project.speech.VoiceCoachingEngineStatus
import com.example.capstone_project.ui.theme.Capstone_projectTheme
import com.example.capstone_project.video.OfflineCoachingResult
import com.example.capstone_project.video.OfflineFeedbackKind

@Composable
fun WorkoutCoachApp(
    viewModel: WorkoutCoachViewModel = viewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    Capstone_projectTheme {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            WorkoutCoachScreen(
                uiState = uiState,
                onOpenMode = viewModel::openMode,
                onBackToHome = viewModel::returnToHome,
                onSetTrackerMode = viewModel::setLiveTrackerMode,
                onSelectExercise = viewModel::selectLiveExercise,
                onSetSaveRecordingEnabled = viewModel::setSaveRecordingEnabled,
                onSetVoiceCoachingEnabled = viewModel::setVoiceCoachingEnabled,
                onSetKittenVoiceId = viewModel::setKittenVoiceId,
                onStartLiveSession = viewModel::startLiveSession,
                onStopLiveSession = viewModel::stopLiveSession,
                onLiveFrameSampled = viewModel::onLiveFrameSampled,
                onLivePoseTracked = viewModel::onLivePoseTracked,
                onLiveCameraError = viewModel::onLiveCameraError,
                onLiveCaptureEvent = viewModel::onLiveCaptureEvent,
                onSetAnalyzerMode = viewModel::setWorkoutAnalyzerMode,
                onSelectAnalyzerExercise = viewModel::selectAnalyzerExercise,
                onChooseAnalyzerVideo = viewModel::selectAnalyzerVideo,
                onAnalyzeSelectedVideo = viewModel::analyzeSelectedVideo,
                onAddPlannerExercise = viewModel::addPlannerExercise,
                onStartPlannerCustomExercise = viewModel::startPlannerCustomExercise,
                onUpdatePlannerCustomExerciseDraft = viewModel::updatePlannerCustomExerciseDraft,
                onDismissPlannerCustomExercise = viewModel::dismissPlannerCustomExercise,
                onConfirmPlannerCustomExercise = viewModel::confirmPlannerCustomExercise,
                onSetPlannerItemCompleted = viewModel::setPlannerItemCompleted,
                onDeletePlannerExercise = viewModel::deletePlannerExercise,
            )
        }
    }
}

@Composable
private fun WorkoutCoachScreen(
    uiState: WorkoutCoachUiState,
    onOpenMode: (AppMode) -> Unit,
    onBackToHome: () -> Unit,
    onSetTrackerMode: (LiveTrackerMode) -> Unit,
    onSelectExercise: (RecognizedExercise) -> Unit,
    onSetSaveRecordingEnabled: (Boolean) -> Unit,
    onSetVoiceCoachingEnabled: (Boolean) -> Unit,
    onSetKittenVoiceId: (Int) -> Unit,
    onStartLiveSession: () -> Unit,
    onStopLiveSession: () -> Unit,
    onLiveFrameSampled: (Bitmap, Long) -> Unit,
    onLivePoseTracked: (PoseTrackingFrame) -> Unit,
    onLiveCameraError: (String) -> Unit,
    onLiveCaptureEvent: (LiveCaptureEvent) -> Unit,
    onSetAnalyzerMode: (WorkoutAnalyzerMode) -> Unit,
    onSelectAnalyzerExercise: (RecognizedExercise) -> Unit,
    onChooseAnalyzerVideo: (Uri) -> Unit,
    onAnalyzeSelectedVideo: () -> Unit,
    onAddPlannerExercise: (RecognizedExercise) -> Unit,
    onStartPlannerCustomExercise: () -> Unit,
    onUpdatePlannerCustomExerciseDraft: (String) -> Unit,
    onDismissPlannerCustomExercise: () -> Unit,
    onConfirmPlannerCustomExercise: () -> Unit,
    onSetPlannerItemCompleted: (String, Boolean) -> Unit,
    onDeletePlannerExercise: (String) -> Unit,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Header(
                    activeMode = uiState.activeMode,
                    onBackToHome = onBackToHome,
                )
            }

            if (uiState.modelStatus.isLoading || uiState.modelStatus.errorMessage != null) {
                item {
                    ModelStatusNotice(modelStatus = uiState.modelStatus)
                }
            }

            item {
                when (uiState.activeMode) {
                    null -> HomeModePicker(onOpenMode = onOpenMode)
                    AppMode.REAL_TIME_TRACKER -> LiveTrackerSection(
                        uiState = uiState.liveTracker,
                        onSetTrackerMode = onSetTrackerMode,
                        onSelectExercise = onSelectExercise,
                        onSetSaveRecordingEnabled = onSetSaveRecordingEnabled,
                        onSetVoiceCoachingEnabled = onSetVoiceCoachingEnabled,
                        onSetKittenVoiceId = onSetKittenVoiceId,
                        onStartLiveSession = onStartLiveSession,
                        onStopLiveSession = onStopLiveSession,
                        onLiveFrameSampled = onLiveFrameSampled,
                        onLivePoseTracked = onLivePoseTracked,
                        onLiveCameraError = onLiveCameraError,
                        onLiveCaptureEvent = onLiveCaptureEvent,
                    )

                    AppMode.WORKOUT_ANALYZER -> WorkoutAnalyzerSection(
                        uiState = uiState.workoutAnalyzer,
                        onSetAnalyzerMode = onSetAnalyzerMode,
                        onSelectExercise = onSelectAnalyzerExercise,
                        onChooseVideo = onChooseAnalyzerVideo,
                        onAnalyzeSelectedVideo = onAnalyzeSelectedVideo,
                    )

                    AppMode.WORKOUT_PLANNER -> WorkoutPlannerSection(
                        uiState = uiState.workoutPlanner,
                        onAddExercise = onAddPlannerExercise,
                        onStartCustomExercise = onStartPlannerCustomExercise,
                        onUpdateCustomExerciseDraft = onUpdatePlannerCustomExerciseDraft,
                        onDismissCustomExercise = onDismissPlannerCustomExercise,
                        onConfirmCustomExercise = onConfirmPlannerCustomExercise,
                        onSetItemCompleted = onSetPlannerItemCompleted,
                        onDeleteExercise = onDeletePlannerExercise,
                    )
                }
            }
        }
    }
}

@Composable
private fun Header(
    activeMode: AppMode?,
    onBackToHome: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (activeMode != null) {
            TextButton(
                onClick = onBackToHome,
                modifier = Modifier.padding(start = 0.dp),
            ) {
                Text("Back")
            }
        }
        Text(
            text = "EGO Coach",
            style = MaterialTheme.typography.headlineLarge,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = when (activeMode) {
                null -> "Train, review, or plan your workout day."
                AppMode.REAL_TIME_TRACKER -> "Live Tracker"
                AppMode.WORKOUT_ANALYZER -> "Workout Analyzer"
                AppMode.WORKOUT_PLANNER -> "Workout Planner"
            },
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = when (activeMode) {
                null -> "Choose a live session, upload one workout video, or build today's exercise checklist in one clean, on-device app."
                AppMode.REAL_TIME_TRACKER -> "Front-camera coaching and recognition with only the most important information shown up front."
                AppMode.WORKOUT_ANALYZER -> "Upload one video for auto recognition or choose one exercise and get MediaPipe feedback with a simple summary first."
                AppMode.WORKOUT_PLANNER -> "Build today's workout checklist with supported model exercises or your own custom exercise names."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ModelStatusNotice(
    modelStatus: ModelStatusUiState,
) {
    val accentColor = if (modelStatus.errorMessage != null) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = accentColor),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = if (modelStatus.errorMessage != null) "Model issue" else "Preparing EGO Coach",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            if (modelStatus.isLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            Text(
                text = modelStatus.errorMessage ?: "Loading the on-device model so live tracking and video analysis are ready when you start.",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun HomeModePicker(
    onOpenMode: (AppMode) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Card(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
            ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "A cleaner way to train",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "Use the front camera for live guidance, upload a clip for recognition or feedback, or plan your day with a simple checklist.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        HomeChoiceCard(
            title = "Real-time tracker",
            body = "Camera-first live tracking for exercise recognition or chosen-exercise coaching.",
            actionLabel = "Open live tracker",
            onClick = { onOpenMode(AppMode.REAL_TIME_TRACKER) },
        )
        HomeChoiceCard(
            title = "Workout analyzer",
            body = "Upload one video for auto recognition or chosen-exercise feedback with a summary and timeline.",
            actionLabel = "Open workout analyzer",
            onClick = { onOpenMode(AppMode.WORKOUT_ANALYZER) },
        )
        HomeChoiceCard(
            title = "Workout planner",
            body = "Build today's exercise checklist with the 22 supported movements or add your own custom exercises.",
            actionLabel = "Open workout planner",
            onClick = { onOpenMode(AppMode.WORKOUT_PLANNER) },
        )
    }
}

@Composable
private fun HomeChoiceCard(
    title: String,
    body: String,
    actionLabel: String,
    onClick: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = onClick) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
private fun WorkoutPlannerSection(
    uiState: WorkoutPlannerUiState,
    onAddExercise: (RecognizedExercise) -> Unit,
    onStartCustomExercise: () -> Unit,
    onUpdateCustomExerciseDraft: (String) -> Unit,
    onDismissCustomExercise: () -> Unit,
    onConfirmCustomExercise: () -> Unit,
    onSetItemCompleted: (String, Boolean) -> Unit,
    onDeleteExercise: (String) -> Unit,
) {
    var addMenuExpanded by rememberSaveable { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Today's workout plan",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "Add supported exercises or your own custom movement, then tick each item off as you finish it.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                DetailRow(
                    label = "Planner date",
                    value = uiState.plannerDate.ifBlank { "Today" },
                )
                Text(
                    text = "The 22 model-supported exercises are listed first, followed by Other exercise.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Box {
                    Button(
                        onClick = { addMenuExpanded = true },
                    ) {
                        Text("Add new exercise")
                    }
                    DropdownMenu(
                        expanded = addMenuExpanded,
                        onDismissRequest = { addMenuExpanded = false },
                    ) {
                        uiState.availableExercises.forEach { exercise ->
                            DropdownMenuItem(
                                text = { Text(exercise.label) },
                                onClick = {
                                    addMenuExpanded = false
                                    onAddExercise(exercise)
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Other exercise") },
                            onClick = {
                                addMenuExpanded = false
                                onStartCustomExercise()
                            },
                        )
                    }
                }
            }
        }

        if (uiState.errorMessage != null && !uiState.isAddingCustomExercise) {
            MessageCard(
                title = "Need attention",
                body = uiState.errorMessage,
                accent = MaterialTheme.colorScheme.errorContainer,
            )
        }

        if (uiState.items.isEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "No exercises planned yet",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Use Add new exercise to build today's checklist.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            WorkoutPlannerChecklistCard(
                items = uiState.items,
                onSetItemCompleted = onSetItemCompleted,
                onDeleteExercise = onDeleteExercise,
            )
        }
    }

    if (uiState.isAddingCustomExercise) {
        AlertDialog(
            onDismissRequest = onDismissCustomExercise,
            title = {
                Text("Other exercise")
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Type the exercise you want to add to today's workout checklist.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    OutlinedTextField(
                        value = uiState.customExerciseDraft,
                        onValueChange = onUpdateCustomExerciseDraft,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Exercise name") },
                        singleLine = true,
                    )
                    uiState.errorMessage?.let { message ->
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = onConfirmCustomExercise,
                    enabled = uiState.customExerciseDraft.trim().isNotEmpty(),
                ) {
                    Text("Add")
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissCustomExercise) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun WorkoutPlannerChecklistCard(
    items: List<WorkoutPlannerItem>,
    onSetItemCompleted: (String, Boolean) -> Unit,
    onDeleteExercise: (String) -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Checklist",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            items.forEachIndexed { index, item ->
                if (index > 0) {
                    HorizontalDivider()
                }
                WorkoutPlannerChecklistRow(
                    item = item,
                    onSetItemCompleted = onSetItemCompleted,
                    onDeleteExercise = onDeleteExercise,
                )
            }
        }
    }
}

@Composable
private fun WorkoutPlannerChecklistRow(
    item: WorkoutPlannerItem,
    onSetItemCompleted: (String, Boolean) -> Unit,
    onDeleteExercise: (String) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = item.isCompleted,
            onCheckedChange = { isChecked ->
                onSetItemCompleted(item.id, isChecked)
            },
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = item.label,
                style = MaterialTheme.typography.bodyLarge,
                textDecoration = if (item.isCompleted) TextDecoration.LineThrough else TextDecoration.None,
                color = if (item.isCompleted) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
            Text(
                text = if (item.isCompleted) "Finished" else "Pending",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(
            onClick = { onDeleteExercise(item.id) },
        ) {
            Text("Delete")
        }
    }
}

@Composable
private fun LiveTrackerSection(
    uiState: LiveTrackerUiState,
    onSetTrackerMode: (LiveTrackerMode) -> Unit,
    onSelectExercise: (RecognizedExercise) -> Unit,
    onSetSaveRecordingEnabled: (Boolean) -> Unit,
    onSetVoiceCoachingEnabled: (Boolean) -> Unit,
    onSetKittenVoiceId: (Int) -> Unit,
    onStartLiveSession: () -> Unit,
    onStopLiveSession: () -> Unit,
    onLiveFrameSampled: (Bitmap, Long) -> Unit,
    onLivePoseTracked: (PoseTrackingFrame) -> Unit,
    onLiveCameraError: (String) -> Unit,
    onLiveCaptureEvent: (LiveCaptureEvent) -> Unit,
) {
    val context = LocalContext.current
    val isManualMode = uiState.trackerMode == LiveTrackerMode.CHOSEN_EXERCISE_COACHING
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA,
            ) == PackageManager.PERMISSION_GRANTED,
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasCameraPermission = granted
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        TrackerModeCard(
            trackerMode = uiState.trackerMode,
            onSetTrackerMode = onSetTrackerMode,
        )

        if (isManualMode) {
            ExercisePickerCard(
                uiState = uiState,
                onSelectExercise = onSelectExercise,
            )
        }

        if (hasCameraPermission) {
            CameraStage(
                uiState = uiState,
                onLiveFrameSampled = onLiveFrameSampled,
                onLivePoseTracked = onLivePoseTracked,
                onLiveCameraError = onLiveCameraError,
                onLiveCaptureEvent = onLiveCaptureEvent,
            )
        } else {
            PermissionCard(
                onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
            )
        }

        LiveTrackerSummaryCard(uiState = uiState)

        ControlsCard(
            uiState = uiState,
            onSetSaveRecordingEnabled = onSetSaveRecordingEnabled,
            onSetVoiceCoachingEnabled = onSetVoiceCoachingEnabled,
            onSetKittenVoiceId = onSetKittenVoiceId,
            onStartLiveSession = onStartLiveSession,
            onStopLiveSession = onStopLiveSession,
        )

        uiState.errorMessage?.let { error ->
            MessageCard(
                title = "Need attention",
                body = error,
                accent = MaterialTheme.colorScheme.errorContainer,
            )
        }
    }
}

@Composable
private fun TrackerModeCard(
    trackerMode: LiveTrackerMode,
    onSetTrackerMode: (LiveTrackerMode) -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Live mode",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ModeOptionButton(
                    label = "Auto",
                    isSelected = trackerMode == LiveTrackerMode.AUTO_RECOGNITION,
                    onClick = { onSetTrackerMode(LiveTrackerMode.AUTO_RECOGNITION) },
                )
                ModeOptionButton(
                    label = "Chosen exercise",
                    isSelected = trackerMode == LiveTrackerMode.CHOSEN_EXERCISE_COACHING,
                    onClick = { onSetTrackerMode(LiveTrackerMode.CHOSEN_EXERCISE_COACHING) },
                )
            }
        }
    }
}

@Composable
private fun RowScope.ModeOptionButton(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    if (isSelected) {
        Button(
            onClick = onClick,
            modifier = Modifier.weight(1f),
        ) {
            Text(label)
        }
    } else {
        OutlinedButton(
            onClick = onClick,
            modifier = Modifier.weight(1f),
        ) {
            Text(label)
        }
    }
}

@Composable
private fun CameraStage(
    uiState: LiveTrackerUiState,
    onLiveFrameSampled: (Bitmap, Long) -> Unit,
    onLivePoseTracked: (PoseTrackingFrame) -> Unit,
    onLiveCameraError: (String) -> Unit,
    onLiveCaptureEvent: (LiveCaptureEvent) -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(3f / 4f),
        ) {
            LiveCameraPreview(
                modifier = Modifier.fillMaxSize(),
                isSessionActive = uiState.isSessionActive,
                shouldSaveRecording = uiState.saveRecordingEnabled,
                shouldSampleRecognitionFrames = uiState.trackerMode == LiveTrackerMode.AUTO_RECOGNITION &&
                    uiState.autoPhase == LiveAutoPhase.RECOGNIZING,
                onFrameSampled = onLiveFrameSampled,
                onPoseTracked = onLivePoseTracked,
                onError = onLiveCameraError,
                onCaptureEvent = onLiveCaptureEvent,
            )

            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (uiState.trackerMode == LiveTrackerMode.AUTO_RECOGNITION) {
                    StatusChip(
                        text = "Auto recognition",
                        background = MaterialTheme.colorScheme.primaryContainer,
                        content = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                } else {
                    StatusChip(
                        text = uiState.selectedExercise?.label ?: "Choose exercise",
                        background = MaterialTheme.colorScheme.surface,
                        content = MaterialTheme.colorScheme.onSurface,
                    )
                    if (uiState.isExperimentalExercise) {
                        StatusChip(
                            text = "Experimental",
                            background = MaterialTheme.colorScheme.tertiaryContainer,
                            content = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                    }
                }
            }

            val repOverlayExercise = when {
                uiState.trackerMode == LiveTrackerMode.AUTO_RECOGNITION &&
                    uiState.autoPhase == LiveAutoPhase.COUNTING -> {
                    uiState.lockedAutoExercise
                }

                uiState.trackerMode == LiveTrackerMode.CHOSEN_EXERCISE_COACHING &&
                    uiState.isSessionActive &&
                    uiState.isRepCountingAvailable -> {
                    uiState.selectedExercise
                }

                else -> null
            }

            if (repOverlayExercise != null) {
                RepCountOverlay(
                    text = buildRepCountOverlayText(
                        exerciseLabel = repOverlayExercise.label,
                        repCount = uiState.repCount,
                    ),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 18.dp),
                )
            }
        }
    }
}

@Composable
private fun PermissionCard(
    onRequestPermission: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Camera access is required for live coaching.",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "Grant access once and EGO Coach can use the front camera for tracking and guidance.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Button(onClick = onRequestPermission) {
                Text("Grant camera access")
            }
        }
    }
}

@Composable
private fun ExercisePickerCard(
    uiState: LiveTrackerUiState,
    onSelectExercise: (RecognizedExercise) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Choose exercise",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "Pick one movement from the 22-class list and EGO Coach will switch to the matching live rule set.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Box {
                OutlinedButton(
                    onClick = { expanded = true },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(uiState.selectedExercise?.label ?: "Select exercise")
                }
                DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false },
                ) {
                    uiState.availableExercises.forEach { exercise ->
                        DropdownMenuItem(
                            text = { Text(exercise.label) },
                            onClick = {
                                expanded = false
                                onSelectExercise(exercise)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveTrackerSummaryCard(
    uiState: LiveTrackerUiState,
) {
    val isManualMode = uiState.trackerMode == LiveTrackerMode.CHOSEN_EXERCISE_COACHING
    val summary = if (isManualMode) {
        buildManualSummary(uiState)
    } else {
        buildAutoSummary(uiState)
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (summary.label != null) {
                Text(
                    text = summary.label,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (summary.chips.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    summary.chips.forEach { chip ->
                        StatusChip(
                            text = chip.text,
                            background = chip.background,
                            content = chip.content,
                        )
                    }
                }
            }
            Text(
                text = summary.headline,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = summary.supporting,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ControlsCard(
    uiState: LiveTrackerUiState,
    onSetSaveRecordingEnabled: (Boolean) -> Unit,
    onSetVoiceCoachingEnabled: (Boolean) -> Unit,
    onSetKittenVoiceId: (Int) -> Unit,
    onStartLiveSession: () -> Unit,
    onStopLiveSession: () -> Unit,
) {
    val isManualMode = uiState.trackerMode == LiveTrackerMode.CHOSEN_EXERCISE_COACHING
    val startEnabled = !isManualMode || uiState.selectedExercise != null

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Button(
                onClick = if (uiState.isSessionActive) onStopLiveSession else onStartLiveSession,
                enabled = uiState.isSessionActive || startEnabled,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    if (uiState.isSessionActive) {
                        if (isManualMode) "Stop coaching"
                        else "Stop live tracking"
                    } else {
                        if (isManualMode) "Start coaching"
                        else "Start live tracking"
                    },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Save session video",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = if (uiState.saveRecordingSupported) {
                            "Keep a local front-camera recording while the session runs."
                        } else {
                            "Saving is unavailable on this device for this session."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = uiState.saveRecordingEnabled,
                    onCheckedChange = onSetSaveRecordingEnabled,
                    enabled = uiState.saveRecordingSupported && !uiState.isSessionActive,
                )
            }

            if (isManualMode) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Voice coaching",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "Read short coaching cues with the bundled offline KittenTTS voice. Android speech is used only if local synthesis fails.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = uiState.isVoiceCoachingEnabled,
                        onCheckedChange = onSetVoiceCoachingEnabled,
                    )
                }

                if (uiState.isVoiceCoachingEnabled) {
                    Text(
                        text = uiState.voiceCoachingEngineStatus.displayMessage(),
                        style = MaterialTheme.typography.bodySmall,
                        color = when (uiState.voiceCoachingEngineStatus) {
                            VoiceCoachingEngineStatus.FALLBACK -> MaterialTheme.colorScheme.tertiary
                            else -> MaterialTheme.colorScheme.primary
                        },
                    )

                    if (BuildConfig.DEBUG) {
                        KittenVoicePicker(
                            selectedSpeakerId = uiState.selectedKittenVoiceId,
                            onSelectSpeaker = onSetKittenVoiceId,
                        )
                    }
                }
            }

            if (uiState.isRecording) {
                StatusChip(
                    text = "Saving session video",
                    background = MaterialTheme.colorScheme.primaryContainer,
                    content = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }

            if (isManualMode && uiState.selectedExercise == null) {
                Text(
                    text = "Choose one exercise first so coaching can use the correct rule set.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun KittenVoicePicker(
    selectedSpeakerId: Int,
    onSelectSpeaker: (Int) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedVoice = KITTEN_VOICE_OPTIONS.firstOrNull { option ->
        option.id == selectedSpeakerId
    } ?: KITTEN_VOICE_OPTIONS[1]

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "Evaluation voice",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Box {
            OutlinedButton(
                onClick = { expanded = true },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(selectedVoice.label)
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
            ) {
                KITTEN_VOICE_OPTIONS.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option.label) },
                        onClick = {
                            expanded = false
                            onSelectSpeaker(option.id)
                        },
                    )
                }
            }
        }
    }
}

private fun VoiceCoachingEngineStatus.displayMessage(): String = when (this) {
    VoiceCoachingEngineStatus.OFF -> "Voice coaching is off."
    VoiceCoachingEngineStatus.PREPARING -> "Preparing offline voice..."
    VoiceCoachingEngineStatus.READY -> "Offline voice ready."
    VoiceCoachingEngineStatus.FALLBACK -> "Using Android voice fallback."
}

@Composable
private fun LiveTrackerDetails(
    uiState: LiveTrackerUiState,
    isManualMode: Boolean,
) {
    val detailRows = buildList {
        add("Status" to uiState.statusMessage)
        if (!isManualMode) {
            add("Confidence" to "${(uiState.confidence * 100).toInt()}%")
            add("Windows analyzed" to uiState.windowsAnalyzed.toString())
        }
        uiState.setupHint?.takeIf { it.isNotBlank() }?.let { add("Camera setup" to it) }
        uiState.coachingNote?.takeIf { it.isNotBlank() }?.let { add("Coaching note" to it) }
        uiState.poseQualityMessage?.takeIf { it.isNotBlank() }?.let { add("Pose quality" to it) }
        uiState.hardwareMessage?.takeIf { it.isNotBlank() }?.let { add("Device note" to it) }
        uiState.savedRecordingName?.takeIf { it.isNotBlank() }?.let { add("Latest saved video" to it) }
        if (isManualMode) {
            add(
                "Support tier" to when (uiState.coachingTier) {
                    CoachingSupportTier.STRONG -> "Strong V3 coaching"
                    CoachingSupportTier.EXPERIMENTAL -> "Experimental V3 coaching"
                    null -> "No exercise selected"
                },
            )
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        detailRows.forEachIndexed { index, (label, value) ->
            if (index > 0) {
                HorizontalDivider()
            }
            DetailRow(label = label, value = value)
        }
    }
}

@Composable
private fun WorkoutAnalyzerSection(
    uiState: WorkoutAnalyzerUiState,
    onSetAnalyzerMode: (WorkoutAnalyzerMode) -> Unit,
    onSelectExercise: (RecognizedExercise) -> Unit,
    onChooseVideo: (Uri) -> Unit,
    onAnalyzeSelectedVideo: () -> Unit,
) {
    val isChosenExerciseMode = uiState.analyzerMode == WorkoutAnalyzerMode.CHOSEN_EXERCISE_FEEDBACK
    val pickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            onChooseVideo(uri)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        WorkoutAnalyzerModeCard(
            analyzerMode = uiState.analyzerMode,
            onSetAnalyzerMode = onSetAnalyzerMode,
        )

        if (isChosenExerciseMode) {
            AnalyzerExercisePickerCard(
                uiState = uiState,
                onSelectExercise = onSelectExercise,
            )
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Upload one workout video",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = if (isChosenExerciseMode) {
                        "Choose one exercise from the 22-class list, upload one video, and EGO Coach will return one coaching summary first."
                    } else {
                        "EGO Coach returns one clear exercise result for the uploaded workout video."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = {
                        pickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly),
                        )
                    },
                ) {
                    Text(if (isChosenExerciseMode) "Choose feedback video" else "Choose workout video")
                }
                uiState.selectedVideoName?.let { name ->
                    Text(
                        text = "Selected video: $name",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (isChosenExerciseMode) {
                    Button(
                        onClick = onAnalyzeSelectedVideo,
                        enabled = uiState.selectedExercise != null && uiState.selectedVideoUri != null && !uiState.isAnalyzing,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Analyze chosen exercise feedback")
                    }
                    if (uiState.selectedExercise == null) {
                        Text(
                            text = "Choose one exercise first so the analyzer can use the matching MediaPipe coaching rule set.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else if (uiState.selectedVideoUri == null) {
                        Text(
                            text = "Choose one workout video to enable chosen-exercise feedback.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        if (uiState.isAnalyzing) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Analyzing video",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = if (isChosenExerciseMode) {
                                "Running MediaPipe coaching samples across the full clip on-device."
                            } else {
                                "Sampling frames across the full clip on-device."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        uiState.errorMessage?.let { error ->
            MessageCard(
                title = "Need attention",
                body = error,
                accent = MaterialTheme.colorScheme.errorContainer,
            )
        }

        uiState.feedbackResult?.let { result ->
            WorkoutAnalyzerFeedbackCard(result = result)
        }

        uiState.result?.let { result ->
            WorkoutAnalyzerResultCard(result = result)
        }
    }
}

@Composable
private fun WorkoutAnalyzerModeCard(
    analyzerMode: WorkoutAnalyzerMode,
    onSetAnalyzerMode: (WorkoutAnalyzerMode) -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Analyzer mode",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ModeOptionButton(
                    label = "Auto",
                    isSelected = analyzerMode == WorkoutAnalyzerMode.AUTO_RECOGNITION,
                    onClick = { onSetAnalyzerMode(WorkoutAnalyzerMode.AUTO_RECOGNITION) },
                )
                ModeOptionButton(
                    label = "Chosen exercise",
                    isSelected = analyzerMode == WorkoutAnalyzerMode.CHOSEN_EXERCISE_FEEDBACK,
                    onClick = { onSetAnalyzerMode(WorkoutAnalyzerMode.CHOSEN_EXERCISE_FEEDBACK) },
                )
            }
        }
    }
}

@Composable
private fun AnalyzerExercisePickerCard(
    uiState: WorkoutAnalyzerUiState,
    onSelectExercise: (RecognizedExercise) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Choose exercise",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "Pick one movement from the 22-class list and EGO Coach will reuse the matching MediaPipe rule set for uploaded-video feedback.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Box {
                OutlinedButton(
                    onClick = { expanded = true },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(uiState.selectedExercise?.label ?: "Select exercise")
                }
                DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false },
                ) {
                    uiState.availableExercises.forEach { exercise ->
                        DropdownMenuItem(
                            text = { Text(exercise.label) },
                            onClick = {
                                expanded = false
                                onSelectExercise(exercise)
                            },
                        )
                    }
                }
            }
            uiState.selectedExercise?.let { selectedExercise ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusChip(
                        text = selectedExercise.label,
                        background = MaterialTheme.colorScheme.primaryContainer,
                        content = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    if (uiState.isExperimentalExercise) {
                        StatusChip(
                            text = "Experimental",
                            background = MaterialTheme.colorScheme.tertiaryContainer,
                            content = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                    }
                }
            }
            uiState.setupHint?.takeIf { it.isNotBlank() }?.let { hint ->
                DetailRow(label = "Camera setup", value = hint)
            }
            uiState.coachingNote?.takeIf { it.isNotBlank() }?.let { note ->
                DetailRow(label = "Coaching note", value = note)
            }
        }
    }
}

@Composable
private fun WorkoutAnalyzerResultCard(
    result: RecognitionResult,
) {
    val decisionLabel = result.decision.dominantExercise?.label ?: "Unknown"
    val confidencePercent = (result.decision.confidence * 100).toInt()
    val confidenceMessage = when {
        result.decision.isUnknown -> "No clear exercise result from this clip."
        result.decision.confidence >= 0.8f -> "High-confidence clip result"
        result.decision.confidence >= 0.6f -> "Likely clip result"
        else -> "Low-confidence clip result"
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Result",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = decisionLabel,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = confidenceMessage,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!result.decision.isUnknown) {
                StatusChip(
                    text = "$confidencePercent% confidence",
                    background = MaterialTheme.colorScheme.primaryContainer,
                    content = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
    }
}

@Composable
private fun WorkoutAnalyzerFeedbackCard(
    result: OfflineCoachingResult,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Feedback summary",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusChip(
                    text = result.exercise.label,
                    background = MaterialTheme.colorScheme.primaryContainer,
                    content = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                if (result.isExperimental) {
                    StatusChip(
                        text = "Experimental",
                        background = MaterialTheme.colorScheme.tertiaryContainer,
                        content = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                }
                result.poseQualityWarning?.let {
                    StatusChip(
                        text = "Reliability warning",
                        background = MaterialTheme.colorScheme.errorContainer,
                        content = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
            Text(
                text = result.summaryHeadline,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = result.summarySupporting,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (result.summaryItems.isNotEmpty()) {
                HorizontalDivider()
                result.summaryItems.forEachIndexed { index, item ->
                    if (index > 0) {
                        HorizontalDivider()
                    }
                    DetailRow(
                        label = item.kind.displayLabel(),
                        value = "${item.message} (${formatDurationLabel(item.totalDurationMs)})",
                    )
                }
            }
        }
    }
}

@Composable
private fun WorkoutAnalyzerTechnicalDetails(
    result: RecognitionResult,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        DetailRow(label = "Decision summary", value = result.decision.reason)
        HorizontalDivider()
        DetailRow(label = "Exact confidence", value = "${(result.decision.confidence * 100).toInt()}%")
        HorizontalDivider()
        DetailRow(label = "Sampled frames", value = result.sampledFrameCount.toString())
        if (result.debugTimeline.isNotEmpty()) {
            HorizontalDivider()
            Text(
                text = "Timeline",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            result.debugTimeline.forEachIndexed { index, line ->
                if (index > 0) {
                    HorizontalDivider()
                }
                Text(
                    text = line,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun WorkoutAnalyzerFeedbackDetails(
    result: OfflineCoachingResult,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        DetailRow(label = "Support tier", value = if (result.isExperimental) "Experimental V3 coaching" else "Strong V3 coaching")
        HorizontalDivider()
        DetailRow(label = "Analyzed samples", value = result.analyzedSampleCount.toString())
        HorizontalDivider()
        DetailRow(label = "Pose-quality warnings", value = "${(result.poorPoseSampleRatio * 100).toInt()}% of sampled timestamps")
        HorizontalDivider()
        DetailRow(label = "Camera setup", value = result.setupHint)
        HorizontalDivider()
        DetailRow(label = "Coaching note", value = result.evidenceNote)
        if (result.timeline.isNotEmpty()) {
            HorizontalDivider()
            Text(
                text = "Timeline",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            result.timeline.forEachIndexed { index, entry ->
                if (index > 0) {
                    HorizontalDivider()
                }
                DetailRow(
                    label = "${entry.kind.displayLabel()} ${formatTimestampRange(entry.startTimestampMs, entry.endTimestampMs)}",
                    value = entry.message,
                )
            }
        }
    }
}

@Composable
private fun SessionDetailsCard(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = if (expanded) "Hide extra information" else "Show extra information",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = onToggle) {
                    Text(if (expanded) "Hide" else "Show")
                }
            }

            if (expanded) {
                content()
            }
        }
    }
}

@Composable
private fun DetailRow(
    label: String,
    value: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun MessageCard(
    title: String,
    body: String,
    accent: Color,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = accent),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun StatusChip(
    text: String,
    background: Color,
    content: Color,
) {
    Surface(
        color = background,
        contentColor = content,
        shape = MaterialTheme.shapes.large,
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun RepCountOverlay(
    text: String,
    modifier: Modifier = Modifier,
) {
    val overlayStyle = MaterialTheme.typography.titleLarge.copy(
        fontWeight = FontWeight.Bold,
    )
    val outlineStyle = overlayStyle.copy(
        drawStyle = Stroke(width = 8f),
    )

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = outlineStyle,
            color = Color.Black,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
        Text(
            text = text,
            style = overlayStyle,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}

private data class SummaryChip(
    val text: String,
    val background: Color,
    val content: Color,
)

private data class TrackerSummary(
    val label: String?,
    val headline: String,
    val supporting: String,
    val chips: List<SummaryChip> = emptyList(),
)

private fun OfflineFeedbackKind.displayLabel(): String = when (this) {
    OfflineFeedbackKind.CUE -> "Cue"
    OfflineFeedbackKind.POSE_QUALITY -> "Pose quality"
    OfflineFeedbackKind.STABLE -> "Stable"
}

private fun formatDurationLabel(durationMs: Long): String {
    val safeDurationMs = durationMs.coerceAtLeast(0L)
    val totalSeconds = safeDurationMs / 1_000L
    return if (totalSeconds >= 60L) {
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        "${minutes}m ${seconds}s"
    } else {
        "${(safeDurationMs / 100L) / 10f}s"
    }
}

private fun formatTimestampRange(
    startTimestampMs: Long,
    endTimestampMs: Long,
): String = "${formatTimestamp(startTimestampMs)} - ${formatTimestamp(endTimestampMs)}"

private fun formatTimestamp(timestampMs: Long): String {
    val totalSeconds = timestampMs.coerceAtLeast(0L) / 1_000L
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return "%d:%02d".format(minutes, seconds)
}

private fun String.displayOverlayExerciseLabel(): String {
    return split(' ')
        .filter { it.isNotBlank() }
        .joinToString(" ") { token ->
            token.replaceFirstChar { current ->
                if (current.isLowerCase()) {
                    current.titlecase()
                } else {
                    current.toString()
                }
            }
        }
}

private fun buildRepCountOverlayText(
    exerciseLabel: String,
    repCount: Int,
): String {
    return if (exerciseLabel.equals("plank", ignoreCase = true)) {
        "${exerciseLabel.displayOverlayExerciseLabel()} - Hold: ${repCount}s"
    } else {
        "${exerciseLabel.displayOverlayExerciseLabel()} - Reps: $repCount"
    }
}

@Composable
private fun buildManualSummary(uiState: LiveTrackerUiState): TrackerSummary {
    val chips = mutableListOf<SummaryChip>()
    uiState.selectedExercise?.let { exercise ->
        chips += SummaryChip(
            text = exercise.label,
            background = MaterialTheme.colorScheme.primaryContainer,
            content = MaterialTheme.colorScheme.onPrimaryContainer,
        )
    }
    if (uiState.isExperimentalExercise) {
        chips += SummaryChip(
            text = "Experimental",
            background = MaterialTheme.colorScheme.tertiaryContainer,
            content = MaterialTheme.colorScheme.onTertiaryContainer,
        )
    }

    return when {
        uiState.selectedExercise == null -> TrackerSummary(
            label = "Manual coaching",
            headline = "Choose an exercise",
            supporting = "Pick one movement from the 22-class list to unlock live guidance for that exercise.",
        )

        !uiState.isSessionActive -> TrackerSummary(
            label = "Manual coaching",
            headline = "Ready to coach",
            supporting = "Start a live session for ${uiState.selectedExercise.label}.",
            chips = chips,
        )

        uiState.currentCue != null -> TrackerSummary(
            label = "Primary coaching cue",
            headline = uiState.currentCue,
            supporting = "Live guidance for ${uiState.selectedExercise.label}.",
            chips = chips,
        )

        uiState.poseQualityMessage != null -> TrackerSummary(
            label = "Adjust your position",
            headline = "Reposition for coaching",
            supporting = uiState.poseQualityMessage,
            chips = chips,
        )

        uiState.isRepCountingAvailable -> TrackerSummary(
            label = "Rep counting",
            headline = "Watching your form",
            supporting = uiState.repStatusMessage
                ?: "Live rep counting is active for ${uiState.selectedExercise.label}.",
            chips = chips,
        )

        else -> TrackerSummary(
            label = "Manual coaching",
            headline = "Watching your form",
            supporting = uiState.statusMessage,
            chips = chips,
        )
    }
}

@Composable
private fun buildAutoSummary(uiState: LiveTrackerUiState): TrackerSummary {
    return when {
        !uiState.isSessionActive -> TrackerSummary(
            label = "Auto recognition",
            headline = "Ready for live tracking",
            supporting = "Start a session and keep your full body visible in the front camera.",
        )

        uiState.autoPhase == LiveAutoPhase.COUNTING -> TrackerSummary(
            label = if (uiState.poseQualityMessage != null) "Adjust your position" else "Rep counting",
            headline = uiState.dominantLabel,
            supporting = uiState.statusMessage,
        )

        uiState.autoPhase == LiveAutoPhase.COUNTING_UNAVAILABLE -> TrackerSummary(
            label = "Live result",
            headline = uiState.dominantLabel,
            supporting = uiState.statusMessage,
        )

        else -> TrackerSummary(
            label = "Auto recognition",
            headline = "Waiting for the first exercise lock",
            supporting = uiState.statusMessage,
        )
    }
}
