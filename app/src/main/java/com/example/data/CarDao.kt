package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface CarDao {
    @Query("SELECT * FROM conversations ORDER BY timestamp DESC LIMIT 60")
    fun getRecentConversations(): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations ORDER BY timestamp DESC LIMIT 12")
    suspend fun getRecentConversationsOnce(): List<ConversationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertConversation(conversation: ConversationEntity)

    @Query("DELETE FROM conversations")
    suspend fun clearConversations()

    @Query("SELECT * FROM voice_profiles ORDER BY isActive DESC, id ASC")
    fun getAllVoiceProfiles(): Flow<List<VoiceProfileEntity>>

    @Query("SELECT * FROM voice_profiles")
    suspend fun getAllVoiceProfilesOnce(): List<VoiceProfileEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVoiceProfile(profile: VoiceProfileEntity): Long

    @Update
    suspend fun updateVoiceProfile(profile: VoiceProfileEntity)

    @Query("UPDATE voice_profiles SET isActive = 0")
    suspend fun clearActiveProfiles()

    @Query("UPDATE voice_profiles SET isActive = 1 WHERE id = :profileId")
    suspend fun setProfileActiveById(profileId: Long)

    @Transaction
    suspend fun activateProfile(profileId: Long) {
        clearActiveProfiles()
        setProfileActiveById(profileId)
    }

    @Query("DELETE FROM voice_profiles WHERE id = :profileId")
    suspend fun deleteVoiceProfile(profileId: Long)

    @Query("SELECT * FROM user_memories ORDER BY updatedAt DESC LIMIT 50")
    fun getAllMemories(): Flow<List<UserMemoryEntity>>

    @Query("SELECT * FROM user_memories ORDER BY updatedAt DESC LIMIT 20")
    suspend fun getTopMemoriesOnce(): List<UserMemoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMemory(memory: UserMemoryEntity)

    @Query("SELECT * FROM user_memories WHERE LOWER(memoryKey) = LOWER(:key) LIMIT 1")
    suspend fun findMemoryByKey(key: String): UserMemoryEntity?

    @Query("DELETE FROM user_memories WHERE id = :id")
    suspend fun deleteMemory(id: Long)

    @Query("DELETE FROM user_memories")
    suspend fun clearMemories()

    @Query("SELECT * FROM command_logs ORDER BY timestamp DESC LIMIT 30")
    fun getRecentCommandLogs(): Flow<List<CommandLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCommandLog(log: CommandLogEntity)
}
