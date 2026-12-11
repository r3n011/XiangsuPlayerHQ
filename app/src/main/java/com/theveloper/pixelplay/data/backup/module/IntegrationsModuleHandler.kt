package com.theveloper.pixelplay.data.backup.module

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.gson.Gson
import com.theveloper.pixelplay.data.backup.model.BackupSection
import com.theveloper.pixelplay.data.backup.model.BilibiliIntegration
import com.theveloper.pixelplay.data.backup.model.BitConsentEntry
import com.theveloper.pixelplay.data.backup.model.DotIntegration
import com.theveloper.pixelplay.data.backup.model.GDriveIntegration
import com.theveloper.pixelplay.data.backup.model.IntegrationsPayload
import com.theveloper.pixelplay.data.backup.model.KugouIntegration
import com.theveloper.pixelplay.data.backup.model.ModuleRestoreReport
import com.theveloper.pixelplay.data.backup.model.NeteaseIntegration
import com.theveloper.pixelplay.data.backup.model.QqMusicIntegration
import com.theveloper.pixelplay.data.backup.model.RestoreMode
import com.theveloper.pixelplay.data.backup.model.ServerIntegration
import com.theveloper.pixelplay.data.backup.model.SoulseekIntegration
import com.theveloper.pixelplay.di.BackupGson
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * integrations：各第三方集成的非密配置（密码/Cookie 归 credentials）。
 *
 * 安卓当前存在：网易云 / QQ 音乐 / B站 / 酷狗 / GDrive / Jellyfin / Navidrome /
 * Soulseek / Dot；WebDAV / NAS / 掌机 / 手环 / 统计在安卓端无实现，导出为空默认值。
 */
@Singleton
class IntegrationsModuleHandler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dataStore: DataStore<Preferences>,
    @BackupGson private val gson: Gson
) : BackupModuleHandler {

    override val section = BackupSection.INTEGRATIONS
    private val secrets = SecretPrefs(context)

    override suspend fun export(): String = withContext(Dispatchers.IO) {
        val netease = secrets.readWithFallback("netease_prefs", "netease_prefs_plain")
        val qq = secrets.readWithFallback("qqmusic_prefs", "qqmusic_prefs_plain")
        val bili = secrets.readWithFallback("bilibili_prefs", "bilibili_prefs_plain")
        val kugou = secrets.readWithFallback("kugou_prefs", "kugou_prefs_fallback")
        val gdrive = secrets.readWithFallback("gdrive_prefs", "gdrive_prefs_plain")
        val jellyfin = secrets.readWithFallback("jellyfin_prefs", "jellyfin_prefs_plain")
        val navidrome = secrets.readWithFallback("navidrome_prefs", "navidrome_prefs_plain")
        val soulseek = secrets.readWithFallback("soulseek_prefs", "soulseek_prefs_fallback")

        val prefs = dataStore.data.first()
        val payload = IntegrationsPayload(
            netease = NeteaseIntegration(
                userId = netease["netease_user_id"],
                nickname = netease["netease_nickname"],
                autoSyncAt = netease["netease_last_auto_sync_time"]?.toLongOrNull() ?: 0L
            ),
            qqmusic = QqMusicIntegration(
                userId = qq["qqmusic_user_id"],
                nickname = qq["qqmusic_nickname"],
                autoSyncAt = qq["key_last_auto_sync"]?.toLongOrNull() ?: 0L
            ),
            bilibili = BilibiliIntegration(
                userId = bili["bilibili_user_id"],
                nickname = bili["bilibili_nickname"]
            ),
            kugou = KugouIntegration(
                userId = kugou["kugou_userid"],
            ),
            gdrive = GDriveIntegration(account = gdrive["gdrive_email"]),
            jellyfin = ServerIntegration(
                baseUrl = jellyfin["server_url"].orEmpty(),
                username = jellyfin["username"].orEmpty()
            ),
            navidrome = ServerIntegration(
                baseUrl = navidrome["server_url"].orEmpty(),
                username = navidrome["username"].orEmpty()
            ),
            soulseek = SoulseekIntegration(username = soulseek["slsk_account_username"].orEmpty()),
            dot = DotIntegration(
                apiKey = prefs[stringPreferencesKey("dot_api_key")],
                deviceId = prefs[stringPreferencesKey("dot_device_id")],
                enabled = prefs[booleanPreferencesKey("dot_auto_push_enabled")] ?: false,
                displayMode = prefs[stringPreferencesKey("dot_display_mode")].orEmpty(),
                pushInterval = 0
            )
        )
        gson.toJson(payload)
    }

    override suspend fun snapshot(): String = export()

    override suspend fun restore(payload: String, mode: RestoreMode): ModuleRestoreReport =
        withContext(Dispatchers.IO) {
            val parsed = runCatching { gson.fromJson(payload, IntegrationsPayload::class.java) }
                .getOrNull() ?: IntegrationsPayload()

            writePrefs("netease_prefs", "netease_prefs_plain", mapOf(
                "netease_user_id" to parsed.netease.userId?.toLongOrNull(),
                "netease_nickname" to parsed.netease.nickname,
                "netease_last_auto_sync_time" to parsed.netease.autoSyncAt.takeIf { it > 0 }
            ))
            writePrefs("qqmusic_prefs", "qqmusic_prefs_plain", mapOf(
                "qqmusic_user_id" to parsed.qqmusic.userId,
                "qqmusic_nickname" to parsed.qqmusic.nickname,
                "key_last_auto_sync" to parsed.qqmusic.autoSyncAt.takeIf { it > 0 }
            ))
            writePrefs("bilibili_prefs", "bilibili_prefs_plain", mapOf(
                "bilibili_user_id" to parsed.bilibili.userId?.toLongOrNull(),
                "bilibili_nickname" to parsed.bilibili.nickname
            ))
            writePrefs("kugou_prefs", "kugou_prefs_fallback", mapOf(
                "kugou_userid" to parsed.kugou.userId
            ))
            writePrefs("gdrive_prefs", "gdrive_prefs_plain", mapOf(
                "gdrive_email" to parsed.gdrive.account
            ))
            writePrefs("jellyfin_prefs", "jellyfin_prefs_plain", mapOf(
                "server_url" to parsed.jellyfin.baseUrl.ifBlank { null },
                "username" to parsed.jellyfin.username.ifBlank { null }
            ))
            writePrefs("navidrome_prefs", "navidrome_prefs_plain", mapOf(
                "server_url" to parsed.navidrome.baseUrl.ifBlank { null },
                "username" to parsed.navidrome.username.ifBlank { null }
            ))
            writePrefs("soulseek_prefs", "soulseek_prefs_fallback", mapOf(
                "slsk_account_username" to parsed.soulseek.username.ifBlank { null }
            ))

            dataStore.edit { prefs ->
                parsed.dot.apiKey?.let { prefs[stringPreferencesKey("dot_api_key")] = it }
                parsed.dot.deviceId?.let { prefs[stringPreferencesKey("dot_device_id")] = it }
                prefs[booleanPreferencesKey("dot_auto_push_enabled")] = parsed.dot.enabled
                prefs[stringPreferencesKey("dot_display_mode")] = parsed.dot.displayMode
            }

            buildReport(
                section = section,
                restored = buildList {
                    if (!parsed.netease.userId.isNullOrBlank()) add(1)
                    if (!parsed.qqmusic.userId.isNullOrBlank()) add(1)
                    if (!parsed.bilibili.userId.isNullOrBlank()) add(1)
                    if (!parsed.kugou.userId.isNullOrBlank()) add(1)
                    if (!parsed.gdrive.account.isNullOrBlank()) add(1)
                    if (parsed.jellyfin.baseUrl.isNotBlank()) add(1)
                    if (parsed.navidrome.baseUrl.isNotBlank()) add(1)
                    if (parsed.soulseek.username.isNotBlank()) add(1)
                    if (!parsed.dot.apiKey.isNullOrBlank()) add(1)
                }.size
            )
        }

    override suspend fun rollback(snapshot: String) {
        restore(snapshot, RestoreMode.OVERWRITE)
    }

    private fun writePrefs(encrypted: String, fallback: String, values: Map<String, Any?>) {
        val prefs = secrets.open(encrypted, fallback)
        SharedPrefsCodec.write(prefs, values.filterValues { it != null }, overwrite = false)
    }
}
