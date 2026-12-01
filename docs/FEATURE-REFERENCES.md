# Feature references — interaction patterns Steven wants in FoggerZ

Steven's direction (2026-12-01): current animation apps have already
worked out the kinks for timeline and layer interactions — adopt those
established patterns natively (ported into the Kotlin + Rust stack and
the Glass Horizon design language), don't invent new gestures and don't
bolt on foreign runtimes. A Play-store reference survey (five current
apps) is being compiled and will be appended here; the interaction spec
below is Steven's own, from his reference videos and direction, and
stands on its own.

## Timeline drag-and-drop spec (Steven, 2026-11-28 → 2026-12-01)

The multi-layer timeline must support direct manipulation — select and
slide — with the fluidity of the apps Steven references:

1. **Cel slide** — drag a cel along its layer track to a new frame,
   leaving a gap behind it. Snaps to frame boundaries; the ring/strip
   highlights the landing frame while dragging.
2. **Exposure stretch** — drag a cel's right edge to stretch or shrink
   its hold, with a live numeric readout of the resulting span while
   dragging.
3. **Layer reorder** — drag a whole layer row up/down to reorder the
   stack; the composite updates as the order changes.
4. **Add layer** — from the layer panel, in place (already shipped in
   the Layers panel).
5. **Scrub** — drag along the timeline to move the playhead with haptic
   ticks (shipped on the radial ring; keep behaviour consistent).

### Model mapping (read before implementing)

FoggerZ frames are **scene-wide** (exposure-sheet model), not per-layer
independent tracks:

- A cel's exposure span = distance to the next cel on its layer, or to
  the scene end. `TimelineOps.withExposure` already implements stretch
  (insert frames after the cel's frame) and shrink (remove frames from
  the span tail), with a cross-layer guard on shrink in
  `StudioState.setExposure`.
- Cel slide = `StudioState.moveCel` (exists). Sliding into an occupied
  frame follows the model's existing collision behaviour — do not invent
  overwrite semantics; flag surprises in the PR.
- Layer reorder = `StudioState.swapLayers` (exists) for adjacent swaps;
  a drag across multiple rows decomposes into adjacent swaps.
- The **radial ring** is the primary timeline surface in Glass Horizon;
  the linear strip (StudioTimeline) renders the same document. Gestures
  must behave identically on both surfaces — one gesture layer, two
  renderers.
- Upstream ProCraft added a `row_drag` module in sync #1
  (`crates/core/src/row_drag.rs`: hold-still threshold, aside/reorder
  math) for its own UI. It is reference material for the drag physics
  (when a row counts as "picked up", how neighbours yield) — evaluate it
  for the native gesture layer; the FoggerZ UI stays Kotlin/Compose.

## Play-store reference survey

_Apps supplied by Steven 2026-12-01; findings appended here when the
survey lands._
