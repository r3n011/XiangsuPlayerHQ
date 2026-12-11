package com.theveloper.pixelplay.data.bit

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

/** 计划步骤描述（模型输出）。 */
data class BitStepSpec(
    val title: String,
    val tool: String,
    val args: Map<String, Any?> = emptyMap()
)

/** 信封类型。 */
enum class BitEnvelopeKind {
    ANSWER,
    PLAN
}

/**
 * Bit 与模型之间的严格 JSON 协议信封。
 *
 * 支持 `{"type":"plan",...}` 与 `{"type":"answer",...}` 两种形态。
 */
data class BitEnvelope(
    val kind: BitEnvelopeKind,
    val text: String = "",
    val songs: List<BitSongRef> = emptyList(),
    val planTitle: String = "",
    val steps: List<BitStepSpec> = emptyList()
) {
    companion object {
        /** 解析模型输出；容忍 markdown 围栏、前后杂质、`action` 代替 `tool` 与截断 JSON。无法修补返回 null。 */
        fun parse(raw: String): BitEnvelope? {
            if (raw.isBlank()) return null
            val cleaned = normalize(raw)
            val element = runCatching { Json.parseToJsonElement(cleaned) }.getOrNull() ?: return null
            return parseObject(element as? JsonObject ?: return null)
        }

        private fun parseObject(obj: JsonObject): BitEnvelope? {
            val type = obj.string("type")?.lowercase().orEmpty()
            val text = obj.string("text") ?: obj.string("answer") ?: ""

            if (type == "plan" || obj["steps"] != null) {
                val steps = (obj["steps"] as? JsonArray).orEmpty().mapNotNull { item ->
                    val step = item as? JsonObject ?: return@mapNotNull null
                    val tool = step.string("tool") ?: step.string("action") ?: ""
                    if (tool.isBlank()) return@mapNotNull null
                    val title = step.string("title") ?: tool
                    val args = (step["args"] as? JsonObject)?.toAnyMap().orEmpty()
                    BitStepSpec(title = title, tool = tool, args = args)
                }
                if (steps.isEmpty()) return null
                val planTitle = obj.string("title") ?: "执行计划"
                return BitEnvelope(
                    kind = BitEnvelopeKind.PLAN,
                    text = text,
                    planTitle = planTitle,
                    steps = steps
                )
            }

            if (text.isBlank()) return null
            val songs = (obj["songs"] as? JsonArray).orEmpty().mapNotNull { item ->
                val song = item as? JsonObject ?: return@mapNotNull null
                val title = song.string("title") ?: return@mapNotNull null
                if (title.isBlank()) return@mapNotNull null
                BitSongRef(
                    id = song.string("id") ?: "",
                    title = title,
                    artist = song.string("artist") ?: "未知艺术家",
                    album = song.string("album") ?: "",
                    sourceId = song.string("sourceId") ?: "",
                    externalId = song.string("externalId") ?: "",
                    albumArtUri = song.string("albumArtUri") ?: song.string("cover"),
                    lyrics = song.string("lyrics")
                )
            }
            return BitEnvelope(kind = BitEnvelopeKind.ANSWER, text = text, songs = songs)
        }

        private fun JsonObject.string(key: String): String? =
            (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()
                ?.takeIf { it.isNotEmpty() }

        /** 去掉 markdown 围栏、剥离前缀杂质，并取最外层 JSON 对象。 */
        private fun normalize(raw: String): String {
            var text = stripFence(raw.trim())
            text = extractOutermostJsonObject(text) ?: text
            return fixIncompleteJson(text)
        }
    }
}

/** 从流式返回的不完整 JSON 中提取正在生成的 `text` / `answer` 字段，用于增量打字预览。 */
object BitStreamPreview {
    /** 返回已生成的可读文本；尚未出现目标字段时返回 null。 */
    fun display(partial: String): String? {
        val textToken = "\"text\""
        val answerToken = "\"answer\""
        val textIndex = partial.indexOf(textToken)
        val keyIndex: Int
        val keyLength: Int
        if (textIndex >= 0) {
            keyIndex = textIndex
            keyLength = textToken.length
        } else {
            val answerIndex = partial.indexOf(answerToken)
            if (answerIndex < 0) return null
            keyIndex = answerIndex
            keyLength = answerToken.length
        }
        val afterKey = partial.substring(keyIndex + keyLength)
        val colon = afterKey.indexOf(':').takeIf { it >= 0 } ?: return null
        val afterColon = afterKey.substring(colon + 1)
        val openQuote = afterColon.indexOf('"').takeIf { it >= 0 } ?: return null
        val body = afterColon.substring(openQuote + 1)

        val result = StringBuilder()
        var escaped = false
        var index = 0
        while (index < body.length) {
            val ch = body[index]
            if (escaped) {
                when (ch) {
                    'n' -> result.append('\n')
                    't' -> result.append('\t')
                    'r' -> result.append('\r')
                    '"' -> result.append('"')
                    '\\' -> result.append('\\')
                    '/' -> result.append('/')
                    'u' -> {
                        if (index + 4 < body.length) {
                            val hex = body.substring(index + 1, index + 5)
                            val code = hex.toIntOrNull(16)
                            if (code != null) {
                                result.append(code.toChar())
                                index += 4
                            }
                        }
                    }
                    else -> result.append(ch)
                }
                escaped = false
                index++
                continue
            }
            when (ch) {
                '\\' -> escaped = true
                '"' -> break
                else -> result.append(ch)
            }
            index++
        }
        return result.toString().takeIf { it.isNotEmpty() }
    }
}

/** 剥离 markdown ``` 围栏，返回围栏内内容（没有围栏时原样返回）。 */
internal fun stripFence(raw: String): String {
    val fence = raw.indexOf("```")
    if (fence < 0) return raw
    val firstNewline = raw.indexOf('\n', fence)
    if (firstNewline < 0) return raw
    val contentStart = firstNewline + 1
    val closing = raw.indexOf("```", contentStart)
    return if (closing >= 0) raw.substring(contentStart, closing) else raw.substring(contentStart)
}

/** 取最外层 `{...}`（忽略字符串内的括号）；不存在闭合时返回 null。 */
internal fun extractOutermostJsonObject(raw: String): String? = extractBalanced(raw, '{', '}')

/** 取最外层 `[...]`（忽略字符串内的括号）；不存在闭合时返回 null。 */
internal fun extractOutermostJsonArray(raw: String): String? = extractBalanced(raw, '[', ']')

private fun extractBalanced(raw: String, open: Char, close: Char): String? {
    val start = raw.indexOf(open)
    if (start < 0) return null
    var depth = 0
    var inString = false
    var escaped = false
    for (index in start until raw.length) {
        val ch = raw[index]
        if (inString) {
            when {
                escaped -> escaped = false
                ch == '\\' -> escaped = true
                ch == '"' -> inString = false
            }
            continue
        }
        when (ch) {
            '"' -> inString = true
            open -> depth++
            close -> {
                depth--
                if (depth == 0) return raw.substring(start, index + 1)
            }
        }
    }
    return null
}

/** 修补截断的 JSON：补全未闭合字符串、括号，并去掉悬空逗号。 */
internal fun fixIncompleteJson(raw: String): String {
    var text = raw.trim()
    if (text.isEmpty()) return text

    var inString = false
    var escaped = false
    val stack = ArrayDeque<Char>()
    for (ch in text) {
        if (inString) {
            when {
                escaped -> escaped = false
                ch == '\\' -> escaped = true
                ch == '"' -> inString = false
            }
            continue
        }
        when (ch) {
            '"' -> inString = true
            '{' -> stack.addLast('}')
            '[' -> stack.addLast(']')
            '}', ']' -> if (stack.isNotEmpty()) stack.removeLast()
        }
    }
    if (inString) text += "\""
    text = text.trimEnd().trimEnd(',')
    while (stack.isNotEmpty()) {
        text += stack.removeLast()
    }
    return text
}

/** 把 kotlinx JSON 值转换为工具层使用的 Any 结构。 */
internal fun JsonElement?.toAny(): Any? = when (this) {
    null, JsonNull -> null
    is JsonPrimitive -> when {
        isString -> content
        booleanOrNull != null -> booleanOrNull
        doubleOrNull != null -> doubleOrNull
        else -> content
    }
    is JsonArray -> map { it.toAny() }
    is JsonObject -> entries.associate { (key, value) -> key to value.toAny() }
}

/** 把 JSON 对象转换为参数 map。 */
internal fun JsonObject.toAnyMap(): Map<String, Any?> =
    entries.associate { (key, value) -> key to value.toAny() }
