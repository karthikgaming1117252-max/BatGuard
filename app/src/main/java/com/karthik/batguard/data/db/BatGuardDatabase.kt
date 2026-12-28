package com.karthik.batguard.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [MotionEventEntity::class],
    version = 1,
    exportSchema = true
)
abstract class BatGuardDatabase : RoomDatabase() {
    abstract fun motionEventDao(): MotionEventDao

    companion object {
        @Volatile
        private var INSTANCE: BatGuardDatabase? = null

        fun getInstance(context: Context): BatGuardDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    BatGuardDatabase::class.java,
                    "batguard.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
