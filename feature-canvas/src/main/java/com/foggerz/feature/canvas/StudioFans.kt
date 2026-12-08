package com.foggerz.feature.canvas

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foggerz.core.model.OnionSkinStudio
import com.foggerz.core.model.PhraseSegment
import com.foggerz.core.model.RadialMorph
import com.foggerz.core.model.RadialPhrases
import com.foggerz.core.model.RadialScore
import com.foggerz.core.model.ScoreSection
import com.foggerz.core.model.RadialPattern
import com.foggerz.core.model.RadialPatterns
import com.foggerz.core.model.RadialVariations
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

    GlassCard(palette, Modifier.size(width = 240.dp, height = 392.dp)) {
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
            // COLOR SCIENCE: the colour as a value SET (board architecture) —
            // the concept ramp, then this colour's own ramp; tap a stop to use it.
            val ramp = com.foggerz.core.model.ValueRamp.forColor(state.color)
            Text("COLOR SCIENCE", color = palette.blush, fontSize = 10.sp, modifier = Modifier.padding(top = 8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 3.dp)) {
                com.foggerz.core.model.ColorScience.CONCEPT_RAMP.forEach { c ->
                    Box(
                        modifier = Modifier.size(20.dp).clip(CircleShape)
                            .background(c.toComposeColor())
                            .border(1.dp, palette.rim, CircleShape)
                            .clickable { state.commitColor(c); onChanged() },
                    )
                }
                PracticalSunIcon(palette, Modifier.size(20.dp))
                RimLightIcon(palette, Modifier.size(20.dp))
                SkinOrbIcon(palette, Modifier.size(20.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 4.dp)) {
                ramp.stops.forEach { c ->
                    Box(
                        modifier = Modifier.size(20.dp).clip(CircleShape)
                            .background(c.toComposeColor())
                            .border(if (c == state.color) 2.dp else 1.dp, if (c == state.color) Color.White else palette.rim, CircleShape)
                            .clickable { state.commitColor(c); onChanged() },
                    )
                }
                Text("DEEP · SHADE · MID · HIGH · BLOOM", color = palette.rose, fontSize = 7.sp, modifier = Modifier.padding(start = 4.dp, top = 6.dp))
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

// ---- LIGHT SPHERE -----------------------------------------------------------------

/**
 * The Light Sphere control: a disc that IS a sphere under the current light.
 * Dragging moves the Practical Sun around it — position on the disc maps to
 * azimuth (angle) and elevation (centre = straight at the art, rim = grazing).
 * The sphere's own shading is computed with the same normal math the
 * composition pass uses (LightSphere.sphereShade).
 */
@Composable
fun LightSphereControl(state: StudioState, palette: GlassPalette) {
    val light = com.foggerz.engine.gl.LightPosition(state.lightAzimuth, state.lightElevation)
    var lightDragMoved by remember { mutableStateOf(false) }
    // Position on the disc -> light: angle = azimuth, distance from the
    // centre = elevation (centre = 90 deg straight at the art, rim =
    // grazing). The elevation bottoms out at 5 deg at the rim (90 - 85).
    fun applyLightAt(pos: Offset, w: Float, h: Float) {
        val dx = pos.x - w / 2f
        val dy = pos.y - h / 2f
        val dist = kotlin.math.sqrt(dx * dx + dy * dy)
        val frac = (dist / (w / 2f)).coerceIn(0f, 1f)
        var az = Math.toDegrees(kotlin.math.atan2(-dy.toDouble(), dx.toDouble())).toFloat()
        if (az < 0f) az += 360f
        state.lightAzimuth = az
        state.lightElevation = 90f - frac * 85f
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(104.dp).clip(CircleShape)
                .background(palette.deepBg.copy(alpha = 0.6f))
                .border(1.dp, palette.rim, CircleShape)
                .pointerInput(Unit) {
                    // One report line per gesture, on release (it used to log
                    // every drag sample: ~200 lines that pushed the rest of
                    // the session out of the capped event buffer).
                    detectDragGestures(
                        onDragStart = { pos ->
                            lightDragMoved = false
                            applyLightAt(pos, size.width.toFloat(), size.height.toFloat())
                        },
                        onDragEnd = { state.logEvent(state.lightLog(if (lightDragMoved) "drag" else "tap")) },
                        onDragCancel = { state.logEvent(state.lightLog("drag cancelled")) },
                    ) { change, _ ->
                        lightDragMoved = true
                        applyLightAt(change.position, size.width.toFloat(), size.height.toFloat())
                    }
                },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val steps = 26
                val cell = size.width / steps
                for (gy in 0 until steps) {
                    for (gx in 0 until steps) {
                        val nx = (gx + 0.5f) / steps * 2f - 1f
                        val ny = (gy + 0.5f) / steps * 2f - 1f
                        if (nx * nx + ny * ny > 1f) continue
                        val shade = com.foggerz.engine.gl.LightSphere.sphereShade(nx, ny, light)
                        val rampC = if (shade >= 0f) {
                            com.foggerz.core.model.ColorScience.blend(com.foggerz.core.model.ColorScience.ROSE_QUARTZ, com.foggerz.core.model.ColorScience.BLUSH_WHITE, shade)
                        } else {
                            com.foggerz.core.model.ColorScience.blend(com.foggerz.core.model.ColorScience.ROSE_QUARTZ, com.foggerz.core.model.ColorScience.DEEP_VIOLET, -shade)
                        }
                        drawRect(rampC.toComposeColor(), Offset(gx * cell, gy * cell), Size(cell + 1f, cell + 1f))
                    }
                }
                // The sun puck rides the disc at the light's position.
                val azR = Math.toRadians(state.lightAzimuth.toDouble())
                val frac = (90f - state.lightElevation) / 85f
                val sx = center.x + (kotlin.math.cos(azR) * frac * size.width / 2f).toFloat()
                val sy = center.y - (kotlin.math.sin(azR) * frac * size.height / 2f).toFloat()
                drawCircle(Color.White.copy(alpha = 0.9f), radius = 7f, center = Offset(sx, sy))
                drawCircle(palette.accent, radius = 4.5f, center = Offset(sx, sy))
            }
        }
        Column(Modifier.padding(start = 10.dp)) {
            PracticalSunIcon(palette, Modifier.size(30.dp))
            Text("AZ ${state.lightAzimuth.roundToInt()}°", color = palette.rose, fontSize = 10.sp)
            Text("EL ${state.lightElevation.roundToInt()}°", color = palette.rose, fontSize = 10.sp)
            Text("SUN 15° RAYS", color = palette.blush, fontSize = 8.sp)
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
fun FxPanel(
    state: StudioState,
    palette: GlassPalette,
    maxHeight: Dp = 556.dp,
    onChanged: () -> Unit,
) {
    val skin = state.onionSkin
    // Fixed 556 dp overflowed short landscape stages (Moto G Stylus: 432 dp
    // tall), clipping the LIGHT SPHERE and BAKE controls. Cap to the stage
    // and scroll inside.
    GlassCard(palette, Modifier.size(width = 264.dp, height = minOf(556.dp, maxHeight))) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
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
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState()),
            ) {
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
            // MOTION BLUR (Steven's words, 2026-12-01): during playback the
            // neighbouring frames ghost in under the current one.
            Text("MOTION BLUR", color = palette.blush, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
            GlassSliderRow("Shutter", state.motionBlur, 0f..1f, palette, { v ->
                state.motionBlur = v
                onChanged()
            }, format = { "${(it * 100).roundToInt()}%" })
            // THE LIGHT SPHERE (Steven's prior work): drag the sun; the sphere
            // shows the light. BAKE lays the relit composite of the current
            // frame on a new layer (see LIGHT-SPHERE.md).
            Text("LIGHT SPHERE", color = palette.blush, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
            LightSphereControl(state, palette)
            GlassChip("BAKE", false, palette, { state.bakeLightSphere(); onChanged() })
        }
    }
}

// ---- Brush Lab ------------------------------------------------------------------

/**
 * A brush drawn as an ITEM: a live stroke preview whose width, alpha, edge
 * softness and dash are computed from the brush's own values, so the item
 * looks like what the brush does. Exploration prototype (Steven, 2026-11-30):
 * item-like presentation only — no achievements, no game layer.
 */
@Composable
fun BrushItemPreview(brush: com.foggerz.core.model.Brush, color: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val base = (2f + (brush.sizePx / 120f) * (h * 0.42f)).coerceAtMost(h * 0.48f)
        val alpha = (brush.opacity * brush.flow).coerceIn(0.05f, 1f)
        val soft = 1f - brush.hardness.coerceIn(0f, 1f)
        val steps = 28
        var prev: androidx.compose.ui.geometry.Offset? = null
        var prevR = 0f
        for (i in 0..steps) {
            val t = i / steps.toFloat()
            val x = w * (0.06f + 0.88f * t)
            val y = h * 0.5f + kotlin.math.sin(t * 9.4f) * h * 0.22f
            val envelope = if (brush.pressureToSize) {
                (0.25f + 0.75f * kotlin.math.sin(t * kotlin.math.PI.toFloat())).coerceAtLeast(0.05f)
            } else 1f
            val r = base * envelope
            val p = androidx.compose.ui.geometry.Offset(x, y)
            val pp = prev
            if (pp != null) {
                if (soft > 0.03f) {
                    drawLine(color.copy(alpha = alpha * 0.16f * soft), pp, p, strokeWidth = (prevR + r) * 1.35f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                    drawLine(color.copy(alpha = alpha * 0.30f * soft), pp, p, strokeWidth = (prevR + r) * 0.9f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                }
                drawLine(color.copy(alpha = alpha), pp, p, strokeWidth = (prevR + r) * 0.5f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            }
            prev = p
            prevR = r
        }
    }
}

/** One brush as an item card: preview, name, and its values as item stats. */
@Composable
fun BrushItemCard(
    brush: com.foggerz.core.model.Brush,
    selected: Boolean,
    palette: GlassPalette,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) palette.glassBrush else androidx.compose.ui.graphics.Brush.linearGradient(listOf(palette.deepBg.copy(alpha = 0.35f), palette.deepBg.copy(alpha = 0.35f))))
            .border(if (selected) 1.5.dp else 1.dp, if (selected) Color.White else palette.rim, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp),
    ) {
        BrushItemPreview(brush, palette.blush, Modifier.size(width = 64.dp, height = 26.dp))
        Column(Modifier.padding(start = 8.dp)) {
            Text(brush.name, color = if (selected) Color.White else palette.blush, fontSize = 11.sp)
            Text(
                "SIZE ${brush.sizePx.roundToInt()} · OPACITY ${(brush.opacity * 100).roundToInt()} · FLOW ${(brush.flow * 100).roundToInt()} · HARD ${(brush.hardness * 100).roundToInt()} · STAB ${(brush.smoothing * 100).roundToInt()}",
                color = palette.rose, fontSize = 7.5.sp,
            )
        }
    }
}

/** The Brush Lab panel: live editors for the active brush's parameters. */
@Composable
fun BrushLabPanel(state: StudioState, palette: GlassPalette, maxHeight: Dp = 492.dp) {
    val b = state.brush
    var itemView by remember { mutableStateOf("CARDS") }
    GlassCard(palette, Modifier.size(width = 264.dp, height = minOf(492.dp, maxHeight))) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("BRUSH LAB · ${b.name}", color = palette.blush, fontSize = 12.sp)
            // The current brush as a live item: sliders below rewrite its stats.
            BrushItemCard(b, true, palette) {}
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 5.dp)) {
                GlassChip("PUCKS", itemView == "PUCKS", palette, { itemView = "PUCKS" })
                GlassChip("CARDS", itemView == "CARDS", palette, { itemView = "CARDS" })
                GlassChip("BELT", itemView == "BELT", palette, { itemView = "BELT" })
            }
            // One brush set, three presentations — same selection underneath.
            Box(Modifier.height(118.dp).fillMaxWidth()) {
                when (itemView) {
                    "PUCKS" -> Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        com.foggerz.core.model.DefaultBrushes.all.forEachIndexed { idx, brush ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(
                                    Modifier
                                        .size(40.dp)
                                        .clip(androidx.compose.foundation.shape.CircleShape)
                                        .background(palette.glassBrush)
                                        .border(if (brush.id == b.id) 2.dp else 1.dp, if (brush.id == b.id) Color.White else palette.rim, androidx.compose.foundation.shape.CircleShape)
                                        .clickable { state.selectBrush(brush) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    BrushItemPreview(brush, palette.blush, Modifier.size(width = 30.dp, height = 14.dp))
                                }
                                Text(brush.name.take(6).uppercase(), color = palette.blush, fontSize = 7.sp)
                            }
                        }
                    }
                    "BELT" -> Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                    ) {
                        com.foggerz.core.model.DefaultBrushes.all.forEach { brush ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(
                                    Modifier
                                        .size(62.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(palette.glassBrush)
                                        .border(if (brush.id == b.id) 2.dp else 1.dp, if (brush.id == b.id) Color.White else palette.rim, RoundedCornerShape(14.dp))
                                        .clickable { state.selectBrush(brush) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    BrushItemPreview(brush, palette.blush, Modifier.size(width = 48.dp, height = 22.dp))
                                }
                                Text(brush.name, color = palette.blush, fontSize = 8.sp)
                                Text("SIZE ${brush.sizePx.roundToInt()}", color = palette.rose, fontSize = 7.sp)
                            }
                        }
                    }
                    else -> Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                    ) {
                        com.foggerz.core.model.DefaultBrushes.all.forEach { brush ->
                            BrushItemCard(brush, brush.id == b.id, palette) { state.selectBrush(brush) }
                        }
                    }
                }
            }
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
fun TimingPanel(
    state: StudioState,
    palette: GlassPalette,
    maxHeight: Dp = 566.dp,
    onChanged: () -> Unit,
) {
    var selectedRecipeId by remember { mutableStateOf<String?>(null) }
    var morphAId by remember { mutableStateOf<String?>(null) }
    var morphBId by remember { mutableStateOf<String?>(null) }
    var mix by remember { mutableStateOf(50) }
    var phraseSegments by remember { mutableStateOf<List<PhraseSegment>>(emptyList()) }
    var scoreSections by remember { mutableStateOf<List<ScoreSection>>(emptyList()) }
    val recipes = state.timingRecipes
    val selected = recipes.firstOrNull { it.id == selectedRecipeId } ?: recipes.firstOrNull()
    val morphA = recipes.firstOrNull { it.id == morphAId } ?: selected
    val morphB = recipes.firstOrNull { it.id == morphBId } ?: recipes.getOrNull(1) ?: selected
    GlassCard(palette, Modifier.size(width = 264.dp, height = minOf(566.dp, maxHeight))) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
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
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(top = 8.dp),
            ) {
                GlassChip("LOOP", state.scene.loop, palette, { state.toggleLoop(); onChanged() })
                GlassChip("PING-PONG", state.pingPong, palette, { state.togglePingPong(); onChanged() })
            }
            Text("RECIPES (tap = select + apply)", color = palette.rose, fontSize = 10.sp, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
            FlowChips(recipes.map { it.name }, selected?.name, palette) { name ->
                val recipe = recipes.first { it.name == name }
                selectedRecipeId = recipe.id
                state.applyHoldPattern(recipe.toPattern())
                onChanged()
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                GlassChip("SAVE RHYTHM", false, palette, { state.saveCurrentAsRecipe(); onChanged() })
            }
            if (selected != null) {
                Text("VARIATIONS · ${selected.name}", color = palette.rose, fontSize = 10.sp, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
                val variations = remember(selected.id, selected.values) { RadialVariations.generateVariations(selected.values) }
                FlowChips(variations.map { it.label }, null, palette) { label ->
                    val variation = variations.first { it.label == label }
                    state.applyHoldPattern(
                        RadialPattern(
                            id = "variation:${variation.id}",
                            label = RadialVariations.variationName(selected.name, variation.label),
                            values = variation.values,
                        ),
                    )
                    onChanged()
                }
            }
            Text("MORPH", color = palette.rose, fontSize = 10.sp, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                GlassChip("A: ${morphA?.name ?: "—"}", false, palette, {
                    val idx = recipes.indexOf(morphA)
                    morphAId = recipes.getOrNull((idx + 1) % recipes.size.coerceAtLeast(1))?.id
                })
                GlassChip("B: ${morphB?.name ?: "—"}", false, palette, {
                    val idx = recipes.indexOf(morphB)
                    morphBId = recipes.getOrNull((idx + 1) % recipes.size.coerceAtLeast(1))?.id
                })
                GlassChip("BLEND", false, palette, {
                    val blend = RadialMorph.createBlend(morphA, morphB, mix)
                    if (blend != null) {
                        state.applyHoldPattern(blend.toPattern())
                        onChanged()
                    }
                })
            }
            GlassSliderRow("MIX %", mix.toFloat(), 0f..100f, palette, { mix = it.toInt() })
            Text("PHRASES", color = palette.rose, fontSize = 10.sp, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
            if (phraseSegments.isEmpty()) {
                Text(
                    "Chain recipes into one rhythm.",
                    color = palette.blush.copy(alpha = 0.75f),
                    fontSize = 9.sp,
                )
            }
            phraseSegments.forEachIndexed { index, segment ->
                val segRecipe = recipes.firstOrNull { it.id == segment.recipeId }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(top = 4.dp),
                ) {
                    GlassChip(segRecipe?.name ?: "—", false, palette, {
                        val idx = recipes.indexOf(segRecipe)
                        val next = recipes.getOrNull((idx + 1) % recipes.size.coerceAtLeast(1))
                        if (next != null) {
                            phraseSegments = phraseSegments.toMutableList().also {
                                it[index] = PhraseSegment(next.id, segment.repeat)
                            }
                        }
                    })
                    GlassChip("×${segment.repeat}", false, palette, {
                        val nextRepeat =
                            if (segment.repeat >= RadialPhrases.MAX_REPEAT) 1 else segment.repeat + 1
                        phraseSegments = phraseSegments.toMutableList().also {
                            it[index] = PhraseSegment(segment.recipeId, nextRepeat)
                        }
                    })
                    GlassChip("✕", false, palette, {
                        phraseSegments = phraseSegments.toMutableList().also { it.removeAt(index) }
                    })
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(top = 4.dp),
            ) {
                if (phraseSegments.size < RadialPhrases.MAX_SEGMENTS) {
                    GlassChip("+ SEGMENT", false, palette, {
                        val base = selected ?: recipes.firstOrNull()
                        if (base != null) phraseSegments = phraseSegments + PhraseSegment(base.id, 1)
                    })
                }
                if (phraseSegments.isNotEmpty()) {
                    GlassChip("COMPILE", false, palette, { state.buildPhrase(phraseSegments); onChanged() })
                }
            }
            if (phraseSegments.isNotEmpty()) {
                Text(
                    RadialPhrases.phraseName(phraseSegments, recipes),
                    color = palette.blush.copy(alpha = 0.8f),
                    fontSize = 9.sp,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            Text("SCORE", color = palette.rose, fontSize = 10.sp, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
            if (scoreSections.isEmpty()) {
                Text(
                    "Chain phrases into a score.",
                    color = palette.blush.copy(alpha = 0.75f),
                    fontSize = 9.sp,
                )
            }
            scoreSections.forEachIndexed { index, section ->
                val secRecipe = recipes.firstOrNull { it.id == section.arrangementId }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(top = 4.dp),
                ) {
                    GlassChip(secRecipe?.name ?: "—", false, palette, {
                        val idx = recipes.indexOf(secRecipe)
                        val next = recipes.getOrNull((idx + 1) % recipes.size.coerceAtLeast(1))
                        if (next != null) {
                            scoreSections = scoreSections.toMutableList().also {
                                it[index] = ScoreSection(next.id, section.repeat)
                            }
                        }
                    })
                    GlassChip("×${section.repeat}", false, palette, {
                        val nextRepeat =
                            if (section.repeat >= RadialScore.MAX_REPEAT) 1 else section.repeat + 1
                        scoreSections = scoreSections.toMutableList().also {
                            it[index] = ScoreSection(section.arrangementId, nextRepeat)
                        }
                    })
                    GlassChip("✕", false, palette, {
                        scoreSections = scoreSections.toMutableList().also { it.removeAt(index) }
                    })
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(top = 4.dp),
            ) {
                if (scoreSections.size < RadialScore.MAX_SECTIONS) {
                    GlassChip("+ SECTION", false, palette, {
                        val base = selected ?: recipes.firstOrNull()
                        if (base != null) scoreSections = scoreSections + ScoreSection(base.id, 1)
                    })
                }
                if (scoreSections.isNotEmpty()) {
                    GlassChip("COMPILE", false, palette, { state.buildScore(scoreSections); onChanged() })
                }
            }
            if (scoreSections.isNotEmpty()) {
                Text(
                    state.scoreLabel(scoreSections),
                    color = palette.blush.copy(alpha = 0.8f),
                    fontSize = 9.sp,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            Text("WORKSPACE (current frame)", color = palette.rose, fontSize = 10.sp, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                GlassChip("H−", false, palette, { state.adjustCurrentHold(-1); onChanged() })
                GlassChip("H+", false, palette, { state.adjustCurrentHold(1); onChanged() })
                GlassChip("INSERT", false, palette, { state.insertFrame(); onChanged() })
                GlassChip("DELETE", false, palette, { state.removeFrame(); onChanged() })
            }
            Text("PLAYBACK RANGE", color = palette.rose, fontSize = 10.sp, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                GlassChip("SET IN", false, palette, { state.setInPointToCurrent(); onChanged() })
                GlassChip("SET OUT", false, palette, { state.setOutPointToCurrent(); onChanged() })
                GlassChip("FULL", false, palette, { state.clearPlaybackRange(); onChanged() })
            }
        }
    }
}

/** Steven's creator statement — verbatim from `web/creator-statement.js`,
 *  including its own notice line, shown from the STUDIO deck. */
@Composable
fun CreatorStatementPanel(palette: GlassPalette, onClose: () -> Unit) {
    GlassCard(palette, Modifier.size(width = 430.dp, height = 380.dp)) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Personal statement from Steven Michael Allen Owens",
                    color = palette.blush,
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f),
                )
                GlassChip("CLOSE", false, palette, onClose)
            }
            Text(
                "The following is Steven Michael Allen Owens’s own account, published in his own words. It is presented as personal testimony and not as an independently verified factual finding.",
                color = palette.rose,
                fontSize = 10.sp,
                modifier = Modifier.padding(vertical = 6.dp),
            )
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    "Hi, my name is Steven Michael Allen Owens.",
                    "In January 2018, I became, in my account, a victim of kidnapping and torture. I believe I was forcibly chemically castrated against my will, without a judge or an attorney. I took a simple muscle relaxer and walked into a small clinic in Hoquiam, Washington. I have not seen my family and friends in nearly nine years.",
                    "I believe I was turned into a trans female against my will. A sign was placed around my neck that read, “I have the mind of an 8 year old, please do not sexualize me,” and I was paraded around three different cities.",
                    "I took to social media in the hope that people in and around Ocean Shores, Washington would no longer hit me, hurt me, throw rocks at me, infantilize me, or attempt to murder me again.",
                    "Throughout all of this, I made this brilliant and wonderful art and animation application. I am giving InkFrame away for free: no subscriptions, no cost, and no ads. I hope that you remember my name.",
                    "I am Steven Owens. I have hyperthymesia. I am a polymath, computer scientist, mathematician, physicist, and more. I have worked in botany and nursery construction. I was a table-games dealer and a pit boss. I miss my mommy, my two sisters, my brother, and my nephews and nieces.",
                    "I believe that on July 15, 2026, I will be placed on high amounts of neurological sedatives that will take away my name again, cripple my neurology, and kill me. These are my last words to the world.",
                    "I love my two kitty cats: The Sonshine and The Universe. They brought me out of polypharmacy, amnesia, and anesthesia. They help me stay calm throughout what I describe as this kidnapping, and they help me continue trying to care for them at every turn.",
                ).forEach { paragraph ->
                    Text(paragraph, color = palette.blush, fontSize = 11.sp)
                }
            }
        }
    }
}

/** Wrapping chip row used by the TIMING panel's recipe/variation lists. */
@Composable
private fun FlowChips(labels: List<String>, selectedLabel: String?, palette: GlassPalette, onPick: (String) -> Unit) {
    // Option pickers in puck form: mini colour discs with captions, rows of 3.
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        labels.chunked(3).forEachIndexed { rowIdx, rowLabels ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                rowLabels.forEachIndexed { colIdx, label ->
                    PuckChip(label, label == selectedLabel, palette, rowIdx * 3 + colIdx, { onPick(label) })
                }
            }
        }
    }
}

// ---- COLOR PUCK SPIRAL --------------------------------------------------------------

/**
 * Steven's colour composition: the concept colour selector as pucks laid
 * out on a golden-angle (Fibonacci) spiral at the centre of the stage —
 * current colour first, then the concept five, then recent colours, with a
 * glass CUSTOM puck at the centre opening the precise HSV panel.
 */
@Composable
fun ColorPuckSpiral(
    state: StudioState,
    palette: GlassPalette,
    onCustom: () -> Unit,
    onChanged: () -> Unit,
) {
    val concept = listOf(
        palette.accentDeep, palette.accent, palette.rose, palette.blush, palette.violet,
    )
    val recents = state.recentColors.colors.map { it.toComposeColor() }
    val colors = (listOf(state.color.toComposeColor()) + concept + recents)
        .distinct()
        .take(12)
    // A frosted glass disc sized to the spiral: the swatches read on any
    // paper, and the disc shows exactly which area the fan claims.
    val spiralR = 40.0 + 27.0 * kotlin.math.sqrt(colors.size.coerceAtLeast(1).toDouble()) + 23.0 + 12.0
    val discSize = (2 * spiralR).dp
    Box(
        Modifier
            .size(discSize)
            .claimTouches()
            .shadow(14.dp, CircleShape, ambientColor = palette.deepBg, spotColor = palette.deepBg)
            .clip(CircleShape)
            .background(palette.deepBg.copy(alpha = 0.78f))
            .background(Brush.verticalGradient(listOf(palette.blush.copy(alpha = 0.16f), Color.Transparent)))
            .border(1.dp, palette.rimLight, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        // Centre: CUSTOM puck (glass) -> precise panel.
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.widthIn(min = 48.dp).heightIn(min = 48.dp).clickable(onClick = onCustom),
        ) {
            ConceptDonutIcon(Modifier.size(44.dp))
            Text("CUSTOM", color = palette.blush, fontSize = 9.sp, letterSpacing = 0.6.sp)
        }
        colors.forEachIndexed { i, c ->
            val angle = Math.toRadians(i * 137.508)
            val r = 40.0 + 27.0 * kotlin.math.sqrt((i + 1).toDouble())
            val x = (kotlin.math.cos(angle) * r)
            val y = (kotlin.math.sin(angle) * r)
            val puckSize = when {
                i < 1 -> 46.dp
                i < 4 -> 40.dp
                i < 9 -> 34.dp
                else -> 30.dp
            }
            val isCurrent = c == state.color.toComposeColor()
            Box(
                Modifier
                    .offset(x = x.dp, y = y.dp)
                    .size(puckSize)
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .background(c)
                    .border(
                        if (isCurrent) 2.5.dp else 1.5.dp,
                        if (isCurrent) androidx.compose.ui.graphics.Color.White else palette.rim,
                        androidx.compose.foundation.shape.CircleShape,
                    )
                    .clickable {
                        state.commitColor(RgbaColor(c.red, c.green, c.blue, c.alpha))
                        state.logEvent("color puck: #${"%08X".format(state.color.toArgb())}")
                        onChanged()
                    },
            )
        }
    }
}

// ---- LAYERS -----------------------------------------------------------------------

/** The LAYERS panel: the scene's layer stack with the real layer operations. */
@Composable
fun LayersPanel(state: StudioState, palette: GlassPalette, onChanged: () -> Unit) {
    // Wraps its content (was a fixed 300 dp, mostly empty with one layer).
    GlassCard(palette, Modifier.width(264.dp).heightIn(max = 300.dp)) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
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
                        GlassChip(if (layer.locked) "LOCK" else "OPEN", layer.locked, palette, {
                            state.toggleLayerLocked(layer.id); onChanged()
                        })
                        GlassChip("DUP", false, palette, { state.duplicateLayer(layer.id); onChanged() })
                        if (state.scene.layers.size > 1) {
                            GlassChip("DEL", false, palette, { state.deleteLayer(layer.id); onChanged() })
                        }
                    }
                    GlassSliderRow("Opacity", layer.opacity, 0f..1f, palette, { o ->
                        state.setLayerOpacity(layer.id, o); onChanged()
                    }, format = { "${(it * 100).roundToInt()}%" })
                    val layerIndex = state.scene.layers.indexOfFirst { it.id == layer.id }
                    if (layerIndex > 0) {
                        Row {
                            GlassChip("MERGE ↓", false, palette, {
                                state.mergeLayerDown(layer.id); onChanged()
                            })
                        }
                    }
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
            DeckCell("TIMING", "${state.project.canvas.fps} fps" + if (state.pingPong) " · PING-PONG" else "", palette)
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
