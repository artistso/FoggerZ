package com.foggerz.core.model

/**
 * Parameters describing a brush. The GL engine consumes these to stamp textured
 * dabs along an input stroke. Pressure/tilt from the stylus modulate size & opacity.
 */
data class Brush(
    val id: String,
    val name: String,
    val kind: BrushKind = BrushKind.ROUND,
    /** Base diameter in canvas pixels. */
    val sizePx: Float = 24f,
    val minSizePx: Float = 2f,
    val opacity: Float = 1f,
    val flow: Float = 1f,
    val hardness: Float = 0.8f,
    /** Dab spacing as a fraction of the diameter (lower = smoother but heavier). */
    val spacing: Float = 0.08f,
    val pressureToSize: Boolean = true,
    val pressureToOpacity: Boolean = false,
    val smoothing: Float = 0.35f,
    /**
     * When true, repeated dabs within a single stroke accumulate (darken) — the
     * airbrush model. When false, the stroke is flattened to uniform coverage in a
     * scratch buffer first (no overlap darkening) and applied once at [opacity].
     */
    val buildUp: Boolean = false,
) {
    /** Effective diameter for a given normalized pressure (0..1). */
    fun diameterForPressure(pressure: Float): Float {
        if (!pressureToSize) return sizePx
        val p = pressure.coerceIn(0f, 1f)
        return minSizePx + (sizePx - minSizePx) * p
    }

    /**
     * Per-dab coverage written into the stroke scratch buffer. This intentionally does
     * NOT include the brush's overall [opacity] — that is applied a single time when the
     * finished stroke is composited onto the cel, which is what prevents overlapping
     * dabs from darkening. Pressure may still modulate per-dab flow when enabled.
     */
    fun flowForPressure(pressure: Float): Float {
        val base = flow
        return if (pressureToOpacity) base * pressure.coerceIn(0f, 1f) else base
    }
}

enum class BrushKind {
    ROUND, PENCIL, INK, AIRBRUSH, ERASER, MARKER,
    // InkFrame brush library (inkframesv5 web `brushes[]`, dab()):
    WATER, FROST, SMUDGE, GLOW, NEON, STAR,
}

object DefaultBrushes {
    val pencil = Brush("pencil", "Pencil", BrushKind.PENCIL, sizePx = 6f, hardness = 0.95f, spacing = 0.05f)
    val ink = Brush("ink", "Ink Pen", BrushKind.INK, sizePx = 14f, hardness = 0.9f, spacing = 0.04f)
    val round = Brush("round", "Round", BrushKind.ROUND, sizePx = 32f, hardness = 0.6f)
    val airbrush = Brush(
        "airbrush", "Airbrush", BrushKind.AIRBRUSH,
        sizePx = 64f, hardness = 0.15f, flow = 0.10f, spacing = 0.04f,
        pressureToOpacity = true, buildUp = true,
    )
    val marker = Brush("marker", "Marker", BrushKind.MARKER, sizePx = 40f, hardness = 0.7f, opacity = 0.85f)
    val eraser = Brush("eraser", "Eraser", BrushKind.ERASER, sizePx = 40f, hardness = 0.8f)

    // InkFrame's library, same ids / sizes / opacity / hardness as the web
    // `brushes[]` table, so the TOOLS fan is the InkFrame fan.
    /** Watercolor: wet-edge rim, pigment build-up on repeat passes. */
    val water = Brush("water", "Water", BrushKind.WATER, sizePx = 48f, hardness = 0.05f, opacity = 0.32f, spacing = 0.10f, buildUp = true)
    /** Frost glass: milky translucent body, icy rim, crystalline scratches. */
    val frost = Brush("frost", "Frost", BrushKind.FROST, sizePx = 54f, hardness = 0.12f, opacity = 0.58f, spacing = 0.14f, buildUp = true)
    /** Smudge: pulls the active layer's pixels along the stroke. */
    val smudge = Brush("smudge", "Smudge", BrushKind.SMUDGE, sizePx = 42f, hardness = 0.18f, opacity = 0.62f, spacing = 0.10f)
    /** Glow: soft additive light. */
    val glow = Brush("glow", "Glow", BrushKind.GLOW, sizePx = 64f, hardness = 0.15f, opacity = 0.5f, spacing = 0.10f, buildUp = true)
    /** Neon: bright thin core inside a wide additive halo. */
    val neon = Brush("neon", "Neon", BrushKind.NEON, sizePx = 8f, hardness = 0.98f, spacing = 0.12f, buildUp = true)
    /** Star: a four-point light-cross flare per dab (stamped, widely spaced). */
    val star = Brush("star", "Star", BrushKind.STAR, sizePx = 22f, hardness = 1f, spacing = 1.4f, pressureToSize = false, buildUp = true)

    /** The InkFrame TOOLS order (pencil, ink, marker, water, frost, smudge, glow, neon, star, eraser). */
    val inkFrame = listOf(pencil, ink, marker, water, frost, smudge, glow, neon, star, eraser)

    val all = listOf(pencil, ink, round, airbrush, marker, water, frost, smudge, glow, neon, star, eraser)
}
