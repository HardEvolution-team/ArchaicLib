#version 330 compatibility
#include "explosion/noise.glsl"
uniform float layer;
uniform vec4 viewport;
layout(location = 0) out vec2 warpNoise;
layout(location = 1) out float billowNoise;
layout(location = 2) out float detailNoise;
// Exact octave doubling with integer offsets keeps every octave periodic on the FX_PERIOD lattice.
void main() {
    vec3 p = vec3(gl_FragCoord.xy, layer + .5) / viewport.z * FX_PERIOD;
    float fa = 0.0, fb = 0.0, bl = 0.0, w = .55, wb = .5, period = FX_PERIOD;
    vec3 q = p;
    for (int i = 0; i < 4; ++i) {
        fa += fxNoiseTiled(q, period) * w;
        fb += fxNoiseTiled(q + vec3(17.0, 31.0, 47.0), period) * w;
        bl += (1.0 - abs(fxNoiseTiled(q + vec3(5.0, 11.0, 23.0), period) * 2.0 - 1.0)) * wb;
        q = q * 2.0 + vec3(7.0, 3.0, 1.0);
        period *= 2.0;
        w *= .48; wb *= .5;
    }
    warpNoise = vec2(fa, fb);
    billowNoise = bl;
    detailNoise = fxNoiseTiled(p + vec3(29.0, 13.0, 41.0), FX_PERIOD);
}
