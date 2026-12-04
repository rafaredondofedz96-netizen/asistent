package com.example.data

import kotlinx.coroutines.flow.Flow

class CarRepository(private val dao: CarDao) {
    val conversations: Flow<List<ConversationEntity>> = dao.getRecentConversations()
    val voiceProfiles: Flow<List<VoiceProfileEntity>> = dao.getAllVoiceProfiles()
    val commandLogs: Flow<List<CommandLogEntity>> = dao.getRecentCommandLogs()

    suspend fun addConversation(role: String, message: String, isOffline: Boolean = false, intentType: String = "GENERAL") {
        dao.insertConversation(ConversationEntity(role = role, message = message, isOffline = isOffline, intentType = intentType))
    }

    suspend fun clearHistory() {
        dao.clearConversations()
    }

    suspend fun saveVoiceProfile(profile: VoiceProfileEntity) {
        dao.insertVoiceProfile(profile)
    }

    suspend fun logCommand(title: String, action: String, success: Boolean) {
        dao.insertCommandLog(CommandLogEntity(commandTitle = title, actionType = action, success = success))
    }
}
