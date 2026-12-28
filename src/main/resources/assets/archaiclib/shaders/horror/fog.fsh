#version 330 compatibility
#include "horror/common.glsl"
layout(location = 1) out vec4 place;      // r = how far away most of this light is
// Air lit from inside: moon shafts, glow around fire, the held light. rgb = light, a = what still passes.
void main() {
    float depth = textureLod(depthMap, uv, 0.).r;
    vec3 ray = rayAt(uv);
    float dist = isSky(depth) ? 3000. : length(viewAt(uv));
    float rnd = dither();
    float facing = dot(ray, sun);
    float phase = henyey(facing, .72) * .75 + henyey(facing, -.15) * .35;
    vec3 sum = vec3(0.);
    float through = 1.;
    bool wet = medium.x > .5 && medium.x < 1.5, lava = medium.x > 1.5 && medium.x < 2.5, blind = medium.x > 2.5;
    float reach = min(dist, wet ? 30. : 84.);
    int count = 14 + int(quality) * 5;
    float last = 0., far1 = 0., mass = 1.e-6;
    vec3 air = mix(horizon, skyAmbient * .32, .5) + duskColor * .10;
    for (int i = 0; i < count; i++) {
        float f = (float(i) + 1.) / float(count);
        float next = reach * pow(f, 1.7), step1 = next - last;
        float t = last + step1 * rnd;
        last = next;
        vec3 p = eye + ray * t;
        vec2 l = lightAt(p);
        vec3 q = p + vec3(time * .55, time * -.05, time * .3);
        vec2 nz = textureLod(noise3, q / vec3(46., 23., 46.), 0.).rg;
        float bank = mix(.45, smoothstep(.20, .90, nz.r * .7 + nz.g * .3), .35);      // hardly visible banks, no dirty clots
        // Mist lies low outdoors, thin dust hangs indoors.
        float low = exp(-max(p.y - 66., 0.) / 26.);
        float d = mix(.014, (.0028 + .020 * bank * low) * (1. + .9 * weather.x + .5 * weather.w), l.x * hasSky);
        if (hasSky < .5) d = .004 + .014 * bank;
        d = d * medium.z + medium.w;
        vec3 light;
        if (wet) {
            d = .085;
            light = vec3(.05, .20, .19) * (skyAmbient * 1.2 + sunColor * .10) * l.x * l.x + vec3(.0006, .0012, .0012);
        } else if (lava) { d = 2.; light = vec3(3., .5, .05); }
        else if (blind) { d = .55; light = vec3(0.); }
        else {
            light = air * l.x * l.x * hasSky + dimension * .55;
            if (hasSky > .5 && l.x > .05 && inVolume(p) > .1 && i < count - 2)
                {
                // Under a roof the dust shows single beams, coloured by the glass they came through.
                vec3 beam = traceLight(p, sun, 1.e9, 20 + int(quality) * 8);
                light += sunColor * beam * smoothstep(0., .25, l.x) * mix(phase + .45, phase, smoothstep(.30, .60, l.x));
            }
            else light += sunColor * phase * l.x * .6;
        }
        if (l.y > .02 || movers > .5) {
            if (lampCount + movers > .5 && inVolume(p) > .5) {
                // One lamp by chance for every step, with its shadows: light falls out of windows as beams.
                vec3 glow = vec3(0.), power = vec3(0.); Lamp one; float total = 0.;
                float pick = fract(rnd * 5. + float(i) * .618034);
                int extra = int(movers);
                for (int k = 0; k < 20 + extra; k++) {
                    uint id = k < extra ? uint(4081 + k) : lampIndex(p, k - extra);
                    if (id == 0u) break;
                    Lamp a = lampAt(id, p);
                    vec3 e = lampPower(a);
                    float w = gray(e);
                    if (w <= 0.) continue;
                    total += w;
                    if (pick < w / total) { one = a; power = e; pick /= w / total; }
                    else pick = (pick - w / total) / (1. - w / total);
                }
                if (total > 1.e-4) {
                    float len1 = max(length(one.to), 1.e-3);
                    glow = limited(power * total / max(gray(power), 1.e-5), 5.);
                    if (len1 > one.size && gray(glow) * through * d > 1.e-6) glow *= traceLight(p, one.to / len1, len1 - one.size, 16);
                }
                light += glow * .45;
            } else {
                float b = l.y * l.y; b *= b;
                light += FIRE * b * .85 * flicker;
            }
        }
        vec3 toLamp = ray * t;
        light += lamp.rgb * lamp.w * .16 / (1.2 + dot(toLamp, toLamp) * .55);
        float pass = exp(-d * step1);
        vec3 part1 = light * through * (1. - pass);
        sum += part1;
        far1 += t * gray(part1); mass += gray(part1);
        through *= pass;
    }
    // Distance beyond the marched part.
    // With terrain drawn far beyond the game's own world the air is clearer, or there would be nothing to see.
    float open1 = smoothstep(300., 1500., farRange);
    float rest = min(dist, max(900., farRange)) - reach;
    if (rest > 0. && medium.x < .5) {
        float thick = (.0052 + .0060 * weather.x + .0022 * weather.w) * medium.z * mix(1., .20, open1) + medium.w;
        float len = rest;
        if (hasSky < .5) thick = .009 * medium.z;
        else {      // The haze thins out with height.
            float h0 = max(eye.y + ray.y * reach - 70., 0.) / 40., h1 = max(eye.y + ray.y * (reach + rest) - 70., 0.) / 40.;
            float dh = h1 - h0;
            len *= abs(dh) > .01 ? (exp(-h0) - exp(-h1)) / dh : exp(-h0);
        }
        float pass = exp(-thick * len);
        vec3 light = hasSky > .5 ? air + sunColor * phase * .28 : dimension * .55;
        vec3 part1 = light * through * (1. - pass);
        sum += part1;
        far1 += (reach + min(rest, 1. / max(thick, 1.e-4)) * .5) * gray(part1); mass += gray(part1);
        through *= pass;
    }
    if (medium.x > .5 && rest > 0.) through = 0.;
    result = vec4(sum, through);
    place = vec4(mass > 2.e-6 ? far1 / mass : min(dist, 28.), 0., 0., 1.);
}
