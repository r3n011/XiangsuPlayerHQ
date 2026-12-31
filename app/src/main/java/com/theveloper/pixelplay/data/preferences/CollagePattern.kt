package com.theveloper.pixelplay.data.preferences

import androidx.annotation.StringRes
import com.theveloper.pixelplay.R

/** Arrangements of the Home "Your Mix" collage, matching upstream PixelPlayer. */
enum class CollagePattern(
    val storageKey: String,
    @StringRes val labelRes: Int,
) {
    CLASSIC("cosmic_swirl", R.string.collage_style_classic),
    COOKIE_GARDEN("cookie_garden", R.string.collage_style_cookie_garden),
    ORBIT("orbit", R.string.collage_style_orbit),
    PYRAMID("pyramid", R.string.collage_style_pyramid),
    PLAYGROUND("playground", R.string.collage_style_playground),
    CASCADE("cascade", R.string.collage_style_cascade),
    GALLERY("gallery", R.string.collage_style_gallery),
    CONFETTI("confetti", R.string.collage_style_confetti),
    SHAPESHIFT("shapeshift", R.string.collage_style_shapeshift),
    FLUX("flux", R.string.collage_style_flux),
    SEESAW("seesaw", R.string.collage_style_seesaw);

    val labelResId: Int get() = labelRes
    val isShapePattern: Boolean get() = this != CLASSIC
    fun next(): CollagePattern = entries[(ordinal + 1) % entries.size]

    companion object {
        val default: CollagePattern = CLASSIC

        private val legacyKeys: Map<String, CollagePattern> = mapOf(
            "honeycomb_groove" to SEESAW,
            "vinyl_stack" to CASCADE,
            "pixel_mosaic" to FLUX,
            "stardust_scatter" to CONFETTI,
            "soft_orbit" to ORBIT,
            "arrow_fanfare" to PLAYGROUND,
            "sunny_bloom" to PYRAMID,
            "pixel_cookie" to COOKIE_GARDEN,
            "heart_garden" to GALLERY,
        )

        fun fromStorageKey(value: String?): CollagePattern =
            entries.firstOrNull { it.storageKey == value } ?: legacyKeys[value] ?: default
    }
}

enum class CollageMotion(
    val storageKey: String,
    @StringRes val labelRes: Int,
) {
    STILL("still", R.string.collage_motion_still),
    GENTLE("gentle", R.string.collage_motion_gentle),
    LIVELY("lively", R.string.collage_motion_lively);

    companion object {
        val default: CollageMotion = GENTLE
        fun fromStorageKey(value: String?): CollageMotion =
            entries.firstOrNull { it.storageKey == value } ?: default
    }
}

enum class CollageSpacing(
    val storageKey: String,
    @StringRes val labelRes: Int,
    val shapeScale: Float,
) {
    SNUG("snug", R.string.collage_spacing_snug, 1f),
    BALANCED("balanced", R.string.collage_spacing_balanced, 0.93f),
    AIRY("airy", R.string.collage_spacing_airy, 0.85f);

    companion object {
        val default: CollageSpacing = BALANCED
        fun fromStorageKey(value: String?): CollageSpacing =
            entries.firstOrNull { it.storageKey == value } ?: default
    }
}
