package io.github.zennmn.lyrickt

import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import androidx.annotation.RequiresApi

/** One program per lyrics viewport. Both passes sample the original glyph and moving feather. */
@RequiresApi(33)
internal class LyricHdrInk {
    private val white = LinearGradient(0f, 0f, 1f, 0f, Color.WHITE, Color.WHITE, Shader.TileMode.CLAMP)
    private val shader = RuntimeShader(
        """
        uniform shader glyph;
        uniform shader feather;
        uniform float4 placement;
        uniform float4 profile;

        half4 main(float2 p) {
            float a = glyph.eval((p - placement.xy) * placement.zw).a;
            float mask = feather.eval(p).a;
            half alpha = half(a * mask);
            if (profile.z == 0.0) {
                return half4(fromLinearSrgb(half3(1.0)) * alpha, alpha);
            }
            // The unsung part has nonzero opacity. Subtract it before applying any HDR gain.
            float swept = clamp((mask - profile.x) * profile.y, 0.0, 1.0);
            // Give the inner halo full gain while keeping its diffuse tail at SDR.
            // Reserve the last 10% of the stroke's surplus for its inner edge.
            float core = profile.w > 0.5 ? smoothstep(0.05, 0.22, a)
                                        : 1.0 - 0.10 * smoothstep(0.86, 1.0, a);
            half3 light = fromLinearSrgb(half3(1.0 + profile.z * core * swept));
            return half4(light * alpha, alpha);
        }
        """.trimIndent(),
    )

    private val paint = Paint()
    private var feather: Shader? = null
    private var neutralProfile = false
    private lateinit var palette: LyricSweepPalette
    private var boost = 0f

    fun prepare(palette: LyricSweepPalette, boost: Float): LyricHdrInk {
        this.palette = palette
        this.boost = boost
        return this
    }

    fun draw(
        canvas: Canvas,
        texture: LyricGlyphInk.Texture,
        bounds: RectF,
        original: Paint,
        halo: Boolean,
    ) {
        val mask = original.shader
        val pixels = texture.bitmap
        val sampler = texture.sampler ?: BitmapShader(pixels, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            filterMode = BitmapShader.FILTER_MODE_LINEAR
            texture.sampler = this
        }
        shader.setInputBuffer("glyph", sampler)
        // A band shares its feather. Most glyphs have no boost, even on the active row.
        val input = mask ?: white
        if (feather !== input) {
            shader.setInputShader("feather", input)
            feather = input
        }
        shader.setFloatUniform("placement", bounds.left, bounds.top, pixels.width / bounds.width(), pixels.height / bounds.height())
        if (boost != 0f || !neutralProfile) {
            val bright = if (halo) palette.maskBright else palette.bright
            val dark = if (halo) palette.maskDark else palette.dark
            shader.setFloatUniform("profile", if (mask == null) 0f else dark / 255f,
                if (mask == null) 1f else 255f / (bright - dark), boost, if (halo) 1f else 0f)
            neutralProfile = boost == 0f
        }
        paint.alpha = original.alpha
        paint.shader = shader
        canvas.drawRect(bounds, paint)
    }
}
