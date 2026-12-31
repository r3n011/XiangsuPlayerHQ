package com.theveloper.pixelplay.data.customicon

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.theveloper.pixelplay.MainActivity
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.preferences.CustomIconPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 把「自定义背景 + 可选 SVG 标志（单色 / 渐变）」合成为一张方形图标。
 *
 * 合成顺序：背景图（或默认应用图标）→ 标志 → 22% 圆角裁切。
 */
@Singleton
class CustomIconComposer @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    companion object {
        const val ICON_SIZE = 512
        private const val LOGO_FRACTION = 0.62f
        private const val CORNER_FRACTION = 0.22f
    }

    fun compose(
        settings: CustomIconPreferences.Settings,
        background: File?,
        foreground: File? = null,
    ): Bitmap {
        val size = ICON_SIZE
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.BLACK)

        drawBackground(canvas, size, background)
        if (foreground != null) {
            drawForegroundImage(canvas, size, foreground, settings.logoScale)
        } else if (settings.logoEnabled) {
            drawLogo(canvas, size, settings)
        }
        applyRoundedCorners(out, size, settings.iconShape)
        return out
    }

    private fun drawForegroundImage(canvas: Canvas, size: Int, file: File, scale: Float) {
        val bitmap = decodeSquare(file) ?: return
        val target = (size * scale.coerceIn(0.25f, 0.92f)).toInt().coerceAtLeast(1)
        val left = (size - target) / 2f
        val top = (size - target) / 2f
        canvas.drawBitmap(
            bitmap,
            Rect(0, 0, bitmap.width, bitmap.height),
            RectF(left, top, left + target, top + target),
            Paint(Paint.FILTER_BITMAP_FLAG)
        )
        bitmap.recycle()
    }

    private fun drawBackground(canvas: Canvas, size: Int, background: File?) {
        val bitmap = background?.let(::decodeSquare)
        if (bitmap != null) {
            val src = Rect(0, 0, bitmap.width, bitmap.height)
            val dst = RectF(0f, 0f, size.toFloat(), size.toFloat())
            canvas.drawBitmap(bitmap, src, dst, Paint(Paint.FILTER_BITMAP_FLAG))
            bitmap.recycle()
            return
        }
        // 没选图片：沿用当前默认图标，保证「默认情况下和现在一致」。
        val icon = runCatching { AppCompatResources.getDrawable(context, R.mipmap.ic_launcher) }.getOrNull()
        if (icon != null) {
            icon.setBounds(0, 0, size, size)
            icon.draw(canvas)
        } else {
            canvas.drawColor(Color.rgb(18, 18, 22))
        }
    }

    private fun decodeSquare(file: File): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > ICON_SIZE * 2 || bounds.outHeight / sample > ICON_SIZE * 2) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
        val side = minOf(bitmap.width, bitmap.height)
        if (side <= 0) {
            bitmap.recycle()
            return null
        }
        val square = Bitmap.createBitmap(
            bitmap,
            (bitmap.width - side) / 2,
            (bitmap.height - side) / 2,
            side,
            side,
        )
        if (square !== bitmap) bitmap.recycle()
        return square
    }

    private fun drawLogo(canvas: Canvas, size: Int, settings: CustomIconPreferences.Settings) {
        val cropped = renderLogoMask(size) ?: return
        val target = (size * settings.logoScale.coerceIn(0.25f, 0.92f)).toInt().coerceAtLeast(1)
        val scale = minOf(
            target.toFloat() / cropped.width,
            target.toFloat() / cropped.height,
        )
        val logoW = (cropped.width * scale).toInt().coerceAtLeast(1)
        val logoH = (cropped.height * scale).toInt().coerceAtLeast(1)

        val tinted = Bitmap.createBitmap(logoW, logoH, Bitmap.Config.ARGB_8888)
        val tintCanvas = Canvas(tinted)
        tintCanvas.drawBitmap(
            cropped,
            Rect(0, 0, cropped.width, cropped.height),
            RectF(0f, 0f, logoW.toFloat(), logoH.toFloat()),
            Paint(Paint.FILTER_BITMAP_FLAG),
        )
        cropped.recycle()

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        if (settings.gradientEnabled) {
            paint.shader = LinearGradient(
                0f,
                0f,
                logoW.toFloat(),
                logoH.toFloat(),
                settings.gradientStart,
                settings.gradientEnd,
                Shader.TileMode.CLAMP,
            )
        } else {
            paint.color = settings.solidColor
        }
        tintCanvas.drawRect(0f, 0f, logoW.toFloat(), logoH.toFloat(), paint)

        val left = (size - logoW) / 2f
        val top = (size - logoH) / 2f
        canvas.drawBitmap(tinted, left, top, Paint(Paint.FILTER_BITMAP_FLAG))
        tinted.recycle()
    }

    /** 把矢量标志渲染成白色蒙版，并按 alpha 包围盒裁掉四周留白。 */
    private fun renderLogoMask(size: Int): Bitmap? {
        val drawable = runCatching {
            AppCompatResources.getDrawable(context, R.drawable.new_monochrome)
        }.getOrNull() ?: return null
        val mask = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(mask)
        drawable.setBounds(0, 0, size, size)
        drawable.setTint(Color.WHITE)
        drawable.draw(canvas)

        val pixels = IntArray(size * size)
        mask.getPixels(pixels, 0, size, 0, 0, size, size)
        var minX = size
        var minY = size
        var maxX = -1
        var maxY = -1
        for (y in 0 until size) {
            val row = y * size
            for (x in 0 until size) {
                if (pixels[row + x] ushr 24 > 8) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (maxX < minX || maxY < minY) {
            mask.recycle()
            return null
        }
        // 留 4% 呼吸空间，避免裁得太贴边。
        val pad = (size * 0.04f).toInt()
        val left = (minX - pad).coerceAtLeast(0)
        val top = (minY - pad).coerceAtLeast(0)
        val right = (maxX + pad).coerceAtMost(size - 1)
        val bottom = (maxY + pad).coerceAtMost(size - 1)
        val cropped = Bitmap.createBitmap(mask, left, top, right - left + 1, bottom - top + 1)
        mask.recycle()
        return cropped
    }

    private fun applyRoundedCorners(bitmap: Bitmap, size: Int, shape: String) {
        val radius = size * CORNER_FRACTION
        val mask = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val maskCanvas = Canvas(mask)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        if (shape == "circle") {
            maskCanvas.drawCircle(size / 2f, size / 2f, size / 2f, paint)
        } else {
            maskCanvas.drawRoundRect(0f, 0f, size.toFloat(), size.toFloat(), radius, radius, paint)
        }
        val canvas = Canvas(bitmap)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        canvas.drawBitmap(mask, 0f, 0f, paint)
        mask.recycle()
    }
}

/** 只负责把合成好的位图钉到桌面上（Android 无法运行时替换应用列表图标）。 */
@Singleton
class CustomIconShortcutManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    companion object {
        private const val SHORTCUT_ID = "pixelplay_custom_icon"
    }

    fun isSupported(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            ShortcutManagerCompat.isRequestPinShortcutSupported(context)

    fun requestPin(bitmap: Bitmap): Boolean {
        if (!isSupported()) return false
        return runCatching {
            val label = context.applicationInfo.loadLabel(context.packageManager).toString()
            val intent = Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_MAIN
                addCategory(Intent.CATEGORY_LAUNCHER)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
            }
            val shortcut = ShortcutInfoCompat.Builder(context, SHORTCUT_ID)
                .setShortLabel(label)
                .setLongLabel(label)
                .setIcon(IconCompat.createWithBitmap(bitmap))
                .setIntent(intent)
                .build()
            ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
            true
        }.getOrDefault(false)
    }
}
