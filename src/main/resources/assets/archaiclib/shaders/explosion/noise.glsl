// Value noise in object space: stable as the camera moves, animated by advection.
float fxHash(vec3 p) {
    p = fract(p * .1031);
    p += dot(p, p.yzx + 33.33);
    return fract((p.x + p.y) * p.z);
}
float fxNoise(vec3 p) {
    vec3 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(mix(fxHash(i), fxHash(i + vec3(1,0,0)), f.x),
                   mix(fxHash(i + vec3(0,1,0)), fxHash(i + vec3(1,1,0)), f.x), f.y),
               mix(mix(fxHash(i + vec3(0,0,1)), fxHash(i + vec3(1,0,1)), f.x),
                   mix(fxHash(i + vec3(0,1,1)), fxHash(i + vec3(1,1,1)), f.x), f.y), f.z);
}
float fxFbm(vec3 p) {
    float n = 0.0, weight = .55;
    for (int i = 0; i < 4; ++i) {
        n += fxNoise(p) * weight;
        p = p * 2.03 + vec3(7.1, 3.7, 1.9);
        weight *= .48;
    }
    return n;
}
/** Cheap three-octave variant for secondary (shadow / warp) lookups. */
float fxFbm3(vec3 p) {
    return fxNoise(p) * .56 + fxNoise(p * 2.03 + vec3(7.1, 3.7, 1.9)) * .28
            + fxNoise(p * 4.11 + vec3(2.3, 9.1, 5.7)) * .14;
}
/** Billowy "cauliflower" noise: folded octaves give the rounded lobes of a convective cloud. */
float fxBillow(vec3 p) {
    float n = 0.0, weight = .5;
    for (int i = 0; i < 4; ++i) {
        n += (1.0 - abs(fxNoise(p) * 2.0 - 1.0)) * weight;
        p = p * 2.07 + vec3(3.3, 8.1, 4.7);
        weight *= .5;
    }
    return n;
}
/** Approximate blackbody ramp: t = 0 dull red (~800 K) .. 1 white-yellow (~6000 K). Returns HDR radiance. */
vec3 fxBlackbody(float t) {
    t = clamp(t, 0.0, 1.0);
    vec3 c = vec3(smoothstep(0.0, .30, t), smoothstep(.16, .85, t) * .74, smoothstep(.50, 1.0, t) * .52);
    return c * (.15 + t * t * 3.6);
}
/** Henyey-Greenstein phase function, scaled so that g = 0 returns 1. */
float fxPhase(float cosine, float g) {
    float g2 = g * g;
    return (1.0 - g2) / pow(max(1e-4, 1.0 + g2 - 2.0 * g * cosine), 1.5);
}
// ---- Baked volume: tileable noise rendered once into a 3D texture (see bake.fsh). ----
// r, g: independent 4-octave fBm; b: 4-octave billow; a: single-octave value noise. Period FX_PERIOD units.
#define FX_PERIOD 6.0
uniform sampler3D noiseVolume;
uniform sampler3D billowVolume;
uniform sampler3D detailVolume;
// Static swizzles at each call site allow the compiler to omit unused texture reads.
vec4 fxVol(vec3 p) {
    vec3 uvw = p * (1.0 / FX_PERIOD);
    return vec4(texture(noiseVolume, uvw).rg, texture(billowVolume, uvw).r, texture(detailVolume, uvw).r);
}
/** Lattice hash wrapped to the given period, so the baked texture tiles seamlessly under GL_REPEAT. */
float fxNoiseTiled(vec3 p, float period) {
    vec3 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    #define H(o) fxHash(mod(i + o, period))
    return mix(mix(mix(H(vec3(0,0,0)), H(vec3(1,0,0)), f.x), mix(H(vec3(0,1,0)), H(vec3(1,1,0)), f.x), f.y),
               mix(mix(H(vec3(0,0,1)), H(vec3(1,0,1)), f.x), mix(H(vec3(0,1,1)), H(vec3(1,1,1)), f.x), f.y), f.z);
    #undef H
}
