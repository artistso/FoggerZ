package com.foggerz.engine.gl

/**
 * TEMPORARY DIAGNOSTIC (2026-11-28) — remove after the grey-stroke hunt.
 *
 * Paints a known-value test card into a cel via the CPU pixel path (the same
 * upload route flood fill uses): TL opaque black, TR opaque white, BL opaque
 * red, BR 50%-alpha black. Triggered once from [CanvasRenderer.onDrawFrame]
 * on the first frame that has any cel.
 *
 * How the card renders splits the fault tree: a correct card exonerates the
 * composite/present path (the brush/fill event path is then at fault); a
 * washed-out card puts the fault in composite/present/driver handling.
 */
object TestCard {
    @Volatile
    var pending = true

    fun paintIfPending(engine: PaintEngine, specs: List<PaintEngine.LayerDrawSpec>) {
        if (!pending || specs.isEmpty()) return
        pending = false
        val w = engine.canvasWidth
        val h = engine.canvasHeight
        val cel = engine.getOrCreateSurface(specs.first().surfaceId)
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
}
