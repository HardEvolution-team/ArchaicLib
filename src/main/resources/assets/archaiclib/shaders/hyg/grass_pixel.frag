#version 120
#include "common.glsl"

uniform sampler2D GrassAtlas;   // unit 3, nearest-filtered, coverage-preserving mipmaps
uniform float EnableAO;
uniform float Translucency;
uniform float Brightness;

varying vec3 vColor;
varying vec3 vNormal;
varying vec3 vRel;
varying vec2 vLight;
varying vec2 vWorldXZ;
varying vec2 vUV;
varying float vFog;

void main() {
    vec4 tex = texture2D(GrassAtlas, vUV);
    if (tex.a < 0.5) discard;

    vec3 albedo = vColor * tex.r;

    // AO stepped per texel row so it stays crisp and pixel-aligned
    float texelRow = floor(vUV.y * 16.0);
    float ao = EnableAO > 0.5 ? mix(0.62, 1.0, clamp(texelRow / 6.0, 0.0, 1.0)) : 1.0;

    vec3 V = normalize(EyePos - vRel);
    vec4 mat = vec4(Translucency * 0.45, 0.0, 8.0, ao);
    vec3 color = shadeVegetation(albedo, normalize(vNormal), V, vLight, mat, vWorldXZ) * Brightness;

    gl_FragColor = vec4(mix(FogColor, color, vFog), 1.0);
}
