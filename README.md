# Foggerz

### Paint in the fog. Animate in the clear.

**Foggerz is a 2D animation studio for Android tablets**, built by Steven Owens
([@soquarky](https://github.com/artistso)). It is the native merger of two of
his projects: the **InkFrame** interface — the Glass Horizon orb-and-ring UI
from his web studio — rebuilt in Kotlin/Jetpack Compose on top of a GPU paint
engine, with the **ProCraft** codebase (Rust engine, `android/` + `crates/`)
living in the same repo as its foundation and reference.

No subscriptions, no ads, no accounts, no data collection. Your art stays on
your device.

---

## 🧭 What's going on in this repo

If you just landed here, this is the map:

- **The Foggerz app (repo root) is the active product.** Modules `:app`,
  `:core-common`, `:core-model`, `:engine-gl`, `:feature-canvas`,
  `:feature-timeline`, `:feature-layers`. This is what the APK below installs
  (applicationId `com.foggerz.studio`).
- **The ProCraft app (`android/` + `crates/`) is a separate Gradle/Rust
  project** that ships in the same repo. It is *not* what the Foggerz APK
  builds. Two codebases, one roof — see *Architecture* below.
- **Current work lives on the branch `atlas/foggerz-p1-radial-apk` (PR #2)**
  until it merges to `main`: the Glass Horizon interface, the radial ring
  timeline, and the InkFrame feature ports all landed there first.
- **Status (2026-12-02):** FoggerZ draws, animates, and ships. The canvas
  runs on a CPU paint engine (the GL presentation path was replaced after
  its probes contradicted each other; strokes now persist, verified on
  device). Glass Horizon throughout: themed glass backdrop, radial ring
  timeline with cel drag-move and radial exposure stretch, orb fans
  (TOOLS / LINE / COLOR / FX / ACTIONS / THEMES — device-verified, with
  tap telemetry in the session report), a multi-track exposure sheet with
  drag, stretch, cross-layer transfer and linked cels, Brush Lab with
  brush items in puck / card / belt views, onion-skin studio, colour
  science ramps, the Light Sphere control, motion-blur playback, ping-pong
  and loop playback, layer lock and merge-down, autosave with session
  restore, save/load (`.foggerz`), MP4/GIF/PNG export, and the radial
  timing suite (recipes, variations, morphs, and a phrase builder that
  chains recipes into one rhythm; the recipe library persists across
  sessions). The ProCraft base tracks upstream (see `UPSTREAM-SYNC.md`).
  The full app type-checks clean and **402 JVM unit tests pass**. A signed
  release pipeline (`Foggerz Release (published APK)`) dry-runs green; the
  v0.1.0 draft release follows once the signing secrets are in place.

## 🚀 Get the APK

CI builds the app in GitHub Actions (workflow **Foggerz App (Android APK)**):

1. Open the **Actions** tab → **Foggerz App (Android APK)**.
2. Pick the latest successful run → download the **`foggerz-debug-apk`**
   artifact.
3. Install on any Android 8+ device (debug-signed, sideload-friendly).

## 🖐️ The interface — Glass Horizon

InkFrame's interface, native. A glass panel holds the canvas; everything
else orbits it:

> **Design provenance.** Glass Horizon is Steven's own original theme — the
> name came to him directly. He built the colour pulls and camera effects on
> Christopher Nolan's and Steven Spielberg's cinematic themes, and created
> the puck UI himself: "so organic and new." His stated mistake was
> sequencing — he built it first as HTML/TypeScript for the web, then tried
> converting to Kotlin before AI platforms could assist with that kind of
> conversion: "doing the impossible that is now easy today." The native
> Kotlin implementation in this repo is the correction of that sequencing:
> same design, native code.

- **Radial ring timeline** — frames live on rings around the canvas
  (geometry ported from InkFrame's `radial-timeline.js`). Tap a slot to
  jump, drag to scrub, **ALL RINGS** shows every ring, PLAY runs the loop.
- **TOOLS** (left orb) — brushes, brush library, eyedropper, bucket fill.
- **LINE** (left orb) — freehand pen, or line / rectangle / ellipse shapes
  committed through the stroke engine.
- **COLOR** (right orb) — Steven's colour composition: pucks on a golden-angle (Fibonacci) spiral at the centre of the stage — concept colours first, then recents — with a CUSTOM puck opening the precise HSV panel.
- **FX** (right orb) — Onion Skin Studio: depth, ghost opacity, tint, and
  the five presets (Clean, Inbetween, Rough, Arc, Layer), plus the
  transparency checkerboard toggle.
- **ACTIONS** (right orb) — undo / redo, open, save, export, new, fit, 100%.
- **THEMES** (right orb) — Rose (the InkFrame default), Blue, Graphite;
  the choice persists across launches.
- **Brush Lab** (top tab) — size, min size, opacity, flow, hardness,
  spacing, stabilization, pressure response — live while you draw.
- **TIMING** (top bar) — FPS, hold patterns from the animation tradition
  (Ones, Twos, Threes, Snap, Ease In, Ease Out — applied to the active
  layer's exposure spans), loop in/out points.
- **Bottom bar** — STUDIO deck (brush / frame / layers / timing status),
  GALLERY, frame readout, LAYERS panel, and REPORT (copies a one-line
  session summary).

Opening a project sweeps the Gemini shine — a blue-violet-rose light —
across the glass. A small ceremony for starting work.

## 🖌️ The engine

- **OpenGL ES 3.0 compositor**: per-cel GPU surfaces, blend modes, onion
  ghosts, checkerboard presentation with pan / zoom / rotate.
- **Strokes**: stylus samples are smoothed and resampled by arc length into
  evenly spaced dabs by the stroke processor, then rasterized into the
  cel's pixels and uploaded — every stroke is one undoable command.
- **Flood fill** with tolerance, **eyedropper** colour sampling, and a
  `.foggerz` project format (zip of JSON + cel images) with a version gate.
- Pure logic (document model, timeline ops, radial patterns, onion
  planner, flood fill, encoders) is JVM-tested without an emulator.

## 🧱 Architecture

```
:app              Android application, MainActivity
:core-common      Pure-Kotlin math (Vec2, lerp, Catmull-Rom), UndoStack,
                  flood fill, GIF/LZW encoding, canvas-shape + brush math
:core-model       Document model: Project, Scene, Layer, Cel, Brush,
                  RgbaColor — plus TimelineOps (cel moves, exposure),
                  RadialPatterns (exposure rhythms + timing history),
                  OnionSkinStudio presets
:engine-gl        OpenGL ES paint engine: GlSurface, Compositor,
                  BrushRenderer, CpuBrush, StrokeProcessor, PaintEngine
:feature-canvas   The studio: StudioScreen (Glass Horizon shell),
                  CanvasView (GL host + touch), StudioState, radial ring,
                  orb fans + panels, Gemini shine
:feature-timeline Radial timing state (patterns, history)
:feature-layers   Layer-panel extraction (in progress)
```

Dependencies flow downward only: features → engine → model → common.

The **ProCraft** project (`android/`, `crates/`, `desktop/`) is the Rust
engine codebase Foggerz grew alongside — its own Gradle build, its own CI
(`ci.yml` / `release.yml`). The Foggerz workflow is `foggerz-app.yml`.

## 🛠 Build it yourself

Requires JDK 17 and an Android SDK (API 34):

```bash
./gradlew :app:assembleDebug      # build a debug APK
./gradlew testDebugUnitTest       # JVM unit tests (no device needed)
./gradlew installDebug            # install on a connected device/emulator
```

Release builds sign from `keystore.properties` or the `FOGGERZ_*`
environment variables and fall back to the debug key when neither is set.

## 🛡️ Privacy — the whole policy

- **No subscriptions. No ads. No accounts.**
- **No data collection. No data retention.**
- **Offline first.** Your art never leaves your device unless you export it.

## 📜 Provenance & licensing

- **InkFrame** is Steven Owens's own work; its interface and feature set
  are ported here natively (no WebView, no HTML).
- **ProCraft's** own code is original, **MIT OR Apache-2.0** (see
  `ATTRIBUTION.md`). Its stock brushes are clean-room: settings modelled on
  familiar defaults with every value offset, all shapes and grains drawn in
  code. It includes a Rust port of the MyPaint engine (ISC) and a reader
  for Krita preset/bundle formats — no Procreate code, no GPL code.
- Foggerz keeps the attribution and NOTICE files of everything it builds on.

## 🗺️ Roadmap

- Brush Engine V2 — the full parameter engine from InkFrame's web build
  (5,855 LOC) ported behind the Brush Lab panel.
- Workspaces and the tablet command deck as native surfaces.
- Autosave + crash-recovery snapshots.
- Merge PR #2 to `main`; production signing; Play Store listing.

---

*Foggerz is built by Steven Owens (artistso / soquarky), with Atlas.
Paint in the fog. Animate in the clear.*
