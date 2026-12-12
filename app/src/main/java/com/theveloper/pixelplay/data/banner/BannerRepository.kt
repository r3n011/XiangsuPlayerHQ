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
        val url = "https://xiangsudev.cn/activity/v1/banners" +
            "?platform=android&appVersion=${BuildConfig.VERSION_NAME}"
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "XiangsuPlayer/${BuildConfig.VERSION_NAME}")
            .get()
            .build()
        // ⚡ 网络异常（SSL 握手失败 / 读超时 / DNS 等）不能让 Banner 崩掉首页：
        //    公开接口拉不到就整块隐藏，返回空列表即可。
        val response = runCatching { client.newCall(request).execute() }.getOrElse { error ->
            Timber.w(error, "BannerRepository: request failed")
            return@withContext emptyList()
        }
        response.use { response ->
            if (!response.isSuccessful) {
                Timber.w("BannerRepository: HTTP ${response.code}")
                return@withContext emptyList()
            }
            val raw = response.body?.string().orEmpty()
            runCatching {
                json.decodeFromString(BannerResponse.serializer(), raw).banners
            }.getOrElse { error ->
                Timber.w(error, "BannerRepository: decode failed")
                emptyList()
            }
        }
    }
}
