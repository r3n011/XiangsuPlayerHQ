package com.theveloper.pixelplay.presentation.viewmodel

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.data.offline.CloudOfflineRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface CloudDownloadFeedback {
    data class Message(@param:StringRes val text: Int) : CloudDownloadFeedback
    data class Queued(val count: Int, val isPaused: Boolean = false) : CloudDownloadFeedback
}

/** Bridges the upstream download UI to the fork's MusicDownloadService. */
@HiltViewModel
class CloudDownloadsViewModel @Inject constructor(
    private val repository: CloudOfflineRepository,
) : ViewModel() {
    private val _feedback = Channel<CloudDownloadFeedback>(Channel.BUFFERED)
    val feedback: Flow<CloudDownloadFeedback> = _feedback.receiveAsFlow()

    fun downloadSelected(songs: List<Song>) {
        val cloudSongs = CloudOfflineRepository.downloadCandidates(songs)
        if (cloudSongs.isEmpty()) {
            _feedback.trySend(CloudDownloadFeedback.Message(R.string.cloud_download_nothing_to_queue))
            return
        }
        viewModelScope.launch {
            try {
                val count = repository.enqueueAll(cloudSongs)
                if (count == 0) {
                    _feedback.trySend(CloudDownloadFeedback.Message(R.string.cloud_download_already_queued))
                } else {
                    _feedback.trySend(CloudDownloadFeedback.Queued(count, repository.isPaused.value))
                }
            } catch (_: Exception) {
                _feedback.trySend(CloudDownloadFeedback.Message(R.string.cloud_download_batch_failed))
            }
        }
    }
}
