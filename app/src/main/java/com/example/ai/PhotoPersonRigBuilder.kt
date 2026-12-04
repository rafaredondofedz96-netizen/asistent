package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Log
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.pose.Pose
import com.google.mlkit.vision.pose.PoseDetection
import com.google.mlkit.vision.pose.PoseLandmark
import com.google.mlkit.vision.pose.defaults.PoseDetectorOptions
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.SegmentationMask
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

private const val TAG = "PhotoPersonRigBuilder"

data class RigFrameData(
    val cutoutPath: String,
    val width: Int,
    val height: Int,
    val poseCategory: String, // BASE_FULL, GESTURING, EXPRESSIVE_ALT, PORTRAIT_DETAIL
    val fullBodyScore: Int,
    val gestureIntensity: Float,
    val hasHeadRig: Boolean,
    val hasArmRig: Boolean,
    val noseNormX: Float = 0.5f,
    val noseNormY: Float = 0.14f,
    val neckPivotNormX: Float = 0.5f,
    val neckPivotNormY: Float = 0.24f,
    val mouthNormX: Float = 0.5f,
    val mouthNormY: Float = 0.17f,
    val mouthWidthNorm: Float = 0.08f,
    val leftEyeNormX: Float = 0.45f,
    val leftEyeNormY: Float = 0.12f,
    val rightEyeNormX: Float = 0.55f,
    val rightEyeNormY: Float = 0.12f,
    val leftShoulderNormX: Float = 0.34f,
    val leftShoulderNormY: Float = 0.29f,
    val rightShoulderNormX: Float = 0.66f,
    val rightShoulderNormY: Float = 0.29f,
    val leftElbowNormX: Float = 0.28f,
    val leftElbowNormY: Float = 0.43f,
    val rightElbowNormX: Float = 0.72f,
    val rightElbowNormY: Float = 0.43f,
    val leftWristNormX: Float = 0.25f,
    val leftWristNormY: Float = 0.56f,
    val rightWristNormX: Float = 0.75f,
    val rightWristNormY: Float = 0.56f,
    val leftHipNormX: Float = 0.40f,
    val leftHipNormY: Float = 0.56f,
    val rightHipNormX: Float = 0.60f,
    val rightHipNormY: Float = 0.56f,
    val eyelidColorArgb: Int = Color.rgb(198, 152, 128)
) {
    fun toJsonObj(): JSONObject = JSONObject().apply {
        put("cutoutPath", cutoutPath)
        put("width", width)
        put("height", height)
        put("poseCategory", poseCategory)
        put("fullBodyScore", fullBodyScore)
        put("gestureIntensity", gestureIntensity.toDouble())
        put("hasHeadRig", hasHeadRig)
        put("hasArmRig", hasArmRig)
        put("noseNormX", noseNormX.toDouble())
        put("noseNormY", noseNormY.toDouble())
        put("neckPivotNormX", neckPivotNormX.toDouble())
        put("neckPivotNormY", neckPivotNormY.toDouble())
        put("mouthNormX", mouthNormX.toDouble())
        put("mouthNormY", mouthNormY.toDouble())
        put("mouthWidthNorm", mouthWidthNorm.toDouble())
        put("leftEyeNormX", leftEyeNormX.toDouble())
        put("leftEyeNormY", leftEyeNormY.toDouble())
        put("rightEyeNormX", rightEyeNormX.toDouble())
        put("rightEyeNormY", rightEyeNormY.toDouble())
        put("leftShoulderNormX", leftShoulderNormX.toDouble())
        put("leftShoulderNormY", leftShoulderNormY.toDouble())
        put("rightShoulderNormX", rightShoulderNormX.toDouble())
        put("rightShoulderNormY", rightShoulderNormY.toDouble())
        put("leftElbowNormX", leftElbowNormX.toDouble())
        put("leftElbowNormY", leftElbowNormY.toDouble())
        put("rightElbowNormX", rightElbowNormX.toDouble())
        put("rightElbowNormY", rightElbowNormY.toDouble())
        put("leftWristNormX", leftWristNormX.toDouble())
        put("leftWristNormY", leftWristNormY.toDouble())
        put("rightWristNormX", rightWristNormX.toDouble())
        put("rightWristNormY", rightWristNormY.toDouble())
        put("leftHipNormX", leftHipNormX.toDouble())
        put("leftHipNormY", leftHipNormY.toDouble())
        put("rightHipNormX", rightHipNormX.toDouble())
        put("rightHipNormY", rightHipNormY.toDouble())
        put("eyelidColorArgb", eyelidColorArgb)
    }

    companion object {
        fun fromJsonObj(obj: JSONObject): RigFrameData? {
            val path = obj.optString("cutoutPath", "")
            if (path.isBlank()) return null
            return RigFrameData(
                cutoutPath = path,
                width = obj.optInt("width", 1).coerceAtLeast(1),
                height = obj.optInt("height", 1).coerceAtLeast(1),
                poseCategory = obj.optString("poseCategory", "BASE_FULL"),
                fullBodyScore = obj.optInt("fullBodyScore", 0),
                gestureIntensity = obj.optDouble("gestureIntensity", 0.0).toFloat(),
                hasHeadRig = obj.optBoolean("hasHeadRig", false),
                hasArmRig = obj.optBoolean("hasArmRig", false),
                noseNormX = obj.optDouble("noseNormX", 0.5).toFloat(),
                noseNormY = obj.optDouble("noseNormY", 0.14).toFloat(),
                neckPivotNormX = obj.optDouble("neckPivotNormX", 0.5).toFloat(),
                neckPivotNormY = obj.optDouble("neckPivotNormY", 0.24).toFloat(),
                mouthNormX = obj.optDouble("mouthNormX", 0.5).toFloat(),
                mouthNormY = obj.optDouble("mouthNormY", 0.17).toFloat(),
                mouthWidthNorm = obj.optDouble("mouthWidthNorm", 0.08).toFloat(),
                leftEyeNormX = obj.optDouble("leftEyeNormX", 0.45).toFloat(),
                leftEyeNormY = obj.optDouble("leftEyeNormY", 0.12).toFloat(),
                rightEyeNormX = obj.optDouble("rightEyeNormX", 0.55).toFloat(),
                rightEyeNormY = obj.optDouble("rightEyeNormY", 0.12).toFloat(),
                leftShoulderNormX = obj.optDouble("leftShoulderNormX", 0.34).toFloat(),
                leftShoulderNormY = obj.optDouble("leftShoulderNormY", 0.29).toFloat(),
                rightShoulderNormX = obj.optDouble("rightShoulderNormX", 0.66).toFloat(),
                rightShoulderNormY = obj.optDouble("rightShoulderNormY", 0.29).toFloat(),
                leftElbowNormX = obj.optDouble("leftElbowNormX", 0.28).toFloat(),
                leftElbowNormY = obj.optDouble("leftElbowNormY", 0.43).toFloat(),
                rightElbowNormX = obj.optDouble("rightElbowNormX", 0.72).toFloat(),
                rightElbowNormY = obj.optDouble("rightElbowNormY", 0.43).toFloat(),
                leftWristNormX = obj.optDouble("leftWristNormX", 0.25).toFloat(),
                leftWristNormY = obj.optDouble("leftWristNormY", 0.56).toFloat(),
                rightWristNormX = obj.optDouble("rightWristNormX", 0.75).toFloat(),
                rightWristNormY = obj.optDouble("rightWristNormY", 0.56).toFloat(),
                leftHipNormX = obj.optDouble("leftHipNormX", 0.40).toFloat(),
                leftHipNormY = obj.optDouble("leftHipNormY", 0.56).toFloat(),
                rightHipNormX = obj.optDouble("rightHipNormX", 0.60).toFloat(),
                rightHipNormY = obj.optDouble("rightHipNormY", 0.56).toFloat(),
                eyelidColorArgb = obj.optInt("eyelidColorArgb", Color.rgb(198, 152, 128))
            )
        }
    }
}

data class PhotoRigData(
    val fullCutoutPath: String = "",
    val width: Int = 1,
    val height: Int = 1,
    val photosUsedCount: Int = 1,
    val primaryFrame: RigFrameData? = null,
    val alternateFrames: List<RigFrameData> = emptyList(),
    val hasArmRig: Boolean = false,
    val hasHeadRig: Boolean = false
) {
    fun allFrames(): List<RigFrameData> =
        listOfNotNull(primaryFrame) + alternateFrames

    fun toJson(): String {
        val obj = JSONObject()
        obj.put("version", 2)
        obj.put("fullCutoutPath", fullCutoutPath)
        obj.put("width", width)
        obj.put("height", height)
        obj.put("photosUsedCount", photosUsedCount)
        obj.put("hasArmRig", hasArmRig)
        obj.put("hasHeadRig", hasHeadRig)
        primaryFrame?.let { obj.put("primaryFrame", it.toJsonObj()) }
        val altArray = JSONArray()
        alternateFrames.forEach { altArray.put(it.toJsonObj()) }
        obj.put("alternateFrames", altArray)
        return obj.toString()
    }

    companion object {
        fun fromJson(jsonStr: String): PhotoRigData? {
            if (jsonStr.isBlank()) return null
            return try {
                val obj = JSONObject(jsonStr)
                val primary = obj.optJSONObject("primaryFrame")?.let { RigFrameData.fromJsonObj(it) }
                val altList = mutableListOf<RigFrameData>()
                val altArr = obj.optJSONArray("alternateFrames")
                if (altArr != null) {
                    for (i in 0 until altArr.length()) {
                        altArr.optJSONObject(i)?.let { fJson ->
                            RigFrameData.fromJsonObj(fJson)?.let { altList.add(it) }
                        }
                    }
                }
                val fallbackCutout = obj.optString("fullCutoutPath", "")
                val resolvedPrimary = primary ?: if (fallbackCutout.isNotBlank()) {
                    RigFrameData(
                        cutoutPath = fallbackCutout,
                        width = obj.optInt("width", 1).coerceAtLeast(1),
                        height = obj.optInt("height", 1).coerceAtLeast(1),
                        poseCategory = "BASE_FULL",
                        fullBodyScore = 6,
                        gestureIntensity = 0f,
                        hasHeadRig = obj.optBoolean("hasHeadRig", false),
                        hasArmRig = obj.optBoolean("hasArmRig", false),
                        neckPivotNormX = obj.optDouble("neckPivotNormX", 0.5).toFloat(),
                        neckPivotNormY = obj.optDouble("neckPivotNormY", 0.24).toFloat(),
                        mouthNormX = obj.optDouble("mouthNormX", 0.5).toFloat(),
                        mouthNormY = obj.optDouble("mouthNormY", 0.17).toFloat(),
                        mouthWidthNorm = obj.optDouble("mouthWidthNorm", 0.08).toFloat(),
                        leftEyeNormX = obj.optDouble("leftEyeNormX", 0.45).toFloat(),
                        leftEyeNormY = obj.optDouble("leftEyeNormY", 0.12).toFloat(),
                        rightEyeNormX = obj.optDouble("rightEyeNormX", 0.55).toFloat(),
                        rightEyeNormY = obj.optDouble("rightEyeNormY", 0.12).toFloat(),
                        leftShoulderNormX = obj.optDouble("leftShoulderNormX", 0.34).toFloat(),
                        leftShoulderNormY = obj.optDouble("leftShoulderNormY", 0.29).toFloat(),
                        rightShoulderNormX = obj.optDouble("rightShoulderNormX", 0.66).toFloat(),
                        rightShoulderNormY = obj.optDouble("rightShoulderNormY", 0.29).toFloat()
                    )
                } else null

                if (resolvedPrimary == null) return null

                PhotoRigData(
                    fullCutoutPath = resolvedPrimary.cutoutPath,
                    width = resolvedPrimary.width,
                    height = resolvedPrimary.height,
                    photosUsedCount = obj.optInt("photosUsedCount", 1 + altList.size),
                    primaryFrame = resolvedPrimary,
                    alternateFrames = altList,
                    hasArmRig = resolvedPrimary.hasArmRig,
                    hasHeadRig = resolvedPrimary.hasHeadRig
                )
            } catch (e: Exception) {
                Log.w(TAG, "Failed to parse PhotoRigData JSON", e)
                null
            }
        }
    }
}

object PhotoPersonRigBuilder {

    suspend fun buildRigFromPhotos(context: Context, photoUris: List<String>): PhotoRigData? {
        if (photoUris.isEmpty()) return null

        val segmenter = Segmentation.getClient(
            SelfieSegmenterOptions.Builder()
                .setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE)
                .enableRawSizeMask()
                .build()
        )
        val poseDetector = PoseDetection.getClient(
            PoseDetectorOptions.Builder()
                .setDetectorMode(PoseDetectorOptions.SINGLE_IMAGE_MODE)
                .build()
        )

        val processedFrames = mutableListOf<RigFrameData>()
        val batchStamp = System.currentTimeMillis()

        try {
            val targets = photoUris.take(5)
            for ((index, uriStr) in targets.withIndex()) {
                val sourceBmp = loadOrientedBitmap(context, uriStr, 960f) ?: continue
                val pose = try {
                    poseDetector.process(InputImage.fromBitmap(sourceBmp, 0)).awaitTask()
                } catch (e: Exception) {
                    Log.w(TAG, "Pose detection failed on $uriStr", e)
                    null
                }
                val mask: SegmentationMask? = try {
                    segmenter.process(InputImage.fromBitmap(sourceBmp, 0)).awaitTask()
                } catch (e: Exception) {
                    Log.w(TAG, "Segmentation failed on $uriStr", e)
                    null
                }

                val (isolated, cropX, cropY) = if (mask != null) {
                    isolateAndCropPersonPro(sourceBmp, mask)
                } else {
                    Triple(sourceBmp, 0, 0)
                }

                val w = isolated.width.coerceAtLeast(1)
                val h = isolated.height.coerceAtLeast(1)
                val cutoutPath = savePng(context, isolated, "person_rig_${batchStamp}_$index.png")

                val fullBodyScore = scorePoseCompleteness(pose)
                val frame = extractFrameLandmarks(
                    isolated = isolated,
                    pose = pose,
                    cropX = cropX,
                    cropY = cropY,
                    w = w,
                    h = h,
                    cutoutPath = cutoutPath,
                    fullBodyScore = fullBodyScore
                )
                processedFrames.add(frame)
            }

            if (processedFrames.isEmpty()) return null

            // Select the strongest full-body frame (prefer high full-body landmark count + lower gesture intensity as neutral base)
            val baseFrame = processedFrames.maxByOrNull {
                it.fullBodyScore * 10f - it.gestureIntensity * 2f + (if (it.hasArmRig) 12f else 0f)
            } ?: processedFrames.first()

            // Keep alternate compatible frames (full/upper-body photos from the 5 uploads) for real pose/expression crossfading
            val alternateFrames = processedFrames
                .filter { it.cutoutPath != baseFrame.cutoutPath && it.fullBodyScore >= 4 }
                .sortedByDescending { it.gestureIntensity + it.fullBodyScore * 0.25f }
                .take(4)

            val refinedBase = baseFrame.copy(poseCategory = "BASE_FULL")

            return PhotoRigData(
                fullCutoutPath = refinedBase.cutoutPath,
                width = refinedBase.width,
                height = refinedBase.height,
                photosUsedCount = processedFrames.size,
                primaryFrame = refinedBase,
                alternateFrames = alternateFrames,
                hasArmRig = refinedBase.hasArmRig || alternateFrames.any { it.hasArmRig },
                hasHeadRig = refinedBase.hasHeadRig
            )
        } finally {
            segmenter.close()
            poseDetector.close()
        }
    }

    private fun extractFrameLandmarks(
        isolated: Bitmap,
        pose: Pose?,
        cropX: Int,
        cropY: Int,
        w: Int,
        h: Int,
        cutoutPath: String,
        fullBodyScore: Int
    ): RigFrameData {
        fun lm(type: Int): PoseLandmark? {
            val landmark = pose?.getPoseLandmark(type) ?: return null
            return if (landmark.inFrameLikelihood >= 0.30f) landmark else null
        }

        fun lx(landmark: PoseLandmark): Float = (landmark.position.x - cropX).coerceIn(0f, w.toFloat())
        fun ly(landmark: PoseLandmark): Float = (landmark.position.y - cropY).coerceIn(0f, h.toFloat())

        val nose = lm(PoseLandmark.NOSE)
        val lEye = lm(PoseLandmark.LEFT_EYE)
        val rEye = lm(PoseLandmark.RIGHT_EYE)
        val mLeft = lm(PoseLandmark.LEFT_MOUTH)
        val mRight = lm(PoseLandmark.RIGHT_MOUTH)
        val lShoulder = lm(PoseLandmark.LEFT_SHOULDER)
        val rShoulder = lm(PoseLandmark.RIGHT_SHOULDER)
        val lElbow = lm(PoseLandmark.LEFT_ELBOW)
        val rElbow = lm(PoseLandmark.RIGHT_ELBOW)
        val lWrist = lm(PoseLandmark.LEFT_WRIST)
        val rWrist = lm(PoseLandmark.RIGHT_WRIST)
        val lHip = lm(PoseLandmark.LEFT_HIP)
        val rHip = lm(PoseLandmark.RIGHT_HIP)

        val hasHeadRig = nose != null && lShoulder != null && rShoulder != null
        val hasArmRig = lShoulder != null && rShoulder != null &&
            (lElbow != null || rElbow != null) && (lWrist != null || rWrist != null)

        val sMidX = if (lShoulder != null && rShoulder != null) (lx(lShoulder) + lx(rShoulder)) / 2f else w * 0.5f
        val sMidY = if (lShoulder != null && rShoulder != null) (ly(lShoulder) + ly(rShoulder)) / 2f else h * 0.28f
        val sSpan = if (lShoulder != null && rShoulder != null) {
            hypot(lx(lShoulder) - lx(rShoulder), ly(lShoulder) - ly(rShoulder)).coerceAtLeast(w * 0.16f)
        } else {
            w * 0.32f
        }

        val noseX = nose?.let { lx(it) } ?: sMidX
        val noseY = nose?.let { ly(it) } ?: (sMidY - sSpan * 0.48f).coerceAtLeast(h * 0.08f)
        val neckY = ((noseY + sMidY) * 0.56f).coerceIn(h * 0.06f, sMidY)

        val mouthX = if (mLeft != null && mRight != null) (lx(mLeft) + lx(mRight)) / 2f else noseX
        val mouthY = if (mLeft != null && mRight != null) (ly(mLeft) + ly(mRight)) / 2f else (noseY + (neckY - noseY) * 0.34f)
        val mouthW = if (mLeft != null && mRight != null) {
            hypot(lx(mLeft) - lx(mRight), ly(mLeft) - ly(mRight)).coerceIn(sSpan * 0.13f, sSpan * 0.40f)
        } else {
            sSpan * 0.21f
        }

        val eyeLX = lEye?.let { lx(it) } ?: (noseX - mouthW * 0.55f)
        val eyeLY = lEye?.let { ly(it) } ?: (noseY - mouthW * 0.38f)
        val eyeRX = rEye?.let { lx(it) } ?: (noseX + mouthW * 0.55f)
        val eyeRY = rEye?.let { ly(it) } ?: (noseY - mouthW * 0.38f)

        val lsx = lShoulder?.let { lx(it) } ?: (sMidX - sSpan * 0.5f)
        val lsy = lShoulder?.let { ly(it) } ?: sMidY
        val rsx = rShoulder?.let { lx(it) } ?: (sMidX + sSpan * 0.5f)
        val rsy = rShoulder?.let { ly(it) } ?: sMidY

        val lex = lElbow?.let { lx(it) } ?: (lsx - sSpan * 0.14f)
        val ley = lElbow?.let { ly(it) } ?: (lsy + sSpan * 0.62f)
        val rex = rElbow?.let { lx(it) } ?: (rsx + sSpan * 0.14f)
        val rey = rElbow?.let { ly(it) } ?: (rsy + sSpan * 0.62f)

        val lwx = lWrist?.let { lx(it) } ?: (lex - sSpan * 0.05f)
        val lwy = lWrist?.let { ly(it) } ?: (ley + sSpan * 0.58f)
        val rwx = rWrist?.let { lx(it) } ?: (rex + sSpan * 0.05f)
        val rwy = rWrist?.let { ly(it) } ?: (rey + sSpan * 0.58f)

        val lhx = lHip?.let { lx(it) } ?: (sMidX - sSpan * 0.35f)
        val lhy = lHip?.let { ly(it) } ?: (sMidY + sSpan * 1.25f)
        val rhx = rHip?.let { lx(it) } ?: (sMidX + sSpan * 0.35f)
        val rhy = rHip?.let { ly(it) } ?: (sMidY + sSpan * 1.25f)

        // Gesture intensity: how much the arms are raised/open relative to a relaxed down-hanging stance
        val leftLift = ((lsy + sSpan * 1.15f) - lwy) / sSpan
        val rightLift = ((rsy + sSpan * 1.15f) - rwy) / sSpan
        val armSpread = (abs(lwx - lsx) + abs(rwx - rsx)) / sSpan
        val gestureIntensity = ((max(0f, leftLift) + max(0f, rightLift)) * 0.55f + armSpread * 0.25f)
            .coerceIn(0f, 1.5f)

        val poseCategory = when {
            gestureIntensity >= 0.45f -> "GESTURING"
            fullBodyScore <= 4 -> "PORTRAIT_DETAIL"
            else -> "EXPRESSIVE_ALT"
        }

        // Sample true facial skin color right above both eyes for invisible real eyelid blinking
        val eyelidColor = sampleEyelidSkinColor(isolated, eyeLX, eyeLY, eyeRX, eyeRY, mouthW)

        return RigFrameData(
            cutoutPath = cutoutPath,
            width = w,
            height = h,
            poseCategory = poseCategory,
            fullBodyScore = fullBodyScore,
            gestureIntensity = gestureIntensity,
            hasHeadRig = hasHeadRig,
            hasArmRig = hasArmRig,
            noseNormX = noseX / w,
            noseNormY = noseY / h,
            neckPivotNormX = sMidX / w,
            neckPivotNormY = neckY / h,
            mouthNormX = mouthX / w,
            mouthNormY = mouthY / h,
            mouthWidthNorm = mouthW / w,
            leftEyeNormX = eyeLX / w,
            leftEyeNormY = eyeLY / h,
            rightEyeNormX = eyeRX / w,
            rightEyeNormY = eyeRY / h,
            leftShoulderNormX = lsx / w,
            leftShoulderNormY = lsy / h,
            rightShoulderNormX = rsx / w,
            rightShoulderNormY = rsy / h,
            leftElbowNormX = lex / w,
            leftElbowNormY = ley / h,
            rightElbowNormX = rex / w,
            rightElbowNormY = rey / h,
            leftWristNormX = lwx / w,
            leftWristNormY = lwy / h,
            rightWristNormX = rwx / w,
            rightWristNormY = rwy / h,
            leftHipNormX = lhx / w,
            leftHipNormY = lhy / h,
            rightHipNormX = rhx / w,
            rightHipNormY = rhy / h,
            eyelidColorArgb = eyelidColor
        )
    }

    private fun sampleEyelidSkinColor(
        bmp: Bitmap,
        eyeLX: Float,
        eyeLY: Float,
        eyeRX: Float,
        eyeRY: Float,
        mouthW: Float
    ): Int {
        val sampleOffsetY = -(mouthW * 0.26f).coerceIn(3f, 14f)
        val candidates = listOf(
            eyeLX to (eyeLY + sampleOffsetY),
            eyeRX to (eyeRY + sampleOffsetY),
            ((eyeLX + eyeRX) * 0.5f) to ((eyeLY + eyeRY) * 0.5f + sampleOffsetY * 0.5f)
        )
        var rSum = 0
        var gSum = 0
        var bSum = 0
        var count = 0
        for ((fx, fy) in candidates) {
            val px = fx.toInt().coerceIn(0, bmp.width - 1)
            val py = fy.toInt().coerceIn(0, bmp.height - 1)
            val c = bmp.getPixel(px, py)
            if (Color.alpha(c) > 180) {
                rSum += Color.red(c)
                gSum += Color.green(c)
                bSum += Color.blue(c)
                count++
            }
        }
        return if (count > 0) {
            Color.rgb(rSum / count, gSum / count, bSum / count)
        } else {
            Color.rgb(198, 152, 128)
        }
    }

    /**
     * Studio-grade person cutout pipeline:
     * 1. Bilinear upsampling of ML Kit confidence mask to full image resolution.
     * 2. Separable 3x3 Gaussian anti-aliasing on confidence map.
     * 3. Color-guided boundary trimap refinement (reduces wall/clothing halo).
     * 4. Foreground RGB color decontamination on semi-transparent fringe pixels.
     * 5. Tight transparent crop around the isolated person.
     */
    private fun isolateAndCropPersonPro(source: Bitmap, mask: SegmentationMask): Triple<Bitmap, Int, Int> {
        val w = source.width
        val h = source.height
        val mw = mask.width
        val mh = mask.height
        val buffer = mask.buffer
        buffer.rewind()

        val maskFloats = FloatArray(mw * mh)
        for (i in maskFloats.indices) {
            maskFloats[i] = buffer.float
        }

        // 1. Bilinear upsampling to exact (w x h)
        val upConf = FloatArray(w * h)
        val scaleX = mw.toFloat() / w.toFloat()
        val scaleY = mh.toFloat() / h.toFloat()

        for (y in 0 until h) {
            val fy = (y * scaleY - 0.5f).coerceIn(0f, (mh - 1).toFloat())
            val y0 = fy.toInt()
            val y1 = (y0 + 1).coerceAtMost(mh - 1)
            val wy = fy - y0
            val row0 = y0 * mw
            val row1 = y1 * mw
            val outRow = y * w

            for (x in 0 until w) {
                val fx = (x * scaleX - 0.5f).coerceIn(0f, (mw - 1).toFloat())
                val x0 = fx.toInt()
                val x1 = (x0 + 1).coerceAtMost(mw - 1)
                val wx = fx - x0

                val v00 = maskFloats[row0 + x0]
                val v10 = maskFloats[row0 + x1]
                val v01 = maskFloats[row1 + x0]
                val v11 = maskFloats[row1 + x1]
                val top = v00 + (v10 - v00) * wx
                val bot = v01 + (v11 - v01) * wx
                upConf[outRow + x] = top + (bot - top) * wy
            }
        }

        // 2. Smooth 3x3 Gaussian pass to erase stair-steps
        val smoothConf = FloatArray(w * h)
        for (y in 1 until h - 1) {
            val rPrev = (y - 1) * w
            val rCurr = y * w
            val rNext = (y + 1) * w
            for (x in 1 until w - 1) {
                val avg = (
                    upConf[rPrev + x - 1] + upConf[rPrev + x] * 2f + upConf[rPrev + x + 1] +
                        upConf[rCurr + x - 1] * 2f + upConf[rCurr + x] * 4f + upConf[rCurr + x + 1] * 2f +
                        upConf[rNext + x - 1] + upConf[rNext + x] * 2f + upConf[rNext + x + 1]
                    ) / 16f
                smoothConf[rCurr + x] = avg
            }
        }

        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        val outPixels = IntArray(w * h)
        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1

        // 3. Color-guided trimap boundary refinement + foreground RGB spill decontamination
        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                val idx = rowOff + x
                val c = smoothConf[idx]
                val origPx = pixels[idx]
                val r = Color.red(origPx)
                val g = Color.green(origPx)
                val b = Color.blue(origPx)

                if (c < 0.16f) {
                    outPixels[idx] = Color.TRANSPARENT
                } else if (c > 0.84f) {
                    outPixels[idx] = Color.argb(255, r, g, b)
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                } else {
                    // Boundary band: inspect local pure foreground vs pure background colors in 5px radius
                    var fgR = 0; var fgG = 0; var fgB = 0; var fgN = 0
                    var bgR = 0; var bgG = 0; var bgB = 0; var bgN = 0
                    val yStart = max(0, y - 5)
                    val yEnd = min(h - 1, y + 5)
                    val xStart = max(0, x - 5)
                    val xEnd = min(w - 1, x + 5)

                    var ny = yStart
                    while (ny <= yEnd) {
                        val nRow = ny * w
                        var nx = xStart
                        while (nx <= xEnd) {
                            val nc = smoothConf[nRow + nx]
                            if (nc > 0.85f) {
                                val np = pixels[nRow + nx]
                                fgR += Color.red(np); fgG += Color.green(np); fgB += Color.blue(np); fgN++
                            } else if (nc < 0.15f) {
                                val np = pixels[nRow + nx]
                                bgR += Color.red(np); bgG += Color.green(np); bgB += Color.blue(np); bgN++
                            }
                            nx += 2
                        }
                        ny += 2
                    }

                    val refinedConf = if (fgN > 0 && bgN > 0) {
                        val mFgR = fgR / fgN; val mFgG = fgG / fgN; val mFgB = fgB / fgN
                        val mBgR = bgR / bgN; val mBgG = bgG / bgN; val mBgB = bgB / bgN
                        val dFg = sqrt(((r - mFgR) * (r - mFgR) + (g - mFgG) * (g - mFgG) + (b - mFgB) * (b - mFgB)).toFloat())
                        val dBg = sqrt(((r - mBgR) * (r - mBgR) + (g - mBgG) * (g - mBgG) + (b - mBgB) * (b - mBgB)).toFloat())
                        val colorAlpha = (dBg / (dFg + dBg + 1f)).coerceIn(0f, 1f)
                        (c * 0.68f + colorAlpha * 0.32f).coerceIn(0f, 1f)
                    } else {
                        c
                    }

                    // S-curve alpha ramp for crisp, anti-aliased silhouette
                    val t = ((refinedConf - 0.22f) / 0.56f).coerceIn(0f, 1f)
                    val smoothAlpha = (t * t * (3f - 2f * t) * 255f).toInt().coerceIn(0, 255)

                    if (smoothAlpha < 14) {
                        outPixels[idx] = Color.TRANSPARENT
                    } else {
                        // Decontaminate background spill by pulling semi-transparent pixel color slightly toward local foreground
                        val (cleanR, cleanG, cleanB) = if (fgN > 0 && smoothAlpha < 210) {
                            val blend = ((210 - smoothAlpha) / 210f * 0.65f).coerceIn(0f, 0.65f)
                            val mFgR = fgR / fgN; val mFgG = fgG / fgN; val mFgB = fgB / fgN
                            Triple(
                                (r * (1f - blend) + mFgR * blend).toInt().coerceIn(0, 255),
                                (g * (1f - blend) + mFgG * blend).toInt().coerceIn(0, 255),
                                (b * (1f - blend) + mFgB * blend).toInt().coerceIn(0, 255)
                            )
                        } else {
                            Triple(r, g, b)
                        }
                        outPixels[idx] = Color.argb(smoothAlpha, cleanR, cleanG, cleanB)
                        if (smoothAlpha > 36) {
                            if (x < minX) minX = x
                            if (x > maxX) maxX = x
                            if (y < minY) minY = y
                            if (y > maxY) maxY = y
                        }
                    }
                }
            }
        }

        val outBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        outBmp.setPixels(outPixels, 0, w, 0, 0, w, h)

        if (maxX > minX && maxY > minY) {
            val pad = 16
            val cx = (minX - pad).coerceAtLeast(0)
            val cy = (minY - pad).coerceAtLeast(0)
            val cw = (maxX - minX + 1 + pad * 2).coerceAtMost(w - cx)
            val ch = (maxY - minY + 1 + pad * 2).coerceAtMost(h - cy)
            return Triple(Bitmap.createBitmap(outBmp, cx, cy, cw, ch), cx, cy)
        }
        return Triple(outBmp, 0, 0)
    }

    private fun scorePoseCompleteness(pose: Pose?): Int {
        if (pose == null) return 0
        val keys = listOf(
            PoseLandmark.NOSE,
            PoseLandmark.LEFT_SHOULDER,
            PoseLandmark.RIGHT_SHOULDER,
            PoseLandmark.LEFT_ELBOW,
            PoseLandmark.RIGHT_ELBOW,
            PoseLandmark.LEFT_WRIST,
            PoseLandmark.RIGHT_WRIST,
            PoseLandmark.LEFT_HIP,
            PoseLandmark.RIGHT_HIP,
            PoseLandmark.LEFT_KNEE,
            PoseLandmark.RIGHT_KNEE,
            PoseLandmark.LEFT_ANKLE,
            PoseLandmark.RIGHT_ANKLE
        )
        return keys.count { (pose.getPoseLandmark(it)?.inFrameLikelihood ?: 0f) >= 0.35f }
    }

    private fun loadOrientedBitmap(context: Context, uriStr: String, maxDim: Float): Bitmap? {
        return try {
            val uri = Uri.parse(uriStr)
            val orientation = context.contentResolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL

            val raw = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            } ?: return null

            val rotated = when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> rotateBitmap(raw, 90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> rotateBitmap(raw, 180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> rotateBitmap(raw, 270f)
                else -> raw
            }

            val ratio = minOf(maxDim / rotated.width, maxDim / rotated.height, 1f)
            if (ratio < 1f) {
                Bitmap.createScaledBitmap(
                    rotated,
                    (rotated.width * ratio).toInt().coerceAtLeast(1),
                    (rotated.height * ratio).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                rotated
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to load oriented bitmap $uriStr", e)
            null
        }
    }

    private fun rotateBitmap(bmp: Bitmap, deg: Float): Bitmap {
        val m = Matrix().apply { postRotate(deg) }
        return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
    }

    private fun savePng(context: Context, bmp: Bitmap, name: String): String {
        val file = File(context.filesDir, name)
        FileOutputStream(file).use { fos ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
        return file.absolutePath
    }

    private suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { res ->
            if (cont.isActive) cont.resume(res)
        }
        addOnFailureListener { ex ->
            if (cont.isActive) cont.resumeWithException(ex)
        }
    }
}
