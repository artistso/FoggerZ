package com.foggerz.engine.gl

import com.foggerz.core.model.ColorScience
import com.foggerz.core.model.RgbaColor
import com.foggerz.core.model.ValueRamp
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * THE LIGHT SPHERE — Steven's prior work, incorporated.
 *
 * A sphere the artist moves a light around on; the light's position changes
 * the shadow value and the colour value of 2D artwork — placing flat work
 * in a 3D-lit environment so values shift automatically, with no
 * hand-shading and nothing written per layer.
 *
 * Mechanism (composition-level, engine-side):
 *  1. Read the FLATTENED composition (the engine already renders one for
 *     export and for the session report probe).
 *  2. Treat luminance as a heightfield and estimate a surface normal per
 *     pixel (Sobel) — bright forms read as raised, so edges catch light
 *     and turn away from it like relief.
 *  3. Shade with the sphere's light direction: faces toward the light are
 *     relit toward the colour's highlight value; faces away fall toward
 *     its shadow value (the Glass Horizon value set — deep violet floor,
 *     magenta shadow, blush highlight). A broad directional gradient from
 *     the light's screen position adds the cast of the scene light.
 *  4. Alpha is preserved; fully transparent pixels pass through untouched.
 *
 * The pass runs on demand over a flattened frame (1280x720 ≈ 0.92M px —
 * a few tens of ms on CPU), so it suits a bake/apply action or an export
 * option, not a per-frame filter.
 */
data class LightPosition(
    /** Degrees, 0 = light to the right, 90 = above, 180 = left, 270 = below. */
    val azimuthDeg: Float = 135f,
    /** Degrees above the picture plane, 90 = shining straight at the art. */
    val elevationDeg: Float = 55f,
) {
    /** Unit light direction (toward the light) in image space: x right, y down, z out of the screen. */
    fun direction(): FloatArray {
        val az = Math.toRadians(azimuthDeg.toDouble())
        val el = Math.toRadians(elevationDeg.toDouble())
        val ce = cos(el)
        return floatArrayOf(
            (cos(az) * ce).toFloat(),
            (-sin(az) * ce).toFloat(),
            sin(el).toFloat(),
        )
    }
}

object LightSphere {

    /**
     * Shade [argb] (row-major, top-down) in place.
     *
     * @param strength 0..1 — how far colours travel toward their shadow /
     *   highlight values.
     * @param relief how strongly luminance edges read as relief (normal gain).
     */
    fun shadeComposite(
        argb: IntArray,
        width: Int,
        height: Int,
        light: LightPosition,
        strength: Float = 0.6f,
        relief: Float = 2.2f,
    ) {
        require(argb.size >= width * height) { "buffer smaller than width*height" }
        if (width < 3 || height < 3 || strength <= 0f) return
        val s = strength.coerceIn(0f, 1f)
        val dir = light.direction()
        val lx = dir[0]; val ly = dir[1]; val lz = dir[2]

        // Luminance heightfield.
        val lum = FloatArray(width * height)
        for (i in 0 until width * height) {
            val px = argb[i]
            val a = (px ushr 24) and 0xFF
            if (a == 0) { lum[i] = 0f; continue }
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            lum[i] = (0.2126f * r + 0.7152f * g + 0.0722f * b) / 255f
        }

        // Light's screen anchor for the broad scene gradient.
        val anchorX = width * (0.5f + 0.5f * lx)
        val anchorY = height * (0.5f + 0.5f * ly)
        val maxDist = sqrt((width * width + height * height).toDouble()).toFloat() / 2f

        for (y in 1 until height - 1) {
            for (x in 1 until width - 1) {
                val i = y * width + x
                val px = argb[i]
                val a = (px ushr 24) and 0xFF
                if (a == 0) continue
                // Sobel gradient of the heightfield -> relief normal.
                val gx = (lum[i - width + 1] + 2 * lum[i + 1] + lum[i + width + 1]) -
                    (lum[i - width - 1] + 2 * lum[i - 1] + lum[i + width - 1])
                val gy = (lum[i + width - 1] + 2 * lum[i + width] + lum[i + width + 1]) -
                    (lum[i - width - 1] + 2 * lum[i - width] + lum[i - width + 1])
                var nx = -gx * relief
                var ny = -gy * relief
                var nz = 1f
                val inv = 1f / sqrt(nx * nx + ny * ny + nz * nz)
                nx *= inv; ny *= inv; nz *= inv
                val facing = (nx * lx + ny * ly + nz * lz).coerceIn(-1f, 1f)
                // Broad scene gradient: nearer the light anchor reads lit.
                val dx = (x - anchorX) / maxDist
                val dy = (y - anchorY) / maxDist
                val scene = (1f - sqrt(dx * dx + dy * dy)).coerceIn(0f, 1f)
                // Combined light level: -1 deep shade .. +1 full highlight.
                val level = ((facing - 0.35f) * 1.1f + (scene - 0.5f) * 0.5f).coerceIn(-1f, 1f)

                val base = RgbaColor(
                    ((px ushr 16) and 0xFF) / 255f,
                    ((px ushr 8) and 0xFF) / 255f,
                    (px and 0xFF) / 255f,
                    a / 255f,
                )
                val ramp = ValueRamp.forColor(base)
                val target = if (level >= 0f) {
                    ColorScience.blend(base, ramp.highlight, level)
                } else {
                    ColorScience.blend(base, ramp.shadow, -level)
                }
                val out = ColorScience.blend(base, target, s)
                // Alpha is the artwork's own — the light never changes it.
                argb[i] = (a shl 24) or (out.toArgb() and 0x00FFFFFF)
            }
        }
    }

    /** Shade value (-1..1) at a point on a synthetic sphere — drives the control's own preview. */
    fun sphereShade(nx: Float, ny: Float, light: LightPosition): Float {
        val nz = sqrt((1f - nx * nx - ny * ny).coerceAtLeast(0f))
        val d = light.direction()
        return (nx * d[0] + ny * d[1] + nz * d[2]).coerceIn(-1f, 1f)
    }
}
