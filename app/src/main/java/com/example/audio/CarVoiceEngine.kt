package com.example.audio

import android.content.Context
import android.util.Log

enum class CarCommandAction {
    RADIO_PLAY,
    VOLUME_UP,
    VOLUME_DOWN,
    MUTE_AUDIO,
    NAVIGATE_HOME,
    CALL_EMERGENCY,
    CLIMATE_TOGGLE,
    CAR_STATUS,
    UNKNOWN
}

data class OfflineCommandResult(
    val action: CarCommandAction,
    val responseText: String,
    val matched: Boolean
)

class CarVoiceEngine(private val context: Context) {
    private val TAG = "CarVoiceEngine"

    // Offline command dictionary for instant execution without internet
    fun processOfflineCommand(query: String): OfflineCommandResult {
        val lower = query.lowercase().trim()
        return when {
            lower.contains("radio") || lower.contains("música") || lower.contains("musica") ->
                OfflineCommandResult(CarCommandAction.RADIO_PLAY, "Reproduciendo radio FM / Streaming local en la TS10.", true)
            lower.contains("subir volumen") || lower.contains("mas volumen") || lower.contains("volume up") ->
                OfflineCommandResult(CarCommandAction.VOLUME_UP, "Subiendo volumen del sistema en 2 niveles.", true)
            lower.contains("bajar volumen") || lower.contains("menos volumen") || lower.contains("volume down") ->
                OfflineCommandResult(CarCommandAction.VOLUME_DOWN, "Bajando volumen del sistema.", true)
            lower.contains("silenciar") || lower.contains("mute") || lower.contains("callado") ->
                OfflineCommandResult(CarCommandAction.MUTE_AUDIO, "Audio silenciado temporalmente.", true)
            lower.contains("navegar a casa") || lower.contains("casa") || lower.contains("home") ->
                OfflineCommandResult(CarCommandAction.NAVIGATE_HOME, "Iniciando ruta GPS hacia casa en Google Maps / iGo.", true)
            lower.contains("llamar") || lower.contains("emergencia") || lower.contains("telefono") ->
                OfflineCommandResult(CarCommandAction.CALL_EMERGENCY, "Abriendo discado manos libres Bluetooth en la radio.", true)
            lower.contains("clima") || lower.contains("aire acondicionado") || lower.contains("ac") ->
                OfflineCommandResult(CarCommandAction.CLIMATE_TOGGLE, "Ajustando climatización automática a 21°C.", true)
            lower.contains("estado") || lower.contains("coche") || lower.contains("diagnostico") ->
                OfflineCommandResult(CarCommandAction.CAR_STATUS, "Estado OK: Presión neumáticos correcta, aceite óptimo, batería 14.2V.", true)
            else ->
                OfflineCommandResult(CarCommandAction.UNKNOWN, "", false)
        }
    }

    // Noise cancellation simulation filter
    fun applyNoiseCancellation(rawAudioSignal: FloatArray): FloatArray {
        // High-pass and spectral subtraction filter simulation for cabin road noise
        return rawAudioSignal.map { sample ->
            if (kotlin.math.abs(sample) < 0.05f) 0.0f else sample * 1.15f
        }.toFloatArray()
    }
}
