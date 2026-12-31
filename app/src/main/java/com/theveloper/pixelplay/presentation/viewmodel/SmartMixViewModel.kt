package com.theveloper.pixelplay.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.data.playlist.SmartMixGenerator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SmartMixUiState(
    val query: String = "",
    val count: Int = 25,
    val generating: Boolean = false,
    val songs: List<Song> = emptyList(),
    val error: String? = null,
    val hasResult: Boolean = false,
)

@HiltViewModel
class SmartMixViewModel @Inject constructor(
    private val generator: SmartMixGenerator,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SmartMixUiState())
    val uiState: StateFlow<SmartMixUiState> = _uiState.asStateFlow()

    fun updateQuery(value: String) {
        _uiState.value = _uiState.value.copy(query = value, error = null)
    }

    fun updateCount(value: Int) {
        _uiState.value = _uiState.value.copy(count = value.coerceIn(5, 100))
    }

    fun generate() {
        val state = _uiState.value
        val request = state.query.trim()
        if (request.isEmpty() || state.generating) return
        _uiState.value = state.copy(generating = true, error = null)
        viewModelScope.launch {
            try {
                val songs = generator.generate(request, state.count)
                _uiState.value = _uiState.value.copy(
                    generating = false,
                    songs = songs,
                    hasResult = true,
                    error = if (songs.isEmpty()) "没有找到匹配的歌曲，换个描述试试" else null,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    generating = false,
                    error = e.message ?: "生成失败",
                )
            }
        }
    }
}
