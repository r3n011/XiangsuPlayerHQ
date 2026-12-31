package com.theveloper.pixelplay.data.soulseek

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.URI
import java.util.concurrent.Executors
import timber.log.Timber

/**
 * 本地 HTTP 代理：把 Soulseek 边下边播的临时文件暴露成支持 Range 的 http URL。
 *
 * ExoPlayer 只与本机 127.0.0.1 通信；数据由 [SoulseekClient] 从 peer 拉取并追加到文件，
 * 这里的读线程在数据尚未到达时等待（阻塞），从而实现 seek 与边下边播。
 */
object SoulseekStreamProxy {

    private const val TAG = "SoulseekStreamProxy"
    private const val HOST = "127.0.0.1"
    private const val PATH_PREFIX = "/soulseek/"
    private const val REQUEST_HEADER_TIMEOUT_MS = 30_000
    /** 等数据的切片长度：每片之间检查一次客户端是否已经断开。 */
    private const val AWAIT_SLICE_MS = 2_000L
    private const val DISCONNECT_POLL_MS = 50
    private const val MAX_HEADER_LINE_CHARS = 8192

    interface Source {
        val totalBytes: Long
        val downloadedBytes: Long
        val mimeType: String
        val isFailed: Boolean
        val isCompleted: Boolean
        val isCancelled: Boolean
        fun awaitPosition(position: Long, timeoutMs: Long): Boolean
        fun readAt(position: Long, buffer: ByteArray, offset: Int, length: Int): Int
        fun touch()
    }

    @Volatile
    private var provider: ((String) -> Source?)? = null

    private val executor = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "soulseek-proxy").apply { isDaemon = true }
    }

    // 只绑回环地址：流只给本机播放器用，绑 0.0.0.0 等于把 P2P 下载内容开放给整个局域网。
    private val server: ServerSocket by lazy {
        ServerSocket(0, 16, InetAddress.getByName(HOST)).also { socket ->
            executor.execute {
                while (!socket.isClosed) {
                    val client = runCatching { socket.accept() }.getOrNull() ?: break
                    executor.execute { handle(client) }
                }
            }
        }
    }

    fun install(sourceProvider: (String) -> Source?) {
        provider = sourceProvider
    }

    fun urlFor(sessionId: String): String =
        "http://$HOST:${server.localPort}$PATH_PREFIX$sessionId"

    fun sessionIdOf(urlOrPath: String): String = urlOrPath.substringAfterLast('/').substringBefore('?')

    /** 是否是本代理的流地址（按路径判断，不会触发服务器创建）。 */
    fun isSoulseekUrl(url: String): Boolean {
        if (url.isBlank()) return false
        return try {
            val uri = URI(url.trim())
            "http".equals(uri.scheme, ignoreCase = true) &&
                HOST == uri.host &&
                uri.path?.startsWith(PATH_PREFIX) == true
        } catch (_: Exception) {
            false
        }
    }

    /** 会话是否还能继续供数据（未取消、未失败）。播放器据此决定重试还是直接报错。 */
    fun canServe(url: String): Boolean {
        val source = provider?.invoke(sessionIdOf(url)) ?: return false
        return !source.isCancelled && !source.isFailed
    }

    fun close() {
        runCatching { server.close() }
    }

    private fun handle(socket: Socket) {
        try {
            socket.soTimeout = REQUEST_HEADER_TIMEOUT_MS
            val input = BufferedInputStream(socket.getInputStream())
            val requestLine = readLine(input) ?: return
            val parts = requestLine.split(' ')
            if (parts.size < 2 || parts[0] != "GET") {
                writeError(socket.getOutputStream(), 405)
                return
            }
            val path = parts[1]
            val sessionId = sessionIdOf(path)
            var rangeStart: Long? = null
            var rangeEnd: Long? = null
            while (true) {
                val line = readLine(input) ?: break
                if (line.isEmpty()) break
                if (line.startsWith("Range:", ignoreCase = true)) {
                    val value = line.substringAfter(':').trim()
                    if (value.startsWith("bytes=")) {
                        val spec = value.removePrefix("bytes=").split(',').first()
                        val start = spec.substringBefore('-').toLongOrNull()
                        val end = spec.substringAfter('-', "").toLongOrNull()
                        rangeStart = start
                        rangeEnd = end
                    }
                }
            }

            val source = provider?.invoke(sessionId)
            if (source == null) {
                writeError(socket.getOutputStream(), 404)
                return
            }
            source.touch()

            // 响应头之前就把"不可能有数据"的情况说清楚；先回 200 再断，
            // 播放器只会看到 premature EOF，误判成网络故障。
            if (source.isCancelled) {
                writeError(socket.getOutputStream(), 410)
                return
            }
            val total = source.totalBytes
            val start = (rangeStart ?: 0L).coerceAtLeast(0L)
            if (source.isFailed && source.downloadedBytes <= start) {
                writeError(socket.getOutputStream(), 503)
                return
            }
            val endExclusive = when {
                rangeEnd != null -> (rangeEnd + 1).coerceAtMost(if (total > 0) total else Long.MAX_VALUE)
                total > 0 -> total
                else -> Long.MAX_VALUE
            }

            // ⚡ 立即回响应头，不做预缓冲：Soulseek peer 常有排队/限速，
            //    攒数据期间不回包会让播放器在拿到响应头前就超时。
            //    起播所需的缓冲由 SoulseekClient.awaitBuffered 在交给播放器前完成。
            val out = BufferedOutputStream(socket.getOutputStream())
            val partial = rangeStart != null
            writeHeaders(
                out = out,
                code = if (partial) 206 else 200,
                contentType = source.mimeType,
                contentLength = if (total > 0) (endExclusive - start) else null,
                contentRange = if (partial && total > 0) "bytes $start-${endExclusive - 1}/$total" else null,
            )

            var position = start
            val buffer = ByteArray(64 * 1024)
            while (position < endExclusive) {
                if (source.isCancelled) break
                if (!source.awaitPosition(position, AWAIT_SLICE_MS)) {
                    if (source.isCancelled) break
                    if (source.isFailed && source.downloadedBytes <= position) break
                    if (source.isCompleted && source.downloadedBytes <= position) break
                    if (isClientGone(socket, input)) break
                    continue
                }
                val want = minOf(buffer.size.toLong(), endExclusive - position).toInt()
                val read = source.readAt(position, buffer, 0, want)
                if (read <= 0) {
                    if (source.isCompleted || source.isFailed || source.isCancelled) break
                    // 数据刚好被消费到边界、下一块还没落盘：短暂让步后再等
                    source.awaitPosition(position, AWAIT_SLICE_MS)
                    continue
                }
                out.write(buffer, 0, read)
                // 逐块 flush：让 ExoPlayer 立刻拿到字节，避免读超时判死连接
                out.flush()
                position += read
                // 只在真正送出数据时续命：客户端已断开的空等不能让会话永远不被回收
                source.touch()
            }
            out.flush()
        } catch (e: SocketTimeoutException) {
            Timber.tag(TAG).d("Proxy request timed out while waiting for headers")
        } catch (e: IOException) {
            // 客户端断开 / seek 重新请求都是正常路径，写失败会走到这里
            Timber.tag(TAG).d(e, "Proxy client disconnected")
        } catch (t: Throwable) {
            Timber.tag(TAG).w(t, "Proxy request failed")
        } finally {
            runCatching { socket.close() }
        }
    }

    /** 等数据期间探测客户端是否已断开（OkHttp 取消加载会直接关 socket）。 */
    private fun isClientGone(socket: Socket, input: InputStream): Boolean {
        if (socket.isClosed || !socket.isConnected) return true
        val previous = socket.soTimeout
        return try {
            socket.soTimeout = DISCONNECT_POLL_MS
            // GET 请求没有正文，客户端不会再发数据：能读到 -1 就是对方关了连接
            input.read() == -1
        } catch (_: SocketTimeoutException) {
            false
        } catch (_: SocketException) {
            true
        } catch (_: IOException) {
            true
        } finally {
            runCatching { socket.soTimeout = previous }
        }
    }

    private fun writeHeaders(
        out: OutputStream,
        code: Int,
        contentType: String,
        contentLength: Long?,
        contentRange: String?,
    ) {
        val status = when (code) {
            200 -> "OK"
            206 -> "Partial Content"
            404 -> "Not Found"
            405 -> "Method Not Allowed"
            410 -> "Gone"
            503 -> "Service Unavailable"
            else -> "Error"
        }
        val builder = StringBuilder()
        builder.append("HTTP/1.1 $code $status\r\n")
        builder.append("Content-Type: $contentType\r\n")
        builder.append("Accept-Ranges: bytes\r\n")
        builder.append("Connection: close\r\n")
        if (contentLength != null) builder.append("Content-Length: $contentLength\r\n")
        if (contentRange != null) builder.append("Content-Range: $contentRange\r\n")
        builder.append("\r\n")
        out.write(builder.toString().toByteArray(Charsets.US_ASCII))
        out.flush()
    }

    private fun writeError(out: OutputStream, code: Int) {
        runCatching {
            val body = when (code) {
                404 -> "Not found"
                405 -> "Method Not Allowed"
                410 -> "Gone"
                503 -> "Service Unavailable"
                else -> "Error"
            }
            val bytes = body.toByteArray(Charsets.US_ASCII)
            writeHeaders(out, code, "text/plain", bytes.size.toLong(), null)
            out.write(bytes)
            out.flush()
        }
    }

    private fun readLine(input: InputStream): String? {
        val builder = StringBuilder()
        var previous = -1
        while (true) {
            val current = input.read()
            if (current < 0) return if (builder.isEmpty()) null else builder.toString()
            if (previous == '\r'.code && current == '\n'.code) {
                builder.setLength(builder.length - 1)
                return builder.toString()
            }
            builder.append(current.toChar())
            previous = current
            if (builder.length > MAX_HEADER_LINE_CHARS) return null
        }
    }
}
