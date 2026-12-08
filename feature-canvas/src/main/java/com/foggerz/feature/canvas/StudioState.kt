package com.foggerz.feature.canvas

import kotlin.math.roundToInt
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import com.foggerz.core.model.BlendMode
import com.foggerz.core.model.Brush
import com.foggerz.core.model.CanvasSpec
import com.foggerz.core.model.Cel
import com.foggerz.core.model.DefaultBrushes
import com.foggerz.core.model.Layer
import com.foggerz.core.model.LayerOps
import com.foggerz.core.model.PlaybackOps
import com.foggerz.core.model.OnionGhost
import com.foggerz.core.model.OnionSkinPlanner
import com.foggerz.core.model.OnionSkinSettings
import com.foggerz.core.model.Project
import com.foggerz.core.model.RecentColors
import com.foggerz.core.model.RgbaColor
import com.foggerz.core.model.Scene
import com.foggerz.core.model.PhraseSegment
import com.foggerz.core.model.RadialPattern
import com.foggerz.core.model.RadialPhrases
import com.foggerz.core.model.RadialRecipes
import com.foggerz.core.model.RadialScore
import com.foggerz.core.model.ScoreSection
import com.foggerz.core.model.TimingPhrase
import com.foggerz.core.model.TimingRecipe
import com.foggerz.core.model.RadialPatterns
import com.foggerz.core.model.TimelineOps
import com.foggerz.engine.gl.LightPosition
import com.foggerz.engine.gl.LightSphere
import com.foggerz.engine.gl.PaintEngine
import java.util.concurrent.atomic.AtomicLong

/**
 * Observable studio state. Holds the document [Project] plus the current editing
 * context (active scene/layer/frame, brush, color, playback state). The Compose UI
 * reads from here; the canvas writes pixels via the engine and only updates model
 * structure (which cel exists) through this class.
 */
class StudioState : ViewModel() {

    var project by mutableStateOf(newProject())
        private set

    var activeLayerId by mutableStateOf(project.activeScene!!.layers.first().id)
    var currentFrame by mutableStateOf(0)
        private set
    var brush by mutableStateOf<Brush>(DefaultBrushes.ink)
    var color by mutableStateOf(RgbaColor.BLACK)
    /** Most-recently-used colours for the picker's "recent" row. */
    var recentColors by mutableStateOf(RecentColors.empty())
        private set
    /** Whether the colour picker dialog is open. */
    var showColorPicker by mutableStateOf(false)
    /** Whether the eyedropper tool is armed (next canvas tap samples a colour). */
    var eyedropperActive by mutableStateOf(false)
    /** Whether the bucket/fill tool is armed (next canvas tap flood-fills). */
    var fillActive by mutableStateOf(false)
    /** Whether the brush settings panel is open. */
    var showBrushSettings by mutableStateOf(false)
    /** Whether the brush library dialog is open. */
    var showBrushLibrary by mutableStateOf(false)

    /** Glass Horizon theme (THEMES orb); persisted by the screen. */
    var glassTheme by mutableStateOf(GlassThemeKind.ROSE)

    /** The LINE orb's active drawing mode (freehand / line / rect / ellipse). */
    var shapeMode by mutableStateOf(ShapeMode.FREE)

    /** Timing recipes (radial-timing-recipes.js): seeded with the built-in
     *  patterns; SAVE RHYTHM in the TIMING panel appends the active layer's
     *  current rhythm. Persisted by the screen (SharedPreferences JSON). */
    val timingRecipes = mutableStateListOf<TimingRecipe>().apply {
        addAll(RadialPatterns.PATTERNS.map { TimingRecipe(it.id, it.label, it.values) })
    }

    /** The active layer's current hold rhythm (cel spans in frame order). */
    fun currentRhythmValues(): List<Int> {
        val indices = activeLayer.cels.keys.sorted()
        if (indices.isEmpty()) return emptyList()
        return indices.mapIndexed { i, frame ->
            val next = if (i + 1 < indices.size) indices[i + 1] else scene.frameCount
            RadialPatterns.clampHold(next - frame)
        }
    }

    /** Saves the active layer's rhythm as a new recipe (sanitized + uniquified). */
    fun saveCurrentAsRecipe() {
        logEvent("rhythm saved as recipe")
        val values = RadialRecipes.minimalPeriod(currentRhythmValues())
        if (values.isEmpty()) {
            statusMessage = "No cels to save as a recipe"
            return
        }
        val candidate = TimingRecipe(
            id = "custom",
            name = "Custom ${timingRecipes.count { it.id.startsWith("custom") } + 1}",
            values = values,
        )
        val cleaned = RadialRecipes.sanitizeLibrary(timingRecipes + candidate, System.currentTimeMillis())
        timingRecipes.clear()
        timingRecipes.addAll(cleaned)
        statusMessage = "Recipe saved: ${cleaned.last().name} (${values.joinToString(",")})"
    }

    /**
     * Compiles phrase [segments] against the recipe library
     * (radial-timing-phrases.js), stores the result as a recipe, and
     * applies it to the active layer.
     */
    fun buildPhrase(segments: List<PhraseSegment>) {
        val phrase = RadialPhrases.createPhrase(segments, timingRecipes)
        if (phrase == null) {
            statusMessage = "Add a segment first"
            return
        }
        val candidate = TimingRecipe(
            id = RadialRecipes.cleanId(phrase.id),
            name = phrase.label,
            values = phrase.values,
        )
        val cleaned = RadialRecipes.sanitizeLibrary(timingRecipes + candidate, System.currentTimeMillis())
        timingRecipes.clear()
        timingRecipes.addAll(cleaned)
        val stored = cleaned.firstOrNull { it.name == candidate.name } ?: cleaned.last()
        applyHoldPattern(stored.toPattern())
        logEvent("phrase compiled: ${stored.name}")
        statusMessage = "Phrase: ${stored.name}"
    }

    /** The recipe library seen as phrases, for score compilation: a compiled
     *  phrase is a recipe here, and any recipe can be a score section. */
    private fun libraryAsPhrases(): List<TimingPhrase> = timingRecipes.map { recipe ->
        TimingPhrase(
            id = recipe.id,
            label = recipe.name,
            segments = emptyList(),
            values = recipe.values,
            signature = RadialRecipes.valuesSignature(recipe.values),
            rawLength = recipe.values.size,
            truncated = false,
        )
    }

    /** Display name for a score built from [sections] (panel preview). */
    fun scoreLabel(sections: List<ScoreSection>): String =
        RadialScore.scoreName(sections, libraryAsPhrases())

    /**
     * Compiles a score — sections chaining library entries
     * (radial-timing-score.js) — stores the result as a recipe, and
     * applies it to the active layer. A score with missing sections is
     * refused, never applied silently.
     */
    fun buildScore(sections: List<ScoreSection>) {
        val score = RadialScore.createScore(sections, libraryAsPhrases())
        if (score == null) {
            statusMessage = "Add a section first"
            return
        }
        if (!score.valid) {
            statusMessage = "Score has ${score.missingArrangements.size} missing section(s) — not applied"
            return
        }
        val candidate = TimingRecipe(
            id = RadialRecipes.cleanId(score.id),
            name = score.label,
            values = score.values,
        )
        val cleaned = RadialRecipes.sanitizeLibrary(timingRecipes + candidate, System.currentTimeMillis())
        timingRecipes.clear()
        timingRecipes.addAll(cleaned)
        val stored = cleaned.firstOrNull { it.name == candidate.name } ?: cleaned.last()
        applyHoldPattern(stored.toPattern())
        logEvent("score compiled: ${stored.name}")
        statusMessage = "Score: ${stored.name}"
    }

    /** Replaces the recipe library (persistence restore), sanitized. */
    fun replaceRecipes(recipes: List<TimingRecipe>) {
        val cleaned = RadialRecipes.sanitizeLibrary(recipes, System.currentTimeMillis())
        if (cleaned.isEmpty()) return
        timingRecipes.clear()
        timingRecipes.addAll(cleaned)
    }

    /**
     * Applies a radial hold [pattern] to the active layer's cels: each cel's
     * exposure span becomes the pattern's hold for its frame (the ported
     * [RadialPatterns] assignments), applied left-to-right with the frame
     * shift each change causes.
     */
    fun applyHoldPattern(pattern: RadialPattern) {
        logEvent("timing pattern applied: ${pattern.label}")
        val layer = activeLayer
        val indices = layer.cels.keys.sorted()
        if (indices.isEmpty()) return
        val spanByFrame = HashMap<Int, Int>(indices.size)
        for ((i, f) in indices.withIndex()) {
            val next = if (i + 1 < indices.size) indices[i + 1] else scene.frameCount
            spanByFrame[f] = next - f
        }
        val assignments = RadialPatterns.assignmentsForPattern(
            pattern, indices, holdAt = { spanByFrame[it] ?: 1 },
        )
        var sc = scene
        var shift = 0
        for (a in assignments) {
            sc = TimelineOps.withExposure(sc, layer.id, a.index + shift, a.after)
            shift += a.after - a.before
        }
        if (sc != scene) {
            val before = scene.frameCount
            val rebuilt = sc
            updateScene { rebuilt }
            // Re-timing changes the scene length: say so, so later frame
            // numbers in the log read against the right total.
            if (scene.frameCount != before) {
                logEvent("timeline: $before -> ${scene.frameCount} frames (${pattern.label})")
            }
            clampCurrentFrame("timing pattern")
        }
    }
    /** Tool-modifier toggles surfaced by the modifier rail. */
    var sculptMode by mutableStateOf(false)
    var symmetryEnabled by mutableStateOf(false)
    var perspectiveEnabled by mutableStateOf(false)
    /** Whether the expanded (Fibonacci) timeline panel is open. */
    var timelineExpanded by mutableStateOf(false)
    /** Whether Alt is currently held (e.g. alt-drag duplicates a layer on the timeline). */
    var altPressed by mutableStateOf(false)
    /** Id of the layer currently being renamed (shows the rename dialog), or null. */
    var renamingLayerId by mutableStateOf<String?>(null)

    /**
     * Sets the active colour and records the *previous* colour in recents, so the recent
     * row fills with colours the artist has actually committed to (not every intermediate
     * value dragged through on a slider). Call when a colour is confirmed/selected.
     */
    fun commitColor(newColor: RgbaColor) {
        if (newColor.toArgb() != color.toArgb()) {
            recentColors = recentColors.add(color)
        }
        color = newColor
    }
    /** Multi-frame onion-skin configuration (range, falloff, tints). */
    var onionSkin by mutableStateOf(OnionSkinSettings())
    /** Whether the onion-skin settings panel is open. */
    var showOnionSettings by mutableStateOf(false)
    var isPlaying by mutableStateOf(false)
        private set
    var showChecker by mutableStateOf(false)

    // Mirror the engine's history availability for the toolbar buttons.
    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set

    // Persistence status surfaced to the UI (e.g. a snackbar / title suffix).
    var statusMessage by mutableStateOf<String?>(null)
    var isBusy by mutableStateOf(false)
        @JvmName("setBusyState") private set

    /** Current viewport zoom as a percentage, shown in the toolbar. */
    var zoomPercent by mutableStateOf(100)
        private set

    fun setZoom(scale: Float) { zoomPercent = (scale * 100f).toInt().coerceAtLeast(1) }

    val scene: Scene get() = project.activeScene!!
    val activeLayer: Layer get() = scene.layerById(activeLayerId) ?: scene.layers.first()

    // --- Engine wiring -------------------------------------------------------

    private val surfaceIds = AtomicLong(1L)
    @Volatile private var engine: CpuPaintEngine? = null

    /** Posted by the engine (GL thread) so the UI can refresh on the main thread. */
    var onUiInvalidate: (() -> Unit)? = null

    /**
     * Called from the renderer once the GL context/engine exists. Hooks the engine's
     * history callback so the undo/redo button enabled-state stays in sync. The callback
     * fires on the GL thread, so we marshal the snapshot of flags and let the host repost
     * to the main thread via [onUiInvalidate].
     */
    fun bindEngine(e: CpuPaintEngine) {
        engine = e
        e.onHistoryChanged = {
            canUndo = e.canUndo
            canRedo = e.canRedo
            onUiInvalidate?.invoke()
        }
        e.drawListProvider = { buildDrawList() }
        e.onStrokeStats = { stats ->
            lastStrokeProbe = stats
            logEvent(
                "stroke: ${stats.dabCount} dabs, rect ${stats.dirtyW}x${stats.dirtyH}" +
                    " @ ${stats.dirtyX},${stats.dirtyY}, texture non-transparent" +
                    " ${stats.beforeNonTransparent} -> ${stats.afterNonTransparent}" +
                    " (of ${stats.sampledPixels} sampled in the dirty rect, stride 4)," +
                    " flattened composite non-transparent ${stats.flattenNonTransparent}" +
                    " (whole canvas, stride 16; ≈${stats.flattenNonTransparent * 16} px)" +
                    " | ${stats.probeDetail}",
            )
        }
    }

    /** Canvas paper shape (the web app's CIRCLE / SQUARE toggle). */
    var canvasShape by mutableStateOf(com.foggerz.core.common.CanvasShape.SQUARE)

    /** The Light Sphere's sun position (Steven's light-sphere work). */
    var lightAzimuth by mutableStateOf(135f)
    var lightElevation by mutableStateOf(55f)

    /** Motion blur amount 0..1: during playback, neighbouring frames ghost in. */
    var motionBlur by mutableStateOf(0f)

    /** Stats of the most recent stroke, from the engine (see PaintEngine.StrokeStats). */
    @Volatile var lastStrokeProbe: PaintEngine.StrokeStats? = null

    /**
     * Session event log for the exportable report (newest last, capped).
     * Was capped at 200: one light-sphere drag logged ~200 samples and pushed
     * the whole earlier session out of the report. Continuous controls now log
     * once per gesture, and the cap is generous.
     */
    val sessionLog = mutableStateListOf<String>()

    fun logEvent(text: String) {
        sessionLog += text
        while (sessionLog.size > SESSION_LOG_CAP) sessionLog.removeAt(0)
    }

    private fun String.jsonEsc(): String =
        replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ")

    /** The full session report as JSON (Steven's exportable debug report). */
    fun reportJson(): String {
        val probe = lastStrokeProbe
        val probeJson = if (probe == null) "null" else
            "{\"dabs\": ${probe.dabCount}, \"dirtyRect\": [${probe.dirtyX}, ${probe.dirtyY}, " +
                "${probe.dirtyW}, ${probe.dirtyH}], \"beforeNonTransparent\": ${probe.beforeNonTransparent}, " +
                "\"afterNonTransparent\": ${probe.afterNonTransparent}, \"sampledPixels\": ${probe.sampledPixels}, \"flattenNonTransparent\": ${probe.flattenNonTransparent}, \"probe\": \"${probe.probeDetail.jsonEsc()}\"}"
        val events = sessionLog.joinToString(", ") { "\"${it.jsonEsc()}\"" }
        return "{\n" +
            "  \"app\": \"FoggerZ\",\n" +
            "  \"build\": {" + BuildInfo.current.jsonFields() + "},\n" +
            "  \"frame\": ${currentFrame + 1}, \"frames\": ${scene.frameCount}, \"fps\": ${project.canvas.fps},\n" +
            "  \"canvas\": {\"width\": ${project.canvas.widthPx}, \"height\": ${project.canvas.heightPx}, \"shape\": \"${canvasShape.name}\", \"lightAzimuth\": ${lightAzimuth.roundToInt()}, \"lightElevation\": ${lightElevation.roundToInt()}},\n" +
            "  \"layers\": ${scene.layers.size}, \"celsActiveLayer\": ${activeLayer.cels.size},\n" +
            "  \"brush\": \"${brush.name.jsonEsc()}\", \"brushSize\": ${brush.sizePx}, \"theme\": \"${glassTheme.name}\",\n" +
            "  \"undo\": $canUndo, \"redo\": $canRedo,\n" +
            "  \"lastStroke\": $probeJson,\n" +
            "  \"events\": [$events]\n" +
            "}"
    }

    /** The same session report as Markdown. */
    fun reportMarkdown(): String {
        val probe = lastStrokeProbe
        val probeMd = if (probe == null) "none yet" else
            "${probe.dabCount} dabs, rect ${probe.dirtyW}x${probe.dirtyH} @ ${probe.dirtyX},${probe.dirtyY}, " +
                "texture non-transparent ${probe.beforeNonTransparent} -> ${probe.afterNonTransparent} " +
                "(of ${probe.sampledPixels} sampled), flattened composite non-transparent ${probe.flattenNonTransparent}"
        val events = sessionLog.joinToString("\n") { "- $it" }
        val b = BuildInfo.current
        return "# FoggerZ session report\n\n" +
            "- Build ${b.versionName} (${b.versionCode}) · ${b.gitSha} · ${b.branch} · ${b.buildType}\n" +
            "- Frame ${currentFrame + 1}/${scene.frameCount} · ${project.canvas.fps} fps\n" +
            "- Canvas ${project.canvas.widthPx}x${project.canvas.heightPx} · shape ${canvasShape.name}\n" +
            "- Layers ${scene.layers.size} · cels on active layer ${activeLayer.cels.size}\n" +
            "- Brush ${brush.name} · size ${brush.sizePx} · theme ${glassTheme.name}\n" +
            "- Undo $canUndo · redo $canRedo\n" +
            "- Last stroke: $probeMd\n\n" +
            "## Events\n\n$events\n"
    }

    /**
     * Returns the surface id for the active cel at the current frame, minting a new id
     * (and recording the cel in the model) if none exists yet. The pixel store is
     * created lazily by the engine on first draw. Callers must only invoke this when
     * a stroke, shape, or fill is actually committing — never for sampling or
     * navigation touches (audit W2).
     */
    fun ensureActiveCel(): Long {
        val layer = activeLayer
        val existing = layer.cels[currentFrame]
        if (existing != null) return existing.surfaceId
        val sid = surfaceIds.getAndIncrement()
        updateLayer(layer.id) { it.copy(cels = it.cels + (currentFrame to Cel(surfaceId = sid))) }
        return sid
    }

    /**
     * Builds the bottom-to-top composite for the current frame, including onion-skin
     * ghosts of the active layer's previous/next cels at reduced opacity.
     */
    /**
     * Builds the flattened bottom-to-top draw list for an arbitrary [frame], honouring
     * layer visibility, opacity, blend mode and frame-holds — but WITHOUT onion skinning.
     * Used by the export pipeline to render any timeline frame independent of the current
     * editing frame.
     */
    fun buildExportDrawList(frame: Int): List<PaintEngine.LayerDrawSpec> {
        val specs = ArrayList<PaintEngine.LayerDrawSpec>()
        for (layer in scene.layers) {
            if (!layer.visible) continue
            val cel = layer.celAt(frame) ?: continue
            specs += PaintEngine.LayerDrawSpec(cel.surfaceId, layer.opacity, layer.blendMode.ordinal)
        }
        return specs
    }

    fun buildDrawList(): List<PaintEngine.LayerDrawSpec> {
        val specs = ArrayList<PaintEngine.LayerDrawSpec>()
        for (layer in scene.layers) {
            if (!layer.visible) continue
            // Onion-skin ghosts (only for the active layer), composited below its drawing.
            if (layer.id == activeLayerId || !onionLayerOnly) {
                val ghosts = OnionSkinPlanner.plan(currentFrame, onionSkin) { frame ->
                    layer.cels[frame]?.surfaceId
                }
                for (g in ghosts) specs += g.toSpec(layer.opacity, layer.blendMode.ordinal)
            }
            // Dissolve playback: the previous drawing fades out under the current one.
            if (isPlaying && dissolve && currentFrame > 0) {
                val prev = layer.celAt(currentFrame - 1)
                val now = layer.celAt(currentFrame)
                if (prev != null && prev.surfaceId != now?.surfaceId) {
                    specs += PaintEngine.LayerDrawSpec(prev.surfaceId, (layer.opacity * 0.45f).coerceIn(0f, 1f), layer.blendMode.ordinal)
                }
            }
            // Motion blur: while playing, the adjacent frames' cels ghost in
            // under the current one (shutter effect), scaled by motionBlur.
            if (isPlaying && motionBlur > 0f) {
                val blurAlpha = (layer.opacity * motionBlur * 0.38f).coerceIn(0f, 1f)
                for (df in intArrayOf(-1, 1)) {
                    val nCel = layer.cels[currentFrame + df] ?: continue
                    specs += PaintEngine.LayerDrawSpec(
                        nCel.surfaceId, blurAlpha, layer.blendMode.ordinal,
                    )
                }
            }
            val cel = layer.celAt(currentFrame) ?: continue
            specs += PaintEngine.LayerDrawSpec(cel.surfaceId, layer.opacity, layer.blendMode.ordinal)
        }
        return specs
    }

    private fun OnionGhost.toSpec(layerOpacity: Float, blendOrdinal: Int) =
        PaintEngine.LayerDrawSpec(
            surfaceId = surfaceId,
            opacity = (opacity * layerOpacity).coerceIn(0f, 1f),
            blendOrdinal = blendOrdinal,
            tintR = tint.r, tintG = tint.g, tintB = tint.b,
            tintStrength = tintStrength,
        )

    fun setBusy(busy: Boolean) { isBusy = busy }

    /**
     * Replaces the in-memory document after a successful load. Resets the editing context
     * to the loaded project's first scene/layer/frame and advances the surface-id counter
     * past every id used by the document so newly drawn cels never collide.
     */
    fun replaceProject(loaded: Project) {
        project = loaded
        val firstScene = loaded.activeScene ?: loaded.scenes.firstOrNull()
        activeLayerId = firstScene?.layers?.firstOrNull()?.id ?: activeLayerId
        if (isPlaying) stopPlayback("playback interrupted")
        val hadFrame = currentFrame
        currentFrame = 0
        logEvent("project loaded/new: \u201c${loaded.name}\u201d, ${scene.frameCount} frames")
        if (hadFrame != 0) logEvent(frameLog("project loaded/new"))
        val maxId = loaded.scenes
            .flatMap { it.layers }
            .flatMap { it.cels.values }
            .maxOfOrNull { it.surfaceId } ?: 0L
        surfaceIds.set(maxId + 1)
        isPlaying = false
    }

    // Continuous frame gestures (ring / timeline / sheet scrub) in progress:
    // key -> label used in the single log line written when the gesture ends.
    private val frameGestures = HashMap<String, String>()
    private var playbackLogFrom = -1

    /** The ONE logged frame setter. Every frame change goes through it. */
    fun setFrame(frame: Int, source: String = "set frame") {
        val next = frame.coerceIn(0, scene.frameCount - 1)
        if (next == currentFrame) return
        currentFrame = next
        if (source !in frameGestures) logEvent(frameLog(source))
    }

    /**
     * A frame change that is a side effect of another logged operation
     * (exposure edit, timing pattern, cel move/duplicate, project load):
     * logged only when the current frame actually moved.
     */
    private fun clampCurrentFrame(source: String) {
        val before = currentFrame
        currentFrame = currentFrame.coerceIn(0, scene.frameCount - 1)
        if (currentFrame != before) logEvent(frameLog(source))
    }

    /** Start of a continuous scrub: its steps update a single log line. */
    /** [key] identifies the control; [label] is what its end line says. */
    fun beginFrameGesture(key: String, label: String = key) {
        if (key !in frameGestures) frameGestures[key] = label
    }

    /** Relabel a gesture in progress (a ring press that turned into a scrub). */
    fun relabelFrameGesture(key: String, label: String) {
        if (key in frameGestures) frameGestures[key] = label
    }

    /** End of a continuous scrub: exactly one line, `frame -> n / N (label)`. */
    fun endFrameGesture(key: String) {
        frameGestures.remove(key)?.let { logEvent(frameLog(it)) }
    }

    /**
     * "frame -> 3 / 6 (ring tap)": the frame actually selected (clamped by
     * [setFrame]) over the frame count AT THAT MOMENT. Timing patterns and
     * exposure edits change the frame count later in a session, so a bare
     * "frame -> 20" read against the report's final "frames: 6" looked like an
     * unclamped index (device report #1, item 2).
     */
    fun frameLog(source: String): String =
        "frame -> ${currentFrame + 1} / ${scene.frameCount} ($source)"

    /** "light sphere: az 130 el 5 (drag)": one line per light gesture. */
    fun lightLog(source: String): String =
        "light sphere: az ${lightAzimuth.roundToInt()} el ${lightElevation.roundToInt()} ($source)"

    /** Ping-pong playback (bounces at the range ends) — session setting. */
    var pingPong by mutableStateOf(false)
    private var playbackDirection = 1

    fun togglePingPong() {
        pingPong = !pingPong
        playbackDirection = 1
        logEvent(if (pingPong) "playback: ping-pong on" else "playback: ping-pong off")
        statusMessage = if (pingPong) "Ping-pong on — playback bounces at the range ends" else "Ping-pong off"
    }

    fun togglePlay() {
        if (isPlaying) stopPlayback("playback pause") else startPlayback()
    }

    fun stop() = stopPlayback("playback stop")

    private fun startPlayback() {
        isPlaying = true
        playbackLogFrom = currentFrame
    }

    /** Playback logs once, when it stops: `frame -> n / N (playback pause)`, if it moved. */
    private fun stopPlayback(source: String) {
        if (!isPlaying) return
        isPlaying = false
        if (playbackLogFrom >= 0 && playbackLogFrom != currentFrame) logEvent(frameLog(source))
        playbackLogFrom = -1
    }

    /** Milliseconds per frame at the project frame rate (drives the playback loop). */
    val frameDurationMs: Long get() = PlaybackOps.frameDurationMs(project.canvas.fps)

    fun advancePlayback() {
        if (pingPong) {
            val (next, dir) = PlaybackOps.nextPingPong(currentFrame, scene.playbackRange, playbackDirection)
            playbackDirection = dir
            currentFrame = next
            return
        }
        val (next, stillPlaying) = PlaybackOps.nextFrame(currentFrame, scene.playbackRange, scene.loop)
        currentFrame = next
        if (!stillPlaying) stopPlayback("playback end")
    }

    // --- Playback range (in/out points), FPS, loop ---------------------------

    /** Sets the loop in-point to the current frame (pushes the out-point if needed). */
    fun setInPointToCurrent() = updateScene {
        it.copy(playbackRange = PlaybackOps.setInPoint(it.playbackRange, currentFrame, it.frameCount))
    }

    /** Sets the loop out-point to the current frame (pulls the in-point if needed). */
    fun setOutPointToCurrent() = updateScene {
        it.copy(playbackRange = PlaybackOps.setOutPoint(it.playbackRange, currentFrame, it.frameCount))
    }

    /** Resets the playback range to the whole timeline. */
    fun clearPlaybackRange() = updateScene {
        it.copy(playbackRange = PlaybackOps.fullRange(it.frameCount))
    }

    fun toggleLoop() = updateScene { it.copy(loop = !it.loop) }

    /** Changes the project frame rate (clamped to the supported range). */
    fun setFps(fps: Int) {
        project = project.copy(
            canvas = project.canvas.copy(fps = PlaybackOps.clampFps(fps)),
            modifiedAtEpochMs = System.currentTimeMillis(),
        )
    }

    fun addLayer(name: String = "Layer ${scene.layers.size + 1}") {
        val layer = Layer(name = name)
        updateScene { it.copy(layers = it.layers + layer) }
        activeLayerId = layer.id
    }

    /**
     * THE LIGHT SPHERE bake (Steven's prior work — see LIGHT-SPHERE.md):
     * flattens the current frame, relights the composite with the sphere's
     * light, and lays the result on a NEW layer as a cel at the current
     * frame. Non-destructive: the source layers stay untouched.
     */
    fun bakeLightSphere() {
        val eng = engine
        if (eng == null) {
            statusMessage = "Canvas not ready yet"
            return
        }
        val shaded = eng.renderFrameToArgb(buildExportDrawList(currentFrame))
        LightSphere.shadeComposite(
            shaded, project.canvas.widthPx, project.canvas.heightPx,
            LightPosition(azimuthDeg = lightAzimuth, elevationDeg = lightElevation),
        )
        val sid = surfaceIds.getAndIncrement()
        eng.installSurface(sid, shaded)
        val layer = Layer(
            name = "Light Sphere",
            cels = mapOf(currentFrame to Cel(surfaceId = sid)),
        )
        updateScene { it.copy(layers = it.layers + layer) }
        activeLayerId = layer.id
        logEvent("light sphere bake: frame ${currentFrame + 1} -> new layer")
        statusMessage = "Light Sphere baked onto a new layer (frame ${currentFrame + 1})"
    }

    // --- Layer management ----------------------------------------------------

    /** Moves a layer one step toward the top of the stack (composited later/over). */
    fun moveLayerUp(id: String) = updateScene { LayerOps.moveUp(it, id) }

    /** Moves a layer one step toward the bottom of the stack. */
    fun moveLayerDown(id: String) = updateScene { LayerOps.moveDown(it, id) }

    fun renameLayer(id: String, name: String) = updateScene { LayerOps.rename(it, id, name) }

    fun toggleLayerVisible(id: String) = updateScene { LayerOps.toggleVisible(it, id) }

    fun toggleLayerLocked(id: String) = updateScene { LayerOps.toggleLocked(it, id) }

    fun setLayerOpacity(id: String, opacity: Float) = updateScene { LayerOps.setOpacity(it, id, opacity) }

    fun setLayerBlendMode(id: String, mode: BlendMode) = updateScene { LayerOps.setBlendMode(it, id, mode) }

    /**
     * Deletes a layer, keeping at least one in the scene and re-selecting a sensible
     * active layer if the deleted one was active.
     */
    fun deleteLayer(id: String) {
        val nextActive = LayerOps.activeAfterDelete(scene, id, activeLayerId)
        updateScene { LayerOps.delete(it, id) }
        activeLayerId = nextActive
    }

    /** Swaps two layers' positions in the active scene's stack (timeline drag-reorder). */
    fun swapLayers(idA: String, idB: String) {
        if (idA == idB) return
        updateScene { sc ->
            val a = sc.layers.indexOfFirst { it.id == idA }
            val b = sc.layers.indexOfFirst { it.id == idB }
            if (a < 0 || b < 0) sc
            else sc.copy(layers = sc.layers.toMutableList().also { val tmp = it[a]; it[a] = it[b]; it[b] = tmp })
        }
    }

    /**
     * Duplicates a layer directly above the original, as an independent drawing: every
     * cel keeps its frame/transform but gets a fresh cel id and a fresh surface id, with
     * the pixels cloned on the engine thread (mirrors [duplicateCelToNextFrame]). The
     * copy becomes the active layer.
     */
    fun duplicateLayer(id: String) {
        val src = scene.layerById(id) ?: return
        val clones = ArrayList<Pair<Long, Long>>() // old surfaceId -> new surfaceId
        val newCels = src.cels.mapValues { (_, cel) ->
            val newSurfaceId = surfaceIds.getAndIncrement()
            clones += cel.surfaceId to newSurfaceId
            Cel(surfaceId = newSurfaceId, transform = cel.transform)
        }
        val copy = Layer(
            name = "${src.name} copy",
            opacity = src.opacity,
            visible = src.visible,
            locked = src.locked,
            blendMode = src.blendMode,
            cels = newCels,
        )
        updateScene { sc ->
            val idx = sc.layers.indexOfFirst { it.id == id }
            if (idx < 0) sc else sc.copy(layers = sc.layers.toMutableList().also { it.add(idx + 1, copy) })
        }
        if (clones.isNotEmpty()) {
            postEngineWork?.invoke { engine -> clones.forEach { (oldId, newId) -> engine.cloneSurface(oldId, newId) } }
        }
        activeLayerId = copy.id
    }

    /**
     * Picks a brush (TOOLS fan, Brush Lab, brush library). Picking a brush
     * means "draw with this": it disarms the one-shot FILL and PICK tools.
     * Before, a pick left an armed FILL/PICK in place, so the next canvas
     * touch filled or sampled instead of drawing — the pick looked dead.
     * Shape mode (LINE fan) is deliberately kept: shapes draw with the brush.
     */
    fun selectBrush(picked: Brush) {
        brush = picked
        val wasArmed = fillActive || eyedropperActive
        fillActive = false
        eyedropperActive = false
        if (wasArmed) statusMessage = null
        logEvent("brush: ${picked.name}")
    }

    /** Applies a validated edit to the current brush (from the settings panel). */
    fun updateBrush(transform: (Brush) -> Brush) {
        brush = transform(brush)
    }

    // --- Timeline editing ----------------------------------------------------

    /**
     * Posts GPU work to the engine on the GL thread. Used by duplicate/paste to clone a
     * source surface into a fresh one. [requestRender] is supplied by the host so the
     * canvas redraws once the clone lands.
     */
    var postEngineWork: ((block: (CpuPaintEngine) -> Unit) -> Unit)? = null

    /** A copied/cut cel kept for paste. The pixels stay on its [Cel.surfaceId]. */
    var clipboardCel by mutableStateOf<Cel?>(null)
        private set

    val canPaste: Boolean get() = clipboardCel != null
    val hasCelAtCurrentFrame: Boolean get() = activeLayer.cels.containsKey(currentFrame)

    /** True if the active layer has an explicit (drawn) cel at [frame] — drag source test. */
    fun hasCelAt(frame: Int): Boolean = activeLayer.cels.containsKey(frame)

    /**
     * Moves the active layer's explicit cel from [from] to [to] (drag-to-move on the
     * timeline). The cel keeps its surfaceId — only its timeline position changes — so no
     * GPU work is needed. Selects the destination frame afterwards. No-op if there's no
     * cel at [from] or the indices are equal.
     */
    fun moveCel(from: Int, to: Int) {
        if (from == to) return
        if (!activeLayer.cels.containsKey(from)) return
        val dest = to.coerceIn(0, scene.frameCount - 1)
        updateLayer(activeLayerId) { TimelineOps.moveCel(it, from, dest) }
        val before = currentFrame
        currentFrame = dest
        if (before != currentFrame) logEvent(frameLog("cel move"))
    }

    /** Moves a cel on ANY layer (multi-track sheet drags). */
    fun moveCelOnLayer(layerId: String, from: Int, to: Int) {
        if (from == to) return
        val layer = scene.layers.firstOrNull { it.id == layerId } ?: return
        if (!layer.cels.containsKey(from)) return
        val dest = to.coerceIn(0, scene.frameCount - 1)
        updateLayer(layerId) { TimelineOps.moveCel(it, from, dest) }
        logEvent("cel moved: layer ${layer.name} ${from + 1} -> ${dest + 1} (sheet, 1-based)")
    }

    /** Exposure span of the cel at [frame] on the given layer. */
    fun exposureSpanOnLayer(layerId: String, frame: Int): Int {
        val layer = scene.layers.firstOrNull { it.id == layerId } ?: return 1
        if (!layer.cels.containsKey(frame)) return 1
        val nextCel = layer.cels.keys.filter { it > frame }.minOrNull()
        return (nextCel ?: scene.frameCount) - frame
    }

    /** Sets a cel's exposure span on ANY layer via the scene-wide op. */
    fun setExposureOnLayer(layerId: String, frame: Int, newSpan: Int): Boolean {
        if (newSpan < 1) return false
        // Same guard as the ring (setExposure): shrinking removes frames
        // scene-wide, so it is refused when another layer has cels there.
        // The sheet used to skip this check and silently deleted them.
        if (TimelineOps.exposureShrinkBlocked(scene, layerId, frame, newSpan)) {
            statusMessage = "Can't shorten: another layer has cels in those frames"
            logEvent("exposure refused: frame ${frame + 1} x$newSpan")
            return false
        }
        updateScene { TimelineOps.withExposure(it, layerId, frame, newSpan) }
        clampCurrentFrame("exposure change")
        logEvent("exposure set: frame ${frame + 1} x$newSpan")
        return true
    }

    /**
     * Transfers a cel to another layer (sheet drag across rows). Aborts with a
     * status message when the destination frame already holds a cel.
     */
    fun transferCel(fromLayerId: String, toLayerId: String, fromFrame: Int, toFrame: Int) {
        if (fromLayerId == toLayerId) { moveCelOnLayer(fromLayerId, fromFrame, toFrame); return }
        val from = scene.layers.firstOrNull { it.id == fromLayerId } ?: return
        val cel = from.cels[fromFrame] ?: return
        val to = scene.layers.firstOrNull { it.id == toLayerId } ?: return
        val dest = toFrame.coerceIn(0, scene.frameCount - 1)
        if (to.cels.containsKey(dest)) {
            statusMessage = "Frame ${dest + 1} on ${to.name} already has a cel"
            return
        }
        updateLayer(fromLayerId) { it.copy(cels = it.cels - fromFrame) }
        updateLayer(toLayerId) { it.copy(cels = it.cels + (dest to cel)) }
        logEvent("cel transferred: ${from.name} -> ${to.name} @ frame ${dest + 1}")
    }

    /** True when the cel at [frame] shares its pixels with the previous cel. */
    fun isLinkedCel(layerId: String, frame: Int): Boolean {
        val layer = scene.layers.firstOrNull { it.id == layerId } ?: return false
        val cel = layer.cels[frame] ?: return false
        val prev = layer.cels.keys.filter { it < frame }.maxOrNull() ?: return false
        return layer.cels[prev]?.surfaceId == cel.surfaceId
    }

    /** Links the cel at [frame] to the previous cel: same pixels, both ways. */
    fun linkCelToPrevious(layerId: String, frame: Int) {
        val layer = scene.layers.firstOrNull { it.id == layerId } ?: return
        if (!layer.cels.containsKey(frame)) return
        val prev = layer.cels.keys.filter { it < frame }.maxOrNull()
        if (prev == null) {
            statusMessage = "No earlier cel to link to"
            return
        }
        val prevSurface = layer.cels.getValue(prev).surfaceId
        if (layer.cels.getValue(frame).surfaceId == prevSurface) return
        updateLayer(layerId) { it.copy(cels = it.cels + (frame to Cel(surfaceId = prevSurface))) }
        logEvent("cel linked: frame ${frame + 1} <- frame ${prev + 1}")
    }

    /** Unlinks a linked cel by cloning its pixels onto a fresh surface. */
    fun unlinkCel(layerId: String, frame: Int) {
        if (!isLinkedCel(layerId, frame)) return
        val layer = scene.layers.firstOrNull { it.id == layerId } ?: return
        val oldSurface = layer.cels.getValue(frame).surfaceId
        val newId = surfaceIds.getAndIncrement()
        postEngineWork?.invoke { engine -> engine.cloneSurface(oldSurface, newId) }
        updateLayer(layerId) { it.copy(cels = it.cels + (frame to Cel(surfaceId = newId))) }
        logEvent("cel unlinked: frame ${frame + 1}")
    }

    /**
     * Merges [layerId] into the layer below it: for every frame either layer
     * draws on, the two cels are flattened (CPU composite) into a fresh cel on
     * the lower layer, then the upper layer is removed.
     */
    fun mergeLayerDown(layerId: String) {
        val idx = scene.layers.indexOfFirst { it.id == layerId }
        if (idx <= 0) return
        val upper = scene.layers[idx]
        val lower = scene.layers[idx - 1]
        val frames = (upper.cels.keys + lower.cels.keys).sorted()
        if (frames.isEmpty()) return
        val newIds = HashMap<Int, Long>()
        for (f in frames) newIds[f] = surfaceIds.getAndIncrement()
        val w = project.canvas.widthPx
        val h = project.canvas.heightPx
        postEngineWork?.invoke { engine ->
            for ((f, newId) in newIds) {
                val specs = ArrayList<PaintEngine.LayerDrawSpec>()
                lower.celAt(f)?.let {
                    specs += PaintEngine.LayerDrawSpec(it.surfaceId, lower.opacity, lower.blendMode.ordinal)
                }
                upper.celAt(f)?.let {
                    specs += PaintEngine.LayerDrawSpec(it.surfaceId, upper.opacity, upper.blendMode.ordinal)
                }
                val flat = CpuComposite.flatten(specs, { engine.pixelsOrNull(it) }, w, h)
                flat.copyInto(engine.pixels(newId))
            }
        }
        updateScene { sc ->
            val li = sc.layers.indexOfFirst { it.id == layerId } - 1
            if (li < 0) return@updateScene sc
            val lo = sc.layers[li]
            val mergedCels = lo.cels.toMutableMap()
            for ((f, newId) in newIds) mergedCels[f] = Cel(surfaceId = newId)
            val newLayers = sc.layers.toMutableList()
            newLayers[li] = lo.copy(cels = mergedCels)
            newLayers.removeAt(li + 1)
            sc.copy(layers = newLayers)
        }
        activeLayerId = lower.id
        logEvent("layer merged: ${upper.name} into ${lower.name}")
    }

    /** Clears the explicit cel at the current frame on the active layer. */
    fun clearCelAtCurrentFrame() {
        updateLayer(activeLayerId) { TimelineOps.clearCel(it, currentFrame) }
    }

    /** Copies the current frame's explicit cel to the clipboard. */
    fun copyCel() {
        clipboardCel = TimelineOps.explicitCel(activeLayer, currentFrame)
    }

    /** Cut = copy then clear. */
    fun cutCel() {
        val cel = TimelineOps.explicitCel(activeLayer, currentFrame) ?: return
        clipboardCel = cel
        updateLayer(activeLayerId) { TimelineOps.clearCel(it, currentFrame) }
    }

    /**
     * Duplicates the current frame's cel onto the next frame as an independent drawing,
     * cloning its pixels into a fresh surface, then advances to it.
     */
    fun duplicateCelToNextFrame() {
        val src = TimelineOps.explicitCel(activeLayer, currentFrame) ?: return
        val to = currentFrame + 1
        val newId = surfaceIds.getAndIncrement()
        // Ensure room on the timeline if duplicating past the end.
        if (to >= scene.frameCount) updateScene { TimelineOps.insertFrames(it, scene.frameCount, to - scene.frameCount + 1) }
        updateLayer(activeLayerId) { TimelineOps.duplicateCel(it, currentFrame, to, newId) }
        postEngineWork?.invoke { engine -> engine.cloneSurface(src.surfaceId, newId) }
        val before = currentFrame
        currentFrame = to
        if (before != currentFrame) logEvent(frameLog("duplicate cel"))
    }

    /** Pastes the clipboard cel onto the current frame as an independent drawing. */
    fun pasteCel() {
        val clip = clipboardCel ?: return
        val newId = surfaceIds.getAndIncrement()
        updateLayer(activeLayerId) { TimelineOps.pasteCel(it, currentFrame, clip, newId) }
        postEngineWork?.invoke { engine -> engine.cloneSurface(clip.surfaceId, newId) }
    }

    /** Inserts a blank frame at the current position (shifts later cels right). */
    fun insertFrame() {
        updateScene { TimelineOps.insertFrames(it, currentFrame, 1) }
    }

    /** Removes the current frame across all layers (shifts later cels left). */
    fun removeFrame() {
        updateScene { TimelineOps.removeFrames(it, currentFrame, 1) }
        clampCurrentFrame("remove frame")
    }

    /** Timeline-workspace H−/H+: adjusts the current cel's hold by [delta]. */
    fun adjustCurrentHold(delta: Int) {
        logEvent("hold adjusted by $delta")
        val span = exposureSpan(currentFrame)
        if (!setExposure(currentFrame, (span + delta).coerceIn(1, 64))) {
            statusMessage = "No cel at this frame to hold"
        }
    }

    /** Holds the current drawing [holdFrames] longer by inserting frames after it. */
    fun extendExposure(holdFrames: Int = 1) {
        updateScene { TimelineOps.extendExposure(it, currentFrame, holdFrames) }
    }

    /**
     * The exposure span (in frames) of the cel starting at [frame] on the ACTIVE layer:
     * frames until the next explicit cel on that layer, or to the end of the scene.
     * Returns 1 when there is no cel at [frame].
     */
    fun exposureSpan(frame: Int): Int {
        val layer = activeLayer
        if (!layer.cels.containsKey(frame)) return 1
        val nextCel = layer.cels.keys.filter { it > frame }.minOrNull()
        return (nextCel ?: scene.frameCount) - frame
    }

    /**
     * Sets the exposure span of the cel at [frame] on the ACTIVE layer to [newSpan]
     * frames via [TimelineOps.withExposure] (timeline edge-stretch gesture). Lengthening
     * inserts frames after [frame]; shortening removes frames from the span's tail —
     * which shifts every layer, so shortening is REFUSED (returns false) when any OTHER
     * layer has an explicit cel in the removed range (it would be destroyed). Returns
     * false for an invalid span or no cel at [frame]; true when applied (including the
     * span-unchanged no-op).
     */
    fun setExposure(frame: Int, newSpan: Int): Boolean {
        if (newSpan < 1) return false
        if (!activeLayer.cels.containsKey(frame)) return false
        if (TimelineOps.exposureShrinkBlocked(scene, activeLayerId, frame, newSpan)) return false
        updateScene { TimelineOps.withExposure(it, activeLayerId, frame, newSpan) }
        clampCurrentFrame("exposure change")
        return true
    }

    // =====================================================================
    // InkFrame parity: frame selection + frame ops, FX, paper, studio modes
    // (inkframesv5 web FRAMES / ACTIONS / FX / LAYERS kids). Ops act on the
    // selected frames when any are selected, else the current frame / whole
    // timeline, exactly like the web build.
    // =====================================================================

    /** Frames picked in the FRAMES ▸ List branch (long-press) or by ALL. */
    var selectedFrames by mutableStateOf<Set<Int>>(emptySet())
    /** Dissolve playback: the previous frame cross-fades under the current one. */
    var dissolve by mutableStateOf(false)
    /** Zen (Actions ▸ Expand / Full): chrome hidden, the frame fills the stage. */
    var zen by mutableStateOf(false)
    /** Actions ▸ Text: high-contrast label capsules. */
    var readableText by mutableStateOf(false)
    /** Actions ▸ Stylus: only the pen draws (fingers navigate). */
    var stylusOnly by mutableStateOf(false)
    /** Actions ▸ Palm: big contact patches and fingers near a live pen are ignored. */
    var palmReject by mutableStateOf(true)
    /** Actions ▸ Pick: what the stylus barrel button does. */
    var barrelMode by mutableStateOf(BarrelMode.PICK)
    /** LINE ▸ QuickShape. */
    var quickShape by mutableStateOf(false)
    /** LINE ▸ Constellation. */
    var constellation by mutableStateOf(false)
    /** LINE ▸ Sym: 1 (off), 2, 4, 6, 8, 12. */
    var symmetry by mutableStateOf(1)
    /** SELECT orb: active marquee + copy-drag toggle. */
    var selectTool by mutableStateOf(SelectTool.NONE)
    var selectionCopy by mutableStateOf(false)
    var hasSelection by mutableStateOf(false)
    /** Actions ▸ Compare: before/after split with vs without the top layer. */
    var compareMode by mutableStateOf(false)
    /** Onion skin: ghost the active layer only (web O·Lay). */
    var onionLayerOnly by mutableStateOf(true)

    val maxFrames: Int get() = com.foggerz.core.model.ProjectTemplates.MAX_FRAMES

    fun cycleSymmetry() {
        val i = SYM_STEPS.indexOf(symmetry)
        symmetry = SYM_STEPS[(i + 1).mod(SYM_STEPS.size)]
        engine?.symmetry = symmetry
        statusMessage = if (symmetry > 1) "Symmetry ×$symmetry" else "Symmetry off"
        logEvent("symmetry: $symmetry")
    }

    fun toggleFrameSelection(f: Int) {
        selectedFrames = if (f in selectedFrames) selectedFrames - f else selectedFrames + f
    }

    fun selectAllFrames() {
        selectedFrames = (0 until scene.frameCount).toSet()
        statusMessage = "Selected ${scene.frameCount} frames"
    }

    fun clearFrameSelection() {
        selectedFrames = emptySet()
        statusMessage = "Selection cleared"
    }

    private fun selectedOrCurrent(): List<Int> =
        if (selectedFrames.isNotEmpty()) selectedFrames.filter { it < scene.frameCount }.sorted() else listOf(currentFrame)

    /** Frames left before MAX_FRAMES; reports when [want] is capped. */
    private fun capFrames(want: Int, what: String): Int {
        val room = maxFrames - scene.frameCount
        if (room <= 0) { statusMessage = "$what: frame limit reached ($maxFrames)"; return 0 }
        if (want > room) statusMessage = "$what: capped at $maxFrames frames"
        return want.coerceAtMost(room)
    }

    /** FRAMES ▸ Add / +4: [count] new blank drawings after the current frame. */
    fun insertBlankFrames(count: Int) {
        val n = capFrames(count.coerceIn(1, 48), "Insert")
        if (n <= 0) return
        val at = currentFrame + 1
        val heldThrough = activeLayer.celAt(currentFrame)
        val nextWasHold = at < scene.frameCount && !activeLayer.cels.containsKey(at)
        updateScene { TimelineOps.insertFrames(it, at, n) }
        val layerId = activeLayerId
        val blanks = (0 until n).associate { (at + it) to Cel(surfaceId = surfaceIds.getAndIncrement()) }
        // The frame after the inserted run keeps showing what it showed.
        val keep = if (nextWasHold && heldThrough != null) mapOf((at + n) to heldThrough) else emptyMap()
        updateLayer(layerId) { it.copy(cels = it.cels + blanks + keep) }
        val before = currentFrame
        currentFrame = at
        selectedFrames = emptySet()
        logEvent("frames inserted: $n blank at ${at + 1}")
        if (before != currentFrame) logEvent(frameLog("insert frames"))
        statusMessage = if (n == 1) "Frame added" else "$n frames added"
    }

    /** FRAMES ▸ Dup: copies the current frame (every layer) into a new frame after it. */
    fun duplicateFrame() {
        if (capFrames(1, "Duplicate") <= 0) return
        val src = currentFrame
        val at = src + 1
        val sources = scene.layers.mapNotNull { l -> l.celAt(src)?.let { l.id to it.surfaceId } }
        updateScene { TimelineOps.insertFrames(it, at, 1) }
        val clones = sources.map { (lid, sid) -> Triple(lid, sid, surfaceIds.getAndIncrement()) }
        updateScene { sc ->
            sc.copy(layers = sc.layers.map { l ->
                val c = clones.firstOrNull { it.first == l.id } ?: return@map l
                l.copy(cels = l.cels + (at to Cel(surfaceId = c.third)))
            })
        }
        postEngineWork?.invoke { e -> for (c in clones) e.cloneSurface(c.second, c.third) }
        currentFrame = at
        logEvent("frame duplicated: ${src + 1} -> ${at + 1}")
        logEvent(frameLog("duplicate frame"))
        statusMessage = "Frame duplicated"
    }

    /** FRAMES ▸ Del: deletes the selected frames (or the current one); never the last frame. */
    fun deleteFrames() {
        val idxs = selectedOrCurrent()
        if (scene.frameCount - idxs.size < 1) { statusMessage = "Need at least one frame"; return }
        for (f in idxs.sortedDescending()) updateScene { TimelineOps.removeFrames(it, f, 1) }
        selectedFrames = emptySet()
        clampCurrentFrame("delete frames")
        logEvent("frames deleted: ${idxs.size}")
        statusMessage = if (idxs.size == 1) "Frame deleted" else "${idxs.size} frames deleted"
    }

    /**
     * Rewrites frames [range] of every layer so frame `range.first + k` shows
     * what `order[k]` showed (an index into the old timeline). Holds are
     * re-derived (consecutive identical drawings collapse back into one cel),
     * and the frame after the range keeps its drawing.
     */
    private fun remapFrames(range: IntRange, order: List<Int>) {
        updateScene { sc ->
            sc.copy(layers = sc.layers.map { l ->
                val visible = order.map { l.celAt(it) }
                val after = range.last + 1
                val keepAfter = if (after < sc.frameCount && !l.cels.containsKey(after)) l.celAt(after) else null
                val cels = l.cels.filterKeys { it !in range }.toMutableMap()
                var prev: Long? = l.celAt(range.first - 1)?.surfaceId
                for ((k, cel) in visible.withIndex()) {
                    val f = range.first + k
                    val sid = cel?.surfaceId
                    if (sid != prev || k == 0) {
                        if (cel != null) cels[f] = cel
                        else if (prev != null) cels[f] = Cel(surfaceId = surfaceIds.getAndIncrement()) // ends a hold with blank
                    }
                    prev = sid
                }
                if (keepAfter != null && keepAfter.surfaceId != prev) cels[after] = keepAfter
                l.copy(cels = cels)
            })
        }
    }

    /** FRAMES ▸ Rev: reverses the selected frames (2+), else the whole timeline. */
    fun reverseFrames() {
        val idxs = if (selectedFrames.size >= 2) selectedFrames.sorted() else (0 until scene.frameCount).toList()
        if (idxs.size < 2) { statusMessage = "Select 2+ frames to reverse"; return }
        // Contiguous runs only reverse cleanly; reverse the span they cover.
        val range = idxs.first()..idxs.last()
        remapFrames(range, range.reversed().toList())
        logEvent("frames reversed: ${range.first + 1}..${range.last + 1}")
        statusMessage = "Reversed ${range.count()} frames"
    }

    /** FRAMES ▸ Ping: appends the reversed interior so the loop reads A-B-C-B-A. */
    fun pingPongFrames() {
        val seq = if (selectedFrames.size >= 2) selectedFrames.sorted() else (0 until scene.frameCount).toList()
        if (seq.size < 2) { statusMessage = "Need 2+ frames for ping-pong"; return }
        val tail0 = if (seq.size == 2) listOf(seq[0]) else seq.subList(1, seq.size - 1).reversed()
        val n = capFrames(tail0.size, "Ping-pong")
        if (n <= 0) return
        val tail = tail0.take(n)
        val at = seq.last() + 1
        // Snapshot what each tail frame shows BEFORE inserting.
        val shows = scene.layers.associate { l -> l.id to tail.map { l.celAt(it) } }
        updateScene { TimelineOps.insertFrames(it, at, n) }
        val clones = ArrayList<Pair<Long, Long>>()
        updateScene { sc ->
            sc.copy(layers = sc.layers.map { l ->
                val list = shows[l.id] ?: return@map l
                val cels = l.cels.toMutableMap()
                var prev: Long? = l.celAt(at - 1)?.surfaceId
                for ((k, cel) in list.withIndex()) {
                    val f = at + k
                    if (cel == null) {
                        if (prev != null) cels[f] = Cel(surfaceId = surfaceIds.getAndIncrement())
                        prev = null
                        continue
                    }
                    val nid = surfaceIds.getAndIncrement()
                    clones += cel.surfaceId to nid
                    cels[f] = Cel(surfaceId = nid)
                    prev = cel.surfaceId
                }
                // Keep whatever followed the inserted run.
                val after = at + n
                if (after < sc.frameCount && !l.cels.containsKey(after)) l.celAt(at - 1)?.let { cels[after] = it }
                l.copy(cels = cels)
            })
        }
        postEngineWork?.invoke { e -> for ((s, d) in clones) e.cloneSurface(s, d) }
        selectedFrames = (at until at + n).toSet()
        logEvent("ping-pong baked: $n frames at ${at + 1}")
        statusMessage = "Ping-pong · +$n frames"
    }

    /** FRAMES ▸ Twos: every selected drawing (or the current one) holds for 2. */
    fun setOnTwos() {
        val idxs = selectedOrCurrent().filter { activeLayer.cels.containsKey(it) }
        if (idxs.isEmpty()) { statusMessage = "No drawing here to put on twos"; return }
        for (f in idxs.sortedDescending()) setExposure(f, 2)
        statusMessage = "On twos · ${idxs.size} frame${if (idxs.size == 1) "" else "s"}"
        logEvent("on twos: ${idxs.size}")
    }

    /** FRAMES ▸ H+ / H−: holds of the selected drawings (or the current one), 1..8. */
    fun adjustHolds(delta: Int) {
        val idxs = selectedOrCurrent().filter { activeLayer.cels.containsKey(it) }
        if (idxs.isEmpty()) { statusMessage = "No drawing here to hold"; return }
        for (f in idxs.sortedDescending()) setExposure(f, (exposureSpan(f) + delta).coerceIn(1, 8))
        statusMessage = "Hold ${if (delta > 0) "+" else "−"} · ${idxs.size} frame${if (idxs.size == 1) "" else "s"}"
        logEvent("hold ${if (delta > 0) "+" else "-"}: ${idxs.size}")
    }

    /** FRAMES ▸ Clear / ACTIONS ▸ Clear: wipes the current drawing's pixels (undoable). */
    fun clearCurrentPixels(): Boolean {
        val cel = activeLayer.celAt(currentFrame) ?: return false
        val changed = engine?.clearSurface(cel.surfaceId) ?: false
        statusMessage = if (changed) "Frame cleared" else "Nothing to clear"
        if (changed) logEvent("frame cleared: ${currentFrame + 1}")
        return changed
    }

    /** FX ▸ Bloom / Sparkle / Chroma on the current drawing (undoable). */
    fun applyFx(kind: FxKind): Boolean {
        val eng = engine ?: return false
        val cel = activeLayer.celAt(currentFrame)
        if (cel == null) { statusMessage = "Draw something first"; return false }
        val w = project.canvas.widthPx
        val h = project.canvas.heightPx
        val changed = eng.applyOp(cel.surfaceId) { px ->
            when (kind) {
                FxKind.BLOOM -> PixelFx.bloom(px, w, h)
                FxKind.SPARKLE -> PixelFx.sparkle(px, w, h, seed = (System.nanoTime() and 0xFFFF).toInt())
                FxKind.CHROMA -> PixelFx.chroma(px, w, h)
            }
        }
        statusMessage = if (changed) "${kind.title} applied" else "${kind.title}: nothing bright enough"
        logEvent("fx ${kind.name.lowercase()}: ${if (changed) "applied" else "no change"}")
        return changed
    }

    /** Layers ▸ Flat: merges every layer down into one. */
    fun flattenLayers() {
        var guard = 0
        while (scene.layers.size > 1 && guard++ < 64) mergeLayerDown(scene.layers.last().id)
        statusMessage = "Flattened"
    }

    /** Layers ▸ Blend: cycles the active layer's blend mode. */
    fun cycleBlend() {
        val next = BlendMode.entries[(activeLayer.blendMode.ordinal + 1) % BlendMode.entries.size]
        setLayerBlendMode(activeLayerId, next)
        statusMessage = "Blend · ${next.displayName}"
    }

    /** Layers ▸ Import: lays an image (fit-centred) on a new layer at the current frame. */
    fun importImageLayer(argb: IntArray, srcW: Int, srcH: Int, name: String = "Imported") {
        val eng = engine ?: run { statusMessage = "Canvas not ready yet"; return }
        val w = project.canvas.widthPx
        val h = project.canvas.heightPx
        val fitted = PixelFx.fitInto(argb, srcW, srcH, w, h)
        val sid = surfaceIds.getAndIncrement()
        eng.installSurface(sid, fitted)
        val layer = Layer(name = name, cels = mapOf(currentFrame to Cel(surfaceId = sid)))
        updateScene { it.copy(layers = it.layers + layer) }
        activeLayerId = layer.id
        logEvent("image imported: ${srcW}x$srcH -> layer")
        statusMessage = "Image imported on a new layer"
    }

    /** Actions ▸ Paper: the paper colour (project-wide; shown on screen and in exports). */
    val paperArgb: Int get() = project.canvas.backgroundColor.toArgb()

    fun setPaper(argb: Int) {
        project = project.copy(
            canvas = project.canvas.copy(backgroundColor = RgbaColor.fromArgb(argb)),
            modifiedAtEpochMs = System.currentTimeMillis(),
        )
        logEvent("paper: #${"%08X".format(argb)}")
    }

    fun cyclePaper() {
        val next = com.foggerz.core.model.ProjectPaper.next(paperArgb)
        setPaper(next.argb)
        statusMessage = "Paper · ${next.displayName}"
    }

    /** Onion depth (web O·Depth dial, 0..8 frames each way; 0 = off). */
    fun setOnionDepth(d: Int) {
        val depth = d.coerceIn(0, OnionSkinSettings.MAX_RANGE)
        onionSkin = onionSkin.copy(enabled = depth > 0, framesBefore = depth, framesAfter = depth)
    }

    /** Draw list without the top visible layer (Compare's "before" side). */
    fun buildDrawListWithoutTop(): List<PaintEngine.LayerDrawSpec> {
        val top = scene.layers.lastOrNull { it.visible }?.id
        val specs = ArrayList<PaintEngine.LayerDrawSpec>()
        for (layer in scene.layers) {
            if (!layer.visible || layer.id == top) continue
            val cel = layer.celAt(currentFrame) ?: continue
            specs += PaintEngine.LayerDrawSpec(cel.surfaceId, layer.opacity, layer.blendMode.ordinal)
        }
        return specs
    }

    /** Replaces the document with a starter template (Start overlay / NEW). */
    fun startFromTemplate(t: com.foggerz.core.model.ProjectTemplate) {
        replaceProject(com.foggerz.core.model.ProjectTemplates.create(t))
        selectedFrames = emptySet()
        logEvent("template: ${t.id} ${t.widthPx}x${t.heightPx} ${t.frameCount}f @${t.fps}")
        statusMessage = "New · ${t.name}"
    }

    fun updateLayer(id: String, transform: (Layer) -> Layer) {
        updateScene { sc -> sc.copy(layers = sc.layers.map { if (it.id == id) transform(it) else it }) }
    }

    private fun updateScene(transform: (Scene) -> Scene) {
        project = project.copy(
            scenes = project.scenes.map { if (it.id == scene.id) transform(it) else it },
            modifiedAtEpochMs = System.currentTimeMillis(),
        )
    }

    companion object {
        const val SESSION_LOG_CAP = 2000

        /** InkFrame's default document: Classic sketch (1024×768, 12 fps, 1 frame, blush paper). */
        fun newProject(): Project =
            com.foggerz.core.model.ProjectTemplates.create(com.foggerz.core.model.ProjectTemplates.classic)

        val SYM_STEPS = listOf(1, 2, 4, 6, 8, 12)
    }
}

/** What the stylus barrel button does (Actions ▸ Pick cycles it). */
enum class BarrelMode(val title: String) { PICK("Pick"), ERASE("Erase"), OFF("Off") }

/** FX orb one-shot filters (web Bloom / Sparkle / Chroma). */
enum class FxKind(val title: String) { BLOOM("Bloom"), SPARKLE("Sparkle"), CHROMA("Chroma") }
