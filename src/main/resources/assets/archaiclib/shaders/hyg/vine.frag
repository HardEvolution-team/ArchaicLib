#version 120
#include "common.glsl"

uniform float FiberDetail;   // 0..2

varying vec3 vAlbedo;
varying vec3 vNormal;
varying vec3 vRel;
varying vec2 vLight;
varying vec2 vWorldXZ;
varying vec3 vPartUV;
varying float vFog;

void main() {
    vec3 V = normalize(EyePos - vRel);
    vec3 N = normalize(vNormal);
    if (dot(N, V) < 0.0) N = -N;

    vec3 albedo = vAlbedo;
    vec4 mat;

    if (vPartUV.x < 0.5) {
        // stem: twisted fibres + growth nodes
        float along = vPartUV.z;
        if (FiberDetail > 0.5) {
            float fib = sin(vPartUV.y * 5.0 + along * 3.0) * 0.5 + 0.5;
            albedo *= mix(0.85, 1.05, fib);
        }
        if (FiberDetail > 1.5) {
            albedo *= 0.9 + vnoise(vec2(vPartUV.y * 3.0, along * 14.0)) * 0.2;
        }
        float node = smoothstep(0.0, 0.12, abs(fract(along * 1.3) - 0.5) * 2.0);
        albedo *= mix(0.75, 1.0, node);
        mat = vec4(0.2, 0.1, 16.0, 1.0);
    } else {
        // leaf: bright midrib, darker margins
        float across = abs(vPartUV.y);
        float rib = 1.0 - smoothstep(0.0, 0.08, across);
        albedo *= mix(0.88, 1.0, 1.0 - across * across);
        albedo = mix(albedo, albedo * vec3(1.15, 1.2, 0.9), rib * 0.5);
        mat = vec4(0.8, 0.3, 30.0, 1.0);
    }

    vec3 color = shadeVegetation(albedo, N, V, vLight, mat, vWorldXZ);
    gl_FragColor = vec4(mix(FogColor, color, vFog), 1.0);
}
