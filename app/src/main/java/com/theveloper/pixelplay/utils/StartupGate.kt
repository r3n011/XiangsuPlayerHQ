package com.theveloper.pixelplay.utils

import androidx.compose.runtime.staticCompositionLocalOf
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import timber.log.Timber

/**
 * 启动闸门：品牌启动页播完（热启动则是主内容首帧之后）才放行与首屏无关的一次性工作。
 *
 * 冷启动那约 1.2 秒的品牌动画是用户唯一会盯着看的动画，任何落在这段时间里的主线程工作
 * （全曲库加载、WorkManager 初始化、JS 引擎预热、MediaStore 查询…）都会直接表现成掉帧。
 * 闸门只开放一次：开放前注册的回调在开放时按注册顺序执行，开放后注册的立即执行。
 * 所有方法都必须在主线程调用。
 */
@Singleton
class StartupGate @Inject constructor() {

    private val lock = Any()
    private val pending = ArrayList<() -> Unit>()
    private val _isOpen = MutableStateFlow(false)

    val isOpen: StateFlow<Boolean> = _isOpen.asStateFlow()

    fun open() {
        val toRun: List<() -> Unit>
        synchronized(lock) {
            if (_isOpen.value) return
            _isOpen.value = true
            toRun = pending.toList()
            pending.clear()
        }
        toRun.forEach { runCatching(it).onFailure { Timber.w(it, "StartupGate callback failed") } }
    }

    /** 闸门开放后在主线程执行 [block]；已经开放则立即执行。 */
    fun whenOpen(block: () -> Unit) {
        val runNow = synchronized(lock) {
            if (_isOpen.value) {
                true
            } else {
                pending += block
                false
            }
        }
        if (runNow) {
            runCatching(block).onFailure { Timber.w(it, "StartupGate callback failed") }
        }
    }

    /** 挂起直到闸门开放；协程版本的 [whenOpen]。 */
    suspend fun await() {
        _isOpen.first { it }
    }
}

/** 组合树内取闸门；没有提供者（预览 / 测试）时视为已开放。 */
val LocalStartupGate = staticCompositionLocalOf<StartupGate> { StartupGate().apply { open() } }
