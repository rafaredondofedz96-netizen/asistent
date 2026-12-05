package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Base64
import android.util.Log
import com.example.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

private const val TAG = "VeoVideoAvatarEngine"
private const val GEMINI_API_BASE = "https://generativelanguage.googleapis.com/v1beta"
private const val POLL_INTERVAL_MS = 6_000L
private const val MAX_POLL_WAIT_MS = 240_000L

sealed interface VeoVideoResult {
    data class Success(
        val talkingVideoPath: String,
        val idleVideoPath: String,
        val modelUsed: String,
        val photosReferencedCount: Int
    ) : VeoVideoResult

    data class MissingApiKey(val message: String) : VeoVideoResult
    data class Error(val message: String) : VeoVideoResult
}

data class EncodedReferencePhoto(
    val base64Jpeg: String,
    val mimeType: String = "image/jpeg"
)

object VeoVideoAvatarEngine {

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(90, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val defaultCandidateModels = listOf(
        "veo-3.1-generate-001",
        "veo-3.1-generate-preview",
        "veo-3.1-fast-generate-001",
        "veo-3.1-fast-generate-preview",
        "veo-3.0-generate-001",
        "veo-3.0-fast-generate-001"
    )

    fun isApiKeyConfigured(): Boolean {
        val key = BuildConfig.VEO_VIDEO_API_KEY.trim()
        return key.isNotBlank() &&
            !key.equals("YOUR_VEO_VIDEO_API_KEY", ignoreCase = true) &&
            !key.equals("YOUR_API_KEY", ignoreCase = true)
    }

    suspend fun generateAvatarVideos(
        context: Context,
        photoUris: List<String>,
        characterPromptLock: String,
        voiceStyle: String,
        chromaAccentHex: String,
        onProgress: (status: String, fraction: Float) -> Unit
    ): VeoVideoResult = withContext(Dispatchers.IO) {
        val apiKey = BuildConfig.VEO_VIDEO_API_KEY.trim()
        if (!isApiKeyConfigured()) {
            return@withContext VeoVideoResult.MissingApiKey(
                "Falta configurar VEO_VIDEO_API_KEY en el panel Secrets de AI Studio para generar vídeo IA real con Veo 3.1."
            )
        }

        val cappedUris = photoUris.take(5)
        if (cappedUris.isEmpty()) {
            return@withContext VeoVideoResult.Error("Selecciona al menos una foto de la persona.")
        }

        onProgress("Preparando tus ${cappedUris.size} foto(s) de referencia en HD...", 0.08f)
        val encodedAll = cappedUris.mapNotNull { encodePhotoToJpeg(context, it, maxDim = 1024) }
        if (encodedAll.isEmpty()) {
            return@withContext VeoVideoResult.Error("No se pudieron leer las fotos seleccionadas.")
        }

        // Veo 3.1 referenceImages accepts up to 3 asset references:
        // Pick diverse photos across the uploaded set (first, middle, last) when >3 photos are supplied.
        val referenceSet = selectDiverseReferencePhotos(encodedAll, maxCount = 3)

        onProgress("Conectando con el motor de vídeo Veo...", 0.14f)
        val modelsToTry = discoverVeoModels(apiKey)

        val safeCharacterLock = characterPromptLock.ifBlank {
            "the exact same person from the reference images, matching facial structure, hairstyle, skin tone, body proportions, and outfit"
        }

        val talkingPrompt = buildString {
            append("Photorealistic vertical 9:16 studio video, medium-full shot from head to thighs of ")
            append(safeCharacterLock)
            append(". Standing centered against a solid pitch-black #05070B obsidian studio background with subtle cool cyan rim lighting (")
            append(chromaAccentHex)
            append("). The person looks directly into the camera and speaks naturally and expressively: ")
            append("natural synchronized lip and jaw articulation while talking, expressive hand and forearm gestures, ")
            append("warm eye contact, natural eye blinks, and subtle head nods matching a ")
            append(voiceStyle.ifBlank { "warm conversational" })
            append(" speaking tone. Locked static camera, crisp cinematic sharpness, zero text, zero watermarks.")
        }

        val idlePrompt = buildString {
            append("Photorealistic vertical 9:16 studio video, medium-full shot from head to thighs of ")
            append(safeCharacterLock)
            append(". Standing centered against a solid pitch-black #05070B obsidian studio background with subtle cool cyan rim lighting (")
            append(chromaAccentHex)
            append("). Calm attentive listening pose: mouth gently closed in a friendly relaxed expression, ")
            append("subtle chest breathing motion, natural eye blinks, slight attentive head tilt, relaxed arms. ")
            append("Seamless calm loop, locked static camera, crisp cinematic clarity, zero text, zero watermarks.")
        }

        val timestamp = System.currentTimeMillis()
        val talkFile = File(context.filesDir, "avatar_talk_$timestamp.mp4")
        val idleFile = File(context.filesDir, "avatar_idle_$timestamp.mp4")

        return@withContext try {
            coroutineScope {
                var talkProgress = 0.16f
                var idleProgress = 0.16f

                val talkJob = async {
                    generateSingleClipWithFailover(
                        apiKey = apiKey,
                        modelsToTry = modelsToTry,
                        referencePhotos = referenceSet,
                        prompt = talkingPrompt,
                        outputFile = talkFile,
                        label = "gesticulación",
                        onClipProgress = { status, p ->
                            talkProgress = p
                            onProgress(status, ((talkProgress + idleProgress) * 0.5f).coerceIn(0.15f, 0.96f))
                        }
                    )
                }

                val idleJob = async {
                    try {
                        generateSingleClipWithFailover(
                            apiKey = apiKey,
                            modelsToTry = modelsToTry,
                            referencePhotos = referenceSet,
                            prompt = idlePrompt,
                            outputFile = idleFile,
                            label = "escucha",
                            onClipProgress = { _, p ->
                                idleProgress = p
                                val combined = ((talkProgress + idleProgress) * 0.5f).coerceIn(0.15f, 0.96f)
                                onProgress("Renderizando vídeo IA real (habla + escucha)...", combined)
                            }
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, "Secondary idle video failed cleanly; keeping primary talking clip", e)
                        null
                    }
                }

                val talkResult = talkJob.await()
                val idleModel = idleJob.await()

                if (talkFile.exists() && talkFile.length() > 8_192L) {
                    val savedIdlePath = if (idleModel != null && idleFile.exists() && idleFile.length() > 8_192L) {
                        idleFile.absolutePath
                    } else {
                        ""
                    }
                    onProgress("Vídeo IA listo en HD", 1.0f)
                    VeoVideoResult.Success(
                        talkingVideoPath = talkFile.absolutePath,
                        idleVideoPath = savedIdlePath,
                        modelUsed = talkResult,
                        photosReferencedCount = encodedAll.size
                    )
                } else {
                    VeoVideoResult.Error("Veo no devolvió un archivo MP4 válido.")
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: VeoAuthException) {
            VeoVideoResult.MissingApiKey(e.message ?: "API Key de Veo inválida o sin permisos.")
        } catch (e: Exception) {
            Log.e(TAG, "Veo video generation error", e)
            VeoVideoResult.Error(e.message ?: "Error al generar el vídeo IA con Veo.")
        }
    }

    private class VeoAuthException(message: String) : Exception(message)
    private class VeoModelRejectException(message: String) : Exception(message)

    private suspend fun generateSingleClipWithFailover(
        apiKey: String,
        modelsToTry: List<String>,
        referencePhotos: List<EncodedReferencePhoto>,
        prompt: String,
        outputFile: File,
        label: String,
        onClipProgress: (String, Float) -> Unit
    ): String {
        var lastError: Exception? = null

        for (model in modelsToTry) {
            currentCoroutineContext().ensureActive()
            val supportsMultiRef = !model.contains("fast") && referencePhotos.size > 1
            val payloadVariants = buildList {
                if (referencePhotos.isNotEmpty()) {
                    if (supportsMultiRef || model.contains("3.1")) {
                        add(buildReferenceImagesPayload(prompt, referencePhotos, includeResolution = true))
                    }
                    add(buildImageToVideoPayload(prompt, referencePhotos.first(), includeExtraParams = true))
                    add(buildImageToVideoPayload(prompt, referencePhotos.first(), includeExtraParams = false))
                }
            }

            for (payload in payloadVariants) {
                currentCoroutineContext().ensureActive()
                try {
                    onClipProgress("Enviando petición de vídeo ($label) a $model...", 0.22f)
                    val opName = submitLongRunningOperation(apiKey, model, payload)
                    onClipProgress("Veo generando vídeo real de $label...", 0.30f)
                    val responseJson = pollOperationUntilDone(apiKey, opName, label, onClipProgress)
                    onClipProgress("Descargando MP4 HD ($label)...", 0.90f)
                    extractAndDownloadVideo(apiKey, responseJson, outputFile)
                    return model
                } catch (e: VeoAuthException) {
                    throw e
                } catch (e: VeoModelRejectException) {
                    Log.w(TAG, "Variant rejected for $model: ${e.message}")
                    lastError = e
                    continue
                }
            }
        }

        throw lastError ?: IllegalStateException("Ningún modelo Veo disponible pudo completar el vídeo ($label).")
    }

    private fun discoverVeoModels(apiKey: String): List<String> {
        val discovered = mutableListOf<String>()
        try {
            val req = Request.Builder()
                .url("$GEMINI_API_BASE/models?pageSize=100")
                .addHeader("x-goog-api-key", apiKey)
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty()
                    val json = JSONObject(body)
                    val arr = json.optJSONArray("models") ?: JSONArray()
                    for (i in 0 until arr.length()) {
                        val item = arr.optJSONObject(i) ?: continue
                        val fullName = item.optString("name", "")
                        val shortName = fullName.removePrefix("models/")
                        val methods = item.optJSONArray("supportedGenerationMethods")?.toString().orEmpty()
                        if (shortName.startsWith("veo-") && methods.contains("predictLongRunning")) {
                            discovered.add(shortName)
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Model discovery skipped, using default Veo list", e)
        }

        val rankedDiscovered = discovered.sortedWith(
            compareByDescending<String> { it.contains("3.1") }
                .thenByDescending { !it.contains("fast") }
                .thenByDescending { !it.contains("preview") }
        )
        return (rankedDiscovered + defaultCandidateModels).distinct()
    }

    private fun buildReferenceImagesPayload(
        prompt: String,
        referencePhotos: List<EncodedReferencePhoto>,
        includeResolution: Boolean
    ): JSONObject {
        val refsArr = JSONArray()
        referencePhotos.take(3).forEach { ref ->
            refsArr.put(
                JSONObject().apply {
                    put("referenceType", "asset")
                    put(
                        "image",
                        JSONObject().apply {
                            put("bytesBase64Encoded", ref.base64Jpeg)
                            put("mimeType", ref.mimeType)
                        }
                    )
                }
            )
        }
        val instanceObj = JSONObject().apply {
            put("prompt", prompt)
            put("referenceImages", refsArr)
        }
        val paramsObj = JSONObject().apply {
            put("aspectRatio", "9:16")
            put("durationSeconds", 8)
            if (includeResolution) {
                put("resolution", "720p")
                put("personGeneration", "allow_adult")
            }
        }
        return JSONObject().apply {
            put("instances", JSONArray().put(instanceObj))
            put("parameters", paramsObj)
        }
    }

    private fun buildImageToVideoPayload(
        prompt: String,
        primaryPhoto: EncodedReferencePhoto,
        includeExtraParams: Boolean
    ): JSONObject {
        val instanceObj = JSONObject().apply {
            put("prompt", prompt)
            put(
                "image",
                JSONObject().apply {
                    put("bytesBase64Encoded", primaryPhoto.base64Jpeg)
                    put("mimeType", primaryPhoto.mimeType)
                }
            )
        }
        val paramsObj = JSONObject().apply {
            put("aspectRatio", "9:16")
            put("durationSeconds", 8)
            if (includeExtraParams) {
                put("personGeneration", "allow_adult")
            }
        }
        return JSONObject().apply {
            put("instances", JSONArray().put(instanceObj))
            put("parameters", paramsObj)
        }
    }

    private fun submitLongRunningOperation(
        apiKey: String,
        model: String,
        payload: JSONObject
    ): String {
        val url = "$GEMINI_API_BASE/models/$model:predictLongRunning"
        val reqBody = payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val req = Request.Builder()
            .url(url)
            .addHeader("x-goog-api-key", apiKey)
            .post(reqBody)
            .build()

        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val errMsg = parseApiErrorMessage(raw, resp.code)
                when (resp.code) {
                    401, 403 -> throw VeoAuthException(
                        "Acceso denegado a Veo ($errMsg). Verifica VEO_VIDEO_API_KEY y facturación activa en Google AI Studio."
                    )
                    400, 404 -> throw VeoModelRejectException("Modelo $model ($resp.code): $errMsg")
                    429 -> throw VeoModelRejectException("Cuota temporal agotada en $model ($errMsg)")
                    else -> throw IllegalStateException("Error Veo (${resp.code}): $errMsg")
                }
            }
            val json = JSONObject(raw)
            val opName = json.optString("name", "")
            if (opName.isBlank()) {
                throw IllegalStateException("Veo no devolvió un ID de operación válido.")
            }
            return opName
        }
    }

    private suspend fun pollOperationUntilDone(
        apiKey: String,
        operationName: String,
        label: String,
        onProgress: (String, Float) -> Unit
    ): JSONObject {
        val cleanPath = operationName.trimStart('/')
        val pollUrl = if (cleanPath.startsWith("http")) cleanPath else "$GEMINI_API_BASE/$cleanPath"
        val startedAt = System.currentTimeMillis()

        while (true) {
            currentCoroutineContext().ensureActive()
            val elapsedMs = System.currentTimeMillis() - startedAt
            if (elapsedMs > MAX_POLL_WAIT_MS) {
                throw IllegalStateException("Tiempo de espera agotado generando el vídeo Veo ($label).")
            }

            val req = Request.Builder()
                .url(pollUrl)
                .addHeader("x-goog-api-key", apiKey)
                .get()
                .build()

            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val errMsg = parseApiErrorMessage(raw, resp.code)
                    if (resp.code == 401 || resp.code == 403) {
                        throw VeoAuthException(errMsg)
                    }
                    throw IllegalStateException("Error consultando progreso de Veo (${resp.code}): $errMsg")
                }

                val json = JSONObject(raw)
                val errObj = json.optJSONObject("error")
                if (errObj != null) {
                    val errMsg = errObj.optString("message", "Error en generación de vídeo Veo")
                    throw IllegalStateException(errMsg)
                }

                if (json.optBoolean("done", false)) {
                    return json.optJSONObject("response") ?: json
                }
            }

            val progress = (0.30f + (elapsedMs.toFloat() / 120_000f) * 0.56f).coerceIn(0.30f, 0.86f)
            val secs = (elapsedMs / 1000L).toInt()
            onProgress("Veo generando vídeo IA real ($label · ${secs}s)...", progress)
            delay(POLL_INTERVAL_MS)
        }
    }

    private fun extractAndDownloadVideo(
        apiKey: String,
        responseJson: JSONObject,
        outputFile: File
    ) {
        // Handle all documented Gemini API Veo response wrapper shapes:
        // 1) response.generateVideoResponse.generatedSamples[0].video
        // 2) response.generatedVideos[0].video
        // 3) response.videos[0]
        val genVidResp = responseJson.optJSONObject("generateVideoResponse")
        val sampleVideoObj = genVidResp?.optJSONArray("generatedSamples")
            ?.optJSONObject(0)
            ?.optJSONObject("video")
        val generatedVideoObj = responseJson.optJSONArray("generatedVideos")
            ?.optJSONObject(0)
            ?.optJSONObject("video")
        val legacyVideoObj = responseJson.optJSONArray("videos")?.optJSONObject(0)

        val videoObj = sampleVideoObj ?: generatedVideoObj ?: legacyVideoObj

        val filteredReasons = genVidResp?.optJSONArray("raiMediaFilteredReasons")
        if (videoObj == null && filteredReasons != null && filteredReasons.length() > 0) {
            throw IllegalStateException("Veo bloqueó la generación por filtro de seguridad: ${filteredReasons.optString(0)}")
        }

        val inlineBase64 = videoObj?.optString("bytesBase64Encoded", "").orEmpty()
        if (inlineBase64.isNotBlank()) {
            val decoded = Base64.decode(inlineBase64, Base64.DEFAULT)
            FileOutputStream(outputFile).use { it.write(decoded) }
            return
        }

        val videoUri = videoObj?.optString("uri", "").orEmpty()
        if (videoUri.isBlank()) {
            throw IllegalStateException("La respuesta de Veo no incluyó URI de descarga de vídeo.")
        }

        val reqBuilder = Request.Builder().url(videoUri).get()
        if (videoUri.contains("googleapis.com", ignoreCase = true)) {
            reqBuilder.addHeader("x-goog-api-key", apiKey)
        }

        httpClient.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("Error descargando MP4 de Veo (${resp.code}).")
            }
            val body = resp.body ?: throw IllegalStateException("Cuerpo vacío al descargar MP4 de Veo.")
            FileOutputStream(outputFile).use { out ->
                body.byteStream().copyTo(out)
            }
        }
    }

    private fun parseApiErrorMessage(raw: String, httpCode: Int): String {
        return try {
            val obj = JSONObject(raw)
            obj.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
                ?: "HTTP $httpCode"
        } catch (_: Exception) {
            raw.take(180).ifBlank { "HTTP $httpCode" }
        }
    }

    private fun selectDiverseReferencePhotos(
        all: List<EncodedReferencePhoto>,
        maxCount: Int
    ): List<EncodedReferencePhoto> {
        if (all.size <= maxCount) return all
        return listOf(all.first(), all[all.size / 2], all.last())
    }

    private fun encodePhotoToJpeg(
        context: Context,
        uriStr: String,
        maxDim: Int
    ): EncodedReferencePhoto? {
        return try {
            val uri = Uri.parse(uriStr)
            var rotationDeg = 0f
            context.contentResolver.openInputStream(uri)?.use { exifStream ->
                val exif = ExifInterface(exifStream)
                rotationDeg = when (
                    exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
                ) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            }

            val rawBmp = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            } ?: return null

            val oriented = if (rotationDeg != 0f) {
                val matrix = Matrix().apply { postRotate(rotationDeg) }
                Bitmap.createBitmap(rawBmp, 0, 0, rawBmp.width, rawBmp.height, matrix, true).also {
                    if (it !== rawBmp) rawBmp.recycle()
                }
            } else {
                rawBmp
            }

            val ratio = minOf(maxDim.toFloat() / oriented.width, maxDim.toFloat() / oriented.height, 1f)
            val scaled = if (ratio < 1f) {
                Bitmap.createScaledBitmap(
                    oriented,
                    (oriented.width * ratio).toInt().coerceAtLeast(1),
                    (oriented.height * ratio).toInt().coerceAtLeast(1),
                    true
                ).also {
                    if (it !== oriented) oriented.recycle()
                }
            } else {
                oriented
            }

            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 90, out)
            if (scaled !== rawBmp) scaled.recycle() else rawBmp.recycle()
            EncodedReferencePhoto(
                base64Jpeg = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP),
                mimeType = "image/jpeg"
            )
        } catch (e: Exception) {
            Log.w(TAG, "Failed to encode reference photo $uriStr", e)
            null
        }
    }
}
