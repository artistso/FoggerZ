package com.foggerz.feature.canvas

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.foggerz.core.common.ViewportTransform
import com.foggerz.core.model.BlendMode
import com.foggerz.core.model.Brush
import com.foggerz.core.model.BrushAdjustments
import com.foggerz.core.model.CanvasSpec
import com.foggerz.core.model.Cel
import com.foggerz.core.model.DefaultBrushes
import com.foggerz.core.model.ExportPlanner
import com.foggerz.core.model.Layer
import com.foggerz.core.model.LayerOps
import com.foggerz.core.model.OnionSkinPlanner
import com.foggerz.core.model.OnionSkinSettings
import com.foggerz.core.model.PlaybackOps
import com.foggerz.core.model.Project
import com.foggerz.core.model.ProjectPackage
import com.foggerz.core.model.RecentColors
import com.foggerz.core.model.RgbaColor
import com.foggerz.core.model.Scene
import com.foggerz.core.model.TimelineOps
import com.foggerz.engine.gl.LayerDrawSpec
import java.util.concurrent.atomic.AtomicLong

/**
 * Observable studio state bridging Jetpack Compose UI and the GL [CanvasView].
 */
class StudioState(
    initialProject: Project = createDefaultProject(),
) {
    private val nextSurfaceId = AtomicLong(10L)

    var project: Project by mutableStateOf(initialProject)
        private set

    var activeLayerId: String by mutableStateOf(
        initialProject.activeScene?.layers?.lastOrNull()?.id ?: "",
    )
        private set

    var currentFrame: Int by mutableIntStateOf(0)
        private set

    var isPlaying: Boolean by mutableStateOf(false)
    var brush: Brush by mutableStateOf(DefaultBrushes.ink)
    var color: RgbaColor by mutableStateOf(RgbaColor.BLACK)
    var recentColors: RecentColors by mutableStateOf(
        RecentColors.of(initialProject.colorPalette.take(6)),
    )
        private set

    var onionSkin: OnionSkinSettings by mutableStateOf(OnionSkinSettings())
    var showChecker: Boolean by mutableStateOf(true)
    var viewport: ViewportTransform by mutableStateOf(ViewportTransform.IDENTITY)

    // Tool modes (one-shot when armed)
    var eyedropperActive: Boolean by mutableStateOf(false)
    var fillActive: Boolean by mutableStateOf(false)

    // Dialog / panel visibility
    var showBrushSettings: Boolean by mutableStateOf(false)
    var showOnionSettings: Boolean by mutableStateOf(false)
    var showColorPicker: Boolean by mutableStateOf(false)
    var showSidePanel: Boolean by mutableStateOf(true)

    // History state reported from GL engine
    var canUndo: Boolean by mutableStateOf(false)
    var canRedo: Boolean by mutableStateOf(false)

    // Cel clipboard
    var clipboardCel: Cel? by mutableStateOf(null)
        private set

    // Status message banner
    var statusMessage: String? by mutableStateOf(null)

    // Callback wired to CanvasView to clone a GPU surface when duplicating/pasting cels
    var onCloneSurface: ((srcId: Long, dstId: Long) -> Unit)? = null
    var onClearSurface: ((surfaceId: Long) -> Unit)? = null
    var onRequestRender: (() -> Unit)? = null

    init {
        advanceSurfaceCounterPast(initialProject)
    }

    val activeScene: Scene
        get() = project.activeScene ?: project.scenes.first()

    val activeLayer: Layer?
        get() = activeScene.layerById(activeLayerId) ?: activeScene.layers.lastOrNull()

    val fps: Int
        get() = project.canvas.fps

    val frameDurationMs: Long
        get() = PlaybackOps.frameDurationMs(fps)

    val hasCelAtCurrentFrame: Boolean
        get() = activeLayer?.let { TimelineOps.explicitCel(it, currentFrame) != null } == true

    val canPaste: Boolean
        get() = clipboardCel != null

    fun mintSurfaceId(): Long = nextSurfaceId.incrementAndGet()

    private fun advanceSurfaceCounterPast(p: Project) {
        val maxId = ProjectPackage.referencedSurfaceIds(p).maxOrNull() ?: 0L
        while (true) {
            val cur = nextSurfaceId.get()
            if (cur > maxId) break
            if (nextSurfaceId.compareAndSet(cur, maxId + 1)) break
        }
    }

    // ---- Project replacement ------------------------------------------------

    fun replaceProject(loaded: Project) {
        isPlaying = false
        advanceSurfaceCounterPast(loaded)
        project = loaded
        val scene = loaded.activeScene ?: loaded.scenes.first()
        activeLayerId = scene.layers.lastOrNull()?.id ?: ""
        currentFrame = 0
        clipboardCel = null
        requestRender()
    }

    // ---- Brush & Colour -----------------------------------------------------

    fun selectBrush(selected: Brush) {
        eyedropperActive = false
        fillActive = false
        if (brush.id == selected.id) {
            showBrushSettings = !showBrushSettings
        } else {
            brush = selected
        }
    }

    fun updateBrush(transform: (Brush) -> Brush) {
        brush = transform(brush)
    }

    fun resetBrushToDefault() {
        brush = BrushAdjustments.resetToDefault(brush)
    }

    fun commitColor(newColor: RgbaColor) {
        if (color.toArgb() != newColor.toArgb()) {
            recentColors = recentColors.add(color)
        }
        color = newColor
        recentColors = recentColors.add(newColor)
    }

    fun toggleEyedropper() {
        val next = !eyedropperActive
        eyedropperActive = next
        if (next) fillActive = false
    }

    fun toggleFill() {
        val next = !fillActive
        fillActive = next
        if (next) eyedropperActive = false
    }

    // ---- Active cel resolution for drawing ----------------------------------

    /**
     * Ensures the active layer has an explicit [Cel] at [currentFrame] (creating one with
     * a fresh surfaceId if needed) and returns its surfaceId, or `null` if the layer is
     * hidden or locked.
     */
    fun ensureEditableSurfaceForCurrentFrame(): Long? {
        val layer = activeLayer ?: return null
        if (!layer.visible || layer.locked) return null
        val existing = TimelineOps.explicitCel(layer, currentFrame)
        if (existing != null) return existing.surfaceId

        val newSid = mintSurfaceId()
        val newCel = Cel(surfaceId = newSid)
        updateActiveLayer { TimelineOps.setCel(it, currentFrame, newCel) }
        return newSid
    }

    // ---- Draw list construction (live & export) -----------------------------

    fun buildDrawList(frame: Int = currentFrame): List<LayerDrawSpec> {
        val scene = activeScene
        val specs = ArrayList<LayerDrawSpec>()

        for (layer in scene.layers) {
            if (!layer.visible || layer.opacity <= 0f) continue

            // Onion skin ghosts sit immediately underneath the active layer's current cel
            if (layer.id == activeLayer?.id && !isPlaying && onionSkin.enabled) {
                val ghosts = OnionSkinPlanner.plan(
                    currentFrame = frame,
                    settings = onionSkin,
                    surfaceAt = { f -> layer.cels[f]?.surfaceId },
                )
                for (g in ghosts) {
                    specs += LayerDrawSpec(
                        surfaceId = g.surfaceId,
                        opacity = (g.opacity * layer.opacity).coerceIn(0f, 1f),
                        blendMode = BlendMode.NORMAL,
                        tint = g.tint,
                        tintStrength = g.tintStrength,
                    )
                }
            }

            val cel = layer.celAt(frame) ?: continue
            specs += LayerDrawSpec(
                surfaceId = cel.surfaceId,
                opacity = layer.opacity,
                blendMode = layer.blendMode,
            )
        }
        return specs
    }

    fun buildExportDrawList(frame: Int): List<LayerDrawSpec> {
        val scene = activeScene
        val specs = ArrayList<LayerDrawSpec>()
        for (layer in scene.layers) {
            if (!layer.visible || layer.opacity <= 0f) continue
            val cel = layer.celAt(frame) ?: continue
            specs += LayerDrawSpec(
                surfaceId = cel.surfaceId,
                opacity = layer.opacity,
                blendMode = layer.blendMode,
            )
        }
        return specs
    }

    fun buildExportPlan(): ExportPlanner.ExportPlan =
        ExportPlanner.plan(activeScene, project.canvas)

    // ---- Timeline & Playback ------------------------------------------------

    fun seekFrame(frame: Int) {
        val clamped = frame.coerceIn(0, activeScene.frameCount - 1)
        if (currentFrame != clamped) {
            currentFrame = clamped
            requestRender()
        }
    }

    fun togglePlayback() {
        isPlaying = !isPlaying
        requestRender()
    }

    fun advancePlayback() {
        val scene = activeScene
        val (next, stillPlaying) = PlaybackOps.nextFrame(currentFrame, scene.playbackRange, scene.loop)
        currentFrame = next
        if (!stillPlaying) isPlaying = false
        requestRender()
    }

    fun setInPointToCurrent() {
        updateActiveScene { s ->
            s.copy(playbackRange = PlaybackOps.setInPoint(s.playbackRange, currentFrame, s.frameCount))
        }
    }

    fun setOutPointToCurrent() {
        updateActiveScene { s ->
            s.copy(playbackRange = PlaybackOps.setOutPoint(s.playbackRange, currentFrame, s.frameCount))
        }
    }

    fun toggleLoop() {
        updateActiveScene { s -> s.copy(loop = !s.loop) }
    }

    fun setFps(newFps: Int) {
        val clamped = PlaybackOps.clampFps(newFps)
        project = project.copy(
            canvas = project.canvas.copy(fps = clamped),
            modifiedAtEpochMs = System.currentTimeMillis(),
        )
    }

    fun hasCelAt(frame: Int): Boolean =
        activeLayer?.let { TimelineOps.explicitCel(it, frame) != null } == true

    fun moveCel(fromFrame: Int, toFrame: Int) {
        if (fromFrame == toFrame) return
        updateActiveLayer { TimelineOps.moveCel(it, fromFrame, toFrame) }
        currentFrame = toFrame.coerceIn(0, activeScene.frameCount - 1)
        requestRender()
    }

    fun insertFrame() {
        val at = currentFrame + 1
        updateActiveScene { TimelineOps.insertFrames(it, at, 1) }
        currentFrame = at.coerceIn(0, activeScene.frameCount - 1)
        requestRender()
    }

    fun removeFrame() {
        if (activeScene.frameCount <= 1) return
        updateActiveScene { TimelineOps.removeFrames(it, currentFrame, 1) }
        currentFrame = currentFrame.coerceIn(0, activeScene.frameCount - 1)
        requestRender()
    }

    fun extendExposure() {
        updateActiveScene { TimelineOps.extendExposure(it, currentFrame, 1) }
        requestRender()
    }

    fun duplicateCelToNextFrame() {
        val layer = activeLayer ?: return
        val src = TimelineOps.explicitCel(layer, currentFrame) ?: return
        val targetFrame = currentFrame + 1
        if (targetFrame >= activeScene.frameCount) {
            updateActiveScene { TimelineOps.insertFrames(it, targetFrame, 1) }
        }
        val dstSid = mintSurfaceId()
        onCloneSurface?.invoke(src.surfaceId, dstSid)
        updateActiveLayer { TimelineOps.duplicateCel(it, currentFrame, targetFrame, dstSid) }
        currentFrame = targetFrame
        requestRender()
    }

    fun copyCelAtCurrentFrame() {
        val layer = activeLayer ?: return
        val cel = TimelineOps.explicitCel(layer, currentFrame) ?: return
        clipboardCel = cel
        statusMessage = "Copied cel @ frame ${currentFrame + 1}"
    }

    fun cutCelAtCurrentFrame() {
        val layer = activeLayer ?: return
        val cel = TimelineOps.explicitCel(layer, currentFrame) ?: return
        clipboardCel = cel
        updateActiveLayer { TimelineOps.clearCel(it, currentFrame) }
        requestRender()
    }

    fun pasteCelAtCurrentFrame() {
        val clip = clipboardCel ?: return
        val dstSid = mintSurfaceId()
        onCloneSurface?.invoke(clip.surfaceId, dstSid)
        updateActiveLayer { TimelineOps.pasteCel(it, currentFrame, clip, dstSid) }
        requestRender()
    }

    fun clearCelAtCurrentFrame() {
        val layer = activeLayer ?: return
        val cel = TimelineOps.explicitCel(layer, currentFrame) ?: return
        onClearSurface?.invoke(cel.surfaceId)
        updateActiveLayer { TimelineOps.clearCel(it, currentFrame) }
        requestRender()
    }

    // ---- Layer stack operations ---------------------------------------------

    fun selectLayer(id: String) {
        if (activeScene.layerById(id) != null) {
            activeLayerId = id
        }
    }

    fun addLayer() {
        val nextNum = activeScene.layers.size + 1
        val newLayer = Layer(
            name = "Layer $nextNum",
            cels = mapOf(0 to Cel(surfaceId = mintSurfaceId())),
        )
        updateActiveScene { s -> s.copy(layers = s.layers + newLayer) }
        activeLayerId = newLayer.id
        requestRender()
    }

    fun deleteLayer(id: String) {
        val scene = activeScene
        if (scene.layers.size <= 1) return
        val nextActive = LayerOps.activeAfterDelete(scene, id, activeLayerId)
        updateActiveScene { LayerOps.delete(it, id) }
        activeLayerId = nextActive
        requestRender()
    }

    fun moveLayerUp(id: String) {
        updateActiveScene { LayerOps.moveUp(it, id) }
        requestRender()
    }

    fun moveLayerDown(id: String) {
        updateActiveScene { LayerOps.moveDown(it, id) }
        requestRender()
    }

    fun renameLayer(id: String, newName: String) {
        updateActiveScene { LayerOps.rename(it, id, newName) }
    }

    fun toggleLayerVisible(id: String) {
        updateActiveScene { LayerOps.toggleVisible(it, id) }
        requestRender()
    }

    fun toggleLayerLocked(id: String) {
        updateActiveScene { LayerOps.toggleLocked(it, id) }
    }

    fun setLayerOpacity(id: String, opacity: Float) {
        updateActiveScene { LayerOps.setOpacity(it, id, opacity) }
        requestRender()
    }

    fun setLayerBlendMode(id: String, mode: BlendMode) {
        updateActiveScene { LayerOps.setBlendMode(it, id, mode) }
        requestRender()
    }

    // ---- Viewport navigation ------------------------------------------------

    fun fitViewport(viewW: Float, viewH: Float) {
        if (viewW <= 0f || viewH <= 0f) return
        viewport = ViewportTransform.fit(
            canvasW = project.canvas.widthPx.toFloat(),
            canvasH = project.canvas.heightPx.toFloat(),
            viewW = viewW,
            viewH = viewH,
        )
        requestRender()
    }

    fun zoom100(viewW: Float, viewH: Float) {
        val cx = (viewW - project.canvas.widthPx) * 0.5f
        val cy = (viewH - project.canvas.heightPx) * 0.5f
        viewport = ViewportTransform(1f, 0f, cx, cy)
        requestRender()
    }

    fun requestRender() {
        onRequestRender?.invoke()
    }

    // ---- Internal state helpers ---------------------------------------------

    private fun updateActiveLayer(transform: (Layer) -> Layer) {
        val lid = activeLayer?.id ?: return
        updateActiveScene { s ->
            s.copy(layers = s.layers.map { if (it.id == lid) transform(it) else it })
        }
    }

    private fun updateActiveScene(transform: (Scene) -> Scene) {
        val sid = activeScene.id
        project = project.copy(
            scenes = project.scenes.map { if (it.id == sid) transform(it) else it },
            modifiedAtEpochMs = System.currentTimeMillis(),
        )
    }

    companion object {
        fun createDefaultProject(): Project {
            val bgLayer = Layer(
                name = "Sketch",
                cels = mapOf(0 to Cel(surfaceId = 1L)),
            )
            val inkLayer = Layer(
                name = "Ink",
                cels = mapOf(0 to Cel(surfaceId = 2L)),
            )
            val scene = Scene(
                name = "Scene 1",
                frameCount = 12,
                layers = listOf(bgLayer, inkLayer),
            )
            return Project(
                name = "Untitled Animation",
                canvas = CanvasSpec(widthPx = 1280, heightPx = 720, fps = 12),
                scenes = listOf(scene),
            )
        }
    }
}
