package com.theveloper.pixelplay.utils

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.mutableStateOf
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 冷启动优化工具：把「与首屏无关的初始化」挪到首帧绘制完成之后执行。
 *
 * 为什么需要它：冷启动时主线程在首帧之前的每一毫秒都会直接变成用户可见的等待。
 * 像统计 SDK 初始化、WorkManager 周期任务调度、JS 引擎预热这类工作，
 * 放到首帧之后执行既不影响功能，又能把时间还给首帧。
 *
 * 实现说明：
 * - 等的是「首帧真正绘制出来」（[markFirstFrameDrawn]，由 Activity 在首帧之后调用），
 *   而不是固定的帧数——后者会在界面还没画出来时就触发；
 * - 兜底：万一进程没有可见 UI、永远收不到首帧（例如只有后台服务的无界面启动），
 *   超过 [FALLBACK_DELAY_MS] 后也会在主线程上执行一次，保证初始化不会永远不执行；
 * - 调用线程不是主线程时会自动切回主线程再排队。
 */
object AppStartup {

    private const val FALLBACK_DELAY_MS = 1_500L

    private val mainHandler = Handler(Looper.getMainLooper())
    private val firstFrameDrawn = AtomicBoolean(false)
    private val firstFrameWaiters = ArrayList<() -> Unit>()
    private val coldStartSplashAvailable = AtomicBoolean(true)

    /**
     * NavHost 的起始页已完成首次组合（进程级，只置一次）。MainActivity 据此决定何时放行
     * 系统启动画面：首页那十几个 ViewModel 的构造是启动期最大的一块主线程工作，
     * 让它发生在静态启动画面后面，而不是品牌动画里。
     */
    val startDestinationComposed = mutableStateOf(false)

    fun markStartDestinationComposed() {
        startDestinationComposed.value = true
    }

    /**
     * 品牌启动页只在进程冷启动时播放一次（你选的口径）：界面重建（切深色 / 换语言 /
     * 从后台回来）直接进主界面，不再等一遍动画。本进程内只有第一次调用返回 true。
     */
    fun consumeColdStartSplash(): Boolean = coldStartSplashAvailable.compareAndSet(true, false)

    /**
     * 首帧真正绘制出来之后由 Activity 调用。此前注册的 [runAfterFirstFrame] 回调随之执行。
     * 原实现用 Choreographer 等两帧，但 postFrameCallback 不关心有没有东西画出来——
     * Activity 还没 inflate 就触发了，WorkManager 初始化正好砸在首帧窗口里。
     */
    fun markFirstFrameDrawn() {
        if (!firstFrameDrawn.compareAndSet(false, true)) return
        val toRun: List<() -> Unit>
        synchronized(firstFrameWaiters) {
            toRun = firstFrameWaiters.toList()
            firstFrameWaiters.clear()
        }
        mainHandler.post { toRun.forEach { runCatching(it) } }
    }

    /**
     * 在首帧绘制完成后（主线程）执行 [block]，且保证只会执行一次。
     * 同一进程内多次调用互不影响，各自独立排队。
     */
    fun runAfterFirstFrame(block: () -> Unit) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { runAfterFirstFrame(block) }
            return
        }

        if (firstFrameDrawn.get()) {
            runCatching(block)
            return
        }

        val dispatched = AtomicBoolean(false)
        val runOnce: () -> Unit = {
            if (dispatched.compareAndSet(false, true)) {
                runCatching(block)
            }
        }

        // 兜底：无界面进程（只有后台服务）永远等不到首帧，也要在有限时间内完成初始化
        mainHandler.postDelayed(Runnable { runOnce() }, FALLBACK_DELAY_MS)
        synchronized(firstFrameWaiters) {
            firstFrameWaiters.add(runOnce)
        }
    }
}

/**
 * 启动计时：记录进程启动起点，供启动动画按**设备实际加载耗时**自适应。
 *
 * 启动动画不应该在加载耗时之上再叠加一段固定等待：设备越快动画越完整，
 * 设备越慢动画越短，整体「启动 → 进入主界面」的观感时长基本恒定。
 */
object StartupTiming {

    /** 动画最短时长：再慢的设备也保留一点过渡，避免硬切 */
    private const val MIN_DURATION_MS = 160L

    private var startMs = 0L

    /** 在 Application.onCreate 最前面调用（越早越准确） */
    fun markProcessStart() {
        if (startMs == 0L) startMs = SystemClock.uptimeMillis()
    }

    /** 从进程启动到现在的耗时（毫秒） */
    fun elapsedMs(): Long =
        if (startMs == 0L) 0L else (SystemClock.uptimeMillis() - startMs).coerceAtLeast(0L)

    /**
     * 自适应动画时长：从 [budgetMs] 预算里扣掉已经花掉的加载时间。
     * 例：预算 600ms，设备已加载 150ms → 动画 450ms；已加载 800ms → 动画取下限 160ms。
     */
    fun adaptiveDurationMs(budgetMs: Long): Int =
        (budgetMs - elapsedMs()).coerceIn(MIN_DURATION_MS, budgetMs).toInt()
}
