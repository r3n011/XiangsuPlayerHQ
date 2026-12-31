package com.theveloper.pixelplay.data.ai.ondevice.separation

import android.content.Context
import com.theveloper.pixelplay.data.ai.ondevice.DiagLog
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** 给 Application（还没进入界面）拿 [SeparationJobStore] 用 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface StemMixEntryPoint {
    fun separationJobStore(): SeparationJobStore
}

/**
 * 播放器「混音播放」的进程级注册表。
 *
 * 某首歌有已完成的分离结果时，播放队列会把它指向 `stimmix://{jobId}`（或在数据源解析阶段
 * 把原 URI 重映射过去）；[StemMixDataSource] 按当前混音音量实时把人声 + 伴奏两路 WAV 混成
 * 一条流交给播放器 —— 混音面板的滑杆直接作用在播放器正在播的声音上。
 *
 * 音量来源：拖动过程中的实时值（[setLiveVolumes]）优先，其次任务记录里的持久化值。
 */
object StemMixRegistry {
    const val SCHEME = "stimmix"

    @Volatile
    private var mixUriProvider: ((String) -> String?)? = null

    @Volatile
    private var filesProvider: ((String) -> Pair<File, File>?)? = null

    @Volatile
    private var volumesProvider: ((String) -> Pair<Float, Float>)? = null

    /** 拖动滑杆时的实时音量（不等落盘，立即影响正在播放的混音流） */
    private val liveVolumes = ConcurrentHashMap<String, Pair<Float, Float>>()

    /** 原播放 URI → 歌曲 id：老的队列项 / 已加载的 MediaItem 也能在打开数据源时重映射到混音流 */
    private val uriToSongId = object : LinkedHashMap<String, String>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean = size > 4000
    }

    /** 当前打开的 stimmix 数据源数量：>0 时播放器改用短缓冲，让音量调整即时可闻 */
    private val openStemMixSources = AtomicInteger(0)

    /** 音量变化后通知播放器丢弃已按旧音量缓冲的音频，从当前位置重新读取混音流 */
    @Volatile
    private var volumeReloadHook: ((String) -> Unit)? = null

    fun setVolumeReloadHook(hook: ((String) -> Unit)?) {
        volumeReloadHook = hook
    }

    fun installFromApplication(context: Context) {
        if (mixUriProvider != null) return
        val store = runCatching {
            EntryPointAccessors.fromApplication(
                context.applicationContext,
                StemMixEntryPoint::class.java
            ).separationJobStore()
        }.onFailure {
            DiagLog.log("StemMix", "install FAILED ${it.javaClass.simpleName}: ${it.message}")
        }.getOrNull() ?: return
        mixUriProvider = { songId ->
            val job = store.jobs.value.firstOrNull { it.songId == songId && it.isCompleted }
            if (job != null && store.vocalsFile(job.id).exists() && store.accompanimentFile(job.id).exists()) {
                "$SCHEME://${job.id}"
            } else {
                null
            }
        }
        filesProvider = { jobId ->
            val vocals = store.vocalsFile(jobId)
            val accompaniment = store.accompanimentFile(jobId)
            if (vocals.exists() && accompaniment.exists()) vocals to accompaniment else null
        }
        volumesProvider = { jobId ->
            store.get(jobId)?.let { it.mixVocalVolume to it.mixAccompanimentVolume } ?: (1f to 1f)
        }
        DiagLog.log(
            "StemMix",
            "installed completedJobs=${store.jobs.value.count { it.isCompleted }} totalJobs=${store.jobs.value.size}"
        )
    }

    /** 这首歌的混音流 URI（已分离且产物文件存在时）；否则 null，播放原始音频 */
    fun mixUriForSong(songId: String): String? {
        // 端侧 AI 总开关关闭：不再播放混音流，回到原始音频；模型与分离结果仍保留
        if (!com.theveloper.pixelplay.data.ai.ondevice.OnDeviceAiFeatureGate.enabled) return null
        val uri = mixUriProvider?.invoke(songId) ?: return null
        return uri
    }

    fun filesFor(jobId: String): Pair<File, File>? = filesProvider?.invoke(jobId)

    /** 当前混音音量（人声, 伴奏）：拖动中的实时值优先，其次持久化值 */
    fun volumesFor(jobId: String): Pair<Float, Float> =
        liveVolumes[jobId] ?: volumesProvider?.invoke(jobId) ?: (1f to 1f)

    fun setLiveVolumes(jobId: String, vocal: Float, accompaniment: Float) {
        liveVolumes[jobId] = vocal.coerceIn(0f, 2f) to accompaniment.coerceIn(0f, 2f)
    }

    /** 通知播放器：这首歌的音量变了，重新缓冲当前混音流（否则旧的预缓冲还是旧音量） */
    fun notifyVolumesChanged(jobId: String) {
        runCatching { volumeReloadHook?.invoke(jobId) }
    }

    /** 把某首歌的原始播放 URI 登记下来，供数据源解析阶段重映射到混音流 */
    fun registerSongUri(uri: String?, songId: String) {
        if (uri.isNullOrBlank()) return
        synchronized(uriToSongId) { uriToSongId[uri] = songId }
    }

    fun songIdForUri(uri: String?): String? {
        if (uri.isNullOrBlank()) return null
        return synchronized(uriToSongId) { uriToSongId[uri] }
    }

    /** 数据源层：原 URI 对应的歌曲若已有分离结果，返回 `stimmix://{jobId}` */
    fun mixUriForOriginalUri(uri: String?): String? =
        songIdForUri(uri)?.let { mixUriForSong(it) }

    fun onStemMixSourceOpened() {
        openStemMixSources.incrementAndGet()
    }

    fun onStemMixSourceClosed() {
        openStemMixSources.updateAndGet { count -> (count - 1).coerceAtLeast(0) }
    }

    /** 是否有混音流正在播放（决定播放器是否改用短缓冲） */
    fun isStemMixActive(): Boolean = openStemMixSources.get() > 0
}
