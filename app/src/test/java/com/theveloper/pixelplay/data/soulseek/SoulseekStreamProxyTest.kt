package com.theveloper.pixelplay.data.soulseek

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.net.HttpURLConnection
import java.net.URL

class SoulseekStreamProxyTest {

    private class FakeSource(
        override val totalBytes: Long,
        private val data: ByteArray,
        override val isFailed: Boolean = false,
        override val isCompleted: Boolean = true,
        override val isCancelled: Boolean = false,
    ) : SoulseekStreamProxy.Source {
        override val downloadedBytes: Long get() = data.size.toLong()
        override val mimeType: String = "audio/mpeg"
        var touches = 0

        override fun awaitPosition(position: Long, timeoutMs: Long): Boolean =
            position < data.size || isFailed || isCompleted || isCancelled

        override fun readAt(position: Long, buffer: ByteArray, offset: Int, length: Int): Int {
            if (position >= data.size) return 0
            val count = minOf(length, data.size - position.toInt())
            System.arraycopy(data, position.toInt(), buffer, offset, count)
            return count
        }

        override fun touch() {
            touches++
        }
    }

    private fun install(source: FakeSource?, sessionId: String = SESSION_ID) {
        SoulseekStreamProxy.install { id -> if (id == sessionId) source else null }
    }

    private fun get(url: String, range: String? = null): Pair<Int, ByteArray> {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 5_000
        connection.readTimeout = 5_000
        range?.let { connection.setRequestProperty("Range", it) }
        try {
            val code = connection.responseCode
            val stream = if (code >= 400) connection.errorStream else connection.inputStream
            val body = stream?.use { it.readBytes() } ?: ByteArray(0)
            return code to body
        } finally {
            connection.disconnect()
        }
    }

    @AfterEach
    fun tearDown() {
        SoulseekStreamProxy.install { null }
    }

    @Test
    fun `full request serves the whole source`() {
        val payload = ByteArray(200_000) { (it % 251).toByte() }
        install(FakeSource(payload.size.toLong(), payload))

        val (code, body) = get(SoulseekStreamProxy.urlFor(SESSION_ID))

        assertEquals(200, code)
        assertArrayEquals(payload, body)
    }

    @Test
    fun `range request returns 206 with the requested slice`() {
        val payload = ByteArray(100_000) { it.toByte() }
        install(FakeSource(payload.size.toLong(), payload))

        val (code, body) = get(SoulseekStreamProxy.urlFor(SESSION_ID), range = "bytes=1000-2999")

        assertEquals(206, code)
        assertArrayEquals(payload.copyOfRange(1000, 3000), body)
    }

    @Test
    fun `unknown session answers 404 instead of a broken 200`() {
        install(null)

        assertEquals(404, get(SoulseekStreamProxy.urlFor("missing")).first)
    }

    @Test
    fun `cancelled session answers 410 before headers promise any data`() {
        install(FakeSource(1000L, ByteArray(0), isCancelled = true))

        assertEquals(410, get(SoulseekStreamProxy.urlFor(SESSION_ID)).first)
    }

    @Test
    fun `failed session without data answers 503`() {
        install(FakeSource(1000L, ByteArray(0), isFailed = true, isCompleted = false))

        assertEquals(503, get(SoulseekStreamProxy.urlFor(SESSION_ID)).first)
    }

    @Test
    fun `failed session that already has data still serves what it has`() {
        val payload = ByteArray(5_000) { 7 }
        install(FakeSource(100_000L, payload, isFailed = true, isCompleted = false))

        val (code, body) = get(SoulseekStreamProxy.urlFor(SESSION_ID), range = "bytes=0-4999")

        assertEquals(206, code)
        assertArrayEquals(payload, body)
    }

    @Test
    fun `only loopback soulseek paths are recognised as soulseek urls`() {
        assertTrue(SoulseekStreamProxy.isSoulseekUrl("http://127.0.0.1:5000/soulseek/abc"))
        assertFalse(SoulseekStreamProxy.isSoulseekUrl("http://127.0.0.1:5000/netease/1"))
        assertFalse(SoulseekStreamProxy.isSoulseekUrl("https://example.com/soulseek/abc"))
        assertFalse(SoulseekStreamProxy.isSoulseekUrl(""))
        assertFalse(SoulseekStreamProxy.isSoulseekUrl("not a url"))
    }

    @Test
    fun `canServe reflects session liveness`() {
        val url = SoulseekStreamProxy.urlFor(SESSION_ID)

        install(FakeSource(10L, ByteArray(10)))
        assertTrue(SoulseekStreamProxy.canServe(url))

        install(FakeSource(10L, ByteArray(0), isFailed = true))
        assertFalse(SoulseekStreamProxy.canServe(url))

        install(null)
        assertFalse(SoulseekStreamProxy.canServe(url))
    }

    private companion object {
        const val SESSION_ID = "abc123def456"
    }
}
