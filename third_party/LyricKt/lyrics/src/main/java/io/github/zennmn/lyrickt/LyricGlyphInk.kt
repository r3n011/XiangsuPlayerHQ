package io.github.zennmn.lyrickt

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.icu.lang.UCharacter
import android.icu.lang.UProperty
import android.os.Build
import android.os.Process
import android.os.Trace
import android.text.TextPaint
import android.util.DisplayMetrics
import android.util.LruCache
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Rasterizes the shaped text in its measured position once. Sampling the resulting texture
 * at fractional positions avoids the native text rasterizer snapping the animated baseline.
 */
internal class LyricGlyphInk private constructor(
    private val cache: Cache,
    private val shape: Shape,
    private val sourcePaint: TextPaint,
    private val shadowRadius: Float,
    private val originX: Float,
    private val originY: Float,
) {
    private val bodyBounds = RectF(originX, originY, originX + shape.width, originY + shape.height)
    private val haloBounds = RectF()
    private val paintedBodyBounds = RectF()
    // A shared minimum footprint keeps a short emphasis visible outside
    // the glyph even at small sizes. Ordinary glyphs still have no halo.
    private val haloKey = if (shadowRadius > 0f) {
        HaloKey(shape, maxOf(shadowRadius, shape.size * .13f, 1.5f))
    } else null
    private var haloQueued = false
    private var retainedBody: Texture? = null
    private var retainedHalo: Texture? = null
    val colorGlyph get() = shape.colorGlyph
    val hasHalo get() = haloKey != null

    fun prewarmBody(): Boolean = retainedBody != null || cache.prepareBody(shape, sourcePaint)

    fun drawHalo(
        canvas: Canvas,
        paint: Paint,
        alpha: Int,
        glowAlpha: Float,
        glowRadius: Float,
        scale: Float,
        shiftX: Float,
        shiftY: Float,
        retainTexture: Boolean = false,
        hdr: LyricHdrInk? = null,
    ) {
        val key = haloKey ?: return
        if (glowAlpha <= 0f) {
            releaseHalo()
            return
        }
        // Ramp against the original AMLL radius, independent of the
        // texture's minimum footprint. Skip fully transparent draws.
        val fraction = (glowRadius / shadowRadius).coerceIn(0f, 1f)
        val opacity = (alpha * glowAlpha * fraction).roundToInt()
        if (opacity == 0) return
        val glyph = retainedHalo ?: cache.haloTexture(key, retainTexture) {
            bodyTexture(retainTexture)
        }.also { if (retainTexture) retainedHalo = it }
        val x = originX + glyph.x / glyph.density
        val y = originY + glyph.y / glyph.density
        val halo = glyph.bitmap
        haloBounds.set(x * scale + shiftX, y * scale + shiftY,
            (x + halo.width / glyph.density) * scale + shiftX,
            (y + halo.height / glyph.density) * scale + shiftY)
        paint.alpha = opacity
        if (hdr != null && Build.VERSION.SDK_INT >= 33) hdr.draw(canvas, glyph, haloBounds, paint, halo = true)
        else cache.drawTexture(canvas, halo, haloBounds, paint)
    }

    fun drawBody(
        canvas: Canvas,
        paint: Paint,
        alpha: Int,
        scale: Float,
        shiftX: Float,
        shiftY: Float,
        warmHalo: Boolean = false,
        retainTexture: Boolean = false,
        hdr: LyricHdrInk? = null,
    ) {
        val glyph = bodyTexture(retainTexture)
        if (warmHalo && haloKey != null && !haloQueued) {
            haloQueued = cache.prepareHalo(haloKey, glyph)
        }
        paint.alpha = alpha
        val bounds = if (scale == 1f && shiftX == 0f && shiftY == 0f) {
            bodyBounds
        } else {
            paintedBodyBounds.apply {
                set(bodyBounds.left * scale + shiftX, bodyBounds.top * scale + shiftY,
                    bodyBounds.right * scale + shiftX, bodyBounds.bottom * scale + shiftY)
            }
        }
        if (hdr != null && Build.VERSION.SDK_INT >= 33) hdr.draw(canvas, glyph, bounds, paint, halo = false)
        else cache.drawTexture(canvas, glyph.bitmap, bounds, paint)
    }

    fun releaseHalo() {
        if (retainedHalo == null) return
        retainedHalo = null
        cache.release(checkNotNull(haloKey))
    }

    fun releaseTextures() {
        releaseHalo()
        if (retainedBody != null) {
            retainedBody = null
            cache.release(shape)
        }
        haloQueued = false
    }

    private fun bodyTexture(retain: Boolean): Texture =
        retainedBody ?: cache.bodyTexture(shape, sourcePaint, retain).also {
            if (retain) retainedBody = it
        }

    internal data class Texture(
        val bitmap: Bitmap,
        val density: Float,
        val x: Int = 0,
        val y: Int = 0,
    ) {
        // UI-thread only. Reuse the existing pixels and evict the sampler with the texture.
        var sampler: BitmapShader? = null
    }

    internal sealed interface TextureKey

    internal data class HaloKey(val shape: Shape, val radius: Float) : TextureKey

    internal data class Shape(
        val text: String,
        val rtl: Boolean,
        val typeface: Typeface?,
        val size: Float,
        val tracking: Float,
        val flags: Int,
        val leftPadding: Int,
        val baseline: Int,
        val width: Int,
        val height: Int,
        val paintStyle: Int = Paint.Style.FILL.ordinal,
        val strokeWidth: Float = 0f,
    ) : TextureKey {
        val samples: Int get() = if (width <= 2_048 && height <= 1_024 && width * height <= 96_000) 2 else 1
        val colorGlyph: Boolean by lazy(LazyThreadSafetyMode.PUBLICATION) {
            var offset = 0
            while (offset < text.length) {
                val point = text.codePointAt(offset)
                if (point == 0xFE0F || UCharacter.hasBinaryProperty(point, UProperty.EMOJI_PRESENTATION)) {
                    return@lazy true
                }
                offset += Character.charCount(point)
            }
            false
        }
    }

    class Cache(private val maxBytes: Int = 1_536 * 1024, private val worker: Executor = glyphWorker) {
        internal data class Stats(
            val hits: Long,
            val misses: Long,
            val entries: Int,
            val bytes: Int,
            val maxBytes: Int,
        )

        private val entries = object : LruCache<TextureKey, Texture>(maxBytes) {
            override fun sizeOf(key: TextureKey, value: Texture): Int = value.bitmap.allocationByteCount
        }
        private class Retained(val texture: Texture, var users: Int = 1)

        // Visible rows share these references on the UI thread. An active body survives
        // cache pressure until its row releases it, even if halo prewarm fills the LRU.
        private val retained = HashMap<TextureKey, Retained>()
        private val queuedHalos = HashSet<HaloKey>()
        private val queuedBodies = HashSet<Shape>()
        private val shaderToBand = Matrix()
        private val shaderToBitmap = Matrix()

        internal fun drawTexture(canvas: Canvas, bitmap: Bitmap, bounds: RectF, paint: Paint) {
            val shader = paint.shader
            if (shader == null || bitmap.config != Bitmap.Config.ALPHA_8) {
                canvas.drawBitmap(bitmap, null, bounds, paint)
                return
            }

            // Alpha masks sample their paint shader in bitmap space. Make the bitmap
            // placement explicit and undo it in the shader to keep the feather in band space.
            val scaleX = bounds.width() / bitmap.width
            val scaleY = bounds.height() / bitmap.height
            val hasShaderMatrix = shader.getLocalMatrix(shaderToBand)
            shaderToBitmap.setScale(1f / scaleX, 1f / scaleY)
            shaderToBitmap.preTranslate(-bounds.left, -bounds.top)
            if (hasShaderMatrix) shaderToBitmap.preConcat(shaderToBand)

            val saved = canvas.save()
            try {
                canvas.translate(bounds.left, bounds.top)
                canvas.scale(scaleX, scaleY)
                shader.setLocalMatrix(shaderToBitmap)
                canvas.drawBitmap(bitmap, 0f, 0f, paint)
            } finally {
                shader.setLocalMatrix(if (hasShaderMatrix) shaderToBand else null)
                canvas.restoreToCount(saved)
            }
        }

        fun get(
            text: String,
            start: Int,
            end: Int,
            rtl: Boolean,
            paint: TextPaint,
            x: Float,
            width: Float,
            top: Float,
            bottom: Float,
            baseline: Float,
            shadowRadius: Float,
        ): LyricGlyphInk {
            val pad = ceil(paint.textSize * .25f).toInt().coerceAtLeast(3)
            // Placement stays fractional on the quad. The same run has one cache key
            // even when it occurs at a different fractional x in another bubble or word cell.
            val shape = Shape(
                text.substring(start, end), rtl, paint.typeface, paint.textSize, paint.letterSpacing, paint.flags,
                pad, (baseline - top).roundToInt() + pad,
                (ceil(width).toInt() + pad * 2).coerceAtLeast(1),
                (ceil(bottom - top).toInt() + pad * 2).coerceAtLeast(1),
                paint.style.ordinal, paint.strokeWidth,
            )
            return LyricGlyphInk(this, shape, paint, shadowRadius, x - pad, top - pad)
        }

        internal fun bodyTexture(shape: Shape, paint: TextPaint, retain: Boolean): Texture = texture(shape, retain) {
            rasterizeBody(shape, paint, prewarm = false)
        }

        private fun rasterizeBody(shape: Shape, paint: TextPaint, prewarm: Boolean): Texture {
            val tracing = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && Trace.isEnabled()
            if (tracing) Trace.beginSection(if (prewarm) "LyricKt.glyphPrewarm" else "LyricKt.glyphRaster")
            try {
                val texture = rasterize(shape, paint)
                // A visible draw never waits for a speculative raster or loses its uploaded bitmap.
                if (prewarm) synchronized(entries) {
                    entries.get(shape)?.let { return it }
                    entries.put(shape, texture)
                } else {
                    entries.put(shape, texture)
                }
                texture.bitmap.prepareToDraw()
                return texture
            } finally {
                if (tracing) Trace.endSection()
            }
        }

        internal fun haloTexture(key: HaloKey, retain: Boolean, body: () -> Texture): Texture =
            texture(key, retain) { rasterizeHalo(key, body()) }

        private inline fun texture(key: TextureKey, retain: Boolean, create: () -> Texture): Texture {
            val resident = retained[key]
            if (resident != null) {
                if (retain) resident.users++
                return resident.texture
            }
            val texture = entries.get(key) ?: create()
            if (retain) retained[key] = Retained(texture)
            return texture
        }

        internal fun release(key: TextureKey) {
            val resident = checkNotNull(retained[key])
            resident.users--
            if (resident.users == 0) {
                retained.remove(key)
                entries.put(key, resident.texture)
            }
        }

        /** Snapshot the measured paint on the UI thread. No worker keeps a row or touches retained. */
        internal fun prepareBody(shape: Shape, paint: TextPaint): Boolean {
            if (shape.samples == 1 || retained.containsKey(shape) || entries.get(shape) != null) return true
            synchronized(queuedBodies) {
                if (shape in queuedBodies) return true
                if (queuedBodies.size >= MAX_QUEUED_BODIES) return false
                queuedBodies.add(shape)
            }
            val copy = TextPaint(paint)
            worker.execute {
                try {
                    if (entries.get(shape) == null) rasterizeBody(shape, copy, prewarm = true)
                } finally {
                    synchronized(queuedBodies) { queuedBodies.remove(shape) }
                }
            }
            return true
        }

        /** Warm only glyphs that were drawn, with a bounded backlog during rapid scrolling. */
        internal fun prepareHalo(key: HaloKey, body: Texture): Boolean {
            if (retained.containsKey(key) || entries.get(key) != null) return true
            synchronized(queuedHalos) {
                if (key in queuedHalos) return true
                if (queuedHalos.size >= MAX_QUEUED_HALOS) return false
                queuedHalos.add(key)
            }
            worker.execute {
                try {
                    if (entries.get(key) == null) rasterizeHalo(key, body, prewarm = true)
                } finally {
                    synchronized(queuedHalos) { queuedHalos.remove(key) }
                }
            }
            return true
        }

        internal fun statsForTest(): Stats = Stats(
            hits = entries.hitCount().toLong(),
            misses = entries.missCount().toLong(),
            entries = entries.snapshot().size,
            bytes = entries.size(),
            maxBytes = maxBytes,
        )

        private fun rasterize(shape: Shape, paint: TextPaint): Texture {
            // Two samples per axis leave enough precision for a 0.05em float even
            // with the fixed-point bilinear path used by software Canvas.
            val samples = shape.samples
            val density = samples.toFloat()
            val config = if (shape.colorGlyph) Bitmap.Config.ARGB_8888 else Bitmap.Config.ALPHA_8
            val body = Bitmap.createBitmap(shape.width * samples, shape.height * samples, config)
            body.density = Bitmap.DENSITY_NONE
            Canvas(body).apply {
                scale(density, density)
                drawTextRun(shape.text, 0, shape.text.length, 0, shape.text.length,
                    shape.leftPadding.toFloat(), shape.baseline.toFloat(), shape.rtl, paint)
            }
            return Texture(body, density)
        }

        private fun rasterizeHalo(key: HaloKey, body: Texture, prewarm: Boolean = false): Texture {
            val tracing = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && Trace.isEnabled()
            if (tracing) {
                Trace.beginSection(if (prewarm) "LyricKt.haloPrewarm" else "LyricKt.haloRaster")
            }
            try {
                val offset = IntArray(2)
                val sigma = key.radius * body.density / 2f
                // Match the CSS text-shadow sigma in Android's mask filter.
                val blur = Paint().apply {
                    color = Color.WHITE
                    maskFilter = BlurMaskFilter((sigma - .5f) / .57735026f, BlurMaskFilter.Blur.NORMAL)
                }
                val halo = body.bitmap.extractAlpha(blur, offset).apply {
                    density = Bitmap.DENSITY_NONE
                }
                val texture = Texture(halo, body.density, offset[0], offset[1])
                // A frame can need the halo before the worker finishes. Keep the texture
                // already published by either path so its GPU upload can be reused.
                val published = synchronized(entries) { entries.get(key) ?: texture.also { entries.put(key, it) } }
                if (published === texture) halo.prepareToDraw()
                return published
            } finally {
                if (tracing) Trace.endSection()
            }
        }

        companion object {
            private const val MIN_LYRIC_BYTES = 16 * 1024 * 1024
            private const val MAX_LYRIC_BYTES = 24 * 1024 * 1024
            private const val REFERENCE_SCALED_DENSITY = 3f
            private const val MAX_QUEUED_HALOS = 16
            internal const val MAX_QUEUED_BODIES = 12
            private val glyphWorker = Executors.newSingleThreadExecutor { work ->
                Thread({
                    Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
                    work.run()
                }, "LyricKt glyphs").apply { isDaemon = true }
            }

            /**
             * Leaves room for both the outgoing and incoming lyric viewports during a seek.
             * At ordinary phone density this is 16 MiB. Larger text scales grow the budget
             * quadratically, capped at 24 MiB.
             */
            internal fun forLyrics(metrics: DisplayMetrics): Cache =
                Cache(recommendedBytesFor(metrics))

            internal fun recommendedBytesFor(metrics: DisplayMetrics): Int {
                val scale = (metrics.scaledDensity / REFERENCE_SCALED_DENSITY).coerceAtLeast(1f)
                val scaled = (MIN_LYRIC_BYTES.toDouble() * scale * scale).roundToLong()
                return scaled.coerceIn(MIN_LYRIC_BYTES.toLong(), MAX_LYRIC_BYTES.toLong()).toInt()
            }
        }
    }
}
