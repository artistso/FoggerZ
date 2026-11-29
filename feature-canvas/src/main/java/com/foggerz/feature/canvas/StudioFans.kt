package com.foggerz.feature.canvas

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foggerz.core.model.OnionSkinStudio
import com.foggerz.core.model.RadialPatterns
import com.foggerz.core.model.RgbaColor
import com.foggerz.core.model.toPlannerSettings
import kotlin.math.roundToInt

/** RgbaColor → Compose Color (straight ARGB). */
fun RgbaColor.toComposeColor(): Color = Color(toArgb())

private fun RgbaColor.toHsv(): FloatArray {
    val hsv = FloatArray(3)
    android.graphics.Color.RGBToHSV(
        (r * 255).roundToInt().coerceIn(0, 255),
        (g * 255).roundToInt().coerceIn(0, 255),
        (b * 255).roundToInt().coerceIn(0, 255),
        hsv,
    )
    return hsv
}

private fun hsvToColor(h: Float, s: Float, v: Float, a: Float): RgbaColor =
    RgbaColor.fromArgb(android.graphics.Color.HSVToColor((a * 255).roundToInt().coerceIn(0, 255), floatArrayOf(h, s, v)))

// ---- COLOR ------------------------------------------------------------------

/**
 * The COLOR fan panel: an HSV square + hue strip (the web fan's split-tone
 * wheels in native form), preset swatches, and recent colours. Dragging edits
 * the live colour; releasing commits it to recents.
 */
@Composable
fun ColorPanel(state: StudioState, palette: GlassPalette, onChanged: () -> Unit) {
    val seed = remember(state.color) { state.color.toHsv() }
    var hue by remember(seed) { mutableStateOf(seed[0]) }
    var sat by remember(seed) { mutableStateOf(seed[1]) }
    var value by remember(seed) { mutableStateOf(seed[2]) }

    fun apply(h: Float, s: Float, v: Float) {
        hue = h; sat = s; value = v
        state.color = hsvToColor(h, s, v, state.color.a)
        onChanged()
    }

    GlassCard(palette, Modifier.size(width = 240.dp, height = 300.dp)) {
        Column {
            // Saturation/value square for the current hue.
            Canvas(
                modifier = Modifier.fillMaxWidth().height(150.dp)
                    .pointerInput(hue) {
                        detectDragGestures(
                            onDragEnd = { state.commitColor(state.color) },
                        ) { change, _ ->
                            change.consume()
                            val s = (change.position.x / size.width).coerceIn(0f, 1f)
                            val v = 1f - (change.position.y / size.height).coerceIn(0f, 1f)
                            apply(hue, s, v)
                        }
                    },
            ) {
                val hueColor = hsvToColor(hue, 1f, 1f, 1f).toComposeColor()
                drawRect(Brush.horizontalGradient(listOf(Color.White, hueColor)))
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                val cx = sat * size.width
                val cy = (1f - value) * size.height
                drawCircle(Color.White, radius = 7f, center = Offset(cx, cy), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f))
            }
            // Hue strip.
            Canvas(
                modifier = Modifier.fillMaxWidth().height(22.dp).padding(top = 6.dp)
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragEnd = { state.commitColor(state.color) },
                        ) { change, _ ->
                            change.consume()
                            val h = (change.position.x / size.width).coerceIn(0f, 1f) * 360f
                            apply(h, sat, value)
                        }
                    },
            ) {
                val stops = (0..6).map { i -> hsvToColor(i * 60f, 1f, 1f, 1f).toComposeColor() }
                drawRect(Brush.horizontalGradient(stops))
                val cx = (hue / 360f) * size.width
                drawCircle(Color.White, radius = 6f, center = Offset(cx, size.height / 2), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f))
            }
            GlassSliderRow("Opacity", state.color.a, 0f..1f, palette, { a ->
                state.color = state.color.copy(a = a)
                onChanged()
            }, format = { "${(it * 100).roundToInt()}%" })
            // Preset swatches.
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                listOf(
                    RgbaColor.BLACK, RgbaColor.WHITE,
                    RgbaColor(0.85f, 0.15f, 0.2f), RgbaColor(0.95f, 0.55f, 0.1f),
                    RgbaColor(0.95f, 0.85f, 0.2f), RgbaColor(0.2f, 0.75f, 0.3f),
                    RgbaColor(0.15f, 0.45f, 0.95f), RgbaColor(0.55f, 0.3f, 0.85f),
                ).forEach { c ->
                    Box(
                        modifier = Modifier.size(22.dp).clip(CircleShape)
                            .background(c.toComposeColor())
                            .border(1.dp, palette.rim, CircleShape)
                            .clickable { state.commitColor(c); onChanged() },
                    )
                }
            }
            // Recents.
            if (state.recentColors.size > 0) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) {
                    state.recentColors.colors.take(8).forEach { c ->
                        Box(
                            modifier = Modifier.size(16.dp).clip(CircleShape)
                                .background(c.toComposeColor())
                                .border(1.dp, palette.rim, CircleShape)
                                .clickable { state.commitColor(c); onChanged() },
                        )
                    }
                }
            }
        }
    }
}

// ---- FX (onion-skin studio) ---------------------------------------------------

/**
 * The FX fan panel: the Onion Skin Studio, native. Sliders edit the planner
 * settings the engine consumes; preset chips apply the ported web studio
 * presets through the documented bridge.
 */
@Composable
fun FxPanel(state: StudioState, palette: GlassPalette, onChanged: () -> Unit) {
    val skin = state.onionSkin
    GlassCard(palette, Modifier.size(width = 264.dp, height = 300.dp)) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("ONION SKIN", color = palette.blush, fontSize = 12.sp, modifier = Modifier.weight(1f))
                GlassChip(if (skin.enabled) "ON" else "OFF", skin.enabled, palette, {
                    state.onionSkin = skin.copy(enabled = !skin.enabled)
                    onChanged()
                })
            }
            GlassSliderRow("Depth", skin.framesBefore.toFloat(), 1f..6f, palette, { d ->
                state.onionSkin = state.onionSkin.copy(framesBefore = d.roundToInt(), framesAfter = d.roundToInt())
                onChanged()
            })
            GlassSliderRow("Ghost", skin.nearOpacity, 0f..1f, palette, { o ->
                state.onionSkin = state.onionSkin.copy(nearOpacity = o, farOpacity = o * 0.4f)
                onChanged()
            }, format = { "${(it * 100).roundToInt()}%" })
            GlassSliderRow("Tint", skin.tintStrength, 0f..1f, palette, { t ->
                state.onionSkin = state.onionSkin.copy(tintStrength = t)
                onChanged()
            }, format = { "${(it * 100).roundToInt()}%" })
            Text("PRESETS", color = palette.rose, fontSize = 10.sp, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OnionSkinStudio.PRESETS.forEach { preset ->
                    GlassChip(preset.label, false, palette, {
                        state.onionSkin = OnionSkinStudio.applyPreset(OnionSkinStudio.DEFAULTS, preset.id).toPlannerSettings()
                        onChanged()
                    })
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(top = 10.dp),
            ) {
                GlassChip("CHECKER", state.showChecker, palette, {
                    state.showChecker = !state.showChecker
                    onChanged()
                })
            }
        }
    }
}

// ---- Brush Lab ------------------------------------------------------------------

/** The Brush Lab panel: live editors for the active brush's parameters. */
@Composable
fun BrushLabPanel(state: StudioState, palette: GlassPalette) {
    val b = state.brush
    GlassCard(palette, Modifier.size(width = 264.dp, height = 316.dp)) {
        Column {
            Text("BRUSH LAB · ${b.name}", color = palette.blush, fontSize = 12.sp)
            GlassSliderRow("Size", b.sizePx, 1f..120f, palette, { state.brush = state.brush.copy(sizePx = it) }, format = { "${it.roundToInt()}px" })
            GlassSliderRow("Min size", b.minSizePx, 0f..40f, palette, { state.brush = state.brush.copy(minSizePx = it) }, format = { "${it.roundToInt()}px" })
            GlassSliderRow("Opacity", b.opacity, 0f..1f, palette, { state.brush = state.brush.copy(opacity = it) }, format = { "${(it * 100).roundToInt()}%" })
            GlassSliderRow("Flow", b.flow, 0f..1f, palette, { state.brush = state.brush.copy(flow = it) }, format = { "${(it * 100).roundToInt()}%" })
            GlassSliderRow("Hardness", b.hardness, 0f..1f, palette, { state.brush = state.brush.copy(hardness = it) }, format = { "${(it * 100).roundToInt()}%" })
            GlassSliderRow("Spacing", b.spacing, 0.02f..0.5f, palette, { state.brush = state.brush.copy(spacing = it) }, format = { "%.2f".format(it) })
            GlassSliderRow("Stabilize", b.smoothing, 0f..0.95f, palette, { state.brush = state.brush.copy(smoothing = it) }, format = { "${(it * 100).roundToInt()}%" })
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                GlassChip("PRESS→SIZE", b.pressureToSize, palette, { state.brush = state.brush.copy(pressureToSize = !state.brush.pressureToSize) })
                GlassChip("BUILD-UP", b.buildUp, palette, { state.brush = state.brush.copy(buildUp = !state.brush.buildUp) })
            }
        }
    }
}

// ---- TIMING ---------------------------------------------------------------------

/** The TIMING panel: FPS, radial hold patterns, and the playback range. */
@Composable
fun TimingPanel(state: StudioState, palette: GlassPalette, onChanged: () -> Unit) {
    GlassCard(palette, Modifier.size(width = 264.dp, height = 250.dp)) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("FPS", color = palette.blush, fontSize = 12.sp, modifier = Modifier.weight(1f))
                GlassChip("−", false, palette, { state.setFps(state.project.canvas.fps - 1); onChanged() })
                Text(
                    "${state.project.canvas.fps}",
                    color = palette.rose,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 10.dp),
                )
                GlassChip("+", false, palette, { state.setFps(state.project.canvas.fps + 1); onChanged() })
            }
            Text("HOLD PATTERN (active layer)", color = palette.rose, fontSize = 10.sp, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                RadialPatterns.PATTERNS.forEach { pattern ->
                    GlassChip(pattern.label, false, palette, {
                        state.applyHoldPattern(pattern)
                        onChanged()
                    })
                }
            }
            Text("PLAYBACK RANGE", color = palette.rose, fontSize = 10.sp, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                GlassChip("SET IN", false, palette, { state.setInPointToCurrent(); onChanged() })
                GlassChip("SET OUT", false, palette, { state.setOutPointToCurrent(); onChanged() })
                GlassChip("FULL", false, palette, { state.clearPlaybackRange(); onChanged() })
                GlassChip("LOOP", state.scene.loop, palette, { state.toggleLoop(); onChanged() })
            }
        }
    }
}

// ---- LAYERS -----------------------------------------------------------------------

/** The LAYERS panel: the scene's layer stack with the real layer operations. */
@Composable
fun LayersPanel(state: StudioState, palette: GlassPalette, onChanged: () -> Unit) {
    GlassCard(palette, Modifier.size(width = 264.dp, height = 300.dp)) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("LAYERS", color = palette.blush, fontSize = 12.sp, modifier = Modifier.weight(1f))
                GlassChip("+ ADD", false, palette, { state.addLayer(); onChanged() })
            }
            state.scene.layers.reversed().forEach { layer ->
                val active = layer.id == state.activeLayerId
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) palette.accent.copy(alpha = 0.25f) else palette.blush.copy(alpha = 0.06f))
                        .clickable { state.activeLayerId = layer.id; onChanged() }
                        .padding(8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            layer.name,
                            color = palette.blush,
                            fontSize = 11.sp,
                            modifier = Modifier.weight(1f),
                        )
                        GlassChip(if (layer.visible) "EYE" else "—", layer.visible, palette, {
                            state.toggleLayerVisible(layer.id); onChanged()
                        })
                        GlassChip("DUP", false, palette, { state.duplicateLayer(layer.id); onChanged() })
                        if (state.scene.layers.size > 1) {
                            GlassChip("DEL", false, palette, { state.deleteLayer(layer.id); onChanged() })
                        }
                    }
                    GlassSliderRow("Opacity", layer.opacity, 0f..1f, palette, { o ->
                        state.setLayerOpacity(layer.id, o); onChanged()
                    }, format = { "${(it * 100).roundToInt()}%" })
                }
            }
        }
    }
}

// ---- Deck status --------------------------------------------------------------------

/** The tablet command deck's status cells: Brush / Frame / Layers / Timing. */
@Composable
fun DeckStatus(state: StudioState, palette: GlassPalette) {
    GlassCard(palette, Modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
            DeckCell("BRUSH", state.brush.name, palette)
            DeckCell("FRAME", "${state.currentFrame + 1} / ${state.scene.frameCount}", palette)
            DeckCell("LAYERS", "${state.scene.layers.size}", palette)
            DeckCell("TIMING", "${state.project.canvas.fps} fps", palette)
        }
    }
}

@Composable
private fun DeckCell(label: String, value: String, palette: GlassPalette) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = palette.blush, fontSize = 13.sp)
        Text(label, color = palette.rose, fontSize = 9.sp)
    }
}
