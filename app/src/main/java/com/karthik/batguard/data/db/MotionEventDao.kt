package com.karthik.batguard.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MotionEventDao {
    @Query("SELECT * FROM motion_events ORDER BY timestampMs DESC")
    fun observeAll(): Flow<List<MotionEventEntity>>

    @Query("SELECT * FROM motion_events ORDER BY timestampMs DESC LIMIT 1")
    fun observeLatest(): Flow<MotionEventEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(event: MotionEventEntity): Long

    @Query("DELETE FROM motion_events WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM motion_events")
    suspend fun deleteAll()
}
