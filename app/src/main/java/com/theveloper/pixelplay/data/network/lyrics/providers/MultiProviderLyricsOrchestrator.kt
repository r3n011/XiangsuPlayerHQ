package com.theveloper.pixelplay.data.network.lyrics.providers

import android.util.Log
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
    }

    private val ewmaLatencyMs = ConcurrentHashMap<LyricsProviderId, Long>()

    fun lastKnownLatencyMs(providerId: LyricsProviderId): Long? = ewmaLatencyMs[providerId]

    suspend fun fetchBestMatch(
        query: LyricsQuery,
        providers: List<LyricsProvider>,
    ): LyricsProviderCandidate? {
        val prefs = apiProviderPreferences.current()
        val ordered = orderProviders(providers, prefs)
        if (ordered.isEmpty()) return null
        return when (prefs.searchStrategy) {
            LyricsSearchStrategy.AUTO_FASTEST -> fetchFastest(query, ordered, prefs.preferSyncedLyrics)
            LyricsSearchStrategy.PRIORITY_ORDER -> fetchByPriority(query, ordered, prefs.preferSyncedLyrics)
        }
    }

    /** 收集所有启用来源的候选，按用户选择模式排序（手动选词列表）。 */
    suspend fun searchCandidates(
        query: LyricsQuery,
        providers: List<LyricsProvider>,
    ): List<ScoredLyricsCandidate> {
        val prefs = apiProviderPreferences.current()
        val ordered = orderProviders(providers, prefs)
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
        val ordered = orderProviders(providers, prefs)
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
    ): List<LyricsProvider> {
        val byId = providers.associateBy { it.id }
        val enabled = prefs.enabledLyricsProviders
        val orderedIds = prefs.lyricsProviderOrder
        val ordered = orderedIds.filter { it in enabled }.mapNotNull { byId[it] }
        // 顺序里没有登记的实现（例如新增但未写进偏好）补到末尾，避免静默丢失。
        return ordered + providers.filter { it.id !in orderedIds && it.id in enabled }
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
            var bestPlain: LyricsProviderCandidate? = null
            var bestPlainScore = Int.MIN_VALUE
            var graceDeadlineMs: Long? = null

            while (remaining > 0) {
                val receiveTimeout = graceDeadlineMs?.let { (it - System.currentTimeMillis()).coerceAtLeast(1L) }
                val message = if (receiveTimeout != null) {
                    withTimeoutOrNull(receiveTimeout) { channel.receive() }
                } else {
                    channel.receive()
                }

                if (message == null) {
                    // 宽限窗口结束：接受先到的纯文本结果。
                    return@supervisorScope bestPlain
                }

                val (providerId, result) = message
                remaining--
                pendingSyncedCapable.remove(providerId)

                if (result != null) {
                    if (result.hasSyncedContent || !preferSynced || pendingSyncedCapable.isEmpty()) {
                        return@supervisorScope result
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
                } else if (bestPlain != null && pendingSyncedCapable.isEmpty()) {
                    return@supervisorScope bestPlain
                }
            }

            bestPlain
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
