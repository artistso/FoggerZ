package com.foggerz.feature.canvas

/** Initial open/closed state of the studio chrome (screenshot seam). */
data class StudioUiSeed(
    val fans: FanStack = FanStack(),
    val showSheet: Boolean = false,
    val layersOpen: Boolean = false,
)
