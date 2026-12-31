package com.theveloper.pixelplay.data.ai.ondevice

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/** 端侧 AI 任务的类型 */
enum class AiTaskType { DOWNLOAD, SEPARATION }

/**
 * 一个正在跑的端侧 AI 任务在通知里的样子。
 * 文案由发起方（[ModelManager] / 分离引擎）生成好放进来，服务层只负责展示。
 */
data class AiTaskInfo(
    val id: String,
    val type: AiTaskType,
    val title: String,
    val text: String,
    /** 0..1；总长未知时为 -1 */
    val progress: Float,
)

/**
 * 端侧 AI「正在跑什么」的唯一登记处。
 *
 * 前台服务 [com.theveloper.pixelplay.data.service.ai.AiTaskService] 只看这里：
 * 列表非空就保持前台通知并跟随进度刷新，清空就自己退出。
 * 发起方先登记再启动服务，避免服务起来时看到空列表立刻自杀。
 */
@Singleton
class AiTaskCenter @Inject constructor() {

    private val _tasks = MutableStateFlow<Map<String, AiTaskInfo>>(emptyMap())
    val tasks: StateFlow<Map<String, AiTaskInfo>> = _tasks.asStateFlow()

    fun upsert(task: AiTaskInfo) {
        _tasks.update { it + (task.id to task) }
    }

    fun update(id: String, transform: (AiTaskInfo?) -> AiTaskInfo?) {
        _tasks.update { current ->
            val next = transform(current[id])
            if (next == null) current - id else current + (id to next)
        }
    }

    fun remove(id: String) {
        _tasks.update { it - id }
    }
}
