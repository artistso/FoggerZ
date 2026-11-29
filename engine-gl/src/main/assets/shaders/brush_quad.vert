#version 300 es
// Brush dab vertex shader (quad version).
// Each dab is a camera-facing quad; per-dab attributes carry its state and
// aCorner is the quad corner in [-1,1]. The corner is rotated by the dab
// angle in the vertex shader, so the fragment shader receives the sample
// point already in the tip's frame (vLocal) — the same role gl_PointCoord
// played for point sprites, without depending on point rasterization.
precision highp float;

layout(location = 0) in vec2 aCenter;   // dab center in canvas pixels
layout(location = 1) in float aSize;    // dab diameter in pixels
layout(location = 2) in float aAngle;   // rotation (radians) for non-round tips
layout(location = 3) in float aFlow;    // per-dab coverage 0..1
layout(location = 4) in vec2 aCorner;   // quad corner, -1..1

uniform vec2 uCanvasSize;               // target framebuffer size in pixels

out float vFlow;
out vec2 vLocal;

void main() {
    float c = cos(aAngle);
    float s = sin(aAngle);
    vec2 rc = vec2(aCorner.x * c - aCorner.y * s, aCorner.x * s + aCorner.y * c);
    vec2 p = aCenter + rc * (aSize * 0.5);
    // Map canvas-pixel coords to clip space [-1, 1]. Y is flipped so (0,0) is top-left.
    vec2 ndc = (p / uCanvasSize) * 2.0 - 1.0;
    ndc.y = -ndc.y;
    gl_Position = vec4(ndc, 0.0, 1.0);
    vFlow = aFlow;
    vLocal = rc;
}
