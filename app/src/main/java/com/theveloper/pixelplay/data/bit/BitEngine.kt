package com.theveloper.pixelplay.data.bit

import com.theveloper.pixelplay.data.ai.AiOrchestrator
import com.theveloper.pixelplay.data.ai.AiSystemPromptType
import com.theveloper.pixelplay.data.ai.provider.AiProvider
import com.theveloper.pixelplay.data.preferences.AiPreferencesRepository
import com.theveloper.pixelplay.data.repository.MusicRepository
import com.theveloper.pixelplay.data.research.ResearchAiClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Bit 的推理与执行引擎。
 *
 * 循环结构为 **计划 → 执行 → 观察 → 再计划**，最多 [ROUND_LIMIT] 轮；
 * 只依赖协程与状态流，不依赖 Compose，可直接单测。
 */
@Singleton
class BitEngine @Inject constructor(
    private val session: BitSession,
    private val registry: BitActionRegistry,
    private val contextBuilder: BitContextBuilder,
    private val consentStore: BitConsentStore,
    private val aiOrchestrator: AiOrchestrator,
    private val aiPreferencesRepository: AiPreferencesRepository,
    private val researchAiClient: ResearchAiClient,
    private val musicRepository: MusicRepository
) {
    private companion object {
        /** 单次任务最大推理轮数。 */
        const val ROUND_LIMIT = 12

        /** 步骤预告停留（毫秒）。 */
        const val PREVIEW_DELAY_MS = 620L

        /** 聚光灯就位停留（毫秒）。 */
        const val SETTLE_DELAY_MS = 460L

        /** 页面切换后的转场等待（毫秒）。 */
        const val NAVIGATION_DELAY_MS = 780L

        /** 每一步结束后的结果停留（毫秒）。 */
        const val HOLD_DELAY_MS = 900L

        /** 流式增量合并窗口（毫秒）。 */
        const val STREAM_FLUSH_MS = 70L

        /** 生成温度。 */
        const val TEMPERATURE = 0.25f
    }

    /** 执行舞台回调，默认空实现；UI 层直接赋值注入。 */
    var stageController: BitStageController
        get() = session.stageController
        set(value) {
            session.bindStageController(value)
        }

    init {
        session.bindRunner(::run)
    }

    /** 执行一次用户请求。 */
    suspend fun run(userInput: String) {
        session.appendUserMessage(userInput)
        try {
            val consent = consentStore.snapshot()
            if (!consent.agentGranted) {
                val messageId = session.beginAssistantMessage()
                showConsentCard(
                    messageId,
                    "Bit 还没有获得调用 App 功能的授权。完成授权后我才能帮你操作播放、曲库与插件。",
                    listOf(
                        BitCardAction(title = "去授权", routeKey = "bit_consent"),
                        BitCardAction(title = "先看看能力", routeKey = "bit_consent")
                    )
                )
                return
            }

            val messageId = session.beginAssistantMessage()

            if (!consent.aiGranted) {
                showConsentCard(
                    messageId,
                    "Bit 需要复用「像素播放器 AI」里配置的服务（Gemini / DeepSeek / MiMo 等，或活动额度）才能思考和回答。是否允许？",
                    listOf(
                        BitCardAction(title = "同意并继续", routeKey = "grantAI"),
                        BitCardAction(title = "去配置 AI", routeKey = "ai_integration")
                    )
                )
                return
            }

            if (!isAiAvailable()) {
                showConsentCard(
                    messageId,
                    "Bit 需要复用「像素播放器 AI」里配置的服务才能思考和回答。当前没有可用的 Provider 或 API Key。",
                    listOf(
                        BitCardAction(title = "去配置 AI", routeKey = "ai_integration"),
                        BitCardAction(title = "了解活动额度", routeKey = "research")
                    )
                )
                return
            }

            registry.reload()
            val systemPrompt = contextBuilder.systemPrompt(registry.promptCatalog())

            val observations = ArrayList<String>()
            var answered = false
            var formatRetries = 0

            for (round in 0 until ROUND_LIMIT) {
                if (!currentCoroutineContext().isActive) {
                    finishStopped(messageId)
                    return
                }
                session.setTaskState(
                    if (round == 0) BitTaskState.THINKING else BitTaskState.RUNNING
                )

                val userPrompt = buildUserPrompt(userInput, observations)
                val previewCardId = session.appendCard(
                    BitCard.text("", streaming = true),
                    messageId
                )

                val raw = try {
                    streamRound(systemPrompt, userPrompt, messageId, previewCardId)
                } catch (cancelled: CancellationException) {
                    session.removeCard(previewCardId, messageId)
                    throw cancelled
                } catch (error: Exception) {
                    session.removeCard(previewCardId, messageId)
                    failMessage(messageId, errorText(error))
                    return
                }

                if (!currentCoroutineContext().isActive) {
                    session.removeCard(previewCardId, messageId)
                    finishStopped(messageId)
                    return
                }

                val envelope = BitEnvelope.parse(raw)
                if (envelope == null) {
                    val trimmed = raw.trim()
                    if (trimmed.startsWith("{") || trimmed.isEmpty()) {
                        if (formatRetries < 1) {
                            formatRetries += 1
                            session.removeCard(previewCardId, messageId)
                            observations.add(
                                "上一次输出不是合法 JSON。请只输出一个 JSON 对象，不要任何解释或代码围栏。"
                            )
                            continue
                        }
                        session.removeCard(previewCardId, messageId)
                        failMessage(messageId, "Bit 的返回格式无法识别，请换个说法再试一次。")
                    } else {
                        session.mutateCard(previewCardId, messageId) { card ->
                            card.copy(kind = BitCardKind.TEXT, text = trimmed, isStreaming = false)
                        }
                        session.setMessageState(BitMessageState.DONE, messageId)
                        session.setTaskState(BitTaskState.FINISHED)
                    }
                    return
                }

                when (envelope.kind) {
                    BitEnvelopeKind.ANSWER -> {
                        session.mutateCard(previewCardId, messageId) { card ->
                            card.copy(
                                kind = BitCardKind.TEXT,
                                text = envelope.text,
                                isStreaming = false
                            )
                        }
                        val answerSongs = BitSongResolver.normalized(
                            envelope.songs,
                            musicRepository
                        )
                        if (answerSongs.isNotEmpty() && !session.containsSongsCard(messageId)) {
                            session.appendCard(BitCard.songs(answerSongs), messageId)
                        }
                        session.setMessageState(BitMessageState.DONE, messageId)
                        session.setTaskState(BitTaskState.FINISHED)
                        answered = true
                    }

                    BitEnvelopeKind.PLAN -> {
                        session.removeCard(previewCardId, messageId)
                        val executedAll = executePlan(envelope, messageId, observations)
                        if (!executedAll) return
                    }
                }

                if (answered) break
            }

            if (!answered) {
                val summary = if (observations.isEmpty()) {
                    "这次没有完成任何操作，可以换个更具体的说法再试一次。"
                } else {
                    "任务已执行以下步骤：\n" + observations.joinToString("\n")
                }
                session.appendCard(BitCard.summary(summary), messageId)
                session.setMessageState(BitMessageState.DONE, messageId)
                session.setTaskState(
                    if (observations.isEmpty()) BitTaskState.FAILED else BitTaskState.FINISHED
                )
            }

            session.setRunningStep(0, 0, "")
            session.notifyCompletion()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            session.setTaskState(BitTaskState.FAILED)
            session.setRunningStep(0, 0, "")
            session.notifyCompletion()
        } finally {
            stageController.endTask()
        }
    }

    // ── 流式生成 ──────────────────────────────────────────────────────

    private suspend fun streamRound(
        systemPrompt: String,
        userPrompt: String,
        messageId: String,
        previewCardId: String
    ): String {
        val buffer = StringBuilder()
        var lastFlush = 0L
        aiOrchestrator.generateContentStream(
            prompt = userPrompt,
            type = AiSystemPromptType.GENERAL,
            temperature = TEMPERATURE,
            context = systemPrompt
        ).collect { chunk ->
            buffer.append(chunk)
            val now = System.currentTimeMillis()
            if (now - lastFlush >= STREAM_FLUSH_MS) {
                lastFlush = now
                BitStreamPreview.display(buffer.toString())?.let { preview ->
                    session.updateStreamingText(preview, previewCardId, messageId)
                }
            }
        }
        BitStreamPreview.display(buffer.toString())?.let { preview ->
            session.updateStreamingText(preview, previewCardId, messageId)
        }
        return buffer.toString()
    }

    // ── 执行计划 ──────────────────────────────────────────────────────

    /** 返回 false 表示任务被中断。 */
    private suspend fun executePlan(
        envelope: BitEnvelope,
        messageId: String,
        observations: MutableList<String>
    ): Boolean {
        val specs = envelope.steps
        val steps = specs.map { spec ->
            BitPlanStep(
                title = spec.title,
                toolId = spec.tool,
                argsSummary = summarizeArgs(spec.args)
            )
        }
        val planCardId = session.appendCard(
            BitCard.plan(steps, envelope.planTitle),
            messageId
        )
        session.setTaskState(BitTaskState.RUNNING)
        stageController.beginTask()

        for ((index, spec) in specs.withIndex()) {
            if (!currentCoroutineContext().isActive) {
                session.interruptRemainingSteps(planCardId, messageId, index)
                return false
            }

            val action = registry.action(spec.tool)

            // ① 预告：先在 HUD 上亮出这一步要做什么
            session.setRunningStep(index + 1, specs.size, spec.title)
            stageController.previewStep(
                index + 1,
                specs.size,
                spec.title,
                spec.tool,
                action?.focusAnchorId
            )
            delay(PREVIEW_DELAY_MS)

            // ② 进入执行态：聚光灯亮起，计划卡标记为执行中
            session.mutateCard(planCardId, messageId) { card ->
                card.copy(
                    steps = card.steps.mapIndexed { stepIndex, step ->
                        if (stepIndex == index) step.copy(state = BitStepState.RUNNING) else step
                    }
                )
            }
            stageController.beginStep(
                index + 1,
                specs.size,
                spec.title,
                spec.tool,
                action?.focusAnchorId
            )
            delay(SETTLE_DELAY_MS)

            val step = steps[index]
            try {
                if (action == null) {
                    throw BitActionError.Unavailable("未注册的动作 ${spec.tool}")
                }
                val result = registry.perform(spec.tool, spec.args)

                observations.add("步骤 ${index + 1}「${spec.title}」(${spec.tool}) 成功：${result.summary}")
                updateStepState(messageId, planCardId, index) {
                    it.copy(state = BitStepState.DONE)
                }
                stageController.finishStep(BitStepState.DONE)

                val toolCard = BitCard.tool(step.copy(state = BitStepState.DONE)).copy(
                    toolResult = result.summary,
                    toolState = BitStepState.DONE
                )
                session.appendCard(toolCard, messageId)

                val resultSongs = BitSongResolver.normalized(result.songs, musicRepository)
                if (resultSongs.isNotEmpty()) {
                    session.appendCard(BitCard.songs(resultSongs, "操作结果"), messageId)
                }

                // 页面切换类动作：等转场结束，让用户看清页面真的变了
                if (action.requiresVisibleUi) {
                    delay(NAVIGATION_DELAY_MS)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val reason = errorText(error)
                observations.add(
                    "步骤 ${index + 1}「${spec.title}」(${spec.tool}) 失败：$reason。" +
                        "可以修正参数或换一种方式重试一次。"
                )
                updateStepState(messageId, planCardId, index) {
                    it.copy(state = BitStepState.FAILED, error = reason)
                }
                stageController.finishStep(BitStepState.FAILED)

                val toolCard = BitCard.tool(step.copy(state = BitStepState.FAILED)).copy(
                    toolResult = reason,
                    toolState = BitStepState.FAILED
                )
                session.appendCard(toolCard, messageId)
            }

            // ③ 结果停留：让已完成状态看得清，再进入下一步
            delay(HOLD_DELAY_MS)
        }

        session.setRunningStep(0, 0, "")
        stageController.markSummarizing()
        return true
    }

    private fun updateStepState(
        messageId: String,
        planCardId: String,
        index: Int,
        transform: (BitPlanStep) -> BitPlanStep
    ) {
        session.mutateCard(planCardId, messageId) { card ->
            card.copy(
                steps = card.steps.mapIndexed { stepIndex, step ->
                    if (stepIndex == index) transform(step) else step
                }
            )
        }
    }

    // ── 提示词 ────────────────────────────────────────────────────────

    private suspend fun buildUserPrompt(
        userInput: String,
        observations: List<String>
    ): String = """
        ## 当前 App 状态
        ${contextBuilder.stateSnapshot()}

        ## 历史对话
        ${contextBuilder.historyText(session.state.value.messages)}

        ## 本次任务已执行步骤
        ${contextBuilder.progressText(observations)}

        ## 用户请求
        $userInput
    """.trimIndent()

    // ── 收口 ──────────────────────────────────────────────────────────

    private fun showConsentCard(
        messageId: String,
        text: String,
        actions: List<BitCardAction>
    ) {
        session.appendCard(BitCard.confirm(text, actions), messageId)
        session.setMessageState(BitMessageState.DONE, messageId)
        session.setTaskState(BitTaskState.IDLE)
        session.notifyCompletion()
    }

    private fun failMessage(messageId: String, reason: String) {
        session.appendCard(BitCard.error(reason), messageId)
        session.setMessageState(BitMessageState.FAILED, messageId)
        session.setTaskState(BitTaskState.FAILED)
        session.setRunningStep(0, 0, "")
        session.notifyCompletion()
    }

    private fun finishStopped(messageId: String) {
        if (session.state.value.taskState == BitTaskState.STOPPED) return
        session.setMessageState(BitMessageState.STOPPED, messageId)
        session.setTaskState(BitTaskState.STOPPED)
        session.setRunningStep(0, 0, "")
        session.notifyCompletion()
    }

    // ── 工具 ──────────────────────────────────────────────────────────

    private fun summarizeArgs(args: Map<String, Any?>): String {
        if (args.isEmpty()) return "无参数"
        return args.entries.sortedBy { it.key }.joinToString(" · ") { (key, value) ->
            val text = value?.toString().orEmpty()
            val clipped = if (text.length > 24) text.take(24) + "…" else text
            "$key=$clipped"
        }
    }

    private suspend fun isAiAvailable(): Boolean {
        if (researchAiClient.isProxyAvailable()) return true
        val provider = AiProvider.fromString(aiPreferencesRepository.aiProvider.first())
        return aiPreferencesRepository.getApiKey(provider).first().isNotBlank()
    }

    private fun errorText(error: Throwable): String = when (error) {
        is BitActionError -> error.message ?: "执行失败"
        else -> error.message ?: error.javaClass.simpleName
    }
}
