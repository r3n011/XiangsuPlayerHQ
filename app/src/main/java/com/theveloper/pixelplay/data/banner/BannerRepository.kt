package com.theveloper.pixelplay.data.banner

import com.theveloper.pixelplay.BuildConfig
import com.theveloper.pixelplay.di.ResearchOkHttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 首页 Banner 拉取（公开接口，无需签名）。
 *
 * 服务端：GET /activity/v1/banners?platform=android&appVersion=x
 * 空列表 / 失败时整块隐藏，不做本地回退。
 */
@Singleton
class BannerRepository @Inject constructor(
    @ResearchOkHttpClient private val client: OkHttpClient
) {
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        coerceInputValues = true
    }

    suspend fun fetch(): List<BannerItem> = withContext(Dispatchers.IO) {
        // ⚡ 整条拉取全链路兜底：无网络（UnknownHostException / DNS EAI_NODATA）、
        //    SSL 握手失败、连接/读超时、请求中断、响应体读取异常、JSON 解析失败 ——
        //    任何异常都只能让 Banner 整块隐藏（返回空列表），绝不能把首页打崩。
        //    旧实现只包了 execute()：response.body?.string() 读取中途断开仍会抛出
        //    UnknownHostException/IOException，且协程取消异常之外的路由会把首页拖崩。
        runCatching {
            val url = "https://xiangsudev.cn/activity/v1/banners" +
                "?platform=android&appVersion=${BuildConfig.VERSION_NAME}"
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "XiangsuPlayer/${BuildConfig.VERSION_NAME}")
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Timber.w("BannerRepository: HTTP ${response.code}")
                    return@runCatching emptyList()
                }
                val raw = response.body?.string().orEmpty()
                json.decodeFromString(BannerResponse.serializer(), raw).banners
            }
        }.getOrElse { error ->
            Timber.w(error, "BannerRepository: fetch failed, hide banner")
            emptyList()
        }
    }
}
