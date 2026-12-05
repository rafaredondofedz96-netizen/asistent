package com.example.ai

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions

private const val TAG = "FirebaseBootstrap"

object FirebaseBootstrap {
    @Synchronized
    fun ensureInitialized(context: Context): Boolean {
        val appCtx = context.applicationContext ?: context
        if (FirebaseApp.getApps(appCtx).isNotEmpty()) {
            return true
        }

        val standard = try {
            FirebaseApp.initializeApp(appCtx)
        } catch (e: Exception) {
            Log.w(TAG, "Standard FirebaseApp.initializeApp threw exception", e)
            null
        }
        if (standard != null || FirebaseApp.getApps(appCtx).isNotEmpty()) {
            return true
        }

        // Fallback using bundled Firebase resource identifiers if FirebaseInitProvider did not populate
        return try {
            val appId = readStringResource(appCtx, "fallback_google_app_id")
            val apiKey = readStringResource(appCtx, "fallback_google_api_key")
            val projectId = readStringResource(appCtx, "fallback_project_id")
            val senderId = readStringResource(appCtx, "fallback_gcm_sender_id")
            val bucket = readStringResource(appCtx, "fallback_storage_bucket")

            if (!appId.isNullOrBlank() && !apiKey.isNullOrBlank() && !projectId.isNullOrBlank()) {
                val options = FirebaseOptions.Builder()
                    .setApplicationId(appId)
                    .setApiKey(apiKey)
                    .setProjectId(projectId)
                    .apply {
                        if (!senderId.isNullOrBlank()) setGcmSenderId(senderId)
                        if (!bucket.isNullOrBlank()) setStorageBucket(bucket)
                    }
                    .build()
                FirebaseApp.initializeApp(appCtx, options)
                Log.i(TAG, "FirebaseApp initialized using fallback resource options.")
                FirebaseApp.getApps(appCtx).isNotEmpty()
            } else {
                Log.e(TAG, "Missing fallback Firebase resource strings; cannot initialize FirebaseApp.")
                false
            }
        } catch (e: Exception) {
            Log.e(TAG, "Fallback FirebaseApp initialization failed", e)
            false
        }
    }

    private fun readStringResource(context: Context, name: String): String? {
        val resId = context.resources.getIdentifier(name, "string", context.packageName)
        if (resId == 0) return null
        return context.getString(resId).takeIf { it.isNotBlank() }
    }
}
