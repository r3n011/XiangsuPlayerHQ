package io.github.zennmn.lyrickt

import android.util.DisplayMetrics
import android.util.TypedValue

/** Horizontal placement within a word column when timed pronunciation is shown. */
public enum class InlinePronunciationLayout {
    /** Centers the original text and its pronunciation within the column. */
    CENTERED,

    /** Aligns to the column's start and keeps Ruby centered over its base. */
    AMLL,
}

/** Host-selected horizontal lyric alignment. UNSPECIFIED preserves the built-in reading-order layout. */
public enum class LyricTextAlignment {
    UNSPECIFIED,
    START,
    CENTER,
    END,
}

/** Host-selected glyph treatment. */
public enum class LyricTextEffect {
    FILLED,
    OUTLINE,
}

/**
 * Optional host dimensions for [NativeLyricsView]. Null values use the built-in layout
 * for the current lyric type. Font sizes are in sp. Spacing and physical left/right
 * insets are in dp. [textSizeOffsetSp] adjusts the lead size and scales all lyric text
 * proportionally. [lineSpacingOffsetDp] adjusts the resolved row spacing.
 * [inheritBackgroundAnnotationSizes] lets the backing voice use explicitly set lead
 * annotation sizes when it has no override of its own.
 * [inlinePronunciationLayout] applies to timed pronunciation in both voices.
 * [pronunciationAsPrimary] gives timed word readings or a line reading the primary
 * text style. The pronunciation annotation toggle then shows the original as small text
 * for each voice where a reading is promoted.
 */
public data class LyricTypography(
    val mainTextSizeSp: Float? = null,
    val backgroundTextSizeSp: Float? = null,
    val translationTextSizeSp: Float? = null,
    val pronunciationTextSizeSp: Float? = null,
    val lineSpacingDp: Float? = null,
    val leftContentInsetDp: Float? = null,
    val rightContentInsetDp: Float? = null,
    val backgroundTranslationTextSizeSp: Float? = null,
    val backgroundPronunciationTextSizeSp: Float? = null,
    val inlinePronunciationLayout: InlinePronunciationLayout = InlinePronunciationLayout.CENTERED,
    val inheritBackgroundAnnotationSizes: Boolean = true,
    val textSizeOffsetSp: Float = 0f,
    val lineSpacingOffsetDp: Float = 0f,
    val pronunciationAsPrimary: Boolean = false,
    val alignment: LyricTextAlignment = LyricTextAlignment.UNSPECIFIED,
    val letterSpacingEm: Float = 0f,
    val textEffect: LyricTextEffect = LyricTextEffect.FILLED,
    val activeLineScale: Float = 1f,
) {
    init {
        require(listOfNotNull(mainTextSizeSp, backgroundTextSizeSp, translationTextSizeSp,
            pronunciationTextSizeSp, backgroundTranslationTextSizeSp, backgroundPronunciationTextSizeSp)
            .all { it.isFinite() && it > 0f }) { "Lyric text sizes must be finite and positive" }
        require(listOfNotNull(lineSpacingDp, leftContentInsetDp, rightContentInsetDp)
            .all { it.isFinite() && it >= 0f }) { "Lyric spacing and insets must be finite and nonnegative" }
        require(textSizeOffsetSp.isFinite() && lineSpacingOffsetDp.isFinite()) {
            "Lyric typography offsets must be finite"
        }
        require(letterSpacingEm.isFinite() && activeLineScale.isFinite() && activeLineScale > 0f) {
            "Lyric tracking and active scale must be finite"
        }
    }
}

internal fun LyricTypography.scaleTextSize(sizeSp: Float, baseMainSp: Float): Float {
    if (textSizeOffsetSp == 0f) return sizeSp
    val scale = ((baseMainSp + textSizeOffsetSp) / baseMainSp).coerceAtLeast(.5f)
    return (sizeSp * scale).coerceAtLeast(1f)
}

internal fun LyricTypography.timedMainTextPx(metrics: DisplayMetrics): Float {
    val base = mainTextSizeSp ?: LyricMotion.karaokeMainSp
    return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, scaleTextSize(base, base).coerceAtLeast(1f), metrics)
}
