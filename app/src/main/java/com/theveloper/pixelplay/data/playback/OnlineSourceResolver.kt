package com.theveloper.pixelplay.data.playback

import android.net.Uri
import com.theveloper.pixelplay.data.cloudsearch.BuiltInSourceSearchApi
import com.theveloper.pixelplay.data.lx.LxJsEngine
import com.theveloper.pixelplay.data.lx.LxSongInfo
import com.theveloper.pixelplay.data.lx.LxSourceInfo
import com.theveloper.pixelplay.data.lx.toLxMusicInfoMap
import com.theveloper.pixelplay.data.preferences.MusicQualityCatalog
import com.theveloper.pixelplay.presentation.viewmodel.ConnectivityStateHolder
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 统一在线音源解析核心（对齐 lx-music-mobile 的 core/music/{online,utils}.ts）。
 *
 * ⚡ 口径（2026-12-19 起）：**播放直链只由用户导入的落雪 JS 音源脚本提供**
 * （`lxJsEngine.getPlayUrl` → 脚本 `musicUrl` 动作），与落雪 Music 完全一致。
 * 不再调用任何「内置官方/免签接口」取链 —— 那些匿名端点（kg 旧 web、kw mobi、
 * wy 官方、tx vkey 等）正是试听广告、解析慢、不稳定的根源。
 *
 * 平台官方检索接口（[BuiltInSourceSearchApi.search]）仍保留，用于「搜索」与「换源候选搜索」，
 * 但与「取链」彻底分离（与落雪一致：musicSearch 走平台接口，getMusicUrl 只走用户脚本）。
 *
 * 取链流程（对齐落雪 handleGetOnlineMusicUrl + handleGetOnlineOtherSourceMusicUrl）：
 *   1. 首选源：歌曲自身 source（或调用方指定）→ 落雪 JS 源；
 *      - URL 持久化缓存命中直接返回（forceRefresh 时跳过）；
 *      - 音质按 3 档链（目标档 → 降级档 → 128k 兜底）逐档取链；
 *   2. 失败 → 换源：用歌名+歌手+专辑+时长在其它源并行搜索（含已装 JS 源与平台检索），
 *      按落雪 findMusic 规则挑出同一首歌的候选，再走同一套 JS 取链；
 *   3. 全失败 → 如实失败（区分无脚本 / 限流 / 网络 / 超时），不再静默兜底到试听链。
 */
@Singleton
class OnlineSourceResolver @Inject constructor(
    private val lxJsEngine: LxJsEngine,
    private val builtInSourceSearchApi: BuiltInSourceSearchApi,
    private val playbackUrlCache: PlaybackUrlCache,
    private val statusHolder: PlaybackSourceStatusHolder,
    private val connectivityStateHolder: ConnectivityStateHolder,
) {
    companion object {
        private const val TAG = "OnlineSourceResolver"

        /** 整条取链的全局预算：超过即失败，交给播放器兜底/下一首。 */
        const val RESOLVE_BUDGET_MS = 15_000L

        /** 落雪常见的音源标识。 */
        val KNOWN_SOURCES = setOf("wy", "tx", "kg", "kw", "mg", "qsvip")

        /** 换源候选搜索时，平台检索参与的音源（只用于搜索元数据，不用于取链）。 */
        private val SEARCH_PLATFORM_SOURCES = listOf("wy", "tx", "kg", "kw", "mg")
    }

    data class Request(
        val song: LxSongInfo,
        val jsSongInfo: Map<String, Any?>,
        val quality: String,
        /** 手动指定音源；非空时优先只试这个源，失败再回退其它源。 */
        val preferredSource: String? = null,
        /** 手动“重新解析/换源”时绕过持久化缓存。 */
        val forceRefresh: Boolean = false,
        val cacheKey: String = song.id.ifBlank { "${song.name}|${song.singer}" },
        val enableRetry: Boolean = true,
    )

    sealed class Outcome {
        data class Success(
            val url: String,
            val source: String,
            val quality: String,
            val fromCache: Boolean,
            val switched: Boolean,
        ) : Outcome()

        data class Failure(
            val kind: FailureKind,
            val message: String,
        ) : Outcome()
    }

    enum class FailureKind {
        OFFLINE,
        /** 没有导入任何落雪音源脚本，或没有支持该平台的脚本 */
        NO_SOURCE,
        /** 所有落雪音源脚本都取链失败（含脚本未返回 / 返回不可用） */
        NO_URL,
        RATE_LIMITED,
        NETWORK,
    }

    suspend fun resolve(request: Request): Outcome {
        if (!connectivityStateHolder.isOnline.value) {
            statusHolder.failed(request.song.name, "当前网络不可用")
            return Outcome.Failure(FailureKind.OFFLINE, "当前网络不可用")
        }

        // ⚡ 取链只依赖落雪 JS 音源：等待引擎就绪（冷启动时脚本还在加载）
        val lxReady = runCatching { lxJsEngine.awaitReady(8_000) }.getOrDefault(false)
        val pluginSources = runCatching { lxJsEngine.getSources() }.getOrDefault(emptyMap())
        if (!lxReady || pluginSources.isEmpty()) {
            val msg = "未导入落雪音源脚本，无法解析在线播放链接"
            statusHolder.failed(request.song.name, msg)
            return Outcome.Failure(FailureKind.NO_SOURCE, msg)
        }

        val sourceOrder = buildSourceOrder(request, pluginSources)
        if (sourceOrder.isEmpty()) {
            val msg = "没有支持该平台的落雪音源脚本"
            statusHolder.failed(request.song.name, msg)
            return Outcome.Failure(FailureKind.NO_SOURCE, msg)
        }

        statusHolder.resolving(request.song.name, request.preferredSource ?: request.song.source)
        // 整条解析链（源 × 音质 3 档 + 换源搜索）统一 15s 预算
        val outcome = withTimeoutOrNull(RESOLVE_BUDGET_MS) {
            resolveOnce(request, sourceOrder, pluginSources)
        } ?: Outcome.Failure(FailureKind.NETWORK, "音源解析超时（${RESOLVE_BUDGET_MS / 1000}s）")

        if (outcome is Outcome.Success) {
            statusHolder.switched(
                songTitle = request.song.name,
                from = request.preferredSource ?: request.song.source.takeIf { it.isNotBlank() },
                to = outcome.source,
            )
            return outcome
        }
        statusHolder.failed(request.song.name, (outcome as Outcome.Failure).message)
        return outcome
    }

    private suspend fun resolveOnce(
        request: Request,
        sourceOrder: List<String>,
        pluginSources: Map<String, LxSourceInfo>,
    ): Outcome {
        // ① 首选源（歌曲自身 source / 调用方指定，或按脚本注册的顺序尝试）
        for (source in sourceOrder) {
            if (source !in pluginSources) continue
            val result = resolveFromJsSource(
                request = request,
                song = request.song,
                jsSongInfo = request.jsSongInfo,
                source = source,
                pluginSources = pluginSources,
            )
            if (result != null) {
                return Outcome.Success(
                    url = result.url,
                    source = source,
                    quality = result.quality,
                    fromCache = result.fromCache,
                    switched = false,
                )
            }
        }

        // ② 换源：用元信息在其它源并行搜索同一首歌，再用该源自己的 JS 脚本取链
        val exclude = request.preferredSource?.takeIf { it.isNotBlank() } ?: request.song.source
        val extraSources = pluginSources.keys.filter { it != exclude && it !in sourceOrder }
        val candidates = runCatching {
            builtInSourceSearchApi.findOtherSourceCandidates(
                name = request.song.name,
                singer = request.song.singer,
                albumName = request.song.albumName,
                durationMs = request.song.duration,
                excludeSource = exclude,
                extraSources = extraSources,
                extraSearch = { source, keyword, limit ->
                    lxJsEngine.search(keyword, source, page = 1, pagesize = limit).list
                },
            )
        }.getOrElse {
            Timber.w(it, "$TAG: findOtherSourceCandidates failed")
            emptyList()
        }

        for (candidate in candidates) {
            val candidateSource = candidate.source
            // 候选必须由已注册的落雪脚本支持（否则取不了链）
            if (candidateSource !in pluginSources) continue
            val jsSongInfo = candidate.toJsMusicInfoMap(candidateSource)
            val result = resolveFromJsSource(
                request = request,
                song = candidate,
                jsSongInfo = jsSongInfo,
                source = candidateSource,
                pluginSources = pluginSources,
            )
            if (result != null) {
                // 换源命中：缓存 key 沿用请求 key，但记录命中的源/音质
                return Outcome.Success(
                    url = result.url,
                    source = candidateSource,
                    quality = result.quality,
                    fromCache = result.fromCache,
                    switched = true,
                )
            }
        }

        if (lxJsEngine.wasRateLimitedRecently()) {
            return Outcome.Failure(FailureKind.RATE_LIMITED, "音源接口限流（429/503）")
        }
        if (lxJsEngine.wasCallTimeoutRecently() || lxJsEngine.wasNetworkErrorRecently()) {
            return Outcome.Failure(FailureKind.NETWORK, "音源脚本请求超时或网络错误")
        }
        return Outcome.Failure(FailureKind.NO_URL, "落雪音源未能返回可用链接")
    }

    private data class ResolvedUrl(
        val url: String,
        val quality: String,
        val fromCache: Boolean,
    )

    /**
     * 单源取链：缓存 → 3 档音质链 → JS 脚本 `musicUrl`。
     *
     * 缓存：`forceRefresh=true` 时跳过并清掉旧条目（手动换源/错误恢复场景）。
     */
    private suspend fun resolveFromJsSource(
        request: Request,
        song: LxSongInfo,
        jsSongInfo: Map<String, Any?>,
        source: String,
        pluginSources: Map<String, LxSourceInfo>,
    ): ResolvedUrl? {
        val chain = qualityChain(request.quality, source, pluginSources)
        for (quality in chain) {
            if (!request.forceRefresh) {
                playbackUrlCache.get(request.cacheKey, source, quality)?.let { url ->
                    if (StreamUrlValidator.isUsable(source, url)) {
                        Timber.d("$TAG: cache hit ${song.name} source=$source quality=$quality")
                        return ResolvedUrl(url, quality, fromCache = true)
                    } else {
                        playbackUrlCache.invalidateSource(request.cacheKey, source)
                    }
                }
            }
            val url = runCatching {
                lxJsEngine.getPlayUrl(source, jsSongInfo, quality)
            }.getOrNull()
            if (!url.isNullOrBlank() && StreamUrlValidator.isUsable(source, url)) {
                playbackUrlCache.put(request.cacheKey, source, quality, url)
                Timber.d("$TAG: js resolved ${song.name} source=$source quality=$quality")
                return ResolvedUrl(url, quality, fromCache = false)
            }
        }
        return null
    }

    private fun buildSourceOrder(
        request: Request,
        pluginSources: Map<String, LxSourceInfo>,
    ): List<String> {
        val registered = pluginSources.keys.filter { it in KNOWN_SOURCES }
        val preferred = request.preferredSource?.takeIf { it.isNotBlank() }
        val own = request.song.source.takeIf { it.isNotBlank() }
        val head = preferred ?: own
        val order = (listOfNotNull(head) + registered).distinct()
        // 指定的源即使没有对应脚本也保留在首位：让上层明确报「没有支持该平台的脚本」
        return order.filter { it == head || it in registered }
    }

    /** 音质 3 档链（目标档 → 降级档 → 128k 兜底），按脚本声明的 qualitys 裁剪。 */
    private fun qualityChain(
        target: String,
        source: String,
        pluginSources: Map<String, LxSourceInfo>,
    ): List<String> {
        val available = pluginSources[source]?.qualitys.orEmpty()
        val chain = (MusicQualityCatalog.resolveChain(target, available) + listOf("320k", "128k"))
            .distinct()
        return if (chain.size <= 3) chain else (chain.take(2) + "128k").distinct()
    }

    /** 把换源候选转成 JS 脚本约定的小写字段 map（含换源后的 source）。 */
    private fun LxSongInfo.toJsMusicInfoMap(source: String): Map<String, Any?> =
        toLxMusicInfoMap() + ("source" to source)
}

/** 在线直链可用性校验：只接受 http(s)，并过滤加密容器/跨平台占位流。 */
object StreamUrlValidator {
    private val ENCRYPTED_EXTENSIONS = listOf(
        ".mflac", ".mflac0", ".mflac2", ".mgg", ".mgg0", ".mgg1", ".mggl", ".mmp4"
    )

    fun isUsable(source: String, url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val trimmed = url.trim()
        if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) return false

        val path = trimmed.substringBefore('?').substringBefore('#').lowercase()
        if (ENCRYPTED_EXTENSIONS.any { path.endsWith(it) }) return false

        if (source != "kw") {
            val host = runCatching { Uri.parse(trimmed).host }.getOrNull()?.lowercase().orEmpty()
            if (host == "kuwo.cn" || host.endsWith(".kuwo.cn") ||
                host == "kuwo.com" || host.endsWith(".kuwo.com")
            ) {
                return false
            }
        }
        return true
    }
}
