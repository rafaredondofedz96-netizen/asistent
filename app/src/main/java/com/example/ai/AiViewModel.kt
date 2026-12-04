package com.example.ai

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.CarVoiceEngine
import com.example.data.CarDatabase
import com.example.data.CarRepository
import com.example.data.VoiceProfileEntity
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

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

class AiViewModel(application: Application) : AndroidViewModel(application) {
    private val database = CarDatabase.getDatabase(application)
    val repository = CarRepository(database.carDao())
    val voiceEngine = CarVoiceEngine(application)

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

    val commandLogs = repository.commandLogs.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    private val _avatarState = MutableStateFlow("LISTENING") // LISTENING, THINKING, SPEAKING, DRIVING
    val avatarState: StateFlow<String> = _avatarState.asStateFlow()

    private val _noiseCancellationEnabled = MutableStateFlow(true)
    val noiseCancellationEnabled: StateFlow<Boolean> = _noiseCancellationEnabled.asStateFlow()

    private val _currentVoicePitch = MutableStateFlow(1.0f)
    val currentVoicePitch: StateFlow<Float> = _currentVoicePitch.asStateFlow()

    private val _chromaColorHex = MutableStateFlow("#00FFCC")
    val chromaColorHex: StateFlow<String> = _chromaColorHex.asStateFlow()

    fun setAvatarState(state: String) {
        _avatarState.value = state
    }

    fun toggleNoiseCancellation() {
        _noiseCancellationEnabled.value = !_noiseCancellationEnabled.value
    }

    fun updateVoicePitch(pitch: Float) {
        _currentVoicePitch.value = pitch
    }

    fun setChromaColor(hex: String) {
        _chromaColorHex.value = hex
    }

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryModel by lazy {
        createModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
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

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    fun sendCommand(userInput: String) {
        if (userInput.isBlank()) return

        viewModelScope.launch {
            _avatarState.value = "THINKING"
            repository.addConversation("user", userInput, isOffline = false)

            val offlineRes = voiceEngine.processOfflineCommand(userInput)
            if (offlineRes.matched) {
                val reply = "⚡ [Comando Offline TS10]: ${offlineRes.responseText}"
                repository.addConversation("model", reply, isOffline = true, intentType = offlineRes.action.name)
                repository.logCommand(userInput, offlineRes.action.name, true)
                _uiState.value = UiState.Success(reply)
                _avatarState.value = "SPEAKING"
                return@launch
            }

            _uiState.value = UiState.Loading
            try {
                val fullText = runWithFallback { model ->
                    val accumulatedText = StringBuilder()
                    val chat = model.startChat()
                    chat.sendMessageStream("Asistente de radio TS10 en coche. Conductor pregunta: $userInput").collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            accumulatedText.append(delta)
                            _uiState.value = UiState.Streaming(accumulatedText.toString())
                            _avatarState.value = "SPEAKING"
                        }
                    }
                    accumulatedText.toString()
                }

                if (fullText.isNotBlank()) {
                    repository.addConversation("model", fullText, isOffline = false, intentType = "AI_GEMINI")
                    repository.logCommand(userInput, "AI_QUERY", true)
                    _uiState.value = UiState.Success(fullText)
                    _avatarState.value = "SPEAKING"
                } else {
                    _uiState.value = UiState.Error("Respuesta vacía del asistente.")
                    _avatarState.value = "LISTENING"
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI request timed out, falling back to offline mode", e)
                handleOfflineFallback(userInput, "Tiempo de espera agotado. Modo offline activado.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI request failed", e)
                handleOfflineFallback(userInput, "Sin conexión a internet. Procesando localmente con privacidad.")
            }
        }
    }

    private suspend fun handleOfflineFallback(userInput: String, reason: String) {
        val fallbackMsg = "$reason — Asistente TS10 operando con base de datos local y comandos offline."
        repository.addConversation("model", fallbackMsg, isOffline = true, intentType = "OFFLINE_FALLBACK")
        repository.logCommand(userInput, "OFFLINE_FALLBACK", false)
        _uiState.value = UiState.Success(fallbackMsg)
        _avatarState.value = "SPEAKING"
    }

    fun saveNewVoiceProfile(name: String, pitch: Float, speed: Float, intonation: Float, photoUri: String, avatarStyle: String) {
        viewModelScope.launch {
            repository.saveVoiceProfile(
                VoiceProfileEntity(
                    name = name,
                    pitch = pitch,
                    speed = speed,
                    intonation = intonation,
                    sampleDescription = "Perfil con avatar personalizado a partir de foto",
                    photoUri = photoUri,
                    avatarStyle = avatarStyle,
                    learningScore = 95.2f
                )
            )
        }
    }
}
