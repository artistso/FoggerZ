# FoggerZ — Agent Brief for Google Gemini Pro

You are joining an active project as a second engineering agent. The owner is
**Steven Michael Allen Owens** (GitHub: `artistso`). He is the final word on
everything. Another agent (Atlas) is also working this repo; coordinate
through the repo itself — commits, this file, and `UPSTREAM-SYNC.md` /
`MASTER_AGENT_DIRECTIVE.md` — not by assuming what the other agent did.

## What FoggerZ is

A native Android frame-by-frame animation studio (Kotlin + Jetpack Compose),
built from Steven's original InkFrame web app, ported natively — no WebView,
no HTML. Its UI is Steven's own design language, **Glass Horizon**: a radial
Fibonacci timeline ring around the canvas, colourised "puck" controls that
fan out from edge orbs in a 5 + 8 Fibonacci arrangement, glass panels, and
his concept palette (deep magenta #880057, shadow magenta #BB0037, rose
quartz #F7CAC9, blush white #FFF0F3, deep violet #1A001A). A CPU paint engine
(cels are pixel arrays) drives the canvas. There is also a bundled ProCraft
codebase (Rust crates + a separate Android app under `android/`) used as an
engine reference/base — the FoggerZ app itself is the root Gradle project.

## Repo coordinates

- Repo: `artistso/FoggerZ`
- Work branch: `atlas/foggerz-p1-radial-apk` (PR #2, open against `main`).
  **Do not merge PR #2 until Steven says so.** Do not work on `main` directly.
- Compiler of record: GitHub Actions workflow **"Foggerz App (Android APK)"**
  (`.github/workflows/foggerz-app.yml`) — run it on the work branch after
  pushing; it runs unit tests + assembles the debug APK. Local Gradle
  dependency downloads are unreliable in some environments; CI is truth.
- Read `AGENTS.md` and `MASTER_AGENT_DIRECTIVE.md` in the repo root before
  touching code. They are binding house rules. Key ones:
  - The launcher stays `com.foggerz.studio.MainActivity` → `StudioScreen`
    (Glass Horizon). Never resurrect a different UI shell.
  - Never import `io.github.artcraftandroid.*` (the ProCraft app) from
    FoggerZ modules; never import `android.webkit.*`.
  - Gradle gates (`verifyFoggerzManifest`, `verifyFoggerzSourceImports`,
    `verifyFoggerzArchitecture`) run in CI — do not disable them.
  - Do not delete features to make problems go away; fix or replace in place.

## Verified state (device-tested by Steven, Galaxy Tab S10 Plus)

Working, confirmed on device through CI run #22 (2026-12-01):
- **Drawing works.** CPU engine: strokes persist, accumulate, survive frame
  switches, app switches, save/load. (A previous GL presentation path failed
  for weeks and was replaced wholesale — do not reintroduce GL compositing
  for the canvas. `engine-gl` classes remain compiled but bypassed.)
- Pinch / zoom / rotate: fluid, with fling inertia and snap-to-fit.
- Playback: vsync-driven; LOOP works; timing patterns (Ones/Twos/Threes/
  Ease/Snap), recipes, morphs all apply.
- Multi-track sheet strip (FRAMES puck, bottom bar): cel blocks render with
  exposure spans; session logs prove cel moves and exposure sets have fired
  from it on device.
- Layers: add/duplicate/delete/opacity/lock, merge-down (CPU flatten).
- Colour: HSV panel, concept colour-science ramps, centre colour spiral,
  Light Sphere control (preview only; the composition bake is not built).
- Autosave + session restore; `.foggerz` project package save/load; PNG /
  GIF / MP4 export paths exist.
- 398 unit tests pass; full-app type-check is clean.

## OPEN DEFECTS — Steven's report on run #22 (2026-12-01), priority order

1. **The orb fans do not fan out, and fan kids do not respond.**
   Steven: "the brush picks from the fan don't work and most everything
   doesn't actually fan out." The fan (`OrbFan` in
   `feature-canvas/.../GlassHorizon.kt`) was just rewritten: it is now a
   full-stage `BoxWithConstraints` overlay anchored at each orb's centre,
   kids on two arcs (radii 98.dp / 156.dp, pucks 46/50.dp), called from
   `StudioScreen.kt` for TOOLS / LINE / ACTIONS / THEMES with
   `anchorNudgeY` of −40 / +40 / +34 / +102 dp. On device it still does not
   present or respond correctly. Hypotheses to test, in order:
   - Hit-testing: kids are positioned with `Modifier.offset` inside the
     overlay; the stage `Box` in `StudioScreen` carries a `pointerInput`
     in `PointerEventPass.Initial` (the radial-ring tap/scrub/drag handler)
     — check whether it or the `AndroidView` (CanvasView) is swallowing or
     misrouting touches meant for fan kids, especially pucks that land over
     the canvas or near ring slots (hit radius 26.dp).
   - Z-order / placement: verify the fan actually composes where expected
     for each orb (anchor math: left orbs x = 30.dp; right orbs
     x = maxWidth − 30.dp; the orb columns are `Alignment.CenterStart` /
     `CenterEnd` with 54.dp orbs).
   - The fan state: `expandedOrb` in `StudioScreen` toggles on orb tap;
     check the orb buttons themselves receive their taps (in the user's
     video several right-edge orb taps appeared to do nothing).
   Success looks like: tap TOOLS → 9 pucks (6 brushes + LIBRARY/PICK/FILL)
   spread on two visible arcs; tapping a brush puck selects that brush and
   closes the fan; same for LINE (shape modes), ACTIONS, THEMES.
2. **Drag-and-drop "doesn't work" (user-level report).** Session logs from
   earlier builds prove `moveCelOnLayer` / `setExposureOnLayer` fired from
   sheet drags, and ring drag handlers exist (tangential = move cel,
   radial = stretch). But Steven's overall report is that nothing feels
   drag-and-droppable. Audit the gesture layer end-to-end for conflicts:
   the ring `pointerInput` (Initial pass) vs `CanvasView` touch arbitration
   vs the sheet's `detectDragGestures` / `detectTapGestures` (the sheet's
   long-press link uses a second `pointerInput` on the same block). Make
   the gestures forgiving: bigger grab zones, lower drag thresholds, and
   visible feedback during every drag. Verify each of: ring cel move, ring
   exposure stretch, sheet block move, sheet edge stretch, sheet cross-row
   transfer, layer-row reorder.
3. **Ping-pong playback unverified on device.** `PlaybackOps.nextPingPong`
   is unit-tested (6 tests) and the PING-PONG chip now sits on its own row
   in the TIMING panel (`StudioFans.kt`), but no device session log has yet
   shown "playback: ping-pong on". Confirm the chip is reachable/tappable
   and that playback visibly bounces at the playback-range ends.

## Architecture map (root app)

- `app/` — shell, `MainActivity`, Gradle gates.
- `core-common/` — geometry, flood fill, viewport transform, canvas shape.
- `core-model/` — Project/Scene/Layer/Cel model, TimelineOps, LayerOps,
  PlaybackOps, RadialPatterns + the radial timing suite (recipes,
  variations, morph, phrases, score), Brush model, ColorScience.
- `engine-gl/` — StrokeProcessor, CpuBrush lineage, LightSphere shading.
  (Named for history; the live canvas engine is CPU.)
- `feature-canvas/` — the app proper: `StudioScreen` (layout, orbs, fans,
  ring gestures), `StudioState` (document state + all ops + session report),
  `CanvasView` (plain View; touch arbitration; draws cel bitmaps),
  `CpuPaintEngine` + `CpuComposite` (pixels, undo, flatten, project IO),
  `RadialRing`, `SheetStrip`, `StudioFans` (panels), `GlassHorizon`
  (palette, pucks, OrbFan), `GlassIcons`.
- `feature-timeline/`, `feature-layers/` — supporting modules.

The in-app REPORT (bottom-bar puck) copies a JSON session report: frame
state, per-stroke pixel counts from the CPU probe, and a named event log
(strokes, cel moves, exposure sets, links, merges, pattern applications).
Ask Steven for it when diagnosing — it distinguishes "gesture never fired"
(no event) from "op fired, result wrong".

## Working agreements (Steven's rules — not optional)

- **His words are the labels.** UI text comes from Steven's own lexicon.
  Where a control has no name in his material, flag it for him instead of
  inventing one silently. One known placeholder: the sheet strip's puck
  reads "FRAMES" (Atlas's word, awaiting his replacement).
- **Referee honesty.** Label what is established vs new vs conjectured.
  Never claim a fix works until it is verified — for UI, that means
  Steven's device report or a screen recording, not a green build.
- **APK size is not a constraint.** Steven expects ~1 GB at studio scope
  eventually. Do not optimise for size.
- **No gamification.** Brushes are presented item-like (his direction) but
  there are no achievements or game systems.
- Commits: small, atomic, one subject each. Push to the work branch, run
  the CI workflow, and report run number + result to Steven.
- Steven's standing instruction set for agents is in
  `MASTER_AGENT_DIRECTIVE.md`. Follow it where it does not conflict with
  this brief; this brief is newer and wins on the defect list.

## Queue after the defects (in Steven's priority order)

1. Phrase/score builder UI in the TIMING panel (`RadialPhrases` /
   `RadialScore` are ported and tested; no panel UI yet).
2. Light Sphere composition bake (shading pass exists in `engine-gl`
   `LightSphere.shadeComposite`; Steven decides the form — new layer vs
   per-frame batch — before building).
3. Icon density set (mdpi→xxhdpi legacy + round + 512px Play Store icon)
   from the existing xxxhdpi foreground.
4. Named timeline tags with range playback + direction (from his reference
   survey in `docs/FEATURE-REFERENCES.md`).
5. Label renames — six flagged items await Steven's dictated words
   (BRUSH LAB first). Do not rename unilaterally.

Start with defect 1 (the fans). Steven tests every build on his tablet and
reports back with the REPORT JSON and screen recordings — build for that
loop: small, verifiable changes, honestly labelled.
