#version 120
// Hot conductor: the CPU-lit surface colour plus black-body incandescence of the metal.
// extra.x = temperature (degC), extra.y = melt fraction x 1000 (T / T_melt); uv.x along (m).
#include "ree/common.glsl"
varying vec2 uv;
varying vec2 extra;
varying vec4 col;
void main() {
    float K = extra.x + 273.15;
    float melt = extra.y * 0.001;
    float glow = incandescence(K);
    // near melting the surface swims: bright molten streaks crawling along the wire
    float swim = melt > 0.85 ? (vnoise(vec2(uv.x * 30.0 - time * 3.0, uv.y * 8.0)) - 0.5) * (melt - 0.85) * 4.0 : 0.0;
    glow *= 1.0 + swim;
    vec3 base = pow(col.rgb, vec3(2.2)) * (1.0 - clamp(glow * 0.6, 0.0, 0.9));
    vec3 e = blackbody(K) * glow * gain;
    if (hdr < 0.5) e = vec3(1.0) - exp(-e);
    gl_FragColor = vec4(pow(max(base + e, 0.0), vec3(1.0 / 2.2)), 1.0);
}
