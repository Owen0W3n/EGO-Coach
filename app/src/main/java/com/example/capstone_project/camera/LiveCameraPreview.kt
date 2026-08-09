package com.example.capstone_project.camera

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.YuvImage
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.PendingRecording
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.capstone_project.mediapipe.PoseLandmarkerManager
import com.example.capstone_project.mediapipe.PoseTrackingFrame
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

sealed interface LiveCaptureEvent {
    data class SaveAvailability(
        val isSaveAvailable: Boolean,
        val message: String? = null,
    ) : LiveCaptureEvent

    data class RecordingState(
        val isRecording: Boolean,
        val message: String? = null,
    ) : LiveCaptureEvent

    data class RecordingSaved(
        val outputUri: String,
        val displayName: String,
    ) : LiveCaptureEvent
}

@Composable
fun LiveCameraPreview(
    modifier: Modifier = Modifier,
    isSessionActive: Boolean,
    shouldSaveRecording: Boolean,
    shouldSampleRecognitionFrames: Boolean,
    onFrameSampled: (Bitmap, Long) -> Unit,
    onPoseTracked: (PoseTrackingFrame) -> Unit,
    onError: (String) -> Unit,
    onCaptureEvent: (LiveCaptureEvent) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }
    var poseTrackingFrame by remember {
        mutableStateOf(PoseTrackingFrame(statusMessage = "Initializing MediaPipe pose tracker."))
    }
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
    var poseLandmarkerManager by remember { mutableStateOf<PoseLandmarkerManager?>(null) }
    var videoCapture by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var activeRecording by remember { mutableStateOf<Recording?>(null) }
    var saveSupported by remember { mutableStateOf(false) }

    val currentOnFrameSampled = rememberUpdatedState(onFrameSampled)
    val currentOnPoseTracked = rememberUpdatedState(onPoseTracked)
    val currentOnError = rememberUpdatedState(onError)
    val currentOnCaptureEvent = rememberUpdatedState(onCaptureEvent)

    DisposableEffect(context) {
        poseLandmarkerManager = runCatching {
            PoseLandmarkerManager(
                context = context,
                onPoseTracked = { trackingFrame ->
                    mainExecutor.execute {
                        poseTrackingFrame = trackingFrame
                        currentOnPoseTracked.value(trackingFrame)
                    }
                },
                onError = { message ->
                    mainExecutor.execute {
                        currentOnError.value(message)
                    }
                },
            )
        }.getOrElse { error ->
            poseTrackingFrame = PoseTrackingFrame(
                statusMessage = "MediaPipe pose tracker could not be started on this device.",
            )
            currentOnError.value(error.message ?: "Unable to start MediaPipe pose tracking.")
            null
        }

        onDispose {
            poseLandmarkerManager?.close()
            poseLandmarkerManager = null
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            activeRecording?.stop()
            cameraExecutor.shutdown()
        }
    }

    DisposableEffect(
        context,
        lifecycleOwner,
        previewView,
        shouldSaveRecording,
        shouldSampleRecognitionFrames,
        poseLandmarkerManager,
    ) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        cameraProviderFuture.addListener(
            {
                try {
                    val cameraProvider = cameraProviderFuture.get()
                    val bindingResult = bindCameraUseCases(
                        cameraProvider = cameraProvider,
                        lifecycleOwner = lifecycleOwner,
                        previewView = previewView,
                        cameraExecutor = cameraExecutor,
                        poseLandmarkerManager = poseLandmarkerManager,
                        includeVideoCapture = shouldSaveRecording,
                        shouldSampleRecognitionFrames = shouldSampleRecognitionFrames,
                        onFrameSampled = { bitmap, timestampMs ->
                            currentOnFrameSampled.value(bitmap, timestampMs)
                        },
                        onError = { message ->
                            currentOnError.value(message)
                        },
                    )
                    videoCapture = bindingResult.videoCapture
                    saveSupported = bindingResult.videoCapture != null
                    currentOnCaptureEvent.value(
                        LiveCaptureEvent.SaveAvailability(
                            isSaveAvailable = bindingResult.videoCapture != null,
                            message = bindingResult.fallbackMessage,
                        ),
                    )
                } catch (error: Exception) {
                    videoCapture = null
                    saveSupported = false
                    currentOnError.value(error.message ?: "Unable to start the front camera.")
                }
            },
            ContextCompat.getMainExecutor(context),
        )

        onDispose {
            activeRecording?.stop()
            activeRecording = null
            runCatching {
                if (cameraProviderFuture.isDone) {
                    cameraProviderFuture.get().unbindAll()
                }
            }
        }
    }

    LaunchedEffect(isSessionActive, shouldSaveRecording, videoCapture, saveSupported) {
        val shouldRecordNow = isSessionActive && shouldSaveRecording && saveSupported
        if (shouldRecordNow && activeRecording == null) {
            val useCase = videoCapture
            if (useCase == null) {
                currentOnCaptureEvent.value(
                    LiveCaptureEvent.RecordingState(
                        isRecording = false,
                        message = "This device cannot save the front-camera session while live recognition is active.",
                    ),
                )
            } else {
                activeRecording = startRecording(
                    context = context,
                    videoCapture = useCase,
                    executor = cameraExecutor,
                    onCaptureEvent = { event -> currentOnCaptureEvent.value(event) },
                    onError = { message -> currentOnError.value(message) },
                )
            }
        } else if (!shouldRecordNow && activeRecording != null) {
            activeRecording?.stop()
            activeRecording = null
            currentOnCaptureEvent.value(
                LiveCaptureEvent.RecordingState(
                    isRecording = false,
                    message = "Live recording stopped.",
                ),
            )
        }
    }

    Box(modifier = modifier) {
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize(),
        )
        PoseTrackingOverlay(
            modifier = Modifier.fillMaxSize(),
            poseTrackingFrame = poseTrackingFrame,
        )
    }
}

private fun bindCameraUseCases(
    cameraProvider: ProcessCameraProvider,
    lifecycleOwner: LifecycleOwner,
    previewView: PreviewView,
    cameraExecutor: ExecutorService,
    poseLandmarkerManager: PoseLandmarkerManager?,
    includeVideoCapture: Boolean,
    shouldSampleRecognitionFrames: Boolean,
    onFrameSampled: (Bitmap, Long) -> Unit,
    onError: (String) -> Unit,
): CameraBindingResult {
    val preview = Preview.Builder().build().apply {
        surfaceProvider = previewView.surfaceProvider
    }
    val imageAnalysis = ImageAnalysis.Builder()
        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
        .build()
        .apply {
            setAnalyzer(
                cameraExecutor,
                SampledFrameAnalyzer(
                    poseLandmarkerManager = poseLandmarkerManager,
                    shouldSampleRecognitionFrames = shouldSampleRecognitionFrames,
                    onFrameSampled = onFrameSampled,
                    onError = onError,
                ),
            )
        }

    val recorder = Recorder.Builder()
        .setExecutor(cameraExecutor)
        .setQualitySelector(
            QualitySelector.fromOrderedList(
                listOf(Quality.HD, Quality.SD),
                FallbackStrategy.lowerQualityOrHigherThan(Quality.SD),
            ),
        )
        .build()

    val requestedVideoCapture = if (includeVideoCapture) {
        VideoCapture.withOutput(recorder)
    } else {
        null
    }

    return try {
        cameraProvider.unbindAll()
        val useCases = mutableListOf(preview, imageAnalysis)
        requestedVideoCapture?.let(useCases::add)
        cameraProvider.bindToLifecycle(
            lifecycleOwner,
            CameraSelector.DEFAULT_FRONT_CAMERA,
            *useCases.toTypedArray(),
        )
        CameraBindingResult(
            videoCapture = requestedVideoCapture,
            fallbackMessage = if (requestedVideoCapture == null) {
                "Live recognition is available. Turn on save before starting a session if you want local recording."
            } else {
                "Live recognition and optional front-camera recording are ready."
            },
        )
    } catch (_: Exception) {
        cameraProvider.unbindAll()
        cameraProvider.bindToLifecycle(
            lifecycleOwner,
            CameraSelector.DEFAULT_FRONT_CAMERA,
            preview,
            imageAnalysis,
        )
        CameraBindingResult(
            videoCapture = null,
            fallbackMessage = "This device could not bind preview, analysis, and recording together on the front camera. Saving was disabled for this session.",
        )
    }
}

private fun startRecording(
    context: android.content.Context,
    videoCapture: VideoCapture<Recorder>,
    executor: ExecutorService,
    onCaptureEvent: (LiveCaptureEvent) -> Unit,
    onError: (String) -> Unit,
): Recording? {
    return try {
        val displayName = "WorkoutSession_${SimpleDateFormat(FILENAME_PATTERN, Locale.US).format(Date())}.mp4"
        val contentValues = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Video.Media.MIME_TYPE, MIME_TYPE_MP4)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, RELATIVE_VIDEO_PATH)
            }
        }
        val outputOptions = MediaStoreOutputOptions.Builder(
            context.contentResolver,
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
        ).setContentValues(contentValues).build()

        val pendingRecording: PendingRecording = videoCapture.output.prepareRecording(context, outputOptions)
        pendingRecording.start(
            executor,
        ) { event ->
            when (event) {
                is VideoRecordEvent.Start -> {
                    onCaptureEvent(
                        LiveCaptureEvent.RecordingState(
                            isRecording = true,
                            message = "Saving this live workout session locally.",
                        ),
                    )
                }

                is VideoRecordEvent.Finalize -> {
                    if (event.hasError()) {
                        onCaptureEvent(
                            LiveCaptureEvent.RecordingState(
                                isRecording = false,
                                message = "Live recognition kept running, but saving the recording failed on this device.",
                            ),
                        )
                        onError("Unable to finalize the saved workout recording.")
                    } else {
                        onCaptureEvent(
                            LiveCaptureEvent.RecordingSaved(
                                outputUri = event.outputResults.outputUri.toString(),
                                displayName = displayName,
                            ),
                        )
                    }
                }

                else -> Unit
            }
        }
    } catch (error: Exception) {
        onCaptureEvent(
            LiveCaptureEvent.RecordingState(
                isRecording = false,
                message = "The workout session could not be saved on this device.",
            ),
        )
        onError(error.message ?: "Unable to start live recording.")
        null
    }
}

private data class CameraBindingResult(
    val videoCapture: VideoCapture<Recorder>?,
    val fallbackMessage: String?,
)

private class SampledFrameAnalyzer(
    private val poseLandmarkerManager: PoseLandmarkerManager?,
    private val shouldSampleRecognitionFrames: Boolean,
    private val onFrameSampled: (Bitmap, Long) -> Unit,
    private val onError: (String) -> Unit,
) : ImageAnalysis.Analyzer {
    private var lastPoseTrackedAt = 0L
    private var lastRecognitionFrameAt = 0L

    override fun analyze(imageProxy: ImageProxy) {
        val now = SystemClock.elapsedRealtime()
        val shouldTrackPose = now - lastPoseTrackedAt >= POSE_TRACK_INTERVAL_MS
        val shouldSampleRecognition = shouldSampleRecognitionFrames &&
            now - lastRecognitionFrameAt >= RECOGNITION_SAMPLE_INTERVAL_MS
        if (!shouldTrackPose && !shouldSampleRecognition) {
            imageProxy.close()
            return
        }

        var cameraBitmap: Bitmap? = null
        try {
            val bitmap = imageProxy.toJpegBitmap().rotateAndMirror(
                rotationDegrees = imageProxy.imageInfo.rotationDegrees,
                mirrorHorizontally = true,
            )
            cameraBitmap = bitmap

            if (shouldTrackPose) {
                lastPoseTrackedAt = now
                if (poseLandmarkerManager != null) {
                    poseLandmarkerManager.trackPoseAsync(bitmap, now)
                }
            }

            if (shouldSampleRecognition) {
                lastRecognitionFrameAt = now
                // MediaPipe and the CNN pipeline should not share the same Bitmap instance.
                val recognitionBitmap = Bitmap.createBitmap(bitmap)
                onFrameSampled(recognitionBitmap, now)
            }
        } catch (error: Exception) {
            onError(error.message ?: "Unable to process the front-camera frame.")
        } finally {
            cameraBitmap?.takeIf { !it.isRecycled }?.recycle()
            imageProxy.close()
        }
    }

    private companion object {
        const val POSE_TRACK_INTERVAL_MS = 84L
        // 16 frames across a 1.5-second live recognition window is about 93.75 ms per sample.
        const val RECOGNITION_SAMPLE_INTERVAL_MS = 94L
    }
}

private fun ImageProxy.toJpegBitmap(): Bitmap {
    val nv21Bytes = yuv420888ToNv21(this)
    val yuvImage = YuvImage(
        nv21Bytes,
        ImageFormat.NV21,
        width,
        height,
        null,
    )
    val outputStream = ByteArrayOutputStream()
    yuvImage.compressToJpeg(Rect(0, 0, width, height), JPEG_QUALITY, outputStream)
    val jpegBytes = outputStream.toByteArray()
    return BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size)
}

private fun Bitmap.rotateAndMirror(
    rotationDegrees: Int,
    mirrorHorizontally: Boolean,
): Bitmap {
    val matrix = Matrix()
    if (rotationDegrees != 0) {
        matrix.postRotate(rotationDegrees.toFloat())
    }
    if (mirrorHorizontally) {
        matrix.postScale(-1f, 1f, width / 2f, height / 2f)
    }
    return Bitmap.createBitmap(this, 0, 0, width, height, matrix, true)
}

private fun yuv420888ToNv21(image: ImageProxy): ByteArray {
    val width = image.width
    val height = image.height
    val ySize = width * height
    val uvSize = width * height / 4
    val nv21 = ByteArray(ySize + uvSize * 2)

    image.planes[0].buffer.copyToNv21(
        destination = nv21,
        offset = 0,
        pixelStride = image.planes[0].pixelStride,
        rowStride = image.planes[0].rowStride,
        planeWidth = width,
        planeHeight = height,
    )

    val vBuffer = image.planes[2].buffer
    val uBuffer = image.planes[1].buffer
    val chromaRowStride = image.planes[1].rowStride
    val chromaPixelStride = image.planes[1].pixelStride

    var outputOffset = ySize
    for (row in 0 until height / 2) {
        for (col in 0 until width / 2) {
            val chromaOffset = row * chromaRowStride + col * chromaPixelStride
            nv21[outputOffset++] = vBuffer.get(chromaOffset)
            nv21[outputOffset++] = uBuffer.get(chromaOffset)
        }
    }
    return nv21
}

private fun ByteBuffer.copyToNv21(
    destination: ByteArray,
    offset: Int,
    pixelStride: Int,
    rowStride: Int,
    planeWidth: Int,
    planeHeight: Int,
) {
    val startPosition = position()
    var outputOffset = offset
    for (row in 0 until planeHeight) {
        val rowStart = row * rowStride
        for (col in 0 until planeWidth) {
            destination[outputOffset++] = get(rowStart + col * pixelStride)
        }
    }
    position(startPosition)
}

private const val JPEG_QUALITY = 92
private const val MIME_TYPE_MP4 = "video/mp4"
private const val RELATIVE_VIDEO_PATH = "Movies/WorkoutCoachPrototype"
private const val FILENAME_PATTERN = "yyyyMMdd_HHmmss"
