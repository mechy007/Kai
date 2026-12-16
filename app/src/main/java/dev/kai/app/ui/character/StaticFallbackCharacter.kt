package dev.kai.app.ui.character

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import dev.kai.app.avatar.AvatarLifecycleState
import dev.kai.app.avatar.AvatarState

/**
 * Temporary full-body static/vector placeholder renderer (Blueprint §13.6 / C0 gate).
 * Reflects [AvatarState] breathing, gaze, mouth aperture, and runtime aura without claiming Live2D.
 */
@Composable
fun StaticFallbackCharacter(
    avatarState: AvatarState,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "kai_breath")
    val breathOffset by infiniteTransition.animateFloat(
        initialValue = -3f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (avatarState.paused) 6000 else 2600),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breath"
    )

    val auraColor = when (avatarState.lifecycleState) {
        AvatarLifecycleState.IDLE, AvatarLifecycleState.SLEEP -> Color(0xFF6EC6FF)
        AvatarLifecycleState.LISTENING, AvatarLifecycleState.SPEAKING -> Color(0xFF4DD0E1)
        AvatarLifecycleState.THINKING, AvatarLifecycleState.WORKING, AvatarLifecycleState.VERIFYING -> Color(0xFFB388FF)
        AvatarLifecycleState.AWAITING_APPROVAL -> Color(0xFFFFD54F)
        AvatarLifecycleState.COMPLETED_WITH_EVIDENCE -> Color(0xFF69F0AE)
        AvatarLifecycleState.PARTIAL, AvatarLifecycleState.PAUSED -> Color(0xFFFFB74D)
        AvatarLifecycleState.CANCELLED -> Color(0xFF90A4AE)
        AvatarLifecycleState.ERROR -> Color(0xFFFF5252)
    }

    val breath = if (avatarState.paused) 0f else breathOffset

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cx = w * 0.5f

            // Ambient full-body aura
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(auraColor.copy(alpha = 0.28f), Color.Transparent),
                    center = Offset(cx, h * 0.45f),
                    radius = minOf(w, h) * 0.48f
                ),
                center = Offset(cx, h * 0.45f),
                radius = minOf(w, h) * 0.48f
            )

            // Full-body proportions (head, torso, skirt/coat silhouette, legs)
            val headRadius = minOf(w * 0.16f, h * 0.105f)
            val headY = h * 0.19f + breath * 0.6f

            // Hair back silhouette
            drawRoundRect(
                color = Color(0xFF283044),
                topLeft = Offset(cx - headRadius * 1.18f, headY - headRadius * 1.05f),
                size = Size(headRadius * 2.36f, headRadius * 2.5f),
                cornerRadius = CornerRadius(headRadius, headRadius)
            )

            // Torso / dress silhouette
            val torsoTop = headY + headRadius * 0.95f
            val torsoWidth = headRadius * 2.1f
            val torsoHeight = h * 0.31f
            drawRoundRect(
                color = Color(0xFF394867),
                topLeft = Offset(cx - torsoWidth * 0.5f, torsoTop),
                size = Size(torsoWidth, torsoHeight),
                cornerRadius = CornerRadius(headRadius * 0.8f, headRadius * 0.8f)
            )
            drawRoundRect(
                color = auraColor.copy(alpha = 0.7f),
                topLeft = Offset(cx - torsoWidth * 0.5f, torsoTop),
                size = Size(torsoWidth, torsoHeight),
                cornerRadius = CornerRadius(headRadius * 0.8f, headRadius * 0.8f),
                style = Stroke(width = 3f)
            )

            // Arms
            val armW = headRadius * 0.38f
            val armH = h * 0.22f
            drawRoundRect(
                color = Color(0xFF4F6289),
                topLeft = Offset(cx - torsoWidth * 0.5f - armW * 0.85f, torsoTop + headRadius * 0.25f + breath * 0.3f),
                size = Size(armW, armH),
                cornerRadius = CornerRadius(armW * 0.5f, armW * 0.5f)
            )
            drawRoundRect(
                color = Color(0xFF4F6289),
                topLeft = Offset(cx + torsoWidth * 0.5f - armW * 0.15f, torsoTop + headRadius * 0.25f + breath * 0.3f),
                size = Size(armW, armH),
                cornerRadius = CornerRadius(armW * 0.5f, armW * 0.5f)
            )

            // Legs & feet (full-body rig coverage target)
            val legTop = torsoTop + torsoHeight - headRadius * 0.15f
            val legH = (h * 0.89f - legTop).coerceAtLeast(headRadius)
            val legW = headRadius * 0.42f
            drawRoundRect(
                color = Color(0xFF2E3A59),
                topLeft = Offset(cx - legW * 1.35f, legTop),
                size = Size(legW, legH),
                cornerRadius = CornerRadius(legW * 0.45f, legW * 0.45f)
            )
            drawRoundRect(
                color = Color(0xFF2E3A59),
                topLeft = Offset(cx + legW * 0.35f, legTop),
                size = Size(legW, legH),
                cornerRadius = CornerRadius(legW * 0.45f, legW * 0.45f)
            )

            // Face
            drawCircle(
                color = Color(0xFFFCE4D6),
                radius = headRadius,
                center = Offset(cx, headY)
            )

            // Eyes driven by lookAtX/lookAtY
            val eyeOffsetX = headRadius * 0.36f
            val eyeY = headY - headRadius * 0.05f
            val pupilShiftX = avatarState.lookAtX * headRadius * 0.08f
            val pupilShiftY = avatarState.lookAtY * headRadius * 0.06f
            val eyeRadius = headRadius * 0.14f

            drawCircle(
                color = Color(0xFF1F2A44),
                radius = eyeRadius,
                center = Offset(cx - eyeOffsetX + pupilShiftX, eyeY + pupilShiftY)
            )
            drawCircle(
                color = Color(0xFF1F2A44),
                radius = eyeRadius,
                center = Offset(cx + eyeOffsetX + pupilShiftX, eyeY + pupilShiftY)
            )

            // Mouth driven by mouthOpen (0..1)
            val mouthY = headY + headRadius * 0.42f
            val mouthH = (headRadius * 0.05f) + (avatarState.mouthOpen * headRadius * 0.24f)
            val mouthW = headRadius * 0.30f
            drawRoundRect(
                color = Color(0xFFB75D69),
                topLeft = Offset(cx - mouthW * 0.5f, mouthY - mouthH * 0.5f),
                size = Size(mouthW, mouthH),
                cornerRadius = CornerRadius(mouthH * 0.5f, mouthH * 0.5f)
            )
        }

        if (!compact) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 8.dp)
                    .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Static Placeholder · ${avatarState.lifecycleState.name}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White
                )
            }
        }
    }
}
