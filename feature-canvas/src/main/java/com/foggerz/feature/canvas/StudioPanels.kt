package com.foggerz.feature.canvas

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.foggerz.core.model.Brush
import com.foggerz.core.model.BrushAdjustments
import com.foggerz.core.model.Hsv
import com.foggerz.core.model.OnionSkinSettings
import com.foggerz.core.model.RgbaColor
import kotlin.math.roundToInt

fun RgbaColor.toComposeColor(): Color = Color(r, g, b, a)

@Composable
fun LabeledSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(label, style = MaterialTheme.typography.bodySmall)
            Text(valueText, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
        )
    }
}

@Composable
fun ToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
fun BrushSettingsDialog(
    brush: Brush,
    onUpdate: ((Brush) -> Brush) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${brush.name} Settings") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                LabeledSlider(
                    label = "Size",
                    valueText = "${brush.sizePx.roundToInt()} px",
                    value = brush.sizePx,
                    range = BrushAdjustments.SIZE_RANGE,
                    onValueChange = { v -> onUpdate { BrushAdjustments.withSize(it, v) } },
                )
                LabeledSlider(
                    label = "Min Size (Pressure)",
                    valueText = "${brush.minSizePx.roundToInt()} px",
                    value = brush.minSizePx,
                    range = BrushAdjustments.MIN_SIZE_RANGE.start..brush.sizePx.coerceAtLeast(1f),
                    onValueChange = { v -> onUpdate { BrushAdjustments.withMinSize(it, v) } },
                )
                LabeledSlider(
                    label = "Opacity (Stroke)",
                    valueText = "${(brush.opacity * 100).roundToInt()}%",
                    value = brush.opacity,
                    range = BrushAdjustments.OPACITY_RANGE,
                    onValueChange = { v -> onUpdate { BrushAdjustments.withOpacity(it, v) } },
                )
                LabeledSlider(
                    label = "Flow (Per Dab)",
                    valueText = "${(brush.flow * 100).roundToInt()}%",
                    value = brush.flow,
                    range = BrushAdjustments.FLOW_RANGE,
                    onValueChange = { v -> onUpdate { BrushAdjustments.withFlow(it, v) } },
                )
                LabeledSlider(
                    label = "Hardness",
                    valueText = "${(brush.hardness * 100).roundToInt()}%",
                    value = brush.hardness,
                    range = BrushAdjustments.HARDNESS_RANGE,
                    onValueChange = { v -> onUpdate { BrushAdjustments.withHardness(it, v) } },
                )
                LabeledSlider(
                    label = "Spacing",
                    valueText = "${(brush.spacing * 100).roundToInt()}%",
                    value = brush.spacing,
                    range = BrushAdjustments.SPACING_RANGE,
                    onValueChange = { v -> onUpdate { BrushAdjustments.withSpacing(it, v) } },
                )
                LabeledSlider(
                    label = "Smoothing",
                    valueText = "${(brush.smoothing * 100).roundToInt()}%",
                    value = brush.smoothing,
                    range = BrushAdjustments.SMOOTHING_RANGE,
                    onValueChange = { v -> onUpdate { BrushAdjustments.withSmoothing(it, v) } },
                )
                Spacer(Modifier.height(4.dp))
                ToggleRow(
                    label = "Pressure → Size",
                    checked = brush.pressureToSize,
                    onCheckedChange = { v -> onUpdate { BrushAdjustments.withPressureToSize(it, v) } },
                )
                ToggleRow(
                    label = "Pressure → Flow",
                    checked = brush.pressureToOpacity,
                    onCheckedChange = { v -> onUpdate { BrushAdjustments.withPressureToOpacity(it, v) } },
                )
                ToggleRow(
                    label = "Airbrush Build-Up",
                    checked = brush.buildUp,
                    onCheckedChange = { v -> onUpdate { BrushAdjustments.withBuildUp(it, v) } },
                )
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text("Done") }
        },
        dismissButton = {
            OutlinedButton(onClick = onReset) { Text("Reset Default") }
        },
    )
}

@Composable
fun OnionSkinDialog(
    settings: OnionSkinSettings,
    onChange: (OnionSkinSettings) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Onion Skin Settings") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                ToggleRow(
                    label = "Enable Onion Skin",
                    checked = settings.enabled,
                    onCheckedChange = { onChange(settings.copy(enabled = it)) },
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(settings.beforeTint.toComposeColor()),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Past (Before)", style = MaterialTheme.typography.bodySmall)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(settings.afterTint.toComposeColor()),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Future (After)", style = MaterialTheme.typography.bodySmall)
                    }
                }
                LabeledSlider(
                    label = "Frames Before",
                    valueText = "${settings.framesBefore}",
                    value = settings.framesBefore.toFloat(),
                    range = 0f..OnionSkinSettings.MAX_RANGE.toFloat(),
                    onValueChange = {
                        onChange(settings.copy(framesBefore = it.roundToInt().coerceIn(0, OnionSkinSettings.MAX_RANGE)))
                    },
                )
                LabeledSlider(
                    label = "Frames After",
                    valueText = "${settings.framesAfter}",
                    value = settings.framesAfter.toFloat(),
                    range = 0f..OnionSkinSettings.MAX_RANGE.toFloat(),
                    onValueChange = {
                        onChange(settings.copy(framesAfter = it.roundToInt().coerceIn(0, OnionSkinSettings.MAX_RANGE)))
                    },
                )
                LabeledSlider(
                    label = "Near Opacity",
                    valueText = "${(settings.nearOpacity * 100).roundToInt()}%",
                    value = settings.nearOpacity,
                    range = 0.05f..1f,
                    onValueChange = { onChange(settings.copy(nearOpacity = it.coerceIn(0.05f, 1f))) },
                )
                LabeledSlider(
                    label = "Far Opacity",
                    valueText = "${(settings.farOpacity * 100).roundToInt()}%",
                    value = settings.farOpacity,
                    range = 0.02f..1f,
                    onValueChange = { onChange(settings.copy(farOpacity = it.coerceIn(0.02f, 1f))) },
                )
                LabeledSlider(
                    label = "Tint Strength",
                    valueText = "${(settings.tintStrength * 100).roundToInt()}%",
                    value = settings.tintStrength,
                    range = 0f..1f,
                    onValueChange = { onChange(settings.copy(tintStrength = it.coerceIn(0f, 1f))) },
                )
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text("Done") }
        },
    )
}

@Composable
fun ColorPickerDialog(
    initialColor: RgbaColor,
    recentColors: List<RgbaColor>,
    onConfirm: (RgbaColor) -> Unit,
    onDismiss: () -> Unit,
) {
    var hsv by remember(initialColor) { mutableStateOf(Hsv.fromRgba(initialColor)) }
    val currentRgba = hsv.toRgba()
    val hexString = remember(currentRgba) {
        "#%08X".format(currentRgba.toArgb())
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("HSV Colour Picker") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp, 36.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(currentRgba.toComposeColor())
                            .border(1.dp, Color.White.copy(alpha = 0.4f), RoundedCornerShape(8.dp)),
                    )
                    Text(
                        text = hexString,
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = FontFamily.Monospace,
                    )
                }

                LabeledSlider(
                    label = "Hue",
                    valueText = "${hsv.h.roundToInt()}°",
                    value = hsv.h,
                    range = 0f..360f,
                    onValueChange = { hsv = hsv.withHue(it) },
                )
                LabeledSlider(
                    label = "Saturation",
                    valueText = "${(hsv.s * 100).roundToInt()}%",
                    value = hsv.s,
                    range = 0f..1f,
                    onValueChange = { hsv = hsv.withSaturation(it) },
                )
                LabeledSlider(
                    label = "Brightness (Value)",
                    valueText = "${(hsv.v * 100).roundToInt()}%",
                    value = hsv.v,
                    range = 0f..1f,
                    onValueChange = { hsv = hsv.withValue(it) },
                )
                LabeledSlider(
                    label = "Alpha",
                    valueText = "${(hsv.a * 100).roundToInt()}%",
                    value = hsv.a,
                    range = 0f..1f,
                    onValueChange = { hsv = hsv.withAlpha(it) },
                )

                if (recentColors.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text("Recent Colours", style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.height(4.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        for (rc in recentColors.take(8)) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(rc.toComposeColor())
                                    .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                                    .clickable { hsv = Hsv.fromRgba(rc) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                onConfirm(currentRgba)
                onDismiss()
            }) {
                Text("Select")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
fun RenameLayerDialog(
    currentName: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember(currentName) { mutableStateOf(currentName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename Layer") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                label = { Text("Layer Name") },
            )
        },
        confirmButton = {
            Button(onClick = {
                onConfirm(text)
                onDismiss()
            }) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
