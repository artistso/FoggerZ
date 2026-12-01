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

## Play-store reference survey (2026-12-01)

# Google Play feature references for FoggerZ

Researched 2026-12-01 from the apps' Google Play listings (read via AppBrain's
reproduction of the Play store text where the Play page itself would not load
directly) and the developers' official sites. Short quoted fragments are the
developers' own store wording; everything else is paraphrase. Statements
marked **[inference]** are my reading, not a store claim. Where a listing
could not be verified at all, that is stated plainly instead of filled in.

The five apps Steven supplied:

| # | Package | App | Developer |
|---|---------|-----|-----------|
| 1 | `studio.pixsama` | Pixsama: Pixel Art Editor | Pixsama |
| 2 | `app.vertexel.retropixel` | RetroPixel | Vertexel |
| 3 | `com.anmotion.app` | AnMotion | MVPFCTRY LLC (DeepFounder AI) |
| 4 | `com.halotech.skeletal.animation` | Rigster: 2D Skeletal Animation | HALOTech (publisher Vu Nhu Hai) |
| 5 | `com.animate_app.app` | — not verifiable — | — |

---

## 1. Pixsama: Pixel Art Editor — `studio.pixsama`

- **Developer:** Pixsama. Launched October 2026; ~2.6k installs at research
  time; no ads; Android 10+.
- **What it is:** a pixel art editor and animation studio for phones and
  tablets — draw sprites, animate frame by frame, export for games.
- **Price model:** free with an optional **one-time** Pro purchase
  (£11.99 UK on the developer's site; US price not shown in the sources read).
  Free tier limits, stated by the developer: canvases up to 128×128,
  3 layers, 6 animation frames, basic onion skinning, PNG export. Pro removes
  the ceilings and adds formats/workflows. The store text notes "some
  features and export formats require Pixsama Pro."

### Features and flows (store description + developer site)

- **Timeline:** an "integrated animation timeline" for frame-by-frame
  animation and looping pixel animations. The developer site adds the
  mechanics: add a frame, ghost the previous one with onion skinning, give
  the frame a **duration**, play the loop — all inside one project file.
- **Frame tags (Pro):** named ranges of frames — the site's example is one
  project holding "the walk, the idle and the attack" — with playback
  restricted to the tag being worked on.
- **Linked cels (Pro):** a held pose is "one drawing shared between frames,
  not six copies of it."
- **Layers:** separate layers for characters, backgrounds and details;
  store text says organise/edit/arrange — it does not specify a drag
  gesture for reordering. Pro adds layer **groups** via Aseprite file
  round-trip (see below).
- **Onion skin:** included in Free in "basic" form; site flow is ghosting
  the last frame through while drawing the next.
- **Drawing tools:** pencil, eraser, fill, line and shape tools; precise
  zoom; adjustable brushes; optional pixel grid. Site adds: Pixel Perfect
  stroke cleanup, draw-and-hold to snap a rough line/circle/rectangle into
  shape, two-step curves (set endpoints, bend with a second drag, preview
  before committing), pixel-art rotation of a selection "without adding
  colours that were not already in the artwork."
- **Colour:** built-in palettes plus custom palettes, palette file
  import/export. Indexed colour mode: editing one swatch "repaints
  everything using it."
- **Workspace UI — the distinctive pattern:** **movable and resizable
  panels**. The palette, timeline, preview and reference windows "float
  free" — the user can move them, resize them, dock them, or fold them
  away; the whole layout can be flipped left-handed. Store text also lists
  reference images, custom themes, and a "configurable radial shortcut
  menu."
- **Export:** PNG, animated GIF, sprite sheets; native editable project
  (APX) transfer; Pro adds WebP and **.ase / .aseprite import and export**
  preserving "supported layers, frames, timing and palettes." Autosave
  recovery for crashed sessions.

---

## 2. RetroPixel — `app.vertexel.retropixel`

- **Developer:** Vertexel (vertexel.app) — a two-app studio (RetroPixel for
  pixel art, MeshForge for polygonal 3D on tablets).
- **What it is:** a full pixel art and animation editor positioning itself
  as "the real thing," not a simplified mobile version.
- **Price model:** core is "free forever" — drawing, layers, animation,
  projects and palettes, offline, no account, no ads, no tracking. Image
  import/export can be tried 3 times free; a **single one-time purchase**
  (RetroPixel Pro) unlocks import/export permanently. Price not stated on
  the page read.

### Features and flows (developer site, feature list)

- **Timeline / animation:** frames carry **their own duration**; tags have
  a **direction** (forward, reverse, ping-pong); timeline playback;
  **configurable onion skin**; **linked cels**; **multi-frame ranges**
  (operations that apply across a selected range of frames).
- **Layers:** "unlimited layers with opacity, blend modes, clipping masks
  and alpha lock; **groups, drag to reorder**, and a panel that docks to
  any side or floats." This is the one listing in the set that states
  layer drag-to-reorder explicitly.
- **Onion skin:** configurable (site does not publish the exact controls).
- **Drawing tools:** pencil/eraser with pixel-perfect strokes, square or
  round brush, fill, eyedropper, line, rectangle, ellipse. **Stylus
  pressure drives size and opacity**; a secondary colour sits on the stylus
  button / right click. Bayer 4×4 dithering with 15 densities usable in
  pencil, shapes and fill. Live symmetry (vertical, horizontal, both, and
  mirroring inside each tile) plus a tile grid for tilesets. A dedicated
  **isometric mode**: 2:1 diamond grid, lines snapping to isometric angles,
  an Iso box tool, and tile presets (32×16, 64×32, Block 32×32).
- **Selections:** rectangle, lasso and magic wand build "a true mask every
  tool respects"; move, flip, scale and rotate (90°, free angle, or
  RotSprite).
- **Undo model — distinctive:** "everything is undoable — layers, frames,
  palette, selection," with history stored as **region diffs under a memory
  budget**, so undo stays fast on big sprites.
- **Projects:** chunked `.rpx` format with embedded thumbnail and session
  state; configurable autosave with crash recovery; recent projects with
  previews.
- **Export/import:** PNG, animated GIF, APNG, spritesheet, PNG sequence and
  .aseprite at ×1–×16 scale, optionally limited to one animation tag;
  imports the same formats back, including .aseprite with RGBA/indexed/
  grayscale, layers, groups, blend modes, tags and linked cels (tilemap
  layers import empty). Palettes in GIMP `.gpl` and Lospec `.hex`.
- **Platform fit:** desktop-style workspace on tablets, compact rails on
  phones; mouse + stylus with palm rejection; configurable shortcuts and
  gestures; TalkBack semantics; dark/light theme; seven UI languages;
  in-app manual.

---

## 3. AnMotion — `com.anmotion.app`

- **Developer:** MVPFCTRY LLC, under its DeepFounder AI brand. It sits in a
  family of Android tablet creative apps from the same publisher (YoDraw
  for drawing/painting, Wemuse, MIDIPad, SynthB).
- **What it is — the only verified description:** the developer's own site
  describes AnMotion in one line as **"frame-by-frame and keyframe
  animation."**
- **Price model:** not verifiable from the sources reached.

### Verification limit (stated plainly)

AnMotion's full Play description could not be retrieved on 2026-12-01: the
Play page would not load through the research tools, and AppBrain, APK
mirrors and general web search return no indexed copy of the listing (the
app appears too new / too small to be indexed yet). Beyond the developer's
one-line description above, **no timeline, layer, onion-skin, brush or
export claims can be quoted or confirmed**. Anything more specific would be
invention. A follow-up read of the live Play page (on-device or in a signed-
in browser) is the way to complete this section.

**[Inference, labelled as such:]** the name plus the dual "frame-by-frame
and keyframe" description suggests a hybrid model — hand-drawn cels plus
keyframed property animation — which is the combination FoggerZ's radial
patterns already gesture at; but that is a guess about the product, not a
documented feature.

---

## 4. Rigster: 2D Skeletal Animation — `com.halotech.skeletal.animation`

- **Developer:** HALOTech (Play publisher name Vu Nhu Hai; the same app on
  iOS is credited to Loi Nguyen). Released on Google Play 30 Oct 2026;
  free; ~163 MB on iOS.
- **What it is:** a 2D **skeletal (puppet) animation studio** — rig a still
  character with bones and animate the rig instead of redrawing frames.
  Tagline: "Rig a character, make it talk with lip sync, let hair wiggle on
  its own, add animated text, then export MP4, GIF or sprite sheets."
- **Price model:** free; "some features require a Rigster Pro subscription
  or one-time purchase."

### Features and flows (store description)

- **Rigging:** "draw bones on any image, connect joints and set pivots."
  **IK pins** keep hands and feet locked to a spot while the body moves. A
  magnifier zooms in under the finger so joints and mesh points land
  exactly.
- **Auto mesh & bind:** one tap wraps a mesh around the art and binds it to
  the bones; "smart weights follow the shape, so legs that touch at the
  hips never pull each other."
- **Smart control bones (facial animation):** one control bone drives a
  whole set of poses — frown, open mouth, turn head, swap images, fade
  parts. Poses are saved "on a dial," then a single bone is animated to
  play them all.
- **Wiggle physics:** hair, tails, capes and skirts swing on their own as
  the body moves — Hair/Tail/Cloth presets with stiffness, damping,
  strength and max-angle controls. "No keyframes needed, and the result is
  identical in preview and export."
- **Lip sync & blinking:** **switch layers** hold several images on one
  layer; a built-in mouth set has 10 talking shapes plus open/half/closed
  eyes; "tap a state on the timeline" to make the character talk and blink.
- **Timeline:** a **dopesheet with one track per object**; keyframes for
  position, rotation, scale and image swaps; onion skin, looping, nested
  animations, a **curve editor**, and undo/redo. A separate "GIF loop"
  mode turns any image into a flipbook with **per-frame timing**.
- **Layers:** the layer concept here is object/part-based (PSD/PSB import
  makes "every layer a body part"); switch layers are the multi-image
  variant. No drag-reorder claim is made in the description.
- **Animated text:** titles/captions on canvas, 19 fonts, 8 text effects
  (shadow, glow, echo, outline, background, neon, glitch) and 12 text
  animations (typewriter, bounce, pop, slide, zoom) applied by letter, word
  or line. Also a photo slideshow mode with cut/fade/slide/push/zoom/wipe
  transitions, and skin swapping to reuse one rig for many designs.
- **Import:** PNG, JPG, GIF (GIFs split into frames), PSD and PSB.
- **Export:** MP4, animated GIF, PNG sequence, **sprite sheet and atlas
  strip, Lottie, and a JSON runtime** "for game engines and apps," project
  files for backup/transfer, output scale 25%–200%.
- **Projects** stay on device and save automatically.

---

## 5. `com.animate_app.app` — not verifiable

No indexed copy of this listing could be found on 2026-12-01: not on
AppBrain, AppAgg, APK mirrors, or general web search, and the Play page
would not load through the research tools. The app name, developer, price
model and feature set are therefore **unknown**, and nothing is claimed
here. (Search results for similar names — Denali Digital's "Animate: AI
Dance Video Maker," Prayas Technologies' "Animate – Learn 2D Animation,"
Stenson's removed "Animate em!" — are *different packages* and were
excluded deliberately.) Completing this entry needs a live read of the Play
page, e.g. on Steven's tablet.

---

## Synthesis — Patterns relevant to FoggerZ

FoggerZ's model, for comparison: a **radial ring timeline** wrapped around
the canvas (tap a slot to jump, drag on the ring to scrub, ALL RINGS shows
every ring), an **exposure-sheet** timing model underneath (cels have
holds/spans; scene-wide frame insert/remove; hold patterns, recipes,
variations and morphs in the TIMING panel), layers with visibility/opacity/
duplicate/delete, an Onion Skin Studio with depth/ghost/tint and five
presets, a CPU brush path plus Brush Engine V2 radius continuity, and
MP4/GIF/PNG export plus the `.foggerz` project format. None of the five
reference apps uses a radial timeline — all four documented ones use a
linear strip or dopesheet — so the ring stays FoggerZ's differentiator;
what transfers is the *interaction vocabulary* on and around the timeline.

**Established patterns FoggerZ should adopt natively:**

1. **Per-frame duration as a first-class, visible value.** RetroPixel
   ("frames with their own duration"), Pixsama ("give it a duration"),
   Rigster's flipbook ("per-frame timing"). FoggerZ already stores holds;
   the gap is presentation — show the hold count on the ring slot itself
   and let a drag on the slot's edge stretch/shrink it (the interaction
   Steven specified from the Callipeg-style video). The reference apps
   confirm duration-per-frame is the expected mental model.
2. **Linked cels.** Both pixel editors have them: one drawing shared
   across frames instead of copies. In FoggerZ's sparse-cel model this is
   a cel referenced by multiple frame positions — it fits the exposure
   sheet naturally and kills duplicate-drawing drift.
3. **Named frame-range tags with direction and range-restricted
   playback.** RetroPixel tags carry forward/reverse/ping-pong; Pixsama
   tags name ranges ("walk / idle / attack") and play back just that
   range. FoggerZ has loop in/out points and playback-range dimming
   already; tags are the named, persistent version of that — and they map
   cleanly onto FoggerZ's existing phrases/scores in the timing suite.
4. **Layer drag-to-reorder, stated as a drag.** RetroPixel is explicit:
   "groups, drag to reorder." FoggerZ reorders via swap calls today.
   The solved pattern is a long-press lift + slide with a live gap
   preview; upstream ProCraft's new `row_drag` module (pulled in sync #1)
   is prior art in the same repo. Groups, blend modes, clipping masks
   and alpha lock (RetroPixel) are the layer-feature ceiling to aim at.
5. **Movable / dockable / foldable panels.** Pixsama's whole workspace
   pitch — panels that float, dock, resize, fold away, and a layout that
   flips left-handed — is exactly Steven's open request that FoggerZ's
   buttons be repositionable. RetroPixel's layer panel "docks to any
   side or floats" says the same. Adopt: Glass Horizon panels and orb
   clusters get drag-to-move with dock snap, positions persisted.
6. **Everything-undoable, with a memory budget.** RetroPixel undoes
   layers, frames, palette and selection, storing region diffs under a
   budget. FoggerZ's undo currently covers strokes and fills only, and
   its pixel stack is unbounded (audit W4/W10). The reference pattern
   validates closing both: structural edits into the undo stack, diffs
   instead of full snapshots, a byte cap.
7. **Autosave + crash recovery as a stated feature.** Both pixel editors
   advertise it; FoggerZ shipped autosave in the build-out (M1) — the
   reference apps confirm it is table stakes, and RetroPixel adds
   "recent projects with previews" (thumbnails in the gallery), which
   FoggerZ's gallery does not yet do.
8. **Aseprite (.ase/.aseprite) round-trip as the interop format.**
   Pixsama Pro and RetroPixel both import/export it with layers, frames,
   tags and linked cels intact. FoggerZ's `.foggerz` stays the native
   format, but .aseprite is the established bridge to desktop pipelines —
   the highest-leverage export addition after the current MP4/GIF/PNG.
   Sprite sheet + PNG sequence + APNG (RetroPixel) and export limited to
   one tag are the companion pieces.
9. **Dopesheet thinking for multi-object timing.** Rigster's "one track
   per object" dopesheet with a curve editor is the keyframe-side
   counterpart to FoggerZ's exposure sheet. FoggerZ does not need bones
   or IK, but Rigster's *switch layers* (several images on one layer,
   state tapped on the timeline) and its pose-dial control bone are the
   same idea as FoggerZ's hold patterns: a small set of named states,
   placed on the timeline by tapping. If FoggerZ ever adds keyframed
   layer properties (opacity, transform), the dopesheet + curve editor
   is the proven mobile form — presented as a panel, not a replacement
   for the ring.
10. **Preview-before-commit drawing aids.** Pixsama's two-step curves
    and shape snap ("check the preview before committing it") match
    FoggerZ's known gap: shape tools commit on release with no live
    preview. The reference flow — drag, see the ghost, release to
    commit — is the fix pattern.
11. **Pressure mapping stated simply.** RetroPixel: "stylus pressure
    drives size and opacity" — FoggerZ has pressureToSize /
    pressureToOpacity in its brush model; the reference apps treat this
    as a headline feature, worth surfacing in the brush item stats
    FoggerZ already renders.

**What not to copy:** subscriptions. Every documented app here monetises
with a **one-time** Pro unlock (Pixsama, RetroPixel) or one-time-or-
subscription (Rigster) on top of a genuinely usable free tier — none gates
core drawing tools. That aligns with FoggerZ's $0 / Steven-owned direction
and is worth keeping as the line.

**Open items:** AnMotion's full feature list and the identity of
`com.animate_app.app` both need a live Play-page read; AnMotion matters
most, because its "frame-by-frame **and keyframe**" hybrid is the closest
stated model to where FoggerZ's timing suite is heading.

## Survey addendum — the two listings read on-device (2026-12-01)

**AnMotion: 2D Animation Maker** (`com.anmotion.app`, MVPFCTRY LC, free +
one-time $9.99 premium, 100+ downloads, v1.0.3): frame-by-frame timeline
with **drag-and-drop frame reorder**; layers with add/duplicate/**merge**/
lock/reorder; onion skin with adjustable transparency and frame count;
starter **templates** (walk cycle, jump, explosion); symmetry mirroring;
paint-bucket **tolerance** control; GIF/MP4 export. AI extras (pose maker,
colorizer, image-to-video) are its differentiator — not a FoggerZ direction.

**Animate** (`com.animate_app.app`, MobileDev05, free with ads, 10+
downloads, released 2026-11-30): 17 pressure brushes + a **custom brush
maker** (spacing, scatter, roundness, pressure), taper/fade, **hold at
stroke end to snap** into line/circle/shape; multi-track timeline with
frame holds and drag-to-reorder; **keyframes with easing** (move/scale/
rotate); **audio track** — add music/sound and time animation to it;
range playback, loop/ping-pong/once, 8–30 fps; layers with groups, blend
modes (Multiply/Screen/Add/Overlay), effects, **alpha lock**, and
**fill-reference tracks** (line art on one track, colour on others);
per-project palettes + hex entry; autosave; exports MP4/GIF/PNG/sequence/
sprite sheet incl. 1:1 and 9:16.

### New adopt candidates from these two
- **Hold-to-snap shapes** at stroke end (FoggerZ has shape tools; the
  hold gesture is the solved interaction).
- **Layer merge + lock** (Layers panel has neither yet).
- **Fill-reference layer role** and **alpha lock** — shading inside line
  art without new pixels outside it; pairs with the Light Sphere pass.
- **Audio timing track** — timing to sound; FoggerZ has no audio yet.
  Larger feature; Steven's call before any build.
- **Keyframe transform tracks with easing** — larger feature; the
  dopesheet pattern from Rigster points the same way.
- **Starter templates** (walk cycle etc.) as sample projects.
