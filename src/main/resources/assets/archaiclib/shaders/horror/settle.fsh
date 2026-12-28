#version 330 compatibility
#include "horror/common.glsl"
layout(location = 1) out vec4 sunlight;
layout(location = 2) out vec4 lamps;
layout(location = 3) out vec4 way;
uniform sampler2D source, source1, source2, source3, history, history1, history2, history3;
// Half resolution light from the traced quarter of it and the previous frame.
// result: r = occlusion, g = 0 where glass is in sight, b = distance, a = 0 where water is.
void main() {
    float depth = textureLod(depthMap, uv, 0.).r;
    vec2 dry = vec2(1.);
    if (hasWater > .5 && (medium.x < .5 || medium.x > 2.5)) {
        // A little further than the scene, so that thin shores are not missed.
        float limit = isSky(depth) ? 3000. : length(viewAt(uv)) * 1.04 + .3;
        bvec2 found = findBoth(rayAt(uv), limit);
        dry = vec2(found.y ? 0. : 1., found.x ? 0. : 1.);
    }
    sunlight = lamps = way = vec4(0.);
    if (isSky(depth)) { result = vec4(1., dry.x, 60000., dry.y); return; }
    vec3 v = viewPos(uv, depth), delta = toWorld(v);
    bool leafy;
    float dist = length(v), faces = facesOf(surfaceAt(uv, v, delta, leafy).xyz);

    vec2 f; ivec2 at = tracedAt(f), top = textureSize(source, 0) - 1;
    float total = 0., sure = 0., ao = 0.; vec3 s = vec3(0.), l = vec3(0.), d = vec3(0.);
    for (int i = 0; i < 4; i++) {
        ivec2 o = ivec2(i & 1, i >> 1), t = clamp(at + o, ivec2(0), top);
        float share = (o.x == 1 ? f.x : 1. - f.x) * (o.y == 1 ? f.y : 1. - f.y) + .001;
        vec4 a = texelFetch(source, t, 0), b = texelFetch(source3, t, 0);
        float w = share * (exp(-abs(a.b - dist) / (.02 + dist * .02)) * (abs(b.a - faces) < .1 ? 1. : .04) + 1.e-4);
        ao += a.r * w; s += texelFetch(source1, t, 0).rgb * w; l += texelFetch(source2, t, 0).rgb * w; d += b.xyz * w;
        total += w;
    }
    // How much there is to learn from this frame: most for the pixel that was traced itself.
    sure = clamp(total, 0., 1.) * (f.x + f.y < .1 ? 1.6 : .8);
    result = vec4(ao / total, dry.x, dist, dry.y);
    sunlight = vec4(s / total, 1.);
    lamps = vec4(l / total, 1.);
    way = vec4(d / total, faces);
    // What light there is around in this frame: the history may not leave it, or shadows and lamps would trail behind.
    vec3 s1 = vec3(0.), s2 = vec3(0.), l1 = vec3(0.), l2 = vec3(0.); float many = 1.e-5;
    ivec2 mid = ivec2(floor(vec2(at) + f + .5));
    for (int i = 0; i < 9; i++) {
        ivec2 t = clamp(mid + ivec2(i % 3, i / 3) - 1, ivec2(0), top);
        float w = exp(-abs(texelFetch(source, t, 0).b - dist) / (.04 + dist * .04)) * (abs(texelFetch(source3, t, 0).a - faces) < .1 ? 1. : .04) + 1.e-4;
        vec3 a = texelFetch(source1, t, 0).rgb, b = texelFetch(source2, t, 0).rgb;
        s1 += a * w; s2 += a * a * w; l1 += b * w; l2 += b * b * w; many += w;
    }
    s1 /= many; l1 /= many;
    vec3 sWide = sqrt(max(s2 / many - s1 * s1, 0.)) * 1.5 + .06, lWide = sqrt(max(l2 / many - l1 * l1, 0.)) * 1.5 + gray(l1) * .22 + .0005;
    if (leafy) sWide += .25;
    vec3 old = previousUv(delta);
    if (old.z > 0. && all(lessThan(abs(old.xy - .5), vec2(.5)))) {
        vec4 h = textureLod(history, old.xy, 0.);
        float was = length(delta + moved), off = abs(h.b - was) / was;
        // Between leaves the place itself was often a hole a moment ago: a neighbour does as well.
        if (leafy && off > .02) {
            vec2 px = 1. / vec2(textureSize(history, 0)), at1 = old.xy;
            for (int i = 0; i < 4; i++) {
                vec2 t = at1 + (i < 2 ? vec2(float(i) * 2. - 1., 0.) : vec2(0., float(i) * 2. - 5.)) * px * 1.5;
                float o = abs(textureLod(history, t, 0.).b - was) / was;
                if (o < off) { off = o; old.xy = t; }
            }
            h = textureLod(history, old.xy, 0.);
        }
        float same = 1. - (leafy ? smoothstep(.05, .20, off) : smoothstep(.02, .07, off));
        result.r = mix(result.r, h.r, (1. - (1. - keep(.9)) * sure) * same);
        sunlight.rgb = mix(sunlight.rgb, clamp(textureLod(history1, old.xy, 0.).rgb, min(s1 - sWide, sunlight.rgb), max(s1 + sWide, sunlight.rgb)), (1. - (1. - keep(.9)) * sure) * same);
        lamps.rgb = mix(lamps.rgb, clamp(textureLod(history2, old.xy, 0.).rgb, min(l1 - lWide, lamps.rgb), max(l1 + lWide, lamps.rgb)), (1. - (1. - keep(.945)) * sure) * same);
        way.xyz = mix(way.xyz, textureLod(history3, old.xy, 0.).xyz, (1. - (1. - keep(.93)) * sure) * same);
    }
    if (any(isnan(lamps)) || any(isnan(way))) lamps = way = vec4(0.);
}
