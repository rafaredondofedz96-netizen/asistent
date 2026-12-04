package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.toColorInt
import coil.compose.AsyncImage
import com.example.data.VoiceProfileEntity
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChromaAvatarHud(
    profile: VoiceProfileEntity?,
    isSpeaking: Boolean,
    isListening: Boolean,
    isThinking: Boolean,
    speechEnergy: Float,
    micLevel: Float,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onSwipeProfile: (Int) -> Unit,
    onAdjustExpressiveness: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val chromaHex = profile?.chromaColorHex ?: "#00F0D4"
    val chromaMode = profile?.chromaMode ?: "SILHOUETTE"
    val expressiveness = (profile?.expressiveness ?: 1.2f).coerceIn(0.3f, 2.0f)
    val fluidity = (profile?.fluidity ?: 1.1f).coerceIn(0.3f, 2.0f)
    val avatarScale = (profile?.avatarScale ?: 1.0f).coerceIn(0.6f, 1.5f)
    val hairStyle = profile?.hairStyle ?: "SHORT"
    val shoulderRatio = profile?.shoulderRatio ?: 1.0f
    val headScale = profile?.headScale ?: 1.0f
    val primaryPhoto = profile?.photoUriList()?.firstOrNull().orEmpty()

    val baseColor = try {
        Color(chromaHex.toColorInt())
    } catch (_: Exception) {
        Color(0xFF00F0D4)
    }

    // Fluidity scales animation cycle period (higher fluidity = snappier, livelier cadence)
    val cycleMs = (1400f / fluidity).toInt().coerceIn(550, 2600)
    val infiniteTransition = rememberInfiniteTransition(label = "fullBodyChromaAvatar")

    val breathPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = (cycleMs * 2.2f).toInt(), easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "breath"
    )

    val gesturePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = cycleMs, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "gesture"
    )

    val blinkValue by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 160, delayMillis = 3200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "blink"
    )

    val widthDp = (132f * avatarScale).dp
    val heightDp = (188f * avatarScale).dp

    val activeEnergy = when {
        isSpeaking -> speechEnergy.coerceIn(0.25f, 1f)
        isListening -> micLevel.coerceIn(0.1f, 0.9f)
        else -> 0.08f
    }

    var dragAccumulatorX = 0f
    var dragAccumulatorY = 0f

    Box(
        modifier = modifier
            .size(width = widthDp, height = heightDp)
            .testTag("chroma_avatar_hud")
            .pointerInput(profile?.id) {
                detectHorizontalDragGestures(
                    onDragEnd = { dragAccumulatorX = 0f },
                    onHorizontalDrag = { _, dragAmount ->
                        dragAccumulatorX += dragAmount
                        if (dragAccumulatorX > 65f) {
                            dragAccumulatorX = 0f
                            onSwipeProfile(1)
                        } else if (dragAccumulatorX < -65f) {
                            dragAccumulatorX = 0f
                            onSwipeProfile(-1)
                        }
                    }
                )
            }
            .pointerInput(expressiveness) {
                detectVerticalDragGestures(
                    onDragEnd = { dragAccumulatorY = 0f },
                    onVerticalDrag = { _, dragAmount ->
                        dragAccumulatorY += dragAmount
                        if (dragAccumulatorY < -48f) {
                            dragAccumulatorY = 0f
                            onAdjustExpressiveness(0.18f)
                        } else if (dragAccumulatorY > 48f) {
                            dragAccumulatorY = 0f
                            onAdjustExpressiveness(-0.18f)
                        }
                    }
                )
            }
            .combinedClickable(
                onClick = onTap,
                onLongClick = onLongPress
            ),
        contentAlignment = Alignment.BottomCenter
    ) {
        // Pure Chroma Silhouette Canvas (no opaque box obscuring the radio screen)
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = 22.dp)
        ) {
            val w = size.width
            val h = size.height
            val cx = w / 2f

            val breathY = sin(breathPhase) * h * 0.012f
            val swayX = if (isSpeaking) sin(gesturePhase * 0.5f) * w * 0.028f * expressiveness else sin(breathPhase) * w * 0.008f
            val headTilt = when {
                isSpeaking -> sin(gesturePhase) * 0.06f * expressiveness
                isThinking -> 0.08f
                isListening -> -0.04f
                else -> 0f
            }

            // Ambient chroma aura beneath feet/silhouette
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        baseColor.copy(alpha = 0.24f + activeEnergy * 0.2f),
                        Color.Transparent
                    ),
                    center = Offset(cx, h * 0.58f),
                    radius = w * 0.62f
                ),
                radius = w * 0.62f,
                center = Offset(cx, h * 0.58f)
            )

            // Sound wave rings when speaking or listening
            if (isSpeaking || isListening) {
                val ringRadius = w * (0.34f + activeEnergy * 0.16f)
                drawCircle(
                    color = baseColor.copy(alpha = 0.35f * activeEnergy),
                    radius = ringRadius,
                    center = Offset(cx + swayX, h * 0.21f),
                    style = Stroke(width = 2.dp.toPx())
                )
            }

            val isWireframe = chromaMode == "NEON_WIRE"
            val fillAlpha = if (isWireframe) 0.14f else 0.72f
            val strokeWidth = if (isWireframe) 2.6.dp.toPx() else 1.8.dp.toPx()

            // Proportions driven by Gemini multimodal likeness analysis
            val headR = w * 0.135f * headScale
            val headCenter = Offset(cx + swayX + headTilt * w * 0.1f, h * 0.19f + breathY)
            val neckBottom = Offset(cx + swayX * 0.85f, h * 0.31f + breathY)
            val shoulderHalfW = w * 0.21f * shoulderRatio
            val leftShoulder = Offset(neckBottom.x - shoulderHalfW, h * 0.34f + breathY)
            val rightShoulder = Offset(neckBottom.x + shoulderHalfW, h * 0.34f + breathY)
            val waistHalfW = shoulderHalfW * 0.72f
            val hipCenter = Offset(cx + swayX * 0.45f, h * 0.64f + breathY * 0.4f)
            val leftHip = Offset(hipCenter.x - waistHalfW, hipCenter.y)
            val rightHip = Offset(hipCenter.x + waistHalfW, hipCenter.y)

            // 1. Hair silhouette behind/around head
            drawHairSilhouette(
                hairStyle = hairStyle,
                headCenter = headCenter,
                headR = headR,
                color = baseColor.copy(alpha = fillAlpha + 0.12f),
                isWireframe = isWireframe,
                strokeWidth = strokeWidth
            )

            // 2. Legs (full-body silhouette down to boots/stance)
            val leftKnee = Offset(leftHip.x - w * 0.015f, h * 0.81f)
            val rightKnee = Offset(rightHip.x + w * 0.015f, h * 0.81f)
            val leftFoot = Offset(leftKnee.x - w * 0.02f, h * 0.97f)
            val rightFoot = Offset(rightKnee.x + w * 0.02f, h * 0.97f)

            drawLimbSegment(leftHip, leftKnee, w * 0.105f, baseColor, fillAlpha, strokeWidth)
            drawLimbSegment(leftKnee, leftFoot, w * 0.085f, baseColor, fillAlpha, strokeWidth)
            drawLimbSegment(rightHip, rightKnee, w * 0.105f, baseColor, fillAlpha, strokeWidth)
            drawLimbSegment(rightKnee, rightFoot, w * 0.085f, baseColor, fillAlpha, strokeWidth)

            // 3. Articulated Torso Silhouette
            val torsoPath = Path().apply {
                moveTo(leftShoulder.x, leftShoulder.y)
                quadraticTo(neckBottom.x, neckBottom.y - h * 0.02f, rightShoulder.x, rightShoulder.y)
                lineTo(rightHip.x, rightHip.y)
                lineTo(leftHip.x, leftHip.y)
                close()
            }
            drawPath(path = torsoPath, color = baseColor.copy(alpha = fillAlpha))
            drawPath(
                path = torsoPath,
                color = baseColor,
                style = Stroke(width = strokeWidth, join = StrokeJoin.Round)
            )

            // 4. Articulated Gesticulating Arms & Hands
            val speakLift = if (isSpeaking) (0.35f + activeEnergy * 0.65f) * expressiveness else 0f
            val thinkLift = if (isThinking) 0.55f else 0f

            val leftElbow = Offset(
                x = leftShoulder.x - w * (0.07f + 0.04f * sin(gesturePhase) * speakLift),
                y = leftShoulder.y + h * (0.16f - 0.07f * speakLift)
            )
            val leftHand = Offset(
                x = leftElbow.x - w * (0.04f - 0.09f * cos(gesturePhase * 1.15f) * speakLift),
                y = leftElbow.y + h * (0.13f - 0.16f * speakLift - 0.04f * absSin(breathPhase))
            )

            val rightElbow = Offset(
                x = rightShoulder.x + w * (0.07f + 0.05f * cos(gesturePhase) * speakLift),
                y = rightShoulder.y + h * (0.16f - 0.08f * speakLift - 0.06f * thinkLift)
            )
            val rightHand = Offset(
                x = rightElbow.x + w * (0.04f - 0.10f * sin(gesturePhase * 1.1f) * speakLift - 0.09f * thinkLift),
                y = rightElbow.y + h * (0.13f - 0.18f * speakLift - 0.16f * thinkLift)
            )

            drawLimbSegment(leftShoulder, leftElbow, w * 0.072f, baseColor, fillAlpha, strokeWidth)
            drawLimbSegment(leftElbow, leftHand, w * 0.058f, baseColor, fillAlpha, strokeWidth)
            drawCircle(color = baseColor, radius = w * 0.042f, center = leftHand)

            drawLimbSegment(rightShoulder, rightElbow, w * 0.072f, baseColor, fillAlpha, strokeWidth)
            drawLimbSegment(rightElbow, rightHand, w * 0.058f, baseColor, fillAlpha, strokeWidth)
            drawCircle(color = baseColor, radius = w * 0.042f, center = rightHand)

            // 5. Neck & Head Silhouette
            drawLimbSegment(
                Offset(headCenter.x, headCenter.y + headR * 0.7f),
                neckBottom,
                w * 0.075f,
                baseColor,
                fillAlpha,
                strokeWidth
            )
            drawCircle(
                color = baseColor.copy(alpha = if (isWireframe) 0.18f else 0.82f),
                radius = headR,
                center = headCenter
            )
            drawCircle(
                color = baseColor,
                radius = headR,
                center = headCenter,
                style = Stroke(width = strokeWidth)
            )

            // 6. Expressive Facial Silhouette (Eyes + Dynamic Lip-Sync Mouth)
            if (chromaMode != "PHOTO_AURA" || primaryPhoto.isBlank()) {
                val eyeOffsetX = headR * 0.36f
                val eyeOffsetY = -headR * 0.12f
                val eyeW = headR * 0.22f
                val eyeH = (headR * 0.16f * blinkValue).coerceAtLeast(1.5f)
                val faceColor = Color(0xFF070A10)

                drawOval(
                    color = faceColor,
                    topLeft = Offset(headCenter.x - eyeOffsetX - eyeW / 2f, headCenter.y + eyeOffsetY - eyeH / 2f),
                    size = Size(eyeW, eyeH)
                )
                drawOval(
                    color = faceColor,
                    topLeft = Offset(headCenter.x + eyeOffsetX - eyeW / 2f, headCenter.y + eyeOffsetY - eyeH / 2f),
                    size = Size(eyeW, eyeH)
                )

                // Mouth reacts dynamically to live TTS energy
                val mouthW = headR * (0.42f + activeEnergy * 0.22f * expressiveness)
                val mouthOpenH = if (isSpeaking) {
                    (headR * (0.12f + activeEnergy * 0.34f * expressiveness)).coerceIn(3f, headR * 0.45f)
                } else {
                    headR * 0.09f
                }
                drawOval(
                    color = faceColor,
                    topLeft = Offset(headCenter.x - mouthW / 2f, headCenter.y + headR * 0.32f - mouthOpenH / 2f),
                    size = Size(mouthW, mouthOpenH)
                )
            }
        }

        // Photo likeness Chroma Head Blend when PHOTO_AURA mode is active and user supplied photo(s)
        if (chromaMode == "PHOTO_AURA" && primaryPhoto.isNotBlank()) {
            val headDp = (40f * avatarScale * headScale).dp
            val swayDpX = if (isSpeaking) (sin(gesturePhase * 0.5f) * 3.5f * expressiveness).roundToInt() else 0
            val bobDpY = (sin(breathPhase) * 2.5f).roundToInt()
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = (14f * avatarScale).dp)
                    .offset { IntOffset(swayDpX, bobDpY) }
                    .size(headDp)
                    .clip(CircleShape)
                    .border(2.dp, baseColor, CircleShape)
            ) {
                AsyncImage(
                    model = primaryPhoto,
                    contentDescription = "Foto del avatar humano",
                    contentScale = ContentScale.Crop,
                    colorFilter = ColorFilter.colorMatrix(
                        ColorMatrix().apply { setToSaturation(0.35f) }
                    ),
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(0.92f)
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(baseColor.copy(alpha = 0.22f + activeEnergy * 0.12f))
                )
            }
        }

        // Minimalist status tag below feet
        val stateLabel = when {
            isSpeaking -> "HABLANDO"
            isThinking -> "GEMINI 4..."
            isListening -> "ESCUCHANDO"
            else -> profile?.name?.take(12)?.uppercase() ?: "TS10 LISTO"
        }
        Text(
            text = stateLabel,
            color = baseColor,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .background(Color(0xCC070A10), RoundedCornerShape(10.dp))
                .border(1.dp, baseColor.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                .padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

private fun absSin(radians: Float): Float {
    val s = sin(radians)
    return if (s < 0f) -s else s
}

private fun DrawScope.drawLimbSegment(
    start: Offset,
    end: Offset,
    thickness: Float,
    color: Color,
    fillAlpha: Float,
    outlineWidth: Float
) {
    drawLine(
        color = color.copy(alpha = fillAlpha),
        start = start,
        end = end,
        strokeWidth = thickness,
        cap = StrokeCap.Round
    )
    drawLine(
        color = color,
        start = start,
        end = end,
        strokeWidth = outlineWidth,
        cap = StrokeCap.Round
    )
}

private fun DrawScope.drawHairSilhouette(
    hairStyle: String,
    headCenter: Offset,
    headR: Float,
    color: Color,
    isWireframe: Boolean,
    strokeWidth: Float
) {
    when (hairStyle) {
        "LONG" -> {
            val hairPath = Path().apply {
                moveTo(headCenter.x - headR * 1.15f, headCenter.y - headR * 0.2f)
                quadraticTo(headCenter.x, headCenter.y - headR * 1.45f, headCenter.x + headR * 1.15f, headCenter.y - headR * 0.2f)
                lineTo(headCenter.x + headR * 1.28f, headCenter.y + headR * 1.95f)
                lineTo(headCenter.x - headR * 1.28f, headCenter.y + headR * 1.95f)
                close()
            }
            drawPath(hairPath, color = color.copy(alpha = if (isWireframe) 0.14f else 0.68f))
            if (isWireframe) drawPath(hairPath, color = color, style = Stroke(strokeWidth))
        }
        "BOB" -> {
            val hairPath = Path().apply {
                moveTo(headCenter.x - headR * 1.18f, headCenter.y)
                quadraticTo(headCenter.x, headCenter.y - headR * 1.4f, headCenter.x + headR * 1.18f, headCenter.y)
                lineTo(headCenter.x + headR * 1.22f, headCenter.y + headR * 1.15f)
                lineTo(headCenter.x - headR * 1.22f, headCenter.y + headR * 1.15f)
                close()
            }
            drawPath(hairPath, color = color.copy(alpha = if (isWireframe) 0.14f else 0.68f))
        }
        "CURLY" -> {
            for (angleDeg in listOf(-140, -100, -60, -20, 200, 160)) {
                val rad = Math.toRadians(angleDeg.toDouble())
                val cx = headCenter.x + (cos(rad) * headR * 0.92f).toFloat()
                val cy = headCenter.y + (sin(rad) * headR * 0.92f).toFloat()
                drawCircle(color = color, radius = headR * 0.42f, center = Offset(cx, cy))
            }
        }
        "SHORT" -> {
            drawArc(
                color = color,
                startAngle = 190f,
                sweepAngle = 160f,
                useCenter = true,
                topLeft = Offset(headCenter.x - headR * 1.06f, headCenter.y - headR * 1.15f),
                size = Size(headR * 2.12f, headR * 1.45f)
            )
        }
        else -> Unit // BALD
    }
}
