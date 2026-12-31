package com.theveloper.pixelplay.data.github

import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.utils.AppLocaleManager
import java.io.BufferedReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.zip.GZIPInputStream
import java.util.zip.InflaterInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber

/**
 * 蓝奏云直链解析 API
 *
 * 解析链路对齐 `website-next/shared/lanzou-resolver.mjs`（网页端一直在用、目前有效的版本）：
 * - **列目录**：分享页（手机 UA）→ 解 acw 反爬挑战 → `/filemoreajax.php` 分页拉全量文件清单
 *   （`zt == 2` 或本页不足 50 条视为最后一页）；
 * - **单文件直链**：两条流程依次尝试，失败回退另一条：
 *   1. 桌面流程：文件页（桌面 UA）→ `/fn` iframe → 取 `wp_sign` / `ajaxdata` / `domain1|2` /
 *      `down_1|3` 后缀 → `POST action=downprocess`（`websign=2`、`kd`、`ves=1`）→
 *      `{dom}/file/{url}{suffix}`（首访会弹 acw 挑战页，交给浏览器完成）；
 *   2. 移动流程：文件页（手机 UA）→ `/tp/{id}?webtp` → `hyggid` 令牌 → dmpdmp 落地页里的 `#ding` 直链。
 * - 每个文件每条流程都用独立会话（cookie 不跨文件复用），acw_sc__v2 cookie v3 算法保持不变。
 */
class LanzouCloudApi {

    private companion object {
        // 蓝奏云反爬 KEY（硬编码在 JS 中）
        private const val ACW_KEY = "3000176000856006061501533003690027800375"

        // 数组重排序表（v3，40 个 1-based 十六进制位置）
        private val ACW_ORDER = intArrayOf(
            0xf, 0x23, 0x1d, 0x18, 0x21, 0x10, 0x1, 0x26, 0xa, 0x9,
            0x13, 0x1f, 0x28, 0x1b, 0x16, 0x17, 0x19, 0xd, 0x6, 0xb,
            0x27, 0x12, 0x14, 0x8, 0xe, 0x15, 0x20, 0x1a, 0x2, 0x1e,
            0x7, 0x4, 0x11, 0x5, 0x3, 0x1c, 0x22, 0x25, 0xc, 0x24
        )

        // UA：桌面流程用桌面 UA，列目录与移动流程用手机 UA
        private const val USER_AGENT_DESKTOP =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/150.0.0.0 Safari/537.36"
        private const val USER_AGENT_MOBILE =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/150.0.0.0 Mobile Safari/537.36"

        // 请求超时
        private const val CONNECT_TIMEOUT = 15000
        private const val READ_TIMEOUT = 20000

        /** 列表接口单页上限：本页不足这个数就是最后一页 */
        private const val LIST_PAGE_FULL = 50
    }

    data class LanzouFileInfo(
        val fileName: String,
        val fileSize: String,
        val downloadUrl: String,
        val versionName: String? = null,  // 从文件名解析的版本号
        val cookie: String = "",  // 解析会话的 Cookie（下载直链时必需，否则命中人机验证页）
        val referer: String = ""  // 下载直链所需的 Referer
    )

    /**
     * 从文件名解析版本号
     * 支持格式：PixelPlay-{versionName}-{versionCode}-{date}-{变体后缀}.apk
     * 变体后缀是任意组合（release / liteRelease-arm64 / fullRelease-universal 等），
     * 因此只锚定 `版本-编号-日期-` 的前三段结构，不再假设后缀形式。
     */
    fun parseVersionFromFileName(fileName: String): String? {
        val apkName = fileName.removeSuffix(".apk")
        val regex = Regex("""PixelPlay-([0-9][\w.]*?)-\d+-\d+-""")
        val match = regex.find(apkName)
        return match?.groupValues?.get(1)
    }

    /**
     * 解析蓝奏云 acw_sc__v2 JS 挑战页（提取 arg1 并计算 cookie 值）。
     * 非挑战页返回 null。
     */
    fun solveAcwChallenge(html: String): String? {
        val arg1 = Regex("""var\s+arg1\s*=\s*'([^']+)'""").find(html)?.groupValues?.get(1)
            ?: return null
        return generateAcwCookieV3(arg1)
    }

    /**
     * 解析蓝奏云分享链接，获取所有文件的下载信息
     *
     * @param shareUrl 分享链接（如 https://wwbvc.lanzouv.com/b011m9azlg）
     * @param password 提取密码（可选）
     * @return 文件信息列表
     */
    suspend fun resolveShare(
        shareUrl: String,
        password: String? = null
    ): Result<List<LanzouFileInfo>> {
        return withContext(Dispatchers.IO) {
            try {
                val base = originOf(shareUrl)
                val entries = listFolder(shareUrl, base, password)
                Timber.d("Lanzou: found ${entries.size} files")

                val files = mutableListOf<LanzouFileInfo>()
                for (entry in entries) {
                    if (entry.isFolder) continue
                    var resolved: ResolvedFile? = null
                    var lastError: Exception? = null
                    // 桌面流程为主（手机版文件页会对非会员 APK 弹限制），失败回退移动流程；两轮重试
                    for (attempt in 0 until 2) {
                        try {
                            resolved = resolveDesktop(base, shareUrl, entry.id)
                        } catch (e: Exception) {
                            lastError = e
                        }
                        if (resolved != null) break
                        try {
                            resolved = resolveMobile(base, shareUrl, entry.id)
                        } catch (e: Exception) {
                            lastError = e
                        }
                        if (resolved != null) break
                        if (attempt == 0) delay(1500)
                    }
                    if (resolved == null) {
                        Timber.w(lastError, "Lanzou: failed to resolve file: ${entry.name}")
                        continue
                    }
                    files.add(
                        LanzouFileInfo(
                            fileName = entry.name,
                            fileSize = entry.size,
                            downloadUrl = resolved.url,
                            versionName = parseVersionFromFileName(entry.name),
                            cookie = resolved.cookie,
                            referer = resolved.referer
                        )
                    )
                }
                Result.success(files)
            } catch (e: Exception) {
                Timber.e(e, "Lanzou: failed to resolve share")
                Result.failure(e)
            }
        }
    }

    /**
     * 获取指定版本的 APK 下载链接
     *
     * @param shareUrl 分享链接
     * @param password 提取密码
     * @param targetVersion 目标版本号（如 "1.2.3"）
     * @param preferredArch 首选架构（"arm64" 或 "arm32"）
     * @return 下载链接
     */
    suspend fun getDownloadUrl(
        shareUrl: String,
        password: String? = null,
        targetVersion: String? = null,
        preferredArch: String = "arm64"
    ): Result<String> {
        val result = resolveShare(shareUrl, password)
        return result.map { files ->
            if (files.isEmpty()) {
                throw Exception(AppLocaleManager.getString(R.string.ui_no_files_found_on_lanzou_cloud))
            }

            // 如果指定了版本号，优先匹配版本号一致的文件
            val targetFiles = if (targetVersion != null) {
                val matched = files.filter { it.versionName == targetVersion }
                if (matched.isNotEmpty()) {
                    matched
                } else {
                    Timber.w("蓝奏云中未找到版本号 $targetVersion 的文件，返回所有文件")
                    files
                }
            } else {
                files
            }

            // 根据架构选择：优先 arm64，其次 arm32，最后任意
            val archKeyword = when (preferredArch) {
                "arm64" -> listOf("arm64", "armv8", "64位")
                "arm32" -> listOf("arm32", "armv7", "32位")
                else -> emptyList()
            }

            val archMatched = archKeyword.firstNotNullOfOrNull { keyword ->
                targetFiles.firstOrNull { it.fileName.contains(keyword, ignoreCase = true) }
            }

            archMatched?.downloadUrl
                ?: targetFiles.firstOrNull()?.downloadUrl
                ?: throw Exception(AppLocaleManager.getString(R.string.ui_no_usable_download_link_found))
        }
    }

    // === 列目录 ===

    private data class IndexParams(
        val lx: Int,
        val up: Int,
        val ls: Int,
        val rep: String,
        val t: String,
        val k: String,
        val fid: Int,
        val uid: String,
        val puid: String,
        val pageListUrl: String?
    )

    /**
     * 拉取分享目录的全部文件（分页）。
     * 首页被限流 / 挂反爬挑战时：挑战解 cookie 后立即重试（最多 3 次），参数缺失时延迟重试（最多 3 轮）。
     */
    private suspend fun listFolder(shareUrl: String, base: String, password: String?): List<FileEntry> {
        val session = LanzouSession()
        var params: IndexParams
        var challenges = 0
        var attempt = 0
        while (true) {
            val html = session.get(shareUrl, referer = shareUrl, ua = USER_AGENT_MOBILE)
            val arg1 = Regex("""var\s+arg1\s*=\s*'([^']+)'""").find(html)?.groupValues?.get(1)
            if (arg1 != null) {
                if (++challenges > 3) throw Exception("Lanzou: index challenge not passed")
                session.setCookie("acw_sc__v2", generateAcwCookieV3(arg1))
                session.setCookie("path", "/")
                continue
            }
            try {
                params = extractIndexParams(html)
                break
            } catch (e: Exception) {
                if (attempt >= 2) throw e
                attempt++
                delay(1200L * attempt)
            }
        }

        val targets = listOfNotNull(
            "$base/filemoreajax.php?file=${params.fid}",
            params.pageListUrl,
            "https://apifile2.woozooo.com/ajaxfolder.php?file=${params.fid}"
        ).distinct()

        val all = mutableListOf<FileEntry>()
        var pg = 1
        while (true) {
            val form = linkedMapOf<String, String>().apply {
                put("lx", params.lx.toString())
                put("fid", params.fid.toString())
                put("uid", params.uid)
                put("puid", params.puid)
                put("pg", pg.toString())
                put("rep", params.rep)
                put("t", params.t)
                put("k", params.k)
                put("up", params.up.toString())
                put("ls", params.ls.toString())
                if (!password.isNullOrEmpty()) put("pwd", password)
            }
            val listObj = postListWithRetry(session, targets, form, shareUrl)
            when (val zt = listObj.optInt("zt", -1)) {
                1 -> {
                    val text = listObj.optJSONArray("text") ?: JSONArray()
                    for (i in 0 until text.length()) {
                        val item = text.optJSONObject(i) ?: continue
                        all.add(
                            FileEntry(
                                id = item.optString("id"),
                                name = item.optString("name_all"),
                                size = item.optString("size"),
                                isFolder = item.optInt("t", 0) == 1
                            )
                        )
                    }
                    if (text.length() < LIST_PAGE_FULL) break
                    pg++
                }
                // zt == 2：没有更多页
                2 -> break
                3 -> throw Exception(AppLocaleManager.getString(R.string.ui_could_not_get_file_list, "密码不正确"))
                else -> throw Exception(
                    AppLocaleManager.getString(R.string.ui_could_not_get_file_list, listObj.optString("info"))
                )
            }
        }
        Timber.d("Lanzou: listed ${all.size} entries over $pg page(s)")
        return all
    }

    /** 逐个列表端点尝试，端点异常 / 非 JSON 时重试 3 次；拿不到 zt==1 的结构时抛最后的结果 */
    private suspend fun postListWithRetry(
        session: LanzouSession,
        targets: List<String>,
        form: Map<String, String>,
        shareUrl: String
    ): JSONObject {
        var lastText = ""
        for (target in targets) {
            var attempt = 0
            while (attempt < 3) {
                try {
                    val raw = session.post(target, form, referer = shareUrl, ua = USER_AGENT_MOBILE)
                    lastText = raw
                    val parsed = JSONObject(raw)
                    if (parsed.has("zt")) return parsed
                } catch (e: Exception) {
                    Timber.w(e, "Lanzou: list endpoint $target failed (attempt ${attempt + 1})")
                }
                attempt++
                if (attempt < 3) delay(1200L * attempt)
            }
        }
        throw Exception(AppLocaleManager.getString(R.string.ui_could_not_get_file_list, lastText))
    }

    private fun extractIndexParams(html: String): IndexParams {
        fun first(pattern: Regex): String =
            pattern.find(html)?.groupValues?.get(1)
                ?: throw Exception(AppLocaleManager.getString(R.string.ui_could_not_extract_sharing_page_parameter, pattern.toString()))

        val lx = first(Regex("""'lx':(\d+),""")).toInt()
        val up = first(Regex("""'up':(\d+),""")).toInt()
        val ls = first(Regex("""'ls':(\d+),""")).toInt()
        // rep 可能为带引号字符串，去掉引号
        val rep = first(Regex("""'rep':([^,]+),""")).trim('\'', '"', ' ')
        // t 是变量名，真正的值形如 `xxx='12345'`
        val tVar = first(Regex("""'t'\s*:\s*(\w+)"""))
        val t = first(Regex("""$tVar\s*=\s*'(\d+)'"""))
        // k 可能是变量名或直接 hex；没有时兜底 _h59t8
        val k = try {
            val kVar = first(Regex("""'k'\s*:\s*(\w+)"""))
            first(Regex("""$kVar\s*=\s*'([a-f0-9]+)'"""))
        } catch (e: Exception) {
            try {
                first(Regex("""var\s+_h59t8\s*=\s*'([a-f0-9]+)'""", RegexOption.IGNORE_CASE))
            } catch (e2: Exception) {
                Timber.w(e2, "Lanzou: cannot find k in index page")
                ""
            }
        }
        val fid = first(Regex("""'fid':(\d+),""")).toInt()
        val uid = first(Regex("""'uid':'([^']+)',"""))
        val puid = first(Regex("""'puid':'([^']+)',"""))
        val pageListUrl = Regex("""url\s*:\s*'((?:https?:)?//[^']*ajaxfolder[^']*)'""")
            .find(html)?.groupValues?.get(1)?.let { if (it.startsWith("//")) "https:$it" else it }

        return IndexParams(lx, up, ls, rep, t, k, fid, uid, puid, pageListUrl)
    }

    // === 单文件直链解析 ===

    private data class ResolvedFile(val url: String, val referer: String, val cookie: String)

    /**
     * 桌面流程：文件页(桌面 UA) → /fn iframe → 取签名与域名 → ajax downprocess → `{dom}/file/{url}{suffix}`。
     * 返回的直链首访会弹 acw 挑战页，由浏览器完成。
     */
    private fun resolveDesktop(base: String, shareUrl: String, fileId: String): ResolvedFile? {
        val session = LanzouSession()
        val filePage = "$base/$fileId"

        var html = session.get(filePage, referer = shareUrl, ua = USER_AGENT_DESKTOP)
        val arg1 = Regex("""var\s+arg1\s*=\s*'([^']+)'""").find(html)?.groupValues?.get(1)
        if (arg1 != null) {
            session.setCookie("acw_sc__v2", generateAcwCookieV3(arg1))
            html = session.get(filePage, referer = filePage, ua = USER_AGENT_DESKTOP)
        }

        // 1. 下载入口 iframe（兼容旧版 src="/fn..."）
        val ifr = Regex("""<iframe[^>]+src="([^"]+)"[^>]*>""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.get(1)
            ?: Regex("""src="(/fn[^"]+)"""").find(html)?.groupValues?.get(1)
        if (ifr == null) {
            Timber.w("Lanzou(desktop): no download entry in file page $fileId")
            return null
        }
        val fnUrl = if (ifr.startsWith("http")) ifr else base + ifr

        // 2. /fn 页取签名
        val fn = session.get(fnUrl, referer = filePage, ua = USER_AGENT_DESKTOP)
        val wpSign = Regex("""wp_sign\s*=\s*'([^']*)'""").find(fn)?.groupValues?.get(1)
            ?: run {
                Timber.w("Lanzou(desktop): no wp_sign on fn page $fileId")
                return null
            }
        val ajaxdata = Regex("""ajaxdata\s*=\s*'([^']*)'""").find(fn)?.groupValues?.get(1) ?: ""
        val kdns = Regex("""kdns\s*=\s*(\d+)""").find(fn)?.groupValues?.get(1) ?: "1"
        val suffix = Regex("""down_1\s*=\s*'([^']*)'""").find(fn)?.groupValues?.get(1)
            ?: Regex("""down_3\s*=\s*'([^']*)'""").find(fn)?.groupValues?.get(1)
            ?: ""
        val domains = Regex("""domain[12]\s*=\s*'([^']*)'""").findAll(fn).map { it.groupValues[1] }.toList()
        if (domains.isEmpty()) {
            Timber.w("Lanzou(desktop): no ajax domain on fn page $fileId")
            return null
        }

        // 3. ajax downprocess
        val form = linkedMapOf(
            "action" to "downprocess",
            "websignkey" to ajaxdata,
            "signs" to ajaxdata,
            "sign" to wpSign,
            "websign" to "2",
            "kd" to kdns,
            "ves" to "1"
        )
        for (domain in domains) {
            if (domain.isBlank()) continue
            val obj = runCatching {
                JSONObject(session.post(domain, form, referer = fnUrl, ua = USER_AGENT_DESKTOP))
            }.getOrNull() ?: continue
            val urlPart = obj.optString("url")
            val dom = obj.optString("dom")
            if (obj.optString("zt") == "1" && dom.isNotBlank() && urlPart.isNotBlank()) {
                return ResolvedFile(
                    url = "${dom.trimEnd('/')}/file/$urlPart$suffix",
                    referer = fnUrl,
                    cookie = session.cookiesString()
                )
            }
            Timber.w("Lanzou(desktop): downprocess rejected on $domain for $fileId: $obj")
        }
        return null
    }

    /**
     * 移动流程：文件页(手机 UA) → `/tp/{id}?webtp` → hyggid 令牌 → dmpdmp 落地页里内嵌的真直链。
     * 作为桌面流程失败时的回退。
     */
    private fun resolveMobile(base: String, shareUrl: String, fileId: String): ResolvedFile? {
        val session = LanzouSession()
        val filePage = "$base/$fileId"

        var html = session.get(filePage, referer = shareUrl, ua = USER_AGENT_MOBILE)
        val arg1 = Regex("""var\s+arg1\s*=\s*'([^']+)'""").find(html)?.groupValues?.get(1)
        if (arg1 != null) {
            session.setCookie("acw_sc__v2", generateAcwCookieV3(arg1))
            html = session.get(filePage, referer = filePage, ua = USER_AGENT_MOBILE)
        }

        val tp = Regex("""link\.href\s*=\s*'([^']+)'""").find(html)?.groupValues?.get(1)
        if (tp == null) {
            Timber.w("Lanzou(mobile): file page has no download entry ($fileId)")
            return null
        }
        val tpAbs = if (tp.startsWith("http")) tp else base + tp

        val tpHtml = session.get(tpAbs, referer = filePage, ua = USER_AGENT_MOBILE)
        val hyggid = Regex("""var\s+hyggid\s*=\s*'([^']+)'""").find(tpHtml)?.groupValues?.get(1)
        if (hyggid == null) {
            Timber.w("Lanzou(mobile): no hyggid token for $fileId")
            return null
        }
        val landing = Regex("""var\s+vkjxld\s*=\s*'([^']+)'""")
            .findAll(tpHtml).map { it.groupValues[1] }.lastOrNull()
            ?: (originOf(tpAbs) + "/file/")
        val landingUrl = landing + hyggid

        val landingHtml = session.get(landingUrl, referer = tpAbs, ua = USER_AGENT_MOBILE)
        val direct = Regex("""id="ding"[^>]*href="([^"]+)"""").find(landingHtml)?.groupValues?.get(1)
            ?: Regex("""href="([^"]+\.apk[^"]*)"""", RegexOption.IGNORE_CASE).find(landingHtml)?.groupValues?.get(1)
            ?: Regex("""window\.location\.href\s*=\s*"([^"]+)"""", RegexOption.IGNORE_CASE).find(landingHtml)?.groupValues?.get(1)
        if (direct == null) {
            Timber.w("Lanzou(mobile): no direct link in landing page for $fileId")
            return null
        }
        val abs = if (direct.startsWith("http")) direct else URL(URL(landingUrl), direct).toString()
        return ResolvedFile(url = abs, referer = tpAbs, cookie = session.cookiesString())
    }

    private fun originOf(url: String): String {
        val parsed = URL(url)
        val port = if (parsed.port > 0) ":${parsed.port}" else ""
        return "${parsed.protocol}://${parsed.host}$port"
    }

    // === acw_sc__v2 cookie v3 算法 ===

    /**
     * 由下载页 `arg1`（40 位十六进制）生成 acw_sc__v2 cookie 值。
     * 对齐 LanzouAPI v2.0.3：按 order 表（1-based）重排 arg1，
     * 每 2 个十六进制字符与 KEY 对应 2 字符做 XOR，得到 20 字节 hex。
     */
    private fun generateAcwCookieV3(arg1: String): String {
        if (arg1.length < 40) {
            Timber.w("Lanzou: arg1 too short (${arg1.length})")
        }
        val sb = StringBuilder(40)
        for (pos in ACW_ORDER) {
            if (pos - 1 < arg1.length) sb.append(arg1[pos - 1])
        }
        val reordered = sb.toString()
        val result = StringBuilder(40)
        for (i in 0 until 40 step 2) {
            if (i + 1 >= reordered.length) break
            val a = reordered.substring(i, i + 2).toIntOrNull(16) ?: 0
            val b = ACW_KEY.substring(i, i + 2).toIntOrNull(16) ?: 0
            result.append((a xor b).toString(16).padStart(2, '0'))
        }
        return result.toString()
    }

    // === 简易 Cookie 会话 ===

    private class LanzouSession {
        val cookies = mutableMapOf<String, String>()
        var lastHost: String? = null

        fun setCookie(name: String, value: String) {
            cookies[name] = value
        }

        /** 导出会话 Cookie 字符串（供直链下载使用） */
        fun cookiesString(): String =
            cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }

        fun get(url: String, referer: String? = null, ua: String = USER_AGENT_DESKTOP): String =
            request("GET", url, null, referer, ua)

        fun post(
            url: String,
            form: Map<String, String>,
            referer: String? = null,
            ua: String = USER_AGENT_DESKTOP
        ): String {
            val body = form.entries.joinToString("&") { (key, value) ->
                "${encode(key)}=${encode(value)}"
            }
            return request("POST", url, body, referer, ua)
        }

        private fun captureCookies(conn: HttpURLConnection) {
            conn.headerFields?.forEach { (key, values) ->
                if (key != null && key.equals("Set-Cookie", ignoreCase = true)) {
                    values.forEach { raw ->
                        val kv = raw.substringBefore(';').trim()
                        val idx = kv.indexOf('=')
                        if (idx > 0) {
                            cookies[kv.substring(0, idx).trim()] = kv.substring(idx + 1).trim()
                        }
                    }
                }
            }
        }

        private fun encode(s: String): String =
            URLEncoder.encode(s, StandardCharsets.UTF_8.name())

        private fun request(
            method: String,
            url: String,
            body: String?,
            referer: String?,
            ua: String
        ): String {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = CONNECT_TIMEOUT
                readTimeout = READ_TIMEOUT
                instanceFollowRedirects = true
                addRequestProperty("User-Agent", ua)
                addRequestProperty(
                    "Accept",
                    "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8,application/signed-exchange;v=b3;q=0.7"
                )
                addRequestProperty("Accept-Language", "zh-CN,zh-HK;q=0.9,zh;q=0.8,en;q=0.7")
                // 蓝奏云 CDN 对下载页、/fn 页强制返回 gzip，显式声明后按 Content-Encoding 解压
                addRequestProperty("Accept-Encoding", "gzip, deflate")
                if (referer != null) addRequestProperty("Referer", referer)
                if (method == "POST") {
                    doOutput = true
                    addRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                    addRequestProperty("X-Requested-With", "XMLHttpRequest")
                }
                if (cookies.isNotEmpty()) {
                    addRequestProperty(
                        "Cookie",
                        cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }
                    )
                }
            }

            try {
                if (method == "POST" && body != null) {
                    conn.outputStream.use { it.write(body.toByteArray(StandardCharsets.UTF_8)) }
                }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream

                captureCookies(conn)
                lastHost = conn.url.host

                val encoding = conn.getHeaderField("Content-Encoding")?.lowercase() ?: ""
                val reader: BufferedReader = when {
                    encoding.contains("gzip") -> GZIPInputStream(stream).bufferedReader(StandardCharsets.UTF_8)
                    encoding.contains("deflate") -> InflaterInputStream(stream).bufferedReader(StandardCharsets.UTF_8)
                    else -> stream.bufferedReader(StandardCharsets.UTF_8)
                }
                return reader.use { it.readText() }
            } finally {
                conn.disconnect()
            }
        }
    }

    private data class FileEntry(
        val id: String,
        val name: String,
        val size: String,
        val isFolder: Boolean = false
    )
}
