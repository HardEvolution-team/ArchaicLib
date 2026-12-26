#version 120
#include "common.glsl"

// Template (per vertex): x = tuft index, y = row 0 / 0.5 / 1, z = side -1 / +1, w = crossed quad 0 / 1
attribute vec4 aTemplate;
attribute vec3 aLocalPos;
attribute vec3 aColor;
attribute vec4 aLightBlock;
attribute vec4 aLightSky;

uniform float NoiseScale;
uniform float HeightVariation;
uniform float Interaction;
uniform float EnableAO;

// Atlas layout (see PixelGrassAtlas): 8 tiles of 8x16 texels, tufts drawn in the lower 12 rows,
// tiles sorted from shortest to tallest tuft. One texel = 1/16 block, like vanilla.
const float TILES = 8.0;
const float TUFT_HALF_W = 0.25;   // 8 px
const float TUFT_H = 0.75;        // 12 px

varying vec3 vColor;
varying vec3 vNormal;
varying vec3 vRel;
varying vec2 vLight;
varying vec2 vWorldXZ;
varying vec2 vUV;
varying float vFog;

void main() {
    float id   = aTemplate.x;
    float row  = aTemplate.y;
    float side = aTemplate.z;
    float quad = aTemplate.w;

    vec3 blockRel   = ChunkOffset + aLocalPos;
    vec2 blockWorld = ChunkOrigin + aLocalPos.xz;
    vec2 blockKey   = blockWorld + vec2(aLocalPos.y * 0.37, aLocalPos.y * 0.71);
    float blockSeed = hash12(blockKey);

    // Continuous (never grid-snapped) placement and rotation: two tufts can never become
    // coplanar, which is what caused z-fighting flicker in the old pixel mode.
    vec2 uv = fract(hash22(blockKey * 1.31) + id * vec2(0.7548776662, 0.5698402910));
    uv = 0.1 + uv * 0.8;
    vec3 basePos = blockRel + vec3(uv.x, 0.0, uv.y);
    vec2 tuftWorld = blockWorld + uv;
    float dist = length(basePos - EyePos);

    float vis = lodVisibility(id, blockSeed, dist);
    if (vis <= 0.0) {
        gl_Position = vec4(0.0, 0.0, 2.0, 1.0);
        return;
    }

    float rA = hash12(vec2(blockSeed * 91.7 + id, 3.1));
    float rB = hash12(vec2(blockSeed * 57.3 + id, 7.9));
    float rC = hash12(vec2(blockSeed * 23.9 + id, 12.7));

    // Taller tufts where the meadow noise is high; pick the matching atlas tile
    vec2 np = tuftWorld / max(NoiseScale, 1.0);
    float field = vnoise(np) * 0.65 + vnoise(np * 2.7 + 5.2) * 0.35;
    float tileF = clamp(floor(field * (3.0 + HeightVariation * 3.0) + rA * 3.5), 0.0, TILES - 1.0);

    // Two crossed quads at a random rotation
    float angle = rB * PI + quad * (PI * 0.5);
    vec2 sideXZ = vec2(cos(angle), sin(angle));

    float h = TUFT_H * vis;
    vec2 tipOff = windAt(tuftWorld, rA, mix(0.9, 1.3, rC)) * h * 0.9;
    vec3 tr = sampleTrample(tuftWorld, aLocalPos.y);
    tipOff = mix(tipOff, tr.yz * h, clamp(tr.x, 0.0, 1.0) * 0.85);
    if (Interaction > 0.5) tipOff += playerPush(basePos, 0.8, 1.6) * h;

    float horiz = min(length(tipOff), h * 0.9);
    tipOff = length(tipOff) > 1e-4 ? normalize(tipOff) * horiz : vec2(0.0);
    float squash = sqrt(max(1.0 - (horiz * horiz) / (h * h + 1e-4), 0.05));

    // Bend grows quadratically with height → the tuft curves instead of shearing
    float bend = row * row;
    vec3 rel = basePos
             + vec3(sideXZ.x, 0.0, sideXZ.y) * side * TUFT_HALF_W * mix(0.6, 1.0, vis)
             + vec3(tipOff.x * bend, row * h * squash, tipOff.y * bend);

    // Normals lean upward like vanilla plant lighting, with a hint of the face direction
    vec3 faceN = vec3(-sideXZ.y, 0.0, sideXZ.x);
    vNormal = normalize(faceN * 0.45 + vec3(0.0, 1.0, 0.0));

    float u = (tileF + (side * 0.5 + 0.5) * 0.998 + 0.001) / TILES;
    vUV = vec2(u, row * 0.75);

    vec3 base = aColor;
    if (dot(base, base) < 0.02) base = vec3(0.35, 0.6, 0.25);
    base *= 0.94 + rC * 0.12;
    vColor = base;

    vRel = rel;
    vWorldXZ = tuftWorld;
    vec4 wts = vec4((1.0 - uv.x) * (1.0 - uv.y), uv.x * (1.0 - uv.y), (1.0 - uv.x) * uv.y, uv.x * uv.y);
    vLight = vec2(dot(aLightBlock, wts), dot(aLightSky, wts));

    vFog = fogFactor(length(rel - EyePos));
    gl_Position = gl_ProjectionMatrix * (gl_ModelViewMatrix * vec4(rel, 1.0));
}
