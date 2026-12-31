package com.theveloper.pixelplay.data.soulseek

/**
 * Soulseek 流式播放的纯决策逻辑（无 Android / 网络依赖，便于单元测试）。
 */
object SoulseekStreamPolicy {

    /**
     * 经本地 http 代理流式播放时 Media3 能直接解析的容器。
     * dsf/dff/ape/wv/wma/aiff 只有本地文件路径（[com.theveloper.pixelplay.utils.WavConversionDataSource]
     * 或 USB DoP）能解，走 http 必然失败，搜索结果里直接不收。
     */
    val STREAMABLE_EXTENSIONS: Set<String> = setOf("mp3", "m4a", "aac", "flac", "ogg", "opus", "wav")

    /** 扩展名 → 代理响应的 Content-Type。 */
    fun mimeTypeFor(extension: String): String? = when (extension.lowercase()) {
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "aac" -> "audio/aac"
        "flac" -> "audio/flac"
        "ogg" -> "audio/ogg"
        "opus" -> "audio/opus"
        "wav" -> "audio/wav"
        else -> null
    }

    /** 失败/已取消的会话不可复用，必须重建（否则重试要等空闲回收才能动）。 */
    fun isSessionReusable(state: SoulseekStreamState, cancelled: Boolean): Boolean =
        !cancelled && state.status != SoulseekStreamStatus.FAILED

    /**
     * 起播缓冲垫：至少 256KB，码率已知时再覆盖约 3 秒音频，且不超过文件本身。
     * 交给播放器前多攒这一点，避免刚出声就因 peer 慢而 rebuffer。
     */
    fun startCushionBytes(sizeBytes: Long, bitrateKbps: Int): Long {
        val byBitrate = if (bitrateKbps > 0) bitrateKbps.toLong() * 1000L / 8L * CUSHION_SECONDS else 0L
        val target = maxOf(MIN_CUSHION_BYTES, byBitrate)
        return if (sizeBytes > 0) minOf(target, sizeBytes) else target
    }

    /** 同一文件的其它来源：同名 + 同大小，排除自己；没有则返回空。 */
    fun alternateCandidates(
        all: List<SoulseekSearchResult>,
        target: SoulseekSearchResult,
        limit: Int = MAX_ALTERNATES,
    ): List<SoulseekSearchResult> = all.asSequence()
        .filter { it.id != target.id && isSameFile(it, target) }
        .sortedWith(AVAILABILITY_ORDER)
        .take(limit)
        .toList()

    /** 点击播放的实际尝试顺序：用户点的那个优先，其后是同文件的备选 peer。 */
    fun playCandidates(
        all: List<SoulseekSearchResult>,
        target: SoulseekSearchResult,
        alternates: Int = MAX_ALTERNATES,
    ): List<SoulseekSearchResult> = listOf(target) + alternateCandidates(all, target, alternates)

    fun isSameFile(a: SoulseekSearchResult, b: SoulseekSearchResult): Boolean =
        a.sizeBytes == b.sizeBytes && a.displayName == b.displayName

    /** 与搜索页「可用性」排序一致：有空槽位 > 队列短 > 上传快。 */
    val AVAILABILITY_ORDER: Comparator<SoulseekSearchResult> =
        compareByDescending<SoulseekSearchResult> { it.hasFreeSlot }
            .thenBy { it.queueLength }
            .thenByDescending { it.uploadSpeedBytesPerSec }

    const val MAX_ALTERNATES = 2
    private const val MIN_CUSHION_BYTES = 256L * 1024L
    private const val CUSHION_SECONDS = 3L
}
