package com.foggerz.feature.timeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RadialTimingStateTest {

    @Test
    fun applyPattern_allFrames_cyclesPatternValues() {
        val state = RadialTimingState(frameCount = 4)
        assertTrue(state.applyPattern("snap")) // [1,1,2,1]
        assertEquals(listOf(1, 1, 2, 1), state.holds)
    }

    @Test
    fun applyPattern_selectionOnly_changesSelectedFrames() {
        val state = RadialTimingState(frameCount = 6)
        assertTrue(state.applyPattern("twos", selectedFrames = setOf(1, 3)))
        assertEquals(listOf(1, 2, 1, 2, 1, 1), state.holds)
    }

    @Test
    fun applyPattern_loopScope_beatsAllFrames() {
        val state = RadialTimingState(frameCount = 6)
        assertTrue(state.applyPattern("threes", loopOn = true, loopIn = 2, loopOut = 4))
        assertEquals(listOf(1, 1, 3, 3, 3, 1), state.holds)
    }

    @Test
    fun applyPattern_unknownId_returnsFalse() {
        val state = RadialTimingState(frameCount = 3)
        assertFalse(state.applyPattern("nope"))
        assertEquals(listOf(1, 1, 1), state.holds)
    }

    @Test
    fun applyPattern_noChange_returnsFalseAndRecordsNothing() {
        val state = RadialTimingState(frameCount = 3)
        assertFalse(state.applyPattern("ones")) // already all ones
        assertEquals(0, state.historyTimeline().total)
    }

    @Test
    fun undoRedo_roundTripsHolds() {
        val state = RadialTimingState(frameCount = 4)
        assertTrue(state.applyPattern("ease-in")) // [3,3,2,2] then cycles: frames 0..3 -> 3,3,2,2
        assertEquals(listOf(3, 3, 2, 2), state.holds)
        assertTrue(state.undo())
        assertEquals(listOf(1, 1, 1, 1), state.holds)
        assertTrue(state.redo())
        assertEquals(listOf(3, 3, 2, 2), state.holds)
    }

    @Test
    fun jumpToHistoryPosition_goesBackToStart() {
        val state = RadialTimingState(frameCount = 2)
        assertTrue(state.applyPattern("twos"))
        assertTrue(state.applyPattern("threes"))
        assertEquals(listOf(3, 3), state.holds)
        assertTrue(state.jumpToHistoryPosition(0))
        assertEquals(listOf(1, 1), state.holds)
        assertTrue(state.jumpToHistoryPosition(2))
        assertEquals(listOf(3, 3), state.holds)
    }

    @Test
    fun initialHolds_areClampedToOneThroughEight() {
        val state = RadialTimingState(frameCount = 3, initialHolds = listOf(0, 99, 4))
        assertEquals(listOf(1, 8, 4), state.holds)
    }
}
