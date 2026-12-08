package com.notifocus.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatActivityEventDao {

    @Insert
    suspend fun insert(event: ChatActivityEventEntity): Long

    @Query("SELECT * FROM chat_activity_events ORDER BY timestamp DESC LIMIT :limit")
    fun observeRecentEvents(limit: Int = 300): Flow<List<ChatActivityEventEntity>>

    @Query("DELETE FROM chat_activity_events WHERE packageName = :packageName AND chatName = :chatName")
    suspend fun deleteForChat(packageName: String, chatName: String)

    @Query("DELETE FROM chat_activity_events WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM chat_activity_events")
    suspend fun deleteAll()
}
