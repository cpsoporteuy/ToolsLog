package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class MeasureMode(val label: String) {
    OBJECT("Objeto"),
    DISTANCE("Distancia")
}

@Entity(tableName = "measurement_records")
data class MeasurementRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String,
    val mode: String, // "OBJECT" or "DISTANCE"
    val value: Double,
    val unit: String, // "mm", "cm", "m", "in"
    val referenceName: String,
    val referenceRealSizeMm: Double,
    val focalLength35mm: Double? = null,
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis()
)
