package com.example.ai

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.util.Log
import android.view.KeyEvent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.CarCommandAction
import com.example.audio.CarSpeechSynthesizer
import com.example.audio.CarVoiceEngine
import com.example.audio.TtsVoiceOption
import com.example.data.CarDatabase
import com.example.data.CarRepository
import com.example.data.VoiceProfileEntity
import com.example.system.Ts10SystemController
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

private const val TAG = "AiViewModel"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable", "overloaded", "high demand", "resource exhausted",
    "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded"
)

sealed interface UiState {
    data object Idle : UiState
    data object Loading : UiState
    data class Streaming(val text: String) : UiState
    data class Success(val text: String) : UiState
    data class Error(val message: String) : UiState
}

sealed interface AvatarGenState {
    data object Idle : AvatarGenState
    data class Generating(
        val statusMessage: String,
        val progress: Float = 0.08f
    ) : AvatarGenState

    data class Success(
        val idleFramePath: String,
        val talkMidFramePath: String,
        val talkHighFramePath: String,
        val blinkFramePath: String,
        val photosUsedCount: Int
    ) : AvatarGenState {
        fun framePathsPipeDelimited(): String = listOf(
            idleFramePath,
            talkMidFramePath,
            talkHighFramePath,
            blinkFramePath
        ).filter { it.isNotBlank() }.joinToString("|")
    }

    data class Error(val message: String) : AvatarGenState
}

data class AvatarSpecsAnalysis(
    val buildType: String = "AVERAGE",
    val hairStyle: String = "SHORT_SIDE",
    val facialHair: String = "NONE",
    val glasses: String = "NONE",
    val hatAccessory: String = "NONE",
    val outfitTop: String = "JACKET",
    val outfitBottom: String = "JEANS",
    val shoulderRatio: Float = 1.0f,
    val waistRatio: Float = 0.85f,
    val hipRatio: Float = 0.95f,
    val headScale: Float = 1.0f,
    val expressiveness: Float = 1.25f,
    val fluidity: Float = 1.15f,
    val pitch: Float = 1.0f,
    val veoVisualLock: String = "",
    val summary: String = "Avatar de vídeo IA analizado por Gemini 4"
)

data class VoiceSampleAnalysis(
    val recommendedGeminiVoice: String = "Aoede",
    val pitch: Float = 1.0f,
    val speed: Float = 1.0f,
    val intonation: Float = 1.15f,
    val styleDescription: String = "Voz humana natural y expresiva",
    val summary: String = "Voz analizada por Gemini IA"
)

class AiViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val database = CarDatabase.getDatabase(application)
    val repository = CarRepository(database.carDao())
    val voiceEngine = CarVoiceEngine(application)
    val speechSynthesizer = CarSpeechSynthesizer(application)
    val systemController = Ts10SystemController(application)

    private val _uiState = MutableStateFlow<UiState>(UiState.Idle)
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    val conversations = repository.conversations.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val voiceProfiles = repository.voiceProfiles.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val memories = repository.memories.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val commandLogs = repository.commandLogs.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val activeProfile: StateFlow<VoiceProfileEntity?> = voiceProfiles
        .combine(MutableStateFlow(Unit)) { list, _ ->
            list.firstOrNull { it.isActive } ?: list.firstOrNull()
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = null
        )

    val isSpeaking: StateFlow<Boolean> = speechSynthesizer.isSpeaking
    val isGeneratingAudio: StateFlow<Boolean> = speechSynthesizer.isGeneratingAudio
    val audioGenStatus: StateFlow<String> = speechSynthesizer.audioGenStatus
    val speechEnergy: StateFlow<Float> = speechSynthesizer.speechEnergy
    val availableVoices: StateFlow<List<TtsVoiceOption>> = speechSynthesizer.availableVoices
    val isListening: StateFlow<Boolean> = voiceEngine.isListening
    val isDirectAudioMode: StateFlow<Boolean> = voiceEngine.isDirectAudioMode
    val micLevel: StateFlow<Float> = voiceEngine.micLevel
    val isRecordingSample: StateFlow<Boolean> = voiceEngine.isRecordingSample
    val hardwareAncAvailable: StateFlow<Boolean> = voiceEngine.hardwareAncAvailable

    private val _noiseCancellationEnabled = MutableStateFlow(true)
    val noiseCancellationEnabled: StateFlow<Boolean> = _noiseCancellationEnabled.asStateFlow()

    private val _preferOfflineVoice = MutableStateFlow(false)
    val preferOfflineVoice: StateFlow<Boolean> = _preferOfflineVoice.asStateFlow()

    private val _preferDirectMic = MutableStateFlow(false)
    val preferDirectMic: StateFlow<Boolean> = _preferDirectMic.asStateFlow()

    private val _handsFreeAutoLoop = MutableStateFlow(true)
    val handsFreeAutoLoop: StateFlow<Boolean> = _handsFreeAutoLoop.asStateFlow()

    private val _keepScreenOn = MutableStateFlow(true)
    val keepScreenOn: StateFlow<Boolean> = _keepScreenOn.asStateFlow()

    private val _isAnalyzingPhotos = MutableStateFlow(false)
    val isAnalyzingPhotos: StateFlow<Boolean> = _isAnalyzingPhotos.asStateFlow()

    private val _isAnalyzingVoiceSample = MutableStateFlow(false)
    val isAnalyzingVoiceSample: StateFlow<Boolean> = _isAnalyzingVoiceSample.asStateFlow()

    private val _analyzedSpecs = MutableStateFlow<AvatarSpecsAnalysis?>(null)
    val analyzedSpecs: StateFlow<AvatarSpecsAnalysis?> = _analyzedSpecs.asStateFlow()

    private val _avatarGenState = MutableStateFlow<AvatarGenState>(AvatarGenState.Idle)
    val avatarGenState: StateFlow<AvatarGenState> = _avatarGenState.asStateFlow()

    private val _localThumbPath = MutableStateFlow("")
    val localThumbPath: StateFlow<String> = _localThumbPath.asStateFlow()

    private val _lastVoiceStatus = MutableStateFlow("Listo para escuchar en cabina")
    val lastVoiceStatus: StateFlow<String> = _lastVoiceStatus.asStateFlow()

    init {
        FirebaseBootstrap.ensureInitialized(appContext)
        viewModelScope.launch {
            repository.ensureSeedProfiles()
            voiceProfiles.collect { list ->
                val active = list.firstOrNull { it.isActive } ?: list.firstOrNull()
                if (active != null) {
                    speechSynthesizer.applyVoiceSettings(
                        pitch = active.pitch,
                        speed = active.speed,
                        intonation = active.intonation,
                        voiceName = active.voiceName,
                        voiceStyle = active.sampleDescription
                    )
                }
            }
        }
    }

    private fun createChatModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                maxOutputTokens = 1024
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = content {
                text(
                    "Eres TS10 Gemini, un copiloto de IA integrado permanentemente en una radio Android TS10 de coche. " +
                        "Respondes con voz natural, humana, cálida y directa (máximo 2-3 frases claras para que el conductor mantenga " +
                        "la vista 100% en la carretera). Usa la memoria del conductor si está disponible para personalizar el trato."
                )
            }
        )

    private val primaryChatModel by lazy {
        createChatModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackChatModel by lazy {
        createChatModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    private val avatarSchema = Schema.obj(
        properties = mapOf(
            "buildType" to Schema.enumeration(
                values = listOf("SLIM", "ATHLETIC", "CURVY", "BROAD", "AVERAGE"),
                description = "Complexión corporal general observada de cuerpo completo"
            ),
            "hairStyle" to Schema.enumeration(
                values = listOf(
                    "SHORT_SIDE", "SPIKY", "BUZZ", "LONG_STRAIGHT", "LONG_WAVY",
                    "PONYTAIL", "BUN", "BOB", "AFRO_CURLY", "BALD"
                ),
                description = "Peinado exacto observado en la persona"
            ),
            "facialHair" to Schema.enumeration(
                values = listOf("NONE", "STUBBLE", "BEARD", "GOATEE"),
                description = "Vello facial si lo tiene"
            ),
            "glasses" to Schema.enumeration(
                values = listOf("NONE", "RECTANGULAR", "ROUND", "AVIATOR"),
                description = "Tipo de gafas si lleva"
            ),
            "hatAccessory" to Schema.enumeration(
                values = listOf("NONE", "CAP", "BEANIE", "HEADPHONES"),
                description = "Gorra, gorro o auriculares si lleva"
            ),
            "outfitTop" to Schema.enumeration(
                values = listOf("TSHIRT", "JACKET", "HOODIE", "BLAZER", "DRESS_TOP"),
                description = "Prenda superior exacta de la persona"
            ),
            "outfitBottom" to Schema.enumeration(
                values = listOf("JEANS", "SHORTS", "SKIRT", "SUIT_PANTS", "DRESS"),
                description = "Prenda inferior exacta de la persona"
            ),
            "shoulderRatio" to Schema.double(description = "Ancho de hombros relativo entre 0.85 y 1.30"),
            "waistRatio" to Schema.double(description = "Ancho de cintura relativo entre 0.65 y 1.15"),
            "hipRatio" to Schema.double(description = "Ancho de cadera relativo entre 0.80 y 1.25"),
            "headScale" to Schema.double(description = "Tamaño de cabeza relativo entre 0.88 y 1.15"),
            "recommendedExpressiveness" to Schema.double(description = "Nivel de expresividad recomendado entre 0.9 y 1.8"),
            "recommendedFluidity" to Schema.double(description = "Fluidez de movimiento recomendada entre 0.9 y 1.7"),
            "recommendedPitch" to Schema.double(description = "Tono vocal aproximado entre 0.82 y 1.25"),
            "veoVisualLock" to Schema.string(description = "Detailed concise English visual description combining all photos: age, gender, face features, exact hairstyle/color, exact clothing colors & garments, and build for video generation consistency"),
            "characterSummary" to Schema.string(description = "Descripción detallada en español de su físico, peinado, ropa y actitud")
        )
    )

    private fun avatarConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = avatarSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryAvatarModel by lazy {
        Firebase.ai.generativeModel("gemini-4-hydrogen", generationConfig = avatarConfig(ThinkingLevel.LOW))
    }

    private val fallbackAvatarModel by lazy {
        Firebase.ai.generativeModel("gemini-3.5-flash-lite", generationConfig = avatarConfig(ThinkingLevel.MINIMAL))
    }

    private val memorySchema = Schema.obj(
        properties = mapOf(
            "shouldSave" to Schema.boolean(description = "true si el mensaje revela una preferencia, ruta, gusto musical o dato personal útil"),
            "category" to Schema.enumeration(listOf("PREFERENCE", "ROUTE", "MUSIC", "STYLE", "FACT")),
            "memoryKey" to Schema.string(description = "Clave corta en español"),
            "memoryValue" to Schema.string(description = "Valor recordado de forma concisa")
        )
    )

    private val memoryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = memorySchema
                maxOutputTokens = 1024
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            }
        )
    }

    private val voiceAudioSchema = Schema.obj(
        properties = mapOf(
            "transcript" to Schema.string(description = "Transcripción literal exacta en español de lo que dijo el conductor, o cadena vacía si no hubo habla inteligible"),
            "reply" to Schema.string(description = "Respuesta natural y breve en español del copiloto TS10 Gemini (máx 2 frases)")
        )
    )

    private fun createVoiceAudioModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = voiceAudioSchema
                maxOutputTokens = 2048
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = content {
                text(
                    "Eres TS10 Gemini, copiloto de voz en un coche Android TS10. Escucha el audio en español del conductor, " +
                        "transcríbelo con precisión en 'transcript' y responde de forma cálida y directa en 'reply'."
                )
            }
        )

    private val primaryVoiceAudioModel by lazy {
        createVoiceAudioModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackVoiceAudioModel by lazy {
        createVoiceAudioModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    private val voiceCloneSchema = Schema.obj(
        properties = mapOf(
            "recommendedGeminiVoice" to Schema.enumeration(
                values = listOf("Aoede", "Kore", "Zephyr", "Leda", "Puck", "Charon", "Fenrir", "Orus"),
                description = "Voz neuronal Gemini más parecida al timbre, género y calidez de la grabación"
            ),
            "pitch" to Schema.double(description = "Tono relativo estimado entre 0.75 y 1.35"),
            "speed" to Schema.double(description = "Velocidad de habla estimada entre 0.85 y 1.25"),
            "intonation" to Schema.double(description = "Expresividad tonal entre 0.85 y 1.55"),
            "styleDescription" to Schema.string(description = "Descripción breve en español del timbre, tono, emoción y ritmo para sintetizar audio igual"),
            "summary" to Schema.string(description = "Resumen de 1 línea en español de la voz capturada")
        )
    )

    private fun createVoiceCloneModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = voiceCloneSchema
                maxOutputTokens = 1024
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryVoiceCloneModel by lazy {
        createVoiceCloneModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackVoiceCloneModel by lazy {
        createVoiceCloneModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) return false
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private fun isNetworkAvailable(): Boolean {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    fun toggleNoiseCancellation() {
        _noiseCancellationEnabled.value = !_noiseCancellationEnabled.value
    }

    fun togglePreferOfflineVoice() {
        _preferOfflineVoice.value = !_preferOfflineVoice.value
    }

    fun togglePreferDirectMic() {
        _preferDirectMic.value = !_preferDirectMic.value
    }

    fun toggleHandsFreeAutoLoop() {
        _handsFreeAutoLoop.value = !_handsFreeAutoLoop.value
    }

    fun toggleKeepScreenOn() {
        _keepScreenOn.value = !_keepScreenOn.value
    }

    fun reportVoiceStatus(status: String) {
        _lastVoiceStatus.value = status
    }

    fun startVoiceListening() {
        speechSynthesizer.stop()
        _lastVoiceStatus.value = if (_noiseCancellationEnabled.value) {
            "Activando micrófono con filtro ANC de cabina..."
        } else {
            "Activando micrófono de cabina..."
        }
        val offline = _preferOfflineVoice.value || !isNetworkAvailable()
        voiceEngine.startVoiceCapture(
            preferOffline = offline,
            preferDirectMic = _preferDirectMic.value,
            noiseGateEnabled = _noiseCancellationEnabled.value,
            onStatusUpdate = { status ->
                _lastVoiceStatus.value = status
            },
            onTextResult = { spoken ->
                _lastVoiceStatus.value = "Detectado: \"$spoken\""
                sendCommand(spoken)
            },
            onAudioCaptured = { wavBytes ->
                _lastVoiceStatus.value = "Procesando audio de cabina con Gemini..."
                sendVoiceAudioCommand(wavBytes)
            },
            onError = { err ->
                _lastVoiceStatus.value = err
            }
        )
    }

    fun stopVoiceListening() {
        val wasDirect = voiceEngine.isDirectAudioMode.value
        voiceEngine.submitOrStopVoiceCapture()
        _lastVoiceStatus.value = if (wasDirect) {
            "Enviando audio capturado a Gemini..."
        } else {
            "Micrófono en espera"
        }
    }

    fun sendVoiceAudioCommand(wavBytes: ByteArray) {
        if (wavBytes.size <= 44) {
            _lastVoiceStatus.value = "Audio vacío; vuelve a pulsar el micrófono."
            return
        }
        viewModelScope.launch {
            if (!isNetworkAvailable()) {
                _lastVoiceStatus.value = "Sin conexión de red para procesar audio directo."
                _uiState.value = UiState.Error("Necesitas datos o Wi-Fi en la radio para transcribir audio directo.")
                return@launch
            }
            if (!FirebaseBootstrap.ensureInitialized(appContext)) {
                _uiState.value = UiState.Error("Firebase no inicializado en el proceso actual.")
                return@launch
            }

            _uiState.value = UiState.Loading
            try {
                val memList = repository.getTopMemoriesOnce()
                val memoryContext = if (memList.isNotEmpty()) {
                    "Memoria del conductor: " + memList.joinToString("; ") { "${it.memoryKey}: ${it.memoryValue}" }
                } else ""

                val audioPrompt = content {
                    inlineData(wavBytes, "audio/wav")
                    text(
                        "Transcribe exactamente lo que dice el conductor en 'transcript' (si es ruido sin palabras, déjalo vacío) " +
                            "y genera una respuesta breve y útil en 'reply'. $memoryContext"
                    )
                }

                val jsonString = runWithFallback(primaryVoiceAudioModel, fallbackVoiceAudioModel) { model ->
                    val buf = StringBuilder()
                    model.generateContentStream(audioPrompt).collect { chunk ->
                        buf.append(chunk.text.orEmpty())
                    }
                    buf.toString()
                }

                if (jsonString.isBlank()) {
                    _lastVoiceStatus.value = "Sin respuesta del audio."
                    _uiState.value = UiState.Error("No se obtuvo transcripción del audio.")
                    return@launch
                }

                val json = JSONObject(jsonString)
                val transcript = json.optString("transcript", "").trim()
                val aiReply = json.optString("reply", "").trim()

                if (transcript.isBlank()) {
                    _lastVoiceStatus.value = "No se entendió voz clara; acércate al micrófono."
                    _uiState.value = UiState.Idle
                    return@launch
                }

                _lastVoiceStatus.value = "Detectado: \"$transcript\""
                repository.addConversation("user", transcript, isOffline = false)

                val offlineRes = voiceEngine.processOfflineCommand(transcript)
                if (offlineRes.matched) {
                    val reply = executeOfflineAction(offlineRes.action, offlineRes.argument, offlineRes.responseText)
                    repository.addConversation("model", reply, isOffline = true, intentType = offlineRes.action.name)
                    repository.logCommand(transcript, offlineRes.action.name, true)
                    _uiState.value = UiState.Success(reply)
                    speakWithActiveProfileAudio(reply)
                    incrementProfileLearning()
                } else if (aiReply.isNotBlank()) {
                    repository.addConversation("model", aiReply, isOffline = false, intentType = "GEMINI_4_AUDIO")
                    repository.logCommand(transcript, "GEMINI_4_AUDIO", true)
                    _uiState.value = UiState.Success(aiReply)
                    speakWithActiveProfileAudio(aiReply)
                    incrementProfileLearning()
                    learnFromInteractionAsync(transcript, aiReply)
                } else {
                    sendCommand(transcript)
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Audio command timed out", e)
                _lastVoiceStatus.value = "Tiempo agotado al procesar audio."
                _uiState.value = UiState.Error("Tiempo de espera agotado enviando audio a Gemini.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Audio command failed", e)
                _lastVoiceStatus.value = "Error procesando audio."
                _uiState.value = UiState.Error(e.localizedMessage ?: "No se pudo procesar el audio.")
            }
        }
    }

    fun recordVoiceCloneSample(
        onResult: (path: String, status: String) -> Unit,
        onAnalysisReady: (VoiceSampleAnalysis) -> Unit = {}
    ) {
        _lastVoiceStatus.value = "Grabando muestra de voz (4.5s)..."
        voiceEngine.recordVoiceSampleWithAnc(_noiseCancellationEnabled.value) { path, note ->
            _lastVoiceStatus.value = note
            onResult(path, note)
            if (path.isNotBlank()) {
                analyzeVoiceSampleWithGemini(path, onResult, onAnalysisReady)
            }
        }
    }

    private fun analyzeVoiceSampleWithGemini(
        wavPath: String,
        onStatusUpdate: (path: String, status: String) -> Unit,
        onAnalysisReady: (VoiceSampleAnalysis) -> Unit
    ) {
        viewModelScope.launch {
            if (!isNetworkAvailable()) {
                onStatusUpdate(wavPath, "Muestra WAV guardada offline (conéctate para extraer timbre neuronal con Gemini).")
                return@launch
            }
            _isAnalyzingVoiceSample.value = true
            onStatusUpdate(wavPath, "Analizando timbre vocal con Gemini 4...")
            try {
                if (!FirebaseBootstrap.ensureInitialized(appContext)) {
                    throw IllegalStateException("Firebase no inicializado.")
                }
                val wavBytes = withContext(Dispatchers.IO) { File(wavPath).readBytes() }
                if (wavBytes.size <= 44) {
                    onStatusUpdate(wavPath, "La grabación está vacía; habla cerca del micrófono.")
                    return@launch
                }
                val prompt = content {
                    inlineData(wavBytes, "audio/wav")
                    text(
                        "Analiza el timbre, género percibido, tono, ritmo y calidez de esta voz humana " +
                            "para elegir la voz Gemini neuronal más parecida y su descripción de estilo."
                    )
                }
                val jsonString = runWithFallback(primaryVoiceCloneModel, fallbackVoiceCloneModel) { model ->
                    val buf = StringBuilder()
                    model.generateContentStream(prompt).collect { chunk ->
                        buf.append(chunk.text.orEmpty())
                    }
                    buf.toString()
                }
                if (jsonString.isNotBlank()) {
                    val json = JSONObject(jsonString)
                    val analysis = VoiceSampleAnalysis(
                        recommendedGeminiVoice = json.optString("recommendedGeminiVoice", "Aoede")
                            .takeIf { it in CarSpeechSynthesizer.GEMINI_VOICE_IDS } ?: "Aoede",
                        pitch = json.optDouble("pitch", 1.0).toFloat().coerceIn(0.7f, 1.45f),
                        speed = json.optDouble("speed", 1.0).toFloat().coerceIn(0.75f, 1.35f),
                        intonation = json.optDouble("intonation", 1.15).toFloat().coerceIn(0.7f, 1.7f),
                        styleDescription = json.optString("styleDescription", "Voz humana natural"),
                        summary = json.optString("summary", "Timbre clonado listo con Gemini")
                    )
                    onAnalysisReady(analysis)
                    onStatusUpdate(wavPath, "✓ ${analysis.summary} (${analysis.recommendedGeminiVoice})")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Voice sample Gemini analysis failed", e)
                val msg = e.localizedMessage.orEmpty()
                onStatusUpdate(
                    wavPath,
                    if ("403" in msg || "app check" in msg.lowercase()) {
                        "Muestra guardada, pero falló App Check (403) al analizar voz: $msg"
                    } else {
                        "Muestra WAV guardada (${msg.ifBlank { "sin análisis IA" }})"
                    }
                )
            } finally {
                _isAnalyzingVoiceSample.value = false
            }
        }
    }

    fun activateProfile(profileId: Long) {
        viewModelScope.launch {
            repository.activateProfile(profileId)
            val chosen = voiceProfiles.value.firstOrNull { it.id == profileId }
            if (chosen != null) {
                speechSynthesizer.applyVoiceSettings(
                    pitch = chosen.pitch,
                    speed = chosen.speed,
                    intonation = chosen.intonation,
                    voiceName = chosen.voiceName,
                    voiceStyle = chosen.sampleDescription
                )
                speakWithActiveProfileAudio("Perfil ${chosen.name} activado.")
            }
        }
    }

    fun cycleActiveProfile() {
        val list = voiceProfiles.value
        if (list.isEmpty()) return
        val currentIdx = list.indexOfFirst { it.isActive }.takeIf { it >= 0 } ?: 0
        val next = list[(currentIdx + 1) % list.size]
        activateProfile(next.id)
    }

    fun previewAvatarSpeech(
        pitch: Float,
        speed: Float,
        intonation: Float,
        voiceName: String,
        voiceStyle: String = "Voz humana natural y expresiva",
        sampleText: String = "Hola, soy tu copiloto en la radio TS10. Así suena mi voz neuronal sincronizada contigo en carretera.",
        onError: ((String) -> Unit)? = null
    ) {
        val effectiveVoice = voiceName.ifBlank { "Aoede" }
        speechSynthesizer.applyVoiceSettings(pitch, speed, intonation, effectiveVoice, voiceStyle)
        if (effectiveVoice in CarSpeechSynthesizer.GEMINI_VOICE_IDS && isNetworkAvailable()) {
            speechSynthesizer.speakWithGeminiAudio(
                text = sampleText,
                voiceNameOverride = effectiveVoice,
                voiceStyleOverride = voiceStyle,
                fallbackToSystemTts = true,
                onFailureNotice = onError
            )
        } else {
            speechSynthesizer.speak(sampleText)
        }
    }

    private fun speakWithActiveProfileAudio(text: String) {
        val active = activeProfile.value
        val activeVoice = active?.voiceName?.ifBlank { "Aoede" } ?: "Aoede"
        val style = active?.sampleDescription ?: "Voz humana cálida y natural"
        if (activeVoice in CarSpeechSynthesizer.GEMINI_VOICE_IDS && isNetworkAvailable()) {
            speechSynthesizer.speakWithGeminiAudio(
                text = text,
                voiceNameOverride = activeVoice,
                voiceStyleOverride = style,
                fallbackToSystemTts = true
            )
        } else {
            speechSynthesizer.speak(text)
        }
    }

    fun updateActiveProfileParams(
        chromaColorHex: String? = null,
        chromaMode: String? = null,
        expressiveness: Float? = null,
        fluidity: Float? = null,
        avatarScale: Float? = null,
        pitch: Float? = null,
        speed: Float? = null,
        intonation: Float? = null,
        voiceName: String? = null
    ) {
        val current = activeProfile.value ?: return
        val updated = current.copy(
            chromaColorHex = chromaColorHex ?: current.chromaColorHex,
            chromaMode = chromaMode ?: current.chromaMode,
            expressiveness = (expressiveness ?: current.expressiveness).coerceIn(0.3f, 2.0f),
            fluidity = (fluidity ?: current.fluidity).coerceIn(0.3f, 2.0f),
            avatarScale = (avatarScale ?: current.avatarScale).coerceIn(0.6f, 1.5f),
            pitch = (pitch ?: current.pitch).coerceIn(0.5f, 2.0f),
            speed = (speed ?: current.speed).coerceIn(0.6f, 1.8f),
            intonation = (intonation ?: current.intonation).coerceIn(0.5f, 2.0f),
            voiceName = voiceName ?: current.voiceName
        )
        viewModelScope.launch {
            repository.updateVoiceProfile(updated)
            speechSynthesizer.applyVoiceSettings(
                pitch = updated.pitch,
                speed = updated.speed,
                intonation = updated.intonation,
                voiceName = updated.voiceName,
                voiceStyle = updated.sampleDescription
            )
        }
    }

    /**
     * Uses Firebase AI Logic (free via Firebase App Check, no API key required):
     * 1) Gemini 4 extracts visual identity & vocal style from up to 5 uploaded photos.
     * 2) Gemini Nano Banana 2.1 synthesizes 4 pixel-locked studio keyframes (idle, speaking mid,
     *    expressive hand-gesturing speech, and natural blink) of the exact same person.
     */
    fun generateFreeAiAvatarFromPhotos(
        photoUris: List<String>,
        voiceDescription: String,
        chromaColorHex: String
    ) {
        if (photoUris.isEmpty()) return
        viewModelScope.launch {
            _isAnalyzingPhotos.value = true
            _avatarGenState.value = AvatarGenState.Generating(
                statusMessage = "Analizando rasgos y vestimenta en tus ${photoUris.take(5).size} foto(s)...",
                progress = 0.06f
            )
            try {
                if (!FirebaseBootstrap.ensureInitialized(appContext)) {
                    _avatarGenState.value = AvatarGenState.Error(
                        "No se pudo inicializar Firebase en este dispositivo."
                    )
                    return@launch
                }
                if (!isNetworkAvailable()) {
                    _avatarGenState.value = AvatarGenState.Error(
                        "Se necesita conexión a internet para generar los fotogramas con Gemini IA."
                    )
                    return@launch
                }

                // Step 1: Gemini 4 multi-photo character lock across up to 5 uploaded photos
                val bitmaps = withContext(Dispatchers.IO) {
                    photoUris.take(5).mapNotNull { loadScaledBitmap(it, 512f) }
                }
                var characterLock = ""
                if (bitmaps.isNotEmpty()) {
                    try {
                        val promptContent = content {
                            text(
                                "Analiza a esta misma persona en estas ${bitmaps.size} foto(s). " +
                                    "Extrae con máxima fidelidad su apariencia física, peinado, vestimenta y sugiere tono vocal. " +
                                    "En 'veoVisualLock', redacta en inglés una descripción visual muy fiel y precisa (máx. 60 palabras) " +
                                    "para sintetizar exactamente a esta persona en estudio. Estilo de voz: $voiceDescription."
                            )
                            bitmaps.forEach { bmp -> image(bmp) }
                        }
                        val jsonString = runWithFallback(primaryAvatarModel, fallbackAvatarModel) { model ->
                            val buffer = StringBuilder()
                            model.generateContentStream(promptContent).collect { chunk ->
                                buffer.append(chunk.text.orEmpty())
                            }
                            buffer.toString()
                        }
                        if (jsonString.isNotBlank()) {
                            val json = JSONObject(jsonString)
                            characterLock = json.optString("veoVisualLock", "")
                            _analyzedSpecs.value = AvatarSpecsAnalysis(
                                buildType = json.optString("buildType", "AVERAGE"),
                                hairStyle = json.optString("hairStyle", "SHORT_SIDE"),
                                facialHair = json.optString("facialHair", "NONE"),
                                glasses = json.optString("glasses", "NONE"),
                                hatAccessory = json.optString("hatAccessory", "NONE"),
                                outfitTop = json.optString("outfitTop", "JACKET"),
                                outfitBottom = json.optString("outfitBottom", "JEANS"),
                                shoulderRatio = json.optDouble("shoulderRatio", 1.0).toFloat().coerceIn(0.82f, 1.35f),
                                waistRatio = json.optDouble("waistRatio", 0.85).toFloat().coerceIn(0.65f, 1.15f),
                                hipRatio = json.optDouble("hipRatio", 0.95).toFloat().coerceIn(0.8f, 1.25f),
                                headScale = json.optDouble("headScale", 1.0).toFloat().coerceIn(0.88f, 1.15f),
                                expressiveness = json.optDouble("recommendedExpressiveness", 1.28).toFloat().coerceIn(0.6f, 1.9f),
                                fluidity = json.optDouble("recommendedFluidity", 1.18).toFloat().coerceIn(0.6f, 1.8f),
                                pitch = json.optDouble("recommendedPitch", 1.0).toFloat().coerceIn(0.75f, 1.35f),
                                veoVisualLock = characterLock,
                                summary = json.optString(
                                    "characterSummary",
                                    "Avatar IA multi-fotograma desde ${bitmaps.size} foto(s)"
                                )
                            )
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, "Gemini 4 multi-photo pre-analysis skipped; proceeding directly to image motion", e)
                    } finally {
                        bitmaps.forEach { it.recycle() }
                    }
                }

                // Step 2: Free Firebase AI Logic multi-frame synthesis (idle, talking mid, gesturing, blink)
                val result = FirebaseAvatarMotionEngine.generateSynchronizedAvatarFrames(
                    context = appContext,
                    photoUris = photoUris,
                    characterPromptLock = characterLock,
                    voiceStyle = voiceDescription,
                    chromaAccentHex = chromaColorHex
                ) { status, progress ->
                    _avatarGenState.value = AvatarGenState.Generating(
                        statusMessage = status,
                        progress = progress
                    )
                }

                when (result) {
                    is AvatarMotionResult.Success -> {
                        _localThumbPath.value = result.idleFramePath
                        _avatarGenState.value = AvatarGenState.Success(
                            idleFramePath = result.idleFramePath,
                            talkMidFramePath = result.talkMidFramePath,
                            talkHighFramePath = result.talkHighFramePath,
                            blinkFramePath = result.blinkFramePath,
                            photosUsedCount = result.photosUsedCount
                        )
                    }
                    is AvatarMotionResult.Error -> {
                        _avatarGenState.value = AvatarGenState.Error(result.message)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Free AI avatar generation failed", e)
                _avatarGenState.value = AvatarGenState.Error(
                    e.localizedMessage ?: "No se pudo generar el avatar con IA."
                )
            } finally {
                _isAnalyzingPhotos.value = false
            }
        }
    }

    private fun loadScaledBitmap(uriStr: String, maxDim: Float): Bitmap? {
        return try {
            val stream = if (uriStr.startsWith("/")) {
                File(uriStr).takeIf { it.exists() }?.inputStream()
            } else {
                appContext.contentResolver.openInputStream(Uri.parse(uriStr))
            }
            stream?.use { input ->
                val original = BitmapFactory.decodeStream(input) ?: return null
                val ratio = minOf(maxDim / original.width, maxDim / original.height, 1f)
                if (ratio < 1f) {
                    Bitmap.createScaledBitmap(
                        original,
                        (original.width * ratio).toInt().coerceAtLeast(1),
                        (original.height * ratio).toInt().coerceAtLeast(1),
                        true
                    ).also { if (it !== original) original.recycle() }
                } else {
                    original
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to decode photo $uriStr", e)
            null
        }
    }

    fun saveAndActivateNewProfile(
        name: String,
        pitch: Float,
        speed: Float,
        intonation: Float,
        voiceName: String,
        voiceSamplePath: String,
        sampleDescription: String,
        photoUris: List<String>,
        chromaColorHex: String,
        chromaMode: String,
        expressiveness: Float,
        fluidity: Float,
        avatarScale: Float
    ) {
        viewModelScope.launch {
            val specs = _analyzedSpecs.value
            val avatarSuccess = _avatarGenState.value as? AvatarGenState.Success
            val framePaths = avatarSuccess?.framePathsPipeDelimited().orEmpty()
            val effectiveMode = when {
                framePaths.isNotBlank() && chromaMode == "NEON_WIRE" -> "NEON_WIRE"
                framePaths.isNotBlank() && chromaMode == "SILHOUETTE" -> "SILHOUETTE"
                framePaths.isNotBlank() -> "AI_MOTION_AVATAR"
                else -> chromaMode
            }
            val resolvedVoiceName = voiceName.ifBlank { "Aoede" }
            val entity = VoiceProfileEntity(
                name = name.ifBlank { "Avatar IA Real" },
                pitch = pitch,
                speed = speed,
                intonation = intonation,
                voiceName = resolvedVoiceName,
                voiceSamplePath = voiceSamplePath,
                sampleDescription = sampleDescription.ifBlank { "Voz humana adaptativa con autoaprendizaje" },
                photoUris = photoUris.joinToString("|"),
                generatedSpritePath = _localThumbPath.value.ifBlank { avatarSuccess?.idleFramePath.orEmpty() },
                rigMetadataJson = "",
                avatarFramePaths = framePaths,
                videoModelUsed = if (framePaths.isNotBlank()) "Gemini Nano Banana" else "",
                characterSummary = specs?.summary ?: if (framePaths.isNotBlank()) {
                    "Avatar IA animado con gestos y habla sincronizados"
                } else {
                    "Silueta humana anatómica equilibrada"
                },
                buildType = specs?.buildType ?: "AVERAGE",
                hairStyle = specs?.hairStyle ?: "SHORT_SIDE",
                facialHair = specs?.facialHair ?: "NONE",
                glasses = specs?.glasses ?: "NONE",
                hatAccessory = specs?.hatAccessory ?: "NONE",
                outfitTop = specs?.outfitTop ?: "JACKET",
                outfitBottom = specs?.outfitBottom ?: "JEANS",
                shoulderRatio = specs?.shoulderRatio ?: 1.0f,
                waistRatio = specs?.waistRatio ?: 0.85f,
                hipRatio = specs?.hipRatio ?: 0.95f,
                headScale = specs?.headScale ?: 1.0f,
                chromaColorHex = chromaColorHex,
                chromaMode = effectiveMode,
                expressiveness = expressiveness,
                fluidity = fluidity,
                avatarScale = avatarScale,
                isActive = true,
                learningScore = 95.0f,
                interactionCount = 1
            )
            val newId = repository.saveVoiceProfile(entity)
            repository.activateProfile(newId)
            _analyzedSpecs.value = null
            _localThumbPath.value = ""
            _avatarGenState.value = AvatarGenState.Idle
            speechSynthesizer.applyVoiceSettings(
                pitch = pitch,
                speed = speed,
                intonation = intonation,
                voiceName = resolvedVoiceName,
                voiceStyle = entity.sampleDescription
            )
            speakWithActiveProfileAudio("Avatar y voz ${entity.name} guardados y activados.")
        }
    }

    fun deleteProfile(profileId: Long) {
        viewModelScope.launch {
            repository.deleteProfile(profileId)
        }
    }

    fun sendCommand(userInput: String) {
        if (userInput.isBlank()) return

        viewModelScope.launch {
            repository.addConversation("user", userInput, isOffline = false)

            val offlineRes = voiceEngine.processOfflineCommand(userInput)
            if (offlineRes.matched) {
                val reply = executeOfflineAction(offlineRes.action, offlineRes.argument, offlineRes.responseText)
                repository.addConversation("model", reply, isOffline = true, intentType = offlineRes.action.name)
                repository.logCommand(userInput, offlineRes.action.name, true)
                _uiState.value = UiState.Success(reply)
                speakWithActiveProfileAudio(reply)
                incrementProfileLearning()
                return@launch
            }

            if (!isNetworkAvailable()) {
                val offlineMsg = "Sin cobertura en este tramo. Comandos locales TS10 listos: di 'sube el volumen', 'navega a casa', 'abre maps' o 'cambia al perfil noche'."
                repository.addConversation("model", offlineMsg, isOffline = true, intentType = "OFFLINE_NO_NET")
                _uiState.value = UiState.Success(offlineMsg)
                speechSynthesizer.speak(offlineMsg)
                return@launch
            }

            if (!FirebaseBootstrap.ensureInitialized(appContext)) {
                _uiState.value = UiState.Error("Firebase no inicializado en el proceso actual.")
                return@launch
            }

            _uiState.value = UiState.Loading
            try {
                val recentHistory = repository.getRecentConversationsOnce()
                    .reversed()
                    .takeLast(6)
                    .map { conv ->
                        content(if (conv.role == "user") "user" else "model") {
                            text(conv.message)
                        }
                    }

                val memList = repository.getTopMemoriesOnce()
                val memoryContext = if (memList.isNotEmpty()) {
                    "Memoria aprendida del conductor: " + memList.joinToString("; ") { "${it.memoryKey}: ${it.memoryValue}" }
                } else {
                    "Sin recuerdos previos todavía."
                }
                val profile = activeProfile.value
                val useNeuralAudio = (profile?.voiceName?.ifBlank { "Aoede" } ?: "Aoede") in CarSpeechSynthesizer.GEMINI_VOICE_IDS
                val personaContext = if (profile != null) {
                    "Perfil activo: '${profile.name}'. Estilo vocal: ${profile.sampleDescription}. Nivel de aprendizaje: ${profile.learningScore.toInt()}%."
                } else ""

                val promptWithContext = "$personaContext\n$memoryContext\nConductor dice: $userInput"

                var spokenPrefixLen = 0
                val fullText = runWithFallback(primaryChatModel, fallbackChatModel) { model ->
                    val accumulatedText = StringBuilder()
                    val chat = model.startChat(history = recentHistory)
                    chat.sendMessageStream(promptWithContext).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            accumulatedText.append(delta)
                            val currentText = accumulatedText.toString()
                            _uiState.value = UiState.Streaming(currentText)

                            if (!useNeuralAudio) {
                                val unqueued = currentText.substring(spokenPrefixLen)
                                val sentenceEnd = unqueued.lastIndexOfAny(charArrayOf('.', '!', '?'))
                                if (sentenceEnd >= 12) {
                                    val sentence = unqueued.substring(0, sentenceEnd + 1)
                                    speechSynthesizer.speak(sentence, flushQueue = spokenPrefixLen == 0)
                                    spokenPrefixLen += sentenceEnd + 1
                                }
                            }
                        }
                    }
                    accumulatedText.toString()
                }

                if (fullText.isNotBlank()) {
                    if (useNeuralAudio) {
                        speakWithActiveProfileAudio(fullText)
                    } else {
                        val remaining = fullText.substring(spokenPrefixLen).trim()
                        if (remaining.isNotEmpty()) {
                            speechSynthesizer.speak(remaining, flushQueue = spokenPrefixLen == 0)
                        }
                    }
                    repository.addConversation("model", fullText, isOffline = false, intentType = "GEMINI_4_AI")
                    repository.logCommand(userInput, "GEMINI_4_AI", true)
                    _uiState.value = UiState.Success(fullText)
                    incrementProfileLearning()
                    learnFromInteractionAsync(userInput, fullText)
                } else {
                    _uiState.value = UiState.Error("El asistente devolvió una respuesta vacía.")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Gemini 4 timed out", e)
                val msg = "Conexión lenta en carretera. Sigo atento en modo offline para controles de la radio."
                repository.addConversation("model", msg, isOffline = true, intentType = "TIMEOUT_FALLBACK")
                _uiState.value = UiState.Error("Tiempo de espera agotado. Intenta de nuevo o usa comandos offline.")
                speechSynthesizer.speak(msg)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Gemini 4 request failed", e)
                val msg = e.localizedMessage.orEmpty()
                if (e is IOException || "unable to resolve host" in msg.lowercase() || "network" in msg.lowercase()) {
                    val offlineMsg = "Señal de datos intermitente. Operando en modo local TS10."
                    repository.addConversation("model", offlineMsg, isOffline = true, intentType = "OFFLINE_FALLBACK")
                    _uiState.value = UiState.Success(offlineMsg)
                    speechSynthesizer.speak(offlineMsg)
                } else {
                    _uiState.value = UiState.Error(e.localizedMessage ?: "Error al conectar con Gemini 4.")
                }
            }
        }
    }

    private suspend fun executeOfflineAction(
        action: CarCommandAction,
        argument: String,
        defaultText: String
    ): String {
        return when (action) {
            CarCommandAction.VOLUME_UP -> "⚡ ${systemController.adjustVolume(true)}"
            CarCommandAction.VOLUME_DOWN -> "⚡ ${systemController.adjustVolume(false)}"
            CarCommandAction.MUTE_AUDIO -> "⚡ ${systemController.toggleMute(true)}"
            CarCommandAction.UNMUTE_AUDIO -> "⚡ ${systemController.toggleMute(false)}"
            CarCommandAction.RADIO_PLAY -> {
                systemController.sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                "⚡ $defaultText"
            }
            CarCommandAction.MEDIA_NEXT -> {
                systemController.sendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
                "⚡ $defaultText"
            }
            CarCommandAction.MEDIA_PREV -> {
                systemController.sendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                "⚡ $defaultText"
            }
            CarCommandAction.NAVIGATE_HOME -> "⚡ ${systemController.launchNavigation("Casa")}"
            CarCommandAction.NAVIGATE_TO -> "⚡ ${systemController.launchNavigation(argument)}"
            CarCommandAction.OPEN_APP -> "⚡ ${systemController.launchAppByName(argument)}"
            CarCommandAction.CALL_EMERGENCY -> "⚡ ${systemController.openDialer(argument)}"
            CarCommandAction.TOGGLE_ANC -> {
                _noiseCancellationEnabled.value = argument == "ON"
                "⚡ $defaultText"
            }
            CarCommandAction.SWITCH_PROFILE -> {
                val match = voiceProfiles.value.firstOrNull {
                    it.name.lowercase().contains(argument.lowercase()) ||
                        argument.lowercase().contains(it.name.lowercase())
                }
                if (match != null) {
                    repository.activateProfile(match.id)
                    speechSynthesizer.applyVoiceSettings(match.pitch, match.speed, match.intonation, match.voiceName)
                    "⚡ Perfil '${match.name}' cargado al instante."
                } else {
                    "⚡ No encontré el perfil '$argument'. Perfiles disponibles: ${voiceProfiles.value.joinToString { it.name }}."
                }
            }
            CarCommandAction.ADJUST_AVATAR -> {
                val curr = activeProfile.value
                when {
                    argument == "MORE_EXPRESSIVE" && curr != null ->
                        updateActiveProfileParams(expressiveness = curr.expressiveness + 0.35f)
                    argument == "LESS_EXPRESSIVE" && curr != null ->
                        updateActiveProfileParams(expressiveness = curr.expressiveness - 0.35f)
                    argument == "LARGER" && curr != null ->
                        updateActiveProfileParams(avatarScale = curr.avatarScale + 0.2f)
                    argument == "SMALLER" && curr != null ->
                        updateActiveProfileParams(avatarScale = curr.avatarScale - 0.2f)
                    argument == "MODE_SILHOUETTE" ->
                        updateActiveProfileParams(chromaMode = "SILHOUETTE")
                    argument == "MODE_PHOTO" ->
                        updateActiveProfileParams(chromaMode = "AI_MOTION_AVATAR")
                    argument.startsWith("COLOR_") ->
                        updateActiveProfileParams(chromaColorHex = argument.removePrefix("COLOR_"))
                }
                "⚡ $defaultText"
            }
            CarCommandAction.REMEMBER_FACT -> {
                if (argument.isNotBlank()) {
                    repository.upsertMemory("FACT", "Nota del conductor", argument, 0.98f)
                    "⚡ Guardado en memoria local: $argument."
                } else {
                    "⚡ Dime qué quieres que recuerde."
                }
            }
            else -> "⚡ $defaultText"
        }
    }

    private suspend fun incrementProfileLearning() {
        val current = activeProfile.value ?: return
        val newCount = current.interactionCount + 1
        val newScore = (current.learningScore + 0.15f).coerceAtMost(99.9f)
        repository.updateVoiceProfile(
            current.copy(
                interactionCount = newCount,
                learningScore = newScore
            )
        )
    }

    private fun learnFromInteractionAsync(userText: String, aiReply: String) {
        viewModelScope.launch {
            try {
                val jsonString = withTimeout(12_000L) {
                    val buf = StringBuilder()
                    memoryModel.generateContentStream(
                        "Extrae si el conductor mencionó alguna preferencia duradera (ruta habitual, música favorita, estilo de trato o dato personal). " +
                            "Usuario: $userText\nAsistente: $aiReply"
                    ).collect { chunk ->
                        buf.append(chunk.text.orEmpty())
                    }
                    buf.toString()
                }
                if (jsonString.isNotBlank()) {
                    val json = JSONObject(jsonString)
                    if (json.optBoolean("shouldSave", false)) {
                        val cat = json.optString("category", "PREFERENCE")
                        val key = json.optString("memoryKey", "").trim()
                        val valStr = json.optString("memoryValue", "").trim()
                        if (key.isNotBlank() && valStr.isNotBlank()) {
                            repository.upsertMemory(cat, key, valStr)
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    fun deleteMemory(id: Long) {
        viewModelScope.launch { repository.deleteMemory(id) }
    }

    fun clearAllMemories() {
        viewModelScope.launch { repository.clearMemories() }
    }

    fun clearConversationHistory() {
        viewModelScope.launch { repository.clearHistory() }
    }

    override fun onCleared() {
        super.onCleared()
        voiceEngine.release()
        speechSynthesizer.shutdown()
    }
}
