package com.theveloper.pixelplay.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.theveloper.pixelplay.data.soulseek.SoulseekClient
import com.theveloper.pixelplay.data.soulseek.SoulseekConnectionState
import com.theveloper.pixelplay.data.soulseek.SoulseekCredentialStore
import com.theveloper.pixelplay.data.soulseek.SoulseekFormatFilter
import com.theveloper.pixelplay.data.soulseek.SoulseekSearchResult
import com.theveloper.pixelplay.data.soulseek.SoulseekSortOrder
import com.theveloper.pixelplay.data.soulseek.SoulseekStreamPolicy
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

/** 加载行当前处于哪个阶段，UI 据此换文案。 */
enum class SoulseekLoadingPhase { CONNECTING, QUEUED, BUFFERING }

/** 点播放失败的原因，UI 映射成本地化文案。 */
enum class SoulseekPlayError { PEER_UNAVAILABLE, ALL_PEERS_FAILED }

data class SoulseekUiState(
    val keyword: String = "",
    val searching: Boolean = false,
    val results: List<SoulseekSearchResult> = emptyList(),
    val filter: SoulseekFormatFilter = SoulseekFormatFilter.ALL,
    val sort: SoulseekSortOrder = SoulseekSortOrder.AVAILABILITY,
    val freeSlotsOnly: Boolean = false,
    val connection: SoulseekConnectionState = SoulseekConnectionState.Disconnected,
    val consentAccepted: Boolean = false,
    val error: SoulseekPlayError? = null,
    val loadingSongId: String? = null,
    val loadingPhase: SoulseekLoadingPhase = SoulseekLoadingPhase.CONNECTING,
    val loadingQueuePlace: Int = 0,
    /** 正在尝试的是同名同文件的备选 peer，而不是用户点的那一个。 */
    val loadingAlternate: Boolean = false,
)

@HiltViewModel
class SoulseekViewModel @Inject constructor(
    private val client: SoulseekClient,
    private val credentials: SoulseekCredentialStore,
) : ViewModel() {

    private data class LoadingState(
        val songId: String? = null,
        val phase: SoulseekLoadingPhase = SoulseekLoadingPhase.CONNECTING,
        val queuePlace: Int = 0,
        val alternate: Boolean = false,
    )

    private data class FilterState(
        val filter: SoulseekFormatFilter,
        val sort: SoulseekSortOrder,
        val freeSlotsOnly: Boolean,
        val consentAccepted: Boolean,
        val loading: LoadingState,
    )

    private data class ClientState(
        val error: SoulseekPlayError?,
        val connection: SoulseekConnectionState,
        val searching: Boolean,
        val raw: List<SoulseekSearchResult>,
    )

    private sealed interface OpenOutcome {
        data class Ready(val url: String) : OpenOutcome
        data class Failed(val error: SoulseekPlayError) : OpenOutcome
    }

    private val filter = MutableStateFlow(SoulseekFormatFilter.ALL)
    private val sort = MutableStateFlow(SoulseekSortOrder.AVAILABILITY)
    private val freeSlotsOnly = MutableStateFlow(false)
    private val consent = MutableStateFlow(credentials.hasAcceptedConsent())
    private val loading = MutableStateFlow(LoadingState())
    private val error = MutableStateFlow<SoulseekPlayError?>(null)

    private var playJob: Job? = null
    private var playGeneration = 0
    private var lastAttempt: Pair<SoulseekSearchResult, SoulseekOpenPlayerCallback>? = null

    private val filterState = combine(
        filter, sort, freeSlotsOnly, consent, loading,
    ) { f, s, free, accepted, currentLoading ->
        FilterState(f, s, free, accepted, currentLoading)
    }

    private val clientState = combine(
        error, client.connectionState, client.isSearching, client.searchResults,
    ) { err, conn, searching, raw ->
        ClientState(err, conn, searching, raw)
    }

    val uiState: StateFlow<SoulseekUiState> = combine(filterState, clientState) { filters, clientState ->
        val filtered = clientState.raw.asSequence()
            .filter {
                when (filters.filter) {
                    SoulseekFormatFilter.ALL -> true
                    SoulseekFormatFilter.LOSSLESS -> it.isLossless
                    SoulseekFormatFilter.HIGH_BITRATE -> it.isHighQuality
                }
            }
            .filter { !filters.freeSlotsOnly || it.hasFreeSlot }
            .let { sequence ->
                when (filters.sort) {
                    SoulseekSortOrder.AVAILABILITY -> sequence.sortedWith(
                        compareByDescending<SoulseekSearchResult> { it.hasFreeSlot }
                            .thenBy { it.queueLength }
                            .thenByDescending { it.uploadSpeedBytesPerSec }
                    )
                    SoulseekSortOrder.SPEED -> sequence.sortedByDescending { it.uploadSpeedBytesPerSec }
                    SoulseekSortOrder.QUALITY -> sequence.sortedWith(
                        compareByDescending<SoulseekSearchResult> { it.isLossless }
                            .thenByDescending { it.bitDepth }
                            .thenByDescending { it.sampleRateHz }
                            .thenByDescending { it.bitrateKbps }
                    )
                    SoulseekSortOrder.SIZE -> sequence.sortedByDescending { it.sizeBytes }
                }
            }
            .toList()

        SoulseekUiState(
            searching = clientState.searching,
            results = filtered,
            filter = filters.filter,
            sort = filters.sort,
            freeSlotsOnly = filters.freeSlotsOnly,
            connection = clientState.connection,
            consentAccepted = filters.consentAccepted,
            error = clientState.error,
            loadingSongId = filters.loading.songId,
            loadingPhase = filters.loading.phase,
            loadingQueuePlace = filters.loading.queuePlace,
            loadingAlternate = filters.loading.alternate,
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        SoulseekUiState(consentAccepted = credentials.hasAcceptedConsent()),
    )

    fun acceptConsent() {
        credentials.setConsentAccepted(true)
        consent.value = true
        client.ensureConnected()
    }

    fun ensureConnected() {
        if (!consent.value) return
        client.ensureConnected()
    }

    fun reconnect() {
        if (!consent.value) return
        error.value = null
        client.reconnect()
    }

    fun search(keyword: String) {
        if (!consent.value) return
        error.value = null
        client.ensureConnected()
        client.search(keyword)
    }

    fun setFilter(value: SoulseekFormatFilter) {
        filter.value = value
    }

    fun setSort(value: SoulseekSortOrder) {
        sort.value = value
    }

    fun setFreeSlotsOnly(value: Boolean) {
        freeSlotsOnly.value = value
    }

    fun getStableSongId(result: SoulseekSearchResult): String {
        var hash = 1125899906842597L
        for (c in "slsk_${result.id}") {
            hash = hash * 31 + c.code.toLong()
        }
        val positive = hash and Long.MAX_VALUE
        return (if (positive == 0L) 1L else positive).toString()
    }

    /** 重试上一次失败的点击（错误提示条上的「重试」）。 */
    fun retryLastAttempt() {
        lastAttempt?.let { (result, callback) -> playResult(result, callback) }
    }

    /**
     * 打开流式会话并回调本地代理 URL；不下载整首，边下边播。
     *
     * 用户点的那个 peer 拿不到数据（排队 / 离线 / 拒绝）时，自动改试同名同大小的其它 peer，
     * 全部失败才报错。先等到首字节并攒一小段起播缓冲再交给播放器，
     * 避免 ExoPlayer 在 peer 排队期间空转、读超时后报错。
     */
    fun playResult(result: SoulseekSearchResult, onOpenPlayer: SoulseekOpenPlayerCallback) {
        if (!consent.value) return
        // 同一条还在加载时重复点击不重启：重启会丢掉已经排到的队列位置
        if (loading.value.songId == result.id && playJob?.isActive == true) return
        lastAttempt = result to onOpenPlayer
        val generation = ++playGeneration
        playJob?.cancel()
        error.value = null
        loading.value = LoadingState(songId = result.id)
        playJob = viewModelScope.launch(Dispatchers.IO) {
            var candidate: SoulseekSearchResult? = null
            var handedOff = false
            var lastError = SoulseekPlayError.PEER_UNAVAILABLE
            try {
                val candidates = SoulseekStreamPolicy.playCandidates(uiState.value.results, result)
                for ((index, next) in candidates.withIndex()) {
                    candidate = next
                    if (index > 0) {
                        loading.update {
                            it.copy(alternate = true, queuePlace = 0, phase = SoulseekLoadingPhase.CONNECTING)
                        }
                    }
                    Timber.i(
                        "Soulseek play attempt %d/%d: %s @ %s",
                        index + 1,
                        candidates.size,
                        next.displayName,
                        next.username
                    )
                    val allowMs = if (index == 0) FIRST_BYTES_TIMEOUT_MS else ALTERNATE_TIMEOUT_MS
                    when (val outcome = openForPlayback(next, allowMs)) {
                        is OpenOutcome.Ready -> {
                            // 上一首 P2P 歌的后台下载不再需要，把带宽让出来
                            client.cancelAllStreamsExcept(outcome.url)
                            withContext(Dispatchers.Main) {
                                handedOff = true
                                if (playGeneration == generation) {
                                    onOpenPlayer(outcome.url, next, getStableSongId(next))
                                }
                            }
                            return@launch
                        }
                        is OpenOutcome.Failed -> {
                            client.cancelStreamFor(next)
                            lastError = outcome.error
                        }
                    }
                }
                error.value = if (candidates.size > 1) {
                    SoulseekPlayError.ALL_PEERS_FAILED
                } else {
                    lastError
                }
            } catch (e: CancellationException) {
                // 用户点了别的结果 / 离开了页面：这次尝试的会话没人要了
                if (!handedOff) candidate?.let { client.cancelStreamFor(it) }
                throw e
            } finally {
                if (playGeneration == generation) loading.value = LoadingState()
            }
        }
    }

    private suspend fun openForPlayback(candidate: SoulseekSearchResult, allowMs: Long): OpenOutcome =
        coroutineScope {
            val url = try {
                client.openStream(candidate)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Timber.w(t, "Soulseek openStream failed for ${candidate.displayName}")
                return@coroutineScope OpenOutcome.Failed(SoulseekPlayError.PEER_UNAVAILABLE)
            }
            val stateFlow = client.sessionStateFor(url)
            // 排队位随 peer 的 PlaceInQueueResponse 变化，边等边刷给 UI
            val tracker = launch {
                stateFlow?.collect { state ->
                    loading.update {
                        it.copy(
                            queuePlace = state.queuePlace,
                            phase = when {
                                state.downloadedBytes > 0L -> SoulseekLoadingPhase.BUFFERING
                                state.queuePlace > 0 -> SoulseekLoadingPhase.QUEUED
                                else -> SoulseekLoadingPhase.CONNECTING
                            },
                        )
                    }
                }
            }
            try {
                if (!client.awaitFirstBytes(url, allowMs)) {
                    return@coroutineScope OpenOutcome.Failed(SoulseekPlayError.PEER_UNAVAILABLE)
                }
                // 尽力多攒一点起播缓冲；超时也照常交给播放器，边下边播会继续
                client.awaitBuffered(
                    url,
                    SoulseekStreamPolicy.startCushionBytes(candidate.sizeBytes, candidate.bitrateKbps),
                    CUSHION_TIMEOUT_MS,
                )
                OpenOutcome.Ready(url)
            } finally {
                tracker.cancel()
            }
        }

    override fun onCleared() {
        client.cleanupIdleSessions()
        super.onCleared()
    }

    companion object {
        /** 用户亲自点的那个 peer 多等一会儿（可能正在排队）；备选 peer 不值得久等。 */
        private const val FIRST_BYTES_TIMEOUT_MS = 35_000L
        private const val ALTERNATE_TIMEOUT_MS = 25_000L
        private const val CUSHION_TIMEOUT_MS = 3_000L
    }
}

/** (代理 URL, 搜索结果, 稳定 songId)。 */
typealias SoulseekOpenPlayerCallback =
    (url: String, result: SoulseekSearchResult, songId: String) -> Unit
