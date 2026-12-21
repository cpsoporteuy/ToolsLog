package com.example.data

import kotlinx.coroutines.flow.Flow

class MeasurementRepository(
    private val dao: MeasurementDao,
    private val locationDao: LocationPointDao
) {
    val allRecords: Flow<List<MeasurementRecord>> = dao.observeAll()
    val allLocations: Flow<List<LocationPoint>> = locationDao.observeAll()

    suspend fun saveMeasurement(record: MeasurementRecord): Long = dao.insert(record)

    suspend fun updateLabelAndNote(id: Long, label: String, note: String) {
        dao.updateLabelAndNote(id = id, label = label.trim(), note = note.trim())
    }

    suspend fun deleteById(id: Long) = dao.deleteById(id)

    suspend fun saveLocationPoint(point: LocationPoint): Long = locationDao.insert(point)

    suspend fun deleteLocationById(id: Long) = locationDao.deleteById(id)
}
