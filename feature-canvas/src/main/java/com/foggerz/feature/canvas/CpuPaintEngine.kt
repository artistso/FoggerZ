package com.foggerz.feature.canvas

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.foggerz.core.common.DirtyRegion
import com.foggerz.core.common.FloodFill
import com.foggerz.core.common.IntRect
import com.foggerz.core.model.Brush
import com.foggerz.core.model.ColorSampler
import com.foggerz.core.model.ProjectPackage
import com.foggerz.core.model.RgbaColor
import com.foggerz.engine.gl.CpuBrush
import com.foggerz.engine.gl.Dab
import com.foggerz.engine.gl.InputSample
import com.foggerz.engine.gl.PaintEngine
import com.foggerz.engine.gl.RadiusContinuityGuard
import com.foggerz.engine.gl.StrokeProcessor
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

/**
 * CPU-backed paint engine — the overhaul replacement for the GL presentation
 * path (2026-12-01, Steven's direction).
 *
 * Why: across builds #13–#18 the GL chain (surfaces → compositor flatten →
 * present) produced contradictory device results — cel textures provably held
 * the strokes while the flattened composite read empty in one session and
 * saturated in another, and strokes showed only as fragments before vanishing.
 * The CPU half of the old engine (StrokeProcessor + CpuBrush into a pixel
 * array) was proven correct by every probe. This engine makes those CPU pixel
 * arrays the ONLY store: cels are IntArrays, compositing is exact arithmetic,
 * and the view draws the arrays as bitmaps. No FBOs, no shaders, no context
 * loss, no readback ambiguity.
 *
 * The public surface mirrors what StudioState / CanvasView used from
 * PaintEngine, including its pure-data [PaintEngine.LayerDrawSpec] and
 * [PaintEngine.StrokeStats] types, so the report format is unchanged.
 * All methods run on the main thread (the view's thread).
 */
class CpuPaintEngine(
    val canvasWidth: Int,
    val canvasHeight: Int,
) {
    /** Cel pixels: surfaceId -> top-down ARGB array of canvasWidth*canvasHeight. */
    private val cels = HashMap<Long, IntArray>()

    /** Monotonic per-cel version, bumped on every mutation (bitmap cache key). */
    private val versions = HashMap<Long, Int>()
    fun celVersion(id: Long): Int = versions[id] ?: 0
    private fun bump(id: Long) {
        versions[id] = (versions[id] ?: 0) + 1
    }

    /** Returns the cel's pixels, lazily creating a transparent cel. */
    fun pixels(id: Long): IntArray =
        cels.getOrPut(id) { IntArray(canvasWidth * canvasHeight) }

    /** Returns the cel's pixels if the cel exists, without creating it. */
    fun pixelsOrNull(id: Long): IntArray? = cels[id]

    fun surfaceCount(): Int = cels.size

    // ---- Callbacks (same roles as PaintEngine's) ---------------------------

    var onHistoryChanged: (() -> Unit)? = null
    var drawListProvider: (() -> List<PaintEngine.LayerDrawSpec>)? = null
    var onStrokeStats: ((PaintEngine.StrokeStats) -> Unit)? = null

    @Volatile var lastStrokeStats: PaintEngine.StrokeStats? = null

    // ---- Undo / redo (dirty-rect snapshots, CPU arrays) --------------------

    private data class Snapshot(
        val surfaceId: Long,
        val rect: IntRect,
        val before: IntArray,
        val after: IntArray,
    )

    private val undoStack = ArrayDeque<Snapshot>()
    private val redoStack = ArrayDeque<Snapshot>()
    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    private fun slice(px: IntArray, r: IntRect): IntArray {
        val out = IntArray(r.w * r.h)
        for (row in 0 until r.h) {
            System.arraycopy(px, (r.y + row) * canvasWidth + r.x, out, row * r.w, r.w)
        }
        return out
    }

    private fun paste(px: IntArray, r: IntRect, data: IntArray) {
        for (row in 0 until r.h) {
            System.arraycopy(data, row * r.w, px, (r.y + row) * canvasWidth + r.x, r.w)
        }
    }

    private fun pushUndo(snap: Snapshot) {
        undoStack.addLast(snap)
        while (undoStack.size > 200) undoStack.removeFirst()
        redoStack.clear()
        onHistoryChanged?.invoke()
    }

    fun undo(): Boolean {
        val snap = undoStack.removeLastOrNull() ?: return false
        val px = pixels(snap.surfaceId)
        paste(px, snap.rect, snap.before)
        bump(snap.surfaceId)
        redoStack.addLast(snap)
        onHistoryChanged?.invoke()
        return true
    }

    fun redo(): Boolean {
        val snap = redoStack.removeLastOrNull() ?: return false
        val px = pixels(snap.surfaceId)
        paste(px, snap.rect, snap.after)
        bump(snap.surfaceId)
        undoStack.addLast(snap)
        onHistoryChanged?.invoke()
        return true
    }

    // ---- Stroke lifecycle (ported from PaintEngine's CPU path) -------------

    private var activeStroke: StrokeProcessor? = null
    private var strokeCelId: Long = -1L
    private var strokeBrush: Brush? = null
    private var strokeColor: RgbaColor = RgbaColor(0f, 0f, 0f, 1f)
    private var strokeBeforeFull: IntArray? = null
    private var radiusGuard: RadiusContinuityGuard? = null
    private var dabIndex: Int = 0
    private val dirty = DirtyRegion()

    fun beginStroke(surfaceId: Long, brush: Brush, color: RgbaColor, first: InputSample) {
        val px = pixels(surfaceId)
        activeStroke = StrokeProcessor(brush)
        radiusGuard = RadiusContinuityGuard(size = brush.sizePx)
        dabIndex = 0
        strokeCelId = surfaceId
        strokeBrush = brush
        strokeColor = color
        dirty.reset()
        strokeBeforeFull = px.copyOf()
        CpuBrush.resetStrokeState()
        addDabs(activeStroke!!.add(first))
    }

    fun extendStroke(sample: InputSample) {
        val proc = activeStroke ?: return
        addDabs(proc.add(sample))
    }

    private fun addDabs(dabs: List<Dab>) {
        if (dabs.isEmpty()) return
        val brush = strokeBrush ?: return
        val px = pixels(strokeCelId)
        val guard = radiusGuard
        val guarded = if (guard == null) {
            dabs
        } else {
            dabs.map { d ->
                val out = guard.apply(d, strokeStart = dabIndex == 0)
                dabIndex++
                out
            }
        }
        val sym = symmetryCopies(guarded)
        // Halo/flare brushes reach past the nib: grow the dirty rect to match.
        val reach = when (brush.kind) {
            com.foggerz.core.model.BrushKind.NEON -> 5.4f
            com.foggerz.core.model.BrushKind.STAR -> 2.2f
            com.foggerz.core.model.BrushKind.FROST -> 1.2f
            else -> 1f
        }
        for (d in sym) dirty.addCircle(d.center.x, d.center.y, d.size * reach)
        CpuBrush.stamp(px, canvasWidth, canvasHeight, brush, strokeColor, sym)
        bump(strokeCelId)
    }

    /**
     * The gesture was CANCELLED (AndroidView interop sends ACTION_CANCEL when
     * Compose chrome — an orb, fan kid, panel — takes the touch over after the
     * view already saw the DOWN in the Initial pass). Throw the wet stroke
     * away: restore the cel to its pre-stroke pixels, push no undo entry and
     * report no stroke. Before this, a cancelled touch was committed as a
     * 1-dab dot (Steven's device report #1: ten 1-dab strokes on the right).
     */
    fun cancelStroke() {
        if (activeStroke == null) return
        val celId = strokeCelId
        val beforeFull = strokeBeforeFull
        if (beforeFull != null && celId >= 0) {
            val px = pixels(celId)
            if (px.size == beforeFull.size) {
                System.arraycopy(beforeFull, 0, px, 0, px.size)
                bump(celId)
            }
        }
        activeStroke = null
        strokeCelId = -1L
        strokeBrush = null
        strokeBeforeFull = null
        radiusGuard = null
        dabIndex = 0
        dirty.reset()
    }

    fun endStroke() {
        val proc = activeStroke ?: return
        val brush = strokeBrush
        val celId = strokeCelId
        val beforeFull = strokeBeforeFull
        if (brush != null && beforeFull != null) {
            addDabs(proc.finish())
            val px = pixels(celId)
            val rect = dirty.toIntRect(canvasWidth, canvasHeight, padding = 2)
            if (rect != null) {
                val before = slice(beforeFull, rect)
                val after = slice(px, rect)
                pushUndo(Snapshot(celId, rect, before, after))
                // Probe (report): exact CPU counts — no sampling ambiguity.
                val (beforeCount, sampled) = countNonTransparent(before)
                val (afterCount, _) = countNonTransparent(after)
                var flattenCount = -1
                var probeDetail = ""
                val provider = drawListProvider
                if (provider != null) {
                    val specs = provider()
                    val flat = CpuComposite.flatten(specs, { pixelsOrNull(it) }, canvasWidth, canvasHeight)
                    var fc = 0
                    var i = 0
                    while (i < flat.size) {
                        if ((flat[i] ushr 24) > 0) fc++
                        i += 16
                    }
                    flattenCount = fc
                    val single = CpuComposite.flatten(
                        listOf(PaintEngine.LayerDrawSpec(celId, 1f, 0)),
                        { pixelsOrNull(it) }, canvasWidth, canvasHeight,
                    )
                    var sc = 0
                    for (p in single) if ((p ushr 24) > 0) sc++
                    val specDesc = specs.joinToString(",") {
                        "${it.surfaceId}:${it.opacity}:${it.blendOrdinal}:${it.tintStrength}"
                    }
                    probeDetail = "cpu specs[$specDesc] single=$sc surfaces=${cels.size}"
                }
                val stats = PaintEngine.StrokeStats(
                    dabCount = dabIndex,
                    dirtyX = rect.x, dirtyY = rect.y, dirtyW = rect.w, dirtyH = rect.h,
                    beforeNonTransparent = beforeCount,
                    afterNonTransparent = afterCount,
                    sampledPixels = sampled,
                    flattenNonTransparent = flattenCount,
                    probeDetail = probeDetail,
                )
                lastStrokeStats = stats
                onStrokeStats?.invoke(stats)
            }
        }
        activeStroke = null
        strokeCelId = -1L
        strokeBrush = null
        strokeBeforeFull = null
        radiusGuard = null
        dabIndex = 0
    }

    // ---- InkFrame LINE > Sym: radial symmetry around the canvas centre ------

    /** 1 = off; 2 / 4 / 6 / 8 / 12 = every dab repeated N-fold (web dabSym). */
    var symmetry: Int = 1

    private fun symmetryCopies(dabs: List<Dab>): List<Dab> {
        val n = symmetry
        if (n <= 1) return dabs
        val cx = canvasWidth * 0.5f
        val cy = canvasHeight * 0.5f
        val out = ArrayList<Dab>(dabs.size * n)
        for (d in dabs) {
            val dx = d.center.x - cx
            val dy = d.center.y - cy
            for (k in 0 until n) {
                val a = (2.0 * Math.PI * k / n)
                val cs = kotlin.math.cos(a).toFloat()
                val sn = kotlin.math.sin(a).toFloat()
                out += d.copy(
                    center = com.foggerz.core.common.Vec2(cx + dx * cs - dy * sn, cy + dx * sn + dy * cs),
                    rotationRad = d.rotationRad + a.toFloat(),
                )
            }
        }
        return out
    }

    // ---- Whole-cel pixel operations with undo (FX, Select, Clear, Import) ---

    /**
     * Runs [op] on the cel's pixels; when it changed anything, records ONE
     * undo step covering the changed bounding box. Returns whether the cel
     * changed. FX filters, selection delete/move, frame clear and image
     * import all go through here so Undo/Redo treat them like strokes.
     */
    fun applyOp(surfaceId: Long, op: (IntArray) -> Unit): Boolean {
        val px = pixels(surfaceId)
        val before = px.copyOf()
        op(px)
        var l = canvasWidth; var t = canvasHeight; var r = -1; var b = -1
        for (y in 0 until canvasHeight) {
            val row = y * canvasWidth
            for (x in 0 until canvasWidth) {
                if (px[row + x] != before[row + x]) {
                    if (x < l) l = x; if (x > r) r = x
                    if (y < t) t = y; if (y > b) b = y
                }
            }
        }
        if (r < 0) return false
        val rect = IntRect(l, t, r - l + 1, b - t + 1)
        pushUndo(Snapshot(surfaceId, rect, slice(before, rect), slice(px, rect)))
        bump(surfaceId)
        return true
    }

    /** Clears a cel's pixels (undoable). */
    fun clearSurface(surfaceId: Long): Boolean = applyOp(surfaceId) { java.util.Arrays.fill(it, 0) }

    /** Counts alpha>0 pixels, sampling every 4th pixel (PaintEngine parity). */
    private fun countNonTransparent(argb: IntArray): Pair<Int, Int> {
        var count = 0
        var sampled = 0
        var i = 0
        while (i < argb.size) {
            if ((argb[i] ushr 24) > 0) count++
            sampled++
            i += 4
        }
        return count to sampled
    }

    // ---- Fill / sample / clone / reset -------------------------------------

    fun floodFill(surfaceId: Long, x: Int, y: Int, color: RgbaColor, tolerance: Int = 24): Boolean {
        if (x < 0 || y < 0 || x >= canvasWidth || y >= canvasHeight) return false
        val px = pixels(surfaceId)
        val beforeFull = px.copyOf()
        val result = FloodFill.fill(px, canvasWidth, canvasHeight, x, y, color.toArgb(), tolerance)
        val rect = result.dirtyRect() ?: return false
        pushUndo(Snapshot(surfaceId, rect, slice(beforeFull, rect), slice(px, rect)))
        bump(surfaceId)
        return true
    }

    fun sampleColorAt(
        specs: List<PaintEngine.LayerDrawSpec>,
        x: Int,
        y: Int,
        radius: Int = 2,
    ): RgbaColor? {
        if (x < 0 || y < 0 || x >= canvasWidth || y >= canvasHeight) return null
        val flat = CpuComposite.flatten(specs, { pixelsOrNull(it) }, canvasWidth, canvasHeight)
        val r = radius.coerceIn(0, 16)
        val x0 = (x - r).coerceIn(0, canvasWidth - 1)
        val y0 = (y - r).coerceIn(0, canvasHeight - 1)
        val x1 = (x + r).coerceIn(0, canvasWidth - 1)
        val y1 = (y + r).coerceIn(0, canvasHeight - 1)
        val rw = x1 - x0 + 1
        val rh = y1 - y0 + 1
        val region = IntArray(rw * rh)
        for (row in 0 until rh) {
            System.arraycopy(flat, (y0 + row) * canvasWidth + x0, region, row * rw, rw)
        }
        return ColorSampler.sampleAverage(region, rw, rh, x - x0, y - y0, radius = r)
    }

    /** Copies one cel's pixels into another id (timeline duplicate/paste). */
    fun cloneSurface(srcId: Long, dstId: Long) {
        val src = cels[srcId] ?: return
        cels[dstId] = src.copyOf()
        bump(dstId)
    }

    /** Installs a full-canvas pixel array under a new surface id (Light Sphere bake). */
    fun installSurface(surfaceId: Long, argb: IntArray) {
        require(argb.size == canvasWidth * canvasHeight) {
            "pixel array size ${argb.size} != canvas $canvasWidth x $canvasHeight"
        }
        cels[surfaceId] = argb.copyOf()
        bump(surfaceId)
    }

    /** Discards all cels and history — call before loading a project. */
    fun resetForLoad() {
        activeStroke = null
        strokeCelId = -1L
        strokeBrush = null
        strokeBeforeFull = null
        radiusGuard = null
        cels.clear()
        versions.clear()
        undoStack.clear()
        redoStack.clear()
        onHistoryChanged?.invoke()
    }

    // ---- Flattening for export / probe -------------------------------------

    fun renderFrameToArgb(specs: List<PaintEngine.LayerDrawSpec>): IntArray =
        CpuComposite.flatten(specs, { pixelsOrNull(it) }, canvasWidth, canvasHeight)

    // ---- Project package IO (PNG per cel, same format as GlCelImageIO) -----

    fun celImageIO(): ProjectPackage.CelImageIO = object : ProjectPackage.CelImageIO {
        override fun encode(surfaceId: Long): ByteArray? {
            val px = cels[surfaceId] ?: return null
            val bitmap = Bitmap.createBitmap(canvasWidth, canvasHeight, Bitmap.Config.ARGB_8888)
            bitmap.setPixels(px, 0, canvasWidth, 0, 0, canvasWidth, canvasHeight)
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            bitmap.recycle()
            return out.toByteArray()
        }

        override fun decode(surfaceId: Long, bytes: ByteArray) {
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return
            val w = bitmap.width.coerceAtMost(canvasWidth)
            val h = bitmap.height.coerceAtMost(canvasHeight)
            val px = pixels(surfaceId)
            val decoded = IntArray(w * h)
            bitmap.getPixels(decoded, 0, w, 0, 0, w, h)
            bitmap.recycle()
            for (row in 0 until h) {
                System.arraycopy(decoded, row * w, px, row * canvasWidth, w)
            }
            bump(surfaceId)
        }
    }
}

/**
 * Exact CPU compositing of a draw list — the same straight-alpha source-over
 * math as the old composite.frag (blend modes included), so screen, probe and
 * export all agree by construction.
 */
object CpuComposite {

    fun flatten(
        specs: List<PaintEngine.LayerDrawSpec>,
        celPixels: (Long) -> IntArray?,
        width: Int,
        height: Int,
    ): IntArray {
        val out = IntArray(width * height)
        val below = FloatArray(4)
        val layer = FloatArray(4)
        for (spec in specs) {
            val px = celPixels(spec.surfaceId) ?: continue
            val opacity = spec.opacity.coerceIn(0f, 1f)
            if (opacity <= 0f) continue
            for (i in px.indices) {
                val lp = px[i]
                val la = ((lp ushr 24) and 0xFF) / 255f * opacity
                if (la <= 0f) continue
                var lr = ((lp shr 16) and 0xFF) / 255f
                var lg = ((lp shr 8) and 0xFF) / 255f
                var lb = (lp and 0xFF) / 255f
                if (spec.tintStrength > 0f) {
                    val t = spec.tintStrength.coerceIn(0f, 1f)
                    lr += (spec.tintR - lr) * t
                    lg += (spec.tintG - lg) * t
                    lb += (spec.tintB - lb) * t
                }
                val op = out[i]
                below[0] = ((op shr 16) and 0xFF) / 255f
                below[1] = ((op shr 8) and 0xFF) / 255f
                below[2] = (op and 0xFF) / 255f
                below[3] = ((op ushr 24) and 0xFF) / 255f
                layer[0] = lr; layer[1] = lg; layer[2] = lb; layer[3] = la
                // Blend-mode contribution, mixed in by the below alpha (shader parity).
                val br = blendChannel(below[0], layer[0], spec.blendOrdinal)
                val bg = blendChannel(below[1], layer[1], spec.blendOrdinal)
                val bb = blendChannel(below[2], layer[2], spec.blendOrdinal)
                val srcR = layer[0] + (br - layer[0]) * below[3]
                val srcG = layer[1] + (bg - layer[1]) * below[3]
                val srcB = layer[2] + (bb - layer[2]) * below[3]
                val outA = la + below[3] * (1f - la)
                if (outA <= 0f) {
                    out[i] = 0
                    continue
                }
                val outR = (srcR * la + below[0] * below[3] * (1f - la)) / outA
                val outG = (srcG * la + below[1] * below[3] * (1f - la)) / outA
                val outB = (srcB * la + below[2] * below[3] * (1f - la)) / outA
                out[i] = ((outA * 255f).roundToInt().coerceIn(0, 255) shl 24) or
                    ((outR * 255f).roundToInt().coerceIn(0, 255) shl 16) or
                    ((outG * 255f).roundToInt().coerceIn(0, 255) shl 8) or
                    (outB * 255f).roundToInt().coerceIn(0, 255)
            }
        }
        return out
    }

    private fun blendChannel(base: Float, src: Float, mode: Int): Float = when (mode) {
        1 -> base * src // MULTIPLY
        2 -> 1f - (1f - base) * (1f - src) // SCREEN
        3 -> if (base < 0.5f) 2f * base * src else 1f - 2f * (1f - base) * (1f - src) // OVERLAY
        4 -> minOf(base + src, 1f) // ADD
        5 -> minOf(base, src) // DARKEN
        6 -> maxOf(base, src) // LIGHTEN
        7 -> kotlin.math.abs(base - src) // DIFFERENCE
        else -> src // NORMAL
    }
}
