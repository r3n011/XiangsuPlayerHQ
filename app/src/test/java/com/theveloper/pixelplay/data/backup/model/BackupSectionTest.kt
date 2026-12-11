package com.theveloper.pixelplay.data.backup.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * v4 的 18 个规范化模块契约（docs/backup-format-v4.md §3）。
 *
 * label / description 走 Android 字符串资源，JVM 单测里无法解析，因此这里只校验资源 id，
 * 真正的文案由 UI 侧覆盖。
 */
class BackupSectionTest {

    private val expectedKeys = listOf(
        "library",
        "playlists",
        "favorites",
        "playback_history",
        "listening_stats",
        "lyrics",
        "search_history",
        "settings",
        "ai",
        "bit",
        "annual_report",
        "array",
        "research",
        "integrations",
        "plugins",
        "credentials",
        "assets",
        "app_state",
    )

    @Test
    fun `all sections have unique keys`() {
        val keys = BackupSection.entries.map { it.key }
        assertEquals(keys.size, keys.distinct().size, "BackupSection keys must be unique")
    }

    @Test
    fun `there are exactly 18 backup sections`() {
        assertEquals(18, BackupSection.entries.size)
    }

    @Test
    fun `section keys match the v4 contract`() {
        assertEquals(expectedKeys, BackupSection.entries.map { it.key })
    }

    @Test
    fun `fromKey returns correct section for known keys`() {
        expectedKeys.forEach { key ->
            val section = BackupSection.fromKey(key)
            assertSame(section, BackupSection.fromKey(key), "fromKey('$key') must be stable")
            assertEquals(key, section?.key)
        }
    }

    @Test
    fun `fromKey returns null for unknown or legacy keys`() {
        assertNull(BackupSection.fromKey("nonexistent"))
        assertNull(BackupSection.fromKey(""))

        // 旧 v3 key 已从枚举移除，只能由 LegacyPayloadMapper 映射
        listOf(
            "global_settings",
            "engagement_stats",
            "quick_fill",
            "transitions",
            "artist_images",
            "equalizer",
            "ai_usage_logs",
            "cookies",
        ).forEach { legacyKey ->
            assertNull(BackupSection.fromKey(legacyKey), "'$legacyKey' must not be a v4 section")
        }
    }

    @Test
    fun `defaultSelection contains all sections`() {
        assertEquals(BackupSection.entries.toSet(), BackupSection.defaultSelection)
    }

    @Test
    fun `only credentials is sensitive and excluded from withoutCredentials`() {
        assertEquals(setOf(BackupSection.CREDENTIALS), BackupSection.entries.filter { it.sensitive }.toSet())
        assertFalse(BackupSection.CREDENTIALS in BackupSection.withoutCredentials)
        assertEquals(
            BackupSection.entries.toSet() - BackupSection.CREDENTIALS,
            BackupSection.withoutCredentials
        )
    }

    @Test
    fun `groups partition every section exactly once`() {
        val grouped = BackupGroup.entries.flatMap { it.sections }
        // 分组顺序按 BackupGroup 声明，与 BackupSection 声明顺序略有差异（credentials/assets/app_state）
        assertEquals(BackupSection.entries.toSet(), grouped.toSet(), "每组 sections 必须覆盖全部模块且不重复")
        assertEquals(BackupSection.entries.size, grouped.size)

        assertEquals(
            listOf(
                BackupSection.LIBRARY,
                BackupSection.PLAYLISTS,
                BackupSection.FAVORITES,
                BackupSection.PLAYBACK_HISTORY,
                BackupSection.LISTENING_STATS,
                BackupSection.LYRICS,
                BackupSection.SEARCH_HISTORY,
            ),
            BackupGroup.LIBRARY_PLAYBACK.sections
        )
        assertEquals(listOf(BackupSection.SETTINGS), BackupGroup.PREFERENCES.sections)
        assertEquals(
            listOf(
                BackupSection.AI,
                BackupSection.BIT,
                BackupSection.ANNUAL_REPORT,
                BackupSection.ARRAY,
            ),
            BackupGroup.AI_SMART.sections
        )
        assertEquals(
            listOf(
                BackupSection.RESEARCH,
                BackupSection.INTEGRATIONS,
                BackupSection.PLUGINS,
                BackupSection.CREDENTIALS,
                BackupSection.APP_STATE,
            ),
            BackupGroup.ACCOUNT_ECOSYSTEM.sections
        )
        assertEquals(listOf(BackupSection.ASSETS), BackupGroup.RESOURCES.sections)
    }

    @Test
    fun `all sections have string and icon resources`() {
        BackupSection.entries.forEach { section ->
            assertTrue(section.labelRes != 0, "${section.key} should have a label resource")
            assertTrue(section.descRes != 0, "${section.key} should have a description resource")
            assertTrue(section.iconRes != 0, "${section.key} should have an icon resource")
        }
        BackupGroup.entries.forEach { group ->
            assertTrue(group.labelRes != 0, "$group should have a label resource")
        }
    }
}
