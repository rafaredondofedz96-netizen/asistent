package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.io.FileOutputStream

private const val TAG = "FirebaseAvatarMotion"

sealed interface AvatarMotionResult {
    data class Success(
        val idleFramePath: String,
        val talkMidFramePath: String,
        val talkHighFramePath: String,
        val blinkFramePath: String,
        val photosUsedCount: Int
    ) : AvatarMotionResult {
        fun asPipeDelimited(): String = listOf(
            idleFramePath,
            talkMidFramePath,
            talkHighFramePath,
            blinkFramePath
        ).filter { it.isNotBlank() }.joinToString("|")
    }

    data class Error(val message: String) : AvatarMotionResult
}

object FirebaseAvatarMotionEngine {

    private val primaryImageModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-nano-banana-2.1",
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
            }
        )
    }

    private val liteImageModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.1-flash-lite-image",
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
            }
        )
    }

    private val fallbackProImageModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3-pro-image",
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
            }
        )
    }

    suspend fun generateSynchronizedAvatarFrames(
        context: Context,
        photoUris: List<String>,
        characterPromptLock: String,
        voiceStyle: String,
        chromaAccentHex: String,
        onProgress: (status: String, fraction: Float) -> Unit
    ): AvatarMotionResult = withContext(Dispatchers.IO) {
        if (!FirebaseBootstrap.ensureInitialized(context)) {
            return@withContext AvatarMotionResult.Error(
                "No se pudo inicializar Firebase en este dispositivo. Comprueba tu conexión e inténtalo de nuevo."
            )
        }

        val cappedUris = photoUris.take(5)
        if (cappedUris.isEmpty()) {
            return@withContext AvatarMotionResult.Error("Selecciona al menos una foto para generar el avatar.")
        }

        onProgress("Cargando y corrigiendo orientación de ${cappedUris.size} foto(s)...", 0.12f)
        val inputBitmaps = cappedUris.mapNotNull { loadOrientedBitmap(context, it, maxDim = 640) }
        if (inputBitmaps.isEmpty()) {
            return@withContext AvatarMotionResult.Error("No se pudieron leer las fotos seleccionadas.")
        }

        val identityDetails = characterPromptLock.ifBlank {
            "Preserve the exact same real person seen across all reference photos: identical face, eyes, hair, skin tone, build, and clothing"
        }

        return@withContext try {
            // Step 1: Generate master studio base frame using ALL uploaded photos (up to 5)
            onProgress("Sintetizando cuerpo y rostro fiel desde tus ${inputBitmaps.size} foto(s)...", 0.28f)
            val basePrompt = buildString {
                append("Create a photorealistic medium-full studio portrait from head to thighs of the EXACT same person shown in these ${inputBitmaps.size} reference photo(s). ")
                append("$identityDetails. ")
                append("Standing centered facing the camera against a pure solid pitch-black #05070B dark studio backdrop with subtle soft rim light ($chromaAccentHex). ")
                append("Attentive calm listening pose: mouth gently closed in a warm relaxed expression, natural eye contact, relaxed arms. ")
                append("No text, no borders, no split panels, single person only.")
            }

            val idleBitmap = withTimeout(75_000L) {
                runImageModelWithFallback { model ->
                    val resp = model.generateContent(
                        content {
                            inputBitmaps.forEach { bmp -> image(bmp) }
                            text(basePrompt)
                        }
                    )
                    resp.candidates.firstOrNull()
                        ?.content?.parts?.filterIsInstance<ImagePart>()
                        ?.firstOrNull()?.image
                        ?: throw IllegalStateException("El modelo no incluyó imagen en la respuesta.")
                }
            }

            // Recycle input source bitmaps once base master frame is synthesized
            inputBitmaps.forEach { it.recycle() }

            val ts = System.currentTimeMillis()
            val idleFile = File(context.filesDir, "avatar_frame_idle_$ts.jpg")
            saveBitmapJpeg(idleBitmap, idleFile)

            // Step 2: Generate synchronized speaking, gesturing & blinking keyframes locked to idleBitmap
            onProgress("Generando fotogramas de habla, gestos de manos y parpadeo...", 0.58f)

            val (talkMidBmp, talkHighBmp, blinkBmp) = withTimeout(80_000L) {
                coroutineScope {
                    val midJob = async {
                        editAnchorFrame(
                            anchor = idleBitmap,
                            instruction = "Edit ONLY facial expression and arm pose while keeping the EXACT identical person, clothing, framing, camera zoom, lighting, and solid pitch-black #05070B background unchanged. " +
                                "Mouth slightly open naturally speaking mid-syllable, warm engaged eyes, one forearm and hand raised naturally near chest height in a relaxed conversational gesture ($voiceStyle)."
                        )
                    }
                    val highJob = async {
                        editAnchorFrame(
                            anchor = idleBitmap,
                            instruction = "Edit ONLY facial expression and arm gesture while keeping the EXACT identical person, clothing, framing, camera zoom, lighting, and solid pitch-black #05070B background unchanged. " +
                                "Mouth clearly open speaking expressively, slightly raised eyebrows, both hands raised cleanly in an expressive animated talking gesture ($voiceStyle)."
                        )
                    }
                    val blinkJob = async {
                        editAnchorFrame(
                            anchor = idleBitmap,
                            instruction = "Edit ONLY the eyelids and subtle smile while keeping the EXACT identical person, clothing, body position, framing, camera zoom, lighting, and solid pitch-black #05070B background unchanged. " +
                                "Eyelids gently closed in a natural blink, warm relaxed closed-mouth smile."
                        )
                    }
                    Triple(midJob.await(), highJob.await(), blinkJob.await())
                }
            }

            onProgress("Guardando secuencia de movimiento IA...", 0.90f)

            val talkMidPath = talkMidBmp?.let { bmp ->
                val f = File(context.filesDir, "avatar_frame_talkmid_$ts.jpg")
                saveBitmapJpeg(bmp, f)
                bmp.recycle()
                f.absolutePath
            } ?: ""

            val talkHighPath = talkHighBmp?.let { bmp ->
                val f = File(context.filesDir, "avatar_frame_talkhigh_$ts.jpg")
                saveBitmapJpeg(bmp, f)
                bmp.recycle()
                f.absolutePath
            } ?: ""

            val blinkPath = blinkBmp?.let { bmp ->
                val f = File(context.filesDir, "avatar_frame_blink_$ts.jpg")
                saveBitmapJpeg(bmp, f)
                bmp.recycle()
                f.absolutePath
            } ?: ""

            idleBitmap.recycle()

            onProgress("Avatar IA multi-fotograma listo", 1.0f)
            AvatarMotionResult.Success(
                idleFramePath = idleFile.absolutePath,
                talkMidFramePath = talkMidPath.ifBlank { idleFile.absolutePath },
                talkHighFramePath = talkHighPath.ifBlank { talkMidPath.ifBlank { idleFile.absolutePath } },
                blinkFramePath = blinkPath.ifBlank { idleFile.absolutePath },
                photosUsedCount = cappedUris.size
            )
        } catch (e: TimeoutCancellationException) {
            inputBitmaps.forEach { if (!it.isRecycled) it.recycle() }
            AvatarMotionResult.Error("La generación IA tardó demasiado. Comprueba tu conexión e inténtalo de nuevo.")
        } catch (e: QuotaExceededException) {
            inputBitmaps.forEach { if (!it.isRecycled) it.recycle() }
            AvatarMotionResult.Error("Cuota temporal de generación de imágenes alcanzada. Espera unos segundos y reintenta.")
        } catch (e: CancellationException) {
            inputBitmaps.forEach { if (!it.isRecycled) it.recycle() }
            throw e
        } catch (e: Exception) {
            inputBitmaps.forEach { if (!it.isRecycled) it.recycle() }
            Log.e(TAG, "Firebase AI image motion synthesis failed", e)
            val raw = e.localizedMessage.orEmpty()
            val friendly = when {
                "billing" in raw.lowercase() || "blaze" in raw.lowercase() ->
                    "La generación de imágenes en Firebase AI Logic requiere tener activo el plan Blaze en tu proyecto Firebase ($raw)."
                "app check" in raw.lowercase() || "403" in raw ->
                    "Error de verificación App Check / permisos (403): $raw"
                else -> raw.ifBlank { "No se pudo generar el avatar con IA." }
            }
            AvatarMotionResult.Error(friendly)
        }
    }

    private suspend fun editAnchorFrame(anchor: Bitmap, instruction: String): Bitmap? {
        return try {
            runImageModelWithFallback { model ->
                val resp = model.generateContent(
                    content {
                        image(anchor)
                        text(instruction)
                    }
                )
                resp.candidates.firstOrNull()
                    ?.content?.parts?.filterIsInstance<ImagePart>()
                    ?.firstOrNull()?.image
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Optional motion keyframe skipped due to error: ${e.message}")
            null
        }
    }

    private suspend fun <T> runImageModelWithFallback(block: suspend (GenerativeModel) -> T): T {
        val candidates = listOf(primaryImageModel, liteImageModel, fallbackProImageModel)
        var lastError: Exception? = null
        for ((idx, model) in candidates.withIndex()) {
            try {
                return block(model)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                val msgLower = e.message.orEmpty().lowercase()
                if ("app check" in msgLower || "403" in msgLower || "billing" in msgLower) {
                    throw e
                }
                val canFallback = idx < candidates.lastIndex && (
                    e is RequestTimeoutException ||
                        e is QuotaExceededException ||
                        e is ServerException ||
                        e is IllegalStateException
                    )
                if (!canFallback) throw e
                Log.w(TAG, "Image model attempt #$idx failed transiently (${e.message}); trying fallback model", e)
            }
        }
        throw lastError ?: IllegalStateException("No se pudo generar imagen con ningún modelo.")
    }

    private fun saveBitmapJpeg(bitmap: Bitmap, dest: File) {
        FileOutputStream(dest).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
        }
    }

    private fun openStreamForSource(context: Context, source: String) =
        if (source.startsWith("/")) {
            File(source).takeIf { it.exists() }?.inputStream()
        } else {
            context.contentResolver.openInputStream(Uri.parse(source))
        }

    private fun loadOrientedBitmap(context: Context, source: String, maxDim: Int): Bitmap? {
        return try {
            var rotationDeg = 0f
            openStreamForSource(context, source)?.use { exifStream ->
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

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            openStreamForSource(context, source)?.use { s ->
                BitmapFactory.decodeStream(s, null, bounds)
            }
            var sampleSize = 1
            while (bounds.outWidth / sampleSize > maxDim * 2 || bounds.outHeight / sampleSize > maxDim * 2) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val raw = openStreamForSource(context, source)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return null

            val oriented = if (rotationDeg != 0f) {
                val matrix = Matrix().apply { postRotate(rotationDeg) }
                Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true).also {
                    if (it !== raw) raw.recycle()
                }
            } else {
                raw
            }

            val ratio = minOf(maxDim.toFloat() / oriented.width, maxDim.toFloat() / oriented.height, 1f)
            if (ratio < 1f) {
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
        } catch (e: Exception) {
            Log.w(TAG, "Unable to decode photo $source", e)
            null
        }
    }
}
