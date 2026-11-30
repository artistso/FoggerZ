# MASTER AGENT DIRECTIVE — artistso Ecosystem (Foggerz adaptation)

Author / Owner: Steven Owens (@soquarky, artistso.com)
Target agents: Google Jules, Muse, Atlas, and all automated repository workers
Purpose: eliminate AI coding regressions, protect the InkFrame UI layer,
and standardize how agents work across Steven's repositories.

This is Steven's ecosystem master directive **adapted to Foggerz as it
actually stands**. Where the source document assumed names or a layout
that this repo does not have, the real facts win — the adaptations are
listed in §7. For day-to-day work in this repo, `AGENTS.md` is the
operative guardrail file; this document is the source of truth behind it.

## 1. Core philosophy

1. **Zero-fluff, organic utility.** Every repository, README, and package
   is structured for pure technical utility and organic discoverability.
   No clickbait, hype, or marketing filler.
2. **Preserve repository history.** Never delete repositories or recreate
   accounts to reset stats. Archive outdated work instead.
3. **Zero-cost ($0) infrastructure.** On-device execution, static hosting,
   GitHub Actions/Releases. No paid backend overhead.
4. **Separation of concerns.** Forked/upstream engines stay isolated from
   custom UI layers; commits stay atomic so regressions trace immediately.
5. **Referee honesty.** Label what is established vs new vs
   model-dependent vs conjecture. Never inflate a claim; fix errors
   directly rather than only flagging them.

## 2. Repository naming & README standards (ecosystem)

- Repository slugs: lowercase kebab-case with context
  (`quadrature-time`, `ink-mind`, `foggerz`).
- GitHub description: one crisp factual sentence — what it does, its
  primary stack, the problem it solves.
- GitHub topics: 5–10 lowercase tags.
- Every README carries: title + one-line summary; architecture overview
  (frontend vs backend); installation / quick start with copy-pasteable
  commands or a direct artifact link; verification & tests; a link back
  to the corresponding page on artistso.com.
- The profile hub (artistso/artistso) categorizes active repos into
  families: Android & stylus software; theoretical physics & mathematics;
  web apps, engines & games.

## 3. Foggerz architecture (the real one)

This repo pairs Steven's **InkFrame** frontend with the **ProCraft**
codebase as foundation — but the module split is the one that exists,
not a template:

- **Foggerz app (product):** applicationId `com.foggerz.studio`.
  `:app` (MainActivity entry glue) → `:feature-canvas` (Glass Horizon
  studio: `StudioScreen`, `CanvasView`, `StudioState`) +
  `:feature-timeline` + `:feature-layers` → `:engine-gl` (PaintEngine,
  Compositor, BrushRenderer, CpuBrush, StrokeProcessor) →
  `:core-model` (document model, TimelineOps, RadialPatterns,
  OnionSkinStudio) → `:core-common` (math, UndoStack, FloodFill).
  Dependencies flow downward only.
- **ProCraft app (separate project in the same repo):** `android/` +
  `crates/`, applicationId `io.github.artcraftandroid.procraft`, its own
  Gradle build and CI. It is never the Foggerz app's UI.
- **InkFrame is the sole primary UI and visual theme of the Foggerz
  app**: the Glass Horizon shell — themed glass backdrop, radial ring
  timeline, edge orbs (TOOLS / LINE / COLOR / FX / ACTIONS / THEMES),
  Brush Lab, TIMING panel, layers panel, deck. Its design tokens come
  from Steven's inkframesv5 sources.

## 4. Anti-regression rules

When resolving build errors, agents are prohibited from:

1. Reverting `AndroidManifest.xml` — the MAIN/LAUNCHER entry must always
   be `com.foggerz.studio.MainActivity`, which mounts the Glass Horizon
   root (`StudioScreen`).
2. Deleting, commenting out, or bypassing InkFrame/Glass Horizon
   composables, themes, or canvas/pen handlers to make a build pass.
3. Importing upstream app UI into Foggerz sources — concretely, any
   `io.github.artcraftandroid.*` import in a Foggerz module.
4. Introducing a WebView (`android.webkit.*`) — InkFrame ports are
   native Kotlin/Compose.
5. Mixing R namespaces — resources resolve to `com.foggerz.studio`.
6. Replacing working hooks with hardcoded dummy stubs.
7. Deleting, commenting out, or disabling the verification gates
   (`verifyFoggerzManifest`, `verifyFoggerzSourceImports`,
   `verifyFoggerzArchitecture`) or the launch smoke test
   (`InkFrameLaunchTest`).

## 5. Verification workflow (required before "done")

In order:

1. `./gradlew verifyFoggerzArchitecture` — merged-manifest gate +
   source-import gate. Both also run automatically inside
   `assembleDebug`/`assembleRelease`, so CI enforces them on every APK
   build with no workflow changes.
2. `./gradlew testDebugUnitTest` — all module unit tests pass.
3. `./gradlew :app:assembleDebug` — exit 0.
4. Launch smoke test (device/emulator):
   `./gradlew :app:connectedDebugAndroidTest` — `InkFrameLaunchTest`
   asserts the testTags `glass_horizon_root` and
   `glass_horizon_workspace` are displayed after booting the real
   launcher activity.

Dependency locks (do not upgrade without Steven's explicit instruction):
Gradle 8.9, AGP 8.5.2, Kotlin 2.0.0, Compose BOM 2024.06.00.
Commits: atomic; engine changes and UI changes in separate commits.

## 6. CI/CD notes

- Foggerz APK: the repo's own workflow `foggerz-app.yml` (Actions →
  "Foggerz App (Android APK)") runs unit tests and builds
  `foggerz-debug-apk`. Because the §5 gates are wired into
  `assembleDebug`, every CI build is gate-checked.
- Ecosystem direction (not yet implemented): centralize reusable
  workflows in an `artistso/.github` repo — Android APK release, PyPI
  trusted publishing, REVTeX compilation, web demo deployment. That is
  separate work in a separate repo; do not create it from a Foggerz task.

## 7. Adaptations from the source document

The directive Steven handed over was drafted against an assumed layout.
These corrections were applied so the guardrails match this repo:

| Source document | Foggerz reality |
|---|---|
| Package `com.artistso.foggerz` | `com.foggerz.studio` (namespace + applicationId) |
| Modules `:core-engine` / `:ui-inkframe` | Do not exist. Real modules: `:app`, `:core-common`, `:core-model`, `:engine-gl`, `:feature-canvas`, `:feature-timeline`, `:feature-layers`. Boundaries are enforced by the import gate instead of a rename. |
| testTags `inkframe_root` / `inkframe_workspace` | `glass_horizon_root` / `glass_horizon_workspace` — named for the actual UI (Glass Horizon) |
| Robolectric JVM smoke test in `testDebugUnitTest` | Instrumented `androidTest` instead: the studio hosts a GLSurfaceView, which Robolectric shadows do not faithfully reproduce, and a JVM launch failure would block the APK pipeline. Same assertion, honest runner. |
| Gates `verifyInkFrameManifest` / `verifyInkFrameSourceImports` / `verifyInkFrameArchitecture` | Renamed `verifyFoggerzManifest` / `verifyFoggerzSourceImports` / `verifyFoggerzArchitecture`; checks adapted — required: applicationId, `MainActivity`, MAIN, LAUNCHER; forbidden: the ProCraft app package in the merged manifest, and `io.github.artcraftandroid.*` / `android.webkit.*` imports in sources (the PDF's procraft `.ui/.theme/.widget` import patterns do not exist in this codebase). |
| Reusable workflows in `artistso/.github` | Not created here (different repo). Foggerz's own workflow already builds the APK; the gates ride inside `assembleDebug`. Recorded in §6 as ecosystem direction. |
| Theme/name checks ("InkFrame" string in merged manifest) | Dropped — the merged manifest contains no such string in this app; the gate checks the launcher activity and package instead, which is what actually regressed. |

*End of directive. When in doubt: keep InkFrame on top, keep the engine
honest, verify before you claim, and ask Steven.*
