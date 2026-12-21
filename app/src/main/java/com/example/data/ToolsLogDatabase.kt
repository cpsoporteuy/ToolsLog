package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [MeasurementRecord::class, LocationPoint::class],
    version = 1,
    exportSchema = false
)
abstract class ToolsLogDatabase : RoomDatabase() {
    abstract fun measurementDao(): MeasurementDao
    abstract fun locationPointDao(): LocationPointDao

    companion object {
        @Volatile
        private var instance: ToolsLogDatabase? = null

        fun getInstance(context: Context): ToolsLogDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    ToolsLogDatabase::class.java,
                    "toolslog_history.db"
                ).build().also { instance = it }
            }
        }
    }
}
