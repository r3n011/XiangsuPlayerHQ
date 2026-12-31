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
        )
    }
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
