// Blocks of the Gothic pack: their pictures have a height, the eye and the light go into it.
uniform usampler3D stuff;                   // what every block is made of, ReliefTextures.code
uniform sampler2DArray paints, reliefs;     // colour, height | normal (right, down), roughness, .5 = metal 1 = glow
uniform vec3 eyeBlock, eyeIn;               // whole and broken part of eye: positions exact to a fraction of a texel
uniform vec3 carved;                        // 1 if the pack is on, depth, shadows
uniform vec3 cracked[4];                    // blocks that are being broken

// Depth in blocks, the same as DEPTH in tools/gothic/gothic.py.
const float DEEP[10] = float[10](.040, .075, .045, .045, .060, .060, .10, .09, .13, .13);

struct Relief { bool on, broken; vec3 face, across, down, color, n; vec2 uv; float layer, depth, under, lod, rough, metal, glow; };

int layerOf(uint code, vec3 n) {
    bool side = abs(n.y) < .5;
    if (code <= 2u) return 0;
    if (code <= 6u) return code == 6u || abs(code == 3u ? n.y : code == 4u ? n.x : n.z) < .5 ? 1 : 2;
    if (code == 7u) return n.y > .5 ? 3 : n.y < -.5 ? 0 : n.x + n.z < 0. ? 5 : 4;
    if (!side) return 7;
    uint way = (code - 8u) & 3u;
    vec3 front = way == 0u ? vec3(0., 0., -1.) : way == 1u ? vec3(0., 0., 1.) : way == 2u ? vec3(-1., 0., 0.) : vec3(1., 0., 0.);
    return dot(front, n) < .5 ? 6 : code >= 12u ? 9 : 8;
}
bool endless(float layer) { return layer < 1.5; }

// How far below the face the surface lies, 0..1.
float under(Relief r, vec2 t) {
    if (!endless(r.layer)) { vec2 b = floor(r.uv); t = clamp(t, b + .001, b + .999); }
    return 1. - textureLod(paints, vec3(t, r.layer), r.lod).a;
}

Relief reliefAt(vec3 ray, vec3 delta, float dist, vec3 seen, float inside) {
    Relief r;
    r.on = r.broken = false;
    if (carved.x < .5 || inside < .5) return r;
    vec3 q = eyeIn + delta, f = abs(q - floor(q + .5)), a = abs(seen);
    float slack = .004 + .0006 * dist;
    vec3 axis;
    if (max(a.x, max(a.y, a.z)) > .985) axis = step(vec3(.985), a);
    else {          // Edges: the depth buffer has no normal there, the grid has.
        float m = min(f.x, min(f.y, f.z));
        if (m > slack) return r;
        axis = f.x <= m ? vec3(1., 0., 0.) : f.y <= m ? vec3(0., 1., 0.) : vec3(0., 0., 1.);
    }
    vec3 n = axis * (1. - 2. * step(0., ray));
    float off = dot(f, axis);
    ivec3 cell = ivec3(eyeBlock) + ivec3(floor(q - n * .25));
    uint code = texelFetch(stuff, cell & MASK, 0).r;
    if (code == 0u || off > slack && (code != 2u || abs(off - .5) > slack)) return r;
    if (isSolid(codeAt(cell + ivec3(n))) && off <= slack) return r;

    r.on = true;
    r.face = n;
    r.layer = float(layerOf(code, n));
    r.across = abs(n.y) > .5 ? vec3(1., 0., 0.) : vec3(n.z, 0., -n.x);
    r.down = abs(n.y) > .5 ? vec3(0., 0., n.y) : vec3(0., -1., 0.);
    if ((code == 4u || code == 5u) && r.layer == 1.) {      // lying logs
        r.down = code == 4u ? vec3(1., 0., 0.) : vec3(0., 0., 1.);
        r.across = cross(n, r.down);
    }
    for (int i = 0; i < 4; i++) if (all(lessThan(abs(cracked[i] - vec3(cell - ivec3(eyeBlock))), vec3(.5)))) r.broken = true;

    // The place on the plane of the face itself, without the steps of the depth buffer, and its change to the next pixel.
    float plane = floor(dot(q, n) * 2. + .5) * .5 - dot(eyeIn, n), facing = min(dot(ray, n), -.001);
    vec3 at = eyeIn + ray * (plane / facing);
    r.uv = vec2(dot(at, r.across), dot(at, r.down));
    vec3 rx = rayAt(uv + vec2(pixel.x, 0.)), ry = rayAt(uv + vec2(0., pixel.y));
    vec3 px = eyeIn + rx * (plane / min(dot(rx, n), -.001)), py = eyeIn + ry * (plane / min(dot(ry, n), -.001));
    vec2 dx = vec2(dot(px, r.across), dot(px, r.down)) - r.uv, dy = vec2(dot(py, r.across), dot(py, r.down)) - r.uv;
    r.lod = max(log2(1024. * min(length(dx), length(dy)) + 1.e-6), 0.);

    // Into the relief until the ray is below the surface.
    r.depth = DEEP[int(r.layer)] * carved.y * (1. - smoothstep(22., 40., dist));
    r.under = 0.;
    vec2 t = r.uv;
    if (r.depth > .001) {
        vec2 slide = vec2(dot(ray, r.across), dot(ray, r.down)) / max(-facing, .14) * r.depth;
        int count = int(mix(44., 12., clamp(-facing, 0., 1.)) * (.7 + .3 * quality) * (dist > 12. ? .6 : 1.));
        float s = 1. / float(count), z = 0., was = 0., h = 0., old = 0.;
        for (int i = 0; i <= count; i++) {
            h = under(r, r.uv + slide * z);
            if (z >= h) break;
            was = z; old = h; z += s;
        }
        for (int i = 0; i < 5; i++) {
            float m = (was + z) * .5;
            if (m >= under(r, r.uv + slide * m)) z = m; else was = m;
        }
        r.under = z;
        t = r.uv + slide * z;
    }
    if (!endless(r.layer)) t = clamp(t, floor(r.uv) + .001, floor(r.uv) + .999);
    vec4 b = textureGrad(reliefs, vec3(t, r.layer), dx, dy);
    r.color = textureGrad(paints, vec3(t, r.layer), dx, dy).rgb;
    vec2 k = (b.xy * 2. - 1.) * min(carved.y, 1.3);
    r.n = normalize(r.across * k.x + r.down * k.y + n * sqrt(max(1. - dot(k, k), .04)));
    r.rough = b.z;
    r.glow = smoothstep(.70, .92, b.a);
    r.metal = smoothstep(.15, .42, b.a) * (1. - r.glow);
    vec2 cell2 = floor(r.uv);
    r.uv = t;
    if (!endless(r.layer)) r.uv = clamp(t, cell2 + .002, cell2 + .998);
    return r;
}

// Light that gets to the bottom of the relief from this side.
float reliefLight(Relief r, vec3 to) {
    float up = dot(to, r.face);
    if (carved.z < .5 || r.depth < .001 || r.under < .02 || up <= 0.) return 1.;
    vec2 slide = vec2(dot(to, r.across), dot(to, r.down)) / max(up, .12) * r.depth;
    float dark = 0.;
    for (int i = 1; i <= 14; i++) {
        float s = float(i) / 15.; s *= s;                    // short steps first
        float gap = r.under * (1. - s) - under(r, r.uv + slide * r.under * s);
        dark = max(dark, (gap - .015) * mix(9., 4., s));        // far edges cast softer shadows
    }
    return 1. - clamp(dark, 0., 1.);
}
