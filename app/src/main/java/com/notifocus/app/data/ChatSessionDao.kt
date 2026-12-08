package com.notifocus.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatSessionDao {

    @Insert
    suspend fun insert(session: ChatSessionEntity): Long

    @Query(
        """
        UPDATE chat_sessions
        SET closedAt = :closedAt, durationMs = :durationMs
        WHERE id = :id
        """
    )
    suspend fun updateSessionEnd(id: Long, closedAt: Long, durationMs: Long)

    @Query("SELECT * FROM chat_sessions ORDER BY openedAt DESC LIMIT :limit")
    fun observeRecentSessions(limit: Int = 250): Flow<List<ChatSessionEntity>>

    @Query(
        """
        SELECT * FROM chat_sessions
        WHERE packageName = :packageName AND chatName = :chatName
        ORDER BY openedAt DESC
        LIMIT :limit
        """
    )
    fun observeSessionsForChat(
        packageName: String,
        chatName: String,
        limit: Int = 100
    ): Flow<List<ChatSessionEntity>>

    @Query("DELETE FROM chat_sessions WHERE packageName = :packageName AND chatName = :chatName")
    suspend fun deleteForChat(packageName: String, chatName: String)

    @Query("DELETE FROM chat_sessions WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM chat_sessions")
    suspend fun deleteAll()
}
