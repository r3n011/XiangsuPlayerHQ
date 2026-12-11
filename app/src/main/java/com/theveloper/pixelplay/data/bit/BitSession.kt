package com.theveloper.pixelplay.data.bit

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** Bit 会话完整状态，Compose 可直接 collect。 */
data class BitSessionState(
    val messages: List<BitMessage> = emptyList(),
    val taskState: BitTaskState = BitTaskState.IDLE,
    /** 当前执行到第几步（从 1 开始，0 表示未开始）。 */
    val runningStepIndex: Int = 0,
    val runningStepCount: Int = 0,
    val runningStepTitle: String = "",
    /** 输入框草稿（对话页双向绑定）。 */
    val inputText: String = "",
    /** 本次任务是否因为进入屏幕操控模式而自动收起了对话页。 */
    val didHideForStage: Boolean = false
) {
    /** 任务是否正在占用 Bit。 */
    val isBusy: Boolean
        get() = taskState.isBusy

    /** 是否存在对话。 */
    val hasConversation: Boolean
        get() = messages.isNotEmpty()

    /** 首页入口卡的状态摘要。 */
    val statusSummary: String
        get() = when (taskState) {
            BitTaskState.IDLE -> if (hasConversation) "继续和 Bit 对话" else "让 Bit 帮你找歌、建歌单、控播放"
            BitTaskState.THINKING -> "正在理解你的需求…"
            BitTaskState.RUNNING -> if (runningStepCount > 0) {
                "正在执行 · 第 $runningStepIndex/$runningStepCount 步"
            } else {
                "正在执行…"
            }
            BitTaskState.FINISHED -> "任务已完成"
            BitTaskState.STOPPED -> "已停止"
            BitTaskState.FAILED -> "执行失败，点击查看"
        }
}

/** Bit 任务事件，UI 层消费（例如任务完成后弹提示）。 */
sealed interface BitSessionEvent {
    /** 任务结束。 */
    data class TaskCompleted(
        val taskState: BitTaskState,
        val messageId: String?
    ) : BitSessionEvent
}

/**
 * Bit 会话状态：消息流、任务状态、当前步骤与流式更新。
 *
 * 全 App 唯一；首页入口卡与对话页共享同一份 [state]。
 * 会话会异步持久化到 [BitSessionStore]（重启可恢复），消息过长时本地压缩为摘要卡。
 */
@OptIn(FlowPreview::class)
@Singleton
class BitSession @Inject constructor(
    private val sessionStore: BitSessionStore
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _state = MutableStateFlow(BitSessionState())

    /** 会话状态流。 */
    val state: StateFlow<BitSessionState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<BitSessionEvent>(extraBufferCapacity = 4)

    /** 任务事件流。 */
    val events: SharedFlow<BitSessionEvent> = _events.asSharedFlow()

    private companion object {
        /** 状态变化到落盘的防抖间隔（毫秒）。 */
        const val PERSIST_DEBOUNCE_MS = 500L
    }

    init {
        // 异步恢复，不阻塞首帧；读取失败时保持空会话。
        scope.launch { restoreFromStore() }
        // 任意状态变化后 debounce 落盘，流式文本更新不会每帧写磁盘。
        scope.launch {
            _state
                .drop(1)
                .debounce(PERSIST_DEBOUNCE_MS)
                .collect { persist(it) }
        }
    }

    @Volatile
    private var job: Job? = null

    @Volatile
    private var runner: (suspend (String) -> Unit)? = null

    @Volatile
    private var currentMessageId: String? = null

    /** 执行舞台回调，由 [BitEngine] 注入。 */
    @Volatile
    var stageController: BitStageController = BitStageController.Noop

    /** 绑定引擎执行器；由 [BitEngine] 初始化时调用。 */
    fun bindRunner(runner: suspend (String) -> Unit) {
        this.runner = runner
    }

    /** 绑定执行舞台回调。 */
    fun bindStageController(controller: BitStageController) {
        stageController = controller
    }

    /** 更新输入框草稿。 */
    fun updateInput(text: String) {
        _state.update { it.copy(inputText = text) }
    }

    /** 发起任务：把文本交给引擎执行。 */
    fun send(text: String? = null) {
        val content = (text ?: _state.value.inputText).trim()
        if (content.isEmpty() || _state.value.taskState.isBusy) return
        val engineRunner = runner ?: return
        _state.update { it.copy(inputText = "", taskState = BitTaskState.THINKING) }
        job = scope.launch {
            try {
                engineRunner(content)
            } finally {
                job = null
            }
        }
    }

    /** 随时打断：取消任务树，已执行的状态不回滚。 */
    fun stop() {
        if (!_state.value.taskState.isBusy && job == null) return
        job?.cancel()
        job = null
        stageController.endTask()
        _state.update { snapshot ->
            snapshot.copy(
                taskState = BitTaskState.STOPPED,
                runningStepIndex = 0,
                runningStepCount = 0,
                runningStepTitle = "",
                messages = snapshot.messages.map { message ->
                    if (message.state != BitMessageState.STREAMING) return@map message
                    message.copy(
                        state = BitMessageState.STOPPED,
                        cards = message.cards.map { card ->
                            if (card.kind != BitCardKind.PLAN) return@map card
                            card.copy(
                                steps = card.steps.map { step ->
                                    if (step.state == BitStepState.PENDING ||
                                        step.state == BitStepState.RUNNING
                                    ) {
                                        step.copy(state = BitStepState.INTERRUPTED)
                                    } else {
                                        step
                                    }
                                }
                            )
                        }
                    )
                }
            )
        }
        _events.tryEmit(BitSessionEvent.TaskCompleted(BitTaskState.STOPPED, currentMessageId))
    }

    /** 清空对话（同时清空持久化会话）。 */
    fun clearConversation() {
        stop()
        currentMessageId = null
        _state.value = BitSessionState()
        scope.launch { sessionStore.clear() }
    }

    // ── 持久化 ────────────────────────────────────────────────────────

    /** 恢复上次会话；消息非空（用户已开始新对话）时跳过。 */
    private suspend fun restoreFromStore() {
        val snapshot = sessionStore.load() ?: return
        _state.update { current ->
            if (current.messages.isNotEmpty()) return@update current
            val busy = snapshot.taskState.isBusy
            current.copy(
                messages = snapshot.messages,
                taskState = if (busy) BitTaskState.IDLE else snapshot.taskState,
                runningStepIndex = if (busy) 0 else snapshot.runningStepIndex,
                runningStepCount = if (busy) 0 else snapshot.runningStepCount,
                runningStepTitle = snapshot.runningStepTitle
            )
        }
    }

    /** 压缩超长上下文并落盘；空会话时改为清除持久化。 */
    private suspend fun persist(snapshot: BitSessionState) {
        // 任务执行中不压缩，避免把正在引用的计划卡从消息列表里移走。
        val compressed = if (snapshot.taskState.isBusy) {
            snapshot.messages
        } else {
            BitContextCompressor.compress(snapshot.messages)
        }
        if (compressed !== snapshot.messages) {
            _state.update { it.copy(messages = compressed) }
        }
        val latest = _state.value
        if (latest.messages.isEmpty()) {
            sessionStore.clear()
            return
        }
        sessionStore.save(
            BitSessionSnapshot(
                messages = latest.messages,
                taskState = latest.taskState,
                runningStepIndex = latest.runningStepIndex,
                runningStepCount = latest.runningStepCount,
                runningStepTitle = latest.runningStepTitle,
                savedAt = System.currentTimeMillis()
            )
        )
    }

    // ── 引擎内部：状态 ────────────────────────────────────────────────

    /** 设置任务状态。 */
    fun setTaskState(state: BitTaskState) {
        _state.update { it.copy(taskState = state) }
    }

    /** 标记对话页因进入执行态而收起。 */
    fun markHiddenForStage() {
        _state.update { it.copy(didHideForStage = true) }
    }

    /** 任务结束时发出完成事件；`didHideForStage` 复位。 */
    fun notifyCompletion() {
        val snapshot = _state.value
        _state.update { it.copy(didHideForStage = false) }
        _events.tryEmit(
            BitSessionEvent.TaskCompleted(snapshot.taskState, currentMessageId)
        )
    }

    /** 更新当前步骤进度。 */
    fun setRunningStep(index: Int, count: Int, title: String) {
        _state.update {
            it.copy(
                runningStepIndex = index,
                runningStepCount = count,
                runningStepTitle = title
            )
        }
    }

    // ── 引擎内部：消息与卡片 ──────────────────────────────────────────

    /** 追加一条用户消息并返回 id。 */
    fun appendUserMessage(text: String): String {
        val message = BitMessage.user(text)
        _state.update { it.copy(messages = it.messages + message) }
        return message.id
    }

    /** 新建一条助手消息并返回 id。 */
    fun beginAssistantMessage(): String {
        val message = BitMessage(
            role = BitRole.ASSISTANT,
            cards = emptyList(),
            state = BitMessageState.STREAMING
        )
        currentMessageId = message.id
        _state.update { it.copy(messages = it.messages + message) }
        return message.id
    }

    /** 追加卡片，返回卡片 id。 */
    fun appendCard(card: BitCard, messageId: String): String {
        updateMessage(messageId) { it.copy(cards = it.cards + card) }
        return card.id
    }

    /** 移除卡片。 */
    fun removeCard(cardId: String, messageId: String) {
        updateMessage(messageId) { message ->
            message.copy(cards = message.cards.filterNot { it.id == cardId })
        }
    }

    /** 原地修改卡片。 */
    fun mutateCard(cardId: String, messageId: String, transform: (BitCard) -> BitCard) {
        updateMessage(messageId) { message ->
            message.copy(
                cards = message.cards.map { card ->
                    if (card.id == cardId) transform(card) else card
                }
            )
        }
    }

    /** 设置消息状态。 */
    fun setMessageState(state: BitMessageState, messageId: String) {
        updateMessage(messageId) { it.copy(state = state) }
    }

    /** 流式文本更新（带重复过滤）。 */
    fun updateStreamingText(text: String, cardId: String, messageId: String) {
        mutateCard(cardId, messageId) { card ->
            if (card.text == text) card else card.copy(text = text, isStreaming = true)
        }
    }

    /** 该消息里是否已经展示过歌曲卡。 */
    fun containsSongsCard(messageId: String): Boolean {
        val message = _state.value.messages.firstOrNull { it.id == messageId } ?: return false
        return message.cards.any { it.kind == BitCardKind.SONGS }
    }

    /** 把从 [index] 起的未执行步骤标记为已中断。 */
    fun interruptRemainingSteps(planCardId: String, messageId: String, fromIndex: Int) {
        mutateCard(planCardId, messageId) { card ->
            card.copy(
                steps = card.steps.mapIndexed { index, step ->
                    if (index >= fromIndex &&
                        (step.state == BitStepState.PENDING || step.state == BitStepState.RUNNING)
                    ) {
                        step.copy(state = BitStepState.INTERRUPTED)
                    } else {
                        step
                    }
                }
            )
        }
    }

    private inline fun updateMessage(messageId: String, transform: (BitMessage) -> BitMessage) {
        _state.update { snapshot ->
            val index = snapshot.messages.indexOfFirst { it.id == messageId }
            if (index < 0) return@update snapshot
            val updated = snapshot.messages.toMutableList()
            updated[index] = transform(updated[index])
            snapshot.copy(messages = updated)
        }
    }
}
