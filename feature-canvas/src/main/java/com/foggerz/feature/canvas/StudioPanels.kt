package com.foggerz.feature.canvas

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foggerz.core.model.*
import androidx.compose.ui.graphics.Brush as ComposeBrush

fun foggerzPercent(v: Float): String = "${(v * 100f).toInt()}%"







// ─── VFX HUD ─────────────────────────────────────────────────────────────────

@Composable
fun VfxHud(state: StudioState) {
    Column(
        modifier = Modifier
            .padding(8.dp)
            .background(Color.Black.copy(alpha = 0.65f), MaterialTheme.shapes.small)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        HudLine("Frame", "${state.currentFrame + 1} / ${state.scene.frameCount}")
        HudLine("Zoom", "${state.zoomPercent}%")
        HudLine("Layer", state.activeLayer.name)
        HudLine("Brush", state.brush.name)
        state.statusMessage?.let { HudLine("Status", it, Color(0xFFFFD740)) }
    }
}

@Composable
private fun HudLine(label: String, value: String, valueColor: Color = Color(0xFF00E5FF)) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, color = Color(0xFF666677), fontSize = 10.sp, modifier = Modifier.width(44.dp))
        Text(value, color = valueColor, fontSize = 10.sp)
    }
}
