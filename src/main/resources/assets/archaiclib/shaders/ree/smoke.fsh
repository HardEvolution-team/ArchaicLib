#version 120
// Volumetric-looking plume on a camera-facing quad: uv.x across (-1..1), uv.y up (0..1).
// extra.x = seed (0..1000), extra.y = age x 1000. mode 0: smoke/soot/steam (premultiplied over),
// mode 1: flame (additive).
#include "ree/common.glsl"
varying vec2 uv;
varying vec2 extra;
varying vec4 col;
uniform float mode;
void main() {
    float y = uv.y;
    float age = extra.y * 0.001;
    float seed = extra.x * 0.173;
    float w = mix(0.28, 1.0, sqrt(y));
    float sway = (vnoise(vec2(y * 2.0 - time * 0.7, seed)) - 0.5) * 0.5 * y;
    float across = abs(uv.x - sway) / w;
    if (mode > 0.5) {
        // flame tongue: hot base, flickering tips
        float n = fbm(vec2(uv.x * 3.0 + seed, y * 4.0 - time * 5.0));
        float body = (1.0 - smoothstep(0.25, 0.85, across + y * 0.6)) * smoothstep(0.0, 0.06, y);
        float dens = body * smoothstep(0.25, 0.75, n + 0.45 * (1.0 - y));
        float heat = clamp(1.2 - y * 1.3 + (n - 0.5), 0.0, 1.0);
        vec3 c = mix(vec3(1.0, 0.25, 0.03), vec3(1.0, 0.8, 0.35), heat) * (1.0 - age);
        vec3 lin = c * dens * gain * col.a;
        gl_FragColor = vec4(encode(lin), 0.0);
        return;
    }
    float n = fbm(vec2(uv.x * 2.2 / w + seed, y * 3.2 - time * 0.85));
    float body = (1.0 - smoothstep(0.45, 1.0, across)) * smoothstep(0.0, 0.1, y) * (1.0 - smoothstep(0.5, 1.0, y));
    float dens = body * smoothstep(0.3, 0.75, n + 0.3 * (1.0 - y));
    float a = clamp(dens * col.a, 0.0, 1.0);
    if (a < 0.003) discard;
    vec3 lin = col.rgb * col.rgb;
    gl_FragColor = vec4(encode(lin) * a, a);
}
