package com.theveloper.pixelplay.presentation.bit

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * Bit 配色令牌的对比度回归测试。
 *
 * 覆盖深色 / 浅色两套令牌的关键组合：正文与次文字 ≥4.5:1，大字与图标 ≥3:1。
 */
class BitContrastTest {

    @Test
    fun contrastRatio_returnsWcagExtremes() {
        assertThat(contrastRatio(ARGB_BLACK, ARGB_WHITE)).isWithin(0.01f).of(21f)
        assertThat(contrastRatio(ARGB_WHITE, ARGB_WHITE)).isWithin(0.01f).of(1f)
        assertThat(contrastRatio(ARGB_WHITE, ARGB_BLACK)).isWithin(0.01f).of(21f)
    }

    @Test
    fun contrastRatio_blendsTranslucentForegroundOverBackground() {
        val opaque = contrastRatio(ARGB_WHITE, ARGB_BLACK)
        val translucent = contrastRatio(ARGB_HALF_WHITE, ARGB_BLACK)

        assertThat(translucent).isLessThan(opaque)
        assertThat(translucent).isWithin(0.05f).of(5.32f)
    }

    @Test
    fun darkTokens_keepBodyTextReadable() {
        assertBodyTextPairs(BitDarkVisuals)
    }

    @Test
    fun lightTokens_keepBodyTextReadable() {
        assertBodyTextPairs(BitLightVisuals)
    }

    @Test
    fun lightTextPrimary_reachesMaximumContrastOnPage() {
        val ratio = contrastRatio(BitLightVisuals.textPrimary, BitLightVisuals.pageBackground)

        assertThat(ratio).isAtLeast(14f)
    }

    @Test
    fun accentAsIcon_meetsLargeTextThreshold() {
        listOf(BitDarkVisuals, BitLightVisuals).forEach { tokens ->
            val surfaceName = if (tokens.isDark) "dark" else "light"
            assertWithMessage("$surfaceName accent/cardBackground")
                .that(contrastRatio(tokens.accent, tokens.cardBackground))
                .isAtLeast(BitContrastLargeText)
            assertWithMessage("$surfaceName accent/cardElevated")
                .that(contrastRatio(tokens.accent, tokens.cardElevated))
                .isAtLeast(BitContrastLargeText)
        }
    }

    @Test
    fun primaryButtonText_isReadableOnAccentGradient() {
        listOf(BitDarkVisuals, BitLightVisuals).forEach { tokens ->
            val surfaceName = if (tokens.isDark) "dark" else "light"
            tokens.accentGradient.forEachIndexed { index, stop ->
                assertWithMessage("$surfaceName onAccent/gradient[$index]")
                    .that(contrastRatio(tokens.onAccent, stop))
                    .isAtLeast(BitContrastBodyText)
            }
        }
    }

    @Test
    fun hudText_isReadableOnOpaqueHudSurface() {
        listOf(BitDarkVisuals, BitLightVisuals).forEach { tokens ->
            val surfaceName = if (tokens.isDark) "dark" else "light"
            assertThat(tokens.hudSurface.alpha).isWithin(0.001f).of(1f)
            assertWithMessage("$surfaceName hudText")
                .that(contrastRatio(tokens.hudText, tokens.hudSurface))
                .isAtLeast(BitContrastBodyText)
            assertWithMessage("$surfaceName hudTextSecondary")
                .that(contrastRatio(tokens.hudTextSecondary, tokens.hudSurface))
                .isAtLeast(BitContrastBodyText)
        }
    }

    @Test
    fun scrim_keepsSpotlightSeparation() {
        assertThat(BitDarkVisuals.scrim.alpha).isWithin(0.02f).of(0.58f)
        assertThat(BitLightVisuals.scrim.alpha).isWithin(0.02f).of(0.66f)
    }

    private fun assertBodyTextPairs(tokens: BitVisualTokens) {
        val surfaceName = if (tokens.isDark) "dark" else "light"
        val backgrounds = listOf(
            "cardBackground" to tokens.cardBackground,
            "cardElevated" to tokens.cardElevated,
            "pageBackground" to tokens.pageBackground
        )
        val foregrounds = listOf(
            "textPrimary" to tokens.textPrimary,
            "textSecondary" to tokens.textSecondary,
            "textDisabled" to tokens.textDisabled,
            "accentText" to tokens.accentText,
            "success" to tokens.success,
            "warning" to tokens.warning,
            "error" to tokens.error
        )

        foregrounds.forEach { (foregroundName, foreground) ->
            backgrounds.forEach { (backgroundName, background) ->
                assertWithMessage("$surfaceName $foregroundName/$backgroundName")
                    .that(contrastRatio(foreground, background))
                    .isAtLeast(BitContrastBodyText)
            }
        }
    }

    private companion object {
        private const val ARGB_WHITE = 4_294_967_295L
        private const val ARGB_BLACK = 4_278_190_080L
        private const val ARGB_HALF_WHITE = 2_164_260_863L
    }
}
