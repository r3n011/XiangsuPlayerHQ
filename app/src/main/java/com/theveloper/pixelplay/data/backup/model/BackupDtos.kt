package com.theveloper.pixelplay.data.backup.model

import com.google.gson.annotations.SerializedName

/**
 * v4 跨端共享 DTO。字段名严格按 docs/backup-format-v4.md，
 * 尽量不依赖 Room 实体，避免某端数据库结构变化污染协议。
 */

/** 跨模块通用歌曲引用。 */
data class SongRef(
    @SerializedName("songId") val songId: String,
    @SerializedName("title") val title: String = "",
    @SerializedName("artist") val artist: String = "",
    @SerializedName("album") val album: String = "",
    @SerializedName("durationMs") val durationMs: Long = 0L,
    @SerializedName("filePath") val filePath: String = "",
    @SerializedName("sourceType") val sourceType: String = "local",
    @SerializedName("externalId") val externalId: String? = null
)

/** 设置项（与旧 PreferenceBackupEntry 字段兼容，但 string_set 用数组）。 */
data class PreferenceEntry(
    @SerializedName("key") val key: String,
    @SerializedName("type") val type: String,
    @SerializedName("stringValue") val stringValue: String? = null,
    @SerializedName("intValue") val intValue: Int? = null,
    @SerializedName("longValue") val longValue: Long? = null,
    @SerializedName("booleanValue") val booleanValue: Boolean? = null,
    @SerializedName("floatValue") val floatValue: Float? = null,
    @SerializedName("doubleValue") val doubleValue: Double? = null,
    @SerializedName("stringSetValue") val stringSetValue: List<String>? = null
)

/** 恢复模式。 */
enum class RestoreMode {
    MERGE,
    OVERWRITE;

    companion object {
        fun fromName(raw: String?): RestoreMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: MERGE
    }
}

/** 单模块恢复结果。 */
data class ModuleRestoreReport(
    val key: String,
    val restored: Int = 0,
    val skipped: Int = 0,
    val failed: Int = 0,
    val unmatched: Int = 0,
    val error: String? = null
)

// ─── library ──────────────────────────────────────────────────────────────

data class LibraryPayload(
    @SerializedName("songs") val songs: List<SongEntry> = emptyList(),
    @SerializedName("albums") val albums: List<AlbumEntry> = emptyList(),
    @SerializedName("artists") val artists: List<ArtistEntry> = emptyList()
)

data class SongEntry(
    @SerializedName("songId") val songId: String,
    @SerializedName("title") val title: String = "",
    @SerializedName("artist") val artist: String = "",
    @SerializedName("album") val album: String = "",
    @SerializedName("durationMs") val durationMs: Long = 0L,
    @SerializedName("filePath") val filePath: String = "",
    @SerializedName("sourceType") val sourceType: String = "local",
    @SerializedName("externalId") val externalId: String? = null,
    @SerializedName("trackNumber") val trackNumber: Int = 0,
    @SerializedName("discNumber") val discNumber: Int = 0,
    @SerializedName("year") val year: Int = 0,
    @SerializedName("mimeType") val mimeType: String? = null,
    @SerializedName("bitrate") val bitrate: Int = 0,
    @SerializedName("sampleRate") val sampleRate: Int = 0,
    @SerializedName("sizeBytes") val sizeBytes: Long = 0L,
    @SerializedName("dateAddedMs") val dateAddedMs: Long = 0L,
    @SerializedName("artworkBase64") val artworkBase64: String? = null
) {
    fun toSongRef(): SongRef = SongRef(
        songId = songId,
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        filePath = filePath,
        sourceType = sourceType,
        externalId = externalId
    )
}

data class AlbumEntry(
    @SerializedName("albumId") val albumId: String,
    @SerializedName("name") val name: String = "",
    @SerializedName("artist") val artist: String = "",
    @SerializedName("albumArtist") val albumArtist: String? = null,
    @SerializedName("year") val year: Int = 0,
    @SerializedName("songCount") val songCount: Int = 0,
    @SerializedName("dateAddedMs") val dateAddedMs: Long = 0L,
    @SerializedName("artworkBase64") val artworkBase64: String? = null
)

data class ArtistEntry(
    @SerializedName("artistId") val artistId: String,
    @SerializedName("name") val name: String = "",
    @SerializedName("imageUrl") val imageUrl: String = "",
    @SerializedName("customImageBase64") val customImageBase64: String? = null,
    @SerializedName("albumCount") val albumCount: Int = 0,
    @SerializedName("songCount") val songCount: Int = 0,
    @SerializedName("biography") val biography: String? = null
)

// ─── playlists ────────────────────────────────────────────────────────────

data class PlaylistsPayload(
    @SerializedName("sortOption") val sortOption: String? = null,
    @SerializedName("orderModes") val orderModes: Map<String, String> = emptyMap(),
    @SerializedName("playlists") val playlists: List<PlaylistEntry> = emptyList()
)

data class PlaylistEntry(
    @SerializedName("id") val id: String,
    @SerializedName("name") val name: String = "",
    @SerializedName("createdAtMs") val createdAtMs: Long = 0L,
    @SerializedName("lastModifiedMs") val lastModifiedMs: Long = 0L,
    @SerializedName("isAiGenerated") val isAiGenerated: Boolean = false,
    @SerializedName("isQueueGenerated") val isQueueGenerated: Boolean = false,
    @SerializedName("coverImageBase64") val coverImageBase64: String? = null,
    @SerializedName("coverColorArgb") val coverColorArgb: Int? = null,
    @SerializedName("coverIconName") val coverIconName: String? = null,
    @SerializedName("coverShapeType") val coverShapeType: String? = null,
    @SerializedName("coverShapeDetail1") val coverShapeDetail1: Float? = null,
    @SerializedName("coverShapeDetail2") val coverShapeDetail2: Float? = null,
    @SerializedName("coverShapeDetail3") val coverShapeDetail3: Float? = null,
    @SerializedName("coverShapeDetail4") val coverShapeDetail4: Float? = null,
    @SerializedName("source") val source: String = "LOCAL",
    @SerializedName("songs") val songs: List<SongRef> = emptyList()
)

// ─── array 类模块 ─────────────────────────────────────────────────────────

data class FavoriteEntry(
    @SerializedName("songId") val songId: String,
    @SerializedName("timestampMs") val timestampMs: Long = 0L,
    @SerializedName("song") val song: SongRef? = null
)

data class PlaybackHistoryEntryV4(
    @SerializedName("songId") val songId: String,
    @SerializedName("song") val song: SongRef? = null,
    @SerializedName("playedAtMs") val playedAtMs: Long = 0L,
    @SerializedName("durationMs") val durationMs: Long = 0L,
    @SerializedName("startedAtMs") val startedAtMs: Long? = null,
    @SerializedName("endedAtMs") val endedAtMs: Long? = null,
    @SerializedName("completed") val completed: Boolean? = null
)

data class ListeningStatEntry(
    @SerializedName("songId") val songId: String,
    @SerializedName("song") val song: SongRef? = null,
    @SerializedName("playCount") val playCount: Int = 0,
    @SerializedName("totalPlayDurationMs") val totalPlayDurationMs: Long = 0L,
    @SerializedName("lastPlayedTimestampMs") val lastPlayedTimestampMs: Long = 0L
)

data class LyricEntry(
    @SerializedName("songId") val songId: String,
    @SerializedName("song") val song: SongRef? = null,
    @SerializedName("content") val content: String = "",
    @SerializedName("isSynced") val isSynced: Boolean = false,
    @SerializedName("source") val source: String? = null
)

data class SearchHistoryEntryV4(
    @SerializedName("query") val query: String,
    @SerializedName("timestampMs") val timestampMs: Long = 0L
)

// ─── 对象型模块 ───────────────────────────────────────────────────────────

data class SettingsPayload(
    @SerializedName("preferences") val preferences: List<PreferenceEntry> = emptyList(),
    @SerializedName("transitionRules") val transitionRules: List<TransitionRuleEntry> = emptyList()
)

data class TransitionRuleEntry(
    @SerializedName("id") val id: Long = 0L,
    @SerializedName("playlistId") val playlistId: String = "",
    @SerializedName("fromSongId") val fromSongId: String? = null,
    @SerializedName("toSongId") val toSongId: String? = null,
    @SerializedName("settings") val settings: TransitionSettingsEntry = TransitionSettingsEntry()
)

data class TransitionSettingsEntry(
    @SerializedName("mode") val mode: String = "NONE",
    @SerializedName("durationMs") val durationMs: Int = 0,
    @SerializedName("curveIn") val curveIn: String = "LINEAR",
    @SerializedName("curveOut") val curveOut: String = "LINEAR"
)

data class AiPayload(
    @SerializedName("provider") val provider: String = "",
    @SerializedName("model") val model: String = "",
    @SerializedName("baseUrl") val baseUrl: String? = null,
    @SerializedName("systemPrompt") val systemPrompt: String? = null,
    @SerializedName("providers") val providers: Map<String, AiProviderEntry> = emptyMap(),
    @SerializedName("chatHistory") val chatHistory: List<String> = emptyList(),
    @SerializedName("mcp") val mcp: AiMcpEntry = AiMcpEntry(),
    @SerializedName("usageLogs") val usageLogs: List<AiUsageEntry> = emptyList()
)

data class AiProviderEntry(
    @SerializedName("model") val model: String = "",
    @SerializedName("baseUrl") val baseUrl: String? = null,
    @SerializedName("systemPrompt") val systemPrompt: String? = null
)

data class AiMcpEntry(
    @SerializedName("clients") val clients: List<String> = emptyList(),
    @SerializedName("deviceId") val deviceId: String? = null
)

data class AiUsageEntry(
    @SerializedName("timestampMs") val timestampMs: Long = 0L,
    @SerializedName("provider") val provider: String = "",
    @SerializedName("model") val model: String = "",
    @SerializedName("promptType") val promptType: String = "",
    @SerializedName("promptTokens") val promptTokens: Int = 0,
    @SerializedName("outputTokens") val outputTokens: Int = 0,
    @SerializedName("thoughtTokens") val thoughtTokens: Int = 0
)

data class BitPayload(
    @SerializedName("consent") val consent: BitConsentEntry = BitConsentEntry(),
    @SerializedName("session") val session: String? = null,
    @SerializedName("settings") val settings: Map<String, String> = emptyMap()
)

data class BitConsentEntry(
    @SerializedName("agentGranted") val agentGranted: Boolean = false,
    @SerializedName("aiGranted") val aiGranted: Boolean = false,
    @SerializedName("grantedAt") val grantedAt: Long = 0L,
    @SerializedName("agreementVersion") val agreementVersion: String = ""
)

data class ResearchPayload(
    @SerializedName("deviceCode") val deviceCode: String? = null,
    @SerializedName("email") val email: String? = null,
    @SerializedName("quota") val quota: ResearchQuotaEntry = ResearchQuotaEntry(),
    @SerializedName("agreements") val agreements: ResearchAgreementsEntry = ResearchAgreementsEntry(),
    @SerializedName("lastSyncedPlayedAtMs") val lastSyncedPlayedAtMs: Long = 0L,
    @SerializedName("pendingEvents") val pendingEvents: List<String> = emptyList()
)

data class ResearchQuotaEntry(
    @SerializedName("limit") val limit: Int = 0,
    @SerializedName("used") val used: Int = 0,
    @SerializedName("resetAtMs") val resetAtMs: Long = 0L,
    @SerializedName("updatedAtMs") val updatedAtMs: Long = 0L
)

data class ResearchAgreementsEntry(
    @SerializedName("activity") val activity: String = "",
    @SerializedName("privacy") val privacy: String = ""
)

data class IntegrationsPayload(
    @SerializedName("netease") val netease: NeteaseIntegration = NeteaseIntegration(),
    @SerializedName("qqmusic") val qqmusic: QqMusicIntegration = QqMusicIntegration(),
    @SerializedName("bilibili") val bilibili: BilibiliIntegration = BilibiliIntegration(),
    @SerializedName("kugou") val kugou: KugouIntegration = KugouIntegration(),
    @SerializedName("gdrive") val gdrive: GDriveIntegration = GDriveIntegration(),
    @SerializedName("jellyfin") val jellyfin: ServerIntegration = ServerIntegration(),
    @SerializedName("navidrome") val navidrome: ServerIntegration = ServerIntegration(),
    @SerializedName("soulseek") val soulseek: SoulseekIntegration = SoulseekIntegration(),
    @SerializedName("telegram") val telegram: TelegramIntegration = TelegramIntegration(),
    @SerializedName("webdav") val webdav: WebdavIntegration = WebdavIntegration(),
    @SerializedName("nas") val nas: NasIntegration = NasIntegration(),
    @SerializedName("handheld") val handheld: HandheldIntegration = HandheldIntegration(),
    @SerializedName("dot") val dot: DotIntegration = DotIntegration(),
    @SerializedName("band") val band: BandIntegration = BandIntegration(),
    @SerializedName("analytics") val analytics: AnalyticsIntegration = AnalyticsIntegration()
)

data class NeteaseIntegration(
    @SerializedName("userId") val userId: String? = null,
    @SerializedName("nickname") val nickname: String? = null,
    @SerializedName("autoSyncAt") val autoSyncAt: Long = 0L
)

data class QqMusicIntegration(
    @SerializedName("userId") val userId: String? = null,
    @SerializedName("nickname") val nickname: String? = null,
    @SerializedName("autoSyncAt") val autoSyncAt: Long = 0L
)

data class BilibiliIntegration(
    @SerializedName("userId") val userId: String? = null,
    @SerializedName("nickname") val nickname: String? = null
)

data class KugouIntegration(
    @SerializedName("userId") val userId: String? = null
)

data class GDriveIntegration(
    @SerializedName("account") val account: String? = null
)

data class ServerIntegration(
    @SerializedName("baseUrl") val baseUrl: String = "",
    @SerializedName("username") val username: String = ""
)

data class SoulseekIntegration(
    @SerializedName("username") val username: String = ""
)

data class TelegramIntegration(
    @SerializedName("channels") val channels: List<String> = emptyList()
)

data class WebdavIntegration(
    @SerializedName("serverUrl") val serverUrl: String = "",
    @SerializedName("username") val username: String = "",
    @SerializedName("backupPath") val backupPath: String = "",
    @SerializedName("autoBackup") val autoBackup: Boolean = false
)

data class NasIntegration(
    @SerializedName("url") val url: String = ""
)

data class HandheldIntegration(
    @SerializedName("devices") val devices: List<String> = emptyList()
)

data class DotIntegration(
    @SerializedName("apiKey") val apiKey: String? = null,
    @SerializedName("deviceId") val deviceId: String? = null,
    @SerializedName("enabled") val enabled: Boolean = false,
    @SerializedName("displayMode") val displayMode: String = "",
    @SerializedName("pushInterval") val pushInterval: Int = 0
)

data class BandIntegration(
    @SerializedName("enabled") val enabled: Boolean = false,
    @SerializedName("port") val port: Int = 0,
    @SerializedName("pkg") val pkg: String = "",
    @SerializedName("mode") val mode: String = ""
)

data class AnalyticsIntegration(
    @SerializedName("enabled") val enabled: Boolean = false,
    @SerializedName("device") val device: String? = null
)

data class PluginsPayload(
    @SerializedName("registry") val registry: List<PluginRegistryEntry> = emptyList(),
    @SerializedName("kv") val kv: Map<String, Map<String, String>> = emptyMap(),
    @SerializedName("store") val store: PluginStoreEntry = PluginStoreEntry(),
    @SerializedName("imported") val imported: List<ImportedPluginEntry> = emptyList()
)

data class PluginRegistryEntry(
    @SerializedName("id") val id: String,
    @SerializedName("version") val version: String = "",
    @SerializedName("enabled") val enabled: Boolean = false,
    @SerializedName("agreed") val agreed: Boolean = false,
    @SerializedName("installedAt") val installedAt: Long = 0L,
    @SerializedName("source") val source: String = "",
    @SerializedName("lastError") val lastError: String? = null,
    @SerializedName("manifest") val manifest: Map<String, Any?> = emptyMap()
)

data class PluginStoreEntry(
    @SerializedName("baseUrl") val baseUrl: String = "",
    @SerializedName("agreed") val agreed: Boolean = false,
    @SerializedName("versions") val versions: Map<String, String> = emptyMap()
)

data class ImportedPluginEntry(
    @SerializedName("id") val id: String,
    @SerializedName("manifest") val manifest: Map<String, Any?> = emptyMap(),
    @SerializedName("main") val main: String = "",
    @SerializedName("agreement") val agreement: String = ""
)

data class AssetsPayload(
    @SerializedName("files") val files: List<AssetFileEntry> = emptyList()
)

data class AssetFileEntry(
    @SerializedName("path") val path: String,
    @SerializedName("sizeBytes") val sizeBytes: Long = 0L,
    @SerializedName("sha256") val sha256: String = ""
)

data class AnnualReportPayload(
    @SerializedName("settings") val settings: Map<String, Any?> = emptyMap(),
    @SerializedName("years") val years: Map<String, AnnualYearEntry> = emptyMap()
)

data class AnnualYearEntry(
    @SerializedName("aiCopy") val aiCopy: Map<String, Any?> = emptyMap(),
    @SerializedName("songMoods") val songMoods: Map<String, Any?> = emptyMap()
)

data class ArrayPayload(
    @SerializedName("dailies") val dailies: List<Any?> = emptyList(),
    @SerializedName("vectors") val vectors: List<ArrayVectorEntry> = emptyList(),
    @SerializedName("playlistLinks") val playlistLinks: List<Any?> = emptyList(),
    @SerializedName("settings") val settings: Map<String, Any?> = emptyMap()
)

data class ArrayVectorEntry(
    @SerializedName("songId") val songId: String,
    @SerializedName("version") val version: Int = 0,
    @SerializedName("dim") val dim: Int = 0,
    @SerializedName("level") val level: String = "",
    @SerializedName("source") val source: String = "",
    @SerializedName("updatedAtMs") val updatedAtMs: Long = 0L
)

data class AppStatePayload(
    @SerializedName("onboardingCompleted") val onboardingCompleted: Boolean = false,
    @SerializedName("skippedVersion") val skippedVersion: String? = null,
    @SerializedName("lastAnnouncementId") val lastAnnouncementId: String? = null,
    @SerializedName("hints") val hints: Map<String, Any?> = emptyMap(),
    @SerializedName("widget") val widget: Map<String, Any?> = emptyMap(),
    @SerializedName("misc") val misc: Map<String, Any?> = emptyMap()
)

data class CredentialsPayload(
    @SerializedName("aiKeys") val aiKeys: Map<String, String> = emptyMap(),
    @SerializedName("netease") val netease: CookieEntry = CookieEntry(),
    @SerializedName("qqmusic") val qqmusic: CookieEntry = CookieEntry(),
    @SerializedName("bilibili") val bilibili: CookieEntry = CookieEntry(),
    @SerializedName("kugou") val kugou: CookieEntry = CookieEntry(),
    @SerializedName("research") val research: ResearchCredentialEntry = ResearchCredentialEntry(),
    @SerializedName("webdav") val webdav: PasswordEntry = PasswordEntry(),
    @SerializedName("nas") val nas: TokenEntry = TokenEntry(),
    @SerializedName("jellyfin") val jellyfin: PasswordEntry = PasswordEntry(),
    @SerializedName("navidrome") val navidrome: PasswordEntry = PasswordEntry(),
    @SerializedName("soulseek") val soulseek: PasswordEntry = PasswordEntry(),
    @SerializedName("telegram") val telegram: TelegramCredentialEntry = TelegramCredentialEntry()
) {
    /** 是否没有任何凭据（用于「取消勾选后不得写入」的校验）。 */
    fun isEmpty(): Boolean =
        aiKeys.isEmpty() &&
            netease.cookies.isBlank() && qqmusic.cookies.isBlank() &&
            bilibili.cookies.isBlank() && kugou.cookies.isBlank() &&
            research.licenseKey.isBlank() && research.signKey.isBlank() &&
            research.signKeyId.isBlank() &&
            webdav.password.isBlank() && nas.token.isBlank() &&
            jellyfin.password.isBlank() && navidrome.password.isBlank() &&
            soulseek.password.isBlank() && telegram.session.isBlank()
}

data class CookieEntry(
    @SerializedName("cookies") val cookies: String = ""
)

data class ResearchCredentialEntry(
    @SerializedName("licenseKey") val licenseKey: String = "",
    @SerializedName("signKey") val signKey: String = "",
    @SerializedName("signKeyId") val signKeyId: String = ""
)

data class PasswordEntry(
    @SerializedName("password") val password: String = ""
)

data class TokenEntry(
    @SerializedName("token") val token: String = ""
)

data class TelegramCredentialEntry(
    @SerializedName("session") val session: String = ""
)
