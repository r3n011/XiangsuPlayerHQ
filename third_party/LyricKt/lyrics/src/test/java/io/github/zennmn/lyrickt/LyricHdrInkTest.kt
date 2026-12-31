package io.github.zennmn.lyrickt

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.nio.ByteBuffer

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LyricHdrInkTest {
    private fun normalizedSurface(width: Int, height: Int): Bitmap {
        // Some HDR surfaces use normalized channels with SDR white below the maximum.
        val rgb = ColorSpace.get(ColorSpace.Named.DISPLAY_P3) as ColorSpace.Rgb
        val space = ColorSpace.Rgb("Linear P3, 3x", rgb.primaries, rgb.whitePoint,
            ColorSpace.Rgb.TransferParameters(3.0, 0.0, 3.0, 0.0, 1.0))
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888, true, space)
    }

    @Test fun enteringAndLeavingTheFeatherKeepsBothSidesAtTheSameBaseBrightness() {
        val out = normalizedSurface(128, 8)
        val canvas = object : Canvas(out) { override fun isHardwareAccelerated() = true }
        canvas.drawColor(Color.BLACK)
        val mask = Bitmap.createBitmap(32, 8, Bitmap.Config.ALPHA_8).apply { eraseColor(Color.WHITE) }
        val texture = LyricGlyphInk.Texture(mask, 1f)
        val palette = LyricSweepPalette(1f, false)
        val hdr = LyricHdrInk()
        val paint = Paint()
        fun draw(left: Float, alpha: Int, sweeping: Boolean, boost: Float = 0f) {
            paint.alpha = alpha
            paint.shader = if (sweeping) LinearGradient(left + 10f, 0f, left + 22f, 0f,
                Color.WHITE, 0x33ffffff, Shader.TileMode.CLAMP) else null
            hdr.prepare(palette, boost).draw(canvas, texture, RectF(left, 0f, left + 32f, 8f), paint, false)
        }
        draw(0f, palette.dark, false)
        draw(32f, 255, true, 2f)
        draw(64f, 255, true)
        draw(96f, palette.bright, false)
        val bytes = ByteBuffer.allocate(out.byteCount)
        out.copyPixelsToBuffer(bytes)
        fun level(x: Int) = bytes.get(4 * x).toInt() and 255
        assertEquals(17, level(16)) // unsung at 20% of SDR white
        assertEquals(level(16), level(60))
        assertEquals(level(16), level(92))
        assertEquals(85, level(112)) // already sung, no remaining boost
        assertEquals(level(112), level(68))
        assertEquals(238, level(36)) // 2.8x only behind the active long-note sweep
    }

    @Test fun normalizedSurfaceReservesSpaceAboveSdrWhite() {
        val out = normalizedSurface(6, 2)
        val canvas = object : Canvas(out) { override fun isHardwareAccelerated() = true }
        canvas.drawColor(Color.WHITE)
        val mask = Bitmap.createBitmap(2, 2, Bitmap.Config.ALPHA_8).apply { eraseColor(Color.WHITE) }
        val ink = LyricHdrInk().prepare(LyricSweepPalette(1f, false), 2f)
        val glyph = LyricGlyphInk.Texture(mask, 1f)
        val paint = Paint()
        ink.draw(canvas, glyph, RectF(2f, 0f, 4f, 2f), paint, false)
        ink.draw(canvas, glyph, RectF(4f, 0f, 6f, 2f), paint, true)
        val bytes = ByteBuffer.allocate(out.byteCount)
        out.copyPixelsToBuffer(bytes)
        fun level(x: Int) = (bytes.get(4 * x).toInt() and 255) * 3f / 255f
        assertEquals(1f, level(0), .01f)
        assertEquals(2.8f, level(2), .01f)
        assertEquals(3f, level(4), .01f)
    }

    @Test fun onlySweptCoverageExceedsPaperWhiteAndTheHaloKeepsItsAlpha() {
        val hdr = LyricHdrInk().prepare(LyricSweepPalette(1f, false), .25f)
        val mask = Bitmap.createBitmap(60, 12, Bitmap.Config.ALPHA_8)
        mask.eraseColor(Color.WHITE)
        val src = LyricGlyphInk.Texture(mask, 1f)
        val out = Bitmap.createBitmap(96, 14, Bitmap.Config.RGBA_F16, true,
            ColorSpace.get(ColorSpace.Named.LINEAR_EXTENDED_SRGB))
        // Exercise the AGSL program with Robolectric's native Skia raster backend.
        // This is a floating-point color test, not a display or HWUI test.
        val canvas = object : Canvas(out) {
            override fun isHardwareAccelerated() = true
        }
        val bounds = RectF(10f, 0f, 70f, 12f)
        val paint = Paint().apply {
            shader = LinearGradient(20f, 0f, 40f, 0f, Color.WHITE, 0x33ffffff, Shader.TileMode.CLAMP)
        }
        hdr.draw(canvas, src, bounds, paint, false)
        fun pixel(x: Int) = out.getColor(x, 6)
        assertEquals(1.225f, pixel(14).red(), .004f)
        assertEquals(1f, pixel(14).alpha(), .002f)
        assertTrue(pixel(30).red() in 1.09f..1.12f)
        assertEquals(1f, pixel(50).red(), .004f)
        assertEquals(.2f, pixel(50).alpha(), .002f)
        assertEquals(0f, pixel(0).alpha(), 0f)
        out.eraseColor(Color.TRANSPARENT)
        paint.alpha = 64
        hdr.draw(canvas, src, bounds, paint, true)
        assertEquals(1.25f, pixel(14).red(), .004f)
        assertEquals(64f / 255f, pixel(14).alpha(), .002f)
        assertEquals(1f, pixel(50).red(), .004f)
        // A blurred glyph only partly covers the pixels just outside the stroke.
        // The swept inner halo can reach its peak there without widening the mask.
        out.eraseColor(Color.TRANSPARENT)
        mask.eraseColor(0x38000000)
        paint.alpha = 255
        hdr.draw(canvas, src, bounds, paint, true)
        assertEquals(1.25f, pixel(14).red(), .004f)
        assertEquals(56f / 255f, pixel(14).alpha(), .002f)
        assertEquals(1f, pixel(50).red(), .004f)
        out.eraseColor(Color.TRANSPARENT)
        mask.eraseColor(0x08000000)
        paint.shader = null
        hdr.draw(canvas, src, bounds, paint, true)
        assertEquals(1f, pixel(14).red(), .004f)
        assertEquals(8f / 255f, pixel(14).alpha(), .002f)
    }
}
