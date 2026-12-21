package com.example.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "location_points")
data class LocationPoint(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String,
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float? = null,
    val altitudeMeters: Double? = null,
    val provider: String = "GPS",
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Dao
interface LocationPointDao {
    @Query("SELECT * FROM location_points ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<LocationPoint>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(point: LocationPoint): Long

    @Query("DELETE FROM location_points WHERE id = :id")
    suspend fun deleteById(id: Long)
}
