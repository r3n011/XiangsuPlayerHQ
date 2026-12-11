package com.theveloper.pixelplay.data.research

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 「听歌数据研究计划」服务端 DTO 集合。
 *
 * 对应《03 数据格式与接口规范 v1》：全部接口 HTTPS + JSON UTF-8，时间为 Unix 秒（int64）。
 * 服务端 v1 之后新增字段必须可选，因此所有响应模型都配 `ignoreUnknownKeys`；
 * 请求侧用 `explicitNulls = false` 省略未启用字段（如明文三字段、attestation）。
 */

/* ── 注册 ─────────────────────────────────────────────────────────────── */

@Serializable
data class ResearchConsent(
    @SerialName("agreementVersion") val agreementVersion: String,
    @SerialName("privacyVersion") val privacyVersion: String? = null,
    @SerialName("acceptedAt") val acceptedAt: Long
)

@Serializable
data class ResearchAttestation(
    // playintegrity（Play 渠道）/ appattest（iOS）/ none（GitHub 分发，服务端按策略放行）
    @SerialName("type") val type: String,
    @SerialName("keyId") val keyId: String? = null,
    @SerialName("assertion") val assertion: String? = null
)

@Serializable
data class ResearchEnrollRequest(
    @SerialName("deviceCode") val deviceCode: String,
    @SerialName("platform") val platform: String = "android",
    @SerialName("appVersion") val appVersion: String,
    @SerialName("osVersion") val osVersion: String,
    @SerialName("locale") val locale: String,
    @SerialName("plaintextEnabled") val plaintextEnabled: Boolean,
    /** 联系邮箱（可选、不验证）：仅用于找回密钥时辅助核对 */
    @SerialName("email") val email: String? = null,
    @SerialName("consent") val consent: ResearchConsent,
    @SerialName("attestation") val attestation: ResearchAttestation? = null,
    /** 签名密钥丢失 / 换机 / 服务端恢复设备后，请求轮换一枚新 signKey */
    @SerialName("rotateSignKey") val rotateSignKey: Boolean? = null,
    /** 设备名（默认 Build.MODEL，加入前可编辑） */
    @SerialName("deviceName") val deviceName: String? = null,
    /** 注册验证码（GET /activity/v1/captcha 下发，一次性） */
    @SerialName("captchaId") val captchaId: String? = null,
    @SerialName("captchaAnswer") val captchaAnswer: String? = null
)

/* ── 注册验证码（公开） ───────────────────────────────────────────────── */

@Serializable
data class ResearchCaptchaResponse(
    @SerialName("captchaId") val captchaId: String = "",
    @SerialName("question") val question: String = "",
    @SerialName("options") val options: List<String> = emptyList(),
    @SerialName("expiresAt") val expiresAt: Long = 0
)

/* ── 设备名（签名） ───────────────────────────────────────────────────── */

@Serializable
data class ResearchDeviceNameRequest(
    @SerialName("deviceName") val deviceName: String
)

@Serializable
data class ResearchDeviceNameResponse(
    @SerialName("ok") val ok: Boolean = false,
    @SerialName("deviceName") val deviceName: String = ""
)

/* ── 解冻（公开） ─────────────────────────────────────────────────────── */

@Serializable
data class ResearchUnfreezeRequest(
    @SerialName("deviceCode") val deviceCode: String,
    @SerialName("code") val code: String
)

@Serializable
data class ResearchUnfreezeResponse(
    @SerialName("ok") val ok: Boolean = false,
    @SerialName("status") val status: String = "",
    @SerialName("deviceCode") val deviceCode: String = "",
    @SerialName("licenseKey") val licenseKey: String = "",
    @SerialName("auth") val auth: ResearchAuthSecrets? = null
)

@Serializable
data class ResearchKeyStatus(
    @SerialName("status") val status: String, // pending / active / expired / disabled
    @SerialName("expiresAt") val expiresAt: Long,
    @SerialName("autoDaily") val autoDaily: Boolean = false,
    @SerialName("validDays") val validDays: Int = 5,
    @SerialName("graceHours") val graceHours: Int = 24
)

@Serializable
data class ResearchQuota(
    @SerialName("period") val period: String = "upload",
    @SerialName("limitTokens") val limitTokens: Long = 0,
    @SerialName("usedTokens") val usedTokens: Long = 0,
    @SerialName("remainingTokens") val remainingTokens: Long? = null,
    @SerialName("issuedAt") val issuedAt: Long = 0,
    @SerialName("resetAt") val resetAt: Long = 0,
    /** 服务端额度最后更新时间：后台改额度 / 上传重置时会变化，客户端据此提示 */
    @SerialName("updatedAt") val updatedAt: Long = 0,
    @SerialName("expired") val expired: Boolean = false,
    /* v1 状态契约的短字段（/status）：limit / used / remaining */
    @SerialName("limit") val limit: Long? = null,
    @SerialName("used") val used: Long? = null,
    @SerialName("remaining") val remaining: Long? = null
) {
    /** 本周期总额度（兼容 limit 与 limitTokens 两种命名） */
    val totalLimit: Long
        get() = limit ?: limitTokens

    /** 本周期已用额度 */
    val totalUsed: Long
        get() = used ?: usedTokens

    val effectiveRemaining: Long
        get() = remaining ?: remainingTokens ?: (totalLimit - totalUsed).coerceAtLeast(0)
}

@Serializable
data class ResearchUploadPolicy(
    @SerialName("required") val required: Boolean = true,
    @SerialName("minEvents") val minEvents: Int = 20,
    @SerialName("nextUploadAfter") val nextUploadAfter: Long = 0,
    @SerialName("intervalDays") val intervalDays: Int = 5
)

@Serializable
data class ResearchAuthSecrets(
    @SerialName("signKeyId") val signKeyId: String,
    // signKey 原串即 HMAC 密钥（服务端 createHmac 直用），仅注册响应出现一次；勿做 Base64 解码
    @SerialName("signKey") val signKey: String,
    @SerialName("algorithm") val algorithm: String = "HMAC-SHA256"
)

@Serializable
data class ResearchActivityInfo(
    @SerialName("deadline") val deadline: Long = 0,
    @SerialName("enrollOpen") val enrollOpen: Boolean = true,
    @SerialName("noticeVersion") val noticeVersion: String? = null
)

@Serializable
data class ResearchEnrollResponse(
    @SerialName("licenseKey") val licenseKey: String,
    @SerialName("email") val email: String? = null,
    @SerialName("key") val key: ResearchKeyStatus,
    @SerialName("quota") val quota: ResearchQuota,
    @SerialName("upload") val upload: ResearchUploadPolicy,
    /** 幂等注册（已有密钥、未要求轮换）时服务端返回 null */
    @SerialName("auth") val auth: ResearchAuthSecrets? = null,
    @SerialName("activity") val activity: ResearchActivityInfo? = null,
    @SerialName("serverTime") val serverTime: Long = 0,
    @SerialName("hashSaltId") val hashSaltId: Int? = null
)

/* ── 听歌事件上传 ─────────────────────────────────────────────────────── */

@Serializable
data class ResearchListenEventPayload(
    @SerialName("songKey") val songKey: String,
    @SerialName("titleHash") val titleHash: String,
    @SerialName("artistHash") val artistHash: String,
    @SerialName("albumHash") val albumHash: String,
    @SerialName("source") val source: String,
    @SerialName("playedAt") val playedAt: Long,
    @SerialName("durationSec") val durationSec: Int,
    @SerialName("playedSec") val playedSec: Int,
    @SerialName("completed") val completed: Boolean,
    @SerialName("skipped") val skipped: Boolean,
    @SerialName("playMode") val playMode: String,
    @SerialName("quality") val quality: String,
    // 仅 plaintextEnabled=true 时携带（规范：未开启时直接省略）
    @SerialName("title") val title: String? = null,
    @SerialName("artist") val artist: String? = null,
    @SerialName("album") val album: String? = null
)

@Serializable
data class ResearchListenRequest(
    @SerialName("deviceCode") val deviceCode: String,
    @SerialName("batchId") val batchId: String,
    @SerialName("uploadedAt") val uploadedAt: Long,
    @SerialName("events") val events: List<ResearchListenEventPayload>
)

@Serializable
data class ResearchListenResponse(
    @SerialName("accepted") val accepted: Int,
    @SerialName("rejected") val rejected: Int = 0,
    @SerialName("nextUploadAfter") val nextUploadAfter: Long = 0,
    @SerialName("active") val active: Boolean? = null,
    @SerialName("need") val need: Int? = null
)

/* ── 状态查询 / 设置 / 退出 ───────────────────────────────────────────── */

/**
 * 状态查询响应（GET /activity/v1/status，兼容旧 /me）。
 *
 * v1 契约把设备名、密钥状态、到期时间、额度日期提升为顶层短字段，
 * 同时保留 key / upload / quota 嵌套结构（旧服务端）。两套字段都解析，
 * 上层统一走 `resolved*` 访问器，避免不同部署版本下卡在「未知状态」。
 */
@Serializable
data class ResearchMeResponse(
    @SerialName("email") val email: String? = null,
    @SerialName("deviceName") val deviceName: String? = null,
    @SerialName("minEvents") val minEvents: Int? = null,
    @SerialName("keyStatus") val keyStatus: String? = null,
    @SerialName("expiresAt") val expiresAt: Long? = null,
    @SerialName("withdrawnAt") val withdrawnAt: Long = 0,
    @SerialName("cooldownUntil") val cooldownUntil: Long = 0,
    @SerialName("quota") val quota: ResearchQuota? = null,
    @SerialName("key") val key: ResearchKeyStatus? = null,
    @SerialName("upload") val upload: ResearchUploadPolicy? = null,
    @SerialName("activity") val activity: ResearchActivityInfo? = null,
    @SerialName("serverTime") val serverTime: Long = 0,
    @SerialName("hashSaltId") val hashSaltId: Int? = null
) {
    val resolvedKeyStatus: String
        get() = keyStatus?.takeIf { it.isNotBlank() } ?: key?.status.orEmpty()

    val resolvedExpiresAt: Long
        get() = expiresAt?.takeIf { it > 0 } ?: key?.expiresAt ?: 0

    /** 服务端 v1 恒为 0（上传无最低条数门槛）；仅旧部署才会回落到 upload.minEvents */
    val resolvedMinEvents: Int
        get() = minEvents ?: upload?.minEvents ?: 0

    val resolvedQuota: ResearchQuota
        get() = quota ?: ResearchQuota()

    val resolvedNextUploadAfter: Long
        get() = upload?.nextUploadAfter ?: 0
}

@Serializable
data class ResearchSettingsRequest(
    @SerialName("autoDaily") val autoDaily: Boolean
)

/* ── 密钥找回（公开，无需签名） ───────────────────────────────────────── */

@Serializable
data class ResearchKeyLookupRequest(
    /** licenseKey 后四位（不含连字符） */
    @SerialName("suffix") val suffix: String,
    /** 可选：后四位撞车时用联系邮箱二次筛选 */
    @SerialName("email") val email: String? = null
)

@Serializable
data class ResearchKeyLookupResponse(
    @SerialName("ok") val ok: Boolean = false,
    @SerialName("licenseKey") val licenseKey: String = "",
    @SerialName("emailMasked") val emailMasked: String? = null,
    @SerialName("devicePrefix") val devicePrefix: String = "",
    @SerialName("platform") val platform: String = "",
    @SerialName("keyStatus") val keyStatus: String = "",
    @SerialName("keyExpiresAt") val keyExpiresAt: Long = 0,
    @SerialName("quota") val quota: ResearchQuota? = null,
    @SerialName("serverTime") val serverTime: Long = 0
)

/* ── 公告（独立模块） ─────────────────────────────────────────────────── */

@Serializable
data class ResearchNoticeSummary(
    @SerialName("id") val id: String,
    @SerialName("type") val type: String = "system", // rule / deadline / system
    @SerialName("title") val title: String,
    @SerialName("summary") val summary: String = "",
    @SerialName("content") val content: String? = null,
    @SerialName("pinned") val pinned: Boolean = false,
    @SerialName("version") val version: String? = null,
    @SerialName("publishedAt") val publishedAt: Long = 0,
    @SerialName("status") val status: String = "active",
    @SerialName("withdrawnAt") val withdrawnAt: Long = 0,
    @SerialName("withdrawReason") val withdrawReason: String = ""
)

@Serializable
data class ResearchNoticeFeed(
    @SerialName("activity") val activity: ResearchActivityInfo? = null,
    @SerialName("noticeVersion") val noticeVersion: String? = null,
    @SerialName("unread") val unread: Int = 0,
    @SerialName("latest") val latest: ResearchNoticeSummary? = null,
    @SerialName("notices") val notices: List<ResearchNoticeSummary> = emptyList()
)

@Serializable
data class ResearchNoticePage(
    @SerialName("notices") val notices: List<ResearchNoticeSummary> = emptyList(),
    @SerialName("nextCursor") val nextCursor: String? = null,
    @SerialName("total") val total: Int = 0
)

/* ── 协议与隐私条款（服务端下发） ─────────────────────────────────────── */

@Serializable
data class ResearchLegalDocumentMeta(
    @SerialName("key") val key: String, // agreement / privacy
    @SerialName("title") val title: String,
    @SerialName("currentVersion") val currentVersion: String,
    @SerialName("published") val published: Boolean = true,
    @SerialName("effectiveAt") val effectiveAt: Long = 0,
    @SerialName("publishedAt") val publishedAt: Long = 0,
    @SerialName("hash") val hash: String? = null
)

@Serializable
data class ResearchLegalSummary(
    @SerialName("documents") val documents: List<ResearchLegalDocumentMeta> = emptyList(),
    @SerialName("versions") val versions: Map<String, String> = emptyMap()
)

@Serializable
data class ResearchLegalDocument(
    @SerialName("key") val key: String,
    @SerialName("title") val title: String,
    @SerialName("version") val version: String,
    @SerialName("content") val content: String,
    @SerialName("effectiveAt") val effectiveAt: Long = 0,
    @SerialName("publishedAt") val publishedAt: Long = 0,
    @SerialName("hash") val hash: String? = null,
    @SerialName("status") val status: String = "published"
)

@Serializable
data class ResearchLegalDocumentResponse(
    @SerialName("document") val document: ResearchLegalDocument
)

/* ── AI 转发（OpenAI 兼容） ───────────────────────────────────────────── */

@Serializable
data class ResearchAiMessage(
    @SerialName("role") val role: String,
    @SerialName("content") val content: String
)

@Serializable
data class ResearchAiChatRequest(
    @SerialName("model") val model: String = "auto",
    @SerialName("messages") val messages: List<ResearchAiMessage>,
    @SerialName("temperature") val temperature: Double? = null,
    @SerialName("max_tokens") val maxTokens: Int? = null,
    @SerialName("stream") val stream: Boolean = false
)

@Serializable
data class ResearchAiUsage(
    @SerialName("prompt_tokens") val promptTokens: Int = 0,
    @SerialName("completion_tokens") val completionTokens: Int = 0,
    @SerialName("total_tokens") val totalTokens: Int = 0
)

@Serializable
data class ResearchAiQuotaFrame(
    @SerialName("limitTokens") val limitTokens: Long = 0,
    @SerialName("usedTokens") val usedTokens: Long = 0,
    @SerialName("remainingTokens") val remainingTokens: Long = 0,
    @SerialName("resetAt") val resetAt: Long = 0
)

@Serializable
data class ResearchAiModelsResponse(
    @SerialName("models") val models: List<ResearchAiModel> = emptyList(),
    @SerialName("quota") val quota: ResearchQuota? = null
)

@Serializable
data class ResearchAiModel(
    @SerialName("id") val id: String,
    @SerialName("label") val label: String,
    @SerialName("default") val default: Boolean = false
)

/* ── 错误体 ───────────────────────────────────────────────────────────── */

@Serializable
data class ResearchErrorBody(
    @SerialName("error") val error: ResearchError?
)

@Serializable
data class ResearchError(
    @SerialName("code") val code: String,
    @SerialName("message") val message: String = "",
    @SerialName("retryAfter") val retryAfter: Long = 0
)

/**
 * 统一的接口异常：HTTP 非 2xx 或错误体。上层按 [code] 映射界面表现
 * （规范 05 §8 错误码与界面映射表）。
 */
class ResearchApiException(
    val code: String,
    override val message: String,
    val httpStatus: Int,
    val retryAfter: Long = 0
) : Exception(message)

/** 网络层异常（超时 / 断网 / 解析失败），区别于服务端业务错误。 */
class ResearchNetworkException(override val cause: Throwable? = null) : Exception(cause)

/**
 * 活动接口错误 → 用户可读提示（AI 等场景直接展示）。
 * 规范 05 §8 错误码与界面映射的客户端侧口径。
 */
fun ResearchApiException.toUserMessage(): String = when (code) {
    "KEY_PENDING" -> "活动额度待激活：上传一次听歌记录即可获得 30 万 Tokens"
    "QUOTA_EXCEEDED" -> "本周期额度已用完：上传一次可重置 30 万 Tokens"
    "KEY_EXPIRED" -> "活动资格已过期：上传一次即可恢复 5 天"
    "KEY_DISABLED" -> "活动资格已被吊销"
    "INVALID_KEY" -> "活动密钥无效，请重新参与活动"
    "UPSTREAM_ERROR" -> "模型服务暂时不可用，请稍后再试"
    "RATE_LIMITED" -> "请求太频繁，请稍后再试"
    "COOLDOWN" -> "已退出活动，冷却期内无法使用活动额度"
    else -> message.ifBlank { "活动额度不可用（$code）" }
}
