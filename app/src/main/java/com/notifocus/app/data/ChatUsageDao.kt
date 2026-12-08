package com.notifocus.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatUsageDao {

    @Query(
        """
        SELECT packageName, appName, chatName,
               SUM(durationMs) AS totalDurationMs,
               SUM(sessionCount) AS totalSessions,
               MAX(lastActiveAt) AS lastActiveAt
        FROM chat_usage_daily
        WHERE dateKey >= :startDateKey
        GROUP BY packageName, appName, chatName
        ORDER BY totalDurationMs DESC
        """
    )
    fun observeUsageSince(startDateKey: String): Flow<List<ChatUsageSummary>>

    @Query(
        """
        SELECT packageName, appName, chatName,
               SUM(durationMs) AS totalDurationMs,
               SUM(sessionCount) AS totalSessions,
               MAX(lastActiveAt) AS lastActiveAt
        FROM chat_usage_daily
        GROUP BY packageName, appName, chatName
        ORDER BY totalDurationMs DESC
        """
    )
    fun observeAllUsage(): Flow<List<ChatUsageSummary>>

    @Query(
        """
        SELECT * FROM chat_usage_daily
        WHERE dateKey = :dateKey AND packageName = :packageName AND chatName = :chatName
        LIMIT 1
        """
    )
    suspend fun findByKey(
        dateKey: String,
        packageName: String,
        chatName: String
    ): ChatUsageDailyEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entity: ChatUsageDailyEntity): Long

    @Query(
        """
        UPDATE chat_usage_daily
        SET durationMs = durationMs + :deltaMs,
            sessionCount = sessionCount + :sessionDelta,
            lastActiveAt = :now
        WHERE dateKey = :dateKey AND packageName = :packageName AND chatName = :chatName
        """
    )
    suspend fun addDuration(
        dateKey: String,
        packageName: String,
        chatName: String,
        deltaMs: Long,
        sessionDelta: Int,
        now: Long
    )

    @Transaction
    suspend fun recordUsage(
        dateKey: String,
        packageName: String,
        appName: String,
        chatName: String,
        deltaMs: Long,
        isNewSession: Boolean,
        now: Long
    ) {
        val existing = findByKey(dateKey, packageName, chatName)
        if (existing == null) {
            insert(
                ChatUsageDailyEntity(
                    dateKey = dateKey,
                    packageName = packageName,
                    appName = appName,
                    chatName = chatName,
                    durationMs = deltaMs,
                    sessionCount = if (isNewSession) 1 else 0,
                    lastActiveAt = now
                )
            )
        } else {
            addDuration(
                dateKey = dateKey,
                packageName = packageName,
                chatName = chatName,
                deltaMs = deltaMs,
                sessionDelta = if (isNewSession) 1 else 0,
                now = now
            )
        }
    }

    @Query("DELETE FROM chat_usage_daily WHERE packageName = :packageName AND chatName = :chatName")
    suspend fun deleteChat(packageName: String, chatName: String)

    @Query("DELETE FROM chat_usage_daily")
    suspend fun deleteAll()
}
