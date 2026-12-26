#version 330 compatibility
#include "explosion/depth.glsl"
// scene: premultiplied HDR radiance, alpha = transmission; possibly half resolution. Blend: ONE, SRC_ALPHA.
uniform sampler2D scene;
uniform float glow;
in vec2 uv;
out vec4 fragColor;
vec4 upsample() {
    ivec2 full = ivec2(viewport.zw), low = textureSize(scene, 0);
    if (low == full) return texelFetch(scene, ivec2(uv * vec2(low)), 0);
    // Joint bilateral: a low-res texel only counts where it was depth-tested against the same surface.
    vec2 p = uv * vec2(low) - .5;
    ivec2 base = ivec2(floor(p));
    vec2 f = p - vec2(base);
    float d = fxEyeDepth(min(.9999995, texture(sceneDepth, uv).r));
    vec4 sum = vec4(0.0);
    float total = 0.0;
    for (int i = 0; i < 4; ++i) {
        ivec2 o = ivec2(i & 1, i >> 1);
        ivec2 texel = clamp(base + o, ivec2(0), low - 1);
        float e = fxEyeDepth(min(.9999995, texture(sceneDepth, (vec2(texel) + .5) / vec2(low)).r));
        float w = (o.x == 0 ? 1.0 - f.x : f.x) * (o.y == 0 ? 1.0 - f.y : f.y) + 1e-3;
        w /= 1.0 + 40.0 * abs(d - e) / max(.1, min(d, e));
        sum += texelFetch(scene, texel, 0) * w;
        total += w;
    }
    return sum / total;
}
// Whatever exceeds a white diffuse surface of the same coverage is emitted light.
vec3 excess(vec2 at, float lod) {
    vec4 v = textureLod(scene, at, lod);
    return max(vec3(0.0), v.rgb - (1.0 - v.a) * 1.05);
}
vec3 blurred(float lod) {
    vec2 o = .75 * exp2(lod) / vec2(textureSize(scene, 0));
    return (excess(uv + o * vec2(.5, 1.0), lod) + excess(uv + o * vec2(-1.0, .5), lod)
            + excess(uv + o * vec2(-.5, -1.0), lod) + excess(uv + o * vec2(1.0, -.5), lod)) * .25;
}
void main() {
    vec4 layer = upsample();
    // Highlights roll off to white while keeping their hue; diffuse smoke below .75 is untouched.
    vec3 c = layer.rgb;
    float peak = max(c.r, max(c.g, c.b));
    if (peak > .75) {
        float mapped = .75 + .25 * (1.0 - exp(-(peak - .75) * 1.1));
        vec3 hue = c / peak * mapped;
        c = mix(hue, vec3(mapped), .75 * smoothstep(2.0, 6.0, peak));
    }
    if (glow > .001) c += (blurred(2.0) * .16 + blurred(4.0) * .13 + blurred(6.0) * .10) * glow;
    fragColor = vec4(c, layer.a);
}
