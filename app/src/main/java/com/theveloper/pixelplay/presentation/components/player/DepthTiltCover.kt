package com.theveloper.pixelplay.presentation.components.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.theveloper.pixelplay.data.ai.ondevice.DiagLog
import com.theveloper.pixelplay.data.ai.ondevice.depth.DEPTH_MAP_SIZE
import com.theveloper.pixelplay.data.ai.ondevice.depth.DepthFrame
import kotlin.math.asin
import kotlin.math.min

/**
 * 封面景深视差。
 *
 * - Android 13（API 33）及以上：用 AGSL 着色器按景深图位移像素 —— 近处（深度大）随倾斜位移得多、
 *   远处不动，再叠一点顺着倾斜方向的柔光；封面放大 6% 给位移留边。
 * - 更低版本：只做整张封面的轻微倾斜（不算景深）。
 *
 * 倾斜来自 `TYPE_GAME_ROTATION_VECTOR`（无磁力计，不受附近磁场干扰）：以效果启动时的姿态为基准，
 * 前后倾 / 左右倾分别映射到 X / Y，低通滤波后写入 Compose 状态；只在状态变化时重绘图层，不重组。
 * 页面不可见时注销传感器；效果关闭或没有景深时什么都不做（返回原 Modifier）。
 */
@Composable
fun Modifier.coverDepthTilt(depth: DepthFrame?, enabled: Boolean, slot: String = "cover"): Modifier {
    val active = enabled && depth != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
    if (!active && depth == null) return this

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current

    // 记住最近一张景深图：效果淡出期间还能用着
    val lastDepth = remember { mutableStateOf<DepthFrame?>(null) }
    if (depth != null) lastDepth.value = depth
    val frame = lastDepth.value ?: return this

    val strength by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = tween(durationMillis = 260),
        label = "coverDepthStrength"
    )
    val tiltX = remember { mutableFloatStateOf(0f) }
    val tiltY = remember { mutableFloatStateOf(0f) }
    val layerSize = remember { mutableStateOf(IntSize.Zero) }

    DisposableEffect(active, lifecycleOwner) {
        val sensorManager = context.getSystemService(SensorManager::class.java)
        val sensor = sensorManager?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
        var baseline: FloatArray? = null
        var registered = false
        // 自动回中：把「稳定握持住的姿态」当作正面基准。
        // 人正常拿手机看屏幕时本来就会略微前倾/后仰，静止片刻后自动把这个角度归零，
        // 只有之后真正倾斜手机才产生视差（不需要把手机掰到完全竖直才是正面视图）。
        var restRoll = 0f
        var restPitch = 0f
        var lastRoll = Float.NaN
        var lastPitch = Float.NaN
        var stillSinceNs = 0L

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val current = FloatArray(9)
                SensorManager.getRotationMatrixFromVector(current, event.values)
                val base = baseline ?: current.copyOf().also { baseline = it }
                // rel = base^T · current（相对效果启动时的姿态）；只需两个元素
                val r02 = base[0] * current[2] + base[3] * current[5] + base[6] * current[8]
                val r21 = base[1] * current[6] + base[4] * current[7] + base[7] * current[8]
                val roll = asin(r02.coerceIn(-1f, 1f))      // 左右倾
                val pitch = asin(r21.coerceIn(-1f, 1f))     // 前后倾

                val nowNs = System.nanoTime()
                val moving = lastRoll.isNaN() ||
                    kotlin.math.abs(roll - lastRoll) > STILL_THRESHOLD_RADIANS ||
                    kotlin.math.abs(pitch - lastPitch) > STILL_THRESHOLD_RADIANS
                lastRoll = roll
                lastPitch = pitch
                if (moving) {
                    stillSinceNs = nowNs
                } else if (stillSinceNs == 0L) {
                    stillSinceNs = nowNs
                }
                if (!moving && nowNs - stillSinceNs > AUTO_RECENTER_DELAY_NS) {
                    // 缓慢把当前稳定姿态设为新的正面：只影响基准，不直接改画面，过渡平滑
                    restRoll += (roll - restRoll) * AUTO_RECENTER_SPEED
                    restPitch += (pitch - restPitch) * AUTO_RECENTER_SPEED
                }

                val targetX = (-(roll - restRoll) / MAX_TILT_RADIANS).coerceIn(-1f, 1f)
                val targetY = ((pitch - restPitch) / MAX_TILT_RADIANS).coerceIn(-1f, 1f)
                tiltX.floatValue += (targetX - tiltX.floatValue) * LOW_PASS
                tiltY.floatValue += (targetY - tiltY.floatValue) * LOW_PASS
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        fun register() {
            if (active && !registered && sensor != null && sensorManager != null) {
                registered = sensorManager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
            }
        }

        fun unregister() {
            if (registered) {
                sensorManager?.unregisterListener(listener)
                registered = false
            }
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> register()
                Lifecycle.Event.ON_PAUSE -> unregister()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) register()

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            unregister()
            tiltX.floatValue = 0f
            tiltY.floatValue = 0f
        }
    }

    return this
        .onSizeChanged { layerSize.value = it }
        .graphicsLayer {
            val s = strength
            if (s <= 0.01f) {
                renderEffect = null
                scaleX = 1f
                scaleY = 1f
                rotationX = 0f
                rotationY = 0f
                return@graphicsLayer
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val size = layerSize.value
                val effect = DepthShaderEffect.effect(
                    slot = slot,
                    frame = frame,
                    width = size.width.toFloat(),
                    height = size.height.toFloat(),
                    tiltX = tiltX.floatValue * s,
                    tiltY = tiltY.floatValue * s,
                    strength = s,
                )
                renderEffect = effect?.asComposeRenderEffect()
                scaleX = 1f + (CONTENT_SCALE - 1f) * s
                scaleY = scaleX
                // ⚡ 整张封面随姿态做轻微透视倾斜（与视差方向一致，幅度收紧，大角度时不露边）
                rotationX = -tiltY.floatValue * s * DEPTH_ROTATION_X_DEGREES
                rotationY = tiltX.floatValue * s * DEPTH_ROTATION_Y_DEGREES
                cameraDistance = maxOf(layerSize.value.width, layerSize.value.height)
                    .coerceAtLeast(1)
                    .toFloat() * 2.5f
            } else {
                // API < 33：没有 AGSL，退化为整张封面轻微倾斜（不算景深）
                renderEffect = null
                scaleX = 1f + 0.03f * s
                scaleY = scaleX
                rotationX = -tiltY.floatValue * PLAIN_TILT_DEGREES * s
                rotationY = tiltX.floatValue * PLAIN_TILT_DEGREES * s
                cameraDistance = maxOf(layerSize.value.width, layerSize.value.height)
                    .coerceAtLeast(1)
                    .toFloat() * 2.5f
            }
        }
}

/**
 * AGSL 景深位移着色器：`content` 是封面图层，`depthMap` 是 256×256 的景深图（BitmapShader）。
 * `tilt` 是近处像素的最大位移（像素），`resolution` 是图层像素尺寸，`strength` 是淡入强度。
 */
private const val DEPTH_SHADER = """
uniform shader content;
uniform shader depthMap;
uniform float2 tilt;
uniform float2 resolution;
uniform float strength;

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / resolution;
    // AGSL 里采样子着色器用 .eval(坐标)，没有全局 sample() 函数
    float d = depthMap.eval(uv * 256.0).r;
    // 以中景为基准做双向视差：近处（d>0.5）朝倾斜方向移，远处（d<0.5）反向移
    float rel = (d - 0.5) * 2.0;
    float2 shifted = fragCoord - rel * tilt * strength;
    // 采样坐标夹在图层内容范围内：倾角很大时也不采到内容外面（避免边缘透明/露底）
    float2 minCoord = float2(0.5, 0.5);
    float2 maxCoord = max(resolution - float2(1.0, 1.0), minCoord);
    return content.eval(clamp(shifted, minCoord, maxCoord));
}
"""

/**
 * API 33+ 的着色器缓存：RuntimeShader 按 [slot] 各缓存一份（普通封面 / 沉浸封面可能同时绘制，
 * 共用同一个 RuntimeShader 会被后设的 uniform 覆盖），景深位图按 `DepthFrame.key` 复用。
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private object DepthShaderEffect {
    private val shaders = java.util.concurrent.ConcurrentHashMap<String, RuntimeShader>()
    private var bitmapKey: String? = null
    private var bitmapShader: BitmapShader? = null

    @Synchronized
    fun effect(
        slot: String,
        frame: DepthFrame,
        width: Float,
        height: Float,
        tiltX: Float,
        tiltY: Float,
        strength: Float,
    ): RenderEffect? {
        if (width < 1f || height < 1f) return null
        if (bitmapKey != frame.key) {
            val bitmap = toDepthBitmap(frame.map)
            bitmapShader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            bitmapKey = frame.key
        }
        val depthShader = bitmapShader ?: return null
        // 着色器编译失败（老驱动等）只记录一次并停用效果，绝不把异常抛进绘制流程导致崩溃
        val runtimeShader = shaders[slot] ?: runCatching { RuntimeShader(DEPTH_SHADER) }
            .onFailure { DiagLog.log("Depth", "shader compile FAILED ${it.javaClass.simpleName}: ${it.message?.take(160)}") }
            .getOrNull()
            ?.also { shaders[slot] = it }
            ?: return null
        val maxShift = min(width, height) * MAX_PARALLAX_FRACTION

        runtimeShader.setInputShader("depthMap", depthShader)
        runtimeShader.setFloatUniform("tilt", tiltX * maxShift, tiltY * maxShift)
        runtimeShader.setFloatUniform("resolution", width, height)
        runtimeShader.setFloatUniform("strength", strength)
        return RenderEffect.createRuntimeShaderEffect(runtimeShader, "content")
    }

    private fun toDepthBitmap(map: FloatArray): Bitmap {
        val size = DEPTH_MAP_SIZE
        val pixels = IntArray(size * size)
        for (i in pixels.indices) {
            val v = ((map.getOrElse(i) { 0f }).coerceIn(0f, 1f) * 255f + 0.5f).toInt()
            pixels[i] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
        return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
    }
}

private const val MAX_TILT_RADIANS = 0.23f     // ≈ 13° 达到最大位移
private const val LOW_PASS = 0.22f
private const val STILL_THRESHOLD_RADIANS = 0.004f   // 认为「没在动」的姿态变化阈值
private const val AUTO_RECENTER_DELAY_NS = 450_000_000L  // 保持稳定 0.45s 后开始回中
private const val AUTO_RECENTER_SPEED = 0.025f       // 每次传感器事件的回中步进（约 0.2s 时间常数）
private const val MAX_PARALLAX_FRACTION = 0.04f  // 近处最大位移 = 短边 4%（有立体感即可，大角度不漏边）
private const val CONTENT_SCALE = 1.12f          // 位移 + 透视倾斜后的留边
private const val PLAIN_TILT_DEGREES = 5f
private const val DEPTH_ROTATION_X_DEGREES = 3f
private const val DEPTH_ROTATION_Y_DEGREES = 4f
