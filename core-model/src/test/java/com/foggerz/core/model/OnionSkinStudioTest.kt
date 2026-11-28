package com.foggerz.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnionSkinStudioTest {

    @Test
    fun defaults_matchJsDefaults() {
        val d = OnionSkinStudio.DEFAULTS
        assertTrue(d.enabled)
        assertEquals(2, d.depth)
        assertEquals(0.34f, d.pastOpacity, EPS)
        assertEquals(0.24f, d.futureOpacity, EPS)
        assertEquals(0.5f, d.tint, EPS)
        assertFalse(d.layerOnly)
        // JS pastColor '#880057', futureColor '#f7cac9'.
        assertEquals("#880057", OnionSkinStudio.colorToHex(d.pastColor))
        assertEquals("#f7cac9", OnionSkinStudio.colorToHex(d.futureColor))
        assertEquals(0xFF880057.toInt(), d.pastColor.toArgb())
        assertEquals(0xFFF7CAC9.toInt(), d.futureColor.toArgb())
    }

    @Test
    fun presets_matchJsValuesInOrder() {
        val presets = OnionSkinStudio.PRESETS
        assertEquals(listOf("clean", "inbetween", "rough", "arc", "layer"), presets.map { it.id })
        assertEquals(listOf("Clean", "Inbetween", "Rough", "Arc", "Layer"), presets.map { it.label })

        fun check(id: String, depth: Int, past: Float, future: Float, tint: Float, layerOnly: Boolean) {
            val p = presets.first { it.id == id }
            assertEquals(depth, p.depth)
            assertEquals(past, p.pastOpacity, EPS)
            assertEquals(future, p.futureOpacity, EPS)
            assertEquals(tint, p.tint, EPS)
            assertEquals(layerOnly, p.layerOnly)
        }
        check("clean", 1, 0.24f, 0.16f, 0.20f, false)
        check("inbetween", 2, 0.38f, 0.28f, 0.50f, false)
        check("rough", 4, 0.26f, 0.20f, 0.65f, false)
        check("arc", 6, 0.18f, 0.14f, 0.82f, false)
        check("layer", 3, 0.32f, 0.24f, 0.55f, true)
    }

    @Test
    fun normalize_clampsDepthTo0to8() {
        assertEquals(8, OnionSkinStudio.normalizeSettings(OnionSkinStudio.DEFAULTS.copy(depth = 99)).depth)
        assertEquals(0, OnionSkinStudio.normalizeSettings(OnionSkinStudio.DEFAULTS.copy(depth = -3)).depth)
        assertEquals(2, OnionSkinStudio.normalizeSettings(OnionSkinStudio.DEFAULTS).depth)
    }

    @Test
    fun normalizeDepth_roundsLikeJs() {
        // JS: Math.round(clamp(depth, 0, 8)).
        assertEquals(3, OnionSkinStudio.normalizeDepth(2.6))
        assertEquals(2, OnionSkinStudio.normalizeDepth(2.4))
        assertEquals(8, OnionSkinStudio.normalizeDepth(100.0))
        assertEquals(0, OnionSkinStudio.normalizeDepth(-5.0))
        // Non-finite falls back (JS finite()).
        assertEquals(2, OnionSkinStudio.normalizeDepth(Double.NaN))
        assertEquals(5, OnionSkinStudio.normalizeDepth(Double.POSITIVE_INFINITY, fallback = 5.0))
    }

    @Test
    fun normalize_clampsOpacitiesAndTint() {
        val n = OnionSkinStudio.normalizeSettings(
            OnionSkinStudio.DEFAULTS.copy(pastOpacity = 2f, futureOpacity = 0f, tint = -1f),
        )
        assertEquals(0.85f, n.pastOpacity, EPS)
        assertEquals(0.02f, n.futureOpacity, EPS)
        assertEquals(0f, n.tint, EPS)

        val high = OnionSkinStudio.normalizeSettings(OnionSkinStudio.DEFAULTS.copy(tint = 7f))
        assertEquals(1f, high.tint, EPS)
    }

    @Test
    fun normalize_nonFiniteFallsBack() {
        val fallback = OnionSkinStudio.DEFAULTS.copy(pastOpacity = 0.4f, tint = 0.3f)
        val n = OnionSkinStudio.normalizeSettings(
            OnionSkinStudio.DEFAULTS.copy(pastOpacity = Float.NaN, tint = Float.POSITIVE_INFINITY),
            fallback,
        )
        assertEquals(0.4f, n.pastOpacity, EPS)
        assertEquals(0.3f, n.tint, EPS)
    }

    @Test
    fun normalize_nullReturnsNormalisedFallback() {
        assertEquals(OnionSkinStudio.DEFAULTS, OnionSkinStudio.normalizeSettings(null))
    }

    @Test
    fun cleanHex_acceptsOnlyRrggbb() {
        assertEquals("#f7cac9", OnionSkinStudio.cleanHex("#F7CAC9", "#000000"))
        assertEquals("#880057", OnionSkinStudio.cleanHex("#880057", "#000000"))
        assertEquals("#000000", OnionSkinStudio.cleanHex("880057", "#000000"))
        assertEquals("#000000", OnionSkinStudio.cleanHex("#88005", "#000000"))
        assertEquals("#000000", OnionSkinStudio.cleanHex(null, "#000000"))
        assertEquals("#000000", OnionSkinStudio.cleanHex("", "#000000"))
    }

    @Test
    fun hexToColorAndBack_roundTrips() {
        val c = OnionSkinStudio.hexToColor("#880057")
        assertEquals(0x88 / 255f, c.r, EPS)
        assertEquals(0f, c.g, EPS)
        assertEquals(0x57 / 255f, c.b, EPS)
        assertEquals("#880057", OnionSkinStudio.colorToHex(c))
    }

    @Test
    fun applyPreset_appliesValuesAndForcesEnabled() {
        val off = OnionSkinStudio.DEFAULTS.copy(enabled = false)
        val applied = OnionSkinStudio.applyPreset(off, "arc")
        assertTrue(applied.enabled)
        assertEquals(6, applied.depth)
        assertEquals(0.18f, applied.pastOpacity, EPS)
        assertEquals(0.14f, applied.futureOpacity, EPS)
        assertEquals(0.82f, applied.tint, EPS)
        assertFalse(applied.layerOnly)
        // Colours are not part of a preset and survive.
        assertEquals(off.pastColor, applied.pastColor)
    }

    @Test
    fun applyPreset_unknownIdReturnsNormalisedCurrent() {
        val current = OnionSkinStudio.DEFAULTS.copy(depth = 99)
        val applied = OnionSkinStudio.applyPreset(current, "nope")
        assertEquals(8, applied.depth)
        assertEquals(OnionSkinStudio.normalizeSettings(current), applied)
    }

    @Test
    fun matchingPreset_findsPresetByValues() {
        val arc = OnionSkinStudio.applyPreset(OnionSkinStudio.DEFAULTS, "arc")
        assertEquals("arc", OnionSkinStudio.matchingPreset(arc)?.id)
        val layer = OnionSkinStudio.applyPreset(OnionSkinStudio.DEFAULTS, "layer")
        assertEquals("layer", OnionSkinStudio.matchingPreset(layer)?.id)
        // Defaults (depth 2 but opacities 0.34/0.24) match no preset.
        assertNull(OnionSkinStudio.matchingPreset(OnionSkinStudio.DEFAULTS))
    }

    @Test
    fun settingsSignature_matchesJsFormat() {
        // JS: [enabled, depth, past.toFixed(3), future.toFixed(3), tint.toFixed(3),
        //      layerOnly, pastColor, futureColor].join('|')
        assertEquals(
            "1|2|0.340|0.240|0.500|0|#880057|#f7cac9",
            OnionSkinStudio.settingsSignature(OnionSkinStudio.DEFAULTS),
        )
    }

    private companion object {
        const val EPS = 1e-4f
    }
}
