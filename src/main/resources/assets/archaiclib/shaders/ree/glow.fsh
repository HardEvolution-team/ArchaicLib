#version 120
// Soft emissive sprite (corona, arc roots, molten drops, hot spots, flashes): uv in [-1,1]^2.
#include "ree/common.glsl"
varying vec2 uv;
varying vec2 extra;
varying vec4 col;
void main() {
    float r2 = dot(uv, uv);
    if (r2 > 1.0) discard;
    float f = exp(-r2 * 9.0) + 0.22 * exp(-r2 * 2.5);
    f *= (1.0 - r2) * (1.0 - r2) * (1.0 - r2); // the encoding lifts faint tails: fade well before the rim
    // corona: a violet fuzz that crawls
    if (extra.y > 0.5) f *= 0.6 + 0.4 * vnoise(uv * 6.0 + vec2(time * 13.0, extra.x * 0.173));
    vec3 lin = col.rgb * col.rgb * col.a * gain * f;
    gl_FragColor = vec4(encode(lin), 0.0);
}
