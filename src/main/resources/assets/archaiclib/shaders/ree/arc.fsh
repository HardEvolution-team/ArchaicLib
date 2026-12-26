#version 120
// Plasma channel ribbon: uv.x along the channel (metres), uv.y across (0..1). The colour is the
// layer's emission; the profile is Gaussian across, with a travelling flicker along the channel.
#include "ree/common.glsl"
varying vec2 uv;
varying vec2 extra;
varying vec4 col;
uniform float sharpness;
void main() {
    float d = uv.y * 2.0 - 1.0;
    float prof = exp(-d * d * sharpness);
    float fl = 0.78 + 0.22 * vnoise(vec2(uv.x * 9.0 - time * 37.0, extra.x * 0.173));
    vec3 lin = col.rgb * col.rgb * col.a * gain * prof * fl;
    if (max(lin.r, max(lin.g, lin.b)) < 0.002) discard;
    gl_FragColor = vec4(encode(lin), 0.0);
}
