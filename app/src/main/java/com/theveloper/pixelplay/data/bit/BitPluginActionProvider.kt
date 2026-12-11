package com.theveloper.pixelplay.data.bit

import com.theveloper.pixelplay.data.plugin.XSPluginRecord
import com.theveloper.pixelplay.data.plugin.XsPluginManager
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 把已安装插件动态映射成 Bit 可调用的工具。
 *
 * 覆盖插件总览、控制面板、快捷动作、启用与停用；每次 [actions] 重新读取注册表，
 * 新安装 / 新启用的插件会立即进入能力清单。
 */
@Singleton
class BitPluginActionProvider @Inject constructor(
    private val pluginManager: XsPluginManager,
    private val bridgeHolder: BitBridgeHolder
) : BitActionProvider {

    private val bridge: BitBridge
        get() = bridgeHolder.bridge

    override suspend fun actions(): List<BitAction> {
        val installed = pluginManager.installed.value
        val enabled = installed.filter { it.enabled }
        val result = ArrayList<BitAction>()
        result.add(pluginListAction(enabled))
        result.add(pluginStatusAction())

        for (plugin in installed) {
            result.add(openAction(plugin))
            if (!plugin.enabled) {
                result.add(enableAction(plugin))
                continue
            }
            val actionIds = plugin.manifest.playerActions.map { it.id }
            if (actionIds.isNotEmpty()) {
                result.add(invokeAction(plugin, actionIds))
            }
            for (playerAction in plugin.manifest.playerActions) {
                result.add(
                    BitAction(
                        id = "plugin.${plugin.id}.action.${playerAction.id}",
                        title = "${plugin.manifest.name}：${playerAction.title.ifBlank { playerAction.id }}",
                        detail = "调用插件 ${plugin.manifest.name} 提供的「${playerAction.title.ifBlank { playerAction.id }}」动作。",
                        category = BitActionCategory.PLUGIN
                    ) {
                        pluginManager.runAction(plugin.id, playerAction.id)
                        BitActionResult("已触发「${plugin.manifest.name}」的动作 ${playerAction.id}")
                    }
                )
            }
            result.add(disableAction(plugin))
        }
        return result
    }

    private fun pluginListAction(enabled: List<XSPluginRecord>): BitAction = BitAction(
        id = "plugin.list",
        title = "列出已启用插件及其可调用动作",
        detail = "读取当前已启用插件清单、能力与可调用的动作，用于规划涉及插件的任务。",
        category = BitActionCategory.PLUGIN
    ) {
        if (enabled.isEmpty()) return@BitAction BitActionResult("当前没有已启用的插件")
        val lines = enabled.map { plugin ->
            val caps = plugin.manifest.capabilities.joinToString("/") { it.id }
            val acts = plugin.manifest.playerActions.joinToString("、") {
                "${it.title}(${it.id})"
            }
            "${plugin.manifest.name} [${plugin.id}] 能力：$caps" +
                if (acts.isEmpty()) "" else "；动作：$acts"
        }
        BitActionResult("已启用 ${enabled.size} 个插件：\n" + lines.joinToString("\n"))
    }

    private fun pluginStatusAction(): BitAction = BitAction(
        id = "plugin.status",
        title = "查看插件总览",
        detail = "列出全部已安装插件（含未启用）及其能力与动作。可用 plugin.enable 启用。",
        category = BitActionCategory.PLUGIN
    ) {
        val plugins = pluginManager.installed.value
        if (plugins.isEmpty()) return@BitAction BitActionResult("当前还没有安装任何插件")
        val lines = plugins.map { plugin ->
            val state = if (plugin.enabled) "已启用" else "未启用"
            val caps = plugin.manifest.capabilities.joinToString("/") { it.id }
            val acts = plugin.manifest.playerActions.joinToString("、") { "${it.title}(${it.id})" }
            buildString {
                append("${plugin.manifest.name} [${plugin.id}] · $state · 能力：$caps")
                if (acts.isNotEmpty()) append(" · 动作：$acts")
                if (!plugin.lastError.isNullOrBlank()) append(" · 最近错误：${plugin.lastError}")
            }
        }
        BitActionResult(lines.joinToString("\n"))
    }

    private fun openAction(plugin: XSPluginRecord): BitAction = BitAction(
        id = "plugin.${plugin.id}.open",
        title = "打开「${plugin.manifest.name}」控制面板",
        detail = "打开插件 ${plugin.manifest.name} 的控制/设置页面，用户可在其中完成需要人工确认的操作。",
        category = BitActionCategory.PLUGIN,
        focusAnchorId = "tab.settings"
    ) {
        if (!bridge.openPluginCenter(plugin.id)) {
            throw BitActionError.Unavailable("界面没有响应「打开插件控制面板」请求")
        }
        BitActionResult("已请求打开「${plugin.manifest.name}」控制面板")
    }

    private fun enableAction(plugin: XSPluginRecord): BitAction = BitAction(
        id = "plugin.${plugin.id}.enable",
        title = "启用插件「${plugin.manifest.name}」",
        detail = "启用插件 ${plugin.manifest.name}，启用后它的能力与动作才能被调用。",
        category = BitActionCategory.PLUGIN,
        focusAnchorId = "tab.settings"
    ) {
        pluginManager.enable(plugin.id)
        BitActionResult("已请求启用「${plugin.manifest.name}」")
    }

    private fun disableAction(plugin: XSPluginRecord): BitAction = BitAction(
        id = "plugin.${plugin.id}.disable",
        title = "停用插件「${plugin.manifest.name}」",
        detail = "停用插件 ${plugin.manifest.name}。停用后其能力与动作将不可调用。",
        category = BitActionCategory.PLUGIN
    ) {
        pluginManager.disable(plugin.id)
        BitActionResult("已停用「${plugin.manifest.name}」")
    }

    private fun invokeAction(plugin: XSPluginRecord, actionIds: List<String>): BitAction = BitAction(
        id = "plugin.${plugin.id}.invoke",
        title = "触发「${plugin.manifest.name}」的快捷动作",
        detail = "按动作 id 触发插件动作。可用动作：${
            plugin.manifest.playerActions.joinToString("、") { "${it.title}(${it.id})" }
        }。",
        category = BitActionCategory.PLUGIN,
        params = listOf(
            BitParam(
                "actionId",
                BitParamType.OPTION,
                true,
                "插件动作 id",
                actionIds
            )
        )
    ) { input ->
        val actionId = input.requiredString("actionId")
        pluginManager.runAction(plugin.id, actionId)
        BitActionResult("已触发「${plugin.manifest.name}」的动作 $actionId")
    }
}
