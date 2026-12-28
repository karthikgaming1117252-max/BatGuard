package com.karthik.batguard.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "motion_events")
data class MotionEventEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val timestampMs: Long,
    val motionScore: Double,
    val frequencyHz: Int,
    val sensitivity: Float,
    val photoPath: String? = null
)
