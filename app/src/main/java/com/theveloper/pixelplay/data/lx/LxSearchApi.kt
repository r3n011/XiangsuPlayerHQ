package com.theveloper.pixelplay.data.lx

import com.theveloper.pixelplay.utils.AppLocaleManager
import com.theveloper.pixelplay.data.ai.ondevice.DiagLog
import com.theveloper.pixelplay.R

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.moriafly.ncm.NcmApi
import net.moriafly.ncm.NcmJson
import net.moriafly.ncm.NcmModulesFull
import net.moriafly.ncm.ncmBool
import net.moriafly.ncm.ncmInt
import net.moriafly.ncm.ncmList
import net.moriafly.ncm.ncmLong
import net.moriafly.ncm.ncmObj
import net.moriafly.ncm.ncmString
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import timber.log.Timber
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LxSearchApi @Inject constructor(
    private val okHttpClient: OkHttpClient
) {
    // vkeys API 获取封面（备用）
    private val COVER_API_BASE = "https://api.vkeys.cn/v2/music/netease"

    // 备用搜索 API：内置 NCM（官方加密 weapi）返回 405 操作频繁时使用
    private val BTWOA_API_BASE = "https://ncmapi.btwoa.com"

    // 歌词双通路各自的限时：官方 + 镜像合起来约 14s，仍在外层 20s 预算内
    private val lyricOfficialTimeoutMs = 8_000L
    private val lyricMirrorTimeoutMs = 6_000L

    // young1024 兜底评论 API（官方接口失败时使用）
    private val YOUNG1024_API_BASE = "http://www.young1024.com:666/"

    /**
     * 将 NcmApi（本地 SDK）返回的 Map 转为 JSONObject，便于复用现有解析逻辑。
     * NcmApi 直接请求网易云官方加密接口，不依赖任何外部代理服务器。
     */
    private fun ncmMapToJson(map: Map<String, Any?>?): JSONObject? {
        if (map == null) return null
        return try {
            JSONObject(NcmJson.toJsonString(map))
        } catch (t: Throwable) {
            Timber.w(t, "NcmApi 响应转 JSON 失败")
            null
        }
    }

    /**
     * 网易云单曲搜索（本地 SDK 直连官方加密接口，无需外部代理），支持真正的 limit/offset 分页。
     * - limit: 单页返回数量，默认 20
     * - offset: 偏移量，从 0 开始，例如第 2 页 offset = limit
     */
    suspend fun search(keyword: String, page: Int = 1, pageSize: Int = 20): LxSearchResult {
        if (keyword.isBlank()) {
            return LxSearchResult(list = emptyList(), isEnd = true, total = 0)
        }

        return withContext(Dispatchers.IO) {
            try {
                val offset = (page - 1) * pageSize
                val map = NcmApi.search(keyword, type = 1, limit = pageSize, offset = offset).getOrNull()
                if (map != null) {
                    val code = (map["code"] as? Number)?.toInt() ?: 200
                    if (code != 405) {
                        val root = ncmMapToJson(map)
                            ?: return@withContext LxSearchResult(list = emptyList(), isEnd = true, total = 0)
                        return@withContext parseSearchResponse(root.toString(), pageSize, offset)
                    }
                    // code == 405（操作频繁/被风控）→ 走 btwoa 备用 API
                    Timber.w("内置 NCM 搜索返回 405 操作频繁，切换 btwoa 备用 API 搜索: $keyword")
                } else {
                    Timber.w("内置 NCM 搜索失败，切换 btwoa 备用 API 搜索: $keyword")
                }

                // 备用搜索 API：https://ncmapi.btwoa.com/cloudsearch（与官方 cloudsearch 返回格式一致）
                val url = "$BTWOA_API_BASE/cloudsearch?keywords=${URLEncoder.encode(keyword, "UTF-8")}" +
                        "&limit=$pageSize&offset=$offset&type=1"
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
                    .get()
                    .build()

                val response = okHttpClient.newCall(request).execute()
                val body = response.body?.string()
                response.close()
                if (!response.isSuccessful || body.isNullOrBlank()) {
                    Timber.e("btwoa 备用搜索失败: HTTP ${response.code}")
                    return@withContext LxSearchResult(list = emptyList(), isEnd = true, total = 0)
                }
                parseSearchResponse(body, pageSize, offset)
            } catch (e: Exception) {
                Timber.e(e, "搜索API请求异常")
                LxSearchResult(list = emptyList(), isEnd = true, total = 0)
            }
        }
    }

    /**
     * 解析 vkeys 搜索返回：
     * {
     *   "code": 200,
     *   "message": "请求成功！",
     *   "data": [
     *     { "id": 2121994285, "song": "天使的翅膀", "singer": "就这样乐队",
     *       "album": "狂喜的结局", "time": null, "quality": "高清臻音（Spatial Autio）",
     *       "cover": "http://..." }
     *   ]
     * }
     *
     * ⚡ 新增 pageSize 参数用于判断是否是最后一页：
     * - 如果返回结果数量 < pageSize，认为是最后一页（isEnd = true）
     * - 否则还有更多结果可以加载（isEnd = false）
     */
    private fun parseVkeysSearchResponse(body: String, pageSize: Int = 20): LxSearchResult {
        return try {
            val obj = JSONObject(body)
            // 有些封装可能使用 msg 代替 message 或者把列表放在其它字段里
            val code = obj.optInt("code", -1)
            if (code != 200) {
                Timber.w("搜索返回非成功 code: $code, msg=${obj.optString("message")}")
                return LxSearchResult(list = emptyList(), isEnd = true, total = 0)
            }
            val arr = obj.optJSONArray("data")
            if (arr == null || arr.length() == 0) {
                return LxSearchResult(list = emptyList(), isEnd = true, total = 0)
            }
            val list = ArrayList<LxSongInfo>(arr.length())
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val idValue = item.opt("id")
                val idStr = when (idValue) {
                    is Number -> idValue.toString()
                    is String -> idValue
                    else -> ""
                }
                list += LxSongInfo(
                    id = idStr,
                    songmid = idStr,
                    name = item.optString("song", "").trim(),
                    singer = item.optString("singer", "").trim(),
                    albumName = item.optString("album", "").trim(),
                    pic = item.optString("cover", "").trim().replace("`", "").trim()
                )
            }
            // ⚡ 根据返回数量判断是否还有更多：如果返回数量 < 每页请求数，认为是最后一页
            val isEnd = list.size < pageSize
            LxSearchResult(list = list, isEnd = isEnd, total = list.size)
        } catch (t: Throwable) {
            Timber.e(t, "解析 vkeys 搜索响应异常")
            LxSearchResult(list = emptyList(), isEnd = true, total = 0)
        }
    }

    /**
     * 调用 vkeys API 获取指定歌曲的封面链接。
     * @param songId 163.com 的歌曲 ID（纯数字）
     * @return 封面 URL，如果获取失败返回 null
     */
    suspend fun getSongCoverFromVkeys(songId: String): String? = withContext(Dispatchers.IO) {
        if (songId.isBlank()) return@withContext null

        // ⚡ 优先尝试 ncmapi 的 song/detail，因为它更官方且包含 picUrl (对齐用户反馈)
        try {
            val url = "$BTWOA_API_BASE/song/detail?ids=$songId"
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0")
                .get()
                .build()

            val response = okHttpClient.newCall(request).execute()
            if (response.isSuccessful) {
                val body = response.body?.string()
                if (body != null) {
                    val obj = JSONObject(body)
                    val songs = obj.optJSONArray("songs")
                    if (songs != null && songs.length() > 0) {
                        val songObj = songs.optJSONObject(0)
                        val al = songObj.optJSONObject("al") ?: songObj.optJSONObject("album")
                        val picUrl = al?.optString("picUrl") ?: al?.optString("pic")
                        if (!picUrl.isNullOrBlank()) {
                            return@withContext picUrl.trim().replace("http://", "https://")
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Timber.w(e, "从 ncmapi 获取封面失败，尝试 vkeys")
        }

        try {
            val url = "$COVER_API_BASE?id=$songId"
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0")
                .get()
                .build()

            val response = okHttpClient.newCall(request).execute()
            if (!response.isSuccessful) {
                Timber.e("获取封面失败 (vkeys): ${response.code}")
                return@withContext null
            }

            val body = response.body?.string() ?: return@withContext null
            val obj = JSONObject(body)
            if (obj.optInt("code", -1) != 200) {
                Timber.e("vkeys 返回错误: ${obj.optString("message")}")
                return@withContext null
            }

            val data = obj.optJSONObject("data") ?: return@withContext null
            // ⚠️ 必须和本文件其它封面取值一样去掉反引号：vkeys 返回的地址常常整体被反引号包着
            //    （`https://…`），带反引号交给 Coil 会直接加载失败 —— 通知/小组件封面、
            //    绚丽背景的网格纹理都会因此拿不到图。
            val cover = data.optString("cover", "").trim().replace("`", "").ifBlank {
                data.optString("pic", "").trim().replace("`", "")
            }

            if (cover.isBlank()) null else cover.replace("http://", "https://")
        } catch (e: Exception) {
            Timber.e(e, "获取封面异常 (vkeys)")
            null
        }
    }

    /**
     * 调用网易云歌曲详情 API 获取封面链接（本地 SDK 直连官方加密接口）。
     * 返回 JSON 中 songs[0].al.picUrl 即为封面直链。
     * @param songId 网易云歌曲 ID（纯数字字符串）
     * @return 封面 URL，获取失败返回 null
     */
    suspend fun getSongCoverFromDetail(songId: String): String? = withContext(Dispatchers.IO) {
        if (songId.isBlank()) return@withContext null
        try {
            val map = NcmApi.songDetail(listOf(songId)).getOrNull() ?: return@withContext null
            val obj = ncmMapToJson(map) ?: return@withContext null

            val songs = obj.optJSONArray("songs") ?: return@withContext null
            val song = songs.optJSONObject(0) ?: return@withContext null
            val al = song.optJSONObject("al") ?: song.optJSONObject("album")
            val picUrl = al?.optString("picUrl", "")?.trim()?.replace("`", "")
            if (picUrl.isNullOrBlank()) null else picUrl
        } catch (e: Exception) {
            Timber.e(e, "获取封面(detail)异常")
            null
        }
    }

    /**
     * 批量获取多首歌曲的封面链接（一次请求）。
     * @param songIds 歌曲 ID 列表
     * @return Map<songId, coverUrl>，仅包含成功获取封面的条目
     */
    suspend fun batchGetSongCovers(songIds: List<String>): Map<String, String> = withContext(Dispatchers.IO) {
        batchGetSongDetails(songIds)
            .mapValues { it.value.albumPic }
            .filterValues { it.isNotBlank() }
    }

    /**
     * 批量获取歌曲详情（一次请求，/api/v3/song/detail）。
     * 返回完整歌曲信息（标题/歌手/专辑/封面/时长），用于歌手页等
     * 接口不返回歌手与专辑字段时补全数据。
     * @param songIds 歌曲 ID 列表
     * @return Map<songId, NeteaseSongDetailInfo>，仅包含成功获取详情的条目
     */
    suspend fun batchGetSongDetails(songIds: List<String>): Map<String, NeteaseSongDetailInfo> =
        withContext(Dispatchers.IO) {
            if (songIds.isEmpty()) return@withContext emptyMap()
            try {
                val map = NcmApi.songDetail(songIds).getOrNull() ?: return@withContext emptyMap()
                val obj = ncmMapToJson(map) ?: return@withContext emptyMap()

                val songs = obj.optJSONArray("songs") ?: return@withContext emptyMap()
                val result = HashMap<String, NeteaseSongDetailInfo>(songs.length())
                for (i in 0 until songs.length()) {
                    val song = songs.optJSONObject(i) ?: continue
                    val id = song.optLong("id")
                    if (id <= 0) continue

                    val artists = mutableListOf<String>()
                    val artistIds = mutableListOf<Long>()
                    val arArray = song.optJSONArray("ar") ?: song.optJSONArray("artists")
                    if (arArray != null) {
                        for (j in 0 until arArray.length()) {
                            val ar = arArray.optJSONObject(j) ?: continue
                            ar.optString("name")?.takeIf { it.isNotBlank() }?.let { artists.add(it) }
                            val aid = ar.optLong("id")
                            if (aid > 0) artistIds.add(aid)
                        }
                    }

                    val al = song.optJSONObject("al") ?: song.optJSONObject("album")
                    val albumName = al?.optString("name", "") ?: ""
                    val picUrl = al?.optString("picUrl", "")?.trim()?.replace("`", "") ?: ""

                    result[id.toString()] = NeteaseSongDetailInfo(
                        id = id,
                        title = song.optString("name", ""),
                        artists = artists,
                        artistIds = artistIds,
                        albumName = albumName,
                        albumPic = picUrl,
                        duration = song.optLong("dt", 0L)
                    )
                }
                result
            } catch (e: Exception) {
                Timber.e(e, "批量获取歌曲详情异常")
                emptyMap()
            }
        }

    // ─── 评论 / 用户详情 ────────────────────────────────────────────────────────

    /**
     * 获取歌曲评论列表。支持分页。
     * @param songId 歌曲 id（纯数字字符串）
     * @param limit 单页数量，默认 20
     * @param offset 偏移量（分页），从 0 开始
     * @param before 分页游标（时间戳），取上一页最后一项的 time
     */
    suspend fun getSongComments(
        songId: String,
        limit: Int = 20,
        offset: Int = 0,
        before: Long? = null
    ): NeteaseCommentResult = withContext(Dispatchers.IO) {
        if (songId.isBlank()) return@withContext NeteaseCommentResult()

        // 优先走本地 NcmApi 官方加密接口
        val primary = try {
            val map = NcmApi.full.commentMusic(
                id = songId,
                limit = limit,
                offset = offset,
                beforeTime = before ?: 0L,
            ).getOrNull()

            if (map != null) {
                // 本地 SDK 返回结构：{code, hotComments:[...], comments:[...], totalCount, hasMore, time}
                val hotComments = mutableListOf<NeteaseComment>()
                map.ncmList("hotComments").forEach { item ->
                    (item as? Map<*, *>)?.let { hotComments.add(parseCommentFromMap(it)) }
                }

                val comments = mutableListOf<NeteaseComment>()
                map.ncmList("comments").forEach { item ->
                    (item as? Map<*, *>)?.let { comments.add(parseCommentFromMap(it)) }
                }

                val hasMore = map.ncmBool("hasMore", comments.isNotEmpty())
                val cursor = if (comments.isNotEmpty()) comments.last().time else map.ncmLong("time", 0L)

                NeteaseCommentResult(
                    comments = comments,
                    hotComments = hotComments,
                    hasMore = hasMore,
                    totalCount = map.ncmInt("totalCount", 0),
                    cursor = cursor
                )
            } else {
                NeteaseCommentResult()
            }
        } catch (e: Exception) {
            Timber.e(e, "获取评论异常，尝试 young1024 兜底")
            NeteaseCommentResult()
        }

        if (primary.comments.isNotEmpty() || primary.hotComments.isNotEmpty()) {
            return@withContext primary
        }

        // 官方接口无数据/失败时，走 young1024 兜底链
        // 1) /comment/music（旧版完整评论）
        val musicFallback = fetchYoung1024SongComments(songId, limit, offset, before)
        if (musicFallback.comments.isNotEmpty() || musicFallback.hotComments.isNotEmpty()) {
            return@withContext musicFallback
        }
        // 2) /comment/new（新版评论）
        val newFallback = fetchYoung1024NewComments(songId, limit, offset, before)
        if (newFallback.comments.isNotEmpty() || newFallback.hotComments.isNotEmpty()) {
            return@withContext newFallback
        }
        // 3) /comment/hot（热门评论）
        return@withContext fetchYoung1024HotComments(songId, limit, offset, before)
    }

    /**
     * 通过用户 id 获取用户详情（包含头像等）。
     */
    suspend fun getUserDetail(uid: Long): NeteaseUserDetail? = withContext(Dispatchers.IO) {
        if (uid <= 0L) return@withContext null
        try {
            val map = NcmApi.full.userDetail(uid.toString()).getOrNull() ?: return@withContext null
            val profile = map.ncmObj("profile")
            if (profile.isEmpty()) return@withContext null

            NeteaseUserDetail(
                userId = profile.ncmLong("userId", uid),
                nickname = profile.ncmString("nickname"),
                avatarUrl = profile.ncmString("avatarUrl"),
                signature = profile.ncmString("signature"),
                description = profile.ncmString("description")
            )
        } catch (e: Exception) {
            Timber.e(e, "获取用户详情异常")
            null
        }
    }

    // ─── 歌词 ────────────────────────────────────────────────────────

    /**
     * 通过网易云歌曲 id 获取歌词。返回：原文（含逐字 YRC，若平台提供）与翻译合并后的文本，没有则返回 null。
     *
     * ⚡ 三通路（逐字优先，失败逐级兜底）：
     *   ① `/api/song/lyric/v1`（weapi，带 `yv/ytv/yrv`）：只有 v1 才返回逐字歌词 `yrc` / `ytlrc`
     *      （参数对齐 neteaseapi 的 `module/lyric_new.js`）；旧 `/api/song/lyric` 永远只有行级 LRC；
     *   ② 本地 NcmApi 普通歌词接口（`/api/song/lyric`，行级 LRC + 翻译）；
     *   ③ 官方被风控（405 操作频繁）/网络失败时，回退 btwoa 镜像的 /lyric。
     */
    suspend fun getLyric(songId: String): String? = withContext(Dispatchers.IO) {
        if (songId.isBlank()) return@withContext null

        // ① 逐字歌词：/api/song/lyric/v1（yrc / ytlrc）
        runCatching {
            kotlinx.coroutines.withTimeoutOrNull(lyricOfficialTimeoutMs) {
                fetchNeteaseYrcLyrics(songId)
            }
        }
            .onFailure { Timber.w(it, "getLyric: lyric/v1 (yrc) failed for songId=$songId") }
            .getOrNull()
            ?.let { return@withContext it }

        // ② 本地 SDK 官方接口（限时：官方挂住时不能把镜像兜底的机会也吃掉）
        runCatching {
            kotlinx.coroutines.withTimeoutOrNull(lyricOfficialTimeoutMs) {
                val map = NcmApi.full.songLyric(songId).getOrNull() ?: return@withTimeoutOrNull null
                buildLyricFromParts(
                    lrc = map.ncmObj("lrc").ncmString("lyric"),
                    tlyric = map.ncmObj("tlyric").ncmString("lyric"),
                    klyric = map.ncmObj("klyric").ncmString("lyric")
                )
            }
        }
            .onFailure { Timber.w(it, "getLyric: NcmApi failed for songId=$songId") }
            .getOrNull()
            ?.let { return@withContext it }

        // ③ 镜像兜底：与搜索 / 封面同源的 btwoa（返回结构与官方 /lyric 一致）
        runCatching {
            kotlinx.coroutines.withTimeoutOrNull(lyricMirrorTimeoutMs) {
                fetchLyricFromMirror(songId)
            }
        }
            .onFailure { Timber.w(it, "getLyric: mirror failed for songId=$songId") }
            .getOrNull()
            ?.let { return@withContext it }

        Timber.w("getLyric: no lyrics from any source for songId=$songId")
        null
    }

    /**
     * 网易云逐字歌词：`/api/song/lyric/v1` 带 `yv/ytv/yrv` 才会返回 `yrc`（逐字原文）与
     * `ytlrc`（逐字翻译）。参数对齐 neteaseapi 的 `module/lyric_new.js`：
     * `cp=false, tv/lv/rv/kv/yv/ytv/yrv=0`。
     *
     * 参考项目 util/request.js 默认加密方式就是 **eapi**（`crypto = '' → 'eapi'`），
     * 所以先走 rawEapi；再依次回退 rawWeapi、SDK 的 lyricNew（`/api/song/lyric?_nmclfl=1`）。
     * 没有逐字（很多歌确实没有）返回 null，交给普通 LRC 通路。
     */
    private suspend fun fetchNeteaseYrcLyrics(songId: String): String? {
        val params = mapOf<String, Any?>(
            "id" to songId,
            "cp" to false,
            "tv" to 0,
            "lv" to 0,
            "rv" to 0,
            "kv" to 0,
            "yv" to 0,
            "ytv" to 0,
            "yrv" to 0
        )
        data class Attempt(val name: String, val call: suspend () -> Result<Map<String, Any?>>)
        val attempts = listOf(
            Attempt("eapi") { NcmApi.FullAccess.rawEapi("/api/song/lyric/v1", params) },
            Attempt("weapi") { NcmApi.FullAccess.rawWeapi("/api/song/lyric/v1", params) },
            Attempt("lyricNew") {
                NcmModulesFull.lyricNew(songId, cp = false, tv = 0, lv = 0, rv = 0, kv = 0, yv = 0, ytv = 0, yrv = 0)
            }
        )
        for (attempt in attempts) {
            val body = runCatching { attempt.call().getOrNull() }.getOrNull() ?: run {
                DiagLog.log("Lyric", "yrc ${attempt.name} song=$songId: call failed")
                continue
            }
            val json = runCatching { JSONObject(NcmJson.toJsonString(body)) }.getOrNull() ?: continue
            val code = json.optInt("code", -1)
            val yrc = json.optJSONObject("yrc")?.optString("lyric")?.takeIf { it.isNotBlank() && it.contains('(') }
            DiagLog.log(
                "Lyric",
                "yrc ${attempt.name} song=$songId code=$code keys=${json.keys().asSequence().take(14).toList()} yrc=${yrc != null} yrcLen=${yrc?.length ?: 0}"
            )
            if (yrc != null) {
                val ytlrc = json.optJSONObject("ytlrc")?.optString("lyric")?.takeIf { it.isNotBlank() }
                return if (ytlrc != null) mergeYrcWithTranslation(yrc, ytlrc) else yrc
            }
        }
        return null
    }

    /**
     * 逐字原文（YRC）+ 翻译（ytlrc，同为 YRC 格式）合并：翻译行转成标准 LRC `[mm:ss.SSS]整行文本`
     * 追加在后面，`LyricsUtils` 的解析器会按相同时间戳把两行配对成「原文 + 翻译」。
     */
    private fun mergeYrcWithTranslation(yrcText: String, ytlrcText: String): String {
        val translationLrc = yrcToLrcLines(ytlrcText)
        return if (translationLrc.isBlank()) yrcText else yrcText.trimEnd() + "\n" + translationLrc
    }

    /**
     * YRC 文本逐行转成 `[mm:ss.SSS]整行文本`：
     * - 标准 LRC 行（网易云 `ytlrc` 通常本身就是 `[00:33.520]译文`）原样保留；
     * - JSON 行 `{"t":ms,"c":[{"tx":"词"}...]}` 拼出文本；
     * - YRC 行 `[startMs,durMs](wordStart,dur,0)词…` 去掉词标记取整行文本。
     */
    private fun yrcToLrcLines(yrcText: String): String {
        val headerRegex = Regex("""^\[(\d+),(\d+)](.*)$""")
        val wordRegex = Regex("""\(\d+,\d+,\d+\)([^(]*)""")
        val lrcLineRegex = Regex("""^\[\d{1,3}:\d{2}""")
        val jsonTimeRegex = Regex(""""t"\s*:\s*(\d+)""")
        val jsonTxRegex = Regex(""""tx"\s*:\s*"((?:[^"\\]|\\.)*)"""")
        val out = StringBuilder()
        fun appendLrc(startMs: Long, text: String) {
            if (text.isEmpty()) return
            val minutes = startMs / 60_000
            val seconds = (startMs % 60_000) / 1_000
            val millis = startMs % 1_000
            out.append(
                String.format(java.util.Locale.US, "[%02d:%02d.%03d]%s\n", minutes, seconds, millis, text)
            )
        }
        for (rawLine in yrcText.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            if (lrcLineRegex.containsMatchIn(line)) {
                out.append(line).append('\n')
                continue
            }
            if (line.startsWith("{")) {
                val startMs = jsonTimeRegex.find(line)?.groupValues?.get(1)?.toLongOrNull() ?: continue
                val text = jsonTxRegex.findAll(line).joinToString("") { it.groupValues[1] }.trim()
                appendLrc(startMs, text)
                continue
            }
            val match = headerRegex.find(line) ?: continue
            val startMs = match.groupValues[1].toLongOrNull() ?: continue
            val text = wordRegex.replace(match.groupValues[2]) { it.groupValues[1] }.trim()
            appendLrc(startMs, text)
        }
        return out.toString().trimEnd()
    }

    /** btwoa 镜像歌词：{ lrc:{lyric}, tlyric:{lyric}, klyric:{lyric} } */
    private fun fetchLyricFromMirror(songId: String): String? {
        val request = Request.Builder()
            .url("$BTWOA_API_BASE/lyric?id=$songId")
            .header("User-Agent", "Mozilla/5.0")
            .get()
            .build()
        okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body?.string()?.takeIf { it.isNotBlank() } ?: return null
            val obj = JSONObject(body)
            return buildLyricFromParts(
                lrc = obj.optJSONObject("lrc")?.optString("lyric"),
                tlyric = obj.optJSONObject("tlyric")?.optString("lyric"),
                klyric = obj.optJSONObject("klyric")?.optString("lyric")
            )
        }
    }

    /** 原文 / 翻译 / 逐字三通道合并（空串视为无） */
    private fun buildLyricFromParts(lrc: String?, tlyric: String?, klyric: String?): String? {
        val lrcText = lrc?.takeIf { it.isNotBlank() }
        val tlyricText = tlyric?.takeIf { it.isNotBlank() }
        // 场景1：原文 + 翻译都有 -> 按时间戳合并返回
        if (lrcText != null && tlyricText != null) return mergeLrcWithTranslation(lrcText, tlyricText)
        // 场景2：只有原文
        if (lrcText != null) return lrcText
        // 场景3：只有翻译（兜底）
        if (tlyricText != null) return tlyricText
        // 场景4：klyric 等其他字段作为终极兜底
        return klyric?.takeIf { it.isNotBlank() }
    }

    /**
     * 合并 LRC 与翻译 LRC：网易云 lrc 永远是原文、tlyric 永远是翻译，
     * 一律以原文为主文本、翻译为次文本；按时间戳排序后，原文行之后紧跟相同时间戳的翻译行。
     * LyricsUtils.parseLyrics() 的 pairTranslationLines() 会根据相同时间戳自动配对翻译。
     */
    private fun mergeLrcWithTranslation(lrcText: String, tlyricText: String): String {
        // lrc = 原文（line.line），tlyric = 翻译（line.translation）。
        // 注意：不能按"中文字符多的一方作主文本"——外文歌曲的 tlyric（中文翻译）中文多，
        // 那样会让翻译显示在主位置、原文跑到第二位置（用户要求原文在主、翻译在次）。
        val primarySource = lrcText
        val secondarySource = tlyricText

        val originalLines = primarySource.lineSequence().map { it.trim() }.filter { it.isNotBlank() }.toList()
        val translationLines = secondarySource.lineSequence().map { it.trim() }.filter { it.isNotBlank() }.toList()

        // 提取 [mm:ss.xx] 时间戳 -> 文本内容，过滤掉非歌词行（如 [by:xxx] [ti:xxx] 元数据）
        val timestampLineRegex = Regex("^\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?](.*)")

        data class TimedLine(val timestampMs: Long, val text: String, val rawPrefix: String, var used: Boolean = false)

        fun parseTimedLines(lines: List<String>): List<TimedLine> {
            val result = mutableListOf<TimedLine>()
            for (rawLine in lines) {
                val matchResult = timestampLineRegex.find(rawLine) ?: continue
                val minutes = matchResult.groupValues[1].toLong()
                val seconds = matchResult.groupValues[2].toLong()
                val fracStr = matchResult.groupValues[3].ifBlank { "0" }
                val frac = when (fracStr.length) {
                    1 -> fracStr.toLong() * 100L
                    2 -> fracStr.toLong() * 10L
                    3 -> fracStr.toLong()
                    else -> fracStr.padEnd(3, '0').take(3).toLong()
                }
                val timestampMs = minutes * 60_000L + seconds * 1_000L + frac
                val text = matchResult.groupValues[4].trim()
                if (text.isNotBlank()) {
                    result.add(TimedLine(timestampMs, text, rawLine))
                }
            }
            return result
        }

        val originalTimed = parseTimedLines(originalLines)
        val translationTimed = parseTimedLines(translationLines)

        // 如果原文没有时间戳，但翻译有时间戳（或反之），直接用翻译内容拼接
        if (originalTimed.isEmpty()) {
            return originalLines.joinToString("\n")
        }

        if (translationTimed.isEmpty()) {
            return originalLines.joinToString("\n")
        }

        // 按主文本顺序输出，每行主文本后紧跟相同时间戳的次文本行
        val output = mutableListOf<String>()

        // 先复制所有非歌词元数据行（如 [by:xxx]），从主文本中提取
        val metaLineRegex = Regex("^\\[(by|ti|ar|al|au|re|ve|offset|length):.*]", RegexOption.IGNORE_CASE)
        originalLines.forEach { raw ->
            if (metaLineRegex.matches(raw)) {
                output.add(raw)
            }
        }

        // 生成合并后的歌词行：
        // 1) 首先尝试精确时间戳匹配（translationTimed 中未被使用的）
        // 2) 如果没有精确匹配，使用最近邻匹配（±500ms 容差内距离最小的未使用翻译行）
        // 3) 每次匹配成功后标记该行已使用，避免重复使用
        val tolerance = 500L

        for (orig in originalTimed) {
            // 输出原文行：使用规范化后的时间戳格式，确保 LyricsUtils.LRC_LINE_REGEX 能正确解析
            output.add("[${formatMsToLrcTimestamp(orig.timestampMs)}]${orig.text}")

            // 精确时间戳匹配（优先使用未被使用的行）
            val exactMatch = translationTimed
                .firstOrNull { !it.used && it.timestampMs == orig.timestampMs }
            if (exactMatch != null) {
                exactMatch.used = true
                output.add("[${formatMsToLrcTimestamp(orig.timestampMs)}]${exactMatch.text}")
                continue
            }

            // 最近邻匹配：在 ±500ms 范围内找距离最小的未使用翻译行
            val closestMatch = translationTimed
                .filter { !it.used && Math.abs(it.timestampMs - orig.timestampMs) <= tolerance }
                .minByOrNull { Math.abs(it.timestampMs - orig.timestampMs) }

            if (closestMatch != null) {
                closestMatch.used = true
                output.add("[${formatMsToLrcTimestamp(orig.timestampMs)}]${closestMatch.text}")
            }
        }

        return output.joinToString("\n")
    }

    private fun formatMsToLrcTimestamp(ms: Long): String {
        val totalSeconds = ms / 1000
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        val hundredths = (ms % 1000) / 10
        return String.format("%02d:%02d.%02d", minutes, seconds, hundredths)
    }

    /**
     * 简化版：尝试获取给定歌曲在网易云的歌词（已解析的纯 LRC 字符串）。
     * 仅当能从 song 中解析出数字 id 时有效。
     */
    suspend fun getLyricForSong(song: com.theveloper.pixelplay.data.model.Song): String? {
        val id = resolveNeteaseSongId(song) ?: return null
        return getLyric(id.toString())
    }

    /**
     * 从 song 中解析可能的网易云歌曲 id：
     * 1) song.neteaseId
     * 2) "netease://<id>" 格式 contentUri
     * 3) "cloud://lx/{json}" 里的 id 字段，若是纯数字
     * 4) 字符串 song.id 为纯数字
     */
    private fun resolveNeteaseSongId(
        song: com.theveloper.pixelplay.data.model.Song
    ): Long? {
        song.neteaseId?.let { if (it > 0L) return it }
        val uri = song.contentUriString
        if (uri.startsWith("netease://", ignoreCase = true)) {
            val hostPart = uri.removePrefix("netease://")
                .split('/')
                .firstOrNull()
                ?.toLongOrNull()
            if (hostPart != null && hostPart > 0L) return hostPart
        }
        if (uri.startsWith("cloud://lx/", ignoreCase = true)) {
            try {
                val tail = uri.removePrefix("cloud://lx/")
                val decoded = java.net.URLDecoder.decode(tail, "UTF-8")
                val jsonObj = JSONObject(decoded)
                val rawId = jsonObj.optString("id", "").trim()
                if (rawId.isNotBlank()) {
                    val n = rawId.toLongOrNull()
                    if (n != null && n > 0L) return n
                }
            } catch (_: Throwable) {
                // continue
            }
        }
        val fallback = song.id.toLongOrNull()
        if (fallback != null && fallback > 0L) return fallback
        return null
    }

    private fun parseSearchResponse(body: String, pageSize: Int = 20, offset: Int = 0): LxSearchResult {
        return try {
            val obj = JSONObject(body)
            val result = obj.optJSONObject("result") ?: return LxSearchResult(list = emptyList(), isEnd = true, total = 0)
            val songs = result.optJSONArray("songs") ?: return LxSearchResult(list = emptyList(), isEnd = true, total = 0)
            val total = result.optInt("songCount", songs.length())

            val list = mutableListOf<LxSongInfo>()
            for (i in 0 until songs.length()) {
                val songObj = songs.optJSONObject(i)
                if (songObj != null) {
                    list.add(parseSongInfo(songObj))
                }
            }

            // 已加载数量 >= 总数量，或本次返回为空，即为最后一页
            val isEnd = list.isEmpty() || (offset + list.size) >= total
            LxSearchResult(
                list = list,
                isEnd = isEnd,
                total = total
            )
        } catch (e: Exception) {
            Timber.e(e, "搜索结果解析失败")
            LxSearchResult(list = emptyList(), isEnd = true, total = 0)
        }
    }

    /**
     * 网易云歌手搜索（type=100，本地 SDK 直连官方加密接口）。
     * 返回 JSON 中 result.artists 数组，每项包含 id / name / alias / picUrl。
     * 支持真正的 limit/offset 分页。
     */
    suspend fun searchArtists(keyword: String, page: Int = 1, pageSize: Int = 20): LxArtistSearchResult {
        if (keyword.isBlank()) {
            return LxArtistSearchResult(list = emptyList(), isEnd = true, total = 0)
        }

        return withContext(Dispatchers.IO) {
            try {
                val offset = (page - 1) * pageSize
                val map = NcmApi.search(keyword, type = 100, limit = pageSize, offset = offset).getOrNull()
                if (map != null) {
                    val code = (map["code"] as? Number)?.toInt() ?: 200
                    if (code != 405) {
                        val root = ncmMapToJson(map)
                            ?: return@withContext LxArtistSearchResult(list = emptyList(), isEnd = true, total = 0)
                        return@withContext parseArtistSearchResponse(root.toString(), pageSize, offset)
                    }
                    // code == 405（操作频繁/被风控）→ 走 btwoa 备用 API
                    Timber.w("内置 NCM 歌手搜索返回 405 操作频繁，切换 btwoa 备用 API 搜索: $keyword")
                } else {
                    Timber.w("内置 NCM 歌手搜索失败，切换 btwoa 备用 API 搜索: $keyword")
                }

                // 备用搜索 API：https://ncmapi.btwoa.com/cloudsearch（与官方 cloudsearch 返回格式一致）
                val url = "$BTWOA_API_BASE/cloudsearch?keywords=${URLEncoder.encode(keyword, "UTF-8")}" +
                        "&limit=$pageSize&offset=$offset&type=100"
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
                    .get()
                    .build()

                val response = okHttpClient.newCall(request).execute()
                val body = response.body?.string()
                response.close()
                if (!response.isSuccessful || body.isNullOrBlank()) {
                    Timber.e("btwoa 备用歌手搜索失败: HTTP ${response.code}")
                    return@withContext LxArtistSearchResult(list = emptyList(), isEnd = true, total = 0)
                }
                parseArtistSearchResponse(body, pageSize, offset)
            } catch (e: Exception) {
                Timber.e(e, "歌手搜索API请求异常")
                LxArtistSearchResult(list = emptyList(), isEnd = true, total = 0)
            }
        }
    }

    private fun parseArtistSearchResponse(body: String, pageSize: Int = 20, offset: Int = 0): LxArtistSearchResult {
        return try {
            val obj = JSONObject(body)
            if (obj.optInt("code", -1) != 200) {
                Timber.w("歌手搜索返回非成功 code: ${obj.optInt("code", -1)}")
                return LxArtistSearchResult(list = emptyList(), isEnd = true, total = 0)
            }
            val result = obj.optJSONObject("result")
                ?: return LxArtistSearchResult(list = emptyList(), isEnd = true, total = 0)
            val artists = result.optJSONArray("artists")
                ?: return LxArtistSearchResult(list = emptyList(), isEnd = true, total = 0)
            val total = result.optInt("artistCount", artists.length())

            val list = mutableListOf<LxArtistInfo>()
            for (i in 0 until artists.length()) {
                val artistObj = artists.optJSONObject(i) ?: continue
                val id = artistObj.optLong("id", 0L)
                val name = artistObj.optString("name", "").trim()
                if (id <= 0L || name.isBlank()) continue

                // 别名（alias 数组），如 "周杰伦 / Jay Chou"
                val aliasArr = artistObj.optJSONArray("alias")
                val alias = if (aliasArr != null && aliasArr.length() > 0) {
                    buildString {
                        for (j in 0 until aliasArr.length()) {
                            val a = aliasArr.optString(j, "").trim()
                            if (a.isNotBlank()) {
                                if (isNotEmpty()) append(" / ")
                                append(a)
                            }
                        }
                    }
                } else {
                    ""
                }

                list.add(
                    LxArtistInfo(
                        id = id.toString(),
                        name = name,
                        alias = alias,
                        picUrl = artistObj.optString("picUrl", "").trim().replace("`", "")
                    )
                )
            }

            // 已加载数量 >= 总数量，或本次返回为空，即为最后一页
            val isEnd = list.isEmpty() || (offset + list.size) >= total
            LxArtistSearchResult(list = list, isEnd = isEnd, total = total)
        } catch (e: Exception) {
            Timber.e(e, "歌手搜索结果解析失败")
            LxArtistSearchResult(list = emptyList(), isEnd = true, total = 0)
        }
    }

    /**
     * 网易云歌单搜索（type=1000，本地 SDK 直连官方加密接口）。
     * 返回 JSON 中 result.playlists 数组，每项包含 id / name / coverImgUrl / creator.nickname /
     * trackCount / playCount / description。支持真正的 limit/offset 分页。
     */
    suspend fun searchPlaylists(keyword: String, page: Int = 1, pageSize: Int = 15): LxPlaylistSearchResult {
        if (keyword.isBlank()) {
            return LxPlaylistSearchResult(list = emptyList(), isEnd = true, total = 0)
        }

        return withContext(Dispatchers.IO) {
            try {
                val offset = (page - 1) * pageSize
                val map = NcmApi.search(keyword, type = 1000, limit = pageSize, offset = offset).getOrNull()
                if (map != null) {
                    val code = (map["code"] as? Number)?.toInt() ?: 200
                    if (code != 405) {
                        val root = ncmMapToJson(map)
                            ?: return@withContext LxPlaylistSearchResult(list = emptyList(), isEnd = true, total = 0)
                        return@withContext parsePlaylistSearchResponse(root.toString(), pageSize, offset)
                    }
                    // code == 405（操作频繁/被风控）→ 走 btwoa 备用 API
                    Timber.w("内置 NCM 歌单搜索返回 405 操作频繁，切换 btwoa 备用 API 搜索: $keyword")
                } else {
                    Timber.w("内置 NCM 歌单搜索失败，切换 btwoa 备用 API 搜索: $keyword")
                }

                val url = "$BTWOA_API_BASE/cloudsearch?keywords=${URLEncoder.encode(keyword, "UTF-8")}" +
                        "&limit=$pageSize&offset=$offset&type=1000"
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
                    .get()
                    .build()

                val response = okHttpClient.newCall(request).execute()
                val body = response.body?.string()
                response.close()
                if (!response.isSuccessful || body.isNullOrBlank()) {
                    Timber.e("btwoa 备用歌单搜索失败: HTTP ${response.code}")
                    return@withContext LxPlaylistSearchResult(list = emptyList(), isEnd = true, total = 0)
                }
                parsePlaylistSearchResponse(body, pageSize, offset)
            } catch (e: Exception) {
                Timber.e(e, "歌单搜索API请求异常")
                LxPlaylistSearchResult(list = emptyList(), isEnd = true, total = 0)
            }
        }
    }

    private fun parsePlaylistSearchResponse(
        body: String,
        pageSize: Int = 15,
        offset: Int = 0
    ): LxPlaylistSearchResult {
        return try {
            val obj = JSONObject(body)
            if (obj.optInt("code", -1) != 200) {
                Timber.w("歌单搜索返回非成功 code: ${obj.optInt("code", -1)}")
                return LxPlaylistSearchResult(list = emptyList(), isEnd = true, total = 0)
            }
            val result = obj.optJSONObject("result")
                ?: return LxPlaylistSearchResult(list = emptyList(), isEnd = true, total = 0)
            val playlists = result.optJSONArray("playlists")
                ?: return LxPlaylistSearchResult(list = emptyList(), isEnd = true, total = 0)
            val total = result.optInt("playlistCount", playlists.length())

            val list = mutableListOf<LxPlaylistInfo>()
            for (i in 0 until playlists.length()) {
                val item = playlists.optJSONObject(i) ?: continue
                val id = item.optLong("id", 0L)
                val name = item.optString("name", "").trim()
                if (id <= 0L || name.isBlank()) continue
                list.add(
                    LxPlaylistInfo(
                        id = id.toString(),
                        name = name,
                        cover = item.optString("coverImgUrl", "").trim().replace("`", ""),
                        author = item.optJSONObject("creator")?.optString("nickname", "")?.trim() ?: "",
                        trackCount = item.optInt("trackCount", 0),
                        playCount = item.optLong("playCount", 0L),
                        description = item.optString("description", "").trim().replace("`", ""),
                        source = "wy"
                    )
                )
            }

            val isEnd = list.isEmpty() || (offset + list.size) >= total
            LxPlaylistSearchResult(list = list, isEnd = isEnd, total = total)
        } catch (e: Exception) {
            Timber.e(e, "歌单搜索结果解析失败")
            LxPlaylistSearchResult(list = emptyList(), isEnd = true, total = 0)
        }
    }

    /**
     * 在线歌单详情：拉取歌单内的歌曲列表（供「保存到本地」使用）。
     * 目前实现网易云（wy）：内置 SDK 的 weapi /api/v6/playlist/detail，
     * 失败回退 btwoa 镜像（与官方 cloudsearch 同源，返回结构一致）。
     * 其他内置源（tx/kg/mg/kw）歌单详情接口差异较大，暂不实现，返回空结果。
     */
    suspend fun getPlaylistSongs(playlistId: String, source: String = "wy"): LxSearchResult {
        if (playlistId.isBlank()) return LxSearchResult(list = emptyList(), isEnd = true, total = 0)
        val src = source.ifBlank { "wy" }
        if (src != "wy" && src != "all") return LxSearchResult(list = emptyList(), isEnd = true, total = 0)

        return withContext(Dispatchers.IO) {
            try {
                val map = NcmApi.playlistDetail(playlistId).getOrNull()
                val root = map?.let { ncmMapToJson(it) }
                if (root != null) {
                    val parsed = parsePlaylistSongsResponse(root)
                    if (parsed.list.isNotEmpty()) return@withContext parsed
                }
                Timber.w("内置 NCM 歌单详情无结果，切换 btwoa 备用 API: $playlistId")

                val url = "$BTWOA_API_BASE/playlist/detail?id=$playlistId"
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
                    .get()
                    .build()
                val response = okHttpClient.newCall(request).execute()
                val body = response.body?.string()
                response.close()
                if (!response.isSuccessful || body.isNullOrBlank()) {
                    Timber.e("btwoa 备用歌单详情失败: HTTP ${response.code}")
                    return@withContext LxSearchResult(list = emptyList(), isEnd = true, total = 0)
                }
                parsePlaylistSongsResponse(JSONObject(body))
            } catch (e: Exception) {
                Timber.e(e, "歌单详情API请求异常")
                LxSearchResult(list = emptyList(), isEnd = true, total = 0)
            }
        }
    }

    /**
     * 解析歌单详情响应（/api/v6/playlist/detail）。
     * 歌曲数组字段在不同响应中不一致，依次尝试：
     * playlist.tracks → _songs_detail.songs（SDK 附加的完整歌曲详情）→ 顶层 songs。
     */
    private fun parsePlaylistSongsResponse(root: JSONObject): LxSearchResult {
        return try {
            if (root.optInt("code", -1) != 200) {
                Timber.w("歌单详情返回非成功 code: ${root.optInt("code", -1)}")
                return LxSearchResult(list = emptyList(), isEnd = true, total = 0)
            }
            val playlist = root.optJSONObject("playlist")
            var tracks = playlist?.optJSONArray("tracks")
            if (tracks == null || tracks.length() == 0) {
                tracks = root.optJSONObject("_songs_detail")?.optJSONArray("songs")
            }
            if (tracks == null || tracks.length() == 0) {
                tracks = root.optJSONArray("songs")
            }
            if (tracks == null || tracks.length() == 0) {
                return LxSearchResult(list = emptyList(), isEnd = true, total = 0)
            }

            val list = mutableListOf<LxSongInfo>()
            for (i in 0 until tracks.length()) {
                val item = tracks.optJSONObject(i) ?: continue
                val info = parseSongInfo(item)
                if (info.id.isBlank() || info.name.isBlank()) continue
                list.add(info.copy(source = "wy"))
            }
            LxSearchResult(isEnd = true, list = list, total = list.size)
        } catch (e: Exception) {
            Timber.e(e, "歌单详情解析失败")
            LxSearchResult(list = emptyList(), isEnd = true, total = 0)
        }
    }

    private fun parseSongInfo(obj: JSONObject): LxSongInfo {
        val id = obj.optString("id", "")
        val name = obj.optString("name", AppLocaleManager.getString(R.string.ui_unknown_song))

        // 兼容多种响应结构：ar/al (官方/NCM SDK), artists/album (CloudSearch/BTWOA)
        val artists = obj.optJSONArray("ar") ?: obj.optJSONArray("artists")
        val singer = if (artists != null) {
            buildString {
                for (i in 0 until artists.length()) {
                    val artistObj = artists.optJSONObject(i)
                    if (artistObj != null) {
                        if (isNotEmpty()) append("、")
                        append(artistObj.optString("name", ""))
                    }
                }
            }.ifBlank { AppLocaleManager.getString(R.string.ui_unknown_artist) }
        } else {
            AppLocaleManager.getString(R.string.ui_unknown_artist)
        }
        // 多个歌手时按顺序收集歌手 ID
        val artistIds = if (artists != null) {
            buildString {
                for (i in 0 until artists.length()) {
                    val artistObj = artists.optJSONObject(i)
                    if (artistObj != null) {
                        val aid = artistObj.optLong("id", 0L)
                        if (aid > 0L) {
                            if (isNotEmpty()) append(",")
                            append(aid)
                        }
                    }
                }
            }
        } else {
            ""
        }

        val album = obj.optJSONObject("al") ?: obj.optJSONObject("album")
        val albumName = album?.optString("name", "") ?: ""
        
        // ⚡ 兼容 picUrl / pic 字段，并确保使用 https
        val pic = (album?.optString("picUrl") ?: album?.optString("pic"))
            ?.trim()?.replace("`", "")?.replace("http://", "https://") ?: ""

        val duration = obj.optLong("dt", 0L).takeIf { it > 0L }
            ?: obj.optLong("duration", 0L)

        return LxSongInfo(
            id = id,
            songmid = id,
            hash = id,
            name = name,
            singer = singer,
            artistIds = artistIds,
            albumName = albumName,
            duration = duration,
            pic = pic
        )
    }

    /** 从 NcmApi（Map 结构）解析单条评论（含楼中楼 beReplied 与 subReplyCount） */
    private fun parseCommentFromMap(obj: Map<*, *>): NeteaseComment {
        val m = obj as? Map<String, Any?> ?: return NeteaseComment()
        val userMap = m.ncmObj("user")
        val user = NeteaseCommentUser(
            userId = userMap.ncmLong("userId", 0L),
            nickname = userMap.ncmString("nickname"),
            avatarUrl = userMap.ncmString("avatarUrl")
        )

        // 楼中楼："@"的主评论信息列表
        val beReplied = m.ncmList("beReplied").mapNotNull { item ->
            if (item !is Map<*, *>) return@mapNotNull null
            val br = item as? Map<String, Any?> ?: return@mapNotNull null
            val brUser = br.ncmObj("user")
            NeteaseCommentBeReplied(
                userId = brUser.ncmLong("userId", 0L),
                nickname = brUser.ncmString("nickname"),
                content = br.ncmString("content"),
                beRepliedCommentId = br.ncmLong("beRepliedCommentId", 0L)
            )
        }
        // 主评论下回复总数：官方接口字段是 rcount，兼容 ciCount / replyCount（第三方代理）
        // ⚡ 此前漏读 rcount 导致官方接口返回的评论 subReplyCount 恒为 0，
        //    有回复的评论不显示「查看回复」入口
        val subReplyCount = m.ncmInt("rcount", 0)
            .coerceAtLeast(m.ncmInt("ciCount", 0))
            .coerceAtLeast(m.ncmInt("replyCount", 0))

        return NeteaseComment(
            commentId = m.ncmLong("commentId", 0L),
            content = m.ncmString("content"),
            time = m.ncmLong("time", 0L),
            timeStr = m.ncmString("timeStr"),
            likedCount = m.ncmInt("likedCount", 0),
            liked = m.ncmBool("liked", false),
            user = user,
            beReplied = beReplied,
            subReplyCount = subReplyCount
        )
    }

    /** young1024 兜底：获取歌曲评论列表。 */
    private suspend fun fetchYoung1024SongComments(
        songId: String,
        limit: Int,
        offset: Int,
        before: Long?
    ): NeteaseCommentResult = withContext(Dispatchers.IO) {
        try {
            val url = buildString {
                append(YOUNG1024_API_BASE)
                append("comment/music?id=$songId&limit=$limit&offset=$offset")
                before?.let { append("&before=$it") }
            }
            Timber.d("young1024 评论兜底请求: $url")
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                .get()
                .build()

            val response = okHttpClient.newCall(request).execute()
            if (!response.isSuccessful) {
                Timber.w("young1024 评论兜底请求失败: ${response.code}")
                return@withContext NeteaseCommentResult()
            }
            val body = response.body?.string() ?: return@withContext NeteaseCommentResult()
            val root = JSONObject(body)
            if (root.optInt("code", -1) != 200) {
                Timber.w("young1024 评论兜底返回非 200: ${root.optInt("code")}")
                return@withContext NeteaseCommentResult()
            }

            val hotComments = mutableListOf<NeteaseComment>()
            root.optJSONArray("hotComments")?.let { arr ->
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { hotComments.add(parseYoung1024Comment(it)) }
                }
            }
            val comments = mutableListOf<NeteaseComment>()
            root.optJSONArray("comments")?.let { arr ->
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { comments.add(parseYoung1024Comment(it)) }
                }
            }
            val hasMore = root.optBoolean("more", comments.isNotEmpty())
            val cursor = if (comments.isNotEmpty()) comments.last().time else root.optLong("time", 0L)

            Timber.d("young1024 评论兜底成功: ${comments.size} 条, 热评 ${hotComments.size} 条")
            NeteaseCommentResult(
                comments = comments,
                hotComments = hotComments,
                hasMore = hasMore,
                totalCount = root.optInt("total", 0),
                cursor = cursor
            )
        } catch (e: Exception) {
            Timber.e(e, "young1024 评论兜底异常")
            NeteaseCommentResult()
        }
    }

    /** young1024 兜底：新版评论接口（/comment/new?type=0&id=x&pageNo=x&pageSize=x&sortType=1） */
    private suspend fun fetchYoung1024NewComments(
        songId: String,
        limit: Int,
        offset: Int,
        before: Long?
    ): NeteaseCommentResult = withContext(Dispatchers.IO) {
        try {
            val pageNo = offset / limit + 1
            val url = buildString {
                append(YOUNG1024_API_BASE)
                append("comment/new?type=0&id=$songId&pageNo=$pageNo&pageSize=$limit&sortType=1")
                if (offset % limit != 0) append("&offset=$offset")
                before?.let { append("&cursor=$it") }
            }
            Timber.d("young1024 新版评论兜底请求: $url")
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                .get()
                .build()

            val response = okHttpClient.newCall(request).execute()
            if (!response.isSuccessful) {
                Timber.w("young1024 新版评论兜底请求失败: ${response.code}")
                return@withContext NeteaseCommentResult()
            }
            val body = response.body?.string() ?: return@withContext NeteaseCommentResult()
            val root = JSONObject(body)
            if (root.optInt("code", -1) != 200) {
                Timber.w("young1024 新版评论兜底返回非 200: ${root.optInt("code")}")
                return@withContext NeteaseCommentResult()
            }
            // 新版结构：{code, data: {comments:[...], totalCount, hasMore, cursor}}
            val data = root.optJSONObject("data") ?: return@withContext NeteaseCommentResult()
            val comments = mutableListOf<NeteaseComment>()
            data.optJSONArray("comments")?.let { arr ->
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { comments.add(parseYoung1024Comment(it)) }
                }
            }
            val hasMore = data.optBoolean("hasMore", comments.isNotEmpty())
            val cursor = if (comments.isNotEmpty()) comments.last().time else data.optLong("cursor", 0L)

            Timber.d("young1024 新版评论兜底成功: ${comments.size} 条")
            NeteaseCommentResult(
                comments = comments,
                hotComments = emptyList(),
                hasMore = hasMore,
                totalCount = data.optInt("totalCount", 0),
                cursor = cursor
            )
        } catch (e: Exception) {
            Timber.e(e, "young1024 新版评论兜底异常")
            NeteaseCommentResult()
        }
    }

    /** young1024 兜底：热门评论接口（/comment/hot?type=0&id=x&limit=x&offset=x） */
    private suspend fun fetchYoung1024HotComments(
        songId: String,
        limit: Int,
        offset: Int,
        before: Long?
    ): NeteaseCommentResult = withContext(Dispatchers.IO) {
        try {
            val url = buildString {
                append(YOUNG1024_API_BASE)
                append("comment/hot?type=0&id=$songId&limit=$limit&offset=$offset")
                before?.let { append("&before=$it") }
            }
            Timber.d("young1024 热门评论兜底请求: $url")
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                .get()
                .build()

            val response = okHttpClient.newCall(request).execute()
            if (!response.isSuccessful) {
                Timber.w("young1024 热门评论兜底请求失败: ${response.code}")
                return@withContext NeteaseCommentResult()
            }
            val body = response.body?.string() ?: return@withContext NeteaseCommentResult()
            val root = JSONObject(body)
            if (root.optInt("code", -1) != 200) {
                Timber.w("young1024 热门评论兜底返回非 200: ${root.optInt("code")}")
                return@withContext NeteaseCommentResult()
            }
            val hotComments = mutableListOf<NeteaseComment>()
            root.optJSONArray("hotComments")?.let { arr ->
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { hotComments.add(parseYoung1024Comment(it)) }
                }
            }
            val hasMore = root.optBoolean("more", hotComments.isNotEmpty())
            val cursor = if (hotComments.isNotEmpty()) hotComments.last().time else root.optLong("cursor", 0L)

            Timber.d("young1024 热门评论兜底成功: ${hotComments.size} 条")
            NeteaseCommentResult(
                comments = emptyList(),
                hotComments = hotComments,
                hasMore = hasMore,
                totalCount = root.optInt("totalCount", 0),
                cursor = cursor
            )
        } catch (e: Exception) {
            Timber.e(e, "young1024 热门评论兜底异常")
            NeteaseCommentResult()
        }
    }

    /** 从 young1024 返回的 JSONObject 解析单条评论。 */
    private fun parseYoung1024Comment(obj: JSONObject): NeteaseComment {
        val userObj = obj.optJSONObject("user") ?: JSONObject()
        val user = NeteaseCommentUser(
            userId = userObj.optLong("userId", 0L),
            nickname = userObj.optString("nickname", ""),
            avatarUrl = userObj.optString("avatarUrl", "")
        )
        val beReplied = mutableListOf<NeteaseCommentBeReplied>()
        obj.optJSONArray("beReplied")?.let { arr ->
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val brUser = item.optJSONObject("user") ?: JSONObject()
                beReplied.add(
                    NeteaseCommentBeReplied(
                        userId = brUser.optLong("userId", 0L),
                        nickname = brUser.optString("nickname", ""),
                        content = item.optString("content", ""),
                        beRepliedCommentId = item.optLong("beRepliedCommentId", 0L)
                    )
                )
            }
        }
        val subReplyCount = obj.optInt("rcount", 0)
            .coerceAtLeast(obj.optInt("replyCount", 0))
            .coerceAtLeast(obj.optInt("ciCount", 0))
        return NeteaseComment(
            commentId = obj.optLong("commentId", 0L),
            content = obj.optString("content", ""),
            time = obj.optLong("time", 0L),
            timeStr = obj.optString("timeStr", ""),
            likedCount = obj.optInt("likedCount", 0),
            liked = obj.optBoolean("liked", false),
            user = user,
            beReplied = beReplied,
            subReplyCount = subReplyCount
        )
    }
}

/** 网易云歌曲详情信息（/api/v3/song/detail），用于补全不返回歌手/专辑字段的接口数据。 */
data class NeteaseSongDetailInfo(
    val id: Long,
    val title: String,
    val artists: List<String>,
    val artistIds: List<Long>,
    val albumName: String,
    val albumPic: String,
    val duration: Long
)
