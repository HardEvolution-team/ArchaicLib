#version 330 compatibility
#include "horror/common.glsl"
uniform sampler2D source, places, history, surfaces;    // places: how far away the light of the fog is; surfaces: b = distance on the previous frame
uniform float settled;            // 0 while there is no history
// The fog of this frame, smoothed, and as much of the previous one as still fits. Beams lie in the air, not on the wall
// behind them: they are looked up where they were, and what the traced fog around no longer shows is dropped at once.
void main() {
    ivec2 at = ivec2(gl_FragCoord.xy), top = textureSize(source, 0) - 1;
    vec2 size = vec2(top + 1);
    float depth = textureLod(depthMap, uv, 0.).r, dist = isSky(depth) ? 3000. : length(viewPos(uv, depth)), near1 = min(dist, 200.);
    vec4 sum = vec4(0.), mean = vec4(0.), square = vec4(0.);
    float total = 0., place = 0., close = 0.;
    for (int y = -2; y <= 2; y++) for (int x = -2; x <= 2; x++) {
        ivec2 t = clamp(at + ivec2(x, y), ivec2(0), top);
        vec2 where = (vec2(t) + .5) / size;
        float z = textureLod(depthMap, where, 0.).r;
        z = isSky(z) ? 200. : min(length(viewPos(where, z)), 200.);
        vec4 c = texelFetch(source, t, 0);
        float same = .03 / (.03 + abs(z - near1) / near1) + 1.e-4, w = exp(-float(x * x + y * y) * .32) * same;
        sum += c * w; place += texelFetch(places, t, 0).r * w; total += w;
        mean += c * same; square += c * c * same; close += same;
    }
    vec4 now = sum / total;
    mean /= close;
    vec3 ray = rayAt(uv), old = previousUv(ray * clamp(place / total, .5, dist));
    if (settled > .5 && old.z > 0. && all(lessThan(abs(old.xy - .5), vec2(.5)))) {
        vec4 h = textureLod(history, old.xy, 0.), wide = sqrt(max(square / close - mean * mean, 0.)) * 1.1 + abs(mean) * .04;
        h = clamp(h, min(mean - wide, now), max(mean + wide, now));
        // The fog before a pillar says nothing about the fog beside it.
        float was = min(textureLod(surfaces, old.xy, 0.).b, 200.), is = min(length(ray * dist + moved), 200.);
        float same = 1. - smoothstep(.10, .40, abs(was - is) / max(min(was, is), .1));
        now = mix(now, h, keep(.88) * same);
    }
    result = any(isnan(now)) ? vec4(0., 0., 0., 1.) : now;
}
