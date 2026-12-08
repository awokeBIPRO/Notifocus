package com.notifocus.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface WellbeingDao {

    // --- App Usage Daily ---
    @Query(
        """
        SELECT packageName, appName,
               SUM(durationMs) AS totalDurationMs,
               SUM(launchCount) AS totalLaunches,
               MAX(lastUsedAt) AS lastUsedAt
        FROM app_usage_daily
        WHERE dateKey >= :startDateKey
        GROUP BY packageName, appName
        ORDER BY totalDurationMs DESC
        """
    )
    fun observeAppUsageSince(startDateKey: String): Flow<List<AppUsageSummary>>

    @Query(
        """
        SELECT packageName, appName,
               SUM(durationMs) AS totalDurationMs,
               SUM(launchCount) AS totalLaunches,
               MAX(lastUsedAt) AS lastUsedAt
        FROM app_usage_daily
        GROUP BY packageName, appName
        ORDER BY totalDurationMs DESC
        """
    )
    fun observeAllAppUsage(): Flow<List<AppUsageSummary>>

    @Query(
        """
        SELECT * FROM app_usage_daily
        WHERE dateKey = :dateKey AND packageName = :packageName
        LIMIT 1
        """
    )
    suspend fun findAppUsageByKey(dateKey: String, packageName: String): AppUsageDailyEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAppUsage(entity: AppUsageDailyEntity): Long

    @Query(
        """
        UPDATE app_usage_daily
        SET durationMs = durationMs + :deltaMs,
            launchCount = launchCount + :launchDelta,
            lastUsedAt = :now
        WHERE dateKey = :dateKey AND packageName = :packageName
        """
    )
    suspend fun addAppDuration(
        dateKey: String,
        packageName: String,
        deltaMs: Long,
        launchDelta: Int,
        now: Long
    )

    @Transaction
    suspend fun recordAppUsage(
        dateKey: String,
        packageName: String,
        appName: String,
        deltaMs: Long,
        isNewLaunch: Boolean,
        now: Long
    ) {
        val existing = findAppUsageByKey(dateKey, packageName)
        if (existing == null) {
            insertAppUsage(
                AppUsageDailyEntity(
                    dateKey = dateKey,
                    packageName = packageName,
                    appName = appName,
                    durationMs = deltaMs,
                    launchCount = if (isNewLaunch) 1 else 0,
                    lastUsedAt = now
                )
            )
        } else {
            addAppDuration(
                dateKey = dateKey,
                packageName = packageName,
                deltaMs = deltaMs,
                launchDelta = if (isNewLaunch) 1 else 0,
                now = now
            )
        }
    }

    // --- App Sessions (Open -> Close log) ---
    @Insert
    suspend fun insertAppSession(session: AppSessionEntity): Long

    @Query(
        """
        UPDATE app_sessions
        SET closedAt = :closedAt, durationMs = :durationMs
        WHERE id = :id
        """
    )
    suspend fun updateAppSessionEnd(id: Long, closedAt: Long, durationMs: Long)

    @Query("SELECT * FROM app_sessions ORDER BY openedAt DESC LIMIT :limit")
    fun observeRecentAppSessions(limit: Int = 300): Flow<List<AppSessionEntity>>

    @Query(
        """
        SELECT hourOfDay, SUM(durationMs) AS totalDurationMs
        FROM app_sessions
        WHERE dateKey >= :startDateKey
        GROUP BY hourOfDay
        ORDER BY hourOfDay ASC
        """
    )
    fun observeHourlyUsageSince(startDateKey: String): Flow<List<HourlyUsageBucket>>

    @Query(
        """
        SELECT hourOfDay, SUM(durationMs) AS totalDurationMs
        FROM app_sessions
        GROUP BY hourOfDay
        ORDER BY hourOfDay ASC
        """
    )
    fun observeAllHourlyUsage(): Flow<List<HourlyUsageBucket>>

    // --- Device Unlocks & Screen Events ---
    @Insert
    suspend fun insertDeviceEvent(event: DeviceUnlockEntity): Long

    @Query(
        """
        SELECT COUNT(*) FROM device_unlock_events
        WHERE eventType = 'UNLOCK' AND dateKey >= :startDateKey
        """
    )
    fun observeUnlockCountSince(startDateKey: String): Flow<Int>

    @Query("SELECT COUNT(*) FROM device_unlock_events WHERE eventType = 'UNLOCK'")
    fun observeTotalUnlockCount(): Flow<Int>

    @Query("SELECT * FROM device_unlock_events ORDER BY timestamp DESC LIMIT :limit")
    fun observeRecentDeviceEvents(limit: Int = 200): Flow<List<DeviceUnlockEntity>>

    // --- Notification Stats Daily ---
    @Query(
        """
        SELECT packageName, appName,
               SUM(receivedCount) AS totalReceived,
               SUM(clearedCount) AS totalCleared,
               MAX(lastReceivedAt) AS lastReceivedAt
        FROM notification_stats_daily
        WHERE dateKey >= :startDateKey
        GROUP BY packageName, appName
        ORDER BY totalReceived DESC
        """
    )
    fun observeNotificationStatsSince(startDateKey: String): Flow<List<NotificationAppSummary>>

    @Query(
        """
        SELECT packageName, appName,
               SUM(receivedCount) AS totalReceived,
               SUM(clearedCount) AS totalCleared,
               MAX(lastReceivedAt) AS lastReceivedAt
        FROM notification_stats_daily
        GROUP BY packageName, appName
        ORDER BY totalReceived DESC
        """
    )
    fun observeAllNotificationStats(): Flow<List<NotificationAppSummary>>

    @Query(
        """
        SELECT * FROM notification_stats_daily
        WHERE dateKey = :dateKey AND packageName = :packageName
        LIMIT 1
        """
    )
    suspend fun findNotificationStatByKey(dateKey: String, packageName: String): NotificationStatsDailyEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertNotificationStat(entity: NotificationStatsDailyEntity): Long

    @Query(
        """
        UPDATE notification_stats_daily
        SET receivedCount = receivedCount + :receivedDelta,
            clearedCount = clearedCount + :clearedDelta,
            lastReceivedAt = :now
        WHERE dateKey = :dateKey AND packageName = :packageName
        """
    )
    suspend fun addNotificationCount(
        dateKey: String,
        packageName: String,
        receivedDelta: Int,
        clearedDelta: Int,
        now: Long
    )

    @Transaction
    suspend fun recordNotification(
        dateKey: String,
        packageName: String,
        appName: String,
        wasCleared: Boolean,
        now: Long
    ) {
        val existing = findNotificationStatByKey(dateKey, packageName)
        if (existing == null) {
            insertNotificationStat(
                NotificationStatsDailyEntity(
                    dateKey = dateKey,
                    packageName = packageName,
                    appName = appName,
                    receivedCount = 1,
                    clearedCount = if (wasCleared) 1 else 0,
                    lastReceivedAt = now
                )
            )
        } else {
            addNotificationCount(
                dateKey = dateKey,
                packageName = packageName,
                receivedDelta = 1,
                clearedDelta = if (wasCleared) 1 else 0,
                now = now
            )
        }
    }

    @Query("DELETE FROM app_usage_daily")
    suspend fun clearAppUsageDaily()

    @Query("DELETE FROM app_sessions")
    suspend fun clearAppSessions()

    @Query("DELETE FROM device_unlock_events")
    suspend fun clearDeviceEvents()

    @Query("DELETE FROM notification_stats_daily")
    suspend fun clearNotificationStats()

    @Transaction
    suspend fun clearAllWellbeingData() {
        clearAppUsageDaily()
        clearAppSessions()
        clearDeviceEvents()
        clearNotificationStats()
    }
}
