@file:Suppress("DEPRECATION")
package com.theveloper.pixelplay.data.qqmusic

import com.theveloper.pixelplay.utils.AppLocaleManager
import com.theveloper.pixelplay.R

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import android.util.Base64
import com.theveloper.pixelplay.data.database.AlbumEntity
import com.theveloper.pixelplay.data.database.ArtistEntity
import com.theveloper.pixelplay.data.database.MusicDao
import com.theveloper.pixelplay.data.database.QqMusicDao
import com.theveloper.pixelplay.data.database.QqMusicPlaylistEntity
import com.theveloper.pixelplay.data.database.QqMusicSongEntity
import com.theveloper.pixelplay.data.database.SongArtistCrossRef
import com.theveloper.pixelplay.data.database.SongEntity
import com.theveloper.pixelplay.data.database.SourceType
import com.theveloper.pixelplay.data.database.toSong
import com.theveloper.pixelplay.data.network.qqmusic.QqMusicApiService
import com.theveloper.pixelplay.data.preferences.PlaylistPreferencesRepository
import com.theveloper.pixelplay.data.remote.qqmusic.QqMusicPhoneAuthClient
import com.theveloper.pixelplay.data.stream.BulkSyncResult
import com.theveloper.pixelplay.data.stream.CloudMusicUtils
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.absoluteValue

@Suppress("DEPRECATION")
@Singleton
class QqMusicRepository @Inject constructor(
    private val api: QqMusicApiService,
    private val dao: QqMusicDao,
    private val musicDao: MusicDao,
    private val playlistPreferencesRepository: PlaylistPreferencesRepository,
    private val phoneAuthClient: QqMusicPhoneAuthClient,
    @ApplicationContext private val context: Context
) {

    private companion object {
        private const val QQ_MUSIC_SONG_ID_OFFSET = 6_000_000_000_000L
        private const val QQ_MUSIC_ALBUM_ID_OFFSET = 7_000_000_000_000L
        private const val QQ_MUSIC_ARTIST_ID_OFFSET = 8_000_000_000_000L
        private const val QQ_MUSIC_PARENT_DIRECTORY = "/Cloud/QQMusic"
        private const val QQ_MUSIC_GENRE = "QQ Music"
        private const val QQ_MUSIC_PLAYLIST_PREFIX = "qqmusic_playlist:"
        private const val QQ_USER_PLAYLIST_PAGE_SIZE = 100
        private const val QQ_PLAYLIST_SONG_PAGE_SIZE = 1000
        private const val QQ_MAX_PLAYLIST_PAGES = 200
        private const val KEY_LAST_AUTO_SYNC = "key_last_auto_sync"
        private const val AUTO_SYNC_INTERVAL_MS = 60 * 60 * 1000L
    }

    data class BulkSyncResult(
        val playlistCount: Int,
        val syncedSongCount: Int,
        val failedPlaylistCount: Int
    )

    private val prefs: SharedPreferences = try {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "qqmusic_prefs",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    } catch (e: Exception) {
        Timber.e(e, "QqMusicRepository: Failed to create EncryptedSharedPreferences, falling back to plain")
        context.getSharedPreferences("qqmusic_prefs_plain", Context.MODE_PRIVATE)
    }

    private val _isLoggedInFlow = MutableStateFlow(false)
    val isLoggedInFlow: StateFlow<Boolean> = _isLoggedInFlow.asStateFlow()
    private val inFlightSongUrlRequests = java.util.concurrent.ConcurrentHashMap<String, CompletableDeferred<Result<String>>>()
    private val failedSongUrlAtMs = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val songUrlRequestFailureCooldownMs = 600L
    private val songUrlCache = java.util.concurrent.ConcurrentHashMap<String, CachedSongUrl>()
    private val songUrlCacheTtlMs = 10L * 60 * 1000
    private val mediaMidCache = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val mediaMidMissAtMs = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val mediaMidNegativeTtlMs = 30_000L
    private val qqSongUrlRequestMutex = Mutex()
    private val autoSyncMutex = Mutex()
    @Volatile
    private var lastGlobalSongUrlRequestAtMs = 0L

    /** 只保留极小的并发间隔（避免瞬时请求风暴），不再人为延迟 1 秒+。 */
    private val globalSongUrlRequestIntervalMs = 80L

    private data class CachedSongUrl(val url: String, val atMs: Long)

    init {
        initFromSavedCookies()
        _isLoggedInFlow.value = api.hasLogin()
    }

    val isLoggedIn: Boolean
        get() = api.hasLogin()

    /** 导出当前登录 Cookie，供「授权电视登录」使用。 */
    fun getCookieMap(): Map<String, String> = api.getCookieMap()

    val userNickname: String?
        get() = prefs.getString("qqmusic_nickname", null)

    val userAvatarUrl: String?
        get() = prefs.getString("qqmusic_avatar_url", null)

    fun getPlaylists(): Flow<List<QqMusicPlaylistEntity>> = dao.getAllPlaylists()

    fun initFromSavedCookies() {
        val cookieJson = prefs.getString("qqmusic_cookies", null) ?: return
        runCatching {
            val map = jsonToMap(cookieJson)
            if (map.isNotEmpty()) {
                api.setPersistedCookies(map)
            }
        }.onFailure {
            Timber.w(it, "Failed to restore QQ Music cookies")
        }
    }

    suspend fun loginWithCookies(cookieJson: String): Result<String> {
        return withContext(Dispatchers.IO) {
            runCatching {
                val cookies = jsonToMap(cookieJson)
                if (cookies.isEmpty()) {
                    throw IllegalStateException("No cookies captured")
                }
                prefs.edit().putString("qqmusic_cookies", cookieJson).apply()
                api.setPersistedCookies(cookies)
                if (!api.hasLogin()) {
                    throw IllegalStateException("QQ Music login cookie not detected")
                }

                // Fetch user profile to get real nickname
                var nickname = "QQ Music User"
                try {
                    // Try to get nickname from created playlists API
                    val createdPlaylistsRaw = api.getUserCreatedPlaylists(start = 0, size = 1)
                    Timber.d("QQ Music getUserCreatedPlaylists response: ${createdPlaylistsRaw.take(500)}")

                    if (createdPlaylistsRaw.isNotBlank()) {
                        val json = JSONObject(createdPlaylistsRaw)
                        val code = json.optInt("code", -1)
                        if (code == 0) {
                            val data = json.optJSONObject("data")
                            // The nickname is in "hostname" field
                            val hostname = data?.optString("hostname")
                            if (!hostname.isNullOrBlank()) {
                                nickname = hostname
                                Timber.d("QQ Music login: got nickname=$nickname")
                            }
                        }
                    }
                } catch (e: Exception) {
                    Timber.w(e, "Failed to fetch QQ Music user info, using default nickname")
                }

                val avatarUrl = api.getUserAvatarUrl()

                prefs.edit()
                    .putString("qqmusic_nickname", nickname)
                    .putString("qqmusic_avatar_url", avatarUrl)
                    .apply()

                _isLoggedInFlow.value = true
                nickname
            }
        }
    }

    /**
     * 发送手机号登录的短信验证码（仅中国大陆号码）。
     * 官方可能要求安全验证，此时返回失败并提示改用网页登录。
     */
    suspend fun sendPhoneLoginCode(phone: String): Result<Unit> =
        phoneAuthClient.sendCode(phone)

    /**
     * 把安全验证 WebView 的 cookie 合并进手机号登录链路。
     * 风控（code=20276）要求先完成安全验证时，在应用内完成验证后调用，验证态才会延续。
     */
    fun mergePhoneAuthCookies(cookieHeader: String) =
        phoneAuthClient.mergeExternalCookies(cookieHeader)

    /** 把安全验证 WebView 的 User-Agent 带到手机号登录请求上（验证态比对用）。 */
    fun setPhoneAuthUserAgent(userAgent: String) =
        phoneAuthClient.setExternalUserAgent(userAgent)

    /**
     * 手机号 + 验证码登录：拿到的 cookie 与网页登录抓到的完全同构，
     * 统一交给 [loginWithCookies] 落盘、校验并拉取昵称。
     */
    suspend fun loginWithPhone(phone: String, code: String): Result<String> {
        val cookies = phoneAuthClient.login(phone, code).getOrElse { return Result.failure(it) }
        if (cookies.isEmpty()) {
            return Result.failure(IllegalStateException(AppLocaleManager.getString(R.string.ui_qq_music_sign_in_did_not_return_credentials_use_web)))
        }
        val cookieJson = JSONObject().apply {
            cookies.forEach { (key, value) -> put(key, value) }
        }.toString()
        return loginWithCookies(cookieJson)
    }

    /** QQ 音乐音质档位：purl 文件名前缀 + 扩展名。 */
    private data class QqQuality(val code: String, val ext: String)

    /**
     * 用户偏好音质 → QQ 音乐音质候选链（高 → 低）。
     * 高音质档位若账号无权限（非 VIP/绿钻），服务器返回空 purl，会自动向下回退。
     */
    private fun qqQualityCandidates(preference: String?): List<QqQuality> =
        when (preference?.trim()?.lowercase()) {
            "128k", "192k" -> listOf(QqQuality("M500", ".mp3"))
            "320k" -> listOf(QqQuality("M800", ".mp3"), QqQuality("M500", ".mp3"))
            // "flac"/"24bit"/"hires"/"jymaster" 等无损及以上偏好，以及未设置偏好时，都从 SQ 无损开始探测
            else -> listOf(
                QqQuality("F000", ".flac"),
                QqQuality("M800", ".mp3"),
                QqQuality("M500", ".mp3")
            )
        }

    /** 音质代码优劣排序，数字越小音质越高。 */
    private fun qualityRank(code: String): Int = when (code) {
        "AI00" -> 0; "RS01" -> 1
        "F000" -> 2
        "O801" -> 3; "O800" -> 4; "O600" -> 5
        "M800" -> 6
        "C600" -> 7; "M500" -> 8
        "C400" -> 9; "C200" -> 10
        else -> 11
    }

    /** purl 形如 `C400{media_mid}.m4a?vkey=...`，取出最后一段路径。 */
    private fun purlPath(purl: String): String = purl.substringBefore("?").substringAfterLast("/")

    /** 从 purl 提取实际音质代码（文件名前 4 位，如 `F000`/`M800`/`C400`）。 */
    private fun purlCode(purl: String): String = purlPath(purl).take(4)

    /** purl 可能是相对路径，补全为可播放的完整 URL。 */
    private fun normalizePurl(purl: String): String =
        if (purl.startsWith("http")) purl else "https://ws.stream.qqmusic.qq.com/$purl"

    /** 从默认 purl 的文件名中还原 media_mid（`C400{media_mid}.m4a` → `{media_mid}`）。 */
    private fun extractMediaMid(purl: String): String =
        purlPath(purl).removePrefix(purlCode(purl)).substringBefore(".")

    /**
     * 一次性请求整条音质候选链，返回第一个真实返回且音质代码匹配的 purl（无则 null）。
     * 只占用 1 次请求，避免逐档串行探测导致播放前长时间等待。
     */
    private suspend fun resolveHigherQualityPurl(
        songMid: String,
        mediaMid: String,
        candidates: List<QqQuality>
    ): String? {
        if (candidates.isEmpty()) return null
        return runCatching {
            val filenames = candidates.map { "${it.code}$mediaMid${it.ext}" }
            val purls = requestPurls(songMid, filenames, candidates.first().code)
            candidates.indices.firstNotNullOfOrNull { index ->
                val purl = purls.firstOrNull { it.filename == filenames[index] }?.purl
                    ?: purls.getOrNull(index)?.purl.orEmpty()
                purl.takeIf { it.isNotBlank() && purlCode(it) == candidates[index].code }
            }
        }.getOrNull()
    }

    /**
     * 解析歌曲直链，按 [qualityPreference]（来自用户音质设置，如 "flac"/"320k"/"128k"）
     * 优先返回高音质直链；账号无对应权限时逐级回退，最终兜底默认 m4a 直链。
     */
    suspend fun getSongUrl(
        songMid: String,
        qualityPreference: String? = null,
        allowLegacyFallback: Boolean = true,
    ): Result<String> {
        val cacheKey = songUrlCacheKey(songMid, qualityPreference)
        songUrlCache[cacheKey]?.let { cached ->
            if (System.currentTimeMillis() - cached.atMs < songUrlCacheTtlMs) {
                Timber.d("QQ Music: song URL cache hit songMid=$songMid quality=$qualityPreference")
                return Result.success(cached.url)
            }
            songUrlCache.remove(cacheKey)
        }

        // 并发请求同一首歌时先复用进行中的请求（预解析 / 数据源回退可能同时触发）
        inFlightSongUrlRequests[songMid]?.let { return it.await() }

        val now = System.currentTimeMillis()
        failedSongUrlAtMs[songMid]?.let { failedAt ->
            if (now - failedAt < songUrlRequestFailureCooldownMs) {
                return Result.failure(IllegalStateException("QQ song URL request failed recently"))
            }
        }

        val requestDeferred = CompletableDeferred<Result<String>>()
        val existing = inFlightSongUrlRequests.putIfAbsent(songMid, requestDeferred)
        if (existing != null) return existing.await()

        val result = withContext(Dispatchers.IO) {
            runCatching {
                val candidates = qqQualityCandidates(qualityPreference)

                // 先取 media_mid（内存缓存，命中后零网络请求）
                val mediaMid = getMediaMid(songMid) ?: songMid

                // 一次请求探测整条候选链（免签名 vkey；必要时才回退旧签名链路）
                val filenames = candidates.map { "${it.code}$mediaMid${it.ext}" }
                val purls = requestPurls(
                    songMid = songMid,
                    filenames = filenames,
                    quality = candidates.first().code,
                    allowLegacyFallback = allowLegacyFallback,
                )
                val hit = pickPurl(purls, filenames)
                if (hit != null) {
                    Timber.d("QQ Music: resolved ${purlCode(hit)} for songMid=$songMid (mediaMid=$mediaMid)")
                    return@runCatching normalizePurl(hit)
                }

                if (!allowLegacyFallback) {
                    throw IllegalStateException("No unsigned playable URL for songMid=$songMid")
                }

                // 候选链全空时回退旧链路（默认档 purl + 从中还原 media_mid 再试一次）
                val defaultPurl = requestPurlLegacy(songMid)
                if (defaultPurl.isBlank()) {
                    throw IllegalStateException("No playable URL for songMid=$songMid (all qualities empty)")
                }
                val fallbackMediaMid = extractMediaMid(defaultPurl)
                if (fallbackMediaMid.isNotBlank() && fallbackMediaMid != mediaMid) {
                    val retryNames = candidates.map { "${it.code}$fallbackMediaMid${it.ext}" }
                    val retryHit = pickPurl(
                        requestPurls(
                            songMid = songMid,
                            filenames = retryNames,
                            quality = candidates.first().code,
                            allowLegacyFallback = allowLegacyFallback,
                        ),
                        retryNames
                    )
                    if (retryHit != null) {
                        Timber.d("QQ Music: resolved ${purlCode(retryHit)} via fallback media_mid for songMid=$songMid")
                        return@runCatching normalizePurl(retryHit)
                    }
                }
                Timber.d("QQ Music: falling back to default purl (${purlCode(defaultPurl)}) for songMid=$songMid")
                normalizePurl(defaultPurl)
            }
        }
        result.onSuccess { url ->
            failedSongUrlAtMs.remove(songMid)
            songUrlCache[cacheKey] = CachedSongUrl(url, System.currentTimeMillis())
        }.onFailure {
            failedSongUrlAtMs[songMid] = System.currentTimeMillis()
        }
        requestDeferred.complete(result)
        inFlightSongUrlRequests.remove(songMid, requestDeferred)
        return result
    }

    private fun songUrlCacheKey(songMid: String, qualityPreference: String?): String =
        "$songMid|${qualityPreference?.trim()?.lowercase().orEmpty()}"

    /** 在响应里挑出第一个「真实返回的非空 purl」（优先文件名精确匹配，其次按位置）。 */
    private fun pickPurl(purls: List<QqPurl>, filenames: List<String>): String? =
        filenames.indices.firstNotNullOfOrNull { index ->
            val purl = purls.firstOrNull { it.filename == filenames[index] }?.purl
                ?: purls.getOrNull(index)?.purl.orEmpty()
            purl.takeIf { it.isNotBlank() }
        }

    /** 一条 vkey 响应中的文件名与直链（purl）配对。 */
    private data class QqPurl(val filename: String, val purl: String)

    /**
     * ⚡ 供落雪 JS 源取流用：取歌曲 media_mid（`file.media_mid`）。
     *    lx 的 tx 源签名是 `musicUrl({ songmid, strMediaMid }, quality)`，
     *    缺了 strMediaMid 大多数歌曲会失败。
     */
    suspend fun getMediaMid(songMid: String): String? {
        mediaMidCache[songMid]?.let { return it }
        val now = System.currentTimeMillis()
        mediaMidMissAtMs[songMid]?.let { missedAt ->
            if (now - missedAt < mediaMidNegativeTtlMs) return null
        }
        val mid = runCatching { api.getSongMediaMid(songMid) }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
        if (mid != null) {
            mediaMidCache[songMid] = mid
            mediaMidMissAtMs.remove(songMid)
        } else {
            mediaMidMissAtMs[songMid] = now
        }
        return mid
    }

    /** 全局请求节流，避免高频 vkey 请求触发风控。 */
    private suspend fun throttleSongUrlRequest() {
        qqSongUrlRequestMutex.withLock {
            val now = System.currentTimeMillis()
            val waitMs = globalSongUrlRequestIntervalMs - (now - lastGlobalSongUrlRequestAtMs)
            if (waitMs > 0) delay(waitMs)
            lastGlobalSongUrlRequestAtMs = System.currentTimeMillis()
        }
    }

    /**
     * ⚡ 免签名 vkey（对齐 lx-music）：拿不到就返回空列表，由调用方回退旧签名链路。
     * 旧链路需要 WebView 签名 + ag-1 加密，签名不可用/被风控时整条链路都会失败。
     */
    private suspend fun requestPurlsUnsigned(songMid: String, filenames: List<String>): List<QqPurl> {
        if (filenames.isEmpty()) return emptyList()
        throttleSongUrlRequest()
        return runCatching { parsePurls(api.getVkeyUrlUnsigned(songMid, filenames)) }
            .onFailure { Timber.w(it, "QQ Music: unsigned vkey failed songMid=$songMid") }
            .getOrDefault(emptyList())
    }

    /**
     * 舊签名链路（music.vkey.GetEVkey）：仅作为免签名链路的兜底。
     *
     * ⚡ 匿名态（无 `qm_keyst`）直接放弃：该接口的 `comm.authst` 就是 `qm_keyst`，
     *    为空时服务端必然拒绝，发了也是白发，还会白占一次全局节流。
     */
    private suspend fun requestPurlLegacy(songMid: String): String {
        if (!api.hasPlaybackCredential()) return ""
        throttleSongUrlRequest()
        val raw = api.getSongDownloadUrl(songMid)
        return parsePurls(raw).firstOrNull()?.purl.orEmpty()
    }

    /**
     * 一次请求多个候选 filename：免签名 vkey 优先，全空时回退签名链路。
     * 无权限的档位在响应中表现为空 purl。
     */
    private suspend fun requestPurls(
        songMid: String,
        filenames: List<String>,
        quality: String?,
        allowLegacyFallback: Boolean = true,
    ): List<QqPurl> {
        if (filenames.isEmpty()) return emptyList()
        val unsigned = requestPurlsUnsigned(songMid, filenames)
        if (unsigned.any { it.purl.isNotBlank() }) return unsigned
        if (!allowLegacyFallback) return unsigned
        // ⚡ 匿名态跳过签名链路（同 requestPurlLegacy 的理由）
        if (!api.hasPlaybackCredential()) {
            Timber.d("QQ Music: 无播放凭据，跳过签名 vkey 链路 songMid=$songMid")
            return unsigned
        }
        throttleSongUrlRequest()
        val raw = api.getSongDownloadUrl(songMid, filenames = filenames, quality = quality)
        return parsePurls(raw)
    }

    private fun parsePurls(raw: String): List<QqPurl> {
        val array = JSONObject(raw)
            .optJSONObject("req_0")
            ?.optJSONObject("data")
            ?.optJSONArray("midurlinfo")
            ?: return emptyList()
        return (0 until array.length()).map { index ->
            val item = array.optJSONObject(index)
            QqPurl(
                filename = item?.optString("filename", "").orEmpty(),
                purl = item?.optString("purl", "").orEmpty()
            )
        }
    }

    suspend fun logout() {
        api.logout()
        prefs.edit().clear().apply()
        
        // Delete all QQ Music playlists from the database
        val playlistsToDelete = dao.getAllPlaylistsList()
        playlistsToDelete.forEach { playlist ->
            dao.deleteSongsByPlaylist(playlist.id)
            dao.deletePlaylist(playlist.id)
            deleteAppPlaylistForQqMusicPlaylist(playlist.id)
        }
        
        musicDao.clearAllQqMusicSongs()
        _isLoggedInFlow.value = false
    }

    suspend fun deletePlaylistById(playlistId: Long) {
        withContext(Dispatchers.IO) {
            dao.deleteSongsByPlaylist(playlistId)
            dao.deletePlaylist(playlistId)
            deleteAppPlaylistForQqMusicPlaylist(playlistId)
            syncUnifiedLibrarySongsFromQqMusic()
        }
    }

    // ─── Content Sync ──────────────────────────────────────────────────

    enum class PlaylistSyncType {
        CREATED,    // 我创建的歌单
        COLLECTED,  // 我收藏的歌单
        ALL         // 全部
    }

    suspend fun syncUserPlaylists(syncType: PlaylistSyncType = PlaylistSyncType.ALL): Result<List<QqMusicPlaylistEntity>> {
        Timber.d("syncUserPlaylists called, isLoggedIn=$isLoggedIn")
        if (!isLoggedIn) {
            Timber.w("syncUserPlaylists: Not logged in, aborting")
            return Result.failure(Exception("Not logged in"))
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                val entitiesById = LinkedHashMap<Long, QqMusicPlaylistEntity>()
                var start = 0
                var page = 0

                // First, fetch user created playlists
                if (syncType == PlaylistSyncType.CREATED || syncType == PlaylistSyncType.ALL) {
                    Timber.d("syncUserPlaylists: fetching user created playlists")
                    var createdStart = 0
                    var createdPage = 0
                    while (true) {
                        val raw = api.getUserCreatedPlaylists(start = createdStart, size = QQ_USER_PLAYLIST_PAGE_SIZE)
                        Timber.d("syncUserPlaylists: created page=$createdPage start=$createdStart response length=${raw.length}")
                        val root = JSONObject(raw)
                        val code = root.optInt("code", -1)
                        if (code != 0) {
                            Timber.w("getUserCreatedPlaylists API error: code=$code")
                            break
                        }

                        val data = root.optJSONObject("data") ?: break
                        val disslist = data.optJSONArray("disslist") ?: break
                        val fetchedCount = disslist.length()
                        if (fetchedCount == 0) break

                        var newInPage = 0
                        for (i in 0 until fetchedCount) {
                            val pl = disslist.optJSONObject(i) ?: continue
                            val songCount = pl.optInt("song_cnt", 0)
                            if (songCount == 0) continue
                            val id = pl.optLong("tid", 0L)
                            if (id <= 0L) continue
                            // ⚡ 「创建的歌单」接口在不同时期/账号上返回过明文或 base64 两种形态，
                            //    统一过严格校验的解码（明文原样返回，base64 才解码）
                            val name = decodeBase64IfNeeded(
                                pl.optString("diss_name", "").ifBlank { pl.optString("dissname", "") }
                            )
                            if (name.isBlank()) continue
                            val previous = entitiesById.put(
                                id,
                                QqMusicPlaylistEntity(
                                    id = id,
                                    name = name,
                                    coverUrl = pl.optString("diss_cover", ""),
                                    songCount = songCount,
                                    lastSyncTime = System.currentTimeMillis()
                                )
                            )
                            if (previous == null) newInPage += 1
                        }

                        createdStart += fetchedCount
                        val total = data.optInt("total_cnt", -1)
                        val reachedTotal = total > 0 && createdStart >= total
                        val hasLikelyMore = fetchedCount >= QQ_USER_PLAYLIST_PAGE_SIZE

                        if (reachedTotal || !hasLikelyMore) break
                        if (newInPage == 0 && createdPage > 0) {
                            Timber.w("syncUserPlaylists: created playlists pagination returned no new items at page=$createdPage, stopping")
                            break
                        }

                        createdPage += 1
                        if (createdPage >= QQ_MAX_PLAYLIST_PAGES) {
                            Timber.w("syncUserPlaylists: reached max page guard for created playlists, stopping")
                            break
                        }
                    }
                }

                // Then, fetch collected playlists
                if (syncType == PlaylistSyncType.COLLECTED || syncType == PlaylistSyncType.ALL) {
                    Timber.d("syncUserPlaylists: fetching collected playlists")
                    try {
                    while (true) {
                        val raw = api.getUserPlaylists(start = start, count = QQ_USER_PLAYLIST_PAGE_SIZE)
                        Timber.d("syncUserPlaylists: page=$page start=$start response length=${raw.length}")
                        val root = JSONObject(raw)
                        val code = root.optInt("code", -1)
                        if (code != 0) {
                            throw Exception("QQ Music API Error: code=$code. Check your login.")
                        }

                        val data = root.optJSONObject("data") ?: break
                        val cdlist = data.optJSONArray("cdlist") ?: break
                        val fetchedCount = cdlist.length()
                        if (fetchedCount == 0) break

                        var newInPage = 0
                        for (i in 0 until fetchedCount) {
                            val pl = cdlist.optJSONObject(i) ?: continue
                            val songCount = pl.optInt("songnum", 0)
                            if (songCount == 0) continue
                            val id = pl.optLong("dissid", 0L)
                            if (id <= 0L) continue
                            val name = decodeBase64IfNeeded(pl.optString("dissname", ""))
                            if (name.isBlank()) continue
                            val previous = entitiesById.put(
                                id,
                                QqMusicPlaylistEntity(
                                    id = id,
                                    name = name,
                                    coverUrl = pl.optString("logo", ""),
                                    songCount = songCount,
                                    lastSyncTime = System.currentTimeMillis()
                                )
                            )
                            if (previous == null) newInPage += 1
                        }

                        start += fetchedCount

                        val totalCandidates = listOf(
                            data.optInt("total", -1),
                            data.optInt("dissnum", -1),
                            data.optInt("totaldissnum", -1),
                            data.optInt("totaldiss", -1),
                            data.optInt("cdnum", -1),
                            data.optInt("dirnum", -1)
                        )
                        val total = totalCandidates.firstOrNull { it > 0 } ?: -1
                        val reachedTotal = total > 0 && start >= total
                        val hasLikelyMore = fetchedCount >= QQ_USER_PLAYLIST_PAGE_SIZE

                        if (reachedTotal || !hasLikelyMore) break
                        if (newInPage == 0 && page > 0) {
                            Timber.w("syncUserPlaylists: pagination returned no new playlists at page=$page, stopping")
                            break
                        }

                        page += 1
                        if (page >= QQ_MAX_PLAYLIST_PAGES) {
                            Timber.w("syncUserPlaylists: reached max page guard ($QQ_MAX_PLAYLIST_PAGES), stopping pagination")
                            break
                        }
                    }
                    } catch (e: Exception) {
                        // ⚡ 收藏歌单接口失败（code!=0 / 解析异常 / 网络错误）时：
                        // 只记录日志并继续使用已获取的创建歌单，绝不能 throw 让整个
                        // 同步归零成 "Synced 0 playlist, 0 songs"。
                        Timber.w(e, "syncUserPlaylists: collected playlists fetch failed, continuing with created-only")
                    }
                }

                val entities = entitiesById.values.toList()

                val localPlaylists = dao.getAllPlaylistsList()
                val remoteIds = entities.map { it.id }.toSet()
                val stalePlaylists = localPlaylists.filter { it.id !in remoteIds }

                stalePlaylists.forEach { stale ->
                    dao.deleteSongsByPlaylist(stale.id)
                    dao.deletePlaylist(stale.id)
                    deleteAppPlaylistForQqMusicPlaylist(stale.id)
                }

                entities.forEach { dao.insertPlaylist(it) }
                
                if (stalePlaylists.isNotEmpty()) {
                    syncUnifiedLibrarySongsFromQqMusic()
                }
                
                entities
            }
        }
    }

    suspend fun syncPlaylistSongs(playlistId: Long): Result<Int> {
        return withContext(Dispatchers.IO) {
            runCatching {
                val entitiesById = LinkedHashMap<String, QqMusicSongEntity>()
                var songBegin = 0
                var page = 0
                var expectedSongCount = -1
                // 歌单详情响应自带的歌单名（列表接口缺失 / 实体未落库时的兜底，避免写死通用名）
                var detailName: String? = null

                while (true) {
                    val raw = api.getPlaylistDetail(
                        playlistId = playlistId,
                        songBegin = songBegin,
                        songNum = QQ_PLAYLIST_SONG_PAGE_SIZE
                    )
                    val root = JSONObject(raw)

                    val code = root.optInt("code", -1)
                    if (code != 0) {
                        throw Exception("API error code=$code")
                    }

                    val cdlist = root.optJSONArray("cdlist") ?: throw Exception("No cdlist")
                    val firstCd = cdlist.optJSONObject(0) ?: throw Exception("Empty cdlist")
                    if (detailName == null) {
                        detailName = listOf("dissname", "diss_name", "dirname", "title")
                            .map { key -> firstCd.optString(key) }
                            .firstOrNull { it.isNotBlank() }
                            ?.let { decodeBase64IfNeeded(it) }
                    }
                    val songlist = firstCd.optJSONArray("songlist") ?: break
                    val fetchedCount = songlist.length()
                    if (fetchedCount == 0) break

                    if (expectedSongCount < 0) {
                        expectedSongCount = firstCd.optInt("songnum", firstCd.optInt("total_song_num", -1))
                    }

                    var newInPage = 0
                    for (i in 0 until fetchedCount) {
                        val track = songlist.optJSONObject(i) ?: continue
                        val entity = parseTrackToEntity(track, playlistId)
                        if (entity.songMid.isBlank()) continue
                        val previous = entitiesById.put(entity.id, entity)
                        if (previous == null) newInPage += 1
                    }

                    songBegin += fetchedCount
                    val reachedExpected = expectedSongCount > 0 && songBegin >= expectedSongCount
                    val hasLikelyMore = fetchedCount >= QQ_PLAYLIST_SONG_PAGE_SIZE

                    if (reachedExpected || !hasLikelyMore) break
                    if (newInPage == 0) {
                        Timber.w("syncPlaylistSongs: pagination returned no new songs for playlistId=$playlistId at page=$page, stopping")
                        break
                    }

                    page += 1
                    if (page >= QQ_MAX_PLAYLIST_PAGES) {
                        Timber.w("syncPlaylistSongs: reached max page guard ($QQ_MAX_PLAYLIST_PAGES) for playlistId=$playlistId")
                        break
                    }
                }

                val entities = entitiesById.values.toList()
                if (expectedSongCount > 0 && entities.size < expectedSongCount) {
                    Timber.w(
                        "syncPlaylistSongs: playlistId=$playlistId expected=$expectedSongCount synced=${entities.size} (API may still be limiting)"
                    )
                }

                dao.deleteSongsByPlaylist(playlistId)
                dao.insertSongs(entities)

                // Update app playlist
                // ⚡ 名字优先级：本地歌单表（列表接口，已严格解码）→ 详情接口自带的歌单名 → 通用兜底。
                //    旧实现直接写死 "QQ Music Playlist" / "Playlist {id}"，在实体缺失
                //    （单独同步某个歌单、增量同步）时会显示错误名字 —— 即「有概率名字不对」。
                val name = dao.getAllPlaylistsList().find { it.id == playlistId }?.name?.takeIf { it.isNotBlank() }
                    ?: detailName?.takeIf { it.isNotBlank() }
                    ?: "QQ Music Playlist"
                updateAppPlaylistForQqMusicPlaylist(playlistId, name, entities)

                syncUnifiedLibrarySongsFromQqMusic()

                Timber.d("Synced ${entities.size} songs for QQ Music playlist $playlistId")
                entities.size
            }
        }
    }

    suspend fun syncAllPlaylistsAndSongs(syncType: PlaylistSyncType = PlaylistSyncType.ALL): Result<BulkSyncResult> {
        return withContext(Dispatchers.IO) {
            runCatching {
                val playlistResult = syncUserPlaylists(syncType).getOrElse { return@runCatching BulkSyncResult(0, 0, 0) }
                if (playlistResult.isEmpty()) {
                    return@runCatching BulkSyncResult(0, 0, 0)
                }

                var syncedSongCount = 0
                var failedPlaylistCount = 0

                playlistResult.forEach { playlist ->
                    val songSyncResult = syncPlaylistSongs(playlist.id)
                    songSyncResult.fold(
                        onSuccess = { count -> syncedSongCount += count },
                        onFailure = {
                            failedPlaylistCount += 1
                            Timber.w(it, "Failed syncing QQ playlist ${playlist.id}")
                        }
                    )
                }

                syncUnifiedLibrarySongsFromQqMusic()

                BulkSyncResult(
                    playlistCount = playlistResult.size,
                    syncedSongCount = syncedSongCount,
                    failedPlaylistCount = failedPlaylistCount
                )
            }
        }
    }

    /**
     * 进入媒体库时的自动同步入口（节流 + 防重入）。
     * - 未登录 → 跳过（success(null)）
     * - 距上次成功全量同步 < 1 小时 → 跳过，避免频繁请求
     * - 否则 → 全量同步歌单列表 + 每首歌单的歌曲，并生成媒体库 QQ Music 源播放列表
     */
    suspend fun autoSyncOnLibraryEntry(): Result<BulkSyncResult?> {
        if (!isLoggedIn) {
            Timber.d("autoSyncOnLibraryEntry: not logged in, skipping")
            return Result.success(null)
        }
        return autoSyncMutex.withLock {
            val now = System.currentTimeMillis()
            val lastSync = prefs.getLong(KEY_LAST_AUTO_SYNC, 0L)
            if (now - lastSync < AUTO_SYNC_INTERVAL_MS) {
                Timber.d("autoSyncOnLibraryEntry: throttled (last sync ${(now - lastSync) / 1000}s ago)")
                return@withLock Result.success(null)
            }
            Timber.d("autoSyncOnLibraryEntry: starting full sync")
            syncAllPlaylistsAndSongs().also { result ->
                // 仅成功同步后记录时间，失败则下次进入媒体库时重试
                if (result.isSuccess) {
                    prefs.edit().putLong(KEY_LAST_AUTO_SYNC, System.currentTimeMillis()).apply()
                }
            }
        }
    }

    private fun parseTrackToEntity(track: JSONObject, playlistId: Long): QqMusicSongEntity {
        // Handle both older and newer field names
        val mid = track.optString("songmid", track.optString("mid", ""))
        val title = decodeBase64IfNeeded(track.optString("songname", track.optString("title", "Unknown")))
        
        val singerArray = track.optJSONArray("singer")
        val artist = if (singerArray != null && singerArray.length() > 0) {
            val names = mutableListOf<String>()
            for (i in 0 until singerArray.length()) {
                names.add(decodeBase64IfNeeded(singerArray.optJSONObject(i)?.optString("name", "") ?: ""))
            }
            names.filter { it.isNotBlank() }.joinToString(", ")
        } else {
            "Unknown Artist"
        }

        val album = decodeBase64IfNeeded(track.optString("albumname", track.optJSONObject("album")?.optString("name", "") ?: ""))
        val albumMid = track.optString("albummid", track.optJSONObject("album")?.optString("mid", "") ?: "")
        val duration = track.optLong("interval", 0) * 1000L  // Convert to milliseconds

        return QqMusicSongEntity(
            id = "${playlistId}_$mid",
            songMid = mid,
            playlistId = playlistId,
            title = title,
            artist = artist,
            album = album,
            albumMid = albumMid,
            duration = duration,
            albumArtUrl = if (albumMid.isNotBlank()) {
                "https://y.qq.com/music/photo_new/T002R300x300M000$albumMid.jpg"
            } else null,
            mimeType = "audio/mpeg",
            bitrate = null,
            dateAdded = System.currentTimeMillis()
        )
    }

    /**
     * Decode Base64-encoded string if it looks like Base64.
     * QQ Music FCG endpoints return some fields as Base64 after Zlib decompression.
     *
     * ⚡ 必须**严格校验**：只有解码结果是一段合法 UTF-8 文本时才采用，否则原样返回。
     *    旧实现只排除 \u0000，导致「本来就是明文、但恰好只含 [A-Za-z0-9+/=] 的名字」
     *    （如 "Rock"、"Top100"）被错误解码成乱码（表现为「有概率歌单名不对」）；
     *    新版接口 / 部分响应返回明文，只有老 fcg 响应才是 base64，无法从字段名区分。
     */
    private fun decodeBase64IfNeeded(input: String): String {
        if (input.isBlank()) return input
        // 只可能是 base64 的字符集与长度（4 的倍数）
        if (!Regex("^[A-Za-z0-9+/]+={0,2}$").matches(input)) return input
        if (input.length < 4 || input.length % 4 != 0) return input
        return try {
            val decoded = Base64.decode(input, Base64.DEFAULT)
            if (decoded.isEmpty()) return input
            // UTF-8 严格校验：出现替换字符或不可打印控制符 → 判定为「本来就是明文」，不解码
            val text = String(decoded, Charsets.UTF_8)
            val hasReplacement = text.contains('\uFFFD')
            val hasControl = text.any { it.code < 0x20 && it != '\n' && it != '\t' }
            if (text.isNotBlank() && !hasReplacement && !hasControl) text else input
        } catch (_: Exception) {
            input
        }
    }

    private fun jsonToMap(json: String): Map<String, String> =
        CloudMusicUtils.jsonToMap(json)

    // ─── Unified Library Sync ──────────────────────────────────────────

    suspend fun syncUnifiedLibrarySongsFromQqMusic() {
        val qqMusicSongs = dao.getAllQqMusicSongsList()
        val existingUnifiedIds = musicDao.getAllQqMusicSongIds()

        if (qqMusicSongs.isEmpty()) {
            if (existingUnifiedIds.isNotEmpty()) {
                musicDao.clearAllQqMusicSongs()
            }
            return
        }

        val songs = ArrayList<SongEntity>(qqMusicSongs.size)
        val artists = LinkedHashMap<Long, ArtistEntity>()
        val albums = LinkedHashMap<Long, AlbumEntity>()
        val crossRefs = mutableListOf<SongArtistCrossRef>()

        qqMusicSongs.forEach { qqSong ->
            val songId = toUnifiedSongId(qqSong.songMid)
            val artistNames = parseArtistNames(qqSong.artist)
            val primaryArtistName = artistNames.firstOrNull() ?: "Unknown Artist"
            val primaryArtistId = toUnifiedArtistId(primaryArtistName)

            artistNames.forEachIndexed { index, artistName ->
                val artistId = toUnifiedArtistId(artistName)
                artists.putIfAbsent(
                    artistId,
                    ArtistEntity(
                        id = artistId,
                        name = artistName,
                        trackCount = 0,
                        imageUrl = null
                    )
                )
                crossRefs.add(
                    SongArtistCrossRef(
                        songId = songId,
                        artistId = artistId,
                        isPrimary = index == 0
                    )
                )
            }

            val albumId = toUnifiedAlbumId(qqSong.albumMid ?: "", qqSong.album)
            val albumName = qqSong.album.ifBlank { "Unknown Album" }
            albums.putIfAbsent(
                albumId,
                AlbumEntity(
                    id = albumId,
                    title = albumName,
                    artistName = primaryArtistName,
                    artistId = primaryArtistId,
                    songCount = 0,
                    dateAdded = qqSong.dateAdded,
                    year = 0,
                    albumArtUriString = qqSong.albumArtUrl
                )
            )

            songs.add(
                SongEntity(
                    id = songId,
                    title = qqSong.title,
                    artistName = qqSong.artist.ifBlank { primaryArtistName },
                    artistId = primaryArtistId,
                    albumArtist = null,
                    albumName = albumName,
                    albumId = albumId,
                    contentUriString = "qqmusic://${qqSong.songMid}",
                    albumArtUriString = qqSong.albumArtUrl,
                    duration = qqSong.duration,
                    genre = QQ_MUSIC_GENRE,
                    filePath = "",
                    parentDirectoryPath = QQ_MUSIC_PARENT_DIRECTORY,
                    isFavorite = false,
                    lyrics = null,
                    trackNumber = 0,
                    year = 0,
                    dateAdded = qqSong.dateAdded.takeIf { it > 0 } ?: System.currentTimeMillis(),
                    mimeType = qqSong.mimeType,
                    bitrate = qqSong.bitrate,
                    sampleRate = null,
                    telegramChatId = null,
                    telegramFileId = null,
                    sourceType = SourceType.QQMUSIC,
                    cloudSource = "tx",
                    cloudId = qqSong.songMid,
                    isUserSaved = false
                )
            )
        }

        val albumCounts = songs.groupingBy { it.albumId }.eachCount()
        val finalAlbums = albums.values.map { album ->
            album.copy(songCount = albumCounts[album.id] ?: 0)
        }

        val currentUnifiedIds = songs.map { it.id }.toSet()
        val deletedUnifiedIds = existingUnifiedIds.filter { it !in currentUnifiedIds }

        musicDao.incrementalSyncMusicData(
            songs = songs,
            albums = finalAlbums,
            artists = artists.values.toList(),
            crossRefs = crossRefs,
            deletedSongIds = deletedUnifiedIds
        )
    }

    private fun parseArtistNames(rawArtist: String): List<String> =
        CloudMusicUtils.parseArtistNames(rawArtist)

    private fun toUnifiedSongId(mid: String): Long =
        com.theveloper.pixelplay.data.database.LibraryIdSpace.songIdFor("tx", mid)

    private fun toUnifiedAlbumId(albumMid: String, albumName: String): Long {
        val key = if (albumMid.isNotBlank()) albumMid else albumName.ifBlank { "Unknown Album" }
        return com.theveloper.pixelplay.data.database.LibraryIdSpace.albumIdFor("tx", key)
    }

    private fun toUnifiedArtistId(artistName: String): Long =
        com.theveloper.pixelplay.data.database.LibraryIdSpace.artistIdFor("tx", artistName)

    // ─── App Playlist Management ────────────────────────────────────────

    private suspend fun getAppPlaylistIdForQqMusic(qqPlaylistId: Long): String {
        return "$QQ_MUSIC_PLAYLIST_PREFIX$qqPlaylistId"
    }

    private suspend fun updateAppPlaylistForQqMusicPlaylist(
        qqPlaylistId: Long,
        playlistName: String,
        qqEntities: List<QqMusicSongEntity>
    ) {
        try {
            val unifiedSongIds = qqEntities.map { entity ->
                toUnifiedSongId(entity.songMid).toString()
            }

            val appPlaylistId = getAppPlaylistIdForQqMusic(qqPlaylistId)
            val allPlaylists = playlistPreferencesRepository.userPlaylistsFlow
            val existingPlaylist = withContext(Dispatchers.IO) {
                allPlaylists.map { playlists ->
                    playlists.find { it.id == appPlaylistId }
                }.first()
            }

            if (existingPlaylist != null) {
                playlistPreferencesRepository.updatePlaylist(
                    existingPlaylist.copy(
                        name = playlistName,
                        songIds = unifiedSongIds,
                        lastModified = System.currentTimeMillis(),
                        source = "QQMUSIC"
                    )
                )
                Timber.d("Updated app playlist for QQ Music playlist $qqPlaylistId: $playlistName")
            } else {
                playlistPreferencesRepository.createPlaylist(
                    name = playlistName,
                    songIds = unifiedSongIds,
                    customId = appPlaylistId,
                    source = "QQMUSIC"
                )
                Timber.d("Created new app playlist for QQ Music playlist $qqPlaylistId: $playlistName")
            }
        } catch (e: Exception) {
            Timber.e(e, "Failed to update/create app playlist for QQ Music playlist $qqPlaylistId")
        }
    }

    private suspend fun deleteAppPlaylistForQqMusicPlaylist(qqPlaylistId: Long) {
        try {
            val appPlaylistId = getAppPlaylistIdForQqMusic(qqPlaylistId)
            playlistPreferencesRepository.deletePlaylist(appPlaylistId)
            Timber.d("Deleted app playlist for QQ Music playlist $qqPlaylistId")
        } catch (e: Exception) {
            Timber.w(e, "Failed to delete app playlist for QQ Music playlist $qqPlaylistId")
        }
    }
}
