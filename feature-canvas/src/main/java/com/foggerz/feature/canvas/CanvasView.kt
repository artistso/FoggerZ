package com.foggerz.feature.canvas

import android.annotation.SuppressLint
import android.content.Context
import android.opengl.GLSurfaceView
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import com.foggerz.core.common.Vec2
import com.foggerz.core.model.Brush
import com.foggerz.core.model.MediaTypes.DocumentKind
import com.foggerz.core.model.Project
import com.foggerz.core.model.ProjectPackage
import com.foggerz.core.model.RgbaColor
import com.foggerz.engine.gl.LayerDrawSpec
import com.foggerz.engine.gl.PaintEngine
import com.foggerz.engine.gl.SurfaceBackupStore
import java.io.FileDescriptor
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.ConcurrentLinkedQueue
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

sealed interface EngineEvent {
    data class BeginStroke(
        val surfaceId: Long,
        val brush: Brush,
        val color: RgbaColor,
        val pos: Vec2,
        val pressure: Float,
    ) : EngineEvent

    data class ExtendStroke(val pos: Vec2, val pressure: Float) : EngineEvent
    data object EndStroke : EngineEvent
    data object CancelStroke : EngineEvent
    data object Undo : EngineEvent
    data object Redo : EngineEvent
    data class CloneSurface(val srcId: Long, val dstId: Long) : EngineEvent
    data class ClearSurface(val surfaceId: Long) : EngineEvent
    data class SampleColor(val x: Int, val y: Int) : EngineEvent
    data class FloodFillTap(val surfaceId: Long, val x: Int, val y: Int, val color: RgbaColor) : EngineEvent
    data class RunTask(val task: (PaintEngine) -> Unit) : EngineEvent
}

/**
 * OpenGL ES 3.0 `GLSurfaceView` host for the paint engine.
 *
 * Input arbitration:
 *  - 1 pointer: if eyedropper is armed, samples colour; if flood-fill is armed, fills
 *    enclosed area; otherwise starts/extends a brush stroke.
 *  - 2+ pointers: cancels any wet stroke and enters NAVIGATE mode (two-finger pinch-zoom,
 *    rotate, and pan via [StudioState.viewport]).
 */
@SuppressLint("ViewConstructor")
class CanvasView(
    context: Context,
    private val state: StudioState,
) : GLSurfaceView(context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val eventQueue = ConcurrentLinkedQueue<EngineEvent>()
    private val backupStore = SurfaceBackupStore()
    private val renderer: CanvasRenderer

    private enum class InputMode { IDLE, DRAW, NAVIGATE }
    private var inputMode = InputMode.IDLE
    private var navPrevA = Vec2(0f, 0f)
    private var navPrevB = Vec2(0f, 0f)
    private var hasInitialFit = false

    init {
        setEGLContextClientVersion(3)
        preserveEGLContextOnPause = true
        renderer = CanvasRenderer(context.applicationContext)
        setRenderer(renderer)
        renderMode = RENDERMODE_WHEN_DIRTY

        state.onCloneSurface = { srcId, dstId ->
            postEvent(EngineEvent.CloneSurface(srcId, dstId))
        }
        state.onClearSurface = { surfaceId ->
            postEvent(EngineEvent.ClearSurface(surfaceId))
        }
        state.onRequestRender = {
            requestRender()
        }
    }

    fun postEvent(event: EngineEvent) {
        eventQueue.add(event)
        requestRender()
    }

    fun triggerUndo() = postEvent(EngineEvent.Undo)
    fun triggerRedo() = postEvent(EngineEvent.Redo)

    fun fitToView() {
        if (width > 0 && height > 0) {
            state.fitViewport(width.toFloat(), height.toFloat())
        }
    }

    fun zoom100() {
        if (width > 0 && height > 0) {
            state.zoom100(width.toFloat(), height.toFloat())
        }
    }

    // ---- Save / Load / Export on the GL thread ------------------------------

    fun saveProjectTo(out: OutputStream, onResult: (Result<Unit>) -> Unit) {
        val snapProject = state.project
        postEvent(
            EngineEvent.RunTask { engine ->
                val result = runCatching {
                    ProjectPackage.write(snapProject, engine.celImageIO(), out)
                }
                mainHandler.post { onResult(result) }
            },
        )
    }

    fun loadProjectFrom(input: InputStream, onResult: (Result<Project>) -> Unit) {
        postEvent(
            EngineEvent.RunTask { engine ->
                val result = runCatching {
                    // First read document + cels via temporary wrapper that resizes engine
                    val io = object : ProjectPackage.CelImageIO {
                        override fun encode(surfaceId: Long): ByteArray? = null
                        override fun decode(surfaceId: Long, bytes: ByteArray) {
                            engine.celImageIO().decode(surfaceId, bytes)
                        }
                    }
                    engine.resetForLoad(engine.canvasWidth, engine.canvasHeight)
                    val loaded = ProjectPackage.read(io, input)
                    engine.resizeCanvas(loaded.canvas.widthPx, loaded.canvas.heightPx)
                    loaded
                }
                mainHandler.post {
                    result.onSuccess { loaded ->
                        state.replaceProject(loaded)
                        fitToView()
                    }
                    onResult(result)
                }
            },
        )
    }

    fun exportAnimationTo(
        kind: DocumentKind,
        out: OutputStream? = null,
        fd: FileDescriptor? = null,
        onProgress: ((done: Int, total: Int) -> Unit)? = null,
        onResult: (Result<Unit>) -> Unit,
    ) {
        val plan = state.buildExportPlan()
        val bg = state.project.canvas.backgroundColor
        val frameSpecs = plan.frames.associate { pf ->
            pf.frameIndex to state.buildExportDrawList(pf.frameIndex)
        }
        postEvent(
            EngineEvent.RunTask { engine ->
                val result = runCatching {
                    val renderFn: (Int) -> IntArray = { frameIdx ->
                        val specs = frameSpecs[frameIdx] ?: emptyList()
                        engine.renderFrameToArgb(specs, bg)
                    }
                    val progressCb: (Int, Int) -> Unit = { done, total ->
                        if (onProgress != null) {
                            mainHandler.post { onProgress(done, total) }
                        }
                    }
                    when (kind) {
                        DocumentKind.MP4 -> {
                            val targetFd = requireNotNull(fd) { "MP4 export requires a FileDescriptor" }
                            ExportManager.exportMp4(plan, targetFd, bg, renderFn, progressCb)
                        }
                        DocumentKind.GIF, DocumentKind.PNG_SEQUENCE -> {
                            val targetOut = requireNotNull(out) { "$kind export requires an OutputStream" }
                            ExportManager.exportToStream(kind, plan, targetOut, renderFn, progressCb)
                        }
                        else -> error("Unsupported export kind: $kind")
                    }
                }
                mainHandler.post { onResult(result) }
            },
        )
    }

    override fun onPause() {
        queueEvent {
            renderer.backupSurfaces()
        }
        super.onPause()
    }

    // ---- Touch / Stylus handling --------------------------------------------

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (state.isPlaying) state.isPlaying = false
                val viewPos = Vec2(event.x, event.y)
                val canvasPos = state.viewport.viewToCanvas(viewPos)

                when {
                    state.eyedropperActive -> {
                        state.eyedropperActive = false
                        postEvent(EngineEvent.SampleColor(canvasPos.x.toInt(), canvasPos.y.toInt()))
                        inputMode = InputMode.IDLE
                    }
                    state.fillActive -> {
                        state.fillActive = false
                        val sid = state.ensureEditableSurfaceForCurrentFrame()
                        if (sid != null) {
                            postEvent(
                                EngineEvent.FloodFillTap(
                                    surfaceId = sid,
                                    x = canvasPos.x.toInt(),
                                    y = canvasPos.y.toInt(),
                                    color = state.color,
                                ),
                            )
                        } else {
                            state.statusMessage = "Layer is locked or hidden"
                        }
                        inputMode = InputMode.IDLE
                    }
                    else -> {
                        val sid = state.ensureEditableSurfaceForCurrentFrame()
                        if (sid != null) {
                            inputMode = InputMode.DRAW
                            val pressure = normalizedPressure(event, 0)
                            postEvent(
                                EngineEvent.BeginStroke(
                                    surfaceId = sid,
                                    brush = state.brush,
                                    color = state.color,
                                    pos = canvasPos,
                                    pressure = pressure,
                                ),
                            )
                        } else {
                            state.statusMessage = "Layer is locked or hidden"
                            inputMode = InputMode.IDLE
                        }
                    }
                }
                return true
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                if (event.pointerCount >= 2) {
                    if (inputMode == InputMode.DRAW) {
                        postEvent(EngineEvent.CancelStroke)
                    }
                    inputMode = InputMode.NAVIGATE
                    navPrevA = Vec2(event.getX(0), event.getY(0))
                    navPrevB = Vec2(event.getX(1), event.getY(1))
                }
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                when (inputMode) {
                    InputMode.DRAW -> {
                        val historySize = event.historySize
                        for (h in 0 until historySize) {
                            val hPos = state.viewport.viewToCanvas(
                                Vec2(event.getHistoricalX(0, h), event.getHistoricalY(0, h)),
                            )
                            val hPr = event.getHistoricalPressure(0, h).coerceIn(0.05f, 1f)
                            postEvent(EngineEvent.ExtendStroke(hPos, hPr))
                        }
                        val curPos = state.viewport.viewToCanvas(Vec2(event.getX(0), event.getY(0)))
                        val curPr = normalizedPressure(event, 0)
                        postEvent(EngineEvent.ExtendStroke(curPos, curPr))
                    }

                    InputMode.NAVIGATE -> {
                        if (event.pointerCount >= 2) {
                            val curA = Vec2(event.getX(0), event.getY(0))
                            val curB = Vec2(event.getX(1), event.getY(1))
                            val midX = (curA.x + curB.x) * 0.5f
                            val midY = (curA.y + curB.y) * 0.5f
                            state.viewport = state.viewport
                                .applyGesture(navPrevA, navPrevB, curA, curB)
                                .withScaleClamped(0.1f, 32f, midX, midY)
                            navPrevA = curA
                            navPrevB = curB
                            requestRender()
                        }
                    }

                    InputMode.IDLE -> Unit
                }
                return true
            }

            MotionEvent.ACTION_POINTER_UP -> {
                if (inputMode == InputMode.NAVIGATE && event.pointerCount - 1 < 2) {
                    inputMode = InputMode.IDLE
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                if (inputMode == InputMode.DRAW) {
                    val curPos = state.viewport.viewToCanvas(Vec2(event.x, event.y))
                    val curPr = normalizedPressure(event, 0)
                    postEvent(EngineEvent.ExtendStroke(curPos, curPr))
                    postEvent(EngineEvent.EndStroke)
                }
                inputMode = InputMode.IDLE
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                if (inputMode == InputMode.DRAW) {
                    postEvent(EngineEvent.CancelStroke)
                }
                inputMode = InputMode.IDLE
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun normalizedPressure(event: MotionEvent, pointerIndex: Int): Float {
        val raw = event.getPressure(pointerIndex)
        return if (raw <= 0f) 0.5f else raw.coerceIn(0.05f, 1f)
    }

    // ---- GL Renderer --------------------------------------------------------

    private inner class CanvasRenderer(private val appContext: Context) : Renderer {
        private var engine: PaintEngine? = null
        private var hadContext = false
        private var screenW = 1
        private var screenH = 1

        override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
            val canvasSpec = state.project.canvas
            val newEngine = PaintEngine(
                context = appContext,
                canvasWidth = canvasSpec.widthPx,
                canvasHeight = canvasSpec.heightPx,
                onHistoryChanged = { canUndo, canRedo ->
                    mainHandler.post {
                        state.canUndo = canUndo
                        state.canRedo = canRedo
                    }
                },
            )
            if (hadContext && !backupStore.isEmpty) {
                newEngine.restoreSurfaces(backupStore)
            }
            hadContext = true
            engine = newEngine
        }

        override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
            screenW = width.coerceAtLeast(1)
            screenH = height.coerceAtLeast(1)
            if (!hasInitialFit) {
                hasInitialFit = true
                mainHandler.post {
                    state.fitViewport(screenW.toFloat(), screenH.toFloat())
                }
            }
        }

        override fun onDrawFrame(gl: GL10?) {
            val eng = engine ?: return
            val canvasSpec = state.project.canvas
            eng.resizeCanvas(canvasSpec.widthPx, canvasSpec.heightPx)

            while (true) {
                val ev = eventQueue.poll() ?: break
                handleEvent(eng, ev)
            }

            val specs = state.buildDrawList(state.currentFrame)
            val invCoeffs = state.viewport.inverseCoeffs()
            eng.composeAndPresent(
                specs = specs,
                backgroundColor = canvasSpec.backgroundColor,
                screenW = screenW,
                screenH = screenH,
                invCoeffs = invCoeffs,
                showChecker = state.showChecker,
            )
        }

        private fun handleEvent(eng: PaintEngine, ev: EngineEvent) {
            when (ev) {
                is EngineEvent.BeginStroke ->
                    eng.beginStroke(ev.surfaceId, ev.brush, ev.color, ev.pos, ev.pressure)
                is EngineEvent.ExtendStroke ->
                    eng.extendStroke(ev.pos, ev.pressure)
                EngineEvent.EndStroke ->
                    eng.endStroke()
                EngineEvent.CancelStroke ->
                    eng.cancelStroke()
                EngineEvent.Undo ->
                    eng.undo()
                EngineEvent.Redo ->
                    eng.redo()
                is EngineEvent.CloneSurface ->
                    eng.cloneSurface(ev.srcId, ev.dstId)
                is EngineEvent.ClearSurface ->
                    eng.clearSurface(ev.surfaceId)
                is EngineEvent.SampleColor -> {
                    val specs = state.buildDrawList(state.currentFrame)
                    val sampled = eng.sampleColorAt(
                        specs = specs,
                        backgroundColor = state.project.canvas.backgroundColor,
                        x = ev.x,
                        y = ev.y,
                        radius = 1,
                    )
                    mainHandler.post {
                        if (sampled != null) {
                            state.commitColor(sampled)
                            state.statusMessage = "Sampled colour"
                        } else {
                            state.statusMessage = "Nothing to pick"
                        }
                    }
                }
                is EngineEvent.FloodFillTap -> {
                    val changed = eng.floodFill(ev.surfaceId, ev.x, ev.y, ev.color)
                    mainHandler.post {
                        state.statusMessage = if (changed) "Filled region" else "Nothing to fill"
                    }
                }
                is EngineEvent.RunTask ->
                    ev.task(eng)
            }
        }

        fun backupSurfaces() {
            engine?.backupSurfaces(backupStore)
        }
    }
}
