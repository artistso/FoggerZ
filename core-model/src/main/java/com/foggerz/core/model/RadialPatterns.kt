package com.foggerz.core.model

/**
 * Radial exposure-rhythm patterns and timing-only history — a faithful native port of
 * the pure logic in the InkFrame web app's `web/radial-timing-patterns.js`.
 *
 * Only the DOM-free parts of that file are ported here: the frozen pattern presets,
 * hold clamping, target-scope resolution, pattern → hold-assignment computation, and
 * the 25-deep timing transaction history (commit / undo / redo / jump). The web file's
 * shelf / preview / history-inspector rendering and its radial-timeline install hooks
 * are UI and belong in feature-canvas / feature-timeline, not in the document model.
 *
 * Semantics preserved from the JS source:
 *  - Holds are whole frames in `1..8`; non-finite input falls back to `1` before rounding.
 *  - Pattern application is timing-only: a transaction records just the frames whose
 *    hold actually changed, and undo/redo replay those assignments — artwork pixels and
 *    the project schema are never touched.
 *  - History is capped at [RadialPatterns.HISTORY_LIMIT] transactions per stack; the
 *    oldest entries are dropped first, and a fresh commit clears the redo stack.
 *
 * All operations are pure except [TimingHistory], whose methods apply assignments
 * through a caller-supplied writer `(index, after) -> Unit` (the native stand-in for
 * the web environment's `setHolds`), so this file has no Android or UI dependency.
 */

/** One frozen exposure rhythm: [values] are hold lengths (frames, `1..8`) cycled over
 * the targeted frames in order. Mirrors the JS `freezePattern` records. */
data class RadialPattern(
    val id: String,
    val label: String,
    val values: List<Int>,
)

/** Which frames a pattern application targets. Mirrors the JS `kind` strings. */
enum class TargetKind { NONE, SELECTION, LOOP, ALL }

/** Result of resolving the current target scope: its [kind], the human-readable
 * [label] exactly as the web UI shows it, and the sorted target frame [indices]. */
data class TargetResolution(
    val kind: TargetKind,
    val label: String,
    val indices: List<Int>,
)

/** A single frame's hold change: frame [index] goes from hold [before] to hold [after]. */
data class HoldAssignment(
    val index: Int,
    val before: Int,
    val after: Int,
)

/**
 * One committed timing edit. [assignments] holds only the changed frames (see
 * [RadialPatterns.changedAssignments]); [patternId] / [label] / [scope] describe the
 * pattern and target scope that produced it.
 */
data class TimingTransaction(
    val patternId: String,
    val label: String,
    val scope: String,
    val assignments: List<HoldAssignment>,
)

/** A display-ready summary of one transaction in the history timeline. [position] is
 * 1-based; [state] is `"applied"` or `"undone"` (see [RadialPatterns.historyTimeline]). */
data class TransactionSummary(
    val position: Int,
    val patternId: String,
    val label: String,
    val scope: String,
    val changeCount: Int,
    val state: String,
)

/** A snapshot of a timing history: [cursor] transactions are currently applied out of
 * [total] retained (capped at [limit]); [entries] summarises each in order. */
data class HistoryTimeline(
    val cursor: Int,
    val total: Int,
    val limit: Int,
    val entries: List<TransactionSummary>,
)

/** Direction a history jump would move in. Mirrors the JS `'undo' / 'redo' / 'none'`. */
enum class HistoryDirection { UNDO, REDO, NONE }

/** Plan for jumping a history cursor from [cursor] to [target]: [steps] undo/redo
 * operations in [direction] (or [HistoryDirection.NONE] when already there). */
data class HistoryPositionPlan(
    val cursor: Int,
    val target: Int,
    val steps: Int,
    val direction: HistoryDirection,
)

object RadialPatterns {

    /** Maximum transactions retained per history stack (JS `HISTORY_LIMIT`). */
    const val HISTORY_LIMIT = 25

    /**
     * Clamps a hold length the way the JS `clampHold` does: non-finite input falls back
     * to `1`, the value is rounded to the nearest whole frame (half up, as
     * `Math.round`), and the result is clamped into `1..8`.
     */
    fun clampHold(value: Double): Int {
        if (!value.isFinite()) return 1
        return Math.round(value).toInt().coerceIn(1, 8)
    }

    /** Integer convenience overload of [clampHold]. */
    fun clampHold(value: Int): Int = value.coerceIn(1, 8)

    private fun freezePattern(id: String, label: String, values: List<Int>): RadialPattern =
        RadialPattern(id, label, values.map { clampHold(it) })

    /** The six frozen rhythm presets, in the JS declaration order. */
    val PATTERNS: List<RadialPattern> = listOf(
        freezePattern("ones", "Ones", listOf(1)),
        freezePattern("twos", "Twos", listOf(2)),
        freezePattern("threes", "Threes", listOf(3)),
        freezePattern("snap", "Snap", listOf(1, 1, 2, 1)),
        freezePattern("ease-in", "Ease In", listOf(3, 3, 2, 2, 1, 1)),
        freezePattern("ease-out", "Ease Out", listOf(1, 1, 2, 2, 3, 3)),
    )

    /** Looks up a preset by [id]; null for an unknown or null id (JS `patternById`). */
    fun patternById(id: String?): RadialPattern? = PATTERNS.firstOrNull { it.id == (id ?: "") }

    /**
     * Normalises raw frame indices against a frame [count]: out-of-range values are
     * dropped, duplicates removed, and the result sorted ascending (JS
     * `normalizeIndices`). A negative [count] behaves as zero.
     */
    fun normalizeIndices(indices: Collection<Int>?, count: Int): List<Int> {
        val total = count.coerceAtLeast(0)
        if (total == 0 || indices == null) return emptyList()
        val seen = sortedSetOf<Int>()
        for (index in indices) {
            if (index in 0 until total) seen.add(index)
        }
        return seen.toList()
    }

    /**
     * Resolves which frames a pattern would apply to, in the JS priority order:
     * an explicit [selectedFrames] set wins, then the loop range (when [loopOn] and
     * there is more than one frame), then all frames. With no frames at all the kind
     * is [TargetKind.NONE]. [loopIn] / [loopOut] are clamped into the frame range and
     * may be given in either order. Labels match the JS strings exactly.
     */
    fun resolveTargetIndices(
        framesLength: Int,
        selectedFrames: Set<Int>? = null,
        loopOn: Boolean = false,
        loopIn: Int = 0,
        loopOut: Int = framesLength - 1,
    ): TargetResolution {
        val count = framesLength.coerceAtLeast(0)
        if (count == 0) return TargetResolution(TargetKind.NONE, "No frames", emptyList())

        val selected = normalizeIndices(selectedFrames, count)
        if (selected.isNotEmpty()) {
            return TargetResolution(TargetKind.SELECTION, "Selection · ${selected.size}", selected)
        }

        if (loopOn && count > 1) {
            val a = loopIn.coerceIn(0, count - 1)
            val b = loopOut.coerceIn(0, count - 1)
            val indices = (minOf(a, b)..maxOf(a, b)).toList()
            return TargetResolution(TargetKind.LOOP, "Loop · ${indices.size}", indices)
        }

        val indices = (0 until count).toList()
        return TargetResolution(TargetKind.ALL, "All frames · $count", indices)
    }

    /**
     * Computes the hold assignment for each targeted frame under [pattern]: the
     * pattern's values cycle over the (normalised, sorted) [indices] starting at
     * [phase], with JS modulo semantics — a negative phase wraps from the end of the
     * pattern. [holdAt] supplies each frame's current hold (for the `before` value);
     * both `before` and `after` are passed through [clampHold]. An empty pattern
     * yields no assignments.
     */
    fun assignmentsForPattern(
        pattern: RadialPattern?,
        indices: Collection<Int>,
        holdAt: (Int) -> Int = { 1 },
        phase: Int = 0,
    ): List<HoldAssignment> {
        val source = pattern?.values.orEmpty()
        if (source.isEmpty()) return emptyList()
        val normalized = normalizeIndices(indices, Int.MAX_VALUE)
        return normalized.mapIndexed { order, index ->
            val before = clampHold(holdAt(index))
            val slot = Math.floorMod(order + phase, source.size)
            val after = clampHold(source[slot])
            HoldAssignment(index = index, before = before, after = after)
        }
    }

    /** The subset of [assignments] that actually change a frame's hold. Commits store
     * only these, so a pattern that changes nothing records no transaction. */
    fun changedAssignments(assignments: List<HoldAssignment>?): List<HoldAssignment> =
        assignments.orEmpty().filter { it.before != it.after }

    /** Swaps `before`/`after` on every assignment — the assignments an undo applies. */
    fun invertAssignments(assignments: List<HoldAssignment>?): List<HoldAssignment> =
        assignments.orEmpty().map { HoldAssignment(index = it.index, before = it.after, after = it.before) }

    /**
     * Summarises [transaction] for the history timeline (JS `transactionSummary`).
     * [position] is floored at 1; blank fields fall back to the JS defaults
     * (`"custom"` / `"Custom rhythm"` / `"custom"`), as does a blank [state]
     * (`"applied"`).
     */
    fun transactionSummary(
        transaction: TimingTransaction?,
        position: Int,
        state: String = "applied",
    ): TransactionSummary = TransactionSummary(
        position = position.coerceAtLeast(1),
        patternId = transaction?.patternId?.takeIf { it.isNotEmpty() } ?: "custom",
        label = transaction?.label?.takeIf { it.isNotEmpty() } ?: "Custom rhythm",
        scope = transaction?.scope?.takeIf { it.isNotEmpty() } ?: "custom",
        changeCount = transaction?.assignments?.size ?: 0,
        state = state.takeIf { it.isNotEmpty() } ?: "applied",
    )

    /**
     * Builds the history timeline from the [undo] and [redo] stacks (JS
     * `historyTimeline`): entries are the undo stack in order followed by the redo
     * stack reversed (most-recently-undone last), the first `undo.size` entries are
     * `"applied"` and the rest `"undone"`, and the cursor sits at `undo.size`.
     */
    fun historyTimeline(
        undo: List<TimingTransaction>,
        redo: List<TimingTransaction>,
    ): HistoryTimeline {
        val transactions = undo + redo.asReversed()
        val cursor = undo.size
        return HistoryTimeline(
            cursor = cursor,
            total = transactions.size,
            limit = HISTORY_LIMIT,
            entries = transactions.mapIndexed { index, transaction ->
                transactionSummary(transaction, index + 1, if (index < cursor) "applied" else "undone")
            },
        )
    }

    /** The timeline of a live [TimingHistory]. */
    fun historyTimeline(history: TimingHistory): HistoryTimeline =
        historyTimeline(history.undoStack, history.redoStack)

    /**
     * Plans a jump from [cursor] to [target] within a history of [total] transactions
     * (JS `historyPositionPlan`): both ends are clamped into `0..total`, and the plan
     * reports how many undo/redo steps the jump takes and in which direction.
     */
    fun historyPositionPlan(cursor: Int, target: Int, total: Int): HistoryPositionPlan {
        val maximum = total.coerceAtLeast(0)
        val current = cursor.coerceIn(0, maximum)
        val destination = target.coerceIn(0, maximum)
        return HistoryPositionPlan(
            cursor = current,
            target = destination,
            steps = kotlin.math.abs(destination - current),
            direction = when {
                destination < current -> HistoryDirection.UNDO
                destination > current -> HistoryDirection.REDO
                else -> HistoryDirection.NONE
            },
        )
    }

    /** Drops the oldest entries until [stack] is within [HISTORY_LIMIT] (JS `trimHistory`). */
    internal fun trimHistory(stack: MutableList<TimingTransaction>) {
        while (stack.size > HISTORY_LIMIT) stack.removeAt(0)
    }
}

/**
 * Timing-only undo/redo history, mirroring the JS module's per-project history and its
 * `commitAssignments` / `undo` / `redo` / `jumpToHistoryPosition` operations.
 *
 * Assignments are applied through a writer lambda `(index, after) -> Unit` — the native
 * stand-in for the web environment's `setHolds` — so the history itself stays free of
 * any document or UI dependency. Each operation returns whether it did anything.
 */
class TimingHistory {

    /** Committed transactions, oldest first; the last entry is the next undo. */
    val undoStack: MutableList<TimingTransaction> = mutableListOf()

    /** Undone transactions available for redo; the last entry is the next redo. */
    val redoStack: MutableList<TimingTransaction> = mutableListOf()

    /** This history as a [HistoryTimeline] snapshot. */
    fun timeline(): HistoryTimeline = RadialPatterns.historyTimeline(undoStack, redoStack)

    /**
     * Commits [transaction]: only its changed assignments are written (via [writer])
     * and stored, the stored copy is trimmed to the history limit, and the redo stack
     * is cleared. The label/scope are truncated to 48/24 chars as in the JS commit.
     * Returns false — writing and storing nothing — when nothing would change.
     */
    fun commit(transaction: TimingTransaction, writer: (Int, Int) -> Unit): Boolean {
        val changed = RadialPatterns.changedAssignments(transaction.assignments)
        if (changed.isEmpty()) return false
        changed.forEach { writer(it.index, it.after) }
        undoStack.add(
            transaction.copy(
                label = transaction.label.take(48),
                scope = transaction.scope.take(24),
                assignments = changed,
            ),
        )
        RadialPatterns.trimHistory(undoStack)
        redoStack.clear()
        return true
    }

    /**
     * Undoes the most recent transaction: its inverted assignments are written via
     * [writer] and it moves to the redo stack. Returns false when there is nothing
     * to undo.
     */
    fun undo(writer: (Int, Int) -> Unit): Boolean {
        if (undoStack.isEmpty()) return false
        val transaction = undoStack.removeAt(undoStack.lastIndex)
        RadialPatterns.invertAssignments(transaction.assignments).forEach { writer(it.index, it.after) }
        redoStack.add(transaction)
        RadialPatterns.trimHistory(redoStack)
        return true
    }

    /**
     * Redoes the most recently undone transaction: its assignments are written via
     * [writer] and it moves back to the undo stack. Returns false when there is
     * nothing to redo.
     */
    fun redo(writer: (Int, Int) -> Unit): Boolean {
        if (redoStack.isEmpty()) return false
        val transaction = redoStack.removeAt(redoStack.lastIndex)
        transaction.assignments.forEach { writer(it.index, it.after) }
        undoStack.add(transaction)
        RadialPatterns.trimHistory(undoStack)
        return true
    }

    /**
     * Jumps to history [position] (`0` = before every retained transaction) by
     * undoing/redoing as many transactions as the plan requires (JS
     * `jumpToHistoryPosition`). Jumping to the current position is a no-op success.
     */
    fun jumpTo(position: Int, writer: (Int, Int) -> Unit): Boolean {
        val timeline = timeline()
        val plan = RadialPatterns.historyPositionPlan(timeline.cursor, position, timeline.total)
        if (plan.direction == HistoryDirection.NONE) return true
        repeat(plan.steps) {
            val moved = if (plan.direction == HistoryDirection.UNDO) undo(writer) else redo(writer)
            if (!moved) return false
        }
        return true
    }
}
