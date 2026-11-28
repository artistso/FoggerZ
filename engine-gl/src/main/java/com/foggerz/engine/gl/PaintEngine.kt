package com.foggerz.engine.gl

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.foggerz.core.common.DirtyRegion
import com.foggerz.core.common.FloodFill
import com.foggerz.core.common.IntRect
import com.foggerz.core.common.UndoStack
import com.foggerz.core.common.Vec2
import com.foggerz.core.model.Brush
import com.foggerz.core.model.BrushKind
import com.foggerz.core.model.ColorSampler
import com.foggerz.core.model.ProjectPackage
import com.foggerz.core.model.RgbaColor
import java.io.ByteArrayOutputStream

/**
 * Bridges GPU [GlSurface] textures and PNG bytes for `.foggerz` package save/load.
 */
class GlCelImageIO(
    private val engine: PaintEngine,
) : ProjectPackage.CelImageIO {

    override fun encode(surfaceId: Long): ByteArray? {
        val surface = engine.findSurface(surfaceId) ?: return null
        val rgba = surface.readPixels()
        val argb = PixelConvert.rgbaBottomUpToArgbTopDown(rgba, surface.width, surface.height)
        val bmp = Bitmap.createBitmap(argb, surface.width, surface.height, Bitmap.Config.ARGB_8888)
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        bmp.recycle()
        return out.toByteArray()
    }

    override fun decode(surfaceId: Long, bytes: ByteArray) {
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return
        val w = bmp.width
        val h = bmp.height
        val argb = IntArray(w * h)
        bmp.getPixels(argb, 0, w, 0, 0, w, h)
        bmp.recycle()
        val surface = engine.getOrCreateSurface(surfaceId)
        val rgba = PixelConvert.argbTopDownToRgbaBottomUp(argb, w, h)
        val writeW = w.coerceAtMost(surface.width)
        val writeH = h.coerceAtMost(surface.height)
        surface.writePixels(IntRect(0, 0, writeW, writeH), rgba)
    }
}

/**
 * OpenGL ES 3.0 paint engine managing cel surfaces, stroke scratch/preview compositing,
 * dirty-region undo snapshots, eyedropper sampling, flood-fill, and offscreen export rendering.
 *
 * All methods must be invoked on the GL thread.
 */
class PaintEngine(
    context: Context,
    var canvasWidth: Int,
    var canvasHeight: Int,
    var onHistoryChanged: ((canUndo: Boolean, canRedo: Boolean) -> Unit)? = null,
) {
    private val brushRenderer = BrushRenderer(context)
    private val compositor = Compositor(context, canvasWidth, canvasHeight)
    private val strokeProcessor = StrokeProcessor()
    private val dirtyRegion = DirtyRegion()
    val undoStack = UndoStack()

    private val surfaces = HashMap<Long, GlSurface>()
    private var strokeScratch = GlSurface(canvasWidth, canvasHeight)
    private var strokePreview = GlSurface(canvasWidth, canvasHeight)

    private var activeStrokeSurfaceId: Long? = null
    private var activeBrush: Brush? = null
    private var activeColor: RgbaColor = RgbaColor.BLACK

    fun findSurface(id: Long): GlSurface? = surfaces[id]

    fun getOrCreateSurface(id: Long): GlSurface =
        surfaces.getOrPut(id) { GlSurface(canvasWidth, canvasHeight) }

    fun resizeCanvas(width: Int, height: Int) {
        if (width == canvasWidth && height == canvasHeight) return
        canvasWidth = width
        canvasHeight = height
        compositor.ensureSize(width, height)
        strokeScratch.release()
        strokePreview.release()
        strokeScratch = GlSurface(width, height)
        strokePreview = GlSurface(width, height)
    }

    // ---- Stroke lifecycle ---------------------------------------------------

    fun beginStroke(surfaceId: Long, brush: Brush, color: RgbaColor, pos: Vec2, pressure: Float) {
        activeStrokeSurfaceId = surfaceId
        activeBrush = brush
        activeColor = color
        dirtyRegion.reset()
        strokeScratch.clear(RgbaColor.TRANSPARENT)

        val dabs = strokeProcessor.beginStroke(brush, pos, pressure)
        stampDabs(brush, color, dabs)
        updatePreview(surfaceId, brush)
    }

    fun extendStroke(pos: Vec2, pressure: Float) {
        val sid = activeStrokeSurfaceId ?: return
        val brush = activeBrush ?: return
        val dabs = strokeProcessor.extendStroke(pos, pressure)
        if (dabs.isNotEmpty()) {
            stampDabs(brush, activeColor, dabs)
            updatePreview(sid, brush)
        }
    }

    fun endStroke() {
        val sid = activeStrokeSurfaceId ?: return
        val brush = activeBrush ?: return
        strokeProcessor.endStroke()

        val cel = getOrCreateSurface(sid)
        val topRect = dirtyRegion.toIntRect(canvasWidth, canvasHeight, padding = 2)
        if (topRect != null) {
            val glRect = topToGlRect(topRect)
            val beforeBytes = cel.readPixels(glRect)
            val isErase = brush.kind == BrushKind.ERASER
            brushRenderer.compositeScratchToCel(cel, strokeScratch, brush.opacity, isErase)
            val afterBytes = cel.readPixels(glRect)

            val cmd = StrokeCommand(
                label = brush.name,
                before = StrokeSnapshot(sid, glRect, beforeBytes),
                after = StrokeSnapshot(sid, glRect, afterBytes),
                restore = { snap ->
                    getOrCreateSurface(snap.surfaceId).writePixels(snap.glRect, snap.rgbaBytes)
                },
            )
            undoStack.pushAlreadyApplied(cmd)
            notifyHistory()
        }

        activeStrokeSurfaceId = null
        activeBrush = null
        dirtyRegion.reset()
    }

    fun cancelStroke() {
        strokeProcessor.endStroke()
        activeStrokeSurfaceId = null
        activeBrush = null
        dirtyRegion.reset()
    }

    private fun stampDabs(brush: Brush, color: RgbaColor, dabs: List<Dab>) {
        if (dabs.isEmpty()) return
        for (d in dabs) {
            dirtyRegion.addCircle(d.center.x, d.center.y, d.size)
        }
        val paintColor = if (brush.kind == BrushKind.ERASER) RgbaColor.WHITE else color
        brushRenderer.stampToScratch(strokeScratch, brush, paintColor, dabs, brush.buildUp)
    }

    private fun updatePreview(surfaceId: Long, brush: Brush) {
        val cel = getOrCreateSurface(surfaceId)
        brushRenderer.blit(strokePreview, cel)
        val isErase = brush.kind == BrushKind.ERASER
        brushRenderer.compositeScratchToCel(strokePreview, strokeScratch, brush.opacity, isErase)
    }

    // ---- Undo / Redo --------------------------------------------------------

    fun undo(): Boolean {
        val ok = undoStack.undo()
        if (ok) notifyHistory()
        return ok
    }

    fun redo(): Boolean {
        val ok = undoStack.redo()
        if (ok) notifyHistory()
        return ok
    }

    private fun notifyHistory() {
        onHistoryChanged?.invoke(undoStack.canUndo, undoStack.canRedo)
    }

    // ---- Surface cloning & clearing -----------------------------------------

    fun cloneSurface(srcSurfaceId: Long, dstSurfaceId: Long) {
        val src = getOrCreateSurface(srcSurfaceId)
        val dst = getOrCreateSurface(dstSurfaceId)
        brushRenderer.blit(dst, src)
    }

    fun clearSurface(surfaceId: Long) {
        val cel = getOrCreateSurface(surfaceId)
        val glRect = IntRect(0, 0, canvasWidth, canvasHeight)
        val beforeBytes = cel.readPixels(glRect)
        cel.clear(RgbaColor.TRANSPARENT)
        val afterBytes = cel.readPixels(glRect)
        undoStack.pushAlreadyApplied(
            StrokeCommand(
                label = "Clear Cel",
                before = StrokeSnapshot(surfaceId, glRect, beforeBytes),
                after = StrokeSnapshot(surfaceId, glRect, afterBytes),
                restore = { snap ->
                    getOrCreateSurface(snap.surfaceId).writePixels(snap.glRect, snap.rgbaBytes)
                },
            ),
        )
        notifyHistory()
    }

    // ---- Eyedropper & Flood-Fill --------------------------------------------

    fun sampleColorAt(
        specs: List<LayerDrawSpec>,
        backgroundColor: RgbaColor,
        x: Int,
        y: Int,
        radius: Int = 1,
    ): RgbaColor? {
        if (x < 0 || y < 0 || x >= canvasWidth || y >= canvasHeight) return null
        val flattened = flattenSpecs(specs, backgroundColor)
        val r = radius.coerceAtLeast(0)
        val x0 = (x - r).coerceIn(0, canvasWidth - 1)
        val y0 = (y - r).coerceIn(0, canvasHeight - 1)
        val x1 = (x + r).coerceIn(0, canvasWidth - 1)
        val y1 = (y + r).coerceIn(0, canvasHeight - 1)
        val topRect = IntRect(x0, y0, x1 - x0 + 1, y1 - y0 + 1)
        val glRect = topToGlRect(topRect)
        val rgba = flattened.readPixels(glRect)
        val argb = PixelConvert.rgbaBottomUpToArgbTopDown(rgba, topRect.w, topRect.h)
        return ColorSampler.sampleAverage(
            argb = argb,
            width = topRect.w,
            height = topRect.h,
            x = x - x0,
            y = y - y0,
            radius = r,
        )
    }

    fun floodFill(
        surfaceId: Long,
        x: Int,
        y: Int,
        fillColor: RgbaColor,
        tolerance: Int = 16,
    ): Boolean {
        if (x < 0 || y < 0 || x >= canvasWidth || y >= canvasHeight) return false
        val cel = getOrCreateSurface(surfaceId)
        val fullGl = IntRect(0, 0, canvasWidth, canvasHeight)
        val rgbaFull = cel.readPixels(fullGl)
        val argb = PixelConvert.rgbaBottomUpToArgbTopDown(rgbaFull, canvasWidth, canvasHeight)

        val res = FloodFill.fill(
            argb = argb,
            width = canvasWidth,
            height = canvasHeight,
            seedX = x,
            seedY = y,
            fillArgb = fillColor.toArgb(),
            tolerance = tolerance,
        )
        val topDirty = res.dirtyRect() ?: return false
        val glDirty = topToGlRect(topDirty)

        val beforeBytes = cel.readPixels(glDirty)
        // Extract dirty slice from top-down argb
        val sliceArgb = IntArray(topDirty.w * topDirty.h)
        for (row in 0 until topDirty.h) {
            System.arraycopy(
                argb,
                (topDirty.y + row) * canvasWidth + topDirty.x,
                sliceArgb,
                row * topDirty.w,
                topDirty.w,
            )
        }
        val afterBytes = PixelConvert.argbTopDownToRgbaBottomUp(sliceArgb, topDirty.w, topDirty.h)
        cel.writePixels(glDirty, afterBytes)

        undoStack.pushAlreadyApplied(
            StrokeCommand(
                label = "Flood Fill",
                before = StrokeSnapshot(surfaceId, glDirty, beforeBytes),
                after = StrokeSnapshot(surfaceId, glDirty, afterBytes),
                restore = { snap ->
                    getOrCreateSurface(snap.surfaceId).writePixels(snap.glRect, snap.rgbaBytes)
                },
            ),
        )
        notifyHistory()
        return true
    }

    // ---- Rendering & Export -------------------------------------------------

    fun composeAndPresent(
        specs: List<LayerDrawSpec>,
        backgroundColor: RgbaColor,
        screenW: Int,
        screenH: Int,
        invCoeffs: FloatArray,
        showChecker: Boolean,
    ) {
        val flattened = flattenSpecs(specs, backgroundColor)
        compositor.present(flattened, screenW, screenH, invCoeffs, showChecker)
    }

    /**
     * Flattens [specs] off-screen over [backgroundColor] and returns a top-down ARGB
     * pixel array of size `canvasWidth * canvasHeight`.
     */
    fun renderFrameToArgb(specs: List<LayerDrawSpec>, backgroundColor: RgbaColor): IntArray {
        val flattened = flattenSpecs(specs, backgroundColor)
        val rgba = flattened.readPixels()
        return PixelConvert.rgbaBottomUpToArgbTopDown(rgba, canvasWidth, canvasHeight)
    }

    private fun flattenSpecs(specs: List<LayerDrawSpec>, backgroundColor: RgbaColor): GlSurface {
        val activeSid = activeStrokeSurfaceId
        val draws = specs.map { spec ->
            val surf = if (activeSid != null && spec.surfaceId == activeSid && spec.tintStrength == 0f) {
                strokePreview
            } else {
                getOrCreateSurface(spec.surfaceId)
            }
            Compositor.LayerDraw(
                surface = surf,
                opacity = spec.opacity,
                blendMode = spec.blendMode,
                tint = spec.tint,
                tintStrength = spec.tintStrength,
            )
        }
        return compositor.flatten(draws, backgroundColor)
    }

    // ---- Persistence & Context-loss backup ----------------------------------

    fun celImageIO(): ProjectPackage.CelImageIO = GlCelImageIO(this)

    fun resetForLoad(newWidth: Int, newHeight: Int) {
        cancelStroke()
        surfaces.values.forEach { it.release() }
        surfaces.clear()
        undoStack.clear()
        notifyHistory()
        resizeCanvas(newWidth, newHeight)
    }

    fun backupSurfaces(store: SurfaceBackupStore) {
        store.clear()
        for ((id, surface) in surfaces) {
            val rgba = surface.readPixels()
            val argb = PixelConvert.rgbaBottomUpToArgbTopDown(rgba, surface.width, surface.height)
            store.put(id, surface.width, surface.height, argb)
        }
    }

    fun restoreSurfaces(store: SurfaceBackupStore) {
        for ((id, entry) in store.entries()) {
            if (entry.width != canvasWidth || entry.height != canvasHeight) {
                resizeCanvas(entry.width, entry.height)
            }
            val surf = getOrCreateSurface(id)
            val rgba = PixelConvert.argbTopDownToRgbaBottomUp(entry.argb, entry.width, entry.height)
            surf.writePixels(IntRect(0, 0, entry.width, entry.height), rgba)
        }
    }

    fun topToGlRect(topRect: IntRect): IntRect = IntRect(
        x = topRect.x,
        y = (canvasHeight - topRect.y - topRect.h).coerceIn(0, canvasHeight),
        w = topRect.w,
        h = topRect.h,
    )

    fun release() {
        surfaces.values.forEach { it.release() }
        surfaces.clear()
        strokeScratch.release()
        strokePreview.release()
        compositor.release()
        brushRenderer.release()
    }
}
