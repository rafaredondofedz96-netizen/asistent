package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val timestamp: Long = System.currentTimeMillis(),
    val role: String, // "user" or "model"
    val message: String,
    val isOffline: Boolean = false,
    val intentType: String = "GENERAL"
)

@Entity(tableName = "voice_profiles")
data class VoiceProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val pitch: Float = 1.0f,
    val speed: Float = 1.0f,
    val intonation: Float = 1.05f,
    val voiceName: String = "",
    val voiceSamplePath: String = "",
    val sampleDescription: String = "",
    val photoUris: String = "", // Pipe-delimited URIs for multiple human reference photos
    val characterSummary: String = "Silueta humana estándar equilibrada",
    val hairStyle: String = "SHORT", // SHORT, LONG, BOB, CURLY, BALD
    val shoulderRatio: Float = 1.0f,
    val headScale: Float = 1.0f,
    val chromaColorHex: String = "#00F0D4",
    val chromaMode: String = "SILHOUETTE", // SILHOUETTE, PHOTO_AURA, NEON_WIRE
    val expressiveness: Float = 1.2f,
    val fluidity: Float = 1.1f,
    val avatarScale: Float = 1.0f,
    val isActive: Boolean = false,
    val learningScore: Float = 86.0f,
    val interactionCount: Int = 0
) {
    fun photoUriList(): List<String> =
        photoUris.split("|").map { it.trim() }.filter { it.isNotEmpty() }
}

@Entity(tableName = "user_memories")
data class UserMemoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val category: String, // PREFERENCE, ROUTE, MUSIC, STYLE, FACT
    val memoryKey: String,
    val memoryValue: String,
    val confidence: Float = 0.9f,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "command_logs")
data class CommandLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val timestamp: Long = System.currentTimeMillis(),
    val commandTitle: String,
    val actionType: String,
    val success: Boolean = true
)
