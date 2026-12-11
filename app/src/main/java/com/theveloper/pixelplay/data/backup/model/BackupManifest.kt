package com.theveloper.pixelplay.data.backup.model

import com.google.gson.annotations.SerializedName

/**
 * v4 备份 manifest。
 *
 * 字段名与 docs/backup-format-v4.md 逐字一致（camelCase）。读取旧文件时缺失字段
 * 由默认值兜底（Gson 会跳过不存在的字段）。
 */
data class BackupManifest(
    @SerializedName("schemaVersion") val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    @SerializedName("minReaderVersion") val minReaderVersion: Int = CURRENT_SCHEMA_VERSION,
    @SerializedName("appVersion") val appVersion: String = "",
    @SerializedName("buildNumber") val buildNumber: String = "",
    @SerializedName("platform") val platform: String = PLATFORM_ANDROID,
    @SerializedName("createdAt") val createdAt: Long = System.currentTimeMillis(),
    @SerializedName("createdAtIso") val createdAtIso: String = "",
    @SerializedName("deviceInfo") val deviceInfo: DeviceInfo = DeviceInfo(),
    @SerializedName("modules") val modules: Map<String, BackupModuleInfo> = emptyMap()
) {
    /**
     * 旧 v1/v2/v3 备份没有 minReaderVersion，反序列化后会保留默认值 4 ——
     * 因此判断旧包只能看 schemaVersion，不能用 minReaderVersion。
     */
    val isLegacy: Boolean
        get() = schemaVersion < CURRENT_SCHEMA_VERSION

    companion object {
        const val CURRENT_SCHEMA_VERSION = 4
        const val MIN_SUPPORTED_VERSION = 1
        const val MANIFEST_FILENAME = "manifest.json"
        const val PLATFORM_ANDROID = "android"
        const val PLATFORM_IOS = "ios"
    }
}

data class DeviceInfo(
    @SerializedName("manufacturer") val manufacturer: String = "",
    @SerializedName("model") val model: String = "",
    @SerializedName("systemVersion") val systemVersion: String = "",
    /** 仅安卓历史字段，v4 用 systemVersion；保留以兼容旧文件。 */
    @SerializedName("androidVersion") val androidVersion: Int = 0
)

data class BackupModuleInfo(
    @SerializedName("checksum") val checksum: String = "",
    @SerializedName("entryCount") val entryCount: Int = 0,
    @SerializedName("sizeBytes") val sizeBytes: Long = 0,
    @SerializedName("sensitive") val sensitive: Boolean = false
)
