package com.theveloper.pixelplay.data.repository

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Log
import android.util.LruCache
import androidx.core.net.toUri
import com.google.gson.Gson
import com.kyant.taglib.TagLib
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.cloudsearch.BuiltInSourceSearchApi
import com.theveloper.pixelplay.data.ai.ondevice.DiagLog
import com.theveloper.pixelplay.data.database.MusicDao
import com.theveloper.pixelplay.data.lx.LxSongInfo
import com.theveloper.pixelplay.data.lx.toLxMusicInfoMap
import com.theveloper.pixelplay.data.model.Lyrics
import com.theveloper.pixelplay.data.model.SyncedLine
import com.theveloper.pixelplay.data.model.LyricsSourcePreference
import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.data.network.lyrics.LrcLibApiService
import com.theveloper.pixelplay.data.network.lyrics.LrcLibResponse
import com.theveloper.pixelplay.data.network.lyrics.providers.BetterLyricsProvider
import com.theveloper.pixelplay.data.network.lyrics.providers.InlineLyricsProvider
import com.theveloper.pixelplay.data.network.lyrics.providers.KugouLyricsProvider
import com.theveloper.pixelplay.data.network.lyrics.providers.LrcRedLyricsProvider
import com.theveloper.pixelplay.data.network.lyrics.providers.LyricsMatchMode
import com.theveloper.pixelplay.data.network.lyrics.providers.LyricsMatchScorer
import com.theveloper.pixelplay.data.network.lyrics.providers.LyricsOvhProvider
import com.theveloper.pixelplay.data.network.lyrics.providers.LyricsProvider
import com.theveloper.pixelplay.data.network.lyrics.providers.LyricsProviderCandidate
import com.theveloper.pixelplay.data.network.lyrics.providers.LyricsProviderId
import com.theveloper.pixelplay.data.network.lyrics.providers.LyricsQuery
import com.theveloper.pixelplay.data.network.lyrics.providers.MultiProviderLyricsOrchestrator
import com.theveloper.pixelplay.data.network.lyrics.providers.PaxsenixLyricsProvider
import com.theveloper.pixelplay.data.preferences.LyricsSourceKey
import com.theveloper.pixelplay.utils.LyricsImportSecurity
import com.theveloper.pixelplay.utils.LyricsImportValidationResult
import com.theveloper.pixelplay.utils.LogUtils
import com.theveloper.pixelplay.utils.LyricsUtils
import com.theveloper.pixelplay.utils.NetworkRetryUtils
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import okhttp3.OkHttpClient
import okhttp3.Request

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

private val EMBEDDED_LYRICS_KEYS = listOf("LYRICS", "SYNCEDLYRICS", "TTML", "UNSYNCEDLYRICS")

private fun Lyrics.isValid(): Boolean = !synced.isNullOrEmpty() || !plain.isNullOrEmpty()

internal fun parseBestEmbeddedLyricsField(propertyMap: Map<String, Array<String>>?): Lyrics? {
    var firstPlainLyrics: Lyrics? = null

    EMBEDDED_LYRICS_KEYS.forEach { key ->
        propertyMap?.get(key).orEmpty().forEach { field ->
            if (field.isBlank()) return@forEach

            val parsedLyrics = LyricsUtils.parseLyrics(field)
            if (!parsedLyrics.isValid()) return@forEach

            val localLyrics = parsedLyrics.copy(areFromRemote = false)
            if (!localLyrics.synced.isNullOrEmpty()) return localLyrics
            if (firstPlainLyrics == null) firstPlainLyrics = localLyrics
        }
    }

    return firstPlainLyrics
}

/**
 * LyricsData for JSON disk cache (matches Rhythm's format)
 */
// 缓存版本：修复"原文/翻译顺序颠倒"（旧版按中文字符数把翻译当主文本）后，
// 旧 JSON 缓存里可能是反向歌词，必须通过版本号丢弃并重新拉取
private const val LYRICS_CACHE_VERSION = 2

private data class LyricsData(
    val plainLyrics: String?,
    val syncedLyrics: String?,
    val wordByWordLyrics: String? = null,
    val version: Int = LYRICS_CACHE_VERSION
) {
    fun hasLyrics(): Boolean =
        !plainLyrics.isNullOrBlank() ||
            !syncedLyrics.isNullOrBlank() ||
            !wordByWordLyrics.isNullOrBlank()
}

private data class RemoteSearchStrategy(
    val name: String,
    val request: suspend () -> Array<LrcLibResponse>?
)

private data class RemoteSearchBatch(
    val strategyName: String,
    val responses: List<LrcLibResponse>
)

private enum class RemoteLyricsMatchMode {
    AUTOMATIC,
    CANDIDATE
}

private data class RemoteLyricsMatch(
    val response: LrcLibResponse,
    val score: Int
)

@Singleton
class LyricsRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val lrcLibApiService: LrcLibApiService,
    /** 酷狗歌词（`/search/lyric` → `/lyric`）：听书章节与酷狗在线歌都靠它 */
    private val kugouAudiobookApi: com.theveloper.pixelplay.data.kugou.KugouAudiobookApi,
    private val lyricsDao: com.theveloper.pixelplay.data.database.LyricsDao,
    private val okHttpClient: OkHttpClient,
    private val lxSearchApi: com.theveloper.pixelplay.data.lx.LxSearchApi,
    private val lxJsEngine: com.theveloper.pixelplay.data.lx.LxJsEngine,
    private val builtInSourceSearchApi: BuiltInSourceSearchApi,
    private val bilibiliSearchApi: com.theveloper.pixelplay.data.bilibili.BilibiliSearchApi,
    private val apiProviderPreferences: com.theveloper.pixelplay.data.preferences.ApiProviderPreferences,
    private val lyricsOrchestrator: MultiProviderLyricsOrchestrator,
    private val lrcRedLyricsProvider: LrcRedLyricsProvider,
    private val betterLyricsProvider: BetterLyricsProvider,
    private val paxsenixLyricsProvider: PaxsenixLyricsProvider,
    private val lyricsOvhProvider: LyricsOvhProvider,
    private val kugouLyricsProvider: KugouLyricsProvider
) : LyricsRepository {


    companion object {
        private const val TAG = "LyricsRepository"
        
        // Cache sizes (matching Rhythm)
        private const val MAX_LYRICS_CACHE_SIZE = 150
        
        // API rate limiting constants (matching Rhythm)
        private const val LRCLIB_MIN_DELAY = 100L
        private const val MAX_CALLS_PER_MINUTE = 30
        private const val AMLLDB_NCM_LYRICS_BASE_URL = "https://amlldb.bikonoo.com/lyrics/ncm-lyrics/"
        private const val NETWORK_RETRY_ATTEMPTS = 3
        private const val NETWORK_RETRY_INITIAL_DELAY_MS = 500L

        /**
         * 在线歌词各来源的总时间预算（外层 repository 超时为 20s，必须留出余量）。
         * 兜底收口比"一直转圈"更重要：预算用尽就返回无歌词，由 UI 提示暂无歌词。
         */
        private const val LYRICS_STEP_TOTAL_BUDGET_MS = 18_000L

        private val BRACKETED_QUALIFIER_REGEX = Regex("""[\(\[\{]([^)\]\}]*)[\)\]\}]""")
        private val FEATURE_QUALIFIER_REGEX = Regex("""\b(feat(?:uring)?|ft)\.?\b""", RegexOption.IGNORE_CASE)
        private val TITLE_SEPARATOR_REGEX = Regex("""\s+[-\u2013\u2014:]\s+""")
        private val TIMING_VARIANT_KEYWORDS = setOf(
            "remix",
            "mix",
            "mashup",
            "bootleg",
            "edit",
            "extended",
            "radio",
            "club",
            "vip",
            "dub",
            "live",
            "acoustic",
            "unplugged",
            "sped",
            "slowed",
            "nightcore",
            "instrumental",
            "karaoke",
            "cover",
            "demo",
            "version",
            "rework",
            "flip",
            "refix"
        )
        private val TITLE_DROP_QUALIFIERS = setOf(
            "explicit",
            "clean",
            "mono",
            "stereo",
            "official audio",
            "official video"
        )
        private val UNKNOWN_ARTISTS = setOf(
            "",
            "<unknown>",
            "unknown",
            "unknown artist",
            "various artists",
            "various"
        )
        private val ARTIST_CONNECTOR_TOKENS = setOf(
            "feat",
            "featuring",
            "ft",
            "and",
            "with",
            "x",
            "vs",
            "the"
        )
    }

    // Repository scope for background tasks
    private val repositoryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Thread-safe LRU cache to avoid race conditions across concurrent lyrics requests.
    private val lyricsCache = LruCache<String, Lyrics>(MAX_LYRICS_CACHE_SIZE)

    // Thread-safe rate limiting state.
    private val lastApiCalls = ConcurrentHashMap<String, Long>()
    private val apiCallCounts = ConcurrentHashMap<String, Int>()

    /** 在线歌词「未找到」的短期记忆，避免冷门歌每次播放都把全部来源重打一遍。 */
    private val lyricsMissCache = com.theveloper.pixelplay.data.network.lyrics.LyricsMissCache(context)

    // Gson for JSON cache
    private val gson = Gson()

    /**
     * Executes multiple remote search strategies in parallel and returns the first non-empty result set.
     * This keeps search responsive while preserving the existing "first useful strategy wins" behavior.
     */
    private suspend fun runSearchStrategiesFast(
        strategies: List<RemoteSearchStrategy>
    ): List<LrcLibResponse> = coroutineScope {
        if (strategies.isEmpty()) return@coroutineScope emptyList()

        val channel = Channel<RemoteSearchBatch>(capacity = strategies.size)
        val jobs = strategies.map { strategy ->
            launch {
                val responses = runCatching {
                    withNetworkRetry(operationName = "lrclib_strategy:${strategy.name}") {
                        strategy.request()
                    }
                }.getOrElse { error ->
                    Log.d(
                        TAG,
                        "Strategy ${strategy.name} failed after retries: ${error.message}"
                    )
                    null
                }
                    ?.toList()
                    .orEmpty()
                channel.trySend(
                    RemoteSearchBatch(
                        strategyName = strategy.name,
                        responses = responses
                    )
                )
            }
        }

        repeat(strategies.size) {
            val batch = channel.receive()
            if (batch.responses.isNotEmpty()) {
                Log.d(TAG, "Fast search hit from strategy: ${batch.strategyName} (${batch.responses.size} results)")
                jobs.forEach { it.cancel() }
                channel.close()
                return@coroutineScope batch.responses.distinctBy { it.id }
            }
        }

        channel.close()
        emptyList()
    }

    private suspend fun <T> withNetworkRetry(
        operationName: String,
        maxAttempts: Int = NETWORK_RETRY_ATTEMPTS,
        initialDelayMs: Long = NETWORK_RETRY_INITIAL_DELAY_MS,
        shouldRetry: (Throwable) -> Boolean = { it is IOException || (it is HttpException && (it.code() == 429 || it.code() >= 500)) },
        block: suspend () -> T
    ): T {
        return NetworkRetryUtils.withNetworkRetry(
            operationName = operationName,
            maxAttempts = maxAttempts,
            initialDelayMs = initialDelayMs,
            shouldRetry = shouldRetry,
            onRetry = { attempt, attempts, throwable ->
                Log.d(
                    TAG,
                    "Retrying $operationName after failure ($attempt/$attempts): ${throwable.message}"
                )
            },
            block = block
        )
    }

    private fun Int.isRetryableHttpStatusCode(): Boolean {
        return this == 429 || this in 500..599
    }

    /**
     * Calculate delay needed before next API call (matching Rhythm)
     */
    private fun calculateApiDelay(apiName: String, currentTime: Long): Long {
        val lastCall = lastApiCalls[apiName] ?: 0L
        val minDelay = when (apiName.lowercase()) {
            "lrclib" -> LRCLIB_MIN_DELAY
            else -> 250L
        }

        val timeSinceLastCall = currentTime - lastCall
        if (timeSinceLastCall < minDelay) {
            return minDelay - timeSinceLastCall
        }

        // Check if we're making too many calls per minute
        val callsInLastMinute = apiCallCounts[apiName] ?: 0
        if (callsInLastMinute >= MAX_CALLS_PER_MINUTE) {
            // Exponential backoff
            return minDelay * 2
        }

        return 0L
    }

    /**
     * Update last API call timestamp (matching Rhythm)
     */
    private fun updateLastApiCall(apiName: String, timestamp: Long) {
        lastApiCalls[apiName] = timestamp

        // Update call count for rate limiting
        val currentCount = apiCallCounts[apiName] ?: 0
        apiCallCounts[apiName] = currentCount + 1

        // Reset counter every minute
        if (currentCount == 0) {
            repositoryScope.launch {
                delay(60000)
                apiCallCounts[apiName] = 0
            }
        }
    }

    /**
     * Main lyrics fetching method with source preference support (matching Rhythm)
     */
    override suspend fun getLyrics(
        song: Song,
        sourcePreference: LyricsSourcePreference,
        forceRefresh: Boolean
    ): Lyrics? = withContext(Dispatchers.IO) {
        val cacheKey = generateCacheKey(song)
        val isNeteaseTrack = isTrueNeteaseSong(song)
        // B 站视频：歌词必须实时从视频字幕拉取（"就用 b 站的字幕"），
        // 若走缓存会命中之前普通歌词（LRCLIB 等），字幕永远不会显示
        val isBilibiliTrack = isBilibiliSong(song)
        
        Log.d(TAG, "===== FETCH LYRICS START: ${song.displayArtist} - ${song.title} (forceRefresh=$forceRefresh, source=$sourcePreference) =====")

        // Check in-memory cache unless force refresh (early return - matching Rhythm)
        if (!forceRefresh && !isNeteaseTrack && !isBilibiliTrack) {
            lyricsCache.get(cacheKey)?.let { cached ->
                if (!LyricsUtils.hasSuspiciousWordTimings(cached)) {
                    Log.d(TAG, "===== RETURNING IN-MEMORY CACHED LYRICS =====")
                    return@withContext cached
                }
                lyricsCache.remove(cacheKey)
                Log.d(TAG, "===== DROPPING MEMORY CACHE WITH SUSPICIOUS WORD TIMINGS =====")
            }
            Log.d(TAG, "===== NO IN-MEMORY CACHE HIT, proceeding to fetch =====")
        } else if (!forceRefresh && (isNeteaseTrack || isBilibiliTrack)) {
            Log.d(TAG, "===== BYPASSING IN-MEMORY CACHE FOR NETEASE/BILIBILI TRACK =====")
        } else {
            Log.d(TAG, "===== FORCE REFRESH - BYPASSING IN-MEMORY CACHE =====")
        }

        if (!forceRefresh && !isNeteaseTrack && !isBilibiliTrack) {
            loadStoredLyrics(song, cacheKey, includeMemoryCache = false)?.let { stored ->
                if (!LyricsUtils.hasSuspiciousWordTimings(stored.first)) {
                    lyricsCache.put(cacheKey, stored.first)
                    Log.d(TAG, "===== RETURNING STORED LYRICS WITHOUT REMOTE FETCH =====")
                    return@withContext stored.first
                }
                Log.d(TAG, "===== DROPPING STORED LYRICS WITH SUSPICIOUS WORD TIMINGS =====")
            }
        } else if (!forceRefresh && (isNeteaseTrack || isBilibiliTrack)) {
            // 网易云歌曲：跳过数据库/JSON 陈旧缓存，直接从 Netease API 获取
            // 否则会显示上一首歌的歌词（因为 song.id 可能与数据库中旧条目冲突）
            // 但保留磁盘 JSON 作为 API 失败后的兜底（在 fetchLyricsFromAPI 内部）
            // B 站歌曲：同上，必须走 API 实时拉字幕
            Log.d(TAG, "===== BYPASSING STORED LYRICS FOR NETEASE/BILIBILI TRACK — fetching from API =====")
        }

        // ⚡ 网易云/落雪在线歌曲：优先读版本化 JSON 磁盘缓存（按 song.id 键控 + 版本校验，
        //   resetLyrics 时会删除）。此前缓存读取位于 fetchLyricsFromAPI 内部、内置源网络
        //   请求之后——每次播放都得先打一发内置源接口，接口慢/失败时耗尽超时预算，
        //   明明磁盘里有歌词却最终显示"暂无歌词"。B 站歌曲保持实时拉字幕，不走此缓存。
        if (!forceRefresh && isNeteaseTrack && !isBilibiliTrack) {
            loadLocalLyricsJson(song)?.let { cachedJson ->
                lyricsCache.put(cacheKey, cachedJson)
                Log.d(TAG, "===== RETURNING VERSIONED JSON CACHE FOR NETEASE/CLOUD TRACK =====")
                return@withContext cachedJson
            }
        }

        // Define source fetchers (matching Rhythm pattern)
        val fetchFromLocal: suspend () -> Lyrics? = {
            findLocalLyricsFile(song)
        }

        val fetchFromEmbedded: suspend () -> Lyrics? = {
            loadEmbeddedLyricsFromMetadata(song)
        }

        val fetchFromAPI: suspend () -> Lyrics? = {
            try {
                kotlinx.coroutines.withTimeout(20000L) {
                    fetchLyricsFromAPI(song, forceRefresh)
                }
            } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                Log.w(TAG, "Lyrics API fetch timed out for: ${song.title}")
                null
            } catch (e: Exception) {
                Log.w(TAG, "Lyrics API fetch failed: ${e.message}")
                null
            }
        }

        // Try sources in order based on preference, with fallback (matching Rhythm)
        // B 站视频：强制 API 优先（字幕优先，不让本地/内嵌歌词抢前）
        val sourceFetchers = when {
            isBilibiliTrack -> listOf(fetchFromAPI, fetchFromEmbedded, fetchFromLocal)
            else -> when (sourcePreference) {
                LyricsSourcePreference.API_FIRST -> listOf(fetchFromAPI, fetchFromEmbedded, fetchFromLocal)
                LyricsSourcePreference.EMBEDDED_FIRST -> listOf(fetchFromEmbedded, fetchFromAPI, fetchFromLocal)
                LyricsSourcePreference.LOCAL_FIRST -> listOf(fetchFromLocal, fetchFromEmbedded, fetchFromAPI)
            }
        }

        // Try each source in order until we find lyrics (early return on success)
        for ((index, fetcher) in sourceFetchers.withIndex()) {
            try {
                val lyrics = fetcher()
                if (lyrics != null && lyrics.isValid()) {
                    val sourceName = when (index) {
                        0 -> when (sourcePreference) {
                            LyricsSourcePreference.API_FIRST -> "API"
                            LyricsSourcePreference.EMBEDDED_FIRST -> "Embedded"
                            LyricsSourcePreference.LOCAL_FIRST -> "Local"
                        }
                        1 -> when (sourcePreference) {
                            LyricsSourcePreference.API_FIRST -> "Embedded"
                            LyricsSourcePreference.EMBEDDED_FIRST -> "API"
                            LyricsSourcePreference.LOCAL_FIRST -> "Embedded"
                        }
                        else -> when (sourcePreference) {
                            LyricsSourcePreference.API_FIRST -> "Local"
                            LyricsSourcePreference.EMBEDDED_FIRST -> "Local"
                            LyricsSourcePreference.LOCAL_FIRST -> "API"
                        }
                    }
                    Log.d(TAG, "Found lyrics from $sourceName for: ${song.displayArtist} - ${song.title}")
                    
                    // Cache the result
                    lyricsCache.put(cacheKey, lyrics)
                    
                    // Save to JSON disk cache if from API
                    if (sourceName == "API") {
                        saveLocalLyricsJson(song, lyrics)
                    }
                    
                    return@withContext lyrics
                }
            } catch (e: Exception) {
                Log.w(TAG, "Error fetching from source ${index + 1}: ${e.message}")
                // Continue to next source
            }
        }

        // No lyrics found from any source
        Log.d(TAG, "No lyrics found from any source for: ${song.displayArtist} - ${song.title}")
        return@withContext null
    }

    override suspend fun getStoredLyrics(song: Song): Pair<Lyrics, String>? = withContext(Dispatchers.IO) {
        val cacheKey = generateCacheKey(song)
        // 网易云歌曲：不信任数据库/JSON 存储的歌词，避免显示错误歌曲歌词
        if (isNeteaseSong(song)) return@withContext null
        loadStoredLyrics(song, cacheKey, includeMemoryCache = true)?.also { stored ->
            lyricsCache.put(cacheKey, stored.first)
        }
    }

    override suspend fun getStoredRawLyrics(song: Song): String? = withContext(Dispatchers.IO) {
        val cacheKey = generateCacheKey(song)
        loadStoredLyrics(song, cacheKey, includeMemoryCache = true)?.second
    }

    /**
     * 内置源（酷我/QQ/酷狗/咪咕）歌词：解析 cloud://lx/ JSON 里的 source，走 BuiltInSourceSearchApi。
     * 失败返回 null，由上层走 Netease API / LRCLIB 兜底。
     */
    private suspend fun fetchLyricsFromBuiltInSource(song: Song): Lyrics? {
        // ⚡ 专用 QQ URI（qqmusic://{mid}）：按 tx 内建源取词，不再回落网易云
        if (song.contentUriString.startsWith("qqmusic://", ignoreCase = true)) {
            val mid = song.qqMusicMid
                ?: song.contentUriString.substringAfter("qqmusic://").takeIf { it.isNotBlank() }
                ?: return null
            return fetchBuiltInLyrics(
                "tx",
                LxSongInfo(
                    id = mid,
                    songmid = mid,
                    hash = "",
                    name = song.title,
                    singer = song.displayArtist,
                    albumName = song.album,
                    duration = song.duration,
                    pic = "",
                    source = "tx"
                )
            )
        }

        val songInfo = parseCloudLxSongInfo(song) ?: buildLxSongInfoFromCloudFields(song) ?: return null
        val source = songInfo.source.takeIf { it.isNotBlank() } ?: parseCloudLxSource(song) ?: return null

        // ① 用户 JS 音源优先：lx userApi 的 lyric 动作（大多数脚本不实现，失败就继续内置源）
        runCatching {
            lxJsEngine.getLyric(source, songInfo.toLxMusicInfoMap())
        }.getOrNull()?.let { lxLyric ->
            val raw = buildString {
                append(lxLyric.lyric)
                lxLyric.tlyric?.takeIf { it.isNotBlank() }?.let { append('\n').append(it) }
                lxLyric.rlyric?.takeIf { it.isNotBlank() }?.let { append('\n').append(it) }
                lxLyric.lxlyric?.takeIf { it.isNotBlank() }?.let { append('\n').append(it) }
            }
            val parsed = LyricsUtils.parseLyrics(raw)
            if (parsed.isValid()) {
                return parsed.copy(areFromRemote = true)
            }
        }

        // ①.5 ⚡ 酷狗 KRC 逐字优先：内置 kg 源的行级接口只给普通 LRC，
        //    逐字（卡拉OK）需要 `<offset,dur>词` 级时间轴。这里先走
        //    KugouLyricsProvider（krcs 搜索 / 签名 hash 直取，返回酷狗逐字正文），
        //    命中带 `<` 逐字标记的候选就直接用；拿不到再走行级内置接口。
        if (source.equals("kg", ignoreCase = true) && songInfo.hash.isNotBlank()) {
            val wordLevel = runCatching {
                kugouLyricsProvider.search(
                    com.theveloper.pixelplay.data.network.lyrics.providers.LyricsQuery(
                        title = song.title,
                        artist = song.displayArtist,
                        album = song.album,
                        durationMs = song.duration,
                        song = song,
                    )
                )
            }.getOrNull()
                ?.firstOrNull { it.hasWordSync && it.hasSyncedContent }
            if (wordLevel != null) {
                val parsed = LyricsUtils.parseLyrics(wordLevel.rawLyrics)
                val hasWords = parsed.synced?.any { !it.words.isNullOrEmpty() } == true
                if (parsed.isValid() && hasWords) {
                    LogUtils.d(
                        this@LyricsRepositoryImpl,
                        "Fetched kugou word-level (krc) lyrics for: ${song.title}"
                    )
                    return parsed.copy(areFromRemote = true)
                }
            }
        }

        // ② 内置源（酷我/QQ/酷狗/咪咕/网易云）兜底
        if (!builtInSourceSearchApi.isSupported(source)) return null
        return fetchBuiltInLyrics(source, songInfo)
    }

    /**
     * 对已落库/已下载但 contentUri 不是 cloud://lx 的在线歌曲，用 cloudSource + cloudId
     * 还原 LxSongInfo，保证 QQ/酷我/咪咕/酷狗仍能走对应平台的内置歌词接口。
     */
    private fun buildLxSongInfoFromCloudFields(song: Song): LxSongInfo? {
        val platform = com.theveloper.pixelplay.data.network.lyrics.providers
            .resolveLyricsPlatformSource(song) ?: return null
        val source = when (platform) {
            "tx" -> "tx"
            "kg" -> "kg"
            "kw" -> "kw"
            "mg" -> "mg"
            else -> return null
        }
        val rawId: String? = song.cloudId?.takeIf { it.isNotBlank() }
            ?: if (source == "tx") song.qqMusicMid else null
        val id: String = rawId?.takeIf { it.isNotBlank() } ?: return null
        return LxSongInfo(
            id = id,
            songmid = if (source == "tx") id else "",
            hash = if (source == "kg") id else "",
            name = song.title,
            singer = song.displayArtist,
            albumName = song.album,
            duration = song.duration,
            pic = song.albumArtUriString.orEmpty(),
            source = source,
        )
    }

    /** 统一的内建源取词入口：请求 → 解析 → 校验 */
    private suspend fun fetchBuiltInLyrics(source: String, songInfo: LxSongInfo): Lyrics? {
        val raw = builtInSourceSearchApi.getLyric(source, songInfo).getOrNull() ?: return null
        val parsed = LyricsUtils.parseLyrics(raw)
        return parsed.takeIf { it.isValid() }?.copy(areFromRemote = true)
    }

    /** 从 cloud://lx/{json} 解析出 source 字段，非 cloud://lx 返回 null */
    private fun parseCloudLxSource(song: Song): String? {
        val info = parseCloudLxSongInfo(song) ?: return null
        return info.source.takeIf { it.isNotBlank() }
    }

    /** 解析 cloud://lx/{urlencoded json} 为 LxSongInfo，供内置源歌词/搜索使用 */
    private fun parseCloudLxSongInfo(song: Song): LxSongInfo? {
        val uri = song.contentUriString
        if (!uri.startsWith("cloud://lx/", ignoreCase = true)) return null
        val encoded = uri.substringAfter("cloud://lx/")
        return runCatching {
            val jsonStr = java.net.URLDecoder.decode(encoded, "UTF-8")
            val obj = org.json.JSONObject(jsonStr)
            LxSongInfo(
                id = obj.optString("id", ""),
                songmid = obj.optString("songmid", ""),
                hash = obj.optString("hash", ""),
                name = obj.optString("name", ""),
                singer = obj.optString("singer", ""),
                albumName = obj.optString("album", ""),
                duration = obj.optLong("duration", 0L),
                pic = obj.optString("pic", ""),
                source = obj.optString("source", "")
            )
        }.getOrNull()
    }

    private fun builtInSourceTag(song: Song): String =
        if (song.contentUriString.startsWith("qqmusic://", ignoreCase = true)) "tx"
        else parseCloudLxSource(song) ?: "unknown"

    /**
     * 提取酷狗 hash：听书章节 `kgaudio://{urlEncodedJson}` 与酷狗在线歌 `cloud://lx/{json}`（source=kg）。
     *
     * 听书章节的 contentUri 是 kgaudio:// 占位，不属 cloud://lx，走不到内置源 —— 以前这类
     * 有声书完全没有歌词来源，最终落到网易云/AMLLDB/LRCLIB 搜书名，结果永远是「暂无歌词」。
     * 这里统一取 hash，交给 [KugouAudiobookApi.fetchLyric] 走酷狗官方歌词接口。
     * 其它来源（网易云/QQ/酷我/咪咕）返回 null，避免拿错家的 hash 去酷狗查。
     */
    private fun extractKugouHash(song: Song): String? {
        val uri = song.contentUriString
        if (uri.startsWith("kgaudio://", ignoreCase = true)) {
            val encoded = uri.substringAfter("kgaudio://")
            if (encoded.isBlank()) return null
            return runCatching {
                org.json.JSONObject(java.net.URLDecoder.decode(encoded, "UTF-8"))
                    .optString("hash")
                    .takeIf { it.isNotBlank() }
            }.getOrNull()
        }
        val info = parseCloudLxSongInfo(song) ?: return null
        if (!info.source.equals("kg", ignoreCase = true)) return null
        return info.hash.takeIf { it.isNotBlank() }
    }

    /** Lyrics → 原始 LRC 文本（用于落库/缓存，格式与 fetchFromRemote 内 ncm 转换一致） */
    private fun lyricsToLrc(lyrics: Lyrics): String {
        if (!lyrics.synced.isNullOrEmpty()) {
            return lyrics.synced.joinToString("\n") { line ->
                val ms = line.time.toLong()
                val totalSec = ms / 1000L
                val minutes = totalSec / 60
                val sec = totalSec % 60
                val centi = (ms % 1000) / 10
                val timestamp = "[%02d:%02d.%02d]".format(minutes, sec, centi)
                val mainLine = "$timestamp${line.line}"
                if (!line.translation.isNullOrBlank()) {
                    "$mainLine\n$timestamp${line.translation}"
                } else {
                    mainLine
                }
            }
        }
        return lyrics.plain?.joinToString("\n").orEmpty()
    }

    /**
     * Fetches lyrics from LRCLIB API with rate limiting (matching Rhythm).
     * For Netease songs: try Netease API → AMLLDB → LRCLIB search strategies.
     * For local songs: try JSON cache → LRCLIB search strategies.
     */
    private suspend fun fetchLyricsFromAPI(song: Song, forceRefresh: Boolean = false): Lyrics? = withContext(Dispatchers.IO) {
        // B 站视频：视频字幕就是这首歌的“官方歌词”，优先实时拉取（不参与多源竞速）。
        val bilibiliBvid = resolveBilibiliBvid(song)
        val api = apiProviderPreferences.current()
        if (bilibiliBvid != null && api.bilibiliLyricsEnabled) {
            val subtitleLrc = try {
                // 20s：内部要串行打 spi → nav → wbi/v2 → 两次字幕 JSON（nav 失败还会 1s/2s/3s 退避重试），
                // 原来给 5s 必然不够，表现为 B 站歌曲永远「暂无歌词」。
                // warmUpSession 进程内只真跑一次，第二次起直接命中缓存。
                kotlinx.coroutines.withTimeout(20_000L) {
                    bilibiliSearchApi.warmUpSession()
                    bilibiliSearchApi.getBilibiliSubtitleLrc(
                        bvid = bilibiliBvid,
                        cid = resolveBilibiliCid(song)
                    )
                }
            } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                Log.w(TAG, "Bilibili subtitle fetch timed out for: ${song.title}")
                null
            }
            if (subtitleLrc != null) {
                val parsed = LyricsUtils.parseLyrics(subtitleLrc)
                if (parsed.isValid()) {
                    val result = parsed.copy(areFromRemote = true)
                    saveLocalLyricsJson(song, result)
                    return@withContext result
                }
            } else {
                Log.d(TAG, "No Bilibili subtitles available, falling back to lyrics APIs")
            }
        }

        // 多源检索：并发竞速或按用户顺序逐个尝试，来源开关/顺序/策略见「API 管理」。
        val query = LyricsQuery(
            title = song.title,
            artist = song.displayArtist,
            album = song.album,
            durationMs = song.duration,
            song = song,
        )
        val missKey = com.theveloper.pixelplay.data.network.lyrics.LyricsMissCache.buildKey(
            title = song.title,
            artist = song.displayArtist,
            durationMs = song.duration,
            enabledProviders = api.enabledLyricsProviders.map { it.name },
        )
        if (!forceRefresh && lyricsMissCache.shouldSkip(missKey)) {
            Log.d(TAG, "Skipping lyrics network due to recent miss for: ${song.title}")
            if (!forceRefresh) {
                loadLocalLyricsJson(song)?.let { return@withContext it }
            }
            return@withContext null
        }

        val providers = buildLyricsProviders(song)
        val best = lyricsOrchestrator.fetchBestMatch(query, providers)
        if (best != null) {
            val parsed = best.parsedLyrics ?: LyricsUtils.parseLyrics(best.rawLyrics)
            if (parsed.isValid()) {
                val result = if (parsed.areFromRemote) parsed else parsed.copy(areFromRemote = true)
                Log.d(TAG, "Lyrics hit from ${best.providerId.name} for: ${song.displayArtist} - ${song.title}")
                lyricsMissCache.recordHit(missKey)
                saveLocalLyricsJson(song, result)
                return@withContext result
            }
        }

        // 全部在线来源失败：版本化 JSON 磁盘缓存兜底（强制刷新时跳过）。
        if (!forceRefresh) {
            loadLocalLyricsJson(song)?.let { cached ->
                Log.d(TAG, "===== LOADED LYRICS FROM JSON DISK CACHE =====")
                return@withContext cached
            }
            lyricsMissCache.recordMiss(missKey)
        }

        Log.d(TAG, "No lyrics found from online sources for: ${song.displayArtist} - ${song.title}")
        return@withContext null
    }

    /**
     * 本次检索的 Provider 列表。
     *
     * 平台精确来源（网易云 / AMLL / 内置源 / 酷狗 hash / LRCLIB）用 [InlineLyricsProvider]
     * 包装现有实现；关键词来源使用单例。是否启用由 [ApiProviderPreferences] 快照控制，
     * 排序由 [MultiProviderLyricsOrchestrator] 负责。
     */
    private fun buildLyricsProviders(song: Song): List<LyricsProvider> {
        val cloudLx = song.contentUriString.startsWith("cloud://lx/", ignoreCase = true)
        val qqMusicUri = song.contentUriString.startsWith("qqmusic://", ignoreCase = true)
        val builtInPlatform = com.theveloper.pixelplay.data.network.lyrics.providers
            .isBuiltInLyricsPlatformSong(song)
        val neteaseSpecific = isTrueNeteaseSong(song)
        val hasNeteaseId = resolveNeteaseSongId(song) != null

        return listOf(
            InlineLyricsProvider(
                id = LyricsProviderId.NETEASE,
                timeoutMs = 12_000L,
                isAvailable = { neteaseSpecific && hasNeteaseId },
            ) { fetchFromNeteaseApi(song) },
            InlineLyricsProvider(
                id = LyricsProviderId.AMLL,
                timeoutMs = 6_000L,
                isAvailable = { neteaseSpecific && hasNeteaseId },
            ) { fetchFromAmlldb(song) },
            InlineLyricsProvider(
                id = LyricsProviderId.BUILT_IN,
                timeoutMs = 8_000L,
                isAvailable = { cloudLx || qqMusicUri || builtInPlatform },
            ) { fetchLyricsFromBuiltInSource(song) },
            InlineLyricsProvider(
                id = LyricsProviderId.LRCLIB,
                timeoutMs = 8_000L,
            ) { fetchFromLrcLib(song) },
            kugouLyricsProvider,
            lrcRedLyricsProvider,
            betterLyricsProvider,
            paxsenixLyricsProvider,
            lyricsOvhProvider,
        )
    }

    /** 单个歌词来源的时间片：与 [LYRICS_STEP_TOTAL_BUDGET_MS] 配合，避免单源挂住拖垮整条链 */
    private fun stepBudgetMs(tag: String): Long = when (tag) {
        // 内部已是"官方 8s + 镜像 6s"，这里给足一点避免被外层提前掐断
        "netease" -> 16_000L
        "kugou" -> 6_000L
        "amll" -> 8_000L
        "lrclib" -> 8_000L
        "builtin" -> 6_000L
        else -> 5_000L
    }

    /** LRCLIB 在线歌词（海外服务，可在「API 管理」中关闭） */
    private suspend fun fetchFromLrcLib(song: Song): Lyrics? {
        // Apply rate limiting
        val currentTime = System.currentTimeMillis()
        val delayNeeded = calculateApiDelay("lrclib", currentTime)
        if (delayNeeded > 0) {
            Log.d(TAG, "Rate limiting: waiting ${delayNeeded}ms before API call")
            delay(delayNeeded)
        }
        updateLastApiCall("lrclib", System.currentTimeMillis())

        try {
            val cleanArtist = song.displayArtist.trim().replace(Regex("\\(.*?\\)"), "").trim()
            val cleanTitle = song.title.trim().replace(Regex("\\(.*?\\)"), "").trim()
            val simplifiedArtist = cleanArtist.split(" feat.", " ft.", " featuring").first().trim()
            val simplifiedTitle = cleanTitle.split(" feat.", " ft.", " featuring").first().trim()
            val useSimplifiedStrategy =
                simplifiedArtist != cleanArtist || simplifiedTitle != cleanTitle

            val searchStrategies = buildList {
                add(
                    RemoteSearchStrategy("track+artist") {
                        lrcLibApiService.searchLyrics(trackName = cleanTitle, artistName = cleanArtist)
                    }
                )
                add(
                    RemoteSearchStrategy("combined_query") {
                        lrcLibApiService.searchLyrics(query = "$cleanArtist $cleanTitle")
                    }
                )
                if (useSimplifiedStrategy) {
                    add(
                        RemoteSearchStrategy("simplified_track+artist") {
                            lrcLibApiService.searchLyrics(trackName = simplifiedTitle, artistName = simplifiedArtist)
                        }
                    )
                }
                
                // Smart title cleanup strategy (removes leading digits/spaces and truncates at -, (, ))
                val smartTitle = cleanTitleSmart(cleanTitle)
                if (smartTitle != cleanTitle && smartTitle.isNotBlank() &&
                    !isTooGenericSmartTitle(smartTitle, cleanTitle)
                ) {
                    Log.d(TAG, "Adding smart search strategy for: '$smartTitle' (orig: '$cleanTitle')")
                    add(RemoteSearchStrategy("smart_track_only") {
                        lrcLibApiService.searchLyrics(trackName = smartTitle)
                    })
                }
            }

            var results = runSearchStrategiesFast(searchStrategies)

            // Strategy 4: Aggressive fallback - remove artist and trim title at separators
            if (results.isEmpty()) {
                 val separators = charArrayOf('-', ',', '(', ')', '$', '#', ':', '%')
                 val index = cleanTitle.indexOfAny(separators)
                 if (index != -1) {
                     val superCleanTitle = cleanTitle.substring(0, index).trim()
                     if (superCleanTitle.isNotEmpty()) {
                          Log.d(TAG, "Strategy 4: Searching with super simplified title: '$superCleanTitle' (no artist)")
                          val fallbackResults = runCatching {
                                withNetworkRetry(operationName = "lrclib_super_clean_search") {
                                    lrcLibApiService.searchLyrics(trackName = superCleanTitle)
                                }
                          }.getOrNull()
                          if (!fallbackResults.isNullOrEmpty()) {
                              results = fallbackResults.toList()
                          }
                     }
                 }
            }

            if (results.isEmpty()) {
                Log.d(TAG, "No results from LRCLIB API")
                return null
            }

            val bestMatch = rankRemoteLyricsMatches(
                song = song,
                responses = results,
                mode = RemoteLyricsMatchMode.AUTOMATIC
            ).firstOrNull()?.response

            if (bestMatch != null) {
                val rawLyrics = bestMatch.syncedLyrics ?: bestMatch.plainLyrics
                if (!rawLyrics.isNullOrBlank()) {
                    val parsedLyrics = LyricsUtils.parseLyrics(rawLyrics).copy(areFromRemote = true)
                    if (parsedLyrics.isValid()) {
                        Log.d(TAG, "LRCLIB lyrics found - Synced: ${!bestMatch.syncedLyrics.isNullOrBlank()}, Plain: ${!bestMatch.plainLyrics.isNullOrBlank()}")
                        
                        // Save to database
                        try {
                            lyricsDao.insert(
                                com.theveloper.pixelplay.data.database.LyricsEntity(
                                    songId = song.id.toLong(),
                                    content = rawLyrics,
                                    isSynced = !bestMatch.syncedLyrics.isNullOrBlank(),
                                    source = "remote"
                                )
                            )
                        } catch (e: NumberFormatException) {
                            Log.w(TAG, "Skipping database save for non-numeric song ID: ${song.id} (likely Telegram song). Lyrics will be cached in JSON.")
                        }
                        
                        return parsedLyrics
                    }
                }
            }

            return null
        } catch (e: Exception) {
            Log.e(TAG, "LRCLIB lyrics fetch failed: ${e.message}", e)
            return null
        }
    }

    private fun hasLyrics(response: LrcLibResponse): Boolean =
        !response.plainLyrics.isNullOrBlank() || !response.syncedLyrics.isNullOrBlank()

    private fun hasSyncedLyrics(response: LrcLibResponse): Boolean =
        !response.syncedLyrics.isNullOrBlank()

    private fun rankRemoteLyricsMatches(
        song: Song,
        responses: List<LrcLibResponse>,
        mode: RemoteLyricsMatchMode
    ): List<RemoteLyricsMatch> {
        val songDurationSeconds = song.duration / 1000.0
        if (songDurationSeconds <= 0.0) return emptyList()

        return responses
            .mapNotNull { response ->
                val score = remoteLyricsMatchScore(
                    song = song,
                    response = response,
                    mode = mode,
                    songDurationSeconds = songDurationSeconds
                ) ?: return@mapNotNull null
                RemoteLyricsMatch(response, score)
            }
            .sortedWith(
                compareByDescending<RemoteLyricsMatch> { it.score }
                    .thenByDescending { hasSyncedLyrics(it.response) }
                    .thenBy { abs(it.response.duration - songDurationSeconds) }
            )
    }

    private fun remoteLyricsMatchScore(
        song: Song,
        response: LrcLibResponse,
        mode: RemoteLyricsMatchMode,
        songDurationSeconds: Double
    ): Int? {
        if (!hasLyrics(response) || response.duration <= 0.0) return null
        if (!variantDescriptorsCompatible(song, response)) return null

        val hasSynced = hasSyncedLyrics(response)
        val durationTolerance = remoteDurationToleranceSeconds(songDurationSeconds, hasSynced, mode)
        val durationDiff = abs(response.duration - songDurationSeconds)
        if (durationDiff > durationTolerance) return null

        val titleScore = titleMatchScore(song.title, response.name, mode) ?: return null
        val artistScore = artistMatchScore(song.displayArtist, response.artistName)
        if (!isUnknownArtist(song.displayArtist) && artistScore == null) return null

        val durationScore = (durationTolerance - durationDiff).coerceAtLeast(0.0).toInt()
        val syncedScore = if (hasSynced) 10 else 0
        return titleScore + (artistScore ?: 0) + durationScore + syncedScore
    }

    private fun remoteDurationToleranceSeconds(
        songDurationSeconds: Double,
        hasSyncedLyrics: Boolean,
        mode: RemoteLyricsMatchMode
    ): Double {
        return when (mode) {
            RemoteLyricsMatchMode.AUTOMATIC -> {
                if (hasSyncedLyrics) {
                    (songDurationSeconds * 0.02).coerceIn(5.0, 8.0)
                } else {
                    (songDurationSeconds * 0.04).coerceIn(8.0, 15.0)
                }
            }
            RemoteLyricsMatchMode.CANDIDATE -> 15.0
        }
    }

    private fun titleMatchScore(songTitle: String, responseTitle: String, mode: RemoteLyricsMatchMode): Int? {
        val songBase = baseTitleForMatching(songTitle)
        val responseBase = baseTitleForMatching(responseTitle)
        if (songBase.isBlank() || responseBase.isBlank()) return null

        if (songBase == responseBase) return 70

        val songTokens = matchTokens(songBase)
        val responseTokens = matchTokens(responseBase)
        if (songTokens.isEmpty() || responseTokens.isEmpty()) return null

        if (songTokens.size == 1 || responseTokens.size == 1) {
            return if (songTokens == responseTokens) 60 else null
        }

        if (containsWholePhrase(responseBase, songBase) || containsWholePhrase(songBase, responseBase)) {
            return if (mode == RemoteLyricsMatchMode.AUTOMATIC) 58 else 54
        }

        val overlap = songTokens.intersect(responseTokens).size
        val songCoverage = overlap.toDouble() / songTokens.size
        val responseCoverage = overlap.toDouble() / responseTokens.size
        val requiredSongCoverage = if (mode == RemoteLyricsMatchMode.AUTOMATIC) 0.85 else 0.75
        val requiredResponseCoverage = if (mode == RemoteLyricsMatchMode.AUTOMATIC) 0.70 else 0.55

        return if (songCoverage >= requiredSongCoverage && responseCoverage >= requiredResponseCoverage) {
            45
        } else {
            null
        }
    }

    private fun artistMatchScore(songArtist: String, responseArtist: String): Int? {
        if (isUnknownArtist(songArtist)) return 0

        val songBase = normalizeForMatch(songArtist)
        val responseBase = normalizeForMatch(responseArtist)
        if (songBase.isBlank() || responseBase.isBlank()) return null

        if (songBase == responseBase) return 30
        if (containsWholePhrase(responseBase, songBase) || containsWholePhrase(songBase, responseBase)) {
            return 22
        }

        val songTokens = artistTokens(songBase)
        val responseTokens = artistTokens(responseBase)
        if (songTokens.isEmpty() || responseTokens.isEmpty()) return null

        val overlap = songTokens.intersect(responseTokens).size
        val smallerArtistCoverage = overlap.toDouble() / minOf(songTokens.size, responseTokens.size)
        return if (smallerArtistCoverage >= 0.5) 12 else null
    }

    private fun variantDescriptorsCompatible(song: Song, response: LrcLibResponse): Boolean {
        val songVariants = timingVariantTokens(song.title) + timingVariantTokensFromFileName(song)
        val responseVariants = timingVariantTokens(response.name)

        if (songVariants.isEmpty()) {
            return responseVariants.isEmpty()
        }

        return responseVariants == songVariants
    }

    private fun baseTitleForMatching(title: String): String {
        var base = title.replace(Regex("""^\s*\d{1,3}\s*[\._-]\s+"""), "")

        base = BRACKETED_QUALIFIER_REGEX.replace(base) { match ->
            val qualifier = match.groupValues.getOrNull(1).orEmpty()
            if (shouldDropTitleQualifier(qualifier)) " " else " $qualifier "
        }

        var parts = TITLE_SEPARATOR_REGEX.split(base)
        while (parts.size > 1 && shouldDropTitleQualifier(parts.last())) {
            parts = parts.dropLast(1)
        }

        return normalizeForMatch(parts.joinToString(" "))
    }

    private fun shouldDropTitleQualifier(value: String): Boolean {
        val normalized = normalizeForMatch(value)
        if (normalized.isBlank()) return true
        return FEATURE_QUALIFIER_REGEX.containsMatchIn(value) ||
            timingVariantTokens(value).isNotEmpty() ||
            normalized in TITLE_DROP_QUALIFIERS
    }

    private fun timingVariantTokens(value: String): Set<String> {
        val normalized = normalizeForMatch(value)
        if (normalized.isBlank()) return emptySet()

        val tokens = matchTokens(normalized)
        val variants = tokens
            .filter { it in TIMING_VARIANT_KEYWORDS }
            .toMutableSet()

        if (Regex("""\bmash\s+up\b""").containsMatchIn(normalized)) {
            variants += "mashup"
        }
        if ("versus" in tokens || "vs" in tokens) {
            variants += "mashup"
        }

        return variants
    }

    private fun timingVariantTokensFromFileName(song: Song): Set<String> {
        val fileName = songFileName(song)
        if (fileName.isBlank()) return emptySet()

        val variants = BRACKETED_QUALIFIER_REGEX
            .findAll(fileName)
            .flatMap { match -> timingVariantTokens(match.groupValues.getOrNull(1).orEmpty()) }
            .toMutableSet()

        val titleBase = baseTitleForMatching(song.title)
        if (titleBase.isBlank()) return variants

        TITLE_SEPARATOR_REGEX.split(fileName).forEach { part ->
            val normalizedPart = normalizeForMatch(part)
            if (normalizedPart.startsWith("$titleBase ")) {
                variants += timingVariantTokens(normalizedPart.removePrefix(titleBase).trim())
            }
        }

        return variants
    }

    private fun songFileName(song: Song): String {
        if (song.path.isBlank()) return ""
        return runCatching { File(song.path).nameWithoutExtension }.getOrDefault("")
    }

    private fun artistTokens(normalizedArtist: String): Set<String> =
        matchTokens(normalizedArtist)
            .filterNot { it in ARTIST_CONNECTOR_TOKENS }
            .toSet()

    private fun matchTokens(normalizedValue: String): Set<String> =
        normalizedValue
            .split(' ')
            .filter { it.isNotBlank() }
            .toSet()

    private fun containsWholePhrase(haystack: String, needle: String): Boolean {
        if (needle.isBlank()) return false
        return Regex("""(?:^|\s)${Regex.escape(needle)}(?:\s|$)""").containsMatchIn(haystack)
    }

    private fun normalizeForMatch(value: String): String {
        val withoutDiacritics = Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("""\p{Mn}+"""), "")

        return withoutDiacritics
            .replace("&", " and ")
            .replace(Regex("""[\u2019'`]"""), "")
            .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
            .trim()
            .replace(Regex("""\s+"""), " ")
    }

    private fun isUnknownArtist(value: String): Boolean =
        normalizeForMatch(value) in UNKNOWN_ARTISTS

    private fun isNeteaseSong(song: Song): Boolean =
        song.neteaseId != null ||
        song.contentUriString.startsWith("netease://") ||
        song.contentUriString.startsWith("cloud://lx/")

    /**
     * ⚡ 对齐 lx-music 的按源取词：只有「真正的网易云歌」才走网易/AMLL ——
     *   - netease://{id} 或 neteaseId → 网易云
     *   - cloud://lx/{json}：内嵌 source=wy（或空）→ 网易云；tx/kg/mg/kw → 各自内建源
     * 此前 cloud://lx 一律按网易云处理，QQ/酷狗/咪咕/酷我的歌会先空耗 16s 网易时间片。
     */
    private fun isTrueNeteaseSong(song: Song): Boolean {
        if (song.contentUriString.startsWith("cloud://lx/", ignoreCase = true)) {
            val source = parseCloudLxSource(song)
            return source.isNullOrEmpty() || source.equals("wy", ignoreCase = true)
        }
        return song.neteaseId != null ||
            song.contentUriString.startsWith("netease://", ignoreCase = true)
    }

    /** B 站视频歌曲（bilibili:// 协议或带 bilibiliBvid），歌词应优先走视频字幕。 */
    private fun isBilibiliSong(song: Song): Boolean =
        song.bilibiliBvid?.startsWith("BV", ignoreCase = true) == true ||
        song.contentUriString.startsWith("bilibili://")

    /** 解析 B 站歌曲的 BV 号（优先 Song.bilibiliBvid，其次 bilibili:// 协议）。 */
    private fun resolveBilibiliBvid(song: Song): String? {
        song.bilibiliBvid?.takeIf { it.startsWith("BV", ignoreCase = true) }?.let { return it }
        if (song.contentUriString.startsWith("bilibili://")) {
            return song.contentUriString
                .removePrefix("bilibili://")
                .substringBefore("/")
                .takeIf { it.startsWith("BV", ignoreCase = true) }
        }
        return null
    }

    /** 解析 B 站歌曲的 cid（bilibili://{bvid}/{cid}/{aid}）；无法解析返回 0，由接口兜底。 */
    private fun resolveBilibiliCid(song: Song): Long {
        if (!song.contentUriString.startsWith("bilibili://")) return 0L
        val segments = song.contentUriString.removePrefix("bilibili://").split("/")
        return segments.getOrNull(1)?.toLongOrNull() ?: 0L
    }

    private fun resolveNeteaseSongId(song: Song): Long? {
        // 1) 优先 song.neteaseId（最准确）
        song.neteaseId?.let { if (it > 0L) return it }

        // 2) "netease://<id>" 格式 contentUri
        val uri = song.contentUriString
        if (uri.startsWith("netease://", ignoreCase = true)) {
            val hostPart = uri.removePrefix("netease://")
                .split('/')
                .firstOrNull()
                ?.toLongOrNull()
            if (hostPart != null && hostPart > 0L) return hostPart
        }

        // 3) "cloud://lx/{json}" 格式 contentUri（落雪/在线歌曲）
        if (uri.startsWith("cloud://lx/", ignoreCase = true)) {
            try {
                val tail = uri.removePrefix("cloud://lx/")
                val decoded = java.net.URLDecoder.decode(tail, "UTF-8")
                val jsonObj = org.json.JSONObject(decoded)
                val rawId = jsonObj.optString("id", "").trim()
                if (rawId.isNotBlank()) {
                    val n = rawId.toLongOrNull()
                    if (n != null && n > 0L) return n
                }
            } catch (_: Throwable) { }
        }

        // ⚠️ 移除兜底：song.id 本身为纯数字（cloud 歌曲的 hash 不是 netease ID）
        // 之前的 song.id.toLongOrNull() 回退会导致歌词请求发送到错误的 ID
        return null
    }

    private suspend fun fetchFromAmlldb(song: Song): Lyrics? = withContext(Dispatchers.IO) {
        val neteaseSongId = resolveNeteaseSongId(song) ?: return@withContext null
        val request = Request.Builder()
            .url("$AMLLDB_NCM_LYRICS_BASE_URL$neteaseSongId")
            .get()
            .build()

        try {
            val ttml = withNetworkRetry(
                operationName = "amlldb_fetch:$neteaseSongId",
                shouldRetry = { throwable -> throwable is IOException }
            ) {
                okHttpClient.newCall(request).execute().use { response ->
                    when {
                        response.isSuccessful -> response.body.string()
                        response.code.isRetryableHttpStatusCode() ->
                            throw IOException("AMLLDB HTTP ${response.code} for songId=$neteaseSongId")
                        else -> ""
                    }
                }
            }

            if (ttml.isBlank() || ttml.contains("歌词不存在")) return@withContext null
            val lrc = convertAmlTtmlToLrc(ttml) ?: return@withContext null
            val parsed = LyricsUtils.parseLyrics(lrc)
            if (!parsed.isValid()) return@withContext null
            return@withContext parsed.copy(areFromRemote = true)
        } catch (e: Exception) {
            Log.w(TAG, "AMLLDB fetch failed for $neteaseSongId: ${e.message}")
            return@withContext null
        }
    }

    /**
     * 通过 btwoa 的网易云镜像获取歌词（`/lyric?id=<songId>`）。
     * 对在线（lx）、netease 源或能解析出数字 id 的歌曲都可以走这里。
     */
    private suspend fun fetchFromNeteaseApi(song: Song): Lyrics? = withContext(Dispatchers.IO) {
        val songId = resolveNeteaseSongId(song)
            ?: return@withContext null
        if (songId <= 0L) return@withContext null

        val rawLrc = try {
            // 15s = 官方接口 8s + 镜像兜底 6s 的合计上限（见 LxSearchApi.getLyric）
            kotlinx.coroutines.withTimeout(15000L) {
                lxSearchApi.getLyric(songId = songId.toString())
            }
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            Log.w(TAG, "Netease API timeout for songId=$songId")
            null
        } catch (t: Throwable) {
            Log.w(TAG, "Netease API error for songId=$songId: ${t.message}")
            null
        }

        if (rawLrc == null) {
            Log.w(TAG, "Netease API returned null for songId=$songId")
            return@withContext null
        }
        val parsed = LyricsUtils.parseLyrics(rawLrc)
        if (!parsed.isValid()) return@withContext null
        return@withContext parsed.copy(areFromRemote = true)
    }

    private fun resolveLxSongId(song: Song): Long? {
        val uri = song.contentUriString
        if (!uri.startsWith("cloud://lx/", ignoreCase = true)) return null
        try {
            val tail = uri.removePrefix("cloud://lx/")
            val decoded = java.net.URLDecoder.decode(tail, "UTF-8")
            val jsonObj = org.json.JSONObject(decoded)
            val rawId = jsonObj.optString("id", "").trim()
            if (rawId.isNotBlank()) {
                val n = rawId.toLongOrNull()
                if (n != null && n > 0L) return n
            }
        } catch (_: Throwable) {
            // continue
        }
        return null
    }

    private fun convertAmlTtmlToLrc(ttml: String): String? {
        val lineRegex = Regex(
            "<p\\b[^>]*\\bbegin=\"([^\"]+)\"[^>]*>(.*?)</p>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        val spanRegex = Regex(
            "<span\\b([^>]*)>(.*?)</span>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        val beginAttrRegex = Regex("\\bbegin=\"([^\"]+)\"")
        val roleAttrRegex = Regex("\\bttm:role=\"([^\"]+)\"")

        val lrcLines = mutableListOf<String>()
        lineRegex.findAll(ttml).forEach { lineMatch ->
            val lineStartMs = parseTtmlTimeToMs(lineMatch.groupValues[1]) ?: return@forEach
            var inner = lineMatch.groupValues[2]
            val markerRegex = Regex("§§TS\\(([^)]+)\\)§§")

            inner = spanRegex.replace(inner) { spanMatch ->
                val attributes = spanMatch.groupValues[1]
                val role = roleAttrRegex.find(attributes)?.groupValues?.getOrNull(1)?.lowercase()
                if (role == "x-roman") {
                    return@replace ""
                }
                val wordStartMs = beginAttrRegex
                    .find(attributes)
                    ?.groupValues
                    ?.getOrNull(1)
                    ?.let(::parseTtmlTimeToMs)
                val text = decodeXmlEntities(spanMatch.groupValues[2])

                if (wordStartMs == null) {
                    // Keep visible text (e.g. translation) but do not inject word timing.
                    return@replace text
                }

                "§§TS(${formatTimestamp(wordStartMs.toInt())})§§$text"
            }

            val withoutXmlTags = decodeXmlEntities(inner.replace(Regex("<[^>]+>"), ""))
            val lrcInlineTagged = markerRegex.replace(withoutXmlTags, "<$1>")
            if (lrcInlineTagged.isBlank()) return@forEach

            lrcLines += "[${formatTimestamp(lineStartMs.toInt())}]$lrcInlineTagged"
        }

        return lrcLines.takeIf { it.isNotEmpty() }?.joinToString("\n")
    }

    private fun parseTtmlTimeToMs(value: String): Long? {
        val raw = value.trim()
        if (raw.isEmpty()) return null

        if (raw.endsWith("s")) {
            val seconds = raw.removeSuffix("s").toDoubleOrNull() ?: return null
            return (seconds * 1000.0).toLong()
        }

        val parts = raw.split(":")
        val secondsPart = parts.lastOrNull()?.toDoubleOrNull() ?: return null
        return when (parts.size) {
            3 -> {
                val hours = parts[0].toLongOrNull() ?: return null
                val minutes = parts[1].toLongOrNull() ?: return null
                (hours * 3_600_000L) + (minutes * 60_000L) + (secondsPart * 1000.0).toLong()
            }
            2 -> {
                val minutes = parts[0].toLongOrNull() ?: return null
                (minutes * 60_000L) + (secondsPart * 1000.0).toLong()
            }
            1 -> (secondsPart * 1000.0).toLong()
            else -> null
        }
    }

    private fun decodeXmlEntities(value: String): String =
        value
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#39;", "'")

    /**
     * Find local .lrc file next to the music file (matching Rhythm)
     */
    private suspend fun findLocalLyricsFile(song: Song): Lyrics? = withContext(Dispatchers.IO) {
        try {
            val songFile = File(song.path)
            val directory = songFile.parentFile ?: return@withContext null
            val songNameWithoutExt = songFile.nameWithoutExtension

            if (directory.exists()) {
                for (extension in LyricsImportSecurity.supportedFileExtensions()) {
                    val lyricsFile = File(directory, "$songNameWithoutExt.$extension")
                    if (!lyricsFile.exists() || !lyricsFile.canRead()) continue

                    val validated = readValidatedLocalLyrics(lyricsFile)
                    if (validated != null) {
                        Log.d(TAG, "===== FOUND LOCAL LYRICS FILE: ${lyricsFile.name} =====")
                        return@withContext validated.parsedLyrics
                    }
                }

                val cleanArtist = song.displayArtist.replace(Regex("[^a-zA-Z0-9]"), "_")
                val cleanTitle = song.title.replace(Regex("[^a-zA-Z0-9]"), "_")

                for (extension in LyricsImportSecurity.supportedFileExtensions()) {
                    val alternativeLyricsFile = File(directory, "${cleanArtist}_${cleanTitle}.$extension")
                    if (!alternativeLyricsFile.exists() || !alternativeLyricsFile.canRead()) continue

                    val validated = readValidatedLocalLyrics(alternativeLyricsFile)
                    if (validated != null) {
                        Log.d(TAG, "===== FOUND LOCAL LYRICS FILE (alt pattern): ${alternativeLyricsFile.name} =====")
                        return@withContext validated.parsedLyrics
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error searching for local lyrics file", e)
        }
        return@withContext null
    }

    private fun readValidatedLocalLyrics(file: File): com.theveloper.pixelplay.utils.ValidatedLyricsImport? {
        return when (val validation = LyricsImportSecurity.validateLocalLyricsFile(file)) {
            is LyricsImportValidationResult.Valid -> validation.value
            is LyricsImportValidationResult.Invalid -> null
        }
    }

    /**
     * Save lyrics to JSON disk cache (matching Rhythm)
     */
    private fun saveLocalLyricsJson(song: Song, lyrics: Lyrics) {
        try {
            val fileName = "${song.id}.json"
            val lyricsDir = File(context.filesDir, "lyrics")
            lyricsDir.mkdirs()

            val wordByWordLyrics = lyrics.synced
                ?.takeIf { lines -> lines.any { !it.words.isNullOrEmpty() } }
                ?.let(::toWordByWordLrc)

            // 关键：同时保存原文行和翻译行（相同时间戳）。
            // LyricsUtils.parseLyrics + pairTranslationLines 会自动按时间戳配对。
            val syncedLyrics = lyrics.synced?.joinToString("\n") { line ->
                val ts = formatTimestamp(line.time)
                if (!line.translation.isNullOrBlank()) {
                    "[$ts]${line.line}\n[$ts]${line.translation}"
                } else {
                    "[$ts]${line.line}"
                }
            }

            val lyricsData = LyricsData(
                plainLyrics = lyrics.plain?.joinToString("\n"),
                syncedLyrics = syncedLyrics,
                wordByWordLyrics = wordByWordLyrics
            )

            val file = File(lyricsDir, fileName)
            val json = gson.toJson(lyricsData)
            file.writeText(json)
            Log.d(TAG, "Saved lyrics to JSON cache: ${file.absolutePath}")
        } catch (e: Exception) {
            Log.e(TAG, "Error saving lyrics to JSON cache: ${e.message}", e)
        }
    }

    /**
     * Load lyrics from JSON disk cache (matching Rhythm)
     */
    private suspend fun loadLocalLyricsJson(song: Song): Lyrics? {
        try {
            val data = readLyricsJsonCache(song) ?: return null
            // 旧版本缓存（如修复"原文/翻译颠倒"之前的反向歌词）直接丢弃，强制重新拉取
            if (data.version < LYRICS_CACHE_VERSION) {
                Log.d(TAG, "Discarding stale lyrics JSON cache (version=${data.version}) for ${song.id}")
                return null
            }
            if (data.hasLyrics()) {
                val rawLyrics = data.wordByWordLyrics ?: data.syncedLyrics ?: data.plainLyrics
                val parsed = LyricsUtils.parseLyrics(rawLyrics)
                if (LyricsUtils.hasSuspiciousWordTimings(parsed)) {
                    // 旧解析器把 YRC 绝对词时间又加了一次行起点，缓存的逐字时间全是错的 → 丢弃重新拉取
                    Log.d(TAG, "Discarding lyrics JSON cache with suspicious word timings for ${song.id}")
                    return null
                }
                if (parsed.isValid()) {
                    val hasWordTimestamps = parsed.synced?.any { !it.words.isNullOrEmpty() } == true
                    if (!hasWordTimestamps && data.wordByWordLyrics.isNullOrBlank()) {
                        // Legacy cache may have flattened word-by-word lines.
                        // Recover richer raw lyrics from DB when available.
                        val persistedContent = song.id.toLongOrNull()
                            ?.let { lyricsDao.getLyrics(it)?.content }
                            ?.takeIf { it.isNotBlank() }
                        if (persistedContent != null) {
                            val recovered = LyricsUtils.parseLyrics(persistedContent)
                            val recoveredHasWords = recovered.synced?.any { !it.words.isNullOrEmpty() } == true
                            if (recovered.isValid() && recoveredHasWords) {
                                saveLocalLyricsJson(song, recovered)
                                return recovered
                            }
                        }

                        if (looksLikeFlattenedWordByWordCache(parsed)) {
                            // Force a remote re-fetch instead of serving degraded cache.
                            return null
                        }
                    }
                    return parsed
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error reading JSON cache: ${e.message}", e)
        }
        return null
    }

    private fun formatTimestamp(timeMs: Int): String {
        val totalSeconds = timeMs / 1000
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        val hundredths = (timeMs % 1000) / 10
        return String.format("%02d:%02d.%02d", minutes, seconds, hundredths)
    }

    private fun toWordByWordLrc(lines: List<SyncedLine>): String {
        return lines.joinToString("\n") { line ->
            val linePrefix = "[${formatTimestamp(line.time)}]"
            val words = line.words
            if (words.isNullOrEmpty()) {
                linePrefix + line.line
            } else {
                val wordsPart = words.mapIndexed { index, word ->
                    val separator = if (index > 0 && word.startsNewWord) " " else ""
                    "$separator<${formatTimestamp(word.time)}>${word.word}"
                }
                    .joinToString("")
                linePrefix + wordsPart
            }
        }
    }

    private fun looksLikeFlattenedWordByWordCache(lyrics: Lyrics): Boolean {
        val synced = lyrics.synced ?: return false
        var suspiciousLines = 0

        for (line in synced) {
            val text = line.line
            if (text.isBlank() || text.any { it.isWhitespace() }) continue

            val hasLongLatinRun = Regex("[A-Za-z]{10,}").containsMatchIn(text)
            if (hasLongLatinRun) {
                suspiciousLines += 1
                if (suspiciousLines >= 2) return true
            }
        }

        return false
    }

    /**
     * Load embedded lyrics from audio file metadata
     */
    private suspend fun loadEmbeddedLyricsFromMetadata(song: Song): Lyrics? = withContext(Dispatchers.IO) {
        // Skip embedded lyrics for streamed/remote songs (Telegram/Bilibili/Cloud/empty)
        if (song.contentUriString.startsWith("telegram://") ||
            song.contentUriString.startsWith("bilibili://") ||
            song.contentUriString.startsWith("cloud://") ||
            song.contentUriString.isEmpty()
        ) {
            return@withContext null
        }

        // Then try to read from file metadata
        return@withContext try {
            val uri = song.contentUriString.toUri()
            val tempFile = createTempFileFromUri(uri)
            if (tempFile == null) {
                LogUtils.w(this@LyricsRepositoryImpl, "Could not create temp file from URI: ${song.contentUriString}")
                return@withContext null
            }

            try {
                ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                    val metadata = TagLib.getMetadata(fd.detachFd())
                    val propertyMap = metadata?.propertyMap
                    val parsedLyrics = parseBestEmbeddedLyricsField(propertyMap)

                    if (parsedLyrics != null) {
                        Log.d(TAG, "===== FOUND EMBEDDED LYRICS =====")
                        parsedLyrics
                    } else {
                        null
                    }
                }
            } finally {
                tempFile.delete()
            }
        } catch (e: Exception) {
            LogUtils.e(this@LyricsRepositoryImpl, e, "Error reading lyrics from file metadata")
            null
        }
    }

    private suspend fun loadStoredLyrics(
        song: Song,
        cacheKey: String,
        includeMemoryCache: Boolean
    ): Pair<Lyrics, String>? = withContext(Dispatchers.IO) {
        song.lyrics
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?.let { rawLyrics ->
                parseStoredLyrics(rawLyrics)?.let { return@withContext it to rawLyrics }
            }

        // cloud://lx 在线歌曲：跳过数据库缓存（旧版本可能存有修复"原文/翻译颠倒"前的
        // 反向歌词，且 DB 无法版本化），统一走版本化 JSON 缓存 + 重新拉取
        val isCloudLxSong = song.contentUriString.startsWith("cloud://lx/", ignoreCase = true)
        if (!isCloudLxSong) {
            song.id.toLongOrNull()
                ?.let { lyricsDao.getLyrics(it)?.content }
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?.let { rawLyrics ->
                    parseStoredLyrics(rawLyrics)?.let { return@withContext it to rawLyrics }
                }
        }

        readLyricsJsonCache(song)
            ?.takeIf { it.hasLyrics() && it.version >= LYRICS_CACHE_VERSION }
            ?.let { data ->
                val rawLyrics = data.wordByWordLyrics ?: data.syncedLyrics ?: data.plainLyrics
                if (!rawLyrics.isNullOrBlank()) {
                    parseStoredLyrics(rawLyrics)?.let { return@withContext it to rawLyrics }
                }
            }

        if (includeMemoryCache) {
            lyricsCache.get(cacheKey)?.let { cached ->
                lyricsToRawContent(cached)?.let { rawLyrics ->
                    return@withContext cached to rawLyrics
                }
            }
        }

        null
    }

    private fun parseStoredLyrics(rawLyrics: String): Lyrics? {
        val parsedLyrics = LyricsUtils.parseLyrics(rawLyrics)
        return parsedLyrics
            .takeIf { it.isValid() }
            ?.copy(areFromRemote = false)
    }

    private fun lyricsToRawContent(lyrics: Lyrics): String? {
        val syncedLyrics = lyrics.synced
        if (!syncedLyrics.isNullOrEmpty()) {
            val hasWordTimestamps = syncedLyrics.any { !it.words.isNullOrEmpty() }
            return if (hasWordTimestamps) {
                toWordByWordLrc(syncedLyrics)
            } else {
                // 同时保存原文行和翻译行（相同时间戳）
                // parseLyrics + pairTranslationLines 会自动配对
                syncedLyrics.joinToString("\n") { line ->
                    val ts = formatTimestamp(line.time)
                    if (!line.translation.isNullOrBlank()) {
                        "[$ts]${line.line}\n[$ts]${line.translation}"
                    } else {
                        "[$ts]${line.line}"
                    }
                }
            }
        }

        return lyrics.plain
            ?.takeIf { it.isNotEmpty() }
            ?.joinToString("\n")
            ?.takeIf { it.isNotBlank() }
    }

    private fun readLyricsJsonCache(song: Song): LyricsData? {
        val fileName = "${song.id}.json"
        val file = File(context.filesDir, "lyrics/$fileName")
        if (!file.exists()) return null

        val json = file.readText()
        return gson.fromJson(json, LyricsData::class.java)
    }

    // ========== Original methods (kept for backward compatibility) ==========

    override suspend fun fetchFromRemote(song: Song): Result<Pair<Lyrics, String>> = withContext(Dispatchers.IO) {
        try {
            LogUtils.d(this@LyricsRepositoryImpl, "Fetching lyrics from remote for: ${song.title}")

            val cacheKey = generateCacheKey(song)
            // 网易云歌曲：跳过本地存储，始终从 API 获取，避免缓存错歌歌词
            if (!isTrueNeteaseSong(song)) {
                loadStoredLyrics(song, cacheKey, includeMemoryCache = true)?.let { stored ->
                    val storedHasWords = stored.first.synced?.any { !it.words.isNullOrEmpty() } == true
                    if (storedHasWords) {
                        lyricsCache.put(cacheKey, stored.first)
                        LogUtils.d(
                            this@LyricsRepositoryImpl,
                            "Skipping remote lyrics fetch because stored lyrics already exist for: ${song.title}"
                        )
                        return@withContext Result.success(stored)
                    }
                    // ⚡ 已存的只是行级歌词：不短路，继续请求远端，尝试拿带逐字的版本
                    //    （拿到逐字才被上层采用，拿不到不会覆盖已显示的行级歌词）
                    DiagLog.log("Lyric", "fetchFromRemote: stored line-level for '${song.title}', trying remote for word-sync")
                }
            }

            // 内置源（酷我/QQ/酷狗/咪咕）歌词优先：对齐落雪 musicSdk 的 lyric 实现
            if (song.contentUriString.startsWith("cloud://lx/", ignoreCase = true)) {
                val builtInLyrics = fetchLyricsFromBuiltInSource(song)
                if (builtInLyrics != null) {
                    // ⚡ 逐字保留：rawLrc 用于持久化（song.lyrics / Room），
                    //    旧 lyricsToLrc 会把词级时间轴丢掉，下次加载就只剩行级。
                    val rawLrc = lyricsToRawContent(builtInLyrics) ?: lyricsToLrc(builtInLyrics)
                    lyricsCache.put(cacheKey, builtInLyrics)
                    saveLocalLyricsJson(song, builtInLyrics)
                    LogUtils.d(this@LyricsRepositoryImpl, "Fetched built-in source lyrics for: ${song.title}")
                    return@withContext Result.success(Pair(builtInLyrics, rawLrc))
                }
            }

            // 优先使用网易云镜像（btwoa）的歌词接口：仅真正的网易云源（wy/netease://）；
            // tx/kg/mg/kw 已由上方内建源分支处理，不再回落到网易
            val isCloudSource = isTrueNeteaseSong(song)
            if (isCloudSource) {
                val ncmLyrics = fetchFromNeteaseApi(song)
                if (ncmLyrics != null) {
                    // ⚡ 优先用带词级时间轴的原始内容持久化（旧逻辑手动拼 LRC 会把逐字时间轴丢掉）
                    val rawLrc = lyricsToRawContent(ncmLyrics) ?: if (!ncmLyrics.synced.isNullOrEmpty()) {
                        ncmLyrics.synced.joinToString("\n") { line ->
                            val ms = line.time.toLong()
                            val totalSec = ms / 1000L
                            val minutes = totalSec / 60
                            val sec = totalSec % 60
                            val centi = (ms % 1000) / 10
                            val timestamp = "[%02d:%02d.%02d]".format(minutes, sec, centi)
                            val mainLine = "$timestamp${line.line}"
                            if (!line.translation.isNullOrBlank()) {
                                "$mainLine\n$timestamp${line.translation}"
                            } else {
                                mainLine
                            }
                        }
                    } else {
                        ncmLyrics.plain?.joinToString("\n").orEmpty()
                    }
                    try {
                        lyricsDao.insert(
                            com.theveloper.pixelplay.data.database.LyricsEntity(
                                songId = song.id.toLongOrNull() ?: 0L,
                                content = rawLrc,
                                isSynced = !ncmLyrics.synced.isNullOrEmpty(),
                                source = "netease"
                            )
                        )
                    } catch (e: NumberFormatException) {
                        Log.w(TAG, "Skipping DB update for non-numeric ID: ${song.id}")
                    }
                    lyricsCache.put(cacheKey, ncmLyrics)
                    saveLocalLyricsJson(song, ncmLyrics)
                    return@withContext Result.success(Pair(ncmLyrics, rawLrc))
                }
            }

            // First, try the search API which is more flexible, then pick the best match
            val searchResult = searchRemote(song)
            if (searchResult.isSuccess) {
                val (_, results) = searchResult.getOrThrow()
                if (results.isNotEmpty()) {
                    // Pick the first result (already sorted by synced priority)
                    val best = results.first()
                    val rawLyricsToSave = best.rawLyrics

                    try {
                        lyricsDao.insert(
                             com.theveloper.pixelplay.data.database.LyricsEntity(
                                 songId = song.id.toLong(),
                                 content = rawLyricsToSave,
                                 isSynced = !best.lyrics.synced.isNullOrEmpty(),
                                 source = "remote"
                             )
                        )
                    } catch (e: NumberFormatException) {
                        Log.w(TAG, "Skipping DB update for non-numeric ID: ${song.id}")
                    }

                    lyricsCache.put(cacheKey, best.lyrics)
                    saveLocalLyricsJson(song, best.lyrics)
                    LogUtils.d(this@LyricsRepositoryImpl, "Fetched and cached remote lyrics for: ${song.title}")

                    return@withContext Result.success(Pair(best.lyrics, rawLyricsToSave))
                }
            }

            // Fallback: Try the exact match API (less likely to succeed, but worth a shot)
            val response = withNetworkRetry(operationName = "lrclib_get_lyrics") {
                lrcLibApiService.getLyrics(
                    trackName = song.title,
                    artistName = song.displayArtist,
                    albumName = song.album,
                    duration = (song.duration / 1000).toInt()
                )
            }

            val exactMatch = response
                ?.let { rankRemoteLyricsMatches(song, listOf(it), RemoteLyricsMatchMode.AUTOMATIC).firstOrNull()?.response }

            if (exactMatch != null) {
                val rawLyricsToSave = exactMatch.syncedLyrics ?: exactMatch.plainLyrics
                    ?: return@withContext Result.failure(NoLyricsFoundException())

                val parsedLyrics = LyricsUtils.parseLyrics(rawLyricsToSave).copy(areFromRemote = true)
                if (!parsedLyrics.isValid()) {
                    return@withContext Result.failure(LyricsException("Parsed lyrics are empty"))
                }

                try {
                    lyricsDao.insert(
                        com.theveloper.pixelplay.data.database.LyricsEntity(
                            songId = song.id.toLong(),
                            content = rawLyricsToSave,
                            isSynced = !parsedLyrics.synced.isNullOrEmpty(),
                            source = "remote"
                        )
                    )
                } catch (e: NumberFormatException) {
                    Log.w(TAG, "Skipping DB update for non-numeric ID in fallback: ${song.id}")
                }

                lyricsCache.put(cacheKey, parsedLyrics)
                saveLocalLyricsJson(song, parsedLyrics)
                LogUtils.d(this@LyricsRepositoryImpl, "Fetched and cached remote lyrics (exact match) for: ${song.title}")

                Result.success(Pair(parsedLyrics, rawLyricsToSave))
            } else {
                LogUtils.d(this@LyricsRepositoryImpl, "No lyrics found remotely for: ${song.title}")
                Result.failure(NoLyricsFoundException())
            }
        } catch (e: Exception) {
            LogUtils.e(this@LyricsRepositoryImpl, e, "Error fetching lyrics from remote")
            when {
                e is HttpException && e.code() == 404 -> Result.failure(NoLyricsFoundException())
                e is SocketTimeoutException -> Result.failure(LyricsException(context.getString(R.string.lyrics_fetch_timeout), e))
                e is UnknownHostException -> Result.failure(LyricsException(context.getString(R.string.lyrics_network_error), e))
                e is IOException -> Result.failure(LyricsException(context.getString(R.string.lyrics_network_error), e))
                e is HttpException -> Result.failure(LyricsException(context.getString(R.string.lyrics_server_error, e.code()), e))
                else -> Result.failure(LyricsException(context.getString(R.string.failed_to_fetch_lyrics_from_remote), e))
            }
        }
    }

    override suspend fun searchRemote(song: Song): Result<Pair<String, List<LyricsSearchResult>>> = withContext(Dispatchers.IO) {
        try {
            LogUtils.d(this@LyricsRepositoryImpl, "Searching remote for lyrics for: ${song.title} by ${song.displayArtist}")
            val combinedQuery = "${song.title} ${song.displayArtist}".trim()
            val query = LyricsQuery(
                title = song.title,
                artist = song.displayArtist,
                album = song.album,
                durationMs = song.duration,
                song = song,
            )
            val ranked = lyricsOrchestrator.searchCandidates(query, buildLyricsProviders(song))
            val results = ranked.mapNotNull { (candidate, score) -> candidate.toSearchResult(score) }
            if (results.isEmpty()) {
                LogUtils.d(this@LyricsRepositoryImpl, "No matching lyrics found for: ${song.title}")
                Result.failure(NoLyricsFoundException(combinedQuery))
            } else {
                LogUtils.d(this@LyricsRepositoryImpl, "Found ${results.size} lyrics for: ${song.title}")
                Result.success(Pair(combinedQuery, results))
            }
        } catch (e: Exception) {
            LogUtils.e(this@LyricsRepositoryImpl, e, "Error searching remote for lyrics")
            when {
                e is SocketTimeoutException -> Result.failure(LyricsException(context.getString(R.string.lyrics_fetch_timeout), e))
                e is UnknownHostException -> Result.failure(LyricsException(context.getString(R.string.lyrics_network_error), e))
                e is IOException -> Result.failure(LyricsException(context.getString(R.string.lyrics_network_error), e))
                e is HttpException -> Result.failure(LyricsException(context.getString(R.string.lyrics_server_error, e.code()), e))
                else -> Result.failure(LyricsException(context.getString(R.string.failed_to_search_for_lyrics), e))
            }
        }
    }

    override suspend fun searchRemoteByQuery(title: String, artist: String?): Result<Pair<String, List<LyricsSearchResult>>> = withContext(Dispatchers.IO) {
        try {
            val cleanTitle = title.trim()
            val cleanArtist = artist?.trim().orEmpty()
            val query = LyricsQuery(title = cleanTitle, artist = cleanArtist)
            val displayQuery = listOf(cleanTitle, cleanArtist)
                .filter { it.isNotBlank() }
                .joinToString(" ")
            LogUtils.d(this@LyricsRepositoryImpl, "Manual lyrics search: title=$title, artist=$artist")

            val candidates = lyricsOrchestrator.searchByQuery(
                query = query,
                providers = buildKeywordLyricsProviders(cleanTitle, cleanArtist),
            )
            val results = candidates.mapNotNull { it.toSearchResult(score = 0) }
            if (results.isEmpty()) {
                Result.failure(NoLyricsFoundException(displayQuery))
            } else {
                Result.success(Pair(displayQuery, results))
            }
        } catch (e: Exception) {
            LogUtils.e(this@LyricsRepositoryImpl, e, "Manual search failed")
            Result.failure(LyricsException(context.getString(R.string.failed_to_search_for_lyrics), e))
        }
    }

    /** 手动搜索只用关键词来源（没有当前 Song，平台精确来源不参与）。 */
    private fun buildKeywordLyricsProviders(title: String, artist: String): List<LyricsProvider> = listOf(
        InlineLyricsProvider(
            id = LyricsProviderId.LRCLIB,
            timeoutMs = 8_000L,
        ) { searchLrcLibByQuery(title, artist) },
        kugouLyricsProvider,
        lrcRedLyricsProvider,
        betterLyricsProvider,
        paxsenixLyricsProvider,
        lyricsOvhProvider,
    )

    private suspend fun searchLrcLibByQuery(title: String, artist: String): Lyrics? {
        val strategies = buildList {
            add(
                RemoteSearchStrategy("manual_query") {
                    lrcLibApiService.searchLyrics(
                        query = listOf(title, artist).filter { it.isNotBlank() }.joinToString(" ")
                    )
                }
            )
            if (artist.isNotBlank()) {
                add(
                    RemoteSearchStrategy("manual_track_artist") {
                        lrcLibApiService.searchLyrics(trackName = title, artistName = artist)
                    }
                )
            }
        }
        val responses = runSearchStrategiesFast(strategies)
        val best = responses.firstOrNull { !it.syncedLyrics.isNullOrBlank() }
            ?: responses.firstOrNull()
            ?: return null
        val raw = best.syncedLyrics?.takeIf { it.isNotBlank() }
            ?: best.plainLyrics?.takeIf { it.isNotBlank() }
            ?: return null
        val parsed = LyricsUtils.parseLyrics(raw)
        return parsed.takeIf { it.isValid() }?.copy(areFromRemote = true)
    }

    private fun LyricsProviderCandidate.toSearchResult(score: Int): LyricsSearchResult? {
        val parsed = parsedLyrics ?: LyricsUtils.parseLyrics(rawLyrics)
        if (!parsed.isValid()) return null
        return LyricsSearchResult(
            providerId = providerId,
            externalId = externalId,
            providerLabel = providerId.displayName,
            title = title,
            artistName = artistName,
            albumName = albumName,
            durationSec = durationSec,
            hasSyncedContent = hasSyncedContent,
            hasWordSync = hasWordSync,
            attributionUrl = attributionUrl,
            score = score,
            lyrics = if (parsed.areFromRemote) parsed else parsed.copy(areFromRemote = true),
            rawLyrics = rawLyrics,
        )
    }

    override suspend fun updateLyrics(songId: Long, lyricsContent: String): Unit = withContext(Dispatchers.IO) {
        LogUtils.d(this@LyricsRepositoryImpl, "Updating lyrics for songId: $songId")

        val parsedLyrics = LyricsUtils.parseLyrics(lyricsContent)
        if (!parsedLyrics.isValid()) {
            LogUtils.w(this@LyricsRepositoryImpl, "Attempted to save empty lyrics for songId: $songId")
            return@withContext
        }

        lyricsDao.insert(
             com.theveloper.pixelplay.data.database.LyricsEntity(
                 songId = songId,
                 content = lyricsContent,
                 isSynced = parsedLyrics.synced?.isNotEmpty() == true,
                 source = "manual"
             )
        )

        val cacheKey = generateCacheKey(songId.toString())
        lyricsCache.put(cacheKey, parsedLyrics)
        // 手动选择/导入后必须让旧 JSON 缓存失效，否则非网易云链路会继续命中旧歌词。
        runCatching {
            val file = File(context.filesDir, "lyrics/$songId.json")
            if (file.exists()) file.delete()
        }
        evictCloudCacheKeys(songId.toString())
        LogUtils.d(this@LyricsRepositoryImpl, "Updated and cached lyrics for songId: $songId")
    }

    override suspend fun resetLyrics(songId: Long): Unit = withContext(Dispatchers.IO) {
        LogUtils.d(this, "Resetting lyrics for songId: $songId")
        val cacheKey = generateCacheKey(songId.toString())
        lyricsCache.remove(cacheKey)
        evictCloudCacheKeys(songId.toString())
        // 用户主动重置意味着「再去网上找一次」，清掉失败记忆。
        lyricsMissCache.clear()
        try {
            lyricsDao.deleteLyrics(songId)
        } catch (e: Exception) {
            Log.w(TAG, "Error removing lyrics from DB for ID: $songId", e)
        }
        
        // Also remove JSON cache
        try {
            val file = File(context.filesDir, "lyrics/${songId}.json")
            if (file.exists()) file.delete()
        } catch (e: Exception) {
            Log.w(TAG, "Error deleting JSON cache: ${e.message}")
        }
    }

    override suspend fun resetAllLyrics(): Unit = withContext(Dispatchers.IO) {
        LogUtils.d(this, "Resetting all lyrics")
        lyricsCache.evictAll()
        lyricsDao.deleteAll()
        lyricsMissCache.clear()
        
        // Also clear JSON cache directory
        try {
            val lyricsDir = File(context.filesDir, "lyrics")
            if (lyricsDir.exists()) {
                lyricsDir.listFiles()?.forEach { it.delete() }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error clearing JSON cache: ${e.message}")
        }
    }

    override suspend fun scanAndAssignLocalLrcFiles(
        songs: List<Song>,
        onProgress: suspend (current: Int, total: Int) -> Unit
    ): Int = withContext(Dispatchers.IO) {
        LogUtils.d(this@LyricsRepositoryImpl, "Starting bulk scan for .lrc files for ${songs.size} songs")
        val updatedCount = AtomicInteger(0)
        val processedCount = AtomicInteger(0)
        val total = songs.size

        val idsWithPersistedLyrics = songs
            .mapNotNull { it.id.toLongOrNull() }
            .chunked(900)
            .flatMap { chunk -> lyricsDao.getSongIdsWithLyrics(chunk) }
            .toHashSet()

        // Only scan songs that don't already have persisted lyrics.
        val songsToScan = songs.filter { song ->
            val songId = song.id.toLongOrNull()
            song.lyrics.isNullOrBlank() && (songId == null || songId !in idsWithPersistedLyrics)
        }
        val skippedCount = total - songsToScan.size
        processedCount.addAndGet(skippedCount)
        
        LogUtils.d(this@LyricsRepositoryImpl, "Skipping $skippedCount songs that already have lyrics. Scanning ${songsToScan.size} songs.")
        
        onProgress(processedCount.get(), total)
        
        if (songsToScan.isEmpty()) {
            return@withContext 0
        }

        val semaphore = Semaphore(8) // Limit concurrency

        coroutineScope {
            songsToScan.map { song ->
                async {
                    semaphore.withPermit {
                        try {
                            // Find lyrics file
                            val songFile = File(song.path)
                            val directory = songFile.parentFile
                            
                            if (directory != null && directory.exists()) {
                                var foundFile: File? = null
                                
                                // Strategy 1: Exact match name
                                for (extension in LyricsImportSecurity.supportedFileExtensions()) {
                                    val exactMatch = File(directory, "${songFile.nameWithoutExtension}.$extension")
                                    if (exactMatch.exists() && exactMatch.canRead()) {
                                        foundFile = exactMatch
                                        break
                                    }
                                }
                                
                                // Strategy 2: Artist - Title
                                if (foundFile == null) {
                                    val cleanArtist = song.displayArtist.replace(Regex("[^a-zA-Z0-9]"), "_")
                                    val cleanTitle = song.title.replace(Regex("[^a-zA-Z0-9]"), "_")
                                    for (extension in LyricsImportSecurity.supportedFileExtensions()) {
                                        val altMatch = File(directory, "${cleanArtist}_${cleanTitle}.$extension")
                                        if (altMatch.exists() && altMatch.canRead()) {
                                            foundFile = altMatch
                                            break
                                        }
                                    }
                                }
                                
                                if (foundFile != null) {
                                    val validated = readValidatedLocalLyrics(foundFile)
                                    if (validated != null) {
                                        try {
                                            lyricsDao.insert(
                                                 com.theveloper.pixelplay.data.database.LyricsEntity(
                                                     songId = song.id.toLong(),
                                                     content = validated.sanitizedContent,
                                                     isSynced = validated.parsedLyrics.synced?.isNotEmpty() == true,
                                                     source = "local_file"
                                                 )
                                            )
                                            updatedCount.incrementAndGet()
                                            LogUtils.d(this@LyricsRepositoryImpl, "Auto-assigned lyrics from ${foundFile.name}")
                                        } catch (e: Exception) {
                                            Log.w(TAG, "Skipping DB update for ID in scanner: ${song.id}", e)
                                        }
                                    }
                                }
                            }
                        } catch (e: Exception) {
                            Log.w(TAG, "Error scanning lyrics for ${song.title}: ${e.message}")
                        }
                        
                        val current = processedCount.incrementAndGet()
                        if (current % 20 == 0 || current == total) {
                            onProgress(current, total)
                        }
                    }
                }
            }.awaitAll()
        }
        
        LogUtils.d(this@LyricsRepositoryImpl, "Bulk scan complete. Updated ${updatedCount.get()} songs.")
        return@withContext updatedCount.get()
    }

    override fun clearCache() {
        LogUtils.d(this, "Clearing lyrics in-memory cache")
        lyricsCache.evictAll()
    }

    override fun clearLyricsCacheForCloudSongs() {
        LogUtils.d(this, "Clearing cloud-song lyrics cache")
        val keysToRemove = mutableListOf<String>()
        synchronized(lyricsCache) {
            val snapshot = lyricsCache.snapshot()
            snapshot.keys.forEach { key ->
                if (key.startsWith("netease::")) {
                    keysToRemove.add(key)
                }
            }
            keysToRemove.forEach { lyricsCache.remove(it) }
        }
        LogUtils.d(this, "Removed ${keysToRemove.size} cloud-song cache entries")
    }

    private fun generateCacheKey(songId: String): String = songId

    /**
     * 云歌曲（网易云/落雪）的内存缓存 key 带 `netease::` 前缀，
     * 只删裸 songId 会漏掉它们（手动重置后仍命中旧歌词）。
     */
    private fun evictCloudCacheKeys(songId: String) {
        val prefix = "netease::$songId::"
        runCatching {
            lyricsCache.snapshot().keys
                .filter { it.startsWith(prefix) }
                .forEach { lyricsCache.remove(it) }
        }
    }

    /**
     * 为 Song 对象生成安全的缓存 key。
     * 对于 netease/cloud 歌曲，额外包含 contentUri 和 neteaseId 的 hash，
     * 避免不同云歌曲因 song.id hash 碰撞或被复用。
     */
    private fun generateCacheKey(song: Song): String {
        val baseKey = song.id
        if (isNeteaseSong(song)) {
            val contentUriHash = song.contentUriString.hashCode().toString()
            val neteaseIdPart = song.neteaseId?.toString() ?: "none"
            return "netease::$baseKey::$neteaseIdPart::$contentUriHash"
        }
        return baseKey
    }

    private fun createTempFileFromUri(uri: Uri): File? {
        return try {
            context.contentResolver.openInputStream(uri)?.use { inputStream ->
                val fileName = context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIndex >= 0) cursor.getString(nameIndex) else "temp_audio"
                    } else "temp_audio"
                } ?: "temp_audio"

                val tempFile = File.createTempFile("lyrics_", "_$fileName", context.cacheDir)
                FileOutputStream(tempFile).use { output ->
                    inputStream.copyTo(output)
                }
                tempFile
            }
        } catch (e: Exception) {
            LogUtils.e(this, e, "Error creating temp file from URI")
            null
        }
    }

    private fun cleanTitleSmart(title: String): String {
        // 1. Remove leading digits/spaces/dots/hyphens (e.g., "01 ", "01. ", "01 - ")
        var cleaned = title.replace(Regex("^[\\d\\s.\\-]+"), "")
        
        // 2. Truncate at first special char (-, (, ))
        // "Taare Ginn - Envy" -> "Taare Ginn "
        // "Song (Feat. X)" -> "Song "
        val splitRegex = Regex("[-()]")
        cleaned = cleaned.split(splitRegex).firstOrNull() ?: cleaned
        
        // 3. Trim whitespace
        return cleaned.trim()
    }

    /**
     * 清洗后的标题是否过于笼统，不足以单独拿去检索。
     *
     * 有声书章节标题常是「00 引子-请查收泡泡岛快递！」这种「序号 + 章节名 + 副标题」结构，
     * 经 [cleanTitleSmart] 只剩「引子」两个字 —— 拿它去 LRCLIB 只会并发命中一堆无关结果
     * （日志里 4 个并发请求全打在这上面），既浪费预算又可能匹配到错误歌词。
     * 注意：只有清洗确实改动了标题时才会调用，正常短歌名（如「晴天」）不会走到这里。
     */
    private fun isTooGenericSmartTitle(smart: String, original: String): Boolean {
        val s = smart.trim()
        if (s.isEmpty()) return true
        val cjk = s.count { it.code in 0x4E00..0x9FFF }
        if (cjk > 0) {
            // 纯 CJK 片段至少 3 个字才有区分度（「引子」「序章」「前言」一律拦掉）
            if (cjk < 3) return true
        } else if (s.count { it.isLetterOrDigit() } < 4) {
            return true
        }
        // 清洗后信息量骤减（不足原长一半）同样视为不可靠
        val originalLen = original.count { !it.isWhitespace() }
        return originalLen > 0 && s.length * 2 < originalLen
    }
}

data class LyricsSearchResult(
    val providerId: com.theveloper.pixelplay.data.network.lyrics.providers.LyricsProviderId,
    val externalId: String,
    val providerLabel: String,
    val title: String,
    val artistName: String,
    val albumName: String,
    val durationSec: Double?,
    val hasSyncedContent: Boolean,
    val hasWordSync: Boolean,
    val attributionUrl: String?,
    val score: Int,
    val lyrics: Lyrics,
    val rawLyrics: String,
)

data class NoLyricsFoundException(val query: String? = null) : Exception()

class LyricsException(message: String, cause: Throwable? = null) : Exception(message, cause)
