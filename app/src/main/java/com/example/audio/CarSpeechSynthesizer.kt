package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import android.os.Build
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.example.ai.FirebaseBootstrap
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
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
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

private const val TAG = "CarSpeechSynthesizer"

data class TtsVoiceOption(
    val id: String,
    val displayName: String,
    val localeTag: String,
    val isGeminiNeural: Boolean = false
)

class CarSpeechSynthesizer(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var tts: TextToSpeech? = null
    private var isReady = false
    private var pulseJob: Job? = null
    private var neuralAudioJob: Job? = null
    private var activeMediaPlayer: MediaPlayer? = null
    private var activeAudioTrack: AudioTrack? = null
    private val utteranceTexts = ConcurrentHashMap<String, String>()

    @Volatile
    private var lastRangePulseMs = 0L

    @Volatile
    private var targetRangeEnergy = 0f

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _isGeneratingAudio = MutableStateFlow(false)
    val isGeneratingAudio: StateFlow<Boolean> = _isGeneratingAudio.asStateFlow()

    private val _speechEnergy = MutableStateFlow(0f)
    val speechEnergy: StateFlow<Float> = _speechEnergy.asStateFlow()

    private val _availableVoices = MutableStateFlow<List<TtsVoiceOption>>(GEMINI_NEURAL_VOICES)
    val availableVoices: StateFlow<List<TtsVoiceOption>> = _availableVoices.asStateFlow()

    private val _audioGenStatus = MutableStateFlow("")
    val audioGenStatus: StateFlow<String> = _audioGenStatus.asStateFlow()

    private var currentPitch = 1.0f
    private var currentSpeed = 1.0f
    private var currentIntonation = 1.1f
    private var selectedVoiceName = "Aoede"
    private var currentVoiceStyle = "Voz humana natural y expresiva en español"

    init {
        tts = TextToSpeech(appContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val engine = tts ?: return@TextToSpeech
                val spanish = Locale("es", "ES")
                val res = engine.setLanguage(spanish)
                if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                    engine.setLanguage(Locale.getDefault())
                }
                isReady = true
                loadVoices(engine)
                applyVoiceSettings(currentPitch, currentSpeed, currentIntonation, selectedVoiceName, currentVoiceStyle)
            } else {
                Log.w(TAG, "System TTS initialization failed with status $status")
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
            val systemVoices = engine.voices.orEmpty()
                .filter { it.locale.language == "es" || it.locale.language == Locale.getDefault().language }
                .sortedBy { it.name }
                .take(6)
                .mapIndexed { idx, voice ->
                    TtsVoiceOption(
                        id = voice.name,
                        displayName = "Sistema ${idx + 1} (Offline)",
                        localeTag = voice.locale.toLanguageTag(),
                        isGeminiNeural = false
                    )
                }
            _availableVoices.value = GEMINI_NEURAL_VOICES + systemVoices
        } catch (e: Exception) {
            Log.w(TAG, "Unable to enumerate TTS voices", e)
            _availableVoices.value = GEMINI_NEURAL_VOICES
        }
    }

    fun applyVoiceSettings(
        pitch: Float,
        speed: Float,
        intonation: Float,
        voiceName: String,
        voiceStyle: String = currentVoiceStyle
    ) {
        currentPitch = pitch.coerceIn(0.5f, 2.0f)
        currentSpeed = speed.coerceIn(0.6f, 1.8f)
        currentIntonation = intonation.coerceIn(0.5f, 2.0f)
        if (voiceName.isNotBlank()) {
            selectedVoiceName = voiceName
        }
        if (voiceStyle.isNotBlank()) {
            currentVoiceStyle = voiceStyle
        }

        val engine = tts ?: return
        if (!isReady) return
        engine.setPitch(currentPitch)
        engine.setSpeechRate(currentSpeed)
        if (selectedVoiceName.isNotBlank() && selectedVoiceName !in GEMINI_VOICE_IDS) {
            try {
                val match = engine.voices?.firstOrNull { it.name == selectedVoiceName }
                if (match != null) {
                    engine.voice = match
                }
            } catch (e: Exception) {
                Log.w(TAG, "Could not apply voice $selectedVoiceName", e)
            }
        }
    }

    /**
     * Synthesizes real neural speech audio via Firebase AI Logic (`gemini-3.1-flash-tts-preview`),
     * matching the analyzed vocal timbre/style from the user's recorded voice sample.
     * Falls back cleanly to Android TextToSpeech when offline or if system offline voice was explicitly selected.
     */
    @OptIn(PublicPreviewAPI::class)
    fun speakWithGeminiAudio(
        text: String,
        voiceNameOverride: String = selectedVoiceName,
        voiceStyleOverride: String = currentVoiceStyle,
        fallbackToSystemTts: Boolean = true,
        onFailureNotice: ((String) -> Unit)? = null
    ) {
        val cleanText = sanitizeForSpeech(text)
        if (cleanText.isEmpty()) return

        val resolvedVoice = voiceNameOverride.ifBlank { selectedVoiceName }.ifBlank { "Aoede" }
        if (resolvedVoice !in GEMINI_VOICE_IDS) {
            speak(cleanText, flushQueue = true)
            return
        }

        stopPlaybackOnly()
        neuralAudioJob = scope.launch {
            _isGeneratingAudio.value = true
            _audioGenStatus.value = "Sintetizando audio vocal con Gemini ($resolvedVoice)..."
            try {
                if (!FirebaseBootstrap.ensureInitialized(appContext)) {
                    throw IllegalStateException("Firebase no inicializado.")
                }
                val audioPart = withTimeout(30_000L) {
                    withContext(Dispatchers.IO) {
                        val model = Firebase.ai.generativeModel(
                            modelName = "gemini-3.1-flash-tts-preview",
                            generationConfig = generationConfig {
                                responseModalities = listOf(ResponseModality.AUDIO)
                                speechConfig = SpeechConfig(
                                    voice = Voice(resolvedVoice),
                                    languageCode = "es-ES"
                                )
                            }
                        )
                        val prompt = buildString {
                            append("Lee exactamente este texto en español con tono natural, siguiendo este estilo vocal: ")
                            append(voiceStyleOverride.ifBlank { "natural y expresivo" })
                            append(" (tono relativo ")
                            append(String.format(Locale.US, "%.2f", currentPitch))
                            append(", ritmo ")
                            append(String.format(Locale.US, "%.2f", currentSpeed))
                            append("): \"")
                            append(cleanText)
                            append("\"")
                        }
                        val resp = model.generateContent(prompt)
                        resp.candidates.firstOrNull()
                            ?.content?.parts?.filterIsInstance<InlineDataPart>()
                            ?.firstOrNull { it.mimeType.startsWith("audio/") }
                            ?: throw IllegalStateException("Gemini TTS no devolvió pista de audio.")
                    }
                }
                _isGeneratingAudio.value = false
                _audioGenStatus.value = "Reproduciendo voz Gemini ($resolvedVoice)"
                playInlineAudioPart(audioPart.inlineData, audioPart.mimeType)
            } catch (e: CancellationException) {
                _isGeneratingAudio.value = false
                throw e
            } catch (e: Exception) {
                _isGeneratingAudio.value = false
                val msg = e.localizedMessage ?: "No se pudo generar el audio con Gemini."
                Log.w(TAG, "Gemini neural TTS failed ($msg)", e)
                val friendly = when {
                    "app check" in msg.lowercase() || "403" in msg ->
                        "Error App Check (403) generando audio IA: $msg"
                    else -> "Audio IA no disponible ($msg)"
                }
                _audioGenStatus.value = friendly
                onFailureNotice?.invoke(friendly)
                if (fallbackToSystemTts) {
                    speak(cleanText, flushQueue = true)
                }
            }
        }
    }

    private suspend fun playInlineAudioPart(bytes: ByteArray, mimeType: String) {
        withContext(Dispatchers.IO) {
            val lowerMime = mimeType.lowercase(Locale.US)
            if ("l16" in lowerMime || "pcm" in lowerMime || "wav" in lowerMime) {
                var sampleRate = extractRateFromMime(lowerMime) ?: 24000
                var pcmOffset = 0
                var pcmLength = bytes.size

                if (bytes.size > 44 &&
                    bytes[0] == 'R'.code.toByte() &&
                    bytes[1] == 'I'.code.toByte() &&
                    bytes[2] == 'F'.code.toByte() &&
                    bytes[3] == 'F'.code.toByte()
                ) {
                    sampleRate = (bytes[24].toInt() and 0xff) or
                        ((bytes[25].toInt() and 0xff) shl 8) or
                        ((bytes[26].toInt() and 0xff) shl 16) or
                        ((bytes[27].toInt() and 0xff) shl 24)
                    pcmOffset = 44
                    pcmLength = bytes.size - 44
                }

                playPcm16WithLipSync(bytes, pcmOffset, pcmLength, sampleRate.coerceIn(8000, 48000))
            } else {
                playCompressedAudioFile(bytes, lowerMime)
            }
        }
    }

    private fun extractRateFromMime(mimeType: String): Int? {
        val match = Regex("rate=(\\d+)").find(mimeType) ?: return null
        return match.groupValues.getOrNull(1)?.toIntOrNull()
    }

    private suspend fun playPcm16WithLipSync(
        data: ByteArray,
        offset: Int,
        length: Int,
        sampleRate: Int
    ) {
        if (length <= 0 || offset + length > data.size) return
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        activeAudioTrack = track
        _isSpeaking.value = true
        try {
            track.play()
            var cursor = offset
            val end = offset + length
            val chunkSize = 2048
            while (currentScopeActive() && cursor < end) {
                val writeLen = minOf(chunkSize, end - cursor)
                val written = track.write(data, cursor, writeLen)
                if (written <= 0) break

                // Compute live RMS energy directly from generated audio waveform for real lip-sync
                var sumSq = 0.0
                var samples = 0
                var i = cursor
                while (i + 1 < cursor + written) {
                    val sample = (data[i].toInt() and 0xff) or (data[i + 1].toInt() shl 8)
                    sumSq += (sample * sample).toDouble()
                    samples++
                    i += 2
                }
                if (samples > 0) {
                    val rms = (sqrt(sumSq / samples).toFloat() / 9500f).coerceIn(0.04f, 1f)
                    _speechEnergy.value = rms
                }
                cursor += written
            }
        } finally {
            _isSpeaking.value = false
            _speechEnergy.value = 0f
            try {
                track.stop()
                track.release()
            } catch (_: Exception) {
            }
            if (activeAudioTrack === track) activeAudioTrack = null
        }
    }

    private suspend fun playCompressedAudioFile(bytes: ByteArray, mimeType: String) {
        val ext = when {
            "mp3" in mimeType || "mpeg" in mimeType -> "mp3"
            "ogg" in mimeType -> "ogg"
            else -> "m4a"
        }
        val tmp = File(appContext.cacheDir, "gemini_tts_${System.currentTimeMillis()}.$ext")
        FileOutputStream(tmp).use { it.write(bytes) }

        val player = MediaPlayer()
        activeMediaPlayer = player
        try {
            player.setDataSource(tmp.absolutePath)
            player.prepare()
            _isSpeaking.value = true
            startEnergyAnimation()
            player.start()
            while (currentScopeActive() && player.isPlaying) {
                delay(40L)
            }
        } finally {
            _isSpeaking.value = false
            stopEnergyAnimation()
            try {
                player.stop()
                player.release()
            } catch (_: Exception) {
            }
            if (activeMediaPlayer === player) activeMediaPlayer = null
            tmp.delete()
        }
    }

    private fun currentScopeActive(): Boolean = neuralAudioJob?.isActive == true

    fun speak(text: String, flushQueue: Boolean = true) {
        val cleanText = sanitizeForSpeech(text)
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

    private fun sanitizeForSpeech(text: String): String = text
        .replace("⚡", "")
        .replace("[Comando Offline TS10]:", "")
        .replace("*", "")
        .trim()

    fun stop() {
        neuralAudioJob?.cancel()
        neuralAudioJob = null
        _isGeneratingAudio.value = false
        stopPlaybackOnly()
    }

    private fun stopPlaybackOnly() {
        utteranceTexts.clear()
        tts?.stop()
        try {
            activeMediaPlayer?.stop()
            activeMediaPlayer?.release()
        } catch (_: Exception) {
        }
        activeMediaPlayer = null
        try {
            activeAudioTrack?.stop()
            activeAudioTrack?.release()
        } catch (_: Exception) {
        }
        activeAudioTrack = null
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
                    val ageSec = (now - lastRangePulseMs) / 1000f
                    val syllableOsc = 0.75f + 0.25f * sin(phase * 1.9f)
                    (targetRangeEnergy * syllableOsc * (1f - ageSec * 1.4f)).coerceIn(0.06f, 1.0f)
                } else {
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
        stop()
        tts?.stop()
        tts?.shutdown()
        tts = null
    }

    companion object {
        val GEMINI_NEURAL_VOICES = listOf(
            TtsVoiceOption("Aoede", "Aoede · Femenina Cálida (Gemini)", "es-ES", isGeminiNeural = true),
            TtsVoiceOption("Kore", "Kore · Femenina Clara (Gemini)", "es-ES", isGeminiNeural = true),
            TtsVoiceOption("Zephyr", "Zephyr · Femenina Expresiva (Gemini)", "es-ES", isGeminiNeural = true),
            TtsVoiceOption("Leda", "Leda · Femenina Suave (Gemini)", "es-ES", isGeminiNeural = true),
            TtsVoiceOption("Puck", "Puck · Masculina Natural (Gemini)", "es-ES", isGeminiNeural = true),
            TtsVoiceOption("Charon", "Charon · Masculina Grave (Gemini)", "es-ES", isGeminiNeural = true),
            TtsVoiceOption("Fenrir", "Fenrir · Masculina Enérgica (Gemini)", "es-ES", isGeminiNeural = true),
            TtsVoiceOption("Orus", "Orus · Masculina Serena (Gemini)", "es-ES", isGeminiNeural = true)
        )

        val GEMINI_VOICE_IDS: Set<String> = GEMINI_NEURAL_VOICES.map { it.id }.toSet()
    }
}
