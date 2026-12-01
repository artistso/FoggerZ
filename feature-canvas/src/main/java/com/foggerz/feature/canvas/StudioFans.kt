package com.foggerz.feature.canvas

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foggerz.core.model.OnionSkinStudio
import com.foggerz.core.model.RadialMorph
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
    var selectedRecipeId by remember { mutableStateOf<String?>(null) }
    var morphAId by remember { mutableStateOf<String?>(null) }
    var morphBId by remember { mutableStateOf<String?>(null) }
    var mix by remember { mutableStateOf(50) }
    val recipes = state.timingRecipes
    val selected = recipes.firstOrNull { it.id == selectedRecipeId } ?: recipes.firstOrNull()
    val morphA = recipes.firstOrNull { it.id == morphAId } ?: selected
    val morphB = recipes.firstOrNull { it.id == morphBId } ?: recipes.getOrNull(1) ?: selected
    GlassCard(palette, Modifier.size(width = 264.dp, height = 530.dp)) {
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
                GlassChip("LOOP", state.scene.loop, palette, { state.toggleLoop(); onChanged() })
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
    Box(Modifier.size(320.dp), contentAlignment = Alignment.Center) {
        // Centre: CUSTOM puck (glass) -> precise panel.
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.clickable(onClick = onCustom),
        ) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .background(palette.glassBrush)
                    .border(1.5.dp, palette.rim, androidx.compose.foundation.shape.CircleShape),
            )
            Text("CUSTOM", color = palette.blush, fontSize = 8.sp)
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
