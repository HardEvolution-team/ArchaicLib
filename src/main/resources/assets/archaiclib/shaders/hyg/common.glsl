// ─────────────────────────────────────────────────────────────────────────────
//  HellYeahGrass — shared shader code (included into every vegetation shader).
//  All positions are camera-relative ("rel" space = world - view entity feet),
//  so float precision stays perfect at any world coordinate.
// ─────────────────────────────────────────────────────────────────────────────

uniform float GameTime;        // seconds, pauses with the game
uniform sampler2D LightMap;    // vanilla lightmap (unit 1)
uniform float RenderDistance;
uniform vec4 FogParams;        // x = start, y = end, z = density, w = mode (0 linear, 1 exp, 2 exp2)
uniform vec3 FogColor;
uniform vec3 LightDir;         // world-space direction towards the sun (or moon at night)
uniform vec3 LightColor;       // direct light colour * intensity (already weather-attenuated)
uniform vec3 SkyColor;
uniform float Wetness;         // 0..1 rain wetness
uniform vec4 WindParams;       // xy = wind direction, z = strength, w = gust speed
uniform vec3 EyePos;           // camera eye in rel space
uniform vec3 PlayerPos;        // player feet in rel space
uniform float PixelScale;      // world size of one screen pixel at distance 1
uniform vec3 LodParams;        // x = lod start, y = lod end, z = min density
uniform float ElementCount;    // blades / plants / strands per instance
uniform vec3 ChunkOffset;      // chunk origin in rel space
uniform vec2 ChunkOrigin;      // chunk origin in world space, wrapped to 0..4096

const float PI  = 3.14159265;
const float TAU = 6.28318531;
const float LOD_FADE = 0.12;

// ── hashing / noise ──────────────────────────────────────────────────────────
float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

vec2 hash22(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973));
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.xx + p3.yz) * p3.zy);
}

float vnoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = hash12(i);
    float b = hash12(i + vec2(1.0, 0.0));
    float c = hash12(i + vec2(0.0, 1.0));
    float d = hash12(i + vec2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

// ── fog (mirrors the fixed-function fog vanilla just configured) ─────────────
float fogFactor(float dist) {
    if (FogParams.w < 0.5)
        return clamp((FogParams.y - dist) / max(FogParams.y - FogParams.x, 0.001), 0.0, 1.0);
    float d = FogParams.z * dist;
    if (FogParams.w < 1.5) return clamp(exp(-d), 0.0, 1.0);
    return clamp(exp(-d * d), 0.0, 1.0);
}

// ── LOD: smooth density falloff. Element i of N survives while keep > (i+j)/N ─
float lodKeep(float dist) {
    return mix(1.0, LodParams.z, smoothstep(LodParams.x, LodParams.y, dist));
}

// 0..1 scale for element `id` (jitter j in 0..1); shrinks smoothly instead of popping.
float lodVisibility(float id, float jitter, float dist) {
    float thr = (id + jitter) / ElementCount;
    float keepEff = lodKeep(dist) * (1.0 + LOD_FADE);
    float vis = clamp((keepEff - thr) / LOD_FADE, 0.0, 1.0);
    return vis * (1.0 - smoothstep(RenderDistance * 0.8, RenderDistance, dist));
}

// ── realistic blades: density falls as 1/distance, i.e. constant on screen,
// and faster beyond LodParams.y where a blade is about one pixel; width makes up for it.
// Must match GrassRenderer.bladeKeep().
const float BLADE_FADE = 0.18;
float bladeKeep(float dist) {
    float d = max(dist, 0.01);
    return clamp(LodParams.x / d * clamp(LodParams.y / d, 0.4, 1.0), LodParams.z, 1.0);
}
float bladeVisibility(float id, float jitter, float dist) {
    float keep = bladeKeep(dist);
    float thr = (id + jitter) / ElementCount;
    float vis = clamp((keep * (1.0 + BLADE_FADE) - thr) / (keep * BLADE_FADE), 0.0, 1.0);
    return vis * (1.0 - smoothstep(RenderDistance * 0.85, RenderDistance, dist));
}

// ── wind ─────────────────────────────────────────────────────────────────────
// Returns a horizontal displacement per unit of plant height.
// Large rolling gusts travel across the landscape along the wind direction,
// each plant adds its own oscillation and flutter on top so nothing moves in unison.
vec2 windAt(vec2 wp, float phase, float stiffness) {
    vec2 dir = WindParams.xy;
    float str = WindParams.z;
    float t = GameTime;

    vec2 scroll = dir * t * WindParams.w;
    float g1 = vnoise(wp * 0.045 - scroll * 0.18);
    float g2 = vnoise(wp * 0.13 - scroll * 0.42 + 17.3);
    float gust = smoothstep(0.2, 0.9, g1 * 0.7 + g2 * 0.3);

    float freq = mix(1.6, 2.6, fract(phase * 7.13)) / max(stiffness, 0.3);
    float osc = sin(t * freq + phase * TAU) * (0.25 + 0.75 * gust);
    float flutter = sin(t * freq * 3.1 + phase * 17.0) * gust;

    vec2 perp = vec2(-dir.y, dir.x);
    vec2 d = dir * (0.12 + 0.38 * gust + 0.10 * osc) + perp * (0.05 * osc + 0.035 * flutter);
    return d * str / max(stiffness, 0.3);
}

// ── lighting ─────────────────────────────────────────────────────────────────
vec3 sampleLightmap(vec2 lm) {
    // lightmap coords are 0..240 (level * 16); +8 hits the texel centre like vanilla
    return texture2D(LightMap, (lm + 8.0) / 256.0).rgb;
}

// Direct-light visibility: open sky gets full sun, canopies give moving dappled light.
float sunVisibility(vec2 lm, vec2 worldXZ) {
    float sky = clamp(lm.y / 240.0, 0.0, 1.0);
    float vis = smoothstep(0.55, 0.95, sky);
    float canopy = 1.0 - smoothstep(0.88, 1.0, sky);
    if (canopy > 0.001) {
        vec2 drift = WindParams.xy * GameTime * 0.08;
        float d = vnoise(worldXZ * 1.35 + drift) * 0.65 + vnoise(worldXZ * 3.1 - drift * 1.7) * 0.35;
        vis *= mix(1.0, smoothstep(0.42, 0.62, d) * 0.85 + 0.15, canopy);
    }
    return vis;
}

// mat: x = translucency, y = specular, z = gloss exponent, w = ambient occlusion
vec3 shadeVegetation(vec3 albedo, vec3 N, vec3 V, vec2 lm, vec4 mat, vec2 worldXZ) {
    vec3 ambient = sampleLightmap(lm);
    float sunVis = sunVisibility(lm, worldXZ);
    vec3 direct = LightColor * sunVis;
    vec3 L = LightDir;

    float wet = Wetness * smoothstep(0.7, 1.0, lm.y / 240.0);
    albedo *= 1.0 - wet * 0.18;

    float ndl = dot(N, L);
    float wrap = clamp(ndl * 0.6 + 0.4, 0.0, 1.0);
    vec3 light = ambient * (0.80 * mat.w + 0.36 * wrap * direct);
    vec3 color = albedo * light;

    // Light transmitted through thin leaves (backlit glow when looking towards the sun)
    float back = pow(clamp(dot(V, -L), 0.0, 1.0), 4.0);
    float trans = (back * 0.85 + max(-ndl, 0.0) * 0.25) * mat.x;
    color += albedo * direct * trans * 1.35;

    // Waxy specular sheen, stronger when wet
    vec3 H = normalize(L + V);
    float spec = pow(max(dot(N, H), 0.0), mat.z) * mat.y * (1.0 + wet * 3.0);
    color += direct * spec;

    // Faint sky reflection at grazing angles
    float fres = pow(1.0 - abs(dot(N, V)), 4.0) * (0.06 + wet * 0.12);
    color += SkyColor * fres * ambient;

    return color;
}

#ifdef HYG_VERTEX
uniform sampler2D TrampleMap;  // unit 2: r = intensity, g/b = push direction, a = y level

// Manual bilinear sample: every texel is validated against the plant's Y level.
// Returns x = flatten amount, yz = direction the plants are pushed towards.
// Y is stored modulo 256 (one byte), the hetsom world is 4096 tall.
float trampleY(float a, float y) { float d = abs(a * 255.0 - mod(y, 256.0)); return step(min(d, 256.0 - d), 1.5); }

vec3 sampleTrample(vec2 worldXZ, float y) {
    vec2 p = worldXZ - 0.5;
    vec2 i = floor(p);
    vec2 f = p - i;
    vec4 w = vec4((1.0 - f.x) * (1.0 - f.y), f.x * (1.0 - f.y), (1.0 - f.x) * f.y, f.x * f.y);

    vec4 s0 = texture2D(TrampleMap, (mod(i, 512.0) + 0.5) / 512.0);
    vec4 s1 = texture2D(TrampleMap, (mod(i + vec2(1.0, 0.0), 512.0) + 0.5) / 512.0);
    vec4 s2 = texture2D(TrampleMap, (mod(i + vec2(0.0, 1.0), 512.0) + 0.5) / 512.0);
    vec4 s3 = texture2D(TrampleMap, (mod(i + vec2(1.0, 1.0), 512.0) + 0.5) / 512.0);

    vec4 v = vec4(s0.r * trampleY(s0.a, y),
                  s1.r * trampleY(s1.a, y),
                  s2.r * trampleY(s2.a, y),
                  s3.r * trampleY(s3.a, y)) * w;

    float amount = v.x + v.y + v.z + v.w;
    vec2 dir = (s0.gb * 2.0 - 1.0) * v.x + (s1.gb * 2.0 - 1.0) * v.y
             + (s2.gb * 2.0 - 1.0) * v.z + (s3.gb * 2.0 - 1.0) * v.w;
    float len = length(dir);
    dir = len > 1e-4 ? dir / len : vec2(0.0);
    return vec3(amount, dir);
}

// Horizontal push away from the player's legs / body.
vec2 playerPush(vec3 relPos, float radius, float yRange) {
    vec3 d = relPos - PlayerPos;
    float hd = length(d.xz);
    if (hd > radius || d.y < -0.5 || d.y > yRange) return vec2(0.0);
    float k = 1.0 - hd / radius;
    return (d.xz / max(hd, 1e-3)) * k * k;
}
#endif
