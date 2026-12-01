# JULES.md — Working brief for Google Jules (and any agent joining FoggerZ)

**Owner: Steven Owens (artistso / soquarky). He is the final word.**
Atlas (Steven's Muse) coordinates, reviews every PR, and deploys.
Jules works by pull request only — nothing merges without Atlas's review,
and merging never auto-deploys anything.

Read first, in this order:

1. `AGENTS.md` — repo guardrails. Non-negotiable; they exist because this
   app was regressed once by an agent merging a generic shell over the
   real interface.
2. `MASTER_AGENT_DIRECTIVE.md` — the ecosystem directive, adapted to this
   repo's real facts.
3. `README.md` — repo map and current status.
4. `docs/GLASS-HORIZON-SPEC.md` — the interface spec of record.
5. `UPSTREAM-SYNC.md` — how the ProCraft base tracks upstream.
6. `LIGHT-SPHERE.md` — Steven's light-sphere work and its engine design.
7. `docs/FEATURE-REFERENCES.md` — interaction patterns Steven wants,
   including the timeline drag-and-drop spec.

## What this project is

FoggerZ is Steven's InkFrame animation studio rebuilt natively: his Glass
Horizon interface (orb fans, colour pucks, radial ring timeline) in
Kotlin/Jetpack Compose over an OpenGL ES paint engine, grown alongside the
ProCraft Rust/Kotlin codebase in `android/` + `crates/`. Two codebases,
one repo — never confuse them, never import one app's packages from the
other (the Gradle gates enforce this; see `AGENTS.md` §3).

Design language is Steven's, not stock Android: Glass Horizon themes
(Rose/Blue/Graphite), controls in puck form, colours presented as value
sets from his colour science (deep · shade · mid · high · bloom). Do not
introduce Material boilerplate chrome, new design languages, or
AI-generic labels. If a UI name is needed and Steven's lexicon doesn't
have one, leave the functional name and flag it in your PR — Steven names
things himself.

## Where work stands (2026-12-01)

- Active branch: `atlas/foggerz-p1-radial-apk` (PR #2). Branch from it;
  open your PRs against it.
- The Glass Horizon shell is live and complete through: autosave, radial
  timing suite (recipes/variations/morphs/phrases/scores), Brush Engine V2
  radius guard, session report exporter, canvas shapes, puck controls,
  brush items, colour science ramps, board iconography, Light Sphere
  control + shading pass (engine-side, tested).
- **Open defect — do not guess at it:** a drawn stroke registers in the
  document but can vanish from the presentation. It is instrumented
  (per-stroke pixel probes in the session report) and waiting on
  on-device data. Do not ship speculative fixes for the pen.
- Upstream sync #1 (see `UPSTREAM-SYNC.md`) is 77/90 files landed; the 13
  remaining files are listed in Task 1 below.

## How to work here

- **Branches:** `jules/<short-task-name>` from `atlas/foggerz-p1-radial-apk`.
- **Commits:** atomic — engine/backend separate from UI, per `AGENTS.md` §4.
  Dependency locks (Gradle 8.9, AGP 8.5.2, Kotlin 2.0.0, Compose BOM
  2024.06.00) do not move without Steven's instruction.
- **Before claiming done, run and report:**
  1. `./gradlew verifyFoggerzArchitecture`
  2. `./gradlew testDebugUnitTest` (all modules)
  3. `./gradlew :app:assembleDebug`
  Report test counts and exit codes honestly, and what you did *not*
  verify. A compile is not a device verification.
- **PR description:** what changed, why, verification results, and a
  `## Notes for Atlas` section for anything Steven needs to decide
  (names, design calls, scope questions). That section is the handoff —
  there is no direct Jules↔Atlas channel.
- **Never:** WebView (`android.webkit.*`), ProCraft-app imports in Foggerz
  modules, placeholder stubs, disabling the gates or the launch test,
  renaming Steven's UI vocabulary, or touching the ProCraft base outside
  an upstream-sync task.

## Reference repos (read-only unless a task says otherwise)

- `artcraft-android/procraft` — upstream. The engine foundation; sync
  source for `crates/` + `android/` (see `UPSTREAM-SYNC.md` for scope).
- `artistso/inkframesv5` — Steven's original InkFrame web app. The
  authoritative feature source: `PORT_MAP.md` maps every web subsystem to
  its native port. Port natively — never WebView, never copy JS.
- `artistso/Artistso` — Steven's website repo; not part of FoggerZ work.
- Steven's other GitHub work lives under `artistso` (drawing apps
  socreate/inkframe family, research repos). Context only.

Feature references from current Google Play animation apps (what the
market has already solved — timeline interactions especially) are being
compiled into `docs/FEATURE-REFERENCES.md`. Check it before designing
interactions; adopt established patterns natively rather than inventing
new gestures.

## Task queue (scoped, in order)

### Task 1 — DONE 2026-12-01: upstream sync #1 completed (13 oversized files)
Replace these files with their `artcraft-android/procraft` **main**
versions as of 2026-11-30, byte-identical, one commit, nothing else in
the commit:
`crates/core/src/{brush_library,hooks,lib,plugin_brushes,project,scene3d,tests,touch}.rs`,
`crates/engine/src/stroke.rs`, `crates/gpu/src/{canvas,scene}.rs`,
`crates/gpu/tests/canvas.rs`,
`android/app/src/main/java/io/github/artcraftandroid/procraft/canvas/CanvasViewModel.kt`.
Completed by Atlas: full-tree diff of the branch against the upstream
snapshot is empty for `crates/` + `android/`; see the push-completion
note in `UPSTREAM-SYNC.md`. Do not redo this task.

### Task 2 — Timeline drag-and-drop (see docs/FEATURE-REFERENCES.md)
Implement the established timeline interactions natively in the Glass
Horizon shell: cel slide along the track, exposure-edge stretch with live
readout, layer-row reorder. Model facts and interaction spec are in
`docs/FEATURE-REFERENCES.md`. The document model is exposure-sheet
(scene-wide frames): `TimelineOps.withExposure`, `StudioState.moveCel`,
`swapLayers` already exist — build the gesture layer on them, keep the
radial ring as the primary timeline surface, and add unit tests for any
new model operation you introduce.

### Task 3 — Phrase/score builder UI
`RadialPhrases` and `RadialScore` (core-model) are ported and tested but
have no panel UI. Build the builder into the TIMING panel following the
existing recipe/variation/morph patterns (puck chips, GlassCard, no new
design language). Flag the panel's section names in your PR notes —
Steven may rename them.

### Task 4 — Icon density assets
From `app/src/main/res/mipmap-xxxhdpi/ic_launcher_foreground.png` and the
legacy master in the repo, generate the missing legacy + round launcher
PNGs for mdpi/hdpi/xhdpi/xxhdpi and the Play Store 512px icon
(`app/src/main/ic_launcher-playstore.png`), matching the adaptive icon
already on this branch. Binary assets are fine in your PR.
