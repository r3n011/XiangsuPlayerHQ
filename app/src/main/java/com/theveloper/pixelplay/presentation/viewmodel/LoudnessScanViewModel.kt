package com.theveloper.pixelplay.presentation.viewmodel

import android.content.Context
import android.os.BatteryManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.theveloper.pixelplay.data.media.ReplayGainManager
import com.theveloper.pixelplay.data.repository.MusicRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class LoudnessScanProgress(
    val done: Int,
    val total: Int,
) {
    val fraction: Float get() = if (total <= 0) 0f else done.toFloat() / total
}

/** Backs the "Analyze now" row in Playback settings. */
@HiltViewModel
class LoudnessScanViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val musicRepository: MusicRepository,
    private val replayGainManager: ReplayGainManager,
) : ViewModel() {

    private val prefs = context.getSharedPreferences("loudness_scan", Context.MODE_PRIVATE)
    private val _progress = MutableStateFlow<LoudnessScanProgress?>(null)
    val progress: StateFlow<LoudnessScanProgress?> = _progress
    private val _measuredCount = MutableStateFlow(prefs.getInt(KEY_COUNT, 0))
    val measuredCount: StateFlow<Int> = _measuredCount
    private val _isWaitingForBattery = MutableStateFlow(false)
    val isWaitingForBattery: StateFlow<Boolean> = _isWaitingForBattery

    fun scanNow(): Boolean {
        if (_progress.value != null) return true
        if (isBatteryLow()) {
            _isWaitingForBattery.value = true
            return false
        }
        _isWaitingForBattery.value = false
        viewModelScope.launch(Dispatchers.IO) {
            val songs = runCatching { musicRepository.getAllSongsOnce() }.getOrDefault(emptyList())
            if (songs.isEmpty()) return@launch
            _progress.value = LoudnessScanProgress(done = 0, total = songs.size)
            var measured = _measuredCount.value
            songs.forEachIndexed { index, song ->
                val path = song.path
                if (path.isNotBlank()) {
                    runCatching {
                        replayGainManager.readReplayGain(path)?.let { values ->
                            if (values.trackGainDb != null || values.albumGainDb != null) measured++
                        }
                    }
                }
                _progress.value = LoudnessScanProgress(done = index + 1, total = songs.size)
                if (index % 8 == 0) delay(8)
            }
            measured = maxOf(measured, songs.size)
            _measuredCount.value = measured
            prefs.edit().putInt(KEY_COUNT, measured).apply()
            _progress.value = null
        }
        return true
    }

    private fun isBatteryLow(): Boolean = runCatching {
        val manager = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val percent = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        percent in 1..15
    }.getOrDefault(false)

    private companion object {
        const val KEY_COUNT = "measured_count"
    }
}
