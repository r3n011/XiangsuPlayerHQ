package com.theveloper.pixelplay.data.ai.ondevice

import android.os.Build
import com.theveloper.pixelplay.BuildConfig

/**
 * 端侧 AI 引擎（ONNX Runtime）在本机能不能用。
 *
 * ONNX Runtime 自 1.22.0（首个满足 16KB 对齐的版本）起 minSdk 就是 24，而软件最低支持 Android 6（API 23），
 * 清单里用 `tools:overrideLibrary` 放行了合并。代价是 API 23 上原生库加载不了：
 * 所以**所有**会碰引擎的入口都先过这里，别让 UnsatisfiedLinkError 冒到上层。
 */
object OnDeviceAiEngine {

    /** 引擎原生库要求的最低系统版本（Android 7.0） */
    const val MIN_SDK = Build.VERSION_CODES.N

    fun isSupported(): Boolean = BuildConfig.ONDEVICE_AI_ENABLED && Build.VERSION.SDK_INT >= MIN_SDK

    /**
     * 执行一段会碰引擎的代码：系统版本不够、或原生库 / 类加载失败时返回 failure，
     * 而不是把 Error 抛给调用方。
     */
    inline fun <T> guard(block: () -> T): Result<T> = try {
        if (!isSupported()) {
            Result.failure(UnsupportedOperationException("on-device AI needs Android ${MIN_SDK}+"))
        } else {
            Result.success(block())
        }
    } catch (e: LinkageError) {
        // UnsatisfiedLinkError / NoClassDefFoundError 都在这类里
        Result.failure(e)
    } catch (e: Exception) {
        Result.failure(e)
    }
}
