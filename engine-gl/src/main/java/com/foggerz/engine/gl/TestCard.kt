package com.foggerz.engine.gl

import android.content.Context
import com.foggerz.core.common.Vec2
import com.foggerz.core.model.DefaultBrushes
import com.foggerz.core.model.RgbaColor
import kotlin.math.sin

/**
 * TEMPORARY DIAGNOSTIC (2026-11-28) — remove after the grey-stroke hunt.
 *
 * A known-value test card: TL opaque black, TR opaque white, BL opaque red,
 * BR 50%-alpha black, written via the CPU pixel path (the same upload route
 * flood fill uses). Two delivery routes, both driven from
 * [CanvasRenderer.onDrawFrame]:
 *
 * 1. While the document draw list is EMPTY, [presentOverlay] draws the card
 *    over the canvas area directly, bypassing the document entirely — so the
 *    card is visible from launch with no tap needed. If this overlay never
 *    appears, the running APK does not contain this diagnostic at all.
 * 2. Once the draw list has a cel, [paintIfPending] writes the card into
 *    that cel's surface and normal rendering takes over. If the overlay
 *    shows but tapping never switches to route 2, the draw list is staying
 *    empty — the document/state path is at fault. If route 2 renders the
 *    card washed out, the fault is in composite/present.
 */
object TestCard {
    @Volatile
    var pending = true

    private const val CARD_SURFACE_ID = -42L

    private var compositor: Compositor? = null
    private var cardSurface: GlSurface? = null

    private fun writeCard(engine: PaintEngine, cel: GlSurface) {
        val w = engine.canvasWidth
        val h = engine.canvasHeight
        val argb = IntArray(w * h)
        val hw = w / 2
        val hh = h / 2
        for (y in 0 until h) {
            for (x in 0 until w) {
                argb[y * w + x] = when {
                    y < hh && x < hw -> 0xFF000000.toInt()
                    y < hh -> 0xFFFFFFFF.toInt()
                    x < hw -> 0xFFFF0000.toInt()
                    else -> 0x80000000.toInt()
                }
            }
        }
        val buffer = PixelConvert.argbTopDownToRgbaBottomUp(argb, w, h)
        cel.writePixels(0, 0, w, h, buffer)
    }

    /** Route 2: write the card into the first cel of a non-empty draw list. */
    fun paintIfPending(engine: PaintEngine, specs: List<PaintEngine.LayerDrawSpec>) {
        if (!pending || specs.isEmpty()) return
        pending = false
        val surfaceId = specs.first().surfaceId
        writeCard(engine, engine.getOrCreateSurface(surfaceId))
        syntheticStroke(engine, surfaceId)
    }

    /**
     * Fires a synthetic stroke through the REAL stroke chain (StrokeProcessor
     * dabs -> scratch -> cel composite), bypassing only the touch layer: a
     * green sine wave across the canvas middle with the 32px round brush.
     * If the wave is visible over the card, the dab chain works and the dead
     * link is touch/event delivery; if not, the dab chain itself is dead.
     */
    private fun syntheticStroke(engine: PaintEngine, surfaceId: Long) {
        val w = engine.canvasWidth.toFloat()
        val h = engine.canvasHeight.toFloat()
        val brush = DefaultBrushes.round
        val color = RgbaColor(0.1f, 0.85f, 0.3f, 1f)
        val steps = 40
        fun sample(i: Int): InputSample {
            val x = w * (0.08f + 0.84f * i / steps)
            val y = h * (0.5f + 0.22f * sin(i * 0.55f))
            return InputSample(Vec2(x, y), 1f, 1_000L + i * 16L)
        }
        engine.beginStroke(surfaceId, brush, color, sample(0))
        for (i in 1..steps) engine.extendStroke(sample(i))
        engine.endStroke()
    }

    /** Route 1: draw the card over the canvas area, ignoring the document. */
    fun presentOverlay(
        context: Context,
        engine: PaintEngine,
        screenW: Int,
        screenH: Int,
        showChecker: Boolean,
        invCoeffs: FloatArray,
    ) {
        val comp = compositor
            ?: Compositor(context, engine.canvasWidth, engine.canvasHeight).also { compositor = it }
        val surf = cardSurface
            ?: engine.getOrCreateSurface(CARD_SURFACE_ID).also {
                cardSurface = it
                writeCard(engine, it)
            }
        val flat = comp.flatten(listOf(Compositor.LayerDraw(surf, 1f, 0)))
        comp.present(flat, screenW, screenH, showChecker, invCoeffs)
    }
}
