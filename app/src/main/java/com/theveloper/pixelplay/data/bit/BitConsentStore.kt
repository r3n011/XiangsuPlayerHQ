package com.theveloper.pixelplay.data.bit

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** Bit 授权状态快照。 */
data class BitConsentState(
    val agentGranted: Boolean = false,
    val aiGranted: Boolean = false,
    val grantedAt: Long? = null,
    val agreementVersion: Int = 0
) {
    /** 两项授权是否都已具备。 */
    val isFullyAuthorized: Boolean
        get() = agentGranted && aiGranted

    /** 只授权了 Agent 能力但未授权 AI 配置。 */
    val needsAiGrant: Boolean
        get() = agentGranted && !aiGranted
}

/**
 * Bit 的双授权存储。
 *
 * 1. `agentGranted`：允许 Bit 调用 App 内的功能（播放、曲库、导航、插件等）。
 * 2. `aiGranted`：允许 Bit 使用「像素播放器 AI」的配置发起模型请求。
 *
 * 协议版本变化后旧授权自动失效，需要重新确认。
 */
@Singleton
class BitConsentStore @Inject constructor(
    private val dataStore: DataStore<Preferences>
) {
    companion object {
        /** 协议版本：协议文本更新后递增。 */
        const val AGREEMENT_VERSION = 1

        private val AGENT_GRANTED = booleanPreferencesKey("bit_agent_granted")
        private val AI_GRANTED = booleanPreferencesKey("bit_ai_granted")
        private val GRANTED_AT = longPreferencesKey("bit_granted_at")
        private val AGREEMENT_VERSION_KEY = intPreferencesKey("bit_agreement_version")
    }

    /** 授权状态流，Compose 可直接 collect。 */
    val state: Flow<BitConsentState> = dataStore.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map { preferences ->
            val storedVersion = preferences[AGREEMENT_VERSION_KEY] ?: 0
            val matched = storedVersion == AGREEMENT_VERSION
            BitConsentState(
                agentGranted = matched && preferences[AGENT_GRANTED] == true,
                aiGranted = matched && preferences[AI_GRANTED] == true,
                grantedAt = preferences[GRANTED_AT],
                agreementVersion = storedVersion
            )
        }

    /** 读取一次当前授权状态。 */
    suspend fun snapshot(): BitConsentState = state.first()

    /** 同时授予两项权限。 */
    suspend fun grantAll() {
        val now = System.currentTimeMillis()
        dataStore.edit { preferences ->
            preferences[AGENT_GRANTED] = true
            preferences[AI_GRANTED] = true
            preferences[GRANTED_AT] = now
            preferences[AGREEMENT_VERSION_KEY] = AGREEMENT_VERSION
        }
    }

    /** 单独补授 AI 配置使用权（保留已有 Agent 授权）。 */
    suspend fun grantAi() {
        val now = System.currentTimeMillis()
        dataStore.edit { preferences ->
            preferences[AI_GRANTED] = true
            if (preferences[GRANTED_AT] == null) preferences[GRANTED_AT] = now
            preferences[AGREEMENT_VERSION_KEY] = AGREEMENT_VERSION
        }
    }

    /** 单独授予或撤销 App 功能授权（保留 AI 授权）。 */
    suspend fun setAgentGranted(granted: Boolean) {
        val now = System.currentTimeMillis()
        dataStore.edit { preferences ->
            val matched = preferences[AGREEMENT_VERSION_KEY] == AGREEMENT_VERSION
            if (!matched) {
                preferences[AGENT_GRANTED] = false
                preferences[AI_GRANTED] = false
                preferences.remove(GRANTED_AT)
            }
            preferences[AGREEMENT_VERSION_KEY] = AGREEMENT_VERSION
            preferences[AGENT_GRANTED] = granted
            val ai = if (matched) preferences[AI_GRANTED] == true else false
            if (granted || ai) {
                if (preferences[GRANTED_AT] == null) preferences[GRANTED_AT] = now
            } else {
                preferences.remove(GRANTED_AT)
            }
        }
    }

    /** 单独授予或撤销 AI 配置使用权（保留 App 功能授权）。 */
    suspend fun setAiGranted(granted: Boolean) {
        val now = System.currentTimeMillis()
        dataStore.edit { preferences ->
            val matched = preferences[AGREEMENT_VERSION_KEY] == AGREEMENT_VERSION
            if (!matched) {
                preferences[AGENT_GRANTED] = false
                preferences[AI_GRANTED] = false
                preferences.remove(GRANTED_AT)
            }
            preferences[AGREEMENT_VERSION_KEY] = AGREEMENT_VERSION
            preferences[AI_GRANTED] = granted
            val agent = if (matched) preferences[AGENT_GRANTED] == true else false
            if (granted || agent) {
                if (preferences[GRANTED_AT] == null) preferences[GRANTED_AT] = now
            } else {
                preferences.remove(GRANTED_AT)
            }
        }
    }

    /** 撤销全部授权：Bit 回到未授权态。 */
    suspend fun revokeAll() {
        dataStore.edit { preferences ->
            preferences[AGENT_GRANTED] = false
            preferences[AI_GRANTED] = false
            preferences.remove(GRANTED_AT)
        }
    }

    /** 撤销 AI 配置使用权，保留 Agent 能力。 */
    suspend fun revokeAi() {
        dataStore.edit { preferences ->
            preferences[AI_GRANTED] = false
        }
    }
}
