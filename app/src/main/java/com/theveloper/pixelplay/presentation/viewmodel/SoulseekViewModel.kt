package com.theveloper.pixelplay.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.theveloper.pixelplay.data.soulseek.SoulseekClient
import com.theveloper.pixelplay.data.soulseek.SoulseekConnectionState
import com.theveloper.pixelplay.data.soulseek.SoulseekCredentialStore
import com.theveloper.pixelplay.data.soulseek.SoulseekFormatFilter
import com.theveloper.pixelplay.data.soulseek.SoulseekSearchResult
import com.theveloper.pixelplay.data.soulseek.SoulseekSortOrder
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SoulseekUiState(
    val keyword: String = "",
    val searching: Boolean = false,
    val results: List<SoulseekSearchResult> = emptyList(),
    val filter: SoulseekFormatFilter = SoulseekFormatFilter.ALL,
    val sort: SoulseekSortOrder = SoulseekSortOrder.AVAILABILITY,
    val freeSlotsOnly: Boolean = false,
    val connection: SoulseekConnectionState = SoulseekConnectionState.Disconnected,
    val consentAccepted: Boolean = false,
    val error: String? = null,
    val loadingSongId: String? = null,
)

@HiltViewModel
class SoulseekViewModel @Inject constructor(
    private val client: SoulseekClient,
    private val credentials: SoulseekCredentialStore,
) : ViewModel() {

    private val filter = MutableStateFlow(SoulseekFormatFilter.ALL)
    private val sort = MutableStateFlow(SoulseekSortOrder.AVAILABILITY)
    private val freeSlotsOnly = MutableStateFlow(false)
    private val consent = MutableStateFlow(credentials.hasAcceptedConsent())
    private val loadingSongId = MutableStateFlow<String?>(null)
    private val error = MutableStateFlow<String?>(null)

    private data class FilterState(
        val filter: SoulseekFormatFilter,
        val sort: SoulseekSortOrder,
        val freeSlotsOnly: Boolean,
        val consentAccepted: Boolean,
        val loadingSongId: String?,
    )

    private data class ClientState(
        val error: String?,
        val connection: SoulseekConnectionState,
        val searching: Boolean,
        val raw: List<SoulseekSearchResult>,
    )

    private val filterState = combine(
        filter, sort, freeSlotsOnly, consent, loadingSongId,
    ) { f, s, free, accepted, loading ->
        FilterState(f, s, free, accepted, loading)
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
            loadingSongId = filters.loadingSongId,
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

    /**
     * 打开流式会话并回调本地代理 URL；不下载整首，边下边播。
     */
    fun playResult(
        result: SoulseekSearchResult,
        onOpenPlayer: (url: String, title: String, artist: String, cover: String, songId: String) -> Unit,
    ) {
        if (!consent.value) return
        loadingSongId.value = result.id
        error.value = null
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { client.openStream(result) }
                .onSuccess { url ->
                    // ⚡ 等首字节再交给播放器（对齐 YoPlayer）：peer 排队/建连期间
                    //    不让 ExoPlayer 空转读超时。超时不取消会话 —— 传输仍在后台
                    //    继续，重试时 openStream 直接命中已有会话。
                    val ready = client.awaitFirstBytes(url, 25_000L)
                    loadingSongId.value = null
                    if (ready) {
                        withContext(Dispatchers.Main) {
                            onOpenPlayer(
                                url,
                                result.parsedTitle(),
                                result.parsedArtist(),
                                "",
                                getStableSongId(result),
                            )
                        }
                    } else {
                        error.value = "Peer is queued or not responding, try again"
                    }
                }
                .onFailure { throwable ->
                    loadingSongId.value = null
                    error.value = throwable.message
                }
        }
    }

    override fun onCleared() {
        client.cleanupIdleSessions()
        super.onCleared()
    }
}
