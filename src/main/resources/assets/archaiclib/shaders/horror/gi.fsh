#version 330 compatibility
#include "horror/common.glsl"
layout(location = 1) out vec4 sunlight;
layout(location = 2) out vec4 lamps;
layout(location = 3) out vec4 way;
uniform vec2 full;                // size of the picture this is a part of
// result: r = ambient occlusion, b = view distance. sunlight: what is left of the sun, coloured by glass.
// lamps: light of lamps and light bounced off the blocks around. way: where most of the lamp light comes from,
// a = which way the surface faces.

vec3 noise(float k) {
    vec2 s = gl_FragCoord.xy + mod(frame, 128.) * vec2(5.588, 3.117) + k * 17.13;
    return vec3(hash12(s), hash12(s.yx + 41.7), hash12(s + 93.1));
}
// Short march over the depth buffer: shadows of what the voxels do not know, such as mobs, fences and grass.
float contact(vec3 v, vec3 nv, vec3 dir, float len, float dist, float rnd, int count) {
    for (int i = 0; i < count; i++) {
        vec3 s = v + nv * (.012 + .0015 * dist) + dir * len * (float(i) + rnd) / float(count);
        vec4 c = proj * vec4(s, 1.);
        vec2 t = c.xy / c.w * .5 + .5;
        if (c.w <= 0. || any(greaterThan(abs(t - .5), vec2(.5)))) return 1.;
        float gap = depthAt(t) - s.z;
        if (gap > .008 + .002 * dist && gap < .35 + .02 * dist) return .15;
    }
    return 1.;
}
vec3 oneLamp(uint id, vec3 p, vec3 n, float flat1, vec3 v, vec3 nv, float dist, vec3 rnd, bool close, int steps, inout vec3 from) {
    Lamp l = lampAt(id, p);
    bool mover = id > 4080u;
    if (mover && dot(l.to, l.to) < .16) return lampPower(l) * .5;    // the glowing item itself
    vec3 power = lampPower(l);
    vec3 to = l.to + (rnd - .5) * l.size * .7;
    float d = max(length(to), 1.e-3);
    vec3 dir = to / d;
    vec3 e = power * mix(.6, max(dot(n, dir), 0.), flat1);
    if (gray(e) < 1.e-5) return vec3(0.);
    e *= traceLight(p + n * .04, dir, d - l.size, steps);
    if (close && !mover && gray(e) > .002) e *= contact(v, nv, toView(dir), min(d * .8, .7 + dist * .02), dist, rnd.x, 8);
    from += dir * gray(e);
    return e;
}

void main() {
    vec2 uv = tracedUv(full);
    float depth = textureLod(depthMap, uv, 0.).r;
    sunlight = lamps = way = vec4(0.);
    if (isSky(depth)) { result = vec4(1., 1., 60000., 1.); return; }
    vec3 v = viewPos(uv, depth), delta = toWorld(v);
    bool leafy; vec4 nw = surfaceAt(uv, v, delta, leafy);
    vec3 n = nw.xyz, nv = toView(n), p = eye + delta;
    float dist = length(v), rnd = dither();
    float radius = 1.15, occ = 0.;
    float screen = min(radius * proj[1][1] * .5 / max(-v.z, .3), .22);
    int count = dist > 420. || leafy ? 0 : 8 + int(quality) * 4;    // far terrain: smaller than a pixel
    for (int i = 0; i < count; i++) {
        float a = (float(i) + rnd) / float(count), ang = a * 6.2831853 * 5. + rnd * 6.2831853;
        vec2 t = uv + vec2(cos(ang) * pixel.x / pixel.y, sin(ang)) * a * screen;
        vec3 s = viewAt(t) - v;
        float dd = dot(s, s);
        float f = max(1. - dd / (radius * radius), 0.);
        occ += f * max(dot(s, nv) - .012 - dist * .0012, 0.) / sqrt(dd + 1.e-4);
    }
    float ao = pow(clamp(1. - occ / float(max(count, 1)) * 2.3, 0., 1.), 1.35);
    if (leafy) ao = .8;

    vec3 light = vec3(0.);
    if (hasSky > .5 && sun.y > .01) {
        float ndl = mix(1., dot(n, sun), nw.w);
        if (ndl > 0.) {
            light = vec3(1.);
            if (dist < 230.) {
                // A disc of light, not a point: shadows get softer with distance from the caster.
                float an = rnd * 6.2831853, rr = sqrt(fract(rnd * 7.31)) * .022;
                vec3 side = normalize(cross(sun, vec3(0., 0., 1.))), up = cross(sun, side);
                vec3 d = normalize(sun + (side * cos(an) + up * sin(an)) * rr);
                light = traceLight(p + n * .04, d, 1.e9, 40 + int(quality) * 24, leafy ? 0. : 1. - smoothstep(24., 48., dist));
                if (!leafy && dist < 90. && gray(light) > .02) light *= contact(v, nv, toView(sun), .55 + dist * .02, dist, rnd, 10);
            }
            if (dist > 100.) {      // Hills shade the valleys behind them.
                vec3 dv = toView(sun);
                float len = dist * .16, seen = 1.;
                for (int i = 0; i < 14; i++) {
                    vec3 s = v + nv * dist * .002 + dv * len * (float(i) + rnd) / 14.;
                    vec4 c = proj * vec4(s, 1.);
                    vec2 t = c.xy / c.w * .5 + .5;
                    if (c.w <= 0. || any(greaterThan(abs(t - .5), vec2(.5)))) break;
                    float gap = depthAt(t) - s.z;
                    if (gap > dist * .003 && gap < dist * .07) { seen = .12; break; }
                }
                light *= mix(1., seen, smoothstep(100., 140., dist));
            }
        }
    }

    vec3 glow = vec3(0.), from = vec3(0.);
    float inside = inVolume(p);
    vec3 above = p + (nw.w > .5 ? n * .5 : vec3(0., .25, 0.));
    vec2 l = lightAt(above);
    glow += blockGlow(above, l.y) * mix(.85, .20, inside * step(.5, lampCount));
    if (inside > .01 && lampCount + movers > .5) {
        // The strongest lamps always, one of the others by chance.
        uint best[3] = uint[3](0u, 0u, 0u), other = 0u;
        float power[3] = float[3](0., 0., 0.), rest = 0., share = 0., pick = hash12(gl_FragCoord.yx + frame * 3.71);
        int sure = 1 + int(quality), steps = 18 + int(quality) * 6, extra = int(movers);
        for (int i = 0; i < 64 + extra; i++) {
            uint id = i < extra ? uint(4081 + i) : lampIndex(p, i - extra);
            if (id == 0u) break;
            Lamp a = lampAt(id, p);
            float d2 = dot(a.to, a.to);
            if (d2 > a.range * a.range) continue;
            float side = mix(.6, max(dot(n, a.to) * inversesqrt(max(d2, 1.e-6)) + .12 * a.size, 0.), nw.w);
            if (id > 4080u && d2 < .16) side = 1.;
            float w = gray(lampPower(a)) * side;
            if (w < 1.e-4) continue;
            for (int k = 0; k < sure; k++) if (w > power[k]) {
                float w1 = power[k]; power[k] = w; w = w1;
                uint id1 = best[k]; best[k] = id; id = id1;
            }
            if (w <= 0.) continue;
            rest += w;
            float part1 = w / rest;
            if (pick < part1) { other = id; share = w; pick /= part1; }
            else pick = (pick - part1) / max(1. - part1, 1.e-5);
        }
        for (int k = 0; k < sure && best[k] != 0u; k++)
            glow += oneLamp(best[k], p, n, nw.w, v, nv, dist, noise(float(k)), dist < 40. && k == 0 && !leafy, steps, from) * inside;
        if (other != 0u) glow += limited(oneLamp(other, p, n, nw.w, v, nv, dist, noise(7.), false, steps, from) * rest / share, 6.) * inside;
    }
    // One bounce: a red wall in the sun reddens the floor next to it.
    if (quality > .5 && dist < 96. && inside > .01) {
        vec3 r = noise(11.);
        float a = r.x * 6.2831853, z = r.y * 2. - 1., s = sqrt(1. - z * z);
        vec3 d = normalize((nw.w > .5 ? n : vec3(0., 1., 0.)) * 1.001 + vec3(cos(a) * s, z, sin(a) * s));
        Hit h = traceHit(p + n * .04, d, 18 + int(quality) * 4);
        if (h.found && h.tint.a < .01) glow += limited(radiance(h, 24), 2.) * inside * (1. - smoothstep(70., 96., dist));
    }

    result = vec4(ao, 0., dist, 1.);
    sunlight = vec4(light, 1.);
    lamps = vec4(glow, 1.);
    way = vec4(from, facesOf(n));
    if (any(isnan(lamps)) || any(isnan(way))) lamps = way = vec4(0.);
}
