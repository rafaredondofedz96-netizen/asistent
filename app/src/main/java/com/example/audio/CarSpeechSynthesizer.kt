package com.example.audio

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID
import kotlin.math.sin

private const val TAG = "CarSpeechSynthesizer"

data class TtsVoiceOption(
    val id: String,
    val displayName: String,
    val localeTag: String
)

class CarSpeechSynthesizer(context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var tts: TextToSpeech? = null
    private var isReady = false
    private var pulseJob: Job? = null

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _speechEnergy = MutableStateFlow(0f)
    val speechEnergy: StateFlow<Float> = _speechEnergy.asStateFlow()

    private val _availableVoices = MutableStateFlow<List<TtsVoiceOption>>(emptyList())
    val availableVoices: StateFlow<List<TtsVoiceOption>> = _availableVoices.asStateFlow()

    private var currentPitch = 1.0f
    private var currentSpeed = 1.0f
    private var currentIntonation = 1.1f
    private var selectedVoiceName = ""

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val engine = tts ?: return@TextToSpeech
                val spanish = Locale("es", "ES")
                val res = engine.setLanguage(spanish)
                if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                    engine.setLanguage(Locale.getDefault())
                }
                isReady = true
                loadVoices(engine)
                applyVoiceSettings(currentPitch, currentSpeed, currentIntonation, selectedVoiceName)
            } else {
                Log.w(TAG, "TTS initialization failed with status $status")
            }
        }

        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                _isSpeaking.value = true
                startEnergyAnimation()
            }

            override fun onDone(utteranceId: String?) {
                _isSpeaking.value = false
                stopEnergyAnimation()
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                _isSpeaking.value = false
                stopEnergyAnimation()
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                _isSpeaking.value = false
                stopEnergyAnimation()
            }
        })
    }

    private fun loadVoices(engine: TextToSpeech) {
        try {
            val voices = engine.voices.orEmpty()
                .filter { it.locale.language == "es" || it.locale.language == Locale.getDefault().language }
                .sortedBy { it.name }
                .take(12)
                .mapIndexed { idx, voice ->
                    val tag = if (voice.isNetworkConnectionRequired) "Neural" else "Offline"
                    TtsVoiceOption(
                        id = voice.name,
                        displayName = "Voz ${idx + 1} (${voice.locale.displayLanguage} · $tag)",
                        localeTag = voice.locale.toLanguageTag()
                    )
                }
            _availableVoices.value = voices
        } catch (e: Exception) {
            Log.w(TAG, "Unable to enumerate TTS voices", e)
        }
    }

    fun applyVoiceSettings(pitch: Float, speed: Float, intonation: Float, voiceName: String) {
        currentPitch = pitch.coerceIn(0.5f, 2.0f)
        currentSpeed = speed.coerceIn(0.6f, 1.8f)
        currentIntonation = intonation.coerceIn(0.5f, 2.0f)
        selectedVoiceName = voiceName

        val engine = tts ?: return
        if (!isReady) return
        engine.setPitch(currentPitch)
        engine.setSpeechRate(currentSpeed)
        if (voiceName.isNotBlank()) {
            try {
                val match = engine.voices?.firstOrNull { it.name == voiceName }
                if (match != null) {
                    engine.voice = match
                }
            } catch (e: Exception) {
                Log.w(TAG, "Could not apply voice $voiceName", e)
            }
        }
    }

    fun speak(text: String, flushQueue: Boolean = true) {
        val cleanText = text
            .replace("⚡", "")
            .replace("[Comando Offline TS10]:", "")
            .replace("*", "")
            .trim()
        if (cleanText.isEmpty()) return

        if (!isReady) {
            // Brief simulated mouth cadence fallback if TTS engine isn't initialized in container
            scope.launch {
                _isSpeaking.value = true
                startEnergyAnimation()
                delay((cleanText.length * 42L).coerceIn(900L, 4500L))
                _isSpeaking.value = false
                stopEnergyAnimation()
            }
            return
        }

        // Dynamic natural prosody modulation based on intonation and punctuation
        val naturalPitch = if (cleanText.contains("?")) {
            (currentPitch * (1f + 0.06f * currentIntonation)).coerceIn(0.5f, 2.0f)
        } else {
            currentPitch
        }
        tts?.setPitch(naturalPitch)
        tts?.setSpeechRate(currentSpeed)

        val queueMode = if (flushQueue) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
        val params = Bundle()
        val utteranceId = UUID.randomUUID().toString()
        tts?.speak(cleanText, queueMode, params, utteranceId)
    }

    fun stop() {
        tts?.stop()
        _isSpeaking.value = false
        stopEnergyAnimation()
    }

    private fun startEnergyAnimation() {
        if (pulseJob?.isActive == true) return
        pulseJob = scope.launch {
            var phase = 0f
            while (isActive && _isSpeaking.value) {
                phase += 0.35f
                val syllable = (0.5f + 0.45f * sin(phase) * sin(phase * 0.43f)).coerceIn(0.15f, 1.0f)
                _speechEnergy.value = syllable
                delay(45L)
            }
            _speechEnergy.value = 0f
        }
    }

    private fun stopEnergyAnimation() {
        pulseJob?.cancel()
        pulseJob = null
        _speechEnergy.value = 0f
    }

    fun shutdown() {
        stopEnergyAnimation()
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}
