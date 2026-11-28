package com.foggerz.feature.canvas

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.FormatColorFill
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Loop
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.foggerz.core.model.BlendMode
import com.foggerz.core.model.Brush
import com.foggerz.core.model.BrushKind
import com.foggerz.core.model.DefaultBrushes
import com.foggerz.core.model.Layer
import com.foggerz.core.model.MediaTypes
import com.foggerz.core.model.MediaTypes.DocumentKind
import com.foggerz.core.model.TimelineDrag
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Main Jetpack Compose animation studio screen:
 *  - Top toolbar: Open, Save, Export (GIF / MP4 / PNG ZIP), Undo/Redo, Eyedropper, Bucket Fill,
 *    Onion Skin toggle + gear, Checkerboard toggle, Zoom % + Fit + 100%, Layer panel toggle.
 *  - Center row: Left Brush Rail + OpenGL ES 3.0 [CanvasView] + Right Colour & Layer Panel.
 *  - Bottom bar: Exposure-sheet Timeline (Play/Pause, Loop, In/Out points, FPS stepper,
 *    frame cell strip with drag-to-move cels, and cel actions: Insert, Duplicate, Hold,
 *    Copy, Cut, Paste, Clear, Remove).
 */
@Composable
fun StudioScreen() {
    val context = LocalContext.current
    val state = remember { StudioState() }
    val canvasView = remember { CanvasView(context, state) }

    // Forward Activity lifecycle ON_PAUSE / ON_RESUME to CanvasView for GL context backup/recovery
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, canvasView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> canvasView.onPause()
                Lifecycle.Event.ON_RESUME -> canvasView.onResume()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Playback cadence loop keyed on isPlaying and frameDurationMs
    LaunchedEffect(state.isPlaying, state.frameDurationMs, state.fps) {
        while (state.isPlaying) {
            delay(state.frameDurationMs)
            if (state.isPlaying) {
                state.advancePlayback()
            }
        }
    }

    // ---- Storage Access Framework launchers ---------------------------------

    val saveProjectLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(DocumentKind.PROJECT.mimeType),
    ) { uri: Uri? ->
        if (uri != null) {
            val out = runCatching { context.contentResolver.openOutputStream(uri) }.getOrNull()
            if (out != null) {
                state.statusMessage = "Saving project…"
                canvasView.saveProjectTo(out) { res ->
                    runCatching { out.close() }
                    state.statusMessage = res.fold(
                        onSuccess = { "Project saved" },
                        onFailure = { "Save failed: ${it.message}" },
                    )
                }
            }
        }
    }

    val openProjectLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            val input = runCatching { context.contentResolver.openInputStream(uri) }.getOrNull()
            if (input != null) {
                state.statusMessage = "Loading project…"
                canvasView.loadProjectFrom(input) { res ->
                    runCatching { input.close() }
                    state.statusMessage = res.fold(
                        onSuccess = { "Loaded ${it.name}" },
                        onFailure = { "Open failed: ${it.message}" },
                    )
                }
            }
        }
    }

    var pendingExportKind by remember { mutableStateOf(DocumentKind.GIF) }

    val exportStreamLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*"),
    ) { uri: Uri? ->
        if (uri != null) {
            val kind = pendingExportKind
            if (kind == DocumentKind.MP4) {
                val pfd = runCatching { context.contentResolver.openFileDescriptor(uri, "rw") }.getOrNull()
                if (pfd != null) {
                    state.statusMessage = "Exporting MP4…"
                    canvasView.exportAnimationTo(
                        kind = DocumentKind.MP4,
                        fd = pfd.fileDescriptor,
                        onProgress = { done, total ->
                            state.statusMessage = "Exporting MP4 ($done/$total)…"
                        },
                        onResult = { res ->
                            runCatching { pfd.close() }
                            state.statusMessage = res.fold(
                                onSuccess = { "Exported MP4" },
                                onFailure = { "MP4 export failed: ${it.message}" },
                            )
                        },
                    )
                }
            } else {
                val out = runCatching { context.contentResolver.openOutputStream(uri) }.getOrNull()
                if (out != null) {
                    state.statusMessage = "Exporting ${kind.name}…"
                    canvasView.exportAnimationTo(
                        kind = kind,
                        out = out,
                        onProgress = { done, total ->
                            state.statusMessage = "Exporting ${kind.name} ($done/$total)…"
                        },
                        onResult = { res ->
                            runCatching { out.close() }
                            state.statusMessage = res.fold(
                                onSuccess = { "Exported ${kind.name}" },
                                onFailure = { "Export failed: ${it.message}" },
                            )
                        },
                    )
                }
            }
        }
    }

    // ---- Main Studio Layout -------------------------------------------------

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .systemBarsPadding(),
    ) {
        TopStudioToolbar(
            state = state,
            onOpenProject = { openProjectLauncher.launch(MediaTypes.PROJECT_OPEN_MIME_TYPES) },
            onSaveProject = {
                val suggested = MediaTypes.suggestedFileName(state.project.name, DocumentKind.PROJECT)
                saveProjectLauncher.launch(suggested)
            },
            onExport = { kind ->
                pendingExportKind = kind
                val suggested = MediaTypes.suggestedFileName(state.project.name, kind)
                exportStreamLauncher.launch(suggested)
            },
            onUndo = { canvasView.triggerUndo() },
            onRedo = { canvasView.triggerRedo() },
            onFit = { canvasView.fitToView() },
            onZoom100 = { canvasView.zoom100() },
        )

        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            BrushRail(
                state = state,
                onOpenSettings = { state.showBrushSettings = true },
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(Color(0xFF16161A)),
            ) {
                AndroidView(
                    factory = { canvasView },
                    modifier = Modifier.fillMaxSize(),
                )

                // Floating status toast badge
                val msg = state.statusMessage
                if (msg != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 8.dp)
                            .clickable { state.statusMessage = null },
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }

            if (state.showSidePanel) {
                SideLayerAndColorPanel(state = state)
            }
        }

        TimelineBottomBar(state = state)
    }

    // ---- Modal Dialogs ------------------------------------------------------

    if (state.showBrushSettings) {
        BrushSettingsDialog(
            brush = state.brush,
            onUpdate = { state.updateBrush(it) },
            onReset = { state.resetBrushToDefault() },
            onDismiss = { state.showBrushSettings = false },
        )
    }

    if (state.showOnionSettings) {
        OnionSkinDialog(
            settings = state.onionSkin,
            onChange = {
                state.onionSkin = it
                state.requestRender()
            },
            onDismiss = { state.showOnionSettings = false },
        )
    }

    if (state.showColorPicker) {
        ColorPickerDialog(
            initialColor = state.color,
            recentColors = state.recentColors.colors,
            onConfirm = { state.commitColor(it) },
            onDismiss = { state.showColorPicker = false },
        )
    }
}

@Composable
private fun TopStudioToolbar(
    state: StudioState,
    onOpenProject: () -> Unit,
    onSaveProject: () -> Unit,
    onExport: (DocumentKind) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onFit: () -> Unit,
    onZoom100: () -> Unit,
) {
    var showExportMenu by remember { mutableStateOf(false) }
    val zoomPct = (state.viewport.scale * 100f).roundToInt()

    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = "Foggerz",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(end = 6.dp),
            )

            IconButton(onClick = onOpenProject) {
                Icon(Icons.Default.FileOpen, contentDescription = "Open Project")
            }
            IconButton(onClick = onSaveProject) {
                Icon(Icons.Default.Save, contentDescription = "Save Project")
            }

            Box {
                IconButton(onClick = { showExportMenu = true }) {
                    Icon(Icons.Default.IosShare, contentDescription = "Export Animation")
                }
                DropdownMenu(
                    expanded = showExportMenu,
                    onDismissRequest = { showExportMenu = false },
                ) {
                    DropdownMenuItem(
                        text = { Text("Export Animated GIF (.gif)") },
                        onClick = {
                            showExportMenu = false
                            onExport(DocumentKind.GIF)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Export H.264 Video (.mp4)") },
                        onClick = {
                            showExportMenu = false
                            onExport(DocumentKind.MP4)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Export PNG Sequence (.zip)") },
                        onClick = {
                            showExportMenu = false
                            onExport(DocumentKind.PNG_SEQUENCE)
                        },
                    )
                }
            }

            IconButton(onClick = onUndo, enabled = state.canUndo) {
                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo")
            }
            IconButton(onClick = onRedo, enabled = state.canRedo) {
                Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo")
            }

            // Eyedropper (one-shot)
            FilledTonalIconButton(
                onClick = { state.toggleEyedropper() },
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = if (state.eyedropperActive) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        Color.Transparent
                    },
                ),
            ) {
                Icon(Icons.Default.Colorize, contentDescription = "Eyedropper")
            }

            // Flood-fill bucket (one-shot)
            FilledTonalIconButton(
                onClick = { state.toggleFill() },
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = if (state.fillActive) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        Color.Transparent
                    },
                ),
            ) {
                Icon(Icons.Default.FormatColorFill, contentDescription = "Flood Fill Bucket")
            }

            // Onion skin toggle & settings gear
            FilledTonalIconButton(
                onClick = {
                    state.onionSkin = state.onionSkin.copy(enabled = !state.onionSkin.enabled)
                    state.requestRender()
                },
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = if (state.onionSkin.enabled) {
                        MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)
                    } else {
                        Color.Transparent
                    },
                ),
            ) {
                Icon(Icons.Default.Visibility, contentDescription = "Toggle Onion Skin")
            }
            IconButton(onClick = { state.showOnionSettings = true }) {
                Icon(Icons.Default.Settings, contentDescription = "Onion Skin Settings")
            }

            // Checkerboard backdrop toggle
            FilledTonalIconButton(
                onClick = {
                    state.showChecker = !state.showChecker
                    state.requestRender()
                },
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = if (state.showChecker) {
                        MaterialTheme.colorScheme.surfaceVariant
                    } else {
                        Color.Transparent
                    },
                ),
            ) {
                Icon(Icons.Default.GridOn, contentDescription = "Toggle Checkerboard")
            }

            // Zoom controls: Fit & 100%
            IconButton(onClick = onFit) {
                Icon(Icons.Default.FitScreen, contentDescription = "Fit Canvas")
            }
            TextButton(onClick = onZoom100, contentPadding = PaddingValues(horizontal = 8.dp)) {
                Text("$zoomPct%", fontFamily = FontFamily.Monospace)
            }

            // Side panel toggle
            FilledTonalIconButton(
                onClick = { state.showSidePanel = !state.showSidePanel },
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = if (state.showSidePanel) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
                    } else {
                        Color.Transparent
                    },
                ),
            ) {
                Icon(Icons.Default.Layers, contentDescription = "Toggle Layers & Colour Panel")
            }
        }
    }
}

@Composable
private fun BrushRail(
    state: StudioState,
    onOpenSettings: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier
            .width(68.dp)
            .fillMaxHeight(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .padding(vertical = 8.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (b in DefaultBrushes.all) {
                val selected = state.brush.id == b.id && !state.eyedropperActive && !state.fillActive
                Surface(
                    color = if (selected) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
                    } else {
                        Color.Transparent
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { state.selectBrush(b) },
                ) {
                    Column(
                        modifier = Modifier.padding(vertical = 6.dp, horizontal = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            imageVector = when (b.kind) {
                                BrushKind.ERASER -> Icons.Default.Clear
                                BrushKind.PENCIL, BrushKind.INK -> Icons.Default.Create
                                else -> Icons.Default.Brush
                            },
                            contentDescription = b.name,
                            tint = if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = b.name,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Spacer(Modifier.weight(1f))

            // Active colour button -> opens HSV picker
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(state.color.toComposeColor())
                    .border(2.dp, Color.White, CircleShape)
                    .clickable { state.showColorPicker = true },
            )

            // Tune button -> opens Brush Settings Panel
            IconButton(onClick = onOpenSettings) {
                Icon(Icons.Default.Tune, contentDescription = "Brush Settings")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun SideLayerAndColorPanel(
    state: StudioState,
) {
    var layerToRename by remember { mutableStateOf<Layer?>(null) }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier
            .width(240.dp)
            .fillMaxHeight(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp),
        ) {
            // ---- Palette & HSV Picker header ----
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Colour", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                TextButton(
                    onClick = { state.showColorPicker = true },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Icon(Icons.Default.Palette, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("HSV", style = MaterialTheme.typography.labelMedium)
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            ) {
                for (swatch in state.project.colorPalette) {
                    val isSelected = swatch.toArgb() == state.color.toArgb()
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(swatch.toComposeColor())
                            .border(
                                width = if (isSelected) 2.dp else 1.dp,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.3f),
                                shape = CircleShape,
                            )
                            .clickable { state.commitColor(swatch) },
                    )
                }
            }

            if (!state.recentColors.isEmpty()) {
                Text(
                    "Recent",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 4.dp),
                ) {
                    for (rc in state.recentColors.colors) {
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(rc.toComposeColor())
                                .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                                .clickable { state.commitColor(rc) },
                        )
                    }
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))

            // ---- Layers Header ----
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Layers", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                IconButton(onClick = { state.addLayer() }, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Add, contentDescription = "Add Layer")
                }
            }

            val layersTopDown = state.activeScene.layers.asReversed()
            val canDeleteLayer = state.activeScene.layers.size > 1

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(layersTopDown, key = { it.id }) { layer ->
                    val isSelected = layer.id == state.activeLayer?.id
                    LayerRowCard(
                        layer = layer,
                        isSelected = isSelected,
                        canDelete = canDeleteLayer,
                        onSelect = { state.selectLayer(layer.id) },
                        onToggleVisible = { state.toggleLayerVisible(layer.id) },
                        onMoveUp = { state.moveLayerUp(layer.id) },
                        onMoveDown = { state.moveLayerDown(layer.id) },
                        onRename = { layerToRename = layer },
                        onDelete = { state.deleteLayer(layer.id) },
                        onOpacityChange = { state.setLayerOpacity(layer.id, it) },
                        onBlendModeChange = { state.setLayerBlendMode(layer.id, it) },
                    )
                }
            }
        }
    }

    val targetRename = layerToRename
    if (targetRename != null) {
        RenameLayerDialog(
            currentName = targetRename.name,
            onConfirm = { state.renameLayer(targetRename.id, it) },
            onDismiss = { layerToRename = null },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LayerRowCard(
    layer: Layer,
    isSelected: Boolean,
    canDelete: Boolean,
    onSelect: () -> Unit,
    onToggleVisible: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onOpacityChange: (Float) -> Unit,
    onBlendModeChange: (BlendMode) -> Unit,
) {
    var blendExpanded by remember { mutableStateOf(false) }

    Surface(
        color = if (isSelected) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
        },
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect),
    ) {
        Column(modifier = Modifier.padding(6.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                IconButton(onClick = onToggleVisible, modifier = Modifier.size(26.dp)) {
                    Icon(
                        imageVector = if (layer.visible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                        contentDescription = "Toggle Visibility",
                        modifier = Modifier.size(16.dp),
                    )
                }
                Text(
                    text = layer.name,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                )
                IconButton(onClick = onMoveUp, modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Default.ArrowUpward, contentDescription = "Move Layer Up", modifier = Modifier.size(14.dp))
                }
                IconButton(onClick = onMoveDown, modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Default.ArrowDownward, contentDescription = "Move Layer Down", modifier = Modifier.size(14.dp))
                }
                IconButton(onClick = onRename, modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Default.Edit, contentDescription = "Rename Layer", modifier = Modifier.size(14.dp))
                }
                IconButton(onClick = onDelete, enabled = canDelete, modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete Layer", modifier = Modifier.size(14.dp))
                }
            }

            if (isSelected) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                ) {
                    Text(
                        "Op ${(layer.opacity * 100).roundToInt()}%",
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.width(52.dp),
                    )
                    Slider(
                        value = layer.opacity,
                        onValueChange = onOpacityChange,
                        valueRange = 0f..1f,
                        modifier = Modifier.weight(1f).height(24.dp),
                    )
                }

                ExposedDropdownMenuBox(
                    expanded = blendExpanded,
                    onExpandedChange = { blendExpanded = it },
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                ) {
                    OutlinedTextField(
                        value = layer.blendMode.displayName,
                        onValueChange = {},
                        readOnly = true,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.labelSmall,
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = blendExpanded) },
                        modifier = Modifier
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth(),
                    )
                    ExposedDropdownMenu(
                        expanded = blendExpanded,
                        onDismissRequest = { blendExpanded = false },
                    ) {
                        for (mode in BlendMode.entries) {
                            DropdownMenuItem(
                                text = { Text(mode.displayName, style = MaterialTheme.typography.bodySmall) },
                                onClick = {
                                    blendExpanded = false
                                    onBlendModeChange(mode)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TimelineBottomBar(
    state: StudioState,
) {
    val scene = state.activeScene
    val range = scene.playbackRange

    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            // Top timeline action row: playback controls, in/out points, FPS stepper, and exposure-sheet actions
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                FilledTonalIconButton(
                    onClick = { state.togglePlayback() },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (state.isPlaying) "Pause" else "Play",
                    )
                }

                // Loop toggle
                FilledTonalIconButton(
                    onClick = { state.toggleLoop() },
                    modifier = Modifier.size(32.dp),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = if (scene.loop) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
                        } else {
                            Color.Transparent
                        },
                    ),
                ) {
                    Icon(Icons.Default.Loop, contentDescription = "Toggle Loop", modifier = Modifier.size(18.dp))
                }

                // In / Out points
                TextButton(
                    onClick = { state.setInPointToCurrent() },
                    contentPadding = PaddingValues(horizontal = 6.dp),
                ) {
                    Text("In:${range.first + 1}", fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                }
                TextButton(
                    onClick = { state.setOutPointToCurrent() },
                    contentPadding = PaddingValues(horizontal = 6.dp),
                ) {
                    Text("Out:${range.last + 1}", fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                }

                // FPS stepper
                FpsStepper(
                    fps = state.fps,
                    onFpsChange = { state.setFps(it) },
                )

                Spacer(Modifier.width(8.dp))

                // Exposure-sheet cel editing actions
                TextButton(
                    onClick = { state.insertFrame() },
                    contentPadding = PaddingValues(horizontal = 6.dp),
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(14.dp))
                    Text("Frame", fontSize = 11.sp)
                }
                TextButton(
                    onClick = { state.duplicateCelToNextFrame() },
                    enabled = state.hasCelAtCurrentFrame,
                    contentPadding = PaddingValues(horizontal = 6.dp),
                ) {
                    Text("Dup", fontSize = 11.sp)
                }
                TextButton(
                    onClick = { state.extendExposure() },
                    contentPadding = PaddingValues(horizontal = 6.dp),
                ) {
                    Text("Hold+1", fontSize = 11.sp)
                }
                IconButton(
                    onClick = { state.copyCelAtCurrentFrame() },
                    enabled = state.hasCelAtCurrentFrame,
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy Cel", modifier = Modifier.size(16.dp))
                }
                IconButton(
                    onClick = { state.cutCelAtCurrentFrame() },
                    enabled = state.hasCelAtCurrentFrame,
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(Icons.Default.ContentCut, contentDescription = "Cut Cel", modifier = Modifier.size(16.dp))
                }
                IconButton(
                    onClick = { state.pasteCelAtCurrentFrame() },
                    enabled = state.canPaste,
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(Icons.Default.ContentPaste, contentDescription = "Paste Cel", modifier = Modifier.size(16.dp))
                }
                IconButton(
                    onClick = { state.clearCelAtCurrentFrame() },
                    enabled = state.hasCelAtCurrentFrame,
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(Icons.Default.Clear, contentDescription = "Clear Cel", modifier = Modifier.size(16.dp))
                }
                IconButton(
                    onClick = { state.removeFrame() },
                    enabled = scene.frameCount > 1,
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(Icons.Default.Delete, contentDescription = "Remove Frame", modifier = Modifier.size(16.dp))
                }
            }

            // Bottom frame cell strip with tap-to-seek and drag-to-move cel
            FrameStrip(state = state)
        }
    }
}

@Composable
private fun FpsStepper(
    fps: Int,
    onFpsChange: (Int) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
            .padding(horizontal = 2.dp),
    ) {
        IconButton(onClick = { onFpsChange(fps - 1) }, modifier = Modifier.size(24.dp)) {
            Icon(Icons.Default.Remove, contentDescription = "Decrease FPS", modifier = Modifier.size(14.dp))
        }
        Text(
            text = "${fps}fps",
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        IconButton(onClick = { onFpsChange(fps + 1) }, modifier = Modifier.size(24.dp)) {
            Icon(Icons.Default.Add, contentDescription = "Increase FPS", modifier = Modifier.size(14.dp))
        }
    }
}

@Composable
private fun FrameStrip(
    state: StudioState,
) {
    val scene = state.activeScene
    val activeLayer = state.activeLayer
    val range = scene.playbackRange
    val cellWidthDp = 36.dp
    val spacingDp = 4.dp
    val density = LocalDensity.current
    val cellWidthPx = with(density) { cellWidthDp.toPx() }
    val spacingPx = with(density) { spacingDp.toPx() }

    var dragStartX by remember { mutableFloatStateOf(0f) }
    var dragEndX by remember { mutableFloatStateOf(0f) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(vertical = 4.dp)
            .pointerInput(scene.frameCount, activeLayer?.id) {
                detectDragGestures(
                    onDragStart = { offset ->
                        dragStartX = offset.x
                        dragEndX = offset.x
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        dragEndX = change.position.x
                    },
                    onDragEnd = {
                        val resolved = TimelineDrag.resolveDrag(
                            startX = dragStartX,
                            endX = dragEndX,
                            frameCount = scene.frameCount,
                            cellWidth = cellWidthPx,
                            spacing = spacingPx,
                            hasCelAt = { state.hasCelAt(it) },
                        )
                        if (resolved != null && resolved.isMove) {
                            state.moveCel(resolved.from, resolved.to)
                        }
                    },
                )
            },
        horizontalArrangement = Arrangement.spacedBy(spacingDp),
    ) {
        for (f in 0 until scene.frameCount) {
            val isCurrent = f == state.currentFrame
            val inRange = f in range
            val isInEdge = f == range.first
            val isOutEdge = f == range.last
            val hasExplicitCel = activeLayer?.cels?.containsKey(f) == true
            val hasHeldCel = !hasExplicitCel && activeLayer?.celAt(f) != null

            val bgColor = when {
                isCurrent -> MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                inRange -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f)
            }
            val borderColor = when {
                isCurrent -> MaterialTheme.colorScheme.primary
                isInEdge || isOutEdge -> MaterialTheme.colorScheme.secondary
                else -> Color.White.copy(alpha = 0.15f)
            }

            Box(
                modifier = Modifier
                    .size(width = cellWidthDp, height = 40.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(bgColor)
                    .border(
                        width = if (isCurrent || isInEdge || isOutEdge) 2.dp else 1.dp,
                        color = borderColor,
                        shape = RoundedCornerShape(6.dp),
                    )
                    .clickable { state.seekFrame(f) },
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "${f + 1}",
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        color = if (inRange) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                        },
                    )
                    Spacer(Modifier.height(2.dp))
                    // Indicator dot for explicit drawing vs held drawing
                    when {
                        hasExplicitCel -> Box(
                            Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                        )
                        hasHeldCel -> Box(
                            Modifier
                                .size(width = 12.dp, height = 2.dp)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                        )
                        else -> Spacer(Modifier.height(7.dp))
                    }
                }
            }
        }
    }
}
