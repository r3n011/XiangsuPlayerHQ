package com.theveloper.pixelplay.data.bit

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Bit 会话的可持久化快照。
 *
 * 计划步骤保存在消息卡片的 `steps` 里，因此消息列表 + 任务状态即可完整还原会话。
 */
@Serializable
data class BitSessionSnapshot(
    val messages: List<BitMessage> = emptyList(),
    val taskState: BitTaskState = BitTaskState.IDLE,
    val runningStepIndex: Int = 0,
    val runningStepCount: Int = 0,
    val runningStepTitle: String = "",
    val savedAt: Long = 0L
)

/**
 * Bit 会话的本地存储。
 *
 * 复用 `Context.dataStore`（UserPreferencesRepository 的 "settings" DataStore），
 * 只新增一个字符串 key，不额外创建 DataStore 文件。所有读写失败都以「空会话」兜底。
 */
@Singleton
class BitSessionStore @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    private val json: Json
) {
    companion object {
        /** 消息条数超过该值时触发本地上下文压缩。 */
        const val COMPRESS_THRESHOLD = 40

        /** 压缩后保留的最近消息条数。 */
        const val KEEP_RECENT = 12

        private val SESSION_SNAPSHOT = stringPreferencesKey("bit_session_snapshot")
    }

    /** 读取持久化会话；不存在或解析失败时返回 null。 */
    suspend fun load(): BitSessionSnapshot? {
        val raw = runCatching {
            dataStore.data
                .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
                .map { it[SESSION_SNAPSHOT] }
                .first()
        }.getOrNull() ?: return null
        return runCatching {
            json.decodeFromString(BitSessionSnapshot.serializer(), raw)
        }.getOrNull()?.let { snapshot ->
            snapshot.copy(messages = BitContextCompressor.sanitize(snapshot.messages))
        }
    }

    /** 写入会话快照；失败时静默忽略（下次状态变化会重试）。 */
    suspend fun save(snapshot: BitSessionSnapshot) {
        runCatching {
            val raw = json.encodeToString(BitSessionSnapshot.serializer(), snapshot)
            dataStore.edit { it[SESSION_SNAPSHOT] = raw }
        }
    }

    /** 清空持久化会话。 */
    suspend fun clear() {
        runCatching {
            dataStore.edit { it.remove(SESSION_SNAPSHOT) }
        }
    }
}

/**
 * 本地上下文压缩：不调用模型，按规则把最早的消息折叠成一条摘要卡。
 *
 * - 仅在消息数超过 [BitSessionStore.COMPRESS_THRESHOLD] 时触发；
 * - 保留最近 [BitSessionStore.KEEP_RECENT] 条，其余折叠为一条 SUMMARY 卡；
 * - 摘要包含用户请求、执行过的工具名与结果要点。
 */
object BitContextCompressor {

    fun compress(messages: List<BitMessage>): List<BitMessage> {
        if (messages.size <= BitSessionStore.COMPRESS_THRESHOLD) return messages
        val recentCount = BitSessionStore.KEEP_RECENT.coerceAtMost(messages.size)
        val older = messages.dropLast(recentCount)
        val recent = messages.takeLast(recentCount)
        if (older.isEmpty()) return messages
        val summaryMessage = BitMessage(
            role = BitRole.SYSTEM,
            cards = listOf(BitCard.summary(buildSummary(older))),
            state = BitMessageState.DONE
        )
        return listOf(summaryMessage) + recent
    }

    /** 恢复时把「流式中」残留态归一，避免重启后卡在未完成的流式消息。 */
    fun sanitize(messages: List<BitMessage>): List<BitMessage> = messages.map { message ->
        if (message.state != BitMessageState.STREAMING) return@map message
        message.copy(
            state = BitMessageState.DONE,
            cards = message.cards.map { card ->
                if (card.isStreaming) card.copy(isStreaming = false) else card
            }
        )
    }

    private fun buildSummary(older: List<BitMessage>): String {
        val requests = older
            .filter { it.role == BitRole.USER }
            .flatMap { message ->
                message.cards
                    .filter { it.kind == BitCardKind.TEXT }
                    .mapNotNull { it.text?.trim()?.takeIf { value -> value.isNotEmpty() } }
            }
            .distinct()
        val tools = older
            .flatMap { it.cards }
            .filter { it.kind == BitCardKind.TOOL }
            .mapNotNull { card ->
                card.toolId?.takeIf { it.isNotBlank() }
                    ?: card.toolTitle?.takeIf { it.isNotBlank() }
            }
            .distinct()
        val results = older
            .flatMap { it.cards }
            .filter { it.kind == BitCardKind.TOOL }
            .mapNotNull { it.toolResult?.trim()?.takeIf { value -> value.isNotEmpty() } }
            .distinct()

        val builder = StringBuilder()
        builder.append("此前 ").append(older.size).append(" 条消息已压缩为摘要。")
        if (requests.isNotEmpty()) {
            builder.append("\n用户请求：").append(requests.joinToString("；").take(240))
        }
        if (tools.isNotEmpty()) {
            builder.append("\n执行工具：").append(tools.joinToString("、").take(180))
        }
        if (results.isNotEmpty()) {
            builder.append("\n结果要点：").append(results.joinToString("；").take(300))
        }
        return builder.toString()
    }
}
