package com.theveloper.pixelplay.presentation.focus

import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** 番茄专注钟阶段：专注 / 短休息 / 长休息。 */
enum class FocusClockPhase { FOCUS, SHORT_BREAK, LONG_BREAK }

data class FocusClockState(
    val visible: Boolean = false,
    val phase: FocusClockPhase = FocusClockPhase.FOCUS,
    val running: Boolean = false,
    val totalMillis: Long = 25 * 60_000L,
    val remainingMillis: Long = 25 * 60_000L,
    val completedFocusSessions: Int = 0,
    val focusMinutes: Int = 25,
    val shortBreakMinutes: Int = 5,
    val longBreakMinutes: Int = 15,
    val longBreakEvery: Int = 4,
    val showSettings: Boolean = false
) {
    /** 0f（刚开始）→ 1f（倒计时结束），供圆环进度使用。 */
    val progress: Float
        get() = if (totalMillis > 0L) {
            (1f - remainingMillis.toFloat() / totalMillis.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
}

/**
 * 全局番茄专注钟状态机（无 Context / 无通知，仅服务 App 内悬浮小窗）。
 * 使用单调时钟（elapsedRealtime）计时，不依赖帧刷新，不会因为界面卡顿产生漂移。
 */
object FocusClockController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(FocusClockState())
    val state: StateFlow<FocusClockState> = _state.asStateFlow()

    private var timerJob: Job? = null
    private var endAtElapsedMs: Long = 0L

    private fun durationFor(
        state: FocusClockState,
        phase: FocusClockPhase = state.phase
    ): Long = when (phase) {
        FocusClockPhase.FOCUS -> state.focusMinutes.coerceIn(1, 180) * 60_000L
        FocusClockPhase.SHORT_BREAK -> state.shortBreakMinutes.coerceIn(1, 60) * 60_000L
        FocusClockPhase.LONG_BREAK -> state.longBreakMinutes.coerceIn(1, 120) * 60_000L
    }

    private fun nextPhaseAfter(state: FocusClockState, fromFocus: Boolean): FocusClockPhase {
        return if (state.phase == FocusClockPhase.FOCUS) {
            val nextCount = if (fromFocus) state.completedFocusSessions + 1 else state.completedFocusSessions
            val every = state.longBreakEvery.coerceAtLeast(1)
            if (nextCount > 0 && nextCount % every == 0) FocusClockPhase.LONG_BREAK
            else FocusClockPhase.SHORT_BREAK
        } else {
            FocusClockPhase.FOCUS
        }
    }

    fun show() {
        _state.update { it.copy(visible = true) }
    }

    fun dismiss() {
        cancelTimer()
        _state.update { it.copy(visible = false, running = false) }
    }

    fun toggleRunning() {
        if (_state.value.running) pause() else start()
    }

    fun start() {
        val current = _state.value
        if (current.running) return
        if (current.remainingMillis <= 0L) {
            val total = durationFor(current)
            _state.update { it.copy(totalMillis = total, remainingMillis = total) }
        }
        val remaining = _state.value.remainingMillis.coerceAtLeast(1L)
        endAtElapsedMs = SystemClock.elapsedRealtime() + remaining
        _state.update { it.copy(running = true) }
        timerJob?.cancel()
        timerJob = scope.launch {
            while (isActive) {
                val snapshot = _state.value
                if (!snapshot.running) break
                val left = endAtElapsedMs - SystemClock.elapsedRealtime()
                if (left <= 0L) {
                    finishPhase(completedNaturally = true)
                    break
                }
                _state.update { s ->
                    if (s.running) s.copy(remainingMillis = left.coerceAtLeast(0L)) else s
                }
                delay(100L)
            }
        }
    }

    fun pause() {
        cancelTimer()
        _state.update { it.copy(running = false) }
    }

    fun reset() {
        cancelTimer()
        _state.update { current ->
            val total = durationFor(current)
            current.copy(running = false, totalMillis = total, remainingMillis = total)
        }
    }

    /** 跳到下一个阶段；手动跳过专注阶段不计入已完成番茄数。 */
    fun skip() {
        cancelTimer()
        finishPhase(completedNaturally = false)
    }

    fun selectPhase(phase: FocusClockPhase) {
        cancelTimer()
        _state.update { current ->
            val total = durationFor(current, phase)
            current.copy(
                phase = phase,
                running = false,
                totalMillis = total,
                remainingMillis = total
            )
        }
    }

    fun toggleSettings() {
        _state.update { it.copy(showSettings = !it.showSettings) }
    }

    /** 调整时长（单位：分钟）；当前阶段未运行时同步刷新剩余时间。 */
    fun adjustDuration(phase: FocusClockPhase, deltaMinutes: Int) {
        if (deltaMinutes == 0) return
        _state.update { current ->
            val updated = when (phase) {
                FocusClockPhase.FOCUS -> current.copy(
                    focusMinutes = (current.focusMinutes + deltaMinutes).coerceIn(1, 180)
                )
                FocusClockPhase.SHORT_BREAK -> current.copy(
                    shortBreakMinutes = (current.shortBreakMinutes + deltaMinutes).coerceIn(1, 60)
                )
                FocusClockPhase.LONG_BREAK -> current.copy(
                    longBreakMinutes = (current.longBreakMinutes + deltaMinutes).coerceIn(1, 120)
                )
            }
            if (updated.phase == phase && !updated.running) {
                val total = durationFor(updated, phase)
                updated.copy(totalMillis = total, remainingMillis = total)
            } else {
                updated
            }
        }
    }

    private fun finishPhase(completedNaturally: Boolean) {
        cancelTimer()
        _state.update { current ->
            val nextPhase = nextPhaseAfter(current, fromFocus = completedNaturally)
            val nextCompleted = if (completedNaturally && current.phase == FocusClockPhase.FOCUS) {
                current.completedFocusSessions + 1
            } else {
                current.completedFocusSessions
            }
            val withNext = current.copy(
                phase = nextPhase,
                completedFocusSessions = nextCompleted,
                running = false
            )
            val total = durationFor(withNext, nextPhase)
            withNext.copy(totalMillis = total, remainingMillis = total)
        }
    }

    private fun cancelTimer() {
        timerJob?.cancel()
        timerJob = null
    }
}
