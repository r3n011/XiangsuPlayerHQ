package com.theveloper.pixelplay.ui.components

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

internal class BitHolidayParticle(
    var x: Float, var y: Float, var vx: Float, var vy: Float,
    var life: Float, val maxLife: Float, val color: Color, val kind: Int
)

internal fun spawnBitHolidayParticles(
    out: MutableList<BitHolidayParticle>,
    cx: Float, cy: Float, r: Float,
    holiday: BitHoliday?,
) {
    val h = holiday ?: return
    val colors = when (h) {
        BitHoliday.SPRING_FESTIVAL -> listOf(Color(0xFFFFD573), Color(0xFFFF6F61))
        BitHoliday.NATIONAL_DAY -> listOf(Color(0xFFFFD25A), Color(0xFFFF7062))
        BitHoliday.MID_AUTUMN -> listOf(Color(0xFFFFE89E), Color(0xFFD9FFF1))
        BitHoliday.DRAGON_BOAT -> listOf(Color(0xFF7CEBC6), Color(0xFF45CE8E), Color(0xFFFFE08A))
        BitHoliday.HALLOWEEN -> listOf(Color(0xFFFF9F5A), Color(0xFFCBB2FF))
        BitHoliday.CHRISTMAS -> listOf(Color(0xFFF0FFFA), Color(0xFFE85656))
        BitHoliday.BIRTHDAY -> listOf(Color(0xFFFFE07D), Color(0xFFFF87AB), Color(0xFF7BD8FF))
    }
    val count = 12
    repeat(count) { i ->
        val ang = (i.toFloat() / count) * PI.toFloat() * 2f + Random.nextFloat() * 0.3f
        val sp = r * (0.55f + Random.nextFloat() * 0.9f)
        out.add(
            BitHolidayParticle(
                x = cx + cos(ang) * r * 0.35f,
                y = cy + sin(ang) * r * 0.35f,
                vx = cos(ang) * sp,
                vy = sin(ang) * sp - r * 0.5f,
                life = 0.65f + Random.nextFloat() * 0.35f,
                maxLife = 1f,
                color = colors[i % colors.size],
                kind = if (h == BitHoliday.SPRING_FESTIVAL && i % 2 == 0) 1 else 0
            )
        )
    }
    if (out.size > 60) repeat(out.size - 60) { out.removeAt(0) }
}

/** 节日限定只替换伴星样式，不改变 Bit 本体、表情、待机/跳舞动画。 */
internal fun DrawScope.drawHolidayCompanionStar(
    holiday: BitHoliday,
    x: Float,
    y: Float,
    radius: Float,
    rotRad: Float,
) {
    when (holiday) {
        BitHoliday.SPRING_FESTIVAL -> {
            drawFourStar2(x, y, radius * 1.30f, rotRad, Color(0xFFFFD573))
            drawFourStar2(x, y, radius * 0.62f, rotRad, Color(0xFFFF6F61))
        }
        BitHoliday.NATIONAL_DAY -> {
            drawStarFive(x, y, radius * 1.28f, 0.44f, rotRad, Color(0xFFFFD25A))
            drawStarFive(x + radius * 0.78f, y + radius * 0.58f, radius * 0.52f, 0.44f, rotRad + 0.25f, Color(0xFFFF7062))
            drawStarFive(x - radius * 0.70f, y - radius * 0.42f, radius * 0.46f, 0.44f, rotRad - 0.3f, Color(0xFFFFD25A))
        }
        BitHoliday.MID_AUTUMN -> {
            val moonPath = Path.combine(
                PathOperation.Difference,
                Path().apply { addOval(Rect(Offset(-radius * 1.30f, -radius * 1.30f), Size(radius * 2.60f, radius * 2.60f))) },
                Path().apply { addOval(Rect(Offset(-radius * 0.52f, -radius * 1.58f), Size(radius * 2.40f, radius * 2.40f))) }
            )
            translate(x, y) {
                rotate(-30f, Offset.Zero) { drawPath(moonPath, Color(0xFFFFE89E)) }
            }
            drawFourStar2(x - radius * 1.05f, y - radius * 1.05f, radius * 0.42f, rotRad * 0.6f, Color(0xFFD9FFF1))
        }
        BitHoliday.DRAGON_BOAT -> {
            translate(x, y) { drawZongzi(radius * 1.35f) }
            drawFourStar2(x + radius * 1.05f, y - radius * 0.95f, radius * 0.46f, rotRad * 0.5f, Color(0xFFFFE08A))
        }
        BitHoliday.HALLOWEEN -> {
            drawFourStar2(x, y, radius * 1.18f, rotRad, Color(0xFFFF9F5A))
            drawFourStar2(x - radius * 0.92f, y + radius * 0.78f, radius * 0.84f, -rotRad * 1.3f, Color(0xFFCBB2FF))
        }
        BitHoliday.CHRISTMAS -> {
            drawSnowflake(x, y, radius * 1.24f, rotRad, Color(0xFFF0FFFA))
        }
        BitHoliday.BIRTHDAY -> {
            drawStarFive(x, y, radius * 1.22f, 0.44f, rotRad, Color(0xFFFFE07D))
            drawStarFive(x - radius * 0.84f, y - radius * 0.62f, radius * 0.68f, 0.44f, -rotRad, Color(0xFFFF87AB))
            drawStarFive(x + radius * 0.86f, y + radius * 0.64f, radius * 0.60f, 0.44f, rotRad * 1.2f, Color(0xFF7BD8FF))
        }
    }
}

internal fun DrawScope.drawHolidayBackdrop(
    holiday: BitHoliday,
    cx: Float, cy: Float, r: Float, t: Float, tap: Float,
) {
    when (holiday) {
        BitHoliday.NATIONAL_DAY -> {
            // 高空克制的扁平几何礼花：细圆环扩散 + 10 道圆头短射线
            val cycle = t % 4.2f
            if (cycle < 1.05f) {
                val p = cycle / 1.05f
                val alpha = (1f - p).coerceIn(0f, 1f) * 0.75f
                val centers = arrayOf(
                    Offset(cx - r * 1.55f, cy - r * 1.28f),
                    Offset(cx + r * 1.65f, cy - r * 1.42f)
                )
                centers.forEachIndexed { idx, c ->
                    val rr = r * (0.28f + p * 0.72f)
                    drawCircle(Color(0xFFFFD25A).copy(alpha = alpha), rr, c, style = Stroke(max(1.5f, r * 0.03f)))
                    val startAng = t * 0.4f + idx
                    repeat(10) { k ->
                        val a = startAng + k * (PI.toFloat() * 2f / 10f)
                        drawLine(
                            Color(0xFFFFB45A).copy(alpha = alpha),
                            Offset(c.x + cos(a) * rr * 0.45f, c.y + sin(a) * rr * 0.45f),
                            Offset(c.x + cos(a) * rr * 1.15f, c.y + sin(a) * rr * 1.15f),
                            strokeWidth = max(1.6f, r * 0.032f),
                            cap = StrokeCap.Round
                        )
                    }
                }
            }
        }
        BitHoliday.CHRISTMAS -> {
            // 低透明初雪微点缓缓飘落
            repeat(14) { i ->
                val speed = 0.14f + (i % 4) * 0.03f
                val px = cx + ((i * 73 % 100) / 100f - 0.5f) * r * 3.3f + sin(t * 0.6f + i) * r * 0.08f
                val py = cy + (((t * speed + i * 0.173f) % 1f) - 0.5f) * r * 3.1f
                drawCircle(Color(0xFFF0FFFA).copy(alpha = 0.22f + (i % 3) * 0.07f), r * (0.022f + (i % 3) * 0.008f), Offset(px, py))
            }
        }
        BitHoliday.DRAGON_BOAT -> {
            // 主体下方 2 道错位慢滑的淡翠水波弧线
            for (k in 0..1) {
                val phase = t * 1.1f + k * 1.4f
                val ox = sin(phase) * r * 0.22f
                val y = cy + r * (1.12f + k * 0.11f)
                drawArc(
                    color = (if (k == 0) Color(0xFF45CE8E) else Color(0xFF7CEBC6)).copy(alpha = 0.40f),
                    startAngle = 196f, sweepAngle = 148f, useCenter = false,
                    topLeft = Offset(cx - r * 0.62f + ox, y - r * 0.10f),
                    size = Size(r * 1.24f, r * 0.22f),
                    style = Stroke(max(1.8f, r * 0.045f), cap = StrokeCap.Round)
                )
            }
        }
        else -> Unit
    }
}

internal fun DrawScope.drawHolidayCompanion(
    holiday: BitHoliday,
    cx: Float, cy: Float, r: Float, t: Float, tap: Float,
) {
    val pulse = 1f + tap * 0.22f
    when (holiday) {
        BitHoliday.SPRING_FESTIVAL -> {
            val sx = cx + r * 1.0f
            val sy = cy - r * 0.88f + sin(t * 2.4f) * 2.5f
            drawFourStar2(sx, sy, r * 0.28f * pulse, t * 0.55f, Color(0xFFFFD573))
            drawFourStar2(sx, sy, r * 0.13f * pulse, t * 0.55f, Color(0xFFFF6F61))
            // 左侧暖金四角小伴星
            drawFourStar2(cx - r * 1.04f, cy - r * 0.62f + cos(t * 2.1f) * 2f, r * 0.12f, -t * 0.45f, Color(0xFFFFD573))
        }
        BitHoliday.NATIONAL_DAY -> {
            val sx = cx + r * 1.0f
            val sy = cy - r * 0.88f + sin(t * 2.2f) * 2.5f
            drawStarFive(sx, sy, r * 0.27f * pulse, 0.44f, -0.16f, Color(0xFFFFD25A))
            val a = t * 0.7f
            drawStarFive(sx + cos(a) * r * 0.34f, sy + sin(a) * r * 0.26f - r * 0.08f, r * 0.11f, 0.44f, 0.25f, Color(0xFFFF7062))
            drawStarFive(sx + cos(a + PI.toFloat()) * r * 0.30f, sy + sin(a + PI.toFloat()) * r * 0.22f + r * 0.10f, r * 0.10f, 0.44f, -0.3f, Color(0xFFFFD25A))
        }
        BitHoliday.MID_AUTUMN -> {
            val sx = cx + r * 1.0f
            val sy = cy - r * 0.88f + sin(t * 1.8f) * 2.5f
            val moonPath = Path.combine(
                PathOperation.Difference,
                Path().apply { addOval(Rect(Offset(-r * 0.27f, -r * 0.27f), Size(r * 0.54f, r * 0.54f))) },
                Path().apply { addOval(Rect(Offset(-r * 0.11f, -r * 0.33f), Size(r * 0.50f, r * 0.50f))) }
            )
            translate(sx, sy) {
                rotate(-29.8f, Offset.Zero) {
                    scale(pulse, pulse, Offset.Zero) { drawPath(moonPath, Color(0xFFFFE89E)) }
                }
            }
            drawFourStar2(cx + r * 0.40f, cy - r * 1.26f + sin(t * 2.0f) * 2f, r * 0.09f, t * 0.4f, Color(0xFFD9FFF1))
        }
        BitHoliday.DRAGON_BOAT -> {
            val sx = cx + r * 1.0f
            val sy = cy - r * 0.88f + sin(t * 2.0f) * 2.5f
            translate(sx, sy) {
                scale(pulse, pulse, Offset.Zero) { drawZongzi(r * 0.26f) }
            }
            drawFourStar2(sx + r * 0.40f, sy - r * 0.32f, r * 0.10f, t * 0.5f, Color(0xFFFFE08A))
        }
        BitHoliday.HALLOWEEN -> {
            val speed = 1.0f + tap * 2.2f
            for (k in 0..1) {
                val a = t * 1.55f * speed + k * PI.toFloat()
                val sx = cx + cos(a) * r * 1.15f
                val sy = cy - r * 0.12f + sin(a) * r * 0.65f
                if (k == 0) drawFourStar2(sx, sy, r * 0.22f, t * 0.7f, Color(0xFFFF9F5A))
                else drawFourStar2(sx, sy, r * 0.16f, -t * 0.9f, Color(0xFFCBB2FF))
            }
        }
        BitHoliday.CHRISTMAS -> {
            val sx = cx + r * 1.0f
            val sy = cy - r * 0.88f + sin(t * 2.1f) * 2.5f
            drawSnowflake(sx, sy, r * 0.24f * pulse, t * (0.45f + tap * 3f), Color(0xFFF0FFFA))
        }
        BitHoliday.BIRTHDAY -> {
            drawStarFive(cx + r * 1.0f, cy - r * 0.86f + sin(t * 2.4f) * 2f, r * 0.23f, 0.44f, t * 0.5f, Color(0xFFFFE07D))
            drawStarFive(cx - r * 0.96f, cy - r * 0.72f + cos(t * 2.8f) * 2f, r * 0.16f, 0.44f, -t * 0.7f, Color(0xFFFF87AB))
            drawStarFive(cx + r * 0.92f, cy + r * 0.66f + sin(t * 2.6f) * 2f, r * 0.14f, 0.44f, t * 0.8f, Color(0xFF7BD8FF))
        }
    }
}

internal fun DrawScope.drawChristmasScarfOnBody(bodyPath: Path, r: Float, t: Float) {
    clipPath(bodyPath) {
        drawRoundRect(
            color = Color(0xFFE85656),
            topLeft = Offset(-r * 1.0f, r * 0.52f),
            size = Size(r * 2.0f, r * 0.46f),
            cornerRadius = CornerRadius(r * 0.15f)
        )
        drawRoundRect(
            color = Color(0xFFFFF4E6),
            topLeft = Offset(-r * 1.0f, r * 0.63f),
            size = Size(r * 2.0f, r * 0.065f),
            cornerRadius = CornerRadius(r * 0.03f)
        )
    }
    translate(r * 0.56f, r * 0.60f + sin(t * 3.1f) * r * 0.025f) {
        rotate(12f + sin(t * 3.1f) * 3f, Offset.Zero) {
            drawRoundRect(
                color = Color(0xFFD64545),
                topLeft = Offset(-r * 0.10f, 0f),
                size = Size(r * 0.22f, r * 0.38f),
                cornerRadius = CornerRadius(r * 0.09f)
            )
        }
    }
}

internal fun DrawScope.drawHolidayParticles(particles: List<BitHolidayParticle>, r: Float) {
    particles.forEach { p ->
        val a = (p.life / p.maxLife).coerceIn(0f, 1f)
        if (p.kind == 1) {
            drawFourStar2(p.x, p.y, r * 0.07f, p.life * 4f, p.color.copy(alpha = a))
        } else {
            drawCircle(p.color.copy(alpha = a), r * (0.035f + (p.kind % 2) * 0.01f), Offset(p.x, p.y))
        }
    }
}

private fun DrawScope.drawFourStar2(x: Float, y: Float, radius: Float, rotRad: Float, color: Color) {
    translate(x, y) {
        rotate(Math.toDegrees(rotRad.toDouble()).toFloat(), Offset.Zero) {
            val ir = radius * 0.34f
            val path = Path()
            for (i in 0 until 4) {
                val a = i * PI.toFloat() / 2f
                val px = cos(a) * radius
                val py = sin(a) * radius
                val cpx = cos(a - PI.toFloat() / 4f) * ir
                val cpy = sin(a - PI.toFloat() / 4f) * ir
                if (i == 0) path.moveTo(px, py) else path.quadraticBezierTo(cpx, cpy, px, py)
            }
            path.quadraticBezierTo(cos(-PI.toFloat() / 4f) * ir, sin(-PI.toFloat() / 4f) * ir, radius, 0f)
            path.close()
            drawPath(path, color)
        }
    }
}

private fun DrawScope.drawStarFive(x: Float, y: Float, outer: Float, innerRatio: Float, rotRad: Float, color: Color) {
    translate(x, y) {
        rotate(Math.toDegrees(rotRad.toDouble()).toFloat(), Offset.Zero) {
            val inner = outer * innerRatio
            val path = Path()
            for (i in 0 until 10) {
                val a = -PI.toFloat() / 2f + i * PI.toFloat() / 5f
                val rr = if (i % 2 == 0) outer else inner
                val px = cos(a) * rr
                val py = sin(a) * rr
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            path.close()
            drawPath(path, color)
        }
    }
}

private fun DrawScope.drawZongzi(size: Float) {
    val tri = Path().apply {
        moveTo(0f, -size)
        lineTo(size * 0.88f, size * 0.68f)
        quadraticBezierTo(0f, size * 0.94f, -size * 0.88f, size * 0.68f)
        close()
    }
    drawPath(tri, Color(0xFF26A96C))
    clipPath(tri) {
        val fold = Path().apply {
            moveTo(-size * 1.0f, -size * 0.4f)
            lineTo(0f, -size * 1.05f)
            lineTo(-size * 0.15f, size * 0.9f)
            lineTo(-size * 1.0f, size * 0.9f)
            close()
        }
        drawPath(fold, Color(0xFF42CE8C))
    }
    val ribbon = Color(0xFFFFE08A)
    drawLine(ribbon, Offset(0f, -size * 0.78f), Offset(0f, size * 0.80f), size * 0.13f, StrokeCap.Round)
    drawLine(ribbon, Offset(-size * 0.62f, size * 0.20f), Offset(size * 0.62f, size * 0.20f), size * 0.13f, StrokeCap.Round)
    drawCircle(Color(0xFFFFD15C), size * 0.12f, Offset(0f, size * 0.20f))
}

private fun DrawScope.drawSnowflake(x: Float, y: Float, radius: Float, rotRad: Float, color: Color) {
    translate(x, y) {
        rotate(Math.toDegrees(rotRad.toDouble()).toFloat(), Offset.Zero) {
            repeat(3) {
                rotate(60f * it, Offset.Zero) {
                    drawLine(color, Offset(0f, -radius), Offset(0f, radius), max(2f, radius * 0.18f), StrokeCap.Round)
                }
            }
            drawCircle(color, radius * 0.16f, Offset.Zero)
        }
    }
}
