package com.theveloper.pixelplay.data.tvauth

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.Proxy
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

/**
 * 把组装好的账号凭据一次性 POST 给电视。
 *
 * ⚠️ 为什么要绑定 Wi-Fi 网络：
 * 手机开着 VPN（Clash / 代理类 App 的 TUN 模式）时，去往局域网 `192.168.x.x` 的
 * 明文 HTTP 会被 TUN 接管。表现就是「二维码能扫、但电视端完全没反应」，手机侧拿到
 * 一个半截连接（`unexpected end of stream`）。把 socket 显式绑到 Wi-Fi `Network` 上，
 * 可以绕开 TUN，让请求真正走到电视。
 *
 * 同理显式 `Proxy.NO_PROXY`，避免系统 Wi-Fi 代理把局域网请求也代理掉。
 */
class TvAuthClient(
    private val context: Context? = null,
    private val client: OkHttpClient = defaultClient(),
) {

    suspend fun send(target: TvQrPayload, body: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(target.url)
                .post(body.toRequestBody(JSON_MEDIA_TYPE))
                .header("X-Pair-Version", "1")
                .header("X-Pair-Token", target.nonce)
                .build()
            val http = clientForLan(context, client)
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    // HTTP 状态错误统一转成 IOException，让下面的分支给出去掉堆栈的友好提示。
                    throw IOException(errorMessage(response.code))
                }
            }
            Result.success(Unit)
        } catch (timeout: SocketTimeoutException) {
            // 电视端导入账号需要跑各平台的外网校验，读超时放宽后仍超时多半是网络不通。
            Result.failure(IOException("连接电视超时，请确认手机与电视连的是同一个 Wi-Fi"))
        } catch (io: IOException) {
            Result.failure(IOException(friendlyMessage(io)))
        }
    }

    private fun friendlyMessage(io: IOException): String {
        val raw = io.message.orEmpty()
        return when {
            raw.contains("unexpected end of stream", ignoreCase = true) ||
                raw.contains("unexpected end of", ignoreCase = true) ->
                if (vpnActive(context)) {
                    "电视没有回应。检测到手机开着 VPN／代理，请先关闭再重试（或在代理里放行局域网）"
                } else {
                    "电视没有回应（连接被中途断开）。请确认电视端授权页还开着，且两台设备在同一个 Wi-Fi 下"
                }
            raw.contains("Failed to connect", ignoreCase = true) ||
                raw.contains("Connection refused", ignoreCase = true) ->
                "连不上电视上的授权页，请确认电视端授权页还开着"
            raw.isNotBlank() -> raw
            else -> "无法连接电视，请确认手机与电视连的是同一个 Wi-Fi"
        }
    }

    private fun errorMessage(code: Int): String = when (code) {
        403 -> "二维码已失效或已被使用，请在电视上重新生成"
        404 -> "电视授权页已关闭，请重新打开"
        405 -> "电视拒绝了这次请求"
        410 -> "二维码已过期，请在电视上重新生成"
        413 -> "账号数据过大，请联系开发者"
        415 -> "电视端不支持该请求，请更新电视端"
        else -> "电视返回错误（$code）"
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        // 电视端导入账号要并行校验各平台 Cookie（单平台最长 12 秒），读超时需覆盖整个导入过程。
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()

        /**
         * 局域网请求专用的 client：
         * - 显式不走系统代理（`Proxy.NO_PROXY`）
         * - 有 Wi-Fi/以太网时把 socket 绑到该网络，绕开 VPN 的 TUN
         */
        private fun clientForLan(context: Context?, base: OkHttpClient): OkHttpClient {
            val builder = base.newBuilder().proxy(Proxy.NO_PROXY)
            val network = wifiNetwork(context)
            if (network != null) {
                builder.socketFactory(network.socketFactory)
            }
            return builder.build()
        }

        private fun wifiNetwork(context: Context?): android.net.Network? {
            if (context == null) return null
            return runCatching {
                val cm = context.getSystemService(ConnectivityManager::class.java) ?: return null
                val active = cm.activeNetwork ?: return null
                val caps = cm.getNetworkCapabilities(active) ?: return null
                val lan = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
                if (lan) active else null
            }.getOrNull()
        }

        private fun vpnActive(context: Context?): Boolean {
            if (context == null) return false
            return runCatching {
                val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
                cm.allNetworks.any { network ->
                    cm.getNetworkCapabilities(network)
                        ?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
                }
            }.getOrDefault(false)
        }
    }
}
