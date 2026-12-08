package com.foggerz.feature.canvas

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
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
/** Prefs key: the Start overlay's "Don't show again". */
const val START_NEVER_KEY = "start_never"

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
    // Cel bytes from a load whose canvas size differs: the size-keyed
    // CanvasView is re-created and installs them in its factory.
    var pendingCels by remember { mutableStateOf<Map<Long, ByteArray>?>(null) }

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
                        view.stagedForResize?.let { staged -> pendingCels = staged }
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

    // --- InkFrame overlays, gallery, stylus, launchers -----------------------
    val prefs = remember { context.getSharedPreferences("foggerz", android.content.Context.MODE_PRIVATE) }
    var startOpen by remember {
        mutableStateOf(initialUi.overlay?.let { it == "start" } ?: !prefs.getBoolean(START_NEVER_KEY, false))
    }
    var studioOpen by remember { mutableStateOf(initialUi.overlay == "studio") }
    var helpOpen by remember { mutableStateOf(initialUi.overlay == "help") }
    var galleryOpen by remember { mutableStateOf(initialUi.overlay == "gallery") }
    var stylusDiagOpen by remember { mutableStateOf(false) }
    var galleryManage by remember { mutableStateOf(false) }
    var fxPanelOpen by remember { mutableStateOf(false) }
    var immersive by remember { mutableStateOf(false) }
    var stylusReading by remember { mutableStateOf<CanvasView.StylusReading?>(null) }
    var stylusSamples by remember { mutableStateOf(0) }
    var paperRect by remember { mutableStateOf<android.graphics.RectF?>(null) }
    var frameThumbs by remember { mutableStateOf<Map<Int, ImageBitmap>>(emptyMap()) }
    val gallery = remember { GalleryStore(java.io.File(context.filesDir, "gallery")) }
    var galleryCards by remember { mutableStateOf<List<GalleryCard>>(emptyList()) }

    // Full (web fullscreen): hide the system bars while immersive.
    LaunchedEffect(immersive) {
        val window = (context as? android.app.Activity)?.window ?: return@LaunchedEffect
        val ctl = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
        if (immersive) {
            ctl.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            ctl.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        } else {
            ctl.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        }
    }

    /** Applies a loaded project; a different canvas size re-creates the view. */
    fun applyLoaded(view: CanvasView, loaded: Project) {
        view.stagedForResize?.let { staged -> pendingCels = staged }
        state.replaceProject(loaded)
        view.requestRender()
    }

    fun newFromTemplate(t: com.foggerz.core.model.ProjectTemplate) {
        val view = canvasView
        if (view != null && t.widthPx == state.project.canvas.widthPx && t.heightPx == state.project.canvas.heightPx) {
            view.resetForNewDocument()
        }
        pendingCels = null
        autosaveFile.delete()
        lastAutosaved = null
        state.startFromTemplate(t)
        canvasView?.requestRender()
    }

    fun refreshGallery() {
        galleryCards = gallery.list().map { e ->
            val thumb = runCatching {
                android.graphics.BitmapFactory.decodeFile(gallery.thumbFile(e.id).path)?.asImageBitmap()
            }.getOrNull()
            GalleryCard(e.id, e.name, e.detail, thumb, e.id == state.project.id)
        }
    }

    /** Saves the open canvas into its gallery slot (+ thumbnail). False when the gallery is full. */
    fun stashCurrentInGallery(): Boolean {
        val view = canvasView ?: return false
        val p = state.project
        if (!gallery.has(p.id) && gallery.isFull) return false
        var ok = false
        view.saveProject(p, gallery.projectFile(p.id)) { r -> ok = r.isSuccess }
        if (!ok) return false
        runCatching {
            val t = view.thumbnail(state.buildExportDrawList(state.currentFrame), 160)
            java.io.FileOutputStream(gallery.thumbFile(p.id)).use { t.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            t.recycle()
        }
        gallery.write(p.id, p.name, "${p.canvas.widthPx}×${p.canvas.heightPx} · ${state.scene.frameCount}f")
        return true
    }

    fun openGallery() {
        if (!stashCurrentInGallery() && !gallery.has(state.project.id)) {
            state.statusMessage = "Gallery full · this canvas isn't in it"
        }
        refreshGallery()
        galleryOpen = true
    }

    fun switchToGallery(id: String) {
        val view = canvasView ?: return
        if (id == state.project.id) { galleryOpen = false; return }
        stashCurrentInGallery()
        view.loadProject(gallery.projectFile(id)) { result ->
            result.fold(
                onSuccess = { loaded ->
                    autosaveFile.delete()
                    lastAutosaved = null
                    applyLoaded(view, loaded)
                    state.statusMessage = "Opened \u201c${loaded.name}\u201d"
                },
                onFailure = { state.statusMessage = "Gallery open failed: ${it.message}" },
            )
        }
        galleryOpen = false
        galleryManage = false
    }

    // Actions ▸ Export ▸ PNG: the current frame as a single PNG.
    val pngLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("image/png"),
    ) pngResult@{ uri ->
        val view = canvasView ?: return@pngResult
        if (uri == null) { state.statusMessage = "Export cancelled"; return@pngResult }
        val out = runCatching { resolver.openOutputStream(uri) }.getOrNull()
        if (out == null) { state.statusMessage = "Couldn't open destination"; return@pngResult }
        view.exportFramePng(state.buildExportDrawList(state.currentFrame), out) { r ->
            state.statusMessage = r.fold({ "Exported frame ${state.currentFrame + 1} as PNG" }, { "PNG export failed: ${it.message}" })
        }
    }
    // Layers ▸ Import: a reference image on a new layer (fit to the canvas).
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) importResult@{ uri ->
        if (uri == null) return@importResult
        val bmp = runCatching {
            resolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it) }
        }.getOrNull()
        if (bmp == null) { state.statusMessage = "Couldn't read that image"; return@importResult }
        val px = IntArray(bmp.width * bmp.height)
        bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        state.importImageLayer(px, bmp.width, bmp.height)
        bmp.recycle()
        canvasView?.requestRender()
    }

    // --- Orb fans: kid lists + collision-aware layout -------------------
    // InkFrame's kid inventory per orb (web makeNode/kidEl), with the
    // FoggerZ-only tools kept as extra kids. Nested groups (Onion, Export,
    // File, View, Stylus, Frames ▸ More / List, Layers ▸ Stack) are
    // drill-in branches with a BACK kid. One source of truth for where
    // every kid sits: the fans draw from it, the ring dims the beads under
    // it, and the ring's touch handler leaves those beads alone.
    var branches by remember { mutableStateOf(mapOf<String, String>()) }
    fun done() { fans = fans.closeUnpinned(); branches = emptyMap() }
    fun branchKid(orb: String, label: String, glyph: String, b: String) =
        FanKid("$label ›", false, glyph = glyph) { branches = branches + (orb to b) }
    fun backKid(orb: String) = FanKid("Back", false, glyph = "undo") { branches = branches - orb }
    fun flash(msg: String) { state.statusMessage = msg }

    fun brushGlyph(id: String) = when (id) {
        "water", "round", "airbrush" -> "marker"
        else -> id
    }
    val toolsKids = DefaultBrushes.inkFrame.map { b ->
        FanKid(
            b.name, state.brush.id == b.id && !state.fillActive, glyph = brushGlyph(b.id),
            // Long-press a brush = Brush Lab on that brush (web).
            onLongClick = { state.selectBrush(b); brushLabOpen = true; done() },
        ) {
            state.selectBrush(b)
            done()
        }
    } + listOf(
        FanKid("Fill", state.fillActive, glyph = "fill") {
            state.fillActive = !state.fillActive
            state.eyedropperActive = false
            canvasView?.fillActive = state.fillActive
            canvasView?.eyedropperActive = false
            state.statusMessage = if (state.fillActive) "Fill: tap an area" else null
            done()
        },
        FanKid("Library", state.brush.id == "round" || state.brush.id == "airbrush", glyph = "list") {
            state.showBrushLibrary = true; done()
        },
    )

    val lineKids = listOf(
        FanKid("StreamLine", false, dial = KidDial((state.brush.smoothing * 100f).toInt(), 0, 100) { v ->
            state.updateBrush { it.copy(smoothing = v / 100f) }
        }) {},
        FanKid("QuickShape", state.quickShape, glyph = "qshape") {
            state.quickShape = !state.quickShape
            flash(if (state.quickShape) "QuickShape ON · hold still to snap" else "QuickShape off")
        },
        FanKid("Constellation", state.constellation, glyph = "conste") {
            state.constellation = !state.constellation
            flash(if (state.constellation) "Constellation ON · tap to place stars, double-tap to close" else "Constellation off")
        },
        FanKid("Sym · ${state.symmetry}", state.symmetry > 1, glyph = "sym") { state.cycleSymmetry() },
        FanKid("Pen", state.shapeMode == ShapeMode.FREE, glyph = "pencil") { state.shapeMode = ShapeMode.FREE; done() },
        FanKid("Line", state.shapeMode == ShapeMode.LINE, glyph = "line") { state.shapeMode = ShapeMode.LINE; done() },
        FanKid("Rect", state.shapeMode == ShapeMode.RECT, glyph = "select") { state.shapeMode = ShapeMode.RECT; done() },
        FanKid("Oval", state.shapeMode == ShapeMode.ELLIPSE, glyph = "qshape") { state.shapeMode = ShapeMode.ELLIPSE; done() },
    )

    val colorKids = listOf(
        FanKid("Size", false, dial = KidDial(state.brush.sizePx.toInt().coerceIn(1, 120), 1, 120) { v ->
            state.updateBrush { it.copy(sizePx = v.toFloat()) }
        }) {},
        FanKid("Opacity", false, dial = KidDial((state.brush.opacity * 100f).toInt().coerceIn(5, 100), 5, 100) { v ->
            state.updateBrush { it.copy(opacity = v / 100f) }
        }) {},
        FanKid("Custom", colorCustomOpen, glyph = "custom") { colorCustomOpen = !colorCustomOpen },
        FanKid("Dropper", state.eyedropperActive, glyph = "dropper") {
            state.eyedropperActive = !state.eyedropperActive
            state.fillActive = false
            canvasView?.eyedropperActive = state.eyedropperActive
            canvasView?.fillActive = false
            state.statusMessage = if (state.eyedropperActive) "Eyedropper: tap the canvas" else null
            done()
        },
    ) + palette.swatches.map { c ->
        val rgba = RgbaColor.fromArgb(c.toArgb())
        FanKid("", state.color.toArgb() == rgba.toArgb(), solid = c) { state.commitColor(rgba); canvasView?.requestRender() }
    }

    val fxKids = listOf(
        FanKid("Bloom", false, glyph = "bloom") { state.applyFx(FxKind.BLOOM); canvasView?.requestRender() },
        FanKid("Sparkle", false, glyph = "sparkle") { state.applyFx(FxKind.SPARKLE); canvasView?.requestRender() },
        FanKid("Chroma", false, glyph = "chroma") { state.applyFx(FxKind.CHROMA); canvasView?.requestRender() },
        FanKid("Light · Blur", fxPanelOpen, glyph = "fx") { fxPanelOpen = !fxPanelOpen },
    )

    val actionKids: List<FanKid> = when (branches["ACTIONS"]) {
        "ONION" -> listOf(
            backKid("ACTIONS"),
            FanKid("Onion", state.onionSkin.enabled, glyph = "onion") {
                state.onionSkin = state.onionSkin.copy(enabled = !state.onionSkin.enabled); canvasView?.requestRender()
            },
            FanKid("O·Depth", false, dial = KidDial(if (state.onionSkin.enabled) state.onionSkin.framesBefore else 0, 0, 8) { v ->
                state.setOnionDepth(v); canvasView?.requestRender()
            }) {},
            FanKid("Ghost", false, dial = KidDial((state.onionSkin.nearOpacity * 100f).toInt().coerceIn(5, 85), 5, 85) { v ->
                state.onionSkin = state.onionSkin.copy(nearOpacity = v / 100f, farOpacity = (v / 100f * 0.3f).coerceAtLeast(0.02f))
                canvasView?.requestRender()
            }) {},
            FanKid("Tint", false, dial = KidDial((state.onionSkin.tintStrength * 100f).toInt(), 0, 100) { v ->
                state.onionSkin = state.onionSkin.copy(tintStrength = v / 100f); canvasView?.requestRender()
            }) {},
            FanKid("O·Lay", state.onionLayerOnly, glyph = "layers") {
                state.onionLayerOnly = !state.onionLayerOnly
                flash(if (state.onionLayerOnly) "Onion: active layer only" else "Onion: full frame")
                canvasView?.requestRender()
            },
            FanKid("Settings", false, glyph = "list") { state.showOnionSettings = true; done() },
        )
        "EXPORT" -> listOf(
            backKid("ACTIONS"),
            FanKid("PNG", false, glyph = "export") {
                pngLauncher.launch(MediaTypes.suggestedFileName(state.project.name, MediaTypes.DocumentKind.PNG_SEQUENCE).substringBeforeLast('.') + "-${state.currentFrame + 1}.png")
                done()
            },
            FanKid("GIF", false, glyph = "gif") { doExport(ExportManager.ExportFormat.GIF); done() },
            FanKid("Video", false, glyph = "video") { doExport(ExportManager.ExportFormat.MP4); done() },
            FanKid("PNG seq", false, glyph = "list") { doExport(ExportManager.ExportFormat.PNG_SEQUENCE); done() },
        )
        "FILE" -> listOf(
            backKid("ACTIONS"),
            FanKid("New", false, glyph = "add") { startOpen = true; done() },
            FanKid("Open", false, glyph = "imp") { onOpen(); done() },
            FanKid("Save", false, glyph = "export") { onSave(); done() },
            FanKid("Report .json", false, glyph = "list") { reportJsonLauncher.launch("foggerz-report.json"); done() },
            FanKid("Report .md", false, glyph = "list") { reportMdLauncher.launch("foggerz-report.md"); done() },
        )
        "VIEW" -> listOf(
            backKid("ACTIONS"),
            FanKid("Fit", false, glyph = "full") { canvasView?.fitToScreen(); done() },
            FanKid("100%", false, glyph = "expand") { canvasView?.resetZoom(); done() },
            FanKid("Full", state.zen && immersive, glyph = "full") {
                immersive = !immersive
                state.zen = immersive
                done()
            },
            FanKid("Expand", state.zen, glyph = "expand") { state.zen = !state.zen; done() },
            FanKid("Text", state.readableText, glyph = "list") {
                state.readableText = !state.readableText
                flash(if (state.readableText) "Readable text ON · high contrast labels" else "Readable text off")
            },
            FanKid("Checker", state.showChecker, glyph = "paper") {
                state.showChecker = !state.showChecker
                canvasView?.setShowChecker(state.showChecker)
            },
        )
        "STYLUS" -> listOf(
            backKid("ACTIONS"),
            FanKid("Stylus", state.stylusOnly, glyph = "stylus") {
                state.stylusOnly = !state.stylusOnly
                flash(if (state.stylusOnly) "Stylus-only ON · only the pen draws" else "Stylus-only off")
            },
            FanKid("Palm", state.palmReject, glyph = "palm") {
                state.palmReject = !state.palmReject
                flash(if (state.palmReject) "Palm rejection ON · rest your hand freely" else "Palm rejection off")
            },
            FanKid(state.barrelMode.title, state.barrelMode != BarrelMode.OFF, glyph = "stylus") {
                state.barrelMode = BarrelMode.entries[(state.barrelMode.ordinal + 1) % BarrelMode.entries.size]
                flash("Barrel button · ${state.barrelMode.title}")
            },
            FanKid("Pen", stylusDiagOpen, glyph = "stylus") { stylusDiagOpen = true; done() },
        )
        else -> listOf(
            FanKid("Undo", false, glyph = "undo") { canvasView?.undo(); state.logEvent("undo") },
            FanKid("Redo", false, glyph = "redo") { canvasView?.redo(); state.logEvent("redo") },
            FanKid("Clear", false, glyph = "clear") { state.clearCurrentPixels(); canvasView?.requestRender() },
            branchKid("ACTIONS", "Onion", "onion", "ONION"),
            FanKid("Compare", state.compareMode, glyph = "compare") {
                if (!state.compareMode && state.scene.layers.count { it.visible } < 2) {
                    flash("Compare needs 2+ layers · add a layer first")
                } else {
                    state.compareMode = !state.compareMode
                    flash(if (state.compareMode) "Compare on · drag on the canvas to sweep the reveal" else "Compare off")
                }
            },
            FanKid("Paper", false, glyph = "paper", onLongClick = { state.cyclePaper() }) { state.cyclePaper() },
            branchKid("ACTIONS", "Export", "export", "EXPORT"),
            branchKid("ACTIONS", "File", "imp", "FILE"),
            branchKid("ACTIONS", "View", "full", "VIEW"),
            branchKid("ACTIONS", "Stylus", "stylus", "STYLUS"),
            FanKid("Help", false, glyph = "help") { helpOpen = true; done() },
        )
    }

    fun themeKid(kind: GlassThemeKind): FanKid {
        val tp = GlassPalettes.getValue(kind)
        return FanKid(kind.title, state.glassTheme == kind, swatch = listOf(tp.accent, tp.rose, tp.accentDeep, tp.blush)) {
            state.glassTheme = kind
        }
    }
    val themeKids = GlassThemeKind.entries.map { themeKid(it) }

    val framesKids: List<FanKid> = when (branches["FRAMES"]) {
        "MORE" -> listOf(
            backKid("FRAMES"),
            FanKid("H+", false, glyph = "hold") { state.adjustHolds(+1); canvasView?.requestRender() },
            FanKid("H−", false, glyph = "hold") { state.adjustHolds(-1); canvasView?.requestRender() },
            FanKid("Twos", false, glyph = "hold") { state.setOnTwos(); canvasView?.requestRender() },
            FanKid("Rev", false, glyph = "loop") { state.reverseFrames(); canvasView?.requestRender() },
            FanKid("Ping", false, glyph = "loop") { state.pingPongFrames(); canvasView?.requestRender() },
            FanKid("Clear", false, glyph = "clear") { state.clearCurrentPixels(); canvasView?.requestRender() },
            FanKid("All", state.selectedFrames.size == state.scene.frameCount && state.scene.frameCount > 1, glyph = "list") { state.selectAllFrames() },
            FanKid("None", false, glyph = "clear") { state.clearFrameSelection() },
            FanKid("Dissolve", state.dissolve, glyph = "dissolve") {
                state.dissolve = !state.dissolve
                flash(if (state.dissolve) "Dissolve playback ON" else "Hard-cut playback")
            },
            FanKid("Blur", state.motionBlur > 0f, glyph = "mblur") {
                state.motionBlur = if (state.motionBlur > 0f) 0f else 0.6f
                flash(if (state.motionBlur > 0f) "Motion-blur trails ON" else "Motion-blur off")
            },
            FanKid("P-Pong", state.pingPong, glyph = "loop") { state.togglePingPong() },
            FanKid("GIF", false, glyph = "gif") { doExport(ExportManager.ExportFormat.GIF); done() },
            FanKid("Video", false, glyph = "video") { doExport(ExportManager.ExportFormat.MP4); done() },
        )
        "LIST" -> listOf(backKid("FRAMES")) + run {
            val n = state.scene.frameCount
            val start = (state.currentFrame - 5).coerceIn(0, maxOf(0, n - 11))
            (start until minOf(n, start + 11))
        }.map { f ->
            FanKid(
                "", f == state.currentFrame, thumb = frameThumbs[f], badge = (f + 1).toString(),
                onLongClick = { state.toggleFrameSelection(f) },
            ) {
                if (state.selectedFrames.isNotEmpty()) state.toggleFrameSelection(f)
                else { state.setFrame(f, "frame list"); canvasView?.requestRender() }
            }.let { k -> if (f in state.selectedFrames) k.copy(selected = true) else k }
        }
        else -> listOf(
            FanKid(if (state.isPlaying) "Pause" else "Play", state.isPlaying, glyph = if (state.isPlaying) "pause" else "play") { state.togglePlay() },
            FanKid("Add", false, glyph = "add") { state.insertBlankFrames(1); canvasView?.requestRender() },
            FanKid("+4", false, glyph = "add") { state.insertBlankFrames(4); canvasView?.requestRender() },
            FanKid("Dup", false, glyph = "dup") { state.duplicateFrame(); canvasView?.requestRender() },
            FanKid("Del", false, glyph = "del") { state.deleteFrames(); canvasView?.requestRender() },
            FanKid("FPS", false, dial = KidDial(state.project.canvas.fps, 1, 24) { v -> state.setFps(v) }) {},
            FanKid("Hold", false, dial = KidDial(state.exposureSpan(state.currentFrame).coerceIn(1, 8), 1, 8) { v ->
                if (!state.setExposure(state.currentFrame, v)) flash("No drawing here to hold")
                canvasView?.requestRender()
            }) {},
            FanKid("Loop", state.scene.loop, glyph = "loop") {
                state.toggleLoop()
                flash(if (state.scene.loop) "Loop ON" else "Loop off")
            },
            FanKid("Sheet", showSheet, glyph = "frames") { showSheet = !showSheet },
            branchKid("FRAMES", "List", "list", "LIST"),
            branchKid("FRAMES", "More", "hold", "MORE"),
        )
    }

    val layersKids: List<FanKid> = listOf(
        FanKid("Add", false, glyph = "layerAdd") { state.addLayer(); flash("Layer added"); canvasView?.requestRender() },
        FanKid("Dup", false, glyph = "layerDup") { state.duplicateLayer(state.activeLayerId); canvasView?.requestRender() },
        FanKid("Del", false, glyph = "layerDel") {
            if (state.scene.layers.size <= 1) flash("Need at least one layer") else state.deleteLayer(state.activeLayerId)
            canvasView?.requestRender()
        },
        FanKid("Up", false, glyph = "layerUp") { state.moveLayerUp(state.activeLayerId); canvasView?.requestRender() },
        FanKid("Down", false, glyph = "layerDn") { state.moveLayerDown(state.activeLayerId); canvasView?.requestRender() },
        FanKid("Merge", false, glyph = "layerDn") { state.mergeLayerDown(state.activeLayerId); canvasView?.requestRender() },
        FanKid("Flat", false, glyph = "layers") { state.flattenLayers(); canvasView?.requestRender() },
        FanKid("Import", false, glyph = "imp") { importLauncher.launch(arrayOf("image/*")); done() },
        FanKid(if (state.activeLayer.visible) "Show" else "Hidden", state.activeLayer.visible, glyph = if (state.activeLayer.visible) "eyeOn" else "eyeOff") {
            state.toggleLayerVisible(state.activeLayerId); canvasView?.requestRender()
        },
        FanKid(state.activeLayer.blendMode.displayName, state.activeLayer.blendMode != com.foggerz.core.model.BlendMode.NORMAL, glyph = "blend") {
            state.cycleBlend(); canvasView?.requestRender()
        },
        FanKid("L·Op", false, dial = KidDial((state.activeLayer.opacity * 100f).toInt(), 0, 100) { v ->
            state.setLayerOpacity(state.activeLayerId, v / 100f); canvasView?.requestRender()
        }) {},
        FanKid("Stack", layersOpen, glyph = "list") { layersOpen = !layersOpen; done() },
    )

    val selectKids = listOf(
        FanKid("Rect", state.selectTool == SelectTool.RECT, glyph = "select") {
            state.selectTool = if (state.selectTool == SelectTool.RECT) SelectTool.NONE else SelectTool.RECT
            flash(if (state.selectTool == SelectTool.RECT) "Select · drag a rectangle, then drag it to move" else "Select off")
        },
        FanKid("Lasso", state.selectTool == SelectTool.LASSO, glyph = "lasso") {
            state.selectTool = if (state.selectTool == SelectTool.LASSO) SelectTool.NONE else SelectTool.LASSO
            flash(if (state.selectTool == SelectTool.LASSO) "Lasso · draw around, then drag it to move" else "Select off")
        },
        FanKid("Copy", state.selectionCopy, glyph = "dup") {
            state.selectionCopy = !state.selectionCopy
            flash(if (state.selectionCopy) "Drag duplicates the selection" else "Drag moves the selection")
        },
        FanKid("Delete", false, glyph = "del") {
            if (canvasView?.deleteSelection() == true) flash("Selection deleted") else flash("Nothing selected")
            canvasView?.requestRender()
        },
        FanKid("Deselect", false, glyph = "clear") {
            state.selectTool = SelectTool.NONE
            canvasView?.clearSelection()
            done()
        },
    )

    data class FanSpec(val orb: String, val kids: List<FanKid>, val left: Boolean, val up: Boolean = false)
    val fanSpecs = listOf(
        FanSpec("TOOLS", toolsKids, true),
        FanSpec("LINE", lineKids, true),
        FanSpec("COLOR", colorKids, false),
        FanSpec("FX", fxKids, false),
        FanSpec("ACTIONS", actionKids, false),
        FanSpec("THEMES", themeKids, false),
        FanSpec("FRAMES", framesKids, true, up = true),
        FanSpec("LAYERS", layersKids, true, up = true),
        FanSpec("SELECT", selectKids, true, up = true),
    )
    val innerWDp = with(density) { stageSize.width.toDp().value } - 20f
    val innerHDp = with(density) { stageSize.height.toDp().value } - 20f
    fun fanAnchorDp(orb: String, left: Boolean, up: Boolean = false): Offset =
        orbAnchor(orb)?.let { with(density) { Offset(it.x.toDp().value, it.y.toDp().value) } }
            ?: if (up) Offset(innerWDp / 2f, innerHDp + 40f) else Offset(if (left) 27f else innerWDp - 27f, innerHDp / 2f)
    fun fanObstacles(): List<FloatArray> {
        val rects = ArrayList<FloatArray>()
        for (orb in listOf("TOOLS", "LINE", "COLOR", "FX", "ACTIONS", "THEMES", "SQUARE_CHIP")) {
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
    fun fanLayoutFor(orb: String, kids: List<FanKid>, left: Boolean, up: Boolean = false): List<GestureMath.Puck> {
        if (innerWDp <= 0f || innerHDp <= 0f) return emptyList()
        val a = fanAnchorDp(orb, left, up)
        val widths = kids.map { it.captionWidth(density.fontScale) }
        val obstacles = fanObstacles()
        val key: List<Any> = listOf(widths, a, innerWDp, innerHDp, left, up, obstacles.map { it.toList() })
        fanLayoutCache[orb]?.let { (k, v) -> if (k == key) return v }
        val laid = GestureMath.layoutFan(widths, left, a.x, a.y, innerWDp, innerHDp, obstacles, opensUp = up)
        fanLayoutCache[orb] = key to laid
        return laid
    }
    // Footprints of every open fan: the ring dims (and won't take taps on) beads under them.
    val fanShield: List<GestureMath.Puck> = fanSpecs
        .filter { fans.isOpen(it.orb) }
        .flatMap { fanLayoutFor(it.orb, it.kids, it.left, it.up) }
    val fanShieldRef = androidx.compose.runtime.rememberUpdatedState(fanShield)
    // One hull rect (dp) per OPEN fan, spanning its orb and all its kids, so
    // the gaps between kids belong to the fan too (device report #1).
    val fanHulls: List<FloatArray> = fanSpecs
        .filter { fans.isOpen(it.orb) }
        .mapNotNull { spec ->
            val laid = fanLayoutFor(spec.orb, spec.kids, spec.left, spec.up)
            GestureMath.fanHull(laid, fanAnchorDp(spec.orb, spec.left, spec.up), pad = 8f)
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

    // Frames ▸ List thumbnails (rendered while that branch is open).
    LaunchedEffect(branches["FRAMES"], state.project, state.currentFrame) {
        if (branches["FRAMES"] != "LIST") return@LaunchedEffect
        kotlinx.coroutines.delay(120)
        val view = canvasView ?: return@LaunchedEffect
        val n = state.scene.frameCount
        val start = (state.currentFrame - 5).coerceIn(0, maxOf(0, n - 11))
        frameThumbs = (start until minOf(n, start + 11)).associateWith { f ->
            view.thumbnail(state.buildExportDrawList(f), 72).asImageBitmap()
        }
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
                    view.stagedForResize?.let { staged -> pendingCels = staged }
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

    Box(Modifier.fillMaxSize()) {
    Column(
        Modifier.fillMaxSize()
            .background(palette.deepShadow)
            // InkFrame theme world: horizon, rays, grain, vignette (web #bg stack).
            .drawBehind { drawInkAtmosphere(palette) }
            .testTag("glass_horizon_root"),
    ) {
        // Top cluster (release build): PLAY · CENTER · [Engine·V2 | Brush Lab] · ALL RINGS · TIMING.
        // The SQUARE chip lives on the frame; ping-pong lives in FRAMES ▸ More.
        if (!state.zen) {
            Box(
                Modifier.fillMaxWidth().padding(top = if (compactBars) 2.dp else 8.dp, bottom = if (compactBars) 0.dp else 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                InkTopTray(palette) {
                    InkPill(if (state.isPlaying) "Pause" else "Play", state.isPlaying, palette, { state.togglePlay() }, compact = compactBars)
                    InkPill("Center", false, palette, { canvasView?.fitToScreen() }, compact = compactBars)
                    InkSegmented(
                        "Engine · V2", "Brush Lab", brushLabOpen, palette,
                        onLeft = { brushLabOpen = false }, onRight = { brushLabOpen = !brushLabOpen },
                        compact = compactBars,
                    )
                    InkPill("All rings", allRings, palette, { allRings = !allRings }, compact = compactBars)
                    InkPill("Timing", timingOpen, palette, { timingOpen = !timingOpen }, compact = compactBars)
                }
            }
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
            Box(Modifier.fillMaxSize().padding(10.dp)) {
                Box(
                    Modifier.fillMaxSize().onGloballyPositioned { c ->
                        val o = c.positionInRoot()
                        if (o != stageContentOrigin) stageContentOrigin = o
                    },
                ) {
                    // Keyed on the canvas size: a template or gallery canvas of
                    // another size gets a fresh engine at that size (cels staged
                    // by the load are installed into it).
                    androidx.compose.runtime.key(state.project.canvas.widthPx, state.project.canvas.heightPx) {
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
                                pendingCels?.let { staged -> view.installStaged(staged); pendingCels = null }
                                view.engine.symmetry = state.symmetry
                                state.onUiInvalidate = { view.requestRender() }
                                view.onViewportChanged = { scale -> view.post { state.setZoom(scale) } }
                                state.postEngineWork = { block -> view.runOnEngine(block) }
                                view.onContextRestored = {
                                    view.requestRender()
                                    state.statusMessage = "Restored after display reset"
                                }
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
                                view.fillActive = state.fillActive
                                view.onFilled = { changed ->
                                    state.fillActive = false
                                    view.fillActive = false
                                    state.statusMessage = if (changed) "Filled" else "Nothing to fill there"
                                }
                                // InkFrame gestures: two-finger tap = undo, three = redo.
                                view.onTwoFingerTap = { view.undo(); state.logEvent("undo (two-finger tap)"); state.statusMessage = "Undo" }
                                view.onThreeFingerTap = { view.redo(); state.logEvent("redo (three-finger tap)"); state.statusMessage = "Redo" }
                                view.onSelectionChanged = { has -> state.hasSelection = has }
                                view.onQuickShape = { kind -> state.statusMessage = "QuickShape · $kind"; state.logEvent("quickshape: $kind") }
                                view.compareSceneProvider = { state.buildDrawListWithoutTop() }
                                view.eraserBrushProvider = { DefaultBrushes.eraser.copy(sizePx = state.brush.sizePx.coerceAtLeast(12f)) }
                                view.onStylusReading = { r -> stylusReading = r; stylusSamples++ }
                                view.onPaperRect = { r -> paperRect = r }
                            }
                        },
                        update = { view ->
                            // The view mirrors state on every change, so no code
                            // path (brush pick, panel, fan) can leave the canvas
                            // armed for FILL/PICK after the state was disarmed.
                            view.eyedropperActive = state.eyedropperActive
                            view.fillActive = state.fillActive
                            view.shapeMode = state.shapeMode
                            view.canvasShape = state.canvasShape
                            view.selectTool = state.selectTool
                            view.selectionCopy = state.selectionCopy
                            view.constellationActive = state.constellation
                            view.quickShapeEnabled = state.quickShape
                            view.engine.symmetry = state.symmetry
                            view.stylusOnly = state.stylusOnly
                            view.palmReject = state.palmReject
                            view.barrelMode = state.barrelMode
                            if (view.compareActive != state.compareMode) view.compareActive = state.compareMode
                            view.zen = state.zen
                            view.lensDiameterCanvasPx = state.brush.sizePx
                            view.setShowChecker(state.showChecker)
                            view.setPaperColor(state.paperArgb)
                            // Exports: over the paper, unless the checker (transparent mode) is on.
                            view.exportPaperArgb = if (state.showChecker) null else state.paperArgb
                            view.frameStyle = CanvasView.FrameStyle(
                                glassTop = palette.rose.copy(alpha = 0.46f).toArgb(),
                                glassBottom = palette.accent.copy(alpha = 0.26f).toArgb(),
                                stroke = palette.rose.copy(alpha = 0.45f).toArgb(),
                                bracket = palette.highlight.copy(alpha = 0.55f).toArgb(),
                                shadow = Color(0x8C14000E).toArgb(),
                            )
                        },
                        // Horizontal padding = ring zone + rail lane, so the
                        // paper, the ring and the orb rails never overlap.
                        // The view reaches FRAME_MARGIN_DP past that box for the frame
                        // glass; its fit keeps the paper where the ring expects it.
                        modifier = Modifier.fillMaxSize().padding(
                            horizontal = (40f + RING_SIDE_INSET_DP - FRAME_MARGIN_DP).dp,
                            vertical = (40f - FRAME_MARGIN_DP).dp,
                        ),
                    )
                    }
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

                    // The frame's SQUARE / CIRCLE chip (top-right) and the
                    // capacity badge under it, placed on the paper's live bounds.
                    paperRect?.let { r ->
                        val avLeft = with(density) { (40f + RING_SIDE_INSET_DP - FRAME_MARGIN_DP).dp.toPx() }
                        val avTop = with(density) { (40f - FRAME_MARGIN_DP).dp.toPx() }
                        Box(
                            Modifier
                                .offset { IntOffset((avLeft + r.left).toInt(), (avTop + r.top).toInt()) }
                                .size(with(density) { r.width().toDp() }, with(density) { r.height().toDp() }),
                        ) {
                            InkShapeChip(
                                state.canvasShape == CanvasShape.CIRCLE, palette,
                                onClick = {
                                    state.canvasShape = if (state.canvasShape == CanvasShape.CIRCLE) CanvasShape.SQUARE else CanvasShape.CIRCLE
                                    state.logEvent("canvas shape: ${state.canvasShape.name}")
                                    canvasView?.requestRender()
                                },
                                modifier = Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 6.dp)
                                    .onGloballyPositioned(recordOrb("SQUARE_CHIP")),
                            )
                            if (!state.zen) {
                                InkCapacityBadge(
                                    state.scene.frameCount, state.maxFrames, palette,
                                    // Bottom-left under the frame: the ring's playhead bead owns the centre.
                                    Modifier.align(Alignment.BottomStart).offset(x = 4.dp, y = 34.dp),
                                )
                            }
                        }
                    }

                    // Left orbs: TOOLS (upper), LINE (lower).
                    // The rail grip rides at the top of its own column, so it
                    // follows the rail and can never end up off-stage (the
                    // old fixed -180 dp offset put it outside short stages).
                    if (!state.zen) Column(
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
                            fans = fans.toggle("TOOLS"); branches = branches - "TOOLS"
                        }, pinned = fans.isPinned("TOOLS"), onLongClick = {
                            fans = fans.togglePin("TOOLS")
                            haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                            state.logEvent("orb pin: TOOLS -> ${fans.isPinned("TOOLS")}")
                        }, onDiscPositioned = recordOrb("TOOLS"), compact = compactRails, glyph = "tools", readable = state.readableText)
                        OrbButton("LINE", fans.isOpen("LINE"), palette, {
                            state.logEvent("orb: LINE -> " + if (fans.isOpen("LINE")) "closed" else "opened")
                            fans = fans.toggle("LINE"); branches = branches - "LINE"
                        }, pinned = fans.isPinned("LINE"), onLongClick = {
                            fans = fans.togglePin("LINE")
                            haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                            state.logEvent("orb pin: LINE -> ${fans.isPinned("LINE")}")
                        }, onDiscPositioned = recordOrb("LINE"), compact = compactRails, glyph = "line", readable = state.readableText)
                    }
                    // Right orbs: COLOR, FX, ACTIONS, THEMES. On very short
                    // stages (phone landscape with the FRAMES sheet open) the
                    // four orbs fold into a 2x2 block instead of clipping.
                    if (!state.zen) Column(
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
                                    fans = fans.toggle("COLOR"); branches = branches - "COLOR"
                                }, pinned = fans.isPinned("COLOR"), onLongClick = {
                                    fans = fans.togglePin("COLOR")
                                    haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                    state.logEvent("orb pin: COLOR -> ${fans.isPinned("COLOR")}")
                                }, onDiscPositioned = recordOrb("COLOR"), compact = compactRails, glyph = "color", readable = state.readableText)
                                }
                                "FX" -> {
                                OrbButton("FX", fans.isOpen("FX"), palette, {
                                    state.logEvent("orb: FX -> " + if (fans.isOpen("FX")) "closed" else "opened")
                                    fans = fans.toggle("FX"); branches = branches - "FX"
                                }, pinned = fans.isPinned("FX"), onLongClick = {
                                    fans = fans.togglePin("FX")
                                    haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                    state.logEvent("orb pin: FX -> ${fans.isPinned("FX")}")
                                }, onDiscPositioned = recordOrb("FX"), compact = compactRails, glyph = "fx", readable = state.readableText)
                                }
                                "ACTIONS" -> {
                                OrbButton("ACTIONS", fans.isOpen("ACTIONS"), palette, {
                                    state.logEvent("orb: ACTIONS -> " + if (fans.isOpen("ACTIONS")) "closed" else "opened")
                                    fans = fans.toggle("ACTIONS"); branches = branches - "ACTIONS"
                                }, pinned = fans.isPinned("ACTIONS"), onLongClick = {
                                    fans = fans.togglePin("ACTIONS")
                                    haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                    state.logEvent("orb pin: ACTIONS -> ${fans.isPinned("ACTIONS")}")
                                }, onDiscPositioned = recordOrb("ACTIONS"), compact = compactRails, glyph = "actions", readable = state.readableText)
                                }
                                "THEMES" -> {
                                OrbButton("THEMES", fans.isOpen("THEMES"), palette, {
                                    state.logEvent("orb: THEMES -> " + if (fans.isOpen("THEMES")) "closed" else "opened")
                                    fans = fans.toggle("THEMES"); branches = branches - "THEMES"
                                }, pinned = fans.isPinned("THEMES"), onLongClick = {
                                    fans = fans.togglePin("THEMES")
                                    haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                    state.logEvent("orb pin: THEMES -> ${fans.isPinned("THEMES")}")
                                }, onDiscPositioned = recordOrb("THEMES"), compact = compactRails, glyph = "themes", readable = state.readableText)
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
                        OrbFan(
                            kids = spec.kids,
                            pucks = fanLayoutFor(spec.orb, spec.kids, spec.left, spec.up),
                            palette = palette,
                            visible = fans.isOpen(spec.orb),
                            anchorDp = fanAnchorDp(spec.orb, spec.left, spec.up),
                            onKidTap = { label -> state.logEvent("fan pick: $label") },
                            readable = state.readableText,
                        )
                    }

                    // Fan panels.
                    if (colorCustomOpen) {
                        Box(Modifier.align(Alignment.TopEnd).padding(end = 72.dp, top = 4.dp).offset { colorOff }) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                PanelGrip(palette, onDrag = { d -> colorOff += d }, onDragEnd = { savePanelOff("poff_color", colorOff) })
                                ColorPanel(state, palette) { canvasView?.requestRender() }
                            }
                        }
                    }
                    if (fxPanelOpen) {
                        Box(Modifier.align(Alignment.TopEnd).padding(end = 72.dp, top = 4.dp).offset { fxOff }) {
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

        // Multi-track exposure sheet (FRAMES ▸ Sheet) — FoggerZ's, kept.
        AnimatedVisibility(
            visible = showSheet,
            enter = expandVertically(tween(180)) + fadeIn(tween(180)),
            exit = shrinkVertically(tween(140)) + fadeOut(tween(140)),
        ) {
            SheetStrip(state, palette) { canvasView?.requestRender() }
        }

        // Bottom bar (InkFrame): STUDIO · STEVEN, GALLERY | FRAMES, LAYERS,
        // SELECT over the full-width scrub rail, steppers + readout at the
        // right, and the collapse-all orb. The bottom orbs' fans open UP.
        Box(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = if (compactBars) 0.dp else 4.dp),
        ) {
            if (!state.zen) {
                Row(
                    Modifier.align(Alignment.Center).fillMaxWidth().padding(start = 150.dp, end = 120.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    InkScrubRail(
                        current = state.currentFrame,
                        count = state.scene.frameCount,
                        palette = palette,
                        onScrub = { f ->
                            state.beginFrameGesture("rail", "rail scrub")
                            state.setFrame(f, "rail")
                            canvasView?.requestRender()
                        },
                        onScrubEnd = { state.endFrameGesture("rail") },
                        loopIn = state.scene.playbackRange.first.takeIf { state.scene.playbackRange.count() < state.scene.frameCount },
                        loopOut = state.scene.playbackRange.last.takeIf { state.scene.playbackRange.count() < state.scene.frameCount },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (compactBars) 2.dp else 6.dp),
            ) {
                if (!state.zen) {
                    OrbButton("STUDIO · STEVEN", studioOpen, palette, { studioOpen = !studioOpen; state.logEvent("orb: STUDIO") },
                        onDiscPositioned = recordOrb("STUDIO"), compact = compactBars, glyph = "studio", readable = state.readableText)
                    OrbButton("GALLERY", galleryOpen, palette, { openGallery() },
                        onDiscPositioned = recordOrb("GALLERY"), compact = compactBars, glyph = "gallery", readable = state.readableText)
                    Spacer(Modifier.weight(1f))
                    for ((orb, glyph) in listOf("FRAMES" to "frames", "LAYERS" to "layers", "SELECT" to "select")) {
                        OrbButton(orb, fans.isOpen(orb), palette, {
                            state.logEvent("orb: $orb -> " + if (fans.isOpen(orb)) "closed" else "opened")
                            fans = fans.toggle(orb); branches = branches - orb
                        }, pinned = fans.isPinned(orb), onLongClick = {
                            fans = fans.togglePin(orb)
                            haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                        }, onDiscPositioned = recordOrb(orb), compact = compactBars, glyph = glyph, readable = state.readableText)
                    }
                    Spacer(Modifier.weight(1f))
                    InkStepper(false, palette, {
                        state.setFrame((state.currentFrame - 1).coerceAtLeast(0), "rail prev"); canvasView?.requestRender()
                    })
                    InkReadout("${state.currentFrame + 1} / ${state.scene.frameCount}", palette)
                    InkStepper(true, palette, {
                        state.setFrame((state.currentFrame + 1).coerceAtMost(state.scene.frameCount - 1), "rail next"); canvasView?.requestRender()
                    })
                } else {
                    Spacer(Modifier.weight(1f))
                }
                // Collapse all (web zen/deck control): closes every fan, branch and panel;
                // in zen it brings the chrome back.
                OrbButton(if (state.zen) "SHOW" else "COLLAPSE", false, palette, {
                    if (state.zen) { state.zen = false; immersive = false }
                    else {
                        fans = FanStack(); branches = emptyMap()
                        brushLabOpen = false; timingOpen = false; layersOpen = false
                        colorCustomOpen = false; fxPanelOpen = false; statementOpen = false; showSheet = false
                        state.logEvent("collapse all")
                    }
                }, compact = true, glyph = "expand", readable = state.readableText)
            }
        }
    }

    // The web flash(): status messages float above the bottom bar, then fade.
    val flashMsg = state.statusMessage
    LaunchedEffect(flashMsg) {
        if (flashMsg != null) {
            kotlinx.coroutines.delay(2600)
            if (state.statusMessage == flashMsg) state.statusMessage = null
        }
    }
    if (flashMsg != null) {
        Box(Modifier.fillMaxSize().padding(bottom = if (compactBars) 64.dp else 96.dp), contentAlignment = Alignment.BottomCenter) {
            InkFlash(flashMsg, palette)
        }
    }

    // --- Overlays ------------------------------------------------------------
    if (startOpen) {
        StartOverlay(
            palette,
            onTemplate = { t -> newFromTemplate(t); startOpen = false },
            onBlank = { newFromTemplate(com.foggerz.core.model.ProjectTemplates.classic); startOpen = false },
            onOpen = { startOpen = false; onOpen() },
            onGallery = { startOpen = false; openGallery() },
            onSkip = { startOpen = false },
            onNeverShow = {
                startOpen = false
                prefs.edit().putBoolean(START_NEVER_KEY, true).apply()
            },
        )
    }
    if (studioOpen) {
        StudioOverlay(
            state, palette,
            onDismiss = { studioOpen = false },
            onStart = { studioOpen = false; startOpen = true },
            onGallery = { studioOpen = false; openGallery() },
            onStatement = { studioOpen = false; statementOpen = true },
            onCopyReport = {
                clipboard.setText(AnnotatedString(state.reportJson()))
                state.statusMessage = "Report copied (JSON)"
            },
            onSaveReportJson = { reportJsonLauncher.launch("foggerz-report.json") },
            onSaveReportMd = { reportMdLauncher.launch("foggerz-report.md") },
            onToggleChecker = { state.showChecker = !state.showChecker; canvasView?.setShowChecker(state.showChecker) },
        )
    }
    if (helpOpen) HelpOverlay(palette) { helpOpen = false }
    if (stylusDiagOpen) StylusDiagOverlay(palette, stylusReading, stylusSamples, state) { stylusDiagOpen = false }
    if (galleryOpen) {
        GalleryOverlay(
            palette,
            cards = galleryCards,
            max = GalleryStore.MAX,
            manage = galleryManage,
            onPick = { id -> switchToGallery(id) },
            onNew = {
                if (galleryCards.size >= GalleryStore.MAX) state.statusMessage = "Gallery full · delete a canvas first (Manage)"
                else { galleryOpen = false; stashCurrentInGallery(); startOpen = true }
            },
            onToggleManage = { galleryManage = !galleryManage },
            onDelete = { id ->
                if (id == state.project.id) state.statusMessage = "That's the open canvas"
                else { gallery.delete(id); refreshGallery() }
            },
            onOpenFile = { galleryOpen = false; onOpen() },
            onDismiss = { galleryOpen = false; galleryManage = false },
        )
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
