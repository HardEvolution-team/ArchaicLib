#version 120
#include "common.glsl"

// Template (per vertex): x = blade index, y = t along the blade 0..1, z = side -1..1,
// w = 1 for the ground quad (then z/y are its corners)
attribute vec4 aTemplate;
// Instance (per grass block), 20 bytes
attribute vec3 aLocalPos;    // block position inside the chunk; y is the top surface
attribute vec3 aColor;       // biome grass colour
attribute vec4 aLightBlock;  // corner block light (x0z0, x1z0, x0z1, x1z1), 0..240
attribute vec4 aLightSky;    // corner sky light

uniform sampler2D NoiseMap;  // unit 3, tiling: r = meadow height, g = patches, b = gusts, a = fine clumps
uniform float NoiseFreq;     // tiles per block of the height field, 1 / power of two
uniform float BaseHeight;
uniform float HeightVariation;
uniform float BladeCurvature;
uniform float BladeWidth;
uniform float ColorVariation;
uniform float EnableAO;
uniform float Interaction;
uniform float TrampleOn;     // 0 = nothing is flattened anywhere, skip the four fetches

varying vec3 vAlbedo;
varying vec3 vNormal;
varying vec3 vRel;
varying vec3 vAmbient;       // lightmap * occlusion
varying vec3 vDirect;        // sun / moon light reaching this point
varying vec4 vBlade;         // x = t, y = side, z = close-up detail 0..1, w = translucency (-1 = ground)
varying vec2 vWorldXZ;
varying float vFog;

const vec2 R2 = vec2(0.7548776662, 0.5698402910);
const float CLUMPS = 9.0;

vec4 noiseAt(vec2 uv) { return texture2DLod(NoiseMap, uv, 0.0); }

vec4 hash42(vec2 p) {
    vec4 p4 = fract(p.xyxy * vec4(0.1031, 0.1030, 0.0973, 0.1099));
    p4 += dot(p4, p4.wzxy + 33.33);
    return fract((p4.xxyz + p4.yzzw) * p4.zywx);
}

vec2 cornerLight(vec2 uv) {
    vec4 w = vec4((1.0 - uv.x) * (1.0 - uv.y), uv.x * (1.0 - uv.y), (1.0 - uv.x) * uv.y, uv.x * uv.y);
    return vec2(dot(aLightBlock, w), dot(aLightSky, w));
}

// Biome colour pushed from the flat vanilla tint to the saturated yellow-green of a living lawn
vec3 livingGreen(vec3 c) {
    if (dot(c, c) < 0.02) c = vec3(0.35, 0.6, 0.25);
    float l = dot(c, vec3(0.299, 0.587, 0.114));
    c = clamp(mix(vec3(l), c, 1.20) * vec3(1.08, 1.05, 0.82), 0.0, 1.0);
    c.r = mix(c.r, min(c.r, c.g * 0.74), 0.75);   // lime, not mustard, in warm biomes
    return c;
}

void cull() { gl_Position = vec4(0.0, 0.0, 2.0, 1.0); }

void main() {
    vec3 blockRel   = ChunkOffset + aLocalPos;
    vec2 blockWorld = ChunkOrigin + aLocalPos.xz;
    vec3 green = livingGreen(aColor);

    // ── soil and thatch under the blades ──
    if (aTemplate.w > 0.5) {
        vec2 uv = vec2(aTemplate.z * 0.5 + 0.5, aTemplate.y);
        if (length(blockRel + vec3(0.5, 0.0, 0.5) - EyePos) > RenderDistance) { cull(); return; }
        vec3 rel = blockRel + vec3(uv.x, 0.0, uv.y);
        float d = length(rel - EyePos);
        rel.y += 0.003 + d * 0.0009;            // grows with distance: no z-fighting
        vec2 lm = cornerLight(uv);
        vAlbedo = green;
        vNormal = aColor;                       // vanilla tint, the far end fades into it
        vRel = rel;
        vAmbient = sampleLightmap(lm);
        vDirect = LightColor * sunVisibility(lm, blockWorld + uv);
        vBlade = vec4(smoothstep(RenderDistance * 0.55, RenderDistance * 0.92, d),
                      smoothstep(6.0, 26.0, d), 0.0, -1.0);
        vWorldXZ = blockWorld + uv;
        vFog = fogFactor(d);
        gl_Position = gl_ProjectionMatrix * (gl_ModelViewMatrix * vec4(rel, 1.0));
        return;
    }

    float id   = aTemplate.x;
    float t    = aTemplate.y;
    float side = aTemplate.z;

    vec2 blockKey = blockWorld + vec2(aLocalPos.y * 0.37, aLocalPos.y * 0.71);
    float seed = hash12(blockKey);

    // Cheapest possible rejection first: block centre distance is a lower bound within 0.71
    float centre = length(blockRel + vec3(0.5, 0.0, 0.5) - EyePos);
    if ((id + seed) / ElementCount > bladeKeep(max(centre - 0.71, 0.0)) * (1.0 + BLADE_FADE)) { cull(); return; }

    vec4 r = hash42(vec2(seed * 913.7, id + 1.7));

    // ── placement: most blades sit in tufts and fan out of them, the rest fills the gaps ──
    // Both sequences are low-discrepancy, so any prefix still covers the block evenly.
    vec2 origin = hash22(blockKey * 1.31);
    float k = mod(id, CLUMPS);
    vec4 cr = hash42(vec2(seed * 517.3, k + 31.0));
    float ang = r.x * TAU;
    vec2 dir = vec2(cos(ang), sin(ang));
    float rad = r.y;
    bool loose = r.w > 0.58;
    vec2 uv = loose ? fract(origin + id * R2)
                    : fract(origin + k * R2 + dir * rad * 0.15);
    vec3 basePos = blockRel + vec3(uv.x, 0.0, uv.y);
    vec2 bw = blockWorld + uv;
    float dist = length(basePos - EyePos);

    float vis = bladeVisibility(id, seed, dist);

    // ── meadow: height field, thin patches ──
    vec4 meadow = noiseAt(bw * NoiseFreq);
    vec4 fine = noiseAt(bw * 0.0625 + 0.37);
    float bald = 1.0 - smoothstep(0.10, 0.28, fine.g);
    float r5 = fract(r.x * 57.31 + r.z * 13.7);
    if (vis <= 0.0 || r5 < bald * 0.55) { cull(); return; }

    float canopy = (BaseHeight + meadow.r * HeightVariation) * (1.0 - bald * 0.35);
    float h = canopy * mix(0.40, 1.15, sqrt(r.z)) * mix(0.82, 1.16, cr.x);
    h *= mix(0.4, 1.0, vis);

    // Blade kinds: a few dry curled ones low in the sward, rare rosettes of broad weed leaves
    float dry = step(0.955 - 0.10 * smoothstep(0.55, 0.8, fine.g), r5) * ColorVariation;
    float weed = (loose || cr.w < 0.985 || meadow.g < 0.5) ? 0.0 : 1.0;
    h *= mix(1.0, 0.6, step(0.01, dry));
    if (weed > 0.5) h = canopy * mix(0.35, 0.6, r.z) * vis;

    // ── lean ──
    vec2 leanDir = loose ? dir : normalize(dir + (cr.yz - 0.5) * 1.1);
    float lean = loose ? mix(0.08, 0.75, r.y * r.y) : mix(0.10, 0.70, rad);
    lean = mix(lean, 1.05, max(step(0.01, dry), weed)) * BladeCurvature * 1.3;
    vec2 tip = leanDir * lean * h;

    // Blade plane is perpendicular to the lean; edge-on blades turn a little to the camera (no shimmer)
    float twist = (r5 - 0.5) * 1.6;
    vec2 sideXZ = vec2(-leanDir.y, leanDir.x);
    sideXZ = sideXZ * cos(twist) + leanDir * sin(twist);
    vec2 toCam = EyePos.xz - basePos.xz;
    toCam /= max(length(toCam), 1e-3);
    vec2 camPerp = vec2(-toCam.y, toCam.x);
    camPerp *= dot(sideXZ, camPerp) >= 0.0 ? 1.0 : -1.0;
    float turn = smoothstep(0.6, 1.0, abs(dot(sideXZ, toCam)));
    sideXZ = normalize(mix(sideXZ, camPerp, turn * 0.55 + 0.4 * smoothstep(10.0, 40.0, dist)));

    // ── wind: gust fronts read from the noise map, own oscillation per blade ──
    vec2 wdir = WindParams.xy;
    vec2 scroll = wdir * GameTime * WindParams.w;
    float gust = smoothstep(0.30, 0.72, noiseAt((bw - scroll * 3.4) * 0.015625).b);
    float freq = mix(1.7, 2.9, r.z);
    float osc = sin(GameTime * freq + r.x * TAU + bw.x * 0.6) * (0.25 + 0.75 * gust);
    float flut = sin(GameTime * freq * 3.3 + r.y * 23.0) * gust;
    vec2 wperp = vec2(-wdir.y, wdir.x);
    tip += (wdir * (0.06 + 0.40 * gust + 0.09 * osc) + wperp * (0.05 * osc + 0.04 * flut))
         * WindParams.z * h * (1.0 - 0.7 * weed);

    // ── trampling and the player's legs ──
    float squish = 0.0;
    if (TrampleOn > 0.5) {
        vec3 tr = sampleTrample(bw, aLocalPos.y);
        squish = clamp(tr.x, 0.0, 1.0);
        tip = mix(tip, (tr.yz + leanDir * 0.35) * h, squish * 0.92);
    }
    if (Interaction > 0.5) tip += playerPush(basePos, 0.85, 1.6) * h * 1.1;

    // Blade length is constant: pushing the tip sideways lowers it
    float horiz = length(tip);
    float maxHoriz = h * 0.97;
    if (horiz > maxHoriz) { tip *= maxHoriz / horiz; horiz = maxHoriz; }
    float tipY = sqrt(max(h * h - horiz * horiz, 0.0));

    // Quadratic Bezier spine: rises steeply, arches over near the tip
    vec3 p1 = vec3(tip.x * 0.22, max(tipY, h * 0.25) * 0.78, tip.y * 0.22);
    vec3 p2 = vec3(tip.x, tipY, tip.y);
    vec3 spine = 2.0 * t * (1.0 - t) * p1 + t * t * p2;
    vec3 tangent = normalize(2.0 * (1.0 - t) * p1 + 2.0 * t * (p2 - p1) + vec3(0.0, 1e-4, 0.0));
    spine.xz += sideXZ * sin(t * 4.2 + r.y * TAU) * t * 0.035 * h;   // real blades are never straight

    // ── width: even strap with a pointed tip; thinned-out LODs get wider, never below a pixel ──
    float w = BladeWidth * mix(0.55, 1.3, r.y * r.y);
    float profile = mix(0.7, 1.0, smoothstep(0.0, 0.35, t)) * (1.0 - t * t * t);
    if (weed > 0.5) { w = 0.022; profile = 0.12 + 0.95 * sin(PI * min(t * 0.92 + 0.02, 1.0)) * (1.0 - 0.4 * t); if (t > 0.99) profile = 0.0; }
    w *= min(pow(bladeKeep(dist), -0.72), 5.0);
    w = max(w, dist * PixelScale * 0.6);

    vec3 sideV = vec3(sideXZ.x, 0.0, sideXZ.y);
    vec3 rel = basePos + spine + sideV * side * w * profile;

    // Rounded cross-section, melting into the sward's own normal far away
    float far = smoothstep(12.0, 55.0, dist);
    vec3 N = normalize(cross(sideV, tangent));
    N = normalize(N + sideV * side * 0.55);
    if (dot(N, EyePos - rel) < 0.0) N = -N;
    N = normalize(mix(N, vec3(0.0, 1.0, 0.0), 0.18 + 0.5 * far));

    // ── colour ──
    float cv = ColorVariation;
    vec3 c = green;
    c *= 1.0 + (r5 - 0.5) * 0.42 * cv;
    c = mix(c, c * vec3(1.20, 1.07, 0.74), smoothstep(0.35, 0.95, r.w) * 0.65 * cv);        // young, yellowish
    c = mix(c, c * vec3(0.68, 0.88, 0.95), smoothstep(0.6, 1.0, cr.y) * 0.75 * cv);         // blue-green tufts
    c = mix(c, c * vec3(1.13, 1.03, 0.80), smoothstep(0.45, 0.75, meadow.g) * 0.7 * cv);    // sun-bleached areas
    c = mix(c, c * vec3(0.80, 0.93, 0.90), smoothstep(0.5, 0.25, meadow.g) * 0.7 * cv);     // lush areas
    float lum = dot(green, vec3(0.299, 0.587, 0.114));
    vec3 straw = vec3(1.36, 1.20, 0.60) * lum;
    c = mix(c, straw, min(dry * 1.5, 0.9));
    if (weed > 0.5) c = green * vec3(0.72, 0.92, 0.95);
    c = mix(c * vec3(0.96, 0.92, 0.80), c * vec3(1.05, 1.04, 0.95), t);                     // paler sheath, fresh tip
    c = mix(c, straw, smoothstep(0.86, 1.0, t) * step(0.72, r.x) * 0.55 * cv);              // withered tips

    // ── light inside the sward ──
    float hf = clamp(spine.y / max(canopy, 0.05), 0.0, 1.2);
    float ao = mix(0.26, 1.0, smoothstep(0.0, 0.8, hf));
    ao *= mix(1.0, 0.8, squish);
    // The sun enters at an angle: what shades this point is the sward towards the light
    float depth = max(canopy - spine.y, 0.0);
    vec2 slant = LightDir.xz / max(LightDir.y, 0.25);
    float shade = noiseAt((bw + tip * t + slant * depth) * 0.125).a;
    float through = exp(-1.7 * max(1.0 - hf, 0.0)) * mix(1.0, smoothstep(0.30, 0.58, shade), 0.55 * clamp(1.3 - hf, 0.0, 1.0));
    ao = mix(ao, max(ao, 0.62), far);
    through = mix(through, max(through, 0.55), far);
    if (EnableAO < 0.5) { ao = 1.0; through = 1.0; }

    vec2 lm = cornerLight(uv);
    vAmbient = sampleLightmap(lm) * ao;
    vDirect = LightColor * sunVisibility(lm, bw) * through;

    // Blend into the ground colour at the end of the render distance: no visible ring
    float fade = smoothstep(RenderDistance * 0.55, RenderDistance * 0.92, dist);
    c = mix(c, green * 0.92, far * 0.45);

    vAlbedo = mix(c, aColor * 0.80, fade * 0.8);
    vNormal = N;
    vRel = rel;
    vBlade = vec4(t, side, 1.0 - smoothstep(2.5, 9.0, dist), mix(1.0, 0.45, max(weed, step(0.01, dry))) * (1.0 - 0.6 * fade));
    vWorldXZ = bw;
    vFog = fogFactor(length(rel - EyePos));
    gl_Position = gl_ProjectionMatrix * (gl_ModelViewMatrix * vec4(rel, 1.0));
}
