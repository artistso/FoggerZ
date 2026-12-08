package com.foggerz.feature.canvas

// GENERATED from InkFrame web/index.html ICONS (artistso/inkframesv5) by
// foggerz-build-notes/inkframe-parity/tools/gen-glyphs.mjs. Native vector
// paths (24-unit viewBox), never raster copies: thin white line glyphs, a
// "soft" part at 50 % opacity, "fill" parts solid white (GH-015).

/** One stroke/fill part of an InkFrame glyph, in the 24x24 viewBox. */
data class GlyphPart(
    val d: String,
    val fill: Boolean = false,
    val soft: Boolean = false,
    val strokeWidth: Float = 1.7f,
    val dash: Float = 0f,
    /** Explicit stroke colour (ARGB) when the reference sets one (CHROMA). */
    val color: Long = 0L,
    val dy: Float = 0f,
)

object InkGlyphs {
    val all: Map<String, List<GlyphPart>> = mapOf(
        "tools" to listOf(
            GlyphPart("M4 19l7-7", fill = false, soft = false),
            GlyphPart("M9 6.5l5 5", fill = false, soft = false),
            GlyphPart("M14.5 4.5c1.6-.4 3.6.2 4.4 1.6.8 1.5.3 3.4-1 4.4l-3-3z", fill = false, soft = true),
        ),
        "color" to listOf(
            GlyphPart("M12 3a9 9 0 100 18c1.4 0 2-.9 2-1.8 0-1.3-1.1-1.5-1.1-2.6 0-.8.7-1.4 1.6-1.4H16a5 5 0 005-5C21 6 17 3 12 3z", fill = false, soft = false),
            GlyphPart("M6.3 11.5a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0z", fill = true, soft = false),
            GlyphPart("M9.8 7.8a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0z", fill = true, soft = false),
            GlyphPart("M14.3 9.5a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0z", fill = true, soft = false),
        ),
        "actions" to listOf(
            GlyphPart("M12 3v3", fill = false, soft = false),
            GlyphPart("M12 18v3", fill = false, soft = false),
            GlyphPart("M3 12h3", fill = false, soft = false),
            GlyphPart("M18 12h3", fill = false, soft = false),
            GlyphPart("M8.8 12a3.2 3.2 0 1 0 6.4 0a3.2 3.2 0 1 0 -6.4 0z", fill = false, soft = false),
        ),
        "frames" to listOf(
            GlyphPart("M5.5 6h13a2 2 0 0 1 2 2v8a2 2 0 0 1 -2 2h-13a2 2 0 0 1 -2 -2v-8a2 2 0 0 1 2 -2z", fill = false, soft = false),
            GlyphPart("M8 6L8 18", fill = false, soft = false),
            GlyphPart("M16 6L16 18", fill = false, soft = false),
            GlyphPart("M3.5 12L20.5 12", fill = false, soft = true),
        ),
        "themes" to listOf(
            GlyphPart("M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0z", fill = false, soft = false),
            GlyphPart("M12 3.5a8.5 8.5 0 010 17z", fill = true, soft = false),
            GlyphPart("M9.6 12a2.4 2.4 0 1 0 4.8 0a2.4 2.4 0 1 0 -4.8 0z", fill = false, soft = false),
        ),
        "studio" to listOf(
            GlyphPart("M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0z", fill = false, soft = false),
            GlyphPart("M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0z", fill = false, soft = true),
        ),
        "gallery" to listOf(
            GlyphPart("M5.1 5.5h7.8a1.6 1.6 0 0 1 1.6 1.6v5.8a1.6 1.6 0 0 1 -1.6 1.6h-7.8a1.6 1.6 0 0 1 -1.6 -1.6v-5.8a1.6 1.6 0 0 1 1.6 -1.6z", fill = false, soft = false),
            GlyphPart("M9.5 9.5h11v9h-11z", fill = false, soft = true),
        ),
        "help" to listOf(
            GlyphPart("M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0z", fill = false, soft = false),
            GlyphPart("M9.5 9.2a2.8 2.8 0 115 1.8c-1.5 1-2.4 1.7-2.4 3", fill = false, soft = false),
            GlyphPart("M11 17.2a1 1 0 1 0 2 0a1 1 0 1 0 -2 0z", fill = true, soft = false),
        ),
        "pencil" to listOf(
            GlyphPart("M4 20l1-4L16 5l3 3L8 19z", fill = false, soft = false),
            GlyphPart("M14 7l3 3", fill = false, soft = false),
        ),
        "ink" to listOf(
            GlyphPart("M6 18c0-4 4-7 6-13 2 6 6 9 6 13a6 6 0 01-12 0z", fill = false, soft = false),
            GlyphPart("M9.5 17.5a2.5 2.5 0 005 0", fill = false, soft = true),
        ),
        "marker" to listOf(
            GlyphPart("M5 19l2-5 8-8 3 3-8 8z", fill = false, soft = false),
            GlyphPart("M13 6l3 3", fill = false, soft = false),
            GlyphPart("M5 19L9 19", fill = false, soft = true),
        ),
        "glow" to listOf(
            GlyphPart("M8.6 12a3.4 3.4 0 1 0 6.8 0a3.4 3.4 0 1 0 -6.8 0z", fill = true, soft = false),
            GlyphPart("M12 3v3M12 18v3M3 12h3M18 12h3M6 6l2 2M16 16l2 2M18 6l-2 2M8 16l-2 2", fill = false, soft = true),
        ),
        "frost" to listOf(
            GlyphPart("M4.5 12a7.5 7.5 0 1 0 15 0a7.5 7.5 0 1 0 -15 0z", fill = false, soft = true),
            GlyphPart("M12 4v16M5.5 8l13 8M18.5 8l-13 8", fill = false, soft = false),
            GlyphPart("M9 6.5L12 9l3-2.5M9 17.5L12 15l3 2.5", fill = false, soft = true),
        ),
        "smudge" to listOf(
            GlyphPart("M5 15c2.5 3 8.5 3 11 0 2-2.4.8-5.6-2.3-6.1-3-.5-5.7 1.5-5.2 3.6.4 1.7 2.9 2 4.2.8", fill = false, soft = false),
            GlyphPart("M7 18c2.5 1.8 7.5 2 10.5-.3", fill = false, soft = true),
            GlyphPart("M5.8 14a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0z", fill = true, soft = false),
        ),
        "neon" to listOf(
            GlyphPart("M5 12a7 7 0 1 0 14 0a7 7 0 1 0 -14 0z", fill = false, soft = true, strokeWidth = 3.2f),
            GlyphPart("M9.8 12a2.2 2.2 0 1 0 4.4 0a2.2 2.2 0 1 0 -4.4 0z", fill = true, soft = false),
        ),
        "star" to listOf(
            GlyphPart("M12 3v7M12 14v7M3 12h7M14 12h7", fill = false, soft = false),
            GlyphPart("M10.2 12a1.8 1.8 0 1 0 3.6 0a1.8 1.8 0 1 0 -3.6 0z", fill = true, soft = false),
        ),
        "conste" to listOf(
            GlyphPart("M3.4 18a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0 -3.2 0z", fill = true, soft = false),
            GlyphPart("M16.4 16a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0 -3.2 0z", fill = true, soft = false),
            GlyphPart("M10.4 5a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0 -3.2 0z", fill = true, soft = false),
            GlyphPart("M5 18l7-13 6 11z", fill = false, soft = true),
        ),
        "eraser" to listOf(
            GlyphPart("M4 15l7-7 6 6-4 4H7z", fill = false, soft = false),
            GlyphPart("M8 19L19 19", fill = false, soft = false),
        ),
        "undo" to listOf(
            GlyphPart("M9 7L5 11l4 4", fill = false, soft = false),
            GlyphPart("M5 11h8a5 5 0 015 5v1", fill = false, soft = true),
            GlyphPart("M5 11h8a5 5 0 015 5", fill = false, soft = false),
        ),
        "redo" to listOf(
            GlyphPart("M15 7l4 4-4 4", fill = false, soft = false),
            GlyphPart("M19 11h-8a5 5 0 00-5 5", fill = false, soft = false),
        ),
        "clear" to listOf(
            GlyphPart("M7 7l10 10", fill = false, soft = false),
            GlyphPart("M17 7L7 17", fill = false, soft = false),
        ),
        "onion" to listOf(
            GlyphPart("M4 12a6 6 0 1 0 12 0a6 6 0 1 0 -12 0z", fill = false, soft = false),
            GlyphPart("M14 6.5a6 6 0 010 11", fill = false, soft = true),
        ),
        "export" to listOf(
            GlyphPart("M12 4v10", fill = false, soft = false),
            GlyphPart("M8 10l4 4 4-4", fill = false, soft = false),
            GlyphPart("M5 18h14", fill = false, soft = true),
        ),
        "gif" to listOf(
            GlyphPart("M5.1 5.5h13.8a1.6 1.6 0 0 1 1.6 1.6v9.8a1.6 1.6 0 0 1 -1.6 1.6h-13.8a1.6 1.6 0 0 1 -1.6 -1.6v-9.8a1.6 1.6 0 0 1 1.6 -1.6z", fill = false, soft = false),
            GlyphPart("M3.5 8.5h17M3.5 15.5h17", fill = false, soft = true),
            GlyphPart("M6 7v-1M9 7v-1M12 7v-1M15 7v-1M18 7v-1M6 18v-1M9 18v-1M12 18v-1M15 18v-1M18 18v-1", fill = false, soft = true),
            GlyphPart("M9 10.5v3h1.5v-1H10M13 10.5v3M15.5 10.5v3M15.5 12h1.5", fill = false, soft = false, strokeWidth = 1.4f),
        ),
        "video" to listOf(
            GlyphPart("M4.6 7h9.8a1.6 1.6 0 0 1 1.6 1.6v6.8a1.6 1.6 0 0 1 -1.6 1.6h-9.8a1.6 1.6 0 0 1 -1.6 -1.6v-6.8a1.6 1.6 0 0 1 1.6 -1.6z", fill = false, soft = false),
            GlyphPart("M16 10l5-2v8l-5-2z", fill = false, soft = false),
            GlyphPart("M7 11l4 2-4 2z", fill = true, soft = false),
        ),
        "layers" to listOf(
            GlyphPart("M12 4l8 4-8 4-8-4z", fill = false, soft = false),
            GlyphPart("M4 12l8 4 8-4", fill = false, soft = true),
            GlyphPart("M4 16l8 4 8-4", fill = false, soft = true),
        ),
        "layerAdd" to listOf(
            GlyphPart("M4 8l6-3 6 3-6 3z", fill = false, soft = false),
            GlyphPart("M4 14l6 3 6-3", fill = false, soft = true),
            GlyphPart("M18 14v6M15 17h6", fill = false, soft = false, strokeWidth = 1.6f),
        ),
        "paper" to listOf(
            GlyphPart("M6 4h9l3 3v13H6z", fill = false, soft = false),
            GlyphPart("M15 4v3h3", fill = false, soft = true),
            GlyphPart("M9.6 13a2.4 2.4 0 1 0 4.8 0a2.4 2.4 0 1 0 -4.8 0z", fill = true, soft = false),
        ),
        "fx" to listOf(
            GlyphPart("M12 4l1.7 4 4.3.6-3.2 3 .8 4.4L12 14l-3.6 2 .8-4.4-3.2-3 4.3-.6z", fill = true, soft = false),
        ),
        "bloom" to listOf(
            GlyphPart("M8 12a4 4 0 1 0 8 0a4 4 0 1 0 -8 0z", fill = true, soft = false),
            GlyphPart("M4 12a8 8 0 1 0 16 0a8 8 0 1 0 -16 0z", fill = false, soft = true, strokeWidth = 1.4f),
            GlyphPart("M1 12a11 11 0 1 0 22 0a11 11 0 1 0 -22 0z", fill = false, soft = true, strokeWidth = 0.8f),
        ),
        "sparkle" to listOf(
            GlyphPart("M6 6l1 3 3 1-3 1-1 3-1-3-3-1 3-1z", fill = true, soft = false),
            GlyphPart("M17 12l1 2 2 1-2 1-1 2-1-2-2-1 2-1z", fill = true, soft = false),
            GlyphPart("M12 18l.7 1.4 1.4.6-1.4.6-.7 1.4-.7-1.4-1.4-.6 1.4-.6z", fill = true, soft = false),
        ),
        "chroma" to listOf(
            GlyphPart("M5 12a5 5 0 1 0 10 0a5 5 0 1 0 -10 0z", fill = false, soft = false, color = 0xFFFF6666),
            GlyphPart("M7 12a5 5 0 1 0 10 0a5 5 0 1 0 -10 0z", fill = false, soft = false, color = 0xFF66FF66),
            GlyphPart("M9 12a5 5 0 1 0 10 0a5 5 0 1 0 -10 0z", fill = false, soft = false, color = 0xFF6666FF),
        ),
        "sym" to listOf(
            GlyphPart("M10.4 12a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0 -3.2 0z", fill = true, soft = false),
            GlyphPart("M12 3v6M12 21v-6M3 12h6M21 12h-6M6 6l3 3M18 18l-3-3M18 6l-3 3M6 18l3-3", fill = false, soft = true),
        ),
        "select" to listOf(
            GlyphPart("M5.6 5h12.8a1.6 1.6 0 0 1 1.6 1.6v10.8a1.6 1.6 0 0 1 -1.6 1.6h-12.8a1.6 1.6 0 0 1 -1.6 -1.6v-10.8a1.6 1.6 0 0 1 1.6 -1.6z", fill = false, soft = false, dash = 3f),
            GlyphPart("M2.8 5a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0z", fill = true, soft = false),
            GlyphPart("M18.8 5a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0z", fill = true, soft = false),
            GlyphPart("M2.8 19a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0z", fill = true, soft = false),
            GlyphPart("M18.8 19a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0z", fill = true, soft = false),
        ),
        "lasso" to listOf(
            GlyphPart("M6 12c0-4 3-6 6-6s6 2 6 6-3 6-6 6-6-2-6-6z", fill = false, soft = false),
            GlyphPart("M12 18c-1 2-3 3-4 3", fill = false, soft = true),
            GlyphPart("M6.6 21a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0z", fill = true, soft = false),
        ),
        "fill" to listOf(
            GlyphPart("M4 13l7-7 7 7-7 7z", fill = false, soft = false),
            GlyphPart("M18 15c1 1.5 2 3 2 4a2 2 0 11-4 0c0-1 1-2.5 2-4z", fill = true, soft = false),
            GlyphPart("M4 13h14", fill = false, soft = true),
        ),
        "dropper" to listOf(
            GlyphPart("M5 19l3-3 6-6 3 3-6 6-3 3z", fill = false, soft = false),
            GlyphPart("M15 4l3 3-2 2-3-3z", fill = true, soft = false),
            GlyphPart("M4 20a1 1 0 1 0 2 0a1 1 0 1 0 -2 0z", fill = true, soft = false),
        ),
        "compare" to listOf(
            GlyphPart("M5.6 5h12.8a1.6 1.6 0 0 1 1.6 1.6v10.8a1.6 1.6 0 0 1 -1.6 1.6h-12.8a1.6 1.6 0 0 1 -1.6 -1.6v-10.8a1.6 1.6 0 0 1 1.6 -1.6z", fill = false, soft = false),
            GlyphPart("M12 3v18", fill = false, soft = true),
            GlyphPart("M7 12h2M15 12h2", fill = false, soft = false, strokeWidth = 1.4f),
        ),
        "imp" to listOf(
            GlyphPart("M5.3 6.5h13.4a1.8 1.8 0 0 1 1.8 1.8v8.4a1.8 1.8 0 0 1 -1.8 1.8h-13.4a1.8 1.8 0 0 1 -1.8 -1.8v-8.4a1.8 1.8 0 0 1 1.8 -1.8z", fill = false, soft = false),
            GlyphPart("M5.5 15.5l4-4 3 3 2-2 4 4", fill = false, soft = true),
            GlyphPart("M14 10a1.5 1.5 0 1 0 3 0a1.5 1.5 0 1 0 -3 0z", fill = true, soft = false),
            GlyphPart("M12 4v-3M9 -2l3 3 3-3", fill = false, soft = false, strokeWidth = 1.6f, dy = 6f),
        ),
        "layerDup" to listOf(
            GlyphPart("M4 7l6-3 6 3-6 3z", fill = false, soft = false),
            GlyphPart("M8 14l6-3 6 3-6 3z", fill = false, soft = true),
        ),
        "layerDel" to listOf(
            GlyphPart("M4 8l6-3 6 3-6 3z", fill = false, soft = false),
            GlyphPart("M4 14l6 3 6-3", fill = false, soft = true),
            GlyphPart("M14 16l6 6M20 16l-6 6", fill = false, soft = false, strokeWidth = 1.6f),
        ),
        "layerUp" to listOf(
            GlyphPart("M4 12l6-3 6 3-6 3z", fill = false, soft = true),
            GlyphPart("M12 18V6M8 10l4-4 4 4", fill = false, soft = false),
        ),
        "layerDn" to listOf(
            GlyphPart("M4 12l6-3 6 3-6 3z", fill = false, soft = true),
            GlyphPart("M12 6v12M8 14l4 4 4-4", fill = false, soft = false),
        ),
        "eyeOn" to listOf(
            GlyphPart("M2.5 12S6 5 12 5s9.5 7 9.5 7-3.5 7-9.5 7S2.5 12 2.5 12z", fill = false, soft = false),
            GlyphPart("M9.4 12a2.6 2.6 0 1 0 5.2 0a2.6 2.6 0 1 0 -5.2 0z", fill = true, soft = false),
        ),
        "eyeOff" to listOf(
            GlyphPart("M2.5 12S6 5 12 5s9.5 7 9.5 7-3.5 7-9.5 7S2.5 12 2.5 12z", fill = false, soft = false),
            GlyphPart("M4 4l16 16", fill = false, soft = false, strokeWidth = 1.8f),
        ),
        "blend" to listOf(
            GlyphPart("M4 10a5 5 0 1 0 10 0a5 5 0 1 0 -10 0z", fill = false, soft = false),
            GlyphPart("M10 14a5 5 0 1 0 10 0a5 5 0 1 0 -10 0z", fill = false, soft = true),
        ),
        "stylus" to listOf(
            GlyphPart("M5 19l1.5-4.5L16 5l3 3-9.5 9.5z", fill = false, soft = false),
            GlyphPart("M14 7l3 3", fill = false, soft = false),
            GlyphPart("M5 19l3.5-1", fill = false, soft = true),
        ),
        "palm" to listOf(
            GlyphPart("M8 13V6.5a1.3 1.3 0 012.6 0V11m0-.5V5.2a1.3 1.3 0 012.6 0V11m0-.3V6.4a1.3 1.3 0 012.6 0V13c0 4-2 6-5 6s-4.4-1.6-5.6-3.6L6 13.2a1.3 1.3 0 012.2-1.3z", fill = false, soft = false),
        ),
        "line" to listOf(
            GlyphPart("M4 16C8 16 9 7 13 7s4 6 7 6", fill = false, soft = false),
            GlyphPart("M2.6 16a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0z", fill = true, soft = false),
            GlyphPart("M18.6 13a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0z", fill = true, soft = false),
        ),
        "stream" to listOf(
            GlyphPart("M4 9c3 0 4 2 8 2s5-2 8-2", fill = false, soft = false),
            GlyphPart("M4 15c3 0 4 2 8 2s5-2 8-2", fill = false, soft = true),
        ),
        "qshape" to listOf(
            GlyphPart("M4.5 9a4.5 4.5 0 1 0 9 0a4.5 4.5 0 1 0 -9 0z", fill = false, soft = false),
            GlyphPart("M13 15l5 5M14 20h6v-6", fill = false, soft = true),
        ),
        "full" to listOf(
            GlyphPart("M4 9V4h5", fill = false, soft = false),
            GlyphPart("M20 9V4h-5", fill = false, soft = false),
            GlyphPart("M4 15v5h5", fill = false, soft = false),
            GlyphPart("M20 15v5h-5", fill = false, soft = false),
        ),
        "expand" to listOf(
            GlyphPart("M9 5H5v4", fill = false, soft = false),
            GlyphPart("M15 5h4v4", fill = false, soft = false),
            GlyphPart("M9 19H5v-4", fill = false, soft = false),
            GlyphPart("M15 19h4v-4", fill = false, soft = false),
            GlyphPart("M10 12a2 2 0 1 0 4 0a2 2 0 1 0 -4 0z", fill = false, soft = true),
        ),
        "play" to listOf(
            GlyphPart("M8 5l11 7-11 7z", fill = true, soft = false),
        ),
        "pause" to listOf(
            GlyphPart("M8 5h1.4a1 1 0 0 1 1 1v12a1 1 0 0 1 -1 1h-1.4a1 1 0 0 1 -1 -1v-12a1 1 0 0 1 1 -1z", fill = true, soft = false),
            GlyphPart("M14.6 5h1.4a1 1 0 0 1 1 1v12a1 1 0 0 1 -1 1h-1.4a1 1 0 0 1 -1 -1v-12a1 1 0 0 1 1 -1z", fill = true, soft = false),
        ),
        "add" to listOf(
            GlyphPart("M12 5v14", fill = false, soft = false),
            GlyphPart("M5 12h14", fill = false, soft = false),
        ),
        "dup" to listOf(
            GlyphPart("M6.5 4.5h6a2 2 0 0 1 2 2v6a2 2 0 0 1 -2 2h-6a2 2 0 0 1 -2 -2v-6a2 2 0 0 1 2 -2z", fill = false, soft = false),
            GlyphPart("M11.5 9.5h6a2 2 0 0 1 2 2v6a2 2 0 0 1 -2 2h-6a2 2 0 0 1 -2 -2v-6a2 2 0 0 1 2 -2z", fill = false, soft = true),
        ),
        "del" to listOf(
            GlyphPart("M6 8h12", fill = false, soft = false),
            GlyphPart("M9 8V6h6v2", fill = false, soft = false),
            GlyphPart("M7 8l1 11h8l1-11", fill = false, soft = false),
        ),
        "dissolve" to listOf(
            GlyphPart("M3 12a6 6 0 1 0 12 0a6 6 0 1 0 -12 0z", fill = false, soft = false),
            GlyphPart("M9 12a6 6 0 1 0 12 0a6 6 0 1 0 -12 0z", fill = false, soft = true),
        ),
        "loop" to listOf(
            GlyphPart("M7 8h7a4 4 0 010 8H6", fill = false, soft = false),
            GlyphPart("M9 5L6 8l3 3", fill = false, soft = false),
        ),
        "mblur" to listOf(
            GlyphPart("M11 12a4 4 0 1 0 8 0a4 4 0 1 0 -8 0z", fill = false, soft = false),
            GlyphPart("M3 12h4M5 9h3M5 15h3", fill = false, soft = true),
        ),
        "hold" to listOf(
            GlyphPart("M9 6v12M15 6v12", fill = false, soft = false),
            GlyphPart("M5 12h2M17 12h2", fill = false, soft = true),
        ),
        "list" to listOf(
            GlyphPart("M4.4 12a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0 -3.2 0z", fill = true, soft = false),
            GlyphPart("M10.4 12a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0 -3.2 0z", fill = true, soft = false),
            GlyphPart("M16.4 12a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0 -3.2 0z", fill = true, soft = false),
        ),
        "custom" to listOf(
            GlyphPart("M4 12a8 8 0 1 0 16 0a8 8 0 1 0 -16 0z", fill = false, soft = false),
            GlyphPart("M12 8v8M8 12h8", fill = false, soft = false),
        ),
    )
}
