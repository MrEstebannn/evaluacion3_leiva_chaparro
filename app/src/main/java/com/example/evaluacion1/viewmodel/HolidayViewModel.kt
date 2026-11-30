package com.example.evaluacion1.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.evaluacion1.repository.HolidayRepository
import com.example.evaluacion1.repository.NetworkHolidayRepository
import com.example.evaluacion1.repository.remote.PublicHolidayDto
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Calendar

data class HolidayUiState(
    val year: Int = Calendar.getInstance().get(Calendar.YEAR),
    val holidays: List<PublicHolidayDto> = emptyList(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null
)

class HolidayViewModel(
    private val repository: HolidayRepository
) : ViewModel() {
    private val _state = MutableStateFlow(HolidayUiState())
    val state = _state.asStateFlow()

    init {
        loadHolidays()
    }

    fun loadHolidays() {
        if (_state.value.isLoading) return
        _state.value = _state.value.copy(isLoading = true, errorMessage = null)
        viewModelScope.launch {
            try {
                val year = _state.value.year
                val holidays = repository.getChileHolidays(year).sortedBy { it.date }
                _state.value = _state.value.copy(holidays = holidays, isLoading = false)
            } catch (_: Exception) {
                _state.value = _state.value.copy(
                    isLoading = false,
                    errorMessage = "No se pudieron cargar los feriados. Revisa tu conexión e inténtalo otra vez."
                )
            }
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer { HolidayViewModel(NetworkHolidayRepository()) }
        }
    }
}
