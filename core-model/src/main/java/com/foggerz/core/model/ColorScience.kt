package com.foggerz.core.model

import kotlin.math.pow

/**
 * Colour science from Steven's Glass Horizon board ("Color Science &
 * Lighting Architecture"): a colour is never a single swatch — it is a
 * VALUE SET. Shadows fall to deep magenta, midtones live in rose quartz,
 * highlights bloom to blush white, and blacks sit in forbidden deep violet
 * so the haze never fully releases its grip.
 *
 * [ValueRamp.forColor] builds that set for any base colour: five stops
 * (deep, shadow, mid, highlight, bloom) whose hues are pulled toward the
 * board's science colours while the base colour's identity is preserved.
 */
object ColorScience {
    val DEEP_MAGENTA = RgbaColor(0x88 / 255f, 0x00 / 255f, 0x57 / 255f, 1f)   // #880057
    val SHADOW_MAGENTA = RgbaColor(0xBB / 255f, 0x00 / 255f, 0x37 / 255f, 1f) // #BB0037
    val ROSE_QUARTZ = RgbaColor(0xF7 / 255f, 0xCA / 255f, 0xC9 / 255f, 1f)    // #F7CAC9
    val BLUSH_WHITE = RgbaColor(0xFF / 255f, 0xF0 / 255f, 0xF3 / 255f, 1f)    // #FFF0F3
    val DEEP_VIOLET = RgbaColor(0x1A / 255f, 0x00 / 255f, 0x1A / 255f, 1f)    // #1A001A

    /** The board's own ramp, in value order. */
    val CONCEPT_RAMP: List<RgbaColor> =
        listOf(DEEP_VIOLET, DEEP_MAGENTA, SHADOW_MAGENTA, ROSE_QUARTZ, BLUSH_WHITE)

    fun luminance(c: RgbaColor): Float =
        0.2126f * c.r + 0.7152f * c.g + 0.0722f * c.b

    fun blend(a: RgbaColor, b: RgbaColor, t: Float): RgbaColor {
        val k = t.coerceIn(0f, 1f)
        return RgbaColor(
            a.r + (b.r - a.r) * k,
            a.g + (b.g - a.g) * k,
            a.b + (b.b - a.b) * k,
            a.a + (b.a - a.a) * k,
        )
    }

    /** Scale a colour's brightness toward [target] luminance, keeping hue. */
    fun relight(c: RgbaColor, target: Float): RgbaColor {
        val lum = luminance(c)
        if (lum < 1e-4f) return RgbaColor(target, target * 0.9f, target, c.a)
        val f = (target / lum).coerceIn(0f, 4f)
        return RgbaColor(
            (c.r * f).coerceIn(0f, 1f),
            (c.g * f).coerceIn(0f, 1f),
            (c.b * f).coerceIn(0f, 1f),
            c.a,
        )
    }
}

/** Five-stop value set for one base colour: deep, shadow, mid, highlight, bloom. */
data class ValueRamp(
    val deep: RgbaColor,
    val shadow: RgbaColor,
    val mid: RgbaColor,
    val highlight: RgbaColor,
    val bloom: RgbaColor,
) {
    val stops: List<RgbaColor> get() = listOf(deep, shadow, mid, highlight, bloom)

    companion object {
        fun forColor(base: RgbaColor): ValueRamp {
            val lum = ColorScience.luminance(base)
            // Shadows: pull the base toward shadow-magenta and down in value.
            val shadow = ColorScience.blend(
                ColorScience.relight(base, (lum * 0.45f).coerceAtLeast(0.03f)),
                ColorScience.SHADOW_MAGENTA, 0.45f,
            )
            // Deep: the violet floor — blacks never go neutral.
            val deep = ColorScience.blend(
                ColorScience.relight(base, (lum * 0.16f).coerceAtLeast(0.012f)),
                ColorScience.DEEP_VIOLET, 0.62f,
            )
            // Highlights: relight up and warm toward blush white.
            val highlight = ColorScience.blend(
                ColorScience.relight(base, (lum * 1.5f + 0.12f).coerceAtMost(0.92f)),
                ColorScience.BLUSH_WHITE, 0.38f,
            )
            val bloom = ColorScience.blend(highlight, ColorScience.BLUSH_WHITE, 0.55f)
            return ValueRamp(deep, shadow, base, highlight, bloom)
        }
    }
}

/** Practical Sun: volumetric God rays at a 15-degree angle (board spec). */
object LightingArchitecture {
    const val PRACTICAL_SUN_ANGLE_DEG: Double = 15.0
    const val PRACTICAL_SUN_WARMTH: Float = 0.18f // amber pushed through for internal glow

    /** Warm a colour toward skin-tone amber by [amount] (0..1). */
    fun warm(c: RgbaColor, amount: Float): RgbaColor {
        val amber = RgbaColor(1f, 0.72f, 0.42f, 1f)
        return ColorScience.blend(c, amber, amount.coerceIn(0f, 1f) * 0.5f)
    }

    /** Gamma-lift a colour (chemical development feel), [gamma] < 1 lifts mids. */
    fun develop(c: RgbaColor, gamma: Float): RgbaColor {
        val g = gamma.coerceIn(0.2f, 3f)
        return RgbaColor(
            c.r.toDouble().pow(g.toDouble()).toFloat(),
            c.g.toDouble().pow(g.toDouble()).toFloat(),
            c.b.toDouble().pow(g.toDouble()).toFloat(),
            c.a,
        )
    }
}
