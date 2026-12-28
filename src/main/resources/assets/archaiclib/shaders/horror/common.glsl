// Shared by every pass of the Horror pipeline. World positions are "eye + delta": eye is the camera
// position modulo 4096 (a multiple of the light volume size), delta the vector from the camera.
in vec2 uv;
layout(location = 0) out vec4 result;

uniform sampler2D scene, depthMap; // depthMap: r = distance along the view axis in blocks, g = 1 on far terrain of other mods
uniform sampler3D volume, noise3;
uniform usampler3D skips;          // per block, how far a ray may jump from it: LightVolume.jumps
uniform sampler3D tints;          // per block, square root of: colour of solids, of light behind glass, of lamps; a = brightness of a lamp
uniform sampler3D lampData;       // two texels per lamp: position, size | colour, range
uniform usampler3D lampCells;     // up to 64 lamps (index + 1), strongest first, for every 8x8x8 blocks
uniform mat4 proj, projInv, view, viewInv, prevProj, prevView;
uniform vec3 eye, moved;          // moved = camera - previous camera
uniform vec3 sun, sunColor, skyAmbient, zenith, horizon, duskColor;
uniform vec3 dimension;           // ambient light of worlds without a sky
uniform vec4 weather;             // rain, wetness, lightning, night
uniform vec4 lamp;                // colour of the held light (rgb), brightness
uniform vec4 medium;              // 0 air, 1 water, 2 lava, 3 blind | sky at the eye | fog amount | fog of other mods
uniform vec2 pixel;               // 1 / full resolution
uniform float pace;               // length of this frame, 1 = a sixtieth of a second, at most 4
uniform float time, frame, hasSky, flicker, quality, rangeBlocks, hasWater, lampCount, farRange;
uniform float movers;             // lamps that are no blocks, such as dropped torches: the last 16 places of lampData

const vec3 VOLUME = vec3(256., 128., 256.);
const ivec3 MASK = ivec3(255, 127, 255);
const vec3 FIRE = vec3(1., .43, .13);
const float PI = 3.14159265;

vec3 limited(vec3 c, float top) { return c * min(1., top / max(max(c.r, max(c.g, c.b)), 1.e-5)); } // keeps the hue
float gray(vec3 c) { return dot(c, vec3(.2126, .7152, .0722)); }
float hash12(vec2 p) {
    vec3 h = fract(p.xyx * .1031);
    h += dot(h, h.yzx + 33.33);
    return fract((h.x + h.y) * h.z);
}
float hash13(vec3 p) {
    p = fract(p * .1031);
    p += dot(p, p.zyx + 31.32);
    return fract((p.x + p.y) * p.z);
}
float dither() {
    return fract(52.9829189 * fract(dot(gl_FragCoord.xy + 5.588238 * mod(frame, 64.), vec2(.06711056, .00583715))));
}

vec3 viewPos(vec2 t, float d) {
    vec4 v = projInv * vec4(t * 2. - 1., 1., 1.);
    return vec3(v.xy / -v.z, -1.) * d;
}
vec3 viewAt(vec2 t) { return viewPos(t, textureLod(depthMap, t, 0.).r); }
float depthAt(vec2 t) { return -textureLod(depthMap, t, 0.).r; } // z in view space, negative in front of the camera
vec3 toWorld(vec3 v) { return mat3(viewInv) * v; }
vec3 toView(vec3 v) { return mat3(view) * v; }
vec3 rayAt(vec2 t) { return normalize(toWorld(viewPos(t, 1.))); }
bool isSky(float d) { return d > 9.e5; }

// Where a point was on the previous frame. z < 0 when it was behind the camera.
vec3 previousUv(vec3 delta) {
    vec4 c = prevProj * vec4(mat3(prevView) * (delta + moved), 1.);
    return vec3(c.xy / c.w * .5 + .5, c.w);
}

// Normal of the nearest surface, built from the closer neighbour on each axis. w = trust in it.
vec4 normalAt(vec2 t, vec3 p) {
    vec3 r = viewAt(t + vec2(pixel.x, 0.)) - p, l = p - viewAt(t - vec2(pixel.x, 0.));
    vec3 u = viewAt(t + vec2(0., pixel.y)) - p, d = p - viewAt(t - vec2(0., pixel.y));
    vec3 a = abs(r.z) < abs(l.z) ? r : l, b = abs(u.z) < abs(d.z) ? u : d;
    vec3 n = cross(a, b);
    n = toWorld(n * inversesqrt(max(dot(n, n), 1.e-20)));
    float bend = (abs(r.z - l.z) + abs(u.z - d.z)) / (.02 + .012 * -p.z);
    vec3 q = abs(n);
    float axis = max(q.x, max(q.y, q.z));
    if (axis > .985) n = sign(n) * step(vec3(.985), q);
    return vec4(n, axis > .985 ? 1. : 1. - smoothstep(.4, 2.5, bend));
}

// Which of the six ways a block face looks, 0 = something slanted.
float facesOf(vec3 n) {
    vec3 q = abs(n);
    return max(q.x, max(q.y, q.z)) < .985 ? 0. : (q.x > .9 ? 1. : q.y > .9 ? 2. : 3.) + (n.x + n.y + n.z > 0. ? 3. : 0.);
}

// 1 near the camera, 0 where the light volume ends.
float inVolume(vec3 p) {
    vec3 d = abs(p - eye) / vec3(108., 48., 108.);
    return 1. - smoothstep(.85, 1., max(d.x, max(d.y, d.z)));
}
// x = sky light, y = block light, both 0..1; solid cells do not darken their neighbours.
vec2 lightAt(vec3 p) {
    vec3 c = textureLod(volume, p / VOLUME, 0.).rgb;
    return mix(vec2(hasSky, 0.), min(c.gb / max(1. - c.r, .12), 1.), inVolume(p));
}
// Kinds of blocks, LightVolume writes them.
float codeAt(ivec3 c) { return texelFetch(volume, c & MASK, 0).a; }
bool isSolid(float c) { return c > .9; }
bool isLeaves(float c) { return c > .25 && c < .4; }
bool isPartial(float c) { return c > .4 && c < .55; }
bool isGlass(float c) { return c > .55 && c < .75; }      // panes included
bool isLampOnly(float c) { return c > .05 && c < .1; }    // torches and the like
vec4 tintAt(ivec3 c) { vec4 t = texelFetch(tints, c & MASK, 0); return vec4(t.rgb * t.rgb, t.a); }

// Normal like normalAt. Leaves are full of holes, normals from their depth jump about with every step of the camera:
// theirs comes from the side of the block the point lies on.
vec4 surfaceAt(vec2 t, vec3 v, vec3 delta, out bool leafy) {
    leafy = false;
    vec3 p = eye + delta;
    if (dot(v, v) < 6400. && inVolume(p) > .01) {
        vec3 f = abs(p - floor(p + .5));
        float m = min(f.x, min(f.y, f.z));
        if (m < .012 + .0004 * -v.z) {
            vec3 on = f.x <= m ? vec3(1., 0., 0.) : f.y <= m ? vec3(0., 1., 0.) : vec3(0., 0., 1.);
            vec3 n = on * (1. - 2. * step(0., delta));
            if (isLeaves(codeAt(ivec3(floor(p - n * .5))))) { leafy = true; return vec4(n, 1.); }
        }
    }
    return normalAt(t, v);
}

// Position of a ray in the voxel grid. A step leaves the block, or the biggest cube around it (4, 8 or 16 blocks
// wide) that is empty: one fetch tells both what is here and how far to go next.
const int CASTERS = 0, WATERS = 1, GLASSES = 2;
struct Walk { vec3 from, dir, inv; ivec3 cell; float hit; vec3 face; uint here; };
uint skipAt(ivec3 c) { return texelFetch(skips, c & MASK, 0).r; }
Walk startWalk(vec3 p, vec3 d) {
    Walk w;
    w.from = p;
    w.dir = step(vec3(0.), d) * 2. - 1.;
    w.inv = w.dir / max(abs(d), vec3(1.e-5));
    w.cell = ivec3(floor(p));
    w.hit = 0.;
    w.face = vec3(0.);
    w.here = skipAt(w.cell);
    return w;
}
// Distance at which the ray leaves the block it is in.
float leaving(Walk w) {
    vec3 t = (vec3(w.cell) + w.dir * .5 + .5 - w.from) * w.inv;
    return min(t.x, min(t.y, t.z));
}
// True when there is something of the wanted kind in the block it came to.
bool walk(inout Walk w, vec3 d, int wanted) {
    int k = wanted == CASTERS ? int(w.here & 7u) : int(w.here >> (1 + 2 * wanted)) & 3;
    k = k < 2 ? 0 : wanted == CASTERS ? k : k * 2 - 2;
    ivec3 low = (w.cell >> k) << k, high = low + (1 << k) - 1;
    vec3 t = (vec3(low) + (w.dir * .5 + .5) * float(1 << k) - w.from) * w.inv;
    w.hit = min(t.x, min(t.y, t.z));
    vec3 on = t.x <= w.hit ? vec3(1., 0., 0.) : t.y <= w.hit ? vec3(0., 1., 0.) : vec3(0., 0., 1.);
    // The crossed axis is set exactly, the others are kept inside the cube that was left.
    ivec3 c = clamp(ivec3(floor(w.from + d * w.hit)), low, high);
    ivec3 next = ivec3(mix(vec3(low - 1), vec3(high + 1), w.dir * .5 + .5));
    w.cell = ivec3(mix(vec3(c), vec3(next), on));
    w.face = -w.dir * on;
    w.here = skipAt(w.cell);
    return (wanted == CASTERS ? w.here & 7u : (w.here >> (1 + 2 * wanted)) & 3u) == 0u;
}

// How much light comes along a ray: nothing through solid blocks, ragged spots through leaves, coloured light
// through glass. Panes of different colours one after another filter one another.
// spots = 0: leaves let the same share of light through everywhere, without the spots.
vec3 traceLight(vec3 p, vec3 d, float limit, int steps, float spots) {
    Walk w = startWalk(p, d);
    ivec3 e = ivec3(floor(eye));
    vec3 light = vec3(1.), last = vec3(-1.);
    for (int i = 0; i < steps; i++) {
        bool any1 = walk(w, d, CASTERS);
        if (w.hit >= limit) break;
        ivec3 o = abs(w.cell - e);
        if (o.x > 110 || o.y > 54 || o.z > 110) break;
        if (!any1) continue;
        float code = codeAt(w.cell);
        if (isSolid(code)) return vec3(0.);
        if (isLeaves(code)) {
            light *= spots > 0. ? mix(.5, hash13(floor((p + d * w.hit) * 5.) + .5) < .52 ? .12 : .92, spots) : .5;
            if (light.g < .03) return vec3(0.);
        } else if (isGlass(code)) {
            vec3 t = tintAt(w.cell).rgb;
            light *= distance(t, last) < .01 ? mix(vec3(1.), t, .3) : t;
            last = t;
        }
    }
    return light;
}

vec3 traceLight(vec3 p, vec3 d, float limit, int steps) { return traceLight(p, d, limit, steps, 0.); }

// Lamps near a point. Positions repeat every 256 blocks, like the light volume.
struct Lamp { vec3 to; float size; vec3 color; float range; };
uint lampIndex(vec3 p, int i) {
    ivec3 c = (ivec3(floor(p)) >> 3) & ivec3(31, 15, 31);
    return texelFetch(lampCells, ivec3(c.x * 8 + (i & 7), c.y * 8 + (i >> 3), c.z), 0).r;
}
Lamp lampAt(uint id, vec3 p) {
    int k = int(id) - 1;
    vec4 a = texelFetch(lampData, ivec3((k & 63) * 2, k >> 6, 0), 0), b = texelFetch(lampData, ivec3((k & 63) * 2 + 1, k >> 6, 0), 0);
    vec3 d = a.xyz - p;
    d.xz = mod(d.xz + 128., 256.) - 128.;
    // Fire flickers, electric and magic light does not.
    return Lamp(d, a.w, b.rgb * mix(1., flicker, smoothstep(.45, .8, (b.r - b.b) / max(b.r, 1.e-4))), b.w);
}
vec3 lampPower(Lamp l) {
    float d2 = dot(l.to, l.to), x = d2 / (l.range * l.range), w = max(1. - x * x, 0.);
    return l.color * w * w / (d2 + .55 + l.size * l.size * .4);
}
// Light of the vanilla light map in the colour of the lamps around: it knows about walls, but not about directions.
vec3 blockGlow(vec3 p, float level) {
    if (level < .02) return vec3(0.);
    float b = level * level; b = b * b * (.35 + .65 * level);
    vec3 hue = FIRE;
    if (lampCount > .5) {
        vec3 sum = vec3(0.);
        for (int i = 0; i < 16; i++) {
            uint id = lampIndex(p, i);
            if (id == 0u) break;
            sum += lampPower(lampAt(id, p));
        }
        float top = max(sum.r, max(sum.g, sum.b));
        if (top > 1.e-5) hue = mix(FIRE, sum / top, inVolume(p));
    }
    return hue * b * 3.4;
}

// What a ray meets among the blocks.
struct Hit { vec3 pos, face, through; vec4 tint; bool found, escaped; };
Hit traceHit(vec3 p, vec3 d, int steps) {
    Walk w = startWalk(p, d);
    ivec3 e = ivec3(floor(eye));
    Hit h = Hit(p, vec3(0.), vec3(1.), vec4(0.), false, false);
    for (int i = 0; i < steps; i++) {
        bool any1 = walk(w, d, CASTERS);
        ivec3 o = abs(w.cell - e);
        if (o.x > 110 || o.y > 54 || o.z > 110) { h.escaped = true; return h; }
        if (!any1) continue;
        float code = codeAt(w.cell);
        if (code < .05) continue;
        if (isGlass(code)) { h.through *= tintAt(w.cell).rgb; continue; }
        bool flame = false;
        if (isLampOnly(code)) {
            vec3 c = vec3(w.cell) + .5 - p;
            flame = length(cross(c, d)) < .16;
        }
        if (flame || isSolid(code) || isLeaves(code) || isPartial(code)) {
            h.pos = p + d * w.hit;
            h.face = w.face;
            h.tint = tintAt(w.cell);
            h.found = true;
            return h;
        }
    }
    return h;
}
vec3 radiance(Hit h, int steps) {
    if (h.tint.a > .01) return h.tint.rgb * (.4 + 5. * h.tint.a * h.tint.a) * h.through;
    vec3 q = h.pos + h.face * .5;
    vec2 l = lightAt(q);
    vec3 light = skyAmbient * l.x * l.x * hasSky * .8 + dimension + blockGlow(q, l.y) * .6;
    float side = dot(h.face, sun);
    if (side > 0. && l.x > .1 && hasSky > .5)
        light += sunColor * side * traceLight(h.pos + h.face * .04, sun, 1.e9, steps) * smoothstep(.1, .4, l.x);
    return h.tint.rgb * light * h.through;
}

// First water surface between the eye and the scene. Returns distance, writes its normal.
float findWater(vec3 ray, float limit, out vec3 n) {
    n = vec3(0., 1., 0.);
    Walk w = startWalk(eye, ray);
    ivec3 e = w.cell;
    for (int i = 0; i < 96; i++) {
        bool any1 = walk(w, ray, WATERS);
        ivec3 c = w.cell;
        float hit = w.hit;
        if (hit > limit) return -1.;
        ivec3 o = abs(c - e);
        if (o.x > 104 || o.y > 50 || o.z > 104) return -1.;
        if (!any1) continue;
        float code = codeAt(c);
        if (code > .1 && code < .22) {
            float above = codeAt(c + ivec3(0, 1, 0));
            if (above > .1 && above < .22) { n = w.face; return hit; }
            float leave = leaving(w);
            float surf = (float(c.y) + .885 - eye.y) / ray.y;
            if (ray.y < 0. && surf <= leave) return surf < limit ? max(surf, hit) : -1.;
        }
    }
    return -1.;
}

// Is there water (x) or glass (y) on the way? One walk for both, glass behind the water does not count.
bvec2 findBoth(vec3 ray, float limit) {
    Walk w = startWalk(eye, ray);
    ivec3 e = w.cell;
    bvec2 found = bvec2(false);
    for (int i = 0; i < 96; i++) {
        uint a = (w.here >> 3) & 3u, b = found.y ? 3u : (w.here >> 5) & 3u;
        // The nearer of the two jumps, whichever kind it is for.
        walk(w, ray, a <= b ? WATERS : GLASSES);
        ivec3 o = abs(w.cell - e);
        if (w.hit > limit || o.x > 104 || o.y > 50 || o.z > 104) break;
        if (((w.here >> 3) & 3u) == 0u) { found.x = true; break; }
        if (((w.here >> 5) & 3u) == 0u) found.y = true;
    }
    return found;
}

// First full block of glass between the eye and the scene.
float findGlass(vec3 ray, float limit, out vec3 n, out vec3 tint) {
    n = vec3(0., 1., 0.); tint = vec3(1.);
    Walk w = startWalk(eye, ray);
    ivec3 e = w.cell;
    for (int i = 0; i < 80; i++) {
        bool any1 = walk(w, ray, GLASSES);
        if (w.hit > limit) return -1.;
        ivec3 o = abs(w.cell - e);
        if (o.x > 104 || o.y > 50 || o.z > 104) return -1.;
        if (!any1) continue;
        float code = codeAt(w.cell);
        if (code > .55 && code < .65) { n = w.face; tint = tintAt(w.cell).rgb; return w.hit; }
    }
    return -1.;
}

float henyey(float c, float g) {
    float g2 = g * g;
    return (1. - g2) / (4. * PI * pow(max(1. + g2 - 2. * g * c, 1.e-3), 1.5));
}

// Slow light is traced for one pixel out of 2x2 per frame, into a small dense texture, the pixels taking turns; "settle"
// and "soften" put the whole picture together from these and the previous frame.
uniform vec2 part;                // which of the four it is now
vec2 tracedUv(vec2 size) { return (floor(gl_FragCoord.xy) * 2. + part + .5) / size; }
// The four traced pixels around a pixel: nearest texel below, share of the next one.
ivec2 tracedAt(out vec2 f) {
    vec2 g = (floor(gl_FragCoord.xy) - part) * .5;
    f = fract(g);
    return ivec2(floor(g));
}
// Weight of the history: w at 60 frames per second, the same time to settle at any other rate.
float keep(float w) { return pow(w, clamp(pace, .3, 4.)); }

// Clear air behind the clouds.
vec3 skyBase(vec3 ray) {
    float h = max(ray.y, 0.), facing = max(dot(ray, sun), 0.);
    vec3 air = mix(horizon, zenith, 1. - exp(-h * 4.2));
    vec2 flat2 = normalize(ray.xz + 1.e-5);
    float side = max(dot(flat2, normalize(sun.xz + 1.e-5)), 0.);
    air += duskColor * exp(-h * 5.5) * (.18 + .82 * side * side * side);
    return air + sunColor * (.010 * pow(facing, 8.) + .035 * pow(facing, 90.));
}

float cloudDensity(vec3 p, bool fine) {
    float h = (p.y - 172.) / 150.;
    if (h <= 0. || h >= 1.) return 0.;
    vec3 q = p + vec3(time * 1.7, 0., time * .6);
    float region = textureLod(noise3, vec3(q.xz / 2300., .37), 0.).r;
    float cover = mix(.40, .60, region) + .22 * weather.x;
    vec4 a = textureLod(noise3, q / vec3(420., 330., 420.), 0.);
    float body = a.r * .62 + a.g * .38;
    // Flat heavy bellies, towering ragged tops.
    float shape = smoothstep(0., .13, h) * (1. - smoothstep(.25 + .55 * region, 1., h));
    float d = body * shape - (1. - cover);
    if (d <= 0.) return 0.;
    if (fine) {
        vec4 b = textureLod(noise3, q / 88. + vec3(0., time * .004, 0.), 0.);
        float erode = mix(1. - b.g, b.g, clamp(h * 3., 0., 1.)) * .7 + b.b * .3;
        d -= erode * .13 * (1. - smoothstep(.0, .35, d));
    }
    return clamp(d * 4.5, 0., 1.);
}

// Soft moving patches of shade under the cloud deck.
float cloudShade(vec3 p) {
    float t = (215. - p.y) / max(sun.y, .15);
    float d = cloudDensity(p + sun * t, false);
    return 1. - .74 * smoothstep(0., .55, d);
}
