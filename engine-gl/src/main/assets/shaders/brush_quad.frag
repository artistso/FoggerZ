#version 300 es
// Brush dab fragment shader (quad version).
// Produces a soft-edged round dab, scaled by the per-dab flow. The dab's RGB
// is the brush color; alpha is (radial falloff * flow). Identical falloff
// math to brush.frag; the sample point arrives as vLocal (the rotated quad
// corner, [-1,1]) instead of gl_PointCoord.
precision highp float;

uniform vec4 uColor;      // brush color; uColor.a is a global multiplier
uniform float uHardness;  // 0 = very soft, 1 = crisp edge

in float vFlow;
in vec2 vLocal;
out vec4 fragColor;

void main() {
    float dist = length(vLocal);

    // Smooth radial falloff. Inner radius grows with hardness.
    float inner = clamp(uHardness, 0.0, 0.98);
    float falloff = 1.0 - smoothstep(inner, 1.0, dist);
    float alpha = falloff * vFlow * uColor.a;
    if (alpha <= 0.0) discard;

    fragColor = vec4(uColor.rgb, alpha);
}
