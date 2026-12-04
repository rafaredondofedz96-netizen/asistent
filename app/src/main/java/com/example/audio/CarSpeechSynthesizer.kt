package com.example.audio

import android.content.Context
import android.os.Build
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
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.cos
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
    private val utteranceTexts = ConcurrentHashMap<String, String>()

    @Volatile
    private var lastRangePulseMs = 0L

    @Volatile
    private var targetRangeEnergy = 0f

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

            override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                val text = utteranceId?.let { utteranceTexts[it] }.orEmpty()
                if (start in 0 until end && end <= text.length) {
                    val word = text.substring(start, end)
                    val vowels = word.count { it.lowercaseChar() in "aeiouáéíóúü" }
                    val hasPunct = word.any { it in ",.;:!?" }
                    val emphasis = when {
                        hasPunct && vowels == 0 -> 0.08f
                        word.length >= 7 || word.any { it in "!?" } -> 0.95f
                        vowels >= 3 -> 0.84f
                        vowels >= 1 -> 0.66f
                        else -> 0.35f
                    }
                    targetRangeEnergy = emphasis
                    lastRangePulseMs = System.currentTimeMillis()
                }
            }

            override fun onDone(utteranceId: String?) {
                utteranceId?.let { utteranceTexts.remove(it) }
                _isSpeaking.value = false
                stopEnergyAnimation()
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                utteranceId?.let { utteranceTexts.remove(it) }
                _isSpeaking.value = false
                stopEnergyAnimation()
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                utteranceId?.let { utteranceTexts.remove(it) }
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
            scope.launch {
                _isSpeaking.value = true
                startEnergyAnimation()
                delay((cleanText.length * 42L).coerceIn(900L, 4500L))
                _isSpeaking.value = false
                stopEnergyAnimation()
            }
            return
        }

        val naturalPitch = if (cleanText.contains("?")) {
            (currentPitch * (1f + 0.06f * currentIntonation)).coerceIn(0.5f, 2.0f)
        } else {
            currentPitch
        }
        tts?.setPitch(naturalPitch)
        tts?.setSpeechRate(currentSpeed)

        val queueMode = if (flushQueue) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
        if (flushQueue) utteranceTexts.clear()
        val params = Bundle()
        val utteranceId = UUID.randomUUID().toString()
        utteranceTexts[utteranceId] = cleanText
        tts?.speak(cleanText, queueMode, params, utteranceId)
    }

    fun stop() {
        utteranceTexts.clear()
        tts?.stop()
        _isSpeaking.value = false
        stopEnergyAnimation()
    }

    private fun startEnergyAnimation() {
        if (pulseJob?.isActive == true) return
        pulseJob = scope.launch {
            var phase = 0f
            var smoothed = 0.35f
            while (isActive && _isSpeaking.value) {
                phase += 0.28f * currentSpeed.coerceIn(0.75f, 1.4f)
                val now = System.currentTimeMillis()
                val rawTarget = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && now - lastRangePulseMs < 320L) {
                    // Real word-synced modulation when TTS onRangeStart is actively firing
                    val ageSec = (now - lastRangePulseMs) / 1000f
                    val syllableOsc = 0.75f + 0.25f * sin(phase * 1.9f)
                    (targetRangeEnergy * syllableOsc * (1f - ageSec * 1.4f)).coerceIn(0.06f, 1.0f)
                } else {
                    // Organic conversational prosody curve with realistic word bursts & micro-pauses
                    val phraseGate = (sin(phase * 0.31f) + 0.55f).coerceIn(0f, 1.2f)
                    val syllableWave = 0.52f + 0.32f * sin(phase * 1.45f) + 0.16f * cos(phase * 2.35f)
                    (phraseGate * syllableWave).coerceIn(0.04f, 0.98f)
                }
                smoothed = smoothed * 0.42f + rawTarget * 0.58f
                _speechEnergy.value = smoothed
                delay(32L)
            }
            _speechEnergy.value = 0f
        }
    }

    private fun stopEnergyAnimation() {
        pulseJob?.cancel()
        pulseJob = null
        targetRangeEnergy = 0f
        _speechEnergy.value = 0f
    }

    fun shutdown() {
        stopEnergyAnimation()
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}
