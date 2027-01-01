package com.theveloper.pixelplay.presentation.components.subcomps

import com.theveloper.pixelplay.utils.AppLocaleManager
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.database.SourceType

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.theveloper.pixelplay.data.model.Song

/**
 * 歌曲平台标识（在线歌曲显示短文字徽标，本地歌曲不显示）。
 *
 * 平台判定优先使用数据库保存的 source_type / cloud_source / 平台 ID，再回退到
 * contentUriString。这样即使在线歌曲已经下载成本地文件、或通过 LX 直链播放，
 * 歌单、队列、播放器与搜索结果里仍能显示原始平台来源。
 */
data class PlatformBadge(
    val label: String,
    val color: Color,
)

private val BadgeNetease = PlatformBadge("网易云", Color(0xFFE0242B))
private val BadgeQq = PlatformBadge("qq", Color(0xFF31C27C))
private val BadgeBilibili = PlatformBadge("bili", Color(0xFFFB7299))
private val BadgeKugou = PlatformBadge("酷狗", Color(0xFF2E7CF6))
private val BadgeKuwo = PlatformBadge("酷我", Color(0xFFFF7A00))
private val BadgeMigu = PlatformBadge("咪咕", Color(0xFFE4393C))
private val BadgeNavidrome = PlatformBadge("nav", Color(0xFF2E7CF6))
private val BadgeJellyfin = PlatformBadge("jf", Color(0xFFFB7299))
private val BadgeGdrive = PlatformBadge("gd", Color(0xFF229ED9))
private val BadgeTelegram = PlatformBadge("tg", Color(0xFF229ED9))
private val BadgeCloud = PlatformBadge("云", Color(0xFF8E8E93))

/** 从歌曲的数据库字段 / 播放 URI 解析来源平台；本地文件返回 null。 */
fun resolvePlatformBadge(song: Song): PlatformBadge? {
    val key = resolvePlatformKey(song) ?: return null
    return badgeForPlatformKey(key)
}

/** 从 LX 等在线接口的原始 source 字段解析平台徽标（wy/tx/kg/kw/mg/bilibili）。 */
fun resolvePlatformBadgeForSource(source: String?): PlatformBadge? {
    val key = normalizePlatformKey(source.orEmpty()) ?: return null
    return badgeForPlatformKey(key)
}

private fun resolvePlatformKey(song: Song): String? {
    val cloudSource = song.cloudSource?.trim()?.lowercase()?.takeIf { it.isNotBlank() }
    if (cloudSource != null) {
        normalizePlatformKey(cloudSource)?.let { return it }
        // 未知云来源：保留云端兜底
        return "cloud"
    }

    val uri = song.contentUriString.orEmpty()
    return when {
        song.telegramFileId != null || song.telegramChatId != null ||
            song.sourceType == SourceType.TELEGRAM || uri.startsWith("telegram://") -> "telegram"
        song.sourceType == SourceType.NAVIDROME || song.navidromeId != null ||
            uri.startsWith("navidrome://") -> "navidrome"
        song.sourceType == SourceType.JELLYFIN || song.jellyfinId != null ||
            uri.startsWith("jellyfin://") -> "jellyfin"
        song.sourceType == SourceType.GDRIVE || song.gdriveFileId != null ||
            uri.startsWith("gdrive://") -> "gdrive"
        song.sourceType == SourceType.NETEASE || song.neteaseId != null ||
            uri.startsWith("netease://") -> "netease"
        song.sourceType == SourceType.QQMUSIC || song.qqMusicMid != null ||
            uri.startsWith("qqmusic://") || uri.startsWith("qq://") -> "qq"
        song.sourceType == SourceType.BILIBILI || song.bilibiliBvid != null ||
            uri.startsWith("bilibili://") -> "bilibili"
        uri.startsWith("kgaudio://") -> "kugou"
        uri.startsWith("kw://") -> "kuwo"
        uri.startsWith("migu://") -> "migu"
        uri.startsWith("cloud://lx/") -> extractCloudLxSource(uri)?.let { normalizePlatformKey(it) } ?: "cloud"
        song.isOnline || song.isRadioStation -> "cloud"
        else -> null
    }
}

private fun normalizePlatformKey(raw: String): String? = when (raw.trim().lowercase()) {
    "wy", "netease", "neteasecloud" -> "netease"
    "tx", "qq", "qqmusic" -> "qq"
    "kg", "kugou" -> "kugou"
    "kw", "kuwo" -> "kuwo"
    "mg", "migu" -> "migu"
    "bilibili", "bili" -> "bilibili"
    "telegram", "tg" -> "telegram"
    "gdrive", "gd", "drive" -> "gdrive"
    "navidrome", "nav" -> "navidrome"
    "jellyfin", "jf" -> "jellyfin"
    "cloudlx", "lx", "cloud" -> "cloud"
    else -> null
}

private fun badgeForPlatformKey(key: String): PlatformBadge? = when (key) {
    "netease" -> BadgeNetease.copy(label = AppLocaleManager.getString(R.string.ui_netease))
    "qq" -> BadgeQq
    "bilibili" -> BadgeBilibili.copy(label = AppLocaleManager.getString(R.string.ui_residue_search_filter_bilibili))
    "kugou" -> BadgeKugou.copy(label = AppLocaleManager.getString(R.string.ui_residue_source_badge_kugou))
    "kuwo" -> BadgeKuwo.copy(label = AppLocaleManager.getString(R.string.ui_residue_search_filter_kuwo))
    "migu" -> BadgeMigu.copy(label = AppLocaleManager.getString(R.string.ui_migu))
    "navidrome" -> BadgeNavidrome
    "jellyfin" -> BadgeJellyfin
    "gdrive" -> BadgeGdrive
    "telegram" -> BadgeTelegram
    "cloud" -> BadgeCloud.copy(label = AppLocaleManager.getString(R.string.ui_cloud))
    else -> BadgeCloud.copy(label = AppLocaleManager.getString(R.string.ui_cloud))
}

private fun extractCloudLxSource(uri: String): String? {
    return try {
        val raw = uri.removePrefix("cloud://lx/")
        val jsonStr = runCatching { java.net.URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)
        org.json.JSONObject(jsonStr).optString("source").takeIf { it.isNotBlank() }
    } catch (_: Exception) {
        null
    }
}

/** 徽标胶囊；[badge] 为 null（本地歌曲）时不渲染任何内容。 */
@Composable
fun PlatformBadgeChip(badge: PlatformBadge?, modifier: Modifier = Modifier) {
    if (badge == null) return
    Surface(
        modifier = modifier,
        color = badge.color.copy(alpha = 0.14f),
        shape = RoundedCornerShape(4.dp)
    ) {
        Text(
            text = badge.label,
            style = MaterialTheme.typography.labelSmall,
            color = badge.color,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
        )
    }
}

/** 便捷入口：直接按歌曲渲染平台徽标（本地歌曲自动不显示）。 */
@Composable
fun SongPlatformBadge(song: Song, modifier: Modifier = Modifier) {
    val badge = remember(song) { resolvePlatformBadge(song) }
    PlatformBadgeChip(badge = badge, modifier = modifier)
}
