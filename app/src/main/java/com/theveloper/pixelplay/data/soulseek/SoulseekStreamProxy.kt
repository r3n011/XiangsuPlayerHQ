package com.theveloper.pixelplay.data.soulseek

import java.io.BufferedOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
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
    private const val INITIAL_BUFFER_BYTES = 256 * 1024L

    interface Source {
        val totalBytes: Long
        val downloadedBytes: Long
        val mimeType: String
        fun awaitPosition(position: Long, timeoutMs: Long): Boolean
        fun readAt(position: Long, buffer: ByteArray, offset: Int, length: Int): Int
        fun touch()
        val isFailed: Boolean
        val isCompleted: Boolean
    }

    @Volatile
    private var provider: ((String) -> Source?)? = null

    private val executor = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "soulseek-proxy").apply { isDaemon = true }
    }

    private val server: ServerSocket by lazy {
        ServerSocket(0).also { socket ->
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
        "http://127.0.0.1:${server.localPort}/soulseek/$sessionId"

    fun close() {
        runCatching { server.close() }
    }

    private fun handle(socket: Socket) {
        try {
            socket.soTimeout = 30_000
            val input = socket.getInputStream()
            val requestLine = readLine(input) ?: return
            val parts = requestLine.split(' ')
            if (parts.size < 2 || parts[0] != "GET") {
                writeError(socket.getOutputStream(), 405)
                return
            }
            val path = parts[1]
            val sessionId = path.substringAfterLast('/').substringBefore('?')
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

            val total = source.totalBytes
            val start = (rangeStart ?: 0L).coerceAtLeast(0L)
            val endExclusive = when {
                rangeEnd != null -> (rangeEnd + 1).coerceAtMost(if (total > 0) total else Long.MAX_VALUE)
                total > 0 -> total
                else -> Long.MAX_VALUE
            }

            // 首包缓冲：避免 ExoPlayer 立刻读到 0 字节而判失败
            val initialTarget = if (total in 1..INITIAL_BUFFER_BYTES) total else INITIAL_BUFFER_BYTES
            if (start < initialTarget) {
                source.awaitPosition(minOf(start + initialTarget, total.coerceAtLeast(initialTarget)) - 1, 20_000)
            }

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
                source.touch()
                if (!source.awaitPosition(position, 20_000)) {
                    if (source.isFailed && source.downloadedBytes <= position) break
                    if (source.isCompleted && source.downloadedBytes <= position) break
                }
                val want = minOf(buffer.size.toLong(), endExclusive - position).toInt()
                val read = source.readAt(position, buffer, 0, want)
                if (read <= 0) {
                    if (source.isCompleted || source.isFailed) break
                    Thread.sleep(20)
                    continue
                }
                out.write(buffer, 0, read)
                position += read
            }
            out.flush()
        } catch (_: Throwable) {
            // 客户端断开/seek 重新请求都是正常路径
        } finally {
            runCatching { socket.close() }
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
            writeHeaders(out, code, "text/plain", 0, null)
            out.write("Not found".toByteArray())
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
            if (builder.length > 8192) return null
        }
    }
}
