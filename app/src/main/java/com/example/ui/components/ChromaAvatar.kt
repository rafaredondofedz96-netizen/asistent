package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.toColorInt
import coil.compose.AsyncImage

@Composable
fun ChromaAvatarHud(
    avatarState: String, // LISTENING, THINKING, SPEAKING, DRIVING
    chromaHex: String = "#00FFCC",
    photoUri: String = "",
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "avatarTransition")
    val pulseAnim by infiniteTransition.animateFloat(
        initialValue = 0.8f,
        targetValue = 1.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 600, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    // Gesticulation motion offset for talking/moving
    val gestureAnim by infiniteTransition.animateFloat(
        initialValue = -5f,
        targetValue = 5f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 400, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "gesture"
    )

    val baseColor = try {
        Color(chromaHex.toColorInt())
    } catch (e: Exception) {
        Color(0xFF00FFCC)
    }

    Box(
        modifier = modifier
            .size(120.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.75f))
            .border(2.5.dp, baseColor.copy(alpha = 0.85f), CircleShape)
            .padding(6.dp),
        contentAlignment = Alignment.Center
    ) {
        if (photoUri.isNotBlank()) {
            // Load user uploaded photo with gesticulation effect overlay
            AsyncImage(
                model = photoUri,
                contentDescription = "Avatar Personalizado",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
            )
            // Chroma key silhouette overlay layer reacting to speech
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(baseColor.copy(alpha = if (avatarState == "SPEAKING") 0.25f else 0.1f))
            )
        } else {
            // Default Animated Chroma Silhouette
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height / 2f)
                val radius = (size.minDimension / 2f) * 0.75f

                // Outer reactive wave ring
                val ringRadius = radius * if (avatarState == "SPEAKING") pulseAnim else 1.0f
                drawCircle(
                    color = baseColor.copy(alpha = 0.4f),
                    radius = ringRadius,
                    center = center,
                    style = Stroke(width = 4.dp.toPx())
                )

                // Head silhouette with gesticulation node
                val headRadius = radius * 0.35f
                val headCenterY = center.y - radius * 0.2f + if (avatarState == "SPEAKING") gestureAnim else 0f
                drawCircle(
                    color = baseColor,
                    radius = headRadius,
                    center = androidx.compose.ui.geometry.Offset(center.x, headCenterY)
                )

                // Full-body upper torso / shoulders silhouette path
                val path = androidx.compose.ui.graphics.Path().apply {
                    moveTo(center.x - radius * 0.75f, center.y + radius * 0.85f)
                    quadraticTo(center.x, center.y + radius * 0.25f, center.x + radius * 0.75f, center.y + radius * 0.85f)
                }
                drawPath(
                    path = path,
                    color = baseColor,
                    style = Stroke(width = 6.dp.toPx())
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp)
        ) {
            val statusLabel = when (avatarState) {
                "LISTENING" -> "ESCUCHANDO"
                "THINKING" -> "PENSANDO"
                "SPEAKING" -> "HABLANDO (GESTICULANDO)"
                else -> "EN RUTA"
            }
            Text(
                text = statusLabel,
                color = baseColor,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .background(Color.Black.copy(alpha = 0.85f), CircleShape)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }
}
