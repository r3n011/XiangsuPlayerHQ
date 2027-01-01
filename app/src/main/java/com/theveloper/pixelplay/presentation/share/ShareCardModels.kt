package com.theveloper.pixelplay.presentation.share

import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.model.Song
import kotlin.random.Random

internal const val CARD_DESIGN_WIDTH_DP = 360f
internal const val SHARE_CARD_ACCENT_VARIANTS = 3

enum class ShareCardTheme(@StringRes val labelRes: Int) {
    ARTWORK(R.string.share_card_theme_artwork),
    MINIMAL(R.string.share_card_theme_minimal),
    POSTER(R.string.share_card_theme_poster),
    POLAROID(R.string.share_card_theme_polaroid),
    BLOCK(R.string.share_card_theme_block),
    RECEIPT(R.string.share_card_theme_receipt),
}

enum class ShareCardAspect(val widthPx: Int, val heightPx: Int, @StringRes val labelRes: Int) {
    STORY(1080, 1920, R.string.share_card_aspect_story),
    PORTRAIT(1080, 1350, R.string.share_card_aspect_portrait),
    SQUARE(1080, 1080, R.string.share_card_aspect_square);

    val ratio: Float get() = widthPx.toFloat() / heightPx
    val designHeightDp: Float get() = CARD_DESIGN_WIDTH_DP * heightPx / widthPx
    val listeningEntries: Int
        get() = when (this) {
            STORY -> 5
            PORTRAIT -> 4
            SQUARE -> 3
        }
}

enum class ShareCardTone { LIGHT, DARK }

@Immutable
data class ShareCardOptions(
    val theme: ShareCardTheme,
    val tone: ShareCardTone,
    val aspect: ShareCardAspect = ShareCardAspect.STORY,
    val accentVariant: Int = 0,
    val showCover: Boolean = true,
    val showTitleArtist: Boolean = true,
) {
    fun withNextTheme(): ShareCardOptions {
        val themes = ShareCardTheme.entries
        return copy(theme = themes[(theme.ordinal + 1) % themes.size])
    }

    fun randomized(random: Random): ShareCardOptions {
        val themes = ShareCardTheme.entries
        val tones = ShareCardTone.entries
        while (true) {
            val candidate = copy(
                theme = themes[random.nextInt(themes.size)],
                tone = tones[random.nextInt(tones.size)],
                accentVariant = random.nextInt(SHARE_CARD_ACCENT_VARIANTS),
            )
            if (candidate != this) return candidate
        }
    }

    companion object {
        fun defaultFor(content: ShareCardContent, darkTone: Boolean): ShareCardOptions = ShareCardOptions(
            theme = ShareCardTheme.ARTWORK,
            tone = if (darkTone) ShareCardTone.DARK else ShareCardTone.LIGHT,
            // A lyric card leads with the lyric stage; the cover stays a tap away in the editor.
            showCover = content !is ShareCardContent.Lyrics,
        )
    }
}

/** Line metrics shared by the card renderer and the dynamic-height calculation. */
internal data class ShareCardLyricMetrics(val fontSizeSp: Float, val gapDp: Int, val charsPerLine: Int)

internal fun shareCardLyricMetrics(lineCount: Int): ShareCardLyricMetrics = when {
    lineCount <= 5 -> ShareCardLyricMetrics(23f, 5, 13)
    lineCount <= 9 -> ShareCardLyricMetrics(19f, 5, 16)
    lineCount <= 14 -> ShareCardLyricMetrics(16f, 4, 20)
    lineCount <= 24 -> ShareCardLyricMetrics(14f, 3, 23)
    lineCount <= 40 -> ShareCardLyricMetrics(13f, 3, 25)
    lineCount <= 70 -> ShareCardLyricMetrics(12f, 2, 27)
    else -> ShareCardLyricMetrics(10f, 2, 32)
}

/**
 * Generated image height. Lyric cards grow with the selected line count so long excerpts never
 * get squeezed into illegible tiny type or clipped by a fixed aspect ratio.
 */
internal fun shareCardHeightPx(content: ShareCardContent, options: ShareCardOptions): Int {
    if (content !is ShareCardContent.Lyrics || content.lines.isEmpty()) {
        return options.aspect.heightPx
    }
    val metrics = shareCardLyricMetrics(content.lines.size)
    val designDensity = 3f // 1080px canvas / 360dp design width
    val wrappedLines = content.lines.sumOf { line ->
        val count = line.trim().length
        if (count == 0) 1 else (count + metrics.charsPerLine - 1) / metrics.charsPerLine
    }
    val lineHeightPx = metrics.fontSizeSp * 1.34f * designDensity
    val gapPx = metrics.gapDp * designDensity
    val textHeightPx = wrappedLines * lineHeightPx + (wrappedLines - 1).coerceAtLeast(0) * gapPx
    val chromePx = when (options.theme) {
        ShareCardTheme.RECEIPT -> 360f
        ShareCardTheme.POSTER -> if (options.showCover) 560f else 360f
        ShareCardTheme.POLAROID -> if (options.showCover) 520f else 340f
        ShareCardTheme.ARTWORK -> if (options.showCover) 520f else 360f
        else -> 360f
    } + if (options.showTitleArtist) 100f else 0f
    val needed = (textHeightPx + chromePx).toInt()
    return needed.coerceIn(options.aspect.heightPx, 9_000)
}

@Immutable
data class ShareCardSubject(
    val title: String,
    val artist: String,
    val album: String,
    val artworkUri: String?,
    val durationMs: Long = 0L,
)

internal fun Song.toShareCardSubject(@Suppress("UNUSED_PARAMETER") resources: Resources): ShareCardSubject =
    ShareCardSubject(
        title = title,
        artist = displayArtist,
        album = album,
        artworkUri = albumArtUriString,
        durationMs = duration,
    )

@Immutable
sealed interface ShareCardContent {
    val subject: ShareCardSubject
    val fileStem: String
    val hasOptionalTitle: Boolean get() = false

    @Immutable
    data class Lyrics(override val subject: ShareCardSubject, val lines: List<String>) : ShareCardContent {
        override val fileStem: String get() = "lyrics_card"
        override val hasOptionalTitle: Boolean get() = true
    }

    @Immutable
    data class NowPlaying(
        override val subject: ShareCardSubject,
        val isCurrentSong: Boolean,
    ) : ShareCardContent {
        override val fileStem: String get() = "song_card"
        @get:StringRes
        val headlineRes: Int
            get() = if (isCurrentSong) R.string.share_card_now_playing else R.string.share_card_song_pick
    }
}
