# Glass Horizon — native shell spec (extracted 2026-11-29)

Source of truth: Steven's inkframesv5 web sources (`~/workspace/foggerz/p0-source/web/`)
+ his 2026-11-29 reference screenshots of the live InkFrame UI. The FoggerZ shell is
THIS interface, in native Compose, over the existing FoggerZ engine/state. No new
UI language.

## Layout (from screenshots)

- Full-bleed themed backdrop (pink/magenta default theme; blue theme also shown).
- Center: `#frameGlass` — a glass panel (padding 14px, radius 30px) holding the
  canvas. Canvas shape is switchable: CIRCLE / SQUARE (canvas-shape.js; native
  CanvasShape.kt already ported).
- Around the canvas, INSIDE the glass frame: the radial timeline — frame slots on
  concentric elliptical rings (see Geometry). Current frame slot is enlarged +
  accent-filled; selected slot ringed white.
- Top center, above the frame: two tabs — **Engine · V2** | **Brush Lab** — and a
  pill bar: **PLAY · CENTER · ALL RINGS · SCRUB · TIMING**.
- Left edge orbs: **TOOLS**, **LINE**. Right edge orbs: **COLOR**, **FX**,
  **ACTIONS**, **THEMES**. Orbs expand into radial fans of `.kid` buttons
  (screenshots 2–3: color wheels, tool fans, frame fans, onion controls).
- Bottom bar: left **STUDIO · STEVEN** / **GALLERY**; center **FRAMES · LAYERS ·
  SELECT**; a horizontal scrub strip; right **REPORT** (feedback-report.js).
- Bottom center readout: `12 / 120` (current frame / total) under the frame.
- A floating "lens" (brush cursor): SVG ellipse nib + `#lensRing` circle,
  ring radius follows brush diameter (index.html ~2242–2264).

## Radial timeline geometry (radial-timeline.js, verbatim rules)

- Base radii: circle shape → r = canvasRadius + 20; rect → (w/2 + 20, h/2 + 20).
- Rings grow outward, gap = max(24, ringGap = 32); up to 12 rings (safety bound).
- Ring capacity = max(12, floor(ellipseCircumference / max(22, minimumArc = 31))).
- Slot angle: phase = π/2 + rotation (+ π/size on odd rings); angle decreases
  with local index (clockwise from top). Slots carry index, ring, angle, tangent.
- Focus ring: one ring is "focused" (larger slots); ALL RINGS toggles the view;
  navigation component handles ring switching (createNavigation, toggleRingFocus).
- Native counterpart: `RadialTimingState` + `RadialPatterns` (already ported);
  the ring UI itself is the P2 build. Frame holds/timing patterns edit the same
  holds model the patterns module implements.

## Theme tokens (index.html :root, default theme)

- --accent #bb0037; --accent-deep #880057; --rose #f7cac9; --blush #fff0f3;
  --violet #2a001a; theme-color #1a001a.
- --glass rgba(247,202,201,0.12); --glass-strong rgba(247,202,201,0.20);
  --rim rgba(255,240,243,0.6).
- .glass = linear-gradient(160deg, glass-strong → glass), 1px stroke border,
  shadow + inset rim highlight + inset glow.
- frameSlot.cur: scale 1.35, gradient blush → accent, white text, accent glow.
- frameSlot.sel: scale 1.18, 2px white ring + accent glow.
- NOTE: the native OnionSkinStudio defaults already carry this palette
  (past tint #880057, future tint #f7cac9) — the port was faithful; reuse.
- THEMES orb switches token sets (blue theme in screenshot 2). Theme is NOT
  persisted in the checked-in web build (known broken contract — persist natively).

## Orb / fan inventory (screenshots + sources; complete per-fan lists TBD at wiring time)

- TOOLS (left): tool kids — pen/pick/palm/stylus, fill, expand… (fan in shot 2).
- LINE (left): line/shape tools.
- COLOR (right): color wheels (multi-swatch pie wheels in shots 2–3), opacity
  (100), size (14) dials.
- FX (right): effects.
- ACTIONS (right): frame fan — play/add/duplicate/delete, hold values (12, 1),
  loop/blur/dissolve/none/all/clear, video/gif export kids.
- THEMES (right): theme token sets.
- Brush Lab kids (brush params): Size, Min size, Stabilize, Opacity, Hardness,
  Spacing, Jitter, Taper in, Taper out — Brush Engine V2 parameter surface
  (brush-engine-v2/, 5,855 LOC — P4 port).
- Onion controls (shots 2–3, left fan): ONION, O-DEPTH, GHOST, TINT 34,
  O-LAY 50, PAST/FUTURE, COMPARE, HELP, PNG/GIF/VIDEO export kids, CLEAR/REDO/UNDO.
  Native: OnionSkinStudio presets + bridge already ported; UI fan is the wiring.
- Tablet command deck (tablet-command-deck.js): modes Draw/Frames/Layers/Actions
  + status cells (Brush/Frame/Layers/Timing) — an auxiliary surface that drives
  the orbs; natively this maps to the same state, no separate deck needed unless
  Steven wants the external-control surface kept.

## Native mapping

- Canvas: the existing GL CanvasView (engine-gl PaintEngine) centered in the
  glass frame; the present shader already draws the checker/paper.
- Ring: new Compose canvas-drawn control bound to StudioState currentFrame /
  frameCount + RadialTimingState holds; taps select frames, PLAY = existing
  playback, SCRUB = drag across slots (web scrub reach = 5 frames onion reach).
- Orbs: Compose circles with glass brush; fans are absolutely-positioned kid
  buttons along arcs (same geometry family as the ring).
- Every control binds to an existing state/engine function or it does not ship
  (no placebo toggles — the ModifierRail lesson).

## Build slices

1. Shell: backdrop + glass frame + CanvasView + top tabs/pill bar (PLAY wired)
   + bottom bar (frame readout, FRAMES/LAYERS/SELECT as real navigation).
2. Radial ring timeline (geometry above) + selection + scrub + focus ring.
3. Orb rails (collapsed) → fans for COLOR (wheels + opacity/size), TOOLS, ACTIONS.
4. THEMES token sets + persistence; lens cursor overlay following the brush.
5. Brush Lab / Engine V2 surface (after the Brush Engine V2 logic port, P4).

## Glass polish pass (2026-12-04, branch grok/foggerz-glass-polish)

Refinement of the shell above, in place. No new UI language.

- **Poster tokens** ("The Glass Horizon" poster): `GlassPalette.shadow` = Deep Magenta
  #880057, `midtone` = Rose Quartz #F7CAC9 (the existing --rose token; the poster's
  garbled value reads ~#F7C8C5), `highlight` = Blush White #FFF0F3, `deepShadow` =
  Forbidden Deep Violet #1A001A. They alias the web tokens, so BLUE/GRAPHITE map
  through the same roles. `haze` tints the backdrop light; `rimLight` is the lit
  rim gradient (bright upper-left, faint far edge).
- **Backdrop**: diagonal shadow → violet → deep-shadow gradient plus a haze bloom
  and five soft god rays from the upper left (`drawHorizonHaze`). Never tints paper.
- **Glass depth**: frame glass gets a deep underlay, upper-left sheen, lower shade
  and the lit rim; orbs, pucks and ring beads get a specular glint and drop shade.
- **Fans** (`GestureMath.layoutFan`, `FanStack`):
  - one fan open at a time by default; long-press an orb to PIN its fan (white
    second ring on the orb); pinned fans survive other orbs and kid picks;
  - collision-aware rings: each kid is a footprint (disc + caption); kids pack
    along the arc in order, top → bottom, centred on the orb, spilling to a second
    ring (more only if needed); nothing touches another kid, an orb, a rail grip
    or the 8 dp stage margin;
  - captions ≥ 10 sp on a deep-shadow pill; ≤ 4-char labels sit inside the disc;
  - spring open/close with a short stagger; dotted guide arc per ring;
  - THEMES kids are quartered swatch discs of each theme;
  - ring beads under an open fan dim to 18 % and ignore taps.
- **Pressure** (`PressureModel`): measured pressure when the channel is live;
  speed-shaped pressure with taper-in when the device reports a flat value.
