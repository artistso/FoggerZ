package com.foggerz.feature.canvas

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * Pure pixel operations on top-down straight-alpha ARGB arrays — the
 * InkFrame FX orb (Bloom / Sparkle / Chroma), the SELECT orb (marquee and
 * lasso masks, delete, move / copy), Layers > Import (fit an image into the
 * canvas) and Layers > Flat. Ported from inkframesv5 web/index.html
 * (fxBloom / fxSparkle / fxChroma / sel*). No Android types, so every op is
 * unit-tested on the JVM; CpuPaintEngine wraps them with undo snapshots.
 */
object PixelFx {

    private fun a(p: Int) = (p ushr 24) and 0xFF
    private fun r(p: Int) = (p shr 16) and 0xFF
    private fun g(p: Int) = (p shr 8) and 0xFF
    private fun b(p: Int) = p and 0xFF
    private fun argb(a: Int, r: Int, g: Int, b: Int) =
        (a.coerceIn(0, 255) shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)

    /** Canvas 'lighter': premultiplied add of (sr,sg,sb 0..255 straight) at alpha [sa] 0..1. */
    fun addLighter(dst: Int, sr: Float, sg: Float, sb: Float, sa: Float): Int {
        if (sa <= 0f) return dst
        val da = a(dst) / 255f
        val pr = r(dst) * da + sr * sa
        val pg = g(dst) * da + sg * sa
        val pb = b(dst) * da + sb * sa
        val oa = min(1f, da + sa)
        if (oa <= 0f) return 0
        return argb((oa * 255f).roundToInt(), (pr / oa).roundToInt(), (pg / oa).roundToInt(), (pb / oa).roundToInt())
    }

    private fun lum(p: Int) = (r(p) * 0.30f + g(p) * 0.59f + b(p) * 0.11f) / 255f

    /**
     * BLOOM: bright pixels (luminance >= [threshold]) are extracted, blurred
     * by [passes] half-resolution box passes, and added back ('lighter') at
     * [intensity]. Returns true when anything glowed.
     */
    fun bloom(px: IntArray, w: Int, h: Int, threshold: Float = 0.55f, intensity: Float = 1.4f, passes: Int = 3): Boolean {
        val bright = FloatArray(w * h * 4)
        var any = false
        for (i in px.indices) {
            val p = px[i]
            val al = a(p)
            if (al == 0) continue
            val l = lum(p)
            if (l < threshold) continue
            val boost = min(255f, al * ((l - threshold) / (1f - threshold) + 1f)) / 255f
            bright[i * 4] = r(p) / 255f * boost
            bright[i * 4 + 1] = g(p) / 255f * boost
            bright[i * 4 + 2] = b(p) / 255f * boost
            bright[i * 4 + 3] = boost
            any = true
        }
        if (!any) return false
        // Downsample with a box filter, then blur at that size.
        var cw = w
        var ch = h
        var cur = bright
        repeat(passes.coerceIn(1, 6)) {
            val nw = max(2, cw shr 1)
            val nh = max(2, ch shr 1)
            val next = FloatArray(nw * nh * 4)
            for (y in 0 until nh) for (x in 0 until nw) {
                var sr = 0f; var sg = 0f; var sb = 0f; var sa = 0f; var n = 0
                val x0 = (x * cw / nw - 1).coerceAtLeast(0)
                val x1 = ((x + 1) * cw / nw + 1).coerceAtMost(cw)
                val y0 = (y * ch / nh - 1).coerceAtLeast(0)
                val y1 = ((y + 1) * ch / nh + 1).coerceAtMost(ch)
                for (yy in y0 until y1) for (xx in x0 until x1) {
                    val o = (yy * cw + xx) * 4
                    sr += cur[o]; sg += cur[o + 1]; sb += cur[o + 2]; sa += cur[o + 3]; n++
                }
                val o = (y * nw + x) * 4
                if (n > 0) { next[o] = sr / n; next[o + 1] = sg / n; next[o + 2] = sb / n; next[o + 3] = sa / n }
            }
            cur = next; cw = nw; ch = nh
        }
        // Upsample (bilinear) and add.
        for (y in 0 until h) {
            val fy = ((y + 0.5f) * ch / h - 0.5f).coerceIn(0f, (ch - 1).toFloat())
            val y0 = fy.toInt(); val y1 = min(ch - 1, y0 + 1); val ty = fy - y0
            for (x in 0 until w) {
                val fx = ((x + 0.5f) * cw / w - 0.5f).coerceIn(0f, (cw - 1).toFloat())
                val x0 = fx.toInt(); val x1 = min(cw - 1, x0 + 1); val tx = fx - x0
                fun s(c: Int): Float {
                    val v00 = cur[(y0 * cw + x0) * 4 + c]; val v10 = cur[(y0 * cw + x1) * 4 + c]
                    val v01 = cur[(y1 * cw + x0) * 4 + c]; val v11 = cur[(y1 * cw + x1) * 4 + c]
                    return (v00 * (1 - tx) + v10 * tx) * (1 - ty) + (v01 * (1 - tx) + v11 * tx) * ty
                }
                val sa = s(3) * intensity
                if (sa <= 0.002f) continue
                val al = s(3).coerceAtLeast(1e-4f)
                val i = y * w + x
                px[i] = addLighter(px[i], s(0) / al * 255f, s(1) / al * 255f, s(2) / al * 255f, min(1f, sa))
            }
        }
        return true
    }

    /**
     * SPARKLE: up to [count] of the brightest opaque pixels (scan stride 3)
     * get a white four-spoke light-cross flare. Deterministic for [seed].
     * Returns the number of sparkles placed.
     */
    fun sparkle(px: IntArray, w: Int, h: Int, threshold: Float = 0.75f, count: Int = 24, seed: Int = 7): Int {
        data class Pt(val x: Int, val y: Int, val l: Float)
        val bright = ArrayList<Pt>()
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val p = px[y * w + x]
                if (a(p) >= 40) {
                    val l = lum(p)
                    if (l >= threshold) bright += Pt(x, y, l)
                }
                x += 3
            }
            y += 3
        }
        if (bright.isEmpty()) return 0
        bright.sortByDescending { it.l }
        val step = max(1, bright.size / count)
        val rnd = Random(seed)
        var placed = 0
        var i = 0
        while (i < bright.size && placed < count) {
            val s = bright[i]
            val rad = 6f + rnd.nextFloat() * 14f * s.l
            spoke(px, w, h, s.x, s.y, 0.0, rad * 1.6f, rad * 0.10f, 0.75f * s.l)
            spoke(px, w, h, s.x, s.y, PI / 2, rad * 1.6f, rad * 0.10f, 0.75f * s.l)
            spoke(px, w, h, s.x, s.y, PI / 4, rad * 0.9f, rad * 0.06f, 0.75f * s.l)
            spoke(px, w, h, s.x, s.y, 3 * PI / 4, rad * 0.9f, rad * 0.06f, 0.75f * s.l)
            glowDot(px, w, h, s.x.toFloat(), s.y.toFloat(), rad * 0.5f, min(1f, s.l * 1.2f), 255f, 255f, 255f)
            placed++
            i += step
        }
        return placed
    }

    /** A soft additive ellipse spoke (gradient peak at the centre). */
    fun spoke(px: IntArray, w: Int, h: Int, cx: Int, cy: Int, ang: Double, len: Float, wid: Float, peak: Float,
              cr: Float = 255f, cg: Float = 255f, cb: Float = 255f) {
        if (len <= 0.5f || wid <= 0f) return
        val ca = cos(ang).toFloat(); val sa = sin(ang).toFloat()
        val ext = (len + 1).toInt()
        val wd = max(0.6f, wid)
        for (yy in (cy - ext).coerceAtLeast(0)..(cy + ext).coerceAtMost(h - 1)) {
            for (xx in (cx - ext).coerceAtLeast(0)..(cx + ext).coerceAtMost(w - 1)) {
                val dx = xx + 0.5f - cx; val dy = yy + 0.5f - cy
                val u = dx * ca + dy * sa
                val v = -dx * sa + dy * ca
                val e = (u * u) / (len * len) + (v * v) / (wd * wd)
                if (e > 1f) continue
                val along = 1f - abs(u) / len
                val i = yy * w + xx
                px[i] = addLighter(px[i], cr, cg, cb, peak * along * (1f - e * 0.5f))
            }
        }
    }

    /** A soft additive radial dot. */
    fun glowDot(px: IntArray, w: Int, h: Int, cx: Float, cy: Float, rad: Float, peak: Float, cr: Float, cg: Float, cb: Float) {
        if (rad <= 0.3f) return
        val x0 = (cx - rad).toInt().coerceAtLeast(0); val x1 = (cx + rad).toInt().coerceAtMost(w - 1)
        val y0 = (cy - rad).toInt().coerceAtLeast(0); val y1 = (cy + rad).toInt().coerceAtMost(h - 1)
        for (yy in y0..y1) for (xx in x0..x1) {
            val d = kotlin.math.hypot(xx + 0.5f - cx, yy + 0.5f - cy) / rad
            if (d > 1f) continue
            val i = yy * w + xx
            px[i] = addLighter(px[i], cr, cg, cb, peak * (1f - d))
        }
    }

    /**
     * CHROMA: splits R/G/B — red shifted [offset] px left, blue right, green
     * in place — recombined additively (cinema fringe). Returns true when
     * the cel had any pixels.
     */
    fun chroma(px: IntArray, w: Int, h: Int, offset: Int = 3): Boolean {
        val src = px.copyOf()
        if (src.none { a(it) > 0 }) return false
        java.util.Arrays.fill(px, 0)
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            fun chan(sx: Int): Int = if (sx in 0 until w) src[y * w + sx] else 0
            val pr = chan(x + offset)   // red drawn at -offset
            val pg = src[i]
            val pb = chan(x - offset)   // blue drawn at +offset
            var out = 0
            if (a(pr) > 0) out = addLighter(out, r(pr).toFloat(), 0f, 0f, a(pr) / 255f)
            if (a(pg) > 0) out = addLighter(out, 0f, g(pg).toFloat(), 0f, a(pg) / 255f)
            if (a(pb) > 0) out = addLighter(out, 0f, 0f, b(pb).toFloat(), a(pb) / 255f)
            px[i] = out
        }
        return true
    }

    // ---- Selection (SELECT orb) -------------------------------------------

    /** Mask of the axis-aligned rect spanned by two corners (inclusive, clamped). */
    fun rectMask(w: Int, h: Int, x0: Float, y0: Float, x1: Float, y1: Float): BooleanArray {
        val m = BooleanArray(w * h)
        val l = min(x0, x1).toInt().coerceIn(0, w); val rr = max(x0, x1).toInt().coerceIn(0, w)
        val t = min(y0, y1).toInt().coerceIn(0, h); val bb = max(y0, y1).toInt().coerceIn(0, h)
        for (y in t until bb) for (x in l until rr) m[y * w + x] = true
        return m
    }

    /** Even-odd scanline fill of a closed polygon ([xs],[ys] in canvas px). */
    fun polygonMask(w: Int, h: Int, xs: FloatArray, ys: FloatArray): BooleanArray {
        val m = BooleanArray(w * h)
        val n = min(xs.size, ys.size)
        if (n < 3) return m
        val hits = FloatArray(n)
        for (y in 0 until h) {
            val sy = y + 0.5f
            var k = 0
            var j = n - 1
            for (i in 0 until n) {
                val yi = ys[i]; val yj = ys[j]
                if ((yi <= sy && yj > sy) || (yj <= sy && yi > sy)) {
                    hits[k++] = xs[i] + (sy - yi) / (yj - yi) * (xs[j] - xs[i])
                }
                j = i
            }
            java.util.Arrays.sort(hits, 0, k)
            var q = 0
            while (q + 1 < k) {
                val xa = (hits[q] + 0.5f).toInt().coerceIn(0, w)
                val xb = (hits[q + 1] + 0.5f).toInt().coerceIn(0, w)
                for (x in xa until xb) m[y * w + x] = true
                q += 2
            }
        }
        return m
    }

    /** Bounding box [l,t,r,b) of a mask, or null when empty. */
    fun maskBounds(mask: BooleanArray, w: Int, h: Int): IntArray? {
        var l = w; var t = h; var rr = -1; var bb = -1
        for (y in 0 until h) for (x in 0 until w) if (mask[y * w + x]) {
            if (x < l) l = x; if (x > rr) rr = x; if (y < t) t = y; if (y > bb) bb = y
        }
        return if (rr < 0) null else intArrayOf(l, t, rr + 1, bb + 1)
    }

    /** Clears the masked pixels; returns how many were non-transparent. */
    fun deleteMasked(px: IntArray, mask: BooleanArray): Int {
        var n = 0
        for (i in px.indices) if (mask[i]) { if (a(px[i]) > 0) n++; px[i] = 0 }
        return n
    }

    /**
     * Moves (or with [copy], duplicates) the masked pixels by ([dx],[dy]),
     * compositing them source-over at the destination. Returns the moved mask.
     */
    fun moveMasked(px: IntArray, w: Int, h: Int, mask: BooleanArray, dx: Int, dy: Int, copy: Boolean): BooleanArray {
        val lifted = IntArray(px.size)
        for (i in px.indices) if (mask[i]) { lifted[i] = px[i]; if (!copy) px[i] = 0 }
        val moved = BooleanArray(px.size)
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            if (!mask[i]) continue
            val nx = x + dx; val ny = y + dy
            if (nx !in 0 until w || ny !in 0 until h) continue
            val j = ny * w + nx
            moved[j] = true
            val s = lifted[i]
            val sa = a(s)
            if (sa == 0) continue
            px[j] = if (sa == 255) s else over(px[j], s)
        }
        return moved
    }

    /** Straight-alpha source-over of [src] onto [dst]. */
    fun over(dst: Int, src: Int): Int {
        val sa = a(src) / 255f
        if (sa <= 0f) return dst
        val da = a(dst) / 255f
        val oa = sa + da * (1f - sa)
        if (oa <= 0f) return 0
        val keep = da * (1f - sa)
        return argb(
            (oa * 255f).roundToInt(),
            ((r(src) * sa + r(dst) * keep) / oa).roundToInt(),
            ((g(src) * sa + g(dst) * keep) / oa).roundToInt(),
            ((b(src) * sa + b(dst) * keep) / oa).roundToInt(),
        )
    }

    // ---- Layers > Import ---------------------------------------------------

    /**
     * Fits a [sw]x[sh] image inside a [dw]x[dh] canvas (aspect kept, centred,
     * never upscaled past 1:1 unless smaller than half the canvas), bilinear.
     */
    fun fitInto(src: IntArray, sw: Int, sh: Int, dw: Int, dh: Int): IntArray {
        val out = IntArray(dw * dh)
        if (sw <= 0 || sh <= 0) return out
        val scale = min(dw.toFloat() / sw, dh.toFloat() / sh)
        val tw = max(1, (sw * scale).roundToInt()); val th = max(1, (sh * scale).roundToInt())
        val ox = (dw - tw) / 2; val oy = (dh - th) / 2
        for (y in 0 until th) {
            val fy = ((y + 0.5f) / scale - 0.5f).coerceIn(0f, (sh - 1).toFloat())
            val y0 = fy.toInt(); val y1 = min(sh - 1, y0 + 1); val ty = fy - y0
            for (x in 0 until tw) {
                val fx = ((x + 0.5f) / scale - 0.5f).coerceIn(0f, (sw - 1).toFloat())
                val x0 = fx.toInt(); val x1 = min(sw - 1, x0 + 1); val tx = fx - x0
                val p00 = src[y0 * sw + x0]; val p10 = src[y0 * sw + x1]
                val p01 = src[y1 * sw + x0]; val p11 = src[y1 * sw + x1]
                fun mix(sh_: Int): Int {
                    fun c(p: Int) = ((p ushr sh_) and 0xFF).toFloat()
                    return ((c(p00) * (1 - tx) + c(p10) * tx) * (1 - ty) + (c(p01) * (1 - tx) + c(p11) * tx) * ty).roundToInt()
                }
                val dx = ox + x; val dy = oy + y
                if (dx in 0 until dw && dy in 0 until dh) out[dy * dw + dx] = argb(mix(24), mix(16), mix(8), mix(0))
            }
        }
        return out
    }

    /** Fills every pixel with an opaque paper colour under the art (exports). */
    fun underPaper(px: IntArray, paperArgb: Int): IntArray {
        val paper = paperArgb or (0xFF shl 24)
        return IntArray(px.size) { i -> if (a(px[i]) == 255) px[i] else over(paper, px[i]) }
    }
}
