package com.foggerz.feature.canvas

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import android.view.MotionEvent
import android.view.View
import com.foggerz.core.common.CanvasShape
import com.foggerz.core.common.CanvasShapeGeometry
import com.foggerz.core.common.Vec2
import com.foggerz.core.common.ViewportTransform
import com.foggerz.core.common.lerp
import com.foggerz.core.model.Brush
import com.foggerz.core.model.ExportPlanner
import com.foggerz.core.model.Project
import com.foggerz.core.model.ProjectPackage
import com.foggerz.core.model.RgbaColor
import com.foggerz.engine.gl.InputSample
import com.foggerz.engine.gl.PaintEngine
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream

/**
 * The drawing surface — CPU-presented since the 2026-12-01 overhaul.
 *
 * Previously a GLSurfaceView hosting the GL paint engine; that presentation
 * chain (GPU surfaces → shader flatten → present) proved unreliable on device
 * across builds #13–#18 while the CPU stroke path was proven correct by every
 * probe. This view keeps the exact touch arbitration, viewport and public API
 * the studio was built against, but the backing store is [CpuPaintEngine]:
 * cels are CPU pixel arrays, drawn here as bitmaps under the viewport matrix.
 * What is stamped is what is drawn — there is no second compositing path for
 * screen, probe and export to disagree about.
 */
/** The LINE orb's drawing modes: freehand pen, or a shape committed on release. */
enum class ShapeMode { FREE, LINE, RECT, ELLIPSE }

/** InkFrame SELECT marquee kinds. */
enum class SelectTool { NONE, RECT, LASSO }

/** InkFrame's paper colour (#fff0f3). */
const val DEFAULT_PAPER: Int = 0xFFFFF0F3.toInt()

/** Room kept around the fitted paper for the frame glass (14) + brackets (12). */
const val FRAME_MARGIN_DP = 28f

/** How long a stroke must rest at its end before QuickShape snaps it. */
const val QUICKSHAPE_HOLD_MS = 450L

@SuppressLint("ViewConstructor")
class CanvasView(
    context: Context,
    canvasWidth: Int,
    canvasHeight: Int,
    private val sceneProvider: () -> List<PaintEngine.LayerDrawSpec>,
    private val strokeConfig: () -> StrokeConfig,
    private val onEngineReady: (CpuPaintEngine) -> Unit,
) : View(context) {

    /** What to draw with right now and where (the active cel's surface). */
    data class StrokeConfig(val targetSurfaceId: Long, val brush: Brush, val color: RgbaColor)

    /** The CPU paint engine backing this view (cel store, strokes, undo). */
    val engine: CpuPaintEngine = CpuPaintEngine(canvasWidth, canvasHeight)

    init {
        onEngineReady(engine)
    }

    /** Kept for API parity with the GL era; CPU presentation has no context to lose. */
    var onContextRestored: (() -> Unit)? = null

    /** When true, a single-finger tap samples a colour instead of drawing (eyedropper). */
    @Volatile var eyedropperActive: Boolean = false

    /** When true, a single-finger tap flood-fills instead of drawing (bucket). */
    @Volatile var fillActive: Boolean = false

    /** Invoked (main thread) after a fill; arg = whether anything changed. */
    var onFilled: ((Boolean) -> Unit)? = null

    /** Flood-fills the active cel at a view-space point with the current stroke colour. */
    private fun floodFillAtView(vx: Float, vy: Float) {
        val cfg = strokeConfig()
        val canvas = toCanvas(vx, vy)
        val changed = engine.floodFill(
            cfg.targetSurfaceId, canvas.x.toInt(), canvas.y.toInt(), cfg.color,
        )
        onFilled?.invoke(changed)
        invalidate()
    }

    /**
     * Invoked (on the main thread) when the eyedropper samples a colour. `null` means the
     * tap hit a transparent / off-canvas area.
     */
    var onColorSampled: ((RgbaColor?) -> Unit)? = null

    /** Samples the composited colour at a view-space point and reports it via [onColorSampled]. */
    private fun sampleColorAtView(vx: Float, vy: Float) {
        val canvas = toCanvas(vx, vy)
        val sampled = engine.sampleColorAt(
            sceneProvider(), canvas.x.toInt(), canvas.y.toInt(),
        )
        onColorSampled?.invoke(sampled)
        invalidate()
    }

    fun setShowChecker(show: Boolean) {
        showChecker = show
        invalidate()
    }

    private var showChecker: Boolean = true

    /** Runs [block] against the engine immediately (main thread; no GL queue anymore). */
    fun runOnEngine(block: (CpuPaintEngine) -> Unit) {
        block(engine)
        invalidate()
    }

    /** Requests an undo. */
    fun undo() {
        engine.undo()
        invalidate()
    }

    /** Requests a redo. */
    fun redo() {
        engine.redo()
        invalidate()
    }

    /** Redraw request (GL-era name kept for the studio's call sites). */
    fun requestRender() {
        invalidate()
    }

    /**
     * Lifecycle parity with the GL era: the CPU store IS the artwork, so there
     * is no context to back up or restore — pausing cannot lose a stroke.
     */
    fun onPause() {
        // No-op by design (see class doc).
    }

    /** Lifecycle parity: just redraw. */
    fun onResume() {
        invalidate()
    }

    // --- Presentation ---------------------------------------------------------

    /** Cel bitmap cache: surfaceId -> (engine cel version, bitmap). */
    private val bitmapCache = HashMap<Long, Pair<Int, Bitmap>>()

    private val layerPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    private val checkerPaint: Paint by lazy {
        val tile = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        val c = Canvas(tile)
        val p = Paint()
        p.color = Color.rgb(204, 204, 204)
        c.drawRect(0f, 0f, 32f, 32f, p)
        p.color = Color.rgb(235, 235, 235)
        c.drawRect(0f, 0f, 16f, 16f, p)
        c.drawRect(16f, 16f, 32f, 32f, p)
        Paint().apply {
            shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        }
    }

    /** InkFrame paper (#fff0f3 by default); shown whenever the checker is off. */
    private val paperPaint = Paint().apply { color = DEFAULT_PAPER }

    /** Sets the paper colour (ARGB) drawn under the cels when the checker is off. */
    fun setPaperColor(argb: Int) {
        paperPaint.color = argb or (0xFF shl 24)
        invalidate()
    }

    val paperColor: Int get() = paperPaint.color

    private fun celBitmap(surfaceId: Long): Bitmap? {
        val px = engine.pixelsOrNull(surfaceId) ?: return null
        val version = engine.celVersion(surfaceId)
        val cached = bitmapCache[surfaceId]
        if (cached != null && cached.first == version) return cached.second
        val bmp = cached?.second
            ?: Bitmap.createBitmap(canvasW.toInt(), canvasH.toInt(), Bitmap.Config.ARGB_8888)
        bmp.setPixels(px, 0, canvasW.toInt(), 0, 0, canvasW.toInt(), canvasH.toInt())
        bitmapCache[surfaceId] = version to bmp
        return bmp
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val m = Matrix()
        m.setValues(
            floatArrayOf(
                viewport.ax, -viewport.ay, viewport.bx,
                viewport.ay, viewport.ax, viewport.by,
                0f, 0f, 1f,
            ),
        )
        canvas.save()
        canvas.concat(m)
        drawFrameGlass(canvas)
        // Paper area: InkFrame paper (or the checker) under the cels, clipped
        // to the paper's 16 dp rounded corners (or the circle).
        if (canvasShape == CanvasShape.CIRCLE) {
            val clip = Path()
            clip.addCircle(canvasW / 2f, canvasH / 2f, minOf(canvasW, canvasH) / 2f, Path.Direction.CW)
            canvas.clipPath(clip)
        } else {
            val r = 16f * resources.displayMetrics.density / viewport.scale.coerceAtLeast(0.01f)
            val clip = Path()
            clip.addRoundRect(0f, 0f, canvasW, canvasH, r, r, Path.Direction.CW)
            canvas.clipPath(clip)
        }
        canvas.drawRect(0f, 0f, canvasW, canvasH, if (showChecker) checkerPaint else paperPaint)
        val cmp = compareSceneProvider
        if (compareActive && cmp != null) {
            // Compare: left of the sweep = without the top layer, right = full frame.
            val split = (compareX.coerceIn(0f, 1f) * canvasW)
            canvas.save(); canvas.clipRect(0f, 0f, split, canvasH); drawSpecs(canvas, cmp()); canvas.restore()
            canvas.save(); canvas.clipRect(split, 0f, canvasW, canvasH); drawSpecs(canvas, sceneProvider()); canvas.restore()
            overlayPaint.style = Paint.Style.STROKE
            overlayPaint.color = Color.WHITE
            overlayPaint.strokeWidth = 2f / viewport.scale.coerceAtLeast(0.01f)
            canvas.drawLine(split, 0f, split, canvasH, overlayPaint)
        } else {
            drawSpecs(canvas, sceneProvider())
        }
        drawToolOverlays(canvas)
        canvas.restore()
        drawLens(canvas)
    }

    private fun drawSpecs(canvas: Canvas, specs: List<PaintEngine.LayerDrawSpec>) {
        for (spec in specs) {
            val bmp = celBitmap(spec.surfaceId) ?: continue
            layerPaint.reset()
            layerPaint.isFilterBitmap = true
            layerPaint.alpha = (spec.opacity.coerceIn(0f, 1f) * 255f).toInt()
            layerPaint.xfermode = when (spec.blendOrdinal) {
                1 -> PorterDuffXfermode(PorterDuff.Mode.MULTIPLY)
                2 -> PorterDuffXfermode(PorterDuff.Mode.SCREEN)
                4 -> PorterDuffXfermode(PorterDuff.Mode.ADD)
                5 -> PorterDuffXfermode(PorterDuff.Mode.DARKEN)
                6 -> PorterDuffXfermode(PorterDuff.Mode.LIGHTEN)
                else -> null // NORMAL; OVERLAY/DIFFERENCE present as NORMAL on screen
            }
            if (spec.tintStrength > 0f) {
                val tint = Color.rgb(
                    (spec.tintR.coerceIn(0f, 1f) * 255f).toInt(),
                    (spec.tintG.coerceIn(0f, 1f) * 255f).toInt(),
                    (spec.tintB.coerceIn(0f, 1f) * 255f).toInt(),
                )
                layerPaint.colorFilter = PorterDuffColorFilter(tint, PorterDuff.Mode.SRC_ATOP)
            }
            canvas.drawBitmap(bmp, 0f, 0f, layerPaint)
        }
    }

    // --- InkFrame frame glass (#frameGlass) + corner brackets ------------------

    /** Frame-glass colours (ARGB) from the theme: glass top/bottom, stroke, bracket. */
    data class FrameStyle(val glassTop: Int, val glassBottom: Int, val stroke: Int, val bracket: Int, val shadow: Int)
    var frameStyle: FrameStyle? = null
        set(value) { field = value; invalidate() }
    /** Zen: thinner frame (web body.zen #frameGlass{padding:8px; radius:18px}). */
    var zen: Boolean = false
        set(value) { field = value; invalidate() }

    private val glassPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glassStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    /** Invoked when the paper's on-screen bounds change (view px): chip/badge placement. */
    var onPaperRect: ((android.graphics.RectF) -> Unit)? = null
    private val lastPaperRect = android.graphics.RectF()

    private fun drawFrameGlass(canvas: Canvas) {
        val st = frameStyle ?: return
        val d = resources.displayMetrics.density
        val sc = viewport.scale.coerceAtLeast(0.01f)
        val pad = (if (zen) 8f else 14f) * d / sc
        val rad = (if (zen) 18f else 30f) * d / sc
        val l = -pad; val t = -pad; val r = canvasW + pad; val b = canvasH + pad
        if (canvasShape == CanvasShape.CIRCLE) {
            val cr = minOf(canvasW, canvasH) / 2f + pad
            glassPaint.shader = null
            glassPaint.color = Color.argb(1, 0, 0, 0)
            glassPaint.setShadowLayer(18f * d / sc, 0f, 9f * d / sc, st.shadow)
            canvas.drawCircle(canvasW / 2f, canvasH / 2f, cr, glassPaint)
            glassPaint.clearShadowLayer()
            glassPaint.color = Color.WHITE
            glassPaint.shader = android.graphics.LinearGradient(l, t, r, b, st.glassTop, st.glassBottom, Shader.TileMode.CLAMP)
            canvas.drawCircle(canvasW / 2f, canvasH / 2f, cr, glassPaint)
            glassStroke.strokeWidth = 1f * d / sc
            glassStroke.color = st.stroke
            canvas.drawCircle(canvasW / 2f, canvasH / 2f, cr, glassStroke)
            return
        }
        // Drop shadow (var(--shadow): 0 14px 50px rgba(20,0,14,.55)).
        glassPaint.shader = null
        // Near-transparent fill: only the shadow shows (a translucent shadow
        // colour keeps its own alpha), so the glass stays light.
        glassPaint.color = Color.argb(1, 0, 0, 0)
        glassPaint.setShadowLayer(25f * d / sc, 0f, 14f * d / sc, st.shadow)
        canvas.drawRoundRect(l, t, r, b, rad, rad, glassPaint)
        glassPaint.clearShadowLayer()
        glassPaint.color = Color.WHITE
        glassPaint.shader = android.graphics.LinearGradient(l, t, r, b, st.glassTop, st.glassBottom, Shader.TileMode.CLAMP)
        canvas.drawRoundRect(l, t, r, b, rad, rad, glassPaint)
        glassPaint.shader = null
        glassStroke.strokeWidth = 1f * d / sc
        glassStroke.color = st.stroke
        canvas.drawRoundRect(l, t, r, b, rad, rad, glassStroke)
        // Corner brackets just outside the glass, and side handles.
        if (!zen) {
            val o = 12f * d / sc
            val len = 26f * d / sc
            glassStroke.color = st.bracket
            glassStroke.strokeWidth = 1.4f * d / sc
            val bl = l - o; val bt = t - o; val br = r + o; val bb = b + o
            canvas.drawLine(bl, bt, bl + len, bt, glassStroke); canvas.drawLine(bl, bt, bl, bt + len, glassStroke)
            canvas.drawLine(br, bt, br - len, bt, glassStroke); canvas.drawLine(br, bt, br, bt + len, glassStroke)
            canvas.drawLine(bl, bb, bl + len, bb, glassStroke); canvas.drawLine(bl, bb, bl, bb - len, glassStroke)
            canvas.drawLine(br, bb, br - len, bb, glassStroke); canvas.drawLine(br, bb, br, bb - len, glassStroke)
            val hw = 8f * d / sc; val hh = 44f * d / sc
            for (x in floatArrayOf(l - hw / 2f, r - hw / 2f)) {
                canvas.drawRoundRect(x, canvasH / 2f - hh / 2f, x + hw, canvasH / 2f + hh / 2f, hw / 2f, hw / 2f, glassStroke)
            }
        }
        // Paper shadow: 0 0 0 1px rgba(20,0,14,.4), 0 18px 60px rgba(20,0,14,.6).
        glassPaint.color = Color.argb(102, 20, 0, 14)
        glassPaint.setShadowLayer(22f * d / sc, 0f, 12f * d / sc, Color.argb(110, 20, 0, 14))
        val pr = 16f * d / sc
        canvas.drawRoundRect(-1f / sc, -1f / sc, canvasW + 1f / sc, canvasH + 1f / sc, pr, pr, glassPaint)
        glassPaint.clearShadowLayer()
        // Report the paper rect in view px.
        val pts = floatArrayOf(0f, 0f, canvasW, canvasH)
        val vm = Matrix()
        vm.setValues(floatArrayOf(viewport.ax, -viewport.ay, viewport.bx, viewport.ay, viewport.ax, viewport.by, 0f, 0f, 1f))
        vm.mapPoints(pts)
        val rect = android.graphics.RectF(minOf(pts[0], pts[2]), minOf(pts[1], pts[3]), maxOf(pts[0], pts[2]), maxOf(pts[1], pts[3]))
        if (rect != lastPaperRect) {
            lastPaperRect.set(rect)
            onPaperRect?.invoke(android.graphics.RectF(rect))
        }
    }

    // --- Compare (Actions ▸ Compare) -------------------------------------------

    /** Draw list WITHOUT the top layer; set by the host. */
    var compareSceneProvider: (() -> List<PaintEngine.LayerDrawSpec>)? = null
    var compareActive: Boolean = false
        set(value) { field = value; if (value) compareX = 0.5f; invalidate() }
    var compareX: Float = 0.5f

    // --- Stylus lens (StylusLensOverlayView port) + diagnostics ----------------

    /** Hovering pen position (view px) or null; drawn as a ring at the brush size. */
    private var lensX = Float.NaN
    private var lensY = Float.NaN
    var lensDiameterCanvasPx: Float = 14f
    private val lensPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    private fun drawLens(canvas: Canvas) {
        if (lensX.isNaN()) return
        val r = (lensDiameterCanvasPx * 0.5f * viewport.scale).coerceAtLeast(3f)
        lensPaint.strokeWidth = 3f
        lensPaint.color = Color.argb(110, 42, 0, 26)
        canvas.drawCircle(lensX, lensY, r, lensPaint)
        lensPaint.strokeWidth = 1.4f
        lensPaint.color = Color.argb(220, 255, 240, 243)
        canvas.drawCircle(lensX, lensY, r, lensPaint)
        canvas.drawLine(lensX - 4f, lensY, lensX + 4f, lensY, lensPaint)
        canvas.drawLine(lensX, lensY - 4f, lensX, lensY + 4f, lensPaint)
    }

    override fun onHoverEvent(event: MotionEvent): Boolean {
        val pen = event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS
        when (event.actionMasked) {
            MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE -> if (pen) {
                lensX = event.x; lensY = event.y
                lastPenSeenMs = event.eventTime
                reportStylus(event, hovering = true)
                invalidate()
            }
            MotionEvent.ACTION_HOVER_EXIT -> { lensX = Float.NaN; lensY = Float.NaN; invalidate() }
        }
        return pen || super.onHoverEvent(event)
    }

    /** One stylus reading for the diagnostics overlay (Actions ▸ Pen). */
    data class StylusReading(
        val tool: String, val pressure: Float, val tiltDeg: Float, val orientationDeg: Float,
        val hovering: Boolean, val buttons: Int, val touchMajorPx: Float, val livePressure: Boolean,
    )
    var onStylusReading: ((StylusReading) -> Unit)? = null

    private fun reportStylus(e: MotionEvent, hovering: Boolean) {
        val cb = onStylusReading ?: return
        val tool = when (e.getToolType(0)) {
            MotionEvent.TOOL_TYPE_STYLUS -> "stylus"
            MotionEvent.TOOL_TYPE_ERASER -> "eraser"
            MotionEvent.TOOL_TYPE_FINGER -> "finger"
            MotionEvent.TOOL_TYPE_MOUSE -> "mouse"
            else -> "unknown"
        }
        cb(
            StylusReading(
                tool, e.getPressure(0),
                Math.toDegrees(e.getAxisValue(MotionEvent.AXIS_TILT, 0).toDouble()).toFloat(),
                Math.toDegrees(e.getOrientation(0).toDouble()).toFloat(),
                hovering, e.buttonState, e.getTouchMajor(0), pressureIsLive,
            ),
        )
    }

    // --- Stylus-only / palm rejection / barrel button --------------------------

    /** Only the pen draws; one finger pans instead. */
    var stylusOnly: Boolean = false
    /** Ignore fat contacts and fingers while a pen is near (web palmReject). */
    var palmReject: Boolean = true
    /** Barrel-button action: PICK samples colour, ERASE erases, OFF ignores. */
    var barrelMode: BarrelMode = BarrelMode.PICK
    /** Invoked when a barrel-button press asks for a temporary eraser stroke. */
    var eraserBrushProvider: (() -> Brush)? = null
    private var lastPenSeenMs = 0L

    /** True when this DOWN must not draw (palm / finger under stylus-only). */
    private fun rejectDown(event: MotionEvent): Boolean {
        val tool = event.getToolType(0)
        val isPen = tool == MotionEvent.TOOL_TYPE_STYLUS || tool == MotionEvent.TOOL_TYPE_ERASER
        if (isPen) { lastPenSeenMs = event.eventTime; return false }
        if (stylusOnly && tool == MotionEvent.TOOL_TYPE_FINGER) return true
        if (palmReject) {
            val dp = resources.displayMetrics.density
            val since = if (lastPenSeenMs == 0L) Long.MAX_VALUE else event.eventTime - lastPenSeenMs
            if (GestureMath.isPalm(event.getTouchMajor(0) / dp, since)) return true
        }
        return false
    }

    private val overlayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
    }

    /** Marching selection outline + constellation anchors (canvas space). */
    private fun drawToolOverlays(canvas: Canvas) {
        val outline = selectionOutline()
        if (outline.size >= 2) {
            val path = Path()
            path.moveTo(outline[0].x + moveDx, outline[0].y + moveDy)
            for (i in 1 until outline.size) path.lineTo(outline[i].x + moveDx, outline[i].y + moveDy)
            if (selectionMask != null) path.close()
            val scale = viewport.scale.coerceAtLeast(0.01f)
            overlayPaint.strokeWidth = 2.2f / scale
            overlayPaint.pathEffect = null
            overlayPaint.color = Color.argb(150, 0, 0, 0)
            canvas.drawPath(path, overlayPaint)
            overlayPaint.color = Color.WHITE
            overlayPaint.pathEffect = android.graphics.DashPathEffect(floatArrayOf(6f / scale, 5f / scale), 0f)
            canvas.drawPath(path, overlayPaint)
            overlayPaint.pathEffect = null
        }
        if (constellationAnchors.isNotEmpty()) {
            val scale = viewport.scale.coerceAtLeast(0.01f)
            overlayPaint.style = Paint.Style.FILL
            overlayPaint.color = Color.argb(200, 255, 255, 255)
            for (a in constellationAnchors) canvas.drawCircle(a.x, a.y, 4f / scale, overlayPaint)
            overlayPaint.style = Paint.Style.STROKE
        }
    }

    // --- InkFrame SELECT (rect / lasso marquee, move or copy-drag, delete) ----

    /** Which marquee a drag draws; NONE = normal painting. */
    var selectTool: SelectTool = SelectTool.NONE
        set(value) {
            field = value
            if (value == SelectTool.NONE) clearSelection()
        }

    /** When true, dragging a selection duplicates it instead of moving it (web "Copy"). */
    var selectionCopy: Boolean = false

    /** Invoked whenever the selection appears/disappears/moves. */
    var onSelectionChanged: ((Boolean) -> Unit)? = null

    private var selectionMask: BooleanArray? = null
    private var selectionPoly: List<Vec2> = emptyList()
    private val dragPoly = ArrayList<Vec2>()
    private var dragStart: Vec2? = null
    private var moveDx = 0f
    private var moveDy = 0f

    val hasSelection: Boolean get() = selectionMask != null

    private fun selectionOutline(): List<Vec2> = if (mode == Mode.SELECT_DRAW) dragPoly else selectionPoly

    fun clearSelection() {
        val had = selectionMask != null || dragPoly.isNotEmpty()
        selectionMask = null
        selectionPoly = emptyList()
        dragPoly.clear()
        moveDx = 0f; moveDy = 0f
        if (had) onSelectionChanged?.invoke(false)
        invalidate()
    }

    /** Deletes the selected pixels of the active cel (undoable). */
    fun deleteSelection(): Boolean {
        val mask = selectionMask ?: return false
        val cfg = strokeConfig()
        val changed = engine.applyOp(cfg.targetSurfaceId) { PixelFx.deleteMasked(it, mask) }
        invalidate()
        return changed
    }

    /** Selects the whole canvas (used by tests and as a keyboardless "select all"). */
    fun selectAll() {
        val w = canvasW.toInt(); val h = canvasH.toInt()
        selectionMask = PixelFx.rectMask(w, h, 0f, 0f, canvasW, canvasH)
        selectionPoly = listOf(Vec2(0f, 0f), Vec2(canvasW, 0f), Vec2(canvasW, canvasH), Vec2(0f, canvasH))
        onSelectionChanged?.invoke(true)
        invalidate()
    }

    private fun finishSelectionDrag() {
        val w = canvasW.toInt(); val h = canvasH.toInt()
        val start = dragStart
        val pts = ArrayList(dragPoly)
        dragPoly.clear()
        if (start == null || pts.size < 2) { clearSelection(); return }
        val mask: BooleanArray
        val poly: List<Vec2>
        if (selectTool == SelectTool.RECT) {
            if (pts.size < 3) { clearSelection(); return }
            val end = pts[2]
            if (kotlin.math.abs(end.x - start.x) < 2f || kotlin.math.abs(end.y - start.y) < 2f) { clearSelection(); return }
            mask = PixelFx.rectMask(w, h, start.x, start.y, end.x, end.y)
            poly = listOf(start, Vec2(end.x, start.y), end, Vec2(start.x, end.y))
        } else {
            if (pts.size < 3) { clearSelection(); return }
            mask = PixelFx.polygonMask(w, h, FloatArray(pts.size) { pts[it].x }, FloatArray(pts.size) { pts[it].y })
            poly = pts
        }
        if (PixelFx.maskBounds(mask, w, h) == null) { clearSelection(); return }
        selectionMask = mask
        selectionPoly = poly
        onSelectionChanged?.invoke(true)
    }

    private fun finishSelectionMove() {
        val mask = selectionMask ?: return
        val dx = moveDx.toInt(); val dy = moveDy.toInt()
        moveDx = 0f; moveDy = 0f
        if (dx == 0 && dy == 0) return
        val cfg = strokeConfig()
        var moved: BooleanArray = mask
        engine.applyOp(cfg.targetSurfaceId) {
            moved = PixelFx.moveMasked(it, canvasW.toInt(), canvasH.toInt(), mask, dx, dy, selectionCopy)
        }
        selectionMask = moved
        selectionPoly = selectionPoly.map { Vec2(it.x + dx, it.y + dy) }
        onSelectionChanged?.invoke(true)
    }

    private fun insideSelection(p: Vec2): Boolean {
        val mask = selectionMask ?: return false
        val x = p.x.toInt(); val y = p.y.toInt()
        if (x < 0 || y < 0 || x >= canvasW.toInt() || y >= canvasH.toInt()) return false
        return mask[y * canvasW.toInt() + x]
    }

    // --- InkFrame LINE > Constellation ----------------------------------------

    /** When true, taps drop connected star anchors; a double-tap closes the shape. */
    var constellationActive: Boolean = false
        set(value) {
            field = value
            if (!value) { constellationAnchors.clear(); invalidate() }
        }

    val constellationAnchors = ArrayList<Vec2>()
    private var constLastTapMs = 0L

    private fun constellationTap(p: Vec2, timeMs: Long) {
        val cfg = strokeConfig()
        val first = constellationAnchors.firstOrNull()
        val last = constellationAnchors.lastOrNull()
        val doubleTap = last != null && timeMs - constLastTapMs < 350 && last.distanceTo(p) < 40f
        constLastTapMs = timeMs
        if (doubleTap) {
            if (first != null && last != null && constellationAnchors.size >= 3) {
                strokeLine(cfg, last, first)
            }
            constellationAnchors.clear()
            invalidate()
            return
        }
        if (last != null) strokeLine(cfg, last, p)
        // Each anchor is a star flare in the current colour.
        val star = com.foggerz.core.model.DefaultBrushes.star.copy(sizePx = maxOf(10f, cfg.brush.sizePx * 1.6f))
        engine.beginStroke(cfg.targetSurfaceId, star, cfg.color, InputSample(p, 1f, timeMs))
        engine.endStroke()
        constellationAnchors += p
        invalidate()
    }

    /** One straight stroke with the configured brush (constellation links, QuickShape). */
    private fun strokeLine(cfg: StrokeConfig, a: Vec2, b: Vec2, pressure: Float = 0.6f) =
        strokePath(cfg, listOf(a, b), pressure)

    private fun strokePath(cfg: StrokeConfig, pts: List<Vec2>, pressure: Float = 0.6f) {
        if (pts.size < 2) return
        val dense = ArrayList<Vec2>()
        for (i in 0 until pts.size - 1) {
            val p = pts[i]; val q = pts[i + 1]
            val steps = maxOf(1, (p.distanceTo(q) / 4f).toInt())
            for (k in 0 until steps) dense.add(lerp(p, q, k.toFloat() / steps))
        }
        dense.add(pts.last())
        var t = System.currentTimeMillis()
        engine.beginStroke(cfg.targetSurfaceId, cfg.brush, cfg.color, InputSample(dense.first(), pressure, t))
        for (p in dense.drop(1)) engine.extendStroke(InputSample(p, pressure, ++t))
        engine.endStroke()
    }

    // --- InkFrame LINE > QuickShape (hold still at the end to snap) -----------

    /** When true, a freehand stroke held still at its end snaps to a line or ellipse. */
    var quickShapeEnabled: Boolean = false
    var onQuickShape: ((String) -> Unit)? = null
    private val strokePts = ArrayList<Vec2>()
    private var lastMoveMs = 0L
    private var lastMovePt: Vec2? = null

    private fun maybeQuickShape(upTimeMs: Long): Boolean {
        if (!quickShapeEnabled || strokePts.size < 6) return false
        if (upTimeMs - lastMoveMs < QUICKSHAPE_HOLD_MS) return false
        val shape = GestureMath.quickShape(strokePts) ?: return false
        engine.cancelStroke()
        val cfg = strokeConfig()
        val (kind, pts) = shape
        strokePath(cfg, pts)
        onQuickShape?.invoke(kind)
        return true
    }

    // --- Multi-finger taps: 2 = undo, 3 = redo (InkFrame / Procreate) ---------

    var onTwoFingerTap: (() -> Unit)? = null
    var onThreeFingerTap: (() -> Unit)? = null
    private var gestureMaxPointers = 0
    private var gestureDownMs = 0L
    private var gestureDownXs = FloatArray(3)
    private var gestureDownYs = FloatArray(3)
    private var gestureMoved = false

    private fun trackMultiTap(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                gestureMaxPointers = 1
                gestureDownMs = event.eventTime
                gestureMoved = false
                gestureDownXs[0] = event.getX(0); gestureDownYs[0] = event.getY(0)
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                gestureMaxPointers = maxOf(gestureMaxPointers, event.pointerCount)
                val i = event.actionIndex
                if (i < 3) { gestureDownXs[i] = event.getX(i); gestureDownYs[i] = event.getY(i) }
            }
            MotionEvent.ACTION_MOVE -> {
                val slop = 24f * resources.displayMetrics.density
                for (i in 0 until minOf(3, event.pointerCount)) {
                    if (kotlin.math.hypot(event.getX(i) - gestureDownXs[i], event.getY(i) - gestureDownYs[i]) > slop) gestureMoved = true
                }
            }
            MotionEvent.ACTION_UP -> {
                val tap = GestureMath.isMultiFingerTap(gestureMaxPointers, event.eventTime - gestureDownMs, gestureMoved)
                when (tap) {
                    2 -> onTwoFingerTap?.invoke()
                    3 -> onThreeFingerTap?.invoke()
                }
            }
            MotionEvent.ACTION_CANCEL -> gestureMaxPointers = 0
        }
    }

    // --- Project save / load / export (synchronous; CPU store) ---------------

    /**
     * Saves [project] (document + cel pixels) to [file] as an `.foggerz` package.
     * [onResult] is invoked on the calling (main) thread.
     */
    fun saveProject(project: Project, file: File, onResult: (Result<Unit>) -> Unit) {
        val result = runCatching {
            file.parentFile?.mkdirs()
            BufferedOutputStream(FileOutputStream(file)).use { out ->
                ProjectPackage.write(project, engine.celImageIO(), out)
            }
        }
        onResult(result)
    }

    /**
     * Loads an `.foggerz` package from [file]. The package is fully parsed and
     * staged BEFORE the store is touched (see [loadStaged]), so a corrupt,
     * truncated or newer-version file leaves the open project intact.
     */
    fun loadProject(file: File, onResult: (Result<Project>) -> Unit) {
        val result = runCatching {
            BufferedInputStream(FileInputStream(file)).use { input -> loadStaged(input) }
        }
        onResult(result)
        invalidate()
    }

    /** Two-phase load: parse into memory first; only on success reset + replay. */
    private fun loadStaged(input: InputStream): Project {
        val staged = LinkedHashMap<Long, ByteArray>()
        val stagingIo = object : ProjectPackage.CelImageIO {
            override fun encode(surfaceId: Long): ByteArray? = null
            override fun decode(surfaceId: Long, bytes: ByteArray) {
                staged[surfaceId] = bytes
            }
        }
        val project = ProjectPackage.read(stagingIo, input)
        if (project.canvas.widthPx != canvasW.toInt() || project.canvas.heightPx != canvasH.toInt()) {
            // A different canvas size: the host re-creates the view at the new
            // size and installs these bytes there (installStaged).
            stagedForResize = HashMap(staged)
            return project
        }
        stagedForResize = null
        engine.resetForLoad()
        val io = engine.celImageIO()
        for ((id, bytes) in staged) io.decode(id, bytes)
        return project
    }

    /**
     * Exports an animation to [file] in the given [format]; frames are flattened
     * on the CPU via [drawListFor] (typically `StudioState::buildExportDrawList`).
     */
    fun exportAnimation(
        plan: ExportPlanner.ExportPlan,
        format: ExportManager.ExportFormat,
        file: File,
        drawListFor: (Int) -> List<PaintEngine.LayerDrawSpec>,
        onProgress: ((Int, Int) -> Unit)? = null,
        onResult: (Result<File>) -> Unit,
    ) {
        val result = runCatching {
            file.parentFile?.mkdirs()
            val renderer: (Int) -> IntArray = { frameIndex ->
                exportPixels(drawListFor(frameIndex))
            }
            val progress = onProgress?.let { cb -> ExportManager.Progress { d, t -> cb(d, t) } }
            when (format) {
                ExportManager.ExportFormat.MP4 ->
                    ExportManager.exportMp4(plan, file, renderer, progress)
                ExportManager.ExportFormat.GIF ->
                    FileOutputStream(file).use { out -> ExportManager.exportGif(plan, out, renderer, progress) }
                ExportManager.ExportFormat.PNG_SEQUENCE ->
                    FileOutputStream(file).use { out ->
                        ExportManager.exportPngSequence(plan, out, frameRenderer = renderer, progress = progress)
                    }
            }
            file
        }
        onResult(result)
    }

    // --- Storage Access Framework (stream/fd) variants ------------------------

    /** Saves the project to a SAF [out] stream (caller owns/closes the underlying Uri). */
    fun saveProjectTo(project: Project, out: OutputStream, onResult: (Result<Unit>) -> Unit) {
        val result = runCatching {
            BufferedOutputStream(out).use { ProjectPackage.write(project, engine.celImageIO(), it) }
        }
        onResult(result)
    }

    /** Loads a project from a SAF [input] stream (staged; see [loadStaged]). */
    fun loadProjectFrom(input: InputStream, onResult: (Result<Project>) -> Unit) {
        val result = runCatching {
            BufferedInputStream(input).use { loadStaged(it) }
        }
        onResult(result)
        invalidate()
    }

    /** Exports to a SAF target. GIF/PNG use [out]; MP4 uses [fd]. */
    fun exportAnimationTo(
        plan: ExportPlanner.ExportPlan,
        format: ExportManager.ExportFormat,
        out: OutputStream?,
        fd: java.io.FileDescriptor?,
        drawListFor: (Int) -> List<PaintEngine.LayerDrawSpec>,
        onProgress: ((Int, Int) -> Unit)? = null,
        onResult: (Result<Unit>) -> Unit,
    ) {
        val result = runCatching {
            val renderer: (Int) -> IntArray = { frameIndex ->
                exportPixels(drawListFor(frameIndex))
            }
            val progress = onProgress?.let { cb -> ExportManager.Progress { d, t -> cb(d, t) } }
            when (format) {
                ExportManager.ExportFormat.MP4 -> {
                    val descriptor = requireNotNull(fd) { "MP4 export needs a FileDescriptor" }
                    ExportManager.exportMp4(plan, descriptor, renderer, progress)
                }
                ExportManager.ExportFormat.GIF -> {
                    val stream = requireNotNull(out) { "GIF export needs an OutputStream" }
                    ExportManager.exportGif(plan, stream, renderer, progress)
                }
                ExportManager.ExportFormat.PNG_SEQUENCE -> {
                    val stream = requireNotNull(out) { "PNG export needs an OutputStream" }
                    ExportManager.exportPngSequence(plan, stream, frameRenderer = renderer, progress = progress)
                }
            }
        }
        onResult(result)
    }

    /** Paper (ARGB) composited under exported frames; null = transparent export. */
    var exportPaperArgb: Int? = null

    private fun exportPixels(specs: List<PaintEngine.LayerDrawSpec>): IntArray {
        val px = engine.renderFrameToArgb(specs)
        val paper = exportPaperArgb ?: return px
        return PixelFx.underPaper(px, paper)
    }

    /** Actions ▸ PNG: the current frame, flattened over the paper, as one PNG. */
    fun exportFramePng(specs: List<PaintEngine.LayerDrawSpec>, out: OutputStream, onResult: (Result<Unit>) -> Unit) {
        val result = runCatching {
            val w = canvasW.toInt(); val h = canvasH.toInt()
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            bmp.setPixels(exportPixels(specs), 0, w, 0, 0, w, h)
            BufferedOutputStream(out).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bmp.recycle()
            Unit
        }
        onResult(result)
    }

    /** A small ARGB thumbnail of [specs] (gallery cards, frame-list kids). */
    fun thumbnail(specs: List<PaintEngine.LayerDrawSpec>, maxSide: Int = 96): Bitmap {
        val w = canvasW.toInt(); val h = canvasH.toInt()
        val full = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        full.setPixels(PixelFx.underPaper(engine.renderFrameToArgb(specs), paperPaint.color), 0, w, 0, 0, w, h)
        val sc = maxSide.toFloat() / maxOf(w, h)
        val t = Bitmap.createScaledBitmap(full, maxOf(1, (w * sc).toInt()), maxOf(1, (h * sc).toInt()), true)
        if (t !== full) full.recycle()
        return t
    }

    /** Cel pixels staged by the last load whose canvas size differs from this view's engine. */
    var stagedForResize: Map<Long, ByteArray>? = null
        private set

    /** Decodes cel bytes staged by another (differently sized) view into this engine. */
    fun installStaged(staged: Map<Long, ByteArray>) {
        engine.resetForLoad()
        val io = engine.celImageIO()
        for ((id, bytes) in staged) io.decode(id, bytes)
        bitmapCache.clear()
        invalidate()
    }

    /** Clears every cel + history (New document). */
    fun resetForNewDocument() {
        engine.resetForLoad()
        bitmapCache.clear()
        invalidate()
    }

    // --- Viewport (pan / zoom / rotate) ---------------------------------------

    private var viewW = 1f
    private var viewH = 1f
    private val canvasW = canvasWidth.toFloat()
    private val canvasH = canvasHeight.toFloat()
    private var viewportInitialized = false

    private var viewport: ViewportTransform = ViewportTransform.IDENTITY
        set(value) {
            field = value
            onViewportChanged?.invoke(value.scale)
        }

    /** Notifies the host of zoom changes (e.g. to show a zoom %). */
    var onViewportChanged: ((scale: Float) -> Unit)? = null

    private var minScale = 0.05f
    private var maxScale = 32f

    /** Resets the view to frame the whole canvas (aspect-fit, no rotation). */
    fun fitToScreen() {
        viewport = fitTransform(viewW, viewH)
        invalidate()
    }

    /** Aspect-fit leaving room for the frame glass + brackets (InkFrame #frameGlass). */
    private fun fitTransform(w: Float, h: Float): ViewportTransform {
        val m = FRAME_MARGIN_DP * resources.displayMetrics.density
        val f = ViewportTransform.fit(canvasW, canvasH, (w - 2 * m).coerceAtLeast(1f), (h - 2 * m).coerceAtLeast(1f))
        return f.pan(m, m)
    }

    /** Resets to 1:1 (100%) centered. */
    fun resetZoom() {
        val bx = (viewW - canvasW) * 0.5f
        val by = (viewH - canvasH) * 0.5f
        viewport = ViewportTransform(1f, 0f, bx, by)
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        viewW = w.toFloat().coerceAtLeast(1f)
        viewH = h.toFloat().coerceAtLeast(1f)
        if (!viewportInitialized) {
            viewportInitialized = true
            fitToScreen()
        }
    }

    // --- Input arbitration: 1 pointer draws, 2 pointers navigate --------------

    private enum class Mode { IDLE, DRAW, NAVIGATE, SHAPE, SELECT_DRAW, SELECT_MOVE, CONSTELLATION, COMPARE }
    private var mode = Mode.IDLE
    // Where/how far the current DRAW touch went (cancel-vs-commit decision).
    private var strokeDownX = 0f
    private var strokeDownY = 0f
    private var strokeTravelPx = 0f

    /** The LINE orb's shape tools: when not FREE, a drag commits a shape stroke. */
    var shapeMode: ShapeMode = ShapeMode.FREE

    /** Paper shape: when CIRCLE, stroke samples are clamped to the inscribed circle. */
    var canvasShape: CanvasShape = CanvasShape.SQUARE
    private var shapeStart: Vec2? = null

    // Cached previous positions of the two navigation pointers (by pointer id).
    // Fling inertia for two-finger pan: centroid velocity in px per frame.
    private var flingToken = 0
    private var flingVelX = 0f
    private var flingVelY = 0f
    private var lastCentroidX = 0f
    private var lastCentroidY = 0f
    private var lastCentroidTime = 0L

    private var navIdA = -1
    private var navIdB = -1
    private var prevAx = 0f; private var prevAy = 0f
    private var prevBx = 0f; private var prevBy = 0f

    private fun toCanvas(vx: Float, vy: Float): Vec2 = viewport.viewToCanvas(Vec2(vx, vy))

    /** Stroke pressure shaping (live vs flat channel); see PressureModel. */
    private val pressureModel = PressureModel()

    /** Last pressure fed to the brush (0..1), for diagnostics. */
    var lastPressure: Float = 0f
        private set

    /** True when the current/last stroke used measured (not synthesised) pressure. */
    val pressureIsLive: Boolean get() = pressureModel.live

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        // NOTE: strokeConfig() is resolved lazily, only in the branches
        // that actually paint (draw / shape commit / fill). Resolving it
        // for every touch minted a phantom cel on eyedropper taps, pinch
        // navigation, and cancelled shape drags (audit W2).
        // Raw samples go through [pressureModel]: measured pressure when
        // the channel is live, speed-shaped pressure when it is flat (see
        // PressureModel). Historical samples carry their OWN timestamps
        // (they used to all get the batch's eventTime, so dt was 0 and
        // stroke timing/velocity collapsed for every coalesced sample).
        fun sample(idx: Int, hist: Int = -1, first: Boolean = false): InputSample {
            val x: Float; val y: Float; val p: Float; val t: Long
            if (hist >= 0) {
                x = event.getHistoricalX(idx, hist)
                y = event.getHistoricalY(idx, hist)
                p = event.getHistoricalPressure(idx, hist)
                t = event.getHistoricalEventTime(hist)
            } else {
                x = event.getX(idx); y = event.getY(idx)
                p = event.getPressure(idx)
                t = event.eventTime
            }
            val pressure = if (first) {
                pressureModel.begin(event.getToolType(idx), x, y, p, t)
            } else {
                pressureModel.next(x, y, p, t)
            }
            lastPressure = pressure
            val raw = toCanvas(x, y)
            val pt = if (canvasShape == CanvasShape.CIRCLE) {
                val c = CanvasShapeGeometry.clampPoint(
                    raw.x.toDouble(), raw.y.toDouble(),
                    canvasW.toDouble(), canvasH.toDouble(), CanvasShape.CIRCLE,
                )
                Vec2(c.x.toFloat(), c.y.toFloat())
            } else {
                raw
            }
            return InputSample(pt, pressure, t)
        }

        trackMultiTap(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS) reportStylus(event, hovering = false)
                val barrel = (event.buttonState and MotionEvent.BUTTON_STYLUS_PRIMARY) != 0
                when {
                    rejectDown(event) -> mode = Mode.IDLE
                    compareActive -> {
                        mode = Mode.COMPARE
                        compareX = (toCanvas(event.getX(0), event.getY(0)).x / canvasW).coerceIn(0f, 1f)
                        invalidate()
                    }
                    barrel && barrelMode == BarrelMode.PICK -> {
                        mode = Mode.IDLE
                        sampleColorAtView(event.getX(0), event.getY(0))
                    }
                    selectTool != SelectTool.NONE -> {
                        val p = toCanvas(event.getX(0), event.getY(0))
                        if (insideSelection(p)) {
                            mode = Mode.SELECT_MOVE
                            dragStart = p
                            moveDx = 0f; moveDy = 0f
                        } else {
                            mode = Mode.SELECT_DRAW
                            selectionMask = null
                            selectionPoly = emptyList()
                            dragStart = p
                            dragPoly.clear(); dragPoly.add(p)
                        }
                        invalidate()
                    }
                    constellationActive -> {
                        mode = Mode.CONSTELLATION
                        strokeDownX = event.getX(0); strokeDownY = event.getY(0)
                    }
                    eyedropperActive -> {
                        mode = Mode.IDLE
                        sampleColorAtView(event.getX(0), event.getY(0))
                    }
                    fillActive -> {
                        mode = Mode.IDLE
                        floodFillAtView(event.getX(0), event.getY(0))
                    }
                    shapeMode != ShapeMode.FREE -> {
                        mode = Mode.SHAPE
                        shapeStart = toCanvas(event.getX(0), event.getY(0))
                    }
                    else -> {
                        mode = Mode.DRAW
                        strokeDownX = event.getX(0)
                        strokeDownY = event.getY(0)
                        strokeTravelPx = 0f
                        strokePts.clear()
                        lastMoveMs = event.eventTime
                        lastMovePt = toCanvas(event.getX(0), event.getY(0))
                        strokePts.add(lastMovePt!!)
                        val cfg = strokeConfig()
                        val eraseTip = event.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER ||
                            (barrel && barrelMode == BarrelMode.ERASE)
                        val brush = if (eraseTip) eraserBrushProvider?.invoke() ?: cfg.brush else cfg.brush
                        lensDiameterCanvasPx = brush.sizePx
                        engine.beginStroke(cfg.targetSurfaceId, brush, cfg.color, sample(0, first = true))
                        invalidate()
                    }
                }
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                // A second finger arrived: start navigating. The wet stroke
                // finger 1 began is discarded when it is still a tap-sized
                // blip (so a two-finger tap = undo never leaves a dot), and
                // kept when it was a real line.
                if (mode == Mode.DRAW) {
                    val blip = GestureMath.discardCancelledStroke(
                        durationMs = event.eventTime - event.downTime,
                        travelPx = strokeTravelPx,
                        slopPx = 24f * resources.displayMetrics.density,
                    )
                    if (blip) engine.cancelStroke() else engine.endStroke()
                }
                if (mode == Mode.SELECT_DRAW) dragPoly.clear()
                if (mode == Mode.SELECT_MOVE) { moveDx = 0f; moveDy = 0f }
                if (mode == Mode.SHAPE) shapeStart = null // shape drag cancelled
                if (event.pointerCount >= 2) beginNavigation(event)
            }

            MotionEvent.ACTION_MOVE -> when (mode) {
                Mode.DRAW -> {
                    strokeTravelPx = maxOf(
                        strokeTravelPx,
                        kotlin.math.hypot(event.getX(0) - strokeDownX, event.getY(0) - strokeDownY),
                    )
                    for (h in 0 until event.historySize) {
                        engine.extendStroke(sample(0, h))
                    }
                    engine.extendStroke(sample(0))
                    val cp = toCanvas(event.getX(0), event.getY(0))
                    val lp = lastMovePt
                    if (lp == null || lp.distanceTo(cp) > 2f / viewport.scale.coerceAtLeast(0.01f)) {
                        lastMoveMs = event.eventTime
                        lastMovePt = cp
                        strokePts.add(cp)
                    }
                    invalidate()
                }
                Mode.SELECT_DRAW -> {
                    val p = toCanvas(event.getX(0), event.getY(0))
                    if (selectTool == SelectTool.RECT) {
                        val s0 = dragStart ?: p
                        dragPoly.clear()
                        // Outline order: start, (end.x,start.y), END, (start.x,end.y), start.
                        dragPoly.add(s0); dragPoly.add(Vec2(p.x, s0.y)); dragPoly.add(p); dragPoly.add(Vec2(s0.x, p.y)); dragPoly.add(s0)
                    } else {
                        dragPoly.add(p)
                    }
                    invalidate()
                }
                Mode.SELECT_MOVE -> {
                    val p = toCanvas(event.getX(0), event.getY(0))
                    val s0 = dragStart ?: p
                    moveDx = p.x - s0.x; moveDy = p.y - s0.y
                    invalidate()
                }
                Mode.CONSTELLATION -> {}
                Mode.COMPARE -> {
                    compareX = (toCanvas(event.getX(0), event.getY(0)).x / canvasW).coerceIn(0f, 1f)
                    invalidate()
                }
                Mode.NAVIGATE -> {
                    updateNavigation(event)
                    invalidate()
                }
                Mode.SHAPE -> {} // path is generated on release
                Mode.IDLE -> {}
            }

            MotionEvent.ACTION_POINTER_UP -> {
                // Dropped to one finger: stay in navigation but rebind pointers, or idle.
                if (event.pointerCount <= 2) {
                    if (mode == Mode.NAVIGATE) endNavigation()
                    mode = Mode.IDLE
                    navIdA = -1; navIdB = -1
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (mode == Mode.NAVIGATE && event.actionMasked == MotionEvent.ACTION_UP) endNavigation()
                if (mode == Mode.DRAW) {
                    // CANCEL right after the DOWN = Compose chrome above the
                    // canvas claimed this touch: discard the wet stroke instead
                    // of committing a dot. A cancel deep into a real stroke
                    // (palm on an orb mid-line) still keeps the line.
                    val discard = event.actionMasked == MotionEvent.ACTION_CANCEL &&
                        GestureMath.discardCancelledStroke(
                            durationMs = event.eventTime - event.downTime,
                            travelPx = strokeTravelPx,
                            slopPx = 24f * resources.displayMetrics.density,
                        )
                    if (discard) {
                        engine.cancelStroke()
                    } else if (!(event.actionMasked == MotionEvent.ACTION_UP && maybeQuickShape(event.eventTime))) {
                        engine.endStroke()
                    }
                }
                if (mode == Mode.SELECT_DRAW) {
                    if (event.actionMasked == MotionEvent.ACTION_UP) finishSelectionDrag() else dragPoly.clear()
                }
                if (mode == Mode.SELECT_MOVE) {
                    if (event.actionMasked == MotionEvent.ACTION_UP) finishSelectionMove() else { moveDx = 0f; moveDy = 0f }
                }
                if (mode == Mode.CONSTELLATION && event.actionMasked == MotionEvent.ACTION_UP) {
                    val travel = kotlin.math.hypot(event.getX(0) - strokeDownX, event.getY(0) - strokeDownY)
                    if (travel < 24f * resources.displayMetrics.density) {
                        constellationTap(toCanvas(event.getX(0), event.getY(0)), event.eventTime)
                    }
                }
                if (mode == Mode.SHAPE && event.actionMasked == MotionEvent.ACTION_UP) {
                    commitShape(event)
                }
                shapeStart = null
                mode = Mode.IDLE
                navIdA = -1; navIdB = -1
                if (event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS) { lensX = event.x; lensY = event.y }
                invalidate()
            }

            else -> return false
        }
        return true
    }

    /** Generates the shape's stroke through the normal stroke chain on release. */
    private fun commitShape(event: MotionEvent) {
        val start = shapeStart ?: return
        val end = toCanvas(event.getX(0), event.getY(0))
        val pts = shapePath(shapeMode, start, end)
        if (pts.size < 2) return
        // Resolve the target only once the shape is known to commit, so a
        // cancelled or degenerate drag never mints a cel (audit W2).
        val cfg = strokeConfig()
        val raw = event.getPressure(0).coerceIn(0f, 1f)
        val pressure = if (raw <= 0f) 0.5f else raw
        engine.beginStroke(
            cfg.targetSurfaceId, cfg.brush, cfg.color,
            InputSample(pts.first(), pressure, event.eventTime),
        )
        for (p in pts.drop(1)) {
            engine.extendStroke(InputSample(p, pressure, event.eventTime))
        }
        engine.endStroke()
    }

    /** Canvas-space sample points along a shape's outline (~4px spacing). */
    private fun shapePath(mode: ShapeMode, a: Vec2, b: Vec2): List<Vec2> {
        val pts = ArrayList<Vec2>()
        fun line(p: Vec2, q: Vec2) {
            val steps = maxOf(1, (p.distanceTo(q) / 4f).toInt())
            for (i in 0..steps) pts.add(lerp(p, q, i.toFloat() / steps))
        }
        when (mode) {
            ShapeMode.LINE -> line(a, b)
            ShapeMode.RECT -> {
                val c = Vec2(b.x, a.y)
                val d = Vec2(a.x, b.y)
                line(a, c); line(c, b); line(b, d); line(d, a)
            }
            ShapeMode.ELLIPSE -> {
                val cx = (a.x + b.x) / 2f
                val cy = (a.y + b.y) / 2f
                val rx = kotlin.math.abs(b.x - a.x) / 2f
                val ry = kotlin.math.abs(b.y - a.y) / 2f
                val steps = maxOf(16, ((rx + ry) * 1.6f).toInt())
                for (i in 0..steps) {
                    val t = (i.toFloat() / steps) * (2 * Math.PI).toFloat()
                    pts.add(Vec2(cx + rx * kotlin.math.cos(t), cy + ry * kotlin.math.sin(t)))
                }
            }
            ShapeMode.FREE -> {}
        }
        return pts
    }

    private fun beginNavigation(event: MotionEvent) {
        flingToken++ // a new touch cancels any running fling
        flingVelX = 0f
        flingVelY = 0f
        lastCentroidTime = 0L
        mode = Mode.NAVIGATE
        navIdA = event.getPointerId(0)
        navIdB = event.getPointerId(1)
        prevAx = event.getX(0); prevAy = event.getY(0)
        prevBx = event.getX(1); prevBy = event.getY(1)
    }

    private fun updateNavigation(event: MotionEvent) {
        val ia = event.findPointerIndex(navIdA)
        val ib = event.findPointerIndex(navIdB)
        if (ia < 0 || ib < 0) return
        val curAx = event.getX(ia); val curAy = event.getY(ia)
        val curBx = event.getX(ib); val curBy = event.getY(ib)

        var next = viewport.applyGesture(
            Vec2(prevAx, prevAy), Vec2(prevBx, prevBy),
            Vec2(curAx, curAy), Vec2(curBx, curBy),
        )
        // Clamp zoom about the gesture midpoint so it doesn't run away.
        val pivotX = (curAx + curBx) * 0.5f
        val pivotY = (curAy + curBy) * 0.5f
        next = next.withScaleClamped(minScale, maxScale, pivotX, pivotY)
        viewport = next

        prevAx = curAx; prevAy = curAy
        prevBx = curBx; prevBy = curBy

        // Centroid velocity for fling inertia (px per ~16ms frame, smoothed).
        val cx = (curAx + curBx) * 0.5f
        val cy = (curAy + curBy) * 0.5f
        val now = event.eventTime
        if (lastCentroidTime > 0L) {
            val dt = (now - lastCentroidTime).toFloat()
            if (dt in 1f..120f) {
                val vx = (cx - lastCentroidX) / dt * 16f
                val vy = (cy - lastCentroidY) / dt * 16f
                flingVelX = flingVelX * 0.65f + vx * 0.35f
                flingVelY = flingVelY * 0.65f + vy * 0.35f
            }
        }
        lastCentroidX = cx
        lastCentroidY = cy
        lastCentroidTime = now
    }

    /**
     * Navigation finished: snap to fit when the scale lands within 5% of the
     * fit scale, otherwise let a fast pan fling with decaying inertia.
     */
    private fun endNavigation() {
        if (width > 0 && height > 0) {
            val scale = kotlin.math.hypot(viewport.ax.toDouble(), viewport.ay.toDouble()).toFloat()
            val fit = fitTransform(width.toFloat(), height.toFloat())
            val fitScale = kotlin.math.hypot(fit.ax.toDouble(), fit.ay.toDouble()).toFloat()
            if (fitScale > 0f && kotlin.math.abs(scale - fitScale) / fitScale < 0.05f) {
                fitToScreen()
                invalidate()
                return
            }
        }
        val speed = kotlin.math.hypot(flingVelX.toDouble(), flingVelY.toDouble()).toFloat()
        if (speed > 1.5f) {
            val token = ++flingToken
            var vx = flingVelX
            var vy = flingVelY
            val step = object : Runnable {
                override fun run() {
                    if (token != flingToken) return
                    viewport = viewport.pan(vx, vy)
                    vx *= 0.94f
                    vy *= 0.94f
                    invalidate()
                    if (kotlin.math.hypot(vx.toDouble(), vy.toDouble()) > 0.4) {
                        postDelayed(this, 16)
                    }
                }
            }
            post(step)
        }
    }
}
