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
@SuppressLint("ViewConstructor")
/** The LINE orb's drawing modes: freehand pen, or a shape committed on release. */
enum class ShapeMode { FREE, LINE, RECT, ELLIPSE }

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

    private val paperPaint = Paint().apply { color = Color.rgb(77, 77, 77) }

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
        // Paper area: checkerboard (or flat grey) shows through transparent cels.
        if (canvasShape == CanvasShape.CIRCLE) {
            val clip = Path()
            clip.addCircle(canvasW / 2f, canvasH / 2f, minOf(canvasW, canvasH) / 2f, Path.Direction.CW)
            canvas.clipPath(clip)
        } else {
            canvas.clipRect(0f, 0f, canvasW, canvasH)
        }
        canvas.drawRect(0f, 0f, canvasW, canvasH, if (showChecker) checkerPaint else paperPaint)
        for (spec in sceneProvider()) {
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
        canvas.restore()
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
                engine.renderFrameToArgb(drawListFor(frameIndex))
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
                engine.renderFrameToArgb(drawListFor(frameIndex))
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
        viewport = ViewportTransform.fit(canvasW, canvasH, viewW, viewH)
        invalidate()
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

    private enum class Mode { IDLE, DRAW, NAVIGATE, SHAPE }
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

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                when {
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
                        val cfg = strokeConfig()
                        engine.beginStroke(cfg.targetSurfaceId, cfg.brush, cfg.color, sample(0, first = true))
                        invalidate()
                    }
                }
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                // A second finger arrived: abandon any wet stroke and start navigating.
                if (mode == Mode.DRAW) {
                    engine.endStroke()
                }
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
                    if (discard) engine.cancelStroke() else engine.endStroke()
                }
                if (mode == Mode.SHAPE && event.actionMasked == MotionEvent.ACTION_UP) {
                    commitShape(event)
                }
                shapeStart = null
                mode = Mode.IDLE
                navIdA = -1; navIdB = -1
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
            val fit = ViewportTransform.fit(canvasW, canvasH, width.toFloat(), height.toFloat())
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
