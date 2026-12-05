package com.example.audio

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.sqrt

private const val TAG = "CarVoiceEngine"

enum class CarCommandAction {
    RADIO_PLAY,
    MEDIA_NEXT,
    MEDIA_PREV,
    VOLUME_UP,
    VOLUME_DOWN,
    MUTE_AUDIO,
    UNMUTE_AUDIO,
    NAVIGATE_HOME,
    NAVIGATE_TO,
    OPEN_APP,
    CALL_EMERGENCY,
    CLIMATE_TOGGLE,
    CAR_STATUS,
    SWITCH_PROFILE,
    ADJUST_AVATAR,
    TOGGLE_ANC,
    REMEMBER_FACT,
    UNKNOWN
}

data class OfflineCommandResult(
    val action: CarCommandAction,
    val responseText: String,
    val matched: Boolean,
    val argument: String = ""
)

class CarVoiceEngine(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var speechRecognizer: SpeechRecognizer? = null
    private var recordingJob: Job? = null
    private var directCaptureJob: Job? = null
    private val directCaptureStopRequested = AtomicBoolean(false)

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _isDirectAudioMode = MutableStateFlow(false)
    val isDirectAudioMode: StateFlow<Boolean> = _isDirectAudioMode.asStateFlow()

    private val _micLevel = MutableStateFlow(0f)
    val micLevel: StateFlow<Float> = _micLevel.asStateFlow()

    private val _isRecordingSample = MutableStateFlow(false)
    val isRecordingSample: StateFlow<Boolean> = _isRecordingSample.asStateFlow()

    private val _hardwareAncAvailable = MutableStateFlow(
        NoiseSuppressor.isAvailable() || AcousticEchoCanceler.isAvailable()
    )
    val hardwareAncAvailable: StateFlow<Boolean> = _hardwareAncAvailable.asStateFlow()

    fun processOfflineCommand(query: String): OfflineCommandResult {
        val lower = query.lowercase().trim()
        return when {
            lower.startsWith("cambia al perfil ") || lower.startsWith("carga el perfil ") ||
                lower.startsWith("carga perfil ") || lower.startsWith("activar perfil ") -> {
                val target = lower
                    .removePrefix("cambia al perfil ")
                    .removePrefix("carga el perfil ")
                    .removePrefix("carga perfil ")
                    .removePrefix("activar perfil ")
                    .trim()
                OfflineCommandResult(CarCommandAction.SWITCH_PROFILE, "", true, target)
            }

            lower.startsWith("recuerda que ") || lower.startsWith("apunta que ") ||
                lower.startsWith("guarda que ") -> {
                val fact = query.substringAfter("que ", "").trim()
                OfflineCommandResult(CarCommandAction.REMEMBER_FACT, "", true, fact)
            }

            lower.contains("más expresiv") || lower.contains("mas expresiv") ->
                OfflineCommandResult(CarCommandAction.ADJUST_AVATAR, "Aumentando expresividad del avatar.", true, "MORE_EXPRESSIVE")
            lower.contains("menos expresiv") || lower.contains("menos movimiento") ->
                OfflineCommandResult(CarCommandAction.ADJUST_AVATAR, "Reduciendo movimiento del avatar.", true, "LESS_EXPRESSIVE")
            lower.contains("avatar más grande") || lower.contains("avatar mas grande") ->
                OfflineCommandResult(CarCommandAction.ADJUST_AVATAR, "Ampliando miniatura del avatar.", true, "LARGER")
            lower.contains("avatar más pequeño") || lower.contains("avatar mas pequeño") || lower.contains("avatar más chico") ->
                OfflineCommandResult(CarCommandAction.ADJUST_AVATAR, "Reduciendo miniatura del avatar.", true, "SMALLER")
            lower.contains("solo silueta") || lower.contains("modo silueta") ->
                OfflineCommandResult(CarCommandAction.ADJUST_AVATAR, "Cambiando avatar a silueta croma pura.", true, "MODE_SILHOUETTE")
            lower.contains("modo foto") || lower.contains("mostrar foto") ->
                OfflineCommandResult(CarCommandAction.ADJUST_AVATAR, "Activando modo retrato croma.", true, "MODE_PHOTO")
            lower.contains("color verde") ->
                OfflineCommandResult(CarCommandAction.ADJUST_AVATAR, "Color croma cambiado a verde.", true, "COLOR_#10E88A")
            lower.contains("color cian") || lower.contains("color azul") ->
                OfflineCommandResult(CarCommandAction.ADJUST_AVATAR, "Color croma cambiado a cian.", true, "COLOR_#00F0D4")
            lower.contains("color oro") || lower.contains("color amarillo") || lower.contains("color ambar") ->
                OfflineCommandResult(CarCommandAction.ADJUST_AVATAR, "Color croma cambiado a ámbar.", true, "COLOR_#FFB020")
            lower.contains("color magenta") || lower.contains("color rosa") || lower.contains("color rojo") ->
                OfflineCommandResult(CarCommandAction.ADJUST_AVATAR, "Color croma cambiado a magenta.", true, "COLOR_#FF4D6D")

            lower.contains("activa cancelación") || lower.contains("activa cancelacion") || lower.contains("activa el filtro") ->
                OfflineCommandResult(CarCommandAction.TOGGLE_ANC, "Cancelación de ruido de cabina activada.", true, "ON")
            lower.contains("desactiva cancelación") || lower.contains("desactiva cancelacion") || lower.contains("quita el filtro") ->
                OfflineCommandResult(CarCommandAction.TOGGLE_ANC, "Cancelación de ruido desactivada.", true, "OFF")

            lower.contains("siguiente canción") || lower.contains("siguiente cancion") || lower.contains("pasa canción") || lower == "siguiente" ->
                OfflineCommandResult(CarCommandAction.MEDIA_NEXT, "Saltando a la siguiente pista.", true)
            lower.contains("anterior canción") || lower.contains("anterior cancion") || lower.contains("canción anterior") ->
                OfflineCommandResult(CarCommandAction.MEDIA_PREV, "Volviendo a la pista anterior.", true)
            lower.contains("pon la radio") || lower.contains("reproduce música") || lower.contains("pon música") ||
                lower.contains("pon musica") || lower.contains("pausa la música") || lower.contains("pausa") ->
                OfflineCommandResult(CarCommandAction.RADIO_PLAY, "Alternando reproducción de audio en la radio TS10.", true)

            lower.contains("sube el volumen") || lower.contains("subir volumen") || lower.contains("más volumen") || lower.contains("mas volumen") ->
                OfflineCommandResult(CarCommandAction.VOLUME_UP, "", true)
            lower.contains("baja el volumen") || lower.contains("bajar volumen") || lower.contains("menos volumen") ->
                OfflineCommandResult(CarCommandAction.VOLUME_DOWN, "", true)
            lower.contains("quita el silencio") || lower.contains("activa el sonido") || lower.contains("desilenciar") ->
                OfflineCommandResult(CarCommandAction.UNMUTE_AUDIO, "", true)
            lower.contains("silencia") || lower.contains("silencio") || lower.contains("mute") ->
                OfflineCommandResult(CarCommandAction.MUTE_AUDIO, "", true)

            lower.contains("navega a casa") || lower.contains("llévame a casa") || lower.contains("llevame a casa") || lower.contains("ir a casa") ->
                OfflineCommandResult(CarCommandAction.NAVIGATE_HOME, "", true, "Casa")
            lower.startsWith("navega a ") || lower.startsWith("llévame a ") || lower.startsWith("llevame a ") || lower.startsWith("como llegar a ") -> {
                val dest = lower
                    .removePrefix("navega a ")
                    .removePrefix("llévame a ")
                    .removePrefix("llevame a ")
                    .removePrefix("como llegar a ")
                    .trim()
                OfflineCommandResult(CarCommandAction.NAVIGATE_TO, "", true, dest)
            }

            lower.startsWith("abre ") || lower.startsWith("abrir ") || lower.startsWith("inicia ") -> {
                val appName = lower
                    .removePrefix("abre ")
                    .removePrefix("abrir ")
                    .removePrefix("inicia ")
                    .trim()
                OfflineCommandResult(CarCommandAction.OPEN_APP, "", true, appName)
            }

            lower.contains("llama") || lower.contains("teléfono") || lower.contains("telefono") || lower.contains("emergencia") ->
                OfflineCommandResult(CarCommandAction.CALL_EMERGENCY, "", true, lower)

            lower.contains("clima") || lower.contains("aire acondicionado") ->
                OfflineCommandResult(CarCommandAction.CLIMATE_TOGGLE, "Climatizador ajustado a modo automático confortable.", true)
            lower.contains("estado del coche") || lower.contains("diagnóstico") || lower.contains("diagnostico") ->
                OfflineCommandResult(CarCommandAction.CAR_STATUS, "Sistema TS10 estable: audio calibrado, memoria local cifrada y cancelación activa.", true)

            else -> OfflineCommandResult(CarCommandAction.UNKNOWN, "", false)
        }
    }

    private fun hasRecordPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun startVoiceCapture(
        preferOffline: Boolean,
        preferDirectMic: Boolean,
        noiseGateEnabled: Boolean,
        onStatusUpdate: (String) -> Unit,
        onTextResult: (String) -> Unit,
        onAudioCaptured: (ByteArray) -> Unit,
        onError: (String) -> Unit
    ) {
        if (!hasRecordPermission()) {
            onError("Falta permiso de micrófono para capturar voz.")
            return
        }

        stopVoiceCapture(cancelDirectCapture = true)

        val systemSttAvailable = SpeechRecognizer.isRecognitionAvailable(context)
        if (preferDirectMic || !systemSttAvailable) {
            val reason = if (preferDirectMic) {
                "Micrófono directo TS10 activo (habla y pulsa para enviar)..."
            } else {
                "Sin servicio Google STT: usando micrófono directo de cabina..."
            }
            onStatusUpdate(reason)
            startDirectCabinCapture(
                noiseGateEnabled = noiseGateEnabled,
                onAudioCaptured = onAudioCaptured,
                onError = onError
            )
            return
        }

        startSystemSpeechRecognizer(
            preferOffline = preferOffline,
            noiseGateEnabled = noiseGateEnabled,
            onStatusUpdate = onStatusUpdate,
            onTextResult = onTextResult,
            onFallbackToDirectMic = {
                onStatusUpdate("Cambiando a captura directa de micrófono TS10...")
                startDirectCabinCapture(
                    noiseGateEnabled = noiseGateEnabled,
                    onAudioCaptured = onAudioCaptured,
                    onError = onError
                )
            },
            onError = onError
        )
    }

    private fun startSystemSpeechRecognizer(
        preferOffline: Boolean,
        noiseGateEnabled: Boolean,
        onStatusUpdate: (String) -> Unit,
        onTextResult: (String) -> Unit,
        onFallbackToDirectMic: () -> Unit,
        onError: (String) -> Unit
    ) {
        _isDirectAudioMode.value = false
        val recognizer = try {
            SpeechRecognizer.createSpeechRecognizer(context)
        } catch (e: Exception) {
            Log.w(TAG, "createSpeechRecognizer failed; falling back to direct mic", e)
            onFallbackToDirectMic()
            return
        }
        speechRecognizer = recognizer

        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                _isListening.value = true
                onStatusUpdate("Escuchando tu voz...")
            }

            override fun onBeginningOfSpeech() {}

            override fun onRmsChanged(rmsdB: Float) {
                val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                _micLevel.value = if (noiseGateEnabled && normalized < 0.14f) 0f else normalized
            }

            override fun onBufferReceived(buffer: ByteArray?) {}

            override fun onEndOfSpeech() {
                _isListening.value = false
                _micLevel.value = 0f
            }

            override fun onError(error: Int) {
                _isListening.value = false
                _micLevel.value = 0f
                destroySpeechRecognizerOnly()

                // On TS10 head units & custom Android ROMs, client/service/language/network errors
                // often mean Google's speech service isn't active—switch transparently to AudioRecord.
                val shouldFallbackToAudioRecord = error == SpeechRecognizer.ERROR_CLIENT ||
                    error == SpeechRecognizer.ERROR_AUDIO ||
                    error == SpeechRecognizer.ERROR_SERVER ||
                    error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ||
                    error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                    error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ||
                    error == SpeechRecognizer.ERROR_NETWORK ||
                    error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT ||
                    (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS && hasRecordPermission())

                if (shouldFallbackToAudioRecord) {
                    Log.w(TAG, "SpeechRecognizer error=$error; engaging AudioRecord WAV fallback")
                    onFallbackToDirectMic()
                    return
                }

                val msg = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH -> "No te escuché claro. Habla un poco más cerca del micrófono."
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Sin voz detectada."
                    else -> "Error de micrófono ($error)."
                }
                onError(msg)
            }

            override fun onResults(results: Bundle?) {
                _isListening.value = false
                _micLevel.value = 0f
                val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!spoken.isNullOrBlank()) {
                    onTextResult(spoken)
                } else {
                    onError("No se captó texto.")
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!partial.isNullOrBlank()) {
                    onStatusUpdate("Oyendo: \"$partial\"")
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-ES")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "es-ES")
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            if (preferOffline) {
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            }
        }
        try {
            recognizer.startListening(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start SpeechRecognizer; falling back to direct mic", e)
            destroySpeechRecognizerOnly()
            onFallbackToDirectMic()
        }
    }

    @SuppressLint("MissingPermission")
    private fun startDirectCabinCapture(
        noiseGateEnabled: Boolean,
        onAudioCaptured: (ByteArray) -> Unit,
        onError: (String) -> Unit
    ) {
        directCaptureJob?.cancel()
        directCaptureStopRequested.set(false)
        _isDirectAudioMode.value = true
        _isListening.value = true

        directCaptureJob = scope.launch(Dispatchers.IO) {
            val sampleRate = 16000
            val minBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(3200)

            val audioRecord = createInitializedAudioRecord(sampleRate, minBuf)
            if (audioRecord == null) {
                scope.launch(Dispatchers.Main) {
                    _isListening.value = false
                    _isDirectAudioMode.value = false
                    _micLevel.value = 0f
                    onError("No se pudo abrir ningún micrófono en este dispositivo.")
                }
                return@launch
            }

            var suppressor: NoiseSuppressor? = null
            var echoCanceler: AcousticEchoCanceler? = null
            val pcmOut = ByteArrayOutputStream()

            try {
                val sessionId = audioRecord.audioSessionId
                if (noiseGateEnabled && NoiseSuppressor.isAvailable()) {
                    suppressor = NoiseSuppressor.create(sessionId)?.apply { enabled = true }
                }
                if (noiseGateEnabled && AcousticEchoCanceler.isAvailable()) {
                    echoCanceler = AcousticEchoCanceler.create(sessionId)?.apply { enabled = true }
                }

                audioRecord.startRecording()
                val shortBuf = ShortArray(minBuf / 2)
                val startMs = System.currentTimeMillis()
                var lastVoiceMs = startMs
                var detectedSpeech = false
                var peakObserved = 0f
                val maxDurationMs = 10_000L
                val postSpeechSilenceMs = 1_350L
                val initialTimeoutMs = 5_500L

                while (isActive && !directCaptureStopRequested.get()) {
                    val now = System.currentTimeMillis()
                    val elapsed = now - startMs
                    if (elapsed >= maxDurationMs) break
                    if (detectedSpeech && (now - lastVoiceMs) >= postSpeechSilenceMs) break
                    if (!detectedSpeech && elapsed >= initialTimeoutMs) break

                    val read = audioRecord.read(shortBuf, 0, shortBuf.size)
                    if (read > 0) {
                        var sumSq = 0.0
                        val chunkBytes = ByteArray(read * 2)
                        for (i in 0 until read) {
                            var s = shortBuf[i].toInt()
                            if (noiseGateEnabled && abs(s) < 280) {
                                s = 0
                            }
                            sumSq += (s * s).toDouble()
                            chunkBytes[i * 2] = (s and 0xff).toByte()
                            chunkBytes[i * 2 + 1] = ((s shr 8) and 0xff).toByte()
                        }
                        pcmOut.write(chunkBytes)

                        val rmsNorm = (sqrt(sumSq / read).toFloat() / 12000f).coerceIn(0f, 1f)
                        _micLevel.value = rmsNorm
                        if (rmsNorm > peakObserved) peakObserved = rmsNorm
                        if (rmsNorm > 0.045f) {
                            detectedSpeech = true
                            lastVoiceMs = now
                        }
                    }
                }

                val pcmBytes = pcmOut.toByteArray()
                val manualStop = directCaptureStopRequested.get()
                scope.launch(Dispatchers.Main) {
                    _isListening.value = false
                    _isDirectAudioMode.value = false
                    _micLevel.value = 0f
                    if (pcmBytes.size < 3200 || (!detectedSpeech && !manualStop && peakObserved < 0.015f)) {
                        onError("No se detectó voz en el micrófono de cabina.")
                    } else {
                        val wavBytes = encodePcm16ToWav(pcmBytes, sampleRate = sampleRate, channels = 1)
                        onAudioCaptured(wavBytes)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Direct cabin AudioRecord capture failed", e)
                scope.launch(Dispatchers.Main) {
                    _isListening.value = false
                    _isDirectAudioMode.value = false
                    _micLevel.value = 0f
                    onError("Error capturando micrófono (${e.localizedMessage ?: "desconocido"}). ")
                }
            } finally {
                try {
                    suppressor?.release()
                    echoCanceler?.release()
                    audioRecord.stop()
                    audioRecord.release()
                } catch (_: Exception) {
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun createInitializedAudioRecord(sampleRate: Int, bufferSize: Int): AudioRecord? {
        val sources = listOf(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC,
            MediaRecorder.AudioSource.VOICE_COMMUNICATION
        )
        for (src in sources) {
            try {
                val rec = AudioRecord(
                    src,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize
                )
                if (rec.state == AudioRecord.STATE_INITIALIZED) {
                    return rec
                }
                rec.release()
            } catch (e: Exception) {
                Log.w(TAG, "AudioRecord source=$src failed to initialize", e)
            }
        }
        return null
    }

    fun submitOrStopVoiceCapture() {
        if (_isDirectAudioMode.value && directCaptureJob?.isActive == true) {
            // Stops recording cleanly and delivers captured WAV audio to Gemini
            directCaptureStopRequested.set(true)
        } else {
            stopVoiceCapture(cancelDirectCapture = true)
        }
    }

    fun stopVoiceCapture(cancelDirectCapture: Boolean = true) {
        _isListening.value = false
        _micLevel.value = 0f
        destroySpeechRecognizerOnly()
        if (cancelDirectCapture) {
            _isDirectAudioMode.value = false
            directCaptureStopRequested.set(true)
            directCaptureJob?.cancel()
            directCaptureJob = null
        }
    }

    private fun destroySpeechRecognizerOnly() {
        try {
            speechRecognizer?.stopListening()
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        }
        speechRecognizer = null
    }

    @SuppressLint("MissingPermission")
    fun recordVoiceSampleWithAnc(
        enableAnc: Boolean,
        durationMs: Long = 4500L,
        onComplete: (samplePath: String, qualityNote: String) -> Unit
    ) {
        if (_isRecordingSample.value) return
        _isRecordingSample.value = true

        recordingJob = scope.launch(Dispatchers.IO) {
            val sampleRate = 16000
            val bufferSize = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(3200)

            val audioRecord = createInitializedAudioRecord(sampleRate, bufferSize)
            if (audioRecord == null) {
                scope.launch(Dispatchers.Main) {
                    _micLevel.value = 0f
                    _isRecordingSample.value = false
                    onComplete("", "No se pudo inicializar ningún micrófono (revisa permisos).")
                }
                return@launch
            }

            var suppressor: NoiseSuppressor? = null
            var echoCanceler: AcousticEchoCanceler? = null
            val outFile = File(context.filesDir, "voice_sample_${System.currentTimeMillis()}.wav")
            val pcmOut = ByteArrayOutputStream()

            try {
                val sessionId = audioRecord.audioSessionId
                if (enableAnc && NoiseSuppressor.isAvailable()) {
                    suppressor = NoiseSuppressor.create(sessionId)?.apply { enabled = true }
                }
                if (enableAnc && AcousticEchoCanceler.isAvailable()) {
                    echoCanceler = AcousticEchoCanceler.create(sessionId)?.apply { enabled = true }
                }

                audioRecord.startRecording()
                val buffer = ShortArray(bufferSize / 2)
                val startTime = System.currentTimeMillis()
                var totalPeak = 0f
                var chunks = 0

                while (isActive && (System.currentTimeMillis() - startTime) < durationMs) {
                    val read = audioRecord.read(buffer, 0, buffer.size)
                    if (read > 0) {
                        var sumSq = 0.0
                        val bytes = ByteArray(read * 2)
                        for (i in 0 until read) {
                            var sample = buffer[i].toInt()
                            if (enableAnc && abs(sample) < 380) {
                                sample = 0
                            }
                            sumSq += (sample * sample).toDouble()
                            bytes[i * 2] = (sample and 0xff).toByte()
                            bytes[i * 2 + 1] = ((sample shr 8) and 0xff).toByte()
                        }
                        pcmOut.write(bytes)
                        val rms = sqrt(sumSq / read).toFloat() / 16000f
                        totalPeak += rms
                        chunks++
                        _micLevel.value = rms.coerceIn(0f, 1f)
                    }
                }

                val pcmBytes = pcmOut.toByteArray()
                val wavBytes = encodePcm16ToWav(pcmBytes, sampleRate = sampleRate, channels = 1)
                FileOutputStream(outFile).use { fos -> fos.write(wavBytes) }

                val avgLevel = if (chunks > 0) totalPeak / chunks else 0f
                val ancLabel = if (suppressor?.enabled == true) "ANC Hardware" else "Filtro digital"
                val quality = "Muestra WAV lista ($ancLabel · nivel ${(avgLevel * 100).toInt()}%)"
                scope.launch(Dispatchers.Main) {
                    _micLevel.value = 0f
                    _isRecordingSample.value = false
                    onComplete(outFile.absolutePath, quality)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error recording voice sample", e)
                scope.launch(Dispatchers.Main) {
                    _micLevel.value = 0f
                    _isRecordingSample.value = false
                    onComplete("", "No se pudo grabar audio (${e.localizedMessage ?: "permiso requerido"})")
                }
            } finally {
                try {
                    suppressor?.release()
                    echoCanceler?.release()
                    audioRecord.stop()
                    audioRecord.release()
                } catch (_: Exception) {
                }
            }
        }
    }

    fun release() {
        stopVoiceCapture(cancelDirectCapture = true)
        recordingJob?.cancel()
    }

    companion object {
        fun encodePcm16ToWav(pcmData: ByteArray, sampleRate: Int = 16000, channels: Int = 1): ByteArray {
            val bitsPerSample = 16
            val byteRate = sampleRate * channels * bitsPerSample / 8
            val blockAlign = channels * bitsPerSample / 8
            val totalAudioLen = pcmData.size
            val totalDataLen = totalAudioLen + 36
            val header = ByteArray(44)

            header[0] = 'R'.code.toByte()
            header[1] = 'I'.code.toByte()
            header[2] = 'F'.code.toByte()
            header[3] = 'F'.code.toByte()
            header[4] = (totalDataLen and 0xff).toByte()
            header[5] = ((totalDataLen shr 8) and 0xff).toByte()
            header[6] = ((totalDataLen shr 16) and 0xff).toByte()
            header[7] = ((totalDataLen shr 24) and 0xff).toByte()
            header[8] = 'W'.code.toByte()
            header[9] = 'A'.code.toByte()
            header[10] = 'V'.code.toByte()
            header[11] = 'E'.code.toByte()
            header[12] = 'f'.code.toByte()
            header[13] = 'm'.code.toByte()
            header[14] = 't'.code.toByte()
            header[15] = ' '.code.toByte()
            header[16] = 16
            header[17] = 0
            header[18] = 0
            header[19] = 0
            header[20] = 1
            header[21] = 0
            header[22] = channels.toByte()
            header[23] = 0
            header[24] = (sampleRate and 0xff).toByte()
            header[25] = ((sampleRate shr 8) and 0xff).toByte()
            header[26] = ((sampleRate shr 16) and 0xff).toByte()
            header[27] = ((sampleRate shr 24) and 0xff).toByte()
            header[28] = (byteRate and 0xff).toByte()
            header[29] = ((byteRate shr 8) and 0xff).toByte()
            header[30] = ((byteRate shr 16) and 0xff).toByte()
            header[31] = ((byteRate shr 24) and 0xff).toByte()
            header[32] = blockAlign.toByte()
            header[33] = 0
            header[34] = bitsPerSample.toByte()
            header[35] = 0
            header[36] = 'd'.code.toByte()
            header[37] = 'a'.code.toByte()
            header[38] = 't'.code.toByte()
            header[39] = 'a'.code.toByte()
            header[40] = (totalAudioLen and 0xff).toByte()
            header[41] = ((totalAudioLen shr 8) and 0xff).toByte()
            header[42] = ((totalAudioLen shr 16) and 0xff).toByte()
            header[43] = ((totalAudioLen shr 24) and 0xff).toByte()

            return ByteArray(44 + totalAudioLen).also { out ->
                System.arraycopy(header, 0, out, 0, 44)
                System.arraycopy(pcmData, 0, out, 44, totalAudioLen)
            }
        }
    }
}
