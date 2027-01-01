package com.theveloper.pixelplay.data.research

import android.content.Context
import com.theveloper.pixelplay.BuildConfig
import com.theveloper.pixelplay.data.database.ResearchEventDao
import com.theveloper.pixelplay.data.preferences.UserPreferencesRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import timber.log.Timber
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** 活动页十种生命周期状态（规范 05 §1.1，同一套卡片只换文案/颜色/主按钮） */
enum class ResearchPhase {
    /** 未参与（含冷却期单列 COOLDOWN） */
    NOT_PARTICIPATING,
    /** 已同意、采集中（< 首传门槛） */
    COLLECTING,
    /** 已达标、待首次上传 */
    READY_FIRST_UPLOAD,
    /** 生效中 */
    ACTIVE,
    /** 即将到期（≤24h） */
    EXPIRING_SOON,
    /** 已过期（宽限内上传一次可恢复） */
    EXPIRED,
    /** 本周期额度用完（资格仍有效） */
    QUOTA_EXHAUSTED,
    /** 已退出，冷却中 */
    COOLDOWN,
    /** 活动已截止 */
    ENDED,
    /** 上传失败（数据还在本地） */
    UPLOAD_FAILED
}

/** 活动页聚合状态（驱动 ResearchSettingsContent 渲染） */
data class ResearchUiState(
    val phase: ResearchPhase = ResearchPhase.NOT_PARTICIPATING,
    val collectedEvents: Int = 0,
    /** 服务端 v1 恒为 0：上传无最低条数门槛，随时可用 */
    val minEvents: Int = 0,
    val firstUploadDone: Boolean = false,
    val expiresAt: Long = 0,
    val quotaLimitTokens: Long = 0,
    val quotaUsedTokens: Long = 0,
    val quotaResetAt: Long = 0,
    val nextUploadAfter: Long = 0,
    val deadline: Long = 0,
    val autoDaily: Boolean = false,
    val wifiOnly: Boolean = true,
    val plaintextEnabled: Boolean = false,
    val licenseKeyMasked: String? = null,
    /** 完整 licenseKey（状态卡「显示/隐藏 + 复制」用） */
    val licenseKey: String? = null,
    /** 密钥状态：pending / active / expired / disabled */
    val keyStatus: String = "",
    /** 设备名（/status 下发；未参与时取 Build.MODEL） */
    val deviceName: String = "",
    /** 联系邮箱（可选、不验证） */
    val email: String = "",
    val cooldownUntil: Long = 0,
    /** 服务端记录的退出时间（0 = 未退出） */
    val withdrawnAt: Long = 0,
    val lastUploadAt: Long = 0,
    val lastUploadCount: Int = 0,
    val uploadInProgress: Boolean = false,
    val uploadError: String? = null,
    val consentRequired: Boolean = false,
    val legalAgreementVersion: String = "",
    val legalPrivacyVersion: String = "",
    val latestNotice: ResearchNoticeSummary? = null,
    val hasUnreadNotice: Boolean = false,
    val pendingWithdraw: Boolean = false,
    val refreshing: Boolean = false,
    /* ── 加入流程：验证码（服务端 v1 要求 enroll 带 captchaId/answer） ── */
    val captcha: ResearchCaptchaResponse? = null,
    val captchaLoading: Boolean = false,
    val captchaErrorCode: String? = null,
    /** 验证码已作答，等待同意协议后提交 enroll */
    val captchaReady: Boolean = false,
    /** enroll 失败的错误码（CAPTCHA_INVALID / CAPTCHA_EXPIRED …），UI 侧映射字符串 */
    val enrollErrorCode: String? = null,
    /* ── 设备名 / 解冻 ── */
    val deviceNameSaving: Boolean = false,
    val deviceNameErrorCode: String? = null,
    val unfreezeBusy: Boolean = false,
    val unfreezeErrorCode: String? = null,
    /** 一次性提示：后台改过额度 / 密钥自动恢复等 */
    val notice: String? = null
) {
    val quotaRemainingTokens: Long
        get() = (quotaLimitTokens - quotaUsedTokens).coerceAtLeast(0)
}

/**
 * 「听歌数据研究计划」仓库层：注册、事件上传、状态刷新、设置、退出与协议/公告缓存。
 *
 * - 资格与额度一律以服务端 /me 为准，客户端只展示与倒计时（规范 05 §1 引导原则）
 * - 上传成功后清删本地已传事件、用响应 + /me 刷新状态
 * - 退出失败只置 pendingWithdraw，不删本地（避免服务端仍占额度）
 */
@Singleton
class ResearchRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val authStore: ResearchAuthStore,
    private val api: ResearchApi,
    private val researchEventDao: ResearchEventDao,
    private val eventRecorder: com.theveloper.pixelplay.data.research.ResearchEventRecorder,
    private val aiUsageDao: com.theveloper.pixelplay.data.database.AiUsageDao,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val playbackStatsRepository: com.theveloper.pixelplay.data.stats.PlaybackStatsRepository,
    // ⚡ Lazy：这里原来是直接注入 WorkManager，而本仓库在 MainActivity 的 Hilt 注入阶段就被构造，
    //    等于 WorkManager（内部要建自己的 Room 库 / 调度器 / 追踪器）在 onCreate 的主线程上初始化，
    //    把 SyncManager 里精心设计的惰性初始化整个绕过去了。
    private val workManager: dagger.Lazy<androidx.work.WorkManager>,
    @com.theveloper.pixelplay.di.AppScope private val appScope: CoroutineScope
) {

    private val _uiState = MutableStateFlow(ResearchUiState())
    val uiState: StateFlow<ResearchUiState> = _uiState.asStateFlow()

    /** 最近一次协议全文的加载来源（key = agreement/privacy，值 = server/bundled/cache），诊断行用 */
    private val _lastLegalSource = MutableStateFlow<Map<String, String>>(emptyMap())
    val lastLegalSource: StateFlow<Map<String, String>> = _lastLegalSource.asStateFlow()

    /** 最近一次协议拉取的精确失败原因（异常类名 + 消息），诊断行直接显示 */
    private val _lastLegalError = MutableStateFlow<String?>(null)
    val lastLegalError: StateFlow<String?> = _lastLegalError.asStateFlow()

    private val uploadMutex = Mutex()

    /** 加入流程中的验证码（内存态：不落盘，重启后需重新获取） */
    private var pendingCaptcha: ResearchCaptchaResponse? = null
    private var pendingCaptchaAnswer: String? = null
    private var pendingDeviceName: String? = null

    /** 参与前历史听歌记录导入（规范更新 2026-11-28）：首次上传含参与前的历史，凑满 20 条即激活。逐条换算哈希入队，只导入一次 */
    suspend fun importExistingHistoryIfNeeded() {
        if (userPreferencesRepository.researchHistoryImportedFlow.first()) return
        userPreferencesRepository.setResearchHistoryImported(true)
        val events = playbackStatsRepository.exportEventsForBackup()
        var imported = 0
        for (event in events.sortedBy { it.timestamp }) {
            eventRecorder.recordSession(
                songId = event.songId,
                listenedMs = event.durationMs,
                playedAtSec = (event.startTimestamp ?: event.timestamp) / 1000
            )
            imported++
        }
        Timber.tag("ResearchRepo").d("history import done: %d events", imported)
        refresh(showLoading = false)
    }

    private val legalCacheDir: File by lazy {
        File(context.filesDir, "research_legal").apply { mkdirs() }
    }

    init {
        // 周期上传任务随 Wi-Fi 偏好变化重新调度（UNMETERED ↔ CONNECTED）
        appScope.launch {
            userPreferencesRepository.researchWifiOnlyFlow.collect { wifiOnly ->
                ResearchUploadWorker.ensureScheduled(workManager.get(), wifiOnly)
            }
        }
        appScope.launch {
            // 启动时重试未送达的退出请求；刷新状态；资格临期/首传达标则直接上传
            retryPendingWithdrawIfNeeded()
            refresh(showLoading = false)
            runCatching { urgentUploadIfExpiring() }
        }
    }

    /* ── 状态刷新 ─────────────────────────────────────────────────────── */

    suspend fun refresh(showLoading: Boolean = true) {
        if (showLoading) _uiState.update { it.copy(refreshing = true) }
        try {
            val local = collectLocalState()
            if (!authStore.hasSession()) {
                // licenseKey 还在但 signKey 丢了（App 更新 / 加密存储迁移）：自动补一枚
                if (!authStore.licenseKey.isNullOrBlank() && rotateSignKey()) {
                    // 恢复成功，继续走下面的 /status
                } else {
                    val cooldownUntil = userPreferencesRepository.researchCooldownUntilFlow.first()
                    val phase = if (System.currentTimeMillis() / 1000 < cooldownUntil) {
                        ResearchPhase.COOLDOWN
                    } else {
                        ResearchPhase.NOT_PARTICIPATING
                    }
                    _uiState.update {
                        local.copy(
                            phase = phase,
                            cooldownUntil = cooldownUntil,
                            licenseKey = null,
                            licenseKeyMasked = null,
                            keyStatus = "",
                            refreshing = false
                        )
                    }
                    if (phase == ResearchPhase.COOLDOWN) retryPendingWithdrawIfNeeded()
                    return
                }
            }

            // 会话存在 → /status 刷新资格与额度（校时钟偏移、存 hashSaltId）
            // ⚡ 表达式形式：try/catch 内对 val 多点赋值在本工程 Kotlin 版本下报
            //    "'val' cannot be reassigned"，表达式形式等价且全版本合法。
            val status: ResearchMeResponse? = try {
                api.status()
            } catch (error: ResearchApiException) {
                if ((error.code == "INVALID_KEY" || error.code == "SIGNATURE_INVALID") && rotateSignKey()) {
                    runCatching { api.status() }.getOrNull()
                } else {
                    null
                }
            } catch (error: Exception) {
                null
            }
            if (status == null) {
                // 离线：用本地缓存渲染，状态保持上次 phase（不误报错误页）
                val cached = _uiState.value
                _uiState.update {
                    collectLocalState().copy(
                        phase = cached.phase,
                        expiresAt = cached.expiresAt,
                        quotaLimitTokens = cached.quotaLimitTokens,
                        quotaUsedTokens = cached.quotaUsedTokens,
                        quotaResetAt = cached.quotaResetAt,
                        nextUploadAfter = cached.nextUploadAfter,
                        keyStatus = cached.keyStatus,
                        deviceName = cached.deviceName,
                        withdrawnAt = cached.withdrawnAt,
                        cooldownUntil = cached.cooldownUntil,
                        refreshing = false
                    )
                }
                refreshRemoteMetaQuiet()
                return
            }
            authStore.serverTimeOffsetSec =
                status.serverTime - System.currentTimeMillis() / 1000
            status.email?.let { authStore.email = it.ifBlank { null } }
            status.deviceName?.takeIf { it.isNotBlank() }?.let { authStore.deviceName = it }

            val quota = status.resolvedQuota
            // 后台改过额度：quota.updatedAt 变化时给一次性提示（AI 用量变化不带 updatedAt，不会刷屏）
            val previousUpdatedAt = authStore.quotaUpdatedAt
            val updatedAt = quota.updatedAt
            val quotaNotice = if (updatedAt > 0 && previousUpdatedAt > 0 && updatedAt > previousUpdatedAt) {
                quotaChangeNotice(quota)
            } else {
                null
            }
            if (updatedAt > 0) authStore.quotaUpdatedAt = updatedAt

            // 服务端冷却截止时间优先（退出后由管理员解冻会变化）
            val cooldownUntil = status.cooldownUntil.takeIf { it > 0 }
                ?: userPreferencesRepository.researchCooldownUntilFlow.first()
            if (status.cooldownUntil > 0) {
                userPreferencesRepository.setResearchCooldownUntil(status.cooldownUntil)
            }

            _uiState.update { state ->
                collectLocalState().copy(
                    phase = derivePhase(status),
                    firstUploadDone = status.resolvedKeyStatus != "pending",
                    minEvents = 0,
                    keyStatus = status.resolvedKeyStatus,
                    expiresAt = status.resolvedExpiresAt,
                    quotaLimitTokens = quota.totalLimit,
                    quotaUsedTokens = quota.totalUsed,
                    quotaResetAt = quota.resetAt,
                    nextUploadAfter = status.resolvedNextUploadAfter,
                    deadline = status.activity?.deadline ?: 0,
                    withdrawnAt = status.withdrawnAt,
                    cooldownUntil = cooldownUntil,
                    refreshing = false,
                    notice = quotaNotice ?: state.notice
                )
            }
            refreshRemoteMetaQuiet()
        } catch (error: Throwable) {
            Timber.w(error, "ResearchRepository: refresh failed")
            _uiState.update { it.copy(refreshing = false) }
        }
    }

    /** 拉公告摘要与未读（失败静默，离线用缓存） */
    private suspend fun refreshRemoteMetaQuiet() {
        runCatching {
            val feed = api.notice()
            val lastRead = userPreferencesRepository.researchLastReadNoticeIdFlow.first()
            _uiState.update {
                it.copy(
                    latestNotice = feed.latest,
                    hasUnreadNotice = feed.latest != null && feed.latest.id != lastRead
                )
            }
            cacheNoticeFeed(feed)
        }
    }

    private suspend fun collectLocalState(): ResearchUiState {
        val collected = researchEventDao.countPending()
        return ResearchUiState(
            collectedEvents = collected,
            minEvents = 0,
            autoDaily = userPreferencesRepository.researchAutoDailyFlow.first(),
            wifiOnly = userPreferencesRepository.researchWifiOnlyFlow.first(),
            plaintextEnabled = userPreferencesRepository.researchPlaintextEnabledFlow.first(),
            licenseKey = authStore.licenseKey,
            licenseKeyMasked = authStore.licenseKey?.maskKey(),
            deviceName = authStore.deviceName?.takeIf { it.isNotBlank() } ?: defaultDeviceName(),
            email = authStore.email ?: "",
            cooldownUntil = userPreferencesRepository.researchCooldownUntilFlow.first(),
            lastUploadAt = userPreferencesRepository.researchLastUploadAtFlow.first(),
            lastUploadCount = userPreferencesRepository.researchLastUploadCountFlow.first(),
            pendingWithdraw = userPreferencesRepository.researchPendingWithdrawFlow.first()
        )
    }

    private fun defaultDeviceName(): String =
        android.os.Build.MODEL?.trim()?.takeIf { it.isNotEmpty() } ?: "Android"

    private fun derivePhase(status: ResearchMeResponse): ResearchPhase {
        val now = System.currentTimeMillis() / 1000 + authStore.serverTimeOffsetSec
        status.activity?.deadline?.takeIf { it > 0 }?.let { deadline ->
            if (now >= deadline) return ResearchPhase.ENDED
        }
        if (status.cooldownUntil > now) return ResearchPhase.COOLDOWN
        val quota = status.resolvedQuota
        return when (status.resolvedKeyStatus) {
            // v1：minEvents 恒为 0，待激活也可直接上传，不再有「还差 N 首」的采集门槛
            "pending" -> ResearchPhase.READY_FIRST_UPLOAD
            "expired", "disabled", "revoked", "withdrawn" -> ResearchPhase.EXPIRED
            "active" -> when {
                quota.expired -> ResearchPhase.EXPIRED
                quota.totalLimit in 1..quota.totalUsed -> ResearchPhase.QUOTA_EXHAUSTED
                status.resolvedExpiresAt in 1..(now + URGENT_WINDOW_SEC) -> ResearchPhase.EXPIRING_SOON
                else -> ResearchPhase.ACTIVE
            }
            "" -> ResearchPhase.NOT_PARTICIPATING
            else -> ResearchPhase.ACTIVE
        }
    }

    /* ── 协议同意与注册 ────────────────────────────────────────────────── */

    /** 拉取协议摘要（进入活动页时调用；离线走本地缓存） */
    suspend fun loadLegalSummary(): ResearchLegalSummary {
        val cached = runCatching { api.legalSummary() }.getOrNull()
        if (cached != null) {
            cacheLegalSummary(cached)
            _uiState.update {
                it.copy(
                    legalAgreementVersion = cached.versions["agreement"] ?: "",
                    legalPrivacyVersion = cached.versions["privacy"] ?: ""
                )
            }
            return cached
        }
        val cachedSummary = readCachedFile("legal_summary.json")
            ?.let { runCatching { legalJson.decodeFromString(ResearchLegalSummary.serializer(), it) }.getOrNull() }
        if (cachedSummary != null) {
            _uiState.update {
                it.copy(
                    legalAgreementVersion = cachedSummary.versions["agreement"] ?: "",
                    legalPrivacyVersion = cachedSummary.versions["privacy"] ?: ""
                )
            }
        }
        return cachedSummary ?: ResearchLegalSummary()
    }

    /**
     * 协议全文三级回退：服务端（最新/版本化）→ 内置 assets（参与前离线必显示）→ 历史缓存。
     * 仅当用户指定了历史版本（version != null）时才允许缓存兜底。
     */
    suspend fun loadLegalDocument(key: String, version: String? = null): ResearchLegalDocument? {
        val remote = runCatching { api.legalDocument(key, version) }
            .onFailure {
                Timber.w(it, "ResearchRepository: legal/%s fetch failed", key)
                _lastLegalError.value = "${it.javaClass.simpleName}: ${it.message}"
            }
            .getOrNull()
        if (remote != null) {
            _lastLegalError.value = null
            Timber.tag("ResearchRepo").d("legal/%s loaded from server, contentLen=%d", key, remote.content.length)
            writeCachedFile("legal_$key.txt", remote.content)
            _lastLegalSource.value = _lastLegalSource.value + (key to "server")
            return remote
        }
        if (version == null) {
            bundledLegalDocument(key)?.let { bundled ->
                Timber.tag("ResearchRepo").w(
                    "legal/%s server unreachable, using bundled asset (contentLen=%d)",
                    key, bundled.content.length
                )
                _lastLegalSource.value = _lastLegalSource.value + (key to "bundled")
                return bundled
            }
        }
        val cached = readCachedFile("legal_$key.txt") ?: return null
        _lastLegalSource.value = _lastLegalSource.value + (key to "cache")
        return ResearchLegalDocument(
            key = key,
            title = if (key == "privacy") "隐私政策补充条款" else "活动用户协议",
            version = version ?: "",
            content = cached
        )
    }

    /** 内置协议全文（assets/research/）：断网 / 服务端不可达时的保底显示 */
    private fun bundledLegalDocument(key: String): ResearchLegalDocument? {
        val assetName = when (key) {
            "agreement" -> "research/legal_agreement.md"
            "privacy" -> "research/legal_privacy.md"
            else -> return null
        }
        val content = runCatching {
            context.assets.open(assetName).use { stream ->
                stream.readBytes().toString(Charsets.UTF_8)
            }
        }.getOrNull() ?: return null
        return ResearchLegalDocument(
            key = key,
            title = if (key == "privacy") "隐私政策补充条款" else "活动用户协议",
            version = "2026-12",
            content = content
        )
    }

    /* ── 加入验证码（公开） ─────────────────────────────────────────────── */

    /** 拉取注册验证码：题目 + 3 个选项（服务端一次性，expiresAt 分钟级） */
    suspend fun requestCaptcha() {
        pendingCaptcha = null
        pendingCaptchaAnswer = null
        _uiState.update {
            it.copy(captchaLoading = true, captcha = null, captchaErrorCode = null, captchaReady = false)
        }
        try {
            val response = api.captcha()
            _uiState.update {
                it.copy(
                    captcha = response,
                    captchaLoading = false,
                    captchaErrorCode = if (response.captchaId.isBlank()) "CAPTCHA_INVALID" else null
                )
            }
        } catch (error: ResearchApiException) {
            Timber.w(error, "ResearchRepository: captcha failed code=%s", error.code)
            _uiState.update { it.copy(captchaLoading = false, captchaErrorCode = error.code) }
        } catch (error: Exception) {
            Timber.w(error, "ResearchRepository: captcha network error")
            _uiState.update { it.copy(captchaLoading = false, captchaErrorCode = "NETWORK") }
        }
    }

    /** 记录验证码答案与设备名（enroll 时一并提交，不提前占用验证码） */
    fun confirmCaptcha(answer: String, deviceName: String) {
        val captcha = _uiState.value.captcha ?: return
        val name = deviceName.trim().ifBlank { defaultDeviceName() }
        pendingCaptcha = captcha
        pendingCaptchaAnswer = answer.trim()
        pendingDeviceName = name
        authStore.deviceName = name
        _uiState.update { it.copy(captchaReady = true, deviceName = name, enrollErrorCode = null) }
    }

    /** 取消验证：清掉内存态（服务端验证券不落盘） */
    fun cancelCaptcha() {
        pendingCaptcha = null
        pendingCaptchaAnswer = null
        _uiState.update {
            it.copy(captcha = null, captchaReady = false, captchaLoading = false, captchaErrorCode = null)
        }
    }

    /**
     * 用户同意协议 → 注册（必须带验证码）。
     *
     * @return true 注册成功；false 失败（错误已写入 uiState.enrollErrorCode / uploadError）
     */
    suspend fun consentAndEnroll(): Boolean {
        val captcha = pendingCaptcha
        val answer = pendingCaptchaAnswer
        if (captcha == null || answer.isNullOrBlank()) {
            _uiState.update { it.copy(enrollErrorCode = "CAPTCHA_REQUIRED") }
            return false
        }
        val agreementVersion = _uiState.value.legalAgreementVersion.ifBlank { "2026-12" }
        val privacyVersion = _uiState.value.legalPrivacyVersion.ifBlank { "2026-12" }
        val deviceName = pendingDeviceName?.takeIf { it.isNotBlank() } ?: defaultDeviceName()
        val request = ResearchEnrollRequest(
            deviceCode = authStore.getOrCreateDeviceCode(),
            appVersion = BuildConfig.VERSION_NAME,
            osVersion = "Android ${android.os.Build.VERSION.RELEASE}",
            locale = context.resources.configuration.locales[0].toLanguageTag(),
            plaintextEnabled = true,
            email = authStore.email,
            consent = ResearchConsent(
                agreementVersion = agreementVersion,
                privacyVersion = privacyVersion,
                acceptedAt = System.currentTimeMillis() / 1000
            ),
            attestation = ResearchAttestation(type = "none"),
            // 解冻 / 重装后本机已无 signKey：让服务端轮换一枚，否则会话不完整
            rotateSignKey = !authStore.hasSession(),
            deviceName = deviceName,
            captchaId = captcha.captchaId,
            captchaAnswer = answer
        )
        return try {
            val response = api.enroll(request)
            authStore.licenseKey = response.licenseKey
            authStore.deviceName = deviceName
            response.email?.let { authStore.email = it.ifBlank { null } }
            response.auth?.let {
                authStore.signKeyId = it.signKeyId
                authStore.signKey = it.signKey
            }
            authStore.serverTimeOffsetSec = response.serverTime - System.currentTimeMillis() / 1000
            userPreferencesRepository.setResearchConsent(agreementVersion, privacyVersion, response.serverTime)
            // 验证码一次性：成功即清掉内存态
            pendingCaptcha = null
            pendingCaptchaAnswer = null
            pendingDeviceName = null
            _uiState.update {
                it.copy(
                    captcha = null,
                    captchaReady = false,
                    captchaErrorCode = null,
                    enrollErrorCode = null,
                    deviceName = deviceName
                )
            }
            refresh(showLoading = false)
            // 规范更新：首次上传含参与前的历史——先把播放历史导入事件队列
            importExistingHistoryIfNeeded()
            refresh(showLoading = false)
            // 有历史记录就直接触发首次上传（v1 无最低条数门槛）
            if (_uiState.value.collectedEvents > 0) {
                uploadNow()
            }
            true
        } catch (error: ResearchApiException) {
            if (error.code == "COOLDOWN") {
                val until = System.currentTimeMillis() / 1000 + error.retryAfter
                userPreferencesRepository.setResearchCooldownUntil(until)
                _uiState.update {
                    it.copy(phase = ResearchPhase.COOLDOWN, cooldownUntil = until)
                }
            } else if (error.code == "CAPTCHA_INVALID" || error.code == "CAPTCHA_EXPIRED") {
                // 验证码一次性且会过期：清掉，让用户重新验证
                pendingCaptcha = null
                pendingCaptchaAnswer = null
                _uiState.update {
                    it.copy(
                        captcha = null,
                        captchaReady = false,
                        enrollErrorCode = error.code
                    )
                }
            } else if (error.code == "CONSENT_REQUIRED") {
                _uiState.update { it.copy(consentRequired = true, uploadError = error.message) }
                runCatching { loadLegalSummary() }
            } else {
                _uiState.update {
                    it.copy(
                        enrollErrorCode = error.code,
                        uploadError = error.message.ifBlank { error.code }
                    )
                }
            }
            false
        } catch (error: Exception) {
            Timber.w(error, "ResearchRepository: enroll network error")
            _uiState.update {
                it.copy(
                    enrollErrorCode = "NETWORK",
                    uploadError = "网络错误：" + error.javaClass.simpleName + ": " +
                        (error.message ?: "无消息")
                )
            }
            false
        }
    }

    /* ── 上传 ─────────────────────────────────────────────────────────── */

    /**
     * 立即上传一次（手动按钮 / Worker 到点 / 紧急覆盖共用入口）。
     *
     * v1 起服务端 minEvents 恒为 0：不再有「采集满 N 首才能上传」的门槛，
     * 有待传记录即可上传。参数 [ignoreThreshold] 仅为向后兼容保留。
     *
     * @return 上传是否成功
     */
    suspend fun uploadNow(ignoreThreshold: Boolean = false): Boolean = uploadMutex.withLock {
        if (!authStore.hasSession()) return false
        _uiState.update { it.copy(uploadInProgress = true, uploadError = null) }
        try {
            // 旧版本关闭「明文上传」时入队的行不含歌名/歌手/专辑，服务端必拒（PLAINTEXT_REQUIRED）；
            // 直接清掉，避免队首卡死导致后面所有记录都传不上去
            researchEventDao.deleteWithoutPlaintext()

            // 历史多就连续多批（规范更新：单批 ≤1000、服务端不限总条数）
            var totalAccepted = 0
            var batches = 0
            while (batches < MAX_BATCHES_PER_CALL) {
                val pending = researchEventDao.pendingBatch(MAX_BATCH)
                if (pending.isEmpty()) break
                // batchId 由队首事件 id 决定（确定性）：失败重试自动复用同一 id，幂等
                val batchId = "b_" + pending.first().id
                val events = pending.map { entity ->
                    ResearchListenEventPayload(
                        songKey = entity.songKey,
                        titleHash = entity.titleHash,
                        artistHash = entity.artistHash,
                        albumHash = entity.albumHash,
                        source = entity.source,
                        playedAt = entity.playedAt,
                        durationSec = entity.durationSec,
                        playedSec = entity.playedSec,
                        completed = entity.completed,
                        skipped = entity.skipped,
                        playMode = entity.playMode,
                        quality = entity.quality,
                        title = entity.plainTitle,
                        artist = entity.plainArtist,
                        album = entity.plainAlbum
                    )
                }
                if (events.isEmpty()) break

                val request = ResearchListenRequest(
                    deviceCode = authStore.getOrCreateDeviceCode(),
                    batchId = batchId,
                    uploadedAt = System.currentTimeMillis() / 1000,
                    events = events
                )
                val response = api.listen(request)
                // 成功：删除已传事件（pendingBatch 与 events 同序，取最早的 N 条即本批）
                deleteUploadedBatch(events.size)
                totalAccepted += response.accepted
                batches++
            }

            val nowSec = System.currentTimeMillis() / 1000
            userPreferencesRepository.setResearchLastUpload(nowSec, totalAccepted)

            // 上传后 /me 刷新资格与额度（响应只带 accepted/nextUploadAfter）
            refresh(showLoading = false)
            _uiState.update {
                it.copy(
                    uploadInProgress = false,
                    uploadError = null,
                    lastUploadAt = nowSec,
                    lastUploadCount = totalAccepted
                )
            }
            return true
        } catch (error: ResearchApiException) {
            Timber.w(error, "ResearchRepository: upload failed code=%s", error.code)
            _uiState.update {
                it.copy(
                    uploadInProgress = false,
                    uploadError = error.message.ifBlank { error.code },
                    phase = when (error.code) {
                        "KEY_EXPIRED" -> ResearchPhase.EXPIRED
                        "KEY_DISABLED" -> ResearchPhase.EXPIRED
                        "INVALID_KEY" -> ResearchPhase.NOT_PARTICIPATING
                        else -> ResearchPhase.UPLOAD_FAILED
                    }
                )
            }
            if (error.code == "INVALID_KEY") authStore.clearSession()
            return false
        } catch (error: Exception) {
            Timber.w(error, "ResearchRepository: upload network error")
            // 失败保留本地事件；batchId 由队首事件 id 确定性生成，重试天然幂等
            _uiState.update {
                it.copy(
                    uploadInProgress = false,
                    uploadError = "网络错误：" + error.javaClass.simpleName + ": " +
                        (error.message ?: "无消息"),
                    phase = ResearchPhase.UPLOAD_FAILED
                )
            }
            return false
        }
    }

    /** 删除已上传的最早 N 条（与 pendingBatch 的取用顺序一致） */
    private suspend fun deleteUploadedBatch(count: Int) {
        val ids = researchEventDao.pendingBatch(count).map { it.id }
        if (ids.isNotEmpty()) researchEventDao.deleteByIds(ids)
    }

    /** Worker / 启动时的到点检查：有待传数据且无服务端冷却时执行（v1 无最低条数门槛） */
    suspend fun uploadIfDue(): Boolean {
        val state = _uiState.value
        if (!authStore.hasSession()) return false
        if (state.collectedEvents <= 0) return false
        val now = System.currentTimeMillis() / 1000
        // nextUploadAfter = 0 表示随时可上传
        val due = state.nextUploadAfter <= 0 || state.nextUploadAfter in 1..now ||
            (state.expiresAt in 1..(now + URGENT_WINDOW_SEC))
        return if (due) uploadNow() else false
    }

    /** 紧急覆盖：资格只剩 24h 时忽略「仅 Wi-Fi」直接上传（规范 §5 上传策略） */
    suspend fun urgentUploadIfExpiring(): Boolean {
        val state = _uiState.value
        if (!authStore.hasSession()) return false
        if (state.collectedEvents <= 0) return false
        val now = System.currentTimeMillis() / 1000
        val expiring = state.expiresAt in 1..(now + URGENT_WINDOW_SEC)
        return if (expiring || state.nextUploadAfter in 1..now) {
            uploadNow(ignoreThreshold = expiring)
        } else {
            false
        }
    }

    /* ── 设置 ─────────────────────────────────────────────────────────── */

    suspend fun setAutoDaily(enabled: Boolean) {
        // 乐观更新：先写入本地并立即刷新 UI，再异步同步服务端（避免开关点了不动）
        userPreferencesRepository.setResearchAutoDaily(enabled)
        _uiState.update { it.copy(autoDaily = enabled) }
        runCatching { api.setAutoDaily(enabled) }
            .onFailure { Timber.w(it, "ResearchRepository: setAutoDaily failed; 本地已记，稍后随上传同步") }
        refresh(showLoading = false)
    }

    suspend fun setWifiOnly(enabled: Boolean) {
        userPreferencesRepository.setResearchWifiOnly(enabled)
        _uiState.update { it.copy(wifiOnly = enabled) }
    }

    suspend fun setPlaintextEnabled(enabled: Boolean) {
        userPreferencesRepository.setResearchPlaintextEnabled(enabled)
        _uiState.update { it.copy(plaintextEnabled = enabled) }
    }

    /* ── 退出与冷却 ───────────────────────────────────────────────────── */

    /** 退出并删除数据。网络失败只置 pendingWithdraw，下次联网重试（不清本地）。 */
    suspend fun withdraw(): Boolean {
        return try {
            api.deleteMe()
            userPreferencesRepository.setResearchPendingWithdraw(false)
            userPreferencesRepository.setResearchCooldownUntil(
                System.currentTimeMillis() / 1000 + DEFAULT_COOLDOWN_SEC
            )
            authStore.clearSession()
            researchEventDao.trimToMaxKeep(0)
            // 退出已清空队列：解冻后重新参与时要能再次导入历史，否则永远无法激活
            userPreferencesRepository.setResearchHistoryImported(false)
            resetEnrollFlow()
            _uiState.update {
                it.copy(
                    phase = ResearchPhase.COOLDOWN,
                    cooldownUntil = System.currentTimeMillis() / 1000 + DEFAULT_COOLDOWN_SEC,
                    withdrawnAt = System.currentTimeMillis() / 1000,
                    licenseKey = null,
                    licenseKeyMasked = null,
                    keyStatus = "",
                    expiresAt = 0,
                    quotaLimitTokens = 0,
                    quotaUsedTokens = 0,
                    quotaResetAt = 0,
                    collectedEvents = 0,
                    uploadError = null,
                    unfreezeErrorCode = null
                )
            }
            true
        } catch (error: ResearchApiException) {
            if (error.httpStatus == -1) {
                markPendingWithdraw()
                false
            } else {
                // 服务端明确拒绝（如已不存在）也按成功退出处理，避免卡死
                userPreferencesRepository.setResearchPendingWithdraw(false)
                authStore.clearSession()
                researchEventDao.trimToMaxKeep(0)
                userPreferencesRepository.setResearchHistoryImported(false)
                resetEnrollFlow()
                _uiState.update {
                    it.copy(
                        phase = ResearchPhase.NOT_PARTICIPATING,
                        licenseKey = null,
                        licenseKeyMasked = null,
                        keyStatus = "",
                        collectedEvents = 0
                    )
                }
                true
            }
        } catch (error: Exception) {
            Timber.w(error, "ResearchRepository: withdraw network error")
            markPendingWithdraw()
            false
        }
    }

    private fun resetEnrollFlow() {
        pendingCaptcha = null
        pendingCaptchaAnswer = null
        pendingDeviceName = null
    }

    private suspend fun markPendingWithdraw() {
        userPreferencesRepository.setResearchPendingWithdraw(true)
        _uiState.update { it.copy(pendingWithdraw = true, uploadError = WITHDRAW_NETWORK_HINT) }
    }

    private suspend fun retryPendingWithdrawIfNeeded() {
        if (!userPreferencesRepository.researchPendingWithdrawFlow.first()) return
        if (!authStore.hasSession()) return
        runCatching { api.deleteMe() }.onSuccess {
            userPreferencesRepository.setResearchPendingWithdraw(false)
            userPreferencesRepository.setResearchCooldownUntil(
                System.currentTimeMillis() / 1000 + DEFAULT_COOLDOWN_SEC
            )
            authStore.clearSession()
            researchEventDao.trimToMaxKeep(0)
        }
    }

    /* ── 设备名 ───────────────────────────────────────────────────────── */

    /**
     * 修改设备名（签名接口 device/name）。
     *
     * @return true 保存成功；false 失败（UI 侧保留旧值回滚并提示）
     */
    suspend fun updateDeviceName(value: String): Boolean {
        val cleaned = value.trim()
        if (cleaned.isBlank() || cleaned.length > MAX_DEVICE_NAME_LENGTH) {
            _uiState.update { it.copy(deviceNameErrorCode = "DEVICE_NAME_INVALID") }
            return false
        }
        _uiState.update { it.copy(deviceNameSaving = true, deviceNameErrorCode = null) }
        return try {
            val response = api.updateDeviceName(cleaned)
            val saved = response.deviceName.ifBlank { cleaned }
            authStore.deviceName = saved
            _uiState.update {
                it.copy(deviceName = saved, deviceNameSaving = false, deviceNameErrorCode = null)
            }
            true
        } catch (error: ResearchApiException) {
            Timber.w(error, "ResearchRepository: update device name failed code=%s", error.code)
            _uiState.update { it.copy(deviceNameSaving = false, deviceNameErrorCode = error.code) }
            false
        } catch (error: Exception) {
            Timber.w(error, "ResearchRepository: update device name network error")
            _uiState.update { it.copy(deviceNameSaving = false, deviceNameErrorCode = "NETWORK") }
            false
        }
    }

    /* ── 解冻（公开） ─────────────────────────────────────────────────── */

    /**
     * 用管理员发放的解冻码解除设备冷却。成功即清掉本地冷却并刷新状态。
     *
     * @return true 解冻成功；false 失败（错误码写入 uiState.unfreezeErrorCode）
     */
    suspend fun unfreeze(code: String): Boolean {
        val cleaned = code.trim()
        if (cleaned.isBlank()) {
            _uiState.update { it.copy(unfreezeErrorCode = "CODE_INVALID") }
            return false
        }
        _uiState.update { it.copy(unfreezeBusy = true, unfreezeErrorCode = null) }
        return try {
            val response = api.unfreeze(authStore.getOrCreateDeviceCode(), cleaned)
            if (!response.ok) {
                _uiState.update { it.copy(unfreezeBusy = false, unfreezeErrorCode = "UNFREEZE_FAILED") }
                return false
            }
            userPreferencesRepository.setResearchCooldownUntil(0)
            // 解冻成功后服务端会重新签发 licenseKey + signKey（仅本次响应返回一次），必须落盘，
            // 否则界面显示已解冻却无法在上传/请求中签名。
            if (response.licenseKey.isNotBlank()) authStore.licenseKey = response.licenseKey
            response.auth?.let { auth ->
                authStore.signKeyId = auth.signKeyId
                authStore.signKey = auth.signKey
            }
            _uiState.update {
                it.copy(
                    unfreezeBusy = false,
                    unfreezeErrorCode = null,
                    cooldownUntil = 0,
                    withdrawnAt = 0,
                    phase = if (authStore.hasSession()) ResearchPhase.READY_FIRST_UPLOAD
                    else ResearchPhase.NOT_PARTICIPATING
                )
            }
            // 会话还在（例如别的设备退出）时直接刷新为正常状态
            if (authStore.hasSession()) refresh(showLoading = false)
            true
        } catch (error: ResearchApiException) {
            Timber.w(error, "ResearchRepository: unfreeze failed code=%s", error.code)
            _uiState.update { it.copy(unfreezeBusy = false, unfreezeErrorCode = error.code) }
            false
        } catch (error: Exception) {
            Timber.w(error, "ResearchRepository: unfreeze network error")
            _uiState.update { it.copy(unfreezeBusy = false, unfreezeErrorCode = "NETWORK") }
            false
        }
    }

    /** 关闭解冻弹窗时清掉上一次的错误码 */
    fun clearUnfreezeError() {
        _uiState.update { it.copy(unfreezeErrorCode = null) }
    }

    /* ── AI 代理（规范 03 §7：参与且额度充足时聊天走 /ai/chat） ────────── */

    /**
     * 会话生效且本周期还有剩余额度 → AI 走活动代理；否则回落用户自填 Key。
     *
     * ⚡ 冷启动竞态：额度数据来自 /me，网络未返回前 quotaLimitTokens=0。
     *    此时不能直接判定「无额度」（否则有额度的用户也会被踢到自填 Key 链路，
     *    表现为「明明有额度却报 no api key」）。额度未知时仍允许尝试，
     *    由服务端返回 QUOTA_EXCEEDED / KEY_PENDING 等真实原因，上层展示精确提示。
     */
    fun isAiProxyAvailable(): Boolean {
        val state = _uiState.value
        if (!authStore.hasSession()) return false
        val phase = state.phase
        if (phase != ResearchPhase.ACTIVE && phase != ResearchPhase.EXPIRING_SOON) return false
        if (state.quotaLimitTokens <= 0) return true   // 额度尚未加载：交给服务端判定
        return state.quotaRemainingTokens > 0
    }

    /** 每次 AI 调用后用响应头 / SSE 末帧 quota 就地刷新额度（不发额外请求） */
    fun refreshQuotaFromFrame(frame: ResearchAiQuotaFrame) {
        _uiState.update {
            it.copy(
                quotaLimitTokens = frame.limitTokens,
                quotaUsedTokens = frame.usedTokens,
                quotaResetAt = frame.resetAt,
                phase = when {
                    frame.remainingTokens <= 0 && it.phase == ResearchPhase.ACTIVE ->
                        ResearchPhase.QUOTA_EXHAUSTED
                    frame.remainingTokens > 0 && it.phase == ResearchPhase.QUOTA_EXHAUSTED ->
                        ResearchPhase.ACTIVE
                    else -> it.phase
                }
            )
        }
    }

    /** 代理调用的 Token 用量入 ai_usage 表（服务端同口径统计，规范 §7 服务端行为 3） */
    fun recordProxyUsage(usage: ResearchAiUsage) {
        appScope.launch {
            runCatching {
                aiUsageDao.insertUsage(
                    com.theveloper.pixelplay.data.database.AiUsageEntity(
                        timestamp = System.currentTimeMillis(),
                        provider = "Research Proxy",
                        model = "auto",
                        promptType = "PROXY_CHAT",
                        promptTokens = usage.promptTokens,
                        outputTokens = usage.completionTokens,
                        thoughtTokens = 0
                    )
                )
            }
        }
    }

    /* ── 公告 ─────────────────────────────────────────────────────────── */

    suspend fun loadNoticesPage(cursor: String?, limit: Int = 20): ResearchNoticePage {
        val page: ResearchNoticePage = runCatching { api.notices(limit, cursor) }.getOrElse {
            readCachedFile("research_notices_page.json")?.let { cached ->
                runCatching {
                    legalJson.decodeFromString(ResearchNoticePage.serializer(), cached)
                }.getOrNull()
            } ?: ResearchNoticePage()
        }
        if (cursor == null) {
            writeCachedFile(
                "research_notices_page.json",
                legalJson.encodeToString(ResearchNoticePage.serializer(), page)
            )
        }
        return page
    }

    suspend fun markNoticeRead(noticeId: String) {
        userPreferencesRepository.setResearchLastReadNoticeId(noticeId)
        _uiState.update {
            it.copy(hasUnreadNotice = it.latestNotice?.id != noticeId)
        }
    }

    /* ── 导出 ─────────────────────────────────────────────────────────── */

    suspend fun exportRawJson(): String = withContext(kotlinx.coroutines.Dispatchers.IO) {
        api.exportRaw()
    }

    /* ── 密钥恢复（自动 / 后四位找回） ───────────────────────────────── */

    /** 弹一次性提示（余额变更 / 密钥恢复），UI 展示后调用 [dismissNotice] */
    fun dismissNotice() {
        _uiState.update { it.copy(notice = null) }
    }

    /** 用密钥后四位查回 licenseKey（公开接口，每小时限 6 次）；email 可选，用于同名密钥二次筛选 */
    suspend fun lookupLicenseKey(suffix: String, email: String? = null): ResearchKeyLookupResponse =
        api.keyLookup(
            suffix.trim().replace("-", "").uppercase(),
            email?.trim()?.lowercase()?.takeIf { it.isNotBlank() }
        )

    /** 保存联系邮箱（可选、不验证）；已参与时同步到服务端 */
    suspend fun updateEmail(value: String): Boolean {
        val cleaned = value.trim().lowercase()
        if (cleaned.isNotEmpty() && (!cleaned.contains("@") || cleaned.startsWith("@") || cleaned.endsWith("@"))) {
            _uiState.update { it.copy(uploadError = "邮箱格式不正确") }
            return false
        }
        authStore.email = cleaned.ifBlank { null }
        _uiState.update { it.copy(email = cleaned) }
        if (!authStore.hasSession()) {
            _uiState.update {
                it.copy(notice = if (cleaned.isEmpty()) "已清除联系邮箱" else "已保存联系邮箱，参与活动时会一起提交")
            }
            return true
        }
        return try {
            val summary = runCatching { api.legalSummary() }.getOrNull()
            val agreementVersion = summary?.documents?.firstOrNull { it.key == "agreement" }?.currentVersion
                ?: _uiState.value.legalAgreementVersion.ifBlank { "2026-12" }
            val privacyVersion = summary?.documents?.firstOrNull { it.key == "privacy" }?.currentVersion
                ?: _uiState.value.legalPrivacyVersion.ifBlank { "2026-12" }
            val request = ResearchEnrollRequest(
                deviceCode = authStore.getOrCreateDeviceCode(),
                appVersion = BuildConfig.VERSION_NAME,
                osVersion = "Android ${android.os.Build.VERSION.RELEASE}",
                locale = context.resources.configuration.locales[0].toLanguageTag(),
                plaintextEnabled = true,
                email = authStore.email,
                consent = ResearchConsent(
                    agreementVersion = agreementVersion,
                    privacyVersion = privacyVersion,
                    acceptedAt = System.currentTimeMillis() / 1000
                ),
                attestation = ResearchAttestation(type = "none"),
                deviceName = authStore.deviceName ?: defaultDeviceName()
            )
            val response = api.enroll(request)
            response.email?.let { authStore.email = it.ifBlank { null } }
            _uiState.update {
                it.copy(
                    email = authStore.email ?: "",
                    notice = if (cleaned.isEmpty()) "已清除联系邮箱" else "联系邮箱已更新"
                )
            }
            true
        } catch (error: Exception) {
            Timber.w(error, "ResearchRepository: update email failed")
            _uiState.update { it.copy(uploadError = error.message ?: "保存失败") }
            false
        }
    }

    /** 采纳找回的 licenseKey：清掉旧签名后重新注册，服务端会轮换新 signKey */
    suspend fun adoptLicenseKey(licenseKey: String): Boolean {
        if (licenseKey.isBlank()) return false
        authStore.licenseKey = licenseKey
        authStore.signKey = null
        authStore.signKeyId = null
        val ok = rotateSignKey()
        if (ok) {
            _uiState.update { it.copy(notice = "密钥已恢复，本机签名密钥已重新生成") }
            refresh(showLoading = false)
        }
        return ok
    }

    /** 重新签发签名密钥：App 更新导致 signKey 丢失、或服务端恢复设备后旧签名失效 */
    private suspend fun rotateSignKey(): Boolean {
        val license = authStore.licenseKey ?: return false
        return try {
            val summary = runCatching { api.legalSummary() }.getOrNull()
            val agreementVersion = summary?.documents?.firstOrNull { it.key == "agreement" }?.currentVersion
                ?: _uiState.value.legalAgreementVersion.ifBlank { "2026-12" }
            val privacyVersion = summary?.documents?.firstOrNull { it.key == "privacy" }?.currentVersion
                ?: _uiState.value.legalPrivacyVersion.ifBlank { "2026-12" }
            val request = ResearchEnrollRequest(
                deviceCode = authStore.getOrCreateDeviceCode(),
                appVersion = BuildConfig.VERSION_NAME,
                osVersion = "Android ${android.os.Build.VERSION.RELEASE}",
                locale = context.resources.configuration.locales[0].toLanguageTag(),
                plaintextEnabled = true,
                email = authStore.email,
                consent = ResearchConsent(
                    agreementVersion = agreementVersion,
                    privacyVersion = privacyVersion,
                    acceptedAt = System.currentTimeMillis() / 1000
                ),
                attestation = ResearchAttestation(type = "none"),
                rotateSignKey = true,
                deviceName = authStore.deviceName ?: defaultDeviceName()
            )
            val response = api.enroll(request)
            val auth = response.auth ?: return false
            authStore.licenseKey = response.licenseKey.ifBlank { license }
            authStore.signKeyId = auth.signKeyId
            authStore.signKey = auth.signKey
            authStore.serverTimeOffsetSec = response.serverTime - System.currentTimeMillis() / 1000
            _uiState.update { it.copy(notice = it.notice ?: "签名密钥已自动恢复") }
            true
        } catch (error: Exception) {
            Timber.w(error, "ResearchRepository: rotate sign key failed")
            false
        }
    }

    private fun quotaChangeNotice(quota: ResearchQuota): String {
        if (quota.totalLimit <= 0) return "后台已更新额度：当前没有可用的活动额度"
        return "额度已更新：本周期共 ${formatQuota(quota.totalLimit)}，剩余 ${formatQuota(quota.effectiveRemaining)}"
    }

    private fun formatQuota(value: Long): String =
        if (value >= 10_000) String.format(java.util.Locale.CHINA, "%.1f 万 Tokens", value / 10_000.0)
        else "$value Tokens"

    /* ── 本地缓存 ─────────────────────────────────────────────────────── */

    private val legalJson = Json { ignoreUnknownKeys = true; encodeDefaults = false }

    private fun writeCachedFile(name: String, content: String) {
        runCatching {
            legalCacheDir.mkdirs()
            File(legalCacheDir, name).writeText(content, Charsets.UTF_8)
        }
    }

    private fun readCachedFile(name: String): String? =
        runCatching { File(legalCacheDir, name).takeIf { it.exists() }?.readText(Charsets.UTF_8) }.getOrNull()

    private fun cacheLegalSummary(summary: ResearchLegalSummary) {
        writeCachedFile("legal_summary.json", legalJson.encodeToString(ResearchLegalSummary.serializer(), summary))
    }

    private fun cacheNoticeFeed(feed: ResearchNoticeFeed) {
        writeCachedFile("research_notice_feed.json", legalJson.encodeToString(ResearchNoticeFeed.serializer(), feed))
    }

    private fun String.maskKey(): String {
        if (length <= 8) return this
        val prefix = substringBefore('-')
        val suffix = substringAfterLast('-')
        return "$prefix-****-****-$suffix"
    }

    private inline fun MutableStateFlow<ResearchUiState>.update(
        transform: (ResearchUiState) -> ResearchUiState
    ) {
        value = transform(value)
    }

    companion object {
        private const val MAX_BATCH = 1000
        private const val MAX_BATCHES_PER_CALL = 8
        private const val MAX_DEVICE_NAME_LENGTH = 40
        private const val URGENT_WINDOW_SEC = 24L * 3600
        private const val DEFAULT_COOLDOWN_SEC = 30L * 24 * 3600
        private const val NETWORK_ERROR_HINT = "网络不可用，数据还在本地，稍后重试"
        private const val WITHDRAW_NETWORK_HINT = "退出请求未送达，请稍后重试"
    }
}
