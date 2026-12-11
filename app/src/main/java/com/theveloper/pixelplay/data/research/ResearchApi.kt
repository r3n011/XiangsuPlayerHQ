package com.theveloper.pixelplay.data.research

import com.theveloper.pixelplay.BuildConfig
import com.theveloper.pixelplay.di.ResearchOkHttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 「听歌数据研究计划」API 客户端（规范 03 §2 接口总览）。
 *
 * - 注册与公告/协议：无需签名；其余接口：密钥 + HMAC 请求签名
 * - ⚡ 所有请求都在 Dispatchers.IO 执行（OkHttp execute 是阻塞调用；
 *   曾经在主线程直接调用 → NetworkOnMainThreadException，表现为「网络不可用」）
 * - 统一错误体 { error: { code, message, retryAfter } } → [ResearchApiException]
 * - 上游密钥只在服务端；客户端只连自家域名
 */
@Singleton
class ResearchApi @Inject constructor(
    @ResearchOkHttpClient private val client: OkHttpClient,
    private val authStore: ResearchAuthStore
) {

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        coerceInputValues = true
        encodeDefaults = false
    }
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    /* ── 注册（无需签名） ── */

    suspend fun enroll(request: ResearchEnrollRequest): ResearchEnrollResponse =
        withContext(Dispatchers.IO) {
            val body = json.encodeToString(ResearchEnrollRequest.serializer(), request)
            val response = post(P_ENROLL, body, signed = false)
            parseBody(response, ResearchEnrollResponse.serializer())
        }

    /* ── 注册验证码（公开） ── */

    suspend fun captcha(): ResearchCaptchaResponse = withContext(Dispatchers.IO) {
        val response = get(P_CAPTCHA, signed = false)
        parseBody(response, ResearchCaptchaResponse.serializer())
    }

    /* ── 密钥找回（公开） ── */

    suspend fun keyLookup(suffix: String, email: String? = null): ResearchKeyLookupResponse =
        withContext(Dispatchers.IO) {
            val body = json.encodeToString(
                ResearchKeyLookupRequest.serializer(),
                ResearchKeyLookupRequest(suffix, email?.takeIf { it.isNotBlank() })
            )
            val response = post(P_KEY_LOOKUP, body, signed = false)
            parseBody(response, ResearchKeyLookupResponse.serializer())
        }

    /* ── 听歌事件上传（签名，幂等） ── */

    suspend fun listen(request: ResearchListenRequest): ResearchListenResponse =
        withContext(Dispatchers.IO) {
            val body = json.encodeToString(ResearchListenRequest.serializer(), request)
            val response = post(P_LISTEN, body, signed = true)
            parseBody(response, ResearchListenResponse.serializer())
        }

    /* ── 状态查询（签名，GET 空 body） ── */

    /**
     * GET /activity/v1/status。旧部署只有 /me，404 时回落到旧路径，
     * 保证服务端灰度期间两端都能读到状态。
     */
    suspend fun status(): ResearchMeResponse = withContext(Dispatchers.IO) {
        try {
            parseBody(get(P_STATUS, signed = true), ResearchMeResponse.serializer())
        } catch (error: ResearchApiException) {
            if (error.httpStatus == 404) {
                parseBody(get(P_ME, signed = true), ResearchMeResponse.serializer())
            } else {
                throw error
            }
        }
    }

    /** 导出本设备上传记录（原始 JSON 字符串，由仓库层落盘） */
    suspend fun exportRaw(): String = withContext(Dispatchers.IO) {
        val response = get(P_EXPORT, signed = true)
        parseRaw(response)
    }

    /* ── 设置 / 退出（签名） ── */

    suspend fun setAutoDaily(autoDaily: Boolean): Unit = withContext(Dispatchers.IO) {
        val body = json.encodeToString(
            ResearchSettingsRequest.serializer(),
            ResearchSettingsRequest(autoDaily)
        )
        post(P_SETTINGS, body, signed = true).use { /* 204 或空体即成功 */ }
    }

    /** 更新设备名（签名）：失败抛 [ResearchApiException]，由上层回滚并提示 */
    suspend fun updateDeviceName(deviceName: String): ResearchDeviceNameResponse =
        withContext(Dispatchers.IO) {
            val body = json.encodeToString(
                ResearchDeviceNameRequest.serializer(),
                ResearchDeviceNameRequest(deviceName)
            )
            val response = post(P_DEVICE_NAME, body, signed = true)
            parseBody(response, ResearchDeviceNameResponse.serializer())
        }

    /** 解冻设备（公开）：管理员发放的解冻码，冷却期内可恢复参与资格 */
    suspend fun unfreeze(deviceCode: String, code: String): ResearchUnfreezeResponse =
        withContext(Dispatchers.IO) {
            val body = json.encodeToString(
                ResearchUnfreezeRequest.serializer(),
                ResearchUnfreezeRequest(deviceCode, code)
            )
            val response = post(P_UNFREEZE, body, signed = false)
            parseBody(response, ResearchUnfreezeResponse.serializer())
        }

    suspend fun deleteMe(): Unit = withContext(Dispatchers.IO) {
        val request = signedRequestBuilder("DELETE", P_ME, ByteArray(0))
            .delete(ByteArray(0).toRequestBody(jsonMedia))
            .build()
        client.newCall(request).execute().use { response ->
            ensureSuccess(response)
        }
    }

    /* ── 公告与协议（无需签名） ── */

    suspend fun notice(): ResearchNoticeFeed = withContext(Dispatchers.IO) {
        val response = get(P_NOTICE, signed = false)
        parseBody(response, ResearchNoticeFeed.serializer())
    }

    suspend fun notices(limit: Int = 20, cursor: String?): ResearchNoticePage =
        withContext(Dispatchers.IO) {
            val path = buildString {
                append(P_NOTICES)
                append("?limit=").append(limit)
                if (!cursor.isNullOrBlank()) {
                    append("&cursor=").append(java.net.URLEncoder.encode(cursor, "UTF-8"))
                }
            }
            val response = get(path, signed = false)
            parseBody(response, ResearchNoticePage.serializer())
        }

    suspend fun legalSummary(): ResearchLegalSummary = withContext(Dispatchers.IO) {
        val response = get(P_LEGAL, signed = false)
        parseBody(response, ResearchLegalSummary.serializer())
    }

    suspend fun legalDocument(key: String, version: String? = null): ResearchLegalDocument =
        withContext(Dispatchers.IO) {
            val response = get(legalPath(key, version), signed = false)
            val wrapped = parseBody(response, ResearchLegalDocumentResponse.serializer())
            wrapped.document
        }

    /* ── AI 转发（签名；流式由调用方按 SSE 读取） ── */

    suspend fun aiModels(): ResearchAiModelsResponse = withContext(Dispatchers.IO) {
        val response = get(P_AI_MODELS, signed = true)
        parseBody(response, ResearchAiModelsResponse.serializer())
    }

    /** 发起 ai/chat，返回未关闭的 [Response]；非流式由调用方解析，流式按 SSE 逐帧读 */
    suspend fun aiChatRaw(request: ResearchAiChatRequest): Response = withContext(Dispatchers.IO) {
        val body = json.encodeToString(ResearchAiChatRequest.serializer(), request)
        post(P_AI_CHAT, body, signed = true, longReadTimeout = true)
    }

    /** 就地解析非流式 AI 响应体（usage 透传上游；quota 从响应头取，见 [quotaFromHeaders]）。
     *  读 body 同属网络 IO，必须切到 IO 线程（主线程直接读会抛 NetworkOnMainThreadException） */
    suspend fun parseAiChatBody(response: Response): String = withContext(Dispatchers.IO) {
        parseRaw(response)
    }

    /* ── 内部工具（均需在 IO 上下文调用） ── */

    private fun legalPath(key: String, version: String?): String {
        val base = "$P_LEGAL/$key"
        return if (version.isNullOrBlank()) base else "$base?version=$version"
    }

    private fun signedRequestBuilder(
        method: String,
        pathWithQuery: String,
        rawBody: ByteArray
    ): Request.Builder {
        val licenseKey = authStore.licenseKey
        val signKeyId = authStore.signKeyId
        val signKey = authStore.signKey
        if (licenseKey.isNullOrBlank() || signKeyId.isNullOrBlank() || signKey.isNullOrBlank()) {
            throw ResearchApiException(
                code = "INVALID_KEY",
                message = "research session missing",
                httpStatus = -1
            )
        }
        val headers = ResearchSigner.sign(
            method = method,
            pathWithQuery = pathWithQuery,
            rawBody = rawBody,
            licenseKey = licenseKey,
            signKeyId = signKeyId,
            signKeyRaw = signKey,
            appVersion = BuildConfig.VERSION_NAME,
            serverTimeOffsetSec = authStore.serverTimeOffsetSec
        )
        return Request.Builder()
            .url(ResearchEndpoints.BASE_URL + pathWithQuery)
            .apply { headers.toHeaderMap(BuildConfig.VERSION_NAME).forEach { (k, v) -> header(k, v) } }
    }

    private fun get(path: String, signed: Boolean): Response {
        val builder = if (signed) {
            signedRequestBuilder("GET", path, ByteArray(0)).get()
        } else {
            Request.Builder().url(ResearchEndpoints.BASE_URL + path).get()
        }
        return client.newCall(builder.build()).execute()
    }

    private fun post(
        path: String,
        jsonBody: String,
        signed: Boolean,
        longReadTimeout: Boolean = false
    ): Response {
        val rawBody = jsonBody.toByteArray(Charsets.UTF_8)
        val requestBody: RequestBody = rawBody.toRequestBody(jsonMedia)
        val builder = if (signed) {
            signedRequestBuilder("POST", path, rawBody).post(requestBody)
        } else {
            Request.Builder().url(ResearchEndpoints.BASE_URL + path).post(requestBody)
        }
        val effectiveClient = if (longReadTimeout) {
            client.newBuilder().readTimeout(120, java.util.concurrent.TimeUnit.SECONDS).build()
        } else {
            client
        }
        return effectiveClient.newCall(builder.build()).execute()
    }

    private fun ensureSuccess(response: Response) {
        if (response.isSuccessful) return
        val raw = runCatching { response.body?.string() }.getOrNull()
        val errorBody = raw?.let {
            runCatching { json.decodeFromString(ResearchErrorBody.serializer(), it) }.getOrNull()
        }?.error
        throw ResearchApiException(
            code = errorBody?.code ?: "HTTP_${response.code}",
            message = errorBody?.message ?: "HTTP ${response.code}",
            httpStatus = response.code,
            retryAfter = errorBody?.retryAfter ?: 0L
        )
    }

    private fun <T> parseBody(response: Response, serializer: kotlinx.serialization.KSerializer<T>): T {
        response.use {
            ensureSuccess(it)
            val raw = it.body?.string() ?: throw ResearchNetworkException()
            return runCatching {
                json.decodeFromString(serializer, raw)
            }.getOrElse { error ->
                throw ResearchNetworkException(error)
            }
        }
    }

    private fun parseRaw(response: Response): String {
        response.use {
            ensureSuccess(it)
            return it.body?.string() ?: throw ResearchNetworkException()
        }
    }

    /** 从响应头提取额度（每次 AI 调用后就地刷新，规范 03 §7 服务端行为 4） */
    fun quotaFromHeaders(response: Response): ResearchAiQuotaFrame? {
        val limit = response.header("X-Quota-Tokens-Limit")?.toLongOrNull() ?: return null
        val used = response.header("X-Quota-Tokens-Used")?.toLongOrNull() ?: 0L
        val remaining = response.header("X-Quota-Tokens-Remaining")?.toLongOrNull()
            ?: (limit - used).coerceAtLeast(0)
        val resetAt = response.header("X-Quota-Reset-At")?.toLongOrNull() ?: 0L
        return ResearchAiQuotaFrame(limit, used, remaining, resetAt)
    }

    companion object {
        /* ── 端点路径（canonical 签名用原样 path+query，不含域名） ── */
        private const val P_ENROLL = "/activity/v1/enroll"
        private const val P_CAPTCHA = "/activity/v1/captcha"
        private const val P_KEY_LOOKUP = "/activity/v1/key-lookup"
        private const val P_LISTEN = "/activity/v1/listen"
        private const val P_STATUS = "/activity/v1/status"
        private const val P_DEVICE_NAME = "/activity/v1/device/name"
        private const val P_UNFREEZE = "/activity/v1/unfreeze"
        private const val P_ME = "/activity/v1/me"
        private const val P_EXPORT = "/activity/v1/export"
        private const val P_SETTINGS = "/activity/v1/settings"
        private const val P_LEGAL = "/activity/v1/legal"
        private const val P_AI_CHAT = "/activity/v1/ai/chat"
        private const val P_AI_MODELS = "/activity/v1/ai/models"
        private const val P_NOTICE = "/activity/v1/notice"
        private const val P_NOTICES = "/activity/v1/notices"

        /** SSE 数据帧前缀（流式转发解析用） */
        const val SSE_DATA_PREFIX = "data:"
        const val SSE_DONE = "[DONE]"
    }
}

/** 活动服务端地址（全部接口 HTTPS，规范 §0） */
object ResearchEndpoints {
    const val BASE_URL = "https://xiangsudev.cn"

    // TODO(听歌数据研究计划): 服务端下发主/备 SPKI pin 后，在 AppModule 的
    //  @ResearchOkHttpClient 里填入 CertificatePinner（当前 pins 列表为空 = 未启用固定）。
    const val HOST = "xiangsudev.cn"
}
