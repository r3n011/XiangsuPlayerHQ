package com.theveloper.pixelplay.data.soulseek

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

/**
 * Soulseek 客户端（Phase A：搜索 + 流式下载，不上传）。
 *
 * - 登录：自动生成的游客账号（服务器自动注册），无需用户操作；
 * - 只作为下载方：不响应任何上传/浏览请求，登录时诚实上报 0 个共享；
 * - 连接：服务器读超时 + 指数退避重连 + 55s 心跳；
 * - 传输：为每个流媒体会话建立独立 peer 连接，边收边写临时文件，
 *   [SoulseekStreamProxy] 从同一个文件按 Range 提供给 ExoPlayer。
 */
@Singleton
class SoulseekClient @Inject constructor(
    @ApplicationContext private val context: Context,
    private val credentialStore: SoulseekCredentialStore,
    private val shareManager: SoulseekShareManager,
) {
    companion object {
        private const val TAG = "SoulseekClient"
        private const val SERVER_HOST = "server.slsknet.org"
        private const val SERVER_PORT = 2242
        private const val MAX_SEARCH_RESULTS = 1200
        private const val SEARCH_WINDOW_MS = 18_000L
        private const val SERVER_READ_TIMEOUT_MS = 90_000
        private const val STREAM_IDLE_TIMEOUT_MS = 90_000L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val tokenCounter = AtomicInteger((100_000..900_000).random())

    private val _connectionState = MutableStateFlow<SoulseekConnectionState>(SoulseekConnectionState.Disconnected)
    val connectionState: StateFlow<SoulseekConnectionState> = _connectionState.asStateFlow()

    private val _isSearching = MutableStateFlow(false)
    val isSearching: StateFlow<Boolean> = _isSearching.asStateFlow()

    private val _searchResults = MutableStateFlow<List<SoulseekSearchResult>>(emptyList())
    val searchResults: StateFlow<List<SoulseekSearchResult>> = _searchResults.asStateFlow()

    private val _streamStates = MutableStateFlow<Map<String, SoulseekStreamState>>(emptyMap())
    val streamStates: StateFlow<Map<String, SoulseekStreamState>> = _streamStates.asStateFlow()

    private val serverLock = Any()
    @Volatile private var serverSocket: Socket? = null
    @Volatile private var serverOutput: OutputStream? = null
    private var connectionJob: Job? = null
    private var pingJob: Job? = null

    private var listenServer: ServerSocket? = null
    @Volatile private var listenPort = 0

    @Volatile private var activeSearchToken = -1
    /** 共享账号登录失败时回退游客账号，避免共享配置错误导致搜索完全不可用。 */
    @Volatile private var forceGuestLogin = false
    private val seenResultKeys = ConcurrentHashMap.newKeySet<String>()

    private val peerAddressWaiters = ConcurrentHashMap<String, CompletableDeferred<Pair<String, Int>>>()
    private val sessions = ConcurrentHashMap<String, StreamSession>()
    private val transferByToken = ConcurrentHashMap<Int, PendingTransfer>()
    private val transferSocketWaiters = ConcurrentHashMap<String, CompletableDeferred<Socket>>()

    init {
        SoulseekStreamProxy.install { sessionId -> sessions[sessionId] }
        scope.launch {
            while (isActive) {
                delay(30_000)
                cleanupIdleSessions()
            }
        }
    }

    private data class PendingTransfer(
        val sessionId: String,
        val username: String,
        val filename: String,
        val fileSize: Long,
    )

    // ── 会话生命周期 ────────────────────────────────────────────────

    fun ensureConnected() {
        if (connectionJob?.isActive == true) return
        if (_connectionState.value is SoulseekConnectionState.Connected) return
        connectionJob = scope.launch { connectLoop() }
    }

    fun reconnect() {
        forceGuestLogin = false
        disconnect()
        ensureConnected()
    }

    fun disconnect() {
        connectionJob?.cancel()
        connectionJob = null
        pingJob?.cancel()
        pingJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        serverOutput = null
        runCatching { listenServer?.close() }
        listenServer = null
        listenPort = 0
        _connectionState.value = SoulseekConnectionState.Disconnected
        _isSearching.value = false
    }

    private suspend fun connectLoop() {
        var attempt = 0
        while (scope.isActive) {
            _connectionState.value = SoulseekConnectionState.Connecting
            try {
                startListenSocket()
                val sharingEnabled = shareManager.state.value.enabled
                val account = if (sharingEnabled && !forceGuestLogin) {
                    credentialStore.accountCredentials()
                } else {
                    null
                }
                val (username, secret) = account ?: credentialStore.guestCredentials()
                val socket = Socket()
                socket.tcpNoDelay = true
                socket.connect(InetSocketAddress(SERVER_HOST, SERVER_PORT), 12_000)
                socket.soTimeout = SERVER_READ_TIMEOUT_MS
                serverSocket = socket
                serverOutput = socket.getOutputStream()
                sendToServer(SoulseekProtocol.buildLoginPacket(username, secret))

                val input = socket.getInputStream()
                while (scope.isActive && !socket.isClosed) {
                    val frame = SoulseekProtocol.readMessageFrame(input) ?: break
                    // 单条消息解析失败不能拖垮整个服务器连接（搜索依赖长连接）
                    runCatching { handleServerFrame(frame, username) }
                        .onFailure { Timber.tag(TAG).w(it, "Failed to handle server frame") }
                }
                throw IOException("Soulseek server closed the connection")
            } catch (t: Throwable) {
                if (!scope.isActive) break
                Timber.tag(TAG).w(t, "Soulseek connection lost")
                serverSocket?.let { runCatching { it.close() } }
                serverSocket = null
                serverOutput = null
                pingJob?.cancel()
                pingJob = null
                if (_connectionState.value !is SoulseekConnectionState.Connected) {
                    _connectionState.value = SoulseekConnectionState.Error(
                        t.message ?: "Connection failed"
                    )
                } else {
                    _connectionState.value = SoulseekConnectionState.Disconnected
                }
                attempt++
                val backoff = (1000L shl (attempt - 1).coerceAtMost(5)).coerceAtMost(30_000L)
                delay(backoff)
            }
        }
    }

    private fun sendToServer(bytes: ByteArray): Boolean = synchronized(serverLock) {
        try {
            val out = serverOutput ?: return false
            out.write(bytes)
            out.flush()
            true
        } catch (t: Throwable) {
            Timber.tag(TAG).w(t, "Failed to write to Soulseek server")
            false
        }
    }

    private fun startListenSocket() {
        if (listenServer != null) return
        try {
            val server = ServerSocket(0)
            listenServer = server
            listenPort = server.localPort
            scope.launch {
                while (scope.isActive && !server.isClosed) {
                    val client = runCatching { server.accept() }.getOrNull() ?: break
                    scope.launch { handleIncomingPeer(client) }
                }
            }
        } catch (t: Throwable) {
            Timber.tag(TAG).w(t, "Failed to open Soulseek listen socket")
        }
    }

    private fun handleServerFrame(frame: ByteArray, selfUsername: String) {
        val reader = SlskReader(frame)
        val code = reader.readInt()
        when (code) {
            SoulseekProtocol.MSG_LOGIN -> {
                val success = reader.readByte() == 1
                if (!success) {
                    val reason = runCatching { reader.readString() }.getOrDefault("Login failed")
                    if (!forceGuestLogin && credentialStore.accountCredentials() != null &&
                        shareManager.state.value.enabled
                    ) {
                        // 共享账号失败：回退游客账号，共享同时停用，保证搜索可用
                        forceGuestLogin = true
                        shareManager.setEnabled(false)
                        runCatching { serverSocket?.close() }
                        return
                    }
                    _connectionState.value = SoulseekConnectionState.Error(reason)
                    runCatching { serverSocket?.close() }
                    return
                }
                _connectionState.value = SoulseekConnectionState.Connected(selfUsername)
                sendToServer(SoulseekProtocol.buildSetWaitPortPacket(listenPort))
                sendToServer(SoulseekProtocol.buildHaveNoParentsPacket(true))
                // 未开启共享时诚实上报 0；开启后上报真实目录/文件数
                val (folders, files) = shareManager.shareCounts()
                sendToServer(SoulseekProtocol.buildSharedFoldersFilesPacket(folders, files))
                startPingLoop()
            }

            SoulseekProtocol.MSG_GET_PEER_ADDRESS -> {
                val username = runCatching { reader.readString() }.getOrNull() ?: return
                val ip = runCatching { reader.readInt() }.getOrNull() ?: return
                val port = runCatching { reader.readInt() }.getOrNull() ?: return
                peerAddressWaiters.remove(username)?.complete(
                    SoulseekProtocol.intToIpAddress(ip) to port
                )
            }

            SoulseekProtocol.MSG_CONNECT_TO_PEER -> {
                // 官方协议（server -> client）：username, type, IP, port, token, privileged,
                // obfuscation type, obfuscated port。旧实现按 token,username,type 解析会整体错位。
                val username = runCatching { reader.readString() }.getOrNull() ?: return
                val type = runCatching { reader.readString() }.getOrNull() ?: return
                val ip = runCatching { SoulseekProtocol.intToIpAddress(reader.readInt()) }.getOrNull() ?: return
                val port = runCatching { reader.readInt() }.getOrNull() ?: return
                val token = runCatching { reader.readInt() }.getOrNull() ?: return

                if (type == "F") {
                    val upload = shareManager.takePendingUpload(token)
                    if (upload != null) {
                        scope.launch { connectToPeerAddressForUpload(ip, port, username, token, upload) }
                    } else {
                        val session = transferByToken[token]?.sessionId?.let { sessions[it] }
                        if (session != null) {
                            scope.launch { connectToPeerAddressForTransfer(ip, port, token, session) }
                        }
                    }
                } else if (type == "P") {
                    scope.launch { connectToPeerAddressForSearch(ip, port, token) }
                }
            }

            SoulseekProtocol.MSG_PING -> Unit
            else -> Unit
        }
    }

    private fun startPingLoop() {
        pingJob?.cancel()
        pingJob = scope.launch {
            while (scope.isActive && serverSocket?.isClosed == false) {
                delay(55_000)
                sendToServer(SoulseekProtocol.buildPingPacket())
            }
        }
    }

    // ── 搜索 ───────────────────────────────────────────────────────

    fun search(query: String) {
        val cleaned = query.trim()
        if (cleaned.isBlank()) {
            _searchResults.value = emptyList()
            _isSearching.value = false
            return
        }
        ensureConnected()
        scope.launch {
            // 等待连接最多 8 秒
            val deadline = System.currentTimeMillis() + 8_000
            while (_connectionState.value !is SoulseekConnectionState.Connected &&
                System.currentTimeMillis() < deadline
            ) {
                delay(150)
            }
            if (_connectionState.value !is SoulseekConnectionState.Connected) {
                _connectionState.value = SoulseekConnectionState.Error("Not connected")
                return@launch
            }

            val token = tokenCounter.incrementAndGet()
            activeSearchToken = token
            seenResultKeys.clear()
            _searchResults.value = emptyList()
            _isSearching.value = true

            if (!sendToServer(SoulseekProtocol.buildFileSearchPacket(token, cleaned))) {
                _isSearching.value = false
                return@launch
            }
            delay(SEARCH_WINDOW_MS)
            if (activeSearchToken == token) _isSearching.value = false
        }
    }

    // ── 流媒体会话 ─────────────────────────────────────────────────

    /** 为搜索结果创建流式会话，返回可供 ExoPlayer 播放的本地 URL。 */
    fun openStream(result: SoulseekSearchResult): String {
        ensureConnected()
        val existing = sessions.values.firstOrNull { it.result.id == result.id }
        if (existing != null) {
            existing.touch()
            return existing.localUrl
        }
        val session = StreamSession(result)
        sessions[session.id] = session
        _streamStates.update { it + (session.id to session.state.value) }
        scope.launch { runTransfer(session) }
        return session.localUrl
    }

    fun cancelStream(sessionId: String) {
        sessions.remove(sessionId)?.cancel()
        _streamStates.update { it - sessionId }
    }

    /**
     * ⚡ 等待流式会话收到首字节数据（对齐 YoPlayer「先拿到数据再播」的口径）。
     *
     * 播放器直接吃 URL 时会在 peer 排队/建立连接期间空转，读超时后报错重试。
     * 先在这里等数据就位（或失败/完成）再交给 ExoPlayer，表现为「加载片刻直接出声」。
     * 超时**不取消**会话 —— 传输仍在后台继续，重试时 openStream 会命中已有会话。
     *
     * @return true = 已有数据可播；false = 超时或对端失败
     */
    suspend fun awaitFirstBytes(url: String, timeoutMs: Long = 25_000L): Boolean {
        val sessionId = url.substringAfterLast('/').substringBefore('?')
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val state = _streamStates.value[sessionId] ?: return false
            if (state.downloadedBytes > 0L) return true
            if (state.status == SoulseekStreamStatus.FAILED || state.status == SoulseekStreamStatus.COMPLETED) {
                return state.downloadedBytes > 0L
            }
            delay(200)
        }
        return false
    }

    private suspend fun runTransfer(session: StreamSession) {
        val result = session.result
        try {
            session.updateState { it.copy(status = SoulseekStreamStatus.CONNECTING) }
            val address = lookupPeerAddress(result.username) ?: run {
                session.fail("Peer offline")
                return
            }
            val peerSocket = Socket()
            peerSocket.tcpNoDelay = true
            peerSocket.connect(InetSocketAddress(address.first, address.second), 10_000)
            peerSocket.soTimeout = 90_000
            val out = peerSocket.getOutputStream()
            val initToken = tokenCounter.incrementAndGet()
            transferByToken[initToken] = PendingTransfer(session.id, result.username, result.filename, result.sizeBytes)
            out.write(SoulseekProtocol.buildPeerInitPacket(credentialStore.guestUsername(), "P", initToken))
            out.write(SoulseekProtocol.buildQueueUploadPacket(result.filename))
            out.write(SoulseekProtocol.buildPlaceInQueueRequestPacket(result.filename))
            out.flush()

            val socketWaiter = CompletableDeferred<Socket>()
            transferSocketWaiters[session.id] = socketWaiter

            // 并行读取 peer 控制消息（TransferRequest / 排队位置），
            // 同时等待 uploader 主动连回来的 F 连接。
            val peerJob = scope.launch {
                runCatching { readPeerMessages(peerSocket, session, initToken) }
            }

            val transferSocket = withTimeoutOrNull(120_000L) { socketWaiter.await() }
            if (transferSocket == null) {
                peerJob.cancel()
                session.fail("Transfer timed out")
                return
            }
            receiveFile(transferSocket, session)
            peerJob.cancel()
        } catch (t: Throwable) {
            Timber.tag(TAG).w(t, "Stream transfer failed for ${result.displayName}")
            session.fail(t.message ?: "Transfer failed")
        } finally {
            transferSocketWaiters.remove(session.id)
            transferByToken.values.removeAll { it.sessionId == session.id }
        }
    }

    private suspend fun readPeerMessages(socket: Socket, session: StreamSession, initToken: Int) {
        val input = socket.getInputStream()
        val out = socket.getOutputStream()
        while (scope.isActive && !socket.isClosed) {
            val frame = SoulseekProtocol.readMessageFrame(input) ?: break
            if (frame.size < 4) continue
            val reader = SlskReader(frame)
            when (val code = reader.readInt()) {
                SoulseekProtocol.PEER_TRANSFER_REQUEST -> {
                    val direction = runCatching { reader.readInt() }.getOrNull() ?: continue
                    val token = runCatching { reader.readInt() }.getOrNull() ?: continue
                    val filename = runCatching { reader.readString() }.getOrNull() ?: continue
                    if (direction == 1 && filename == session.result.filename) {
                        transferByToken[token] = PendingTransfer(
                            session.id, session.result.username, filename, session.result.sizeBytes
                        )
                        out.write(SoulseekProtocol.buildTransferResponsePacket(token, allowed = true))
                        out.flush()
                    } else {
                        out.write(
                            SoulseekProtocol.buildTransferResponsePacket(
                                token, allowed = false, reason = "Cancelled"
                            )
                        )
                        out.flush()
                    }
                }

                SoulseekProtocol.PEER_PLACE_IN_QUEUE_RESPONSE -> {
                    val filename = runCatching { reader.readString() }.getOrNull() ?: continue
                    val place = runCatching { reader.readInt() }.getOrNull() ?: 0
                    if (filename == session.result.filename) {
                        session.updateState { it.copy(queuePlace = place) }
                    }
                }

                SoulseekProtocol.PEER_UPLOAD_DENIED -> {
                    session.fail("Peer denied the transfer")
                    runCatching { socket.close() }
                    return
                }

                SoulseekProtocol.PEER_UPLOAD_FAILED -> {
                    session.fail("Peer transfer failed")
                    runCatching { socket.close() }
                    return
                }

                else -> Unit
            }
        }
    }

    private suspend fun handleIncomingPeer(socket: Socket) {
        try {
            socket.soTimeout = 30_000
            val input = socket.getInputStream()
            val frame = SoulseekProtocol.readMessageFrame(input) ?: run {
                socket.close()
                return
            }
            if (frame.isEmpty()) { socket.close(); return }
            val reader = SlskReader(frame)
            if (reader.readByte() != SoulseekProtocol.PEER_INIT_HANDSHAKE) {
                socket.close()
                return
            }
            val username = runCatching { reader.readString() }.getOrNull().orEmpty()
            val type = runCatching { reader.readString() }.getOrNull().orEmpty()
            val token = runCatching { reader.readInt() }.getOrNull() ?: 0
            when (type) {
                "P" -> scope.launch { readPeerSearchOnly(socket) }
                "F" -> routeTransferSocket(socket, token)
                else -> socket.close()
            }
        } catch (_: Throwable) {
            runCatching { socket.close() }
        }
    }

    private suspend fun readPeerSearchOnly(socket: Socket) {
        readPeerMessagesFull(socket)
    }

    /**
     * 读取 peer 消息：搜索响应始终处理；共享开启时额外响应
     * 浏览（4/36）、用户信息（15）、排队（51）与上传请求（40 direction=0）。
     */
    private suspend fun readPeerMessagesFull(socket: Socket) {
        try {
            val input = socket.getInputStream()
            val out = socket.getOutputStream()
            while (scope.isActive && !socket.isClosed) {
                val frame = SoulseekProtocol.readMessageFrame(input) ?: break
                if (frame.size < 4) continue
                val reader = SlskReader(frame)
                when (val code = reader.readInt()) {
                    SoulseekProtocol.PEER_FILE_SEARCH_RESPONSE ->
                        parseSearchResponse(reader.readRemainingBytes())

                    4 -> { // SharesRequest（旧版浏览）
                        shareManager.buildSharesResponse()?.let { out.write(it); out.flush() }
                    }

                    36 -> { // FolderContentsRequest：新版带 token，旧版只有目录
                        val body = frame.copyOfRange(4, frame.size)
                        var response: ByteArray? = null
                        runCatching {
                            val modernReader = SlskReader(body)
                            val token = modernReader.readInt()
                            val folder = modernReader.readString()
                            response = shareManager.buildFolderContentsResponse(folder, token)
                        }
                        if (response == null) {
                            val legacyFolder = runCatching { SlskReader(body).readString() }.getOrNull()
                            if (legacyFolder != null) {
                                response = shareManager.buildFolderContentsResponse(legacyFolder, null)
                            }
                        }
                        response?.let { out.write(it); out.flush() }
                    }

                    15 -> { // UserInfoRequest
                        shareManager.buildUserInfoResponse()?.let { out.write(it); out.flush() }
                    }

                    51 -> { // PlaceInQueueRequest
                        val filename = runCatching { reader.readString() }.getOrNull() ?: continue
                        shareManager.buildPlaceInQueueResponse(filename)
                            ?.let { out.write(it); out.flush() }
                    }

                    SoulseekProtocol.PEER_TRANSFER_REQUEST -> {
                        val direction = runCatching { reader.readInt() }.getOrNull() ?: continue
                        val token = runCatching { reader.readInt() }.getOrNull() ?: continue
                        val filename = runCatching { reader.readString() }.getOrNull() ?: continue
                        if (direction == 0) {
                            val allowed = shareManager.allowUpload(
                                peer = "",
                                token = token,
                                filename = filename,
                            )
                            out.write(
                                SoulseekProtocol.buildTransferResponsePacket(
                                    token = token,
                                    allowed = allowed,
                                    reason = if (allowed) null else "Wi-Fi only / not shared",
                                )
                            )
                            out.flush()
                        }
                    }

                    else -> Unit
                }
            }
        } catch (_: Throwable) {
        } finally {
            runCatching { socket.close() }
        }
    }

    private fun routeTransferSocket(socket: Socket, initToken: Int) {
        val sessionId = transferByToken[initToken]?.sessionId
        val waiter = sessionId?.let { transferSocketWaiters[it] }
        if (waiter != null) {
            waiter.complete(socket)
            return
        }
        // ⚡ 竞态兜底（对齐 YoPlayer）：peer 的 F 连接可能先于 P 连接上的
        //    TransferRequest 处理完成到达 —— 此时按 token 查不到会话，旧实现直接
        //    关连接 → 会话傻等 120s 超时（「放不出来」的元凶之一）。
        //    现在只要还有会话在等传输就把连接交给它；真正的归属校验放在
        //    receiveFile 读 4 字节 token 时做，不会误传给别的会话。
        val waitingSessionId = transferSocketWaiters.entries
            .firstOrNull { it.value.isActive }?.key
        if (waitingSessionId != null) {
            transferSocketWaiters[waitingSessionId]?.complete(socket)
        } else {
            runCatching { socket.close() }
        }
    }

    private suspend fun connectToPeerAddressForUpload(
        ip: String,
        port: Int,
        username: String,
        token: Int,
        file: SoulseekShareManager.SharedFile,
    ) {
        try {
            val socket = Socket()
            socket.tcpNoDelay = true
            socket.connect(InetSocketAddress(ip, port), 8_000)
            socket.getOutputStream().apply {
                write(SoulseekProtocol.buildPierceFirewallPacket(token))
                flush()
            }
            shareManager.sendFile(socket, file, token)
        } catch (t: Throwable) {
            Timber.tag(TAG).w(t, "Failed to connect for upload to $username")
            runCatching { shareManager.buildUploadDenied(file.fullPath, "Connection failed") }
        }
    }

    private suspend fun connectToPeerAddressForSearch(ip: String, port: Int, token: Int) {
        try {
            val socket = Socket()
            socket.tcpNoDelay = true
            socket.connect(InetSocketAddress(ip, port), 8_000)
            socket.soTimeout = 60_000
            socket.getOutputStream().apply {
                write(SoulseekProtocol.buildPierceFirewallPacket(token))
                flush()
            }
            readPeerSearchOnly(socket)
        } catch (_: Throwable) {
            // 搜索响应是可选的，失败不影响其它 peer
        }
    }

    private suspend fun connectToPeerAddressForTransfer(
        ip: String,
        port: Int,
        token: Int,
        session: StreamSession,
    ) {
        try {
            val socket = Socket()
            socket.tcpNoDelay = true
            socket.connect(InetSocketAddress(ip, port), 8_000)
            socket.soTimeout = 30_000
            socket.getOutputStream().apply {
                write(SoulseekProtocol.buildPierceFirewallPacket(token))
                flush()
            }
            routeTransferSocket(socket, token)
        } catch (t: Throwable) {
            Timber.tag(TAG).w(t, "Failed to connect transfer socket")
        }
    }

    private suspend fun receiveFile(socket: Socket, session: StreamSession) {
        try {
            val input = socket.getInputStream()
            val out = socket.getOutputStream()
            val tokenBytes = ByteArray(4)
            if (!SoulseekProtocol.readFully(input, tokenBytes, 0, 4)) {
                session.fail("Transfer handshake failed")
                return
            }
            val transferToken = ByteBuffer.wrap(tokenBytes).order(ByteOrder.LITTLE_ENDIAN).int
            // ⚡ 归属校验（配合 routeTransferSocket 的竞态兜底）：token 已知但指向
            //    其它会话 → 这个连接不是本会话的，立即失败，避免把 A 会话的数据写进 B。
            val claimed = transferByToken.remove(transferToken)
            if (claimed != null && claimed.sessionId != session.id) {
                session.fail("Transfer socket routed to wrong session")
                runCatching { socket.close() }
                return
            }

            val startOffset = session.downloadedBytes
            val offset = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(startOffset).array()
            out.write(offset)
            out.flush()

            session.updateState {
                it.copy(status = SoulseekStreamStatus.STREAMING, totalBytes = session.result.sizeBytes)
            }

            val buffer = ByteArray(64 * 1024)
            var downloaded = startOffset
            while (scope.isActive && !socket.isClosed) {
                val read = input.read(buffer)
                if (read < 0) break
                if (read == 0) continue
                session.append(buffer, read)
                downloaded += read
                session.updateState {
                    it.copy(
                        status = SoulseekStreamStatus.STREAMING,
                        downloadedBytes = downloaded,
                        totalBytes = maxOf(session.result.sizeBytes, downloaded),
                    )
                }
            }
            if (downloaded >= session.result.sizeBytes || session.result.sizeBytes <= 0L) {
                session.updateState {
                    it.copy(status = SoulseekStreamStatus.COMPLETED, downloadedBytes = downloaded)
                }
            } else {
                session.fail("Connection closed before file completed")
            }
        } catch (t: Throwable) {
            session.fail(t.message ?: "Transfer failed")
        } finally {
            runCatching { socket.close() }
        }
    }

    private suspend fun lookupPeerAddress(username: String): Pair<String, Int>? {
        val deferred = CompletableDeferred<Pair<String, Int>>()
        peerAddressWaiters[username] = deferred
        if (!sendToServer(SoulseekProtocol.buildGetPeerAddressPacket(username))) {
            peerAddressWaiters.remove(username)
            return null
        }
        return withTimeoutOrNull(8_000L) { deferred.await() }
            .also { if (it == null) peerAddressWaiters.remove(username) }
    }

    private fun parseSearchResponse(compressed: ByteArray) {
        try {
            val decompressed = SoulseekProtocol.decompressZlib(compressed)
            val reader = SlskReader(decompressed)
            val peerUsername = reader.readString()
            val token = reader.readInt()
            if (token != activeSearchToken) return

            // 参考实现只读 500 条却继续解析尾部元数据；这里如实跳过多余记录。
            val fileCount = reader.readInt().coerceAtLeast(0)
            val parseCount = minOf(fileCount, 500)
            val raw = ArrayList<SoulseekSearchResult>(parseCount)

            for (i in 0 until fileCount) {
                if (reader.remaining < 15) break
                reader.readByte()
                val filename = runCatching { reader.readString() }.getOrNull() ?: break
                val size = runCatching { reader.readLong() }.getOrNull() ?: break
                val extRaw = runCatching { reader.readString() }.getOrNull().orEmpty()
                val attrCount = runCatching { reader.readInt() }.getOrNull()?.coerceAtMost(16) ?: break

                var bitrate = 0
                var duration = 0
                var sampleRate = 0
                var bitDepth = 0
                for (a in 0 until attrCount) {
                    if (reader.remaining < 8) break
                    val attrCode = reader.readInt()
                    val attrValue = reader.readInt()
                    when (attrCode) {
                        SoulseekProtocol.ATTR_BITRATE -> bitrate = attrValue
                        SoulseekProtocol.ATTR_DURATION -> duration = attrValue
                        SoulseekProtocol.ATTR_SAMPLE_RATE -> sampleRate = attrValue
                        SoulseekProtocol.ATTR_BIT_DEPTH -> bitDepth = attrValue
                    }
                }

                if (i >= parseCount) continue

                val normalized = filename.replace('/', '\\')
                val displayName = normalized.substringAfterLast('\\')
                val fullFolder = normalized.substringBeforeLast('\\', "")
                val folderName = fullFolder.substringAfterLast('\\', "").ifBlank { "Soulseek" }
                val extension = extRaw.lowercase().ifBlank {
                    displayName.substringAfterLast('.', "").lowercase()
                }
                if (extension !in SoulseekSearchResult.AUDIO_EXTENSIONS || size <= 10_000L) continue

                val key = "$peerUsername|$filename"
                if (!seenResultKeys.add(key)) continue
                raw += SoulseekSearchResult(
                    id = key,
                    username = peerUsername,
                    filename = filename,
                    displayName = displayName,
                    folderName = folderName,
                    fullFolderPath = fullFolder,
                    extension = extension,
                    sizeBytes = size,
                    bitrateKbps = bitrate,
                    durationSec = duration,
                    sampleRateHz = sampleRate,
                    bitDepth = bitDepth,
                )
            }

            if (raw.isEmpty()) return

            val freeSlot = if (reader.remaining >= 1) reader.readByte() != 0 else false
            val uploadSpeed = if (reader.remaining >= 4) {
                reader.readInt().toLong() and 0xFFFF_FFFFL
            } else 0L
            val queueLength = if (reader.remaining >= 4) reader.readInt() else 0

            val enriched = raw.map {
                it.copy(
                    hasFreeSlot = freeSlot,
                    uploadSpeedBytesPerSec = uploadSpeed,
                    queueLength = queueLength,
                )
            }
            _searchResults.update { current ->
                if (current.size >= MAX_SEARCH_RESULTS) current
                else (current + enriched).take(MAX_SEARCH_RESULTS)
            }
        } catch (t: Throwable) {
            Timber.tag(TAG).v(t, "Failed to parse search response")
        }
    }

    /** 清理空闲会话（代理 90s 无读取时调用）。 */
    fun cleanupIdleSessions() {
        val now = System.currentTimeMillis()
        sessions.values.filter { now - it.lastAccessMs > STREAM_IDLE_TIMEOUT_MS }.forEach {
            cancelStream(it.id)
        }
    }

    private fun updateStreamState(sessionId: String, state: SoulseekStreamState) {
        _streamStates.update { it + (sessionId to state) }
    }

    // ── 流媒体会话实现 ─────────────────────────────────────────────

    inner class StreamSession(val result: SoulseekSearchResult) : SoulseekStreamProxy.Source {
        val id: String = UUID.randomUUID().toString().replace("-", "").take(12)
        private val file = File(
            File(context.cacheDir, "soulseek_stream").apply { mkdirs() },
            "$id.part"
        )
        private val lock = Object()
        private var raf: RandomAccessFile? = null
        private var cancelled = false

        @Volatile var lastAccessMs: Long = System.currentTimeMillis()
            private set

        val state = MutableStateFlow(SoulseekStreamState())
        val localUrl: String get() = SoulseekStreamProxy.urlFor(id)

        override val totalBytes: Long get() = result.sizeBytes

        override val isFailed: Boolean
            get() = state.value.status == SoulseekStreamStatus.FAILED

        override val isCompleted: Boolean
            get() = state.value.status == SoulseekStreamStatus.COMPLETED

        override val downloadedBytes: Long
            get() = synchronized(lock) { raf?.length() ?: file.length() }

        override fun touch() {
            lastAccessMs = System.currentTimeMillis()
        }

        fun updateState(transform: (SoulseekStreamState) -> SoulseekStreamState) {
            state.update(transform)
            updateStreamState(id, state.value)
        }

        fun append(buffer: ByteArray, length: Int) {
            synchronized(lock) {
                if (cancelled) return
                val out = raf ?: RandomAccessFile(file, "rw").also { raf = it }
                out.seek(out.length())
                out.write(buffer, 0, length)
                lock.notifyAll()
            }
        }

        fun fail(message: String) {
            updateState { it.copy(status = SoulseekStreamStatus.FAILED, errorMessage = message) }
            synchronized(lock) { lock.notifyAll() }
        }

        fun cancel() {
            cancelled = true
            synchronized(lock) {
                runCatching { raf?.close() }
                raf = null
                lock.notifyAll()
            }
            runCatching { file.delete() }
        }

        /** 等待文件至少可读到 [position] 字节（或传输结束/失败）。 */
        override fun awaitPosition(position: Long, timeoutMs: Long): Boolean {
            val deadline = System.currentTimeMillis() + timeoutMs
            synchronized(lock) {
                while (!cancelled) {
                    val length = raf?.length() ?: file.length()
                    if (length > position) return true
                    val st = state.value.status
                    if (st == SoulseekStreamStatus.FAILED || st == SoulseekStreamStatus.COMPLETED) {
                        return length > position
                    }
                    val remaining = deadline - System.currentTimeMillis()
                    if (remaining <= 0) return false
                    runCatching { lock.wait(minOf(remaining, 500L)) }
                }
            }
            return false
        }

        override fun readAt(position: Long, buffer: ByteArray, offset: Int, length: Int): Int {
            synchronized(lock) {
                val input = raf ?: runCatching { RandomAccessFile(file, "r").also { raf = it } }
                    .getOrNull() ?: return -1
                val available = input.length() - position
                if (available <= 0) return 0
                input.seek(position)
                return input.read(buffer, offset, minOf(length.toLong(), available).toInt())
            }
        }

        override val mimeType: String
            get() = when (result.extension) {
                "flac" -> "audio/flac"
                "mp3" -> "audio/mpeg"
                "m4a", "aac", "alac" -> "audio/mp4"
                "ogg", "opus" -> "audio/ogg"
                "wav" -> "audio/wav"
                "aiff", "aif" -> "audio/aiff"
                "dsf", "dff" -> "audio/dsd"
                else -> "audio/*"
            }
    }
}
