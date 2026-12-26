#version 120
#include "common.glsl"

uniform sampler2D NoiseMap;
uniform float SpecularStrength;
uniform float Translucency;
uniform float Brightness;
uniform vec3 GroundTint;      // mean of the block's top texture, before the biome tint

varying vec3 vAlbedo;
varying vec3 vNormal;
varying vec3 vRel;
varying vec3 vAmbient;
varying vec3 vDirect;
varying vec4 vBlade;
varying vec2 vWorldXZ;
varying float vFog;

// No discard anywhere: early depth rejection stays on, hidden blades cost nothing.
void main() {
    vec3 color;
    if (vBlade.w < -0.5) {
        // Damp soil with crumbs, dead thatch and moss between the tufts
        vec4 a = texture2D(NoiseMap, vWorldXZ * 0.0625 + 0.37);
        vec4 b = texture2D(NoiseMap, vWorldXZ * 0.5);
        vec4 g = texture2D(NoiseMap, vWorldXZ * 2.0);
        // two stretched layers read as dead blades lying on the soil
        float litter = max(texture2D(NoiseMap, vWorldXZ * mat2(0.9, 5.2, -5.2, 0.9)).a,
                           texture2D(NoiseMap, vWorldXZ * mat2(4.6, 1.0, 1.0, 4.6) * vec2(0.22, 1.3)).a);
        float crumb = smoothstep(0.25, 0.75, g.a * 0.65 + b.a * 0.35);
        vec3 soil = mix(vec3(0.17, 0.125, 0.07), vec3(0.46, 0.37, 0.235), crumb);
        float cover = smoothstep(0.18, 0.42, a.g * 0.6 + b.g * 0.4);
        vec3 under = mix(soil, vAlbedo * mix(0.20, 0.44, crumb), cover * 0.80);
        under = mix(under, vec3(0.44, 0.38, 0.20), smoothstep(0.62, 0.85, litter) * 0.45);
        under *= 0.48 + 0.34 * crumb;   // it lies in the shade of the sward
        // From afar the gaps are not resolved: use the mean colour of the sward instead
        under = mix(under, vAlbedo * (0.40 + 0.18 * a.a), vBlade.y);
        color = under * vAmbient * (0.62 + 0.38 * vDirect);
        color = mix(color, vNormal * GroundTint * vAmbient, vBlade.x) ;
    } else {
        vec3 V = normalize(EyePos - vRel);
        vec3 N = normalize(vNormal);
        float t = vBlade.x;
        vec3 albedo = vAlbedo;

        // Keeled blade: a crease in the middle and fine parallel veins, only where they can be seen
        float s = vBlade.y;
        float vein = 0.5 + 0.5 * cos(s * 15.7);
        float crease = 1.0 - smoothstep(0.0, 0.22, abs(s));
        albedo *= 1.0 + vBlade.z * (0.10 * vein - 0.05 - 0.20 * crease + 0.09 * s);

        float wet = Wetness * step(0.001, vDirect.g + 0.001);
        albedo *= 1.0 - wet * 0.18;

        float ndl = dot(N, LightDir);
        float front = clamp(ndl * 0.75 + 0.25, 0.0, 1.0);
        // Light coming through the leaf: loses blue, glows yellow-green
        float toSun = pow(clamp(dot(V, -LightDir), 0.0, 1.0), 3.0);
        float back = (max(-ndl, 0.0) * 0.55 + toSun * 1.1 + 0.12) * Translucency * vBlade.w * (0.45 + 0.55 * t);

        color = albedo * vAmbient * 0.66;
        color += albedo * vDirect * front * 0.80;
        color += albedo * vec3(1.12, 1.08, 0.50) * vDirect * back;

        // Waxy cuticle: tight sun glint plus a pale sky sheen at grazing angles
        vec3 H = normalize(LightDir + V);
        float spec = pow(max(dot(N, H), 0.0), 26.0) * SpecularStrength * (1.0 + wet * 3.0);
        color += vDirect * spec * (0.5 + 0.9 * t);
        float fres = pow(1.0 - abs(dot(N, V)), 4.0) * (0.10 + wet * 0.15);
        color += mix(SkyColor, vec3(1.0), 0.35) * vAmbient * fres * t;
    }
    gl_FragColor = vec4(mix(FogColor, color * Brightness, vFog), 1.0);
}
