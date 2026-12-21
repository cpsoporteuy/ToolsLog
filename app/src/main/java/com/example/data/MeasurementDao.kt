package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MeasurementDao {
    @Query("SELECT * FROM measurement_records ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<MeasurementRecord>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(record: MeasurementRecord): Long

    @Query("UPDATE measurement_records SET note = :note, label = :label WHERE id = :id")
    suspend fun updateLabelAndNote(id: Long, label: String, note: String)

    @Query("DELETE FROM measurement_records WHERE id = :id")
    suspend fun deleteById(id: Long)
}
