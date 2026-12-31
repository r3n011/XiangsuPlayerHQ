package com.theveloper.pixelplay.data.backup.format

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import com.google.gson.GsonBuilder
import com.theveloper.pixelplay.data.backup.model.BackupManifest
import com.theveloper.pixelplay.data.backup.model.BackupSection
import com.theveloper.pixelplay.data.backup.model.DeviceInfo
import com.theveloper.pixelplay.data.backup.model.PlaybackHistoryBackupEntry
import com.theveloper.pixelplay.data.backup.model.BackupValidationResult
import com.theveloper.pixelplay.data.backup.validation.BackupFileValidator
import com.theveloper.pixelplay.data.backup.validation.ContentSanitizer
import com.theveloper.pixelplay.data.backup.validation.ManifestValidator
import com.theveloper.pixelplay.data.backup.validation.ModuleSchemaValidator
import com.theveloper.pixelplay.data.backup.validation.ValidationPipeline
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/**
 * 真实写出 → 读回的往返测试：覆盖 PXPL（magic + zip）与外部 .pxpbak（JSON），
 * 以及 v4 manifest 字段、模块 checksum、assets 二进制、v3→v4 旧模块映射。
 */
class BackupRoundTripTest {

    private val gson = GsonBuilder().setPrettyPrinting().serializeNulls().create()
    private val context: Context = mockk()
    private val resolver: ContentResolver = mockk()
    private val uri: Uri = mockk()
    private val output = ByteArrayOutputStream()

    private val writer = BackupWriter(context, gson)
    private val reader = BackupReader(
        context = context,
        gson = gson,
        formatDetector = BackupFormatDetector(),
        legacyAdapter = LegacyPayloadAdapter(),
        externalBackupAdapter = ExternalBackupAdapter()
    )

    private fun stageInMemoryFile() {
        every { context.contentResolver } returns resolver
        every { resolver.openOutputStream(uri) } returns output
        every { resolver.openInputStream(uri) } answers {
            ByteArrayInputStream(output.toByteArray())
        }
    }

    @Test
    fun `pxpl export can be read back with v4 manifest and payloads`() = runTest {
        stageInMemoryFile()

        val payloads = mapOf(
            BackupSection.FAVORITES.key to """[{"songId":"song-1","timestampMs":1,"song":null}]""",
            BackupSection.PLAYLISTS.key to """{"playlists":[]}"""
        )
        val manifest = BackupManifest(
            schemaVersion = BackupManifest.CURRENT_SCHEMA_VERSION,
            minReaderVersion = BackupManifest.CURRENT_SCHEMA_VERSION,
            appVersion = "1.2.0",
            buildNumber = "12",
            platform = BackupManifest.PLATFORM_ANDROID,
            createdAt = 1_700_000_000_000,
            createdAtIso = "2023-11-14T22:13:20Z",
            deviceInfo = DeviceInfo(manufacturer = "Google", model = "Pixel", systemVersion = "14")
        )

        writer.write(uri, manifest, payloads).getOrThrow()

        val readManifest = reader.readManifest(uri).getOrThrow()
        assertEquals(4, readManifest.schemaVersion)
        assertEquals(4, readManifest.minReaderVersion)
        assertEquals("android", readManifest.platform)
        assertEquals("2023-11-14T22:13:20Z", readManifest.createdAtIso)
        assertEquals("Google", readManifest.deviceInfo.manufacturer)
        assertEquals("14", readManifest.deviceInfo.systemVersion)
        assertEquals(payloads.keys, readManifest.modules.keys)
        assertEquals(payloads, reader.readAllModulePayloads(uri).getOrThrow())
    }

    @Test
    fun `pxpl module checksums match the raw payload bytes`() = runTest {
        stageInMemoryFile()

        val favoritesPayload = """[{"songId":"song-1","timestampMs":1,"song":null}]"""
        val payloads = mapOf(BackupSection.FAVORITES.key to favoritesPayload)

        writer.write(uri, BackupManifest(), payloads).getOrThrow()

        val readManifest = reader.readManifest(uri).getOrThrow()
        val info = readManifest.modules.getValue(BackupSection.FAVORITES.key)
        assertEquals(1, info.entryCount)
        assertEquals(favoritesPayload.toByteArray(Charsets.UTF_8).size.toLong(), info.sizeBytes)
        assertTrue(info.checksum.startsWith("sha256:"))
        assertTrue(ManifestValidator().verifyChecksum(BackupSection.FAVORITES.key, favoritesPayload, readManifest))
        assertFalse(
            ManifestValidator().verifyChecksum(
                BackupSection.FAVORITES.key,
                """[{"songId":"tampered"}]""",
                readManifest
            )
        )
    }

    @Test
    fun `pxpl assets binary round trips and uses the aggregate checksum`() = runTest {
        stageInMemoryFile()

        val assetPayload = """{"files":[{"path":"fonts/x.ttf","sizeBytes":3,"sha256":"ignored"}]}"""
        val binaries = mapOf(
            "fonts/x.ttf" to byteArrayOf(1, 2, 3),
            "images/cover.jpg" to byteArrayOf(9, 8)
        )

        writer.write(
            uri = uri,
            manifest = BackupManifest(),
            modulePayloads = mapOf(BackupSection.ASSETS.key to assetPayload),
            assetBinaries = binaries
        ).getOrThrow()

        val readAssets = reader.readAssetBinaries(uri).getOrThrow()
        assertEquals(binaries.keys, readAssets.keys)
        assertTrue(binaries.getValue("fonts/x.ttf").contentEquals(readAssets.getValue("fonts/x.ttf")))
        assertTrue(binaries.getValue("images/cover.jpg").contentEquals(readAssets.getValue("images/cover.jpg")))

        val readManifest = reader.readManifest(uri).getOrThrow()
        assertEquals(2, readManifest.modules.getValue(BackupSection.ASSETS.key).entryCount)
        assertTrue(ManifestValidator().verifyAssetChecksum(readAssets, readManifest))
    }

    @Test
    fun `a backup written with assets passes module validation on read back`() = runTest {
        stageInMemoryFile()

        val payloads = linkedMapOf(
            BackupSection.FAVORITES.key to """[{"songId":"song-1","timestampMs":1,"song":null}]""",
            BackupSection.ASSETS.key to """{"files":[{"path":"fonts/x.ttf","sizeBytes":3,"sha256":"ignored"}]}"""
        )
        val binaries = mapOf("fonts/x.ttf" to byteArrayOf(1, 2, 3))

        writer.write(uri, BackupManifest(), payloads, binaries).getOrThrow()

        val readManifest = reader.readManifest(uri).getOrThrow()
        val read = reader.readAllModulePayloads(uri).getOrThrow()
        val pipeline = ValidationPipeline(
            fileValidator = BackupFileValidator(context, BackupFormatDetector()),
            manifestValidator = ManifestValidator(),
            moduleSchemaValidator = ModuleSchemaValidator(ContentSanitizer())
        )

        // 回归：assets 在清单里的 checksum 是二进制的聚合哈希，不是 assets.json 正文的哈希。
        // 以前拿它去比正文，任何带 assets 的备份（默认导出必带）导入都会报「校验不匹配」。
        assertEquals(
            BackupValidationResult.Valid,
            pipeline.validateModulePayload(BackupSection.ASSETS, read.getValue(BackupSection.ASSETS.key), readManifest)
        )
        assertEquals(
            BackupValidationResult.Valid,
            pipeline.validateModulePayload(BackupSection.FAVORITES, read.getValue(BackupSection.FAVORITES.key), readManifest)
        )
        assertEquals(
            BackupValidationResult.Valid,
            pipeline.validateAssetBinaries(reader.readAssetBinaries(uri).getOrThrow(), readManifest)
        )
        // 二进制被改过时，聚合校验仍然能发现
        assertTrue(
            pipeline.validateAssetBinaries(
                mapOf("fonts/x.ttf" to byteArrayOf(9, 9, 9)),
                readManifest
            ) is BackupValidationResult.Invalid
        )
    }

    @Test
    fun `readModulePayloads only returns the requested modules`() = runTest {
        stageInMemoryFile()

        val payloads = mapOf(
            BackupSection.FAVORITES.key to "[]",
            BackupSection.PLAYLISTS.key to """{"playlists":[]}""",
            BackupSection.SEARCH_HISTORY.key to "[]"
        )
        writer.write(uri, BackupManifest(), payloads).getOrThrow()

        assertEquals(
            mapOf(BackupSection.PLAYLISTS.key to """{"playlists":[]}"""),
            reader.readModulePayloads(uri, listOf(BackupSection.PLAYLISTS.key)).getOrThrow()
        )
        assertEquals(payloads, reader.readAllModulePayloads(uri).getOrThrow())
    }

    @Test
    fun `v3 archive with legacy module keys is mapped to v4 modules on read`() = runTest {
        stageInMemoryFile()

        val legacyPayloads = mapOf(
            "global_settings" to """[{"key":"app_theme_mode","type":"string","stringValue":"dark"}]""",
            "equalizer" to """[{"key":"equalizer_enabled","type":"boolean","booleanValue":true}]""",
            "transitions" to """[{"id":1,"playlistId":"p1","settings":{"mode":"CROSSFADE","durationMs":2000}}]""",
            "engagement_stats" to """[{"songId":"song-1","playCount":3}]""",
            "artist_images" to """[{"artistName":"A","imageUrl":"https://cdn.example.com/a.jpg"}]""",
            "ai_usage_logs" to """[{"timestamp":100,"provider":"openai","model":"gpt","promptTokens":5,"outputTokens":6}]""",
            "cookies" to """{"netease":{"MUSIC_U":"abc"},"qqmusic":{"qqmusic_key":"def"}}""",
            "playback_history" to """[{"songId":"song-1","timestamp":100,"durationMs":1000}]"""
        )
        val manifest = BackupManifest(
            schemaVersion = 3,
            appVersion = "1.8.0",
            createdAt = 1_600_000_000_000,
            deviceInfo = DeviceInfo()
        )

        writer.write(uri, manifest, legacyPayloads).getOrThrow()

        val readManifest = reader.readManifest(uri).getOrThrow()
        assertEquals(3, readManifest.schemaVersion)
        listOf("global_settings", "equalizer", "transitions", "engagement_stats", "artist_images", "ai_usage_logs", "cookies")
            .forEach { legacyKey -> assertFalse(legacyKey in readManifest.modules, "'$legacyKey' 不应出现在 v4 模块表里") }
        listOf("settings", "listening_stats", "library", "ai", "credentials", "playback_history")
            .forEach { key -> assertTrue(key in readManifest.modules, "'$key' 应由旧模块映射生成") }

        val payloads = reader.readAllModulePayloads(uri).getOrThrow()
        assertTrue(payloads.getValue("settings").contains("\"preferences\""))
        assertTrue(payloads.getValue("settings").contains("equalizer_enabled"))
        assertTrue(payloads.getValue("settings").contains("\"transitionRules\""))
        assertEquals(legacyPayloads["engagement_stats"], payloads["listening_stats"])
        assertTrue(payloads.getValue("library").contains("\"artists\""))
        assertTrue(payloads.getValue("ai").contains("\"usageLogs\""))
        val credentials = com.google.gson.JsonParser.parseString(payloads.getValue("credentials")).asJsonObject
        assertEquals(
            "MUSIC_U=abc",
            credentials.getAsJsonObject("netease").get("cookies").asString
        )
        assertEquals(
            "qqmusic_key=def",
            credentials.getAsJsonObject("qqmusic").get("cookies").asString
        )
        assertEquals(legacyPayloads["playback_history"], payloads["playback_history"])
    }

    @Test
    fun `pxpbak export can be read back as playback history`() = runTest {
        stageInMemoryFile()

        val history = listOf(
            PlaybackHistoryBackupEntry(
                songId = "netease_123",
                timestamp = 1_700_000_000_000,
                durationMs = 180_000
            )
        )
        val manifest = BackupManifest(
            createdAt = 1_700_000_000_000,
            deviceInfo = DeviceInfo(model = "Pixel 7 Pro", systemVersion = "14")
        )

        writer.writeExternalFormat(
            uri = uri,
            manifest = manifest,
            modulePayloads = mapOf(
                BackupSection.PLAYBACK_HISTORY.key to gson.toJson(history)
            )
        ).getOrThrow()

        // 回归：playHistory 位于文件头 128 字节之后，必须仍能识别为外部格式
        val readManifest = reader.readManifest(uri).getOrThrow()
        assertTrue(readManifest.modules.containsKey(BackupSection.PLAYBACK_HISTORY.key))

        val payload = reader.readModulePayload(uri, BackupSection.PLAYBACK_HISTORY.key).getOrThrow()
        val entries = gson.fromJson(payload, Array<PlaybackHistoryBackupEntry>::class.java)
        assertEquals(1, entries.size)
        assertEquals("netease_123", entries[0].songId)
        assertEquals(180_000L, entries[0].durationMs)
    }

    @Test
    fun `pxpbak export without playback history fails instead of writing an empty file`() = runTest {
        stageInMemoryFile()

        val result = writer.writeExternalFormat(
            uri = uri,
            manifest = BackupManifest(),
            modulePayloads = mapOf(BackupSection.FAVORITES.key to "[]")
        )

        assertTrue(result.isFailure)
    }
}
