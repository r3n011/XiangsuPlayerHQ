package com.theveloper.pixelplay.presentation.viewmodel

import com.theveloper.pixelplay.utils.AppLocaleManager
import com.theveloper.pixelplay.R

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.theveloper.pixelplay.data.cloudsearch.BuiltInSourceSearchApi
import com.theveloper.pixelplay.data.lx.LxJsEngine
import com.theveloper.pixelplay.data.lx.LxSongInfo
import com.theveloper.pixelplay.data.lx.toLxMusicInfoMap
import com.theveloper.pixelplay.data.qq.QQSearchApi
import com.theveloper.pixelplay.data.preferences.UserPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject

/**
 * 搜索状态（QQ 音乐搜索，官方 zzcSign 签名优先）
 */
data class QQSearchUiState(
    val keyword: String = "",
    val searching: Boolean = false,
    val results: List<QQSearchApi.QQSong> = emptyList(),
    val error: String? = null,
    // 分页相关字段
    val page: Int = 1,
    val isLoadingMore: Boolean = false,
    val isEnd: Boolean = false
)

/** 当前搜索结果来源（分页时保持一致） */
private enum class ResultSource { OFFICIAL_TX, OIAPI, LX_KW }

@HiltViewModel
class QQMusicViewModel @Inject constructor(
    app: Application,
    private val qqSearchApi: QQSearchApi,
    private val lxJsEngine: LxJsEngine,
    private val builtInSourceSearchApi: BuiltInSourceSearchApi,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val onlineSourceResolver: com.theveloper.pixelplay.data.playback.OnlineSourceResolver,
) : AndroidViewModel(app) {

    private val _uiState = MutableStateFlow(QQSearchUiState())
    val uiState: StateFlow<QQSearchUiState> = _uiState.asStateFlow()

    /** 当前结果来源（分页时保持一致） */
    private var _resultSource = ResultSource.OFFICIAL_TX

    companion object {
        /** 搜索页一次性排入播放队列的歌曲数上限（含点击歌曲自身） */
        private const val MAX_ENQUEUE_SONGS = 100
        /** 每解析这么多首打包回传一次，减少主线程刷新次数 */
        private const val ENQUEUE_BATCH_SIZE = 10
    }

    var keyword: String
        get() = _uiState.value.keyword
        set(v) { _uiState.value = _uiState.value.copy(keyword = v) }

    /**
     * 搜索歌曲（与落雪 lx-music 同款防风控方案）：
     * 1. 官方 QQ 音乐 u.y.qq.com + zzcSign 签名搜索（真 QQ 音源）
     * 2. 兜底：oiapi 酷我 API
     * 3. 兜底：落雪 JS 引擎的酷我(kw)音源
     */
    fun search() {
        val kw = _uiState.value.keyword.trim()
        if (kw.isEmpty()) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                searching = true,
                error = null,
                results = emptyList(),
                page = 1,
                isEnd = false,
                isLoadingMore = false
            )

            // 1. 官方 QQ 音乐 zzcSign 搜索
            var songs: List<QQSearchApi.QQSong> = emptyList()
            var errMsg: String? = null
            var source = ResultSource.OFFICIAL_TX
            val official = runCatching {
                builtInSourceSearchApi.search("tx", kw, 1, 20)
            }.getOrNull()
            songs = official?.list?.mapNotNull { it.toQQSong() }.orEmpty()
            if (songs.isEmpty()) {
                Timber.d("QQMusic search: official tx empty/failed, fallback to oiapi kw")
                // 2. 兜底：oiapi 酷我
                val result = qqSearchApi.search(kw, page = 1)
                songs = result.getOrNull().orEmpty()
                errMsg = result.exceptionOrNull()?.message
                source = ResultSource.OIAPI
            }
            if (songs.isEmpty()) {
                Timber.d("QQMusic search: oiapi empty/failed, fallback to lx kw")
                // 3. 兜底：落雪 kw 音源
                val lx = runCatching {
                    lxJsEngine.search(kw, source = "kw", page = 1, pagesize = 20)
                }.getOrNull()
                songs = lx?.list?.mapNotNull { it.toQQSong() }.orEmpty()
                source = ResultSource.LX_KW
                if (songs.isEmpty() && lx == null) {
                    errMsg = errMsg ?: AppLocaleManager.getString(R.string.ui_search_failed_369e997)
                }
            }
            _resultSource = source
            if (songs.isNotEmpty()) {
                _uiState.value = _uiState.value.copy(
                    searching = false,
                    results = songs,
                    error = null,
                    isEnd = source != ResultSource.OFFICIAL_TX || songs.size < 20
                )
            } else {
                _uiState.value = _uiState.value.copy(
                    searching = false,
                    error = errMsg ?: AppLocaleManager.getString(R.string.ui_search_failed_369e997),
                    isEnd = true
                )
            }
        }
    }

    /**
     * 加载下一页搜索结果（与当前结果来源保持一致）
     */
    fun loadMore() {
        val kw = _uiState.value.keyword.trim()
        if (kw.isEmpty() || _uiState.value.isEnd) return
        if (_uiState.value.searching || _uiState.value.isLoadingMore) return
        if (_uiState.value.results.isEmpty()) return

        val nextPage = _uiState.value.page + 1
        _uiState.value = _uiState.value.copy(isLoadingMore = true, error = null)
        viewModelScope.launch {
            val newSongs = when (_resultSource) {
                ResultSource.OFFICIAL_TX -> {
                    val lx = runCatching {
                        builtInSourceSearchApi.search("tx", kw, nextPage, 20)
                    }.getOrNull()
                    lx?.list?.mapNotNull { it.toQQSong() }.orEmpty()
                }
                ResultSource.OIAPI -> {
                    qqSearchApi.search(kw, page = nextPage).getOrDefault(emptyList())
                }
                ResultSource.LX_KW -> {
                    val lx = runCatching {
                        lxJsEngine.search(kw, source = "kw", page = nextPage, pagesize = 20)
                    }.getOrNull()
                    lx?.list?.mapNotNull { it.toQQSong() }.orEmpty()
                }
            }
            val existingIds = _uiState.value.results.mapTo(LinkedHashSet()) { it.id }
            val merged = _uiState.value.results + newSongs.filterNot { it.id in existingIds }
            _uiState.value = _uiState.value.copy(
                page = nextPage,
                isLoadingMore = false,
                isEnd = newSongs.size < 20,
                results = merged
            )
        }
    }

    /**
     * 生成稳定的歌曲 id（给播放队列用）
     */
    fun getStableSongId(song: QQSearchApi.QQSong): String =
        if (song.songmid.isNotBlank()) "qq_${song.songmid}" else "kw_${song.id}"

    /**
     * 播放某首歌曲（与落雪 lx-music 同款防风控方案）：
     * 1. 官方 QQ 音源：songmid 可用时，走落雪 JS 引擎 tx 多代理竞速（真 QQ 音源）
     * 2. 兜底：oiapi 酷我 br 尝试链（1=FLAC, 5=320k, 7=128k）
     * 3. 兜底：落雪 JS 引擎的酷我(kw)音源
     */
    fun playSong(
        song: QQSearchApi.QQSong,
        onUrlReady: (String, String, String, String, String) -> Unit
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            Timber.d("QQMusic playSong: '${song.title}' - '${song.singer}' songmid=${song.songmid}")

            val playUrl = runCatching { resolvePlayableUrl(song) }.getOrNull()

            if (!playUrl.isNullOrEmpty()) {
                onUrlReady(playUrl, song.title, song.singer, song.cover, getStableSongId(song))
            } else {
                Timber.e("QQMusic playSong: ALL sources failed for '${song.title}'")
                onUrlReady("", song.title, song.singer, song.cover, getStableSongId(song))
            }
        }
    }

    /**
     * 解析一首 QQ 搜索结果的可播放直链（官方 tx 多代理竞速 → oiapi 酷我 → 落雪 kw 兜底）。
     * 不更新 UI 状态，供 [playSong] 与 [enqueueAllSearchResults] 共用（静默批量解析）。
     */
    private suspend fun resolvePlayableUrl(song: QQSearchApi.QQSong): String? {
        val quality = try {
            userPreferencesRepository.musicQualityValueFlow.first()
        } catch (_: Exception) {
            "320k"
        }
        val source = if (song.songmid.isNotBlank()) "tx" else "kw"
        val lxSong = LxSongInfo(
            id = if (source == "tx") song.songmid else song.id.toString(),
            songmid = if (source == "tx") song.songmid else song.id.toString(),
            hash = if (source == "tx") song.songmid else song.rid.ifBlank { song.id.toString() },
            name = song.title,
            singer = song.singer,
            albumName = song.album,
            duration = song.durationSec.toLong(),
            pic = song.cover,
            source = source,
        )
        val outcome = onlineSourceResolver.resolve(
            com.theveloper.pixelplay.data.playback.OnlineSourceResolver.Request(
                song = lxSong,
                jsSongInfo = lxSong.toLxMusicInfoMap(),
                quality = quality,
                preferredSource = source,
                cacheKey = getStableSongId(song),
            )
        )
        val url = (outcome as? com.theveloper.pixelplay.data.playback.OnlineSourceResolver.Outcome.Success)?.url
        Timber.d("QQMusic playSong: source=$source quality=$quality result=${url?.take(80)}")
        return url
    }

    /**
     * 搜索整队播放：点击某首结果后，把当前搜索结果的其余歌曲**分批**静默解析并追加到播放队列。
     * 自动切下一曲时即可按搜索结果顺序依次播放。
     *
     * 性能优化：
     * - 最多解析 [MAX_ENQUEUE_SONGS] 首（含点击歌曲），避免一次性排入整页结果造成卡顿
     * - 每 [ENQUEUE_BATCH_SIZE] 首打包回传，减少主线程刷新次数
     */
    fun enqueueAllSearchResults(
        clickedSongId: String,
        onEnqueue: (List<LxMusicViewModel.CloudQueueSeed>) -> Unit
    ) {
        val results = _uiState.value.results
        if (results.size <= 1) return
        val targets = results
            .filter { getStableSongId(it) != clickedSongId }
            .take((MAX_ENQUEUE_SONGS - 1).coerceAtLeast(0))
        if (targets.isEmpty()) return

        // 官方 QQ 音源：直接把 qqmusic://songMid 占位加入队列，播到该曲时再解析。
        // 不再点击时一次性联网解析接近 100 首（既慢又容易触发风控）；与 lx-music-desktop
        // 的懒解析一致，同时配合播放器的下一曲预解析/持久化缓存。
        if (_resultSource == ResultSource.OFFICIAL_TX) {
            val lazySeeds = targets.mapNotNull { song ->
                val mid = song.songmid.trim()
                if (mid.isBlank()) return@mapNotNull null
                LxMusicViewModel.CloudQueueSeed(
                    url = "qqmusic://$mid",
                    title = song.title,
                    artist = song.singer,
                    cover = song.cover,
                    songId = getStableSongId(song)
                )
            }
            if (lazySeeds.isNotEmpty()) onEnqueue(lazySeeds)
            return
        }

        viewModelScope.launch(Dispatchers.IO) {
            targets.chunked(ENQUEUE_BATCH_SIZE).forEach { batch ->
                val seeds = ArrayList<LxMusicViewModel.CloudQueueSeed>(batch.size)
                batch.forEach { song ->
                    val url = runCatching { resolvePlayableUrl(song) }.getOrNull()
                    if (url.isNullOrEmpty()) return@forEach
                    seeds.add(
                        LxMusicViewModel.CloudQueueSeed(
                            url = url,
                            title = song.title,
                            artist = song.singer,
                            cover = song.cover,
                            songId = getStableSongId(song)
                        )
                    )
                }
                if (seeds.isNotEmpty()) {
                    withContext(Dispatchers.Main) { onEnqueue(seeds) }
                }
            }
        }
    }

    /** 官方 QQ 音源取播放链接：落雪 JS 引擎 tx 多代理竞速（质量链递减） */
    private suspend fun lxTxPlayUrl(song: QQSearchApi.QQSong, quality: String): String? {
        if (!lxJsEngine.isReady()) return null
        val songMap = mapOf(
            "id" to song.songmid,
            "songmid" to song.songmid,
            "mid" to song.songmid,
            "strMediaMid" to song.songmid,
            "name" to song.title,
            "singer" to song.singer,
            "artists" to song.singer,
            "album" to song.album,
            "albumName" to song.album,
            "duration" to song.durationSec.toLong(),
            "cover" to song.cover,
            "pic" to song.cover
        )
        val chain = linkedSetOf(quality, "flac", "320k", "128k")
        for (q in chain) {
            val u = runCatching { lxJsEngine.getPlayUrl("tx", songMap, q) }.getOrNull()
            if (!u.isNullOrBlank()) {
                Timber.d("QQMusic lxTx: got url quality=$q")
                return u
            }
        }
        return null
    }

    /** 落雪 kw 音源兜底取播放链接（质量链递减） */
    private suspend fun lxFallbackPlayUrl(song: QQSearchApi.QQSong, quality: String): String? {
        if (!lxJsEngine.isReady()) return null
        val songMap = mapOf(
            "id" to song.id.toString(),
            "vid" to song.id.toString(),
            "songmid" to song.id.toString(),
            "hash" to (song.rid.ifBlank { song.id.toString() }),
            "name" to song.title,
            "singer" to song.singer,
            "artists" to song.singer,
            "album" to song.album,
            "albumName" to song.album,
            "duration" to song.durationSec.toLong(),
            "cover" to song.cover,
            "pic" to song.cover
        )
        val chain = linkedSetOf(quality, "flac", "320k", "128k")
        for (q in chain) {
            val u = runCatching { lxJsEngine.getPlayUrl("kw", songMap, q) }.getOrNull()
            if (!u.isNullOrBlank()) {
                Timber.d("QQMusic lxFallback: got url quality=$q")
                return u
            }
        }
        return null
    }

    /** 落雪搜索结果 → QQSong（songmid 填充，供官方 tx 音源直连播放） */
    private fun LxSongInfo.toQQSong(): QQSearchApi.QQSong? {
        if (name.isBlank()) return null
        return QQSearchApi.QQSong(
            id = id.toLongOrNull() ?: id.hashCode().toLong().and(0x7fffffff),
            rid = id,
            songmid = songmid.ifBlank { "" },
            title = name,
            album = albumName,
            singer = singer,
            cover = pic,
            durationSec = duration.toInt(),
            quality = ""
        )
    }
}
