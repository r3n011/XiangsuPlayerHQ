package io.github.zennmn.lyrickt

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.TextPaint
import android.util.DisplayMetrics
import android.util.TypedValue
import android.view.View.MeasureSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h873dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LyricGlyphCacheTest {
    @Test
    fun repeatedNotesReuseTheWarmedHaloAtDifferentOpacities() {
        val tasks = ArrayList<Runnable>()
        val cache = LyricGlyphInk.Cache(worker = { tasks.add(it) })
        val brush = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 96f }
        fun glyph() = cache.get("光", 0, 1, false, brush, 0f, 96f, 0f, 120f, 96f, shadowRadius = 16f)
        val first = glyph()
        val second = glyph()
        val bitmap = Bitmap.createBitmap(120, 140, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        for (ink in listOf(first, second)) ink.drawBody(canvas, brush, 255, 1f, 0f, 0f, warmHalo = true)
        assertEquals(1, tasks.size)
        tasks.single().run()
        val warmed = cache.statsForTest()
        assertEquals(2, warmed.entries)
        fun alpha(ink: LyricGlyphInk, intensity: Float): Int {
            bitmap.eraseColor(Color.TRANSPARENT)
            ink.drawHalo(canvas, brush, 255, intensity, 16f, 1f, 0f, 0f)
            return (0 until 96).maxOf { Color.alpha(bitmap.getPixel(it, 60)) }
        }
        val bright = alpha(first, 1f)
        assertTrue(alpha(second, .5f) in 1 until bright)
        assertEquals(warmed.misses, cache.statsForTest().misses)
        assertEquals(warmed.bytes, cache.statsForTest().bytes)
    }

    @Test
    fun shortNotesShareTheMinimumHaloWithoutStretchingTheAttack() {
        val pending = ArrayList<Runnable>()
        val cache = LyricGlyphInk.Cache(worker = { pending += it })
        val brush = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 68f }
        val frame = Bitmap.createBitmap(130, 130, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(frame)
        fun note(radius: Float) = cache.get("光", 0, 1, false, brush, 0f, 68f, 0f, 84f, 68f, radius)
        assertFalse(note(0f).hasHalo)
        val short = note(.38f)
        val longerRadius = brush.textSize * .13f
        val longer = note(longerRadius)
        for (ink in listOf(short, longer)) {
            assertTrue(ink.hasHalo)
            ink.drawBody(canvas, brush, 255, 1f, 0f, 0f, warmHalo = true)
        }
        assertEquals(1, pending.size)
        pending.single().run()
        val warm = cache.statsForTest()
        short.drawHalo(canvas, brush, 200, .10f, .19f, 1f, 0f, 0f)
        assertEquals(10, brush.alpha)
        short.drawHalo(canvas, brush, 200, .10f, .38f, 1f, 0f, 0f)
        assertEquals(20, brush.alpha)
        longer.drawHalo(canvas, brush, 200, .10f, longerRadius, 1f, 0f, 0f)
        assertEquals(20, brush.alpha)
        assertEquals(warm.misses, cache.statsForTest().misses)
        assertEquals(warm.bytes, cache.statsForTest().bytes)
        // A normal three-second note retains its own wider halo.
        note(brush.textSize * .15f).drawBody(canvas, brush, 255, 1f, 0f, 0f, warmHalo = true)
        assertEquals(2, pending.size)
    }

    @Test
    fun prewarmUsesFinalBodyShapesAndVisibleDrawsNeverWait() {
        val pending = ArrayList<Runnable>()
        val cache = LyricGlyphInk.Cache(worker = { pending += it })
        val context = RuntimeEnvironment.getApplication()
        val row = LyricInkView(context, glyphInk = cache)
        val tokens = listOf("天", "地", "天").mapIndexed { i, text ->
            LyricToken(i * 400L, i * 400L + 400L, text, pronunciation = "abc")
        }
        fun layout(size: Float) {
            row.setTypography(LyricTypography(mainTextSizeSp = size))
            row.measure(MeasureSpec.makeMeasureSpec(1080, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            row.layout(0, 0, row.measuredWidth, row.measuredHeight)
        }
        row.bind(LyricLine(0L, 1200L, LyricVoice(tokens = tokens)), "Word", "", "", false, false, true, 0)
        layout(30f)
        row.prewarmBody()
        row.prewarmBody()
        assertEquals(3, pending.size) // Two distinct main glyphs and one shared reading.
        assertEquals(0, cache.statsForTest().entries)
        layout(36f)
        row.prewarmBody()
        assertEquals(5, pending.size)
        // A real draw wins a race with the worker, including a stale layout at a different size.
        fun frame() = Bitmap.createBitmap(row.width, row.height, Bitmap.Config.ARGB_8888).also { row.draw(Canvas(it)) }
        val visible = frame()
        assertEquals(3, cache.statsForTest().entries)
        pending.forEach { it.run() }
        assertEquals(5, cache.statsForTest().entries)
        layout(30f)
        row.setAnnotations(false, false)
        layout(30f)
        val before = cache.statsForTest()
        frame()
        assertEquals(before.misses, cache.statsForTest().misses)
        row.setAnnotations(false, true)
        layout(36f)
        assertTrue(visible.sameAs(frame()))
    }

    @Test
    fun warmupIncludesMeasuredInlineReadingsAndBothBackingPositions() {
        for (above in listOf(false, true)) {
            val pending = ArrayList<Runnable>()
            val cache = LyricGlyphInk.Cache(worker = { pending += it })
            val row = LyricInkView(RuntimeEnvironment.getApplication(), glyphInk = cache)
            val voice = LyricVoice(tokens = listOf(LyricToken(100, 600, "星", pronunciation = "xīng")))
            val backing = LyricVoice(tokens = listOf(LyricToken(300, 700, "光", pronunciation = "guāng")))
            row.bind(LyricLine(100, 700, voice, backing), "Word", "", "", false, false, true, 0,
                backgroundAbove = above)
            row.setLinePresentation(true, true, android.os.SystemClock.uptimeMillis())
            row.measure(MeasureSpec.makeMeasureSpec(1080, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            row.layout(0, 0, row.measuredWidth, row.measuredHeight)
            row.prewarmBody()
            row.prewarmBody()
            assertEquals(4, pending.size)
            pending.forEach { it.run() }
            val warm = cache.statsForTest()
            row.draw(Canvas(Bitmap.createBitmap(row.width, row.height, Bitmap.Config.ARGB_8888)))
            assertEquals(warm.misses, cache.statsForTest().misses)
            assertEquals(warm.bytes, cache.statsForTest().bytes)
        }
    }

    @Test
    fun openingAHarmonyPrioritizesItsOwnMeasuredInkEvenAfterALongMainLine() {
        val queue = ArrayList<Runnable>()
        val cache = LyricGlyphInk.Cache(worker = { queue += it })
        val row = LyricInkView(RuntimeEnvironment.getApplication(), glyphInk = cache)
        val main = LyricVoice(tokens = List(18) { i ->
            LyricToken(i * 100L, i * 100L + 100, ('春' + i).toString())
        })
        val backing = LyricVoice(tokens = listOf(LyricToken(200, 1_000, "雨", pronunciation = "yǔ")))
        row.bind(LyricLine(0, 1_800, main, backing), "Word", "", "", false, false, true, 0)
        val now = android.os.SystemClock.uptimeMillis()
        row.setLinePresentation(false, true, now)
        fun measure() {
            row.measure(MeasureSpec.makeMeasureSpec(1080, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            row.layout(0, 0, row.measuredWidth, row.measuredHeight)
        }
        measure()
        row.prewarmBody()
        assertEquals(12, queue.size)
        queue.forEach { it.run() }
        queue.clear()
        row.setLinePresentation(true, false, now)
        measure()
        row.prewarmBody(backingOnly = true)
        row.prewarmBody(backingOnly = true)
        assertEquals(2, queue.size)
    }

    @Test
    fun prewarmIsBoundedAndDoesNotPublishOverADrawnBody() {
        val queue = ArrayList<Runnable>()
        val cache = LyricGlyphInk.Cache(worker = { queue += it })
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 48f }
        val inks = uniqueGlyphs(0x4e00, 80).map {
            cache.get(it, 0, it.length, false, paint, 0f, 48f, 0f, 60f, 48f, shadowRadius = 0f)
        }
        inks.forEach { it.prewarmBody() }
        assertTrue(queue.size in 1..12)
        val first = inks.first()
        val canvas = Canvas(Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888))
        first.drawBody(canvas, Paint(), 255, 1f, 0f, 0f)
        val drawn = cache.statsForTest().bytes
        paint.textSize = 10f
        queue.forEach { it.run() }
        assertEquals(drawn * queue.size, cache.statsForTest().bytes)
        val misses = cache.statsForTest().misses
        for (ink in inks.take(queue.size)) ink.drawBody(canvas, Paint(), 255, 1f, 0f, 0f)
        assertEquals(misses, cache.statsForTest().misses)
    }

    @Test
    fun aSeekWorkingSetNoLongerThrashesTheGlyphTextures() {
        val context = RuntimeEnvironment.getApplication()
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            textSize = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP,
                LyricMotion.karaokeMainSp,
                context.resources.displayMetrics,
            )
            typeface = Typeface.DEFAULT
            color = Color.WHITE
        }
        val canvas = Canvas(Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888))
        val outgoing = uniqueGlyphs(0x4E00, 72)
        val incoming = uniqueGlyphs(0x5200, 72)
        val emphasisHalo = uniqueGlyphs(0x6000, 8)
        val colorGlyph = listOf("😀", "😃")
        val oldViewportCache = LyricGlyphInk.Cache(4 * 1024 * 1024)
        val seekCache = LyricGlyphInk.Cache.forLyrics(context.resources.displayMetrics)

        fill(oldViewportCache, outgoing, paint, canvas)
        fill(oldViewportCache, incoming, paint, canvas)
        fill(oldViewportCache, emphasisHalo, paint, canvas, shadowRadius = paint.textSize * .2f)
        fill(oldViewportCache, colorGlyph, paint, canvas)
        fill(seekCache, outgoing, paint, canvas)
        fill(seekCache, incoming, paint, canvas)
        fill(seekCache, emphasisHalo, paint, canvas, shadowRadius = paint.textSize * .2f)
        fill(seekCache, colorGlyph, paint, canvas)

        val oldBaseline = oldViewportCache.statsForTest()
        val seekBaseline = seekCache.statsForTest()
        fill(oldViewportCache, outgoing, paint, canvas)
        fill(oldViewportCache, incoming, paint, canvas)
        fill(oldViewportCache, emphasisHalo, paint, canvas, shadowRadius = paint.textSize * .2f)
        fill(oldViewportCache, colorGlyph, paint, canvas)
        fill(seekCache, outgoing, paint, canvas)
        fill(seekCache, incoming, paint, canvas)
        fill(seekCache, emphasisHalo, paint, canvas, shadowRadius = paint.textSize * .2f)
        fill(seekCache, colorGlyph, paint, canvas)

        val old = oldViewportCache.statsForTest()
        val next = seekCache.statsForTest()
        val oldRasterizations = old.misses - oldBaseline.misses
        val seekHits = next.hits - seekBaseline.hits
        val seekRasterizations = next.misses - seekBaseline.misses
        println("4MiB repeated rasterizations=$oldRasterizations; " +
            "seek cache hits=$seekHits rasterizations=$seekRasterizations entries=${next.entries} " +
            "bytes=${next.bytes}")
        assertTrue("the 4 MiB cache must demonstrate repeated evictions", oldRasterizations >= 154L)
        assertTrue("the browsing cache should reuse its first pass", seekHits >= 154L)
        assertEquals("the two-viewport working set should stay resident",
            0L, seekRasterizations)
        assertTrue(next.maxBytes >= 16 * 1024 * 1024)
    }

    @Test
    fun cacheBudgetTracksTheMeasuredTextScaleWithinTheMemoryCeiling() {
        val normal = DisplayMetrics().apply {
            density = 3f
            scaledDensity = 3f
        }
        val largeText = DisplayMetrics().apply {
            density = 3f
            scaledDensity = 3.9f
        }
        val lowDensity = DisplayMetrics().apply {
            density = 2f
            scaledDensity = 2f
        }

        assertEquals(16 * 1024 * 1024, LyricGlyphInk.Cache.recommendedBytesFor(normal))
        assertEquals(24 * 1024 * 1024, LyricGlyphInk.Cache.recommendedBytesFor(largeText))
        assertEquals(16 * 1024 * 1024, LyricGlyphInk.Cache.recommendedBytesFor(lowDensity))
    }

    private fun fill(
        cache: LyricGlyphInk.Cache,
        glyphs: List<String>,
        paint: TextPaint,
        canvas: Canvas,
        shadowRadius: Float = 0f,
    ) {
        for (glyph in glyphs) {
            cache.get(
                text = glyph,
                start = 0,
                end = glyph.length,
                rtl = false,
                paint = paint,
                x = 20f,
                width = 84f,
                top = 0f,
                bottom = 120f,
                baseline = 96f,
                shadowRadius = shadowRadius,
            ).apply {
                if (shadowRadius > 0f) drawHalo(canvas, Paint(), 255, 1f, shadowRadius, 1f, 0f, 0f)
                drawBody(canvas, Paint(), 255, 1f, 0f, 0f)
            }
        }
    }

    private fun uniqueGlyphs(first: Int, count: Int): List<String> =
        List(count) { Character.toString(first + it) }
}
