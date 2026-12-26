#version 120
#include "common.glsl"

varying vec3 vAlbedo;
varying vec3 vNormal;
varying vec3 vRel;
varying vec2 vLight;
varying vec2 vWorldXZ;
varying vec2 vPartT;
varying float vAround;
varying float vFog;

void main() {
    vec3 V = normalize(EyePos - vRel);
    vec3 N = normalize(vNormal);
    if (dot(N, V) < 0.0) N = -N;

    float part = vPartT.x;
    float t = vPartT.y;
    vec3 albedo = vAlbedo;
    vec4 mat;

    if (part < 0.5) {
        // stem: fine longitudinal fibres
        albedo *= 0.9 + 0.1 * sin(vAround * TAU * 9.0);
        mat = vec4(0.25, 0.12, 20.0, mix(0.55, 1.0, smoothstep(0.0, 0.5, t)));
    } else if (part < 1.5) {
        // head: dense velvet of seed fluff
        // seamless around the tube: sample noise on a circle
        vec2 ring = vec2(cos(vAround * TAU), sin(vAround * TAU));
        float fluff = vnoise(ring * 4.0 + vec2(t * 60.0, t * 37.0)) * 0.6
                    + vnoise(ring * 11.0 + vec2(t * 170.0, -t * 110.0)) * 0.4;
        albedo *= 0.78 + fluff * 0.4;
        mat = vec4(0.05, 0.05, 6.0, 1.0);
    } else if (part < 2.5) {
        mat = vec4(0.3, 0.05, 10.0, 1.0);
    } else {
        // leaves: parallel veins, darker, wet base
        albedo *= 0.92 + 0.08 * sin(vAround * 9.0);
        mat = vec4(0.85, 0.28, 32.0, mix(0.5, 1.0, smoothstep(0.0, 0.45, t)));
    }

    vec3 color = shadeVegetation(albedo, N, V, vLight, mat, vWorldXZ);
    gl_FragColor = vec4(mix(FogColor, color, vFog), 1.0);
}
