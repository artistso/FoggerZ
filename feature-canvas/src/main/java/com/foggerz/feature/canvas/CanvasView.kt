package com.foggerz.feature.canvas

import android.annotation.SuppressLint
import android.content.Context
import android.opengl.GLSurfaceView
import android.view.MotionEvent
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
import com.foggerz.engine.gl.CanvasRenderer
import com.foggerz.engine.gl.InputSample
import com.foggerz.engine.gl.PaintEngine
import com.foggerz.engine.gl.SurfaceBackupStore
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream

/**
 * A GLSurfaceView that hosts the GPU paint engine and translates stylus/touch
 * MotionEvents (including historical batched samples and pressure) into engine
 * stroke events. Configured for OpenGL ES 3.0, RGBA8888, dirty rendering.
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
    private val onEngineReady: (PaintEngine) -> Unit,
) : GLSurfaceView(context) {

    /** What to draw with right now and where (the active cel's surface). */
    data class StrokeConfig(val targetSurfaceId: Long, val brush: Brush, val color: RgbaColor)

    private val renderer: CanvasRenderer

    /** CPU-side artwork backup; survives EGL-context loss so we can restore after it. */
    private val backupStore = SurfaceBackupStore()

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8, 8, 8, 8, 0, 0)
        // First line of defence: ask the system to keep the EGL context across pauses.
        // Many devices honour this, avoiding loss entirely; the backup store covers the
        // rest (low-memory devices / forced context loss).
        preserveEGLContextOnPause = true
        renderer = CanvasRenderer(
            context = context,
            canvasWidth = canvasWidth,
            canvasHeight = canvasHeight,
            sceneProvider = sceneProvider,
            onEngineReady = onEngineReady,
            backupStore = backupStore,
            onContextRestored = { post { onContextRestored?.invoke() } },
        )
        setRenderer(renderer)
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    /** Invoked after the GL context was lost and artwork re-uploaded (on the main thread). */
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
        val px = canvas.x.toInt()
        val py = canvas.y.toInt()
        renderer.post(
            CanvasRenderer.EngineEvent.Run { engine ->
                val changed = engine.floodFill(cfg.targetSurfaceId, px, py, cfg.color)
                post { onFilled?.invoke(changed) }
            },
        )
        requestRender()
    }

    /**
     * Invoked (on the main thread) when the eyedropper samples a colour. `null` means the
     * tap hit a transparent / off-canvas area.
     */
    var onColorSampled: ((RgbaColor?) -> Unit)? = null

    /** Samples the composited colour at a view-space point and reports it via [onColorSampled]. */
    private fun sampleColorAtView(vx: Float, vy: Float) {
        val canvas = toCanvas(vx, vy)
        val px = canvas.x.toInt()
        val py = canvas.y.toInt()
        val specs = sceneProvider()
        renderer.post(
            CanvasRenderer.EngineEvent.Run { engine ->
                val sampled = engine.sampleColorAt(specs, px, py)
                post { onColorSampled?.invoke(sampled) }
            },
        )
        requestRender()
    }

    override fun onPause() {
        // Snapshot artwork to the CPU-side store *before* the GL thread pauses, so it can
        // be restored if the EGL context is destroyed while backgrounded.
        renderer.backupSurfaces()
        requestRender()  // flush the queued backup before the GL thread idles
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        requestRender()
    }

    fun setShowChecker(show: Boolean) {
        renderer.showChecker = show
        requestRender()
    }

    /** Posts an arbitrary engine command (e.g. allocate a surface) to the GL thread. */
    fun runOnEngine(block: (PaintEngine) -> Unit) {
        renderer.post(CanvasRenderer.EngineEvent.Run(block))
        requestRender()
    }

    /** Requests an undo on the GL thread. */
    fun undo() {
        renderer.post(CanvasRenderer.EngineEvent.Undo)
        requestRender()
    }

    /** Requests a redo on the GL thread. */
    fun redo() {
        renderer.post(CanvasRenderer.EngineEvent.Redo)
        requestRender()
    }

    /**
     * Saves [project] (document + cel pixels) to [file] as an `.foggerz` package. The
     * pixel read-back happens on the GL thread; [onResult] is invoked there with success
     * or the thrown error. The caller should marshal UI updates back to the main thread.
     */
    fun saveProject(project: Project, file: File, onResult: (Result<Unit>) -> Unit) {
        runOnEngine { engine ->
            val result = runCatching {
                file.parentFile?.mkdirs()
                BufferedOutputStream(FileOutputStream(file)).use { out ->
                    ProjectPackage.write(project, engine.celImageIO(), out)
                }
            }
            onResult(result)
        }
    }

    /**
     * Loads an `.foggerz` package from [file], restoring cel pixels onto fresh GPU
     * surfaces. Returns the decoded [Project] via [onResult] (on the GL thread). The
     * package is fully parsed and staged BEFORE the engine is touched (see
     * [loadStaged]), so a corrupt, truncated or newer-version file leaves the
     * project currently on screen intact.
     */
    fun loadProject(file: File, onResult: (Result<Project>) -> Unit) {
        runOnEngine { engine ->
            val result = runCatching {
                BufferedInputStream(FileInputStream(file)).use { input -> loadStaged(engine, input) }
            }
            onResult(result)
            requestRender()
        }
    }

    /**
     * Two-phase project load. Phase 1 parses the whole package into memory via a
     * capturing [ProjectPackage.CelImageIO] — [ProjectPackage.read] only pushes
     * pixels into the supplied IO, so nothing on the GPU is touched yet and any
     * parse/validation failure throws with the current project unharmed. Phase 2
     * (only after a successful parse) resets the engine, drops the previous
     * project's context-loss backups so a later EGL recreation cannot resurrect
     * its pixels into the new project, and replays the staged cel images.
     */
    private fun loadStaged(engine: PaintEngine, input: InputStream): Project {
        val staged = LinkedHashMap<Long, ByteArray>()
        val stagingIo = object : ProjectPackage.CelImageIO {
            override fun encode(surfaceId: Long): ByteArray? = null
            override fun decode(surfaceId: Long, bytes: ByteArray) {
                staged[surfaceId] = bytes
            }
        }
        val project = ProjectPackage.read(stagingIo, input)
        engine.resetForLoad()
        backupStore.clear()
        val io = engine.celImageIO()
        for ((id, bytes) in staged) io.decode(id, bytes)
        return project
    }

    /**
     * Exports an animation to [file] in the given [format]. Rendering each frame happens
     * on the GL thread; [drawListFor] maps a timeline frame index to its export draw list
     * (typically `StudioState::buildExportDrawList`). [onResult] is invoked on the GL
     * thread; the host marshals UI updates back to the main thread.
     */
    fun exportAnimation(
        plan: ExportPlanner.ExportPlan,
        format: ExportManager.ExportFormat,
        file: File,
        drawListFor: (Int) -> List<PaintEngine.LayerDrawSpec>,
        onProgress: ((Int, Int) -> Unit)? = null,
        onResult: (Result<File>) -> Unit,
    ) {
        runOnEngine { engine ->
            val result = runCatching {
                file.parentFile?.mkdirs()
                val renderer: (Int) -> IntArray = { frameIndex ->
                    engine.renderFrameToArgb(drawListFor(frameIndex))
                }
                val progress = onProgress?.let { cb -> ExportManager.Progress { d, t -> cb(d, t) } }
                when (format) {
                    // MP4 needs a real file path (MediaMuxer), not a stream.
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
    }

    // --- Storage Access Framework (stream/fd) variants ----------------------
    // SAF hands us content:// Uris; the host opens streams/fds from a ContentResolver and
    // passes them here. These mirror the File-based methods but write to the given target.

    /** Saves the project to a SAF [out] stream (caller owns/closes the underlying Uri). */
    fun saveProjectTo(project: Project, out: OutputStream, onResult: (Result<Unit>) -> Unit) {
        runOnEngine { engine ->
            val result = runCatching {
                BufferedOutputStream(out).use { ProjectPackage.write(project, engine.celImageIO(), it) }
            }
            onResult(result)
        }
    }

    /** Loads a project from a SAF [input] stream (staged; see [loadStaged]). */
    fun loadProjectFrom(input: InputStream, onResult: (Result<Project>) -> Unit) {
        runOnEngine { engine ->
            val result = runCatching {
                BufferedInputStream(input).use { loadStaged(engine, it) }
            }
            onResult(result)
            requestRender()
        }
    }

    /**
     * Exports to a SAF target. GIF/PNG use the [out] stream; MP4 uses [fd] (MediaMuxer
     * needs a seekable file descriptor). The caller supplies whichever the format needs.
     */
    fun exportAnimationTo(
        plan: ExportPlanner.ExportPlan,
        format: ExportManager.ExportFormat,
        out: OutputStream?,
        fd: java.io.FileDescriptor?,
        drawListFor: (Int) -> List<PaintEngine.LayerDrawSpec>,
        onProgress: ((Int, Int) -> Unit)? = null,
        onResult: (Result<Unit>) -> Unit,
    ) {
        runOnEngine { engine ->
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
    }

    // --- Viewport (pan / zoom / rotate) -------------------------------------

    private var viewW = 1f
    private var viewH = 1f
    private val canvasW = canvasWidth.toFloat()
    private val canvasH = canvasHeight.toFloat()
    private var viewportInitialized = false

    private var viewport: ViewportTransform = ViewportTransform.IDENTITY
        set(value) {
            field = value
            renderer.viewport = value
            onViewportChanged?.invoke(value.scale)
        }

    /** Notifies the host of zoom changes (e.g. to show a zoom %). */
    var onViewportChanged: ((scale: Float) -> Unit)? = null

    private var minScale = 0.05f
    private var maxScale = 32f

    /** Resets the view to frame the whole canvas (aspect-fit, no rotation). */
    fun fitToScreen() {
        viewport = ViewportTransform.fit(canvasW, canvasH, viewW, viewH)
        requestRender()
    }

    /** Resets to 1:1 (100%) centered. */
    fun resetZoom() {
        val bx = (viewW - canvasW) * 0.5f
        val by = (viewH - canvasH) * 0.5f
        viewport = ViewportTransform(1f, 0f, bx, by)
        requestRender()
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

    // --- Input arbitration: 1 pointer draws, 2 pointers navigate ------------

    private enum class Mode { IDLE, DRAW, NAVIGATE, SHAPE }
    private var mode = Mode.IDLE

    /** The LINE orb's shape tools: when not FREE, a drag commits a shape stroke. */
    var shapeMode: ShapeMode = ShapeMode.FREE

    /** Paper shape: when CIRCLE, stroke samples are clamped to the inscribed circle. */
    var canvasShape: CanvasShape = CanvasShape.SQUARE
    private var shapeStart: Vec2? = null

    // Cached previous positions of the two navigation pointers (by pointer id).
    private var navIdA = -1
    private var navIdB = -1
    private var prevAx = 0f; private var prevAy = 0f
    private var prevBx = 0f; private var prevBy = 0f

    private fun toCanvas(vx: Float, vy: Float): Vec2 = viewport.viewToCanvas(Vec2(vx, vy))

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val cfg = strokeConfig()

        fun sample(idx: Int, hist: Int = -1): InputSample {
            val x: Float; val y: Float; val p: Float
            if (hist >= 0) {
                x = event.getHistoricalX(idx, hist)
                y = event.getHistoricalY(idx, hist)
                p = event.getHistoricalPressure(idx, hist).coerceIn(0f, 1f)
            } else {
                x = event.getX(idx); y = event.getY(idx)
                p = event.getPressure(idx).coerceIn(0f, 1f)
            }
            val pressure = if (p <= 0f) 0.5f else p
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
            return InputSample(pt, pressure, event.eventTime)
        }

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                when {
                    eyedropperActive -> {
                        // Eyedropper: sample the colour under the finger; don't draw.
                        mode = Mode.IDLE
                        sampleColorAtView(event.getX(0), event.getY(0))
                    }
                    fillActive -> {
                        // Bucket: flood-fill the active cel at the tap; don't draw.
                        mode = Mode.IDLE
                        floodFillAtView(event.getX(0), event.getY(0))
                    }
                    shapeMode != ShapeMode.FREE -> {
                        // Shape tool: record the drag start; the stroke is
                        // generated from the shape path on release.
                        mode = Mode.SHAPE
                        shapeStart = toCanvas(event.getX(0), event.getY(0))
                    }
                    else -> {
                        mode = Mode.DRAW
                        renderer.post(CanvasRenderer.EngineEvent.Begin(cfg.targetSurfaceId, cfg.brush, cfg.color, sample(0)))
                        requestRender()
                    }
                }
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                // A second finger arrived: abandon any wet stroke and start navigating.
                if (mode == Mode.DRAW) {
                    renderer.post(CanvasRenderer.EngineEvent.End)
                }
                if (mode == Mode.SHAPE) shapeStart = null // shape drag cancelled
                if (event.pointerCount >= 2) beginNavigation(event)
            }

            MotionEvent.ACTION_MOVE -> when (mode) {
                Mode.DRAW -> {
                    for (h in 0 until event.historySize) {
                        renderer.post(CanvasRenderer.EngineEvent.Extend(sample(0, h)))
                    }
                    renderer.post(CanvasRenderer.EngineEvent.Extend(sample(0)))
                    requestRender()
                }
                Mode.NAVIGATE -> {
                    updateNavigation(event)
                    requestRender()
                }
                Mode.SHAPE -> {} // path is generated on release
                Mode.IDLE -> {}
            }

            MotionEvent.ACTION_POINTER_UP -> {
                // Dropped to one finger: stay in navigation but rebind pointers, or idle.
                if (event.pointerCount <= 2) {
                    mode = Mode.IDLE
                    navIdA = -1; navIdB = -1
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (mode == Mode.DRAW) renderer.post(CanvasRenderer.EngineEvent.End)
                if (mode == Mode.SHAPE && event.actionMasked == MotionEvent.ACTION_UP) {
                    commitShape(event, cfg)
                }
                shapeStart = null
                mode = Mode.IDLE
                navIdA = -1; navIdB = -1
                requestRender()
            }

            else -> return false
        }
        return true
    }

    /** Generates the shape's stroke through the normal stroke chain on release. */
    private fun commitShape(event: MotionEvent, cfg: StrokeConfig) {
        val start = shapeStart ?: return
        val end = toCanvas(event.getX(0), event.getY(0))
        val pts = shapePath(shapeMode, start, end)
        if (pts.size < 2) return
        val raw = event.getPressure(0).coerceIn(0f, 1f)
        val pressure = if (raw <= 0f) 0.5f else raw
        renderer.post(
            CanvasRenderer.EngineEvent.Begin(
                cfg.targetSurfaceId, cfg.brush, cfg.color,
                InputSample(pts.first(), pressure, event.eventTime),
            ),
        )
        for (p in pts.drop(1)) {
            renderer.post(CanvasRenderer.EngineEvent.Extend(InputSample(p, pressure, event.eventTime)))
        }
        renderer.post(CanvasRenderer.EngineEvent.End)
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

    /** Clears every GPU surface + history and drops context-loss backups (New). */
    fun resetForNewDocument() {
        runOnEngine { it.resetForLoad() }
        backupStore.clear()
        requestRender()
    }

    private fun beginNavigation(event: MotionEvent) {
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
    }
}
