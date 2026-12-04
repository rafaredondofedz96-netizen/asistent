package com.example.data

import kotlinx.coroutines.flow.Flow

class CarRepository(private val dao: CarDao) {
    val conversations: Flow<List<ConversationEntity>> = dao.getRecentConversations()
    val voiceProfiles: Flow<List<VoiceProfileEntity>> = dao.getAllVoiceProfiles()
    val memories: Flow<List<UserMemoryEntity>> = dao.getAllMemories()
    val commandLogs: Flow<List<CommandLogEntity>> = dao.getRecentCommandLogs()

    suspend fun ensureSeedProfiles() {
        val existing = dao.getAllVoiceProfilesOnce()
        if (existing.isEmpty()) {
            dao.insertVoiceProfile(
                VoiceProfileEntity(
                    name = "Copiloto Natural",
                    pitch = 1.0f,
                    speed = 1.02f,
                    intonation = 1.15f,
                    sampleDescription = "Voz humana cálida, ritmo conversacional natural y pausas expresivas.",
                    characterSummary = "Chaqueta urbana, porte atlético equilibrado y gesticulación atenta",
                    buildType = "ATHLETIC",
                    hairStyle = "SHORT_SIDE",
                    outfitTop = "JACKET",
                    outfitBottom = "JEANS",
                    shoulderRatio = 1.06f,
                    waistRatio = 0.84f,
                    hipRatio = 0.94f,
                    headScale = 1.0f,
                    chromaColorHex = "#00F0D4",
                    chromaMode = "SILHOUETTE",
                    expressiveness = 1.3f,
                    fluidity = 1.15f,
                    avatarScale = 1.0f,
                    isActive = true,
                    learningScore = 91.5f,
                    interactionCount = 12
                )
            )
            dao.insertVoiceProfile(
                VoiceProfileEntity(
                    name = "Noche Silueta",
                    pitch = 0.92f,
                    speed = 0.95f,
                    intonation = 1.0f,
                    sampleDescription = "Voz grave calmada para conducción nocturna sin distracciones.",
                    characterSummary = "Abrigo estilizado nocturno de baja luminosidad",
                    buildType = "SLIM",
                    hairStyle = "BOB",
                    glasses = "ROUND",
                    outfitTop = "BLAZER",
                    outfitBottom = "SUIT_PANTS",
                    shoulderRatio = 0.96f,
                    waistRatio = 0.78f,
                    hipRatio = 0.92f,
                    headScale = 0.98f,
                    chromaColorHex = "#10E88A",
                    chromaMode = "SILHOUETTE",
                    expressiveness = 0.9f,
                    fluidity = 0.95f,
                    avatarScale = 0.9f,
                    isActive = false,
                    learningScore = 88.0f,
                    interactionCount = 5
                )
            )
            dao.insertVoiceProfile(
                VoiceProfileEntity(
                    name = "Deportivo Dinámico",
                    pitch = 1.08f,
                    speed = 1.12f,
                    intonation = 1.3f,
                    sampleDescription = "Voz ágil, directa y enérgica para respuestas rápidas en carretera.",
                    characterSummary = "Sudadera con capucha y gestos rápidos y expresivos",
                    buildType = "ATHLETIC",
                    hairStyle = "LONG_WAVY",
                    hatAccessory = "HEADPHONES",
                    outfitTop = "HOODIE",
                    outfitBottom = "JEANS",
                    shoulderRatio = 1.08f,
                    waistRatio = 0.85f,
                    hipRatio = 0.95f,
                    headScale = 1.02f,
                    chromaColorHex = "#FFB020",
                    chromaMode = "NEON_WIRE",
                    expressiveness = 1.6f,
                    fluidity = 1.45f,
                    avatarScale = 1.08f,
                    isActive = false,
                    learningScore = 94.0f,
                    interactionCount = 8
                )
            )
        }
    }

    suspend fun getRecentConversationsOnce(): List<ConversationEntity> = dao.getRecentConversationsOnce()

    suspend fun addConversation(
        role: String,
        message: String,
        isOffline: Boolean = false,
        intentType: String = "GENERAL"
    ) {
        dao.insertConversation(
            ConversationEntity(
                role = role,
                message = message,
                isOffline = isOffline,
                intentType = intentType
            )
        )
    }

    suspend fun clearHistory() {
        dao.clearConversations()
    }

    suspend fun saveVoiceProfile(profile: VoiceProfileEntity): Long = dao.insertVoiceProfile(profile)

    suspend fun updateVoiceProfile(profile: VoiceProfileEntity) = dao.updateVoiceProfile(profile)

    suspend fun activateProfile(profileId: Long) = dao.activateProfile(profileId)

    suspend fun deleteProfile(profileId: Long) = dao.deleteVoiceProfile(profileId)

    suspend fun upsertMemory(category: String, key: String, value: String, confidence: Float = 0.92f) {
        val existing = dao.findMemoryByKey(key)
        if (existing != null) {
            dao.insertMemory(
                existing.copy(
                    category = category,
                    memoryValue = value,
                    confidence = ((existing.confidence + confidence) / 2f).coerceAtMost(1.0f),
                    updatedAt = System.currentTimeMillis()
                )
            )
        } else {
            dao.insertMemory(
                UserMemoryEntity(
                    category = category,
                    memoryKey = key,
                    memoryValue = value,
                    confidence = confidence
                )
            )
        }
    }

    suspend fun getTopMemoriesOnce(): List<UserMemoryEntity> = dao.getTopMemoriesOnce()

    suspend fun deleteMemory(id: Long) = dao.deleteMemory(id)

    suspend fun clearMemories() = dao.clearMemories()

    suspend fun logCommand(title: String, action: String, success: Boolean) {
        dao.insertCommandLog(CommandLogEntity(commandTitle = title, actionType = action, success = success))
    }
}
