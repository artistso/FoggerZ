package com.foggerz.feature.canvas

import com.foggerz.core.model.DefaultBrushes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Brush-pick fix: picking a brush means "draw with it" — it disarms FILL / PICK. */
class BrushPickTest {

    @Test
    fun picking_a_brush_disarms_fill_and_eyedropper() {
        val state = StudioState()
        state.fillActive = true
        state.selectBrush(DefaultBrushes.pencil)
        assertEquals("pencil", state.brush.id)
        assertFalse(state.fillActive)
        assertFalse(state.eyedropperActive)

        state.eyedropperActive = true
        state.selectBrush(DefaultBrushes.marker)
        assertEquals("marker", state.brush.id)
        assertFalse(state.eyedropperActive)
    }

    @Test
    fun brush_pick_is_logged_for_the_session_report() {
        val state = StudioState()
        state.selectBrush(DefaultBrushes.airbrush)
        assertTrue(state.sessionLog.any { it == "brush: Airbrush" })
    }

    @Test
    fun sheet_shrink_that_would_delete_another_layers_cels_is_refused() {
        val state = StudioState()
        val base = state.activeLayerId
        // Base layer: cel at 0 holding through frame 5 (next cel at 6).
        state.updateLayer(base) { it.copy(cels = mapOf(0 to com.foggerz.core.model.Cel(surfaceId = 1L), 6 to com.foggerz.core.model.Cel(surfaceId = 2L))) }
        state.addLayer()
        val other = state.activeLayerId
        state.updateLayer(other) { it.copy(cels = mapOf(4 to com.foggerz.core.model.Cel(surfaceId = 3L))) }
        val before = state.scene.frameCount

        assertFalse(state.setExposureOnLayer(base, 0, 2))
        assertEquals(before, state.scene.frameCount)
        assertTrue(state.scene.layers.first { it.id == other }.cels.containsKey(4))

        assertTrue(state.setExposureOnLayer(base, 0, 5)) // removes only frame 5: allowed
        assertEquals(before - 1, state.scene.frameCount)
    }
}
