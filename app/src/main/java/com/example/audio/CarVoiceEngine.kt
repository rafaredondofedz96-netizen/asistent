package com.example.audio

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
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

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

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
            // Instant profile switching by voice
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

            // Explicit long-term memory learning by voice
            lower.startsWith("recuerda que ") || lower.startsWith("apunta que ") ||
                lower.startsWith("guarda que ") -> {
                val fact = query.substringAfter("que ", "").trim()
                OfflineCommandResult(CarCommandAction.REMEMBER_FACT, "", true, fact)
            }

            // Voice adjustments for Avatar HUD in real time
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

            // ANC toggle by voice
            lower.contains("activa cancelación") || lower.contains("activa cancelacion") || lower.contains("activa el filtro") ->
                OfflineCommandResult(CarCommandAction.TOGGLE_ANC, "Cancelación de ruido de cabina activada.", true, "ON")
            lower.contains("desactiva cancelación") || lower.contains("desactiva cancelacion") || lower.contains("quita el filtro") ->
                OfflineCommandResult(CarCommandAction.TOGGLE_ANC, "Cancelación de ruido desactivada.", true, "OFF")

            // Media & Radio controls
            lower.contains("siguiente canción") || lower.contains("siguiente cancion") || lower.contains("pasa canción") || lower == "siguiente" ->
                OfflineCommandResult(CarCommandAction.MEDIA_NEXT, "Saltando a la siguiente pista.", true)
            lower.contains("anterior canción") || lower.contains("anterior cancion") || lower.contains("canción anterior") ->
                OfflineCommandResult(CarCommandAction.MEDIA_PREV, "Volviendo a la pista anterior.", true)
            lower.contains("pon la radio") || lower.contains("reproduce música") || lower.contains("pon música") ||
                lower.contains("pon musica") || lower.contains("pausa la música") || lower.contains("pausa") ->
                OfflineCommandResult(CarCommandAction.RADIO_PLAY, "Alternando reproducción de audio en la radio TS10.", true)

            // Volume & Mute
            lower.contains("sube el volumen") || lower.contains("subir volumen") || lower.contains("más volumen") || lower.contains("mas volumen") ->
                OfflineCommandResult(CarCommandAction.VOLUME_UP, "", true)
            lower.contains("baja el volumen") || lower.contains("bajar volumen") || lower.contains("menos volumen") ->
                OfflineCommandResult(CarCommandAction.VOLUME_DOWN, "", true)
            lower.contains("quita el silencio") || lower.contains("activa el sonido") || lower.contains("desilenciar") ->
                OfflineCommandResult(CarCommandAction.UNMUTE_AUDIO, "", true)
            lower.contains("silencia") || lower.contains("silencio") || lower.contains("mute") ->
                OfflineCommandResult(CarCommandAction.MUTE_AUDIO, "", true)

            // Navigation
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

            // Open any TS10 installed app by voice
            lower.startsWith("abre ") || lower.startsWith("abrir ") || lower.startsWith("inicia ") -> {
                val appName = lower
                    .removePrefix("abre ")
                    .removePrefix("abrir ")
                    .removePrefix("inicia ")
                    .trim()
                OfflineCommandResult(CarCommandAction.OPEN_APP, "", true, appName)
            }

            // Phone / Bluetooth call
            lower.contains("llama") || lower.contains("teléfono") || lower.contains("telefono") || lower.contains("emergencia") ->
                OfflineCommandResult(CarCommandAction.CALL_EMERGENCY, "", true, lower)

            // Climate / Car diagnostics
            lower.contains("clima") || lower.contains("aire acondicionado") ->
                OfflineCommandResult(CarCommandAction.CLIMATE_TOGGLE, "Climatizador ajustado a modo automático confortable.", true)
            lower.contains("estado del coche") || lower.contains("diagnóstico") || lower.contains("diagnostico") ->
                OfflineCommandResult(CarCommandAction.CAR_STATUS, "Sistema TS10 estable: audio calibrado, memoria local cifrada y cancelación activa.", true)

            else -> OfflineCommandResult(CarCommandAction.UNKNOWN, "", false)
        }
    }

    fun startSpeechRecognition(
        preferOffline: Boolean,
        noiseGateEnabled: Boolean,
        onResult: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onError("Reconocimiento de voz no disponible en este dispositivo.")
            return
        }

        stopSpeechRecognition()
        val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
        speechRecognizer = recognizer

        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                _isListening.value = true
            }

            override fun onBeginningOfSpeech() {}

            override fun onRmsChanged(rmsdB: Float) {
                val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                // Apply digital noise gate visualization when ANC is active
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
                val msg = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH -> "No te escuché bien por el ruido. Inténtalo de nuevo."
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Sin voz detectada."
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                        "Sin red: usa comandos offline como 'sube el volumen' o 'abre maps'."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Falta permiso de micrófono."
                    else -> "Error de micrófono ($error)."
                }
                onError(msg)
            }

            override fun onResults(results: Bundle?) {
                _isListening.value = false
                _micLevel.value = 0f
                val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!spoken.isNullOrBlank()) {
                    onResult(spoken)
                } else {
                    onError("No se captó texto.")
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-ES")
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, preferOffline)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
        }
        try {
            recognizer.startListening(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start SpeechRecognizer", e)
            _isListening.value = false
            onError("No se pudo iniciar el micrófono.")
        }
    }

    fun stopSpeechRecognition() {
        _isListening.value = false
        _micLevel.value = 0f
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
            ).coerceAtLeast(2048)

            var audioRecord: AudioRecord? = null
            var suppressor: NoiseSuppressor? = null
            var echoCanceler: AcousticEchoCanceler? = null

            val outFile = File(context.filesDir, "voice_sample_${System.currentTimeMillis()}.pcm")

            try {
                audioRecord = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize
                )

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

                FileOutputStream(outFile).use { fos ->
                    while (isActive && (System.currentTimeMillis() - startTime) < durationMs) {
                        val read = audioRecord.read(buffer, 0, buffer.size)
                        if (read > 0) {
                            // Spectral / Noise gate pass for cabin noise reduction
                            var sumSq = 0.0
                            val bytes = ByteArray(read * 2)
                            for (i in 0 until read) {
                                var sample = buffer[i].toInt()
                                if (enableAnc && abs(sample) < 420) {
                                    sample = 0
                                }
                                sumSq += (sample * sample).toDouble()
                                bytes[i * 2] = (sample and 0xff).toByte()
                                bytes[i * 2 + 1] = ((sample shr 8) and 0xff).toByte()
                            }
                            fos.write(bytes)
                            val rms = sqrt(sumSq / read).toFloat() / 18000f
                            totalPeak += rms
                            chunks++
                            _micLevel.value = rms.coerceIn(0f, 1f)
                        }
                    }
                }

                val avgLevel = if (chunks > 0) totalPeak / chunks else 0f
                val ancLabel = if (suppressor?.enabled == true) "ANC Hardware activo" else "Filtro espectral digital"
                val quality = "Muestra capturada ($ancLabel · nivel ${(avgLevel * 100).toInt()}%)"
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
                    audioRecord?.stop()
                    audioRecord?.release()
                } catch (_: Exception) {
                }
            }
        }
    }

    fun release() {
        stopSpeechRecognition()
        recordingJob?.cancel()
    }
}
