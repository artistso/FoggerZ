package com.foggerz.core.model

import kotlin.math.pow

/**
 * Bridge from the web Onion Skin Studio settings ([OnionSkinStudioSettings],
 * ported from `web/onion-skin-studio.js`) to the planner settings the GL
 * engine already consumes ([OnionSkinSettings] / [OnionSkinPlanner]).
 *
 * Mapping (documented, not hidden):
 * - Studio `depth` applies to both sides: framesBefore = framesAfter = depth.
 * - The planner fades linearly from near to far opacity; the web studio's
 *   renderer instead decays each step by ×0.82 (see PORT_MAP scrub-reach).
 *   The bridge reproduces that decay inside the planner's linear model by
 *   setting near = pastOpacity and far = pastOpacity × 0.82^(depth−1), so the
 *   nearest and farthest ghosts match the web values exactly.
 * - `tint` becomes the planner's tintStrength; the studio colours become the
 *   before/after tints.
 *
 * `layerOnly` has no planner equivalent (the planner is fed surfaces by the
 * caller) — callers honour it by passing only the active layer's surfaces.
 */
fun OnionSkinStudioSettings.toPlannerSettings(): OnionSkinSettings {
    val steps = (depth - 1).coerceAtLeast(0)
    val far = (pastOpacity * 0.82f.pow(steps)).coerceIn(0f, 1f)
    return OnionSkinSettings(
        enabled = enabled,
        framesBefore = depth,
        framesAfter = depth,
        nearOpacity = pastOpacity,
        farOpacity = far,
        beforeTint = pastColor,
        afterTint = futureColor,
        tintStrength = tint,
    )
}
