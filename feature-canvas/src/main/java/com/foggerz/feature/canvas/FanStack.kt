package com.foggerz.feature.canvas

/**
 * Which orb fans are open. Default rule (device verdict: four fans open at
 * once buried the art): opening a fan closes every other fan unless that
 * fan is PINNED (long-press its orb). Picking a kid closes the unpinned fan;
 * a pinned fan stays up until its orb is tapped again or unpinned.
 * Immutable: StudioScreen keeps one in a mutableState and swaps it.
 */
data class FanStack(
    val open: List<String> = emptyList(),
    val pinned: Set<String> = emptySet(),
) {
    fun isOpen(label: String): Boolean = label in open
    fun isPinned(label: String): Boolean = label in pinned

    /** Orb tap: close an open fan (and unpin it); open a closed one, closing unpinned others. */
    fun toggle(label: String): FanStack =
        if (label in open) close(label)
        else FanStack(open.filter { it in pinned } + label, pinned)

    fun close(label: String): FanStack = FanStack(open - label, pinned - label)

    /** A kid was picked or the canvas was touched: only pinned fans survive. */
    fun closeUnpinned(): FanStack = FanStack(open.filter { it in pinned }, pinned)

    /**
     * Orb long-press. Pinning opens the fan if needed and keeps it through
     * later toggles of other orbs. Unpinning keeps it open as the single
     * unpinned fan (any other unpinned fan closes).
     */
    fun togglePin(label: String): FanStack =
        if (label in pinned) {
            val rest = pinned - label
            FanStack(open.filter { it in rest || it == label }, rest)
        } else {
            val base = if (label in open) open else open.filter { it in pinned } + label
            FanStack(base, pinned + label)
        }

    /** At most one unpinned fan is ever open. */
    val unpinnedOpenCount: Int get() = open.count { it !in pinned }
}
