package com.theveloper.pixelplay.data.soulseek

import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.FileNotFoundException
import java.io.InputStream
import java.io.OutputStream
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * Soulseek 可选共享（上传）。
 *
 * 规则（产品要求）：
 *  - 默认关闭，开启前必须完成独立的 P2P 授权说明；
 *  - 必须登录真实 Soulseek 账号（日常搜索仍用游客账号）；
 *  - **仅 Wi-Fi 上传**：计费网络下拒绝一切上传请求并暂停，切回 Wi-Fi 后恢复；
 *  - 共享目录只读，索引只保存 URI/元数据，绝不修改用户文件。
 */
@Singleton
class SoulseekShareManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val credentials: SoulseekCredentialStore,
) {
    companion object {
        private const val TAG = "SoulseekShare"
        private const val PREFS = "soulseek_share_prefs"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_FOLDER_URI = "folder_uri"
        private const val KEY_CONSENT = "share_consent"
        private const val MAX_INDEXED_FILES = 20_000
        private val AUDIO_EXTENSIONS = SoulseekSearchResult.AUDIO_EXTENSIONS
    }

    data class SharedFile(
        val folderPath: String,
        val fullPath: String,
        val name: String,
        val sizeBytes: Long,
        val extension: String,
        val uri: Uri,
        val bitrate: Int = 0,
        val durationSec: Int = 0,
        val sampleRate: Int = 0,
        val bitDepth: Int = 0,
    )

    data class ShareState(
        val enabled: Boolean = false,
        val consentAccepted: Boolean = false,
        val folderUri: String? = null,
        val folderName: String? = null,
        val folderCount: Int = 0,
        val fileCount: Int = 0,
        val indexing: Boolean = false,
        val metered: Boolean = false,
        val activeUploads: Int = 0,
        val lastError: String? = null,
    ) {
        val canServe: Boolean
            get() = enabled && consentAccepted && !metered && fileCount > 0
    }

    private val prefs: SharedPreferences by lazy {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(
        ShareState(
            enabled = prefs.getBoolean(KEY_ENABLED, false),
            consentAccepted = prefs.getBoolean(KEY_CONSENT, false),
            folderUri = prefs.getString(KEY_FOLDER_URI, null),
        )
    )
    val state: StateFlow<ShareState> = _state.asStateFlow()

    private val index = ConcurrentHashMap<String, SharedFile>()
    private val folders = ConcurrentHashMap<String, MutableList<SharedFile>>()
    private val pendingUploads = ConcurrentHashMap<Int, SharedFile>()
    private val activeSockets = ConcurrentHashMap<String, Socket>()

    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    init {
        refreshMeteredState()
        runCatching {
            connectivityManager?.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                    val metered = !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
                    applyMetered(metered)
                }

                override fun onLost(network: Network) {
                    applyMetered(true)
                }
            })
        }
        // 恢复上次的共享索引（不自动启用上传，只恢复目录与已授权状态）
        if (_state.value.enabled) {
            reindex()
        }
    }

    fun setConsentAccepted(accepted: Boolean) {
        prefs.edit().putBoolean(KEY_CONSENT, accepted).apply()
        _state.update { it.copy(consentAccepted = accepted) }
    }

    fun setSharedFolder(uri: Uri?) {
        prefs.edit().putString(KEY_FOLDER_URI, uri?.toString()).apply()
        index.clear()
        folders.clear()
        val displayName = uri?.let { runCatching { DocumentFile.fromTreeUri(context, it)?.name }.getOrNull() }
        _state.update {
            it.copy(
                folderUri = uri?.toString(),
                folderName = displayName,
                folderCount = 0,
                fileCount = 0,
            )
        }
        if (uri != null) reindex()
    }

    fun hasAccount(): Boolean = credentials.accountCredentials() != null

    /**
     * 开启/关闭共享。开启需要：授权说明 + 真实账号 + 已选目录。
     * 返回失败原因（null 表示成功）。
     */
    fun setEnabled(enabled: Boolean): String? {
        if (!enabled) {
            prefs.edit().putBoolean(KEY_ENABLED, false).apply()
            _state.update { it.copy(enabled = false, activeUploads = 0) }
            closeAllUploads()
            return null
        }
        if (!_state.value.consentAccepted) return "consent_required"
        if (!hasAccount()) return "account_required"
        if (_state.value.folderUri.isNullOrBlank()) return "folder_required"
        prefs.edit().putBoolean(KEY_ENABLED, true).apply()
        _state.update { it.copy(enabled = true, lastError = null) }
        reindex()
        return null
    }

    fun reindex() {
        val uri = _state.value.folderUri?.let(Uri::parse) ?: return
        if (_state.value.indexing) return
        _state.update { it.copy(indexing = true, lastError = null) }
        scope.launch {
            try {
                val root = DocumentFile.fromTreeUri(context, uri)
                if (root == null || !root.isDirectory) {
                    _state.update { it.copy(indexing = false, lastError = "folder_unreadable") }
                    return@launch
                }
                val newIndex = HashMap<String, SharedFile>()
                val newFolders = HashMap<String, MutableList<SharedFile>>()
                walk(root, root.name.orEmpty(), newIndex, newFolders)
                index.clear()
                index.putAll(newIndex)
                folders.clear()
                folders.putAll(newFolders)
                _state.update {
                    it.copy(
                        indexing = false,
                        folderName = root.name ?: it.folderName,
                        folderCount = newFolders.size,
                        fileCount = newIndex.size,
                    )
                }
                Timber.tag(TAG).i("Indexed ${newIndex.size} files in ${newFolders.size} folders")
            } catch (t: Throwable) {
                Timber.tag(TAG).w(t, "Failed to index shared folder")
                _state.update { it.copy(indexing = false, lastError = t.message) }
            }
        }
    }

    private fun walk(
        dir: DocumentFile,
        relative: String,
        out: MutableMap<String, SharedFile>,
        folderMap: MutableMap<String, MutableList<SharedFile>>,
    ) {
        if (out.size >= MAX_INDEXED_FILES) return
        val children = runCatching { dir.listFiles() }.getOrDefault(emptyArray())
        for (child in children) {
            if (out.size >= MAX_INDEXED_FILES) return
            val name = child.name.orEmpty()
            if (name.startsWith(".")) continue
            val childPath = if (relative.isBlank()) name else "$relative\\$name"
            if (child.isDirectory) {
                walk(child, childPath, out, folderMap)
            } else if (child.isFile) {
                val extension = name.substringAfterLast('.', "").lowercase()
                if (extension !in AUDIO_EXTENSIONS) continue
                val size = child.length()
                if (size <= 10_000L) continue
                val file = SharedFile(
                    folderPath = relative.ifBlank { "Shared" },
                    fullPath = childPath,
                    name = name,
                    sizeBytes = size,
                    extension = extension,
                    uri = child.uri,
                )
                out[childPath] = file
                folderMap.getOrPut(file.folderPath) { mutableListOf() }.add(file)
            }
        }
    }

    // ── 协议响应 ───────────────────────────────────────────────────

    /** 旧版 SharesResponse (peer code 5)。未启用共享时返回 null。 */
    fun buildSharesResponse(): ByteArray? {
        if (!_state.value.canServe) return null
        return SoulseekProtocol.writeFramedInt32Message(5) {
            writeInt(folders.size)
            folders.forEach { (folderPath, files) ->
                writeString(folderPath)
                writeInt(files.size)
                files.forEach { writeFileEntry(it) }
            }
        }
    }

    /** 目录浏览响应 (peer code 37)。[token] 为 null 表示旧版无 token 请求。 */
    fun buildFolderContentsResponse(folderPath: String, token: Int?): ByteArray? {
        if (!_state.value.canServe) return null
        val files = folders[folderPath] ?: return null
        return SoulseekProtocol.writeFramedInt32Message(37) {
            if (token != null) writeInt(token)
            writeString(folderPath)
            writeInt(files.size)
            files.forEach { writeFileEntry(it) }
        }
    }

    fun buildUserInfoResponse(): ByteArray? {
        if (!_state.value.canServe) return null
        return SoulseekProtocol.writeFramedInt32Message(16) {
            writeString("PixelPlay shared library")
            writeByte(0) // no picture
            writeInt(2) // upload slots
            writeInt(0) // queue size
            writeInt(2) // free slots
        }
    }

    fun buildPlaceInQueueResponse(filename: String): ByteArray? {
        if (!_state.value.canServe) return null
        if (index[filename] == null) return null
        return SoulseekProtocol.writeFramedInt32Message(44) {
            writeString(filename)
            writeInt(1)
        }
    }

    fun buildUploadDenied(filename: String, reason: String): ByteArray =
        SoulseekProtocol.writeFramedInt32Message(50) {
            writeString(filename)
            writeString(reason)
        }

    /**
     * 处理对方的下载请求（TransferRequest direction=0）。
     * 返回 true 表示允许；调用方需回复 TransferResponse，并登记 token。
     */
    fun allowUpload(peer: String, token: Int, filename: String): Boolean {
        if (!_state.value.canServe) return false
        if (_state.value.metered) {
            _state.update { it.copy(lastError = "metered_upload_blocked") }
            return false
        }
        val file = index[filename] ?: return false
        pendingUploads[token] = file
        return true
    }

    fun takePendingUpload(token: Int): SharedFile? = pendingUploads.remove(token)

    /** 把共享文件通过已建立的 F 连接发给下载者。 */
    suspend fun sendFile(socket: Socket, file: SharedFile, token: Int) = withContext(Dispatchers.IO) {
        try {
            socket.soTimeout = 60_000
            val input = socket.getInputStream()
            val out = socket.getOutputStream()
            // F 连接建立后，上传方先发 4 字节 token，再读下载方 8 字节 offset
            out.write(
                ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(token).array()
            )
            out.flush()
            val offsetBytes = ByteArray(8)
            if (!SoulseekProtocol.readFully(input, offsetBytes, 0, 8)) return@withContext
            val startOffset = ByteBuffer.wrap(offsetBytes).order(ByteOrder.LITTLE_ENDIAN).long
                .coerceAtLeast(0L)

            activeSockets[file.fullPath] = socket
            _state.update { it.copy(activeUploads = activeSockets.size) }

            val stream: InputStream = context.contentResolver.openInputStream(file.uri)
                ?: throw FileNotFoundException(file.uri.toString())
            stream.use { source ->
                var skipped = 0L
                while (skipped < startOffset) {
                    val skippedNow = source.skip(startOffset - skipped)
                    if (skippedNow <= 0) break
                    skipped += skippedNow
                }
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    if (!_state.value.canServe) break
                    val read = source.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    out.flush()
                }
            }
        } catch (t: Throwable) {
            Timber.tag(TAG).w(t, "Upload failed for ${file.name}")
        } finally {
            activeSockets.remove(file.fullPath)
            _state.update { it.copy(activeUploads = activeSockets.size) }
            runCatching { socket.close() }
        }
    }

    fun closeAllUploads() {
        activeSockets.values.forEach { runCatching { it.close() } }
        activeSockets.clear()
        pendingUploads.clear()
        _state.update { it.copy(activeUploads = 0) }
    }

    fun shareCounts(): Pair<Int, Int> {
        val state = _state.value
        return if (state.enabled) state.folderCount to state.fileCount else 0 to 0
    }

    private fun refreshMeteredState() {
        val caps = connectivityManager?.getNetworkCapabilities(connectivityManager.activeNetwork)
        val metered = caps == null || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        applyMetered(metered)
    }

    private fun applyMetered(metered: Boolean) {
        _state.update { it.copy(metered = metered) }
        if (metered && _state.value.activeUploads > 0) {
            // 计量网络：立即中止正在进行的上传（需求：流量下不得上传）
            closeAllUploads()
            _state.update { it.copy(lastError = "metered_upload_blocked") }
        }
    }

    private fun SlskWriter.writeFileEntry(file: SharedFile) {
        writeByte(1)
        writeString(file.fullPath)
        writeLong(file.sizeBytes)
        writeString(file.extension)
        writeInt(4)
        writeInt(SoulseekProtocol.ATTR_BITRATE); writeInt(file.bitrate)
        writeInt(SoulseekProtocol.ATTR_DURATION); writeInt(file.durationSec)
        writeInt(SoulseekProtocol.ATTR_SAMPLE_RATE); writeInt(file.sampleRate)
        writeInt(SoulseekProtocol.ATTR_BIT_DEPTH); writeInt(file.bitDepth)
    }
}
