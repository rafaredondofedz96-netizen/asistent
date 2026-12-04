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
    val intonation: Float = 1.0f,
    val sampleDescription: String = "",
    val photoUri: String = "",
    val avatarStyle: String = "CYAN",
    val isDefault: Boolean = false,
    val learningScore: Float = 85.0f
)

@Entity(tableName = "command_logs")
data class CommandLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val timestamp: Long = System.currentTimeMillis(),
    val commandTitle: String,
    val actionType: String,
    val success: Boolean = true
)
