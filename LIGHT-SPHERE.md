# The Light Sphere — Steven's prior work, incorporated

**Origin.** The Light Sphere is Steven's own earlier project, built outside
this repo and never uploaded to GitHub. His description (2026-11-30): a
sphere the artist can move around, or move the light around on the sphere;
doing so changes the shadow value and the colour value for 2D objects — not
just 3D — placing 2D objects in a 3D-lit environment so the light changes
values automatically, without hand-shading. It is a shading assist that does
not have to be written per layer: it reads the composition and shadows over
it. He built it but could not find the incorporation path into this program.
This document records that path.

## The incorporation path

The missing piece was a flattened composition to read. FoggerZ's engine
already produces one: the compositor flattens the scene for export, and the
session report's per-stroke probe reads that flatten back
(`PaintEngine.renderFrameToArgb`). The Light Sphere therefore lives
**engine-side, composition-wide**:

1. **Flatten** the current frame (existing engine path).
2. **Estimate relief**: treat the flatten's luminance as a heightfield and
   compute a per-pixel surface normal (Sobel). Bright forms read as raised;
   edges turn toward or away from the light like relief sculpture. No depth
   data is authored — the composition itself is the source.
3. **Shade** with the sphere's light direction: each pixel's colour travels
   along its own Glass Horizon **value set** (`ValueRamp` in
   `core-model/ColorScience.kt`) — toward its highlight value when it faces
   the light, toward its shadow value when it turns away, over the deep
   violet floor. A broad gradient from the light's screen anchor adds the
   scene cast. Alpha is never touched.
4. **Deliver** the shaded frame back as a new cel/layer (non-destructive
   bake) or as an export-time option.

Nothing is written per layer, and the artist's only control is the sphere —
exactly Steven's original design.

## Feasibility in the current engine (verified 2026-11-30)

- The pass is pure Kotlin over an ARGB buffer (`engine-gl/LightSphere.kt`),
  unit-tested (relief highlight/shadow at a luminance step, alpha
  preservation, magenta-leaning shadows, sphere-shade math). 392 JVM tests
  pass, full app type-checks at 0 errors.
- Cost at the default 1280×720 canvas ≈ 0.92M pixels, a few tens of ms on
  CPU: right for an **on-demand bake / export option**, not a per-frame
  live filter. A GPU variant could reuse the compositor's shaders later.
- The control surface already exists in the FX panel: a sphere disc shaded
  by the same math, with a draggable Practical Sun (azimuth = angle on the
  disc, elevation = centre-out). The sun position is session state and is
  written into the session report.

## Status

- ✅ `ColorScience` value sets + Lighting Architecture constants (board).
- ✅ `LightSphere.shadeComposite` pass + tests.
- ✅ FX-panel Light Sphere control (live sphere preview, sun drag).
- ✅ **Bake action** (2026-12-03): the FX panel's BAKE chip runs the pass
  over the flattened current frame and lands it as a new layer named
  "Light Sphere" with a cel at the current frame
  (`StudioState.bakeLightSphere`). Non-destructive — source layers are
  untouched. Form chosen: new layer for the current frame (the reversible
  default); a per-frame batch bake and an export-time lighting option
  remain open extensions.
- The sphere control still previews the light position; BAKE is the step
  that alters canvas pixels.

## Related board material

The sphere is the control surface for the board's **Color Science &
Lighting Architecture**: Practical Sun (volumetric God rays at a 15-degree
angle), Pink Rim Lighting, Highlight Tone (blush white at maximum), Skin
Tones (warm amber pushed through). The iconography is redrawn natively in
`feature-canvas/GlassIcons.kt`; palettes in the app present colours as
value sets (deep · shade · mid · high · bloom), never bare swatches.
