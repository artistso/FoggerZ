package com.foggerz.feature.canvas

/** Initial open/closed state of the studio chrome (screenshot seam). */
data class StudioUiSeed(
    val fans: FanStack = FanStack(),
    val showSheet: Boolean = false,
    val layersOpen: Boolean = false,
    /**
     * Overlay to show at entry: "start", "studio", "help", "gallery", or
     * "" for none. null = production (Start shows until dismissed once).
     */
    val overlay: String? = null,
)
