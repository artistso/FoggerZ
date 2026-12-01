# FoggerZ — ProCraft upstream sync log

FoggerZ's ProCraft base (`android/` + `crates/`) tracks the public upstream
[artcraft-android/procraft](https://github.com/artcraft-android/procraft),
which publishes new code daily. The Glass Horizon app at the repo root
(`com.foggerz.studio`) is FoggerZ's own and is **never** touched by a sync —
the Gradle architecture gates (`verifyFoggerzArchitecture`) enforce that
boundary.

## Practice

- Baseline: on 2026-11-28 the base was verified byte-identical to upstream
  `main` in every shared directory.
- Each sync: fetch upstream `main`, diff against the last synced snapshot,
  and pull changes that land in `crates/` (the Rust engine) and `android/`
  (the ProCraft base app) — the engine side of the project.
- Skipped by policy: `desktop/` and `ios/` changes (FoggerZ is Android-only),
  and upstream `.github/` (FoggerZ runs its own workflows).
- Every sync is logged here: what was pulled, what was skipped, and why.
- Other ecosystem repos (e.g. Rev's) are reference points only — not code
  sources unless Steven says otherwise.

## Sync #1 — 2026-11-30

Upstream moved substantially in two days: 128 differing paths repo-wide.

**Pulled: 90 files** (71 changed, 19 new), all text, applied over the
Nov 28 baseline (FoggerZ's base had zero local divergence, so the pull is a
clean overwrite; the local tree is byte-identical to upstream `main` for
`crates/` + `android/` after this sync).

- `crates/core` (43 files): brushes and brush library, pressure handling,
  layers, frames/animation, quickshape (+ undo tests), lasso fill, selection,
  device-loss handling, gallery/folders, project model; new `row_drag`
  module; new test suites (artwork size, brush panel, colour fill, idle,
  lasso fill, slow GPU, PSD stroke frames).
- `crates/engine` (3 files): stroke engine rework (230 changed lines in
  `stroke.rs`), quickshape, selection.
- `crates/gpu` (17 files): canvas compositing rework (1,391 changed lines in
  `canvas.rs`), smudge, store, GLES shaders, WGSL shader updates; new
  `float_reads` and `spirv_shapes` modules.
- `android/` (27 files): canvas surface/view-model work (CanvasSurfaceView,
  CanvasViewModel, PadSurfaceView), pen keys, quick actions, system folders;
  new `MainThreadWatch` (+ test); ProCraft's own UI updates (AppRoot, Chrome,
  GalleryScreen, LayersPanel, QuickMenuUi, Theme; new `Cutouts`, `RowDrag`)
  and their tests.

**Mirrored deletion:** `android/app/src/test/.../ui/LayersDropTest.kt`
(removed upstream; superseded by the new RowDrag/SwipeReveal tests).

**Skipped:** all `desktop/` and `ios/` changes (Android-only policy);
upstream root files were unchanged; upstream `.github/` not tracked.

**Verification:** FoggerZ root app is unaffected by construction (separate
modules; the sync touches only `crates/` + `android/`). The ProCraft base is
not compiled by the `foggerz-app.yml` CI (that workflow builds the root
Glass Horizon app). Local tree diffed clean against the upstream snapshot
after the pull.

**Push completion (2026-12-01):** all 90 files are on the PR branch and
verified — a full-tree diff of the branch against this snapshot is empty
for `crates/` and `android/`. The 13 files over the connector's size
limit (155 KB–1.35 MB) went by delete + browser upload (commits 7b2ab59,
4f40d1d, 78eb008, 7067863, b0434e1); the pilot file was verified
byte-identical before the rest followed. `LayersDropTest.kt` deletion
landed as commit fa10fd9. Sync #1 is closed.
