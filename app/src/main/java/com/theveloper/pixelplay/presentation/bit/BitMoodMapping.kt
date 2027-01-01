package com.theveloper.pixelplay.presentation.bit

import com.theveloper.pixelplay.data.bit.BitTaskState
import com.theveloper.pixelplay.ui.components.BitMood

/**
 * Bit 拟人动作映射：让首页入口、对话舞台和全屏执行层统一根据任务/工具显示
 * 放大镜搜索（SEARCHING）、笔记本电脑打字（TYPING）、扫描、思考等动作。
 */
fun bitMoodForSession(
    taskState: BitTaskState,
    inputText: String,
    runningStepTitle: String,
    isListening: Boolean = false,
    isPlaying: Boolean = false,
    danceEnabled: Boolean = false,
): BitMood {
    if (isListening) return BitMood.LISTENING
    return when (taskState) {
        BitTaskState.THINKING ->
            if (bitLooksLikeSearchText(inputText)) BitMood.SEARCHING else BitMood.THINKING

        BitTaskState.RUNNING ->
            bitMoodForTool(toolId = "", title = runningStepTitle)

        BitTaskState.FINISHED -> BitMood.HAPPY
        BitTaskState.STOPPED, BitTaskState.FAILED -> BitMood.IDLE
        BitTaskState.IDLE -> when {
            isPlaying && danceEnabled -> BitMood.DANCING
            isPlaying -> BitMood.GROOVE
            else -> BitMood.IDLE
        }
    }
}

fun bitMoodForTool(
    toolId: String,
    title: String,
    failed: Boolean = false,
    summarizing: Boolean = false,
): BitMood {
    if (failed) return BitMood.IDLE
    if (summarizing) return BitMood.THINKING
    val id = toolId.trim()
    val label = title.trim()
    if (bitLooksLikeSearchText(label) ||
        id.startsWith("library.search") ||
        id.startsWith("search.") ||
        id == "ai.recommend"
    ) {
        return BitMood.SEARCHING
    }
    if (bitIsTypingTool(id) || bitLooksLikeTypingText(label)) {
        return BitMood.TYPING
    }
    return when {
        id.startsWith("ai.") -> BitMood.THINKING
        id.isBlank() && label.isBlank() -> BitMood.SCANNING
        else -> BitMood.SCANNING
    }
}

fun bitLooksLikeSearchText(text: String?): Boolean {
    val value = text?.trim().orEmpty()
    if (value.isEmpty()) return false
    return value.contains("搜", ignoreCase = true) ||
        value.contains("找", ignoreCase = true) ||
        value.contains("查", ignoreCase = true) ||
        value.contains("检索", ignoreCase = true) ||
        value.contains("相似", ignoreCase = true) ||
        value.contains("推荐", ignoreCase = true) ||
        value.contains("search", ignoreCase = true) ||
        value.contains("find", ignoreCase = true)
}

private fun bitIsTypingTool(id: String): Boolean {
    if (id.isBlank()) return false
    return when {
        id == "library.toggleFavorite" -> true
        id == "playback.setVolume" || id == "playback.setMode" || id == "playback.sleepTimer" -> true
        id.startsWith("queue.") && id != "queue.read" -> true
        id.startsWith("playlist.") && id != "playlist.open" -> true
        id.startsWith("settings.") && id != "settings.open" -> true
        id.startsWith("ui.set") -> true
        else -> false
    }
}

private fun bitLooksLikeTypingText(text: String): Boolean {
    if (text.isBlank()) return false
    val keywords = listOf(
        "队列", "歌单", "设置", "收藏", "音量", "倍速", "定时", "睡眠",
        "模式", "字体", "主题", "保存", "创建", "新建", "添加", "加入",
        "移除", "清空", "调整", "排序", "改名", "重命名", "删除", "编辑",
        "启用", "停用", "切换", "设置"
    )
    return keywords.any { text.contains(it) }
}
