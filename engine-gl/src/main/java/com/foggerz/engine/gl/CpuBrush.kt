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
