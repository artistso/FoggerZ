package com.foggerz.core.model

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Port of the pure settings logic from the web Onion Skin Studio
 * (`web/onion-skin-studio.js` in inkframesv5). Only the pure parts are ported:
 * [OnionSkinStudio.DEFAULTS], [OnionSkinStudio.PRESETS], normalisation /
 * clamping, preset application and matching, and the settings signature.
 * The DOM panel, toggle, environment bridge and install code are UI and are
 * not ported. This complements [OnionSkinSettings] / [OnionSkinPlanner] in
 * OnionSkin.kt (frame counts + opacity falloff) and does not replace them.
 *
 * Colours: the JS stores `#rrggbb` hex strings. The existing Kotlin model
 * represents colours as [RgbaColor] (see OnionSkin.kt), so the settings here
 * hold [RgbaColor]s; [OnionSkinStudio.cleanHex], [OnionSkinStudio.hexToColor]
 * and [OnionSkinStudio.colorToHex] keep the exact JS hex behaviour available
 * for serialisation.
 */
data class OnionSkinStudioSettings(
    val enabled: Boolean = true,
    val depth: Int = 2,
    val pastOpacity: Float = 0.34f,
    val futureOpacity: Float = 0.24f,
    /** How strongly the tint colour replaces the ghost's own colour, 0..1. */
    val tint: Float = 0.5f,
    /** Ghost only the active layer instead of the full frame. */
    val layerOnly: Boolean = false,
    val pastColor: RgbaColor = OnionSkinStudio.PAST_COLOR,
    val futureColor: RgbaColor = OnionSkinStudio.FUTURE_COLOR,
)

/** One named Onion Skin Studio preset. Presets carry no colour / enabled state. */
data class OnionSkinStudioPreset(
    val id: String,
    val label: String,
    val depth: Int,
    val pastOpacity: Float,
    val futureOpacity: Float,
    val tint: Float,
    val layerOnly: Boolean,
)

object OnionSkinStudio {

    const val PAST_COLOR_HEX = "#880057"
    const val FUTURE_COLOR_HEX = "#f7cac9"

    val PAST_COLOR: RgbaColor = RgbaColor.fromArgb(0xFF880057.toInt())
    val FUTURE_COLOR: RgbaColor = RgbaColor.fromArgb(0xFFF7CAC9.toInt())

    /** JS `DEFAULTS`, frozen there; a plain immutable value here. */
    val DEFAULTS = OnionSkinStudioSettings()

    /** JS `PRESETS`, in order, with exact values. */
    val PRESETS: List<OnionSkinStudioPreset> = listOf(
        OnionSkinStudioPreset("clean", "Clean", depth = 1, pastOpacity = 0.24f, futureOpacity = 0.16f, tint = 0.20f, layerOnly = false),
        OnionSkinStudioPreset("inbetween", "Inbetween", depth = 2, pastOpacity = 0.38f, futureOpacity = 0.28f, tint = 0.50f, layerOnly = false),
        OnionSkinStudioPreset("rough", "Rough", depth = 4, pastOpacity = 0.26f, futureOpacity = 0.20f, tint = 0.65f, layerOnly = false),
        OnionSkinStudioPreset("arc", "Arc", depth = 6, pastOpacity = 0.18f, futureOpacity = 0.14f, tint = 0.82f, layerOnly = false),
        OnionSkinStudioPreset("layer", "Layer", depth = 3, pastOpacity = 0.32f, futureOpacity = 0.24f, tint = 0.55f, layerOnly = true),
    )

    private val hexPattern = Regex("^#[0-9a-f]{6}$", RegexOption.IGNORE_CASE)

    /** JS `finite`: the value as a float if it is finite, otherwise [fallback]. */
    private fun finite(value: Float, fallback: Float): Float =
        if (value.isFinite()) value else fallback

    private fun clamp(value: Float, min: Float, max: Float): Float =
        maxOf(min, minOf(max, value))

    /** JS `cleanHex`: lowercase `#rrggbb` if [value] is one, otherwise [fallback]. */
    fun cleanHex(value: String?, fallback: String): String =
        if (value != null && hexPattern.matches(value)) value.lowercase() else fallback

    /** Parses a `#rrggbb` hex string (cleaned against [fallbackHex]) into an [RgbaColor]. */
    fun hexToColor(hex: String?, fallbackHex: String = PAST_COLOR_HEX): RgbaColor {
        val clean = cleanHex(hex, cleanHex(fallbackHex, PAST_COLOR_HEX))
        val n = clean.substring(1).toInt(16)
        return RgbaColor(
            r = ((n shr 16) and 0xFF) / 255f,
            g = ((n shr 8) and 0xFF) / 255f,
            b = (n and 0xFF) / 255f,
        )
    }

    /** Formats an [RgbaColor] as a lowercase `#rrggbb` string, as the JS stores colours. */
    fun colorToHex(color: RgbaColor): String = String.format(
        Locale.US, "#%02x%02x%02x",
        (color.r * 255f + 0.5f).toInt() and 0xFF,
        (color.g * 255f + 0.5f).toInt() and 0xFF,
        (color.b * 255f + 0.5f).toInt() and 0xFF,
    )

    /** JS depth normalisation on its own: round, then clamp to 0..8 (non-finite → [fallback]). */
    fun normalizeDepth(depth: Double, fallback: Double = DEFAULTS.depth.toDouble()): Int {
        val value = if (depth.isFinite()) depth else fallback
        return clamp(value, 0.0, 8.0).roundToInt()
    }

    private fun clamp(value: Double, min: Double, max: Double): Double =
        maxOf(min, minOf(max, value))

    /**
     * JS `normalizeSettings(value, fallback)`. Kotlin adaptation: the JS takes
     * a partial object and fills missing fields from the fallback; a typed
     * [OnionSkinStudioSettings] always has every field, so [fallback] is used
     * only when [value] is null or a numeric field is non-finite. Clamps,
     * exactly as the JS: depth rounded to 0..8, opacities 0.02..0.85,
     * tint 0..1, colours cleaned as hex.
     */
    fun normalizeSettings(
        value: OnionSkinStudioSettings?,
        fallback: OnionSkinStudioSettings = DEFAULTS,
    ): OnionSkinStudioSettings {
        val input = value ?: return normalizeSettings(fallback, DEFAULTS)
        return OnionSkinStudioSettings(
            enabled = input.enabled,
            depth = normalizeDepth(input.depth.toDouble(), fallback.depth.toDouble()),
            pastOpacity = clamp(finite(input.pastOpacity, fallback.pastOpacity), 0.02f, 0.85f),
            futureOpacity = clamp(finite(input.futureOpacity, fallback.futureOpacity), 0.02f, 0.85f),
            tint = clamp(finite(input.tint, fallback.tint), 0f, 1f),
            layerOnly = input.layerOnly,
            pastColor = hexToColor(colorToHex(input.pastColor), colorToHex(fallback.pastColor)),
            futureColor = hexToColor(colorToHex(input.futureColor), colorToHex(fallback.futureColor)),
        )
    }

    /**
     * JS `applyPreset(settings, id)`: the preset's fields over the normalised
     * current settings, forced `enabled = true`. Unknown id → the normalised
     * current settings, unchanged.
     */
    fun applyPreset(settings: OnionSkinStudioSettings?, id: String?): OnionSkinStudioSettings {
        val current = normalizeSettings(settings)
        val preset = PRESETS.find { it.id == (id ?: "") } ?: return current
        return normalizeSettings(
            current.copy(
                depth = preset.depth,
                pastOpacity = preset.pastOpacity,
                futureOpacity = preset.futureOpacity,
                tint = preset.tint,
                layerOnly = preset.layerOnly,
                enabled = true,
            ),
            current,
        )
    }

    /** JS `settingsSignature`: pipe-joined identity string, floats at 3 decimals. */
    fun settingsSignature(settings: OnionSkinStudioSettings?): String {
        val value = normalizeSettings(settings)
        fun f(v: Float): String = String.format(Locale.US, "%.3f", v)
        return listOf(
            if (value.enabled) "1" else "0",
            value.depth.toString(),
            f(value.pastOpacity),
            f(value.futureOpacity),
            f(value.tint),
            if (value.layerOnly) "1" else "0",
            colorToHex(value.pastColor),
            colorToHex(value.futureColor),
        ).joinToString("|")
    }

    /**
     * JS `matchingPreset`: the preset whose application reproduces the
     * (normalised) settings' depth / opacities / tint / layerOnly, or null.
     * Colours and `enabled` are not compared, exactly as in the JS.
     */
    fun matchingPreset(settings: OnionSkinStudioSettings?): OnionSkinStudioPreset? {
        val value = normalizeSettings(settings)
        return PRESETS.find { preset ->
            val candidate = applyPreset(value, preset.id)
            candidate.depth == value.depth &&
                abs(candidate.pastOpacity - value.pastOpacity) < 1e-9f &&
                abs(candidate.futureOpacity - value.futureOpacity) < 1e-9f &&
                abs(candidate.tint - value.tint) < 1e-9f &&
                candidate.layerOnly == value.layerOnly
        }
    }
}
