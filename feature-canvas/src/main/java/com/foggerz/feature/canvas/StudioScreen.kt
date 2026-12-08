package com.foggerz.feature.canvas

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AddBox
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.CopyAll
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.MoreTime
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FormatColorFill
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.FirstPage
import androidx.compose.material.icons.filled.LastPage
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.TextButton
import com.foggerz.core.common.CanvasShape
import com.foggerz.core.model.BrushAdjustments
import com.foggerz.core.model.Project
import com.foggerz.core.model.RadialRecipes
import com.foggerz.core.model.OnionSkinSettings
import com.foggerz.core.model.Hsv
import com.foggerz.core.model.RgbaColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import com.foggerz.core.model.BlendMode
import com.foggerz.core.model.Brush
import com.foggerz.core.model.DefaultBrushes
import com.foggerz.core.model.ExportPlanner
import com.foggerz.core.model.MediaTypes
import kotlinx.coroutines.delay

/**
 * The top-level studio UI: top toolbar, the central GL canvas, and the
 * bottom timeline (transport controls + the fluid frame strip). The generic
 * rail/panel shell was erased 2026-11-28 at Steven's direction; the Glass
 * Horizon shell replaces it. Engine/state wiring is unchanged.
 */
@Composable
fun StudioScreen(
    state: StudioState = viewModel(),
    /**
     * Screenshot/preview seam (Roborazzi, JVM): opens fans/panels up front so
     * a render can show each orb's fan without synthetic taps. Production
     * callers leave it at the default (everything closed).
     */
    initialUi: StudioUiSeed = StudioUiSeed(),
) {
    var canvasView by remember { mutableStateOf<CanvasView?>(null) }
    val context = LocalContext.current
    val resolver = context.contentResolver
    // Autosave session slot (see the autosave effects below the theme ones).
    val autosaveFile = remember { java.io.File(context.filesDir, "autosave.foggerz") }
    var lastAutosaved by remember { mutableStateOf<Project?>(null) }

    // --- Save the project via SAF (system "create document" picker) ---
    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(MediaTypes.DocumentKind.PROJECT.mimeType),
    ) saveResult@{ uri ->
        val view = canvasView ?: return@saveResult
        if (uri == null) { state.statusMessage = "Save cancelled"; return@saveResult }
        val snapshot = state.project
        state.setBusy(true)
        val out = runCatching { resolver.openOutputStream(uri) }.getOrNull()
        if (out == null) { state.setBusy(false); state.statusMessage = "Couldn't open destination"; return@saveResult }
        view.saveProjectTo(snapshot, out) { result ->
            view.post {
                state.setBusy(false)
                state.statusMessage = result.fold(
                    onSuccess = { "Saved \u201c${snapshot.name}\u201d" },
                    onFailure = { "Save failed: ${it.message}" },
                )
            }
        }
    }

    // --- Open a project via SAF ("open document" picker) ---
    val openLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) openResult@{ uri ->
        val view = canvasView ?: return@openResult
        if (uri == null) { state.statusMessage = "Open cancelled"; return@openResult }
        state.setBusy(true)
        val input = runCatching { resolver.openInputStream(uri) }.getOrNull()
        if (input == null) { state.setBusy(false); state.statusMessage = "Couldn't open file"; return@openResult }
        view.loadProjectFrom(input) { result ->
            view.post {
                state.setBusy(false)
                result.fold(
                    onSuccess = { loaded ->
                        autosaveFile.delete()
                        lastAutosaved = null
                        state.replaceProject(loaded)
                        view.requestRender()
                        state.statusMessage = "Opened \u201c${loaded.name}\u201d"
                    },
                    onFailure = { state.statusMessage = "Open failed: ${it.message}" },
                )
            }
        }
    }

    val onSave: () -> Unit = {
        saveLauncher.launch(MediaTypes.suggestedFileName(state.project.name, MediaTypes.DocumentKind.PROJECT))
    }
    val onOpen: () -> Unit = { openLauncher.launch(MediaTypes.PROJECT_OPEN_MIME_TYPES) }

    // --- Export via SAF ---------------------------------------------------
    var showExportDialog by remember { mutableStateOf(false) }
    // The format chosen in the dialog, remembered until the SAF picker returns a Uri.
    var pendingExportFormat by remember { mutableStateOf<ExportManager.ExportFormat?>(null) }

    fun runExport(format: ExportManager.ExportFormat, uri: android.net.Uri) {
        val view = canvasView ?: return
        val plan = ExportPlanner.plan(state.scene, state.project.canvas, ExportPlanner.Range.PLAYBACK)
        state.setBusy(true)
        state.statusMessage = "Exporting\u2026 0/${plan.frameCount}"
        val onDone: (Result<Unit>) -> Unit = { result ->
            view.post {
                state.setBusy(false)
                state.statusMessage = result.fold(
                    onSuccess = { "Exported \u201c${state.project.name}\u201d (${plan.frameCount} frames)" },
                    onFailure = { "Export failed: ${it.message}" },
                )
            }
        }
        val onProg: (Int, Int) -> Unit = { d, t -> view.post { state.statusMessage = "Exporting\u2026 $d/$t" } }
        if (format == ExportManager.ExportFormat.MP4) {
            // MediaMuxer needs a seekable fd; "rw" guarantees seekability.
            val pfd = runCatching { resolver.openFileDescriptor(uri, "rw") }.getOrNull()
            if (pfd == null) { state.setBusy(false); state.statusMessage = "Couldn't open destination"; return }
            view.exportAnimationTo(plan, format, out = null, fd = pfd.fileDescriptor,
                drawListFor = { f -> state.buildExportDrawList(f) }, onProgress = onProg) { r ->
                runCatching { pfd.close() }
                onDone(r)
            }
        } else {
            val out = runCatching { resolver.openOutputStream(uri) }.getOrNull()
            if (out == null) { state.setBusy(false); state.statusMessage = "Couldn't open destination"; return }
            view.exportAnimationTo(plan, format, out = out, fd = null,
                drawListFor = { f -> state.buildExportDrawList(f) }, onProgress = onProg, onResult = onDone)
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) exportResult@{ uri ->
        val format = pendingExportFormat
        pendingExportFormat = null
        if (uri == null) { state.statusMessage = "Export cancelled"; return@exportResult }
        if (format != null) runExport(format, uri)
    }

    val reportJsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { it.write(state.reportJson().toByteArray()) }
            }
            state.statusMessage = "Report saved (JSON)"
            state.logEvent("report exported as JSON")
        }
    }
    val reportMdLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/markdown"),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { it.write(state.reportMarkdown().toByteArray()) }
            }
            state.statusMessage = "Report saved (Markdown)"
            state.logEvent("report exported as Markdown")
        }
    }

    val doExport: (ExportManager.ExportFormat) -> Unit = { format ->
        showExportDialog = false
        pendingExportFormat = format
        val kind = when (format) {
            ExportManager.ExportFormat.MP4 -> MediaTypes.DocumentKind.MP4
            ExportManager.ExportFormat.GIF -> MediaTypes.DocumentKind.GIF
            ExportManager.ExportFormat.PNG_SEQUENCE -> MediaTypes.DocumentKind.PNG_SEQUENCE
        }
        exportLauncher.launch(MediaTypes.suggestedFileName(state.project.name, kind))
    }

    if (showExportDialog) {
        ExportDialog(
            onDismiss = { showExportDialog = false },
            onMp4 = { doExport(ExportManager.ExportFormat.MP4) },
            onGif = { doExport(ExportManager.ExportFormat.GIF) },
            onPngSequence = { doExport(ExportManager.ExportFormat.PNG_SEQUENCE) },
        )
    }

    // Playback loop: vsync-driven (withFrameNanos) with a time accumulator,
    // so frame advances land on display refreshes instead of a timer's drift.
    LaunchedEffect(state.isPlaying, state.project.canvas.fps) {
        if (state.isPlaying) {
            var lastNanos = -1L
            var accMs = 0.0
            while (state.isPlaying) {
                androidx.compose.runtime.withFrameNanos { nanos ->
                    if (lastNanos < 0L) {
                        lastNanos = nanos
                    } else {
                        accMs += (nanos - lastNanos) / 1_000_000.0
                        lastNanos = nanos
                        val dur = state.frameDurationMs.toDouble()
                        var advanced = false
                        while (accMs >= dur && state.isPlaying) {
                            accMs -= dur
                            state.advancePlayback()
                            advanced = true
                        }
                        if (advanced) canvasView?.requestRender()
                    }
                }
            }
        }
    }


    if (state.showOnionSettings) {
        OnionSettingsPanel(
            settings = state.onionSkin,
            onChange = { state.onionSkin = it; canvasView?.requestRender() },
            onDismiss = { state.showOnionSettings = false },
        )
    }

    if (state.showBrushLibrary) {
        BrushLibraryDialog(
            onSelect = { state.selectBrush(it); state.showBrushLibrary = false },
            onDismiss = { state.showBrushLibrary = false },
        )
    }



    val palette = GlassPalettes.getValue(state.glassTheme)
    var fans by remember { mutableStateOf(initialUi.fans) }
    var showSheet by remember { mutableStateOf(initialUi.showSheet) }
    // Radial-ring cel drag state (move / exposure stretch previews).
    var ringDragSource by remember { mutableStateOf(-1) }
    var ringDragHover by remember { mutableStateOf(-1) }
    var ringDragSpan by remember { mutableStateOf(0) }
    var brushLabOpen by remember { mutableStateOf(false) }
    var timingOpen by remember { mutableStateOf(false) }
    var deckOpen by remember { mutableStateOf(false) }
    var layersOpen by remember { mutableStateOf(initialUi.layersOpen) }
    var allRings by remember { mutableStateOf(false) }
    var statementOpen by remember { mutableStateOf(false) }
    var colorCustomOpen by remember { mutableStateOf(false) }
    var stageSize by remember { mutableStateOf(IntSize.Zero) }
    val compactBars = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 500
    // Short stages (phones in landscape, e.g. Moto G Stylus: ~300 dp) get
    // compact rails so all four right-rail orbs fit without clipping.
    val compactRails = stageSize.height > 0 &&
        with(LocalDensity.current) { stageSize.height.toDp() } < 420.dp
    // Grip (48) + 4 compact orbs (~55 each) + gaps + panel insets ≈ 300 dp.
    val foldRightRail = stageSize.height > 0 &&
        with(LocalDensity.current) { stageSize.height.toDp() } < 300.dp
    // Movable UI (Steven, 2026-12-03): floating panels drag by a grip
    // strip (offsets in px, persisted); the orb rails slide vertically
    // via a grip puck (offsets in dp, persisted). The stage hit handler
    // reads all of these live, so fans and hit zones follow the controls.
    var timingOff by remember { mutableStateOf(IntOffset.Zero) }
    var layersOff by remember { mutableStateOf(IntOffset.Zero) }
    var brushOff by remember { mutableStateOf(IntOffset.Zero) }
    var fxOff by remember { mutableStateOf(IntOffset.Zero) }
    var colorOff by remember { mutableStateOf(IntOffset.Zero) }
    var stmtOff by remember { mutableStateOf(IntOffset.Zero) }
    var leftRailDy by remember { mutableStateOf(0.dp) }
    var rightRailDy by remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current
    // Measured orb disc centres (root px) + the stage content origin: the
    // fans anchor on what is actually drawn, wherever font scale, rail
    // slides or layout put the orbs.
    var stageContentOrigin by remember { mutableStateOf(Offset.Zero) }
    val orbCentresRoot = remember { androidx.compose.runtime.mutableStateMapOf<String, Offset>() }
    fun orbAnchor(label: String): Offset? = orbCentresRoot[label]?.let { it - stageContentOrigin }
    fun recordOrb(label: String): (androidx.compose.ui.layout.LayoutCoordinates) -> Unit = { c ->
        val centre = c.positionInRoot() + Offset(c.size.width / 2f, c.size.height / 2f)
        if (orbCentresRoot[label] != centre) orbCentresRoot[label] = centre
    }
    fun clampRail(dy: Dp): Dp {
        val maxDy = maxOf(24.dp, with(density) { (stageSize.height / 2).toDp() } - 170.dp)
        return dy.coerceIn(-maxDy, maxDy)
    }
    fun savePanelOff(key: String, off: IntOffset) {
        context.getSharedPreferences("foggerz", android.content.Context.MODE_PRIVATE)
            .edit().putString(key, "${off.x},${off.y}").apply()
    }
    fun saveRail(key: String, dy: Dp) {
        context.getSharedPreferences("foggerz", android.content.Context.MODE_PRIVATE)
            .edit().putFloat(key, dy.value).apply()
    }
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val clipboard = LocalClipboardManager.current

    // --- Orb fans: kid lists + collision-aware layout -------------------
    // One source of truth for where every fan kid sits (dp, stage-content
    // coordinates): the fans draw from it, the ring dims the beads under
    // it, and the ring's touch handler leaves those beads alone.
    val toolsKids = DefaultBrushes.all.map { b ->
        FanKid(b.name, state.brush.id == b.id) {
            state.selectBrush(b)
            fans = fans.closeUnpinned()
        }
    } + listOf(
        FanKid("LIBRARY", false) { state.showBrushLibrary = true; fans = fans.closeUnpinned() },
        FanKid("PICK", state.eyedropperActive) {
            state.eyedropperActive = !state.eyedropperActive
            state.fillActive = false
            canvasView?.eyedropperActive = state.eyedropperActive
            canvasView?.fillActive = false
            state.statusMessage = if (state.eyedropperActive) "Eyedropper: tap the canvas" else null
            fans = fans.closeUnpinned()
        },
        FanKid("FILL", state.fillActive) {
            state.fillActive = !state.fillActive
            state.eyedropperActive = false
            canvasView?.fillActive = state.fillActive
            canvasView?.eyedropperActive = false
            state.statusMessage = if (state.fillActive) "Fill: tap an area" else null
            fans = fans.closeUnpinned()
        },
    )
    val lineKids = listOf(
        FanKid("PEN", state.shapeMode == ShapeMode.FREE) { state.shapeMode = ShapeMode.FREE; fans = fans.closeUnpinned() },
        FanKid("LINE", state.shapeMode == ShapeMode.LINE) { state.shapeMode = ShapeMode.LINE; fans = fans.closeUnpinned() },
        FanKid("RECT", state.shapeMode == ShapeMode.RECT) { state.shapeMode = ShapeMode.RECT; fans = fans.closeUnpinned() },
        FanKid("OVAL", state.shapeMode == ShapeMode.ELLIPSE) { state.shapeMode = ShapeMode.ELLIPSE; fans = fans.closeUnpinned() },
    )
    val actionKids = listOf(
        FanKid("UNDO", false) { canvasView?.undo(); state.logEvent("undo"); fans = fans.closeUnpinned() },
        FanKid("REDO", false) { canvasView?.redo(); state.logEvent("redo"); fans = fans.closeUnpinned() },
        FanKid("REPORT .JSON", false) { reportJsonLauncher.launch("foggerz-report.json"); fans = fans.closeUnpinned() },
        FanKid("REPORT .MD", false) { reportMdLauncher.launch("foggerz-report.md"); fans = fans.closeUnpinned() },
        FanKid("OPEN", false) { onOpen(); fans = fans.closeUnpinned() },
        FanKid("SAVE", false) { onSave(); fans = fans.closeUnpinned() },
        FanKid("EXPORT", false) { showExportDialog = true; fans = fans.closeUnpinned() },
        FanKid("NEW", false) {
            autosaveFile.delete()
            lastAutosaved = null
            state.replaceProject(StudioState.newProject())
            canvasView?.resetForNewDocument()
            fans = fans.closeUnpinned()
        },
        FanKid("FIT", false) { canvasView?.fitToScreen(); fans = fans.closeUnpinned() },
        FanKid("100%", false) { canvasView?.resetZoom(); fans = fans.closeUnpinned() },
    )
    fun themeKid(kind: GlassThemeKind, name: String): FanKid {
        val tp = GlassPalettes.getValue(kind)
        // Quartered swatch disc: the theme's own accent / midtone / shadow / highlight.
        return FanKid(name, state.glassTheme == kind, swatch = listOf(tp.accent, tp.rose, tp.accentDeep, tp.blush)) {
            state.glassTheme = kind
            fans = fans.closeUnpinned()
        }
    }
    val themeKids = listOf(
        themeKid(GlassThemeKind.ROSE, "ROSE"),
        themeKid(GlassThemeKind.BLUE, "BLUE"),
        themeKid(GlassThemeKind.GRAPHITE, "GRAPHITE"),
    )
    val fanSpecs = listOf(
        Triple("TOOLS", toolsKids, true),
        Triple("LINE", lineKids, true),
        Triple("ACTIONS", actionKids, false),
        Triple("THEMES", themeKids, false),
    )
    val innerWDp = with(density) { stageSize.width.toDp().value } - 20f
    val innerHDp = with(density) { stageSize.height.toDp().value } - 20f
    fun fanAnchorDp(orb: String, left: Boolean): Offset =
        orbAnchor(orb)?.let { with(density) { Offset(it.x.toDp().value, it.y.toDp().value) } }
            ?: Offset(if (left) 27f else innerWDp - 27f, innerHDp / 2f)
    fun fanObstacles(): List<FloatArray> {
        val rects = ArrayList<FloatArray>()
        for (orb in listOf("TOOLS", "LINE", "COLOR", "FX", "ACTIONS", "THEMES")) {
            orbAnchor(orb)?.let { a ->
                with(density) { rects += GestureMath.orbRect(a.x.toDp().value, a.y.toDp().value) }
            }
        }
        // Rail grips (48 dp touch pucks at the top of each rail), measured.
        for (grip in listOf("GRIP_L", "GRIP_R")) {
            orbAnchor(grip)?.let { a ->
                with(density) {
                    val x = a.x.toDp().value
                    val y = a.y.toDp().value
                    rects += floatArrayOf(x - 24f, y - 24f, x + 24f, y + 24f)
                }
            }
        }
        return rects
    }
    // Layouts are memoised per orb on their inputs: the packing search is
    // cheap but StudioScreen recomposes on every playback frame.
    val fanLayoutCache = remember { HashMap<String, Pair<List<Any>, List<GestureMath.Puck>>>() }
    fun fanLayoutFor(orb: String, kids: List<FanKid>, left: Boolean): List<GestureMath.Puck> {
        if (innerWDp <= 0f || innerHDp <= 0f) return emptyList()
        val a = fanAnchorDp(orb, left)
        val widths = kids.map { it.captionWidth(density.fontScale) }
        val obstacles = fanObstacles()
        val key: List<Any> = listOf(widths, a, innerWDp, innerHDp, left, obstacles.map { it.toList() })
        fanLayoutCache[orb]?.let { (k, v) -> if (k == key) return v }
        val laid = GestureMath.layoutFan(widths, left, a.x, a.y, innerWDp, innerHDp, obstacles)
        fanLayoutCache[orb] = key to laid
        return laid
    }
    // Footprints of every open fan: the ring dims (and won't take taps on) beads under them.
    val fanShield: List<GestureMath.Puck> = fanSpecs
        .filter { fans.isOpen(it.first) }
        .flatMap { fanLayoutFor(it.first, it.second, it.third) }
    val fanShieldRef = androidx.compose.runtime.rememberUpdatedState(fanShield)
    // One hull rect (dp) per OPEN fan, spanning its orb and all its kids, so
    // the gaps between kids belong to the fan too (device report #1).
    val fanHulls: List<FloatArray> = fanSpecs
        .filter { fans.isOpen(it.first) }
        .mapNotNull { spec ->
            val laid = fanLayoutFor(spec.first, spec.second, spec.third)
            GestureMath.fanHull(laid, fanAnchorDp(spec.first, spec.third), pad = 8f)
        }
    val fanHullsRef = androidx.compose.runtime.rememberUpdatedState(fanHulls)

    LaunchedEffect(Unit) {
        val saved = context.getSharedPreferences("foggerz", android.content.Context.MODE_PRIVATE)
            .getString("glass_theme", null)
        GlassThemeKind.values().firstOrNull { it.name == saved }?.let { state.glassTheme = it }
    }
    LaunchedEffect(state.glassTheme) {
        context.getSharedPreferences("foggerz", android.content.Context.MODE_PRIVATE)
            .edit().putString("glass_theme", state.glassTheme.name).apply()
    }

    // --- Autosave + prefs (web autosave.js semantics, native) ----------------
    // Session slot: filesDir/autosave.foggerz, written debounced after edits
    // and flushed on pause; restored once at startup; cleared by NEW / OPEN.
    LaunchedEffect(Unit) {
        // Restore brush + color prefs.
        val prefs = context.getSharedPreferences("foggerz", android.content.Context.MODE_PRIVATE)
        prefs.getString("brush_id", null)?.let { id ->
            DefaultBrushes.all.firstOrNull { it.id == id }?.let { state.brush = it }
        }
        if (prefs.contains("color_argb")) {
            state.color = RgbaColor.fromArgb(prefs.getInt("color_argb", 0))
        }
        // Restore the timing recipe library (recipes + compiled phrases).
        prefs.getString("timing_recipes", null)?.let { stored ->
            state.replaceRecipes(RadialRecipes.decodeLibrary(stored, System.currentTimeMillis()))
        }
        // Restore movable-UI positions (panel offsets + rail slides).
        fun readOff(key: String): IntOffset {
            val parts = prefs.getString(key, null)?.split(",") ?: return IntOffset.Zero
            return IntOffset(
                parts.getOrNull(0)?.toIntOrNull() ?: 0,
                parts.getOrNull(1)?.toIntOrNull() ?: 0,
            )
        }
        timingOff = readOff("poff_timing")
        layersOff = readOff("poff_layers")
        brushOff = readOff("poff_brush")
        fxOff = readOff("poff_fx")
        colorOff = readOff("poff_color")
        stmtOff = readOff("poff_stmt")
        leftRailDy = prefs.getFloat("rail_left_dp", 0f).dp
        rightRailDy = prefs.getFloat("rail_right_dp", 0f).dp
        // Restore the autosaved session, if one exists.
        if (autosaveFile.exists()) {
            var view: CanvasView? = null
            var tries = 0
            while (view == null && tries < 50) {
                view = canvasView
                if (view == null) { kotlinx.coroutines.delay(100); tries++ }
            }
            view?.loadProject(autosaveFile) { result ->
                result.onSuccess { restored ->
                    state.replaceProject(restored)
                    lastAutosaved = restored
                    state.statusMessage = "Session restored (autosave)"
                }
            }
        }
    }
    LaunchedEffect(state.brush, state.color) {
        context.getSharedPreferences("foggerz", android.content.Context.MODE_PRIVATE)
            .edit()
            .putString("brush_id", state.brush.id)
            .putInt("color_argb", state.color.toArgb())
            .apply()
    }
    // Persist the recipe library whenever it changes (debounced).
    val recipesFingerprint = state.timingRecipes.joinToString("|") { "${it.id}:${it.name}:${it.values.hashCode()}" }
    LaunchedEffect(recipesFingerprint) {
        kotlinx.coroutines.delay(800)
        context.getSharedPreferences("foggerz", android.content.Context.MODE_PRIVATE)
            .edit()
            .putString("timing_recipes", RadialRecipes.encodeLibrary(state.timingRecipes))
            .apply()
    }
    LaunchedEffect(state.project) {
        if (state.project === lastAutosaved) return@LaunchedEffect
        kotlinx.coroutines.delay(1500)
        val snapshot = state.project
        canvasView?.saveProject(snapshot, autosaveFile) { result ->
            if (result.isSuccess) lastAutosaved = snapshot
        }
    }

    Column(
        Modifier.fillMaxSize()
            .background(palette.backdropBrush)
            .drawBehind { drawHorizonHaze(palette) }
            .testTag("glass_horizon_root"),
    ) {
        // Top tabs + pill bar.
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = if (compactBars) 2.dp else 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PuckChip("ENGINE · V2", !brushLabOpen, palette, 0, { brushLabOpen = false })
            PuckChip("BRUSH LAB", brushLabOpen, palette, 1, { brushLabOpen = true })
            Spacer(Modifier.weight(1f))
            PuckChip(if (state.isPlaying) "PAUSE" else "PLAY", state.isPlaying, palette, 2, { state.togglePlay() })
            PuckChip("PING-PONG", state.pingPong, palette, 1, { state.togglePingPong() })
            PuckChip("CENTER", false, palette, 3, { canvasView?.fitToScreen() })
            PuckChip("ALL RINGS", allRings, palette, 4, { allRings = !allRings })
            PuckChip("TIMING", timingOpen, palette, 0, { timingOpen = !timingOpen })
            PuckChip(
                if (state.canvasShape == CanvasShape.CIRCLE) "CIRCLE" else "SQUARE",
                false, palette, 1,
                {
                    state.canvasShape = if (state.canvasShape == CanvasShape.CIRCLE) {
                        CanvasShape.SQUARE
                    } else {
                        CanvasShape.CIRCLE
                    }
                    state.logEvent("canvas shape: ${state.canvasShape.name}")
                    canvasView?.requestRender()
                },
            )
        }

        // Stage: glass frame, canvas, radial ring, edge orbs + fans.
        //
        // Ring gestures are handled HERE, at the stage, in the MAIN pass —
        // after every child has seen the touch. Arbitration is by
        // consumption, not by geometry:
        //  - orbs, fan kids, rail/panel grips and glass panels claim their
        //    downs (Modifier.claimTouches), so this handler skips them;
        //  - a down on a ring slot is consumed here, so the canvas (an
        //    AndroidView, which receives touches in the Final pass) never
        //    paints under a ring gesture;
        //  - any other down is left alone and reaches the canvas.
        // The previous Initial-pass handler had to guess, from a copy of
        // the orb/fan/panel layout constants, which downs to leave alone;
        // whenever that copy drifted from what was drawn it stole the tap
        // and its tracking loop consumed the UP, cancelling the orb's or
        // fan kid's click (Steven's run #22 report: fans dead, brush picks
        // dead). That exclusion list is gone.
        //
        // Coordinates: this handler receives STAGE coordinates; the ring is
        // drawn inside the glass panel, inset by its 10.dp padding, so all
        // slot math runs in PANEL coordinates. Keys exclude
        // currentFrame/frameCount (keying on them restarted the handler
        // mid-drag the moment a scrub stepped a frame).
        Box(
            Modifier.weight(1f).padding(horizontal = 10.dp).testTag("glass_horizon_workspace")
                .onSizeChanged { stageSize = it }
                .pointerInput(stageSize, allRings, state.canvasShape) {
                    val marginPx = 40.dp.toPx()
                    val hugPx = 16.dp.toPx()
                    val gapPx = 30.dp.toPx()
                    val sidePx = RING_SIDE_INSET_DP.dp.toPx()
                    // Grab zone around a slot (was 26.dp) and the travel that
                    // turns a press into a drag (was 14.dp): forgiving on a tablet.
                    val hitRadius = 30.dp.toPx()
                    val dragStartPx = 10.dp.toPx()
                    val stretchStepPx = 22.dp.toPx()
                    val insetPx = 10.dp.toPx()
                    val pxPerDp = 1.dp.toPx()
                    val innerW = (stageSize.width - 2 * insetPx).toInt().coerceAtLeast(0)
                    val innerH = (stageSize.height - 2 * insetPx).toInt().coerceAtLeast(0)
                    val innerSize = IntSize(innerW, innerH)
                    val square = state.canvasShape == CanvasShape.SQUARE
                    fun currentSlots(): List<RingSlot> {
                        val plan = ringPlanFor(
                            innerSize, state.scene.frameCount, marginPx, hugPx, gapPx, state.canvasShape, sidePx,
                            state.project.canvas.widthPx.toFloat() / state.project.canvas.heightPx.coerceAtLeast(1),
                        )
                        return visibleSlots(plan, allRings, focusRingOf(plan, state.currentFrame))
                    }
                    fun nearestIn(slots: List<RingSlot>, pos: Offset, radius: Float = hitRadius): RingSlot? {
                        var best: RingSlot? = null
                        var bestD = Float.MAX_VALUE
                        for (s in slots) {
                            val dx = s.x - pos.x
                            val dy = s.y - pos.y
                            val d = dx * dx + dy * dy
                            if (d < bestD) { bestD = d; best = s }
                        }
                        return if (best != null && bestD <= radius * radius) best else null
                    }
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            val change = event.changes.firstOrNull() ?: continue
                            // changedToDown() is false when a child already
                            // consumed the down (orb, fan kid, grip, panel).
                            if (!change.changedToDown()) continue
                            val downPos = change.position - Offset(insetPx, insetPx)
                            val slots = currentSlots()
                            val hullsPre = fanHullsRef.value
                            if (hullsPre.any { GestureMath.hits(it, downPos.x / pxPerDp, downPos.y / pxPerDp) }) {
                                // Inside an open fan's hull (kid or gap): chrome owns it.
                                change.consume()
                                continue
                            }
                            val slot = nearestIn(slots, downPos) ?: continue // not a slot: canvas gets the touch
                            // An open fan owns the touches inside its hull: a
                            // miss between two fan kids must neither jump
                            // frames nor paint. Consume the down; if the view
                            // already began a wet stroke (it sees DOWN in the
                            // Initial pass), the Final pass turns into
                            // ACTION_CANCEL and CanvasView discards it.
                            val hullsNow = fanHullsRef.value
                            if (hullsNow.any { GestureMath.hits(it, slot.x / pxPerDp, slot.y / pxPerDp) }) {
                                change.consume()
                                continue
                            }
                            change.consume()
                            // One line for the whole press: "ring tap" unless it
                            // turns into a scrub.
                            state.beginFrameGesture("ring", "ring tap")
                            state.setFrame(slot.index, "ring")
                            haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                            canvasView?.requestRender()
                            // A press on a slot where a cel STARTS can drag
                            // that cel: along the ring = MOVE (leaves a gap),
                            // outward/inward = STRETCH its exposure. The mode
                            // locks once, after dragStartPx of travel. Held
                            // and empty slots keep tap/scrub behaviour.
                            val owner = if (state.activeLayer.cels.containsKey(slot.index)) slot.index else null
                            val startSpan = if (owner != null) state.exposureSpan(owner) else 1
                            val normal = GestureMath.ringNormal(
                                slot.x, slot.y, innerW / 2f, innerH / 2f, slot.rx, slot.ry, square,
                            )
                            val startPos = downPos
                            var mode: GestureMath.RingDragMode? = null
                            var up = false
                            try {
                            while (!up) {
                                val ev = awaitPointerEvent(PointerEventPass.Main)
                                val ch = ev.changes.firstOrNull { it.id == change.id } ?: break
                                if (!ch.pressed) {
                                    ch.consume()
                                    if (mode != null && owner != null) {
                                        if (mode == GestureMath.RingDragMode.STRETCH) {
                                            if (ringDragSpan >= 1 && ringDragSpan != startSpan) {
                                                if (state.setExposure(owner, ringDragSpan)) {
                                                    state.logEvent("exposure set: frame ${owner + 1} x$ringDragSpan (ring drag)")
                                                } else {
                                                    state.statusMessage = "Can't shorten: another layer has cels in those frames"
                                                    state.logEvent("exposure refused: frame ${owner + 1} x$ringDragSpan (ring drag)")
                                                }
                                            }
                                        } else if (ringDragHover >= 0 && ringDragHover != owner) {
                                            state.moveCel(owner, ringDragHover)
                                            state.logEvent("cel moved: ${owner + 1} -> ${ringDragHover + 1} (ring drag)")
                                        }
                                    }
                                    ringDragSource = -1
                                    ringDragHover = -1
                                    ringDragSpan = 0
                                    state.endFrameGesture("ring")
                                    canvasView?.requestRender()
                                    up = true
                                } else if (ch.positionChanged()) {
                                    ch.consume()
                                    val pos = ch.position - Offset(insetPx, insetPx)
                                    val d = pos - startPos
                                    if (mode == null && owner != null) {
                                        mode = GestureMath.lockRingMode(d.x, d.y, normal, dragStartPx)
                                        if (mode != null) {
                                            ringDragSource = owner
                                            ringDragHover = owner
                                            ringDragSpan = 0
                                            haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                        }
                                    }
                                    when (mode) {
                                        GestureMath.RingDragMode.STRETCH -> {
                                            val radial = GestureMath.radialComponent(d.x, d.y, normal)
                                            val span = GestureMath.stretchSpan(startSpan, radial, stretchStepPx)
                                            if (span != ringDragSpan) {
                                                ringDragSpan = span
                                                state.statusMessage = "$span frame${if (span == 1) "" else "s"} · hold"
                                            }
                                        }
                                        GestureMath.RingDragMode.MOVE -> {
                                            // Generous while dragging: nearest slot within 2× the grab zone.
                                            nearestIn(slots, pos, hitRadius * 2f)?.let { over ->
                                                val dest = GestureMath.moveDestination(owner!!, slot.index, over.index, state.scene.frameCount)
                                                if (dest != ringDragHover) {
                                                    ringDragHover = dest
                                                    state.statusMessage = "Move cel ${owner + 1} → ${dest + 1}"
                                                }
                                            }
                                        }
                                        null -> if (owner == null) {
                                            // No cel to drag here: the press scrubs.
                                            nearestIn(slots, pos)?.let {
                                                if (it.index != state.currentFrame) {
                                                    state.relabelFrameGesture("ring", "ring scrub")
                                                    state.setFrame(it.index, "ring")
                                                    haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                                    canvasView?.requestRender()
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            } finally {
                                // Pointer lost without a release event: still close the scrub.
                                state.endFrameGesture("ring")
                            }
                        }
                    }
                },
        ) {
            GlassPanel(palette, Modifier.fillMaxSize()) {
                Box(
                    Modifier.fillMaxSize().onGloballyPositioned { c ->
                        val o = c.positionInRoot()
                        if (o != stageContentOrigin) stageContentOrigin = o
                    },
                ) {
                                        AndroidView(
                        factory = { ctx ->
                            CanvasView(
                                context = ctx,
                                canvasWidth = state.project.canvas.widthPx,
                                canvasHeight = state.project.canvas.heightPx,
                                sceneProvider = { state.buildDrawList() },
                                strokeConfig = {
                                    val sid = state.ensureActiveCel()
                                    CanvasView.StrokeConfig(sid, state.brush, state.color)
                                },
                                onEngineReady = { engine -> state.bindEngine(engine) },
                            ).also { view ->
                                canvasView = view
                                // Engine history callbacks fire on the GL thread; bounce a
                                // redraw request back so the toolbar reflects new state.
                                state.onUiInvalidate = { view.requestRender() }
                                // Reflect pan/zoom changes in the toolbar zoom indicator.
                                view.onViewportChanged = { scale -> view.post { state.setZoom(scale) } }
                                // Route timeline duplicate/paste GPU clones onto the GL thread.
                                state.postEngineWork = { block -> view.runOnEngine(block) }
                                // After GL-context loss + restore, redraw with recovered art.
                                view.onContextRestored = {
                                    view.requestRender()
                                    state.statusMessage = "Restored after display reset"
                                }
                                // Eyedropper: arm state -> view, and feed sampled colour back.
                                view.eyedropperActive = state.eyedropperActive
                                view.onColorSampled = { sampled ->
                                    state.eyedropperActive = false   // one-shot: disarm after a pick
                                    view.eyedropperActive = false
                                    if (sampled != null) {
                                        state.commitColor(sampled.withAlpha(1f))
                                        state.statusMessage = "Picked #${"%08X".format(sampled.toArgb())}"
                                    } else {
                                        state.statusMessage = "Nothing to pick there"
                                    }
                                }
                                // Bucket: arm state -> view, report result.
                                view.fillActive = state.fillActive
                                view.onFilled = { changed ->
                                    state.fillActive = false
                                    view.fillActive = false
                                    state.statusMessage = if (changed) "Filled" else "Nothing to fill there"
                                }
                            }
                        },
                        update = { view ->
                            // The view mirrors the armed one-shot tools from
                            // state on every change, so no code path (brush
                            // pick, panel, fan) can leave the canvas armed
                            // for FILL/PICK after the state was disarmed.
                            view.eyedropperActive = state.eyedropperActive
                            view.fillActive = state.fillActive
                            view.shapeMode = state.shapeMode
                            view.canvasShape = state.canvasShape
                        },
                        // Horizontal padding = ring zone + rail lane, so the
                        // paper, the ring and the orb rails never overlap.
                        modifier = Modifier.fillMaxSize().padding(horizontal = (40f + RING_SIDE_INSET_DP).dp, vertical = 40.dp),
                    )
                    RadialRing(
                        state = state,
                        palette = palette,
                        allRings = allRings,
                        shape = state.canvasShape,
                        dragSource = ringDragSource,
                        dragHover = ringDragHover,
                        dragSpan = ringDragSpan,
                        shield = fanShield,
                        modifier = Modifier.fillMaxSize(),
                    )

                    // Left orbs: TOOLS (upper), LINE (lower).
                    // The rail grip rides at the top of its own column, so it
                    // follows the rail and can never end up off-stage (the
                    // old fixed -180 dp offset put it outside short stages).
                    Column(
                        Modifier.align(Alignment.CenterStart).offset(y = leftRailDy),
                        verticalArrangement = Arrangement.spacedBy(if (compactRails) 4.dp else 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        RailGrip(
                            palette,
                            Modifier.onGloballyPositioned(recordOrb("GRIP_L")),
                            onDrag = { dyPx -> leftRailDy = clampRail(leftRailDy + with(density) { dyPx.toDp() }) },
                            onDragEnd = { saveRail("rail_left_dp", leftRailDy) },
                        )
                        OrbButton("TOOLS", fans.isOpen("TOOLS"), palette, {
                            state.logEvent("orb: TOOLS -> " + if (fans.isOpen("TOOLS")) "closed" else "opened")
                            fans = fans.toggle("TOOLS")
                        }, pinned = fans.isPinned("TOOLS"), onLongClick = {
                            fans = fans.togglePin("TOOLS")
                            haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                            state.logEvent("orb pin: TOOLS -> ${fans.isPinned("TOOLS")}")
                        }, onDiscPositioned = recordOrb("TOOLS"), compact = compactRails)
                        OrbButton("LINE", fans.isOpen("LINE"), palette, {
                            state.logEvent("orb: LINE -> " + if (fans.isOpen("LINE")) "closed" else "opened")
                            fans = fans.toggle("LINE")
                        }, pinned = fans.isPinned("LINE"), onLongClick = {
                            fans = fans.togglePin("LINE")
                            haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                            state.logEvent("orb pin: LINE -> ${fans.isPinned("LINE")}")
                        }, onDiscPositioned = recordOrb("LINE"), compact = compactRails)
                    }
                    // Right orbs: COLOR, FX, ACTIONS, THEMES. On very short
                    // stages (phone landscape with the FRAMES sheet open) the
                    // four orbs fold into a 2x2 block instead of clipping.
                    Column(
                        Modifier.align(Alignment.CenterEnd).offset(y = rightRailDy),
                        verticalArrangement = Arrangement.spacedBy(if (compactRails) 2.dp else 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        RailGrip(
                            palette,
                            Modifier.onGloballyPositioned(recordOrb("GRIP_R")),
                            onDrag = { dyPx -> rightRailDy = clampRail(rightRailDy + with(density) { dyPx.toDp() }) },
                            onDragEnd = { saveRail("rail_right_dp", rightRailDy) },
                        )
                        @Composable
                        fun rightOrbs(names: List<String>) {
                            for (n in names) when (n) {
                                "COLOR" -> {
                                OrbButton("COLOR", fans.isOpen("COLOR"), palette, {
                                    state.logEvent("orb: COLOR -> " + if (fans.isOpen("COLOR")) "closed" else "opened")
                                    if (fans.isOpen("COLOR")) colorCustomOpen = false
                                    fans = fans.toggle("COLOR")
                                }, pinned = fans.isPinned("COLOR"), onLongClick = {
                                    fans = fans.togglePin("COLOR")
                                    haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                    state.logEvent("orb pin: COLOR -> ${fans.isPinned("COLOR")}")
                                }, onDiscPositioned = recordOrb("COLOR"), compact = compactRails)
                                }
                                "FX" -> {
                                OrbButton("FX", fans.isOpen("FX"), palette, {
                                    state.logEvent("orb: FX -> " + if (fans.isOpen("FX")) "closed" else "opened")
                                    fans = fans.toggle("FX")
                                }, pinned = fans.isPinned("FX"), onLongClick = {
                                    fans = fans.togglePin("FX")
                                    haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                    state.logEvent("orb pin: FX -> ${fans.isPinned("FX")}")
                                }, onDiscPositioned = recordOrb("FX"), compact = compactRails)
                                }
                                "ACTIONS" -> {
                                OrbButton("ACTIONS", fans.isOpen("ACTIONS"), palette, {
                                    state.logEvent("orb: ACTIONS -> " + if (fans.isOpen("ACTIONS")) "closed" else "opened")
                                    fans = fans.toggle("ACTIONS")
                                }, pinned = fans.isPinned("ACTIONS"), onLongClick = {
                                    fans = fans.togglePin("ACTIONS")
                                    haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                    state.logEvent("orb pin: ACTIONS -> ${fans.isPinned("ACTIONS")}")
                                }, onDiscPositioned = recordOrb("ACTIONS"), compact = compactRails)
                                }
                                "THEMES" -> {
                                OrbButton("THEMES", fans.isOpen("THEMES"), palette, {
                                    state.logEvent("orb: THEMES -> " + if (fans.isOpen("THEMES")) "closed" else "opened")
                                    fans = fans.toggle("THEMES")
                                }, pinned = fans.isPinned("THEMES"), onLongClick = {
                                    fans = fans.togglePin("THEMES")
                                    haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                    state.logEvent("orb pin: THEMES -> ${fans.isPinned("THEMES")}")
                                }, onDiscPositioned = recordOrb("THEMES"), compact = compactRails)
                                }
                            }
                        }
                        if (foldRightRail) {
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) { rightOrbs(listOf("ACTIONS", "THEMES")) }
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) { rightOrbs(listOf("COLOR", "FX")) }
                            }
                        } else {
                            rightOrbs(listOf("COLOR", "FX", "ACTIONS", "THEMES"))
                        }
                    }

                    // Fans: kid lists + collision-aware layouts (the ring reads
                    // the same layouts to dim the beads under an open fan).
                    for (spec in fanSpecs) {
                        val (orb, kids, left) = spec
                        OrbFan(
                            kids = kids,
                            pucks = fanLayoutFor(orb, kids, left),
                            palette = palette,
                            visible = fans.isOpen(orb),
                            anchorDp = fanAnchorDp(orb, left),
                            onKidTap = { label -> state.logEvent("fan pick: $label") },
                        )
                    }

                    // Fan panels.
                    if (fans.isOpen("COLOR")) {
                        if (colorCustomOpen) {
                            Box(Modifier.align(Alignment.TopEnd).padding(end = 64.dp, top = 4.dp).offset { colorOff }) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    PanelGrip(palette, onDrag = { d -> colorOff += d }, onDragEnd = { savePanelOff("poff_color", colorOff) })
                                    ColorPanel(state, palette) { canvasView?.requestRender() }
                                }
                            }
                        } else {
                            Box(Modifier.align(Alignment.Center)) {
                                ColorPuckSpiral(
                                    state, palette,
                                    onCustom = { colorCustomOpen = true },
                                ) { canvasView?.requestRender() }
                            }
                        }
                    }
                    if (fans.isOpen("FX")) {
                        Box(Modifier.align(Alignment.TopEnd).padding(end = 64.dp, top = 4.dp).offset { fxOff }) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                PanelGrip(palette, onDrag = { d -> fxOff += d }, onDragEnd = { savePanelOff("poff_fx", fxOff) })
                                FxPanel(state, palette, maxHeight = with(density) { stageSize.height.toDp() } - 68.dp) {
                                    canvasView?.setShowChecker(state.showChecker)
                                    canvasView?.requestRender()
                                }
                            }
                        }
                    }
                    if (brushLabOpen) {
                        Box(Modifier.align(Alignment.TopStart).padding(start = 64.dp, top = 4.dp).offset { brushOff }) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                PanelGrip(palette, onDrag = { d -> brushOff += d }, onDragEnd = { savePanelOff("poff_brush", brushOff) })
                                BrushLabPanel(state, palette, maxHeight = with(density) { stageSize.height.toDp() } - 68.dp)
                            }
                        }
                    }
                    if (timingOpen) {
                        Box(Modifier.align(Alignment.TopEnd).padding(end = 64.dp, top = 4.dp).offset { timingOff }) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                PanelGrip(palette, onDrag = { d -> timingOff += d }, onDragEnd = { savePanelOff("poff_timing", timingOff) })
                                TimingPanel(state, palette, maxHeight = with(density) { stageSize.height.toDp() } - 68.dp) { canvasView?.requestRender() }
                            }
                        }
                    }
                    if (layersOpen) {
                        Box(Modifier.align(Alignment.BottomEnd).padding(end = 64.dp, bottom = 8.dp).offset { layersOff }) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                PanelGrip(palette, onDrag = { d -> layersOff += d }, onDragEnd = { savePanelOff("poff_layers", layersOff) })
                                LayersPanel(state, palette) { canvasView?.requestRender() }
                            }
                        }
                    }
                    if (statementOpen) {
                        Box(Modifier.align(Alignment.TopCenter).padding(top = 8.dp).offset { stmtOff }) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                PanelGrip(palette, onDrag = { d -> stmtOff += d }, onDragEnd = { savePanelOff("poff_stmt", stmtOff) })
                                CreatorStatementPanel(palette) { statementOpen = false }
                            }
                        }
                    }
                }
            }
        }

        // Deck status strip (STUDIO · STEVEN).
        if (deckOpen) {
            Column(Modifier.padding(horizontal = 10.dp, vertical = 4.dp)) {
                DeckStatus(state, palette)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                    GlassChip("STATEMENT", statementOpen, palette, { statementOpen = !statementOpen })
                }
            }
        }

        // Multi-track exposure sheet (FRAMES puck toggles).
        AnimatedVisibility(
            visible = showSheet,
            enter = expandVertically(tween(180)) + fadeIn(tween(180)),
            exit = shrinkVertically(tween(140)) + fadeOut(tween(140)),
        ) {
            SheetStrip(state, palette) { canvasView?.requestRender() }
        }

        // Bottom bar.
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = if (compactBars) 2.dp else 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PuckChip("STUDIO · STEVEN", deckOpen, palette, 2, { deckOpen = !deckOpen })
            PuckChip("GALLERY", false, palette, 3, { onOpen() })
            Spacer(Modifier.weight(1f))
            state.statusMessage?.let { msg ->
                Text(
                    msg,
                    color = palette.midtone,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 280.dp).padding(end = 10.dp),
                )
            }
            // Frame readout: the calm-state counter under the ring puck.
            Box(
                Modifier
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                    .background(palette.deepShadow.copy(alpha = 0.35f))
                    .border(1.dp, palette.rimLight, androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            ) {
                Text(
                    "${state.currentFrame + 1} / ${state.scene.frameCount}",
                    color = palette.highlight,
                    fontSize = 14.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                    letterSpacing = 1.sp,
                    style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"),
                )
            }
            Spacer(Modifier.weight(1f))
            PuckChip("LAYERS", layersOpen, palette, 4, { layersOpen = !layersOpen })
            PuckChip("FRAMES", showSheet, palette, 1, { showSheet = !showSheet })
            PuckChip("REPORT", false, palette, 0, {
                clipboard.setText(AnnotatedString(state.reportJson()))
                state.statusMessage = "Report copied (JSON)"
            })
        }
    }

    // Gemini shine intro: plays at entry and again on every project open.
    // Keyed by the project's stable id, NOT the project object: every edit
    // replaces the project via copy() (see StudioState.updateScene), so
    // keying on the object would replay the sweep on every edit.
    GeminiShineIntro(trigger = state.project.id)

    // Forward Activity lifecycle to the GL view so it can pause/resume rendering and back
    // up artwork before the EGL context may be destroyed.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    canvasView?.saveProject(state.project, autosaveFile) { }
                    canvasView?.onPause()
                }
                Lifecycle.Event.ON_RESUME -> canvasView?.onResume()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            state.stop()
        }
    }
}

@Composable
private fun TopToolbar(
    state: StudioState,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onSave: () -> Unit,
    onOpen: () -> Unit,
    onExport: () -> Unit,
    onFit: () -> Unit,
    onReset100: () -> Unit,
    onToggleOnion: () -> Unit,
    onOpenOnionSettings: () -> Unit,
    onToggleEyedropper: () -> Unit,
    onToggleFill: () -> Unit,
    onToggleChecker: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().background(Color(0xFF26262B)).padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        IconButton(onClick = onOpen, enabled = !state.isBusy) {
            Icon(Icons.Filled.FolderOpen, contentDescription = "Open", tint = Color.White)
        }
        IconButton(onClick = onSave, enabled = !state.isBusy) {
            Icon(Icons.Filled.Save, contentDescription = "Save", tint = Color.White)
        }
        IconButton(onClick = onExport, enabled = !state.isBusy) {
            Icon(Icons.Filled.Movie, contentDescription = "Export animation", tint = Color.White)
        }
        IconButton(onClick = onUndo, enabled = state.canUndo) {
            Icon(
                Icons.AutoMirrored.Filled.Undo,
                contentDescription = "Undo",
                tint = if (state.canUndo) Color.White else Color(0xFF55555C),
            )
        }
        IconButton(onClick = onRedo, enabled = state.canRedo) {
            Icon(
                Icons.AutoMirrored.Filled.Redo,
                contentDescription = "Redo",
                tint = if (state.canRedo) Color.White else Color(0xFF55555C),
            )
        }
        val title = state.statusMessage ?: state.project.name
        Text(title, color = Color.White, modifier = Modifier.weight(1f).padding(start = 8.dp))

        // Zoom controls: tap the % to reset to 100%, the frame icon to fit.
        Text(
            "${state.zoomPercent}%",
            color = Color.White,
            modifier = Modifier
                .clickableNoRipple(onReset100)
                .padding(horizontal = 6.dp),
        )
        IconButton(onClick = onFit) {
            Icon(Icons.Filled.FitScreen, contentDescription = "Fit to screen", tint = Color.White)
        }

        // Eyedropper: arm it, then tap the canvas to pick a colour.
        IconButton(onClick = onToggleEyedropper) {
            Icon(
                Icons.Filled.Colorize,
                contentDescription = "Eyedropper",
                tint = if (state.eyedropperActive) MaterialTheme.colorScheme.primary else Color.White,
            )
        }
        // Bucket fill: arm it, then tap an area to flood-fill with the current colour.
        IconButton(onClick = onToggleFill) {
            Icon(
                Icons.Filled.FormatColorFill,
                contentDescription = "Fill",
                tint = if (state.fillActive) MaterialTheme.colorScheme.primary else Color.White,
            )
        }

        // Tap toggles onion skin; the adjacent gear opens its multi-frame settings.
        IconButton(onClick = onToggleOnion) {
            Icon(
                Icons.Filled.Layers,
                contentDescription = "Onion skin",
                tint = if (state.onionSkin.enabled) MaterialTheme.colorScheme.primary else Color.White,
            )
        }
        IconButton(onClick = onOpenOnionSettings) {
            Icon(Icons.Filled.Tune, contentDescription = "Onion skin", tint = Color.White)
        }
        IconButton(onClick = onToggleChecker) {
            Icon(
                Icons.Filled.GridOn,
                contentDescription = "Transparency checker",
                tint = if (state.showChecker) MaterialTheme.colorScheme.primary else Color.White,
            )
        }
    }
}



@Composable
private fun LabeledSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueText: String,
    onValue: (Float) -> Unit,
) {
    Column {
        Row {
            Text(label, modifier = Modifier.weight(1f))
            Text(valueText)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValue,
            valueRange = range.start..range.endInclusive,
        )
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChecked)
    }
}

private fun percent(v: Float): String = "${(v * 100f).toInt()}%"

@Composable
private fun OnionSettingsPanel(
    settings: OnionSkinSettings,
    onChange: (OnionSkinSettings) -> Unit,
    onDismiss: () -> Unit,
) {
    val maxR = OnionSkinSettings.MAX_RANGE.toFloat()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Onion skin") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ToggleRow("Enabled", settings.enabled) { onChange(settings.copy(enabled = it)) }
                LabeledSlider(
                    label = "Frames before", value = settings.framesBefore.toFloat(),
                    range = 0f..maxR, valueText = "${settings.framesBefore}",
                ) { v -> onChange(settings.copy(framesBefore = v.toInt())) }
                LabeledSlider(
                    label = "Frames after", value = settings.framesAfter.toFloat(),
                    range = 0f..maxR, valueText = "${settings.framesAfter}",
                ) { v -> onChange(settings.copy(framesAfter = v.toInt())) }
                LabeledSlider(
                    label = "Near opacity", value = settings.nearOpacity,
                    range = 0f..1f, valueText = percent(settings.nearOpacity),
                ) { v -> onChange(settings.copy(nearOpacity = v)) }
                LabeledSlider(
                    label = "Far opacity", value = settings.farOpacity,
                    range = 0f..1f, valueText = percent(settings.farOpacity),
                ) { v -> onChange(settings.copy(farOpacity = v)) }
                LabeledSlider(
                    label = "Tint strength", value = settings.tintStrength,
                    range = 0f..1f, valueText = percent(settings.tintStrength),
                ) { v -> onChange(settings.copy(tintStrength = v)) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Tints", modifier = Modifier.weight(1f))
                    SwatchDot(settings.beforeTint); Text(" before  ")
                    SwatchDot(settings.afterTint); Text(" after")
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}

@Composable
private fun SwatchDot(color: RgbaColor) {
    Box(
        Modifier
            .size(16.dp)
            .clip(CircleShape)
            .background(Color(color.toArgb())),
    )
}



/**
 * The always-visible timeline control row: transport, frame readout, loop
 * range, FPS and the exposure-sheet edit actions. The frame strip itself
 * lives in [FibonacciTimeline] (fluid drag, edge-stretch, scrub), rendered
 * directly below this row; this row preserves the controls the old private
 * TimelineBar carried that FibonacciTimeline does not have.
 */
@Composable
private fun TimelineControls(state: StudioState, onPlayToggle: () -> Unit, onFrame: (Int) -> Unit) {
    // Any edit mutates the document and needs a redraw; reuse onFrame's redraw via -1.
    val redraw: () -> Unit = { onFrame(state.currentFrame) }
    Row(
        Modifier.fillMaxWidth().background(Color(0xFF26262B)).padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        IconButton(onClick = onPlayToggle) {
            Icon(
                if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = if (state.isPlaying) "Pause" else "Play",
                tint = Color.White,
            )
        }
        Text(
            "${state.currentFrame + 1}/${state.scene.frameCount}",
            color = Color.White,
            modifier = Modifier.padding(end = 4.dp),
        )

        // --- Playback range + rate ---
        TimelineAction(Icons.Filled.FirstPage, "Set loop in-point") { state.setInPointToCurrent(); redraw() }
        TimelineAction(Icons.Filled.LastPage, "Set loop out-point") { state.setOutPointToCurrent(); redraw() }
        TimelineAction(Icons.Filled.Repeat, "Loop", tint = if (state.scene.loop) MaterialTheme.colorScheme.primary else Color.White) {
            state.toggleLoop(); redraw()
        }
        FpsStepper(fps = state.project.canvas.fps, onFps = { state.setFps(it); redraw() })

        // --- Exposure-sheet edit actions ---
        TimelineAction(Icons.Filled.AddBox, "Insert frame") { state.insertFrame(); redraw() }
        TimelineAction(Icons.Filled.ContentCopy, "Duplicate frame") { state.duplicateCelToNextFrame(); redraw() }
        TimelineAction(Icons.Filled.MoreTime, "Hold (extend exposure)") { state.extendExposure(); redraw() }
        TimelineAction(Icons.Filled.CopyAll, "Copy cel", enabled = state.hasCelAtCurrentFrame) { state.copyCel() }
        TimelineAction(Icons.Filled.ContentPaste, "Paste cel", enabled = state.canPaste) { state.pasteCel(); redraw() }
        TimelineAction(Icons.Filled.Clear, "Clear cel", enabled = state.hasCelAtCurrentFrame) { state.clearCelAtCurrentFrame(); redraw() }
        TimelineAction(Icons.Filled.Delete, "Remove frame") { state.removeFrame(); redraw() }
    }
}

@Composable
private fun TimelineAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    enabled: Boolean = true,
    tint: Color? = null,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(
            icon,
            contentDescription = description,
            tint = tint ?: if (enabled) Color.White else Color(0xFF55555C),
        )
    }
}

/** Compact −/value/+ stepper for the project frame rate. */
@Composable
private fun FpsStepper(fps: Int, onFps: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onFps(fps - 1) }, enabled = fps > 1, modifier = Modifier.size(28.dp)) {
            Icon(Icons.Filled.Remove, "Slower", tint = if (fps > 1) Color.White else Color(0xFF55555C))
        }
        Text("${fps}fps", color = Color.White)
        IconButton(onClick = { onFps(fps + 1) }, enabled = fps < 120, modifier = Modifier.size(28.dp)) {
            Icon(Icons.Filled.Add, "Faster", tint = if (fps < 120) Color.White else Color(0xFF55555C))
        }
    }
}





@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExportDialog(
    onDismiss: () -> Unit,
    onMp4: () -> Unit,
    onGif: () -> Unit,
    onPngSequence: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Export animation") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Exports use the scene's playback range at the project frame rate.")
                TextButton(onClick = onMp4, modifier = Modifier.fillMaxWidth()) { Text("Video (.mp4)") }
                TextButton(onClick = onGif, modifier = Modifier.fillMaxWidth()) { Text("Animated GIF") }
                TextButton(onClick = onPngSequence, modifier = Modifier.fillMaxWidth()) { Text("PNG sequence (.zip)") }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
