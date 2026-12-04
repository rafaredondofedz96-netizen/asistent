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
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

private const val TAG = "PhotoPersonRigBuilder"

data class PhotoRigData(
    val fullCutoutPath: String = "",
    val torsoLegsPath: String = "",
    val headPath: String = "",
    val jawPath: String = "",
    val leftArmPath: String = "",
    val rightArmPath: String = "",
    val width: Int = 1,
    val height: Int = 1,
    val headRectNorm: FloatArray = floatArrayOf(0f, 0f, 1f, 0.3f), // left, top, right, bottom
    val neckPivotNormX: Float = 0.5f,
    val neckPivotNormY: Float = 0.25f,
    val jawRectNorm: FloatArray = floatArrayOf(0.4f, 0.16f, 0.6f, 0.24f),
    val mouthNormX: Float = 0.5f,
    val mouthNormY: Float = 0.17f,
    val mouthWidthNorm: Float = 0.1f,
    val leftEyeNormX: Float = 0.45f,
    val leftEyeNormY: Float = 0.12f,
    val rightEyeNormX: Float = 0.55f,
    val rightEyeNormY: Float = 0.12f,
    val leftArmRectNorm: FloatArray = floatArrayOf(),
    val leftShoulderNormX: Float = 0.35f,
    val leftShoulderNormY: Float = 0.28f,
    val rightArmRectNorm: FloatArray = floatArrayOf(),
    val rightShoulderNormX: Float = 0.65f,
    val rightShoulderNormY: Float = 0.28f,
    val hasArmRig: Boolean = false,
    val hasHeadRig: Boolean = false
) {
    fun toJson(): String {
        val obj = JSONObject()
        obj.put("fullCutoutPath", fullCutoutPath)
        obj.put("torsoLegsPath", torsoLegsPath)
        obj.put("headPath", headPath)
        obj.put("jawPath", jawPath)
        obj.put("leftArmPath", leftArmPath)
        obj.put("rightArmPath", rightArmPath)
        obj.put("width", width)
        obj.put("height", height)
        obj.put("headL", headRectNorm.getOrElse(0) { 0f }.toDouble())
        obj.put("headT", headRectNorm.getOrElse(1) { 0f }.toDouble())
        obj.put("headR", headRectNorm.getOrElse(2) { 1f }.toDouble())
        obj.put("headB", headRectNorm.getOrElse(3) { 0.3f }.toDouble())
        obj.put("neckPivotNormX", neckPivotNormX.toDouble())
        obj.put("neckPivotNormY", neckPivotNormY.toDouble())
        obj.put("jawL", jawRectNorm.getOrElse(0) { 0.4f }.toDouble())
        obj.put("jawT", jawRectNorm.getOrElse(1) { 0.16f }.toDouble())
        obj.put("jawR", jawRectNorm.getOrElse(2) { 0.6f }.toDouble())
        obj.put("jawB", jawRectNorm.getOrElse(3) { 0.24f }.toDouble())
        obj.put("mouthNormX", mouthNormX.toDouble())
        obj.put("mouthNormY", mouthNormY.toDouble())
        obj.put("mouthWidthNorm", mouthWidthNorm.toDouble())
        obj.put("leftEyeNormX", leftEyeNormX.toDouble())
        obj.put("leftEyeNormY", leftEyeNormY.toDouble())
        obj.put("rightEyeNormX", rightEyeNormX.toDouble())
        obj.put("rightEyeNormY", rightEyeNormY.toDouble())
        if (leftArmRectNorm.size == 4) {
            obj.put("lArmL", leftArmRectNorm[0].toDouble())
            obj.put("lArmT", leftArmRectNorm[1].toDouble())
            obj.put("lArmR", leftArmRectNorm[2].toDouble())
            obj.put("lArmB", leftArmRectNorm[3].toDouble())
        }
        obj.put("leftShoulderNormX", leftShoulderNormX.toDouble())
        obj.put("leftShoulderNormY", leftShoulderNormY.toDouble())
        if (rightArmRectNorm.size == 4) {
            obj.put("rArmL", rightArmRectNorm[0].toDouble())
            obj.put("rArmT", rightArmRectNorm[1].toDouble())
            obj.put("rArmR", rightArmRectNorm[2].toDouble())
            obj.put("rArmB", rightArmRectNorm[3].toDouble())
        }
        obj.put("rightShoulderNormX", rightShoulderNormX.toDouble())
        obj.put("rightShoulderNormY", rightShoulderNormY.toDouble())
        obj.put("hasArmRig", hasArmRig)
        obj.put("hasHeadRig", hasHeadRig)
        return obj.toString()
    }

    companion object {
        fun fromJson(jsonStr: String): PhotoRigData? {
            if (jsonStr.isBlank()) return null
            return try {
                val obj = JSONObject(jsonStr)
                val hasLeftArm = obj.has("lArmL")
                val hasRightArm = obj.has("rArmL")
                PhotoRigData(
                    fullCutoutPath = obj.optString("fullCutoutPath", ""),
                    torsoLegsPath = obj.optString("torsoLegsPath", ""),
                    headPath = obj.optString("headPath", ""),
                    jawPath = obj.optString("jawPath", ""),
                    leftArmPath = obj.optString("leftArmPath", ""),
                    rightArmPath = obj.optString("rightArmPath", ""),
                    width = obj.optInt("width", 1).coerceAtLeast(1),
                    height = obj.optInt("height", 1).coerceAtLeast(1),
                    headRectNorm = floatArrayOf(
                        obj.optDouble("headL", 0.0).toFloat(),
                        obj.optDouble("headT", 0.0).toFloat(),
                        obj.optDouble("headR", 1.0).toFloat(),
                        obj.optDouble("headB", 0.3).toFloat()
                    ),
                    neckPivotNormX = obj.optDouble("neckPivotNormX", 0.5).toFloat(),
                    neckPivotNormY = obj.optDouble("neckPivotNormY", 0.25).toFloat(),
                    jawRectNorm = floatArrayOf(
                        obj.optDouble("jawL", 0.4).toFloat(),
                        obj.optDouble("jawT", 0.16).toFloat(),
                        obj.optDouble("jawR", 0.6).toFloat(),
                        obj.optDouble("jawB", 0.24).toFloat()
                    ),
                    mouthNormX = obj.optDouble("mouthNormX", 0.5).toFloat(),
                    mouthNormY = obj.optDouble("mouthNormY", 0.17).toFloat(),
                    mouthWidthNorm = obj.optDouble("mouthWidthNorm", 0.1).toFloat(),
                    leftEyeNormX = obj.optDouble("leftEyeNormX", 0.45).toFloat(),
                    leftEyeNormY = obj.optDouble("leftEyeNormY", 0.12).toFloat(),
                    rightEyeNormX = obj.optDouble("rightEyeNormX", 0.55).toFloat(),
                    rightEyeNormY = obj.optDouble("rightEyeNormY", 0.12).toFloat(),
                    leftArmRectNorm = if (hasLeftArm) floatArrayOf(
                        obj.optDouble("lArmL").toFloat(),
                        obj.optDouble("lArmT").toFloat(),
                        obj.optDouble("lArmR").toFloat(),
                        obj.optDouble("lArmB").toFloat()
                    ) else floatArrayOf(),
                    leftShoulderNormX = obj.optDouble("leftShoulderNormX", 0.35).toFloat(),
                    leftShoulderNormY = obj.optDouble("leftShoulderNormY", 0.28).toFloat(),
                    rightArmRectNorm = if (hasRightArm) floatArrayOf(
                        obj.optDouble("rArmL").toFloat(),
                        obj.optDouble("rArmT").toFloat(),
                        obj.optDouble("rArmR").toFloat(),
                        obj.optDouble("rArmB").toFloat()
                    ) else floatArrayOf(),
                    rightShoulderNormX = obj.optDouble("rightShoulderNormX", 0.65).toFloat(),
                    rightShoulderNormY = obj.optDouble("rightShoulderNormY", 0.28).toFloat(),
                    hasArmRig = obj.optBoolean("hasArmRig", false),
                    hasHeadRig = obj.optBoolean("hasHeadRig", false)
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
                .build()
        )
        val poseDetector = PoseDetection.getClient(
            PoseDetectorOptions.Builder()
                .setDetectorMode(PoseDetectorOptions.SINGLE_IMAGE_MODE)
                .build()
        )

        var bestBitmap: Bitmap? = null
        var bestPose: Pose? = null
        var bestScore = -1

        try {
            for (uriStr in photoUris.take(4)) {
                val bmp = loadOrientedBitmap(context, uriStr, 768f) ?: continue
                val pose = try {
                    poseDetector.process(InputImage.fromBitmap(bmp, 0)).awaitTask()
                } catch (e: Exception) {
                    Log.w(TAG, "Pose detection failed on $uriStr", e)
                    null
                }
                val score = scorePoseCompleteness(pose)
                if (bestBitmap == null || score > bestScore) {
                    bestBitmap = bmp
                    bestPose = pose
                    bestScore = score
                }
            }

            val sourceBmp = bestBitmap ?: return null
            val mask: SegmentationMask? = try {
                segmenter.process(InputImage.fromBitmap(sourceBmp, 0)).awaitTask()
            } catch (e: Exception) {
                Log.w(TAG, "Segmentation failed", e)
                null
            }

            // 1. Apply ML Kit pixel mask to isolate the exact person from the photo background
            val (isolated, cropX, cropY) = if (mask != null) {
                isolateAndCropPerson(sourceBmp, mask)
            } else {
                Triple(sourceBmp, 0, 0)
            }

            val w = isolated.width.coerceAtLeast(1)
            val h = isolated.height.coerceAtLeast(1)
            val stamp = System.currentTimeMillis()
            val fullCutoutPath = savePng(context, isolated, "person_full_$stamp.png")

            // Map pose landmarks into cropped isolated bitmap coordinates
            val pose = bestPose
            fun lm(type: Int): PoseLandmark? {
                val landmark = pose?.getPoseLandmark(type) ?: return null
                return if (landmark.inFrameLikelihood >= 0.35f) landmark else null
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

            val hasHeadRig = nose != null && lShoulder != null && rShoulder != null
            val hasArmRig = lShoulder != null && rShoulder != null &&
                lElbow != null && rElbow != null && lWrist != null && rWrist != null

            if (!hasHeadRig) {
                return PhotoRigData(
                    fullCutoutPath = fullCutoutPath,
                    width = w,
                    height = h,
                    hasHeadRig = false,
                    hasArmRig = false
                )
            }

            // Compute head & neck landmarks
            val shoulderMidX = (lx(lShoulder!!) + lx(rShoulder!!)) / 2f
            val shoulderMidY = (ly(lShoulder) + ly(rShoulder)) / 2f
            val shoulderSpan = absDist(lx(lShoulder), ly(lShoulder), lx(rShoulder), ly(rShoulder)).coerceAtLeast(w * 0.18f)

            val noseX = lx(nose!!)
            val noseY = ly(nose)
            val neckY = ((noseY + shoulderMidY) * 0.54f).coerceIn(h * 0.08f, shoulderMidY)

            val mouthX = if (mLeft != null && mRight != null) (lx(mLeft) + lx(mRight)) / 2f else noseX
            val mouthY = if (mLeft != null && mRight != null) (ly(mLeft) + ly(mRight)) / 2f else (noseY + (neckY - noseY) * 0.35f)
            val mouthW = if (mLeft != null && mRight != null) {
                absDist(lx(mLeft), ly(mLeft), lx(mRight), ly(mRight)).coerceIn(shoulderSpan * 0.15f, shoulderSpan * 0.45f)
            } else {
                shoulderSpan * 0.24f
            }

            val eyeLX = lEye?.let { lx(it) } ?: (noseX - mouthW * 0.5f)
            val eyeLY = lEye?.let { ly(it) } ?: (noseY - mouthW * 0.35f)
            val eyeRX = rEye?.let { lx(it) } ?: (noseX + mouthW * 0.5f)
            val eyeRY = rEye?.let { ly(it) } ?: (noseY - mouthW * 0.35f)

            // 2. Slice Head (with full hair) & Lower Jaw patch for live talking animation
            val headL = (noseX - shoulderSpan * 0.55f).toInt().coerceIn(0, w - 2)
            val headR = (noseX + shoulderSpan * 0.55f).toInt().coerceIn(headL + 2, w)
            val headT = 0
            val headB = (neckY + shoulderSpan * 0.10f).toInt().coerceIn(2, h)

            val headBmp = Bitmap.createBitmap(isolated, headL, headT, headR - headL, headB - headT)
            val headPath = savePng(context, headBmp, "person_head_$stamp.png")

            // Jaw patch right below mouth center for real lip-syncing
            val jawL = (mouthX - mouthW * 0.85f).toInt().coerceIn(0, w - 2)
            val jawR = (mouthX + mouthW * 0.85f).toInt().coerceIn(jawL + 2, w)
            val jawT = mouthY.toInt().coerceIn(0, h - 2)
            val jawB = (mouthY + mouthW * 1.1f).toInt().coerceIn(jawT + 2, headB)
            val jawBmp = Bitmap.createBitmap(isolated, jawL, jawT, jawR - jawL, jawB - jawT)
            val jawPath = savePng(context, jawBmp, "person_jaw_$stamp.png")

            // 3. Create Torso/Legs layer (clearing head above neckY and optionally clearing arms if full rig)
            val bodyPixels = IntArray(w * h)
            isolated.getPixels(bodyPixels, 0, w, 0, 0, w, h)

            // Softly erase head pixels above neck line from body layer so head moves cleanly
            val clearHeadEndY = (neckY - 2f).toInt().coerceIn(0, h)
            for (y in 0 until clearHeadEndY) {
                for (x in headL until headR) {
                    val idx = y * w + x
                    bodyPixels[idx] = Color.TRANSPARENT
                }
            }

            var leftArmPath = ""
            var rightArmPath = ""
            var lArmRect = floatArrayOf()
            var rArmRect = floatArrayOf()

            if (hasArmRig) {
                val armRadius = (shoulderSpan * 0.25f).coerceIn(14f, w * 0.16f)
                val handRadius = armRadius * 1.25f

                val lsx = lx(lShoulder); val lsy = ly(lShoulder)
                val lex = lx(lElbow!!); val ley = ly(lElbow)
                val lwx = lx(lWrist!!); val lwy = ly(lWrist)

                val rsx = lx(rShoulder); val rsy = ly(rShoulder)
                val rex = lx(rElbow!!); val rey = ly(rElbow)
                val rwx = lx(rWrist!!); val rwy = ly(rWrist)

                val (lArmBmp, lBounds) = extractArmLayer(
                    isolated, lsx, lsy, lex, ley, lwx, lwy, armRadius, handRadius
                )
                val (rArmBmp, rBounds) = extractArmLayer(
                    isolated, rsx, rsy, rex, rey, rwx, rwy, armRadius, handRadius
                )

                leftArmPath = savePng(context, lArmBmp, "person_larm_$stamp.png")
                rightArmPath = savePng(context, rArmBmp, "person_rarm_$stamp.png")
                lArmRect = floatArrayOf(
                    lBounds[0].toFloat() / w,
                    lBounds[1].toFloat() / h,
                    lBounds[2].toFloat() / w,
                    lBounds[3].toFloat() / h
                )
                rArmRect = floatArrayOf(
                    rBounds[0].toFloat() / w,
                    rBounds[1].toFloat() / h,
                    rBounds[2].toFloat() / w,
                    rBounds[3].toFloat() / h
                )

                // Clear forearm/hand & outer upper-arm from bodyPixels so arms can pivot freely without double exposure
                eraseArmFromBody(bodyPixels, w, h, lsx, lsy, lex, ley, lwx, lwy, armRadius * 0.92f, handRadius * 0.95f)
                eraseArmFromBody(bodyPixels, w, h, rsx, rsy, rex, rey, rwx, rwy, armRadius * 0.92f, handRadius * 0.95f)
            }

            val torsoLegsBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            torsoLegsBmp.setPixels(bodyPixels, 0, w, 0, 0, w, h)
            val torsoLegsPath = savePng(context, torsoLegsBmp, "person_body_$stamp.png")

            return PhotoRigData(
                fullCutoutPath = fullCutoutPath,
                torsoLegsPath = torsoLegsPath,
                headPath = headPath,
                jawPath = jawPath,
                leftArmPath = leftArmPath,
                rightArmPath = rightArmPath,
                width = w,
                height = h,
                headRectNorm = floatArrayOf(headL.toFloat() / w, headT.toFloat() / h, headR.toFloat() / w, headB.toFloat() / h),
                neckPivotNormX = shoulderMidX / w,
                neckPivotNormY = neckY / h,
                jawRectNorm = floatArrayOf(jawL.toFloat() / w, jawT.toFloat() / h, jawR.toFloat() / w, jawB.toFloat() / h),
                mouthNormX = mouthX / w,
                mouthNormY = mouthY / h,
                mouthWidthNorm = mouthW / w,
                leftEyeNormX = eyeLX / w,
                leftEyeNormY = eyeLY / h,
                rightEyeNormX = eyeRX / w,
                rightEyeNormY = eyeRY / h,
                leftArmRectNorm = lArmRect,
                leftShoulderNormX = lx(lShoulder) / w,
                leftShoulderNormY = ly(lShoulder) / h,
                rightArmRectNorm = rArmRect,
                rightShoulderNormX = lx(rShoulder) / w,
                rightShoulderNormY = ly(rShoulder) / h,
                hasArmRig = hasArmRig,
                hasHeadRig = true
            )
        } finally {
            segmenter.close()
            poseDetector.close()
        }
    }

    private fun extractArmLayer(
        isolated: Bitmap,
        sx: Float, sy: Float,
        ex: Float, ey: Float,
        wx: Float, wy: Float,
        armRadius: Float,
        handRadius: Float
    ): Pair<Bitmap, IntArray> {
        val w = isolated.width
        val h = isolated.height
        val pad = handRadius.toInt() + 6
        val minX = (minOf(sx, ex, wx).toInt() - pad).coerceIn(0, w - 2)
        val maxX = (maxOf(sx, ex, wx).toInt() + pad).coerceIn(minX + 2, w)
        val minY = (minOf(sy, ey, wy).toInt() - pad).coerceIn(0, h - 2)
        val maxY = (maxOf(sy, ey, wy).toInt() + pad).coerceIn(minY + 2, h)

        val cw = maxX - minX
        val ch = maxY - minY
        val pixels = IntArray(cw * ch)
        isolated.getPixels(pixels, 0, cw, minX, minY, cw, ch)

        for (py in 0 until ch) {
            val y = (py + minY).toFloat()
            for (px in 0 until cw) {
                val x = (px + minX).toFloat()
                val dUpper = distToSegment(x, y, sx, sy, ex, ey)
                val dLower = distToSegment(x, y, ex, ey, wx, wy)
                val dHand = hypot(x - wx, y - wy)
                val inside = dUpper <= armRadius || dLower <= armRadius * 0.9f || dHand <= handRadius
                if (!inside) {
                    pixels[py * cw + px] = Color.TRANSPARENT
                }
            }
        }
        val armBmp = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888)
        armBmp.setPixels(pixels, 0, cw, 0, 0, cw, ch)
        return armBmp to intArrayOf(minX, minY, maxX, maxY)
    }

    private fun eraseArmFromBody(
        bodyPixels: IntArray,
        w: Int, h: Int,
        sx: Float, sy: Float,
        ex: Float, ey: Float,
        wx: Float, wy: Float,
        armRadius: Float,
        handRadius: Float
    ) {
        // Start slightly down the upper arm so shoulder stays seamlessly filled
        val startX = sx + (ex - sx) * 0.25f
        val startY = sy + (ey - sy) * 0.25f
        val pad = handRadius.toInt() + 4
        val minX = (minOf(startX, ex, wx).toInt() - pad).coerceIn(0, w - 1)
        val maxX = (maxOf(startX, ex, wx).toInt() + pad).coerceIn(0, w - 1)
        val minY = (minOf(startY, ey, wy).toInt() - pad).coerceIn(0, h - 1)
        val maxY = (maxOf(startY, ey, wy).toInt() + pad).coerceIn(0, h - 1)

        for (y in minY..maxY) {
            for (x in minX..maxX) {
                val dUpper = distToSegment(x.toFloat(), y.toFloat(), startX, startY, ex, ey)
                val dLower = distToSegment(x.toFloat(), y.toFloat(), ex, ey, wx, wy)
                val dHand = hypot(x - wx, y - wy)
                if (dUpper <= armRadius || dLower <= armRadius * 0.9f || dHand <= handRadius) {
                    bodyPixels[y * w + x] = Color.TRANSPARENT
                }
            }
        }
    }

    private fun isolateAndCropPerson(source: Bitmap, mask: SegmentationMask): Triple<Bitmap, Int, Int> {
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

        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1

        for (y in 0 until h) {
            val my = (y * mh / h).coerceIn(0, mh - 1)
            for (x in 0 until w) {
                val mx = (x * mw / w).coerceIn(0, mw - 1)
                val conf = maskFloats[my * mw + mx]
                val alpha = when {
                    conf < 0.30f -> 0
                    conf > 0.72f -> 255
                    else -> ((conf - 0.30f) / 0.42f * 255f).toInt().coerceIn(0, 255)
                }
                val idx = y * w + x
                val px = pixels[idx]
                pixels[idx] = Color.argb(alpha, Color.red(px), Color.green(px), Color.blue(px))
                if (alpha > 30) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }

        val outBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        outBmp.setPixels(pixels, 0, w, 0, 0, w, h)

        if (maxX > minX && maxY > minY) {
            val pad = 10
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
            PoseLandmark.LEFT_ANKLE,
            PoseLandmark.RIGHT_ANKLE
        )
        return keys.count { (pose.getPoseLandmark(it)?.inFrameLikelihood ?: 0f) >= 0.4f }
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

    private fun distToSegment(px: Float, py: Float, x1: Float, y1: Float, x2: Float, y2: Float): Float {
        val dx = x2 - x1
        val dy = y2 - y1
        val lenSq = dx * dx + dy * dy
        if (lenSq <= 0.0001f) return hypot(px - x1, py - y1)
        val t = (((px - x1) * dx + (py - y1) * dy) / lenSq).coerceIn(0f, 1f)
        val projX = x1 + t * dx
        val projY = y1 + t * dy
        return hypot(px - projX, py - projY)
    }

    private fun absDist(x1: Float, y1: Float, x2: Float, y2: Float): Float = hypot(x2 - x1, y2 - y1)

    private suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { res ->
            if (cont.isActive) cont.resume(res)
        }
        addOnFailureListener { ex ->
            if (cont.isActive) cont.resumeWithException(ex)
        }
    }
}
