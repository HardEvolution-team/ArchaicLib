#version 120
#include "common.glsl"

// Template: x = plant index, y = part (0 stem, 1 head, 2 spike, 3+ leaf #),
//           z = t along the part 0..1, w = around (tubes: angle fraction) / side (leaves: -1..1)
attribute vec4 aTemplate;
attribute vec3 aLocalPos;   // bottom of the water block the plant grows in
attribute vec3 aColor;      // biome foliage colour
attribute vec2 aLight;      // block / sky light above the water, 0..240

uniform float BaseHeight;
uniform float HeadSize;
uniform float SwayStrength;
uniform float Interaction;

varying vec3 vAlbedo;
varying vec3 vNormal;
varying vec3 vRel;
varying vec2 vLight;
varying vec2 vWorldXZ;
varying vec2 vPartT;     // x = part, y = t
varying float vAround;
varying float vFog;

// Bezier spine of the stem
vec3 spineAt(vec3 p1, vec3 p2, float u) { return 2.0 * u * (1.0 - u) * p1 + u * u * p2; }
vec3 spineTan(vec3 p1, vec3 p2, float u) {
    return normalize(2.0 * (1.0 - u) * p1 + 2.0 * u * (p2 - p1) + vec3(0.0, 1e-4, 0.0));
}

void main() {
    float id     = aTemplate.x;
    float part   = aTemplate.y;
    float t      = aTemplate.z;
    float around = aTemplate.w;

    vec3 blockRel   = ChunkOffset + aLocalPos;
    vec2 blockWorld = ChunkOrigin + aLocalPos.xz;
    vec2 blockKey   = blockWorld + vec2(aLocalPos.y * 0.37, aLocalPos.y * 0.71);
    float blockSeed = hash12(blockKey);

    vec2 uv = fract(hash22(blockKey * 1.77) + id * vec2(0.7548776662, 0.5698402910));
    uv = 0.15 + uv * 0.7;
    vec3 basePos = blockRel + vec3(uv.x, 0.0, uv.y);
    vec2 plantWorld = blockWorld + uv;
    float dist = length(basePos - EyePos);

    float vis = lodVisibility(id, blockSeed, dist);
    if (vis <= 0.0) {
        gl_Position = vec4(0.0, 0.0, 2.0, 1.0);
        return;
    }

    float rA = hash12(vec2(blockSeed * 91.7 + id, 3.1));
    float rB = hash12(vec2(blockSeed * 57.3 + id, 7.9));
    float rC = hash12(vec2(blockSeed * 23.9 + id, 12.7));

    // Plant dimensions (the lowest ~0.9 block stands in water)
    float h = (BaseHeight + 0.9) * mix(0.8, 1.2, rA) * mix(0.3, 1.0, vis);
    float headLen = HeadSize * mix(0.8, 1.2, rB) * mix(0.3, 1.0, vis);
    float spikeLen = h * 0.12;
    float headEnd = h - spikeLen;
    float headStart = headEnd - headLen;

    // Stem spine: stiff, sways as a whole from the waterline up
    vec2 lean = (hash22(vec2(blockSeed * 13.1 + id, 4.4)) - 0.5) * 0.18 * h;
    vec2 tipOff = lean + windAt(plantWorld, rA, 2.2) * h * SwayStrength * 1.6;
    vec3 tr = sampleTrample(plantWorld, aLocalPos.y);
    tipOff = mix(tipOff, tr.yz * h * 0.8, clamp(tr.x, 0.0, 1.0) * 0.7);
    if (Interaction > 0.5) tipOff += playerPush(basePos, 0.7, 2.2) * h * 0.7;
    float horiz = min(length(tipOff), h * 0.85);
    tipOff = length(tipOff) > 1e-4 ? normalize(tipOff) * horiz : vec2(0.0);
    float tipY = sqrt(max(h * h - horiz * horiz, h * h * 0.02));
    vec3 p1 = vec3(0.0, tipY * 0.6, 0.0);
    vec3 p2 = vec3(tipOff.x, tipY, tipOff.y);

    vec3 localPos;
    vec3 N;
    vec3 albedo;
    float shadeT = t;

    if (part < 2.5) {
        // ── tube parts along the stem spine ──
        float u;
        float r;
        if (part < 0.5) {            // stem: runs to the head
            u = t * headStart / h;
            r = 0.016 * mix(1.25, 0.8, t);
            albedo = mix(vec3(0.30, 0.38, 0.18), vec3(0.42, 0.52, 0.24), t);
        } else if (part < 1.5) {     // head: velvety brown sausage
            u = mix(headStart, headEnd, t) / h;
            float prof = sin(mix(0.12, 0.88, t) * PI);
            r = 0.05 * mix(0.55, 1.0, prof) * mix(0.85, 1.15, rC);
            albedo = vec3(0.33, 0.20, 0.10) * mix(0.8, 1.05, rC);
        } else {                     // spike: thin pale tip above the head
            u = mix(headEnd, h, t) / h;
            r = 0.012 * (1.0 - t);
            albedo = vec3(0.58, 0.52, 0.34);
        }
        vec3 c = spineAt(p1, p2, u);
        vec3 T = spineTan(p1, p2, u);
        vec3 X = normalize(vec3(1.0, 0.0, 0.0) - T * T.x);
        vec3 Z = cross(T, X);
        float a = around * TAU;
        vec3 radial = X * cos(a) + Z * sin(a);
        r = max(r, dist * PixelScale * 0.5);
        localPos = c + radial * r;
        N = radial;
        shadeT = u;
    } else {
        // ── leaves: long sword-shaped ribbons rising from the base, arching outwards ──
        float leaf = part - 3.0;
        float lr = hash12(vec2(blockSeed * 31.7 + id * 5.0 + leaf, 9.1));
        float az = leaf * 2.4 + rB * TAU + lr * 0.8;
        vec2 out2 = vec2(cos(az), sin(az));
        float L = h * mix(0.55, 0.95, lr) * mix(0.3, 1.0, vis);

        vec2 leafTip = out2 * L * mix(0.25, 0.55, lr);
        leafTip += windAt(plantWorld + out2 * 0.3, lr + rA, 1.0) * L * SwayStrength * 2.2;
        leafTip = mix(leafTip, tr.yz * L, clamp(tr.x, 0.0, 1.0) * 0.8);
        float lh = min(length(leafTip), L * 0.9);
        leafTip = length(leafTip) > 1e-4 ? normalize(leafTip) * lh : vec2(0.0);
        float leafY = sqrt(max(L * L - lh * lh, L * L * 0.02));

        vec3 q1 = vec3(leafTip.x * 0.1, leafY * 0.75, leafTip.y * 0.1);
        vec3 q2 = vec3(leafTip.x, leafY, leafTip.y);
        vec3 c = spineAt(q1, q2, t);
        vec3 T = spineTan(q1, q2, t);
        vec3 S = normalize(vec3(-out2.y, 0.0, out2.x));
        float w = 0.028 * (1.0 - pow(t, 2.2)) * mix(0.8, 1.2, lr);
        w = max(w, dist * PixelScale * 0.5 * (1.0 - t));
        localPos = c + S * around * w + vec3(out2.x, 0.0, out2.y) * 0.02;
        N = normalize(cross(S, T) + S * around * 0.4);
        albedo = mix(vec3(0.24, 0.36, 0.14), vec3(0.40, 0.52, 0.22), t);
        vec3 biome = aColor;
        if (dot(biome, biome) > 0.02) albedo = mix(albedo, biome * mix(0.7, 1.05, t), 0.35);
        albedo *= 0.9 + lr * 0.2;
    }

    vec3 rel = basePos + localPos;
    vAlbedo = albedo;
    vNormal = N;
    vRel = rel;
    vLight = aLight;
    vWorldXZ = plantWorld;
    vPartT = vec2(part, shadeT);
    vAround = around;
    vFog = fogFactor(length(rel - EyePos));
    gl_Position = gl_ProjectionMatrix * (gl_ModelViewMatrix * vec4(rel, 1.0));
}
