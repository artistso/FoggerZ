package com.foggerz.feature.timeline

import com.foggerz.core.model.HistoryTimeline
import com.foggerz.core.model.RadialPatterns
import com.foggerz.core.model.TargetResolution
import com.foggerz.core.model.TimingHistory
import com.foggerz.core.model.TimingTransaction

/**
 * Logic-layer wiring for the radial exposure-rhythm system in `:feature-timeline`.
 *
 * Holds the per-frame exposure holds (1..8, one per frame index) for a scene and
 * applies [RadialPatterns] through a [TimingHistory], mirroring the web module
 * `web/radial-timing-patterns.js`: pattern application targets the current
 * selection, else the loop range, else all frames; every change is a
 * timing-only transaction with undo / redo / jump-to-position (25 retained).
 *
 * This is deliberately UI-free: the Compose radial board binds to [holds],
 * [history] and the scope resolution, and persists [holds] alongside the
 * scene's frames. It does not touch artwork pixels or the artwork undo stack,
 * matching the web module's `timelineTimingWrites: true` contract.
 */
class RadialTimingState(frameCount: Int, initialHolds: List<Int> = emptyList()) {

    private val _holds: MutableList<Int> =
        MutableList(frameCount.coerceAtLeast(0)) { i ->
            RadialPatterns.clampHold(initialHolds.getOrNull(i) ?: 1)
        }

    /** Current hold per frame index (defensive copy). */
    val holds: List<Int> get() = _holds.toList()

    val frameCount: Int get() = _holds.size

    /** Timing-only history for rhythm edits. */
    val history = TimingHistory()

    fun holdAt(index: Int): Int = _holds.getOrElse(index) { 1 }

    /** Resolves which frames a pattern would target right now (selection > loop > all). */
    fun resolveScope(
        selectedFrames: Set<Int>? = null,
        loopOn: Boolean = false,
        loopIn: Int = 0,
        loopOut: Int = frameCount - 1,
    ): TargetResolution = RadialPatterns.resolveTargetIndices(
        framesLength = frameCount,
        selectedFrames = selectedFrames,
        loopOn = loopOn,
        loopIn = loopIn,
        loopOut = loopOut,
    )

    /**
     * Applies the named pattern (see [RadialPatterns.PATTERNS]) to the resolved
     * scope. Returns false when the pattern is unknown or nothing would change.
     */
    fun applyPattern(
        patternId: String,
        selectedFrames: Set<Int>? = null,
        loopOn: Boolean = false,
        loopIn: Int = 0,
        loopOut: Int = frameCount - 1,
        phase: Int = 0,
    ): Boolean {
        val pattern = RadialPatterns.patternById(patternId) ?: return false
        val scope = resolveScope(selectedFrames, loopOn, loopIn, loopOut)
        val assignments = RadialPatterns.assignmentsForPattern(
            pattern = pattern,
            indices = scope.indices,
            holdAt = ::holdAt,
            phase = phase,
        )
        return history.commit(
            TimingTransaction(
                patternId = pattern.id,
                label = pattern.label,
                scope = scope.kind.name.lowercase(),
                assignments = assignments,
            ),
        ) { index, after -> if (index in _holds.indices) _holds[index] = after }
    }

    fun undo(): Boolean = history.undo { index, after ->
        if (index in _holds.indices) _holds[index] = after
    }

    fun redo(): Boolean = history.redo { index, after ->
        if (index in _holds.indices) _holds[index] = after
    }

    fun jumpToHistoryPosition(position: Int): Boolean = history.jumpTo(position) { index, after ->
        if (index in _holds.indices) _holds[index] = after
    }

    fun historyTimeline(): HistoryTimeline = history.timeline()
}
