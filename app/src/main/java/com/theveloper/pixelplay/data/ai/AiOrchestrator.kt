package com.theveloper.pixelplay.data.ai


import com.theveloper.pixelplay.data.ai.provider.AiClientFactory
import com.theveloper.pixelplay.data.ai.provider.AiProvider
import com.theveloper.pixelplay.data.ai.provider.AiStreamChunk
import com.theveloper.pixelplay.data.database.AiCacheDao
import com.theveloper.pixelplay.data.database.AiCacheEntity
import com.theveloper.pixelplay.data.preferences.AiPreferencesRepository
import com.theveloper.pixelplay.data.database.AiUsageDao
import com.theveloper.pixelplay.data.database.AiUsageEntity
import com.theveloper.pixelplay.data.research.ResearchApiException
import com.theveloper.pixelplay.data.research.toUserMessage
import com.theveloper.pixelplay.di.AppScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import timber.log.Timber
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AiOrchestrator @Inject constructor(
    private val preferencesRepo: AiPreferencesRepository,
    private val clientFactory: AiClientFactory,
    private val cacheDao: AiCacheDao,
    private val usageDao: AiUsageDao,
    private val promptEngine: AiSystemPromptEngine,
    // 听歌数据研究计划：参与且额度充足时聊天优先走活动代理，失败回落用户自填 Key
    private val researchAiClient: com.theveloper.pixelplay.data.research.ResearchAiClient,
    @AppScope private val appScope: CoroutineScope
) {
    // Cooldown timer: Provider -> Expiry Timestamp
    private val providerCooldowns = mutableMapOf<AiProvider, Long>()
    private val COOLDOWN_DURATION_MS = 1000L * 60 * 5 // 5 minutes

    // Cache TTL: 30 minutes — prevents stale results from being served indefinitely
    private val CACHE_TTL_MS = 1000L * 60 * 30

    // Request timeout: 60 seconds max per provider attempt
    private val REQUEST_TIMEOUT_MS = 60_000L

    private fun String.sha256(): String {
        return MessageDigest.getInstance("SHA-256")
            .digest(this.toByteArray())
            .joinToString("") { "%02x".format(it) }
    }

    private suspend fun getBasePersona(provider: AiProvider): String {
        return preferencesRepo.getSystemPrompt(provider).first()
            .ifBlank { AiPreferencesRepository.DEFAULT_SYSTEM_PROMPT }
    }

    private suspend fun getApiKey(provider: AiProvider): String {
        return preferencesRepo.getApiKey(provider).first()
    }

    private suspend fun getBaseUrl(provider: AiProvider): String {
        return if (provider.hasConfigurableUrl) preferencesRepo.getBaseUrl(provider).first() else ""
    }

    private suspend fun getModel(provider: AiProvider): String {
        return preferencesRepo.getModel(provider).first()
    }

    private suspend fun setModel(provider: AiProvider, model: String) {
        preferencesRepo.setModel(provider, model)
    }

    private suspend fun generateWithRecovery(
        provider: AiProvider,
        apiKey: String,
        systemPrompt: String,
        prompt: String,
        temperature: Float
    ): String {
        val client = clientFactory.createClient(provider, apiKey, getBaseUrl(provider))
        val requestedModel = getModel(provider).ifBlank { client.getDefaultModel() }

        return try {
            // Wrap in timeout to prevent hanging requests
            withTimeout(REQUEST_TIMEOUT_MS) {
                client.generateContent(
                    requestedModel,
                    systemPrompt,
                    prompt,
                    temperature
                )
            }
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            throw com.theveloper.pixelplay.data.ai.provider.AiProviderSupport.createException(
                providerName = provider.displayName,
                statusCode = null,
                transportMessage = "Request timed out after ${REQUEST_TIMEOUT_MS / 1000}s. The model may be overloaded.",
                responseBody = null,
                requestedModel = requestedModel
            )
        } catch (e: Exception) {
            val failure = com.theveloper.pixelplay.data.ai.provider.AiProviderSupport.wrapThrowable(
                provider.displayName,
                e,
                requestedModel
            )

            val recoveredModel = recoverModelIfNeeded(
                provider = provider,
                apiKey = apiKey,
                requestedModel = requestedModel,
                client = client,
                failure = failure
            ) ?: throw failure

            // Retry with recovered model (also with timeout)
            withTimeout(REQUEST_TIMEOUT_MS) {
                client.generateContent(
                    recoveredModel,
                    systemPrompt,
                    prompt,
                    temperature
                )
            }
        }
    }

    private suspend fun recoverModelIfNeeded(
        provider: AiProvider,
        apiKey: String,
        requestedModel: String,
        client: com.theveloper.pixelplay.data.ai.provider.AiClient,
        failure: com.theveloper.pixelplay.data.ai.provider.AiProviderException
    ): String? {
        if (!failure.isModelUnavailable()) return null

        val availableModels = runCatching { client.getAvailableModels(apiKey) }.getOrDefault(emptyList())
        val recoveredModel = com.theveloper.pixelplay.data.ai.provider.AiProviderSupport.selectRecoveryModel(
            currentModel = requestedModel,
            defaultModel = client.getDefaultModel(),
            availableModels = availableModels
        ) ?: return null

        setModel(provider, recoveredModel)
        return recoveredModel
    }

    suspend fun generateContent(
        prompt: String,
        type: AiSystemPromptType = AiSystemPromptType.GENERAL,
        temperature: Float = 0.7f,
        context: String = ""
    ): String {
        // Dynamic temperature adjustment if default value is used
        val resolvedTemperature = if (temperature == 0.7f) {
            when (type) {
                // AI Optimization: Use low temperature for high-precision metadata to prevent hallucinations
                AiSystemPromptType.METADATA -> 0.1f
                AiSystemPromptType.MOOD_ANALYSIS -> 0.2f
                // AI Optimization: Moderate temperature for tags to allow creative yet relevant descriptors
                AiSystemPromptType.TAGGING -> 0.4f
                // AI Optimization: Balanced temperature for playlists to ensure variety without losing cohesion
                AiSystemPromptType.PLAYLIST, AiSystemPromptType.DAILY_MIX -> 0.6f
                AiSystemPromptType.PLAYLIST_EVALUATION -> 0.4f
                AiSystemPromptType.PERSONA -> 0.85f
                AiSystemPromptType.GENERAL -> 0.7f
            }
        } else temperature

        // Determine chain based on user preference
        val userProviderStr = preferencesRepo.aiProvider.first()
        val userProvider = AiProvider.fromString(userProviderStr)

        // Generate combined prompt for hashing and execution
        val basePersona = getBasePersona(userProvider)
        val combinedSystemPrompt = promptEngine.buildPrompt(basePersona, type, context)
        
        // Cache entry is valid for a specific prompt + system instruction + provider
        val hash = (userProvider.name + combinedSystemPrompt + prompt).sha256()

        // Check cache with TTL — don't serve stale results
        cacheDao.getCache(hash)?.let { cached ->
            val age = System.currentTimeMillis() - cached.timestamp
            if (age < CACHE_TTL_MS) {
                return cached.responseJson
            }
            // Cache expired — proceed with fresh generation
        }

        // ── 听歌数据研究计划：活动额度代理优先（参与且额度充足时） ──
        // 失败（含上游不可用/额度外错误）静默回落用户自填 Key 链，不打断生成；
        // 但若用户没配自填 Key，则把代理失败的真实原因抛出（不再是误导性的 no api key）。
        var proxyFailure: ResearchApiException? = null
        if (researchAiClient.isProxyAvailable()) {
            try {
                val proxyPersona = getBasePersona(userProvider)
                val proxySystemPrompt = promptEngine.buildPrompt(proxyPersona, type, context)
                val proxyResponse = researchAiClient.generateContent(
                    systemPrompt = proxySystemPrompt,
                    prompt = prompt,
                    temperature = resolvedTemperature
                )
                if (proxyResponse.isNotBlank()) {
                    cacheDao.insert(
                        AiCacheEntity(
                            promptHash = hash,
                            responseJson = proxyResponse,
                            timestamp = System.currentTimeMillis()
                        )
                    )
                    return proxyResponse
                }
            } catch (e: ResearchApiException) {
                proxyFailure = e
                Timber.tag("AiOrchestrator").w(e, "Research proxy rejected (code=%s), falling back", e.code)
            } catch (e: Exception) {
                Timber.tag("AiOrchestrator").w(e, "Research proxy failed, falling back to user providers")
            }
        }

        val providersToTry = com.theveloper.pixelplay.data.ai.provider.AiProviderSupport.buildProviderChain(userProvider)
        val failedProviders = mutableListOf<String>()
        val now = System.currentTimeMillis()
        
        for (provider in providersToTry) {
            // Skip if in cooldown
            val cooldownExpiry = providerCooldowns[provider] ?: 0L
            if (now < cooldownExpiry) {
                failedProviders.add("${provider.name}: on cooldown (${((cooldownExpiry - now) / 1000)}s remaining)")
                continue
            }

            try {
                val apiKey = getApiKey(provider)
                if (apiKey.isBlank()) {
                    failedProviders.add("${provider.name}: no API key configured")
                    continue
                }

                // Use the shared base persona but specialized type rules for each provider in the chain
                val providerPersona = getBasePersona(provider)
                val finalSystemPrompt = promptEngine.buildPrompt(providerPersona, type, context)

                val response = generateWithRecovery(
                    provider = provider,
                    apiKey = apiKey,
                    systemPrompt = finalSystemPrompt,
                    prompt = prompt,
                    temperature = resolvedTemperature
                )

                // Validate response is not empty
                if (response.isBlank()) {
                    failedProviders.add("${provider.name}: returned empty response")
                    continue
                }

                // Low-maintenance usage tracking using highly accurate proportional estimation bounds (4 chars ~ 1 token)
                // Models with "thinking" or "reasoning" generally output 2-3x internal tokens for complex generation
                val isThinkingModel = finalSystemPrompt.contains("think", true) || provider.name.contains("reasoning", true)
                val estimatedPromptTokens = (finalSystemPrompt.length + prompt.length) / 4
                val estimatedOutputTokens = response.length / 4
                val estimatedThoughtTokens = if (isThinkingModel) (estimatedOutputTokens * 1.5).toInt() else 0

                appScope.launch {
                    runCatching {
                        usageDao.insertUsage(
                            AiUsageEntity(
                                timestamp = now,
                                provider = provider.displayName,
                                model = provider.name,
                                promptType = type.name,
                                promptTokens = estimatedPromptTokens,
                                outputTokens = estimatedOutputTokens,
                                thoughtTokens = estimatedThoughtTokens
                            )
                        )
                    }.onFailure { error ->
                        Timber.tag("AiOrchestrator").e(error, "Failed to persist AI usage")
                    }
                }

                cacheDao.insert(AiCacheEntity(promptHash = hash, responseJson = response, timestamp = System.currentTimeMillis()))
                return response
            } catch (e: Exception) {
                // AI Optimization: Robust failover logic—if one provider fails, we log and try the next in the chain
                val failure = com.theveloper.pixelplay.data.ai.provider.AiProviderSupport.wrapThrowable(provider.displayName, e)
                Timber.tag("AiOrchestrator").w(e, "Provider ${provider.name} failed: ${failure.message}")
                failedProviders.add("${provider.name}: ${failure.message ?: "Unknown error"}")
                // Trigger cooldown only on provider-level outages and account problems.
                if (failure.shouldCooldown()) {
                    providerCooldowns[provider] = now + COOLDOWN_DURATION_MS
                }
            }
        }
        
        // AI Integration: Bubble up a detailed, user-friendly error if all providers fail
        val errorMessage = when {
            failedProviders.all { it.contains("no API key") } && proxyFailure != null ->
                // 参与活动但没配自填 Key：展示代理的真实失败原因（待激活/额度用完/上游不可用）
                proxyFailure.toUserMessage()

            failedProviders.all { it.contains("no API key") } ->
                "No API key configured. Go to Settings → AI Integration to set up your API key."

            failedProviders.all { it.contains("cooldown") } ->
                "All AI providers are on cooldown after recent errors. Wait a few minutes and try again."

            failedProviders.size == 1 ->
                "AI generation failed: ${failedProviders.first()}"

            else ->
                "AI generation failed after trying ${failedProviders.size} providers:\n${failedProviders.joinToString("\n• ", prefix = "• ")}"
        }

        Timber.tag("AiOrchestrator").e("All providers failed. Details: %s", failedProviders.joinToString(" | "))
        throw Exception(errorMessage)
    }

    /** 与 generateContent 相同的温度映射（抽取为独立辅助，供流式方法复用，不触碰原逻辑） */
    private fun resolveTemperature(type: AiSystemPromptType, temperature: Float): Float {
        if (temperature != 0.7f) return temperature
        return when (type) {
            AiSystemPromptType.METADATA -> 0.1f
            AiSystemPromptType.MOOD_ANALYSIS -> 0.2f
            AiSystemPromptType.TAGGING -> 0.4f
            AiSystemPromptType.PLAYLIST, AiSystemPromptType.DAILY_MIX -> 0.6f
            AiSystemPromptType.PLAYLIST_EVALUATION -> 0.4f
            AiSystemPromptType.PERSONA -> 0.85f
            AiSystemPromptType.GENERAL -> 0.7f
        }
    }

    /**
     * 流式生成内容。按用户优先级逐一尝试 provider，命中可用 provider 后返回其增量
     * [Flow]。流式响应不走缓存（实时性优先）。
     */
    suspend fun generateContentStream(
        prompt: String,
        type: AiSystemPromptType = AiSystemPromptType.GENERAL,
        temperature: Float = 0.7f,
        context: String = ""
    ): Flow<String> {
        val resolvedTemperature = resolveTemperature(type, temperature)
        val userProviderStr = preferencesRepo.aiProvider.first()
        val userProvider = AiProvider.fromString(userProviderStr)

        // ── 活动额度代理优先（失败回落用户 Key 链） ──
        var proxyFailure: ResearchApiException? = null
        if (researchAiClient.isProxyAvailable()) {
            try {
                val proxyPersona = getBasePersona(userProvider)
                val proxySystemPrompt = promptEngine.buildPrompt(proxyPersona, type, context)
                return researchAiClient.generateContentStream(
                    systemPrompt = proxySystemPrompt,
                    prompt = prompt,
                    temperature = resolvedTemperature
                ).map { it.text }
            } catch (e: ResearchApiException) {
                proxyFailure = e
                Timber.tag("AiOrchestrator").w(e, "Research proxy stream rejected (code=%s)", e.code)
            } catch (e: Exception) {
                Timber.tag("AiOrchestrator").w(e, "Research proxy stream failed, falling back")
            }
        }

        val providersToTry = com.theveloper.pixelplay.data.ai.provider.AiProviderSupport.buildProviderChain(userProvider)
        val failedProviders = mutableListOf<String>()

        for (provider in providersToTry) {
            val apiKey = getApiKey(provider)
            if (apiKey.isBlank()) {
                failedProviders.add("${provider.name}: no API key configured")
                continue
            }
            val providerPersona = getBasePersona(provider)
            val finalSystemPrompt = promptEngine.buildPrompt(providerPersona, type, context)
            val client = clientFactory.createClient(provider, apiKey, getBaseUrl(provider))
            val requestedModel = getModel(provider).ifBlank { client.getDefaultModel() }
            return client.generateContentStream(
                requestedModel,
                finalSystemPrompt,
                prompt,
                resolvedTemperature
            )
        }

        throw Exception(
            if (failedProviders.all { it.contains("no API key") } && proxyFailure != null)
                proxyFailure.toUserMessage()
            else if (failedProviders.all { it.contains("no API key") })
                "No API key configured. Go to Settings → AI Integration to set up your API key."
            else
                "AI generation failed after trying ${failedProviders.size} providers:\n${failedProviders.joinToString("\n• ", prefix = "• ")}"
        )
    }

    /**
     * 带思考/推理内容区分的流式生成。与 [generateContentStream] 相同的主 provider 链
     * 逻辑，但每个增量都标注是模型思考还是正式回答（[AiStreamChunk.isThinking]）。
     * 流式响应不走缓存（实时性优先）。
     */
    suspend fun generateContentStreamWithReasoning(
        prompt: String,
        type: AiSystemPromptType = AiSystemPromptType.GENERAL,
        temperature: Float = 0.7f,
        context: String = ""
    ): Flow<AiStreamChunk> {
        val resolvedTemperature = resolveTemperature(type, temperature)
        val userProviderStr = preferencesRepo.aiProvider.first()
        val userProvider = AiProvider.fromString(userProviderStr)

        // ── 活动额度代理优先（失败回落用户 Key 链） ──
        var proxyFailure: ResearchApiException? = null
        if (researchAiClient.isProxyAvailable()) {
            try {
                val proxyPersona = getBasePersona(userProvider)
                val proxySystemPrompt = promptEngine.buildPrompt(proxyPersona, type, context)
                return researchAiClient.generateContentStream(
                    systemPrompt = proxySystemPrompt,
                    prompt = prompt,
                    temperature = resolvedTemperature
                )
            } catch (e: ResearchApiException) {
                proxyFailure = e
                Timber.tag("AiOrchestrator").w(e, "Research proxy reasoning stream rejected (code=%s)", e.code)
            } catch (e: Exception) {
                Timber.tag("AiOrchestrator").w(e, "Research proxy reasoning stream failed, falling back")
            }
        }

        val providersToTry = com.theveloper.pixelplay.data.ai.provider.AiProviderSupport.buildProviderChain(userProvider)
        val failedProviders = mutableListOf<String>()

        for (provider in providersToTry) {
            val apiKey = getApiKey(provider)
            if (apiKey.isBlank()) {
                failedProviders.add("${provider.name}: no API key configured")
                continue
            }
            val providerPersona = getBasePersona(provider)
            val finalSystemPrompt = promptEngine.buildPrompt(providerPersona, type, context)
            val client = clientFactory.createClient(provider, apiKey, getBaseUrl(provider))
            val requestedModel = getModel(provider).ifBlank { client.getDefaultModel() }
            return client.generateContentStreamWithReasoning(
                requestedModel,
                finalSystemPrompt,
                prompt,
                resolvedTemperature
            )
        }

        throw Exception(
            if (failedProviders.all { it.contains("no API key") } && proxyFailure != null)
                proxyFailure.toUserMessage()
            else if (failedProviders.all { it.contains("no API key") })
                "No API key configured. Go to Settings → AI Integration to set up your API key."
            else
                "AI generation failed after trying ${failedProviders.size} providers:\n${failedProviders.joinToString("\n• ", prefix = "• ")}"
        )
    }

    /**
     * 只使用用户配置的主 provider 生成内容，不尝试 fallback。
     * 适用于 AI 陪伴等低延迟场景。
     */
    suspend fun generateWithPrimaryProvider(
        prompt: String,
        type: AiSystemPromptType = AiSystemPromptType.GENERAL,
        temperature: Float = 0.7f,
        timeoutMs: Long = 15_000L
    ): String {
        val userProviderStr = preferencesRepo.aiProvider.first()
        val userProvider = AiProvider.fromString(userProviderStr)
        val apiKey = getApiKey(userProvider)
        if (apiKey.isBlank()) throw Exception("No API key for ${userProvider.displayName}")

        val persona = getBasePersona(userProvider)
        val systemPrompt = promptEngine.buildPrompt(persona, type, "")

        return withTimeout(timeoutMs) {
            generateWithRecovery(
                provider = userProvider,
                apiKey = apiKey,
                systemPrompt = systemPrompt,
                prompt = prompt,
                temperature = temperature
            )
        }
    }
}
