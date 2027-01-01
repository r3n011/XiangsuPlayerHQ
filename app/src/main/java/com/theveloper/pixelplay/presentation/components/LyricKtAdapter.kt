@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.theveloper.pixelplay.presentation.components

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.res.ResourcesCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.model.Lyrics
import com.theveloper.pixelplay.ui.theme.downloadableFontForKey
import com.theveloper.pixelplay.ui.theme.getCustomFontsDir
import com.theveloper.pixelplay.ui.theme.isCustomFontKey
import io.github.zennmn.lyrickt.DefaultLyricInkTheme
import io.github.zennmn.lyrickt.LyricInkTheme
import io.github.zennmn.lyrickt.LyricLine
import io.github.zennmn.lyrickt.LyricSong
import io.github.zennmn.lyrickt.LyricToken
import io.github.zennmn.lyrickt.LyricTextAlignment
import io.github.zennmn.lyrickt.LyricTextEffect
import io.github.zennmn.lyrickt.LyricTypography
import io.github.zennmn.lyrickt.LyricVoice
import io.github.zennmn.lyrickt.NativeLyricsView
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/** Converts PixelPlayer's local [Lyrics] model into LyricKt's [LyricSong]. */
internal fun Lyrics.toLyricKSong(durationMs: Long): LyricSong {
    val syncedLines = synced
    if (!syncedLines.isNullOrEmpty()) {
        val wordTimed = syncedLines.any { !it.words.isNullOrEmpty() }
        val mapped = syncedLines.mapIndexed { index, line ->
            val begin = line.time.toLong().coerceAtLeast(0L)
            val nextTime = syncedLines.getOrNull(index + 1)?.time?.toLong()
                ?: durationMs.takeIf { it > 0L }
                ?: (begin + 5_000L)
            val end = maxOf(begin + 1L, nextTime)
            val words = line.words.orEmpty()
            val tokens = if (words.isEmpty()) emptyList() else words.mapIndexed { wi, word ->
                val tokenBegin = word.time.toLong().coerceAtLeast(0L)
                val nextWord = words.getOrNull(wi + 1)?.time?.toLong() ?: end
                val tokenEnd = if (word.durationMs > 0) tokenBegin + word.durationMs else nextWord
                LyricToken(
                    begin = tokenBegin,
                    end = maxOf(tokenBegin + 1L, tokenEnd.coerceAtMost(end)),
                    text = word.word,
                    // Preserve the word boundary spaces that the LRC/YRC parser stores on
                    // startsNewWord instead of keeping whitespace inside each word token.
                    spaceAfter = words.getOrNull(wi + 1)?.startsNewWord == true,
                )
            }
            LyricLine(
                begin = begin,
                end = maxOf(end, tokens.maxOfOrNull { it.end } ?: end),
                main = LyricVoice(
                    text = line.line,
                    tokens = tokens,
                    translation = line.translation.orEmpty(),
                    pronunciation = line.romanization.orEmpty(),
                ),
            )
        }
        return LyricSong(
            timing = if (wordTimed) "Word" else "Line",
            duration = durationMs.coerceAtLeast(0L),
            lines = mapped,
            language = "zh-Hans",
        )
    }
    val plainLines = plain.orEmpty().map { raw ->
        val text = raw.substringBefore('\n')
        val translation = raw.substringAfter('\n', "")
        LyricLine(
            begin = 0L,
            end = 0L,
            main = LyricVoice(text = text, translation = translation),
        )
    }
    return LyricSong(
        timing = "None",
        duration = durationMs.coerceAtLeast(0L),
        lines = plainLines,
        language = "zh-Hans",
    )
}

private class FontFamilyKeyHolder(var value: String)

@Composable
private fun rememberLyricKtTheme(context: Context, fontKeyHolder: FontFamilyKeyHolder): LyricInkTheme =
    remember(context) {
        object : LyricInkTheme {
            override fun typeface(
                context: Context,
                sizeSp: Float,
                weight: Int,
                exactWeight: Boolean,
            ): Typeface? {
                val fontFamilyKey = fontKeyHolder.value
                val fileName = when {
                    isCustomFontKey(fontFamilyKey) -> fontFamilyKey.removePrefix("CUSTOM:")
                    else -> downloadableFontForKey(fontFamilyKey)?.fileName
                }
                if (fileName != null) {
                    val file = File(getCustomFontsDir(context), fileName)
                    if (file.exists()) {
                        runCatching { Typeface.createFromFile(file) }.getOrNull()?.let { base ->
                            return runCatching { Typeface.create(base, weight, false) }.getOrDefault(base)
                        }
                    }
                }
                fun resourceFont(resId: Int): Typeface? =
                    runCatching { ResourcesCompat.getFont(context, resId) }.getOrNull()
                val base = when (fontFamilyKey.uppercase()) {
                    "DEFAULT" -> resourceFont(R.font.gflex_variable)
                        ?: Typeface.create(Typeface.DEFAULT, weight, false)
                    "SERIF" -> Typeface.create(Typeface.SERIF, weight, false)
                    "MONOSPACE" -> Typeface.create(Typeface.MONOSPACE, weight, false)
                    "CURSIVE" -> Typeface.create("cursive", weight)
                    "SYSTEM_DEFAULT" -> Typeface.create(Typeface.DEFAULT, weight, false)
                    "SANS_SERIF" -> Typeface.create(Typeface.SANS_SERIF, weight, false)
                    "MONTSERRAT" -> resourceFont(R.font.montserrat_bold)
                        ?: Typeface.create("sans-serif-medium", weight)
                    else -> Typeface.create(Typeface.DEFAULT, weight, false)
                }
                return runCatching { Typeface.create(base, weight, false) }.getOrDefault(base)
            }

            override fun rowPressBackground(context: Context): Drawable? =
                DefaultLyricInkTheme.rowPressBackground(context)

            override fun attributionBadge(context: Context): Drawable? = null
        }
    }

/**
 * 全量歌词显示组件：完全由 LyricKt 的 NativeLyricsView 渲染，保留本地播放同步、歌词偏移、
 * 翻译/音译开关、字体/字号/字重/行距、动态模糊、点击跳转和长按分享。
 */
@Composable
internal fun LyricKtLyricsView(
    lyrics: Lyrics,
    durationMs: Long,
    playbackPositionFlow: StateFlow<Long>,
    isPlaying: Boolean,
    lyricsSyncOffset: Int,
    previewSeekPosition: Long?,
    fontFamilyKey: String,
    mainTextSizeSp: Float,
    lineSpacingMultiplier: Float,
    fontWeight: Int,
    showTranslation: Boolean,
    showRomanization: Boolean,
    useAnimatedLyrics: Boolean,
    animatedLyricsBlurEnabled: Boolean,
    animatedLyricsBlurStrength: Float,
    bottomInset: Dp,
    lyricsAlignment: String = "left",
    currentLineExtraSizeSp: Float = 0f,
    letterSpacingEm: Float = 0f,
    lyricsTextEffect: String = "FILLED",
    onSeek: (Long) -> Unit,
    onLongPressLine: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val fontKeyHolder = remember { FontFamilyKeyHolder(fontFamilyKey) }
    SideEffect { fontKeyHolder.value = fontFamilyKey }
    val theme = rememberLyricKtTheme(context, fontKeyHolder)
    val currentOnSeek by rememberUpdatedState(onSeek)
    val currentOnLongPress by rememberUpdatedState(onLongPressLine)
    val currentOffset by rememberUpdatedState(lyricsSyncOffset)
    val currentLyrics by rememberUpdatedState(lyrics)
    val position by playbackPositionFlow.collectAsStateWithLifecycle()
    var prepared by remember(lyrics, durationMs) { mutableStateOf<NativeLyricsView.PreparedSong?>(null) }
    var view by remember { mutableStateOf<NativeLyricsView?>(null) }
    var installedPrepared by remember { mutableStateOf<NativeLyricsView.PreparedSong?>(null) }
    var installedView by remember { mutableStateOf<NativeLyricsView?>(null) }

    LaunchedEffect(lyrics, durationMs) {
        val song = lyrics.toLyricKSong(durationMs)
        prepared = withContext(Dispatchers.Default) {
            NativeLyricsView.prepareSong(song)
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            NativeLyricsView(ctx, theme).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                this.onSeek = { targetMs -> currentOnSeek(targetMs) }
                this.onLyricLongPress = { targetMs ->
                    val syncedLines = currentLyrics.synced.orEmpty()
                    val offset = currentOffset.toLong()
                    var nearest = -1
                    var nearestDist = Long.MAX_VALUE
                    syncedLines.forEachIndexed { index, line ->
                        val t = (line.time.toLong() + offset).coerceAtLeast(0L)
                        val d = kotlin.math.abs(t - targetMs)
                        if (d < nearestDist) { nearestDist = d; nearest = index }
                    }
                    if (nearest >= 0) {
                        currentOnLongPress(nearest)
                        true
                    } else false
                }
                addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                    if (height > 0) setFocusCenter(height * 0.5f)
                }
                view = this
            }
        },
        update = { v ->
            view = v
            if (v.background == null) v.setBackgroundColor(android.graphics.Color.TRANSPARENT)
        }
    )

    LaunchedEffect(view, fontFamilyKey) {
        fontKeyHolder.value = fontFamilyKey
        view?.refreshTypeface()
    }

    LaunchedEffect(view, prepared) {
        val v = view ?: return@LaunchedEffect
        val p = prepared ?: return@LaunchedEffect
        if (installedPrepared !== p || installedView !== v) {
            installedPrepared = p
            installedView = v
            if (v.height > 0) v.setFocusCenter(v.height * 0.5f)
            v.setPreparedSong(p, position, isPlaying, allowBackwardCorrection = true)
        }
    }

    LaunchedEffect(view, lyricsSyncOffset) {
        view?.lyricOffsetMs = lyricsSyncOffset.toLong()
    }

    LaunchedEffect(view, showTranslation, showRomanization) {
        view?.showAnnotations(showTranslation, showRomanization)
    }

    LaunchedEffect(view, fontWeight) {
        view?.setFontWeight(fontWeight.coerceAtLeast(0))
    }

    LaunchedEffect(view, useAnimatedLyrics, animatedLyricsBlurEnabled, animatedLyricsBlurStrength) {
        val v = view ?: return@LaunchedEffect
        v.setLightweightMode(!useAnimatedLyrics)
        v.setDistanceBlur(
            enabled = useAnimatedLyrics && animatedLyricsBlurEnabled,
            offsetPx = with(density) { (animatedLyricsBlurStrength.coerceIn(0.1f, 3f) * 2f).dp.toPx().toInt() },
        )
    }

    LaunchedEffect(
        view,
        mainTextSizeSp,
        lineSpacingMultiplier,
        lyricsAlignment,
        currentLineExtraSizeSp,
        letterSpacingEm,
        lyricsTextEffect,
    ) {
        val v = view ?: return@LaunchedEffect
        val baseSize = mainTextSizeSp.coerceAtLeast(8f)
        val extraSize = currentLineExtraSizeSp.coerceIn(0f, 16f)
        val lineSpacingDp = (baseSize * lineSpacingMultiplier.coerceIn(1f, 2f)).coerceAtLeast(1f)
        val alignment = when (lyricsAlignment.lowercase()) {
            "center" -> LyricTextAlignment.CENTER
            "right", "end" -> LyricTextAlignment.END
            else -> LyricTextAlignment.START
        }
        v.setTypography(
            LyricTypography(
                mainTextSizeSp = baseSize,
                lineSpacingDp = lineSpacingDp,
                leftContentInsetDp = 24f,
                rightContentInsetDp = 24f,
                alignment = alignment,
                letterSpacingEm = letterSpacingEm.coerceIn(0f, 0.2f),
                textEffect = if (lyricsTextEffect.equals("OUTLINE", ignoreCase = true)) {
                    LyricTextEffect.OUTLINE
                } else {
                    LyricTextEffect.FILLED
                },
                activeLineScale = 1f + extraSize / baseSize,
            )
        )
    }

    LaunchedEffect(view, bottomInset) {
        view?.setBottomObstruction(with(density) { bottomInset.toPx() })
    }

    LaunchedEffect(view, position, isPlaying, lyricsSyncOffset) {
        view?.syncPlayback(position, isPlaying)
    }

    LaunchedEffect(view, previewSeekPosition) {
        val v = view ?: return@LaunchedEffect
        if (previewSeekPosition != null) {
            v.previewSeek(previewSeekPosition, dragging = true)
        } else {
            v.confirmSeek(position, isPlaying)
        }
    }
}
