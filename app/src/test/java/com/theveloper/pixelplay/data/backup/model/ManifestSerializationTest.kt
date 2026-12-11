package com.theveloper.pixelplay.data.backup.model

import com.google.gson.GsonBuilder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** manifest.json v4 的字段名与默认值契约（docs/backup-format-v4.md §2）。 */
class ManifestSerializationTest {

    private val gson = GsonBuilder().create()

    @Test
    fun `serializes every v4 manifest field with camelCase names`() {
        val manifest = BackupManifest(
            schemaVersion = 4,
            minReaderVersion = 4,
            appVersion = "1.9.0",
            buildNumber = "82",
            platform = BackupManifest.PLATFORM_ANDROID,
            createdAt = 1_765_324_800_000,
            createdAtIso = "2026-12-10T06:40:00Z",
            deviceInfo = DeviceInfo(manufacturer = "Google", model = "Pixel 7", systemVersion = "14"),
            modules = mapOf(
                "favorites" to BackupModuleInfo(checksum = "sha256:abc", entryCount = 3, sizeBytes = 100)
            )
        )

        val json = gson.toJson(manifest)

        assertTrue(json.contains("\"schemaVersion\":4"))
        assertTrue(json.contains("\"minReaderVersion\":4"))
        assertTrue(json.contains("\"appVersion\":\"1.9.0\""))
        assertTrue(json.contains("\"buildNumber\":\"82\""))
        assertTrue(json.contains("\"platform\":\"android\""))
        assertTrue(json.contains("\"createdAt\":1765324800000"))
        assertTrue(json.contains("\"createdAtIso\":\"2026-12-10T06:40:00Z\""))
        assertTrue(json.contains("\"systemVersion\":\"14\""))
        assertTrue(json.contains("\"checksum\":\"sha256:abc\""))
        assertFalse(json.contains("\"appVersionCode\""))
    }

    @Test
    fun `deserializes a v4 manifest`() {
        val json = """
            {
              "schemaVersion": 4,
              "minReaderVersion": 4,
              "appVersion": "1.9.0",
              "buildNumber": "82",
              "platform": "ios",
              "createdAt": 1765324800000,
              "createdAtIso": "2026-12-10T06:40:00Z",
              "deviceInfo": {"manufacturer":"Apple","model":"iPhone","systemVersion":"18.0"},
              "modules": {"library": {"checksum":"sha256:def","entryCount":10,"sizeBytes":2048,"sensitive":false}}
            }
        """.trimIndent()

        val manifest = gson.fromJson(json, BackupManifest::class.java)

        assertEquals(4, manifest.schemaVersion)
        assertEquals(4, manifest.minReaderVersion)
        assertEquals("ios", manifest.platform)
        assertEquals("2026-12-10T06:40:00Z", manifest.createdAtIso)
        assertEquals("iPhone", manifest.deviceInfo.model)
        assertEquals(10, manifest.modules.getValue("library").entryCount)
        assertFalse(manifest.isLegacy)
    }

    @Test
    fun `deserializes a legacy v3 manifest with defaults for new fields`() {
        val json = """
            {
              "schemaVersion": 3,
              "appVersion": "1.8.0",
              "createdAt": 1600000000000,
              "deviceInfo": {"model":"Pixel","androidVersion":34},
              "modules": {"favorites": {"checksum":"sha256:abc","entryCount":1,"sizeBytes":10}}
            }
        """.trimIndent()

        val manifest = gson.fromJson(json, BackupManifest::class.java)

        assertEquals(3, manifest.schemaVersion)
        assertTrue(manifest.isLegacy)
        // 旧文件没有 minReaderVersion，反序列化后是默认值 4 —— 因此不能据此判断版本
        assertEquals(BackupManifest.CURRENT_SCHEMA_VERSION, manifest.minReaderVersion)
        assertEquals(BackupManifest.PLATFORM_ANDROID, manifest.platform)
        assertEquals("", manifest.buildNumber)
        assertEquals("", manifest.createdAtIso)
        assertEquals(34, manifest.deviceInfo.androidVersion)
    }

    @Test
    fun `unknown fields are ignored and module info defaults are safe`() {
        val json = """
            {
              "schemaVersion": 4,
              "futureField": {"nested": true},
              "modules": {"favorites": {}}
            }
        """.trimIndent()

        val manifest = gson.fromJson(json, BackupManifest::class.java)
        val info = manifest.modules.getValue("favorites")

        assertEquals("", info.checksum)
        assertEquals(0, info.entryCount)
        assertEquals(0L, info.sizeBytes)
        assertFalse(info.sensitive)
    }

    @Test
    fun `default manifest is current schema android`() {
        val manifest = BackupManifest()

        assertEquals(4, manifest.schemaVersion)
        assertEquals(4, manifest.minReaderVersion)
        assertEquals("android", manifest.platform)
        assertFalse(manifest.isLegacy)
        assertTrue(manifest.createdAt > 0)
    }
}
