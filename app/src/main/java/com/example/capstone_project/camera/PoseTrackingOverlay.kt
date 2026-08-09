package com.example.capstone_project.camera

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import com.example.capstone_project.mediapipe.PoseTrackingFrame
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker

@Composable
fun PoseTrackingOverlay(
    modifier: Modifier = Modifier,
    poseTrackingFrame: PoseTrackingFrame,
) {
    Box(modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val landmarks = poseTrackingFrame.landmarks
            if (landmarks.isEmpty()) return@Canvas

            PoseLandmarker.POSE_LANDMARKS.forEach { connection ->
                if (connection.start() in landmarks.indices && connection.end() in landmarks.indices) {
                    val start = landmarks[connection.start()]
                    val end = landmarks[connection.end()]
                    if (isVisible(start) && isVisible(end)) {
                        drawLine(
                            color = SkeletonColor,
                            start = start.toOffset(size.width, size.height),
                            end = end.toOffset(size.width, size.height),
                            strokeWidth = 3.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                }
            }

            landmarks.forEach { landmark ->
                if (isVisible(landmark)) {
                    drawCircle(
                        color = JointColor,
                        radius = 4.dp.toPx(),
                        center = landmark.toOffset(size.width, size.height),
                    )
                }
            }
        }

        Text(
            text = poseTrackingFrame.statusMessage,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(12.dp)
                .clip(MaterialTheme.shapes.medium)
                .background(StatusBackground),
            color = Color.White,
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

private fun isVisible(landmark: NormalizedLandmark): Boolean {
    return landmark.visibility().orElse(1f) >= 0.35f && landmark.presence().orElse(1f) >= 0.35f
}

private fun NormalizedLandmark.toOffset(
    width: Float,
    height: Float,
): Offset {
    return Offset(
        x = x().coerceIn(0f, 1f) * width,
        y = y().coerceIn(0f, 1f) * height,
    )
}

private val SkeletonColor = Color(0xFF41C99A)
private val JointColor = Color(0xFFFFF4A3)
private val StatusBackground = Color(0xAA0B1720)
