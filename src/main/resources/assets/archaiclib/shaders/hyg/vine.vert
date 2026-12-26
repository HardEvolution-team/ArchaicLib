#version 120
#include "common.glsl"

// Template: x = strand index (vine * StrandCount + strand), y = part (0 stem ribbon, 1 leaf),
//           z = stem: t along the vine / leaf: leaf number, w = stem: side -1..1 / leaf: corner 0..3
attribute vec4 aTemplate;
attribute vec3 aLocalPos;    // the leaf block the vine hangs from
attribute float aVineLength; // free air below, in blocks
attribute vec2 aLight;
attribute vec3 aColor;       // biome foliage colour

uniform float Thickness;
uniform float StrandCount;
uniform float SwayStrength;
uniform float Interaction;

const float LEAVES = 7.0;

varying vec3 vAlbedo;
varying vec3 vNormal;
varying vec3 vRel;
varying vec2 vLight;
varying vec2 vWorldXZ;
varying vec3 vPartUV;   // x = part, yz = uv
varying float vFog;

vec3 gAnchor;
vec2 gAnchorWorld;
float gLen, gSeed, gStrandAz, gTwist, gBraidR, gPhase;

vec3 vineCenter(float t) {
    float a = gStrandAz + t * gTwist;
    vec3 p = vec3(cos(a) * gBraidR, -t * gLen, sin(a) * gBraidR);
    p.x += sin(t * 5.0 + gSeed) * Thickness * 1.4;
    p.z += cos(t * 4.0 + gSeed * 1.3) * Thickness * 1.4;

    // Pendulum sway: the free end swings most, the anchor stays put
    float k = pow(t, 1.6);
    vec2 wind = windAt(gAnchorWorld, gPhase, 1.4) * gLen * 0.35 * k;
    float freq = 2.4 / sqrt(max(gLen, 1.0));
    vec2 swing = vec2(sin(GameTime * freq + gPhase * TAU), cos(GameTime * freq * 0.83 + gPhase * 9.0))
               * 0.05 * gLen * t * t * (0.4 + WindParams.z);
    p.xz += (wind + swing) * SwayStrength * 2.0;

    // Vines drape around whoever walks through them
    if (Interaction > 0.5) {
        vec3 rp = gAnchor + p;
        vec3 d = rp - (PlayerPos + vec3(0.0, 0.9, 0.0));
        float hd = length(d.xz);
        if (hd < 0.9 && abs(d.y) < 1.4) {
            float f = 1.0 - hd / 0.9;
            f *= f * smoothstep(0.0, 0.25, t);
            p.xz += (d.xz / max(hd, 1e-3)) * f * 0.75;
            p.y -= f * 0.08;
        }
    }
    return p;
}

void main() {
    float packedId = aTemplate.x;
    float part = aTemplate.y;
    float strands = max(StrandCount, 1.0);
    float strandIdx = mod(packedId, strands);
    float vineIdx = floor(packedId / strands);

    vec3 blockRel   = ChunkOffset + aLocalPos;
    vec2 blockWorld = ChunkOrigin + aLocalPos.xz;
    vec2 blockKey   = blockWorld + vec2(aLocalPos.y * 0.37, aLocalPos.y * 0.71);
    float blockSeed = hash12(blockKey);

    vec2 uv = 0.15 + hash22(blockKey * 2.13 + vineIdx * 7.7) * 0.7;
    gAnchor = blockRel + vec3(uv.x, 0.0, uv.y);
    gAnchorWorld = blockWorld + uv;
    float dist = length(gAnchor - vec3(0.0, aVineLength * 0.5, 0.0) - EyePos);

    float vis = lodVisibility(packedId, blockSeed, dist);
    if (vis <= 0.0) {
        gl_Position = vec4(0.0, 0.0, 2.0, 1.0);
        return;
    }

    gSeed = hash12(vec2(blockSeed * 61.3 + vineIdx, 1.7)) * 100.0;
    gLen = aVineLength * mix(0.45, 1.0, hash12(vec2(gSeed, 2.9)));
    gStrandAz = strandIdx * TAU / strands + hash12(vec2(gSeed, 3.3)) * TAU;
    gTwist = mix(4.0, 9.0, hash12(vec2(gSeed, 4.1))) * (hash12(vec2(gSeed, 5.2)) < 0.5 ? -1.0 : 1.0);
    gBraidR = strands > 1.5 ? Thickness * 1.3 : 0.0;
    gPhase = hash12(vec2(gSeed + strandIdx, 6.6));

    float strandSeed = hash12(vec2(gSeed * 3.1 + strandIdx, 7.3));
    vec3 foliage = aColor;
    if (dot(foliage, foliage) < 0.02) foliage = vec3(0.3, 0.55, 0.2);

    vec3 rel;
    vec3 N;
    vec3 albedo;
    vec2 partUV;

    if (part < 0.5) {
        // ── stem ribbon, always facing the camera around the vine axis ──
        float t = aTemplate.z;
        float side = aTemplate.w;
        vec3 c0 = vineCenter(t);
        vec3 c1 = vineCenter(min(t + 0.02, 1.0));
        vec3 cm = vineCenter(max(t - 0.02, 0.0));
        vec3 T = normalize(c1 - cm + vec3(0.0, -1e-4, 0.0));
        vec3 p = gAnchor + c0;
        vec3 toCam = normalize(EyePos - p);
        vec3 S = normalize(cross(T, toCam) + vec3(1e-4, 0.0, 0.0));
        float w = Thickness * 0.55 * (1.0 - 0.45 * t) * mix(0.8, 1.2, strandSeed) * mix(0.5, 1.0, vis);
        w = max(w, length(p - EyePos) * PixelScale * 0.55);
        rel = p + S * side * w;
        vec3 front = normalize(cross(S, T));
        N = normalize(front * sqrt(max(1.0 - side * side * 0.8, 0.0)) + S * side * 0.9);
        albedo = mix(foliage * 0.55, vec3(0.34, 0.27, 0.16), 0.35) * (0.85 + strandSeed * 0.3);
        partUV = vec2(side, t * gLen);
    } else {
        // ── leaves spaced along the strand ──
        float k = aTemplate.z;
        float corner = aTemplate.w;
        float lr = hash12(vec2(gSeed * 1.9 + strandIdx * 13.0 + k, 8.8));
        float tk = clamp((k + 0.5 + (lr - 0.5) * 0.8) / LEAVES, 0.03, 0.97);
        vec3 attach = gAnchor + vineCenter(tk);

        float az = hash12(vec2(lr * 91.0, k + strandIdx)) * TAU;
        float droop = mix(0.3, 0.95, hash12(vec2(lr * 37.0, 2.0)));
        vec3 dir = vec3(cos(az) * cos(droop), -sin(droop), sin(az) * cos(droop));
        dir.xz += windAt(gAnchorWorld + dir.xz, lr, 0.8) * 0.6 * SwayStrength * 2.0;
        dir = normalize(dir);

        float len = Thickness * 4.2 * mix(0.7, 1.3, lr) * (1.0 - 0.35 * tk) * vis;
        vec3 wv = normalize(cross(dir, vec3(0.0, 1.0, 0.0)) + vec3(0.0, 0.0, 1e-4));

        vec3 off = vec3(0.0);
        float across = 0.0;
        float along = 0.0;
        if (corner < 0.5)      { off = vec3(0.0); }
        else if (corner < 1.5) { off = dir * len * 0.45 + wv * len * 0.32; across = 1.0;  along = 0.45; }
        else if (corner < 2.5) { off = dir * len;                           along = 1.0; }
        else                   { off = dir * len * 0.45 - wv * len * 0.32; across = -1.0; along = 0.45; }

        rel = attach + off;
        N = normalize(cross(wv, dir) + wv * across * 0.35);
        albedo = foliage * mix(0.8, 1.15, lr) * mix(1.0, 1.12, tk);
        partUV = vec2(across, along);
    }

    vAlbedo = albedo;
    vNormal = N;
    vRel = rel;
    vLight = aLight;
    vWorldXZ = gAnchorWorld;
    vPartUV = vec3(part, partUV);
    vFog = fogFactor(length(rel - EyePos));
    gl_Position = gl_ProjectionMatrix * (gl_ModelViewMatrix * vec4(rel, 1.0));
}
