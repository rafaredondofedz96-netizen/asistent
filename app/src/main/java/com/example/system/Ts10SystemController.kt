package com.example.system

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent

private const val TAG = "Ts10SystemController"

class Ts10SystemController(private val context: Context) {

    private val audioManager: AudioManager?
        get() = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    fun adjustVolume(raise: Boolean): String {
        val am = audioManager ?: return "Control de audio no disponible."
        val direction = if (raise) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
        val current = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val pct = (current * 100) / max
        return if (raise) "Volumen subido al $pct%." else "Volumen bajado al $pct%."
    }

    fun toggleMute(mute: Boolean): String {
        val am = audioManager ?: return "Control de audio no disponible."
        val direction = if (mute) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
        return if (mute) "Audio de la radio silenciado." else "Audio restaurado."
    }

    fun sendMediaKey(keyCode: Int): Boolean {
        val am = audioManager ?: return false
        return try {
            val now = SystemClock.uptimeMillis()
            am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
            am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to dispatch media key $keyCode", e)
            false
        }
    }

    fun launchNavigation(destination: String): String {
        val encoded = Uri.encode(destination)
        val navIntent = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$encoded")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val geoFallback = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$encoded")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(navIntent)
            "Iniciando ruta GPS hacia $destination."
        } catch (_: Exception) {
            try {
                context.startActivity(geoFallback)
                "Abriendo mapa hacia $destination."
            } catch (e: Exception) {
                Log.w(TAG, "No navigation app installed", e)
                "No encontré una app de mapas instalada para ir a $destination."
            }
        }
    }

    fun openDialer(phoneQuery: String = ""): String {
        return try {
            val uri = if (phoneQuery.any { it.isDigit() }) {
                Uri.parse("tel:${phoneQuery.filter { it.isDigit() || it == '+' }}")
            } else {
                Uri.parse("tel:")
            }
            val intent = Intent(Intent.ACTION_DIAL, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            "Abriendo marcador Bluetooth de la TS10."
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open dialer", e)
            "No se pudo abrir el teléfono."
        }
    }

    fun launchAppByName(spokenAppName: String): String {
        val query = spokenAppName.lowercase().trim()
        if (query.isBlank()) return "Dime qué aplicación quieres abrir."

        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        return try {
            val apps = pm.queryIntentActivities(mainIntent, PackageManager.MATCH_ALL)
            val match = apps.firstOrNull { resolveInfo ->
                val label = resolveInfo.loadLabel(pm).toString().lowercase()
                label.contains(query) || query.contains(label)
            }
            if (match != null) {
                val launchIntent = pm.getLaunchIntentForPackage(match.activityInfo.packageName)?.apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (launchIntent != null) {
                    context.startActivity(launchIntent)
                    "Abriendo ${match.loadLabel(pm)}."
                } else {
                    "No pude iniciar ${match.loadLabel(pm)}."
                }
            } else {
                "No encontré la aplicación $spokenAppName instalada en la radio."
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch app $spokenAppName", e)
            "Error al intentar abrir $spokenAppName."
        }
    }

    fun openDefaultAssistantSettings() {
        val intent = Intent(Settings.ACTION_VOICE_INPUT_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            try {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
            } catch (e: Exception) {
                Log.e(TAG, "Could not open assistant settings", e)
            }
        }
    }
}
