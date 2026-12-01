package com.foggerz.engine.gl

import android.content.Context
import android.opengl.GLES30
import com.foggerz.core.common.DirtyRegion
import com.foggerz.core.common.FloodFill
import com.foggerz.core.common.IntRect
import com.foggerz.core.common.UndoStack
import com.foggerz.core.model.Brush
import com.foggerz.core.model.BrushKind
import com.foggerz.core.model.ColorSampler
import com.foggerz.core.model.ProjectPackage
import com.foggerz.core.model.RgbaColor
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap

/**
 * High-level GPU paint engine. Owns per-cel [GlSurface]s, the [BrushRenderer] and the
 * [Compositor]. All methods must be invoked on the GL thread (the renderer guarantees
 * this by routing UI events through a thread-safe queue).
 *
 * ## Stroke compositing
 * Dabs are stamped directly onto the stroke's cel with standard source-over
 * blending (destination-out for the eraser). The pre-stroke pixels are
 * snapshotted at [beginStroke] so the finished stroke registers as one
 * undoable command over its dirty rect. (Simplified 2026-11-29 from the
 * scratch/preview design: fewer GL joints between touch and pixels.)
 */
class PaintEngine(
    private val context: Context,
    val canvasWidth: Int,
    val canvasHeight: Int,
) {
    private val surfaces = ConcurrentHashMap<Long, GlSurface>()

    private val brushRenderer by lazy { BrushRenderer(context) }
    private val compositor by lazy { Compositor(context, canvasWidth, canvasHeight) }

    // Active stroke state.
    private var activeStroke: StrokeProcessor? = null
    private var strokeCel: GlSurface? = null
    private var strokeCelId: Long = -1L
    private var strokeBrush: Brush? = null
    private var strokeColor: RgbaColor = RgbaColor.BLACK
    /** Full-cel pixels (GL bottom-up RGBA) captured at [beginStroke] for undo. */
    private var strokeBeforeFull: ByteBuffer? = null
    /**
     * Working copy of the stroke cel's pixels (top-down ARGB). Dabs are
     * rasterized here by [CpuBrush] and the dirty region is uploaded to the
     * cel after each batch — the same writePixels path the flood fill uses.
     */
    private var strokePixels: IntArray? = null
    private var radiusGuard: RadiusContinuityGuard? = null
    private var dabIndex: Int = 0
    private val dirty = DirtyRegion()

    /** Undo/redo history for committed strokes (and future structural edits). */
    val undoStack = UndoStack()

    /** Notified after any change to the document so the host can request a redraw. */
    var onHistoryChanged: (() -> Unit)? = null

    /**
     * Facts about the most recently finished stroke, captured on the GL thread
     * for the session report: how many dabs were stamped, the dirty rect in
     * top-down canvas coordinates, and how many sampled pixels in that rect
     * were non-transparent BEFORE and AFTER the stroke (the AFTER count is
     * read back from the cel's GL texture, so it proves what the texture
     * actually holds, not what was intended).
     */
    data class StrokeStats(
        val dabCount: Int,
        val dirtyX: Int, val dirtyY: Int, val dirtyW: Int, val dirtyH: Int,
        val beforeNonTransparent: Int,
        val afterNonTransparent: Int,
        val sampledPixels: Int,
        /** Non-transparent pixels in the flattened composite of the whole
         *  document right after this stroke (sampled) — splits "pixels are
         *  in the cel texture" from "the compositor presents them". */
        val flattenNonTransparent: Int = -1,
        /** Probe v2 detail: spec list, single-cel flatten, GL errors, surface identity. */
        val probeDetail: String = "",
    )

    @Volatile var lastStrokeStats: StrokeStats? = null
        private set

    /** Invoked on the GL thread at the end of every stroke with its stats. */
    var onStrokeStats: ((StrokeStats) -> Unit)? = null

    /** Supplies the document's draw list for the post-stroke flatten probe. */
    var drawListProvider: (() -> List<LayerDrawSpec>)? = null

    /** Counts sampled pixels with alpha > 0 in an RGBA8 buffer (every 4th pixel). */
    private fun countNonTransparent(buf: ByteBuffer): Pair<Int, Int> {
        val dup = buf.duplicate(); dup.position(0)
        var count = 0; var sampled = 0
        var i = 3
        while (i < dup.remaining()) {
            if ((dup.get(i).toInt() and 0xFF) > 0) count++
            sampled++
            i += 16
        }
        return count to sampled
    }

    /**
     * Returns the surface for [id], lazily creating a transparent one on first use.
     * Surface ids are minted by the document layer; the GPU surface is created here on
     * the GL thread the first time it is drawn or composited. Must run on the GL thread.
     */
    fun getOrCreateSurface(id: Long): GlSurface =
        surfaces.getOrPut(id) { GlSurface(canvasWidth, canvasHeight).apply { clear(0f, 0f, 0f, 0f) } }

    fun surface(id: Long): GlSurface? = surfaces[id]

    fun releaseSurface(id: Long) {
        surfaces.remove(id)?.release()
    }

    /**
     * Copies the pixels of surface [srcId] into a freshly-created surface [dstId] so the
     * two can be edited independently. Backs the timeline duplicate/paste operations,
     * which need their own pixels rather than a shared handle. No-op if [srcId] is
     * missing. GL thread only.
     */
    fun cloneSurface(srcId: Long, dstId: Long) {
        val src = surfaces[srcId] ?: return
        val dst = getOrCreateSurface(dstId)
        dst.clear(0f, 0f, 0f, 0f)
        brushRenderer.blit(dst, src)
    }

    // ---- Stroke lifecycle ---------------------------------------------------

    fun beginStroke(surfaceId: Long, brush: Brush, color: RgbaColor, first: InputSample) {
        val cel = getOrCreateSurface(surfaceId)
        activeStroke = StrokeProcessor(brush)
        radiusGuard = RadiusContinuityGuard(size = brush.sizePx)
        dabIndex = 0
        strokeCel = cel
        strokeCelId = surfaceId
        strokeBrush = brush
        strokeColor = color
        dirty.reset()
        // Snapshot the cel before the first dab lands (undo source), and
        // convert it into the CPU working copy the dabs rasterize into.
        val before = cel.readPixels(0, 0, canvasWidth, canvasHeight)
        strokeBeforeFull = before
        val argb = IntArray(canvasWidth * canvasHeight)
        PixelConvert.rgbaBottomUpToArgbTopDown(before, canvasWidth, canvasHeight, argb)
        strokePixels = argb
        addDabs(activeStroke!!.add(first))
    }

    fun extendStroke(sample: InputSample) {
        val proc = activeStroke ?: return
        addDabs(proc.add(sample))
    }

    fun endStroke() {
        val proc = activeStroke ?: return
        val cel = strokeCel
        val brush = strokeBrush
        val celId = strokeCelId
        val beforeFull = strokeBeforeFull
        if (cel != null && brush != null) {
            addDabs(proc.finish())

            // The stroke is already on the cel (direct stamping). Register it
            // as one undoable command over its dirty rect: BEFORE is sliced
            // from the snapshot taken at beginStroke, AFTER is read back now.
            val topRect = dirty.toIntRect(canvasWidth, canvasHeight, padding = 2)
            if (topRect != null && beforeFull != null) {
                val glRect = topToGlRect(topRect)
                val before = sliceRect(beforeFull, glRect)
                val after = cel.readPixels(glRect.x, glRect.y, glRect.w, glRect.h)
                val snapshot = StrokeSnapshot(celId, glRect, before, after)
                undoStack.pushAlreadyApplied(
                    StrokeCommand(snapshot, restore = ::restorePixels),
                )
                onHistoryChanged?.invoke()
                val (beforeCount, _) = countNonTransparent(before)
                val (afterCount, sampled) = countNonTransparent(after)
                var flattenCount = -1
                var probeDetail = ""
                val provider = drawListProvider
                if (provider != null) {
                    val specs = provider()
                    val argb = renderFrameToArgb(specs)
                    var fc = 0
                    var i = 0
                    while (i < argb.size) {
                        if ((argb[i] ushr 24) > 0) fc++
                        i += 16
                    }
                    flattenCount = fc
                    // Probe v2: flatten ONLY this stroke's cel; watch GL errors
                    // and whether the spec list points at this very surface.
                    GLES30.glGetError()
                    val single = renderFrameToArgb(
                        listOf(LayerDrawSpec(celId, 1f, 0)),
                    )
                    var sc = 0
                    for (px in single) if ((px ushr 24) > 0) sc++
                    val err = GLES30.glGetError()
                    val specDesc = specs.joinToString(",") {
                        "${it.surfaceId}:${it.opacity}:${it.blendOrdinal}:${it.tintStrength}"
                    }
                    probeDetail = "specs[$specDesc] single=$sc err=$err" +
                        " identity=${surfaces[celId] === cel} surfaces=${surfaces.size}"
                }
                val stats = StrokeStats(
                    dabCount = dabIndex,
                    dirtyX = topRect.x, dirtyY = topRect.y,
                    dirtyW = topRect.w, dirtyH = topRect.h,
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
        strokeCel = null
        strokeCelId = -1L
        strokeBrush = null
        strokeBeforeFull = null
        strokePixels = null
        radiusGuard = null
        dabIndex = 0
    }

    /** Copies the [rect] region (GL bottom-up coords) out of a full-cel pixel buffer. */
    private fun sliceRect(full: ByteBuffer, rect: IntRect): ByteBuffer {
        val rowBytes = canvasWidth * 4
        val out = ByteBuffer.allocateDirect(rect.w * rect.h * 4)
        val src = full.duplicate()
        for (row in 0 until rect.h) {
            src.position((rect.y + row) * rowBytes + rect.x * 4)
            val chunk = ByteArray(rect.w * 4)
            src.get(chunk)
            out.put(chunk)
        }
        out.position(0)
        return out
    }

    /**
     * Flood-fills the connected region at canvas pixel ([x], [y]) on the cel
     * [surfaceId] with [color], matching the seed colour within [tolerance] (0..255 per
     * channel). The fill runs on the cel's OWN pixels (not the composite), reads them
     * back, fills via the pure [FloodFill], writes only the changed rows back, and
     * registers an undoable command. GL thread only. Returns true if anything changed.
     */
    fun floodFill(surfaceId: Long, x: Int, y: Int, color: RgbaColor, tolerance: Int = 24): Boolean {
        if (x < 0 || y < 0 || x >= canvasWidth || y >= canvasHeight) return false
        val cel = getOrCreateSurface(surfaceId)

        // Read the whole cel as top-down ARGB (fill needs global connectivity).
        val buffer = cel.readPixels(0, 0, canvasWidth, canvasHeight)
        val argb = IntArray(canvasWidth * canvasHeight)
        PixelConvert.rgbaBottomUpToArgbTopDown(buffer, canvasWidth, canvasHeight, argb)

        val result = FloodFill.fill(argb, canvasWidth, canvasHeight, x, y, color.toArgb(), tolerance)
        val rect = result.dirtyRect() ?: return false

        // Snapshot BEFORE within the dirty rect (GL coords) for undo.
        val glRect = topToGlRect(rect)
        val before = cel.readPixels(glRect.x, glRect.y, glRect.w, glRect.h)

        // Upload only the changed rectangle back to the cel.
        uploadArgbRegion(cel, argb, rect)

        val after = cel.readPixels(glRect.x, glRect.y, glRect.w, glRect.h)
        undoStack.pushAlreadyApplied(
            StrokeCommand(StrokeSnapshot(surfaceId, glRect, before, after), restore = ::restorePixels, label = "Fill"),
        )
        onHistoryChanged?.invoke()
        return true
    }

    /** Uploads the [rect] sub-region of a top-down ARGB array into [cel] (RGBA, bottom-up). */
    private fun uploadArgbRegion(cel: GlSurface, argb: IntArray, rect: IntRect) {
        val region = IntArray(rect.w * rect.h)
        for (row in 0 until rect.h) {
            val srcBase = (rect.y + row) * canvasWidth + rect.x
            System.arraycopy(argb, srcBase, region, row * rect.w, rect.w)
        }
        val buffer = PixelConvert.argbTopDownToRgbaBottomUp(region, rect.w, rect.h)
        // Place at GL bottom-left origin matching topToGlRect.
        cel.writePixels(rect.x, canvasHeight - rect.bottom, rect.w, rect.h, buffer)
    }

    /** Restores a snapshot block to a cel surface (used by undo/redo). GL thread only. */
    private fun restorePixels(surfaceId: Long, rect: IntRect, pixels: ByteBuffer) {        val surf = surfaces[surfaceId] ?: return
        surf.writePixels(rect.x, rect.y, rect.w, rect.h, pixels)
        onHistoryChanged?.invoke()
    }

    /** Converts a top-left-origin rect into GL's bottom-left-origin pixel space. */
    private fun topToGlRect(r: IntRect): IntRect =
        IntRect(r.x, canvasHeight - r.bottom, r.w, r.h)

    private fun addDabs(dabs: List<Dab>) {
        if (dabs.isEmpty()) return
        val brush = strokeBrush ?: return
        val cel = strokeCel ?: return
        val px = strokePixels ?: return
        // Brush Engine V2 radius continuity guard: no implausible size jumps.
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
        for (d in guarded) dirty.addCircle(d.center.x, d.center.y, d.size)
        CpuBrush.stamp(px, canvasWidth, canvasHeight, brush, strokeColor, guarded)
        uploadStrokeDirty(cel)
    }

    /** Uploads the stroke's accumulated dirty region from the CPU working copy. */
    private fun uploadStrokeDirty(cel: GlSurface) {
        val px = strokePixels ?: return
        val rect = dirty.toIntRect(canvasWidth, canvasHeight, padding = 2) ?: return
        val buf = ByteBuffer.allocateDirect(rect.w * rect.h * 4)
            .order(java.nio.ByteOrder.nativeOrder())
        for (row in 0 until rect.h) {
            // writePixels expects GL bottom-up rows: emit the rect bottom-first.
            val srcY = rect.y + (rect.h - 1 - row)
            var src = srcY * canvasWidth + rect.x
            for (i in 0 until rect.w) {
                val c = px[src]
                buf.put(((c shr 16) and 0xFF).toByte())
                buf.put(((c shr 8) and 0xFF).toByte())
                buf.put((c and 0xFF).toByte())
                buf.put(((c shr 24) and 0xFF).toByte())
                src++
            }
        }
        buf.position(0)
        cel.writePixels(rect.x, canvasHeight - rect.bottom, rect.w, rect.h, buf)
    }

    // ---- Undo / redo --------------------------------------------------------

    fun undo(): Boolean {
        val ok = undoStack.undo()
        if (ok) onHistoryChanged?.invoke()
        return ok
    }

    fun redo(): Boolean {
        val ok = undoStack.redo()
        if (ok) onHistoryChanged?.invoke()
        return ok
    }

    val canUndo: Boolean get() = undoStack.canUndo
    val canRedo: Boolean get() = undoStack.canRedo

    // ---- Persistence --------------------------------------------------------

    /**
     * A [ProjectPackage.CelImageIO] bound to this engine's surfaces. Use with
     * [com.foggerz.core.model.ProjectPackage.write] / `read` on the GL thread to save or
     * load cel pixels. On decode, surfaces are created on demand so loading also restores
     * the GPU state for every cel referenced by the document.
     */
    fun celImageIO(): ProjectPackage.CelImageIO = GlCelImageIO(
        width = canvasWidth,
        height = canvasHeight,
        surfaceFor = { id -> surfaces[id] },
        ensureSurface = { id -> getOrCreateSurface(id) },
    )

    /** Discards all GPU surfaces and clears history — call before loading a project. */
    fun resetForLoad() {
        // Cancel any in-progress stroke.
        activeStroke = null
        strokeCel = null
        strokeCelId = -1L
        strokeBrush = null
        strokeBeforeFull = null
        strokePixels = null
        surfaces.values.forEach { it.release() }
        surfaces.clear()
        undoStack.clear()
        canUndoRedoChanged()
    }

    private fun canUndoRedoChanged() {
        onHistoryChanged?.invoke()
    }

    /** True while a stroke is in progress (used to decide whether to build a preview). */
    val isStroking: Boolean get() = activeStroke != null

    // ---- Compositing --------------------------------------------------------

    /**
     * UI-thread-friendly description of one layer to composite: only surface ids and
     * blend params (no GL handles). Resolved to real surfaces on the GL thread.
     */
    data class LayerDrawSpec(
        val surfaceId: Long,
        val opacity: Float,
        val blendOrdinal: Int,
        /** Onion-skin tint RGB (0..1 each); ignored when [tintStrength] is 0. */
        val tintR: Float = 0f,
        val tintG: Float = 0f,
        val tintB: Float = 0f,
        /** 0 = normal layer, >0 = onion-skin ghost tinted toward (tintR,tintG,tintB). */
        val tintStrength: Float = 0f,
    )

    /**
     * Flattens the given spec list (resolving/creating surfaces) and presents it under
     * the viewport transform described by [invCoeffs] (packed inverse view→canvas affine
     * from `ViewportTransform.inverseCoeffs()`).
     */
    fun composeAndPresent(
        specs: List<LayerDrawSpec>,
        screenW: Int,
        screenH: Int,
        showChecker: Boolean,
        invCoeffs: FloatArray,
    ) {
        // Strokes stamp directly onto their cel, so the draw list is presented
        // as-is — no wet-stroke preview substitution.
        val draws = specs.map { spec ->
            val surf = getOrCreateSurface(spec.surfaceId)
            Compositor.LayerDraw(
                surf, spec.opacity, spec.blendOrdinal,
                spec.tintR, spec.tintG, spec.tintB, spec.tintStrength,
            )
        }
        val flat = compositor.flatten(draws)
        compositor.present(flat, screenW, screenH, showChecker, invCoeffs)
    }

    /**
     * Flattens [specs] off-screen (no viewport transform, no checkerboard) and reads the
     * result back as a top-down ARGB int array — the pixel source for exporting a single
     * timeline frame to PNG / GIF / video. GL thread only.
     */
    fun renderFrameToArgb(specs: List<LayerDrawSpec>): IntArray {
        val draws = specs.map { spec ->
            Compositor.LayerDraw(
                getOrCreateSurface(spec.surfaceId), spec.opacity, spec.blendOrdinal,
                spec.tintR, spec.tintG, spec.tintB, spec.tintStrength,
            )
        }
        val flat = compositor.flatten(draws)
        val buffer = flat.readPixels(0, 0, canvasWidth, canvasHeight)
        val out = IntArray(canvasWidth * canvasHeight)
        PixelConvert.rgbaBottomUpToArgbTopDown(buffer, canvasWidth, canvasHeight, out)
        return out
    }

    /**
     * Eyedropper: flattens [specs] and samples the composited colour at canvas pixel
     * ([x], [y]), averaging an odd `2*radius+1` neighbourhood for a steady reading.
     * Returns `null` if the point is off-canvas or only transparent pixels were found.
     * GL thread only.
     *
     * Only the small region around the point is read back (not the whole canvas), so this
     * is cheap even on large documents.
     */
    fun sampleColorAt(
        specs: List<LayerDrawSpec>,
        x: Int,
        y: Int,
        radius: Int = 2,
    ): RgbaColor? {
        if (x < 0 || y < 0 || x >= canvasWidth || y >= canvasHeight) return null
        val draws = specs.map { spec ->
            Compositor.LayerDraw(
                getOrCreateSurface(spec.surfaceId), spec.opacity, spec.blendOrdinal,
                spec.tintR, spec.tintG, spec.tintB, spec.tintStrength,
            )
        }
        val flat = compositor.flatten(draws)

        // Read a clamped region around the point. GL is bottom-up, so flip y.
        val r = radius.coerceIn(0, 16)
        val x0 = (x - r).coerceIn(0, canvasWidth - 1)
        val y0 = (y - r).coerceIn(0, canvasHeight - 1)
        val x1 = (x + r).coerceIn(0, canvasWidth - 1)
        val y1 = (y + r).coerceIn(0, canvasHeight - 1)
        val rw = x1 - x0 + 1
        val rh = y1 - y0 + 1
        val glY = canvasHeight - (y1 + 1) // bottom-left origin of the region
        val buffer = flat.readPixels(x0, glY, rw, rh)
        val region = IntArray(rw * rh)
        PixelConvert.rgbaBottomUpToArgbTopDown(buffer, rw, rh, region)

        // Sample at the point's position within the region.
        return ColorSampler.sampleAverage(region, rw, rh, x - x0, y - y0, radius = r)
    }

    // ---- GL context-loss recovery ------------------------------------------

    /**
     * Reads every live surface's pixels into [store] (top-down ARGB). Call before the GL
     * context may be lost (e.g. on pause) so artwork can be restored if it is destroyed.
     * GL thread only. Returns the number of surfaces backed up.
     */
    fun backupSurfaces(store: SurfaceBackupStore): Int {
        var count = 0
        for ((id, surf) in surfaces) {
            val buffer = surf.readPixels(0, 0, canvasWidth, canvasHeight)
            val argb = IntArray(canvasWidth * canvasHeight)
            PixelConvert.rgbaBottomUpToArgbTopDown(buffer, canvasWidth, canvasHeight, argb)
            store.put(id, canvasWidth, canvasHeight, argb)
            count++
        }
        return count
    }

    /**
     * Re-uploads all snapshots from [store] into freshly-created GL surfaces. Called on a
     * brand-new engine after the EGL context is recreated, restoring artwork that the
     * destroyed context lost. Snapshots whose dimensions differ from this canvas are
     * uploaded into the overlapping top-left region. GL thread only. Returns the count.
     */
    fun restoreSurfaces(store: SurfaceBackupStore): Int {
        var count = 0
        for (id in store.surfaceIds) {
            val snap = store.get(id) ?: continue
            val surf = getOrCreateSurface(id)
            surf.clear(0f, 0f, 0f, 0f)
            val w = snap.width.coerceAtMost(canvasWidth)
            val h = snap.height.coerceAtMost(canvasHeight)
            if (w <= 0 || h <= 0) continue
            // If the snapshot matches the canvas, upload directly; otherwise crop rows.
            val argb = if (snap.width == canvasWidth && snap.height == canvasHeight) {
                snap.argb
            } else {
                IntArray(w * h).also { cropped ->
                    for (y in 0 until h) System.arraycopy(snap.argb, y * snap.width, cropped, y * w, w)
                }
            }
            val buffer = PixelConvert.argbTopDownToRgbaBottomUp(argb, w, h)
            // Bottom-up upload: place at GL y-origin so the (cropped) image sits top-left.
            surf.writePixels(0, canvasHeight - h, w, h, buffer)
            count++
        }
        return count
    }

    /** True if no GL surfaces exist yet (e.g. a freshly recreated engine). */
    val hasNoSurfaces: Boolean get() = surfaces.isEmpty()

    fun release() {
        surfaces.values.forEach { it.release() }
        surfaces.clear()
        brushRenderer.release()
        compositor.release()
    }
}
