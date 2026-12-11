package com.theveloper.pixelplay.data.backup.module

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.gson.Gson
import com.theveloper.pixelplay.data.ai.provider.AiProvider
import com.theveloper.pixelplay.data.backup.model.BackupSection
import com.theveloper.pixelplay.data.backup.model.CookieEntry
import com.theveloper.pixelplay.data.backup.model.CredentialsPayload
import com.theveloper.pixelplay.data.backup.model.ModuleRestoreReport
import com.theveloper.pixelplay.data.backup.model.PasswordEntry
import com.theveloper.pixelplay.data.backup.model.ResearchCredentialEntry
import com.theveloper.pixelplay.data.backup.model.RestoreMode
import com.theveloper.pixelplay.data.backup.model.TokenEntry
import com.theveloper.pixelplay.data.research.ResearchAuthStore
import com.theveloper.pixelplay.di.BackupGson
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * credentials：AI Key、三端/酷狗 Cookie、研究计划 license/signKey、WebDAV/NAS/
 * Jellyfin/Navidrome/Soulseek/Telegram 密码。
 *
 * 读取时优先 EncryptedSharedPreferences（真正解密），失败才回退 `*_plain`。
 * 恢复只覆盖非空字段，绝不主动清空本机凭据。
 */
@Singleton
class CredentialsModuleHandler @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    private val researchAuthStore: ResearchAuthStore,
    @ApplicationContext private val context: android.content.Context,
    @BackupGson private val gson: Gson
) : BackupModuleHandler {

    override val section = BackupSection.CREDENTIALS
    private val secrets = SecretPrefs(context)

    override suspend fun export(): String = withContext(Dispatchers.IO) {
        val prefs = dataStore.data.first()
        val aiKeys = linkedMapOf<String, String>()
        AiProvider.entries.forEach { provider ->
            val key = provider.name.lowercase()
            val value = prefs[stringPreferencesKey("${key}_api_key")]
            if (!value.isNullOrBlank()) aiKeys[key] = value
        }
        prefs[stringPreferencesKey("ai_mimo_api_key")]?.takeIf { it.isNotBlank() }?.let { aiKeys["mimo"] = it }

        val netease = secrets.readWithFallback("netease_prefs", "netease_prefs_plain")
        val qq = secrets.readWithFallback("qqmusic_prefs", "qqmusic_prefs_plain")
        val bili = secrets.readWithFallback("bilibili_prefs", "bilibili_prefs_plain")
        val kugou = secrets.readWithFallback("kugou_prefs", "kugou_prefs_fallback")
        val jellyfin = secrets.readWithFallback("jellyfin_prefs", "jellyfin_prefs_plain")
        val navidrome = secrets.readWithFallback("navidrome_prefs", "navidrome_prefs_plain")
        val soulseek = secrets.readWithFallback("soulseek_prefs", "soulseek_prefs_fallback")

        val kugouCookie = buildString {
            kugou["kugou_token"]?.takeIf { it.isNotBlank() }?.let { append("token=").append(it) }
            kugou["kugou_userid"]?.takeIf { it.isNotBlank() }?.let {
                if (isNotEmpty()) append("; ")
                append("userid=").append(it)
            }
        }

        val payload = CredentialsPayload(
            aiKeys = aiKeys,
            netease = CookieEntry(cookies = netease["netease_cookies"].orEmpty()),
            qqmusic = CookieEntry(cookies = qq["qqmusic_cookies"].orEmpty()),
            bilibili = CookieEntry(cookies = bili["bilibili_cookies"].orEmpty()),
            kugou = CookieEntry(cookies = kugouCookie),
            research = ResearchCredentialEntry(
                licenseKey = researchAuthStore.licenseKey.orEmpty(),
                signKey = researchAuthStore.signKey.orEmpty(),
                signKeyId = researchAuthStore.signKeyId.orEmpty()
            ),
            jellyfin = PasswordEntry(password = jellyfin["password"].orEmpty()),
            navidrome = PasswordEntry(password = navidrome["password"].orEmpty()),
            soulseek = PasswordEntry(password = soulseek["slsk_account_auth"].orEmpty()),
            nas = TokenEntry(token = "")
        )
        gson.toJson(payload)
    }

    override suspend fun snapshot(): String = export()

    override suspend fun restore(payload: String, mode: RestoreMode): ModuleRestoreReport =
        withContext(Dispatchers.IO) {
            val parsed = runCatching { gson.fromJson(payload, CredentialsPayload::class.java) }
                .getOrNull() ?: CredentialsPayload()

            if (parsed.aiKeys.isNotEmpty()) {
                dataStore.edit { prefs ->
                    parsed.aiKeys.forEach { (key, value) ->
                        if (value.isNotBlank() && key != "mimoTokenPlan") {
                            prefs[stringPreferencesKey("${key}_api_key")] = value
                        }
                    }
                }
            }

            writeSecret("netease_prefs", "netease_prefs_plain", mapOf("netease_cookies" to parsed.netease.cookies))
            writeSecret("qqmusic_prefs", "qqmusic_prefs_plain", mapOf("qqmusic_cookies" to parsed.qqmusic.cookies))
            writeSecret("bilibili_prefs", "bilibili_prefs_plain", mapOf("bilibili_cookies" to parsed.bilibili.cookies))
            writeSecret("kugou_prefs", "kugou_prefs_fallback", parseKugouCookie(parsed.kugou.cookies))
            writeSecret("jellyfin_prefs", "jellyfin_prefs_plain", mapOf("password" to parsed.jellyfin.password))
            writeSecret("navidrome_prefs", "navidrome_prefs_plain", mapOf("password" to parsed.navidrome.password))
            writeSecret(
                "soulseek_prefs",
                "soulseek_prefs_fallback",
                mapOf("slsk_account_auth" to parsed.soulseek.password)
            )

            if (parsed.research.licenseKey.isNotBlank()) researchAuthStore.licenseKey = parsed.research.licenseKey
            if (parsed.research.signKey.isNotBlank()) researchAuthStore.signKey = parsed.research.signKey
            if (parsed.research.signKeyId.isNotBlank()) researchAuthStore.signKeyId = parsed.research.signKeyId

            buildReport(
                section = section,
                restored = parsed.aiKeys.count { it.value.isNotBlank() } + listOf(
                    parsed.netease, parsed.qqmusic, parsed.bilibili, parsed.kugou
                ).count { it.cookies.isNotBlank() }
            )
        }

    override suspend fun rollback(snapshot: String) {
        restore(snapshot, RestoreMode.OVERWRITE)
    }

    private fun writeSecret(encrypted: String, fallback: String, values: Map<String, String>) {
        val nonEmpty = values.filterValues { it.isNotBlank() }
        if (nonEmpty.isEmpty()) return
        secrets.write(encrypted, fallback, nonEmpty)
    }

    private fun parseKugouCookie(cookies: String): Map<String, String> {
        if (cookies.isBlank()) return emptyMap()
        val result = mutableMapOf<String, String>()
        cookies.split(';').forEach { part ->
            val trimmed = part.trim()
            val index = trimmed.indexOf('=')
            if (index <= 0) return@forEach
            val key = trimmed.substring(0, index).trim()
            val value = trimmed.substring(index + 1).trim()
            when (key) {
                "token" -> result["kugou_token"] = value
                "userid" -> result["kugou_userid"] = value
            }
        }
        return result
    }
}
