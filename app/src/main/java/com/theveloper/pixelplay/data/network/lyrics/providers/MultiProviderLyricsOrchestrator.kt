package com.theveloper.pixelplay.data.network.lyrics.providers

import android.util.Log
import com.theveloper.pixelplay.data.ai.ondevice.DiagLog
import com.theveloper.pixelplay.data.preferences.ApiProviderPreferences
import com.theveloper.pixelplay.data.preferences.ApiProviderSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 多来源歌词编排。
 *
 * - `AUTO_FASTEST`：所有启用来源并发搜索，先到可用结果者胜出；
 *   先到的是纯文本时给「支持同步的来源」一个很短的宽限窗口。
 * - `PRIORITY_ORDER`：严格按用户配置的顺序逐个尝试，同步优先、纯文本兜底。
 */
@Singleton
class MultiProviderLyricsOrchestrator @Inject constructor(
    private val apiProviderPreferences: ApiProviderPreferences,
) {

    companion object {
        private const val TAG = "LyricsOrchestrator"
        const val DEFAULT_PROVIDER_TIMEOUT_MS = 4_500L
        const val DEFAULT_SYNCED_GRACE_WINDOW_MS = 1_200L

        /** 已拿到行级同步结果后，再给「能给出逐字」的来源留的宽限（拿到就换成逐字版） */
        const val WORD_SYNC_GRACE_WINDOW_MS = 1_300L
    }

    private val ewmaLatencyMs = ConcurrentHashMap<LyricsProviderId, Long>()

    fun lastKnownLatencyMs(providerId: LyricsProviderId): Long? = ewmaLatencyMs[providerId]

    suspend fun fetchBestMatch(
        query: LyricsQuery,
        providers: List<LyricsProvider>,
    ): LyricsProviderCandidate? {
        val prefs = apiProviderPreferences.current()
        val preferredIds = preferredLyricsProvidersFor(query.song)
        val ordered = orderProviders(providers, prefs, preferredIds)
        if (ordered.isEmpty()) return null
        val preferredSet = preferredIds.toSet()
        val preferredProviders = ordered.filter { it.id in preferredSet }
        val fallbackProviders = ordered.filter { it.id !in preferredSet }
        // 平台首选来源优先：命中即返回（不因关键词源更快而抢走错词）；失败后再进入原有策略回退。
        if (preferredProviders.isNotEmpty()) {
            val platformHit = fetchByPriority(query, preferredProviders, preferSynced = false)
            if (platformHit != null) return platformHit
        }
        if (fallbackProviders.isEmpty()) return null
        return when (prefs.searchStrategy) {
            LyricsSearchStrategy.AUTO_FASTEST -> fetchFastest(query, fallbackProviders, prefs.preferSyncedLyrics)
            LyricsSearchStrategy.PRIORITY_ORDER -> fetchByPriority(query, fallbackProviders, prefs.preferSyncedLyrics)
        }
    }

    /** 收集所有启用来源的候选，按用户选择模式排序（手动选词列表）。 */
    suspend fun searchCandidates(
        query: LyricsQuery,
        providers: List<LyricsProvider>,
    ): List<ScoredLyricsCandidate> {
        val prefs = apiProviderPreferences.current()
        val ordered = orderProviders(providers, prefs, preferredLyricsProvidersFor(query.song))
        if (ordered.isEmpty()) return emptyList()

        val raw = collectAllCandidates(query, ordered)
        if (raw.isEmpty()) return emptyList()

        val providerOrder = ordered.map { it.id }
        return LyricsMatchScorer.rankCandidates(
            query = query,
            candidates = raw,
            mode = LyricsMatchMode.CANDIDATE,
            providerOrder = providerOrder,
        ).distinctBy { (candidate, _) ->
            "${candidate.providerId.name}|${LyricsMatchScorer.normalizeForMatch(candidate.title)}|${candidate.hasSyncedContent}"
        }
    }

    /** 手动按歌名/歌手搜索：不做评分，只按逐字 → 同步 → 来源顺序排序。 */
    suspend fun searchByQuery(
        query: LyricsQuery,
        providers: List<LyricsProvider>,
    ): List<LyricsProviderCandidate> {
        val prefs = apiProviderPreferences.current()
        val ordered = orderProviders(providers, prefs, preferredLyricsProvidersFor(query.song))
        if (ordered.isEmpty()) return emptyList()

        val raw = collectAllCandidates(query, ordered)
        if (raw.isEmpty()) return emptyList()

        val orderMap = ordered.map { it.id }.withIndex().associate { it.value to it.index }
        return raw
            .sortedWith(
                compareByDescending<LyricsProviderCandidate> { it.hasWordSync }
                    .thenByDescending { it.hasSyncedContent }
                    .thenBy { orderMap[it.providerId] ?: Int.MAX_VALUE }
            )
            .distinctBy { "${it.providerId.name}|${LyricsMatchScorer.normalizeForMatch(it.title)}|${it.rawLyrics.take(80)}" }
    }

    private fun orderProviders(
        providers: List<LyricsProvider>,
        prefs: ApiProviderSnapshot,
        preferredIds: List<LyricsProviderId> = emptyList(),
    ): List<LyricsProvider> {
        val byId = providers.associateBy { it.id }
        val enabled = prefs.enabledLyricsProviders
        val orderedIds = prefs.lyricsProviderOrder
        val ordered = orderedIds.filter { it in enabled }.mapNotNull { byId[it] }
        // 顺序里没有登记的实现（例如新增但未写进偏好）补到末尾，避免静默丢失。
        val base = ordered + providers.filter { it.id !in orderedIds && it.id in enabled }
        if (preferredIds.isEmpty()) return base
        val preferred = preferredIds.filter { it in enabled }.mapNotNull { byId[it] }
        val preferredSet = preferred.map { it.id }.toSet()
        return preferred + base.filter { it.id !in preferredSet }
    }

    private suspend fun fetchByPriority(
        query: LyricsQuery,
        orderedProviders: List<LyricsProvider>,
        preferSynced: Boolean,
    ): LyricsProviderCandidate? {
        var plainFallback: LyricsProviderCandidate? = null
        var plainFallbackScore = Int.MIN_VALUE
        val orderList = orderedProviders.map { it.id }

        for (provider in orderedProviders) {
            val startedAt = System.currentTimeMillis()
            val candidates = runSafely(provider, query)
            recordLatency(provider.id, System.currentTimeMillis() - startedAt)
            if (candidates.isEmpty()) continue

            val best = LyricsMatchScorer.rankCandidates(
                query = query,
                candidates = candidates,
                mode = LyricsMatchMode.AUTOMATIC,
                providerOrder = orderList,
            ).firstOrNull() ?: continue

            if (best.candidate.hasSyncedContent || !preferSynced) {
                return best.candidate
            }
            if (best.score > plainFallbackScore) {
                plainFallback = best.candidate
                plainFallbackScore = best.score
            }
        }
        return plainFallback
    }

    private suspend fun fetchFastest(
        query: LyricsQuery,
        orderedProviders: List<LyricsProvider>,
        preferSynced: Boolean,
    ): LyricsProviderCandidate? = supervisorScope {
        val orderList = orderedProviders.map { it.id }
        val channel = Channel<Pair<LyricsProviderId, LyricsProviderCandidate?>>(capacity = orderedProviders.size)

        val jobs = orderedProviders.map { provider ->
            launch {
                val startedAt = System.currentTimeMillis()
                val candidates = runSafely(provider, query)
                recordLatency(provider.id, System.currentTimeMillis() - startedAt)
                val best = if (candidates.isEmpty()) {
                    null
                } else {
                    LyricsMatchScorer.rankCandidates(
                        query = query,
                        candidates = candidates,
                        mode = LyricsMatchMode.AUTOMATIC,
                        providerOrder = orderList,
                    ).firstOrNull()?.candidate
                }
                channel.trySend(provider.id to best)
            }
        }

        try {
            var remaining = orderedProviders.size
            val pendingSyncedCapable = orderedProviders
                .filter { it.id.supportsSynced }
                .map { it.id }
                .toMutableSet()
            // 还能给出「逐字」结果的来源（还没回来的）。先到的同步行级结果先压住，
            // 给它们一个短宽限窗口，拿到逐字就立刻用逐字（否则永远是行级、没有划过效果）。
            val pendingWordCapable = orderedProviders
                .filter { it.id.supportsWordSync }
                .map { it.id }
                .toMutableSet()
            var bestPlain: LyricsProviderCandidate? = null
            var bestPlainScore = Int.MIN_VALUE
            var bestSyncedNoWords: LyricsProviderCandidate? = null
            var bestSyncedNoWordsScore = Int.MIN_VALUE
            var graceDeadlineMs: Long? = null

            fun finish(candidate: LyricsProviderCandidate?): LyricsProviderCandidate? {
                DiagLog.log(
                    "Lyric",
                    "winner=${candidate?.providerId?.name} synced=${candidate?.hasSyncedContent} words=${candidate?.hasWordSync}"
                )
                return candidate
            }

            while (remaining > 0) {
                val receiveTimeout = graceDeadlineMs?.let { (it - System.currentTimeMillis()).coerceAtLeast(1L) }
                val message = if (receiveTimeout != null) {
                    withTimeoutOrNull(receiveTimeout) { channel.receive() }
                } else {
                    channel.receive()
                }

                if (message == null) {
                    // 宽限窗口结束：接受已到的最好结果（优先带同步的，其次纯文本）
                    return@supervisorScope finish(bestSyncedNoWords ?: bestPlain)
                }

                val (providerId, result) = message
                remaining--
                pendingSyncedCapable.remove(providerId)
                pendingWordCapable.remove(providerId)

                if (result != null) {
                    // 逐字结果：不再等，直接用
                    if (result.hasSyncedContent && result.hasWordSync) {
                        return@supervisorScope finish(result)
                    }
                    if (!preferSynced) {
                        return@supervisorScope finish(result)
                    }
                    if (result.hasSyncedContent) {
                        // 行级同步结果：若还有可能给出逐字的来源没回来，先等一个短宽限
                        val score = LyricsMatchScorer.scoreCandidate(
                            query = query,
                            candidate = result,
                            mode = LyricsMatchMode.AUTOMATIC,
                        ) ?: Int.MIN_VALUE
                        if (bestSyncedNoWords == null || score > bestSyncedNoWordsScore) {
                            bestSyncedNoWords = result
                            bestSyncedNoWordsScore = score
                        }
                        if (pendingWordCapable.isEmpty()) {
                            return@supervisorScope finish(bestSyncedNoWords)
                        }
                        if (graceDeadlineMs == null) {
                            graceDeadlineMs = System.currentTimeMillis() + WORD_SYNC_GRACE_WINDOW_MS
                        }
                        continue
                    }
                    // 纯文本结果：沿用原来的「给同步来源宽限」逻辑
                    if (pendingSyncedCapable.isEmpty()) {
                        return@supervisorScope finish(bestSyncedNoWords ?: result)
                    }
                    val score = LyricsMatchScorer.scoreCandidate(
                        query = query,
                        candidate = result,
                        mode = LyricsMatchMode.AUTOMATIC,
                    ) ?: Int.MIN_VALUE
                    if (bestPlain == null || score > bestPlainScore) {
                        bestPlain = result
                        bestPlainScore = score
                    }
                    if (graceDeadlineMs == null) {
                        graceDeadlineMs = System.currentTimeMillis() + DEFAULT_SYNCED_GRACE_WINDOW_MS
                    }
                } else if (bestSyncedNoWords != null && pendingWordCapable.isEmpty()) {
                    return@supervisorScope finish(bestSyncedNoWords)
                } else if (bestPlain != null && pendingSyncedCapable.isEmpty()) {
                    return@supervisorScope finish(bestSyncedNoWords ?: bestPlain)
                }
            }

            finish(bestSyncedNoWords ?: bestPlain)
        } finally {
            jobs.forEach { it.cancel() }
            channel.close()
        }
    }

    private suspend fun collectAllCandidates(
        query: LyricsQuery,
        providers: List<LyricsProvider>,
    ): List<LyricsProviderCandidate> = coroutineScope {
        val channel = Channel<List<LyricsProviderCandidate>>(capacity = providers.size)
        providers.forEach { provider ->
            launch {
                val startedAt = System.currentTimeMillis()
                val found = runSafely(provider, query)
                recordLatency(provider.id, System.currentTimeMillis() - startedAt)
                channel.trySend(found)
            }
        }
        val results = mutableListOf<LyricsProviderCandidate>()
        repeat(providers.size) {
            results += channel.receive()
        }
        channel.close()
        results
    }

    private suspend fun runSafely(
        provider: LyricsProvider,
        query: LyricsQuery,
    ): List<LyricsProviderCandidate> {
        return try {
            withTimeoutOrNull(provider.timeoutMs) { provider.search(query) }.orEmpty()
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.d(TAG, "Lyrics provider ${provider.id.name} failed: ${t.message}")
            emptyList()
        }
    }

    private fun recordLatency(providerId: LyricsProviderId, elapsedMs: Long) {
        val previous = ewmaLatencyMs[providerId]
        ewmaLatencyMs[providerId] = if (previous == null) {
            elapsedMs
        } else {
            (previous * 7 + elapsedMs * 3) / 10
        }
    }
}
