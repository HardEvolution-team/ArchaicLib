#version 330 compatibility
#include "horror/common.glsl"
uniform sampler2D source, history, surfaces;    // surfaces: b = distance on the previous frame
uniform float settled;            // 0 while there is no history
// The whole picture of something soft (KIND 0 = fog, 1 = clouds, 2 = blurred reflections) from the traced quarter of
// it and the previous frame.
void main() {
    vec2 size = vec2(textureSize(history, 0));
    float depth = textureLod(depthMap, uv, 0.).r;
    bool sky = isSky(depth);
    float dist = sky ? 3000. : length(viewPos(uv, depth)), far1 = dist;
    vec3 ray = rayAt(uv);
#if KIND == 1
    float t0 = (172. - eye.y) / ray.y, t1 = (322. - eye.y) / ray.y, a = max(min(t0, t1), 0.);
    if (abs(ray.y) >= .012 && (max(t0, t1) <= a || a > 5200. || !sky && a >= dist) || hasSky < .5) { result = vec4(0., 0., 0., 1.); return; }
    far1 = max(a + 250., 50.);
#elif KIND == 2
    if (sky || dist > 60.) { result = vec4(0.); return; }
#else
    far1 = min(dist, 28.);
#endif
    vec2 f; ivec2 at = tracedAt(f), top = textureSize(source, 0) - 1;
    vec4 sum = vec4(0.); float total = 0.;
#if KIND == 0
    float near1 = min(dist, 200.), slack = .03;
#elif KIND == 1
    float near1 = min(dist, 3000.), slack = .05;
#else
    float near1 = dist, slack = .015;
#endif
#if KIND == 0
    // Fog has no detail of its own, but a lot of noise: a wider and softer filter.
    ivec2 mid = ivec2(floor(f + .5));
    for (int i = 0; i < 9; i++) {
        ivec2 o = ivec2(i % 3, i / 3) - 1 + mid, t = clamp(at + o, ivec2(0), top);
        vec2 away = vec2(o) - f;
        float share = exp(-dot(away, away) * .8) * .4;
#else
    for (int i = 0; i < 4; i++) {
        ivec2 o = ivec2(i & 1, i >> 1), t = clamp(at + o, ivec2(0), top);
        float share = (o.x == 1 ? f.x : 1. - f.x) * (o.y == 1 ? f.y : 1. - f.y) + .001;
#endif
        float z = textureLod(depthMap, (vec2(t) * 2. + part + .5) / size, 0.).r;
        z = isSky(z) ? 3000. : length(viewPos((vec2(t) * 2. + part + .5) / size, z));
#if KIND == 0
        z = min(z, 200.);
#endif
        vec4 c = texelFetch(source, t, 0);
        float w = share * (slack / (slack + abs(z - near1) / near1) + 1.e-4);
#if KIND == 2
        w *= c.a + 1.e-3;         // only where there is a reflection
#endif
        sum += c * w; total += w;
    }
    vec4 now = sum / total;
    float sure = clamp(total, 0., 1.) * (f.x + f.y < .1 ? 1.6 : .8);
#if KIND == 0
    sure = 1.;
#endif
    vec3 old = previousUv(ray * far1);
    if (settled > .5 && old.z > 0. && all(lessThan(abs(old.xy - .5), vec2(.5)))) {
        vec4 h = textureLod(history, old.xy, 0.);
#if KIND == 0
        now = mix(now, h, (1. - (1. - keep(.92)) * sure) * (1. - smoothstep(.06, .35, abs(h.a - now.a))));
#elif KIND == 1
        if (weather.z < .01) now = mix(now, h, 1. - (1. - keep(.90)) * sure);
#else
        float was = length(ray * dist + moved), same = 1. - smoothstep(.02, .06, abs(textureLod(surfaces, old.xy, 0.).b - was) / was);
        now = mix(now, h, (1. - (1. - keep(.80)) * sure) * same * step(.01, h.a));
#endif
    }
#if KIND == 1
    now.a = now.a < .004 ? 0. : now.a;
#endif
    result = any(isnan(now)) ? vec4(0., 0., 0., 1.) : now;
}
