package com.foggerz.core.common

import kotlin.math.PI
import kotlin.random.Random

/**
 * Port of the pure math helpers from the web brush engine
 * (`web/brush-math.js` in inkframesv5): the paper-grain field, the
 * shortest-path angle ease, and the hex + alpha formatter.
 *
 * Already present in this repo and therefore NOT re-ported:
 * - `catmullRom` — MathUtil.kt already provides it ([catmullRom] over [Vec2],
 *   used by engine-gl's StrokeProcessor). Its expanded basis
 *   `0.5 * ((2b) + (-a+c)t + (2a-5b+4c-d)t² + (-a+3b-3c+d)t³)` is
 *   coefficient-for-coefficient the JS tension-0.5 basis
 *   (b0 = -0.5t³ + t² - 0.5t, b1 = 1.5t³ - 2.5t² + 1,
 *    b2 = -1.5t³ + 2t² + 0.5t, b3 = 0.5t³ - 0.5t²).
 * - Generic `lerp` / `Float.clamp` — also in MathUtil.kt.
 *
 * Genuinely missing and ported here: [BrushMath.GRAIN_SIZE],
 * [BrushMath.buildGrain], [BrushMath.sampleGrain], [BrushMath.easeAngle],
 * [BrushMath.hexWithAlpha]. A grep over core-common, core-model and
 * engine-gl found no grain field, angle easing or hex-alpha helper.
 */
object BrushMath {

    /** JS `GRAIN_SIZE`: default grain field side length in pixels; tiled. */
    const val GRAIN_SIZE = 256

    /**
     * JS `buildGrain(size, rand)`. Returns a [FloatArray] of length `size²`
     * with values in [0, 1]: a 3×3 box blur (wrapped) of raw random values,
     * mixed 60/40 with the raw values — `(blur) * 0.6 + raw * 0.4`.
     *
     * JS `size || GRAIN_SIZE`: a non-positive [size] falls back to
     * [GRAIN_SIZE]. [rand] defaults to a random source in [0, 1); pass a
     * seeded one for deterministic output, as the JS tests do.
     */
    fun buildGrain(size: Int = GRAIN_SIZE, rand: () -> Float = { Random.nextFloat() }): FloatArray {
        val n = if (size > 0) size else GRAIN_SIZE
        val raw = FloatArray(n * n) { rand() }
        val out = FloatArray(n * n)
        for (y in 0 until n) {
            for (x in 0 until n) {
                // 3x3 box blur, wrapped.
                var s = 0f
                for (dy in -1..1) {
                    for (dx in -1..1) {
                        s += raw[(((y + dy) + n) % n) * n + (((x + dx) + n) % n)]
                    }
                }
                out[y * n + x] = (s / 9f) * 0.6f + raw[y * n + x] * 0.4f
            }
        }
        return out
    }

    /**
     * JS `sampleGrain(grain, x, y, size)`: sample the tiled grain field at
     * canvas-space (x, y), wrapping on both axes. The JS truncates the
     * coordinates with `x | 0` (toward zero); [x] / [y] here are already
     * integer canvas coordinates — use [sampleGrainAt] for fractional input.
     */
    fun sampleGrain(grain: FloatArray, x: Int, y: Int, size: Int = GRAIN_SIZE): Float {
        val n = if (size > 0) size else GRAIN_SIZE
        val ix = ((x % n) + n) % n
        val iy = ((y % n) + n) % n
        return grain[iy * n + ix]
    }

    /** Fractional-coordinate variant: truncates toward zero first, exactly as the JS `x | 0` does. */
    fun sampleGrainAt(grain: FloatArray, x: Float, y: Float, size: Int = GRAIN_SIZE): Float =
        sampleGrain(grain, x.toInt(), y.toInt(), size)

    /**
     * JS `easeAngle(cur, tgt, k)`: shortest-path angle ease, handling the
     * -π..π wrap so a swivelling nib never spins the long way round.
     * `k` in [0, 1]; typical values 0.15..0.35. Copied exactly, including the
     * JS remainder semantics (Kotlin's [Double] `%` is also a truncated
     * remainder, sign of the dividend).
     */
    fun easeAngle(cur: Double, tgt: Double, k: Double): Double {
        val dA = ((tgt - cur + PI) % (2 * PI)) - PI
        return cur + dA * k
    }

    /**
     * JS `hexWithAlpha(hex, a)`: convert a `#rrggbb` hex colour + alpha into
     * a CSS `rgba(r,g,b,a)` string. The alpha is formatted as JS would print
     * the number (integral values without a decimal point).
     */
    fun hexWithAlpha(hex: String, a: Double): String {
        val n = hex.substring(1).toInt(16)
        val r = (n shr 16) and 255
        val g = (n shr 8) and 255
        val b = n and 255
        return "rgba($r,$g,$b,${formatJsNumber(a)})"
    }

    /** JS number-to-string for the values [hexWithAlpha] can see: `1` not `1.0`, `0.5` stays `0.5`. */
    private fun formatJsNumber(a: Double): String =
        if (a.isFinite() && a == a.toLong().toDouble()) a.toLong().toString() else a.toString()
}
