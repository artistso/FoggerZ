# AGENTS.md — Foggerz Repository Guardrails & Architecture Rules

**Read this file before making any edit in this repository.** It exists
because this app has already been regressed once by an agent merging a
generic boilerplate shell over the real interface. These rules are
non-negotiable. Owner: Steven Owens (artistso / soquarky) — he is the
final word on this repo.

## 1. What this repository is

Two Android codebases live in one repo. Do not confuse them:

| | **Foggerz app (the product)** | **ProCraft app (foundation/reference)** |
|---|---|---|
| Location | repo root modules | `android/` + `crates/` (+ `desktop/`) |
| applicationId | `com.foggerz.studio` | `io.github.artcraftandroid.procraft` |
| UI | **Glass Horizon** — InkFrame's interface, native Compose | ProCraft's own UI |
| Build | `./gradlew :app:assembleDebug`, workflow `foggerz-app.yml` | its own Gradle build, `ci.yml` / `release.yml` |

The Foggerz app is Steven's InkFrame studio rebuilt natively: InkFrame's
interface and features (from his `inkframesv5` web app) ported to
Kotlin/Jetpack Compose over an OpenGL ES 3.0 paint engine. The ProCraft
codebase is the engine foundation it grew alongside — original code,
MIT OR Apache-2.0 (see `ATTRIBUTION.md`).

Foggerz modules (dependencies flow downward only — features → engine →
model → common):

```
:app              MainActivity (com.foggerz.studio) — thin entry point
:feature-canvas   The studio: StudioScreen (Glass Horizon shell),
                  CanvasView, StudioState, radial ring, orb fans/panels
:feature-timeline Radial timing state
:feature-layers   Layer panel (extraction in progress)
:engine-gl        PaintEngine, Compositor, GlSurface, BrushRenderer,
                  CpuBrush, StrokeProcessor
:core-model       Project/Scene/Layer/Cel model, TimelineOps,
                  RadialPatterns, OnionSkinStudio
:core-common      Math, UndoStack, FloodFill, encoders
```

## 2. Anti-regression rules (do not cheat to fix builds)

When resolving Gradle, Kotlin, or resource errors, you are **prohibited**
from:

1. **Reverting the launcher.** `app/src/main/AndroidManifest.xml` must
   keep `.MainActivity` (`com.foggerz.studio.MainActivity`) as the
   MAIN/LAUNCHER activity. Never point the launcher at the ProCraft app,
   any activity in `android/`, or a placeholder/shell activity.
2. **Deleting or bypassing the InkFrame UI.** Never comment out, stub, or
   replace the Glass Horizon composables (`StudioScreen` and its shell:
   radial ring, orb fans, Brush Lab, panels) or the canvas/pen handlers
   to make a build pass. If the shell doesn't compile, fix the shell.
3. **Importing the ProCraft app.** Foggerz module sources must never
   import `io.github.artcraftandroid.*`. The two apps share a repo, not
   a UI.
4. **Using a WebView.** Foggerz sources must never import
   `android.webkit.*`. InkFrame features are ported natively — no HTML,
   no WebView, ever.
5. **Hardcoding dummy stubs.** Do not replace working engine/state hooks
   with placeholder no-ops.
6. **Bypassing the verification gates.** Never delete, comment out, or
   disable `verifyFoggerzManifest`, `verifyFoggerzSourceImports`,
   `verifyFoggerzArchitecture`, or `InkFrameLaunchTest`.
7. **Mixing namespaces.** Resources and code resolve to
   `com.foggerz.studio` (R class `com.foggerz.studio.R`). Never fall back
   to upstream resource IDs.

## 3. Verification gates (wired into the build)

- `./gradlew verifyFoggerzArchitecture` runs both gates; it also runs
  automatically inside `assembleDebug` / `assembleRelease` (and therefore
  in CI, which builds the APK):
  - **verifyFoggerzManifest** — the merged manifest keeps
    `com.foggerz.studio.MainActivity` as MAIN/LAUNCHER and contains no
    ProCraft-app references.
  - **verifyFoggerzSourceImports** — zero `io.github.artcraftandroid.*`
    or `android.webkit.*` imports in Foggerz module sources.
- **Launch smoke test** — `app/src/androidTest/java/com/foggerz/studio/InkFrameLaunchTest.kt`
  boots the real launcher activity and asserts the testTags
  `glass_horizon_root` (StudioScreen root) and `glass_horizon_workspace`
  (the stage) are displayed. Keep those testTags in place. Run it with
  `./gradlew :app:connectedDebugAndroidTest` on a device/emulator.
- Before marking any task complete or opening a PR, run and report:
  1. `./gradlew verifyFoggerzArchitecture`
  2. `./gradlew testDebugUnitTest` (all modules must pass)
  3. `./gradlew :app:assembleDebug` (exit 0)

## 4. Dependency & commit hygiene

- **Dependency locks:** do not upgrade Gradle (8.9), AGP (8.5.2), Kotlin
  (2.0.0), or the Compose BOM (2024.06.00) unless Steven explicitly
  instructs it.
- **Atomic commits:** separate engine/backend changes from UI changes so
  regressions isolate immediately.
- **Module boundaries:** UI/stylus/theme work belongs in
  `:feature-canvas`; engine work in `:engine-gl`; document logic in
  `:core-model` / `:core-common`. Respect the downward dependency rule.
- **Honesty in reports:** state what was verified and how (test counts,
  exit codes), and what was not verified. Never present a compile as a
  device verification.

## 5. Standing context

- Active development branch: `atlas/foggerz-p1-radial-apk` (PR #2) until
  Steven merges it. Do not merge PRs without his word.
- The `.foggerz` project format, the radial ring timeline, and the Glass
  Horizon theme system (Rose/Blue/Graphite) are Steven's designs — port
  and extend them; do not redesign them away.
- Full background: `MASTER_AGENT_DIRECTIVE.md` (ecosystem directive,
  Foggerz-adapted) and `README.md` (repo map and status).
