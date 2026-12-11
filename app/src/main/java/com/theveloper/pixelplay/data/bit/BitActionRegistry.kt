package com.theveloper.pixelplay.data.bit

import javax.inject.Inject
import javax.inject.Singleton

/**
 * App 内所有可被 Bit 调用的动作的唯一数据源。
 *
 * 内置动作由 [BitCoreActionProvider] 提供，插件动作由 [BitPluginActionProvider] 动态提供；
 * 每个用户回合开始前调用 [reload] 刷新快照。
 */
@Singleton
class BitActionRegistry @Inject constructor(
    private val coreProvider: BitCoreActionProvider,
    private val pluginProvider: BitPluginActionProvider
) {
    private val providers: List<BitActionProvider> = listOf(coreProvider, pluginProvider)
    private var snapshot: Map<String, BitAction> = emptyMap()
    private var orderedIds: List<String> = emptyList()

    /** 当前动作快照。 */
    val allActions: List<BitAction>
        get() = orderedIds.mapNotNull { snapshot[it] }

    /** 当前动作总数。 */
    val actionCount: Int
        get() = orderedIds.size

    /** 重新拉取全部动作。 */
    suspend fun reload() {
        val map = LinkedHashMap<String, BitAction>()
        for (provider in providers) {
            for (action in provider.actions()) {
                if (!map.containsKey(action.id)) {
                    map[action.id] = action
                }
            }
        }
        snapshot = map
        orderedIds = map.keys.toList()
    }

    /** 按 id 查找动作。 */
    fun action(id: String): BitAction? = snapshot[id]

    /** 按分类统计动作数量，用于提示词与设置页展示。 */
    fun categorySummary(): List<Pair<BitActionCategory, Int>> {
        val counts = HashMap<BitActionCategory, Int>()
        for (action in allActions) {
            counts[action.category] = (counts[action.category] ?: 0) + 1
        }
        return BitActionCategory.entries.mapNotNull { category ->
            val count = counts[category] ?: return@mapNotNull null
            if (count <= 0) null else category to count
        }
    }

    /** 生成给模型的完整工具清单。 */
    fun promptCatalog(): String {
        val lines = ArrayList<String>()
        var index = 1
        for (category in BitActionCategory.entries) {
            val actions = allActions.filter { it.category == category }
            if (actions.isEmpty()) continue
            lines.add("【${category.displayName}】")
            for (action in actions) {
                lines.add(action.promptLine(index))
                index++
            }
        }
        return lines.joinToString("\n")
    }

    /** 统一校验参数并执行工具；失败抛 [BitActionError]。 */
    suspend fun perform(id: String, raw: Map<String, Any?>): BitActionResult {
        val action = snapshot[id] ?: throw BitActionError.Unavailable("未注册的动作 $id")
        action.validate(raw)
        return try {
            action.executor(BitActionInput(raw))
        } catch (e: BitActionError) {
            throw e
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            throw BitActionError.Failed(e.message ?: e.javaClass.simpleName)
        }
    }
}
