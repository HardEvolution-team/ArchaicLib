#version 330 compatibility
#include "horror/common.glsl"
uniform sampler2D gi, gi1, gi2, gi3, clouds;
#include "horror/relief.glsl"
uniform vec4 look;                // surface detail, blood, dirt, damp

float ggx(vec3 n, vec3 v, vec3 l, float rough) {
    vec3 h = normalize(v + l);
    float a = rough * rough, a2 = a * a, nh = max(dot(n, h), 0.), nl = max(dot(n, l), 0.), nv = max(dot(n, v), .05);
    float d = nh * nh * (a2 - 1.) + 1.;
    float fres = .04 + .96 * pow(1. - max(dot(v, h), 0.), 5.);
    float k = a * .5;
    return min(a2 / (PI * d * d) * fres / (4. * (nl * (1. - k) + k) * (nv * (1. - k) + k)) * nl, 12.);
}

vec3 heavens(vec3 ray, vec3 over) {
    vec3 col = skyBase(ray);
    float facing = dot(ray, sun), night = weather.w;
    if (night > .01) {
        vec3 g = ray * 190.; vec3 id = floor(g);
        float star = step(.9975, hash13(id)) * smoothstep(.45, .1, length(fract(g) - .5));
        col += star * night * smoothstep(.02, .35, ray.y) * vec3(.35, .40, .5) * (.4 + .6 * hash13(id + 7.));
    }
    // The moon is a cratered disc with a dark limb; by day the same light is a veiled sun.
    float size = mix(.0165, .040, night), ang = acos(clamp(facing, -1., 1.));
    if (ang < size * 1.05) {
        vec3 side = normalize(cross(sun, vec3(0., 0., 1.))), up = cross(sun, side);
        vec2 d = vec2(dot(ray, side), dot(ray, up)) / size;
        float limb = sqrt(max(1. - dot(d, d), 0.));
        float sea = textureLod(noise3, vec3(d * .16 + .3, .71), 0.).r * .7 + textureLod(noise3, vec3(d * .55, .23), 0.).g * .3;
        vec3 moon = vec3(.95, .93, .86) * mix(.30, 1., smoothstep(.30, .62, sea)) * (.35 + .65 * limb) * 1.5;
        col = mix(col, mix(sunColor * 9., moon, night), smoothstep(1.03, .94, length(d)));
    }
    vec4 c = textureLod(clouds, uv, 0.);
    col = col * c.a + c.rgb;
    // Particles, rain and beams drawn against the black sky buffer.
    float cover = clamp(max(max(over.r, over.g), over.b) * 1.8, 0., 1.);
    over = mix(over, vec3(gray(over)), weather.x * .85);
    vec3 add = pow(over, vec3(2.2)) * 3.;
    return col * (1. - cover) + add * (skyAmbient + dimension + smoothstep(.55, .9, cover * .55) * 1.5);
}

void main() {
    vec3 src = textureLod(scene, uv, 0.).rgb;
    vec2 place = textureLod(depthMap, uv, 0.).rg;
    float depth = place.r;
    bool beyond = place.g > .5;
    vec3 ray = rayAt(uv);
    if (isSky(depth)) {
        vec3 gn, tint;
        if (hasSky > .5 && textureLod(gi, uv, 0.).g < .99 && findGlass(ray, 3000., gn, tint) > 0.) {
            // The sky through coloured glass, not glass painted over the sky.
            result = vec4(heavens(ray, vec3(0.)) * tint * mix(vec3(1.), tint, .5), 0.);
            return;
        }
        result = vec4(hasSky > .5 ? heavens(ray, src) : pow(src, vec3(2.2)) * .6, 0.);
        return;
    }
    vec3 v = viewPos(uv, depth), delta = toWorld(v), p = eye + delta;
    float dist = length(v);
    bool leafy; vec4 nw = surfaceAt(uv, v, delta, leafy);
    Relief m = reliefAt(ray, delta, dist, nw.xyz, beyond ? 0. : inVolume(p));
    if (m.on) { nw = vec4(m.face, 1.); leafy = false; }
    vec3 n = nw.xyz;

    // The world was drawn with a half-bright light map; only glowing things go above one half.
    float top = max(max(src.r, src.g), src.b);
    float glow = smoothstep(.53, .74, top) * (beyond ? 1. : 1. - smoothstep(rangeBlocks * .55, rangeBlocks * .8, dist));
    vec3 paint = min(src * 2., vec3(1.));
    float inside = inVolume(p), kind = 0.;
    ivec3 block = ivec3(floor(p - n * .1));
    if (inside > .5 && nw.w > .5) {
        kind = codeAt(block);
        // A wall next to a lamp is drawn with a full light map as well, but it does not glow by itself.
        if ((isSolid(kind) || isPartial(kind)) && tintAt(block).a < .01) {
            float level = lightAt(p + n * .5).y * 15.;
            paint = min(src / mix(.502, 1., clamp((level - 13.) * .5, 0., 1.) * smoothstep(.5, .56, top)), vec3(1.));
            glow = 0.;
        }
    }
    float baked = abs(n.y) > .9 ? (n.y > 0. ? 1. : .5) : abs(n.x) > .9 ? .6 : abs(n.z) > .9 ? .8 : .85;
    // Torches of the Gothic pack: drawn with nearly full light and right beside their own flame, yet wood and iron.
    bool holder = carved.x > .5 && inside > .5 && !m.on && isLampOnly(codeAt(ivec3(floor(p - n * .02))));
    if (holder) paint = min(src * 1.2, vec3(1.));
    vec3 albedo = pow(paint / mix(1., baked, .75 * nw.w), vec3(2.2));
    // Vanilla rain is painted bright blue over the frame.
    albedo = mix(albedo, vec3(gray(albedo)) * 1.4, weather.x * smoothstep(.10, .30, paint.b - max(paint.r, paint.g)));
    float green = smoothstep(.03, .16, paint.g - max(paint.b, paint.r * .94));
    float red = smoothstep(.14, .42, paint.r - max(paint.g, paint.b) * 1.35);
    // Game textures are far too clean and bright for this light: sick greens, grey stone, dark blood.
    float lum = gray(albedo);
    albedo = mix(vec3(lum), albedo, mix(.92, .66, green));
    albedo = mix(albedo, albedo * vec3(.94, .88, .66), green);
    albedo = mix(albedo, albedo * vec3(.62, .40, .38), red * look.y);
    albedo = min(albedo * .82, vec3(.75));

    if (m.on) {     // The same picture again, looked into instead of looked at.
        green = red = glow = 0.;
        float drawn = gray(albedo);
        albedo = min(m.color * .92, vec3(.75));
        if (m.broken) albedo *= mix(.22, 1., smoothstep(.25, .75, drawn / max(gray(albedo), .004)));
    }

    // Pores and grooves from the texture itself.
    float near = leafy || m.on ? 0. : (1. - smoothstep(5., 22., dist)) * look.x * nw.w;
    vec3 bumped = m.on ? m.n : n;
    if (near > .01) {
        float k = 1.25;
        float hx = gray(textureLod(scene, uv + vec2(pixel.x * k, 0.), 0.).rgb) - gray(textureLod(scene, uv - vec2(pixel.x * k, 0.), 0.).rgb);
        float hy = gray(textureLod(scene, uv + vec2(0., pixel.y * k), 0.).rgb) - gray(textureLod(scene, uv - vec2(0., pixel.y * k), 0.).rgb);
        vec3 grad = toWorld(vec3(hx, hy, 0.));
        bumped = normalize(n - clamp(grad * 3.2, -.55, .55) * near);
        // Finer grain than a sixteen pixel texture has.
        if (look.z > .01) {
        vec3 g = p * 3.1;
        vec3 fine = vec3(textureLod(noise3, g, 0.).g, textureLod(noise3, g + .37, 0.).g, textureLod(noise3, g + .71, 0.).g) - .5;
        float close = near * look.z * (1. - smoothstep(3., 11., dist));
        bumped = normalize(bumped + fine * .42 * close);
        albedo *= 1. + (fine.x + .4 * (textureLod(noise3, p * .9, 0.).r - .5)) * .55 * close;
        }
    }
    // Broad stains break up the tiling.
    float stain = look.z > .01 ? mix(.55, textureLod(noise3, p / vec3(19., 11., 19.), 0.).r, look.z) : .55;
    albedo *= mix(.96, mix(.70, 1.12, smoothstep(.25, .72, stain)), look.z);

    vec2 l = lightAt(p + (nw.w > .5 ? n * .5 : vec3(0., .25, 0.)));
    vec4 g = vec4(0.);
    vec3 sunVis = vec3(0.), lampLight = vec3(0.), way = vec3(0.);
    {   // Upscale of the half resolution light: only from the same surface.
        vec2 size = vec2(textureSize(gi, 0)), f = uv * size - .5, base = (floor(f) + .5) / size; f = fract(f);
        vec3 q = abs(n);
        float faces = max(q.x, max(q.y, q.z)) < .985 ? 0. : (q.x > .9 ? 1. : q.y > .9 ? 2. : 3.) + (n.x + n.y + n.z > 0. ? 3. : 0.);
        float total = 0., low = 1.e9, high = 0.; vec4 share;
        for (int i = 0; i < 4; i++) {
            vec2 o = vec2(i & 1, i >> 1), at = base + o / size;
            vec3 s = textureLod(gi, at, 0.).rgb;
            vec4 d = textureLod(gi3, at, 0.);
            float k = 1. / (.01 + abs(s.b - dist) / dist) * (abs(d.a - faces) < .1 ? 1. : .05);
            float w = (mix(1. - f.x, f.x, o.x) * mix(1. - f.y, f.y, o.y) + .02) * k;
            low = min(low, k); high = max(high, k); share[i] = w;
            g.x += s.r * w; way += d.xyz * w; total += w;
        }
        if (low > high * .7) {   // one even surface: plain filtering does the same
            sunVis = textureLod(gi1, uv, 0.).rgb * total;
            lampLight = textureLod(gi2, uv, 0.).rgb * total;
        } else for (int i = 0; i < 4; i++) {
            vec2 at = base + vec2(i & 1, i >> 1) / size;
            sunVis += textureLod(gi1, at, 0.).rgb * share[i];
            lampLight += textureLod(gi2, at, 0.).rgb * share[i];
        }
        g /= total; sunVis /= total; lampLight /= total; way /= total;
    }
    if (holder) lampLight = limited(lampLight, .8);
    float ao = g.x, open = l.x * l.x;

    // Damp walls, soaked ground and puddles.
    float exposed = smoothstep(.70, .95, l.x) * hasSky;
    float soak = clamp(look.w * (.35 + .5 * smoothstep(.4, .7, stain)) + weather.y * exposed, 0., 1.) * (1. - green * .5) * (leafy ? 0. : 1.);
    float flat1 = smoothstep(.7, .95, n.y) * nw.w * (1. - smoothstep(.02, .3, green));
    float pool = textureLod(noise3, vec3(p.xz / 13., .53), 0.).r * .6 + textureLod(noise3, vec3(p.xz / 4.7, .11), 0.).r * .4;
    float puddle = flat1 * smoothstep(.60 - .20 * weather.y * exposed, .70 - .16 * weather.y * exposed, pool) * clamp(look.w * .9 * look.z + weather.y * exposed, 0., 1.);    // dry weather has puddles only with dirt
    float rough = mix(mix(.86, .46, soak), .07, puddle);
    if (m.on) rough = mix(mix(m.rough, m.rough * .72, soak), .07, puddle);
    albedo *= 1. - .42 * max(soak, puddle) * (m.on ? 1. - m.metal : 1.);
    bumped = normalize(mix(bumped, n, puddle));
    // Polished stone, ice and metal blocks.
    float polished = step(.95, kind) * step(kind, .97) * inside, metal = step(.91, kind) * step(kind, .93) * inside;
    if (m.on) metal *= step(.8, m.metal);      // machines of iron: only bare metal of their picture is a mirror
    rough = mix(rough, .20, max(polished, metal));
    bumped = normalize(mix(bumped, n, .75 * max(polished, metal)));

    vec3 eyeDir = -ray;
    vec3 light = vec3(0.), shine = vec3(0.);
    // Sky from above, dim bounce from below.
    float up = .5 + .5 * bumped.y;
    light += skyAmbient * open * mix(.34, 1., up) * hasSky;
    light += dimension * mix(.6, 1.1, up);
    light += vec3(.0030, .0036, .0046);
    light += vec3(.55, .65, .85) * weather.z * open * 2.2;

    // Rays that ran out of steps under the ground must not count as light.
    vec3 vis = sunVis * mix(smoothstep(.12, .6, l.x), smoothstep(.02, .22, l.x), inside);
    if (gray(vis) > .001) {
        vis *= cloudShade(p);
        if (m.on) vis *= reliefLight(m, sun);
        float thin = leafy ? .8 : max(green * (1. - .35 * nw.w), 1. - nw.w);
        float wrap = mix(max(dot(bumped, sun), 0.), .42 + .3 * max(dot(bumped, sun), 0.), thin);
        light += sunColor * vis * wrap;
        light += sunColor * vis * vec3(.85, 1., .35) * green * pow(max(dot(ray, sun), 0.), 5.) * 1.2;
        shine += sunColor * vis * ggx(bumped, eyeDir, sun, max(rough, .12));
    }
    // Lamps: brightness and colour come from the traced pass, the relief of the surface is added here.
    if (gray(lampLight) > .0004) {
        float len = length(way);
        vec3 dir = len > 1.e-5 ? way / len : n;
        float relief = clamp((.25 + .85 * max(dot(bumped, dir), 0.)) / (.25 + .85 * max(dot(n, dir), 0.)), .35, 1.9);
        if (m.on) {     // carved deep enough for real light and shade, a part of the light comes from all around
            float sure = clamp(len / max(gray(lampLight), 1.e-5) * 1.6, 0., 1.);
            relief = mix(1., clamp(max(dot(bumped, dir), 0.) / max(dot(n, dir), .25), 0., 2.2) * reliefLight(m, dir), .86 * sure);
            lampLight *= mix(1., min(relief, 1.), .5);
        }
        light += lampLight * mix(1., relief, nw.w);
        // Dull surfaces have one broad gleam, smooth ones a highlight for every lamp.
        float each = inside * step(.5, lampCount) * (1. - smoothstep(.60, .68, rough));
        shine += lampLight * ggx(bumped, eyeDir, dir, max(rough, .3)) * .6 * (1. - each);
        if (each > .01) {
            // A highlight for every lamp; how much of it gets here is known from all of them together.
            vec3 all = vec3(1.e-4), gleam = vec3(0.);
            vec3 at = p + n * .04;
            for (int i = 0; i < 24; i++) {
                uint id = lampIndex(p, i);
                if (id == 0u) break;
                Lamp a = lampAt(id, at);
                vec3 e = lampPower(a), to = normalize(a.to);
                all += e * max(dot(n, to), 0.);
                gleam += e * ggx(bumped, eyeDir, to, clamp(rough + a.size * .12, .14, 1.));
            }
            shine += gleam * min(lampLight / all, vec3(1.)) * each;
        }
    }
    if (lamp.w > .01) {
        vec3 from = toWorld(vec3(.32, -.28, -.15)) - delta;
        float d2 = dot(from, from); vec3 dir = from * inversesqrt(d2);
        vec3 e = lamp.rgb * lamp.w * 5.5 / (1.4 + d2 * .62);
        e *= 1. - smoothstep(10., 24., dist);
        if (m.on) e *= reliefLight(m, dir);
        light += e * mix(max(dot(bumped, dir), 0.), .6, 1. - nw.w);
        shine += e * ggx(bumped, eyeDir, dir, max(rough, .2));
    }
    if (m.on) {     // iron mirrors in its own colour and has hardly any other
        shine *= mix(vec3(1.), m.color * 22. + 1., m.metal);
        albedo *= 1. - .35 * m.metal;
    }
    // Occlusion bites hardest where there is no direct light.
    vec3 bounce = mix(vec3(ao), vec3(1.), albedo * .45);
    vec3 col = albedo * light * mix(bounce, vec3(1.), gray(vis) * .45) + shine * mix(.35, 1., ao);
    vec3 self = pow(src, vec3(2.2)) * 3.6;
    col = mix(col, self, glow);
    if (m.on) col = mix(col, m.color * (2.2 + 2.6 * m.color.g) * flicker, m.glow);
    // Water beyond the light volume has no surface to reflect with: give it the colour of the mirrored sky.
    float lake = smoothstep(.16, .30, paint.b - max(paint.r, paint.g) + .10 * smoothstep(160., 260., dist)) * (1. - inVolume(p)) * (1. - glow);
    col = mix(col, horizon * .38 + sunColor * .01, lake * hasSky);
    if (max(eye.y, p.y) > 172. && hasSky > .5) {
        vec4 c = textureLod(clouds, uv, 0.);
        col = col * c.a + c.rgb;
    }
    // How mirror-like the surface is, for the reflection pass.
    // 0..1 = wet or polished, 1..2 = metal, 3 = water beyond the light volume.
    float mirror = clamp(max(max(puddle, polished * .55), soak * soak * .42 * step(.5, nw.w)) * (1. - glow), 0., 1.);
    if (metal > .5) mirror = 1.8;
    if (lake * hasSky > .5 && n.y > .6) mirror = 3.;
    result = vec4(col, mirror);
}
