package com.theveloper.pixelplay.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.theveloper.pixelplay.data.equalizer.NightModePreset
import com.theveloper.pixelplay.data.equalizer.ParametricEq
import com.theveloper.pixelplay.data.equalizer.ParametricFilter
import com.theveloper.pixelplay.data.equalizer.ParametricFilterType
import com.theveloper.pixelplay.data.preferences.AdvancedAudioPreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AdvancedAudioViewModel @Inject constructor(
    private val preferences: AdvancedAudioPreferences,
) : ViewModel() {
    private val initialEq = ParametricEq()

    val parametricEq: StateFlow<ParametricEq> = preferences.parametricEq
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialEq)

    val nightModeEnabled: StateFlow<Boolean> = preferences.nightModeEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val nightModePreset: StateFlow<NightModePreset> = preferences.nightModePreset
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NightModePreset.DEFAULT)

    private fun update(transform: (ParametricEq) -> ParametricEq) {
        val next = transform(parametricEq.value).sanitized()
        viewModelScope.launch { preferences.setParametricEq(next) }
    }

    fun setParametricEnabled(enabled: Boolean) = update { it.copy(enabled = enabled) }
    fun setPreamp(db: Double) = update { it.copy(preampDb = db) }
    fun commitParametric() = Unit

    fun addFilter(): Int? {
        val current = parametricEq.value
        if (current.filters.size >= ParametricEq.MAX_FILTERS) return null
        val index = current.filters.size
        val center = doubleArrayOf(100.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0, 8000.0)
        update {
            it.copy(
                filters = it.filters + ParametricFilter(
                    type = ParametricFilterType.PEAKING,
                    frequencyHz = center[index % center.size],
                    gainDb = 0.0,
                    q = 1.0,
                )
            )
        }
        return index
    }

    fun updateFilter(index: Int, filter: ParametricFilter) = update { eq ->
        if (index !in eq.filters.indices) eq
        else eq.copy(filters = eq.filters.mapIndexed { i, old -> if (i == index) filter.sanitized() else old })
    }

    fun removeFilter(index: Int) = update { eq ->
        if (index !in eq.filters.indices) eq
        else eq.copy(filters = eq.filters.filterIndexed { i, _ -> i != index })
    }

    fun resetParametric() {
        viewModelScope.launch { preferences.setParametricEq(ParametricEq()) }
    }

    fun setNightModeEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setNightModeEnabled(enabled) }
    }

    fun setNightModePreset(preset: NightModePreset) {
        viewModelScope.launch { preferences.setNightModePreset(preset) }
    }
}
