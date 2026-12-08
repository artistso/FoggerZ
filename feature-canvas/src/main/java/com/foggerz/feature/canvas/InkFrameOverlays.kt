package com.foggerz.feature.canvas

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foggerz.core.model.ProjectTemplate
import com.foggerz.core.model.ProjectTemplates

/**
 * InkFrame overlays in the Glass Horizon language: Start (templates),
 * Studio (about / deck / report), Help, Gallery (up to 4 canvases) and
 * the stylus diagnostics card. Each is a dimmed scrim with one frosted
 * glass card; tapping the scrim closes it.
 */

/** Scrim + frosted card shell shared by every overlay. */
@Composable
fun InkOverlay(
    palette: GlassPalette,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    maxWidth: Dp = 760.dp,
    content: @Composable () -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .claimTouches()
            .background(palette.deepShadow.copy(alpha = 0.62f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier
                .padding(16.dp)
                .widthIn(max = maxWidth)
                .claimTouches()
                .shadow(28.dp, RoundedCornerShape(24.dp), ambientColor = Color(0xFF14000E), spotColor = Color(0xFF14000E))
                .clip(RoundedCornerShape(24.dp))
                .background(palette.deepBg.copy(alpha = 0.92f))
                .background(Brush.linearGradient(listOf(palette.rose.copy(alpha = 0.22f), palette.rose.copy(alpha = 0.08f))))
                .border(1.dp, palette.rose.copy(alpha = 0.40f), RoundedCornerShape(24.dp))
                .clickable(enabled = false) {}
                .verticalScroll(rememberScrollState())
                .padding(22.dp),
        ) { content() }
    }
}

@Composable
fun InkOverlayTitle(title: String, subtitle: String, palette: GlassPalette) {
    Text(title, color = palette.highlight, fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
    Text(subtitle.uppercase(), color = palette.dim, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.4.sp,
        modifier = Modifier.padding(top = 2.dp, bottom = 12.dp))
}

@Composable
fun InkBody(text: String, palette: GlassPalette, modifier: Modifier = Modifier) {
    Text(text, color = palette.highlight.copy(alpha = 0.9f), fontSize = 13.sp, lineHeight = 19.sp, modifier = modifier.padding(bottom = 8.dp))
}

/** Wide glass button used inside overlays (web `#studio .actions button`). */
@Composable
fun InkButton(label: String, palette: GlassPalette, onClick: () -> Unit, modifier: Modifier = Modifier, accent: Boolean = false) {
    Box(
        modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .inkGlass(palette, RoundedCornerShape(14.dp), on = accent, lens = false, elevation = 4.dp)
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Text(label, color = palette.highlight, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
        }
    }
}

/** Start overlay: six templates + Blank / Open / Gallery / Skip / Don't show again. */
@Composable
fun StartOverlay(
    palette: GlassPalette,
    onTemplate: (ProjectTemplate) -> Unit,
    onBlank: () -> Unit,
    onOpen: () -> Unit,
    onGallery: () -> Unit,
    onSkip: () -> Unit,
    onNeverShow: () -> Unit,
) {
    InkOverlay(palette, onSkip) {
        InkOverlayTitle("Start", "Choose a canvas · restore work · begin drawing", palette)
        InkBody("Pick a starter, open a saved project, or open the gallery for your other canvases.", palette)
        val rows = ProjectTemplates.all.chunked(3)
        for (row in rows) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                for (t in row) TemplateCard(t, palette, Modifier.weight(1f)) { onTemplate(t) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
            InkButton("Blank canvas", palette, onBlank, accent = true)
            InkButton("Open project", palette, onOpen)
            InkButton("Gallery", palette, onGallery)
            Spacer(Modifier.weight(1f))
            InkButton("Skip", palette, onSkip)
            InkButton("Don't show again", palette, onNeverShow)
        }
    }
}

@Composable
private fun TemplateCard(t: ProjectTemplate, palette: GlassPalette, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .inkGlass(palette, RoundedCornerShape(16.dp), lens = false, elevation = 4.dp)
            .clickable(onClick = onClick)
            .padding(12.dp),
    ) {
        // Paper preview at the template's aspect.
        Box(Modifier.fillMaxWidth().height(64.dp), contentAlignment = Alignment.Center) {
            val ar = t.widthPx.toFloat() / t.heightPx
            Box(
                Modifier
                    .fillMaxHeight(0.92f)
                    .aspectRatio(ar, matchHeightConstraintsFirst = true)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(t.paper.argb))
                    .border(1.dp, palette.rose.copy(alpha = 0.5f), RoundedCornerShape(6.dp)),
            )
        }
        Text(t.name, color = palette.highlight, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
        Text(t.description, color = palette.dim, fontSize = 11.sp)
        Text("${t.widthPx}×${t.heightPx} · ${t.aspectLabel} · ${t.frameCount}f @ ${t.fps}", color = palette.dim, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Studio overlay (STUDIO · STEVEN orb): about card + deck status + tools. */
@Composable
fun StudioOverlay(
    state: StudioState,
    palette: GlassPalette,
    onDismiss: () -> Unit,
    onStart: () -> Unit,
    onGallery: () -> Unit,
    onStatement: () -> Unit,
    onCopyReport: () -> Unit,
    onSaveReportJson: () -> Unit,
    onSaveReportMd: () -> Unit,
    onToggleChecker: () -> Unit,
) {
    InkOverlay(palette, onDismiss) {
        InkOverlayTitle("FoggerZ", "The Glass Horizon · A Calm Studio", palette)
        InkBody("A drawing & animation studio in InkFrame's Glass Horizon. Free & ad-free. No account. No data collected. No AI in your artwork.", palette)
        val b = BuildInfo.current
        InkBody("Version ${b.versionName} (${b.versionCode}) · ${b.buildType} · ${b.gitSha.take(8)} on ${b.branch}", palette)
        InkBody("Canvas ${state.project.canvas.widthPx}×${state.project.canvas.heightPx} · ${state.scene.frameCount} / ${state.maxFrames} frames · ${state.project.canvas.fps} fps · ${state.scene.layers.size} layer${if (state.scene.layers.size == 1) "" else "s"}", palette)
        DeckStatus(state, palette)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 12.dp)) {
            InkButton("Start screen", palette, onStart)
            InkButton("Gallery", palette, onGallery)
            InkButton("Statement", palette, onStatement)
            InkButton(if (state.showChecker) "Checker on" else "Checker off", palette, onToggleChecker, accent = state.showChecker)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            InkButton("Copy report", palette, onCopyReport)
            InkButton("Report .json", palette, onSaveReportJson)
            InkButton("Report .md", palette, onSaveReportMd)
            Spacer(Modifier.weight(1f))
            InkButton("Close", palette, onDismiss, accent = true)
        }
        Text("Made by Steven Owens", color = palette.dim, fontSize = 11.sp, modifier = Modifier.padding(top = 12.dp))
    }
}

/** Quick Help (Actions ▸ Help). */
@Composable
fun HelpOverlay(palette: GlassPalette, onDismiss: () -> Unit) {
    InkOverlay(palette, onDismiss) {
        InkOverlayTitle("Quick Help", "Gestures · Timeline · Brushes · Stylus", palette)
        val items = listOf(
            "Start" to "Studio ▸ Start screen opens the templates. Gallery keeps up to four canvases; switching saves the one you leave.",
            "Drawing" to "Long-press a brush to open Brush Lab. LINE ▸ QuickShape: hold still at the end of a stroke to snap a line or ellipse. Sym mirrors every dab 2–12 ways.",
            "Stylus" to "Actions ▸ Stylus ▸ Pen shows pressure, tilt, contact size and side-button data. Pick cycles the barrel button: Pick, Erase, Off. Stylus-only stops fingers drawing.",
            "Timeline" to "Frames ▸ List shows thumbnails; long-press to multi-select. H+/H−, Twos, Rev, Ping and Del act on the selection. The ring around the canvas scrubs, drags and stretches cels.",
            "Layers" to "Import lays a reference image on a new layer. Merge commits the active layer down. Flat collapses every layer into one.",
            "Gestures" to "Pinch to zoom and rotate. Two-finger tap = Undo, three-finger tap = Redo. Long-press an orb to pin its fan open.",
        )
        for ((h, t) in items) {
            Text(h.uppercase(), color = palette.highlight, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.4.sp, modifier = Modifier.padding(top = 6.dp))
            InkBody(t, palette)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { InkButton("Close", palette, onDismiss, accent = true) }
    }
}

/** One gallery card's data. */
data class GalleryCard(val id: String, val name: String, val detail: String, val thumb: ImageBitmap?, val current: Boolean)

/** Gallery (GALLERY orb): up to four canvases; tap to switch, New, Manage (delete). */
@Composable
fun GalleryOverlay(
    palette: GlassPalette,
    cards: List<GalleryCard>,
    max: Int,
    manage: Boolean,
    onPick: (String) -> Unit,
    onNew: () -> Unit,
    onToggleManage: () -> Unit,
    onDelete: (String) -> Unit,
    onOpenFile: () -> Unit,
    onDismiss: () -> Unit,
) {
    InkOverlay(palette, onDismiss) {
        InkOverlayTitle("Gallery", "${cards.size} / $max canvases", palette)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            for (c in cards) {
                Column(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .inkGlass(palette, RoundedCornerShape(16.dp), on = c.current, lens = false, elevation = 4.dp)
                        .clickable { if (manage) onDelete(c.id) else onPick(c.id) }
                        .padding(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.fillMaxWidth().height(90.dp).clip(RoundedCornerShape(10.dp)).background(palette.deepShadow.copy(alpha = 0.4f)), contentAlignment = Alignment.Center) {
                        val t = c.thumb
                        if (t != null) Image(t, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                    }
                    Text(c.name, color = palette.highlight, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.padding(top = 6.dp))
                    Text(if (manage && !c.current) "Tap to delete" else c.detail, color = palette.dim, fontSize = 10.sp, maxLines = 1)
                }
            }
            repeat((max - cards.size).coerceAtLeast(0)) {
                Box(
                    Modifier.weight(1f).height(140.dp).clip(RoundedCornerShape(16.dp))
                        .border(1.dp, palette.rose.copy(alpha = 0.3f), RoundedCornerShape(16.dp))
                        .clickable(onClick = onNew),
                    contentAlignment = Alignment.Center,
                ) { Text("+ New", color = palette.dim, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 14.dp)) {
            InkButton("New", palette, onNew, accent = true)
            InkButton(if (manage) "Done" else "Manage", palette, onToggleManage)
            InkButton("Open file…", palette, onOpenFile)
            Spacer(Modifier.weight(1f))
            InkButton("Close", palette, onDismiss)
        }
    }
}

/** Stylus diagnostics (Actions ▸ Stylus ▸ Pen). */
@Composable
fun StylusDiagOverlay(palette: GlassPalette, reading: CanvasView.StylusReading?, samples: Int, state: StudioState, onDismiss: () -> Unit) {
    InkOverlay(palette, onDismiss, maxWidth = 520.dp) {
        InkOverlayTitle("Stylus", "Pressure · tilt · contact · buttons", palette)
        if (reading == null) {
            InkBody("Touch or hover the pen over the canvas behind this card to read it.", palette)
        } else {
            val rows = listOf(
                "Tool" to reading.tool + if (reading.hovering) " (hover)" else "",
                "Pressure" to "%.3f".format(reading.pressure) + if (reading.livePressure) " · live" else " · synthesised",
                "Tilt" to "%.0f°".format(reading.tiltDeg),
                "Orientation" to "%.0f°".format(reading.orientationDeg),
                "Contact" to "%.1f px".format(reading.touchMajorPx),
                "Buttons" to if (reading.buttons == 0) "none" else "0x%X".format(reading.buttons),
                "Samples" to samples.toString(),
            )
            for ((k, v) in rows) Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                Text(k.uppercase(), color = palette.dim, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp, modifier = Modifier.width(120.dp))
                Text(v, color = palette.highlight, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
            // Pressure bar.
            Box(Modifier.fillMaxWidth().padding(top = 8.dp).height(8.dp).clip(RoundedCornerShape(4.dp)).background(palette.rose.copy(alpha = 0.18f))) {
                Box(Modifier.fillMaxWidth(reading.pressure.coerceIn(0f, 1f)).height(8.dp).background(Brush.horizontalGradient(listOf(palette.blush, palette.accent))))
            }
        }
        InkBody("Barrel: ${state.barrelMode.title} · Stylus-only: ${if (state.stylusOnly) "on" else "off"} · Palm: ${if (state.palmReject) "on" else "off"}", palette, Modifier.padding(top = 10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { InkButton("Close", palette, onDismiss, accent = true) }
    }
}

/** The web `flash()` toast: a centred label capsule above the bottom bar. */
@Composable
fun InkFlash(text: String, palette: GlassPalette, modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(RoundedCornerShape(999.dp))
            .background(Color(0xB00A000A))
            .border(1.dp, palette.highlight.copy(alpha = 0.22f), RoundedCornerShape(999.dp))
            .padding(horizontal = 14.dp, vertical = 6.dp),
    ) { Text(text, color = palette.highlight, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
}

/** Small icon-size helper for previews. */
val InkOrbSize: Dp = 58.dp
