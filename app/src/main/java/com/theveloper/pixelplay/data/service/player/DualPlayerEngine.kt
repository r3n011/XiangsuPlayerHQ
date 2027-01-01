package com.theveloper.pixelplay.data.service.player

import android.app.ActivityManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.LruCache
import androidx.annotation.OptIn
import androidx.annotation.RequiresApi
import androidx.media3.common.AudioAttributes as Media3AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.mp3.Mp3Extractor
import androidx.media3.extractor.flac.FlacExtractor
import com.theveloper.pixelplay.data.diagnostics.PerformanceMetrics
import com.theveloper.pixelplay.data.preferences.MusicQualityCatalog
import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.data.model.TransitionSettings
import com.theveloper.pixelplay.data.telegram.TelegramRepository
import com.theveloper.pixelplay.utils.envelope
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collect
import com.theveloper.pixelplay.data.repository.MusicRepository
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import timber.log.Timber
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

import com.theveloper.pixelplay.data.netease.NeteaseStreamProxy
import com.theveloper.pixelplay.data.service.audioengine.AudioProcessorProvider
import com.theveloper.pixelplay.data.service.transition.TransitionAudioProcessor
import com.theveloper.pixelplay.data.service.transition.TransitionDspSnapshot
import com.theveloper.pixelplay.data.navidrome.NavidromeStreamProxy
import com.theveloper.pixelplay.data.qqmusic.QqMusicStreamProxy
import com.theveloper.pixelplay.data.soulseek.SoulseekStreamProxy
import androidx.core.net.toUri
import com.theveloper.pixelplay.data.diagnostics.AdvancedPerformanceDiagnostics

data class ActiveDecoderInfo(
    val name: String,
    val isHardware: Boolean
)

internal fun shouldResumeAfterTransientAudioFocusLoss(
    masterPlayWhenReady: Boolean,
    masterIsPlaying: Boolean,
    transitionRunning: Boolean,
    auxiliaryPlayWhenReady: Boolean,
    auxiliaryIsPlaying: Boolean
): Boolean {
    return masterPlayWhenReady ||
        masterIsPlaying ||
        (transitionRunning && (auxiliaryPlayWhenReady || auxiliaryIsPlaying))
}

internal fun shouldDisableAudioOffloadByDefaultForDevice(
    manufacturer: String,
    brand: String,
    model: String,
    hardware: String,
    sdkInt: Int
): Boolean {
    val manufacturerName = manufacturer.trim().lowercase()
    val brandName = brand.trim().lowercase()
    val modelName = model.trim().lowercase()
    val hardwareName = hardware.trim().lowercase()

    val isXiaomiFamilyDevice = manufacturerName == "xiaomi" ||
        brandName == "xiaomi" ||
        brandName == "redmi" ||
        brandName == "poco"
    if (isXiaomiFamilyDevice && sdkInt >= 36) return true

    // Google Pixel devices on SDK 37+ (Android 16 QPR / 17 preview) exhibit an audio
    // offload HAL bug where the Opus position counter jumps ~49 seconds at a time,
    // causing audible skips and incorrect position restoration on player rebuild.
    val isGooglePixelDevice = manufacturerName == "google" || brandName == "google"
    if (isGooglePixelDevice && sdkInt >= 37) return true

    val isLavaDevice =
        manufacturerName == "lava" ||
            brandName == "lava"
    val looksLikeMtkHardware =
        hardwareName.startsWith("mt") ||
            hardwareName.contains("mediatek") ||
            hardwareName.contains("mtk")
    val isReportedLxxFamily = modelName.startsWith("lxx") && isLavaDevice
    val isMtkLavaVariant = isLavaDevice && looksLikeMtkHardware

    return sdkInt >= 35 && (isReportedLxxFamily || isMtkLavaVariant)
}

internal fun shouldTriggerAudioOffloadStallFallback(
    audioOffloadEnabled: Boolean,
    transitionRunning: Boolean,
    isCurrentMasterPlayer: Boolean,
    mediaIdMatches: Boolean,
    playbackState: Int,
    isPlaying: Boolean,
    playWhenReady: Boolean,
    playbackSuppressionReason: Int
): Boolean {
    return audioOffloadEnabled &&
        !transitionRunning &&
        isCurrentMasterPlayer &&
        mediaIdMatches &&
        playWhenReady &&
        !isPlaying &&
        playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE &&
        playbackState != Player.STATE_IDLE &&
        playbackState != Player.STATE_ENDED
}

/**
 * Decides whether an early STATE_BUFFERING (within ~500ms of audio playing) should be read
 * as a HAL offload reset and trigger disabling offload for the session.
 *
 * The buffering is NOT treated as a HAL reset when it is explained by a recent user seek
 * ([isPostSeekBuffering]) or by a just-finished crossfade ([isPostTransitionBuffering]) —
 * in those cases the buffering is expected, and disabling offload would needlessly drop the
 * battery saving and rebuild the player (an audible glitch).
 */
internal fun shouldDisableAudioOffloadOnEarlyBuffering(
    audioOffloadEnabled: Boolean,
    transitionRunning: Boolean,
    lastPlayingAtMs: Long,
    timeSincePlayingMs: Long,
    isPostSeekBuffering: Boolean,
    isPostTransitionBuffering: Boolean,
    isPostMediaItemTransition: Boolean
): Boolean {
    return audioOffloadEnabled &&
        !transitionRunning &&
        lastPlayingAtMs > 0L &&
        timeSincePlayingMs < 500L &&
        !isPostSeekBuffering &&
        !isPostTransitionBuffering &&
        !isPostMediaItemTransition
}

/** ExoPlayer [DefaultLoadControl] buffer durations (ms) for a build of the player. */
internal data class LoadControlBufferProfile(
    val minBufferMs: Int,
    val maxBufferMs: Int,
    val bufferForPlaybackMs: Int,
    val bufferForPlaybackAfterRebufferMs: Int
)

/**
 * Picks the buffer profile for the player. On memory-constrained devices the maximum
 * prefetch depth is reduced to cap peak RAM — with time-based buffering the buffered RAM is
 * bitrate × seconds, so a 60 s window on a hi-res lossless track (plus a second buffered
 * player during a crossfade) can be tens of MB. Shrinking the *time* window (not switching
 * to a byte threshold) keeps start latency and cross-format uniformity identical to the
 * normal profile; only how far ahead we prefetch changes, which is free for local files and
 * still ample for remote streams. Normal-RAM devices are unchanged.
 */
internal fun loadControlBufferProfileFor(isLowRamDevice: Boolean): LoadControlBufferProfile {
    return if (isLowRamDevice) {
        LoadControlBufferProfile(
            minBufferMs = 15_000,
            maxBufferMs = 30_000,
            bufferForPlaybackMs = 1_000,
            bufferForPlaybackAfterRebufferMs = 5_000
        )
    } else {
        LoadControlBufferProfile(
            minBufferMs = 30_000,
            maxBufferMs = 60_000,
            bufferForPlaybackMs = 1_000,
            bufferForPlaybackAfterRebufferMs = 5_000
        )
    }
}

/**
 * Manages two ExoPlayer instances (A and B) to enable seamless transitions.
 *
 * Player A is the designated "master" player. During a crossfade the MediaSession can
 * expose Player B early for UI continuity, while Player A remains alive to fade out.
 * Player B is the auxiliary player used to pre-buffer and fade in the next track.
 * After a transition, Player A adopts the state of Player B, ensuring continuity.
 */
@OptIn(UnstableApi::class)
@Singleton
class DualPlayerEngine @Inject constructor(
    @param:ApplicationContext private val context: Context,
    // Telegram 依赖改为 Lazy：TelegramRepository 构造会触发 TelegramClientManager 的 companion
    // 初始化 —— System.loadLibrary("tdjni")（约 20MB 原生库），原先在 PlayerViewModel 构造时
    // 就在主线程发生（首帧之前）。现在真正用到 Telegram 播放时才加载；
    // 启动动画播完后 PlayerViewModel 会在 IO 线程预热一次。
    private val telegramRepository: dagger.Lazy<TelegramRepository>,
    private val telegramStreamProxy: dagger.Lazy<com.theveloper.pixelplay.data.telegram.TelegramStreamProxy>,
    private val neteaseStreamProxy: NeteaseStreamProxy,
    private val qqMusicStreamProxy: QqMusicStreamProxy,
    private val navidromeStreamProxy: NavidromeStreamProxy,
    private val jellyfinStreamProxy: com.theveloper.pixelplay.data.jellyfin.JellyfinStreamProxy,
    private val gdriveStreamProxy: com.theveloper.pixelplay.data.gdrive.GDriveStreamProxy,
    private val telegramCacheManager: dagger.Lazy<com.theveloper.pixelplay.data.telegram.TelegramCacheManager>,
    private val connectivityStateHolder: com.theveloper.pixelplay.presentation.viewmodel.ConnectivityStateHolder,
    private val okHttpClient: okhttp3.OkHttpClient,
    private val musicRepository: MusicRepository,
    private val lxJsEngine: com.theveloper.pixelplay.data.lx.LxJsEngine,
    // ⚡ QQ：提供 media_mid 给落雪 JS tx 源（与网易云一样：JS 取流优先）
    private val qqMusicRepository: com.theveloper.pixelplay.data.qqmusic.QqMusicRepository,
    private val kugouAudiobookApi: com.theveloper.pixelplay.data.kugou.KugouAudiobookApi,
    private val bilibiliSearchApi: com.theveloper.pixelplay.data.bilibili.BilibiliSearchApi,
    private val audioEngineSettings: com.theveloper.pixelplay.data.service.audioengine.AudioEngineSettings,
    private val audioProcessorProvider: AudioProcessorProvider,
    private val audioVisualizer: com.theveloper.pixelplay.data.service.visualizer.AudioVisualizer,
    private val onlineSourceResolver: com.theveloper.pixelplay.data.playback.OnlineSourceResolver,
    private val playbackUrlCache: com.theveloper.pixelplay.data.playback.PlaybackUrlCache,
    private val surroundDownmixPreferences: com.theveloper.pixelplay.data.preferences.PlaybackExtrasPreferences,
    private val advancedEffectsController: com.theveloper.pixelplay.data.equalizer.AdvancedEffectsController,
) {
    private val telegramRepo: TelegramRepository get() = telegramRepository.get()
    private val telegramProxy: com.theveloper.pixelplay.data.telegram.TelegramStreamProxy
        get() = telegramStreamProxy.get()
    private val telegramCache: com.theveloper.pixelplay.data.telegram.TelegramCacheManager
        get() = telegramCacheManager.get()

    @Volatile
    private var skipSilenceEnabled: Boolean = false

    @Volatile
    private var surroundDownmixLevel: com.theveloper.pixelplay.data.preferences.SurroundDownmixLevel =
        com.theveloper.pixelplay.data.preferences.SurroundDownmixLevel.CLIP_SAFE

    /** What every player sends to the output, for the full-screen visualizer. */
    val visualizerTap = com.theveloper.pixelplay.data.service.player.visualizer.VisualizerTap()

    /** 实时低频能量（0f..1f），供 Bit 跟随歌曲节拍舞动；来自常驻 PCM 分析器。 */
    val bitDanceEnergy: StateFlow<Float> get() = audioVisualizer.lowEnergy

    @Volatile
    private var visualizerActive = false

    @Volatile
    private var advancedEffectsActive = false

    /** Owned by VisualizerSession: a visualizer is open and needs the PCM path. */
    fun setVisualizerActive(active: Boolean) {
        if (visualizerActive == active) return
        visualizerActive = active
        applyStreamingOffloadPreference()
    }
    private companion object {
        private const val AUDIO_OFFLOAD_STALL_FALLBACK_MS = 4_000L
        /** 内部淡入起点：-60dB，听感为静音，同时避免触发依赖 volume == 0f 的暂停逻辑 */
        private const val MIN_AUDIBLE_FADE_VOLUME = 0.001f
        // Grace window after a crossfade/transition during which the STATE_BUFFERING
        // "HAL offload reset" heuristic is suppressed. Right after the player swap the new
        // master (the former auxiliary) has just started, so a brief buffering blip there
        // must NOT be mistaken for a HAL underflow — doing so would disable audio offload
        // for the whole session (losing the battery saving) and rebuild the player (an
        // audible glitch right after the fade). This keeps offload enabled across crossfades.
        private const val POST_TRANSITION_OFFLOAD_GUARD_MS = 2_000L
        private const val MAX_AUXILIARY_TIMELINE_ITEMS = 200
        // 短暂音频焦点变化时「降低音量」的目标系数（相对当前音量）。
        private const val FOCUS_DUCK_LEVEL = 0.25f
        private val LOCAL_MEDIA_SCHEMES = setOf("content", "file", "android.resource")
        private val REMOTE_MEDIA_SCHEMES = setOf("http", "https", "telegram", "netease", "qqmusic", "navidrome", "jellyfin", "gdrive", "cloud", "kgaudio", "bilibili")
        // Subset of REMOTE_MEDIA_SCHEMES: schemes that need proxy resolution.
        // http/https resolve directly and must NOT enter the resolvedUriCache lookup path.
        private val CLOUD_PROXY_SCHEMES = setOf("telegram", "netease", "qqmusic", "navidrome", "jellyfin", "gdrive", "cloud", "kgaudio", "bilibili")

        /** 落雪音源标识（含网易云），用于识别 JS 脚本注册的可用音源。 */
        private val LX_KNOWN_SOURCES = setOf("wy", "tx", "kw", "kg", "mg", "qsvip")
        /**
         * 无 `source` 字段时的兜底音源优先级（仅作为已导入 JS 脚本之间的尝试顺序提示）。
         */
        private val BUILT_IN_SOURCE_PRIORITY = listOf("tx", "kg", "kw", "mg", "wy")
    }

    data class TransitionTarget(
        val mediaItem: MediaItem,
        val absoluteIndex: Int,
        val queueSize: Int
    )

    private var scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    init {
        scope.launch {
            advancedEffectsController.settings.collect { settings ->
                val active = settings.anyEnabled
                if (active != advancedEffectsActive) {
                    advancedEffectsActive = active
                    applyStreamingOffloadPreference()
                }
            }
        }
        scope.launch {
            surroundDownmixPreferences.surroundDownmixLevel.collect { surroundDownmixLevel = it }
        }
        scope.launch {
            surroundDownmixPreferences.skipSilenceEnabled.collect { setSkipSilenceEnabled(it) }
        }
    }

    fun setSkipSilenceEnabled(enabled: Boolean) {
        skipSilenceEnabled = enabled
        if (::playerA.isInitialized) playerA.skipSilenceEnabled = enabled
        playerB?.skipSilenceEnabled = enabled
    }

    fun setPlaybackRate(speed: Float) = setPlaybackSpeed(speed)
    var hiFiModeEnabled: Boolean = false
        private set
    private var hiFiEngineProcessor: com.theveloper.pixelplay.data.service.audioengine.HiFiEngineAudioProcessor? = null
    private var audioOffloadEnabled = !shouldDisableAudioOffloadByDefault()
    private var crossfeedEnabled = false
    private var crossfeedLevel = 0.3f
    private var crossfeedMode = com.theveloper.pixelplay.data.service.audioengine.CrossfeedMode.BS2B

    init {
        scope.launch {
            audioEngineSettings.crossfeedEnabled.collect { enabled ->
                crossfeedEnabled = enabled
                applyCrossfeedToProcessor()
            }
        }
        scope.launch {
            audioEngineSettings.crossfeedLevel.collect { level ->
                crossfeedLevel = level
                applyCrossfeedToProcessor()
            }
        }
        scope.launch {
            audioEngineSettings.crossfeedMode.collect { mode ->
                crossfeedMode = mode
                applyCrossfeedToProcessor()
            }
        }
    }

    private fun applyCrossfeedToProcessor() {
        hiFiEngineProcessor?.applyCrossfeed(crossfeedEnabled, crossfeedLevel, crossfeedMode)
    }
    // 广播电台等实时流媒体模式：禁用 audio offload，规避部分设备 HAL 对直播流的周期性杂音
    private var streamingModeEnabled = false
    private var transitionJob: Job? = null
    private var bufferingFallbackJob: Job? = null
    private var transitionRunning = false
    // ⚡ 过渡世代号：每次 performTransition 递增。被取消的旧过渡其 finally 会在取消
    //    生效后（主线程下一轮调度）才执行，若不做世代校验会把新一轮过渡的
    //    transitionRunning 错误清零、并误触发 onTransitionFinishedListeners，
    //    导致后续 cancelNext 走"非过渡"分支打断新过渡 —— 表现成切歌来回跳。
    private var transitionGeneration = 0
    // ⚡ 过渡发起时主播放器正在播放的曲目 id：用于区分"队列记账类回调触发的
    //    cancelNext"（不应打断交叉淡入）与"用户真的切歌"（应中断过渡）。
    private var transitionSourceMediaId: String? = null
    // ⚡ 过渡是否已完成主/备播放器对调（进入队列回填等收尾阶段）。此时过渡实际已结束，
    //    cancelNext 必须放行，避免回填引发的 PLAYLIST_CHANGED 又把 master 音量强拉回 1f
    //    造成音量尖峰。
    private var transitionSwapped = false
    // ⚡ 交叉淡入斜坡开始前 master 的音量快照（含用户音量 × ReplayGain × 各种 duck 的
    //    合成结果）。淡入循环会把 playerA.volume 一路乘下去，中途被打断时 master 可能
    //    停在半途的低音量上；打断后必须恢复到"过渡开始时那个值"，而不是硬写 1f。
    //    见 restoreMasterVolumeAfterAbortedTransition()。
    private var preTransitionMasterVolume: Float? = null
    private var preResolutionJob: Job? = null
    /** 播放尾部（剩余 ≤10s）再次确认下一首 URL 的预取任务（对齐 lx-music 的预取策略） */
    private var tailPrefetchJob: Job? = null
    /** 电台启动看门狗：死流静默停在 IDLE/BUFFERING 时主动重连（不会抛 onPlayerError 的场景） */
    private var radioWatchdogJob: Job? = null
    private var queueSnapshot: List<MediaItem> = emptyList()
    private var activeWindowStartIndex = 0
    private var activePlayerUsesWindowedQueue = false
    private var preparedWindowStartIndex = 0
    private var preparedPlayerUsesWindowedQueue = false

    // Proxy port tracking: detects when a proxy restarts with a new port
    // so we can invalidate stale resolved URI cache entries.
    private var lastKnownNeteasePort: Int = 0
    private var lastKnownQqMusicPort: Int = 0
    private var lastKnownNavidromePort: Int = 0
    private var lastKnownJellyfinPort: Int = 0
    private var lastKnownGDrivePort: Int = 0
    private var lastKnownTelegramPort: Int = 0
    private val mediaItemRetryCount = ConcurrentHashMap<String, Int>()
    private val MAX_RETRIES_PER_ITEM = 3
    private val SOULSEEK_RETRY_BACKOFF_MS = 400L

    private lateinit var playerA: ExoPlayer
    private var preferredAudioDevice: android.media.AudioDeviceInfo? = null
    private var playerB: ExoPlayer? = null

    // ─── 智能过渡 DSP ─────────────────────────────────────────────────────────
    // 每条播放器都有自己的 DefaultAudioSink 处理器链（见 buildPlayer），
    // 处理器实例在建播放器时捕获到下面两个字段，供 TransitionMixEngine 无锁下发参数。
    @Volatile
    private var masterTransitionProcessor: TransitionAudioProcessor? = null
    @Volatile
    private var auxiliaryTransitionProcessor: TransitionAudioProcessor? = null
    /** buildPlayer() 内新建的 DSP 实例，由调用方在拿到播放器后认领。 */
    @Volatile
    private var pendingTransitionProcessor: TransitionAudioProcessor? = null
    /** 智能过渡接管时保存的完整队列快照（用于窗口队列回填）。 */
    private var overlapSnapshot: List<MediaItem>? = null
    /** 由 TransitionMixEngine 手动驱动的交叉是否处于进行中。 */
    private var managedOverlapActive = false
    /** 智能过渡接管时 master 的混音增益（用户调音量时据此重算）。 */
    @Volatile
    private var managedMasterGain = 1f
    /**
     * 智能过渡接管时 master 的基准音量：出场轨真实音量去掉焦点闪避，
     * 保留用户音量与 ReplayGain。每帧音量 = 该基准 × 混音增益 × 焦点闪避。
     */
    @Volatile
    private var managedMasterBaseVolume = 1f
    /** 接管完成时新 master 的最终音量，供 watchdog 重复校正。 */
    @Volatile
    private var postTakeoverVolume = 1f

    private val onPlayerSwappedListeners = mutableListOf<(Player) -> Unit>()
    private val onTransitionDisplayPlayerListeners = mutableListOf<(Player) -> Unit>()
    private val onTransitionFinishedListeners = mutableListOf<() -> Unit>()

    private var onPlayerAboutToBeReleasedListener: ((Player) -> Unit)? = null

    fun setOnPlayerAboutToBeReleasedListener(listener: (Player) -> Unit) {
        onPlayerAboutToBeReleasedListener = listener
    }
    
    // Active Audio Session ID Flow
    private val _activeAudioSessionId = MutableStateFlow(0)
    val activeAudioSessionId: StateFlow<Int> = _activeAudioSessionId.asStateFlow()

    private val _activeDecoderInfo = MutableStateFlow<ActiveDecoderInfo?>(null)
    val activeDecoderInfo: StateFlow<ActiveDecoderInfo?> = _activeDecoderInfo.asStateFlow()

    // Audio Focus Management
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var audioFocusRequest: Any? = null // AudioFocusRequest on API 26+, or null on API 24-25
    private var isFocusLossPause = false
    // 「音频焦点」设置项（由 MusicService 从 DataStore 同步）。
    @Volatile
    private var audioFocusConfig = AudioFocusConfig()
    // 由请求延迟获得焦点（AUDIOFOCUS_REQUEST_DELAYED）导致的中断：焦点回来时必须恢复，
    // 不受「聚焦增益的恢复」开关影响，否则用户点播放后会一直静止。
    private var focusLossForcedResume = false
    // 最近一次短暂焦点丢失是否发生在通话中（启发式判断）。
    private var lastFocusLossWasCall = false
    // 短暂焦点丢失时是否正处于「降低音量」闪避状态。
    private var focusDuckActive = false

    /**
     * 音频焦点行为配置。
     *
     * @param pauseOnTransientLoss 短暂音频焦点变化（通话/通知/导航等）时暂停播放。
     * @param pauseOnPermanentLoss 永久音频焦点变化（其它播放器/游戏）时暂停播放。
     * @param resumeAfterGain 重新获得焦点后继续播放（关闭则保持暂停）。
     * @param duckOnTransientLoss 短暂音频焦点变化时降低音量而非暂停。
     * @param resumeAfterCall 通话结束后继续播放（若因来电而暂停）。
     */
    data class AudioFocusConfig(
        val pauseOnTransientLoss: Boolean = true,
        val pauseOnPermanentLoss: Boolean = false,
        val resumeAfterGain: Boolean = false,
        val duckOnTransientLoss: Boolean = false,
        val resumeAfterCall: Boolean = true
    )

    fun setAudioFocusConfig(config: AudioFocusConfig) {
        audioFocusConfig = config
    }

    /**
     * 通话状态启发式判断：不依赖 READ_PHONE_STATE 权限，仅看音频模式。
     * 通话/响铃期间 AudioManager.mode 会切到 IN_CALL / IN_COMMUNICATION / RINGTONE。
     */
    private fun isPhoneCallActive(): Boolean {
        return when (audioManager.mode) {
            AudioManager.MODE_IN_CALL,
            AudioManager.MODE_IN_COMMUNICATION,
            AudioManager.MODE_RINGTONE -> true
            else -> false
        }
    }

    /** 当前应施加的焦点闪避系数（1.0 = 不闪避）。 */
    private val focusDuckScale: Float
        get() = if (focusDuckActive) FOCUS_DUCK_LEVEL else 1f

    /** 按焦点闪避系数写入播放器音量。 */
    private fun setPlayerVolume(player: Player, base: Float) {
        player.volume = (base * focusDuckScale).coerceIn(0f, 1f)
    }

    /**
     * 交叉淡入被中途打断后，把 master 音量还原到"淡入开始前"的值。
     *
     * 为什么不能写死 1f：master 的音量是用户音量、ReplayGain 增益、焦点闪避、
     * AI 电台闪避、冷启动淡入五方共同写入的合成结果。写死 1f 会
     *   1) 抹掉 ReplayGain 归一化（安静曲目突然全音量炸响）；
     *   2) 抹掉用户自己设的音量（永远回到 100%）；
     *   3) 打断正在进行的 duck 动画；
     *   4) 最严重的是：ReplayGainProcessor.onPlayerVolumeChanged 会把这个 1f 当成
     *      "用户手动改了音量"写进 userSelectedVolume，于是**用户的音量被永久改写成
     *      100%**（开闪避时是 25%）。
     *
     * 没有快照可还原时（例如过渡在斜坡开始前就退出了）什么都不做 —— 此时 master 音量
     * 本来就是对的，多写一次只会平白制造一次 onVolumeChanged 回调噪声。
     */
    private fun restoreMasterVolumeAfterAbortedTransition() {
        val snapshot = preTransitionMasterVolume
        preTransitionMasterVolume = null
        if (!::playerA.isInitialized) return
        // 快照本身是"过渡开始那一刻"的真实音量（已含当时的 duck 系数），不能再乘一次
        // focusDuckScale，否则闪避会被重复施加。
        // ⚡ 快照为 0（过渡恰好发生在淡入静音窗口内）时退回最近的可听见音量，避免永久静音。
        val restore = (snapshot ?: playerA.volume).coerceIn(0f, 1f)
        playerA.volume = if (restore > 0.001f) restore else lastAudibleVolume.coerceIn(0f, 1f)
    }

    private fun applyFocusDuck() {
        if (focusDuckActive) return
        focusDuckActive = true
        if (::playerA.isInitialized) {
            playerA.volume = (playerA.volume * FOCUS_DUCK_LEVEL).coerceIn(0f, 1f)
        }
        playerB?.let { it.volume = (it.volume * FOCUS_DUCK_LEVEL).coerceIn(0f, 1f) }
    }

    /** @return 是否原本处于闪避状态（调用方据此跳过暂停恢复逻辑）。 */
    private fun releaseFocusDuck(): Boolean {
        if (!focusDuckActive) return false
        focusDuckActive = false
        // AI 电台播报的闪避仍在进行时，交还给它控制音量。
        if (companionDuckJob?.isActive == true) return true
        if (::playerA.isInitialized) {
            playerA.volume = companionBaseVolume.coerceIn(0f, 1f)
        }
        if (!transitionRunning) {
            playerB?.volume = companionBaseVolume.coerceIn(0f, 1f)
        }
        return true
    }

    /**
     * 短暂音频焦点丢失的统一处理：按偏好决定是否暂停，并记录是否因通话导致。
     */
    private fun handleTransientFocusLoss() {
        if (!audioFocusConfig.pauseOnTransientLoss) return
        Timber.tag("TransitionDebug").d("AudioFocus LOSS_TRANSIENT. Pausing.")
        val auxiliaryPlayer = playerB
        isFocusLossPause = shouldResumeAfterTransientAudioFocusLoss(
            masterPlayWhenReady = playerA.playWhenReady,
            masterIsPlaying = playerA.isPlaying,
            transitionRunning = transitionRunning,
            auxiliaryPlayWhenReady = auxiliaryPlayer?.playWhenReady == true,
            auxiliaryIsPlaying = auxiliaryPlayer?.isPlaying == true
        )
        lastFocusLossWasCall = isPhoneCallActive()
        playerA.playWhenReady = false
        auxiliaryPlayer?.playWhenReady = false
    }
    private var lastPlayWhenReadyAtMs: Long = 0L
    private var lastPlayingAtMs: Long = 0L
    // Used to distinguish a STATE_BUFFERING caused by a user seek from a real HAL offload
    // reset (where audio underflows mid-playback). Without this, seeking shortly after
    // playback starts re-enters BUFFERING within the HAL-reset window and triggers a full
    // player rebuild, which leaves the MediaSession briefly pointing at the released player
    // and silently drops any subsequent seeks.
    private var lastSeekAtMs: Long = 0L
    // Used to distinguish a STATE_BUFFERING caused by a song transition from a real HAL offload reset.
    private var lastMediaItemTransitionAtMs: Long = 0L
    // Diagnostics: timestamp when the master player entered STATE_BUFFERING, used to
    // measure buffering->ready (playback prepare) durations for the performance report.
    private var bufferingStartedAtMs: Long = 0L
    // Diagnostics: timestamp when the most recent crossfade/transition started.
    private var transitionStartedAtMs: Long = 0L
    // Timestamp when the most recent crossfade/transition finished. Used to give the new
    // master a grace window before the HAL-offload-reset heuristic can fire, so a crossfade
    // can never spuriously disable audio offload (battery) or trigger a player rebuild.
    private var lastTransitionFinishedAtMs: Long = 0L

    // ⚡ 冷启动首播淡入标记：服务每次创建（应用重启）后置 true，首次出声时做一次
    //   短音量淡入，掩盖 AudioTrack/HAL 首次打开（尤其 offload 路径）的咔哒爆音。
    //   正常的暂停/恢复不淡入；stop() 回到 IDLE 时重新置位。
    private var pendingColdStartFadeIn = true

    /** 冷启动淡入的目标音量：READY 压 0 前记录的实际音量（含 RG / 用户音量）。 */
    private var coldStartFadeTargetVolume = 0f

    /**
     * Whether ExoPlayer audio offload is currently enabled for this session. Exposed
     * read-only for the diagnostic performance report. Offload is disabled at runtime
     * when a HAL stall/reset is detected (see [disableAudioOffloadForSession]).
     */
    val isAudioOffloadEnabled: Boolean
        get() = audioOffloadEnabled

    /** Lightweight, allocation-cheap snapshot of the live audio format, for diagnostics. */
    data class AudioFormatSnapshot(
        val sampleMimeType: String?,
        val sampleRate: Int,
        val channelCount: Int,
        val pcmEncoding: Int,
        val bitrate: Int
    )

    /** Returns the current master-player audio format, or null when nothing is decoding. */
    fun currentAudioFormatSnapshot(): AudioFormatSnapshot? {
        if (!::playerA.isInitialized) return null
        val format = playerA.audioFormat ?: return null
        fun Int.orZero() = if (this == Format.NO_VALUE) 0 else this
        val bitrate = when {
            format.averageBitrate != Format.NO_VALUE -> format.averageBitrate
            format.peakBitrate != Format.NO_VALUE -> format.peakBitrate
            else -> 0
        }
        return AudioFormatSnapshot(
            sampleMimeType = format.sampleMimeType,
            sampleRate = format.sampleRate.orZero(),
            channelCount = format.channelCount.orZero(),
            pcmEncoding = format.pcmEncoding.orZero(),
            bitrate = bitrate
        )
    }

    /**
     * Set by MusicService once ReplayGain for the incoming track is known.
     * The crossfade loop reads this at the end instead of hard-coding 1f,
     * so the incoming track reaches its correct RG volume without a jump.
     * Reset to null after each transition.
     */
    var incomingTrackReplayGainVolume: Float? = null

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                // 永久焦点丢失：其它应用接管了音频。是否暂停由「永久音频焦点变化」开关决定，
                // 但无论是否暂停都必须放弃本次焦点请求，否则后续点播放不会重新申请焦点。
                Timber.tag("TransitionDebug").d("AudioFocus LOSS. Pausing.")
                releaseFocusDuck()
                isFocusLossPause = false
                lastFocusLossWasCall = false
                focusLossForcedResume = false
                if (audioFocusConfig.pauseOnPermanentLoss) {
                    playerA.playWhenReady = false
                    playerB?.playWhenReady = false
                }
                abandonAudioFocus()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                // 开启「降低音量」时优先闪避；否则退化为普通短暂焦点变化处理。
                if (audioFocusConfig.duckOnTransientLoss) {
                    Timber.tag("TransitionDebug").d("AudioFocus LOSS_TRANSIENT_CAN_DUCK. Ducking.")
                    applyFocusDuck()
                } else {
                    handleTransientFocusLoss()
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                handleTransientFocusLoss()
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                Timber.tag("TransitionDebug").d("AudioFocus GAIN. Resuming if paused by loss.")
                val wasCall = lastFocusLossWasCall
                val forcedResume = focusLossForcedResume
                lastFocusLossWasCall = false
                focusLossForcedResume = false
                val wasDucking = releaseFocusDuck()
                if (!wasDucking && isFocusLossPause) {
                    isFocusLossPause = false
                    // 因来电暂停 → 看「结束通话后继续播放」；其它短暂焦点 → 看「聚焦增益的恢复」；
                    // 系统延迟授予焦点 → 强制恢复。
                    val resumeAllowed = forcedResume ||
                        if (wasCall) audioFocusConfig.resumeAfterCall else audioFocusConfig.resumeAfterGain
                    if (resumeAllowed) {
                        playerA.playWhenReady = true
                        if (transitionRunning) playerB?.playWhenReady = true
                    }
                }
            }
        }
    }

    // Listener to attach to the active master player (playerA)
    private val masterPlayerListener = object : Player.Listener, AnalyticsListener, ExoPlayer.AudioOffloadListener {
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (playWhenReady) {
                lastPlayWhenReadyAtMs = SystemClock.elapsedRealtime()
                requestAudioFocus()
                scheduleAudioOffloadFallbackIfNeeded(playerA)
                // ⚡ 恢复播放：若交叉淡入淡出仍在进行，同步恢复辅助播放器，
                //    否则 incoming 曲目停在暂停态，切歌后会无声。
                if (transitionRunning) {
                    playerB?.let { auxiliaryPlayer ->
                        if (auxiliaryPlayer.playbackState != Player.STATE_IDLE && !auxiliaryPlayer.playWhenReady) {
                            auxiliaryPlayer.playWhenReady = true
                            if (!auxiliaryPlayer.isPlaying) auxiliaryPlayer.play()
                        }
                    }
                }
            } else {
                cancelAudioOffloadFallback()
                // ⚡ 用户暂停：过渡中的 incoming 播放器必须同步暂停。
                //    交叉淡入淡出期间点击暂停，若只停 playerA（对外暴露的 master），
                //    playerB 里的 incoming 曲目仍会继续以淡入音量出声 → 「暂停后还在出声」。
                //
                //    ⚡ 但必须排除 pauseAtEndOfMediaItems 触发的「曲尾自动暂停」
                //   （reason = END_OF_MEDIA_ITEM）：淡出窗口内旧曲到达 EOS 时 ExoPlayer
                //   会置 playWhenReady=false，这不是用户暂停——若此时把正在淡入的
                //   incoming 一并暂停，fade 结束 swap 后新曲就停在暂停态，表现为
                //   「单曲/列表循环 + 淡入淡出时，淡入到下一曲歌曲会暂停」。
                if (transitionRunning &&
                    reason != Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM
                ) {
                    playerB?.let { auxiliaryPlayer ->
                        if (auxiliaryPlayer.playWhenReady || auxiliaryPlayer.isPlaying) {
                            auxiliaryPlayer.playWhenReady = false
                            auxiliaryPlayer.pause()
                        }
                    }
                }
                // Keep focus across user pauses so a quick resume doesn't have to re-acquire it.
                // Focus is abandoned explicitly on AUDIOFOCUS_LOSS and on release(); anything in
                // between (user pause/play) keeps the request alive to avoid contention races
                // that occasionally caused press-play to auto-pause after a short wait.
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                lastPlayingAtMs = SystemClock.elapsedRealtime()
                cancelAudioOffloadFallback()
                // 已正常出声：取消电台启动看门狗
                radioWatchdogJob?.cancel()
                // ⚡ 冷启动首播淡入：掩盖 AudioTrack/HAL 首次打开的咔哒爆音。
                //    电台直播流有自己的 fadeInVolume，这里让位避免两路同时拉音量。
                if (pendingColdStartFadeIn && !transitionRunning) {
                    val mediaId = playerA.currentMediaItem?.mediaId.orEmpty()
                    if (mediaId.startsWith("radio://")) {
                        pendingColdStartFadeIn = false
                    } else {
                        startColdStartFadeIn()
                    }
                }
                // ⚡ 音量兜底看门狗：极端时序（过渡/闪避/AI 播报打断淡入、外部改写音量）下
                //    可能出现「状态在播放但 master 音量被压在 0」→ 用户完全听不到声音。
                //    600ms 后复查一次，仅在确认没有任何一方正在接管音量时恢复。
                scope.launch {
                    delay(600)
                    if (!::playerA.isInitialized || !playerA.isPlaying) return@launch
                    if (transitionRunning || focusDuckActive || companionDuckJob?.isActive == true) return@launch
                    if (playerA.volume <= 0.001f) {
                        val restore = lastAudibleVolume.coerceIn(0f, 1f)
                        if (restore > 0.001f) {
                            playerA.volume = restore
                            Timber.tag("DualPlayerEngine").w(
                                "Volume watchdog: restored silent player volume to $restore " +
                                    "(media=${playerA.currentMediaItem?.mediaId})"
                            )
                        }
                    }
                }
                startTailPrefetchLoop()
            } else {
                // 暂停即停止尾部预取，省电省流量；恢复播放会重新启动
                tailPrefetchJob?.cancel()
                tailPrefetchJob = null
            }
        }

        /**
         * Fires when ExoPlayer believes the audio HAL is producing output via
         * offload and the renderer thread can stop polling — at that point the
         * CPU genuinely doesn't need a wake lock to keep playing audio. When
         * [sleepingForOffload] flips back to false (track change, format
         * mismatch, fallback path), restore [C.WAKE_MODE_LOCAL] so the
         * non-offload PCM path keeps the CPU awake correctly.
         *
         * Battery: this is what actually lets the SoC race-to-sleep during
         * music playback. The static [C.WAKE_MODE_LOCAL] we set at build time
         * is the safe default; this callback is the dynamic optimisation.
         */
        @Suppress("UnsafeOptInUsageError")
        override fun onSleepingForOffloadChanged(sleepingForOffload: Boolean) {
            if (!::playerA.isInitialized) return
            // Only override the wake mode for local media. Remote schemes need
            // C.WAKE_MODE_NETWORK to keep the wifi lock; we never want to drop
            // that to NONE.
            val baseMode = wakeModeFor(playerA.currentMediaItem)
            val desiredMode = if (sleepingForOffload && baseMode == C.WAKE_MODE_LOCAL) {
                C.WAKE_MODE_NONE
            } else {
                baseMode
            }
            if (currentWakeMode == desiredMode) return

            try {
                playerA.setWakeMode(desiredMode)
                playerB?.setWakeMode(desiredMode)
                currentWakeMode = desiredMode
                Timber.tag("DualPlayerEngine").d(
                    "Wake mode -> %d (sleepingForOffload=%b)",
                    desiredMode,
                    sleepingForOffload
                )
            } catch (e: Exception) {
                Timber.tag("DualPlayerEngine").w(e, "Failed to apply offload-aware wake mode")
            }
        }

        override fun onAudioDecoderInitialized(
            eventTime: AnalyticsListener.EventTime,
            decoderName: String,
            initializedTimestampMs: Long,
            initializationDurationMs: Long
        ) {
            val isHardware = AudioDecoderPolicy.isLikelyHardwareDecoder(decoderName)
            _activeDecoderInfo.value = ActiveDecoderInfo(decoderName, isHardware)
            PerformanceMetrics.recordTiming(
                PerformanceMetrics.Timings.AUDIO_DECODER_INIT,
                initializationDurationMs
            )
            AdvancedPerformanceDiagnostics.recordEventIfEnabled(
                type = AdvancedPerformanceDiagnostics.EventTypes.PLAYBACK,
                name = "audio_decoder_initialized"
            ) {
                mapOf(
                    "decoderName" to decoderName,
                    "isHardware" to isHardware.toString(),
                    "initializationDurationMs" to initializationDurationMs.toString()
                )
            }
            Timber.tag("DualPlayerEngine").d("Audio decoder initialized: %s (Hardware: %b)", decoderName, isHardware)
        }

        override fun onAudioInputFormatChanged(
            eventTime: AnalyticsListener.EventTime,
            format: Format,
            decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?
        ) {
            // Record the live format (channels, sample rate, bit depth) as the report's
            // source of multichannel / bit-depth data — these aren't stored in the library DB.
            PerformanceMetrics.recordPlaybackFormat(
                channelCount = if (format.channelCount == Format.NO_VALUE) 0 else format.channelCount,
                sampleRate = if (format.sampleRate == Format.NO_VALUE) 0 else format.sampleRate,
                pcmEncoding = if (format.pcmEncoding == Format.NO_VALUE) 0 else format.pcmEncoding
            )
            AdvancedPerformanceDiagnostics.recordEventIfEnabled(
                type = AdvancedPerformanceDiagnostics.EventTypes.PLAYBACK,
                name = "audio_format_changed"
            ) {
                mapOf(
                    "mime" to (format.sampleMimeType ?: "unknown"),
                    "sampleRate" to format.sampleRate.toString(),
                    "channels" to format.channelCount.toString(),
                    "pcmEncoding" to format.pcmEncoding.toString(),
                    "bitrate" to format.bitrate.toString()
                )
            }
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            if (audioSessionId != 0 && _activeAudioSessionId.value != audioSessionId) {
                _activeAudioSessionId.value = audioSessionId
                AdvancedPerformanceDiagnostics.recordEventIfEnabled(
                    type = AdvancedPerformanceDiagnostics.EventTypes.PLAYBACK,
                    name = "audio_session_changed"
                ) {
                    mapOf("audioSessionId" to audioSessionId.toString())
                }
                Timber.tag("TransitionDebug").d("Master audio session changed: %d", audioSessionId)
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            // 🔍 切歌定位日志。reason: 0=UNKNOWN 1=AUTO(自动切歌) 2=SEEK(手动) 3=PLAYLIST_CHANGED(列表变化)
            // repeat: 0=OFF 1=ONE 2=ALL ; state: 1=IDLE 2=BUFFERING 3=READY 4=ENDED
            android.util.Log.d(
                "LxPlayer",
                "=== 切歌 onMediaItemTransition idx=${playerA.currentMediaItemIndex}/${playerA.mediaItemCount} " +
                    "reason=$reason title=${mediaItem?.mediaMetadata?.title} " +
                    "uri=${mediaItem?.localConfiguration?.uri} " +
                    "pos=${playerA.currentPosition}ms dur=${playerA.duration}ms " +
                    "state=${playerA.playbackState} repeat=${playerA.repeatMode} " +
                    "playing=${playerA.isPlaying} pwr=${playerA.playWhenReady} ==="
            )
            lastMediaItemTransitionAtMs = SystemClock.elapsedRealtime()
            cancelAudioOffloadFallback()
            // 根据当前媒体是否为广播电台流切换流式模式（禁用 audio offload）
            updateStreamingModeFor(mediaItem?.mediaId)
            // ⚡ 电台启动看门狗：死流静默停在 IDLE/BUFFERING 时 12s 后主动重连
            radioWatchdogJob?.cancel()
            mediaItem?.mediaId?.takeIf { it.startsWith("radio://") }?.let(::scheduleRadioWatchdog)
            AdvancedPerformanceDiagnostics.recordEventIfEnabled(
                type = AdvancedPerformanceDiagnostics.EventTypes.PLAYBACK,
                name = "media_item_transition",
                elapsedRealtimeMs = lastMediaItemTransitionAtMs
            ) {
                mapOf(
                    "reason" to reason.toString(),
                    "scheme" to (mediaItem?.localConfiguration?.uri?.scheme ?: "unknown")
                )
            }
            
            // If the transition was not automatic (e.g. user skip or playlist change),
            // immediately cancel any background crossfade logic to ensure responsiveness.
            if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                cancelNext()
            }

            val uri = mediaItem?.localConfiguration?.uri
            if (uri?.scheme == "telegram") {
                scope.launch {
                    val result = telegramRepo.resolveTelegramUri(uri.toString())
                    val fileId = result?.first
                    telegramCache.setActivePlayback(fileId)
                    Timber.tag("DualPlayerEngine").d("Telegram playback active: fileId=$fileId")
                }
            } else {
                telegramCache.setActivePlayback(null)
            }
            applyWakeModeForCurrentItem()

            // --- Pre-Resolve Next/Prev Tracks with Debounce to prevent flooding ---
            preResolutionJob?.cancel()
            preResolutionJob = scope.launch {
                delay(600) // Wait for user to stop skipping/navigating
                try {
                    val currentIndex = playerA.currentMediaItemIndex
                    if (currentIndex != C.INDEX_UNSET) {
                        // Resolve each neighbour directly — no intermediate list allocation.
                        if (currentIndex + 1 < playerA.mediaItemCount) {
                            playerA.getMediaItemAt(currentIndex + 1).localConfiguration?.uri
                                ?.takeIf { it.scheme in CLOUD_PROXY_SCHEMES }
                                ?.let { resolveCloudUri(it) }
                        }
                        if (currentIndex - 1 >= 0) {
                            playerA.getMediaItemAt(currentIndex - 1).localConfiguration?.uri
                                ?.takeIf { it.scheme in CLOUD_PROXY_SCHEMES }
                                ?.let { resolveCloudUri(it) }
                        }
                    }
                } catch (e: Exception) {
                    Timber.tag("DualPlayerEngine").w(e, "Pre-resolution error")
                }
            }
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            if (transitionRunning) return
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED || queueSnapshot.isEmpty()) {
                refreshQueueSnapshotFromMaster(windowStartIndex = 0, usesWindowedQueue = false)
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            // 🔍 播放状态定位日志。state: 1=IDLE 2=BUFFERING 3=READY 4=ENDED
            // repeat: 0=OFF 1=ONE 2=ALL。ENDED 说明 EOS 已送达；READY 停滞且 pos≈dur 说明 EOS 不达。
            android.util.Log.d(
                "LxPlayer",
                "=== 播放状态 onPlaybackStateChanged state=$playbackState " +
                    "idx=${playerA.currentMediaItemIndex} pos=${playerA.currentPosition}ms dur=${playerA.duration}ms " +
                    "repeat=${playerA.repeatMode} playing=${playerA.isPlaying} pwr=${playerA.playWhenReady} ==="
            )
            when (playbackState) {
                Player.STATE_BUFFERING -> {
                    val now = SystemClock.elapsedRealtime()
                    if (bufferingStartedAtMs == 0L) bufferingStartedAtMs = now
                    AdvancedPerformanceDiagnostics.recordEventIfEnabled(
                        type = AdvancedPerformanceDiagnostics.EventTypes.PLAYBACK,
                        name = "playback_buffering",
                        elapsedRealtimeMs = now
                    )
                    val timeSincePlayingMs = now - lastPlayingAtMs
                    val timeSinceSeekMs = now - lastSeekAtMs
                    val timeSinceTransitionMs = now - lastTransitionFinishedAtMs
                    val timeSinceMediaItemTransitionMs = now - lastMediaItemTransitionAtMs
                    val isPostSeekBuffering = lastSeekAtMs > 0L && timeSinceSeekMs < 1_500L
                    val isPostTransitionBuffering = lastTransitionFinishedAtMs > 0L &&
                        timeSinceTransitionMs < POST_TRANSITION_OFFLOAD_GUARD_MS
                    val isPostMediaItemTransition = lastMediaItemTransitionAtMs > 0L &&
                        timeSinceMediaItemTransitionMs < 2_000L
                    if (shouldDisableAudioOffloadOnEarlyBuffering(
                            audioOffloadEnabled = audioOffloadEnabled,
                            transitionRunning = transitionRunning,
                            lastPlayingAtMs = lastPlayingAtMs,
                            timeSincePlayingMs = timeSincePlayingMs,
                            isPostSeekBuffering = isPostSeekBuffering,
                            isPostTransitionBuffering = isPostTransitionBuffering,
                            isPostMediaItemTransition = isPostMediaItemTransition
                        )
                    ) {
                        disableAudioOffloadForSession(
                            reason = "HAL offload reset detected: STATE_BUFFERING after ${timeSincePlayingMs}ms of playback"
                        )
                    } else {
                        scheduleAudioOffloadFallbackIfNeeded(playerA)
                    }
                }
                Player.STATE_READY -> {
                    if (bufferingStartedAtMs > 0L) {
                        val prepareDurationMs = SystemClock.elapsedRealtime() - bufferingStartedAtMs
                        PerformanceMetrics.recordTiming(
                            PerformanceMetrics.Timings.PLAYBACK_PREPARE,
                            prepareDurationMs
                        )
                        AdvancedPerformanceDiagnostics.recordEventIfEnabled(
                            type = AdvancedPerformanceDiagnostics.EventTypes.PLAYBACK,
                            name = "playback_ready_after_buffering"
                        ) {
                            mapOf("prepareDurationMs" to prepareDurationMs.toString())
                        }
                        bufferingStartedAtMs = 0L
                    }
                    // 倍速恢复：在线流加载就绪后确保倍速（含变调音高）不丢失
                    if (desiredPlaybackSpeed != 1f && playerA.playbackParameters.speed != desiredPlaybackSpeed) {
                        playerA.playbackParameters = PlaybackParameters(desiredPlaybackSpeed, desiredPlaybackPitch)
                    }
                    scheduleAudioOffloadFallbackIfNeeded(playerA)
                    // 成功进入可播放状态后清零该流此前的失败计数，
                    // 避免长时间收听时历史偶发断流耗尽重试额度导致后续无法自动重连。
                    playerA.currentMediaItem?.mediaId?.let { mediaItemRetryCount.remove(it) }
                    // ⚡ 冷启动首播：在首个音频样本写出到 HAL 之前把音量压到 0，
                    //    短淡入由 onIsPlayingChanged(true) 起步（见 startColdStartFadeIn）。
                    //    淡入目标用**压 0 前的实际音量快照**（可能已含 ReplayGain / 用户
                    //    音量），而不是 companionBaseVolume（默认 1.0）——否则首播瞬间会被
                    //    拉到满音量，等到 RG/音量设置再次应用才回落，表现为"突然一下非常大声"。
                    if (pendingColdStartFadeIn && !transitionRunning) {
                        coldStartFadeTargetVolume = playerA.volume.takeIf { it > 0f }
                            ?: companionBaseVolume
                        if (coldStartFadeTargetVolume > 0.001f) {
                            lastAudibleVolume = coldStartFadeTargetVolume
                        }
                        playerA.volume = MIN_AUDIBLE_FADE_VOLUME
                    }
                }
                Player.STATE_IDLE -> {
                    bufferingStartedAtMs = 0L
                    cancelAudioOffloadFallback()
                    pendingColdStartFadeIn = true
                }
                Player.STATE_ENDED -> {
                    bufferingStartedAtMs = 0L
                    cancelAudioOffloadFallback()
                    // 🔍 EOS 已送达（播放器自然播完）。若这里没日志，说明 EOS 从未到达 → 无法自动切歌
                    android.util.Log.d(
                        "LxPlayer",
                        "STATE_ENDED reached: idx=${playerA.currentMediaItemIndex} " +
                            "pos=${playerA.currentPosition}ms dur=${playerA.duration}ms " +
                            "repeat=${playerA.repeatMode} next=${playerA.hasNextMediaItem()}"
                    )
                    // 广播电台直播流可能因服务端主动断开/超时而无错误地进入 ENDED，
                    // 此时自动重新连接，避免播放静默停止。
                    if (streamingModeEnabled &&
                        playerA.currentMediaItem?.mediaId?.startsWith("radio://") == true
                    ) {
                        Timber.tag("DualPlayerEngine").w("Radio stream ended — reconnecting")
                        scope.launch {
                            delay(800)
                            runCatching {
                                if (!::playerA.isInitialized) return@runCatching
                                val mediaId = playerA.currentMediaItem?.mediaId.orEmpty()
                                fadeInVolume(playerA, mediaId)
                                playerA.seekToDefaultPosition()
                                playerA.prepare()
                                playerA.play()
                            }
                        }
                    }
                }
            }
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int
        ) {
            // 🔍 位置跳变日志。reason: 0=UNKNOWN 1=SEEK 2=SEEK_ADJUSTMENT 3=INTERNAL 4=AUTO_TRANSITION 5=REMOVE 6=REPEAT 7=AD_INSERTION
            android.util.Log.d(
                "LxPlayer",
                "位置跳变 onPositionDiscontinuity: ${oldPosition.positionMs}ms->${newPosition.positionMs}ms reason=$reason " +
                    "idx=${playerA.currentMediaItemIndex}/${playerA.mediaItemCount} dur=${playerA.duration}ms"
            )
            if (reason == Player.DISCONTINUITY_REASON_SEEK ||
                reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT
            ) {
                lastSeekAtMs = SystemClock.elapsedRealtime()
            }
        }
    }

    private fun addMasterPlayerListeners(player: ExoPlayer) {
        player.addListener(masterPlayerListener)
        player.addAnalyticsListener(masterPlayerListener)
        player.addAudioOffloadListener(masterPlayerListener)
    }

    private fun removeMasterPlayerListeners(player: ExoPlayer) {
        player.removeListener(masterPlayerListener)
        player.removeAnalyticsListener(masterPlayerListener)
        player.removeAudioOffloadListener(masterPlayerListener)
    }

    fun addPlayerSwapListener(listener: (Player) -> Unit) {
        onPlayerSwappedListeners.add(listener)
    }

    fun removePlayerSwapListener(listener: (Player) -> Unit) {
        onPlayerSwappedListeners.remove(listener)
    }

    fun addTransitionDisplayPlayerListener(listener: (Player) -> Unit) {
        onTransitionDisplayPlayerListeners.add(listener)
    }

    fun removeTransitionDisplayPlayerListener(listener: (Player) -> Unit) {
        onTransitionDisplayPlayerListeners.remove(listener)
    }

    fun addTransitionFinishedListener(listener: () -> Unit) {
        onTransitionFinishedListeners.add(listener)
    }

    /**
     * Notifies the engine that an external caller (UI seek, etc.) is about to issue a
     * seek through the MediaController. Used to mark the upcoming STATE_BUFFERING as
     * seek-driven so the HAL-reset heuristic does not trigger a player rebuild that
     * would race with the in-flight seek command.
     *
     * Setting this here (synchronously, before the seek dispatches) is more reliable
     * than waiting for onPositionDiscontinuity, which is delivered on the next event
     * batch and can race with onPlaybackStateChanged on some Media3 versions.
     */
    fun notifyExternalSeekInitiated() {
        lastSeekAtMs = SystemClock.elapsedRealtime()
    }

    fun removeTransitionFinishedListener(listener: () -> Unit) {
        onTransitionFinishedListeners.remove(listener)
    }

    val masterPlayer: Player
        get() {
            initialize()
            return playerA
        }

    fun isTransitionRunning(): Boolean = transitionRunning

    // ─── 手动切歌短淡入淡出 ─────────────────────────────────────────────────
    //
    // UI / 通知栏 / 蓝牙 / Web 远控的手动切歌先做一个半余弦短淡出（默认 280ms），
    // 切歌后再淡回原音量，避免硬切突兀。音量快照包含当时的 ReplayGain / 焦点闪避
    // 合成值，淡入结束后由 ReplayGainProcessor 按新曲重写，不需要这里猜。

    /** 淡出/淡入时长（毫秒）。 */
    private val MANUAL_SKIP_FADE_MS = 280L

    @Volatile
    private var manualSkipFading = false

    /** 手动切歌淡入淡出进行中（ReplayGain 处理器用这个忽略音量写入，避免误判成用户调音量）。 */
    fun isManualSkipFading(): Boolean = manualSkipFading

    /** 淡入淡出结束回调：宿主（MusicService）用它让 ReplayGain 按新曲重播音量。 */
    @Volatile
    var onManualSkipFadeFinished: (() -> Unit)? = null

    private var manualSkipFadeJob: kotlinx.coroutines.Job? = null

    /**
     * 带短淡入淡出的手动切歌。
     * 引擎忙（旧交叉淡入 / 智能混音 / 已在淡出）或没在播放时直接执行 [skipAction]。
     */
    fun performManualSkipFade(skipAction: () -> Unit) {
        if (!::playerA.isInitialized) {
            skipAction()
            return
        }
        val player = masterPlayer
        if (manualSkipFading || isTransitionRunning() || isManagedOverlapRunning() ||
            !player.playWhenReady || player.playbackState != androidx.media3.common.Player.STATE_READY
        ) {
            skipAction()
            return
        }
        val baseVolume = player.volume
        if (baseVolume <= 0.02f) {
            skipAction()
            return
        }
        val fromId = player.currentMediaItem?.mediaId
        manualSkipFading = true
        manualSkipFadeJob?.cancel()
        manualSkipFadeJob = scope.launch {
            runCatching {
                animatePlayerVolume(player, baseVolume, 0f, MANUAL_SKIP_FADE_MS)
                kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                    runCatching { skipAction() }
                    // 等切换真正发生（有界）：新 item 到位或位置已回到曲头（上一曲回退重播）
                    val deadline = android.os.SystemClock.elapsedRealtime() + 1_500L
                    while (android.os.SystemClock.elapsedRealtime() < deadline) {
                        val current = masterPlayer.currentMediaItem?.mediaId
                        if ((fromId != null && current != fromId) || masterPlayer.currentPosition <= 300L) break
                        delay(16)
                    }
                    animatePlayerVolume(masterPlayer, 0f, baseVolume, MANUAL_SKIP_FADE_MS)
                }
            }
            manualSkipFading = false
            runCatching { onManualSkipFadeFinished?.invoke() }
        }
    }

    /** 半余弦音量斜坡（每帧 ~16ms），结束值保证精确落点。 */
    private suspend fun animatePlayerVolume(player: Player, from: Float, to: Float, durationMs: Long) {
        val start = android.os.SystemClock.elapsedRealtime()
        while (true) {
            val t = ((android.os.SystemClock.elapsedRealtime() - start) / durationMs.toFloat())
                .coerceIn(0f, 1f)
            val eased = ((1.0 - kotlin.math.cos(t * Math.PI)) / 2.0).toFloat()
            player.volume = (from + (to - from) * eased).coerceIn(0f, 1f)
            if (t >= 1f) break
            delay(16)
        }
        player.volume = to.coerceIn(0f, 1f)
    }

    fun isUsingWindowedQueue(): Boolean = activePlayerUsesWindowedQueue

    fun getFullQueue(): List<MediaItem> = ensureQueueSnapshot()

    fun getCurrentAbsoluteIndex(): Int {
        if (!::playerA.isInitialized) return 0
        val mediaItem = playerA.currentMediaItem ?: return playerA.currentMediaItemIndex.coerceAtLeast(0)
        val snapshot = ensureQueueSnapshot()
        val index = resolveCurrentAbsoluteIndex(mediaItem, snapshot)
        return if (index == C.INDEX_UNSET) {
            if (activePlayerUsesWindowedQueue) {
                (activeWindowStartIndex + playerA.currentMediaItemIndex).coerceIn(0, (snapshot.size - 1).coerceAtLeast(0))
            } else {
                playerA.currentMediaItemIndex.coerceAtLeast(0)
            }
        } else {
            index
        }
    }

    fun triggerAdjacentPreResolution() {
        if (!::playerA.isInitialized) return
        preResolutionJob?.cancel()
        val currentIndex = playerA.currentMediaItemIndex
        if (currentIndex != C.INDEX_UNSET) {
            val adjacentCloudUris = mutableListOf<Uri>()
            if (currentIndex + 1 < playerA.mediaItemCount) {
                playerA.getMediaItemAt(currentIndex + 1).localConfiguration?.uri?.let { uri ->
                    if (uri.scheme in REMOTE_MEDIA_SCHEMES) adjacentCloudUris.add(uri)
                }
            }
            if (currentIndex - 1 >= 0) {
                playerA.getMediaItemAt(currentIndex - 1).localConfiguration?.uri?.let { uri ->
                    if (uri.scheme in REMOTE_MEDIA_SCHEMES) adjacentCloudUris.add(uri)
                }
            }

            if (adjacentCloudUris.isNotEmpty()) {
                preResolutionJob = scope.launch {
                    delay(600) // Wait for user to stop skipping/navigating
                    try {
                        for (uriToResolve in adjacentCloudUris) {
                            resolveCloudUri(uriToResolve)
                        }
                    } catch (e: Exception) {
                        Timber.tag("DualPlayerEngine").w(e, "Error during pre-resolution triggered manually")
                    }
                }
            }
        }
    }

    fun getAudioSessionId(): Int = if (::playerA.isInitialized) playerA.audioSessionId else 0

    /**
     * 用户设定的基础音量。AI 电台闪避结束后始终恢复到该值，
     * 避免闪避把 playerA.volume 拉到低电平后无法自行恢复（声音变小回不来）。
     */
    private var companionBaseVolume = 1f

    /** 最近一次「可听见」的 master 音量（>0），用于修复音量被意外压在 0 的静音故障 */
    @Volatile
    private var lastAudibleVolume: Float = 1f

    /**
     * 内部淡入（电台/冷启动/重连）期间为 true。
     * MusicService 的「音量归零自动暂停」需要忽略这类内部音量自动化，
     * 否则淡入起始的 0 音量会被误判成用户把音量调到 0 而立刻暂停播放。
     */
    private val internalFadeInCount = java.util.concurrent.atomic.AtomicInteger(0)

    fun isInternalFadeInActive(): Boolean = internalFadeInCount.get() > 0

    /** Base volume chosen by the user (0..1), unaffected by temporary focus ducking. */
    val currentVolume: Float
        get() = companionBaseVolume

    fun setVolume(volume: Float) {
        val previousVolume = companionBaseVolume
        companionBaseVolume = volume.coerceIn(0f, 1f)
        if (companionBaseVolume > 0.001f) lastAudibleVolume = companionBaseVolume
        if (::playerA.isInitialized) {
            if (managedOverlapActive) {
                // 智能过渡进行中：按用户音量的相对变化缩放混音基准（保留 ReplayGain），
                // 再叠加当前混音增益，避免用户拖动音量把交叉曲线抹掉。
                if (previousVolume > 0.001f) {
                    managedMasterBaseVolume = (managedMasterBaseVolume *
                        companionBaseVolume / previousVolume).coerceIn(0f, 1f)
                }
                setPlayerVolume(playerA, managedMasterBaseVolume * managedMasterGain)
            } else {
                setPlayerVolume(playerA, companionBaseVolume)
            }
        }
    }

    // ─── AI 电台音量闪避（ducking）───────────────────────────────
    // AI 陪伴播报时把当前播放音量平滑压到低电平（音乐渐出），播报结束平滑恢复
    // （音乐渐入）。与 crossfade 叠加后呈现"音乐压低 → AI 评说 → 音乐回到下一曲"的电台感。
    private var companionDuckJob: Job? = null
    private var companionDuckRestoreVolume = 1f

    /** AI 说话期间调用：true 压音乐，false 恢复 */
    fun setCompanionDucked(
        ducked: Boolean,
        fadeOutMs: Long = 450L,
        fadeInMs: Long = 800L
    ) {
        companionDuckJob?.cancel()
        val duckLevel = 0.05f

        // scope 基于 Dispatchers.Main，这里整个动画连同 ExoPlayer 的读写都放到主线程，
        // 避免在 IO 线程访问 ExoPlayer（Player is accessed on the wrong thread）。
        companionDuckJob = scope.launch {
            if (ducked) {
                // 以用户设定的基础音量为恢复目标，而非当前已（可能被上次闪避拉低）的 playerA.volume
                companionDuckRestoreVolume = companionBaseVolume.coerceIn(0f, 1f)
                val restoreVol = companionDuckRestoreVolume
                val startMs = SystemClock.uptimeMillis()
                val durationMs = fadeOutMs.coerceIn(60L, 6000L)
                while (true) {
                    val p = ((SystemClock.uptimeMillis() - startMs) / durationMs.toFloat()).coerceIn(0f, 1f)
                    val eased = p * p * (3f - 2f * p) // smoothstep
                    val vol = restoreVol + (duckLevel - restoreVol) * eased
                    setCompanionDuckRawVolume(vol)
                    if (p >= 1f) break
                    delay(16)
                }
                setCompanionDuckRawVolume(duckLevel)
            } else {
                val restored = companionDuckRestoreVolume.coerceIn(0f, 1f)
                val from = if (::playerA.isInitialized) playerA.volume else companionBaseVolume
                val startMs = SystemClock.uptimeMillis()
                val durationMs = fadeInMs.coerceIn(60L, 6000L)
                while (true) {
                    val p = ((SystemClock.uptimeMillis() - startMs) / durationMs.toFloat()).coerceIn(0f, 1f)
                    val eased = p * p * (3f - 2f * p) // smoothstep
                    val vol = from + (restored - from) * eased
                    setCompanionDuckRawVolume(vol)
                    if (p >= 1f) break
                    delay(16)
                }
                companionDuckRestoreVolume = restored
                setCompanionDuckRawVolume(restored)
            }
        }
    }

    private fun setCompanionDuckRawVolume(vol: Float) {
        val v = vol.coerceIn(0f, 1f)
        if (::playerA.isInitialized) {
            playerA.volume = v
        }
        // 过渡/淡入下一曲时 playerB 也可能是当前出声的一侧，同步闪避与恢复
        playerB?.volume = v
    }

    /**
     * Clears the resolved URI cache. This should be called when restoring playback
     * to ensure fresh play URLs are fetched for cloud songs (e.g., Netease, QQ Music).
     */
    fun clearResolvedUriCache() {
        resolvedUriCache.evictAll()
    }

    private var isReleased = false

    /**
     * 解析后的真实直链缓存（占位 URI → 直链）。
     * ⚡ 带 TTL：网易云/QQ/酷我等直链有时效（通常 10-30 分钟），过期后返回 403/410。
     *   此前无 TTL——歌曲播放一半退出后重播，无条件命中旧直链导致播放失败，
     *   且部分错误恢复路径（非代理类错误）不清缓存，失败会反复复现。
     *   现在 TTL 过期的条目视为未解析，强制走完整解析链拿新鲜直链。
     */
    private val resolvedUriCache = LruCache<String, ResolvedUriEntry>(100)

    /** 直链缓存有效期：与各流媒体代理内部的 15 分钟 TTL 对齐 */
    private val resolvedUriTtlMs: Long = 15L * 60_000L

    private class ResolvedUriEntry(val uri: Uri, val atMs: Long)

    private fun getFreshResolvedUri(key: String): Uri? {
        val entry = resolvedUriCache.get(key) ?: return null
        if (SystemClock.elapsedRealtime() - entry.atMs > resolvedUriTtlMs) {
            resolvedUriCache.remove(key)
            return null
        }
        return entry.uri
    }

    private fun putResolvedUri(key: String, uri: Uri) {
        resolvedUriCache.put(key, ResolvedUriEntry(uri, SystemClock.elapsedRealtime()))
    }

    /** 用户期望的倍速，引擎在每次就绪时自动恢复 */
    var desiredPlaybackSpeed: Float = 1f
        private set

    /** 用户期望的音高（变调开关开启时 == 倍速），引擎在每次就绪时自动恢复 */
    var desiredPlaybackPitch: Float = 1f
        private set

    /** 当前倍速是否为原速（≈1.0×）。 */
    private val isPlaybackSpeedUnity: Boolean
        get() = kotlin.math.abs(desiredPlaybackSpeed - 1f) < 0.01f

    /**
     * 实际是否启用 PCM_FLOAT 输出。
     *
     * ⚡ ExoPlayer 的浮点输出路径（DefaultAudioSink.setEnableFloatOutput(true)）不会应用
     * PlaybackParameters（倍速 / 变调），因此开启 Hi-Fi 后倍速会完全失效。这里在倍速
     * ≠ 1.0× 时自动临时关闭浮点输出（Hi-Fi 的其它处理链保留），回到原速时自动恢复。
     */
    private val effectiveFloatOutput: Boolean
        get() = hiFiModeEnabled && isPlaybackSpeedUnity

    /** Hi-Fi 是否因倍速被临时挂起（供 UI 给出"倍速下已暂停 Hi-Fi"的轻提示）。 */
    @Volatile
    var hiFiSuspendedBySpeed: Boolean = false
        private set

    /** 交叉淡入期间无法重建播放器（会拆掉过渡），把浮点输出切换推迟到过渡结束后。 */
    private var pendingFloatOutputRebuild = false

    /** 设置倍速，立即应用到当前活跃播放器，并记住设置以便后续恢复 */
    fun setPlaybackSpeed(speed: Float, pitch: Float = 1f) {
        val clamped = speed.coerceIn(0.5f, 2f)
        val floatOutputBefore = effectiveFloatOutput
        desiredPlaybackSpeed = clamped
        desiredPlaybackPitch = pitch.coerceIn(0.5f, 2f)
        val params = PlaybackParameters(clamped, desiredPlaybackPitch)
        if (::playerA.isInitialized) playerA.playbackParameters = params
        playerB?.playbackParameters = params

        // ⚡ 浮点输出是建播放器时写死的开关，Hi-Fi 与变速互斥时只能重建播放器。
        //    仅在"有效浮点输出"真正发生翻转时才重建（同区间内调倍速不重建）。
        //    交叉淡入期间不能重建（会拆掉正在跑的过渡），推迟到过渡结束后补做。
        if (hiFiModeEnabled && floatOutputBefore != effectiveFloatOutput) {
            hiFiSuspendedBySpeed = !effectiveFloatOutput
            if (transitionRunning) {
                pendingFloatOutputRebuild = true
            } else {
                rebuildPlayersPreservingMasterState(
                    "Hi-Fi float output ${if (effectiveFloatOutput) "resumed" else "suspended"} at speed $clamped"
                )
            }
        }
    }

    // Whether the OS classifies this as a low-RAM device. Used to cap the player's max
    // prefetch depth so hi-res/lossless buffering (and the second player during a crossfade)
    // can't balloon peak memory on constrained hardware. Cached: it never changes at runtime.
    private val isLowRamDevice: Boolean by lazy {
        (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.isLowRamDevice == true
    }

    fun initialize() {
        if (!isReleased && ::playerA.isInitialized && playerA.applicationLooper.thread.isAlive) return
        if (scope.coroutineContext[Job]?.isActive != true) {
            scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
        }

        if (::playerA.isInitialized) {
            removeMasterPlayerListeners(playerA)
            onPlayerAboutToBeReleasedListener?.invoke(playerA)
            try { playerA.release() } catch (e: Exception) { /* Ignore */ }
        }
        playerB?.let { try { it.release() } catch (e: Exception) { /* Ignore */ } }
        playerB = null

        playerA = buildPlayer()
        masterTransitionProcessor = pendingTransitionProcessor
        auxiliaryTransitionProcessor = null

        addMasterPlayerListeners(playerA)

        _activeAudioSessionId.value = playerA.audioSessionId
        isReleased = false
        queueSnapshot = emptyList()
        activeWindowStartIndex = 0
        activePlayerUsesWindowedQueue = false
        resetPreparedWindowState()
        // Clear stale resolved URI cache to avoid using proxy URLs from old ports
        checkAndUpdateProxyPorts()
        clearAllResolvedCache()
        mediaItemRetryCount.clear()

        // ⚡ 预启动 netease / qqmusic 代理（非阻塞）
        //   - 这确保在播放恢复前代理端口已分配，
        //     避免 ResolvingDataSource 的 5s 等待触发
        neteaseStreamProxy.startIfNeeded()
        qqMusicStreamProxy.startIfNeeded()
    }

    private fun requestAudioFocus() {
        if (audioFocusRequest != null) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            // API 26+: use AudioFocusRequest (modern API)
            val attributes = android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()

            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attributes)
                // 单参重载会把回调派发到「构建请求的线程」的 Looper；请求若在后台线程
                // （如 work_thread）上构建，焦点回调就会在后台线程直接操作 ExoPlayer，
                // 触发 "Player is accessed on the wrong thread"。必须显式指定主线程。
                .setOnAudioFocusChangeListener(focusChangeListener, Handler(Looper.getMainLooper()))
                // Let the system queue our request behind a transient holder instead of failing.
                // Pairs with the AUDIOFOCUS_GAIN handler below: on DELAYED we pause and mark the
                // pause as focus-driven so the eventual GAIN callback resumes playback.
                .setAcceptsDelayedFocusGain(true)
                .build()

            val result = audioManager.requestAudioFocus(request)
            when (result) {
                AudioManager.AUDIOFOCUS_REQUEST_GRANTED -> {
                    audioFocusRequest = request
                }
                AudioManager.AUDIOFOCUS_REQUEST_DELAYED -> {
                    audioFocusRequest = request
                    isFocusLossPause = true
                    focusLossForcedResume = true
                    playerA.playWhenReady = false
                    if (transitionRunning) playerB?.playWhenReady = false
                }
                else -> {
                    Timber.tag("TransitionDebug").w("AudioFocus Request Failed: $result")
                    playerA.playWhenReady = false
                }
            }
        } else {
            // API 24-25: use the legacy audio focus API
            val result = audioManager.requestAudioFocus(
                focusChangeListener,
                android.media.AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN
            )
            when (result) {
                AudioManager.AUDIOFOCUS_REQUEST_GRANTED -> {
                    audioFocusRequest = focusChangeListener
                }
                else -> {
                    Timber.tag("TransitionDebug").w("AudioFocus (legacy) Request Failed: $result")
                    playerA.playWhenReady = false
                }
            }
        }
    }

    private fun abandonAudioFocus() {
        val request = audioFocusRequest ?: return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && request is AudioFocusRequest) {
            audioManager.abandonAudioFocusRequest(request)
        } else {
            // Legacy API: abandon using the focus change listener
            audioManager.abandonAudioFocus(focusChangeListener)
        }
        audioFocusRequest = null
    }

    private fun scheduleAudioOffloadFallbackIfNeeded(player: ExoPlayer) {
        cancelAudioOffloadFallback()
        if (!audioOffloadEnabled || transitionRunning || !player.playWhenReady || player.isPlaying) return
        if (!isLikelyLocalMedia(player.currentMediaItem)) return

        val watchedMediaId = player.currentMediaItem?.mediaId ?: return
        if (player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_ENDED) return
        bufferingFallbackJob = scope.launch {
            delay(AUDIO_OFFLOAD_STALL_FALLBACK_MS)

            val currentMediaId = player.currentMediaItem?.mediaId
            val shouldFallback = shouldTriggerAudioOffloadStallFallback(
                audioOffloadEnabled = audioOffloadEnabled,
                transitionRunning = transitionRunning,
                isCurrentMasterPlayer = player === playerA,
                mediaIdMatches = currentMediaId == watchedMediaId,
                playbackState = player.playbackState,
                isPlaying = player.isPlaying,
                playWhenReady = player.playWhenReady,
                playbackSuppressionReason = player.playbackSuppressionReason
            )
            if (!shouldFallback) return@launch

            disableAudioOffloadForSession(
                reason = "Local media did not produce audio for " +
                    "${AUDIO_OFFLOAD_STALL_FALLBACK_MS}ms (state=${player.playbackState})"
            )
        }
    }

    private fun cancelAudioOffloadFallback() {
        bufferingFallbackJob?.cancel()
        bufferingFallbackJob = null
    }

    private fun isLikelyLocalMedia(mediaItem: MediaItem?): Boolean {
        val scheme = mediaItem?.localConfiguration?.uri?.scheme?.lowercase()
        return scheme == null || scheme in LOCAL_MEDIA_SCHEMES
    }

    private fun wakeModeFor(mediaItem: MediaItem?): Int {
        val scheme = mediaItem?.localConfiguration?.uri?.scheme?.lowercase()
        return if (scheme != null && scheme in REMOTE_MEDIA_SCHEMES) {
            C.WAKE_MODE_NETWORK
        } else {
            C.WAKE_MODE_LOCAL
        }
    }

    private var currentWakeMode: Int = C.WAKE_MODE_LOCAL

    private fun applyWakeModeForCurrentItem() {
        if (!::playerA.isInitialized) return
        val mode = wakeModeFor(playerA.currentMediaItem)
        if (currentWakeMode == mode) return
        
        try {
            playerA.setWakeMode(mode)
            playerB?.setWakeMode(mode)
            currentWakeMode = mode
            Timber.tag("DualPlayerEngine").d("Wake mode updated to %d", mode)
        } catch (e: Exception) {
            Timber.tag("DualPlayerEngine").w(e, "Failed to update wake mode")
        }
    }

    private fun shouldDisableAudioOffloadByDefault(): Boolean {
        return shouldDisableAudioOffloadByDefaultForDevice(
            manufacturer = Build.MANUFACTURER,
            brand = Build.BRAND,
            model = Build.MODEL,
            hardware = Build.HARDWARE,
            sdkInt = Build.VERSION.SDK_INT
        )
    }

    private fun disableAudioOffloadForSession(reason: String) {
        if (!audioOffloadEnabled) return
        if (transitionRunning) {
            Timber.tag("DualPlayerEngine").w("Skipping offload fallback during active transition. %s", reason)
            return
        }

        audioOffloadEnabled = false
        PerformanceMetrics.recordOffloadFallback(reason, SystemClock.elapsedRealtime())
        rebuildPlayersPreservingMasterState(
            logMessage = "Audio offload disabled for current session. $reason"
        )
    }

    /**
     * 禁用 audio offload（不重建播放器）。
     * 供"播完卡死看门狗"使用：歌曲已在末尾停滞（offload HAL 未发 EOS），
     * 直接停用 offload 并应用到现有播放器，避免重播时再次卡死；
     * 不重建播放器，防止时间线被清空导致 mini player 消失。
     */
    fun disableAudioOffloadWithoutRebuild() {
        if (!audioOffloadEnabled) return
        if (transitionRunning) {
            Timber.tag("DualPlayerEngine").w("Skipping offload disable during active transition.")
            return
        }
        audioOffloadEnabled = false
        val offloadPrefs = TrackSelectionParameters.AudioOffloadPreferences.Builder()
            .setAudioOffloadMode(TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED)
            .build()
        if (::playerA.isInitialized) {
            runCatching {
                playerA.trackSelectionParameters = playerA.trackSelectionParameters.buildUpon()
                    .setAudioOffloadPreferences(offloadPrefs)
                    .build()
            }
        }
        playerB?.let { aux ->
            runCatching {
                aux.trackSelectionParameters = aux.trackSelectionParameters.buildUpon()
                    .setAudioOffloadPreferences(offloadPrefs)
                    .build()
            }
        }
        PerformanceMetrics.recordOffloadFallback(
            "TrackEndWatchdog disabled offload (no rebuild)",
            SystemClock.elapsedRealtime()
        )
    }

    private fun rebuildPlayersPreservingMasterState(logMessage: String) {
        cancelAudioOffloadFallback()
        AdvancedPerformanceDiagnostics.recordEventIfEnabled(
            type = AdvancedPerformanceDiagnostics.EventTypes.PLAYBACK,
            name = "player_rebuild_start"
        ) {
            mapOf("reason" to logMessage)
        }

        val desiredPlayWhenReady = playerA.playWhenReady
        // Guard against snapshotting a position that landed during a bad early-startup seek
        // (e.g. an offload stall rebuild firing while the player is at a spurious offset).
        // Positions under 5s on first playback are more likely noise than intent.
        val positionMs = if (playerA.currentPosition > 5_000L) playerA.currentPosition else 0L
        val currentIndex = playerA.currentMediaItemIndex.coerceAtLeast(0)
        // Pre-sized ArrayList avoids the IntRange object and the extra copy produced by .map.
        val mediaItemCount = playerA.mediaItemCount
        val mediaItems = ArrayList<MediaItem>(mediaItemCount)
        for (i in 0 until mediaItemCount) mediaItems.add(playerA.getMediaItemAt(i))
        val repeatMode = playerA.repeatMode
        val shuffleMode = playerA.shuffleModeEnabled
        val volume = playerA.volume
        val pauseAtEnd = playerA.pauseAtEndOfMediaItems
        val playbackParameters: PlaybackParameters = playerA.playbackParameters

        removeMasterPlayerListeners(playerA)
        onPlayerAboutToBeReleasedListener?.invoke(playerA)
        playerA.release()
        playerB?.release()
        playerB = null

        playerA = buildPlayer()
        masterTransitionProcessor = pendingTransitionProcessor
        auxiliaryTransitionProcessor = null

        addMasterPlayerListeners(playerA)
        setPlayerVolume(playerA, volume)
        playerA.pauseAtEndOfMediaItems = pauseAtEnd
        playerA.playbackParameters = playbackParameters

        if (mediaItems.isNotEmpty()) {
            playerA.setMediaItems(mediaItems, currentIndex, positionMs)
            playerA.repeatMode = repeatMode
            playerA.shuffleModeEnabled = shuffleMode
            playerA.prepare()
            playerA.playWhenReady = desiredPlayWhenReady
            applyWakeModeForCurrentItem()
        }

        _activeAudioSessionId.value = playerA.audioSessionId
        onPlayerSwappedListeners.forEach { it(playerA) }

        // After rebuild: clear stale resolved URI cache to avoid using proxy URLs
        // from a previous server instance that might have a different port
        checkAndUpdateProxyPorts()
        clearAllResolvedCache()

        AdvancedPerformanceDiagnostics.recordEventIfEnabled(
            type = AdvancedPerformanceDiagnostics.EventTypes.PLAYBACK,
            name = "player_rebuild_end"
        ) {
            mapOf("audioSessionId" to playerA.audioSessionId.toString())
        }
        Timber.tag("DualPlayerEngine").d(logMessage)
    }

    /**
     * Checks whether any local proxy has restarted with a different port.
     * If so, returns true to signal that the resolved URI cache must be invalidated
     * for the affected scheme.
     */
    private fun checkAndUpdateProxyPorts(): Boolean {
        var anyChanged = false
        val currentNeteasePort = neteaseStreamProxy.getCurrentPort()
        if (lastKnownNeteasePort != 0 && currentNeteasePort != lastKnownNeteasePort) {
            Timber.tag("DualPlayerEngine").w("Netease proxy port changed: $lastKnownNeteasePort -> $currentNeteasePort. Clearing cached resolved URIs for netease://")
            anyChanged = true
        }
        lastKnownNeteasePort = currentNeteasePort

        val currentQqMusicPort = qqMusicStreamProxy.getCurrentPort()
        if (lastKnownQqMusicPort != 0 && currentQqMusicPort != lastKnownQqMusicPort) {
            Timber.tag("DualPlayerEngine").w("QQ Music proxy port changed: $lastKnownQqMusicPort -> $currentQqMusicPort. Clearing cached resolved URIs for qqmusic://")
            anyChanged = true
        }
        lastKnownQqMusicPort = currentQqMusicPort

        val currentNavidromePort = navidromeStreamProxy.getCurrentPort()
        if (lastKnownNavidromePort != 0 && currentNavidromePort != lastKnownNavidromePort) {
            anyChanged = true
        }
        lastKnownNavidromePort = currentNavidromePort

        val currentJellyfinPort = jellyfinStreamProxy.getCurrentPort()
        if (lastKnownJellyfinPort != 0 && currentJellyfinPort != lastKnownJellyfinPort) {
            anyChanged = true
        }
        lastKnownJellyfinPort = currentJellyfinPort

        return anyChanged
    }

    /**
     * Returns true if the given URI points to 127.0.0.1 but the port doesn't
     * match the current proxy port, or if any proxy has restarted.
     */
    private fun isLocalhostProxyUriStale(uri: Uri): Boolean {
        if (uri.host != "127.0.0.1") return false
        val port = uri.port
        if (port <= 0) return false
        return (lastKnownNeteasePort != 0 && port != lastKnownNeteasePort) ||
                (lastKnownQqMusicPort != 0 && port != lastKnownQqMusicPort) ||
                (lastKnownNavidromePort != 0 && port != lastKnownNavidromePort) ||
                (lastKnownJellyfinPort != 0 && port != lastKnownJellyfinPort)
    }

    private fun invalidateResolvedCacheForScheme(originalUriString: String) {
        try {
            val scheme = android.net.Uri.parse(originalUriString).scheme
            if (scheme != null) {
                val snapshot = resolvedUriCache.snapshot()
                val keysToRemove = mutableListOf<String>()
                for (key in snapshot.keys) {
                    if (key.startsWith(scheme)) {
                        keysToRemove.add(key)
                    }
                }
                for (key in keysToRemove) {
                    resolvedUriCache.remove(key)
                }
                if (keysToRemove.isNotEmpty()) {
                    Timber.tag("DualPlayerEngine").d("Invalidated ${keysToRemove.size} cached URIs for scheme $scheme")
                }
            }
        } catch (e: Exception) {
            Timber.tag("DualPlayerEngine").w(e, "Error invalidating resolved cache")
        }
    }

    private fun clearAllResolvedCache() {
        try {
            resolvedUriCache.evictAll()
            Timber.tag("DualPlayerEngine").d("Cleared all resolved URI cache")
        } catch (e: Exception) {
            // ignore
        }
    }

    /** 清空各流媒体代理内部的 URL 缓存（15 分钟 TTL），防止失效直链被反复复用 */
    private fun invalidateProxyStreamCaches() {
        runCatching { neteaseStreamProxy.invalidateAll() }
        runCatching { qqMusicStreamProxy.invalidateAll() }
        runCatching { navidromeStreamProxy.invalidateAll() }
        runCatching { jellyfinStreamProxy.invalidateAll() }
    }

    /**
     * Soulseek 流出错：会话还在（peer 短暂停顿、客户端正在续传）就带退避原地重试，
     * 同一条 URL、位置保留；会话已经没了（对端离线 / 被取消）就直接交给 UI 提示，不做无谓重试。
     */
    private fun handleSoulseekStreamError(
        player: ExoPlayer,
        mediaId: String,
        failingUriString: String,
        retries: Int,
        wasPlaying: Boolean,
    ) {
        val sessionAlive = SoulseekStreamProxy.canServe(failingUriString)
        if (!sessionAlive || retries >= MAX_RETRIES_PER_ITEM - 1) {
            Timber.tag("DualPlayerEngine").w(
                "Soulseek stream failed for %s (sessionAlive=%s, retries=%d) — giving up",
                mediaId,
                sessionAlive,
                retries
            )
            mediaItemRetryCount.remove(mediaId)
            return
        }
        mediaItemRetryCount[mediaId] = retries + 1
        Timber.tag("DualPlayerEngine").w(
            "Soulseek stream stalled for %s — re-preparing in %dms (retry %d)",
            mediaId,
            SOULSEEK_RETRY_BACKOFF_MS * (retries + 1),
            retries + 1
        )
        scope.launch(Dispatchers.Main) {
            delay(SOULSEEK_RETRY_BACKOFF_MS * (retries + 1))
            if (player.currentMediaItem?.mediaId != mediaId) return@launch
            if (!SoulseekStreamProxy.canServe(failingUriString)) return@launch
            runCatching {
                player.prepare()
                if (wasPlaying) player.playWhenReady = true
            }.onFailure { Timber.tag("DualPlayerEngine").w(it, "Soulseek re-prepare failed for %s", mediaId) }
        }
    }

    private fun isLocalhostProxyConnectionError(error: androidx.media3.common.PlaybackException): Boolean {
        if (error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
            error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_UNSPECIFIED) {
            var cause: Throwable? = error.cause
            while (cause != null) {
                val msg = cause.message ?: ""
                if (msg.contains("127.0.0.1") ||
                    msg.contains("localhost") ||
                    cause is java.net.ConnectException ||
                    cause is java.net.SocketException) {
                    return true
                }
                cause = cause.cause
            }
        }
        return false
    }

    /**
     * Error recovery handler: called from the player's onPlayerError.
     * Invalidates stale cache entries and attempts to re-prepare the same
     * media item with fresh URL resolution.
     */
    private fun tryRecoverFromError(
        player: ExoPlayer,
        error: androidx.media3.common.PlaybackException,
        wasPlaying: Boolean
    ) {
        val failingItem = player.currentMediaItem ?: return
        val failingUri = failingItem.localConfiguration?.uri ?: return
        val failingUriString = failingUri.toString()

        // 🔍 错误恢复定位日志
        android.util.Log.d(
            "LxPlayer",
            "=== 播放错误恢复 tryRecoverFromError: errorCode=${error.errorCode} " +
                "uri=$failingUriString pos=${player.currentPosition}ms dur=${player.duration}ms " +
                "state=${player.playbackState} repeat=${player.repeatMode} " +
                "next=${player.hasNextMediaItem()} wasPlaying=$wasPlaying " +
                // ⚡ 带上根因链：ERROR_CODE_UNSPECIFIED 的顶层文案是 "Unexpected runtime error"，
                //    不看 cause 无法定位（解码器 / 音频输出 / 自定义 AudioProcessor）。
                "cause=${generateSequence(error.cause) { it.cause }.joinToString(" <- ") { it.javaClass.simpleName + "(" + it.message + ")" }} ==="
        )

        // Track retries per item to prevent infinite loops
        val mediaId = failingItem.mediaId
        // Live radio streams reconnect on any transient network/codec reset; handle them
        // before the generic timeout / max-retry paths so playback never stops or shows an error.
        if (mediaId.startsWith("radio://")) {
            triggerRadioRecovery(mediaId)
            return
        }
        val retries = mediaItemRetryCount.getOrDefault(mediaId, 0)
        if (retries >= MAX_RETRIES_PER_ITEM) {
            Timber.tag("DualPlayerEngine").e("Max retries ($MAX_RETRIES_PER_ITEM) reached for $mediaId. Skipping.")
            mediaItemRetryCount.remove(mediaId)
            // Auto-advance to next track
            if (player.hasNextMediaItem()) {
                try {
                    player.seekToNextMediaItem()
                    player.prepare()
                    if (wasPlaying) player.playWhenReady = true
                } catch (e: Exception) {
                    Timber.tag("DualPlayerEngine").w(e, "Failed to seek to next track")
                }
            }
            return
        }

        // Handle StuckPlayerException (ERROR_CODE_TIMEOUT): the audio offload HAL
        // reported STATE_READY + isPlaying=true but the position never advanced for
        // 10 s, so Media3's built-in StuckPlayerDetector killed the player. The
        // custom offload fallback (scheduleAudioOffloadFallbackIfNeeded) only
        // catches BUFFERING stalls (!isPlaying) and misses this case. Recovery:
        // disable offload for the session and rebuild — the rebuilt player resumes
        // from the saved position on the non-offload PCM path.
        if (error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_TIMEOUT) {
            mediaItemRetryCount[mediaId] = retries + 1
            // ⚡ 修复"单曲播完卡死"：歌曲实际已播完，但 offload HAL 未向 ExoPlayer
            // 发 EOS，播放器停留在 READY + playWhenReady=true、位置不再前进，10s 后
            // 被 StuckPlayerDetector 抛出 StuckPlayerException。此前恢复逻辑会重建/
            // 清空播放器时间线 → onMediaItemTransition(null) → PlayerViewModel 清空
            // currentSong → mini player 消失。队尾且已到末尾时直接视为"自然播完"：
            // 暂停并保留时间线（不重建播放器），避免 mini player 消失。
            val durationMs = player.duration
            val positionMs = player.currentPosition
            val nearTrackEnd = durationMs > 0 && positionMs >= durationMs - 2000L
            // ⚡ 修复"无法自动下一首"（治本）：代理/边下边播流时长未知（duration = -1，
            // 上游无 Content-Length 走 chunked），nearTrackEnd 永远 false → 播完卡死 10s
            // 后只会走 rebuild → 位置被重置 → "回到歌曲开头"，永远切不了歌。
            // StuckPlayerException 的本质是位置 10s 无进展 = 播放已结束/彻底卡死，
            // 此时无论时长是否已知都应按 repeatMode 模拟"自然播完"切歌。
            val stuckAtUnknownDuration = durationMs <= 0L
            // ⚡ 修复"开启列表循环仍播完就暂停 / 回到歌曲开头"：只要位置已到曲尾，
            // 就说明歌曲实际已播完但 EOS 未送达（HAL 未发）→ 直接按 repeatMode
            // 模拟"自然播完"。此前还要求 atEndOfQueue（!hasNextMediaItem()），但
            // REPEAT_MODE_ALL 下队尾 hasNextMediaItem() 恒为 true（自动回绕到第一首），
            // 导致循环模式永远进不了此分支 → 落入 rebuild → 位置被重置 → "回到开头"。
            if (nearTrackEnd || stuckAtUnknownDuration) {
                // ⚡ 修复"开启列表循环仍播完就暂停"：歌曲在队尾实际已播完，但 ExoPlayer
                // 未收到 EOS（HAL 未发）→ 位置冻结 → 10s 后被 StuckPlayerDetector 判死。
                // 此前的恢复逻辑一律暂停，无视用户开启的列表循环/单曲循环 →
                // 必须按 repeatMode 模拟"自然播完"后的行为（见 simulateNaturalTrackEnd）：
                //   REPEAT_MODE_ALL → 跳下一首（队尾自动回到第一首）并继续播放
                //   REPEAT_MODE_ONE → 从头重播同一首并继续播放
                //   REPEAT_MODE_OFF → 列表播完，暂停（保留时间线，避免 mini player 消失）
                Timber.tag("DualPlayerEngine").w(
                    "StuckPlayerException at track end (mediaId=$mediaId, repeatMode=${player.repeatMode}) — simulating natural completion"
                )
                // 确保不因 pauseAtEnd 残留而"播完暂停不切歌"
                setPauseAtEndOfMediaItems(false)
                simulateNaturalTrackEnd()
                return
            }
            if (audioOffloadEnabled) {
                Timber.tag("DualPlayerEngine").w(
                    "StuckPlayerException for %s — disabling audio offload and rebuilding player",
                    mediaId
                )
                disableAudioOffloadForSession(
                    reason = "StuckPlayerException: player stuck with no progress (offload HAL stall)"
                )
            } else {
                // Offload already disabled (e.g. AAudio backend) but still stuck.
                // ⚡ 此前的 re-prepare 会复用同一条 native 管线（AAudio 流/解析后的 URL），
                // 对"流已停滞/断连/URL 失效"的场景无法真正恢复 → 改为整体重建播放器：
                // 全新的 AudioSink（全新 AAudio 流）+ 重新解析 URL + 重放同一队列。
                Timber.tag("DualPlayerEngine").w(
                    "StuckPlayerException for %s with offload already disabled — full player rebuild",
                    mediaId
                )
                if (transitionRunning) {
                    // 过渡中不重建，退化为普通 re-prepare，避免干扰 playerB
                    try {
                        val currentIndex = player.currentMediaItemIndex
                        val currentPosition = player.currentPosition
                        player.stop()
                        player.clearMediaItems()
                        val snapshot = ensureQueueSnapshot()
                        if (snapshot.isNotEmpty()) {
                            player.setMediaItems(snapshot, currentIndex, currentPosition)
                            player.prepare()
                            if (wasPlaying) player.playWhenReady = true
                        }
                    } catch (e: Exception) {
                        Timber.tag("DualPlayerEngine").w(e, "Re-prepare failed for %s after stuck player", mediaId)
                    }
                } else {
                    runCatching {
                        rebuildPlayersPreservingMasterState(
                            logMessage = "StuckPlayerException: player stuck with no progress (offload disabled) — rebuilt player for $mediaId"
                        )
                    }.onFailure { e ->
                        Timber.tag("DualPlayerEngine").w(e, "Full rebuild failed for %s after stuck player", mediaId)
                    }
                }
            }
            return
        }

        // Soulseek（P2P）流：地址永远是本机代理，出错只可能是 peer 断开 / 排队 / 超时。
        // 清 URL 缓存、重置各音源的代理端口对它毫无意义，只会拖慢其它在线音源。
        if (SoulseekStreamProxy.isSoulseekUrl(failingUriString)) {
            handleSoulseekStreamError(player, mediaId, failingUriString, retries, wasPlaying)
            return
        }

        // Check if this is a localhost proxy connection error (most common failure)
        val isProxyError = isLocalhostProxyConnectionError(error) || failingUri.host == "127.0.0.1"

        if (isProxyError) {
            Timber.tag("DualPlayerEngine").w("Proxy connection error for $mediaId. Attempting recovery (retry ${retries + 1}).")

            // Invalidate cache for the failing URI and its scheme
            resolvedUriCache.remove(failingUriString)
            // Also clear cache for the original scheme (e.g., "netease://")
            // We need to find the original URI - stored in mediaId or extras
            // But we don't have the original netease:// URI here; the mediaItem
            // already has the resolved proxy URL. So invalidate the entire
            // proxy cache and force re-resolution.
            clearAllResolvedCache()
            invalidateProxyStreamCaches()

            // Also reset proxy state so ports are re-detected
            lastKnownNeteasePort = 0
            lastKnownQqMusicPort = 0
            lastKnownNavidromePort = 0
            lastKnownJellyfinPort = 0
            lastKnownGDrivePort = 0
            lastKnownTelegramPort = 0

            mediaItemRetryCount[mediaId] = retries + 1

            // Re-prepare the same item - the resolver will be invoked again
            // and will get fresh proxy URLs.
            val currentIndex = player.currentMediaItemIndex
            val currentPosition = player.currentPosition
            try {
                // ⚡ 必须先取快照再 stop/clear：clearMediaItems 后时间线为空，
                //    ensureQueueSnapshot() 会刷新成空列表导致重试落空。
                val snapshot = ensureQueueSnapshot()
                player.stop()
                player.clearMediaItems()
                // Rebuild the media items from the queue snapshot, so URL
                // resolution runs again
                if (snapshot.isNotEmpty()) {
                    player.setMediaItems(snapshot, currentIndex, currentPosition)
                    player.prepare()
                    if (wasPlaying) player.playWhenReady = true
                    Timber.tag("DualPlayerEngine").d("Recovery: re-prepared queue at index $currentIndex")
                }
            } catch (e: Exception) {
                Timber.tag("DualPlayerEngine").w(e, "Recovery failed for $mediaId")
                // Final fallback: try next track
                if (player.hasNextMediaItem()) {
                    try {
                        player.seekToNextMediaItem()
                        player.prepare()
                        if (wasPlaying) player.playWhenReady = true
                    } catch (ex: Exception) {
                        Timber.tag("DualPlayerEngine").w(ex, "Fallback also failed")
                    }
                }
            }
        } else {
            // Non-proxy error: still try next track if retries exhausted
            mediaItemRetryCount[mediaId] = retries + 1
            Timber.tag("DualPlayerEngine").w("Playback error for $mediaId (non-proxy). errorCode=${error.errorCode}")

            // 漫游歌曲（roaming_ 前缀）播放失败时重新解析 URL 并原地重放。
            // 走完整解析链：lxJsEngine → neteaseStreamProxy 兜底（与 ResolvingDataSource
            // 路径一致），避免 lxJsEngine 单点失败就直接跳歌。
            if (mediaId.startsWith("roaming_") && retries < MAX_RETRIES_PER_ITEM - 1) {
                val numericId = mediaId.removePrefix("roaming_").toLongOrNull()
                if (numericId != null) {
                    val wasPlayingBefore = wasPlaying
                    // 清除过期的缓存条目和代理缓存，确保拿到新鲜直链
                    val neteaseUri = "netease://$numericId"
                    resolvedUriCache.remove(neteaseUri)
                    invalidateProxyStreamCaches()
                    scope.launch(Dispatchers.Main) {
                        val freshUri = withContext(Dispatchers.IO) {
                            try {
                                resolveNeteaseUriAsync(neteaseUri)
                            } catch (t: Throwable) {
                                Timber.tag("DualPlayerEngine").w(t, "Roaming re-resolve failed for $mediaId")
                                null
                            }
                        }
                        if (freshUri == null || freshUri.toString() == neteaseUri || !::playerA.isInitialized) {
                            // 全链路解析失败 → 跳到下一首
                            runCatching {
                                if (player.hasNextMediaItem()) {
                                    player.seekToNextMediaItem()
                                    player.prepare()
                                    if (wasPlayingBefore) player.playWhenReady = true
                                }
                            }
                            return@launch
                        }
                        if (playerA.currentMediaItem?.mediaId != mediaId) return@launch
                        try {
                            val currentIndex = player.currentMediaItemIndex
                            val currentPosition = player.currentPosition
                            val newItem = player.currentMediaItem
                                ?.buildUpon()?.setUri(freshUri)?.build()
                            if (newItem != null) {
                                // ⚡ 必须先取快照再 stop/clear：clearMediaItems 后时间线为空，
                                //    ensureQueueSnapshot() 会刷新成空列表导致重试落空。
                                val snapshot = ensureQueueSnapshot().map { item ->
                                    if (item.mediaId == mediaId) newItem else item
                                }
                                player.stop()
                                player.clearMediaItems()
                                if (snapshot.isNotEmpty()) {
                                    player.setMediaItems(snapshot, currentIndex, currentPosition)
                                    player.prepare()
                                    if (wasPlayingBefore) player.playWhenReady = true
                                    Timber.tag("DualPlayerEngine").d(
                                        "Roaming: re-resolved fresh URL and re-prepared $mediaId"
                                    )
                                }
                            }
                        } catch (e: Exception) {
                            Timber.tag("DualPlayerEngine").w(e, "Roaming re-resolve re-prepare failed for $mediaId")
                        }
                    }
                    return
                }
            }

            // 广播电台重试机制：http(s) 直播流断流/失败时按退避策略自动重连
            if (mediaId.startsWith("radio://")) {
                triggerRadioRecovery(mediaId)
                return
            }

            // ⚡ 在线歌曲（落雪搜索/收藏等已保存到数据库的云端歌曲）：
            //    MediaItem 里是一次性的 http(s) 直链（带签名会过期 / CDN 限流间歇失败），
            //    对同一条直链重试必然再次失败。从数据库找回可重新解析的
            //    netease:// / cloud://lx/ URI，重新解析出新鲜直链后原地重放，
            //    解析不出再交给 MAX_RETRIES 逻辑跳歌。修复"Source error 后歌曲直接停止"。
            val dbSongId = mediaId.toLongOrNull()
            if (dbSongId != null && retries < MAX_RETRIES_PER_ITEM - 1) {
                val wasPlayingBefore = wasPlaying
                scope.launch(Dispatchers.Main) {
                    // ⚡ 错误恢复（对齐落雪 isRefresh）：重新解析前清掉代理缓存 + 已解析
                    //    URI 缓存 + 落雪直链持久化缓存，确保拿到新鲜直链而不是同一条失效 URL
                    invalidateResolvedCaches()
                    val freshItem = withContext(Dispatchers.IO) {
                        runCatching {
                            val dbSong = musicRepository.getSong(dbSongId.toString()).first()
                            val cloudUri = dbSong?.contentUriString?.takeIf {
                                it.startsWith("netease://") || it.startsWith("cloud://")
                            } ?: return@runCatching null
                            val candidate = failingItem.buildUpon().setUri(Uri.parse(cloudUri)).build()
                            // resolveMediaItem -> resolveCloudUri：落雪引擎/内置源重新解析一条新直链
                            resolveMediaItem(candidate)
                        }.getOrNull()
                    }
                    if (freshItem == null) return@launch
                    if (player.currentMediaItem?.mediaId != mediaId) return@launch
                    try {
                        // ⚡ 必须先取快照再 stop/clear：clearMediaItems 后 player 时间线
                        //    变为空，此时 ensureQueueSnapshot() 会刷新成空列表导致重试落空。
                        val currentIndex = player.currentMediaItemIndex
                        val currentPosition = player.currentPosition
                        val snapshot = ensureQueueSnapshot().map { item ->
                            if (item.mediaId == mediaId) freshItem else item
                        }
                        player.stop()
                        player.clearMediaItems()
                        if (snapshot.isNotEmpty()) {
                            player.setMediaItems(snapshot, currentIndex, currentPosition)
                            player.prepare()
                            if (wasPlayingBefore) player.playWhenReady = true
                            Timber.tag("DualPlayerEngine").d(
                                "Cloud song: re-resolved fresh URL and re-prepared $mediaId"
                            )
                        }
                    } catch (e: Exception) {
                        Timber.tag("DualPlayerEngine").w(e, "Cloud song re-resolve re-prepare failed for $mediaId")
                    }
                }
                return
            }
        }
    }

    /**
     * Returns a [DefaultLoadControl] tuned to the device's RAM tier.
     *
     * Low-RAM devices ([ActivityManager.isLowRamDevice]) receive halved buffer ceilings
     * to prevent memory pressure when both players co-exist during a crossfade.
     * [bufferForPlaybackMs] is set to ExoPlayer's documented default of 2 500 ms on both
     * tiers — the previous value of 5 000 ms doubled first-audio latency with no benefit.
     * [bufferForPlaybackAfterRebufferMs] is raised to 7 000 ms so that after a buffer
     * underrun (common with network radio streams under jitter) playback resumes only
     * once a comfortable margin is re-buffered, reducing recovery-time clicks/pops.
     */
    private fun buildAdaptiveLoadControl(): DefaultLoadControl {
        val isLowRam = (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager)
            .isLowRamDevice
        // setPrioritizeTimeOverSizeThresholds(true): instructs ExoPlayer to use buffered
        // *duration* (not buffered *bytes*) as the criterion for deciding when to start
        // playback and when to stop buffering. This is required for correct behaviour with
        // high-bitrate and lossless formats (FLAC, hi-res ALAC, WAV) where a short byte
        // window would be exhausted almost immediately, causing repeated rebuffering.
        // Without this flag ExoPlayer falls back to a default byte threshold that was
        // designed for typical compressed audio (~128–320 kbps) and will underperform on
        // files with bitrates above ~1 Mbps.
        return if (isLowRam) {
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    /* minBufferMs                      */ 15_000,
                    /* maxBufferMs                      */ 30_000,
                    /* bufferForPlaybackMs              */  2_500,
                    /* bufferForPlaybackAfterRebufferMs */  7_000
                )
                .setPrioritizeTimeOverSizeThresholds(true)
                .build()
        } else {
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    /* minBufferMs                      */ 30_000,
                    /* maxBufferMs                      */ 60_000,
                    /* bufferForPlaybackMs              */  2_500,
                    /* bufferForPlaybackAfterRebufferMs */  7_000
                )
                .setPrioritizeTimeOverSizeThresholds(true)
                .build()
        }
    }

    private fun buildPlayer(): ExoPlayer {
        val mediaCodecSelector = MediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
            val decoderInfos = MediaCodecSelector.DEFAULT.getDecoderInfos(
                mimeType,
                requiresSecureDecoder,
                requiresTunnelingDecoder
            )

            AudioDecoderPolicy.selectPlatformDecoders(mimeType, decoderInfos)
        }
        // 智能过渡 DSP：每次建播放器都新建一条（A / B 各自独立），
        // 由 initialize / getOrCreateAuxiliaryPlayer / rebuild 认领到 master / auxiliary 字段。
        val transitionProcessor = TransitionAudioProcessor()
        pendingTransitionProcessor = transitionProcessor
        val renderersFactory = object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioOutputPlaybackParams: Boolean
            ): AudioSink {
                // ⚡ USB 独占：优先直写 DAC（ForwardingAudioSink 包装），
                //   未激活时完全委托系统 AudioTrack，行为不变。
                val usbExclusive = audioEngineSettings.usbExclusiveModeEnabled.value &&
                    com.theveloper.pixelplay.data.service.usb.UsbAudioOutput.isActive()
                val baseSink = if (usbExclusive) {
                    // bit-perfect 路径：只保留频谱采集（透传），旁路 192k 限制、
                    // 环绕下混与自定义 DSP；音量在 native 侧 0 dB 透传。
                    DefaultAudioSink.Builder(context)
                        .setEnableFloatOutput(effectiveFloatOutput)
                        .setEnableAudioOutputPlaybackParameters(false)
                        .setAudioProcessorChain(
                            DefaultAudioSink.DefaultAudioProcessorChain(
                                audioVisualizer.createProcessor()
                            )
                        )
                        .build()
                } else {
                    DefaultAudioSink.Builder(context)
                        .setEnableFloatOutput(effectiveFloatOutput)
                        .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
                        .setAudioProcessorChain(
                            DefaultAudioSink.DefaultAudioProcessorChain(
                                HiResSampleRateCapAudioProcessor(),
                                SurroundDownmixProcessor { surroundDownmixLevel },
                                com.theveloper.pixelplay.data.service.audioengine.HiFiEngineAudioProcessor { advancedEffectsController.dspSettings }.also {
                                    hiFiEngineProcessor = it
                                    it.applyCrossfeed(crossfeedEnabled, crossfeedLevel, crossfeedMode)
                                    audioProcessorProvider.registerProcessor(it)
                                },
                                // ⚡ 智能过渡 DSP：无锁参数直通/分频/效果，未过渡时完全直通
                                transitionProcessor,
                                // ⚡ 频谱采集：透传但偷看 PCM，供 Glyph Matrix 可视化驱动（不改声音）
                                audioVisualizer.createProcessor()
                            )
                        )
                        .build()
                }
                val wrappedSink = com.theveloper.pixelplay.data.service.audioengine.DirectUsbAudioSink(
                    baseSink,
                    preferredOutputBytes = {
                        (audioEngineSettings.usbOutputBitDepth.value.bits / 8).coerceIn(2, 4)
                    },
                )
                return VisualizerAudioSink(wrappedSink, visualizerTap.newPlayerTap())
            }

            override fun buildVideoRenderers(
                context: Context,
                extensionRendererMode: Int,
                mediaCodecSelector: MediaCodecSelector,
                enableDecoderFallback: Boolean,
                eventHandler: android.os.Handler,
                eventListener: androidx.media3.exoplayer.video.VideoRendererEventListener,
                allowedVideoJoiningTimeMs: Long,
                out: ArrayList<Renderer>
            ) {
                // Audio-only player: skip video renderers to save memory and "renderers" count.
            }

            override fun buildTextRenderers(
                context: Context,
                eventListener: androidx.media3.exoplayer.text.TextOutput,
                outputLooper: android.os.Looper,
                extensionRendererMode: Int,
                out: ArrayList<Renderer>
            ) {
                // Audio-only player: skip text renderers.
            }

            override fun buildCameraMotionRenderers(
                context: Context,
                extensionRendererMode: Int,
                out: ArrayList<Renderer>
            ) {
                // Audio-only player: skip camera motion renderers.
            }
        }.setEnableAudioFloatOutput(effectiveFloatOutput)
         .setMediaCodecSelector(mediaCodecSelector)
         .setEnableDecoderFallback(true)
         .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)

        val audioAttributes = Media3AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setUsage(C.USAGE_MEDIA)
            .build()
            
        val resolver = object : ResolvingDataSource.Resolver {
            override fun resolveDataSpec(dataSpec: DataSpec): DataSpec {
                val uri = dataSpec.uri
                val scheme = uri.scheme
                // ⚡ 已有人声分离结果的歌曲：哪怕队列项是分离前创建的旧 MediaItem（原 URI），
                //    打开数据源时也重映射到实时混音流 stimmix://{jobId}
                if (scheme != com.theveloper.pixelplay.data.ai.ondevice.separation.StemMixRegistry.SCHEME) {
                    val mixUri = com.theveloper.pixelplay.data.ai.ondevice.separation.StemMixRegistry
                        .mixUriForOriginalUri(uri.toString())
                    if (mixUri != null) {
                        Timber.tag("DualPlayerEngine").d("StemMix remap %s -> %s", uri, mixUri)
                        return dataSpec.buildUpon().setUri(Uri.parse(mixUri)).build()
                    }
                }
                if (scheme in CLOUD_PROXY_SCHEMES) {
                    val originalUri = uri.toString()
                    val cached = getFreshResolvedUri(originalUri)
                    if (cached != null) {
                        // Validate: cached URI pointing to 127.0.0.1 must match current proxy port
                        if (cached.host == "127.0.0.1" && isLocalhostProxyUriStale(cached)) {
                            Timber.tag("DualPlayerEngine").w(
                                "Stale cached proxy URI detected (port ${cached.port} != current). Forcing re-resolution."
                            )
                            resolvedUriCache.remove(originalUri)
                        } else {
                            return dataSpec.buildUpon().setUri(cached).build()
                        }
                    }
                    val resolvedNow = runBlocking(Dispatchers.IO) {
                        try {
                            when (scheme) {
                                "netease" -> {
                                    // ⚡ 与 resolveCloudUri 一致：只在落雪 JS wy 源取链
                                    resolveNeteaseUriAsync(originalUri)
                                }
                                "qqmusic" -> {
                                    // 与 resolveCloudUri 走同一条三级解析链（官方代理+vkey /
                                    // 落雪 tx 源 / 内置源官方接口），避免数据源层只走代理
                                    // 导致上游不可用时必然 404。
                                    resolveQqMusicUriAsync(originalUri)
                                }
                                "telegram" -> {
                                    telegramRepo.resolveTelegramUri(originalUri)?.first
                                        ?.let { telegramStreamProxy -> Uri.parse(telegramStreamProxy.toString()) }
                                }
                                "bilibili" -> {
                                    // 兜底：历史/通知等路径若未预解析，数据源层重新解析最新播放地址
                                    resolveBilibiliUri(Uri.parse(originalUri))
                                }
                                "kgaudio" -> {
                                    // 兜底：听书章节若未预解析，数据源层直接调酷狗官方 /v5/url
                                    resolveKugouAudioUriAsync(originalUri)
                                }
                                "cloud" -> {
                                    // 搜索队列中的其余歌曲是 cloud://lx 占位，预解析错过/过期时
                                    // 必须在数据源层解析，否则下一曲会以 cloud:// 直接打开而失败/无声。
                                    resolveCloudLxUriAsync(originalUri)
                                }
                                "navidrome" -> resolveNavidromeUriAsync(originalUri)
                                "jellyfin" -> resolveJellyfinUriAsync(originalUri)
                                "gdrive" -> resolveGDriveUriAsync(originalUri)
                                else -> null
                            }
                        } catch (e: Exception) {
                            Timber.tag("DualPlayerEngine").w(e, "Failed to resolve cloud URI: $originalUri")
                            null
                        }
                    }
                    if (resolvedNow != null && resolvedNow.toString().isNotBlank()) {
                        putResolvedUri(originalUri, resolvedNow)
                        return dataSpec.buildUpon().setUri(resolvedNow).build()
                    }
                    Timber.tag("DualPlayerEngine").w(
                        "Cloud URI $scheme:$originalUri could not be resolved — playback may fail"
                    )
                }
                return dataSpec
            }
        }

        val playbackHttpClient = okHttpClient.newBuilder()
            .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
            .build()
        val okHttpDataSourceFactory = androidx.media3.datasource.okhttp.OkHttpDataSource.Factory(playbackHttpClient)
            .setUserAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
            .apply {
                setTransferListener(object : androidx.media3.datasource.TransferListener {
                    override fun onTransferInitializing(source: androidx.media3.datasource.DataSource, dataSpec: DataSpec, isNetwork: Boolean) {
                        android.util.Log.d("LxTransfer", "onTransferInitializing: ${dataSpec.uri.host}, isNetwork=$isNetwork")
                    }
                    override fun onTransferStart(source: androidx.media3.datasource.DataSource, dataSpec: DataSpec, isNetwork: Boolean) {
                        android.util.Log.d("LxTransfer", "onTransferStart: ${dataSpec.uri.host}, isNetwork=$isNetwork")
                    }
                    override fun onBytesTransferred(source: androidx.media3.datasource.DataSource, dataSpec: DataSpec, isNetwork: Boolean, bytesTransferred: Int) {
                        // too verbose, skip
                    }
                    override fun onTransferEnd(source: androidx.media3.datasource.DataSource, dataSpec: DataSpec, isNetwork: Boolean) {
                        android.util.Log.d("LxTransfer", "onTransferEnd: ${dataSpec.uri.host}")
                    }
                })
            }
        val dataSourceFactory = DefaultDataSource.Factory(context, okHttpDataSourceFactory)
        // 分离后的混音播放：stimmix://{jobId} 由 StemMixDataSource 实时混出 WAV 流，其余 URI 走原数据源链
        val routedDataSourceFactory =
            com.theveloper.pixelplay.data.ai.ondevice.separation.StemMixRoutingDataSourceFactory(dataSourceFactory)
        val resolvingFactory = ResolvingDataSource.Factory(routedDataSourceFactory, resolver)
        val usbDirectMode = audioEngineSettings.usbExclusiveModeEnabled.value
        // DoP 需要 DAC 至少支持 DSD64 对应的 176.4 kHz；能力不足时保持原有 DSD→PCM 解码。
        val dopCapable = usbDirectMode &&
            com.theveloper.pixelplay.data.service.usb.UsbAudioOutput.isActive() &&
            (com.theveloper.pixelplay.data.service.usb.UsbAudioOutput.getCapabilities()
                ?.sampleRates?.maxOrNull() ?: 0) >= 176_400
        // USB 直写时可播放 DSD（DoP）：DFF 若先被 WavConversionDataSource 转成 PCM
        // 就再也拿不到原始 DSD 位流，所以独占时跳过这层包装（WAV 由默认提取器处理）。
        val mediaDataSourceFactory = if (dopCapable) {
            resolvingFactory
        } else {
            com.theveloper.pixelplay.utils.WavConversionDataSource.Factory(context, resolvingFactory)
        }
        val baseExtractorsFactory = DefaultExtractorsFactory()
            // FLAG_WORKAROUND_IGNORE_EDIT_LISTS intentionally removed: it breaks Opus files
            // by discarding the edit list that encodes the pre-skip (encoder delay), causing
            // ExoPlayer to seek ~44-52s into the track on first playback.
            // FLAG_ENABLE_CONSTANT_BITRATE_SEEKING (not _ALWAYS): fallback-only CBR seeking
            // so VBR MP3s with proper Xing/VBRI headers still use their seek table and land
            // on the exact frame instead of jumping ±30 s on a VBR file.
            .setMp3ExtractorFlags(Mp3Extractor.FLAG_ENABLE_CONSTANT_BITRATE_SEEKING)
            .setFlacExtractorFlags(FlacExtractor.FLAG_DISABLE_ID3_METADATA)
        val extractorsFactory = if (dopCapable) {
            com.theveloper.pixelplay.data.dsd.DsdDopExtractors.factory(baseExtractorsFactory)
        } else {
            baseExtractorsFactory
        }

        val loadControl = com.theveloper.pixelplay.data.ai.ondevice.separation.StemMixLoadControl(
            buildAdaptiveLoadControl()
        )

        return ExoPlayer.Builder(context, renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(mediaDataSourceFactory, extractorsFactory))
            .setLoadControl(loadControl)
            .build().apply {
            setAudioAttributes(audioAttributes, false)
            val offloadPreferences = TrackSelectionParameters.AudioOffloadPreferences.Builder()
                .setAudioOffloadMode(
                    if (audioOffloadEnabled && !streamingModeEnabled && !visualizerActive && !advancedEffectsActive &&
                        !audioEngineSettings.usbExclusiveModeEnabled.value
                    ) {
                        TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED
                    } else {
                        TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED
                    }
                )
                .build()
            trackSelectionParameters = trackSelectionParameters.buildUpon()
                .setAudioOffloadPreferences(offloadPreferences)
                .build()
            setHandleAudioBecomingNoisy(true)
            skipSilenceEnabled = this@DualPlayerEngine.skipSilenceEnabled
            setWakeMode(C.WAKE_MODE_LOCAL)
            preferredAudioDevice?.let { setPreferredAudioDevice(it) }
            playWhenReady = false
            addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    val stateName = when (playbackState) {
                        Player.STATE_IDLE -> "STATE_IDLE"
                        Player.STATE_BUFFERING -> "STATE_BUFFERING"
                        Player.STATE_READY -> "STATE_READY"
                        Player.STATE_ENDED -> "STATE_ENDED"
                        else -> "STATE_$playbackState"
                    }
                    android.util.Log.d("LxPlayer", "=== onPlaybackStateChanged: $stateName ===")
                }
                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                    android.util.Log.d("LxPlayer", "onPlayWhenReadyChanged: playWhenReady=$playWhenReady, reason=$reason")
                }
                override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                    val failingPlayer: ExoPlayer = this@apply
                    // ⚡ 只有主播放器的错误才走恢复。副播放器只用来预载下一首，它加载失败很常见
                    //    （在线流 / 云歌曲），旧实现一律按 playerA 去恢复，等于 stop/clear
                    //    正在播放的主播放器。
                    val isMaster = this@DualPlayerEngine::playerA.isInitialized && failingPlayer === playerA
                    if (!isMaster) {
                        Timber.tag("DualPlayerEngine").w(
                            "Auxiliary player error (%s: %s) — dropping the preload, master untouched",
                            error.errorCodeName,
                            error.message
                        )
                        this@DualPlayerEngine.scope.launch(Dispatchers.Main) {
                            this@DualPlayerEngine.cancelNext()
                        }
                        return
                    }
                    android.util.Log.e("LxPlayer", "=== PLAYER ERROR ===")
                    android.util.Log.e("LxPlayer", "errorCode: ${error.errorCode}")
                    android.util.Log.e("LxPlayer", "errorCodeName: ${error.errorCodeName}")
                    android.util.Log.e("LxPlayer", "message: ${error.message}")
                    android.util.Log.e("LxPlayer", "cause: ${error.cause}", error.cause)
                    val underlyingException = android.util.Log.getStackTraceString(error.cause ?: error)
                    android.util.Log.e("LxPlayer", "stacktrace: $underlyingException")
                    val failingMediaItem = currentMediaItem
                    if (failingMediaItem != null) {
                        android.util.Log.e("LxPlayer", "currentMediaItem uri: ${failingMediaItem.localConfiguration?.uri}")
                        android.util.Log.e("LxPlayer", "currentMediaItem mediaId: ${failingMediaItem.mediaId}")
                        android.util.Log.e("LxPlayer", "currentMediaItem title: ${failingMediaItem.mediaMetadata.title}")
                    }
                    // Trigger recovery: clear stale proxy URL cache and re-prepare
                    val wasPlaying = playWhenReady
                    this@DualPlayerEngine.scope.launch(Dispatchers.Main) {
                        this@DualPlayerEngine.tryRecoverFromError(
                            player = failingPlayer,
                            error = error,
                            wasPlaying = wasPlaying
                        )
                    }
                }
                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    android.util.Log.d("LxPlayer", "=== onMediaItemTransition: ${mediaItem?.localConfiguration?.uri} (reason=$reason) ===")
                }
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    android.util.Log.d("LxPlayer", "onIsPlayingChanged: isPlaying=$isPlaying")
                }
            })
        }
    }

    private fun getOrCreateAuxiliaryPlayer(): ExoPlayer {
        playerB?.let { return it }
        return buildPlayer().also { player ->
            auxiliaryTransitionProcessor = pendingTransitionProcessor
            player.setWakeMode(currentWakeMode)
            if (desiredPlaybackSpeed != 1f) {
                player.playbackParameters = PlaybackParameters(desiredPlaybackSpeed, desiredPlaybackPitch)
            }
            playerB = player
        }
    }

    fun setPreferredAudioDevice(device: android.media.AudioDeviceInfo?) {
        preferredAudioDevice = device
        if (::playerA.isInitialized) {
            playerA.setPreferredAudioDevice(device)
        }
        playerB?.setPreferredAudioDevice(device)
    }

    /**
     * USB 独占模式切换时重建播放器（保持当前曲目与播放状态）。
     *
     * ⚡ 独占开关在播放中切换时必须重建播放器，否则无声：
     *   1. buildAudioSink 的 useAaudio 只在构建时评估。AAudio 后端的
     *      setPreferredDevice 是 no-op（无法跟随路由到 USB），且 libusb
     *      forceClaim 会踢掉占用 USB 接口的 AAudio 流（AAUDIO_ERROR_DISCONNECTED）
     *      → 播放中开启独占 = 系统与 USB 都无声。
     *   2. AudioTrack 的优选设备路由只在 track 创建时生效；重建后 buildPlayer
     *      会重新应用 preferredAudioDevice（见 build 尾部），独占激活才有声。
     */
    fun rebuildForUsbExclusiveModeChange() {
        if (!::playerA.isInitialized) {
            // 播放器尚未构建：无需重建，下次 buildPlayer 会读取最新的
            // usbExclusiveModeEnabled/aaudioEnabled/preferredAudioDevice
            Timber.tag("DualPlayerEngine").d("USB exclusive mode changed, player not built yet; skip rebuild")
            return
        }
        rebuildPlayersPreservingMasterState("USB exclusive mode changed")
    }

    /**
     * 更新流式（广播电台）播放模式。
     *
     * 实时流（如 radio:// 直播电台）在部分设备上启用 audio offload 后，
     * HAL 会对流式内容产生周期性的打嗝/电流杂音。进入流式模式时动态关闭
     * audio offload（走 PCM 路径），切回普通歌曲时自动恢复，无需重建播放器。
     */
    fun updateStreamingModeFor(mediaId: String?) {
        val isStreaming = mediaId?.startsWith("radio://") == true
        if (streamingModeEnabled == isStreaming) return
        streamingModeEnabled = isStreaming
        applyStreamingOffloadPreference()
        Timber.tag("DualPlayerEngine").i(
            "Streaming mode: %s (audio offload enabled=%s)",
            isStreaming, audioOffloadEnabled && !isStreaming
        )
    }

    /**
     * 播放网络直播流/在线媒体（playUrl 统一入口）。
     * 提前进入流式模式（禁用 audio offload，规避 HAL 杂音）；
     * 播放前先 stop 立即释放旧流，避免切台瞬间新旧流叠加的爆音；
     * 启动时音量淡入，消除 AudioTrack 创建/切换瞬间的爆音（咔哒声）。
     */
    fun playStreaming(mediaItem: MediaItem, mediaId: String) {
        updateStreamingModeFor(mediaId)
        val player = masterPlayer
        if (player.playbackState != Player.STATE_IDLE) {
            player.stop()
        }
        player.setMediaItem(mediaItem, 0L)
        player.prepare()
        if (mediaId.startsWith("radio://")) {
            fadeInVolume(player, mediaId)
        }
        player.play()
    }

    /** 音量淡入：从最低可听值渐变到 1，约 160ms，掩盖 AudioTrack 启动/重连时的瞬时爆音 */
    private fun fadeInVolume(player: Player, mediaId: String) {
        internalFadeInCount.incrementAndGet()
        player.volume = MIN_AUDIBLE_FADE_VOLUME
        scope.launch(Dispatchers.Main) {
            try {
                val startMs = SystemClock.uptimeMillis()
                while (true) {
                    // 播放期间切台：放弃本次淡入，不干扰新流的淡入（但音量不能停在 0）
                    if (player.currentMediaItem?.mediaId != mediaId) {
                        if (player.volume <= MIN_AUDIBLE_FADE_VOLUME) {
                            player.volume = lastAudibleVolume.coerceIn(0f, 1f)
                        }
                        return@launch
                    }
                    if (player.volume >= 1f) break
                    val progress = ((SystemClock.uptimeMillis() - startMs) / 160f).coerceIn(0f, 1f)
                    player.volume = progress.coerceAtLeast(MIN_AUDIBLE_FADE_VOLUME)
                    delay(16)
                }
                player.volume = 1f
            } finally {
                internalFadeInCount.decrementAndGet()
            }
        }
    }

    /**
     * ⚡ 冷启动首播音量淡入：应用重启后第一次出声时，AudioTrack/HAL 首次打开
     *   （尤其 offload 路径）常伴随一声咔哒爆音。音量已在 STATE_READY 时压到 0，
     *   这里用 ~160ms 线性拉回用户音量把瞬态盖住；参数与电台 fadeInVolume 一致。
     *   仅触发一次，之后的暂停/恢复不淡入。
     */
    private fun startColdStartFadeIn() {
        pendingColdStartFadeIn = false
        val player = playerA
        // 目标音量 = READY 压 0 前记录的实际音量（含 ReplayGain / 用户音量），
        // 绝不用 companionBaseVolume（默认 1.0）兜底成满音量
        val target = if (coldStartFadeTargetVolume > 0f) {
            coldStartFadeTargetVolume
        } else {
            companionBaseVolume
        }
        var lastWritten = -1f
        scope.launch(Dispatchers.Main) {
            val startMs = SystemClock.uptimeMillis()
            while (true) {
                // 播放器重建 / 切歌过渡 / 焦点闪避 / AI 淡入淡出接管音量时立即让位，避免互相拉扯
                if (!::playerA.isInitialized || playerA !== player) return@launch
                if (transitionRunning || focusDuckActive || companionDuckJob?.isActive == true) {
                    // ⚡ 让位时必须还原「冷启动压到 0」的音量：此前直接 return 会把音量永久留在 0，
                    //    表现为播放状态正常但完全没有声音（重启续播才恢复）。
                    if (player.volume <= 0.001f) {
                        player.volume = lastAudibleVolume.coerceIn(0f, 1f)
                        Timber.tag("DualPlayerEngine").w(
                            "Cold start fade yielded (transition=%s duck=%s) and restored silent volume to %s",
                            transitionRunning, focusDuckActive, lastAudibleVolume
                        )
                    }
                    return@launch
                }
                // 音量被外部改写（ReplayGain 应用 / 引擎音量更新）：立即让位并保留外部值，
                // 否则淡入会把 RG/用户音量覆盖成满音量 —— "突然一下非常大声"的来源
                if (lastWritten >= 0f && kotlin.math.abs(player.volume - lastWritten) > 0.01f) {
                    return@launch
                }
                if (!player.isPlaying) {
                    // 淡入途中被暂停：直接恢复目标音量，避免音量停在半路
                    player.volume = target
                    return@launch
                }
                val progress = ((SystemClock.uptimeMillis() - startMs) / 160f).coerceIn(0f, 1f)
                val value = (target * progress).coerceAtLeast(MIN_AUDIBLE_FADE_VOLUME)
                player.volume = value
                lastWritten = value
                if (progress >= 1f) break
                delay(16)
            }
            player.volume = target
        }
    }

    private fun applyStreamingOffloadPreference() {
        val offloadEnabled = audioOffloadEnabled && !streamingModeEnabled && !visualizerActive && !advancedEffectsActive
        val prefs = TrackSelectionParameters.AudioOffloadPreferences.Builder()
            .setAudioOffloadMode(
                if (offloadEnabled) {
                    TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED
                } else {
                    TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED
                }
            )
            .build()
        fun apply(player: ExoPlayer?) {
            if (player == null) return
            runCatching {
                player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                    .setAudioOffloadPreferences(prefs)
                    .build()
            }
        }
        apply(if (::playerA.isInitialized) playerA else null)
        apply(playerB)
    }

    fun setPauseAtEndOfMediaItems(shouldPause: Boolean) {
        if (::playerA.isInitialized) {
            playerA.pauseAtEndOfMediaItems = shouldPause
        }
    }

    /** 旧收尾调度器是否已接管当前曲的曲尾暂停。 */
    fun isPauseAtEndOfMediaItems(): Boolean =
        ::playerA.isInitialized && playerA.pauseAtEndOfMediaItems

    /**
     * 按当前 repeatMode 模拟"歌曲自然播完"后的行为，用于跨 fade 未及时触发、
     * EOS 未送达等"播完不自动切歌"场景的兜底：
     *   REPEAT_MODE_ALL → 跳下一首（队尾自动回绕第一首）并继续播放
     *   REPEAT_MODE_ONE → 从头重播同一首并继续播放
     *   REPEAT_MODE_OFF → 有下一首顺播；列表播完则回到开头暂停（保留时间线）
     */
    fun simulateNaturalTrackEnd() {
        if (!::playerA.isInitialized) return
        val player = playerA
        Timber.tag("DualPlayerEngine").w(
            "simulateNaturalTrackEnd: repeatMode=${player.repeatMode} " +
                "idx=${player.currentMediaItemIndex}/${player.mediaItemCount} next=${player.hasNextMediaItem()}"
        )
        runCatching {
            // 禁用 offload（不重建播放器），避免重播/下一首时再次卡死
            disableAudioOffloadWithoutRebuild()
            when (player.repeatMode) {
                Player.REPEAT_MODE_ALL -> {
                    if (player.hasNextMediaItem()) {
                        player.seekToNextMediaItem()
                    } else {
                        player.seekToDefaultPosition(0)
                    }
                    player.prepare()
                    player.playWhenReady = true
                }
                Player.REPEAT_MODE_ONE -> {
                    player.seekTo(0L)
                    player.prepare()
                    player.playWhenReady = true
                }
                else -> {
                    // 单次播放：有下一首就顺播；列表播完则回到开头暂停（保留时间线）
                    if (player.hasNextMediaItem()) {
                        player.seekToNextMediaItem()
                        player.prepare()
                        player.playWhenReady = true
                    } else {
                        player.seekTo(0L)
                        player.prepare()
                        player.playWhenReady = false
                    }
                }
            }
        }
    }

    fun getNextTransitionTarget(currentMediaItem: MediaItem, repeatMode: Int): TransitionTarget? {
        val snapshot = ensureQueueSnapshot()
        if (snapshot.isEmpty()) return null

        val currentAbsoluteIndex = resolveCurrentAbsoluteIndex(currentMediaItem, snapshot)
        if (currentAbsoluteIndex == C.INDEX_UNSET) return null

        // ⚡ 列表循环（REPEAT_MODE_ALL）必须 wrap：播完最后一首时 crossfade 预加载第一首，
        //    否则队尾无过渡目标，列表循环会"不循环"（依赖 ExoPlayer 自身 wrap 但 crossfade 断裂）。
        val targetIndex = when (repeatMode) {
            Player.REPEAT_MODE_ONE -> currentAbsoluteIndex
            Player.REPEAT_MODE_ALL -> (currentAbsoluteIndex + 1) % snapshot.size
            else -> currentAbsoluteIndex + 1
        }

        val targetItem = snapshot.getOrNull(targetIndex) ?: return null
        return TransitionTarget(
            mediaItem = targetItem,
            absoluteIndex = targetIndex,
            queueSize = snapshot.size
        )
    }

    fun setHiFiMode(enabled: Boolean) {
        if (hiFiModeEnabled == enabled) return
        if (enabled && !HiFiCapabilityChecker.isSupported()) {
            Timber.tag("DualPlayerEngine").w("Hi-Fi mode requested but device does not support PCM_FLOAT")
            return
        }
        hiFiModeEnabled = enabled
        // ⚡ 开着倍速时打开 Hi-Fi：浮点输出会被临时挂起（见 effectiveFloatOutput），
        //    这里同步标记，供 UI 提示"倍速下已暂停 Hi-Fi"。
        hiFiSuspendedBySpeed = enabled && !isPlaybackSpeedUnity
        rebuildPlayersPreservingMasterState("Hi-Fi mode set to $enabled")
    }

    fun getHiFiEngineProcessor(): com.theveloper.pixelplay.data.service.audioengine.HiFiEngineAudioProcessor? =
        hiFiEngineProcessor

    @Volatile
    private var musicQualityLxValue: String = "320k"

    fun setMusicQuality(qualityValue: String) {
        musicQualityLxValue = qualityValue
    }

    /** 音源脚本注册的可用音质（qualitys）；未注册/未就绪时返回空列表。 */
    private fun availableQualitiesFor(source: String): List<String> =
        lxJsEngine.getSources()[source]?.qualitys.orEmpty()

    /**
     * 手动“换源/重新解析”时清掉所有解析缓存，强制下一次 [resolveCloudUri] 重新走
     * JS 音源 / 内置源 / 换源候选链，而不是复用已过期的直链或代理 URL。
     */
    fun invalidateResolvedCaches() {
        clearAllResolvedCache()
        invalidateProxyStreamCaches()
        playbackUrlCache.clear()
        lastKnownNeteasePort = 0
        lastKnownQqMusicPort = 0
        lastKnownNavidromePort = 0
        lastKnownJellyfinPort = 0
        lastKnownGDrivePort = 0
        lastKnownTelegramPort = 0
    }

    /**
     * 电台看门狗（对齐 RadioDroid 的快速重连）：切到电台后 12s 仍停在 IDLE/BUFFERING，
     * 说明是「死流不抛错」的情况——主动走一次重连/换台，而不是让用户面对无声的播放器。
     */
    private fun scheduleRadioWatchdog(mediaId: String) {
        radioWatchdogJob?.cancel()
        radioWatchdogJob = scope.launch {
            delay(12_000)
            if (!::playerA.isInitialized) return@launch
            if (playerA.currentMediaItem?.mediaId != mediaId) return@launch
            val state = playerA.playbackState
            val stuck = (state == Player.STATE_IDLE || state == Player.STATE_BUFFERING) && playerA.playWhenReady
            if (stuck) {
                Timber.tag("DualPlayerEngine").w("Radio watchdog: $mediaId stuck in state=$state, forcing recovery")
                triggerRadioRecovery(mediaId)
            }
        }
    }

    /**
     * 电台重连：按 700ms/1.5s/3s 退避重连；离线时最多等 30s 网络恢复；
     * 第 2 次起在 http/https 之间切换（部分台只有其中一个可用）；
     * 连续失败达到上限后自动切下一个电台。
     */
    private fun triggerRadioRecovery(mediaId: String) {
        if (!::playerA.isInitialized) return
        val retries = mediaItemRetryCount.getOrDefault(mediaId, 0)
        if (retries >= MAX_RETRIES_PER_ITEM) {
            mediaItemRetryCount.remove(mediaId)
            Timber.tag("DualPlayerEngine").w("Radio max retries reached for $mediaId, skipping to next")
            runCatching {
                if (playerA.hasNextMediaItem()) {
                    playerA.seekToNextMediaItem()
                    playerA.prepare()
                    playerA.playWhenReady = true
                }
            }
            return
        }
        mediaItemRetryCount[mediaId] = retries + 1
        val attempt = retries.coerceAtMost(2)
        scope.launch(Dispatchers.Main) {
            if (!connectivityStateHolder.isOnline.value) {
                val recovered = withTimeoutOrNull(30_000) {
                    connectivityStateHolder.isOnline.first { it }
                }
                if (recovered != true) {
                    Timber.tag("DualPlayerEngine").w("Radio offline >30s, stop retrying $mediaId")
                    return@launch
                }
            }
            delay(listOf(700L, 1_500L, 3_000L)[attempt])
            runCatching {
                if (!::playerA.isInitialized) return@runCatching
                if (playerA.currentMediaItem?.mediaId != mediaId) return@runCatching
                val currentIndex = playerA.currentMediaItemIndex
                val snapshot = ensureQueueSnapshot().map { item ->
                    if (item.mediaId != mediaId || attempt == 0) {
                        item
                    } else {
                        val uri = item.localConfiguration?.uri ?: return@map item
                        val scheme = uri.scheme ?: return@map item
                        val swapped = when (scheme) {
                            "https" -> "http"
                            "http" -> "https"
                            else -> return@map item
                        }
                        item.buildUpon().setUri(uri.buildUpon().scheme(swapped).build()).build()
                    }
                }
                playerA.stop()
                playerA.clearMediaItems()
                if (snapshot.isNotEmpty()) {
                    playerA.setMediaItems(snapshot, currentIndex, 0L)
                    playerA.prepare()
                    playerA.playWhenReady = true
                    Timber.tag("DualPlayerEngine").d(
                        "Radio retry: re-connected (attempt=${attempt + 1}, alternateScheme=${attempt > 0})"
                    )
                }
            }
        }
    }

    /**
     * 播放尾部预取（对齐 lx-music）：剩余 ≤10s 时再确认一次下一首的解析结果，
     * URL 已在缓存时立即返回（零网络）；切歌初期预解析失败/链接已过期的情况下，
     * 这一步能让自动切歌不再卡在「正在解析音源…」。
     */
    private fun startTailPrefetchLoop() {
        if (!::playerA.isInitialized) return
        if (tailPrefetchJob?.isActive == true) return
        tailPrefetchJob = scope.launch {
            while (isActive) {
                delay(3_000)
                if (!::playerA.isInitialized) break
                if (!playerA.isPlaying) continue
                val duration = playerA.duration
                val position = playerA.currentPosition
                if (duration <= 0L) continue
                val remaining = duration - position
                if (remaining !in 1..10_000L) continue
                val index = playerA.currentMediaItemIndex
                if (index == C.INDEX_UNSET || index + 1 >= playerA.mediaItemCount) continue
                val nextUri = playerA.getMediaItemAt(index + 1).localConfiguration?.uri ?: continue
                if (nextUri.scheme !in CLOUD_PROXY_SCHEMES) continue
                runCatching { resolveCloudUri(nextUri) }
            }
        }
    }

    suspend fun resolveCloudUri(uri: Uri, preferredSource: String? = null): Uri = withContext(Dispatchers.IO) {
        val uriString = uri.toString()
        if (preferredSource.isNullOrBlank()) {
            getFreshResolvedUri(uriString)?.let { return@withContext it }
        }

        val resolved: Uri? = when (uri.scheme) {
            "telegram" -> resolveTelegramUriAsync(uri, uriString)
            "netease" -> resolveNeteaseUriAsync(uriString)
            "qqmusic" -> resolveQqMusicUriAsync(uriString)
            "navidrome" -> resolveNavidromeUriAsync(uriString)
            "jellyfin" -> resolveJellyfinUriAsync(uriString)
            "gdrive" -> resolveGDriveUriAsync(uriString)
            "cloud" -> resolveCloudLxUriAsync(uriString, preferredSource)
            "kgaudio" -> resolveKugouAudioUriAsync(uriString)
            "bilibili" -> resolveBilibiliUri(uri)
            else -> null
        }

        if (resolved != null) {
            putResolvedUri(uriString, resolved)
            return@withContext resolved
        }
        uri
    }

    private suspend fun resolveTelegramUriAsync(uri: Uri, uriString: String): Uri? = withContext(Dispatchers.IO) {
        val pathSegments = uri.pathSegments
        val fileId = if (pathSegments.isNotEmpty()) {
            telegramRepo.resolveTelegramUri(uriString)?.first
        } else {
            uri.host?.toIntOrNull()
        } ?: return@withContext null

        val fileInfo = telegramRepo.getFile(fileId)
        if (fileInfo?.local?.isDownloadingCompleted == true && fileInfo.local.path.isNotEmpty()) {
            return@withContext Uri.fromFile(File(fileInfo.local.path))
        }

        if (!connectivityStateHolder.isOnline.value) {
            connectivityStateHolder.triggerOfflineBlockedEvent()
            return@withContext null
        }

        if (!telegramProxy.ensureReady(5_000L)) return@withContext null
        val proxyUrl = telegramProxy.getProxyUrl(fileId, 0L)
        if (proxyUrl.isNotEmpty()) Uri.parse(proxyUrl) else null
    }

    private suspend fun resolveNeteaseUriAsync(uriString: String): Uri? = withContext(Dispatchers.IO) {
        // ★: 媒体库/播放列表中的网易云歌曲（netease://{id}）播放时同样走落雪引擎优先，
        // 且遵守用户音质设置；官方 neteaseStreamProxy 仅在落雪失败后兜底。
        val songId = uriString.removePrefix("netease://")
        val numericId = songId.toLongOrNull()
        if (numericId != null && numericId > 0) {
            try {
                // 等待落雪引擎就绪（首次播放引擎可能还在初始化，多等几秒避免直接回退官方 128k）
                if (lxJsEngine.awaitReady(15_000)) {
                    // 落雪播放只需平台 + 歌曲 ID（songmid/id），无需歌名/歌手
                    val songMap = mapOf<String, Any?>(
                        "id" to songId,
                        "vid" to songId,
                        "songmid" to songId,
                        "hash" to songId,
                        "source" to "wy"
                    )
                    // 按用户音质向下递减尝试（动态识别音源脚本注册的 qualitys）
                    val chain = MusicQualityCatalog.resolveChain(
                        target = musicQualityLxValue,
                        available = availableQualitiesFor("wy")
                    )
                    var lxUrl: String? = null
                    for (q in chain) {
                        if (lxUrl != null) break
                        lxUrl = runCatching { lxJsEngine.getPlayUrl("wy", songMap, q) }.getOrNull()
                    }
                    if (lxUrl != null) {
                        android.util.Log.d(
                            "DualPlayerEngine",
                            "resolveNeteaseUri: lx engine hit for $songId (quality=$musicQualityLxValue)"
                        )
                        return@withContext Uri.parse(lxUrl)
                    }
                    android.util.Log.w("DualPlayerEngine", "resolveNeteaseUri: lx engine FAILED for $songId")
                } else {
                    android.util.Log.w("DualPlayerEngine", "resolveNeteaseUri: 等待落雪引擎就绪超时(15s) for $songId")
                }
            } catch (t: Throwable) {
                android.util.Log.w("DualPlayerEngine", "resolveNeteaseUri: lx engine failed for $songId: ${t.message}")
            }
        }
        // ⚡ 取链只由落雪 JS 音源提供（不再兜底官方 neteaseStreamProxy）
        null
    }

    /**
     * 解析 `qqmusic://{songMid}`（QQ 音乐歌单同步进媒体库后的歌曲）。
     *
     * 解析链（与网易云对齐，避免"QQ 歌单里的音乐播放不了"）：
     * 1. 官方链路：本地代理 + QQ vkey（需已登录 QQ 音乐；VIP/失效曲目 purl 为空）。
     *    ⚠️ 代理只负责生成 127.0.0.1 地址、并不校验上游，因此必须先探测上游能否
     *    解析出真实直链；否则会先返回一个必然 404 的代理地址，后面的兜底永远不可达。
     * 2. 落雪 JS 引擎 `tx` 源（已安装音源插件时可用，音质更高）。
     * 3. 内置源官方接口：按 `songMid` 再走一次官方免签名 vkey 取链
     *    （插件不可用时纯离线兜底，不再跨平台换酷我试听流）。
     */
    private suspend fun resolveQqMusicUriAsync(uriString: String): Uri? = withContext(Dispatchers.IO) {
        if (!connectivityStateHolder.isOnline.value) {
            connectivityStateHolder.triggerOfflineBlockedEvent()
            return@withContext null
        }
        val midUri = Uri.parse(uriString)
        val songMid = (midUri.host ?: midUri.path?.removePrefix("/"))?.trim().orEmpty()
        if (songMid.isBlank()) return@withContext null

        val cacheQuality = musicQualityLxValue
        // 0) 持久化直链缓存（此前由 JS 音源解析成功后写入）
        playbackUrlCache.get(songMid, "tx", cacheQuality)?.let { cached ->
            if (isUsableQqStream(cached)) {
                return@withContext Uri.parse(cached)
            }
            playbackUrlCache.invalidateSource(songMid, "tx")
        }

        // 1) 落雪 JS 引擎 tx 源：唯一取链路径（不走任何内置/官方 vkey API）。
        if (!lxJsEngine.isReady()) {
            runCatching { lxJsEngine.awaitReady(8_000) }
        }
        if (lxJsEngine.isReady() && lxJsEngine.isSourceEnabled("tx")) {
            val mediaMid = runCatching { qqMusicRepository.getMediaMid(songMid) }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: songMid
            val songMap = mapOf<String, Any?>(
                "id" to songMid,
                "vid" to songMid,
                "songmid" to songMid,
                "hash" to songMid,
                "strMediaMid" to mediaMid,
                "source" to "tx"
            )
            val chain = (
                MusicQualityCatalog.resolveChain(
                    target = musicQualityLxValue,
                    available = availableQualitiesFor("tx")
                ) + listOf("320k", "128k")
                ).distinct()
            for (q in chain) {
                val lxUrl = runCatching { lxJsEngine.getPlayUrl("tx", songMap, q) }.getOrNull()
                if (!lxUrl.isNullOrBlank() && isUsableQqStream(lxUrl)) {
                    playbackUrlCache.put(songMid, "tx", cacheQuality, lxUrl, ttlMs = 10L * 60_000L)
                    android.util.Log.d(
                        "DualPlayerEngine",
                        "resolveQqMusicUri: lx tx 命中 songMid=$songMid mediaMid=$mediaMid quality=$q"
                    )
                    return@withContext Uri.parse(lxUrl)
                }
            }
            android.util.Log.w(
                "DualPlayerEngine",
                "resolveQqMusicUri: lx tx 未命中 songMid=$songMid mediaMid=$mediaMid"
            )
        } else {
            android.util.Log.w("DualPlayerEngine", "resolveQqMusicUri: 落雪引擎未就绪，跳过 lx tx 源")
        }
        android.util.Log.w("DualPlayerEngine", "resolveQqMusicUri: 所有链路均失败 songMid=$songMid")
        null
    }

    private fun isUsableQqStream(url: String?): Boolean {
        val trimmed = url?.trim().orEmpty()
        if (!trimmed.startsWith("http://", ignoreCase = true) &&
            !trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return false
        }
        return !isEncryptedLxStream(trimmed) && !isForeignPlaceholderStream("tx", trimmed)
    }

    /**
     * ⚡ QQ 加密直链识别：`.mflac/.mflac0/.mgg/.mgg0/.mgg1/.mggl/.mmp4` 是
     *    QQ 的加密容器（需客户端解密），直接丢给 ExoPlayer 会
     *    报 errorCode 3003（容器解析失败）。遇到就丢弃并继续尝试
     *    下一档音质（通常能落到未加密的 mp3 直链）。
     */
    private val encryptedLxExtensions = listOf(
        ".mflac", ".mflac0", ".mflac2", ".mgg", ".mgg0", ".mgg1", ".mggl", ".mmp4"
    )

    private fun isEncryptedLxStream(url: String): Boolean {
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        return encryptedLxExtensions.any { path.endsWith(it) }
    }

    /**
     * ⚡ 跨平台「占位流」识别（对齐内置源 `BuiltInSourceSearchApi` 的既有策略）：
     *
     * 用户导入的 JS 音源插件普遍内置多平台 fallback 链；当 QQ(tx)/酷狗(kg)/咪咕(mg)
     * 等取不到本方直链时，它们会**换到酷我**再取一条链。而酷我非会员账号拿到的是
     * **带「酷我音乐已为您开启免费听歌权限」语音的试听流**，且跨平台替换还可能直接
     * 播成翻唱/Live —— 表现就是「QQ 音源放出来是酷我占位音频 / 播错歌」。
     *
     * 因此对**非酷我音源**丢弃酷我域名的直链，交给后续官方链路（如 QQ 免签名 vkey）
     * 兜底；只有 `kw` 本源的歌才允许用酷我直链。
     */
    private fun isForeignPlaceholderStream(source: String, url: String): Boolean {
        if (source == "kw") return false
        val host = runCatching { Uri.parse(url).host }.getOrNull()?.lowercase().orEmpty()
        if (host.isEmpty()) return false
        return host == "kuwo.cn" || host.endsWith(".kuwo.cn") ||
            host == "kuwo.com" || host.endsWith(".kuwo.com")
    }

    /** 按 contentUriString 反查媒体库中的歌曲（用于给 QQ 歌曲做"歌名+歌手"兜底解析） */
    private suspend fun loadSongByContentUri(contentUri: String): Song? = runCatching {
        musicRepository.getSongIdByContentUri(contentUri)?.let { songId ->
            musicRepository.getSong(songId.toString()).first()
        }
    }.getOrNull()


    private suspend fun resolveNavidromeUriAsync(uriString: String): Uri? = withContext(Dispatchers.IO) {
        if (!navidromeStreamProxy.ensureReady(5_000L)) return@withContext null
        navidromeStreamProxy.warmUpStreamUrl(uriString)
        navidromeStreamProxy.resolveNavidromeUri(uriString)?.toUri()
    }

    private suspend fun resolveJellyfinUriAsync(uriString: String): Uri? = withContext(Dispatchers.IO) {
        if (!jellyfinStreamProxy.ensureReady(5_000L)) return@withContext null
        jellyfinStreamProxy.warmUpStreamUrl(uriString)
        jellyfinStreamProxy.resolveJellyfinUri(uriString)?.toUri()
    }

    private suspend fun resolveGDriveUriAsync(uriString: String): Uri? = withContext(Dispatchers.IO) {
        if (!connectivityStateHolder.isOnline.value) {
            connectivityStateHolder.triggerOfflineBlockedEvent()
            return@withContext null
        }
        if (!gdriveStreamProxy.ensureReady(5_000L)) return@withContext null
        gdriveStreamProxy.resolveGDriveUri(uriString)?.toUri()
    }

    /**
     * 在线歌曲解析入口。重试/限流退避统一由 [OnlineSourceResolver] 负责，
     * 这里不再额外重试，避免“外层两次 × 内层两次”把首播拖到十几秒。
     */
    private suspend fun resolveCloudLxUriAsync(uriString: String, preferredSource: String? = null): Uri? =
        resolveCloudLxUriOnce(uriString, preferredSource)

    private suspend fun resolveCloudLxUriOnce(uriString: String, preferredSource: String? = null): Uri? = withContext(Dispatchers.IO) {
        if (!connectivityStateHolder.isOnline.value) {
            connectivityStateHolder.triggerOfflineBlockedEvent()
            return@withContext null
        }
        // Parse URI format: cloud://lx/{urlEncodedJson}
        val jsonPart = uriString.removePrefix("cloud://lx/")
        if (jsonPart.isEmpty()) return@withContext null

        try {
            val decoded = java.net.URLDecoder.decode(jsonPart, "UTF-8")
            val json = org.json.JSONObject(decoded)
            val songMap = mutableMapOf<String, Any?>()
            songMap["id"] = json.optString("id", "")
            songMap["vid"] = json.optString("id", "")
            // ⚡ 空串也要兜底：optString 的默认值仅在 key 缺失时生效，
            //   占位 JSON 里 songmid/hash 可能是 ""（如酷我歌单歌曲无 hash），
            //   必须像 LxMusicViewModel.toInfoMap 一样用 ifBlank 回落到 id
            songMap["songmid"] = json.optString("songmid", "").ifBlank { songMap["id"] as String }
            songMap["hash"] = json.optString("hash", "").ifBlank { songMap["id"] as String }
            songMap["name"] = json.optString("name", "")
            val singerValue = json.optString("singer", "")
            songMap["singer"] = singerValue
            // 多歌手支持：artists 必须传数组（{id,name} 对象），
            // 否则脚本读取 musicInfo.artists 时拿到字符串会解析失败
            val idList = json.optString("artistIds", "").split(",")
                .map { it.trim() }.filter { it.isNotBlank() }
            val nameList = com.theveloper.pixelplay.data.stream.CloudMusicUtils.parseArtistNames(singerValue)
            songMap["artists"] = nameList.mapIndexed { index, name ->
                mapOf("id" to idList.getOrNull(index).orEmpty(), "name" to name)
            }
            songMap["artistIds"] = idList
            val albumValue = json.optString("album", "")
            songMap["album"] = albumValue
            songMap["albumName"] = albumValue
            val picValue = json.optString("pic", "")
            songMap["pic"] = picValue
            songMap["cover"] = picValue
            if (json.has("duration")) {
                songMap["duration"] = json.getLong("duration")
            }
            // 从收藏时记录的信息中获取音源；
            // 如果没有记录，则优先用 JS 引擎注册过的音源，**再遍历所有内置源**。
            // ⚡ 之前无 source 时只退到 wy/tx，导致 kg/kw/mg 的歌在 JSON 丢 source 后
            //    连自己的官方接口都不会试，直接解析失败。这里补全为完整音源集合。
            val savedSource = json.optString("source", "").trim()
            val lxSong = com.theveloper.pixelplay.data.lx.LxSongInfo(
                id = songMap["id"]?.toString().orEmpty(),
                songmid = songMap["songmid"]?.toString().orEmpty(),
                hash = songMap["hash"]?.toString().orEmpty(),
                name = songMap["name"]?.toString().orEmpty(),
                singer = songMap["singer"]?.toString().orEmpty(),
                artistIds = (songMap["artistIds"] as? List<*>)?.joinToString(",") { it.toString() }.orEmpty(),
                albumName = songMap["albumName"]?.toString().orEmpty(),
                duration = (songMap["duration"] as? Number)?.toLong() ?: 0L,
                pic = songMap["pic"]?.toString().orEmpty(),
                source = savedSource,
            )
            // Unified online source resolver: plugin -> built-in -> cross-source -> netease proxy.
            val outcome = onlineSourceResolver.resolve(
                com.theveloper.pixelplay.data.playback.OnlineSourceResolver.Request(
                    song = lxSong,
                    jsSongInfo = songMap,
                    quality = musicQualityLxValue,
                    preferredSource = preferredSource,
                    forceRefresh = !preferredSource.isNullOrBlank(),
                    cacheKey = lxSong.id.ifBlank { lxSong.name + "|" + lxSong.singer },
                )
            )
            return@withContext when (outcome) {
                is com.theveloper.pixelplay.data.playback.OnlineSourceResolver.Outcome.Success -> outcome.url.toUri()
                is com.theveloper.pixelplay.data.playback.OnlineSourceResolver.Outcome.Failure -> {
                    android.util.Log.w(
                        "DualPlayerEngine",
                        "resolveCloudLxUri failed: ${outcome.kind} ${outcome.message} song=${lxSong.name}"
                    )
                    null
                }
            }

        } catch (e: Exception) {
            android.util.Log.e("DualPlayerEngine", "Failed to resolve cloud URI: ${e.message}", e)
            null
        }
    }

    /**
     * 听书章节（`kgaudio://{urlEncodedJson}`）：**直接**走酷狗官方 `/v5/url`（trackercdn）
     * 解析直链，不经过落雪 JS 音源链 —— 长音频在 JS 音源里没有对应实现，
     * 走 cloud://lx 只会白等引擎就绪（最多 15s）再落到同一个官方接口。
     * 解析链与参照项目 md3Music 的 `song_url.js` 一致。
     */
    private suspend fun resolveKugouAudioUriAsync(uriString: String): Uri? = withContext(Dispatchers.IO) {
        if (!connectivityStateHolder.isOnline.value) {
            connectivityStateHolder.triggerOfflineBlockedEvent()
            return@withContext null
        }
        val jsonPart = uriString.removePrefix("kgaudio://")
        if (jsonPart.isEmpty()) return@withContext null
        try {
            val json = org.json.JSONObject(java.net.URLDecoder.decode(jsonPart, "UTF-8"))
            val hash = json.optString("hash")
            if (hash.isBlank()) return@withContext null
            val url = kugouAudiobookApi.fetchChapterPlayUrl(
                hash = hash,
                albumId = json.optString("albumId").takeIf { it.isNotBlank() },
                albumAudioId = json.optString("albumAudioId").takeIf { it.isNotBlank() },
                quality = musicQualityLxValue,
            ).getOrNull()
            if (url.isNullOrBlank()) {
                Timber.tag("DualPlayerEngine").w(
                    "resolveKugouAudio: no direct url for hash=%s name=%s", hash, json.optString("name")
                )
                return@withContext null
            }
            Uri.parse(url)
        } catch (e: Exception) {
            Timber.tag("DualPlayerEngine").w(e, "resolveKugouAudio failed")
            null
        }
    }

    /**
     * Bilibili 真实播放 URL 会过期，因此数据库中只保存 bilibili://{bvid}/{cid}/{aid}。
     * 实际播放前通过此函数重新请求 playurl API 获取最新可用地址。
     */
    private suspend fun resolveBilibiliUri(uri: Uri): Uri? = withContext(Dispatchers.IO) {
        if (!connectivityStateHolder.isOnline.value) {
            connectivityStateHolder.triggerOfflineBlockedEvent()
            return@withContext null
        }

        val bvid = uri.host?.takeIf { it.isNotBlank() } ?: return@withContext null
        val segments = uri.pathSegments ?: return@withContext null
        val cid = segments.getOrNull(0)?.toLongOrNull() ?: run {
            Timber.w("Bilibili URI missing cid: $uri")
            return@withContext null
        }
        val aidFromPath = segments.getOrNull(1)?.toLongOrNull() ?: 0L

        val realBvid = if (bvid.startsWith("BV", ignoreCase = true)) bvid else ""
        val realAid = if (realBvid.isBlank()) bvid.toLongOrNull() ?: aidFromPath else aidFromPath

        Timber.d("Resolving Bilibili URI: bvid=$realBvid, aid=$realAid, cid=$cid")
        // B 站网络接口偶发慢/风控（OkHttp 读超时 8s），给播放解析加总超时，
        // 避免媒体库点 B 站歌时长时间"卡住"（网络抖动时一次解析最坏等 8s+）。
        val url = try {
            withTimeout(4000) { bilibiliSearchApi.getPlayUrl(realAid, cid, realBvid) }
        } catch (e: TimeoutCancellationException) {
            Timber.w("Bilibili URI resolution timed out: $uri")
            null
        }
        if (url.isNullOrBlank()) {
            Timber.w("Failed to resolve Bilibili playable URL for $uri")
            return@withContext null
        }
        Uri.parse(url)
    }

    suspend fun resolveMediaItem(mediaItem: MediaItem, preferredSource: String? = null): MediaItem {
        val uri = mediaItem.localConfiguration?.uri ?: return mediaItem
        val scheme = uri.scheme
        // Use CLOUD_PROXY_SCHEMES: http/https resolve directly via ExoPlayer and never
        // reach resolveCloudUri, so checking them wastes an IO dispatch.
        if (scheme !in CLOUD_PROXY_SCHEMES) return mediaItem
        val resolvedUri = resolveCloudUri(uri, preferredSource)
        return if (resolvedUri == uri) mediaItem else mediaItem.buildUpon().setUri(resolvedUri).build()
    }

    /**
     * 读取当前播放已解析出的真实流 URL（数据源层/播放链路上已写入 resolvedUriCache）。
     * 供音质元数据探测（采样率/码率）使用：mediaItem 的 URI 是 netease:// 等自定义 scheme，
     * 直接用它对网络流探测必然失败；只有这里缓存的真实 http(s) URL 才能抓到流头。
     * 未解析或缓存值不是网络流时返回 null。
     */
    fun getResolvedStreamUri(uri: Uri): Uri? {
        val cached = getFreshResolvedUri(uri.toString()) ?: return null
        val scheme = cached.scheme?.lowercase()
        return if (scheme == "http" || scheme == "https") cached else null
    }

    suspend fun prepareNext(target: TransitionTarget, startPositionMs: Long = 0L) {
        prepareNext(target.mediaItem, target.absoluteIndex, startPositionMs)
    }

    suspend fun prepareNext(mediaItem: MediaItem, startPositionMs: Long = 0L) {
        val preferredIndex = findMediaItemIndex(
            items = ensureQueueSnapshot(),
            mediaId = mediaItem.mediaId,
            preferAfterExclusive = resolveCurrentAbsoluteIndex(playerA.currentMediaItem ?: mediaItem, queueSnapshot)
        )
        prepareNext(mediaItem, preferredIndex, startPositionMs)
    }

    private suspend fun prepareNext(mediaItem: MediaItem, preferredAbsoluteIndex: Int, startPositionMs: Long = 0L) {
        try {
            val snapshot = ensureQueueSnapshot()
            val currentAbsoluteIndex = resolveCurrentAbsoluteIndex(playerA.currentMediaItem ?: mediaItem, snapshot)
            val targetIndex = when {
                preferredAbsoluteIndex in snapshot.indices &&
                    snapshot[preferredAbsoluteIndex].mediaId == mediaItem.mediaId -> preferredAbsoluteIndex
                else -> findMediaItemIndex(snapshot, mediaItem.mediaId, currentAbsoluteIndex)
            }
            val resolvedItem = resolveMediaItem(mediaItem)
            val auxiliaryPlayer = getOrCreateAuxiliaryPlayer()

            auxiliaryPlayer.stop()
            auxiliaryPlayer.clearMediaItems()

            if (targetIndex != C.INDEX_UNSET && snapshot.isNotEmpty()) {
                val count = snapshot.size
                val (start, end) = auxiliaryWindowBounds(targetIndex, count)
                val windowItems = ArrayList<MediaItem>(end - start)
                for (i in start until end) {
                    val item = snapshot[i]
                    windowItems.add(if (i == targetIndex) resolvedItem else item)
                }
                preparedWindowStartIndex = start
                preparedPlayerUsesWindowedQueue = count > MAX_AUXILIARY_TIMELINE_ITEMS
                auxiliaryPlayer.setMediaItems(windowItems, targetIndex - start, startPositionMs)
            } else {
                // Fallback for single item if not found in current timeline
                resetPreparedWindowState()
                auxiliaryPlayer.setMediaItem(resolvedItem)
                auxiliaryPlayer.seekTo(startPositionMs)
            }

            auxiliaryPlayer.prepare()
            auxiliaryPlayer.volume = 0f
            auxiliaryPlayer.pause()
        } catch (e: Exception) {
            resetPreparedWindowState()
            Timber.tag("TransitionDebug").e(e, "Failed to prepare next player")
        }
    }

    fun cancelNext() {
        // ⚡ 交叉淡入进行中的打断规则：过渡一开始就已经把「对外发布的当前曲」切到将要进场的
        //    playerB（见 performOverlapTransition 的 onTransitionDisplayPlayerListeners）。
        //    过渡期间会有大量"队列记账类"回调（时间线变更 / 重复模式变更 / 调度重排）顺着
        //    cancelNext 进来；此时 master 仍是出场曲，若直接取消过渡并把已发布的当前曲从
        //    进场曲回退到出场曲，UI / 队列会先跳下一曲、再跳回上一曲，随后调度器看到
        //    "接近曲尾"又重新触发一次 → 表现成"下一曲→上一曲→下一曲"来回跳。
        //    因此只有"master 真的换歌了"（用户手动切歌 / 外部 seek / 播完兜底切歌）
        //    才允许中断过渡，记账类回调一律放行，让交叉淡入自然走完。
        if (transitionRunning) {
            // 已进入 swap 收尾阶段：过渡实际已完成，收尾（备机清理 / 音量归一）由
            // performOverlapTransition 自己完成。这里直接返回，避免把 master 音量强拉回 1f
            // 造成音量尖峰，也避免重复向 MediaSession 发布同一个播放器实例。
            if (transitionSwapped) return
            val masterMediaId = if (::playerA.isInitialized) playerA.currentMediaItem?.mediaId else null
            if (masterMediaId == null || masterMediaId == transitionSourceMediaId) return
        }
        // ⚡ 下面会清零 transitionRunning，先把"这次是否真的打断了一次正在跑的交叉淡入"取出来。
        //    只有这种情况下 master 音量才可能被淡入斜坡留在半途的低电平上、需要还原；
        //    绝大多数 cancelNext 调用（队列记账、切歌前的常规清理）都发生在非过渡态 ——
        //    此时 master 音量是用户/RG/duck 的正确合成结果，一律**不碰**，
        //    否则每次改队列都会把音量拽回 100%（见 restoreMasterVolumeAfterAbortedTransition）。
        val interruptedTransition = transitionRunning
        transitionJob?.cancel()
        transitionRunning = false
        transitionSourceMediaId = null
        transitionSwapped = false
        // ⚡ 手动混音也可能是被打断的这一方：managedOverlapActive 若不清零，
        //    isManagedOverlapRunning() 会一直为 true，之后 startMix 永远被拒绝（状态机卡死）。
        managedOverlapActive = false
        managedMasterGain = 1f
        resetPreparedWindowState()
        playerB?.takeIf { it.mediaItemCount > 0 }?.let { auxiliaryPlayer ->
            try {
                auxiliaryPlayer.stop()
                auxiliaryPlayer.clearMediaItems()
            } catch (e: Exception) { /* Ignore */ }
        }
        if (::playerA.isInitialized) {
            if (interruptedTransition) {
                restoreMasterVolumeAfterAbortedTransition()
                onPlayerSwappedListeners.forEach { it(playerA) }
            }
        }
        incomingTrackReplayGainVolume = null
        setPauseAtEndOfMediaItems(false)
    }

    fun performTransition(settings: TransitionSettings) {
        transitionJob?.cancel()
        // ⚡ 世代校验：Job.cancel() 只是打标记，被取消的旧过渡要等主线程下一轮调度才执行
        //    finally。若旧过渡的 finally 无条件把 transitionRunning 清零并触发
        //    transitionFinished，就会污染刚开始的新过渡 —— 后续任何 cancelNext 都会误判
        //    成"非过渡态"从而打断新过渡，表现成切歌时来回跳。用世代号让过期过渡的
        //    catch / finally 整体失效。
        val generation = ++transitionGeneration
        transitionRunning = true
        transitionSwapped = false
        transitionSourceMediaId =
            if (::playerA.isInitialized) playerA.currentMediaItem?.mediaId else null
        transitionStartedAtMs = SystemClock.elapsedRealtime()
        transitionJob = scope.launch {
            try {
                performOverlapTransition(settings)
            } catch (e: Exception) {
                if (e !is kotlinx.coroutines.CancellationException && generation == transitionGeneration) {
                    Timber.tag("TransitionDebug").e(e, "Error performing transition")
                    restoreMasterVolumeAfterAbortedTransition()
                    setPauseAtEndOfMediaItems(false)
                    playerB?.stop()
                }
            } finally {
                if (generation == transitionGeneration) {
                    transitionRunning = false
                    transitionSourceMediaId = null
                    transitionSwapped = false
                    lastTransitionFinishedAtMs = SystemClock.elapsedRealtime()
                    if (transitionStartedAtMs > 0L) {
                        PerformanceMetrics.recordTiming(
                            PerformanceMetrics.Timings.TRANSITION,
                            SystemClock.elapsedRealtime() - transitionStartedAtMs
                        )
                        transitionStartedAtMs = 0L
                    }
                    // ⚡ 过渡期间被推迟的浮点输出切换（倍速与 Hi-Fi 互斥）在此补做，
                    //    否则会永久停留在"浮点输出开着但倍速被忽略"的错误状态。
                    if (pendingFloatOutputRebuild) {
                        pendingFloatOutputRebuild = false
                        rebuildPlayersPreservingMasterState(
                            "Deferred Hi-Fi float output update (speed ${desiredPlaybackSpeed}x)"
                        )
                    }
                    onTransitionFinishedListeners.toList().forEach { listener ->
                        runCatching { listener() }.onFailure { error ->
                            Timber.tag("TransitionDebug").w(error, "transition finished listener failed")
                        }
                    }
                }
            }
        }
    }

    private suspend fun performOverlapTransition(settings: TransitionSettings) {
        if (!beginOverlap()) {
            restoreMasterVolumeAfterAbortedTransition()
            setPauseAtEndOfMediaItems(false)
            return
        }

        val outgoingPlayer = playerA
        val incomingPlayer = playerB ?: return
        val outgoingStartVolume = preTransitionMasterVolume
            ?: outgoingPlayer.volume.coerceIn(0f, 1f)

        val duration = settings.durationMs.toLong().coerceAtLeast(500L)
        val stepMs = 32L
        val startedAtMs = SystemClock.elapsedRealtime()

        while (true) {
            val elapsed = (SystemClock.elapsedRealtime() - startedAtMs).coerceAtMost(duration)
            val progress = (elapsed.toFloat() / duration).coerceIn(0f, 1f)
            val volIn = envelope(progress, settings.curveIn)
            val volOut = 1f - envelope(progress, settings.curveOut)
            val incomingTarget = incomingTrackReplayGainVolume ?: 1f
            incomingPlayer.volume = (volIn * incomingTarget * focusDuckScale).coerceIn(0f, 1f)
            outgoingPlayer.volume = (volOut * outgoingStartVolume * focusDuckScale).coerceIn(0f, 1f)

            if (elapsed >= duration) break
            delay(stepMs)
        }

        finishOverlapTakeover()
    }

    /**
     * 启动副播放器并把两路音量交给调用方控制。
     *
     * 供旧的简单交叉淡入和 TransitionMixEngine 共用：只做「就绪校验 + 起播 + 监听发布」，
     * 不再自己跑音量斜坡。返回 false 表示副播放器未就绪 / 不存在。
     */
    private suspend fun beginOverlap(): Boolean {
        val auxiliaryPlayer = playerB ?: return false
        if (auxiliaryPlayer.mediaItemCount == 0) return false

        // ⚡ 切换前捕获完整队列：过渡完成后 master 会换成 auxiliary 的（窗口）队列，
        //    队列 > MAX_AUXILIARY_TIMELINE_ITEMS 时窗口会被截断（后面的歌"消失"），
        //    且窗口边界的列表循环会错乱。这里先保存完整快照，切换后回填到新 master。
        val fullSnapshotBeforeSwap = ensureQueueSnapshot()

        if (auxiliaryPlayer.playbackState == Player.STATE_IDLE) auxiliaryPlayer.prepare()
        if (auxiliaryPlayer.playbackState == Player.STATE_BUFFERING) {
            if (!awaitPlayerReady(auxiliaryPlayer, 3000L)) return false
        }

        val outgoingStartVolume = playerA.volume.coerceIn(0f, 1f)
        // ⚡ 淡入斜坡即将开始改写 playerA.volume，先把此刻的音量快照下来，供中途被打断时
        //    还原（restoreMasterVolumeAfterAbortedTransition）。
        preTransitionMasterVolume = outgoingStartVolume
        // 混音增益的基准：出场轨此刻的真实音量（含 ReplayGain、用户音量），但去掉焦点闪避
        // ——每帧写入时会再乘一次 focusDuckScale。不这样做的话，交叉一开始 master 就被写成
        // 「用户音量」，ReplayGain 归一化在过渡瞬间丢失（安静曲突然变大 / 响亮曲突然变小）。
        managedMasterBaseVolume = if (focusDuckScale > 0f) {
            (outgoingStartVolume / focusDuckScale).coerceIn(0f, 1f)
        } else {
            outgoingStartVolume
        }
        auxiliaryPlayer.volume = 0f
        if (!playerA.isPlaying && playerA.playbackState == Player.STATE_READY) playerA.play()
        auxiliaryPlayer.playWhenReady = true
        auxiliaryPlayer.play()

        val outgoingPlayer = playerA
        val incomingPlayer = auxiliaryPlayer

        incomingPlayer.repeatMode = outgoingPlayer.repeatMode
        incomingPlayer.shuffleModeEnabled = outgoingPlayer.shuffleModeEnabled
        outgoingPlayer.pauseAtEndOfMediaItems = true
        incomingPlayer.pauseAtEndOfMediaItems = false
        onTransitionDisplayPlayerListeners.forEach { it(incomingPlayer) }

        overlapSnapshot = fullSnapshotBeforeSwap
        return true
    }

    /** 完成主/备对调、队列回填与备机清理（交叉已结束）。 */
    private fun finishOverlapTakeover() {
        val outgoingPlayer = playerA
        val incomingPlayer = playerB ?: return
        val fullSnapshotBeforeSwap = overlapSnapshot ?: ensureQueueSnapshot()

        outgoingPlayer.volume = 0f
        // 新 master 继承用户音量 × ReplayGain，避免接管瞬间音量跳变。
        incomingPlayer.volume =
            ((incomingTrackReplayGainVolume ?: 1f) * companionBaseVolume * focusDuckScale)
                .coerceIn(0f, 1f)
        postTakeoverVolume = incomingPlayer.volume
        incomingTrackReplayGainVolume = null
        // 过渡正常走完，快照已无恢复用途；新 master 的音量以上面这行为准。
        preTransitionMasterVolume = null

        removeMasterPlayerListeners(outgoingPlayer)

        playerA = incomingPlayer
        playerB = outgoingPlayer
        // ⚡ 主/备已对调：过渡实质完成，标记进入收尾阶段，此后 cancelNext 不再打断/改音量。
        transitionSwapped = true
        managedOverlapActive = false
        managedMasterGain = 1f
        managedMasterBaseVolume = companionBaseVolume
        activeWindowStartIndex = preparedWindowStartIndex
        activePlayerUsesWindowedQueue = preparedPlayerUsesWindowedQueue
        resetPreparedWindowState()

        // DSP 实例跟随播放器一起对调：新 master 的链就是原副播放器的链。
        // 旧 master（现备机）的 DSP 立即清空，避免残留效果在下次预载时被误用。
        val previousMasterProcessor = masterTransitionProcessor
        masterTransitionProcessor = auxiliaryTransitionProcessor
        auxiliaryTransitionProcessor = previousMasterProcessor
        auxiliaryTransitionProcessor?.params?.reset()

        playerA.pauseAtEndOfMediaItems = false
        playerB?.pauseAtEndOfMediaItems = false
        addMasterPlayerListeners(playerA)
        if (playerA.playWhenReady) requestAudioFocus()

        onPlayerSwappedListeners.toList().forEach { listener ->
            runCatching { listener(playerA) }.onFailure { error ->
                Timber.tag("TransitionDebug").w(error, "player swap listener failed")
            }
        }
        _activeAudioSessionId.value = playerA.audioSessionId

        // ⚡ 完整队列回填：auxiliary 预加载的是窗口队列（队列 > 200 首时），直接作为新
        //    master 会导致列表消失 / 列表循环错乱。用切换前保存的完整快照重建新 master
        //    队列。注意不要 stop()：当前曲目正在播放，stop 会打断输出引发爆音；
        //    就绪状态下 setMediaItems 会无缝替换队列（当前曲目与进度保持不变）。
        if (activePlayerUsesWindowedQueue || playerA.mediaItemCount != fullSnapshotBeforeSwap.size) {
            try {
                val resolvedTarget = playerA.currentMediaItem
                val fullItems = fullSnapshotBeforeSwap.map { item ->
                    if (resolvedTarget != null && item.mediaId == resolvedTarget.mediaId) resolvedTarget else item
                }
                val targetAbsIndex = fullItems.indexOfFirst { it.mediaId == resolvedTarget?.mediaId }
                    .takeIf { it >= 0 } ?: 0
                val currentPos = playerA.currentPosition
                playerA.setMediaItems(fullItems, targetAbsIndex, currentPos)
                if (playerA.playbackState == Player.STATE_IDLE) playerA.prepare()
                if (playerA.playWhenReady && !playerA.isPlaying) playerA.play()
                activeWindowStartIndex = 0
                activePlayerUsesWindowedQueue = false
                queueSnapshot = fullItems
                Timber.tag("TransitionDebug").d(
                    "Backfilled full queue into master (size=%d, index=%d) after windowed transition",
                    fullItems.size, targetAbsIndex
                )
            } catch (e: Exception) {
                Timber.tag("TransitionDebug").w(e, "Failed to backfill full queue after transition")
            }
        }

        playerB?.pause()
        playerB?.stop()
        playerB?.clearMediaItems()

        overlapSnapshot = null
        setPauseAtEndOfMediaItems(false)
    }

    // ─── 智能过渡：TransitionMixEngine 驱动的双轨混音接口 ─────────────────────

    /** 手动驱动的交叉是否进行中。 */
    fun isManagedOverlapRunning(): Boolean = managedOverlapActive

    /** 副播放器是否已预载并就绪。 */
    fun isAuxiliaryPrepared(): Boolean {
        val auxiliary = playerB ?: return false
        return auxiliary.mediaItemCount > 0 && auxiliary.playbackState == Player.STATE_READY
    }

    fun auxiliaryPlaybackState(): Int = playerB?.playbackState ?: Player.STATE_IDLE

    fun auxiliaryHasItems(): Boolean = (playerB?.mediaItemCount ?: 0) > 0

    /**
     * 按随机 / 循环规则取真正的「下一首」。
     *
     * 不能复用 [getNextTransitionTarget] 的「绝对索引 + 1」：随机播放时 ExoPlayer 的
     * timeline 顺序不变，真正的下一首由 shuffle order 决定，预载必须与 pending 一致。
     */
    fun getPendingTransitionTarget(): TransitionTarget? {
        if (!::playerA.isInitialized) return null
        // 单曲循环：下一首就是当前曲本身（从 0 预载到副播放器做曲尾→曲首交叉淡入）。
        val nextIndex = if (playerA.repeatMode == Player.REPEAT_MODE_ONE) {
            playerA.currentMediaItemIndex
        } else {
            playerA.nextMediaItemIndex
        }
        if (nextIndex == C.INDEX_UNSET || nextIndex < 0) return null
        val nextItem = playerA.getMediaItemAt(nextIndex)
        val snapshot = ensureQueueSnapshot()
        val index = findMediaItemIndex(snapshot, nextItem.mediaId, C.INDEX_UNSET)
        if (index == C.INDEX_UNSET) return null
        return TransitionTarget(mediaItem = nextItem, absoluteIndex = index, queueSize = snapshot.size)
    }

    /** 启动由引擎手动接管的交叉（不跑内置音量斜坡）。 */
    suspend fun startManagedOverlap(): Boolean {
        if (transitionRunning) return false
        val auxiliary = playerB ?: return false
        if (auxiliary.mediaItemCount == 0 || auxiliary.playbackState != Player.STATE_READY) return false
        // 接管前校验备机没停在结尾（否则接管后立刻静音）。
        val auxiliaryDuration = auxiliary.duration
        if (auxiliaryDuration != C.TIME_UNSET && auxiliaryDuration > 0L &&
            auxiliary.currentPosition >= auxiliaryDuration - 500L
        ) {
            return false
        }

        transitionJob?.cancel()
        // 世代号：复用手动过渡的清理规则（cancelNext 只会打断"真的换了 master"的场景）。
        transitionGeneration++
        transitionRunning = true
        transitionSwapped = false
        transitionSourceMediaId = playerA.currentMediaItem?.mediaId
        transitionStartedAtMs = SystemClock.elapsedRealtime()

        if (!beginOverlap()) {
            transitionRunning = false
            transitionSourceMediaId = null
            transitionSwapped = false
            transitionStartedAtMs = 0L
            return false
        }
        managedOverlapActive = true
        managedMasterGain = 1f
        return true
    }

    /** 每帧写入两路音量：masterGain 已含等功率 / 响度匹配 / 限幅的合成结果。 */
    fun applyManagedMixVolumes(masterGain: Float, auxiliaryGain: Float) {
        if (!::playerA.isInitialized) return
        managedMasterGain = masterGain.coerceIn(0f, 1f)
        setPlayerVolume(playerA, managedMasterBaseVolume * managedMasterGain)
        // 副播放器沿用 ReplayGain 目标（若已算出）与用户音量，保证接管后电平连续。
        val incomingGain = (incomingTrackReplayGainVolume ?: 1f) * companionBaseVolume
        playerB?.volume = (auxiliaryGain * incomingGain * focusDuckScale).coerceIn(0f, 1f)
    }

    fun setManagedTransitionDspFrom(snapshot: TransitionDspSnapshot) {
        masterTransitionProcessor?.let { snapshot.applyTo(it.params) }
    }

    fun setManagedTransitionDspTo(snapshot: TransitionDspSnapshot) {
        auxiliaryTransitionProcessor?.let { snapshot.applyTo(it.params) }
    }

    fun clearManagedTransitionDsp() {
        masterTransitionProcessor?.params?.reset()
        auxiliaryTransitionProcessor?.params?.reset()
    }

    /** 完成接管：对调主/备并触发过渡结束回调。 */
    fun completeManagedOverlap() {
        if (!managedOverlapActive) return
        // ⚡ 备机在收尾前被外部清空（队列变更 / cancelNext）：直接对调会把空队列换到 master，
        //    表现为接管瞬间"没有下一首、播放停止"。这种情况必须回滚。
        val auxiliary = playerB
        if (auxiliary == null || auxiliary.mediaItemCount == 0) {
            abortManagedOverlap("aux cleared before completion")
            return
        }
        finishOverlapTakeover()

        if (!transitionSwapped) {
            // 对调失败（备机在收尾前消失）：直接回滚，交还原生播放。
            managedOverlapActive = false
            managedMasterGain = 1f
            transitionRunning = false
            transitionSourceMediaId = null
            auxTransitionStopAndClear()
            clearManagedTransitionDsp()
            restoreMasterVolumeAfterAbortedTransition()
            setPauseAtEndOfMediaItems(false)
            onTransitionFinishedListeners.toList().forEach { listener ->
                runCatching { listener() }.onFailure { error ->
                    Timber.tag("TransitionDebug").w(error, "transition finished listener failed")
                }
            }
            return
        }

        transitionRunning = false
        transitionSourceMediaId = null
        transitionSwapped = false
        lastTransitionFinishedAtMs = SystemClock.elapsedRealtime()
        if (transitionStartedAtMs > 0L) {
            PerformanceMetrics.recordTiming(
                PerformanceMetrics.Timings.TRANSITION,
                SystemClock.elapsedRealtime() - transitionStartedAtMs
            )
            transitionStartedAtMs = 0L
        }
        if (pendingFloatOutputRebuild) {
            pendingFloatOutputRebuild = false
            rebuildPlayersPreservingMasterState(
                "Deferred Hi-Fi float output update after managed transition"
            )
        }
        onTransitionFinishedListeners.toList().forEach { listener ->
                        runCatching { listener() }.onFailure { error ->
                            Timber.tag("TransitionDebug").w(error, "transition finished listener failed")
                        }
                    }
    }

    /** 中止手动交叉：停备机、还原 master 音量并通知过渡结束。 */
    fun abortManagedOverlap(reason: String) {
        if (!managedOverlapActive && !transitionRunning) return
        Timber.tag("TransitionDebug").w("Abort managed overlap: %s", reason)
        transitionJob?.cancel()
        managedOverlapActive = false
        managedMasterGain = 1f
        auxTransitionStopAndClear()
        // 中止后必须清掉两路 DSP：否则残留的 active=true 会把 master 继续按半程分频/闷化处理。
        clearManagedTransitionDsp()
        restoreMasterVolumeAfterAbortedTransition()
        transitionRunning = false
        transitionSourceMediaId = null
        transitionSwapped = false
        resetPreparedWindowState()
        overlapSnapshot = null
        incomingTrackReplayGainVolume = null
        setPauseAtEndOfMediaItems(false)
        onTransitionFinishedListeners.toList().forEach { listener ->
                        runCatching { listener() }.onFailure { error ->
                            Timber.tag("TransitionDebug").w(error, "transition finished listener failed")
                        }
                    }
    }

    /**
     * 接管后 watchdog 用：备机静音，master 被压成静音时按接管值兜底恢复。
     *
     * 不无条件写回 postTakeoverVolume：接管后 3s 内用户拖音量、焦点闪避、
     * ReplayGain 都可能改写 master 音量，强行覆盖会把用户音量弹回接管瞬间的值。
     */
    fun normalizeVolumesAfterManagedTakeover() {
        if (!::playerA.isInitialized) return
        managedMasterGain = 1f
        if (playerA.volume <= 0.001f) {
            playerA.volume = postTakeoverVolume.coerceIn(0f, 1f)
        }
        playerB?.volume = 0f
    }

    private fun auxTransitionStopAndClear() {
        playerB?.takeIf { it.mediaItemCount > 0 }?.let { auxiliary ->
            runCatching {
                auxiliary.stop()
                auxiliary.clearMediaItems()
            }
        }
    }

    private fun ensureQueueSnapshot(): List<MediaItem> {
        // Single guard: isEmpty() short-circuits the windowed-queue size check, so
        // refreshQueueSnapshotFromMaster() is called at most once per invocation.
        if (queueSnapshot.isEmpty() ||
            (!activePlayerUsesWindowedQueue && queueSnapshot.size != playerA.mediaItemCount)
        ) {
            refreshQueueSnapshotFromMaster(windowStartIndex = 0, usesWindowedQueue = false)
        }
        return queueSnapshot
    }

    private fun refreshQueueSnapshotFromMaster(windowStartIndex: Int, usesWindowedQueue: Boolean) {
        if (!::playerA.isInitialized) return

        val count = playerA.mediaItemCount
        if (count <= 0) {
            queueSnapshot = emptyList()
            activeWindowStartIndex = 0
            activePlayerUsesWindowedQueue = false
            return
        }

        val items = ArrayList<MediaItem>(count)
        for (i in 0 until count) {
            items.add(playerA.getMediaItemAt(i))
        }

        queueSnapshot = items
        activeWindowStartIndex = windowStartIndex
        activePlayerUsesWindowedQueue = usesWindowedQueue
    }

    private fun resolveCurrentAbsoluteIndex(mediaItem: MediaItem, snapshot: List<MediaItem>): Int {
        if (snapshot.isEmpty()) return C.INDEX_UNSET

        val playerIndex = playerA.currentMediaItemIndex
        if (activePlayerUsesWindowedQueue) {
            val absoluteIndex = activeWindowStartIndex + playerIndex
            if (absoluteIndex in snapshot.indices &&
                snapshot[absoluteIndex].mediaId == mediaItem.mediaId
            ) {
                return absoluteIndex
            }
        } else if (playerIndex in snapshot.indices &&
            snapshot[playerIndex].mediaId == mediaItem.mediaId
        ) {
            return playerIndex
        }

        return findMediaItemIndex(snapshot, mediaItem.mediaId, preferAfterExclusive = C.INDEX_UNSET)
    }

    private fun findMediaItemIndex(
        items: List<MediaItem>,
        mediaId: String,
        preferAfterExclusive: Int
    ): Int {
        var fallback = C.INDEX_UNSET
        for (i in items.indices) {
            if (items[i].mediaId == mediaId) {
                if (preferAfterExclusive != C.INDEX_UNSET && i > preferAfterExclusive) return i
                if (fallback == C.INDEX_UNSET) fallback = i
            }
        }
        return fallback
    }

    private fun auxiliaryWindowBounds(targetIndex: Int, count: Int): Pair<Int, Int> {
        if (count <= MAX_AUXILIARY_TIMELINE_ITEMS) return 0 to count

        val halfWindow = MAX_AUXILIARY_TIMELINE_ITEMS / 2
        var start = (targetIndex - halfWindow).coerceAtLeast(0)
        var end = (start + MAX_AUXILIARY_TIMELINE_ITEMS).coerceAtMost(count)
        start = (end - MAX_AUXILIARY_TIMELINE_ITEMS).coerceAtLeast(0)
        return start to end
    }

    private fun resetPreparedWindowState() {
        preparedWindowStartIndex = 0
        preparedPlayerUsesWindowedQueue = false
    }

    private suspend fun awaitPlayerReady(player: ExoPlayer, timeoutMs: Long): Boolean {
        if (player.playbackState == Player.STATE_READY) return true
        return kotlinx.coroutines.withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine { cont ->
                val listener = object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (playbackState != Player.STATE_BUFFERING) {
                            player.removeListener(this)
                            if (cont.isActive) cont.resume(playbackState == Player.STATE_READY)
                        }
                    }
                }
                player.addListener(listener)
                cont.invokeOnCancellation { player.removeListener(listener) }
            }
        } ?: false
    }


    fun release() {
        transitionJob?.cancel()
        preResolutionJob?.cancel()
        cancelAudioOffloadFallback()
        scope.coroutineContext[Job]?.cancel()
        abandonAudioFocus()
        // 释放 USB 独占接口与 native 线程，避免 Service 销毁后仍持续发送静音流。
        runCatching { com.theveloper.pixelplay.data.service.usb.UsbAudioOutput.stop() }
        if (::playerA.isInitialized) {
            removeMasterPlayerListeners(playerA)
            onPlayerAboutToBeReleasedListener?.invoke(playerA)
            playerA.release()
        }
        playerB?.release()
        playerB = null
        isReleased = true
    }
}
