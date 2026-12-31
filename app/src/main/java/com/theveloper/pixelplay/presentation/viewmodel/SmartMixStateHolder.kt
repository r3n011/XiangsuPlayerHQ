package com.theveloper.pixelplay.presentation.viewmodel

import android.content.Context
import androidx.compose.runtime.Immutable
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.data.playlist.SmartMixGenerator
import com.theveloper.pixelplay.data.playlist.nlp.MixReason
import com.theveloper.pixelplay.data.playlist.nlp.MixSuggestion
import com.theveloper.pixelplay.data.playlist.nlp.MixSuggestionEngine
import com.theveloper.pixelplay.data.playlist.nlp.MixSuggestionPlays
import com.theveloper.pixelplay.data.preferences.PlaylistPreferencesRepository
import com.theveloper.pixelplay.data.repository.MusicRepository
import com.theveloper.pixelplay.di.AppScope
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import timber.log.Timber
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

enum class SmartMixTarget { Library, DailyMix }

@Immutable
data class MixPreview(
    val requestId: Long,
    val request: String,
    val suggestedName: String,
    val songs: List<Song> = emptyList(),
    val savedName: String? = null,
    val requestedCount: Int? = null,
    val reasons: Map<String, List<MixReason>> = emptyMap(),
    val isDailyMix: Boolean = false,
)

/** Shared composer state so the entry point and the single host overlay see the same session. */
@Singleton
class SmartMixStateHolder @Inject constructor(
    @ApplicationContext private val context: Context,
    private val generator: SmartMixGenerator,
    private val musicRepository: MusicRepository,
    private val playlistPreferencesRepository: PlaylistPreferencesRepository,
    @AppScope private val scope: CoroutineScope,
) {
    private val _target = MutableStateFlow<SmartMixTarget?>(null)
    val target: StateFlow<SmartMixTarget?> = _target.asStateFlow()

    private val _isGenerating = MutableStateFlow(false)
    val isGenerating: StateFlow<Boolean> = _isGenerating.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _mixPreview = MutableStateFlow<MixPreview?>(null)
    val mixPreview: StateFlow<MixPreview?> = _mixPreview.asStateFlow()

    private val _mixActionInProgress = MutableStateFlow(false)
    val mixActionInProgress: StateFlow<Boolean> = _mixActionInProgress.asStateFlow()

    private val _mixSuggestions = MutableStateFlow<List<List<MixSuggestion>>>(emptyList())
    val mixSuggestions: StateFlow<List<List<MixSuggestion>>> = _mixSuggestions.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private var suggestionsJob: Job? = null
    private var generationJob: Job? = null
    private var mixRequestId = 0L

    fun open() {
        if (_mixActionInProgress.value) return
        refreshSuggestions()
        resetMixPreview()
        _target.value = SmartMixTarget.Library
    }

    fun dismiss() {
        if (_mixActionInProgress.value) return
        suggestionsJob?.cancel()
        resetMixPreview()
        _target.value = null
    }

    fun editMixRequest() {
        if (!_mixActionInProgress.value) {
            _mixPreview.value = null
            _error.value = null
        }
    }

    fun clearError() {
        _error.value = null
    }

    private fun refreshSuggestions() {
        suggestionsJob?.cancel()
        suggestionsJob = scope.launch(Dispatchers.Default) {
            try {
                val songs = musicRepository.getAllSongsOnce()
                if (songs.isEmpty()) {
                    _mixSuggestions.value = emptyList()
                    return@launch
                }
                val plays = emptyMap<String, MixSuggestionPlays>()
                val res = context.resources
                val candidates = MixSuggestionEngine.candidates(
                    songs = songs,
                    plays = plays,
                    recentRequests = emptyList(),
                    nowMs = System.currentTimeMillis(),
                    textOf = { suggestionText(res, it) },
                )
                _mixSuggestions.value = MixSuggestionEngine.rows(candidates) { true }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (t: Throwable) {
                Timber.tag("SmartMix").w(t, "Suggestions failed")
            }
        }
    }

    private fun resetMixPreview() {
        generationJob?.cancel()
        generationJob = null
        mixRequestId++
        _mixPreview.value = null
        _error.value = null
        _isGenerating.value = false
    }

    fun generate(prompt: String, maxSongs: Int) {
        if (prompt.isBlank() || _isGenerating.value || _mixActionInProgress.value) return
        val target = _target.value ?: return
        val length = maxSongs.coerceIn(1, MAX_MIX_LENGTH)
        val requestId = ++mixRequestId
        _mixPreview.value = null
        _isGenerating.value = true
        _error.value = null

        generationJob = scope.launch {
            val thinkingWindow = launch(start = CoroutineStart.UNDISPATCHED) { delay(MIN_THINKING_MS) }
            try {
                val songs = generator.generate(prompt, length)
                    .distinctBy { it.id }
                    .take(MAX_MIX_LENGTH)
                thinkingWindow.join()
                if (requestId != mixRequestId) return@launch
                if (songs.isEmpty()) {
                    _error.value = context.getString(R.string.mix_no_matches_auto_energy)
                    return@launch
                }
                val request = prompt.replace(DIRECTIVE, " ").trim()
                val requestedCount = REQUESTED_LENGTH.find(prompt)?.groupValues?.get(1)?.toIntOrNull() ?: length
                _mixPreview.value = MixPreview(
                    requestId = requestId,
                    request = request,
                    suggestedName = request.replace(WHITESPACE, " ").take(MAX_NAME_LENGTH)
                        .replaceFirstChar { it.titlecase(Locale.getDefault()) },
                    songs = songs,
                    requestedCount = requestedCount,
                    isDailyMix = target == SmartMixTarget.DailyMix,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (t: Throwable) {
                thinkingWindow.join()
                if (requestId == mixRequestId) {
                    Timber.tag("SmartMix").e(t, "Mix preview failed")
                    _error.value = context.getString(R.string.mix_no_matches_auto_energy)
                }
            } finally {
                if (requestId == mixRequestId) _isGenerating.value = false
            }
        }
    }

    fun saveMixPreview(name: String) {
        val preview = _mixPreview.value ?: return
        if (_mixActionInProgress.value || preview.savedName != null || name.isBlank()) return
        _mixActionInProgress.value = true
        _error.value = null
        scope.launch {
            try {
                val existing = playlistPreferencesRepository.getPlaylistsOnce().mapTo(HashSet()) { it.name.trim() }
                val resolvedName = uniqueName(name.trim(), existing)
                playlistPreferencesRepository.createPlaylist(
                    name = resolvedName,
                    songIds = preview.songs.map { it.id },
                    isAiGenerated = true,
                )
                if (_mixPreview.value?.requestId == preview.requestId) {
                    _mixPreview.value = preview.copy(savedName = resolvedName)
                }
                _messages.tryEmit(context.getString(R.string.mix_saved, resolvedName))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (t: Throwable) {
                Timber.tag("SmartMix").e(t, "Saving mix failed")
                _error.value = context.getString(R.string.mix_save_failed)
            } finally {
                _mixActionInProgress.value = false
            }
        }
    }

    fun mixPreviewForPlayback(): MixPreview? =
        _mixPreview.value?.takeIf { !_mixActionInProgress.value && it.songs.isNotEmpty() }

    fun applyMixPreviewForToday() {
        // Daily Mix target is not exposed in this build; kept for API parity with upstream.
        val preview = _mixPreview.value ?: return
        if (_mixActionInProgress.value || !preview.isDailyMix) return
    }

    private fun uniqueName(requested: String, existingNames: Set<String>): String {
        val normalizedExisting = existingNames.mapTo(HashSet()) { it.lowercase() }
        val base = requested.ifBlank { context.getString(R.string.mix_title) }
        if (base.lowercase() !in normalizedExisting) return base
        var counter = 2
        while ("$base $counter".lowercase() in normalizedExisting) counter++
        return "$base $counter"
    }

    private companion object {
        const val MIN_THINKING_MS = 1_200L
        const val MAX_MIX_LENGTH = 100
        const val MAX_NAME_LENGTH = 60
        val DIRECTIVE = Regex("(?i)\\[(?:Target BPM|Target Length):[^\\]]*\\]")
        val REQUESTED_LENGTH = Regex("(?i)\\[Target Length:\\s*(\\d+) songs\\]")
        val WHITESPACE = Regex("\\s+")
    }
}

internal fun suggestionText(resources: android.content.res.Resources, suggestion: MixSuggestion): String = when (suggestion) {
    is MixSuggestion.Recent -> suggestion.text
    is MixSuggestion.Artist -> suggestion.name
    is MixSuggestion.Genre -> suggestion.name
    is MixSuggestion.DecadeGenre -> resources.getStringArray(R.array.mix_decades)
        .getOrNull((suggestion.decade - 1950) / 10)
        ?.let { resources.getString(R.string.mix_suggest_decade_genre, it, suggestion.genre) }
        ?: suggestion.genre
    is MixSuggestion.Moment -> resources.getString(
        when (suggestion.moment) {
            com.theveloper.pixelplay.data.playlist.nlp.MixMoment.MORNING -> R.string.mix_moment_morning
            com.theveloper.pixelplay.data.playlist.nlp.MixMoment.STUDY -> R.string.mix_moment_study
            com.theveloper.pixelplay.data.playlist.nlp.MixMoment.WORKOUT -> R.string.mix_moment_workout
            com.theveloper.pixelplay.data.playlist.nlp.MixMoment.FEEL_GOOD -> R.string.mix_moment_feel_good
            com.theveloper.pixelplay.data.playlist.nlp.MixMoment.CHILL_EVENING -> R.string.mix_moment_chill_evening
            com.theveloper.pixelplay.data.playlist.nlp.MixMoment.LATE_NIGHT -> R.string.mix_moment_late_night
            com.theveloper.pixelplay.data.playlist.nlp.MixMoment.PARTY -> R.string.mix_moment_party
        }
    )
}
