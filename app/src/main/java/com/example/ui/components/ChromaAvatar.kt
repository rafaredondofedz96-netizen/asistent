package com.example.ui.components

import android.graphics.BitmapFactory
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.toColorInt
import com.example.ai.PhotoRigData
import com.example.data.VoiceProfileEntity
import java.io.File
import kotlin.math.cos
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
    val chromaMode = profile?.chromaMode ?: "REAL_PHOTO_RIG"
    val expressiveness = (profile?.expressiveness ?: 1.25f).coerceIn(0.3f, 2.0f)
    val fluidity = (profile?.fluidity ?: 1.15f).coerceIn(0.3f, 2.0f)
    val avatarScale = (profile?.avatarScale ?: 1.0f).coerceIn(0.6f, 1.5f)
    val spritePath = profile?.generatedSpritePath.orEmpty()
    val rigJson = profile?.rigMetadataJson.orEmpty()

    val baseColor = try {
        Color(chromaHex.toColorInt())
    } catch (_: Exception) {
        Color(0xFF00F0D4)
    }

    val cycleMs = (1350f / fluidity).toInt().coerceIn(500, 2500)
    val infiniteTransition = rememberInfiniteTransition(label = "deepFullBodyAvatar")

    val breathPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = (cycleMs * 2.1f).toInt(), easing = LinearEasing),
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
        targetValue = 0.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 150, delayMillis = 3100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "blink"
    )

    val rigData = remember(rigJson) { PhotoRigData.fromJson(rigJson) }

    val spriteBitmap = remember(spritePath) {
        if (spritePath.isNotBlank() && File(spritePath).exists()) {
            BitmapFactory.decodeFile(spritePath)?.asImageBitmap()
        } else {
            null
        }
    }

    val widthDp = (138f * avatarScale).dp
    val heightDp = (206f * avatarScale).dp

    val activeEnergy = when {
        isSpeaking -> speechEnergy.coerceIn(0.28f, 1f)
        isListening -> micLevel.coerceIn(0.12f, 0.9f)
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
        if (rigData != null && chromaMode != "NEON_WIRE") {
            RealRiggedPhotoAvatar(
                rig = rigData,
                baseColor = baseColor,
                applySilhouetteTint = chromaMode == "SILHOUETTE",
                isSpeaking = isSpeaking,
                isListening = isListening,
                isThinking = isThinking,
                activeEnergy = activeEnergy,
                expressiveness = expressiveness,
                breathPhase = breathPhase,
                gesturePhase = gesturePhase,
                blinkValue = blinkValue,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 22.dp)
            )
        } else if (chromaMode == "AI_CHROMA_AVATAR" && spriteBitmap != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 22.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                baseColor.copy(alpha = 0.28f + activeEnergy * 0.25f),
                                Color.Transparent
                            ),
                            center = Offset(size.width / 2f, size.height * 0.52f),
                            radius = size.width * 0.58f
                        ),
                        radius = size.width * 0.58f,
                        center = Offset(size.width / 2f, size.height * 0.52f)
                    )
                }

                val bodyTiltDeg = if (isSpeaking) sin(gesturePhase) * 2.8f * expressiveness else sin(breathPhase) * 0.8f
                val bobPx = if (isSpeaking) -activeEnergy * 8f * expressiveness else sin(breathPhase) * 3f
                val breatheScaleY = 1f + sin(breathPhase) * 0.015f + (if (isSpeaking) activeEnergy * 0.025f else 0f)
                val breatheScaleX = 1f - sin(breathPhase) * 0.008f

                Image(
                    bitmap = spriteBitmap,
                    contentDescription = "Avatar humano cuerpo completo",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            rotationZ = bodyTiltDeg
                            translationY = bobPx
                            scaleY = breatheScaleY
                            scaleX = breatheScaleX
                        }
                )
            }
        } else {
            DeepAnatomicalAvatarCanvas(
                profile = profile,
                baseColor = baseColor,
                isWireframe = chromaMode == "NEON_WIRE",
                isSpeaking = isSpeaking,
                isListening = isListening,
                isThinking = isThinking,
                activeEnergy = activeEnergy,
                expressiveness = expressiveness,
                breathPhase = breathPhase,
                gesturePhase = gesturePhase,
                blinkValue = blinkValue,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 22.dp)
            )
        }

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

@Composable
private fun rememberRigBitmap(path: String): ImageBitmap? {
    return remember(path) {
        if (path.isNotBlank() && File(path).exists()) {
            BitmapFactory.decodeFile(path)?.asImageBitmap()
        } else {
            null
        }
    }
}

@Composable
private fun RealRiggedPhotoAvatar(
    rig: PhotoRigData,
    baseColor: Color,
    applySilhouetteTint: Boolean,
    isSpeaking: Boolean,
    isListening: Boolean,
    isThinking: Boolean,
    activeEnergy: Float,
    expressiveness: Float,
    breathPhase: Float,
    gesturePhase: Float,
    blinkValue: Float,
    modifier: Modifier = Modifier
) {
    val fullBmp = rememberRigBitmap(rig.fullCutoutPath)
    val torsoBmp = rememberRigBitmap(rig.torsoLegsPath)
    val headBmp = rememberRigBitmap(rig.headPath)
    val jawBmp = rememberRigBitmap(rig.jawPath)
    val leftArmBmp = rememberRigBitmap(rig.leftArmPath)
    val rightArmBmp = rememberRigBitmap(rig.rightArmPath)

    val tintFilter = remember(applySilhouetteTint, baseColor) {
        if (applySilhouetteTint) {
            ColorFilter.tint(baseColor.copy(alpha = 0.86f), BlendMode.SrcAtop)
        } else {
            null
        }
    }

    BoxWithConstraints(modifier = modifier, contentAlignment = Alignment.BottomCenter) {
        val aspect = rig.width.toFloat() / rig.height.toFloat()
        val boxW = maxWidth
        val boxH = maxHeight
        val boxAspect = (boxW / boxH).coerceAtLeast(0.1f)
        val (drawW, drawH) = if (aspect > boxAspect) {
            boxW to (boxW / aspect)
        } else {
            (boxH * aspect) to boxH
        }

        // Translucent Chroma Rim Aura & Reactive Voice Ring behind the real person
        Canvas(modifier = Modifier.fillMaxSize()) {
            val headCenterX = size.width * 0.5f
            val headCenterY = size.height - (drawH.toPx() * (1f - rig.neckPivotNormY * 0.65f))
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        baseColor.copy(alpha = 0.28f + activeEnergy * 0.25f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.5f, size.height * 0.55f),
                    radius = size.width * 0.60f
                ),
                radius = size.width * 0.60f,
                center = Offset(size.width * 0.5f, size.height * 0.55f)
            )
            if (isSpeaking || isListening) {
                drawCircle(
                    color = baseColor.copy(alpha = 0.45f * activeEnergy),
                    radius = size.width * (0.26f + activeEnergy * 0.14f),
                    center = Offset(headCenterX, headCenterY.coerceIn(size.height * 0.1f, size.height * 0.35f)),
                    style = Stroke(width = 2.dp.toPx())
                )
            }
        }

        val speakAmp = if (isSpeaking) (0.38f + activeEnergy * 0.68f) * expressiveness else 0f
        val torsoSwayDeg = if (isSpeaking) sin(gesturePhase * 0.5f) * 2.1f * expressiveness else sin(breathPhase) * 0.65f
        val headNodDeg = when {
            isSpeaking -> sin(gesturePhase * 1.25f) * 3.8f * expressiveness
            isThinking -> 5.5f
            else -> sin(breathPhase) * 1.1f
        }
        val mouthOpen = if (isSpeaking) (0.28f + activeEnergy * 0.78f * expressiveness).coerceIn(0f, 1.35f) else 0f
        val armLeftRotDeg = if (isSpeaking) {
            sin(gesturePhase) * 14f * speakAmp - 4f * speakAmp
        } else {
            sin(breathPhase) * 1.4f
        }
        val armRightRotDeg = when {
            isThinking -> -18f
            isSpeaking -> -cos(gesturePhase * 1.05f) * 15f * speakAmp + 5f * speakAmp
            else -> -sin(breathPhase) * 1.4f
        }

        Box(
            modifier = Modifier
                .size(drawW, drawH)
                .align(Alignment.BottomCenter)
                .graphicsLayer {
                    rotationZ = torsoSwayDeg
                    transformOrigin = TransformOrigin(0.5f, 0.96f)
                }
        ) {
            if (!rig.hasHeadRig || torsoBmp == null || headBmp == null) {
                // Fallback when full-body pose landmarks weren't all visible (e.g. tight portrait)
                val targetBmp = fullBmp ?: torsoBmp
                if (targetBmp != null) {
                    Image(
                        bitmap = targetBmp,
                        contentDescription = "Persona real animada",
                        contentScale = ContentScale.FillBounds,
                        colorFilter = tintFilter,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                rotationZ = headNodDeg * 0.6f
                                translationY = if (isSpeaking) -activeEnergy * 7f * expressiveness else sin(breathPhase) * 2.5f
                                scaleY = 1f + sin(breathPhase) * 0.014f + (if (isSpeaking) activeEnergy * 0.02f else 0f)
                            }
                    )
                }
            } else {
                // 1. Real Torso & Legs layer (breathing naturally)
                Image(
                    bitmap = torsoBmp,
                    contentDescription = "Cuerpo persona real",
                    contentScale = ContentScale.FillBounds,
                    colorFilter = tintFilter,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            translationY = sin(breathPhase) * 2.2f
                            scaleY = 1f + sin(breathPhase) * 0.011f
                            scaleX = 1f - sin(breathPhase) * 0.005f
                            transformOrigin = TransformOrigin(0.5f, 0.95f)
                        }
                )

                // 2. Real Left Arm pivoting from real shoulder
                if (rig.hasArmRig && leftArmBmp != null && rig.leftArmRectNorm.size == 4) {
                    val l = rig.leftArmRectNorm[0]
                    val t = rig.leftArmRectNorm[1]
                    val r = rig.leftArmRectNorm[2]
                    val b = rig.leftArmRectNorm[3]
                    val wFrac = (r - l).coerceAtLeast(0.02f)
                    val hFrac = (b - t).coerceAtLeast(0.02f)
                    val pivotX = ((rig.leftShoulderNormX - l) / wFrac).coerceIn(0.05f, 0.95f)
                    val pivotY = ((rig.leftShoulderNormY - t) / hFrac).coerceIn(0.05f, 0.95f)

                    Image(
                        bitmap = leftArmBmp,
                        contentDescription = "Brazo izquierdo real",
                        contentScale = ContentScale.FillBounds,
                        colorFilter = tintFilter,
                        modifier = Modifier
                            .offset(x = drawW * l, y = drawH * t)
                            .size(width = drawW * wFrac, height = drawH * hFrac)
                            .graphicsLayer {
                                rotationZ = armLeftRotDeg
                                translationY = sin(breathPhase) * 2f - speakAmp * 3f
                                transformOrigin = TransformOrigin(pivotX, pivotY)
                            }
                    )
                }

                // 3. Real Right Arm pivoting from real shoulder
                if (rig.hasArmRig && rightArmBmp != null && rig.rightArmRectNorm.size == 4) {
                    val l = rig.rightArmRectNorm[0]
                    val t = rig.rightArmRectNorm[1]
                    val r = rig.rightArmRectNorm[2]
                    val b = rig.rightArmRectNorm[3]
                    val wFrac = (r - l).coerceAtLeast(0.02f)
                    val hFrac = (b - t).coerceAtLeast(0.02f)
                    val pivotX = ((rig.rightShoulderNormX - l) / wFrac).coerceIn(0.05f, 0.95f)
                    val pivotY = ((rig.rightShoulderNormY - t) / hFrac).coerceIn(0.05f, 0.95f)

                    Image(
                        bitmap = rightArmBmp,
                        contentDescription = "Brazo derecho real",
                        contentScale = ContentScale.FillBounds,
                        colorFilter = tintFilter,
                        modifier = Modifier
                            .offset(x = drawW * l, y = drawH * t)
                            .size(width = drawW * wFrac, height = drawH * hFrac)
                            .graphicsLayer {
                                rotationZ = armRightRotDeg
                                translationY = sin(breathPhase) * 2f - speakAmp * 3f
                                transformOrigin = TransformOrigin(pivotX, pivotY)
                            }
                    )
                }

                // 4. Articulated Real Head + Live Talking Jaw + Blinking Eyelids
                val hl = rig.headRectNorm[0]
                val ht = rig.headRectNorm[1]
                val hr = rig.headRectNorm[2]
                val hb = rig.headRectNorm[3]
                val hwFrac = (hr - hl).coerceAtLeast(0.05f)
                val hhFrac = (hb - ht).coerceAtLeast(0.05f)
                val neckPivotInHeadX = ((rig.neckPivotNormX - hl) / hwFrac).coerceIn(0.1f, 0.9f)
                val neckPivotInHeadY = ((rig.neckPivotNormY - ht) / hhFrac).coerceIn(0.3f, 1.0f)

                Box(
                    modifier = Modifier
                        .offset(x = drawW * hl, y = drawH * ht)
                        .size(width = drawW * hwFrac, height = drawH * hhFrac)
                        .graphicsLayer {
                            rotationZ = headNodDeg
                            translationY = if (isSpeaking) -activeEnergy * 3.5f * expressiveness else sin(breathPhase) * 1.6f
                            transformOrigin = TransformOrigin(neckPivotInHeadX, neckPivotInHeadY)
                        }
                ) {
                    // Upper & full head layer
                    Image(
                        bitmap = headBmp,
                        contentDescription = "Cabeza persona real",
                        contentScale = ContentScale.FillBounds,
                        colorFilter = tintFilter,
                        modifier = Modifier.fillMaxSize()
                    )

                    // Inner mouth cavity + Eyelid blink overlay aligned to real face landmarks
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val mouthInX = ((rig.mouthNormX - hl) / hwFrac).coerceIn(0.1f, 0.9f) * size.width
                        val mouthInY = ((rig.mouthNormY - ht) / hhFrac).coerceIn(0.1f, 0.95f) * size.height
                        val mouthW = ((rig.mouthWidthNorm / hwFrac) * size.width).coerceIn(4f, size.width * 0.45f)

                        if (mouthOpen > 0.05f) {
                            val openH = (mouthW * 0.46f * mouthOpen).coerceIn(2f, mouthW * 0.65f)
                            drawOval(
                                color = Color(0xEA12080A),
                                topLeft = Offset(mouthInX - mouthW * 0.44f, mouthInY - openH * 0.22f),
                                size = Size(mouthW * 0.88f, openH)
                            )
                        }

                        if (blinkValue < 0.72f) {
                            val blinkAlpha = ((0.72f - blinkValue) / 0.66f).coerceIn(0f, 0.78f)
                            val eyeR = (mouthW * 0.22f).coerceAtLeast(3f)
                            val lx = ((rig.leftEyeNormX - hl) / hwFrac).coerceIn(0.08f, 0.92f) * size.width
                            val ly = ((rig.leftEyeNormY - ht) / hhFrac).coerceIn(0.08f, 0.92f) * size.height
                            val rx = ((rig.rightEyeNormX - hl) / hwFrac).coerceIn(0.08f, 0.92f) * size.width
                            val ry = ((rig.rightEyeNormY - ht) / hhFrac).coerceIn(0.08f, 0.92f) * size.height
                            drawOval(
                                color = Color(0xFF1A1412).copy(alpha = blinkAlpha),
                                topLeft = Offset(lx - eyeR, ly - eyeR * 0.45f),
                                size = Size(eyeR * 2f, eyeR * 0.9f)
                            )
                            drawOval(
                                color = Color(0xFF1A1412).copy(alpha = blinkAlpha),
                                topLeft = Offset(rx - eyeR, ry - eyeR * 0.45f),
                                size = Size(eyeR * 2f, eyeR * 0.9f)
                            )
                        }
                    }

                    // Moving Lower Jaw/Chin patch synced to live speechEnergy
                    if (jawBmp != null) {
                        val jl = ((rig.jawRectNorm[0] - hl) / hwFrac).coerceIn(0f, 0.95f)
                        val jt = ((rig.jawRectNorm[1] - ht) / hhFrac).coerceIn(0f, 0.95f)
                        val jr = ((rig.jawRectNorm[2] - hl) / hwFrac).coerceIn(jl + 0.05f, 1f)
                        val jb = ((rig.jawRectNorm[3] - ht) / hhFrac).coerceIn(jt + 0.05f, 1f)
                        val headBoxW = drawW * hwFrac
                        val headBoxH = drawH * hhFrac

                        Image(
                            bitmap = jawBmp,
                            contentDescription = null,
                            contentScale = ContentScale.FillBounds,
                            colorFilter = tintFilter,
                            modifier = Modifier
                                .offset(x = headBoxW * jl, y = headBoxH * jt)
                                .size(width = headBoxW * (jr - jl), height = headBoxH * (jb - jt))
                                .graphicsLayer {
                                    translationY = mouthOpen * size.height * 0.22f
                                }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DeepAnatomicalAvatarCanvas(
    profile: VoiceProfileEntity?,
    baseColor: Color,
    isWireframe: Boolean,
    isSpeaking: Boolean,
    isListening: Boolean,
    isThinking: Boolean,
    activeEnergy: Float,
    expressiveness: Float,
    breathPhase: Float,
    gesturePhase: Float,
    blinkValue: Float,
    modifier: Modifier = Modifier
) {
    val hairStyle = profile?.hairStyle ?: "SHORT_SIDE"
    val facialHair = profile?.facialHair ?: "NONE"
    val glasses = profile?.glasses ?: "NONE"
    val hatAccessory = profile?.hatAccessory ?: "NONE"
    val outfitTop = profile?.outfitTop ?: "JACKET"
    val outfitBottom = profile?.outfitBottom ?: "JEANS"
    val shoulderRatio = profile?.shoulderRatio ?: 1.0f
    val waistRatio = profile?.waistRatio ?: 0.85f
    val hipRatio = profile?.hipRatio ?: 0.95f
    val headScale = profile?.headScale ?: 1.0f

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w / 2f

        val breathY = sin(breathPhase) * h * 0.009f
        val swayX = if (isSpeaking) sin(gesturePhase * 0.5f) * w * 0.025f * expressiveness else sin(breathPhase) * w * 0.007f
        val headBobY = if (isSpeaking) -activeEnergy * h * 0.015f * expressiveness else breathY

        val fillAlpha = if (isWireframe) 0.14f else 0.78f
        val accentAlpha = if (isWireframe) 0.25f else 0.94f
        val strokeW = if (isWireframe) 2.2.dp.toPx() else 1.5.dp.toPx()
        val darkCutout = Color(0xFF070A10)

        // Chroma Aura Glow
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    baseColor.copy(alpha = 0.22f + activeEnergy * 0.2f),
                    Color.Transparent
                ),
                center = Offset(cx, h * 0.52f),
                radius = w * 0.62f
            ),
            radius = w * 0.62f,
            center = Offset(cx, h * 0.52f)
        )

        // Anatomical Landmarks
        val headR = w * 0.125f * headScale
        val headCenter = Offset(cx + swayX, h * 0.155f + headBobY)
        val chinY = headCenter.y + headR * 1.08f
        val neckTop = Offset(headCenter.x, chinY - headR * 0.15f)
        val neckBase = Offset(cx + swayX * 0.85f, h * 0.285f + breathY)

        val shoulderHalfW = w * 0.21f * shoulderRatio
        val waistHalfW = w * 0.165f * waistRatio
        val hipHalfW = w * 0.185f * hipRatio

        val lShoulder = Offset(neckBase.x - shoulderHalfW, h * 0.305f + breathY)
        val rShoulder = Offset(neckBase.x + shoulderHalfW, h * 0.305f + breathY)
        val lWaist = Offset(cx + swayX * 0.55f - waistHalfW, h * 0.48f + breathY * 0.6f)
        val rWaist = Offset(cx + swayX * 0.55f + waistHalfW, h * 0.48f + breathY * 0.6f)
        val hipY = h * 0.57f + breathY * 0.3f
        val lHip = Offset(cx + swayX * 0.4f - hipHalfW, hipY)
        val rHip = Offset(cx + swayX * 0.4f + hipHalfW, hipY)

        // 1. Back Hair Layer
        drawBackHair(hairStyle, headCenter, headR, baseColor.copy(alpha = fillAlpha), baseColor, isWireframe, strokeW)

        // 2. Lower Body / Legs / Outfit Bottom
        val lKnee = Offset(lHip.x + hipHalfW * 0.25f, h * 0.77f)
        val rKnee = Offset(rHip.x - hipHalfW * 0.25f, h * 0.77f)
        val lAnkle = Offset(lKnee.x - w * 0.01f, h * 0.945f)
        val rAnkle = Offset(rKnee.x + w * 0.01f, h * 0.945f)

        if (outfitBottom == "SKIRT" || outfitBottom == "DRESS") {
            // Bare lower legs + skirt/dress silhouette
            drawTaperedLimb(Offset(lHip.x + hipHalfW * 0.3f, hipY + h * 0.12f), lAnkle, w * 0.065f, w * 0.042f, baseColor, fillAlpha, strokeW)
            drawTaperedLimb(Offset(rHip.x - hipHalfW * 0.3f, hipY + h * 0.12f), rAnkle, w * 0.065f, w * 0.042f, baseColor, fillAlpha, strokeW)
            val skirtHemY = if (outfitBottom == "DRESS") h * 0.80f else h * 0.73f
            val skirtPath = Path().apply {
                moveTo(lWaist.x, lWaist.y)
                lineTo(rWaist.x, rWaist.y)
                quadraticTo(rHip.x * 1.03f, hipY, cx + hipHalfW * 1.38f, skirtHemY)
                lineTo(cx - hipHalfW * 1.38f, skirtHemY)
                quadraticTo(lHip.x * 0.97f, hipY, lWaist.x, lWaist.y)
                close()
            }
            drawPath(skirtPath, color = baseColor.copy(alpha = fillAlpha))
            drawPath(skirtPath, color = baseColor, style = Stroke(strokeW, join = StrokeJoin.Round))
        } else {
            val legTopThick = if (outfitBottom == "SUIT_PANTS") w * 0.105f else w * 0.10f
            val legBotThick = if (outfitBottom == "SHORTS") w * 0.045f else w * 0.068f
            drawTaperedLimb(Offset(lHip.x + hipHalfW * 0.38f, hipY), lKnee, legTopThick, w * 0.075f, baseColor, fillAlpha, strokeW)
            drawTaperedLimb(lKnee, lAnkle, w * 0.072f, legBotThick, baseColor, fillAlpha, strokeW)
            drawTaperedLimb(Offset(rHip.x - hipHalfW * 0.38f, hipY), rKnee, legTopThick, w * 0.075f, baseColor, fillAlpha, strokeW)
            drawTaperedLimb(rKnee, rAnkle, w * 0.072f, legBotThick, baseColor, fillAlpha, strokeW)
        }

        // Shoes / Footwear Silhouette
        drawRoundRect(
            color = baseColor.copy(alpha = accentAlpha),
            topLeft = Offset(lAnkle.x - w * 0.055f, lAnkle.y - h * 0.01f),
            size = Size(w * 0.095f, h * 0.04f),
            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
        )
        drawRoundRect(
            color = baseColor.copy(alpha = accentAlpha),
            topLeft = Offset(rAnkle.x - w * 0.04f, rAnkle.y - h * 0.01f),
            size = Size(w * 0.095f, h * 0.04f),
            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
        )

        // 3. Sculpted Torso & Outfit Top Silhouette
        val torsoPath = Path().apply {
            moveTo(neckBase.x - w * 0.055f, neckBase.y)
            lineTo(lShoulder.x, lShoulder.y)
            quadraticTo(lShoulder.x * 0.98f, (lShoulder.y + lWaist.y) * 0.5f, lWaist.x, lWaist.y)
            lineTo(lHip.x, lHip.y)
            lineTo(rHip.x, rHip.y)
            lineTo(rWaist.x, rWaist.y)
            quadraticTo(rShoulder.x * 1.02f, (rShoulder.y + rWaist.y) * 0.5f, rShoulder.x, rShoulder.y)
            lineTo(neckBase.x + w * 0.055f, neckBase.y)
            close()
        }
        drawPath(torsoPath, color = baseColor.copy(alpha = fillAlpha))
        drawPath(torsoPath, color = baseColor, style = Stroke(strokeW, join = StrokeJoin.Round))

        // Jacket / Blazer Lapels or Hoodie Collar Detail
        when (outfitTop) {
            "JACKET", "BLAZER" -> {
                val lapelPath = Path().apply {
                    moveTo(neckBase.x - w * 0.05f, neckBase.y)
                    lineTo(neckBase.x, neckBase.y + h * 0.11f)
                    lineTo(neckBase.x + w * 0.05f, neckBase.y)
                }
                drawPath(lapelPath, color = darkCutout.copy(alpha = 0.8f), style = Stroke(2.dp.toPx()))
                drawLine(
                    color = darkCutout.copy(alpha = 0.7f),
                    start = Offset(neckBase.x, neckBase.y + h * 0.11f),
                    end = Offset(cx + swayX * 0.45f, hipY - h * 0.02f),
                    strokeWidth = 1.6.dp.toPx()
                )
            }
            "HOODIE" -> {
                drawArc(
                    color = baseColor,
                    startAngle = 10f,
                    sweepAngle = 160f,
                    useCenter = false,
                    topLeft = Offset(neckBase.x - w * 0.10f, neckBase.y - h * 0.045f),
                    size = Size(w * 0.20f, h * 0.08f),
                    style = Stroke(2.2.dp.toPx())
                )
            }
        }

        // 4. Articulated Arms, Forearms & Expressive 5-Fingered Hands
        val speakAmp = if (isSpeaking) (0.38f + activeEnergy * 0.65f) * expressiveness else 0f
        val thinkPose = if (isThinking) 0.7f else 0f

        val lElbow = Offset(
            x = lShoulder.x - w * (0.075f + 0.045f * sin(gesturePhase) * speakAmp),
            y = lShoulder.y + h * (0.145f - 0.065f * speakAmp)
        )
        val lWrist = Offset(
            x = lElbow.x - w * (0.025f - 0.095f * cos(gesturePhase * 1.1f) * speakAmp),
            y = lElbow.y + h * (0.125f - 0.165f * speakAmp - 0.02f * absSin(breathPhase))
        )

        val rElbow = Offset(
            x = rShoulder.x + w * (0.075f + 0.05f * cos(gesturePhase) * speakAmp),
            y = rShoulder.y + h * (0.145f - 0.075f * speakAmp - 0.05f * thinkPose)
        )
        val rWrist = Offset(
            x = rElbow.x + w * (0.025f - 0.10f * sin(gesturePhase * 1.05f) * speakAmp - 0.085f * thinkPose),
            y = rElbow.y + h * (0.125f - 0.175f * speakAmp - 0.14f * thinkPose)
        )

        val armUpperW = if (outfitTop == "TSHIRT") w * 0.056f else w * 0.068f
        val armForeW = w * 0.050f

        drawTaperedLimb(lShoulder, lElbow, armUpperW, w * 0.056f, baseColor, fillAlpha, strokeW)
        drawTaperedLimb(lElbow, lWrist, w * 0.054f, armForeW, baseColor, fillAlpha, strokeW)
        drawExpressiveHand(lWrist, -0.35f - speakAmp * 0.5f, w * 0.036f, baseColor, accentAlpha)

        drawTaperedLimb(rShoulder, rElbow, armUpperW, w * 0.056f, baseColor, fillAlpha, strokeW)
        drawTaperedLimb(rElbow, rWrist, w * 0.054f, armForeW, baseColor, fillAlpha, strokeW)
        drawExpressiveHand(rWrist, 0.35f + speakAmp * 0.5f, w * 0.036f, baseColor, accentAlpha)

        // 5. Neck & Sculpted Head (Oval + Jaw + Ears)
        drawTaperedLimb(neckTop, neckBase, w * 0.072f, w * 0.084f, baseColor, fillAlpha, strokeW)

        // Ears
        drawOval(
            color = baseColor.copy(alpha = accentAlpha),
            topLeft = Offset(headCenter.x - headR * 1.08f, headCenter.y - headR * 0.15f),
            size = Size(headR * 0.24f, headR * 0.45f)
        )
        drawOval(
            color = baseColor.copy(alpha = accentAlpha),
            topLeft = Offset(headCenter.x + headR * 0.84f, headCenter.y - headR * 0.15f),
            size = Size(headR * 0.24f, headR * 0.45f)
        )

        // Sculpted Head Oval
        val headPath = Path().apply {
            moveTo(headCenter.x, headCenter.y - headR * 1.04f)
            cubicTo(
                headCenter.x + headR * 1.05f, headCenter.y - headR * 1.0f,
                headCenter.x + headR * 0.96f, headCenter.y + headR * 0.55f,
                headCenter.x, chinY
            )
            cubicTo(
                headCenter.x - headR * 0.96f, headCenter.y + headR * 0.55f,
                headCenter.x - headR * 1.05f, headCenter.y - headR * 1.0f,
                headCenter.x, headCenter.y - headR * 1.04f
            )
            close()
        }
        drawPath(headPath, color = baseColor.copy(alpha = if (isWireframe) 0.20f else 0.88f))
        drawPath(headPath, color = baseColor, style = Stroke(strokeW))

        // 6. Facial Hair Silhouette
        when (facialHair) {
            "BEARD" -> {
                val beardPath = Path().apply {
                    moveTo(headCenter.x - headR * 0.82f, headCenter.y + headR * 0.15f)
                    quadraticTo(headCenter.x, chinY + headR * 0.35f, headCenter.x + headR * 0.82f, headCenter.y + headR * 0.15f)
                    quadraticTo(headCenter.x, headCenter.y + headR * 0.72f, headCenter.x - headR * 0.82f, headCenter.y + headR * 0.15f)
                    close()
                }
                drawPath(beardPath, color = darkCutout.copy(alpha = 0.45f))
            }
            "GOATEE" -> {
                drawOval(
                    color = darkCutout.copy(alpha = 0.45f),
                    topLeft = Offset(headCenter.x - headR * 0.28f, headCenter.y + headR * 0.55f),
                    size = Size(headR * 0.56f, headR * 0.45f)
                )
            }
            "STUBBLE" -> {
                drawArc(
                    color = darkCutout.copy(alpha = 0.28f),
                    startAngle = 15f,
                    sweepAngle = 150f,
                    useCenter = false,
                    topLeft = Offset(headCenter.x - headR * 0.78f, headCenter.y + headR * 0.1f),
                    size = Size(headR * 1.56f, headR * 0.95f),
                    style = Stroke(3.dp.toPx())
                )
            }
        }

        // 7. Expressive Face (Eyebrows, Blinking Eyes, Nose Accent, Lip-Synced Mouth)
        val browLift = if (isSpeaking) -activeEnergy * headR * 0.12f * expressiveness else 0f
        val eyeX = headR * 0.36f
        val eyeY = headCenter.y - headR * 0.08f
        val eyeW = headR * 0.24f
        val eyeH = (headR * 0.17f * blinkValue).coerceAtLeast(1.8f)

        // Eyebrows
        drawLine(
            color = darkCutout,
            start = Offset(headCenter.x - eyeX - eyeW * 0.65f, eyeY - headR * 0.24f + browLift),
            end = Offset(headCenter.x - eyeX + eyeW * 0.65f, eyeY - headR * 0.28f + browLift),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawLine(
            color = darkCutout,
            start = Offset(headCenter.x + eyeX - eyeW * 0.65f, eyeY - headR * 0.28f + browLift),
            end = Offset(headCenter.x + eyeX + eyeW * 0.65f, eyeY - headR * 0.24f + browLift),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round
        )

        // Eyes
        drawOval(
            color = darkCutout,
            topLeft = Offset(headCenter.x - eyeX - eyeW / 2f, eyeY - eyeH / 2f),
            size = Size(eyeW, eyeH)
        )
        drawOval(
            color = darkCutout,
            topLeft = Offset(headCenter.x + eyeX - eyeW / 2f, eyeY - eyeH / 2f),
            size = Size(eyeW, eyeH)
        )

        // Subtle Nose Line
        drawLine(
            color = darkCutout.copy(alpha = 0.55f),
            start = Offset(headCenter.x, eyeY + headR * 0.06f),
            end = Offset(headCenter.x - headR * 0.05f, headCenter.y + headR * 0.24f),
            strokeWidth = 1.4.dp.toPx(),
            cap = StrokeCap.Round
        )

        // Articulated Mouth synced to live speech energy
        val mouthW = headR * (0.44f + activeEnergy * 0.20f * expressiveness)
        val mouthH = if (isSpeaking) {
            (headR * (0.11f + activeEnergy * 0.34f * expressiveness)).coerceIn(3f, headR * 0.44f)
        } else {
            headR * 0.09f
        }
        drawOval(
            color = darkCutout,
            topLeft = Offset(headCenter.x - mouthW / 2f, headCenter.y + headR * 0.46f - mouthH / 2f),
            size = Size(mouthW, mouthH)
        )

        // 8. Glasses
        when (glasses) {
            "RECTANGULAR", "AVIATOR" -> {
                val frameSize = Size(headR * 0.48f, headR * 0.32f)
                drawRoundRect(
                    color = darkCutout,
                    topLeft = Offset(headCenter.x - eyeX - frameSize.width / 2f, eyeY - frameSize.height / 2f),
                    size = frameSize,
                    cornerRadius = CornerRadius(4f, 4f),
                    style = Stroke(1.6.dp.toPx())
                )
                drawRoundRect(
                    color = darkCutout,
                    topLeft = Offset(headCenter.x + eyeX - frameSize.width / 2f, eyeY - frameSize.height / 2f),
                    size = frameSize,
                    cornerRadius = CornerRadius(4f, 4f),
                    style = Stroke(1.6.dp.toPx())
                )
                drawLine(
                    color = darkCutout,
                    start = Offset(headCenter.x - eyeX + frameSize.width / 2f, eyeY),
                    end = Offset(headCenter.x + eyeX - frameSize.width / 2f, eyeY),
                    strokeWidth = 1.6.dp.toPx()
                )
            }
            "ROUND" -> {
                val gr = headR * 0.23f
                drawCircle(color = darkCutout, radius = gr, center = Offset(headCenter.x - eyeX, eyeY), style = Stroke(1.6.dp.toPx()))
                drawCircle(color = darkCutout, radius = gr, center = Offset(headCenter.x + eyeX, eyeY), style = Stroke(1.6.dp.toPx()))
                drawLine(
                    color = darkCutout,
                    start = Offset(headCenter.x - eyeX + gr, eyeY),
                    end = Offset(headCenter.x + eyeX - gr, eyeY),
                    strokeWidth = 1.6.dp.toPx()
                )
            }
        }

        // 9. Front Hair & Head Accessories
        drawFrontHairAndAccessories(
            hairStyle = hairStyle,
            hatAccessory = hatAccessory,
            headCenter = headCenter,
            headR = headR,
            color = baseColor.copy(alpha = accentAlpha),
            outline = baseColor,
            isWireframe = isWireframe,
            strokeW = strokeW
        )

        // Speech wave rings around head
        if (isSpeaking || isListening) {
            drawCircle(
                color = baseColor.copy(alpha = 0.38f * activeEnergy),
                radius = headR * (1.45f + activeEnergy * 0.45f),
                center = headCenter,
                style = Stroke(1.8.dp.toPx())
            )
        }
    }
}

private fun absSin(radians: Float): Float {
    val s = sin(radians)
    return if (s < 0f) -s else s
}

private fun DrawScope.drawTaperedLimb(
    start: Offset,
    end: Offset,
    startWidth: Float,
    endWidth: Float,
    color: Color,
    fillAlpha: Float,
    outlineWidth: Float
) {
    val dx = end.x - start.x
    val dy = end.y - start.y
    val len = kotlin.math.hypot(dx, dy).coerceAtLeast(1f)
    val nx = -dy / len
    val ny = dx / len

    val p = Path().apply {
        moveTo(start.x + nx * startWidth * 0.5f, start.y + ny * startWidth * 0.5f)
        lineTo(end.x + nx * endWidth * 0.5f, end.y + ny * endWidth * 0.5f)
        lineTo(end.x - nx * endWidth * 0.5f, end.y - ny * endWidth * 0.5f)
        lineTo(start.x - nx * startWidth * 0.5f, start.y - ny * startWidth * 0.5f)
        close()
    }
    drawPath(p, color = color.copy(alpha = fillAlpha))
    drawPath(p, color = color, style = Stroke(outlineWidth, join = StrokeJoin.Round))
    drawCircle(color = color.copy(alpha = fillAlpha), radius = startWidth * 0.46f, center = start)
    drawCircle(color = color.copy(alpha = fillAlpha), radius = endWidth * 0.46f, center = end)
}

private fun DrawScope.drawExpressiveHand(
    wrist: Offset,
    angleRad: Float,
    palmRadius: Float,
    color: Color,
    alpha: Float
) {
    drawCircle(color = color.copy(alpha = alpha), radius = palmRadius * 0.85f, center = wrist)
    for (i in -2..2) {
        val fingerAngle = angleRad + i * 0.28f - (Math.PI / 2.0).toFloat()
        val tip = Offset(
            wrist.x + cos(fingerAngle) * palmRadius * 1.9f,
            wrist.y + sin(fingerAngle) * palmRadius * 1.9f
        )
        drawLine(
            color = color.copy(alpha = alpha),
            start = wrist,
            end = tip,
            strokeWidth = (palmRadius * 0.38f).coerceAtLeast(2f),
            cap = StrokeCap.Round
        )
    }
}

private fun DrawScope.drawBackHair(
    hairStyle: String,
    headCenter: Offset,
    headR: Float,
    fillColor: Color,
    outline: Color,
    isWireframe: Boolean,
    strokeW: Float
) {
    when (hairStyle) {
        "LONG_STRAIGHT", "LONG_WAVY" -> {
            val waveOffset = if (hairStyle == "LONG_WAVY") headR * 0.16f else 0f
            val path = Path().apply {
                moveTo(headCenter.x - headR * 1.15f, headCenter.y - headR * 0.25f)
                quadraticTo(headCenter.x, headCenter.y - headR * 1.45f, headCenter.x + headR * 1.15f, headCenter.y - headR * 0.25f)
                cubicTo(
                    headCenter.x + headR * (1.32f + waveOffset / headR), headCenter.y + headR * 0.8f,
                    headCenter.x + headR * (1.15f - waveOffset / headR), headCenter.y + headR * 1.7f,
                    headCenter.x + headR * 1.32f, headCenter.y + headR * 2.25f
                )
                lineTo(headCenter.x - headR * 1.32f, headCenter.y + headR * 2.25f)
                cubicTo(
                    headCenter.x - headR * (1.15f - waveOffset / headR), headCenter.y + headR * 1.7f,
                    headCenter.x - headR * (1.32f + waveOffset / headR), headCenter.y + headR * 0.8f,
                    headCenter.x - headR * 1.15f, headCenter.y - headR * 0.25f
                )
                close()
            }
            drawPath(path, color = fillColor)
            if (isWireframe) drawPath(path, color = outline, style = Stroke(strokeW))
        }
        "BOB" -> {
            val path = Path().apply {
                moveTo(headCenter.x - headR * 1.18f, headCenter.y)
                quadraticTo(headCenter.x, headCenter.y - headR * 1.42f, headCenter.x + headR * 1.18f, headCenter.y)
                lineTo(headCenter.x + headR * 1.25f, headCenter.y + headR * 1.22f)
                lineTo(headCenter.x - headR * 1.25f, headCenter.y + headR * 1.22f)
                close()
            }
            drawPath(path, color = fillColor)
        }
        "PONYTAIL" -> {
            val tail = Path().apply {
                moveTo(headCenter.x + headR * 0.7f, headCenter.y - headR * 0.7f)
                quadraticTo(headCenter.x + headR * 1.65f, headCenter.y - headR * 0.2f, headCenter.x + headR * 1.35f, headCenter.y + headR * 1.55f)
                quadraticTo(headCenter.x + headR * 0.95f, headCenter.y + headR * 0.7f, headCenter.x + headR * 0.6f, headCenter.y - headR * 0.4f)
                close()
            }
            drawPath(tail, color = fillColor)
        }
        "BUN" -> {
            drawCircle(
                color = fillColor,
                radius = headR * 0.48f,
                center = Offset(headCenter.x, headCenter.y - headR * 1.28f)
            )
        }
        "AFRO_CURLY" -> {
            for (angle in listOf(-160, -125, -90, -55, -20, 200, 165, 15)) {
                val rad = Math.toRadians(angle.toDouble())
                drawCircle(
                    color = fillColor,
                    radius = headR * 0.48f,
                    center = Offset(
                        headCenter.x + (cos(rad) * headR * 0.98f).toFloat(),
                        headCenter.y + (sin(rad) * headR * 0.98f).toFloat()
                    )
                )
            }
        }
    }
}

private fun DrawScope.drawFrontHairAndAccessories(
    hairStyle: String,
    hatAccessory: String,
    headCenter: Offset,
    headR: Float,
    color: Color,
    outline: Color,
    isWireframe: Boolean,
    strokeW: Float
) {
    when (hairStyle) {
        "SHORT_SIDE", "PONYTAIL", "BUN" -> {
            drawArc(
                color = color,
                startAngle = 185f,
                sweepAngle = 170f,
                useCenter = true,
                topLeft = Offset(headCenter.x - headR * 1.06f, headCenter.y - headR * 1.15f),
                size = Size(headR * 2.12f, headR * 1.18f)
            )
        }
        "SPIKY" -> {
            val spikePath = Path().apply {
                moveTo(headCenter.x - headR * 1.05f, headCenter.y - headR * 0.35f)
                lineTo(headCenter.x - headR * 0.75f, headCenter.y - headR * 1.38f)
                lineTo(headCenter.x - headR * 0.3f, headCenter.y - headR * 1.05f)
                lineTo(headCenter.x, headCenter.y - headR * 1.48f)
                lineTo(headCenter.x + headR * 0.35f, headCenter.y - headR * 1.05f)
                lineTo(headCenter.x + headR * 0.8f, headCenter.y - headR * 1.35f)
                lineTo(headCenter.x + headR * 1.05f, headCenter.y - headR * 0.35f)
                close()
            }
            drawPath(spikePath, color = color)
            if (isWireframe) drawPath(spikePath, color = outline, style = Stroke(strokeW))
        }
        "BUZZ" -> {
            drawArc(
                color = color,
                startAngle = 195f,
                sweepAngle = 150f,
                useCenter = true,
                topLeft = Offset(headCenter.x - headR * 1.02f, headCenter.y - headR * 1.08f),
                size = Size(headR * 2.04f, headR * 0.9f)
            )
        }
    }

    when (hatAccessory) {
        "CAP" -> {
            drawArc(
                color = outline,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = true,
                topLeft = Offset(headCenter.x - headR * 1.1f, headCenter.y - headR * 1.25f),
                size = Size(headR * 2.2f, headR * 1.35f)
            )
            drawLine(
                color = outline,
                start = Offset(headCenter.x - headR * 1.05f, headCenter.y - headR * 0.58f),
                end = Offset(headCenter.x + headR * 1.55f, headCenter.y - headR * 0.52f),
                strokeWidth = 3.5.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
        "BEANIE" -> {
            drawArc(
                color = outline,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = true,
                topLeft = Offset(headCenter.x - headR * 1.12f, headCenter.y - headR * 1.45f),
                size = Size(headR * 2.24f, headR * 1.6f)
            )
        }
        "HEADPHONES" -> {
            drawArc(
                color = outline,
                startAngle = 185f,
                sweepAngle = 170f,
                useCenter = false,
                topLeft = Offset(headCenter.x - headR * 1.18f, headCenter.y - headR * 1.25f),
                size = Size(headR * 2.36f, headR * 2.1f),
                style = Stroke(3.dp.toPx())
            )
            drawRoundRect(
                color = outline,
                topLeft = Offset(headCenter.x - headR * 1.28f, headCenter.y - headR * 0.25f),
                size = Size(headR * 0.34f, headR * 0.65f),
                cornerRadius = CornerRadius(6f, 6f)
            )
            drawRoundRect(
                color = outline,
                topLeft = Offset(headCenter.x + headR * 0.94f, headCenter.y - headR * 0.25f),
                size = Size(headR * 0.34f, headR * 0.65f),
                cornerRadius = CornerRadius(6f, 6f)
            )
        }
    }
}
