package com.theveloper.pixelplay.data.bit

/** 工具分类。 */
enum class BitActionCategory(val displayName: String) {
    PLAYBACK("播放控制"),
    QUEUE("播放队列"),
    LIBRARY("曲库"),
    PLAYLIST("歌单"),
    SEARCH("搜索"),
    NAVIGATION("界面导航"),
    UI("界面操作"),
    SETTINGS("设置"),
    PLUGIN("插件能力"),
    AI("AI"),
    SYSTEM("系统")
}

/** 参数类型。 */
enum class BitParamType {
    STRING,
    INT,
    DOUBLE,
    BOOL,
    STRING_ARRAY,
    /** 枚举值，取值见 [BitParam.options]。 */
    OPTION
}

/** 参数声明。 */
data class BitParam(
    val name: String,
    val type: BitParamType,
    val required: Boolean,
    val description: String,
    val options: List<String> = emptyList()
) {
    /** 生成给模型的参数说明片段。 */
    val promptLine: String
        get() {
            val typeText = if (type == BitParamType.OPTION) {
                options.joinToString("|")
            } else {
                type.name.lowercase()
            }
            return "$name:$typeText${if (required) "" else "?"} $description"
        }
}

/** 工具调用入参：对原始参数做类型安全读取。 */
class BitActionInput(val raw: Map<String, Any?>) {

    /** 读取字符串；空串视为 null。 */
    fun string(key: String): String? {
        val value = when (val item = raw[key]) {
            is String -> item
            is Number -> item.toString()
            is Boolean -> item.toString()
            else -> null
        }
        return value?.trim()?.takeIf { it.isNotEmpty() }
    }

    /** 读取必填字符串，缺失时抛 [BitActionError.MissingParam]。 */
    fun requiredString(key: String): String =
        string(key) ?: throw BitActionError.MissingParam(key)

    /** 读取整数。 */
    fun int(key: String): Int? = when (val item = raw[key]) {
        is Int -> item
        is Long -> item.toInt()
        is Double -> item.toInt()
        is Float -> item.toInt()
        is Number -> item.toInt()
        is String -> item.trim().toIntOrNull()
        else -> null
    }

    /** 读取小数。 */
    fun double(key: String): Double? = when (val item = raw[key]) {
        is Double -> item
        is Float -> item.toDouble()
        is Int -> item.toDouble()
        is Long -> item.toDouble()
        is Number -> item.toDouble()
        is String -> item.trim().toDoubleOrNull()
        else -> null
    }

    /** 读取布尔。 */
    fun bool(key: String): Boolean? = when (val item = raw[key]) {
        is Boolean -> item
        is Number -> item.toInt() != 0
        is String -> when (item.trim().lowercase()) {
            "true", "1", "yes" -> true
            "false", "0", "no" -> false
            else -> null
        }
        else -> null
    }

    /** 读取字符串数组；单个字符串会被包装成单元素数组。 */
    fun strings(key: String): List<String>? = when (val item = raw[key]) {
        is List<*> -> item.mapNotNull { it?.toString()?.trim()?.takeIf { text -> text.isNotEmpty() } }
        is String -> item.trim().takeIf { it.isNotEmpty() }?.let { listOf(it) }
        else -> null
    }

    /** 给卡片展示的扁平参数描述。 */
    val flatDescription: String
        get() {
            if (raw.isEmpty()) return "无参数"
            return raw.entries
                .sortedBy { it.key }
                .joinToString(" · ") { (key, value) -> "$key=${value ?: ""}" }
        }
}

/** 工具执行结果：回填给模型，并可追加歌曲或卡片。 */
data class BitActionResult(
    val summary: String,
    val songs: List<BitSongRef> = emptyList(),
    val cards: List<BitCard> = emptyList()
)

/** 工具执行错误。 */
sealed class BitActionError(message: String) : Exception(message) {
    /** 缺少必填参数。 */
    class MissingParam(val name: String) : BitActionError("缺少参数 $name")

    /** 参数非法。 */
    class InvalidParam(val name: String, reason: String) : BitActionError("参数 $name 无效：$reason")

    /** 当前环境不可用。 */
    class Unavailable(reason: String) : BitActionError("当前不可用：$reason")

    /** 执行失败。 */
    class Failed(reason: String) : BitActionError("执行失败：$reason")
}

/** 一个可被 Bit 调用的 App 动作。 */
data class BitAction(
    val id: String,
    val title: String,
    /** 给模型看的能力说明（何时使用、会产生什么效果）。 */
    val detail: String,
    val category: BitActionCategory,
    val params: List<BitParam> = emptyList(),
    /** 对应界面控件的聚焦锚点（可选）。 */
    val focusAnchorId: String? = null,
    /** 执行前是否需要界面处于可见位置。 */
    val requiresVisibleUi: Boolean = false,
    val executor: suspend (BitActionInput) -> BitActionResult
) {
    /** 校验入参：必填项与枚举取值。 */
    fun validate(raw: Map<String, Any?>) {
        val input = BitActionInput(raw)
        for (param in params) {
            when (param.type) {
                BitParamType.STRING, BitParamType.OPTION -> {
                    val value = input.string(param.name)
                    if (value == null) {
                        if (param.required) throw BitActionError.MissingParam(param.name)
                        continue
                    }
                    if (param.type == BitParamType.OPTION && value !in param.options) {
                        throw BitActionError.InvalidParam(
                            param.name,
                            "应为 ${param.options.joinToString("/")}"
                        )
                    }
                }
                BitParamType.INT -> if (param.required && input.int(param.name) == null) {
                    throw BitActionError.MissingParam(param.name)
                }
                BitParamType.DOUBLE -> if (param.required && input.double(param.name) == null) {
                    throw BitActionError.MissingParam(param.name)
                }
                BitParamType.BOOL -> if (param.required && input.bool(param.name) == null) {
                    throw BitActionError.MissingParam(param.name)
                }
                BitParamType.STRING_ARRAY -> if (param.required && input.strings(param.name) == null) {
                    throw BitActionError.MissingParam(param.name)
                }
            }
        }
    }

    /** 生成给模型的单行工具说明。 */
    fun promptLine(index: Int): String {
        val paramText = if (params.isEmpty()) {
            ""
        } else {
            " 参数{" + params.joinToString("; ") { it.promptLine } + "}"
        }
        return "$index. $id — $title：$detail$paramText"
    }
}

/** 动态工具来源；插件等扩展模块通过实现该接口接入。 */
interface BitActionProvider {
    /** 当前可用的动作；每次组装提示词时重新拉取。 */
    suspend fun actions(): List<BitAction>
}
