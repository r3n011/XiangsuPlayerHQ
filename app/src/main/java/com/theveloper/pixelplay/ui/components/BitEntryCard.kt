package com.theveloper.pixelplay.ui.components

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.*
import kotlin.random.Random

// ============================================================================
// 1. 状态与动作定义 (供外部 ViewModel / 播放器 / 对话框驱动)
// ============================================================================

enum class BitMood {
    IDLE,       // 8 瓣平静呼吸
    GROOVE,     // 6 瓣随节拍轻柔点头（播放中）
    DANCING,    // 4/6 瓣跟随歌曲节拍/音频能量跳舞（开启跟跳时）
    LISTENING,  // 6 瓣歪头专注聆听 + 扁平声弧（语音输入）
    SEARCHING,  // 8 瓣侦探大小眼扫视 + 弹簧放大镜（搜歌/找相似）
    TYPING,     // 8 瓣坐在电脑后打字（输出/执行写操作；正面看机盖背面）
    SCANNING,   // 圆菱扫描（队列评估/标签分析）
    THINKING,   // 12 瓣齿轮旋转 + 星环公转（AI 排歌中）
    HAPPY,      // 4 瓣星花绽放 + 弯眼腮红
    DIZZY       // 甩晕螺旋眼 + 波浪嘴 + 三星绕顶
}

enum class BitAction {
    SWIPE_LEFT,   // 上一首：向左俯冲甩头
    SWIPE_RIGHT,  // 下一首：向右俯冲甩头
    CELEBRATE,    // 播放/完成/加入队列：4 瓣转圈弹跳
    NOD,          // 切换模式/暂停：点头确认
    PEEK,         // 附加曲目上下文：好奇歪头
    SCAN,         // 分析评估触发
    SEARCH,       // 点击搜索 Tab 或搜歌触发
    REFRESH,      // 清空对话：轻抖复位
    DIZZY         // 手动或摇一摇触发甩晕
}

@Stable
class BitController {
    internal var pendingAction by mutableStateOf<Pair<BitAction, Long>?>(null)

    fun perform(action: BitAction) {
        pendingAction = action to System.nanoTime()
    }

    fun triggerDizzy() = perform(BitAction.DIZZY)
}

@Composable
fun rememberBitController(): BitController = remember { BitController() }

// ============================================================================
// 2. 分层震动反馈工具 (Android VibrationEffect)
// ============================================================================

private enum class BitHaptic {
    TAP, PRESS, RUB, TICK, WALL, CHARGE1, CHARGE2, BOUNCE, SPIN, SNAP, DIZZY, UI
}

private class BitHaptics(context: Context) {
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    fun play(type: BitHaptic) {
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val effect = when (type) {
                    BitHaptic.TAP     -> VibrationEffect.createOneShot(14, 150)
                    BitHaptic.PRESS   -> VibrationEffect.createOneShot(16, 170)
                    BitHaptic.TICK    -> VibrationEffect.createOneShot(9, 100)
                    BitHaptic.UI      -> VibrationEffect.createOneShot(12, 120)
                    BitHaptic.CHARGE1 -> VibrationEffect.createOneShot(12, 130)
                    BitHaptic.RUB     -> VibrationEffect.createWaveform(longArrayOf(0, 10, 22, 10), intArrayOf(0, 110, 0, 120), -1)
                    BitHaptic.WALL    -> VibrationEffect.createWaveform(longArrayOf(0, 22, 16, 12), intArrayOf(0, 210, 0, 130), -1)
                    BitHaptic.CHARGE2 -> VibrationEffect.createWaveform(longArrayOf(0, 16, 20, 20), intArrayOf(0, 160, 0, 200), -1)
                    BitHaptic.BOUNCE  -> VibrationEffect.createWaveform(longArrayOf(0, 24, 22, 32), intArrayOf(0, 190, 0, 230), -1)
                    BitHaptic.SPIN    -> VibrationEffect.createWaveform(longArrayOf(0, 14, 22, 18, 22, 14), intArrayOf(0, 140, 0, 180, 0, 140), -1)
                    BitHaptic.SNAP    -> VibrationEffect.createWaveform(longArrayOf(0, 18, 24, 12), intArrayOf(0, 170, 0, 120), -1)
                    BitHaptic.DIZZY   -> VibrationEffect.createWaveform(longArrayOf(0, 26, 28, 30, 28, 20), intArrayOf(0, 220, 0, 240, 0, 160), -1)
                }
                v.vibrate(effect)
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(15)
            }
        } catch (_: SecurityException) {
            // 若未声明 android.permission.VIBRATE 则静默降级
        }
    }
}

// ============================================================================
// 3. 首页纯扁平 M3E Bit 入口卡片 (对齐 7094.png 翡翠色阶，无多余文字提示)
// ============================================================================

@Composable
fun BitEntryCard(
    modifier: Modifier = Modifier,
    mood: BitMood = BitMood.IDLE,
    controller: BitController = rememberBitController(),
    enableSensors: Boolean = true,
    danceEnabled: Boolean = true,
    danceBpm: Float = 96f,
    audioEnergy: Float = 0f,
    onOpenDialog: () -> Unit,
    onQuickPrompt: (String) -> Unit
) {
    val context = LocalContext.current
    val haptics = remember(context) { BitHaptics(context) }

    // 纯 M3E 扁平色阶，无霓虹外发光与玻璃高光描边
    val cardContainer = Color(0xFF162621)
    val pillContainer = Color(0xFF213B33)
    val titleColor = Color(0xFFD9FFF1)
    val pillTextColor = Color(0xFFC7F9E8)
    val ctaIconColor = Color(0xFF7CEBC6)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 118.dp),
        shape = RoundedCornerShape(28.dp),
        color = cardContainer
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 左侧：可触摸软体 Bit 舞台（严格画布物理限位 + 分层震动 + 重力甩晕）
            BitMascotCanvas(
                modifier = Modifier
                    .width(114.dp)
                    .height(118.dp),
                mood = if (danceEnabled && mood == BitMood.GROOVE) BitMood.DANCING else mood,
                controller = controller,
                radiusFactor = 0.31f,
                enableSensors = enableSensors,
                danceBpm = danceBpm,
                audioEnergy = audioEnergy
            )

            // 右侧：Bit 标题 + ↗ 进入全屏按钮 + 两个极简快捷胶囊
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable {
                        haptics.play(BitHaptic.TAP)
                        onOpenDialog()
                    }
                    .padding(start = 2.dp, end = 14.dp, top = 14.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Bit",
                        color = titleColor,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.4).sp
                    )

                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(pillContainer)
                            .clickable {
                                haptics.play(BitHaptic.TAP)
                                onOpenDialog()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.NorthEast,
                            contentDescription = "打开 Bit",
                            tint = ctaIconColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BitQuickPill(
                        label = "同频续播",
                        containerColor = pillContainer,
                        contentColor = pillTextColor,
                        onClick = {
                            haptics.play(BitHaptic.UI)
                            onQuickPrompt("根据我现在听的歌曲，帮我续播一组同频歌单")
                        }
                    )
                    BitQuickPill(
                        label = "评估队列",
                        containerColor = pillContainer,
                        contentColor = pillTextColor,
                        onClick = {
                            haptics.play(BitHaptic.UI)
                            onQuickPrompt("帮我评估当前播放队列的连贯性与 BPM 过渡")
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun BitQuickPill(
    label: String,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .height(30.dp)
            .clip(CircleShape)
            .background(containerColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = contentColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

// ============================================================================
// 4. 96 顶点软体物理引擎 + 严格限位 + 重力感应 + 全套表情/动作 Canvas
//    (既可用于首页入口卡片，也可直接复用于全屏 Bit 对话框顶部！)
// ============================================================================

private const val SAMPLES = 96

private val SHAPE_CACHE: Map<BitMood, FloatArray> by lazy {
    fun build(fn: (Float) -> Float) = FloatArray(SAMPLES) { i ->
        fn((i.toFloat() / SAMPLES) * (Math.PI.toFloat() * 2f))
    }
    mapOf(
        BitMood.IDLE      to build { a -> 0.90f + 0.09f * cos(8f * a) },
        BitMood.HAPPY     to build { a -> 0.84f + 0.15f * cos(4f * a) },
        BitMood.THINKING  to build { a -> 0.92f + 0.065f * cos(12f * a) },
        BitMood.LISTENING to build { a -> 0.87f + 0.11f * cos(6f * a) },
        BitMood.SCANNING  to build { a -> 0.91f + 0.08f * cos(4f * a + Math.PI.toFloat() / 4f) },
        BitMood.GROOVE    to build { a -> 0.88f + 0.105f * cos(6f * a) },
        // 跳舞保持干净稳定的 8 瓣轮廓：不再用轮廓正弦蠕动
        BitMood.DANCING   to build { a -> 0.90f + 0.09f * cos(8f * a) },
        BitMood.SEARCHING to build { a -> 0.90f + 0.08f * cos(8f * a) },
        BitMood.TYPING    to build { a -> 0.90f + 0.085f * cos(8f * a) },
        BitMood.DIZZY     to build { a -> 0.90f + 0.09f * cos(8f * a) }
    )
}

private class BitRipple(var x: Float, var y: Float, var r: Float, val maxR: Float, var alpha: Float)

private class BitPhysicsState {
    var x = 0f; var y = 0f; var vx = 0f; var vy = 0f
    var fx = 0f; var fy = 0f; var fvx = 0f; var fvy = 0f
    var sx = 1f; var sy = 1f; var vsx = 0f; var vsy = 0f
    var rot = -0.06f; var rotT = -0.06f; var rotV = 0f
    val curR = SHAPE_CACHE.getValue(BitMood.IDLE).copyOf()
    val velR = FloatArray(SAMPLES)
    var gx = 0f; var gy = 0f; var tgx = 0f; var tgy = 0f
    var ax = 24f; var ay = -22f; var avx = 0f; var avy = 0f; var arot = 0f; var `as` = 1f; var avs = 0f
    var blinkT = 2.0f; var blinkL = 0f; var blinkR = 0f; var wink = 0
    var idleT = 0f; var autoT = 2.0f

    var holding = false; var holdDur = 0f; var chargeStage = 0
    var petting = 0f; var rubDist = 0f; var rubReversals = 0; var happyFlash = 0f
    var dizzy = 0f; var shakeEnergy = 0f; var gravX = 0f; var gravY = 0f; var recoverShake = 0f
    var dragMode = false; var dragTickStep = 0; var moved = 0f
    var startX = 0f; var startY = 0f; var lastX = 0f; var lastY = 0f; var lastMoveMs = 0L
    var prevDx = 0f; var prevDy = 0f; var relVx = 0f; var relVy = 0f
    var grabOffX = 0f; var grabOffY = 0f
    var dentAng = 0f; var dentStrength = 0f
    var lastTapMs = 0L; var atWallX = 0; var atWallY = 0; var lastWallHapticMs = 0L

    var actionType: BitAction? = null; var actionT = 0f; var actionDur = 0f
    // 弹簧弹出缩放：搜索放大镜 / 打字电脑机盖
    var magPop = 0f; var magVel = 0f
    var lapPop = 0f; var lapVel = 0f
    val ripples = mutableListOf<BitRipple>()
    var canvasW = 1f; var canvasH = 1f

    fun bounds(w: Float, h: Float, r: Float): Pair<Float, Float> {
        val pad = 6f
        return max(6f, w / 2f - r * 1.05f - pad) to max(6f, h / 2f - r * 1.05f - pad)
    }

    fun injectRipple(ang: Float, strength: Float = 1.6f) {
        val rel = ang - rot
        for (i in 0 until SAMPLES) {
            val a = (i.toFloat() / SAMPLES) * (Math.PI.toFloat() * 2f)
            val d = atan2(sin(a - rel), cos(a - rel))
            velR[i] += exp(-(d * d) / 0.28f) * strength
        }
    }

    fun spawnRipple(px: Float, py: Float, maxR: Float) {
        ripples.add(BitRipple(px, py, 7f, maxR, 0.72f))
        if (ripples.size > 5) ripples.removeAt(0)
    }

    fun onWallHit(side: Char, nowMs: Long, haptics: BitHaptics) {
        if (nowMs - lastWallHapticMs > 180L) {
            lastWallHapticMs = nowMs
            haptics.play(BitHaptic.WALL)
        }
        val wallAng = when (side) {
            'r' -> 0f
            'l' -> Math.PI.toFloat()
            'b' -> Math.PI.toFloat() / 2f
            else -> -Math.PI.toFloat() / 2f
        }
        injectRipple(wallAng, -1.5f)
        if (side == 'l' || side == 'r') { vsx -= 1.8f; vsy += 1.6f }
        else { vsx += 1.6f; vsy -= 1.8f }
    }

    fun triggerDizzy(ix: Float = 0f, iy: Float = 0f, haptics: BitHaptics) {
        dizzy = 3.6f
        shakeEnergy = 0f
        vx += (if (ix != 0f) ix else (if (Random.nextBoolean()) 240f else -240f)).coerceIn(-340f, 340f)
        vy += (if (iy != 0f) iy else -130f).coerceIn(-260f, 260f)
        rotV += if (Random.nextBoolean()) 9.5f else -9.5f
        vsx += 3.6f; vsy -= 3.2f
        injectRipple(0f, 2.4f); injectRipple(Math.PI.toFloat(), 2.4f)
        haptics.play(BitHaptic.DIZZY)
    }

    fun perform(action: BitAction, haptics: BitHaptics) {
        idleT = 0f
        when (action) {
            BitAction.SWIPE_LEFT, BitAction.SWIPE_RIGHT -> {
                val dir = if (action == BitAction.SWIPE_RIGHT) 1f else -1f
                vx += dir * 240f; vsx += 3.2f; vsy -= 2.6f
                rotV += dir * 5.2f; tgx = dir; wink = dir.toInt(); blinkT = 0f
                avs += 6f; injectRipple(if (dir > 0f) 0f else Math.PI.toFloat(), 2.2f)
                haptics.play(BitHaptic.TAP)
            }
            BitAction.CELEBRATE -> {
                happyFlash = 1.8f; vy -= 210f; rotT += Math.PI.toFloat() * 2f
                vsx -= 2.2f; vsy += 3.2f; avs += 8.5f
                injectRipple(Math.PI.toFloat() / 2f, 2.4f)
                haptics.play(BitHaptic.SPIN)
            }
            BitAction.NOD -> {
                // 设置开关 / 能力卡片反馈：仅轻微点头微弹 + 单次眨眼，不旋转、不尖角星、不大轮廓波纹
                actionType = BitAction.NOD; actionDur = 0.38f; actionT = 0.38f
                vy += 52f; wink = 1; blinkT = 0f; avs += 1.6f
                injectRipple(Math.PI.toFloat() / 2f, 0.55f)
                haptics.play(BitHaptic.TICK)
            }
            BitAction.PEEK -> {
                actionType = BitAction.PEEK; actionDur = 0.75f; actionT = 0.75f
                tgx = 0.5f; tgy = 0.85f; vy -= 85f; avs += 5f
                injectRipple(-Math.PI.toFloat() / 4f, 1.5f)
                haptics.play(BitHaptic.TICK)
            }
            BitAction.SCAN -> {
                actionType = BitAction.SCAN; actionDur = 1.25f; actionT = 1.25f
                vsx += 2.2f; vsy -= 2.0f; avs += 5f
                injectRipple(0f, 1.7f); injectRipple(Math.PI.toFloat(), 1.7f)
                haptics.play(BitHaptic.TAP)
            }
            BitAction.SEARCH -> {
                actionType = BitAction.SEARCH; actionDur = 1.6f; actionT = 1.6f
                vsx += 2.0f; vsy -= 1.8f; avs += 5f
                injectRipple(0f, 1.5f)
                haptics.play(BitHaptic.TAP)
            }
            BitAction.REFRESH -> {
                recoverShake = 0.45f; blinkT = 0f; wink = 0
                vsx += 2.6f; vsy -= 2.4f; avs += 6f
                injectRipple(0f, 1.8f)
                haptics.play(BitHaptic.SNAP)
            }
            BitAction.DIZZY -> triggerDizzy(haptics = haptics)
        }
    }
}

@Composable
fun BitMascotCanvas(
    modifier: Modifier = Modifier,
    mood: BitMood = BitMood.IDLE,
    controller: BitController = rememberBitController(),
    radiusFactor: Float = 0.32f,
    bodyColor: Color = Color(0xFF7CEBC6),
    faceColor: Color = Color(0xFF063024),
    accentColor: Color = Color(0xFFD9FFF1),
    enableSensors: Boolean = true,
    danceBpm: Float = 96f,
    audioEnergy: Float = 0f
) {
    val context = LocalContext.current
    val haptics = remember(context) { BitHaptics(context) }
    val st = remember { BitPhysicsState() }
    val holiday = remember(BitHolidayPreviewState.settingKey) { BitHolidayPreviewState.resolve() }
    val currentMood by rememberUpdatedState(mood)
    val currentBpm by rememberUpdatedState(danceBpm.coerceIn(60f, 180f))
    val currentEnergy by rememberUpdatedState(audioEnergy.coerceIn(0f, 1f))
    var frameTick by remember { mutableLongStateOf(0L) }
    var elapsedSec by remember { mutableFloatStateOf(0f) }

    // 响应外部动作指令
    LaunchedEffect(controller.pendingAction) {
        controller.pendingAction?.let { (action, _) ->
            st.perform(action, haptics)
        }
    }

    // 重力感应倾斜 + 摇一摇甩晕 (Android SensorManager)
    DisposableEffect(enableSensors) {
        if (!enableSensors) return@DisposableEffect onDispose {}
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val accel = sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        var lastShakeMs = 0L
        var lx = 0f; var ly = 0f; var lz = 0f

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val ax = event.values[0]; val ay = event.values[1]; val az = event.values[2]
                // 手机倾斜映射为温和重力偏移
                st.gravX = (-ax / 6.5f).coerceIn(-1f, 1f)
                st.gravY = ((ay - 5.5f) / 6.5f).coerceIn(-1f, 1f)

                val delta = abs(ax - lx) + abs(ay - ly) + abs(az - lz)
                lx = ax; ly = ay; lz = az
                val now = System.currentTimeMillis()
                if (delta > 24f && now - lastShakeMs > 900L) {
                    lastShakeMs = now
                    st.triggerDizzy(ax * 22f, -ay * 14f, haptics)
                }
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        if (sm != null && accel != null) {
            sm.registerListener(listener, accel, SensorManager.SENSOR_DELAY_GAME)
        }
        onDispose { sm?.unregisterListener(listener) }
    }

    // 60/120Hz 软体物理主循环
    LaunchedEffect(Unit) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { now ->
                val dt = if (lastNanos == 0L) 0.016f else ((now - lastNanos) / 1e9f).coerceIn(0.001f, 0.03f)
                lastNanos = now
                elapsedSec += dt
                stepPhysics(st, dt, elapsedSec, currentMood, radiusFactor, currentBpm, currentEnergy, haptics)
                frameTick = now
            }
        }
    }

    Canvas(
        modifier = modifier.pointerInput(radiusFactor) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                down.consume()
                val w = size.width.toFloat().coerceAtLeast(1f)
                val h = size.height.toFloat().coerceAtLeast(1f)
                val r = min(w, h) * radiusFactor
                val now0 = System.currentTimeMillis()

                st.holding = true; st.holdDur = 0f; st.chargeStage = 0
                st.moved = 0f; st.rubDist = 0f; st.rubReversals = 0
                st.dragMode = false; st.dragTickStep = 0; st.atWallX = 0; st.atWallY = 0
                st.prevDx = 0f; st.prevDy = 0f; st.relVx = 0f; st.relVy = 0f
                st.startX = down.position.x; st.startY = down.position.y
                st.lastX = down.position.x; st.lastY = down.position.y
                st.lastMoveMs = now0; st.idleT = 0f

                val cx = w / 2f + st.x; val cy = h / 2f + st.y
                st.grabOffX = down.position.x - cx; st.grabOffY = down.position.y - cy
                st.dentAng = atan2(down.position.y - cy, down.position.x - cx)
                st.dentStrength = 0.16f

                if (abs(down.position.x - cx) > abs(down.position.y - cy)) {
                    st.vsx -= 2.5f; st.vsy += 2.3f
                } else {
                    st.vsx += 2.7f; st.vsy -= 2.5f
                }
                st.injectRipple(st.dentAng, -2.0f)
                st.spawnRipple(down.position.x, down.position.y, min(w, h) * 0.36f)
                haptics.play(BitHaptic.PRESS)

                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    val px = change.position.x; val py = change.position.y
                    val now = System.currentTimeMillis()

                    if (!change.pressed) {
                        // 松手结算
                        st.holding = false; st.dentStrength = 0f
                        val cX = w / 2f + st.x; val cY = h / 2f + st.y
                        if (!st.dragMode && st.moved < 18f) {
                            when {
                                st.holdDur > 0.32f -> {
                                    st.vy -= 260f; st.vsx -= 2.5f; st.vsy += 3.4f
                                    st.avs += 7.5f; st.happyFlash = 1.45f
                                    st.injectRipple(Math.PI.toFloat() / 2f, 2.3f)
                                    st.spawnRipple(cX, cY, min(w, h) * 0.48f)
                                    haptics.play(BitHaptic.BOUNCE)
                                }
                                now - st.lastTapMs < 320L -> {
                                    st.rotT += Math.PI.toFloat() * 2f; st.vy -= 190f
                                    st.happyFlash = 1.65f; st.avs += 8.5f
                                    st.injectRipple(0f, 2.1f)
                                    haptics.play(BitHaptic.SPIN)
                                }
                                else -> {
                                    st.vsx += 3.8f; st.vsy -= 3.2f
                                    st.wink = if (Random.nextBoolean()) 1 else -1; st.blinkT = 0f
                                    st.injectRipple(st.dentAng, 2.0f)
                                    haptics.play(BitHaptic.TAP)
                                }
                            }
                            st.lastTapMs = now
                        } else if (st.dragMode && hypot(st.x, st.y) > 8f) {
                            st.vx += (st.relVx * 0.24f).coerceIn(-300f, 300f)
                            st.vy += (st.relVy * 0.24f).coerceIn(-260f, 260f)
                            st.injectRipple(atan2(-st.y, -st.x), 2.4f)
                            st.avs += 6.5f
                            haptics.play(BitHaptic.SNAP)
                        }
                        st.dragMode = false
                        break
                    }

                    change.consume()
                    val dx = px - st.lastX; val dy = py - st.lastY
                    val stepD = hypot(dx, dy)
                    if (stepD < 0.4f) continue
                    val dtMs = (now - st.lastMoveMs).coerceIn(6L, 64L)
                    val speed = (stepD / dtMs) * 1000f

                    st.relVx = st.relVx * 0.55f + (dx / dtMs) * 450f
                    st.relVy = st.relVy * 0.55f + (dy / dtMs) * 450f
                    val reversed = (st.prevDx != 0f || st.prevDy != 0f) && (dx * st.prevDx + dy * st.prevDy) < -2f
                    if (stepD > 1.5f) { st.prevDx = dx; st.prevDy = dy }

                    st.moved += stepD; st.lastX = px; st.lastY = py; st.lastMoveMs = now
                    st.idleT = 0f
                    st.tgx = ((px - w / 2f) / max(32f, w * 0.42f)).coerceIn(-1f, 1f)
                    st.tgy = ((py - h / 2f) / max(32f, h * 0.42f)).coerceIn(-1f, 1f)
                    st.dentAng = atan2(py - (h / 2f + st.y), px - (w / 2f + st.x))
                    st.dentStrength = 0.14f

                    val distFromStart = hypot(px - st.startX, py - st.startY)
                    // 1) 揉搓/摸头
                    if (!st.dragMode && distFromStart < max(34f, r * 0.95f)) {
                        if (reversed) st.rubReversals++
                        if (st.rubReversals >= 1 || st.moved > 22f) {
                            st.petting = min(1f, st.petting + stepD * 0.0085f)
                            st.rubDist += stepD
                            st.x += dx * 0.15f; st.y += dy * 0.14f
                            if (st.rubDist > 40f) {
                                st.rubDist = 0f
                                haptics.play(BitHaptic.RUB)
                            }
                        }
                    }

                    // 2) 严格限位弹性拖拽（零瞬移 + 渐进刻度震动 + 撞边反馈）
                    if (distFromStart >= max(16f, r * 0.36f)) {
                        st.dragMode = true
                        val (limX, limY) = st.bounds(w, h, r)
                        val rawX = px - w / 2f - st.grabOffX * 0.65f
                        val rawY = py - h / 2f - st.grabOffY * 0.65f

                        val nx = (limX * tanh(rawX / max(14f, limX * 0.92f))).coerceIn(-limX, limX)
                        val ny = (limY * tanh(rawY / max(14f, limY * 0.92f))).coerceIn(-limY, limY)
                        st.x = nx; st.y = ny

                        val ratio = max(abs(nx) / max(1f, limX), abs(ny) / max(1f, limY))
                        val stepIdx = (ratio * 3f).toInt()
                        if (stepIdx > st.dragTickStep && stepIdx < 3) {
                            st.dragTickStep = stepIdx; haptics.play(BitHaptic.TICK)
                        } else if (stepIdx < st.dragTickStep) {
                            st.dragTickStep = stepIdx
                        }

                        val curWallX = when { rawX > limX * 1.15f -> 1; rawX < -limX * 1.15f -> -1; else -> 0 }
                        val curWallY = when { rawY > limY * 1.15f -> 1; rawY < -limY * 1.15f -> -1; else -> 0 }
                        if (curWallX != 0 && curWallX != st.atWallX) st.onWallHit(if (curWallX > 0) 'r' else 'l', now, haptics)
                        if (curWallY != 0 && curWallY != st.atWallY) st.onWallHit(if (curWallY > 0) 'b' else 't', now, haptics)
                        st.atWallX = curWallX; st.atWallY = curWallY
                    }

                    // 3) 刷新率无关的狂甩触发甩晕
                    if (speed > 760f) {
                        st.shakeEnergy += (speed / 1000f) * (dtMs / 1000f) * (if (reversed) 4.2f else 1.6f)
                        if (st.shakeEnergy > 1.3f && st.dizzy <= 0.4f) {
                            st.holding = false; st.dentStrength = 0f; st.dragMode = false
                            st.triggerDizzy(st.relVx * 0.35f, st.relVy * 0.32f, haptics)
                            break
                        }
                    }
                }
            }
        }
    ) {
        // 读取 frameTick 触发每帧重绘
        @Suppress("UNUSED_VARIABLE")
        val tick = frameTick
        st.canvasW = size.width
        st.canvasH = size.height
        drawBit(st, elapsedSec, currentMood, radiusFactor, currentEnergy, bodyColor, faceColor, accentColor, holiday)
    }
}

private fun stepPhysics(
    st: BitPhysicsState,
    dt: Float,
    t: Float,
    mode: BitMood,
    radiusFactor: Float,
    danceBpm: Float,
    audioEnergy: Float,
    haptics: BitHaptics
) {
    val w = st.canvasW; val h = st.canvasH
    if (w < 4f || h < 4f) return
    val r = min(w, h) * radiusFactor

    if (st.holding) {
        st.holdDur += dt
        if (!st.dragMode && st.moved < 18f) {
            if (st.holdDur > 0.22f && st.chargeStage < 1) {
                st.chargeStage = 1; haptics.play(BitHaptic.CHARGE1)
                st.spawnRipple(w / 2f + st.x, h / 2f + st.y, r * 1.25f)
            } else if (st.holdDur > 0.45f && st.chargeStage < 2) {
                st.chargeStage = 2; haptics.play(BitHaptic.CHARGE2)
                st.spawnRipple(w / 2f + st.x, h / 2f + st.y, r * 1.5f)
            }
        }
    }

    st.petting = max(0f, st.petting - dt * 0.65f)
    st.happyFlash = max(0f, st.happyFlash - dt)
    st.shakeEnergy = max(0f, st.shakeEnergy - dt * 1.35f)
    if (!st.holding) st.dentStrength = max(0f, st.dentStrength - dt * 1.2f)

    if (st.dizzy > 0f) {
        val prev = st.dizzy
        st.dizzy = max(0f, st.dizzy - dt)
        if (prev > 0f && st.dizzy == 0f) {
            st.recoverShake = 0.42f; st.vsx += 2.6f; st.vsy -= 2.2f
            st.injectRipple(Math.PI.toFloat() / 2f, 1.8f)
        }
    }
    st.recoverShake = max(0f, st.recoverShake - dt)
    if (st.actionT > 0f) {
        st.actionT = max(0f, st.actionT - dt)
        if (st.actionT == 0f) st.actionType = null
    }

    st.idleT += dt
    if (st.idleT > 2.4f && !st.holding) {
        st.autoT -= dt
        if (st.autoT <= 0f) {
            st.autoT = 1.9f + Random.nextFloat() * 2.2f
            st.tgx = (Random.nextFloat() - 0.5f) * 0.85f
            st.tgy = (Random.nextFloat() - 0.5f) * 0.5f
            if (Random.nextFloat() < 0.35f) {
                st.wink = if (Random.nextBoolean()) 1 else -1; st.blinkT = 0f
            }
        }
    }

    val effMode = when {
        st.dizzy > 0f -> BitMood.DIZZY
        st.happyFlash > 0f -> BitMood.HAPPY
        st.actionType == BitAction.SEARCH -> BitMood.SEARCHING
        st.actionType == BitAction.SCAN -> BitMood.SCANNING
        else -> mode
    }

    if (!st.dragMode) {
        val isDizzy = effMode == BitMood.DIZZY
        val isGroove = effMode == BitMood.GROOVE
        val isDance = effMode == BitMood.DANCING
        val isScan = effMode == BitMood.SCANNING
        val isSearch = effMode == BitMood.SEARCHING
        val isListen = effMode == BitMood.LISTENING
        val isTyping = effMode == BitMood.TYPING

        // 节拍频率（按真实 BPM 计算；若外部传入实时 audioEnergy 则动态放大振幅）
        val beatHz = danceBpm / 60f
        val beatRad = t * beatHz * Math.PI.toFloat()
        val energyBoost = 1f + audioEnergy * 0.4f

        val bob = when {
            isDizzy -> sin(t * 6.5f) * (r * 0.08f)
            // 2 拍干净上下弹性律动，不再做大幅摆动
            isDance -> -sin(beatRad) * (r * 0.15f * energyBoost)
            isGroove -> -sin((t * 4.8f) % Math.PI.toFloat()) * (r * 0.13f)
            isListen -> sin(t * 4.2f) * (r * 0.04f)
            isTyping -> -abs(sin(t * 7.2f)) * (r * 0.022f)
            else -> sin(t * 2.8f) * (r * 0.055f)
        }
        val sway = when {
            isDizzy -> cos(t * 5.2f) * (r * 0.16f)
            isDance -> sin(beatRad * 0.5f) * (r * 0.13f * energyBoost)
            isGroove -> sin(t * 2.4f) * (r * 0.12f)
            isSearch -> sin(t * 3.8f) * (r * 0.15f)
            isScan -> sin(t * 5.2f) * (r * 0.14f)
            else -> 0f
        }
        if (isDance) {
            st.tgx = sin(beatRad * 0.5f) * 0.55f
            st.tgy = -abs(sin(beatRad)) * 0.22f
        }
        if (isScan) { st.tgx = sin(t * 7.2f) * 0.95f; st.tgy = -0.1f }
        else if (isSearch) { st.tgx = sin(t * 4.4f) * 0.95f; st.tgy = sin(t * 8.8f) * 0.42f }
        else if (isListen) { st.tgx = -0.18f; st.tgy = 0.22f }
        else if (isTyping) { st.tgx = sin(t * 8.5f) * 0.36f; st.tgy = 0.32f }

        val tx = st.tgx * (r * 0.12f) + st.gravX * (r * 0.34f) + sway
        val ty = bob + st.tgy * (r * 0.09f) + st.gravY * (r * 0.26f)
        val kp = if (isDizzy) 130f else 210f
        val cp = if (isDizzy) 9.5f else 12.5f
        st.vx += (kp * (tx - st.x) - cp * st.vx) * dt
        st.vy += (kp * (ty - st.y) - cp * st.vy) * dt
        st.x += st.vx * dt; st.y += st.vy * dt

        // 自由物理碰撞严格限位
        val (limX, limY) = st.bounds(w, h, r)
        val nowMs = System.currentTimeMillis()
        if (st.x > limX) { st.x = limX; if (st.vx > 45f) st.onWallHit('r', nowMs, haptics); st.vx = -abs(st.vx) * 0.48f }
        else if (st.x < -limX) { st.x = -limX; if (st.vx < -45f) st.onWallHit('l', nowMs, haptics); st.vx = abs(st.vx) * 0.48f }
        if (st.y > limY) { st.y = limY; if (st.vy > 45f) st.onWallHit('b', nowMs, haptics); st.vy = -abs(st.vy) * 0.48f }
        else if (st.y < -limY) { st.y = -limY; if (st.vy < -45f) st.onWallHit('t', nowMs, haptics); st.vy = abs(st.vy) * 0.48f }
    }

    st.fvx += (175f * (st.x + st.gx * r * 0.16f - st.fx) - 14f * st.fvx) * dt
    st.fvy += (175f * (st.y + st.gy * r * 0.12f - st.fy) - 14f * st.fvy) * dt
    st.fx += st.fvx * dt; st.fy += st.fvy * dt

    val charge = if (st.holding && !st.dragMode && st.moved < 18f) min(0.24f, st.holdDur * 0.55f) else 0f
    val beatRad2 = t * (danceBpm / 60f) * Math.PI.toFloat() * 2f
    val grooveSq = when (effMode) {
        // 轻快挤压回弹，幅度克制，避免轮廓抖动
        BitMood.DANCING -> cos(beatRad2) * (0.055f + audioEnergy * 0.035f)
        BitMood.GROOVE  -> cos(t * 9.6f) * 0.055f
        else -> 0f
    }
    val nodSq = if (st.actionType == BitAction.NOD) sin((st.actionT / max(0.01f, st.actionDur)) * Math.PI.toFloat() * 2f) * 0.045f else 0f
    val breath = sin(t * 2.8f) * 0.022f + grooveSq + nodSq
    st.vsx += (280f * (1f + breath + charge * 0.9f + st.petting * 0.14f - st.sx) - 14.5f * st.vsx) * dt
    st.vsy += (280f * (1f - breath - charge * 0.82f - st.petting * 0.13f - st.sy) - 14.5f * st.vsy) * dt
    st.sx += st.vsx * dt; st.sy += st.vsy * dt

    st.rotT = when {
        effMode == BitMood.DIZZY -> sin(t * 5.6f) * 0.28f + st.gravX * 0.25f
        st.recoverShake > 0f -> sin(t * 42f) * 0.22f * (st.recoverShake / 0.42f)
        effMode == BitMood.THINKING -> st.rotT + dt * 1.15f
        effMode == BitMood.HAPPY -> sin(t * 6f) * 0.14f
        // ±6° 左右轻晃 = 0.105rad，保持干净轮廓
        effMode == BitMood.DANCING -> sin(beatRad2 * 0.25f) * (0.105f + audioEnergy * 0.02f) + st.gravX * 0.08f
        effMode == BitMood.GROOVE -> sin(t * 4.8f) * 0.16f + st.gravX * 0.18f
        effMode == BitMood.LISTENING -> 0.15f + sin(t * 3.5f) * 0.05f
        effMode == BitMood.SEARCHING -> sin(t * 4.4f) * 0.14f
        effMode == BitMood.TYPING -> sin(t * 8.5f) * 0.035f + st.gravX * 0.08f
        effMode == BitMood.SCANNING -> sin(t * 3.6f) * 0.08f
        st.actionType == BitAction.PEEK -> 0.26f
        else -> st.gx * 0.14f + st.gravX * 0.22f
    }
    st.rotV += (170f * (st.rotT - st.rot) - 12f * st.rotV) * dt
    st.rot += st.rotV * dt

    val tArr = SHAPE_CACHE[effMode] ?: SHAPE_CACHE.getValue(BitMood.IDLE)
    val dentRel = st.dentAng - st.rot
    for (i in 0 until SAMPLES) {
        val prev = st.curR[(i - 1 + SAMPLES) % SAMPLES]
        val next = st.curR[(i + 1) % SAMPLES]
        var target = tArr[i]
        val a = (i.toFloat() / SAMPLES) * (Math.PI.toFloat() * 2f)
        if (effMode == BitMood.LISTENING) {
            target += sin(a * 6f + t * 9.5f) * 0.04f + cos(a * 3f - t * 6.5f) * 0.03f
        } else if (effMode == BitMood.SCANNING) {
            target += sin(a * 2f - t * 8.0f) * 0.045f
        }
        // DANCING 不使用轮廓正弦波蠕动，只靠整体位移/轻微挤压表达节拍
        if (st.dentStrength > 0.004f) {
            val dIn = atan2(sin(a - dentRel), cos(a - dentRel))
            val dOut = atan2(sin(a - (dentRel + Math.PI.toFloat())), cos(a - (dentRel + Math.PI.toFloat())))
            target -= exp(-(dIn * dIn) / 0.30f) * st.dentStrength
            target += exp(-(dOut * dOut) / 0.55f) * (st.dentStrength * 0.45f)
        }
        val acc = 170f * (target - st.curR[i]) + (prev + next - 2f * st.curR[i]) * 255f - 11.2f * st.velR[i]
        st.velR[i] += acc * dt
    }
    for (i in 0 until SAMPLES) st.curR[i] += st.velR[i] * dt

    st.gx += (st.tgx - st.gx) * min(1f, dt * 12f)
    st.gy += (st.tgy - st.gy) * min(1f, dt * 12f)

    // 弹簧弹出道具：搜索放大镜 / 打字电脑机盖（0f <-> 1f，带轻微回弹）
    val magTarget = if (effMode == BitMood.SEARCHING) 1f else 0f
    st.magVel += (260f * (magTarget - st.magPop) - 19f * st.magVel) * dt
    st.magPop = (st.magPop + st.magVel * dt).coerceIn(-0.18f, 1.12f)
    val lapTarget = if (effMode == BitMood.TYPING) 1f else 0f
    st.lapVel += (260f * (lapTarget - st.lapPop) - 19f * st.lapVel) * dt
    st.lapPop = (st.lapPop + st.lapVel * dt).coerceIn(-0.18f, 1.12f)

    st.blinkT -= dt
    if (st.blinkT <= 0f) {
        val spd = if (st.wink != 0) 9.5f else 14f
        when (st.wink) {
            -1 -> { st.blinkL += dt * spd; if (st.blinkL >= 1f) { st.blinkL = 0f; st.wink = 0; st.blinkT = 2.2f + Random.nextFloat() * 2.4f } }
            1  -> { st.blinkR += dt * spd; if (st.blinkR >= 1f) { st.blinkR = 0f; st.wink = 0; st.blinkT = 2.2f + Random.nextFloat() * 2.4f } }
            else -> { st.blinkL += dt * spd; st.blinkR = st.blinkL; if (st.blinkL >= 1f) { st.blinkL = 0f; st.blinkR = 0f; st.blinkT = 2.2f + Random.nextFloat() * 2.6f } }
        }
    }

    val atx = st.x + if (effMode == BitMood.THINKING) cos(t * 3f) * r * 1.15f else r * 0.92f
    val aty = st.y + if (effMode == BitMood.THINKING) sin(t * 3f) * r * 1.15f else -r * 0.82f + cos(t * 3.2f) * 3.5f
    st.avx += (140f * (atx - st.ax) - 10f * st.avx) * dt
    st.avy += (140f * (aty - st.ay) - 10f * st.avy) * dt
    st.ax += st.avx * dt; st.ay += st.avy * dt
    st.avs += (220f * (1f - st.`as`) - 10f * st.avs) * dt
    st.`as` += st.avs * dt
    st.arot += dt * if (effMode == BitMood.THINKING) 3.0f else 0.45f

    val it = st.ripples.iterator()
    while (it.hasNext()) {
        val rp = it.next()
        rp.r += (rp.maxR - rp.r) * min(1f, dt * 10f)
        rp.alpha -= dt * 2.1f
        if (rp.alpha <= 0.02f) it.remove()
    }
}

private fun DrawScope.drawBit(
    st: BitPhysicsState,
    t: Float,
    mode: BitMood,
    radiusFactor: Float,
    audioEnergy: Float,
    bodyColor: Color,
    faceColor: Color,
    accentColor: Color,
    holiday: BitHoliday? = null
) {
    val w = size.width; val h = size.height
    val r = min(w, h) * radiusFactor
    val effMode = when {
        st.dizzy > 0f -> BitMood.DIZZY
        st.happyFlash > 0f -> BitMood.HAPPY
        st.actionType == BitAction.SEARCH -> BitMood.SEARCHING
        st.actionType == BitAction.SCAN -> BitMood.SCANNING
        else -> mode
    }
    val charge = if (st.holding && !st.dragMode && st.moved < 18f) min(0.24f, st.holdDur * 0.55f) else 0f
    val cx = w / 2f + st.x + if (charge > 0.08f) (Random.nextFloat() - 0.5f) * 2.4f else 0f
    val cy = h / 2f + st.y
    // 打字状态：Bit 向上微抬 0.22R 坐在电脑正后方
    val typingLift = if (effMode == BitMood.TYPING) {
        -r * 0.22f * st.lapPop.coerceIn(0f, 1f)
    } else {
        0f
    }
    val bodyCy = cy + typingLift

    // 1) 实色 M3E 软体轮廓
    val bodyPath = Path()
    for (i in 0..SAMPLES) {
        val idx = i % SAMPLES
        val a = (idx.toFloat() / SAMPLES) * (Math.PI.toFloat() * 2f)
        val rr = st.curR[idx] * r
        val px = cos(a) * rr; val py = sin(a) * rr
        if (i == 0) bodyPath.moveTo(px, py) else bodyPath.lineTo(px, py)
    }
    bodyPath.close()

    translate(cx, bodyCy) {
        scale(st.sx, st.sy, Offset.Zero) {
            rotate(Math.toDegrees(st.rot.toDouble()).toFloat(), Offset.Zero) {
                drawPath(bodyPath, color = bodyColor)
            }
        }
    }

    // 2) 滞后跟随表情层
    translate(w / 2f + st.fx, h / 2f + st.fy + typingLift) {
        scale(st.sx, st.sy, Offset.Zero) {
            val faceDeg = if (effMode == BitMood.THINKING) 0f else Math.toDegrees((st.rot * 0.78f).toDouble()).toFloat()
            rotate(faceDeg, Offset.Zero) {
                val exGap = r * 0.23f; val ey = -r * 0.05f
                val pulled = st.dragMode && hypot(st.x, st.y) > r * 0.38f
                val happyEyes = effMode == BitMood.HAPPY || st.petting > 0.22f || (effMode == BitMood.DANCING && audioEnergy > 0.62f)

                // 腮红（揉搓或开心时）
                val blush = max(st.petting * 0.55f, if (effMode == BitMood.HAPPY) 0.35f else 0f)
                if (blush > 0.04f) {
                    val bColor = Color(0xFFFF7AA2).copy(alpha = blush)
                    drawOval(bColor, Offset(-r * 0.45f, r * 0.05f), Size(r * 0.22f, r * 0.13f))
                    drawOval(bColor, Offset(r * 0.23f, r * 0.05f), Size(r * 0.22f, r * 0.13f))
                }

                // 双眼
                for (side in intArrayOf(-1, 1)) {
                    val ex = side * exGap
                    val b = if (side == -1) st.blinkL else st.blinkR
                    when {
                        effMode == BitMood.DIZZY -> drawSpiralEye(ex, ey, r * 0.125f, t * 7.5f, side.toFloat(), faceColor, max(2f, r * 0.055f))
                        happyEyes -> drawArc(faceColor, 200f, 140f, false, Offset(ex - r * 0.105f, ey - r * 0.065f), Size(r * 0.21f, r * 0.21f), style = Stroke(r * 0.08f, cap = StrokeCap.Round))
                        pulled || charge > 0.08f -> {
                            val d = side * r * 0.072f
                            val p = Path().apply { moveTo(ex - d, ey - r * 0.072f); lineTo(ex + d, ey); lineTo(ex - d, ey + r * 0.072f) }
                            drawPath(p, faceColor, style = Stroke(r * 0.078f, cap = StrokeCap.Round))
                        }
                        effMode == BitMood.SEARCHING -> {
                            val eh = if (side == -1) r * 0.16f else r * 0.28f
                            val ew = if (side == -1) r * 0.15f else r * 0.14f
                            drawRoundRect(faceColor, Offset(ex - ew / 2f, ey - eh / 2f), Size(ew, eh), CornerRadius(99f))
                        }
                        else -> {
                            val closeAmt = sin(b * Math.PI.toFloat())
                            val baseH = if (effMode == BitMood.LISTENING) r * 0.28f else r * 0.24f
                            val eh = max(r * 0.045f, baseH * (1f - closeAmt * 0.92f))
                            val ew = r * (0.125f + closeAmt * 0.025f)
                            val ox = if (effMode == BitMood.THINKING) r * 0.05f else 0f
                            val oy = if (effMode == BitMood.THINKING) -r * 0.04f else 0f
                            drawRoundRect(faceColor, Offset(ex - ew / 2f + ox, ey - eh / 2f + oy), Size(ew, eh), CornerRadius(99f))
                        }
                    }
                }

                // 嘴巴
                if (effMode != BitMood.THINKING) {
                    when {
                        effMode == BitMood.DIZZY -> {
                            val mp = Path()
                            for (k in -4..4) {
                                val mx = (k / 4f) * r * 0.20f
                                val my = r * 0.19f + sin(k * 1.4f + t * 10f) * r * 0.042f
                                if (k == -4) mp.moveTo(mx, my) else mp.lineTo(mx, my)
                            }
                            drawPath(mp, faceColor, style = Stroke(r * 0.07f, cap = StrokeCap.Round))
                        }
                        pulled -> drawCircle(faceColor, r * 0.07f, Offset(0f, r * 0.18f))
                        effMode == BitMood.SEARCHING -> drawCircle(faceColor, r * 0.055f, Offset(r * 0.03f, r * 0.18f))
                        effMode == BitMood.LISTENING -> drawArc(faceColor, 42f, 96f, false, Offset(-r * 0.105f, r * 0.035f), Size(r * 0.21f, r * 0.21f), style = Stroke(r * 0.068f, cap = StrokeCap.Round))
                        else -> {
                            val mr = r * if (happyEyes) 0.22f else 0.19f
                            drawArc(faceColor, 40f, 100f, false, Offset(-mr, r * 0.09f - mr), Size(mr * 2f, mr * 2f), style = Stroke(r * 0.078f, cap = StrokeCap.Round))
                        }
                    }
                }
            }
        }
    }

    // 2.5) 打字状态：正面透视的电脑机盖背面 + 两只敲击小爪（绘制在 Bit 前方）
    if (effMode == BitMood.TYPING && st.lapPop > 0.02f) {
        val lapScale = st.lapPop.coerceIn(0f, 1.12f)
        val lidW = r * 1.48f
        val lidH = r * 0.92f
        val lidCenterY = cy + r * 0.36f
        val lidColor = Color(0xFF1B3830)
        val lidHighlight = Color(0xFF244A3F)
        val lipColor = Color(0xFFC7F9E8)

        translate(cx, lidCenterY) {
            scale(lapScale, lapScale, Offset.Zero) {
                // 两只 #7CEBC6 圆形小爪从机盖左右边缘后方探出，反相高频上下敲击
                val pawR = r * 0.135f
                for (side in intArrayOf(-1, 1)) {
                    val phase = if (side == -1) 0f else Math.PI.toFloat()
                    val pawY = -r * 0.20f + sin(t * 26f + phase) * r * 0.06f
                    drawCircle(bodyColor, pawR, Offset(side * r * 0.72f, pawY))
                }
                // 居中圆角机盖背面
                val lidTop = -lidH / 2f
                drawRoundRect(
                    color = lidColor,
                    topLeft = Offset(-lidW / 2f, lidTop),
                    size = Size(lidW, lidH),
                    cornerRadius = CornerRadius(r * 0.17f, r * 0.17f)
                )
                // 顶部扁平高光条
                drawRoundRect(
                    color = lidHighlight,
                    topLeft = Offset(-r * 0.40f, lidTop + r * 0.13f),
                    size = Size(r * 0.80f, r * 0.075f),
                    cornerRadius = CornerRadius(r * 0.04f, r * 0.04f)
                )
                // 正中央 Bit 四角星徽标
                drawFourStar(0f, 0f, r * 0.17f, 0f, bodyColor)
                // 底部细长底座唇边
                drawRoundRect(
                    color = lipColor,
                    topLeft = Offset(-r * 0.60f, lidH / 2f + r * 0.025f),
                    size = Size(r * 1.20f, r * 0.10f),
                    cornerRadius = CornerRadius(r * 0.05f, r * 0.05f)
                )
            }
        }
    }

    // 3) 伴随元素：甩晕三星 / 聆听声弧 / 搜索放大镜 / 常规四角星
    when (effMode) {
        BitMood.DIZZY -> {
            for (k in 0..2) {
                val oa = t * 4.6f + k * (Math.PI.toFloat() * 2f / 3f)
                val ox = cx + cos(oa) * r * 0.85f
                val oy = cy - r * 0.96f + sin(oa) * r * 0.22f
                drawFourStar(ox, oy, r * (0.14f + (sin(oa) + 1f) * 0.03f), t * 4f + k, accentColor)
            }
        }
        BitMood.TYPING -> Unit
        BitMood.LISTENING -> {
            // 歪头一侧 2 条扁平同心声波接收弧线，随节拍呼吸淡入淡出
            for (k in 0..1) {
                val pulse = (sin(t * 6.8f - k * 1.15f) + 1f) * 0.5f
                val arcR = r * (0.42f + k * 0.20f)
                drawArc(
                    color = bodyColor.copy(alpha = 0.22f + pulse * 0.46f),
                    startAngle = -46f, sweepAngle = 92f, useCenter = false,
                    topLeft = Offset(cx + r * 0.74f - arcR, cy - r * 0.10f - arcR),
                    size = Size(arcR * 2f, arcR * 2f),
                    style = Stroke(max(2f, r * 0.06f), cap = StrokeCap.Round)
                )
            }
        }
        BitMood.SEARCHING -> {
            val magScale = st.magPop.coerceIn(0f, 1.12f)
            if (magScale > 0.02f) {
                val mx = cx + sin(t * 4.4f) * r * 0.58f
                val my = cy + r * 0.14f + cos(t * 8.8f) * r * 0.18f
                val mr = r * 0.28f
                translate(mx, my) {
                    scale(magScale, magScale, Offset.Zero) {
                        rotate(Math.toDegrees((-0.15f + sin(t * 4.4f) * 0.22f).toDouble()).toFloat(), Offset.Zero) {
                            val sw = max(2.4f, mr * 0.27f)
                            // 浅薄荷实心镜片 + 深色粗圆角镜框与手柄
                            drawCircle(accentColor, mr * 0.72f, Offset.Zero)
                            drawCircle(faceColor, mr * 0.72f, Offset.Zero, style = Stroke(sw))
                            drawLine(
                                color = faceColor,
                                start = Offset(mr * 0.52f, mr * 0.52f),
                                end = Offset(mr * 1.18f, mr * 1.18f),
                                strokeWidth = sw,
                                cap = StrokeCap.Round
                            )
                        }
                    }
                }
            }
        }
        else -> {
            val starX = w / 2f + st.ax
            val starY = h / 2f + st.ay
            val starR = r * 0.21f * st.`as`
            if (holiday != null) {
                drawHolidayCompanionStar(holiday, starX, starY, starR, st.arot)
            } else {
                drawFourStar(starX, starY, starR, st.arot, accentColor)
            }
        }
    }

    // 4) 轻柔 M3E 状态层触摸涟漪
    st.ripples.forEach { rp ->
        drawCircle(accentColor.copy(alpha = rp.alpha * 0.22f), rp.r, Offset(rp.x, rp.y))
    }
}

private fun DrawScope.drawSpiralEye(cx: Float, cy: Float, maxR: Float, phase: Float, dir: Float, color: Color, strokeWidth: Float) {
    val path = Path()
    val pts = 30
    for (i in 0..pts) {
        val frac = i.toFloat() / pts
        val ang = phase * dir + frac * Math.PI.toFloat() * 4.2f
        val rr = frac * maxR
        val x = cx + cos(ang) * rr; val y = cy + sin(ang) * rr
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    drawPath(path, color, style = Stroke(strokeWidth, cap = StrokeCap.Round))
}

private fun DrawScope.drawFourStar(x: Float, y: Float, r: Float, rotRad: Float, color: Color) {
    translate(x, y) {
        rotate(Math.toDegrees(rotRad.toDouble()).toFloat(), Offset.Zero) {
            val ir = r * 0.34f
            val path = Path()
            for (i in 0 until 4) {
                val a = i * Math.PI.toFloat() / 2f
                val px = cos(a) * r; val py = sin(a) * r
                val cpx = cos(a - Math.PI.toFloat() / 4f) * ir
                val cpy = sin(a - Math.PI.toFloat() / 4f) * ir
                if (i == 0) path.moveTo(px, py) else path.quadraticBezierTo(cpx, cpy, px, py)
            }
            path.quadraticBezierTo(cos(-Math.PI.toFloat() / 4f) * ir, sin(-Math.PI.toFloat() / 4f) * ir, r, 0f)
            path.close()
            drawPath(path, color)
        }
    }
}
