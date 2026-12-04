package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.toColorInt
import com.example.ai.PhotoRigData
import com.example.ai.RigFrameData
import com.example.data.VoiceProfileEntity
import kotlinx.coroutines.delay
import java.io.File
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin

private const val MESH_COLS = 26
private const val MESH_ROWS = 42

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

    val cycleMs = (1450f / fluidity).toInt().coerceIn(550, 2600)
    val infiniteTransition = rememberInfiniteTransition(label = "organicFullBodyAvatar")

    val breathPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = (cycleMs * 2.3f).toInt(), easing = LinearEasing),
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
        targetValue = 0.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 135, delayMillis = 3300, easing = FastOutSlowInEasing),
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

    val widthDp = (152f * avatarScale).dp
    val heightDp = (224f * avatarScale).dp

    val rawSpeakEnergy = if (isSpeaking) speechEnergy.coerceIn(0.03f, 1.0f) else 0f
    val smoothGestureEnergy by animateFloatAsState(
        targetValue = when {
            isSpeaking -> (0.28f + rawSpeakEnergy * 0.72f).coerceIn(0f, 1f)
            isListening -> micLevel.coerceIn(0.10f, 0.55f)
            else -> 0.06f
        },
        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
        label = "smoothGesture"
    )
    val smoothMouthOpen by animateFloatAsState(
        targetValue = if (isSpeaking) rawSpeakEnergy else 0f,
        animationSpec = tween(durationMillis = 70, easing = LinearEasing),
        label = "smoothMouth"
    )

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
                mouthEnergy = smoothMouthOpen,
                gestureEnergy = smoothGestureEnergy,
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
                                baseColor.copy(alpha = 0.28f + smoothGestureEnergy * 0.25f),
                                Color.Transparent
                            ),
                            center = Offset(size.width / 2f, size.height * 0.52f),
                            radius = size.width * 0.58f
                        ),
                        radius = size.width * 0.58f,
                        center = Offset(size.width / 2f, size.height * 0.52f)
                    )
                }

                val bodyTiltDeg = if (isSpeaking) sin(gesturePhase) * 2.4f * expressiveness else sin(breathPhase) * 0.7f
                val bobPx = if (isSpeaking) -smoothGestureEnergy * 6f * expressiveness else sin(breathPhase) * 2.5f
                val breatheScaleY = 1f + sin(breathPhase) * 0.014f
                val breatheScaleX = 1f - sin(breathPhase) * 0.007f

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
                activeEnergy = smoothGestureEnergy,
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

private data class DecodedRigFrame(
    val frame: RigFrameData,
    val bitmap: Bitmap
)

@Composable
private fun RealRiggedPhotoAvatar(
    rig: PhotoRigData,
    baseColor: Color,
    applySilhouetteTint: Boolean,
    isSpeaking: Boolean,
    isListening: Boolean,
    isThinking: Boolean,
    mouthEnergy: Float,
    gestureEnergy: Float,
    expressiveness: Float,
    breathPhase: Float,
    gesturePhase: Float,
    blinkValue: Float,
    modifier: Modifier = Modifier
) {
    val decodedFrames = remember(rig) {
        rig.allFrames().mapNotNull { frame ->
            val file = File(frame.cutoutPath)
            if (file.exists()) {
                BitmapFactory.decodeFile(frame.cutoutPath)?.let { bmp ->
                    DecodedRigFrame(frame, bmp)
                }
            } else {
                null
            }
        }
    }

    if (decodedFrames.isEmpty()) return

    // Multi-photo expression/pose orchestration across all uploaded photos (up to 5)
    var cycleStep by remember(decodedFrames.size) { mutableIntStateOf(0) }
    LaunchedEffect(isSpeaking, decodedFrames.size) {
        if (decodedFrames.size > 1 && isSpeaking) {
            while (true) {
                delay(1250L)
                cycleStep++
            }
        } else {
            cycleStep = 0
        }
    }

    val altCount = (decodedFrames.size - 1).coerceAtLeast(1)
    val showAlternate = decodedFrames.size > 1 && isSpeaking && gestureEnergy > 0.45f && (cycleStep % 2 == 1)
    val altSlot = 1 + ((cycleStep / 2) % altCount)

    val crossfadeBlend by animateFloatAsState(
        targetValue = if (showAlternate) 1f else 0f,
        animationSpec = tween(durationMillis = 380, easing = FastOutSlowInEasing),
        label = "multiPhotoCrossfade"
    )

    val baseFrameObj = decodedFrames[0]
    val altFrameObj = decodedFrames.getOrElse(altSlot) { baseFrameObj }

    val meshVertsBuffer = remember { FloatArray((MESH_COLS + 1) * (MESH_ROWS + 1) * 2) }
    val drawPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    }

    Canvas(modifier = modifier) {
        val cw = size.width
        val ch = size.height

        // 1. Studio Ground Shadow + Subtle Cockpit Chroma Rim Aura
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.Black.copy(alpha = 0.62f),
                    Color.Transparent
                ),
                center = Offset(cw * 0.5f, ch * 0.965f),
                radius = cw * 0.44f
            ),
            topLeft = Offset(cw * 0.14f, ch * 0.91f),
            size = Size(cw * 0.72f, ch * 0.11f)
        )

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    baseColor.copy(alpha = 0.24f + gestureEnergy * 0.24f),
                    Color.Transparent
                ),
                center = Offset(cw * 0.5f, ch * 0.48f),
                radius = cw * 0.58f
            ),
            radius = cw * 0.58f,
            center = Offset(cw * 0.5f, ch * 0.48f)
        )

        if (isSpeaking || isListening) {
            val headAuraY = ch * baseFrameObj.frame.noseNormY.coerceIn(0.10f, 0.34f)
            drawCircle(
                color = baseColor.copy(alpha = 0.36f * gestureEnergy),
                radius = cw * (0.23f + gestureEnergy * 0.11f),
                center = Offset(cw * 0.5f, headAuraY),
                style = Stroke(width = 1.6.dp.toPx())
            )
        }

        drawPaint.colorFilter = if (applySilhouetteTint) {
            PorterDuffColorFilter(baseColor.copy(alpha = 0.88f).toArgb(), PorterDuff.Mode.SRC_ATOP)
        } else {
            null
        }

        // 2. Render primary photo with seamless continuous 2D skeletal mesh deformation
        val baseAlpha = if (altFrameObj !== baseFrameObj) (1f - crossfadeBlend) else 1f
        if (baseAlpha > 0.02f) {
            drawDeformedRealPersonFrame(
                decoded = baseFrameObj,
                alpha = baseAlpha,
                isSpeaking = isSpeaking,
                isListening = isListening,
                isThinking = isThinking,
                mouthEnergy = mouthEnergy,
                gestureEnergy = gestureEnergy,
                expressiveness = expressiveness,
                breathPhase = breathPhase,
                gesturePhase = gesturePhase,
                blinkValue = blinkValue,
                verts = meshVertsBuffer,
                paint = drawPaint
            )
        }

        // 3. Smoothly blend alternate photo pose/expression frame if multiple photos were uploaded
        if (altFrameObj !== baseFrameObj && crossfadeBlend > 0.02f) {
            drawDeformedRealPersonFrame(
                decoded = altFrameObj,
                alpha = crossfadeBlend,
                isSpeaking = isSpeaking,
                isListening = isListening,
                isThinking = isThinking,
                mouthEnergy = mouthEnergy,
                gestureEnergy = gestureEnergy,
                expressiveness = expressiveness,
                breathPhase = breathPhase,
                gesturePhase = gesturePhase,
                blinkValue = blinkValue,
                verts = meshVertsBuffer,
                paint = drawPaint
            )
        }
    }
}

private fun DrawScope.drawDeformedRealPersonFrame(
    decoded: DecodedRigFrame,
    alpha: Float,
    isSpeaking: Boolean,
    isListening: Boolean,
    isThinking: Boolean,
    mouthEnergy: Float,
    gestureEnergy: Float,
    expressiveness: Float,
    breathPhase: Float,
    gesturePhase: Float,
    blinkValue: Float,
    verts: FloatArray,
    paint: Paint
) {
    val frame = decoded.frame
    val bmp = decoded.bitmap
    val cw = size.width
    val ch = size.height

    val aspect = frame.width.toFloat() / frame.height.toFloat()
    val boxAspect = (cw / ch).coerceAtLeast(0.1f)
    val drawW: Float
    val drawH: Float
    if (aspect > boxAspect) {
        drawW = cw * 0.94f
        drawH = drawW / aspect
    } else {
        drawH = ch * 0.96f
        drawW = drawH * aspect
    }
    val offsetX = (cw - drawW) * 0.5f
    val offsetY = ch - drawH

    val breathSin = sin(breathPhase)
    val speakAmp = if (isSpeaking) gestureEnergy * expressiveness else 0f
    val swayBaseX = breathSin * drawW * 0.007f +
        (if (isSpeaking) sin(gesturePhase * 0.5f) * drawW * 0.018f * speakAmp else 0f)
    val chestExpand = breathSin * 0.010f

    val headNodRad = when {
        isSpeaking -> (sin(gesturePhase * 1.15f) * 0.048f + (mouthEnergy - 0.3f) * 0.028f) * expressiveness
        isThinking -> 0.075f
        isListening -> -0.025f
        else -> breathSin * 0.012f
    }
    val headDipY = if (isSpeaking) -mouthEnergy * drawH * 0.006f * expressiveness else breathSin * drawH * 0.003f

    // Conversational asymmetric hand/forearm displacement deltas
    val lHandDx = if (isSpeaking) {
        drawW * (0.042f * sin(gesturePhase * 0.95f) - 0.018f) * speakAmp
    } else 0f
    val lHandDy = if (isSpeaking) {
        -drawH * (0.048f + 0.036f * cos(gesturePhase * 1.15f)) * speakAmp
    } else {
        breathSin * drawH * 0.004f
    }

    val rHandDx = when {
        isThinking -> -drawW * 0.045f
        isSpeaking -> drawW * (0.046f * cos(gesturePhase * 0.88f + 0.7f) + 0.018f) * speakAmp
        else -> 0f
    }
    val rHandDy = when {
        isThinking -> -drawH * 0.075f
        isSpeaking -> -drawH * (0.052f + 0.038f * sin(gesturePhase * 1.08f + 0.5f)) * speakAmp
        else -> breathSin * drawH * 0.004f
    }

    val sSpan = hypot(
        frame.rightShoulderNormX - frame.leftShoulderNormX,
        frame.rightShoulderNormY - frame.leftShoulderNormY
    ).coerceAtLeast(0.16f)

    val mouthOpenPx = if (isSpeaking) {
        (mouthEnergy * expressiveness * frame.mouthWidthNorm * drawW * 0.42f).coerceIn(0f, drawH * 0.032f)
    } else 0f
    val lipWidenPx = if (isSpeaking) {
        cos(gesturePhase * 2.8f) * mouthEnergy * frame.mouthWidthNorm * drawW * 0.12f
    } else 0f

    val neckPxX = offsetX + frame.neckPivotNormX * drawW
    val neckPxY = offsetY + frame.neckPivotNormY * drawH
    val hipMidY = (frame.leftHipNormY + frame.rightHipNormY) * 0.5f

    fun deformPoint(u: Float, v: Float): Pair<Float, Float> {
        var px = offsetX + u * drawW
        var py = offsetY + v * drawH

        // 1. Anchored feet, smooth upper-body weight & ribcage breathing
        val upperW = smoothstep(0.95f, 0.45f, v)
        val chestBell = gaussian(v - (frame.leftShoulderNormY + 0.09f), 0.16f)
        px += swayBaseX * upperW + (u - frame.neckPivotNormX) * drawW * chestExpand * chestBell
        py -= chestBell * breathSin * drawH * 0.005f

        // 2. Continuous cervical head nod & tilt (smooth falloff across neck/collar -> zero seams)
        if (frame.hasHeadRig) {
            val headV = smoothstep(frame.neckPivotNormY + 0.05f, frame.noseNormY, v)
            val headH = gaussian(u - frame.neckPivotNormX, sSpan * 0.72f)
            val hw = headV * headH
            if (hw > 0.001f) {
                val relX = px - neckPxX
                val relY = py - neckPxY
                val rotX = relX * cos(headNodRad) - relY * sin(headNodRad)
                val rotY = relX * sin(headNodRad) + relY * cos(headNodRad)
                px += (neckPxX + rotX - px) * hw
                py += (neckPxY + rotY - py) * hw + headDipY * hw
            }
        }

        // 3. Organic lower-lip & chin lip-sync mesh articulation (zero box cutout!)
        if (frame.hasHeadRig && mouthOpenPx > 0.2f) {
            val jawCenterX = frame.mouthNormX
            val jawCenterY = frame.mouthNormY + frame.mouthWidthNorm * 0.28f
            val rx = (frame.mouthWidthNorm * 1.15f).coerceAtLeast(0.03f)
            val ry = (frame.mouthWidthNorm * 1.05f).coerceAtLeast(0.03f)
            if (v >= frame.mouthNormY - frame.mouthWidthNorm * 0.12f) {
                val dxN = (u - jawCenterX) / rx
                val dyN = (v - jawCenterY) / ry
                val jw = exp(-(dxN * dxN + dyN * dyN) * 0.65f)
                py += jw * mouthOpenPx
                px += dxN * jw * lipWidenPx
            }
        }

        // 4. Continuous arm/forearm/hand skinning (arms bend smoothly from real silhouette with zero cut seams)
        if (frame.hasArmRig) {
            // Protect central torso core (chest, shirt center, waist) from arm pulls
            val torsoCoreDist = abs(u - frame.neckPivotNormX) / (sSpan * 0.36f)
            val inTorsoY = smoothstep(frame.leftShoulderNormY - 0.04f, frame.leftShoulderNormY + 0.04f, v) *
                smoothstep(hipMidY + 0.10f, hipMidY - 0.04f, v)
            val armSafetyMask = 1f - (1f - smoothstep(0.65f, 1.35f, torsoCoreDist)) * inTorsoY

            if (armSafetyMask > 0.01f) {
                val dLFore = distToSegment(u, v, frame.leftElbowNormX, frame.leftElbowNormY, frame.leftWristNormX, frame.leftWristNormY)
                val dLUpper = distToSegment(u, v, frame.leftShoulderNormX, frame.leftShoulderNormY, frame.leftElbowNormX, frame.leftElbowNormY)
                val wL = (smoothFalloff(dLFore, sSpan * 0.36f) + smoothFalloff(dLUpper, sSpan * 0.28f) * 0.42f)
                    .coerceAtMost(1f) * armSafetyMask

                val dRFore = distToSegment(u, v, frame.rightElbowNormX, frame.rightElbowNormY, frame.rightWristNormX, frame.rightWristNormY)
                val dRUpper = distToSegment(u, v, frame.rightShoulderNormX, frame.rightShoulderNormY, frame.rightElbowNormX, frame.rightElbowNormY)
                val wR = (smoothFalloff(dRFore, sSpan * 0.36f) + smoothFalloff(dRUpper, sSpan * 0.28f) * 0.42f)
                    .coerceAtMost(1f) * armSafetyMask

                px += lHandDx * wL + rHandDx * wR
                py += lHandDy * wL + rHandDy * wR
            }
        }

        return px to py
    }

    var idx = 0
    for (row in 0..MESH_ROWS) {
        val v = row.toFloat() / MESH_ROWS
        for (col in 0..MESH_COLS) {
            val u = col.toFloat() / MESH_COLS
            val (px, py) = deformPoint(u, v)
            verts[idx++] = px
            verts[idx++] = py
        }
    }

    paint.alpha = (alpha * 255f).toInt().coerceIn(0, 255)
    drawIntoCanvas { canvas ->
        canvas.nativeCanvas.drawBitmapMesh(
            bmp,
            MESH_COLS,
            MESH_ROWS,
            verts,
            0,
            null,
            0,
            paint
        )
    }

    // 5. Subtle feathered oral slit & real skin-tone eyelid blink locked to head deformation
    if (frame.hasHeadRig && alpha > 0.25f) {
        if (mouthOpenPx > 0.6f) {
            val (mx, my) = deformPoint(frame.mouthNormX, frame.mouthNormY + frame.mouthWidthNorm * 0.14f)
            val mw = (frame.mouthWidthNorm * drawW * 0.72f).coerceIn(4f, drawW * 0.22f)
            val mh = (mouthOpenPx * 0.82f).coerceIn(1.5f, mw * 0.55f)
            drawOval(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xD8200B0D).copy(alpha = (0.72f * mouthEnergy * alpha).coerceIn(0f, 0.78f)),
                        Color(0x66341418).copy(alpha = 0.30f * mouthEnergy * alpha),
                        Color.Transparent
                    ),
                    center = Offset(mx, my + mh * 0.15f),
                    radius = mw * 0.55f
                ),
                topLeft = Offset(mx - mw * 0.5f, my - mh * 0.35f),
                size = Size(mw, mh)
            )
        }

        val blinkClose = ((0.70f - blinkValue) / 0.66f).coerceIn(0f, 1f)
        if (blinkClose > 0.05f) {
            val eyeW = (frame.mouthWidthNorm * drawW * 0.42f).coerceIn(3.5f, drawW * 0.09f)
            val eyeH = (eyeW * 0.58f * blinkClose).coerceAtLeast(1.5f)
            val skinCol = Color(frame.eyelidColorArgb).copy(alpha = (0.86f * blinkClose * alpha).coerceIn(0f, 0.92f))
            val lashCol = Color(0xFF1E1412).copy(alpha = (0.48f * blinkClose * alpha).coerceIn(0f, 0.55f))

            val (lx, ly) = deformPoint(frame.leftEyeNormX, frame.leftEyeNormY)
            drawOval(color = skinCol, topLeft = Offset(lx - eyeW * 0.5f, ly - eyeH * 0.55f), size = Size(eyeW, eyeH))
            drawLine(
                color = lashCol,
                start = Offset(lx - eyeW * 0.45f, ly + eyeH * 0.25f),
                end = Offset(lx + eyeW * 0.45f, ly + eyeH * 0.25f),
                strokeWidth = 1.2f,
                cap = StrokeCap.Round
            )

            val (rx, ry) = deformPoint(frame.rightEyeNormX, frame.rightEyeNormY)
            drawOval(color = skinCol, topLeft = Offset(rx - eyeW * 0.5f, ry - eyeH * 0.55f), size = Size(eyeW, eyeH))
            drawLine(
                color = lashCol,
                start = Offset(rx - eyeW * 0.45f, ry + eyeH * 0.25f),
                end = Offset(rx + eyeW * 0.45f, ry + eyeH * 0.25f),
                strokeWidth = 1.2f,
                cap = StrokeCap.Round
            )
        }
    }
}

private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
    val denom = edge1 - edge0
    if (kotlin.math.abs(denom) < 0.0001f) return if (x >= edge1) 1f else 0f
    val t = ((x - edge0) / denom).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

private fun gaussian(d: Float, sigma: Float): Float {
    val n = d / sigma.coerceAtLeast(0.001f)
    return exp(-(n * n) * 0.5f)
}

private fun smoothFalloff(dist: Float, radius: Float): Float {
    if (dist >= radius) return 0f
    val t = 1f - (dist / radius).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

private fun distToSegment(px: Float, py: Float, x1: Float, y1: Float, x2: Float, y2: Float): Float {
    val dx = x2 - x1
    val dy = y2 - y1
    val lenSq = dx * dx + dy * dy
    if (lenSq <= 0.00001f) return hypot(px - x1, py - y1)
    val t = (((px - x1) * dx + (py - y1) * dy) / lenSq).coerceIn(0f, 1f)
    return hypot(px - (x1 + t * dx), py - (y1 + t * dy))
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
