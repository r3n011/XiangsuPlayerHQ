package com.theveloper.pixelplay.data.backup.module

import com.theveloper.pixelplay.data.backup.model.BackupSection
import com.theveloper.pixelplay.data.backup.model.ModuleRestoreReport
import com.theveloper.pixelplay.data.backup.model.RestoreMode

/**
 * 单个备份模块的导入/导出实现。
 *
 * 每个模块负责自己的 JSON payload（字段契约见 docs/backup-format-v4.md），
 * assets 模块额外通过 [exportAssets] 提供二进制条目、通过三参数 [restore] 接收二进制。
 */
interface BackupModuleHandler {
    val section: BackupSection

    /** 序列化本模块数据为 JSON 字符串（UTF-8 原始字节会参与 sha256）。 */
    suspend fun export(): String

    /**
     * 导出前的轻量条目数估算，只用于 UI 展示。
     * 返回 0 表示该模块无法低成本估算（UI 不显示条目数）。
     */
    suspend fun estimateEntryCount(): Int = 0

    /** assets 模块的二进制条目：key 为相对路径（如 `fonts/x.ttf`）。其它模块返回空。 */
    suspend fun exportAssets(): Map<String, ByteArray> = emptyMap()

    /** 恢复前快照（用于失败回滚）。 */
    suspend fun snapshot(): String

    /** 按 [mode] 恢复，并返回逐模块结果。 */
    suspend fun restore(payload: String, mode: RestoreMode): ModuleRestoreReport

    /** assets 二进制恢复；只有 assets 模块覆写。 */
    suspend fun restore(
        payload: String,
        mode: RestoreMode,
        assets: Map<String, ByteArray>
    ): ModuleRestoreReport = restore(payload, mode)

    /** 回滚到 [snapshot] 捕获的状态。 */
    suspend fun rollback(snapshot: String)

    /** 便捷重载：默认合并模式。 */
    suspend fun restore(payload: String): ModuleRestoreReport = restore(payload, RestoreMode.MERGE)
}
