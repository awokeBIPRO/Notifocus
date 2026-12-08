package com.notifocus.app.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ClearedLogDao {
    @Query("SELECT * FROM cleared_logs ORDER BY clearedAt DESC")
    fun observeAll(): Flow<List<ClearedLogEntity>>

    @Query("SELECT COUNT(*) FROM cleared_logs")
    fun observeTotalCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(log: ClearedLogEntity): Long

    @Delete
    suspend fun delete(log: ClearedLogEntity)

    @Query("DELETE FROM cleared_logs")
    suspend fun deleteAll()
}
