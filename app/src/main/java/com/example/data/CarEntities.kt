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
    val photoUris: String = "", // Pipe-delimited reference photo URIs
    val generatedSpritePath: String = "", // Primary thumbnail/idle studio portrait JPEG
    val rigMetadataJson: String = "", // Legacy metadata field
    val avatarFramePaths: String = "", // Pipe-delimited synchronized AI frames: idle|talkMid|talkHigh|blink
    val avatarTalkingVideoPath: String = "", // Optional MP4 path
    val avatarIdleVideoPath: String = "",
    val videoModelUsed: String = "",
    val characterSummary: String = "Silueta humana anatómica equilibrada",
    val buildType: String = "AVERAGE", // SLIM, ATHLETIC, CURVY, BROAD, AVERAGE
    val hairStyle: String = "SHORT_SIDE", // SHORT_SIDE, SPIKY, BUZZ, LONG_STRAIGHT, LONG_WAVY, PONYTAIL, BUN, BOB, AFRO_CURLY, BALD
    val facialHair: String = "NONE", // NONE, STUBBLE, BEARD, GOATEE
    val glasses: String = "NONE", // NONE, RECTANGULAR, ROUND, AVIATOR
    val hatAccessory: String = "NONE", // NONE, CAP, BEANIE, HEADPHONES
    val outfitTop: String = "JACKET", // TSHIRT, JACKET, HOODIE, BLAZER, DRESS_TOP
    val outfitBottom: String = "JEANS", // JEANS, SHORTS, SKIRT, SUIT_PANTS, DRESS
    val shoulderRatio: Float = 1.0f,
    val waistRatio: Float = 0.85f,
    val hipRatio: Float = 0.95f,
    val headScale: Float = 1.0f,
    val chromaColorHex: String = "#00F0D4",
    val chromaMode: String = "AI_MOTION_AVATAR", // AI_MOTION_AVATAR, SILHOUETTE, NEON_WIRE
    val expressiveness: Float = 1.25f,
    val fluidity: Float = 1.15f,
    val avatarScale: Float = 1.0f,
    val isActive: Boolean = false,
    val learningScore: Float = 86.0f,
    val interactionCount: Int = 0
) {
    fun photoUriList(): List<String> =
        photoUris.split("|").map { it.trim() }.filter { it.isNotEmpty() }

    fun avatarFrameList(): List<String> =
        avatarFramePaths.split("|").map { it.trim() }.filter { it.isNotEmpty() }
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
