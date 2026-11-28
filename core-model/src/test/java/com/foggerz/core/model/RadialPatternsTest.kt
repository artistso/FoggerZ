package com.foggerz.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RadialPatternsTest {

    private fun pattern(id: String): RadialPattern = RadialPatterns.patternById(id)!!

    // ---- Presets & clampHold -------------------------------------------------

    @Test
    fun presets_matchFrozenJsValues() {
        assertEquals(
            listOf("ones", "twos", "threes", "snap", "ease-in", "ease-out"),
            RadialPatterns.PATTERNS.map { it.id },
        )
        assertEquals(listOf(1), pattern("ones").values)
        assertEquals(listOf(2), pattern("twos").values)
        assertEquals(listOf(3), pattern("threes").values)
        assertEquals(listOf(1, 1, 2, 1), pattern("snap").values)
        assertEquals(listOf(3, 3, 2, 2, 1, 1), pattern("ease-in").values)
        assertEquals(listOf(1, 1, 2, 2, 3, 3), pattern("ease-out").values)
        assertEquals("Ease In", pattern("ease-in").label)
        assertEquals("Ease Out", pattern("ease-out").label)
    }

    @Test
    fun patternById_unknownOrNullReturnsNull() {
        assertNull(RadialPatterns.patternById("nope"))
        assertNull(RadialPatterns.patternById(null))
        assertNull(RadialPatterns.patternById(""))
    }

    @Test
    fun clampHold_clampsIntoOneToEight() {
        assertEquals(1, RadialPatterns.clampHold(0.0))
        assertEquals(1, RadialPatterns.clampHold(-3.0))
        assertEquals(8, RadialPatterns.clampHold(9.0))
        assertEquals(8, RadialPatterns.clampHold(100.0))
        assertEquals(5, RadialPatterns.clampHold(5.0))
        assertEquals(1, RadialPatterns.clampHold(0))
        assertEquals(8, RadialPatterns.clampHold(99))
    }

    @Test
    fun clampHold_roundsHalfUpLikeMathRound() {
        assertEquals(2, RadialPatterns.clampHold(2.4))
        assertEquals(3, RadialPatterns.clampHold(2.5))
        assertEquals(3, RadialPatterns.clampHold(2.6))
        assertEquals(1, RadialPatterns.clampHold(1.49))
    }

    @Test
    fun clampHold_nonFiniteFallsBackToOne() {
        assertEquals(1, RadialPatterns.clampHold(Double.NaN))
        assertEquals(1, RadialPatterns.clampHold(Double.POSITIVE_INFINITY))
        assertEquals(1, RadialPatterns.clampHold(Double.NEGATIVE_INFINITY))
    }

    // ---- normalizeIndices ----------------------------------------------------

    @Test
    fun normalizeIndices_dedupesSortsAndBounds() {
        assertEquals(
            listOf(1, 2, 3),
            RadialPatterns.normalizeIndices(listOf(3, 1, 3, -1, 7, 2), count = 5),
        )
        assertEquals(listOf(0), RadialPatterns.normalizeIndices(listOf(0, 0, 0), count = 1))
    }

    @Test
    fun normalizeIndices_emptyForZeroCountOrNoInput() {
        assertEquals(emptyList<Int>(), RadialPatterns.normalizeIndices(listOf(0, 1), count = 0))
        assertEquals(emptyList<Int>(), RadialPatterns.normalizeIndices(listOf(0, 1), count = -2))
        assertEquals(emptyList<Int>(), RadialPatterns.normalizeIndices(emptyList(), count = 4))
        assertEquals(emptyList<Int>(), RadialPatterns.normalizeIndices(null, count = 4))
    }

    // ---- resolveTargetIndices --------------------------------------------------

    @Test
    fun resolveTargetIndices_noFrames() {
        val r = RadialPatterns.resolveTargetIndices(framesLength = 0)
        assertEquals(TargetKind.NONE, r.kind)
        assertEquals("No frames", r.label)
        assertEquals(emptyList<Int>(), r.indices)
    }

    @Test
    fun resolveTargetIndices_selectionWinsAndIsNormalised() {
        val r = RadialPatterns.resolveTargetIndices(
            framesLength = 5,
            selectedFrames = setOf(2, 0, 0, 9),
            loopOn = true, loopIn = 1, loopOut = 3,
        )
        assertEquals(TargetKind.SELECTION, r.kind)
        assertEquals("Selection · 2", r.label)
        assertEquals(listOf(0, 2), r.indices)
    }

    @Test
    fun resolveTargetIndices_loopRangeEitherOrder() {
        val r = RadialPatterns.resolveTargetIndices(
            framesLength = 6, selectedFrames = emptySet(),
            loopOn = true, loopIn = 3, loopOut = 1,
        )
        assertEquals(TargetKind.LOOP, r.kind)
        assertEquals("Loop · 3", r.label)
        assertEquals(listOf(1, 2, 3), r.indices)
    }

    @Test
    fun resolveTargetIndices_loopClampedToFrameRange() {
        val r = RadialPatterns.resolveTargetIndices(
            framesLength = 4, loopOn = true, loopIn = -5, loopOut = 99,
        )
        assertEquals(TargetKind.LOOP, r.kind)
        assertEquals(listOf(0, 1, 2, 3), r.indices)
    }

    @Test
    fun resolveTargetIndices_allWhenNoSelectionAndNoLoop() {
        val r = RadialPatterns.resolveTargetIndices(framesLength = 3)
        assertEquals(TargetKind.ALL, r.kind)
        assertEquals("All frames · 3", r.label)
        assertEquals(listOf(0, 1, 2), r.indices)
    }

    @Test
    fun resolveTargetIndices_loopIgnoredForSingleFrame() {
        // JS requires count > 1 for the loop branch.
        val r = RadialPatterns.resolveTargetIndices(framesLength = 1, loopOn = true, loopIn = 0, loopOut = 0)
        assertEquals(TargetKind.ALL, r.kind)
        assertEquals("All frames · 1", r.label)
    }

    // ---- assignmentsForPattern -------------------------------------------------

    @Test
    fun assignmentsForPattern_cyclesValuesAndRecordsBefore() {
        val entries = RadialPatterns.assignmentsForPattern(
            pattern("snap"), listOf(0, 1, 2, 3), holdAt = { 2 },
        )
        assertEquals(listOf(1, 1, 2, 1), entries.map { it.after })
        assertEquals(listOf(2, 2, 2, 2), entries.map { it.before })
        assertEquals(listOf(0, 1, 2, 3), entries.map { it.index })
    }

    @Test
    fun assignmentsForPattern_indicesAreNormalisedFirst() {
        val entries = RadialPatterns.assignmentsForPattern(
            pattern("ease-in"), listOf(4, 2, 4), holdAt = { 1 },
        )
        assertEquals(listOf(2, 4), entries.map { it.index })
        // Order follows the sorted indices: first gets values[0], second values[1].
        assertEquals(listOf(3, 3), entries.map { it.after })
    }

    @Test
    fun assignmentsForPattern_phaseOffsetsTheCycle() {
        val entries = RadialPatterns.assignmentsForPattern(
            pattern("snap"), listOf(0, 1, 2, 3), holdAt = { 1 }, phase = 1,
        )
        assertEquals(listOf(1, 2, 1, 1), entries.map { it.after })
    }

    @Test
    fun assignmentsForPattern_phaseWrapsAround() {
        val base = RadialPatterns.assignmentsForPattern(
            pattern("snap"), listOf(0, 1, 2, 3), holdAt = { 1 }, phase = 0,
        )
        val wrapped = RadialPatterns.assignmentsForPattern(
            pattern("snap"), listOf(0, 1, 2, 3), holdAt = { 1 }, phase = 4,
        )
        assertEquals(base.map { it.after }, wrapped.map { it.after })
    }

    @Test
    fun assignmentsForPattern_negativePhaseWrapsLikeJs() {
        val entries = RadialPatterns.assignmentsForPattern(
            pattern("snap"), listOf(0, 1, 2, 3), holdAt = { 1 }, phase = -1,
        )
        // floorMod(order - 1, 4) = 3,0,1,2 -> values 1,1,1,2.
        assertEquals(listOf(1, 1, 1, 2), entries.map { it.after })
    }

    @Test
    fun assignmentsForPattern_emptyPatternYieldsNothing() {
        assertTrue(
            RadialPatterns.assignmentsForPattern(
                RadialPattern("x", "X", emptyList()), listOf(0, 1), holdAt = { 1 },
            ).isEmpty(),
        )
        assertTrue(
            RadialPatterns.assignmentsForPattern(null, listOf(0, 1), holdAt = { 1 }).isEmpty(),
        )
    }

    @Test
    fun assignmentsForPattern_beforeAndAfterAreClamped() {
        val entries = RadialPatterns.assignmentsForPattern(
            RadialPattern("big", "Big", listOf(99)), listOf(0), holdAt = { 0 },
        )
        assertEquals(HoldAssignment(index = 0, before = 1, after = 8), entries.single())
    }

    // ---- changed / invert -------------------------------------------------------

    @Test
    fun changedAssignments_keepsOnlyRealChanges() {
        val input = listOf(
            HoldAssignment(0, 1, 1),
            HoldAssignment(1, 1, 2),
            HoldAssignment(2, 3, 3),
        )
        assertEquals(listOf(HoldAssignment(1, 1, 2)), RadialPatterns.changedAssignments(input))
        assertTrue(RadialPatterns.changedAssignments(null).isEmpty())
    }

    @Test
    fun invertAssignments_swapsBeforeAndAfter() {
        val input = listOf(HoldAssignment(0, 1, 2), HoldAssignment(5, 3, 1))
        assertEquals(
            listOf(HoldAssignment(0, 2, 1), HoldAssignment(5, 1, 3)),
            RadialPatterns.invertAssignments(input),
        )
        // Inverting twice restores the original.
        assertEquals(input, RadialPatterns.invertAssignments(RadialPatterns.invertAssignments(input)))
    }

    // ---- transactionSummary / historyTimeline / historyPositionPlan --------------

    @Test
    fun transactionSummary_defaultsAndPositionFloor() {
        val tx = TimingTransaction("", "", "", listOf(HoldAssignment(0, 1, 2), HoldAssignment(1, 1, 3)))
        val s = RadialPatterns.transactionSummary(tx, position = 0, state = "")
        assertEquals(1, s.position)
        assertEquals("custom", s.patternId)
        assertEquals("Custom rhythm", s.label)
        assertEquals("custom", s.scope)
        assertEquals(2, s.changeCount)
        assertEquals("applied", s.state)
    }

    @Test
    fun historyTimeline_cursorAndEntryStates() {
        val a = TimingTransaction("ones", "Ones", "all", listOf(HoldAssignment(0, 1, 1)))
        val b = TimingTransaction("twos", "Twos", "loop", listOf(HoldAssignment(0, 1, 2)))
        val timeline = RadialPatterns.historyTimeline(undo = listOf(a), redo = listOf(b))
        assertEquals(1, timeline.cursor)
        assertEquals(2, timeline.total)
        assertEquals(RadialPatterns.HISTORY_LIMIT, timeline.limit)
        assertEquals(listOf("applied", "undone"), timeline.entries.map { it.state })
        assertEquals(listOf(1, 2), timeline.entries.map { it.position })
        assertEquals(listOf("ones", "twos"), timeline.entries.map { it.patternId })
    }

    @Test
    fun historyPositionPlan_directionsAndClamping() {
        val undoPlan = RadialPatterns.historyPositionPlan(cursor = 2, target = 0, total = 3)
        assertEquals(HistoryDirection.UNDO, undoPlan.direction)
        assertEquals(2, undoPlan.steps)

        val redoPlan = RadialPatterns.historyPositionPlan(cursor = 1, target = 3, total = 3)
        assertEquals(HistoryDirection.REDO, redoPlan.direction)
        assertEquals(2, redoPlan.steps)

        val nonePlan = RadialPatterns.historyPositionPlan(cursor = 1, target = 1, total = 3)
        assertEquals(HistoryDirection.NONE, nonePlan.direction)
        assertEquals(0, nonePlan.steps)

        // Out-of-range ends clamp into 0..total.
        val clamped = RadialPatterns.historyPositionPlan(cursor = 99, target = -4, total = 3)
        assertEquals(3, clamped.cursor)
        assertEquals(0, clamped.target)
        assertEquals(3, clamped.steps)
    }

    // ---- TimingHistory ------------------------------------------------------------

    /** A tiny hold store standing in for the document, written through the writer lambda. */
    private class HoldStore(vararg initial: Pair<Int, Int>) {
        val holds = mutableMapOf(*initial)
        val writer: (Int, Int) -> Unit = { index, after -> holds[index] = after }
        fun holdAt(index: Int): Int = holds[index] ?: 1
    }

    @Test
    fun timingHistory_commitWritesOnlyChangedAssignments() {
        val store = HoldStore(0 to 1, 1 to 1, 2 to 1)
        val history = TimingHistory()
        val assignments = RadialPatterns.assignmentsForPattern(
            pattern("snap"), listOf(0, 1, 2), holdAt = store::holdAt,
        )
        assertTrue(history.commit(TimingTransaction("snap", "Snap", "all", assignments), store.writer))
        // Snap on holds of 1: only frame 2 changes (1 -> 2).
        assertEquals(mapOf(0 to 1, 1 to 1, 2 to 2), store.holds)
        assertEquals(1, history.undoStack.size)
        assertEquals(listOf(HoldAssignment(2, 1, 2)), history.undoStack.single().assignments)
        assertTrue(history.redoStack.isEmpty())
    }

    @Test
    fun timingHistory_commitWithNoChangesIsRejected() {
        val store = HoldStore(0 to 2)
        val history = TimingHistory()
        val tx = TimingTransaction("twos", "Twos", "all", listOf(HoldAssignment(0, 2, 2)))
        assertFalse(history.commit(tx, store.writer))
        assertTrue(history.undoStack.isEmpty())
        assertEquals(2, store.holdAt(0))
    }

    @Test
    fun timingHistory_undoAndRedoReplayAssignments() {
        val store = HoldStore(0 to 1)
        val history = TimingHistory()
        assertFalse(history.undo(store.writer))
        assertFalse(history.redo(store.writer))

        assertTrue(
            history.commit(
                TimingTransaction("threes", "Threes", "all", listOf(HoldAssignment(0, 1, 3))),
                store.writer,
            ),
        )
        assertEquals(3, store.holdAt(0))

        assertTrue(history.undo(store.writer))
        assertEquals(1, store.holdAt(0))
        assertEquals(1, history.redoStack.size)

        assertTrue(history.redo(store.writer))
        assertEquals(3, store.holdAt(0))
        assertEquals(1, history.undoStack.size)
        assertTrue(history.redoStack.isEmpty())
    }

    @Test
    fun timingHistory_commitClearsRedo() {
        val store = HoldStore(0 to 1)
        val history = TimingHistory()
        history.commit(TimingTransaction("a", "A", "all", listOf(HoldAssignment(0, 1, 2))), store.writer)
        history.undo(store.writer)
        assertEquals(1, history.redoStack.size)
        history.commit(TimingTransaction("b", "B", "all", listOf(HoldAssignment(0, 1, 4))), store.writer)
        assertTrue(history.redoStack.isEmpty())
    }

    @Test
    fun timingHistory_jumpToMovesCursorBothWays() {
        val store = HoldStore(0 to 1, 1 to 1)
        val history = TimingHistory()
        history.commit(TimingTransaction("a", "A", "all", listOf(HoldAssignment(0, 1, 2))), store.writer)
        history.commit(TimingTransaction("b", "B", "all", listOf(HoldAssignment(1, 1, 3))), store.writer)
        assertEquals(2, history.timeline().cursor)

        assertTrue(history.jumpTo(0, store.writer))
        assertEquals(mapOf(0 to 1, 1 to 1), store.holds)
        assertEquals(0, history.timeline().cursor)
        assertEquals(2, history.timeline().total)

        assertTrue(history.jumpTo(2, store.writer))
        assertEquals(mapOf(0 to 2, 1 to 3), store.holds)

        // Jumping to the current position is a no-op success.
        assertTrue(history.jumpTo(2, store.writer))
        assertEquals(mapOf(0 to 2, 1 to 3), store.holds)

        assertTrue(history.jumpTo(1, store.writer))
        assertEquals(mapOf(0 to 2, 1 to 1), store.holds)
    }

    @Test
    fun timingHistory_commitTrimsToHistoryLimit() {
        val store = HoldStore(0 to 1)
        val history = TimingHistory()
        for (i in 1..30) {
            val tx = TimingTransaction("p$i", "P$i", "all", listOf(HoldAssignment(0, 1, 2)))
            assertTrue(history.commit(tx, store.writer))
        }
        assertEquals(RadialPatterns.HISTORY_LIMIT, history.undoStack.size)
        assertEquals(25, history.undoStack.size)
        // Oldest retained is the 6th commit; the first five were dropped.
        assertEquals("p6", history.undoStack.first().patternId)
        assertEquals("p30", history.undoStack.last().patternId)
        assertEquals(25, history.timeline().total)
    }
}
