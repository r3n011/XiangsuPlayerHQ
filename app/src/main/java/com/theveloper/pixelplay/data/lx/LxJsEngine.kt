package com.theveloper.pixelplay.data.lx

import com.theveloper.pixelplay.utils.AppLocaleManager
import com.theveloper.pixelplay.R

import android.content.Context
import android.util.Base64
import android.util.Log
import com.whl.quickjs.android.QuickJSLoader
import com.whl.quickjs.wrapper.JSCallFunction
import com.whl.quickjs.wrapper.QuickJSContext
import com.theveloper.pixelplay.data.plugin.XsLog
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.spec.X509EncodedKeySpec
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 落雪 userApi JS 引擎（支持同时加载多个 JS）。
 *
 * 对齐 lx-music-mobile 的 user-api-preload.js 协议：
 *  - 每个 JS 脚本运行在独立的 QuickJS 上下文中（多实例隔离，可同时加载）
 *  - lx.request 为异步非阻塞（脚本发请求 -> 原生异步 HTTP -> response 事件回传），
 *    因此脚本内部的 Promise.allSettled / 并发请求可以真正并行，不再串行阻塞 JS 线程
 *  - setTimeout / clearTimeout 由原生定时器驱动
 *  - 完整 utils.crypto（aesEncrypt / rsaEncrypt / md5 / randomBytes）与
 *    utils.buffer（from / bufToString）加密工具
 *  - EVENT_NAMES / version / env / currentScriptInfo 等字段
 *  - search / getPlayUrl 按音源路由到注册了该音源的具体脚本实例；
 *    多个脚本注册同名音源时按加载顺序逐个尝试，直到成功
 */
@Singleton
class LxJsEngine @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val fileStore: LxFileStore,
) {
    /** 单个 JS 脚本的独立运行实例（QuickJS 上下文 + 音源 + 异步状态） */
    private class EngineInstance(
        val fileName: String,
        val ctx: QuickJSContext,
        val sources: Map<String, LxSourceInfo>,
        val scriptInfo: LxScriptInfo,
        val versionName: String,
        /** 该上下文固定的执行线程（QuickJS 非线程安全，必须始终在同一线程操作） */
        val dispatcher: CoroutineDispatcher,
        val pendingCalls: ConcurrentHashMap<String, CompletableDeferred<String>>,
        val scriptRequests: ConcurrentHashMap<String, Job>,
        val timeoutIds: ConcurrentHashMap<Long, ScheduledFuture<*>>,
    ) {
        /** 连续失败次数（仅诊断用） */
        val consecutiveFailures = java.util.concurrent.atomic.AtomicInteger(0)

        /** 熔断截止时间（毫秒时间戳）：冷却期内降低该脚本优先级，避免反复浪费超时预算 */
        @Volatile
        var cooldownUntilMs: Long = 0L

        /**
         * 近期取链失败的歌曲 key → 最后失败时间。
         * 熔断按「不同歌曲」计数：同一首歌多档音质重试只算一次，
         * 避免连续解析时单曲多档失败把脚本误判为整体不可用。
         */
        val failedSongs = ConcurrentHashMap<String, Long>()

        /** 最近一次成功时间（毫秒时间戳） */
        @Volatile
        var lastSuccessAtMs: Long = 0L
    }

    /**
     * QuickJS 工作线程：每个上下文固定绑定一条线程。
     * 多线程并行加载/调用（此前单线程串行是「首启 30~60s」的主因）；
     * 某脚本死循环只会占住自己这条线程，[replace] 可在超时后丢弃卡死线程、换新线程继续加载。
     */
    private class QjsWorker(val index: Int) {
        @Volatile
        var executor: java.util.concurrent.ExecutorService = newExecutor(index)

        @Volatile
        var dispatcher: CoroutineDispatcher = executor.asCoroutineDispatcher()

        fun replace() {
            runCatching { executor.shutdownNow() }
            executor = newExecutor(index)
            dispatcher = executor.asCoroutineDispatcher()
        }

        private fun newExecutor(index: Int) = Executors.newSingleThreadExecutor { r ->
            Thread(r, "lx-qjs-$index").apply { isDaemon = true }
        }
    }

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val mutex = Mutex()

    companion object {
        private const val TAG = "LxJsEngine"

        /** 并行加载/执行的 QuickJS 工作线程数（4 条线程足以覆盖 28 脚本包，且内存可控） */
        private const val QJS_WORKER_COUNT = 4

        /** 单脚本 eval（含顶层执行）超时：死循环脚本不再永久占住管线 */
        const val SCRIPT_EVAL_TIMEOUT_MS = 10_000L

        /** 等待脚本用 setTimeout 异步注册音源的上限（原 2000ms，实时检测已注册即提前结束） */
        private const val SOURCE_REGISTER_WAIT_MS = 800L

        /** 单脚本 musicUrl 调用超时（原 20s：多脚本串行时会拖到分钟级） */
        const val MUSIC_URL_CALL_TIMEOUT_MS = 8_000L

        /** musicSearch 调用超时（原 30s） */
        const val MUSIC_SEARCH_CALL_TIMEOUT_MS = 10_000L

        /** 歌词 / 封面调用超时 */
        private const val LYRIC_CALL_TIMEOUT_MS = 10_000L

        /** 单次取链（同音源多脚本竞赛 + 整个 getPlayUrl）总预算 */
        const val PLAY_URL_TOTAL_TIMEOUT_MS = 10_000L

        /** 熔断窗口内「不同歌曲」失败次数达到该值才进入冷却（同一首歌多档重试只算一次） */
        private const val FAILURE_SONG_THRESHOLD = 5

        /** 失败计数窗口：只统计该时间窗内不同歌曲的失败 */
        private const val FAILURE_WINDOW_MS = 30_000L

        /** 熔断冷却时长（冷却后仍会做半开探测，不再整段跳过） */
        private const val COOLDOWN_MS = 15_000L

        /** 半开探测失败后的再次冷却时长 */
        private const val PROBE_COOLDOWN_MS = 8_000L
    }

    private val qjsWorkers = List(QJS_WORKER_COUNT) { QjsWorker(it) }
    private val workerCursor = java.util.concurrent.atomic.AtomicInteger(0)

    private fun nextWorker(): QjsWorker =
        qjsWorkers[Math.floorMod(workerCursor.getAndIncrement(), QJS_WORKER_COUNT)]
    private val timerExecutor = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "lx-timer").apply { isDaemon = true }
    }

    @Volatile private var loaderInited = false
    /** 引擎是否至少成功加载了一个脚本 */
    @Volatile private var inited: Boolean = false
    /** 已加载的脚本实例：fileName -> EngineInstance */
    @Volatile private var instances: Map<String, EngineInstance> = emptyMap()
    /** 音源 -> 注册该音源的 JS 文件名列表（按加载顺序） */
    @Volatile private var sourceIndex: Map<String, List<String>> = emptyMap()
    /** 聚合后的音源信息（多脚本同名源后者覆盖，仅用于 UI 展示） */
    @Volatile private var sources: Map<String, LxSourceInfo> = emptyMap()

    /** 取链进行中请求去重：key -> Deferred，防止预解析/探测/播放同时重复调用同一首歌 */
    private val playUrlInFlight = ConcurrentHashMap<String, Deferred<String?>>()

    /** 脚本更新提醒（lx `updateAlert`）：脚本作者可在 init 时提示新版本与更新地址。 */
    data class LxUpdateAlert(
        val fileName: String,
        val scriptName: String,
        val log: String,
        val updateUrl: String,
    )

    private val _updateAlerts = MutableStateFlow<List<LxUpdateAlert>>(emptyList())
    val updateAlerts: StateFlow<List<LxUpdateAlert>> = _updateAlerts.asStateFlow()

    /** 用户忽略某个脚本的更新提醒（本次运行不再显示；脚本重新加载后会再次提示） */
    fun dismissUpdateAlert(fileName: String) {
        _updateAlerts.value = _updateAlerts.value.filterNot { it.fileName == fileName }
    }

    // ⚡ 音源临时开关：source -> enabled（仅运行时生效，不持久化；默认全部启用）
    private val sourceEnabled = ConcurrentHashMap<String, Boolean>()
    private val _sourceToggles = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val sourceToggles: StateFlow<Map<String, Boolean>> = _sourceToggles.asStateFlow()

    /** 设置某个音源的临时开关状态（false 时该音源的搜索/取链接全部跳过） */
    fun setSourceEnabled(source: String, enabled: Boolean) {
        sourceEnabled[source] = enabled
        _sourceToggles.value = sourceEnabled.toMap()
        Log.d(TAG, "setSourceEnabled $source -> $enabled")
    }

    /** 查询某个音源当前是否启用 */
    fun isSourceEnabled(source: String): Boolean = sourceEnabled[source] ?: true

    // ── 平台 → 音源脚本 路由（持久化，首个脚本为首选） ──────────────────
    private val routingPrefs by lazy {
        appContext.getSharedPreferences("lx_source_routing", Context.MODE_PRIVATE)
    }

    private val _sourceRouting = MutableStateFlow(loadRouting())
    val sourceRouting: StateFlow<Map<String, List<String>>> = _sourceRouting.asStateFlow()

    private fun loadRouting(): Map<String, List<String>> = runCatching {
        val raw = routingPrefs.getString("routes", null) ?: return emptyMap()
        val obj = JSONObject(raw)
        buildMap {
            obj.keys().forEach { key ->
                val arr = obj.optJSONArray(key) ?: return@forEach
                val list = (0 until arr.length()).mapNotNull { i ->
                    arr.optString(i).takeIf { it.isNotBlank() }
                }
                if (list.isNotEmpty()) put(key, list)
            }
        }
    }.getOrDefault(emptyMap()).also {
        XsLog.i(XsLog.ROUTER, "loaded %d routes from prefs", it.size)
    }

    private fun persistRouting(routes: Map<String, List<String>>) {
        val obj = JSONObject()
        routes.forEach { (platform, files) -> obj.put(platform, JSONArray(files)) }
        routingPrefs.edit().putString("routes", obj.toString()).apply()
    }

    private fun setRoutes(routes: Map<String, List<String>>) {
        _sourceRouting.value = routes
        persistRouting(routes)
        XsLog.i(XsLog.ROUTER, "routes updated: %s", routes.entries.joinToString { "${it.key}->${it.value.joinToString(",")}" })
    }

    /** 平台连接一个脚本（已存在则忽略） */
    fun addSourceRoute(platform: String, fileName: String) {
        val current = _sourceRouting.value
        val list = current[platform].orEmpty()
        if (fileName in list) {
            XsLog.d(XsLog.ROUTER, "connect %s -> %s ignored (exists)", platform, fileName)
            return
        }
        XsLog.i(XsLog.ROUTER, "connect %s -> %s", platform, fileName)
        setRoutes(current + (platform to (list + fileName)))
    }

    /** 断开平台与脚本的连接 */
    fun removeSourceRoute(platform: String, fileName: String) {
        val current = _sourceRouting.value
        val list = current[platform].orEmpty().filterNot { it == fileName }
        XsLog.i(XsLog.ROUTER, "disconnect %s -x %s", platform, fileName)
        setRoutes(if (list.isEmpty()) current - platform else current + (platform to list))
    }

    /** 把某个脚本设为该平台的首选（顺序第一位） */
    fun setPreferredSource(platform: String, fileName: String) {
        val current = _sourceRouting.value
        val list = current[platform].orEmpty()
        if (fileName !in list) return
        XsLog.i(XsLog.ROUTER, "prefer %s -> %s", platform, fileName)
        setRoutes(current + (platform to (listOf(fileName) + list.filterNot { it == fileName })))
    }

    /** 自动连接：每个平台连接所有提供该平台的脚本（按加载顺序，首个为首选） */
    fun autoRouteSources() {
        val next = _sourceRouting.value.toMutableMap()
        var connected = 0
        sourceIndex.forEach { (source, files) ->
            val existing = next[source].orEmpty().filter { it in files }
            val merged = existing + files.filter { it !in existing }
            if (merged.isNotEmpty()) {
                connected += merged.size - existing.size
                next[source] = merged
            }
        }
        XsLog.i(XsLog.ROUTER, "auto-connect: +%d links across %d platforms", connected, sourceIndex.size)
        setRoutes(next)
    }

    fun clearSourceRoutes() {
        XsLog.i(XsLog.ROUTER, "clear all routes")
        setRoutes(emptyMap())
    }

    /** 解析平台实际使用的脚本顺序：路由优先，未路由的脚本作为兜底追加 */
    private fun targetsFor(source: String): List<String> {
        val all = sourceIndex[source].orEmpty()
        if (all.isEmpty()) return emptyList()
        val mapped = _sourceRouting.value[source].orEmpty().filter { it in all }
        val result = if (mapped.isEmpty()) all else mapped + all.filter { it !in mapped }
        val now = System.currentTimeMillis()
        // ⚡ 熔断：冷却中的脚本排到后面；若全部在冷却，只取最早到期的那个做半开探测，
        //    不再返回空列表（此前 targetsFor 回退全集、getPlayUrl 又二次过滤冷却脚本，
        //    导致全部冷却时 0ms 直接失败）。
        val (healthy, cooling) = result.partition { fileName ->
            val inst = instances[fileName] ?: return@partition false
            inst.cooldownUntilMs <= now
        }
        val effective = if (healthy.isNotEmpty()) {
            healthy
        } else {
            cooling.sortedBy { instances[it]?.cooldownUntilMs ?: Long.MAX_VALUE }.take(1)
        }
        if (effective.size > 1) {
            XsLog.d(XsLog.ROUTER, "targets for %s: %s (mapped=%s)", source, effective.joinToString(","), mapped.joinToString(","))
        }
        return effective
    }
    /** 当前存活的所有 QuickJS 上下文（销毁时移除，避免对已销毁上下文求值） */
    private val liveCtxs = ConcurrentHashMap.newKeySet<QuickJSContext>()
    /** 当前正在执行的 JS 上下文（用于原生回调定位所属实例） */
    private val currentCtx = ThreadLocal<QuickJSContext>()

    @Volatile var lastError: String? = null
        private set

    // 供统一解析器做“限流/网络错误”分类的轻量信号。
    @Volatile private var lastRateLimitedAtMs: Long = 0L
    @Volatile private var lastNetworkErrorAtMs: Long = 0L
    @Volatile private var lastCallTimeoutAtMs: Long = 0L

    fun wasRateLimitedRecently(windowMs: Long = 30_000L): Boolean =
        System.currentTimeMillis() - lastRateLimitedAtMs <= windowMs

    fun wasNetworkErrorRecently(windowMs: Long = 30_000L): Boolean =
        System.currentTimeMillis() - lastNetworkErrorAtMs <= windowMs

    fun wasCallTimeoutRecently(windowMs: Long = 30_000L): Boolean =
        System.currentTimeMillis() - lastCallTimeoutAtMs <= windowMs

    private fun recordHttpResult(response: LxHttpResponse) {
        val now = System.currentTimeMillis()
        when {
            response.statusCode == 429 || response.statusCode == 503 -> lastRateLimitedAtMs = now
            response.statusCode == 0 || response.error != null -> lastNetworkErrorAtMs = now
        }
    }

    private val callCounter = AtomicLong(0)

    // ── 生命周期 ──────────────────────────────────────────────────────────

    suspend fun ready(): Boolean = mutex.withLock {
        lastError = null
        // 每次（重新）加载清空上一轮的更新提醒，脚本会重新发出
        _updateAlerts.value = emptyList()
        if (inited && instances.isNotEmpty()) return@withLock true
        if (!loaderInited) {
            try {
                QuickJSLoader.init()
                loaderInited = true
                Log.d(TAG, "QuickJSLoader.init() OK")
            } catch (t: Throwable) {
                Log.e(TAG, "QuickJSLoader.init() FAILED", t)
                lastError = AppLocaleManager.getString(R.string.ui_quickjsloader_init_failed, (t.message).toString())
                return@withLock false
            }
        }

        val files = fileStore.listFiles()
        if (files.isEmpty()) {
            lastError = AppLocaleManager.getString(R.string.ui_no_javascript_files_imported)
            return@withLock false
        }

        val startedAt = System.currentTimeMillis()
        // ⚡ 并行加载：每个脚本绑定一条 QuickJS 工作线程（共 4 条），28 脚本包从
        //   「串行 + 每脚本最多 2s 注册等待」的 30~60s 降到数秒；eval 超时的线程被
        //   丢弃换新，死循环脚本不再阻塞整条管线。
        val results = coroutineScope {
            files.map { file -> async(Dispatchers.IO) { loadOneScript(file) } }.awaitAll()
        }

        val loaded = LinkedHashMap<String, EngineInstance>()
        val index = LinkedHashMap<String, MutableList<String>>()
        val errors = mutableListOf<String>()
        var anySuccess = false

        results.forEach { result ->
            result.error?.let { errors += it }
            val inst = result.instance ?: return@forEach
            loaded[inst.fileName] = inst
            anySuccess = true
            inst.sources.keys.forEach { index.getOrPut(it) { mutableListOf() }.add(inst.fileName) }
        }
        Log.d(TAG, "load ${files.size} scripts -> ${loaded.size} ok in ${System.currentTimeMillis() - startedAt}ms")

        instances = loaded
        sourceIndex = index.mapValues { it.value.toList() }
        // 路由表清理：脚本被删除 / 平台不再由任何脚本提供时，自动移除对应路由
        runCatching {
            val available = sourceIndex
            val pruned = _sourceRouting.value.mapValues { (platform, files) ->
                files.filter { file -> file in available[platform].orEmpty() }
            }.filterValues { it.isNotEmpty() }
            if (pruned != _sourceRouting.value) setRoutes(pruned)
        }
        sources = LinkedHashMap<String, LxSourceInfo>().apply {
            loaded.values.forEach { putAll(it.sources) }
        }
        inited = anySuccess
        if (!anySuccess) {
            lastError = errors.joinToString("；").ifBlank { AppLocaleManager.getString(R.string.ui_could_not_load_javascript) }
        } else if (errors.isNotEmpty()) {
            Log.w(TAG, "部分 JS 加载失败: ${errors.joinToString("；")}")
        }
        anySuccess
    }

    private class ScriptLoadResult(
        val instance: EngineInstance?,
        val error: String?,
    )

    /**
     * 加载单个脚本（并行执行单元）：创建上下文 → 注入 shim → eval → 等待异步注册 → 读音源。
     * eval 有超时；超时说明线程卡死在原生执行中，丢弃该工作线程并换新线程，避免拖死整条管线。
     */
    private suspend fun loadOneScript(file: java.io.File): ScriptLoadResult {
        val js = fileStore.content(file)
        if (js.isNullOrBlank()) {
            return ScriptLoadResult(
                null,
                AppLocaleManager.getString(R.string.ui_file_is_empty_or_could_not_be_read, file.name)
            )
        }
        val worker = nextWorker()
        val c = runCatching {
            withTimeoutOrNull(SCRIPT_EVAL_TIMEOUT_MS) {
                withContext(worker.dispatcher) { QuickJSContext.create() }
            }
        }.getOrNull() ?: run {
            worker.replace()
            return ScriptLoadResult(
                null,
                AppLocaleManager.getString(
                    R.string.ui_could_not_create_quickjs_engine_device_abi_may_be_unsupported,
                    file.name
                )
            )
        }
        liveCtxs.add(c)

        val srcs = try {
            withTimeoutOrNull(SCRIPT_EVAL_TIMEOUT_MS) {
                withContext(worker.dispatcher) {
                    injectLxShim(c)
                    evalCtx(c, js, file.name)
                    // 少量 tick 让脚本内同步/微任务完成（原 20 次，收益很低）
                    repeat(8) { runCatching { evalCtx(c, "null", "tick$it") } }
                    // 允许 init 阶段用 setTimeout 异步注册音源：注册完成立即结束，最多等 800ms
                    val deadline = System.currentTimeMillis() + SOURCE_REGISTER_WAIT_MS
                    while (System.currentTimeMillis() < deadline) {
                        val done = evalCtx(c, "__pixelplay_get_done_js()", "done")
                        if (done is Number && done.toInt() == 1) break
                        runCatching { evalCtx(c, "null", "tick") }
                        delay(10)
                    }
                    readSourcesFromJs(c)
                }
            } ?: run {
                worker.replace()
                Log.e(TAG, "${file.name} eval timeout ${SCRIPT_EVAL_TIMEOUT_MS}ms, worker replaced")
                liveCtxs.remove(c)
                return ScriptLoadResult(
                    null,
                    AppLocaleManager.getString(
                        R.string.ui_javascript_parsing_or_execution_failed,
                        file.name, "Timeout", "eval timeout"
                    )
                )
            }
        } catch (t: Throwable) {
            Log.e(TAG, "${file.name} eval FAILED", t)
            runCatching { withTimeoutOrNull(2_000) { withContext(worker.dispatcher) { c.destroy() } } }
            liveCtxs.remove(c)
            return ScriptLoadResult(
                null,
                AppLocaleManager.getString(
                    R.string.ui_javascript_parsing_or_execution_failed,
                    file.name, t.javaClass.simpleName, t.message.toString()
                )
            )
        }

        if (srcs.isEmpty()) {
            runCatching { withTimeoutOrNull(2_000) { withContext(worker.dispatcher) { c.destroy() } } }
            liveCtxs.remove(c)
            return ScriptLoadResult(
                null,
                AppLocaleManager.getString(
                    R.string.ui_no_sources_registered_after_initialization_or_script_execution_failed,
                    file.name
                )
            )
        }
        Log.d(TAG, "${file.name} sources=${srcs.keys}")
        return ScriptLoadResult(
            EngineInstance(
                fileName = file.name,
                ctx = c,
                sources = srcs,
                scriptInfo = parseScriptInfo(js, file.name),
                versionName = extractVersion(js),
                dispatcher = worker.dispatcher,
                pendingCalls = ConcurrentHashMap(),
                scriptRequests = ConcurrentHashMap(),
                timeoutIds = ConcurrentHashMap(),
            ),
            null
        )
    }

    fun isReady(): Boolean = inited && instances.isNotEmpty()

    /**
     * 等待引擎就绪：引擎尚未加载时先触发 [ready] 加载，最多等待 [timeoutMs]。
     * 解决"第一下播放就走官方 API"的问题——首次播放时落雪还在初始化，
     * 这里会多等几秒让落雪就绪，而不是立刻回退官方。
     * @return 就绪返回 true；超时仍未就绪返回 false（由调用方决定兜底）
     */
    suspend fun awaitReady(timeoutMs: Long = 15_000): Boolean {
        if (isReady()) return true
        // 触发一次加载（ready() 内部有 mutex 保护，多个协程同时调用只加载一次）
        runCatching { ready() }
        if (isReady()) return true
        // ⚡ 用户根本没导入任何音源脚本时永远不可能就绪，直接返回：
        //   否则下面的轮询会白等满 timeoutMs（getPlayUrl 每个音质一次 → 整条链卡数十秒）。
        if (runCatching { fileStore.listFiles().isEmpty() }.getOrDefault(false)) return false
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!isReady() && System.currentTimeMillis() < deadline) {
            delay(150)
        }
        return isReady()
    }

    fun getSources(): Map<String, LxSourceInfo> = sources

    /** 聚合版本显示：单脚本返回脚本名/版本，多脚本用 " + " 连接 */
    fun versionName(): String {
        if (instances.isEmpty()) return "none"
        val infos = instances.values.map { it.scriptInfo }
        val names = infos.map { it.name }.filter { it.isNotBlank() }.distinct()
        return if (names.size > 1) names.joinToString(" + ")
        else names.firstOrNull()
            ?: infos.map { it.version }.filter { it.isNotBlank() }.distinct().joinToString(" + ").ifBlank { "custom" }
    }

    fun close() {
        runCatching {
            instances.values.forEach { inst ->
                inst.pendingCalls.values.forEach { it.completeExceptionally(CancellationException("engine closed")) }
                inst.scriptRequests.values.forEach { it.cancel() }
                inst.timeoutIds.values.forEach { it.cancel(false) }
            }
            runBlocking {
                instances.values.forEach { inst ->
                    runCatching {
                        withTimeoutOrNull(3_000) {
                            withContext(inst.dispatcher) { inst.ctx.destroy() }
                        }
                    }
                    liveCtxs.remove(inst.ctx)
                }
            }
        }
        instances = emptyMap()
        sourceIndex = emptyMap()
        sources = emptyMap()
        inited = false
    }

    suspend fun reload(): Boolean {
        close()
        return ready()
    }

    // ── 多 JS 管理 API ────────────────────────────────────────────────────

    /** 所有已导入脚本的头部简介（未成功加载的脚本也解析其磁盘内容） */
    suspend fun scriptInfos(): List<LxScriptInfo> = withContext(Dispatchers.IO) {
        fileStore.listFiles().map { f ->
            instances[f.name]?.scriptInfo ?: run {
                val js = fileStore.content(f)
                if (js == null) LxScriptInfo(fileName = f.name, name = f.name)
                else parseScriptInfo(js, f.name)
            }
        }
    }

    /** 已成功加载的脚本文件名列表 */
    fun loadedFileNames(): List<String> = instances.keys.toList()

    /** 从内存中的 JS 字节解析脚本头部简介（供音源市场展示未安装脚本信息） */
    suspend fun scriptInfoFromBytes(bytes: ByteArray, fileName: String): LxScriptInfo =
        withContext(Dispatchers.IO) {
            try {
                parseScriptInfo(fileStore.decodeJsBytes(bytes), fileName)
            } catch (t: Throwable) {
                LxScriptInfo(fileName = fileName, name = fileName)
            }
        }

    /** 指定脚本注册的音源（未加载时返回空） */
    fun instanceSources(fileName: String): Map<String, LxSourceInfo> =
        instances[fileName]?.sources ?: emptyMap()

    // ── 对外 API ──────────────────────────────────────────────────────────

    suspend fun search(keyword: String, source: String, page: Int = 1, pagesize: Int = 30): LxSearchResult {
        if (!awaitReady()) return LxSearchResult(list = emptyList(), isEnd = true, total = 0)
        // ⚡ 音源临时开关：被禁用的音源直接跳过，不再发起搜索
        if (!isSourceEnabled(source)) return LxSearchResult(list = emptyList(), isEnd = true, total = 0)
        val info = mapOf(
            "keyword" to keyword,
            "page" to page,
            "pagesize" to pagesize,
            "type" to "music"
        )
        val targets = targetsFor(source)
        if (targets.isEmpty()) return LxSearchResult(list = emptyList(), isEnd = true, total = 0)
        // ⚡ 同源多脚本并行搜索：先成功先返回（原串行 + 单次 30s，慢脚本会把整页拖死）
        val raws = coroutineScope {
            targets.map { fileName ->
                async {
                    val inst = instances[fileName] ?: return@async null
                    runCatching {
                        callJs(inst, "musicSearch", source, info, timeoutMs = MUSIC_SEARCH_CALL_TIMEOUT_MS)
                    }.getOrNull()
                }
            }.map { runCatching { it.await() }.getOrNull() }
        }
        raws.forEach { raw ->
            val result = parseSearchResult(raw)
            if (result.list.isNotEmpty()) return result
        }
        return LxSearchResult(list = emptyList(), isEnd = true, total = 0)
    }

    suspend fun getPlayUrl(source: String, songInfo: Map<String, Any?>, quality: String = "128k"): String? {
        val key = buildPlayUrlKey(source, songInfo, quality)
        // ⚡ 进行中请求去重：预解析 / 播放 / 音质探测同时请求同一首歌同一档位时只真正调用一次
        playUrlInFlight[key]?.let { existing ->
            return try {
                existing.await()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                null
            }
        }
        val deferred = scope.async { getPlayUrlInternal(source, songInfo, quality) }
        val prev = playUrlInFlight.putIfAbsent(key, deferred)
        if (prev != null) {
            deferred.cancel()
            return try {
                prev.await()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                null
            }
        }
        deferred.invokeOnCompletion { playUrlInFlight.remove(key, deferred) }
        return try {
            deferred.await()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.w(TAG, "getPlayUrl $source/$quality failed: ${t.message}")
            null
        }
    }

    private fun buildPlayUrlKey(source: String, songInfo: Map<String, Any?>, quality: String): String {
        val id = (songInfo["id"] ?: songInfo["songmid"] ?: songInfo["hash"] ?: songInfo["name"]).toString()
        return "$source|$quality|$id"
    }

    private suspend fun getPlayUrlInternal(source: String, songInfo: Map<String, Any?>, quality: String): String? {
        // 引擎未就绪时等待就绪（不抛异常），保证"第一下播放"也走落雪
        if (!awaitReady()) {
            Log.w(TAG, "getPlayUrl: engine not ready after await, return null")
            return null
        }
        val info = mapOf("musicInfo" to songInfo, "type" to quality)
        // ⚡ 音源临时开关：被禁用的音源直接返回 null（不取播放链接）
        if (!isSourceEnabled(source)) {
            Log.d(TAG, "getPlayUrl $source skipped (disabled by user)")
            return null
        }
        val allTargets = targetsFor(source)
        if (allTargets.isEmpty()) return null
        // 只调用声明支持该音质的脚本（对齐落雪 getPlayQuality 的 _qualitys 过滤）；
        // 若没有任何脚本声明 qualitys 则退回全部尝试，保持兼容。
        val qualityTargets = allTargets.filter { fileName ->
            val qs = instances[fileName]?.sources?.get(source)?.qualitys.orEmpty()
            qs.isEmpty() || quality in qs
        }
        val targets = qualityTargets.ifEmpty { allTargets }
        val songId = (songInfo["id"] ?: songInfo["songmid"] ?: songInfo["hash"] ?: songInfo["name"]).toString()
        val songKey = songId
        val startTime = System.currentTimeMillis()
        // ⚡ 同源多脚本并行竞赛：每个脚本 8s 超时、整次取链 10s 总预算；先成功先返回。
        val winner: Pair<EngineInstance, String>? = coroutineScope {
            val jobs = targets.mapNotNull { fileName ->
                val inst = instances[fileName] ?: return@mapNotNull null
                async {
                    val raw = try {
                        callJs(inst, "musicUrl", source, info, timeoutMs = MUSIC_URL_CALL_TIMEOUT_MS)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.w(TAG, "callJs musicUrl/$source failed: ${t.message}")
                        null
                    }
                    // ⚡ 被其它脚本抢先/外部取消时不计失败：
                    //    此前 runCatching 吞掉 CancellationException 后仍调用 markFailure，
                    //    每次成功取链都会把同源其余脚本误记一次失败 → 连续解析必然触发熔断风暴。
                    if (!coroutineContext.isActive) return@async null
                    val url = processUrlResult(raw)
                    if (url != null) {
                        markSuccess(inst, songKey)
                        inst to url
                    } else {
                        markFailure(inst, songKey)
                        null
                    }
                }
            }
            if (jobs.isEmpty()) return@coroutineScope null
            val first = CompletableDeferred<Pair<EngineInstance, String>?>()
            val allFailed = CompletableDeferred<Unit>()
            val remaining = java.util.concurrent.atomic.AtomicInteger(jobs.size)
            jobs.forEach { job ->
                launch {
                    val r = try {
                        job.await()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        null
                    }
                    if (r != null) first.complete(r)
                    if (remaining.decrementAndGet() <= 0 && !first.isCompleted) allFailed.complete(Unit)
                }
            }
            // 任一脚本成功立即返回；全部脚本都失败时立即返回 null（不再白等满 10s 总预算）
            val result = withTimeoutOrNull(PLAY_URL_TOTAL_TIMEOUT_MS) {
                kotlinx.coroutines.selects.select<Pair<EngineInstance, String>?> {
                    first.onAwait { it }
                    allFailed.onAwait { null }
                }
            }
            jobs.forEach { it.cancel() }
            result
        }
        if (winner != null) {
            Log.d(
                TAG,
                "getPlayUrl $source/$quality via ${winner.first.fileName} -> ${winner.second.take(120)} " +
                    "(${System.currentTimeMillis() - startTime}ms)"
            )
            return winner.second
        }
        Log.w(TAG, "getPlayUrl $source/$quality all scripts failed (songId=$songId, targets=${targets.joinToString(",")}, ${System.currentTimeMillis() - startTime}ms)")
        return null
    }

    // ── 脚本健康度（熔断）────────────────────────────────────────────────

    private fun isCoolingDown(inst: EngineInstance): Boolean =
        inst.cooldownUntilMs > System.currentTimeMillis()

    private fun pruneFailedSongs(inst: EngineInstance, now: Long = System.currentTimeMillis()) {
        val it = inst.failedSongs.entries.iterator()
        while (it.hasNext()) {
            if (now - it.next().value > FAILURE_WINDOW_MS) it.remove()
        }
    }

    private fun markSuccess(inst: EngineInstance, songKey: String = "") {
        inst.consecutiveFailures.set(0)
        inst.cooldownUntilMs = 0L
        inst.lastSuccessAtMs = System.currentTimeMillis()
        if (songKey.isNotEmpty()) inst.failedSongs.remove(songKey)
        if (inst.failedSongs.size > 50) pruneFailedSongs(inst)
    }

    private fun markFailure(inst: EngineInstance, songKey: String = "") {
        val now = System.currentTimeMillis()
        val cooldownUntil = inst.cooldownUntilMs
        if (cooldownUntil > now) return // 冷却期内不重复累加
        if (cooldownUntil > 0L) {
            // 冷却已到期后的半开探测失败：短冷却后再允许下一次探测
            inst.cooldownUntilMs = now + PROBE_COOLDOWN_MS
            Log.w(TAG, "${inst.fileName} probe failed, re-cooling ${PROBE_COOLDOWN_MS}ms")
            return
        }
        pruneFailedSongs(inst, now)
        if (songKey.isNotEmpty()) {
            // 同一首歌的多档音质重试只计一次失败，避免单曲解析把脚本打入冷却
            val firstFailureForSong = inst.failedSongs.put(songKey, now) == null
            if (!firstFailureForSong) return
        }
        val n = inst.consecutiveFailures.incrementAndGet()
        val failedSongCount = inst.failedSongs.size
        if (failedSongCount >= FAILURE_SONG_THRESHOLD) {
            inst.cooldownUntilMs = now + COOLDOWN_MS
            inst.failedSongs.clear()
            Log.w(TAG, "${inst.fileName} cooling down ${COOLDOWN_MS}ms after $failedSongCount songs failed (total=$n)")
        }
    }

    /**
     * 调用 JS 音源的 lyric 动作（lx userApi 的 `action: 'lyric'`）。
     *
     * 大多数落雪音源脚本只实现 `musicUrl`，所以这里始终按“尽力而为”处理：
     * 脚本未声明 lyric / 返回失败时返回 null，由内置源/LRCLIB 继续兜底。
     */
    suspend fun getLyric(
        source: String,
        songInfo: Map<String, Any?>,
        quality: String = "128k",
    ): LxLyricInfo? {
        if (!awaitReady() || !isSourceEnabled(source)) return null
        val info = mapOf("musicInfo" to songInfo, "type" to quality)
        val targets = targetsFor(source)
        if (targets.isEmpty()) return null
        for (fileName in targets) {
            val inst = instances[fileName] ?: continue
            val raw = runCatching {
                callJs(inst, "lyric", source, info, timeoutMs = LYRIC_CALL_TIMEOUT_MS)
            }.getOrNull() ?: continue
            val lyric = processLyricResult(raw)
            if (lyric != null && lyric.isUsable()) return lyric
        }
        return null
    }

    /**
     * 调用 JS 音源的 pic 动作（lx userApi 的 `action: 'pic'`）。
     * 返回的 URL 只接受 http/https，避免把脚本里的相对路径直接交给图片加载器。
     */
    suspend fun getPic(
        source: String,
        songInfo: Map<String, Any?>,
        quality: String = "128k",
    ): String? {
        if (!awaitReady() || !isSourceEnabled(source)) return null
        val info = mapOf("musicInfo" to songInfo, "type" to quality)
        val targets = targetsFor(source)
        if (targets.isEmpty()) return null
        for (fileName in targets) {
            val inst = instances[fileName] ?: continue
            val raw = runCatching {
                callJs(inst, "pic", source, info, timeoutMs = LYRIC_CALL_TIMEOUT_MS)
            }.getOrNull() ?: continue
            val pic = processUrlResult(raw)
            if (!pic.isNullOrBlank()) return pic
        }
        return null
    }

    private fun processLyricResult(raw: Any?): LxLyricInfo? {
        if (raw == null) return null
        val obj: JSONObject = when (raw) {
            is JSONObject -> raw
            is String -> {
                val s = raw.trim()
                when {
                    s.startsWith("{") -> runCatching { JSONObject(s) }.getOrNull() ?: return null
                    s.startsWith("\"") && s.endsWith("\"") && s.length >= 2 ->
                        return LxLyricInfo(lyric = s.substring(1, s.length - 1))
                    s.isNotBlank() -> return LxLyricInfo(lyric = s)
                    else -> return null
                }
            }
            else -> return null
        }
        val lyric = obj.optString("lyric").takeIf { it.isNotBlank() } ?: return null
        return LxLyricInfo(
            lyric = lyric,
            tlyric = obj.optString("tlyric").takeIf { it.isNotBlank() },
            rlyric = obj.optString("rlyric").takeIf { it.isNotBlank() },
            lxlyric = obj.optString("lxlyric").takeIf { it.isNotBlank() },
        )
    }

    // ── 引擎调用（非阻塞：evaluate 触发后挂起等待，JS 线程空闲可处理其它请求） ──

    private suspend fun callJs(
        inst: EngineInstance,
        action: String,
        source: String,
        info: Map<String, Any?>,
        timeoutMs: Long
    ): Any? {
        val callId = "c${System.nanoTime()}_${callCounter.incrementAndGet()}"
        val deferred = CompletableDeferred<String>()
        inst.pendingCalls[callId] = deferred
        try {
            val infoJson = JSONObject(info).toString()
            // QuickJS 上下文必须在固定的工作线程上操作（不同脚本分布在不同线程并行执行）
            withContext(inst.dispatcher) {
                withCtx(inst.ctx) {
                    val global = inst.ctx.globalObject
                    global.setProperty("__px_arg_action", action)
                    global.setProperty("__px_arg_source", source)
                    global.setProperty("__px_arg_info", infoJson)
                    inst.ctx.evaluate(
                        "__pixelplay_call_js(${jsStr(callId)}, __px_arg_action, __px_arg_source, JSON.parse(__px_arg_info));",
                        "call"
                    )
                }
            }
            val raw = try {
                withTimeout(timeoutMs) { deferred.await() }
            } catch (e: TimeoutCancellationException) {
                lastCallTimeoutAtMs = System.currentTimeMillis()
                Log.w(TAG, "callJs $action/$source timeout after ${timeoutMs}ms")
                null
            }
            if (raw == null) return null
            val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return raw
            if (obj.has("error")) {
                Log.e(TAG, "callJs $action/$source JS error: ${obj.optString("error")}")
                return null
            }
            return obj.opt("value")
        } finally {
            inst.pendingCalls.remove(callId)
        }
    }

    private fun processUrlResult(raw: Any?): String? {
        if (raw == null) return null
        val url = when (raw) {
            is JSONObject -> raw.optString("url").takeIf { it.isNotBlank() }
                ?: raw.optString("data").takeIf { it.isNotBlank() }
                ?: raw.optString("src").takeIf { it.isNotBlank() }
            is JSONArray -> (0 until raw.length()).asSequence()
                .map { raw.optString(it) }
                .firstOrNull { it.isNotBlank() }
            is String -> {
                val s = raw.trim()
                when {
                    s.startsWith('"') && s.endsWith('"') && s.length >= 2 -> s.substring(1, s.length - 1)
                    s.startsWith("{") -> runCatching { JSONObject(s) }
                        .map { it.optString("url").takeIf { u -> u.isNotBlank() } }
                        .getOrNull() ?: s
                    s.startsWith("[") -> runCatching { JSONArray(s) }
                        .map { arr -> (0 until arr.length()).asSequence().map { arr.optString(it) }.firstOrNull { it.isNotBlank() } }
                        .getOrNull() ?: s
                    else -> s
                }
            }
            else -> raw.toString()
        } ?: return null

        // ⚡ URL 合法性校验：只接受 http/https 直链。
        //    脏数据（相对路径 / data: / 空白）直接丢弃，绝不交给播放器，
        //    否则 ExoPlayer 拿到无效地址会立刻报错 → "播放失败/不支持播放"。
        val trimmed = url.trim()
        val lower = trimmed.lowercase()
        if (lower.startsWith("http://") || lower.startsWith("https://")) {
            return trimmed
        }
        Log.w(TAG, "getPlayUrl: rejecting non-http URL: ${trimmed.take(80)}")
        return null
    }

    // ── 原生注入与 shim ───────────────────────────────────────────────────

    /** 在指定上下文上求值，并确保该上下文是"当前上下文"（原生回调据此定位实例） */
    private fun evalCtx(c: QuickJSContext, script: String, name: String): Any? {
        return withCtx(c) {
            c.evaluate(script, name)
        }
    }

    private fun <T> withCtx(c: QuickJSContext, block: () -> T): T {
        val prev = currentCtx.get()
        currentCtx.set(c)
        try {
            return block()
        } finally {
            currentCtx.set(prev)
        }
    }

    private fun instanceOf(c: QuickJSContext?): EngineInstance? {
        if (c == null) return null
        return instances.values.firstOrNull { it.ctx === c }
    }

    private fun injectLxShim(c: QuickJSContext) {
        val global = c.globalObject

        // 脚本 -> 原生 通用调用（request / cancelRequest）
        global.setProperty("__pixelplay_native_call__", JSCallFunction { args ->
            val action = args.getOrNull(0) as? String ?: return@JSCallFunction null
            val dataJson = args.getOrNull(1) as? String
            val c2 = currentCtx.get()
            when (action) {
                "request" -> if (c2 != null) handleScriptRequest(c2, dataJson)
                "cancelRequest" -> {
                    val key = dataJson ?: return@JSCallFunction null
                    instanceOf(c2)?.scriptRequests?.remove(key)?.cancel()
                }
                // ⚡ 对齐 lx 协议：脚本可通过 lx.send('updateAlert', { log, updateUrl }) 提示更新
                "updateAlert" -> {
                    val inst = instanceOf(c2)
                    if (inst != null && !dataJson.isNullOrBlank()) {
                        runCatching {
                            val obj = JSONObject(dataJson)
                            val alert = LxUpdateAlert(
                                fileName = inst.fileName,
                                scriptName = inst.scriptInfo.name.ifBlank { inst.fileName },
                                log = obj.optString("log"),
                                updateUrl = obj.optString("updateUrl"),
                            )
                            if (_updateAlerts.value.none { it.fileName == alert.fileName }) {
                                Log.i(TAG, "updateAlert from ${inst.fileName}: ${alert.log}")
                                _updateAlerts.value = _updateAlerts.value + alert
                            }
                        }
                    }
                }
            }
            null
        })

        // 原生定时器：setTimeout / clearTimeout
        global.setProperty("__pixelplay_set_timeout", JSCallFunction { args ->
            val id = (args.getOrNull(0) as? Number)?.toLong() ?: return@JSCallFunction null
            val ms = (args.getOrNull(1) as? Number)?.toLong() ?: 0L
            val owner = currentCtx.get()
            val future = timerExecutor.schedule({
                if (owner == null || owner !in liveCtxs) return@schedule
                // 定时器回调必须回到该上下文固定的执行线程
                val dispatcher = instanceOf(owner)?.dispatcher ?: return@schedule
                scope.launch(dispatcher) {
                    if (owner !in liveCtxs) return@launch
                    runCatching { evalCtx(owner, "__pixelplay_fire_timeout($id)", "timeout") }
                }
            }, ms.coerceAtLeast(0L), TimeUnit.MILLISECONDS)
            instanceOf(owner)?.timeoutIds?.put(id, future)
            null
        })
        global.setProperty("__pixelplay_clear_timeout", JSCallFunction { args ->
            val id = (args.getOrNull(0) as? Number)?.toLong() ?: return@JSCallFunction null
            instanceOf(currentCtx.get())?.timeoutIds?.remove(id)?.cancel(false)
            null
        })
        global.setProperty("__pixelplay_cancel_request", JSCallFunction { args ->
            val key = args.getOrNull(0) as? String ?: return@JSCallFunction null
            instanceOf(currentCtx.get())?.scriptRequests?.remove(key)?.cancel()
            null
        })

        // 加密工具：Base64 / MD5 / AES / RSA
        global.setProperty("__pixelplay_str2b64", JSCallFunction { args ->
            try {
                val s = args.getOrNull(0) as? String ?: ""
                Base64.encodeToString(s.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
            } catch (t: Throwable) { "" }
        })
        global.setProperty("__pixelplay_b642buf", JSCallFunction { args ->
            try {
                val b64 = args.getOrNull(0) as? String ?: ""
                val bytes = Base64.decode(b64, Base64.NO_WRAP)
                val arr = JSONArray()
                for (b in bytes) arr.put(b.toInt())
                arr.toString()
            } catch (t: Throwable) { "[]" }
        })
        global.setProperty("__pixelplay_md5", JSCallFunction { args ->
            try {
                // 对齐参考项目：先 URL 解码（encodeURIComponent 的逆操作），再取 MD5
                val encoded = args.getOrNull(0) as? String ?: ""
                val decoded = java.net.URLDecoder.decode(encoded, "UTF-8")
                val digest = MessageDigest.getInstance("MD5").digest(decoded.toByteArray(Charsets.UTF_8))
                digest.joinToString("") { String.format("%02x", it) }
            } catch (t: Throwable) { "" }
        })
        global.setProperty("__pixelplay_aes_encrypt", JSCallFunction { args ->
            try {
                val data = Base64.decode(args.getOrNull(0) as? String ?: "", Base64.NO_WRAP)
                val key = Base64.decode(args.getOrNull(1) as? String ?: "", Base64.NO_WRAP)
                val ivStr = args.getOrNull(2) as? String ?: ""
                val mode = args.getOrNull(3) as? String ?: ""
                val cipher = if (mode == "CBC_128_PKCS7Padding") {
                    Cipher.getInstance("AES/CBC/PKCS7Padding")
                } else {
                    Cipher.getInstance("AES") // ECB 模式（对齐参考项目 AES_MODE.ECB_128_NoPadding = "AES"）
                }
                if (mode == "CBC_128_PKCS7Padding") {
                    val ivRaw = Base64.decode(ivStr, Base64.NO_WRAP)
                    val iv = ByteArray(16)
                    System.arraycopy(ivRaw, 0, iv, 0, minOf(ivRaw.size, 16))
                    cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
                } else {
                    cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"))
                }
                Base64.encodeToString(cipher.doFinal(data), Base64.NO_WRAP)
            } catch (t: Throwable) {
                Log.w(TAG, "aes_encrypt failed: ${t.message}")
                ""
            }
        })
        global.setProperty("__pixelplay_rsa_encrypt", JSCallFunction { args ->
            try {
                val data = Base64.decode(args.getOrNull(0) as? String ?: "", Base64.NO_WRAP)
                val key = (args.getOrNull(1) as? String ?: "").trim()
                val padding = args.getOrNull(2) as? String ?: ""
                val mode = if (padding == "OAEPWithSHA1AndMGF1Padding") {
                    "RSA/ECB/OAEPWithSHA1AndMGF1Padding"
                } else {
                    "RSA/ECB/NoPadding"
                }
                val keySpec = X509EncodedKeySpec(Base64.decode(key, Base64.DEFAULT))
                val publicKey = KeyFactory.getInstance("RSA").generatePublic(keySpec)
                val cipher = Cipher.getInstance(mode)
                cipher.init(Cipher.ENCRYPT_MODE, publicKey)
                Base64.encodeToString(cipher.doFinal(data), Base64.NO_WRAP)
            } catch (t: Throwable) {
                Log.w(TAG, "rsa_encrypt failed: ${t.message}")
                ""
            }
        })

        // JS 侧异步结果回传（__pixelplay_pending_response -> 这里完成 deferred）
        global.setProperty("__pixelplay_native_pending_response", JSCallFunction { args ->
            val callId = args.getOrNull(0) as? String
            val json = args.getOrNull(1) as? String
            if (callId != null) {
                instanceOf(currentCtx.get())?.pendingCalls?.remove(callId)?.complete(json ?: "null")
            }
            null
        })

        // 日志
        global.setProperty("__pixelplay_console_log", JSCallFunction { args ->
            try { Log.d("LxJs", args.joinToString(" ")) } catch (_: Throwable) {}
            null
        })
        global.setProperty("__pixelplay_console_err", JSCallFunction { args ->
            try { Log.e("LxJs", args.joinToString(" ")) } catch (_: Throwable) {}
            null
        })

        try { evalCtx(c, shim, "pixelplay-shim.js") } catch (t: Throwable) { Log.e(TAG, "shim eval", t) }
    }

    // ── 脚本 HTTP 请求处理（原生侧异步执行，完成后回传 JS） ────────────────

    private fun handleScriptRequest(c: QuickJSContext, dataJson: String?) {
        if (dataJson == null) return
        val data = runCatching { JSONObject(dataJson) }.getOrNull() ?: return
        val requestKey = data.optString("requestKey")
        if (requestKey.isBlank()) return
        val url = data.optString("url")
        val options = data.optJSONObject("options")
        val method = options?.optString("method") ?: "GET"
        val timeout = options?.optLong("timeout") ?: 0L
        val binary = options?.optBoolean("binary") ?: false

        val job = scope.launch(Dispatchers.IO) {
            try {
                val (headers, body, form) = buildScriptOptions(options)
                val resp = LxHttpFetcher.request(
                    url = url,
                    method = method,
                    headers = headers,
                    body = body,
                    form = form,
                    timeoutMs = if (timeout > 0) timeout else 15000L
                )
                recordHttpResult(resp)
                deliverScriptResponse(c, requestKey, resp, binary)
            } catch (t: Throwable) {
                deliverScriptError(c, requestKey, t.message ?: t.javaClass.simpleName)
            }
        }
        instanceOf(c)?.scriptRequests?.put(requestKey, job)
    }

    /** 对齐参考项目 request.js 的 handleRequestData：form/JSON body/Content-Type 处理 */
    private fun buildScriptOptions(options: JSONObject?): Triple<Map<String, String>, Any?, Map<String, String>?> {
        val headers = LinkedHashMap<String, String>()
        options?.optJSONObject("headers")?.let { h ->
            val it = h.keys()
            while (it.hasNext()) {
                val k = it.next()
                headers[k] = h.optString(k)
            }
        }
        var body: Any? = options?.opt("body")
        var form: Map<String, String>? = null
        val method = options?.optString("method", "get")?.lowercase() ?: "get"
        val hasContentType = headers.keys.any { it.equals("Content-Type", ignoreCase = true) }

        if (method == "post" && !hasContentType) {
            val formObj = options?.optJSONObject("form")
            val formDataObj = options?.optJSONObject("formData")
            when {
                formObj != null -> {
                    headers["Content-Type"] = "application/x-www-form-urlencoded"
                    val m = LinkedHashMap<String, String>()
                    val it = formObj.keys()
                    while (it.hasNext()) { val k = it.next(); m[k] = formObj.optString(k) }
                    form = m
                    body = null
                }
                formDataObj != null -> {
                    headers["Content-Type"] = "multipart/form-data"
                    body = formDataObj.toString()
                }
                else -> {
                    headers["Content-Type"] = "application/json"
                }
            }
        }
        body = when {
            body == null -> null
            body is String -> body
            body is JSONObject -> body.toString()
            body is JSONArray -> body.toString()
            else -> body.toString()
        }
        return Triple(headers, body, form)
    }

    private fun deliverScriptResponse(c: QuickJSContext, requestKey: String, resp: LxHttpResponse, binary: Boolean) {
        val payload = JSONObject()
        payload.put("requestKey", requestKey)
        payload.put("error", JSONObject.NULL)
        val r = JSONObject()
        r.put("statusCode", resp.statusCode)
        r.put("statusMessage", resp.statusMessage)
        r.put("headers", JSONObject(resp.headers))
        r.put("url", resp.url)
        r.put("ok", resp.ok)
        // 对齐参考项目 fetchData：非 binary 时尝试把 body 解析为 JSON
        val parsedBody = if (!binary) tryParseJsonBody(resp.body) else resp.body
        r.put("body", parsedBody ?: JSONObject.NULL)
        payload.put("response", r)
        deliverToJs(c, "__pixelplay_http_response(${jsStr(payload.toString())});")
    }

    private fun deliverScriptError(c: QuickJSContext, requestKey: String, message: String) {
        val payload = JSONObject()
        payload.put("requestKey", requestKey)
        payload.put("error", message)
        payload.put("response", JSONObject.NULL)
        deliverToJs(c, "__pixelplay_http_response(${jsStr(payload.toString())});")
    }

    /** 模拟 JSON.parse：成功返回解析后的值，失败保留原始字符串 */
    private fun tryParseJsonBody(body: String): Any? {
        if (body.isBlank()) return null
        return try {
            JSONTokener(body).nextValue()
        } catch (t: Throwable) {
            body
        }
    }

    private fun deliverToJs(c: QuickJSContext, jsCode: String) {
        val dispatcher = instanceOf(c)?.dispatcher ?: return
        scope.launch(dispatcher) {
            if (c !in liveCtxs) return@launch
            runCatching { evalCtx(c, jsCode, "native_event") }
                .onFailure { Log.w(TAG, "deliverToJs failed: ${it.message}") }
        }
    }

    // ── 音源信息解析 ──────────────────────────────────────────────────────

    private fun readSourcesFromJs(c: QuickJSContext): Map<String, LxSourceInfo> {
        return runCatching {
            val rawJson = evalCtx(c, "__pixelplay_get_inited_js()", "get_inited")?.toString()
            Log.d(TAG, "raw inited json len=${rawJson?.length}, preview=${rawJson?.take(200)}")
            if (rawJson.isNullOrBlank()) return@runCatching emptyMap()
            val obj = JSONObject(rawJson)
            val sourcesObj = obj.optJSONObject("sources") ?: return@runCatching emptyMap()
            val keys = sourcesObj.keys()
            val result = linkedMapOf<String, LxSourceInfo>()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = sourcesObj.optJSONObject(k) ?: continue
                result[k] = parseSourceInfo(v)
            }
            Log.d(TAG, "parsed sources: ${result.keys}")
            result
        }.getOrDefault(emptyMap())
    }

    private fun parseSourceInfo(obj: JSONObject): LxSourceInfo {
        val name = obj.optString("name")
        val type = obj.optString("type")
        val actionsArr = obj.optJSONArray("actions")
        val qualitysArr = obj.optJSONArray("qualitys")
        return LxSourceInfo(
            name = name,
            type = type,
            actions = actionsArr?.let { arr -> (0 until arr.length()).map { arr.optString(it) } } ?: emptyList(),
            qualitys = qualitysArr?.let { arr -> (0 until arr.length()).map { arr.optString(it) } } ?: emptyList()
        )
    }

    // ── 搜索结果解析 ──────────────────────────────────────────────────────

    private fun parseSearchResult(raw: Any?): LxSearchResult {
        val obj = when (raw) {
            null -> return LxSearchResult(list = emptyList(), isEnd = true, total = 0)
            is JSONObject -> raw
            is String -> {
                val s = raw.trim()
                if (s.startsWith("{")) runCatching { JSONObject(s) }.getOrNull() else null
            }
            else -> null
        } ?: return LxSearchResult(list = emptyList(), isEnd = true, total = 0)

        val listArr = obj.optJSONArray("list")
        val total = obj.optInt("total", 0)
        val isEnd = obj.optBoolean("isEnd", listArr == null || listArr.length() < 30)
        val list = ArrayList<LxSongInfo>(listArr?.length() ?: 0)
        if (listArr != null) {
            for (i in 0 until listArr.length()) {
                val it = listArr.opt(i)
                list += parseSongInfoFromAny(it)
            }
        }
        return LxSearchResult(list = list, isEnd = isEnd, total = total)
    }

    private fun parseSongInfoFromAny(v: Any?): LxSongInfo {
        val obj = when (v) {
            null -> return LxSongInfo()
            is JSONObject -> v
            is String -> runCatching { JSONObject(v) }.getOrNull() ?: return LxSongInfo()
            else -> return LxSongInfo()
        }
        return LxSongInfo(
            id = obj.optString("id").ifBlank { obj.optString("vid") }.ifBlank { obj.optString("songmid") },
            songmid = obj.optString("songmid"),
            hash = obj.optString("hash"),
            name = obj.optString("name"),
            singer = runCatching {
                val s = obj.opt("singer")
                when (s) {
                    is String -> s
                    is JSONObject -> {
                        val names = s.optJSONArray("name")
                        if (names != null) (0 until names.length()).joinToString("、") { names.optString(it) } else s.optString("name")
                    }
                    else -> {
                        val artists = obj.optJSONArray("artists")
                        if (artists != null) {
                            (0 until artists.length()).joinToString("、") { i ->
                                val a = artists.optJSONObject(i)
                                a?.optString("name").orEmpty()
                            }
                        } else ""
                    }
                }
            }.getOrDefault(""),
            albumName = runCatching {
                val a = obj.opt("album")
                when (a) {
                    is String -> a
                    is JSONObject -> a.optString("name")
                    else -> obj.optString("albumName")
                }
            }.getOrDefault(""),
            duration = runCatching { obj.optLong("duration") }.getOrDefault(0L),
            pic = runCatching {
                obj.optString("pic").ifBlank {
                    val al = obj.optJSONObject("al")
                    al?.optString("picUrl").orEmpty()
                }
            }.getOrDefault("")
        )
    }

    private fun extractVersion(js: String): String {
        val m = Regex("version\\s*[:=]\\s*['\"]?([0-9a-zA-Z._\\-]+)").find(js)
            ?: Regex("@version\\s+([\\d.]+)").find(js)
        return m?.groupValues?.getOrNull(1) ?: "custom"
    }

    /** 解析 JS 头部 /*! ... */ 简介块：@name / @description / @version / @author / @homepage / @lastUpdate / @md5 */
    private fun parseScriptInfo(js: String, fileName: String): LxScriptInfo {
        val block = Regex("/\\*!([\\s\\S]*?)\\*/").find(js)?.groupValues?.getOrNull(1)
            ?: Regex("/\\*([\\s\\S]*?)\\*/").find(js)?.groupValues?.getOrNull(1)
            ?: ""
        val fields = linkedMapOf<String, String>()
        Regex("@([\\w\\-]+)\\s+([^@\\r\\n*]+)").findAll(block).forEach { m ->
            val k = m.groupValues[1]
            val v = m.groupValues[2].trim()
            if (v.isNotEmpty()) fields[k] = v
        }
        fun field(key: String): String = fields[key].orEmpty()
        val name = field("name").ifBlank {
            Regex("""name\s*[:=]\s*['"]([^'"]+)['"]""").find(js)?.groupValues?.getOrNull(1).orEmpty()
        }
        return LxScriptInfo(
            fileName = fileName,
            name = name,
            description = field("description"),
            version = field("version"),
            author = field("author"),
            homepage = field("homepage"),
            lastUpdate = field("lastUpdate"),
            md5 = field("md5")
        )
    }

    private fun jsStr(s: String): String = JSONObject.quote(s)


    // ── shim：对齐 lx-music-mobile 的 user-api-preload.js ─────────────────

    private val shim: String = """
    (function () {
        var _initedJson = null;
        var _initedDone = false;
        var _updateAlertSent = false;

        // ── console ──
        function _pxStr(a) {
            if (a === null) return 'null';
            if (a === undefined) return 'undefined';
            if (typeof a === 'object') {
                try { return JSON.stringify(a); } catch (e) { return String(a); }
            }
            return String(a);
        }
        function _pxLog() {
            try { __pixelplay_console_log(Array.prototype.slice.call(arguments).map(_pxStr).join(' ')); } catch (e) {}
        }
        function _pxErr() {
            try { __pixelplay_console_err(Array.prototype.slice.call(arguments).map(_pxStr).join(' ')); } catch (e) {}
        }
        try {
            if (!globalThis.console) globalThis.console = {};
            console.log = _pxLog;
            console.error = _pxErr;
            console.warn = _pxLog;
            console.info = _pxLog;
            console.debug = _pxLog;
        } catch (e) {}

        // ── Promise.allSettled polyfill（部分 QuickJS 版本缺失） ──
        if (typeof Promise.allSettled !== 'function') {
            Promise.allSettled = function (iterable) {
                var promises = Array.prototype.slice.call(iterable);
                return new Promise(function (resolve) {
                    if (promises.length === 0) { resolve([]); return; }
                    var results = new Array(promises.length);
                    var remaining = promises.length;
                    for (var i = 0; i < promises.length; i++) {
                        (function (idx, p) {
                            var wrapped = (p && typeof p.then === 'function') ? p : Promise.resolve(p);
                            wrapped.then(function (value) {
                                results[idx] = { status: 'fulfilled', value: value };
                                if (--remaining === 0) resolve(results);
                            }, function (reason) {
                                results[idx] = { status: 'rejected', reason: reason };
                                if (--remaining === 0) resolve(results);
                            });
                        })(i, promises[i]);
                    }
                });
            };
        }

        // ── setTimeout / clearTimeout（原生定时器） ──
        var _timeoutCallbacks = new Map();
        var _timeoutId = 0;
        function _setTimeout(callback, timeout) {
            if (typeof callback !== 'function') throw new Error('callback required a function');
            var ms = Number(timeout) || 0;
            if (ms < 0) ms = 0;
            var id = _timeoutId++;
            _timeoutCallbacks.set(id, { callback: callback, params: Array.prototype.slice.call(arguments, 2) });
            __pixelplay_set_timeout(id, Math.floor(ms));
            return id;
        }
        function _clearTimeout(id) {
            _timeoutCallbacks.delete(id);
            try { __pixelplay_clear_timeout(id); } catch (e) {}
        }
        globalThis.setTimeout = _setTimeout;
        globalThis.clearTimeout = _clearTimeout;
        globalThis.__pixelplay_fire_timeout = function (id) {
            var target = _timeoutCallbacks.get(id);
            if (!target) return;
            _timeoutCallbacks.delete(id);
            target.callback.apply(null, target.params);
        };

        // ── 请求队列（脚本 -> 原生 异步 HTTP） ──
        var _requestQueue = new Map();
        function _sendNativeRequest(url, options, callback) {
            var requestKey = 'r' + Date.now() + '_' + Math.random().toString().substring(2);
            var requestInfo = {
                aborted: false,
                abort: function () {
                    try { __pixelplay_cancel_request(requestKey); } catch (e) {}
                }
            };
            _requestQueue.set(requestKey, { callback: callback, requestInfo: requestInfo });
            try {
                __pixelplay_native_call__('request', JSON.stringify({ requestKey: requestKey, url: url, options: options || {} }));
            } catch (e) {
                _requestQueue.delete(requestKey);
                callback(new Error('native request failed: ' + (e && e.message ? e.message : e)), null);
            }
            return requestInfo;
        }
        globalThis.__pixelplay_http_response = function (jsonStr) {
            var data;
            try { data = JSON.parse(jsonStr); } catch (e) { return; }
            var target = _requestQueue.get(data.requestKey);
            if (!target) return;
            _requestQueue.delete(data.requestKey);
            target.requestInfo.aborted = true;
            if (data.error == null && data.response != null) target.callback(null, data.response);
            else target.callback(new Error(data.error || 'request failed'), null);
        };

        // ── 字节 <-> 字符串 ──
        function bytesToString(bytes) {
            var result = '';
            var i = 0;
            while (i < bytes.length) {
                var byte = bytes[i];
                if (byte < 128) {
                    result += String.fromCharCode(byte);
                    i++;
                } else if (byte >= 192 && byte < 224) {
                    result += String.fromCharCode(((byte & 31) << 6) | (bytes[i + 1] & 63));
                    i += 2;
                } else {
                    result += String.fromCharCode(((byte & 15) << 12) | ((bytes[i + 1] & 63) << 6) | (bytes[i + 2] & 63));
                    i += 3;
                }
            }
            return result;
        }
        function stringToBytes(str) {
            var bytes = [];
            for (var i = 0; i < str.length; i++) {
                var charCode = str.charCodeAt(i);
                if (charCode < 128) {
                    bytes.push(charCode);
                } else if (charCode < 2048) {
                    bytes.push((charCode >> 6) | 192);
                    bytes.push((charCode & 63) | 128);
                } else {
                    bytes.push((charCode >> 12) | 224);
                    bytes.push(((charCode >> 6) & 63) | 128);
                    bytes.push((charCode & 63) | 128);
                }
            }
            return bytes;
        }
        function dataToB64(data) {
            if (typeof data === 'string') return __pixelplay_str2b64(data);
            if (Array.isArray(data) || ArrayBuffer.isView(data)) return utils.buffer.bufToString(data, 'base64');
            throw new Error('data type error: ' + typeof data);
        }

        // ── utils（crypto / buffer） ──
        var utils = {
            crypto: {
                aesEncrypt: function (buffer, mode, key, iv) {
                    switch (mode) {
                        case 'aes-128-cbc':
                            return utils.buffer.from(__pixelplay_aes_encrypt(dataToB64(buffer), dataToB64(key), dataToB64(iv), 'CBC_128_PKCS7Padding'), 'base64');
                        case 'aes-128-ecb':
                            return utils.buffer.from(__pixelplay_aes_encrypt(dataToB64(buffer), dataToB64(key), '', 'ECB_128_NoPadding'), 'base64');
                        default:
                            throw new Error('Binary encoding is not supported for input strings');
                    }
                },
                rsaEncrypt: function (buffer, key) {
                    if (typeof key !== 'string') throw new Error('Invalid RSA key');
                    key = key.replace('-----BEGIN PUBLIC KEY-----', '')
                        .replace('-----END PUBLIC KEY-----', '');
                    return utils.buffer.from(__pixelplay_rsa_encrypt(dataToB64(buffer), key, 'NoPadding'), 'base64');
                },
                randomBytes: function (size) {
                    var byteArray = new Uint8Array(size);
                    for (var i = 0; i < size; i++) byteArray[i] = Math.floor(Math.random() * 256);
                    return byteArray;
                },
                md5: function (str) {
                    if (typeof str !== 'string') throw new Error('param required a string');
                    return __pixelplay_md5(encodeURIComponent(str));
                }
            },
            buffer: {
                from: function (input, encoding) {
                    if (typeof input === 'string') {
                        switch (encoding) {
                            case 'binary':
                                throw new Error('Binary encoding is not supported for input strings');
                            case 'base64':
                                return new Uint8Array(JSON.parse(__pixelplay_b642buf(input)));
                            case 'hex':
                                return new Uint8Array(input.match(/.{1,2}/g).map(function (b) { return parseInt(b, 16); }));
                            default:
                                return new Uint8Array(stringToBytes(input));
                        }
                    } else if (Array.isArray(input)) {
                        return new Uint8Array(input);
                    } else {
                        throw new Error('Unsupported input type: ' + input + ' encoding: ' + encoding);
                    }
                },
                bufToString: function (buf, format) {
                    if (Array.isArray(buf) || ArrayBuffer.isView(buf)) {
                        switch (format) {
                            case 'binary':
                                return buf;
                            case 'hex':
                                return new Uint8Array(buf).reduce(function (str, byte) { return str + byte.toString(16).padStart(2, '0'); }, '');
                            case 'base64':
                                return __pixelplay_str2b64(bytesToString(Array.from(buf)));
                            case 'utf8':
                            case 'utf-8':
                            default:
                                return bytesToString(Array.from(buf));
                        }
                    } else {
                        throw new Error('Input is not a valid buffer: ' + buf + ' format: ' + format);
                    }
                }
            }
        };

        // ── lx 对象 ──
        var EVENT_NAMES = { request: 'request', inited: 'inited', updateAlert: 'updateAlert' };
        var _requestHandler = null;
        var lx = {
            EVENT_NAMES: EVENT_NAMES,
            request: function (url, options, callback) {
                var opts = options || {};
                var sendOpts = { method: opts.method || 'get', binary: opts.binary === true };
                if (typeof opts.timeout === 'number' && opts.timeout > 0) sendOpts.timeout = Math.min(opts.timeout, 60000);
                if (opts.headers && typeof opts.headers === 'object') sendOpts.headers = opts.headers;
                if (opts.body != null) sendOpts.body = opts.body;
                if (opts.form) sendOpts.form = opts.form;
                if (opts.formData != null) sendOpts.formData = opts.formData;
                var requestInfo = _sendNativeRequest(url, sendOpts, function (err, resp) {
                    if (err) callback(err, null, null);
                    else callback(err, resp, resp && resp.body != null ? resp.body : null);
                });
                return function () {
                    if (!requestInfo.aborted) requestInfo.abort();
                    requestInfo = null;
                };
            },
            send: function (eventName, data) {
                return new Promise(function (resolve, reject) {
                    if (eventName === EVENT_NAMES.inited) {
                        try { _initedJson = JSON.stringify(data || { sources: {} }); }
                        catch (e) { _initedJson = JSON.stringify({ error: String(e && e.message ? e.message : e) }); }
                        _initedDone = true;
                        resolve();
                    } else if (eventName === EVENT_NAMES.updateAlert) {
                        // 对齐 lx：每个脚本实例只允许提示一次，宿主弹窗引导更新
                        try {
                            if (!_updateAlertSent) {
                                _updateAlertSent = true;
                                __pixelplay_native_call__('updateAlert', JSON.stringify(data || {}));
                            }
                            resolve();
                        } catch (e) {
                            reject(e);
                        }
                    } else {
                        reject(new Error('The event is not supported: ' + eventName));
                    }
                });
            },
            on: function (eventName, handler) {
                if (eventName === EVENT_NAMES.request) {
                    _requestHandler = handler;
                    return Promise.resolve();
                }
                return Promise.reject(new Error('The event is not supported: ' + eventName));
            },
            utils: utils,
            currentScriptInfo: {
                name: '',
                description: '',
                version: '',
                author: '',
                homepage: '',
                rawScript: ''
            },
            version: '2.0.0',
            env: 'mobile'
        };
        globalThis.lx = lx;

        // ── 引擎调用入口（Kotlin 侧触发，callId 唯一标识一次调用） ──
        globalThis.__pixelplay_call_js = function (callId, action, source, info) {
            var h = _requestHandler;
            if (!h) {
                globalThis.__pixelplay_native_pending_response(callId, JSON.stringify({ error: 'no request handler registered' }));
                return;
            }
            try {
                var reqData = { action: action, source: source, info: info };
                var res = h(reqData);
                if (res && typeof res.then === 'function') {
                    res.then(function (v) {
                        var json;
                        try { json = JSON.stringify({ value: v }); }
                        catch (e) { json = JSON.stringify({ error: String(e && e.message ? e.message : e) }); }
                        globalThis.__pixelplay_native_pending_response(callId, json);
                    }, function (e) {
                        globalThis.__pixelplay_native_pending_response(callId, JSON.stringify({ error: e ? (e.message || String(e)) : 'rejected' }));
                    });
                    return;
                }
                globalThis.__pixelplay_native_pending_response(callId, JSON.stringify({ value: res }));
            } catch (e) {
                globalThis.__pixelplay_native_pending_response(callId, JSON.stringify({ error: e ? (e.message || String(e)) : 'thrown' }));
            }
        };
        globalThis.__pixelplay_pending_response = function (callId, json) {
            globalThis.__pixelplay_native_pending_response(callId, json);
        };
        globalThis.__pixelplay_get_inited_js = function () { return _initedJson; };
        globalThis.__pixelplay_get_done_js = function () { return _initedDone ? 1 : 0; };

        // ── 安全加固（冻结 lx，禁用 eval） ──
        try {
            (function freezeObject(obj) {
                if (typeof obj !== 'object') return;
                Object.freeze(obj);
                for (var k in obj) {
                    try { freezeObject(obj[k]); } catch (e) {}
                }
            })(lx);
            globalThis.eval = function () { throw new Error('eval is not available'); };
        } catch (e) {}
    })();
    """.trimIndent()
}
