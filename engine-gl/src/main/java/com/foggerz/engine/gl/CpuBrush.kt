package com.foggerz.engine.gl

import com.foggerz.core.model.Brush
import com.foggerz.core.model.BrushKind
import com.foggerz.core.model.RgbaColor
import kotlin.math.floor
import kotlin.math.sqrt

/**
 * CPU brush rasterizer: stamps [Dab]s into a top-down ARGB pixel buffer
 * (canvas coordinates). This is the same pixel domain the flood fill uses —
 * pixels are written with `GlSurface.writePixels` and presented by the
 * compositor, the path exercised by fill/save/load. Round dab, radial
 * falloff driven by the brush hardness, standard source-over blending
 * (alpha-reducing for the eraser).
 */
object CpuBrush {

    fun stamp(
        argb: IntArray,
        width: Int,
        height: Int,
        brush: Brush,
        color: RgbaColor,
        dabs: List<Dab>,
    ) {
        if (dabs.isEmpty()) return
        when (brush.kind) {
            BrushKind.NEON, BrushKind.GLOW, BrushKind.STAR, BrushKind.WATER, BrushKind.FROST, BrushKind.SMUDGE -> {
                for (d in dabs) inkFrameDab(argb, width, height, brush, color, d)
                return
            }
            else -> {}
        }
        val inner = brush.hardness.coerceIn(0f, 0.98f)
        val sr = color.r * 255f
        val sg = color.g * 255f
        val sb = color.b * 255f
        val eraser = brush.kind == BrushKind.ERASER
        for (d in dabs) {
            val radius = d.size * 0.5f
            if (radius < 0.25f) continue
            val coverageBase = d.flow * brush.opacity * color.a
            if (coverageBase <= 0f) continue
            val x0 = floor(d.center.x - radius).toInt().coerceIn(0, width - 1)
            val x1 = floor(d.center.x + radius).toInt().coerceIn(0, width - 1)
            val y0 = floor(d.center.y - radius).toInt().coerceIn(0, height - 1)
            val y1 = floor(d.center.y + radius).toInt().coerceIn(0, height - 1)
            for (y in y0..y1) {
                val dy = (y + 0.5f) - d.center.y
                var idx = y * width + x0
                for (x in x0..x1) {
                    val dx = (x + 0.5f) - d.center.x
                    val dist = sqrt(dx * dx + dy * dy) / radius
                    if (dist <= 1f) {
                        val falloff = 1f - smoothstep(inner, 1f, dist)
                        val cov = falloff * coverageBase
                        if (cov > 0f) {
                            argb[idx] = if (eraser) erase(argb[idx], cov) else over(argb[idx], sr, sg, sb, cov)
                        }
                    }
                    idx++
                }
            }
        }
    }

    // ---- InkFrame brush library (web dab(): water/frost/smudge/glow/neon/star) ----

    /** Previous dab centre of the running smudge stroke (pull direction). */
    private var smudgeLastX = Float.NaN
    private var smudgeLastY = Float.NaN

    /** Call at stroke start so a smudge never pulls from the previous stroke. */
    fun resetStrokeState() {
        smudgeLastX = Float.NaN
        smudgeLastY = Float.NaN
    }

    /** Deterministic 0..1 grain at a pixel (paper tooth / crystals). */
    private fun grain(x: Int, y: Int): Float {
        var h = x * 374761393 + y * 668265263
        h = (h xor (h ushr 13)) * 1274126177
        return ((h xor (h ushr 16)) and 0xFFFF) / 65535f
    }

    private fun inkFrameDab(px: IntArray, w: Int, h: Int, brush: Brush, color: RgbaColor, d: Dab) {
        val diameter = d.size
        val op = brush.opacity * color.a * d.flow.coerceIn(0f, 1f)
        if (op <= 0f || diameter < 0.5f) return
        val cr = color.r * 255f
        val cg = color.g * 255f
        val cb = color.b * 255f
        val cx = d.center.x
        val cy = d.center.y
        fun forDisc(radius: Float, body: (idx: Int, x: Int, y: Int, t: Float) -> Unit) {
            if (radius < 0.3f) return
            val x0 = floor(cx - radius).toInt().coerceIn(0, w - 1)
            val x1 = floor(cx + radius).toInt().coerceIn(0, w - 1)
            val y0 = floor(cy - radius).toInt().coerceIn(0, h - 1)
            val y1 = floor(cy + radius).toInt().coerceIn(0, h - 1)
            for (y in y0..y1) {
                val dy = (y + 0.5f) - cy
                for (x in x0..x1) {
                    val dx = (x + 0.5f) - cx
                    val t = sqrt(dx * dx + dy * dy) / radius
                    if (t <= 1f) body(y * w + x, x, y, t)
                }
            }
        }
        when (brush.kind) {
            BrushKind.NEON -> {
                // Wide additive halo (2.6x), then a hot near-white core.
                val haloR = diameter * 2.6f
                forDisc(haloR) { i, _, _, t ->
                    val a = if (t < 0.35f) 0.65f + (0.28f - 0.65f) * (t / 0.35f) else 0.28f * (1f - (t - 0.35f) / 0.65f)
                    px[i] = lighter(px[i], cr, cg, cb, op * a * 0.5f)
                }
                val coreR = maxOf(0.6f, diameter * 0.35f)
                forDisc(coreR) { i, _, _, t ->
                    val white = (1f - t / 0.55f).coerceIn(0f, 1f)
                    val a = if (t < 0.55f) 0.9f + (0.7f - 0.9f) * (t / 0.55f) else 0.7f * (1f - (t - 0.55f) / 0.45f)
                    px[i] = lighter(px[i], cr + (255f - cr) * white, cg + (255f - cg) * white, cb + (255f - cb) * white, op * a)
                }
            }
            BrushKind.GLOW -> {
                val inner = brush.hardness.coerceIn(0f, 0.98f)
                forDisc(diameter * 0.5f) { i, _, _, t ->
                    px[i] = lighter(px[i], cr, cg, cb, op * (1f - smoothstep(inner, 1f, t)) * 0.6f)
                }
            }
            BrushKind.STAR -> {
                val r = diameter * 0.5f
                fun spoke(ang: Double, len: Float, wid: Float) {
                    val ca = kotlin.math.cos(ang).toFloat()
                    val sa = kotlin.math.sin(ang).toFloat()
                    val ext = len + 1f
                    val x0 = floor(cx - ext).toInt().coerceIn(0, w - 1)
                    val x1 = floor(cx + ext).toInt().coerceIn(0, w - 1)
                    val y0 = floor(cy - ext).toInt().coerceIn(0, h - 1)
                    val y1 = floor(cy + ext).toInt().coerceIn(0, h - 1)
                    val wd = maxOf(0.6f, wid)
                    for (y in y0..y1) for (x in x0..x1) {
                        val dx = x + 0.5f - cx
                        val dy = y + 0.5f - cy
                        val u = dx * ca + dy * sa
                        val v = -dx * sa + dy * ca
                        val e = (u * u) / (len * len) + (v * v) / (wd * wd)
                        if (e > 1f) continue
                        val along = 1f - kotlin.math.abs(u) / len
                        val hot = (1f - kotlin.math.abs(u) / (len * 0.1f)).coerceIn(0f, 1f)
                        val i = y * w + x
                        px[i] = lighter(px[i], cr + (255f - cr) * hot, cg + (255f - cg) * hot, cb + (255f - cb) * hot, op * 0.75f * along)
                    }
                }
                spoke(0.0, r * 2.0f, r * 0.10f)
                spoke(Math.PI / 2, r * 2.0f, r * 0.10f)
                spoke(Math.PI / 4, r * 1.1f, r * 0.06f)
                spoke(3 * Math.PI / 4, r * 1.1f, r * 0.06f)
                forDisc(r * 0.55f) { i, _, _, t ->
                    val white = (1f - t / 0.4f).coerceIn(0f, 1f)
                    val a = if (t < 0.4f) 1f + (0.85f - 1f) * (t / 0.4f) else 0.85f * (1f - (t - 0.4f) / 0.6f)
                    px[i] = lighter(px[i], cr + (255f - cr) * white, cg + (255f - cg) * white, cb + (255f - cb) * white, op * a)
                }
            }
            BrushKind.WATER -> {
                // Soft wash disc with a slightly darker wet-edge rim; build-up deepens it.
                val rimOut = diameter * 0.52f
                val rimMidT = 0.48f / 0.52f
                forDisc(rimOut) { i, x, y, t ->
                    val tooth = grain(x * 3 / 5, y * 3 / 5)
                    val wash = op * (0.55f + 0.25f * tooth)
                    val edge = op * (0.95f + 0.05f * tooth)
                    val a = when {
                        t <= 0.36f / 0.52f -> wash
                        t <= rimMidT -> wash
                        t <= 0.94f -> wash + (edge - wash) * ((t - rimMidT) / (0.94f - rimMidT))
                        else -> edge * (1f - (t - 0.94f) / 0.06f)
                    }
                    px[i] = over(px[i], cr, cg, cb, (a * 0.35f).coerceIn(0f, 1f))
                }
            }
            BrushKind.FROST -> {
                // Milky translucent body (white -> ice -> colour), an icy rim and grainy crystals.
                val r = diameter * 0.5f * 1.08f
                forDisc(r) { i, x, y, t ->
                    val tooth = grain(x, y)
                    val (fr, fg, fb, fa) = when {
                        t < 0.45f -> floatArrayOf(255f, 255f, 255f, 0.62f + (0.36f - 0.62f) * (t / 0.45f))
                        t < 0.78f -> floatArrayOf(231f, 251f, 255f, 0.36f * (0.75f + 0.45f * tooth) + (0.11f - 0.36f) * ((t - 0.45f) / 0.33f))
                        else -> floatArrayOf(cr, cg, cb, 0.11f * (1f - (t - 0.78f) / 0.22f))
                    }.let { arr -> listOf(arr[0], arr[1], arr[2], arr[3]) }
                    var col = over(px[i], fr, fg, fb, (fa * op).coerceIn(0f, 1f))
                    // Icy rim crescent + crystalline specks.
                    if (t in 0.80f..0.90f && (x + y) % 3 != 0) col = over(col, 255f, 255f, 255f, 0.35f * op)
                    if (tooth > 0.985f) col = over(col, 255f, 255f, 255f, 0.6f * op)
                    px[i] = col
                }
            }
            BrushKind.SMUDGE -> {
                val rad = maxOf(2f, diameter * 0.52f)
                val lx = smudgeLastX
                val ly = smudgeLastY
                smudgeLastX = cx
                smudgeLastY = cy
                if (lx.isNaN()) return
                // Pull from behind the stroke direction.
                val pull = maxOf(1f, diameter * (0.16f + brush.opacity * 0.55f))
                val len = kotlin.math.hypot(cx - lx, cy - ly).coerceAtLeast(0.001f)
                val ox = (lx - cx) / len * pull
                val oy = (ly - cy) / len * pull
                val strength = (brush.opacity * d.flow).coerceIn(0f, 1f) * 0.85f
                val x0 = floor(cx - rad).toInt().coerceIn(0, w - 1)
                val x1 = floor(cx + rad).toInt().coerceIn(0, w - 1)
                val y0 = floor(cy - rad).toInt().coerceIn(0, h - 1)
                val y1 = floor(cy + rad).toInt().coerceIn(0, h - 1)
                val bw = x1 - x0 + 1
                val patch = IntArray(bw * (y1 - y0 + 1))
                for (y in y0..y1) for (x in x0..x1) {
                    val sx = (x + ox).toInt().coerceIn(0, w - 1)
                    val sy = (y + oy).toInt().coerceIn(0, h - 1)
                    patch[(y - y0) * bw + (x - x0)] = px[sy * w + sx]
                }
                for (y in y0..y1) for (x in x0..x1) {
                    val dx = x + 0.5f - cx
                    val dy = y + 0.5f - cy
                    val t = sqrt(dx * dx + dy * dy) / rad
                    if (t > 1f) continue
                    val k = strength * (1f - smoothstep(0.3f, 1f, t))
                    val i = y * w + x
                    px[i] = mix(px[i], patch[(y - y0) * bw + (x - x0)], k)
                }
            }
            else -> {}
        }
    }

    /** Canvas 'lighter' (premultiplied add) of straight colour at alpha [a]. */
    private fun lighter(dst: Int, sr: Float, sg: Float, sb: Float, a: Float): Int {
        if (a <= 0f) return dst
        val al = a.coerceAtMost(1f)
        val da = (dst ushr 24) / 255f
        val pr = ((dst shr 16) and 0xFF) * da + sr * al
        val pg = ((dst shr 8) and 0xFF) * da + sg * al
        val pb = (dst and 0xFF) * da + sb * al
        val oa = minOf(1f, da + al)
        if (oa <= 0f) return 0
        val r = (pr / oa).toInt().coerceIn(0, 255)
        val g = (pg / oa).toInt().coerceIn(0, 255)
        val b = (pb / oa).toInt().coerceIn(0, 255)
        return ((oa * 255f).toInt().coerceIn(0, 255) shl 24) or (r shl 16) or (g shl 8) or b
    }

    /** Straight-alpha lerp of two packed pixels by [k] (smudge). */
    private fun mix(a: Int, b: Int, k: Float): Int {
        if (k <= 0f) return a
        fun ch(p: Int, s: Int) = ((p ushr s) and 0xFF).toFloat()
        val aa = ch(a, 24); val ba = ch(b, 24)
        val oa = aa + (ba - aa) * k
        if (oa <= 0.5f) return 0
        // Premultiplied mix so transparent pixels don't drag colour to black.
        fun c(s: Int): Int = (((ch(a, s) * aa) + ((ch(b, s) * ba) - (ch(a, s) * aa)) * k) / oa).toInt().coerceIn(0, 255)
        return (oa.toInt().coerceIn(0, 255) shl 24) or (c(16) shl 16) or (c(8) shl 8) or c(0)
    }

    /** Source-over: source colour at coverage [cov] over the packed destination. */
    private fun over(dst: Int, sr: Float, sg: Float, sb: Float, cov: Float): Int {
        val da = (dst ushr 24) / 255f
        val outA = cov + da * (1f - cov)
        if (outA <= 0f) return 0
        val dr = (dst shr 16) and 0xFF
        val dg = (dst shr 8) and 0xFF
        val db = dst and 0xFF
        val keep = da * (1f - cov)
        val r = ((sr * cov + dr * keep) / outA).toInt().coerceIn(0, 255)
        val g = ((sg * cov + dg * keep) / outA).toInt().coerceIn(0, 255)
        val b = ((sb * cov + db * keep) / outA).toInt().coerceIn(0, 255)
        val a = (outA * 255f).toInt().coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    /** Eraser: destination-out — coverage removes existing alpha. */
    private fun erase(dst: Int, cov: Float): Int {
        val da = (dst ushr 24) / 255f
        val outA = da * (1f - cov)
        if (outA <= 0f) return 0
        val a = (outA * 255f).toInt().coerceIn(0, 255)
        return (a shl 24) or (dst and 0x00FFFFFF)
    }

    private fun smoothstep(e0: Float, e1: Float, x: Float): Float {
        val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}
