package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.LocationPoint
import com.example.data.MeasurementRecord
import com.example.data.MeasurementRepository
import com.example.data.ToolsLogDatabase
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ToolsLogViewModel(application: Application) : AndroidViewModel(application) {
    private val db = ToolsLogDatabase.getInstance(application)
    private val repository = MeasurementRepository(db.measurementDao(), db.locationPointDao())

    val measurements: StateFlow<List<MeasurementRecord>> = repository.allRecords
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val savedLocations: StateFlow<List<LocationPoint>> = repository.allLocations
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    fun saveMeasurement(record: MeasurementRecord) {
        viewModelScope.launch {
            repository.saveMeasurement(record)
        }
    }

    fun updateMeasurementNote(id: Long, label: String, note: String) {
        viewModelScope.launch {
            repository.updateLabelAndNote(id, label, note)
        }
    }

    fun deleteMeasurement(id: Long) {
        viewModelScope.launch {
            repository.deleteById(id)
        }
    }

    fun saveLocationPoint(point: LocationPoint) {
        viewModelScope.launch {
            repository.saveLocationPoint(point)
        }
    }

    fun deleteLocationPoint(id: Long) {
        viewModelScope.launch {
            repository.deleteLocationById(id)
        }
    }
}
