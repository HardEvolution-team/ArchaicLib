// Helpers of the electrical effect shaders. Output is premultiplied, gamma-encoded; with the HaEv HDR
// pipeline active (hdr = 1) values above 1 are kept for bloom, otherwise they are tone-mapped here.
uniform float time;
uniform float gain;
uniform float hdr;

vec3 encode(vec3 lin) {
    if (hdr < 0.5) lin = vec3(1.0) - exp(-lin);
    return pow(max(lin, 0.0), vec3(1.0 / 2.2));
}

float hash(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float vnoise(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), u.x), mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), u.x), u.y);
}

float fbm(vec2 p) {
    float s = 0.0, a = 0.5;
    for (int i = 0; i < 5; i++) { s += a * vnoise(p); p = p * 2.03 + vec2(17.1, 3.7); a *= 0.5; }
    return s;
}

// Linear-light colour of a black body at K kelvin (fit of the CIE locus), unit brightness.
vec3 blackbody(float K) {
    float t = K / 100.0;
    float r = t <= 66.0 ? 1.0 : clamp(1.292936 * pow(t - 60.0, -0.1332047), 0.0, 1.0);
    float g = t <= 66.0 ? clamp(0.3900816 * log(t) - 0.6318414, 0.0, 1.0) : clamp(1.1298909 * pow(t - 60.0, -0.0755148), 0.0, 1.0);
    float b = t >= 66.0 ? 1.0 : (t <= 19.0 ? 0.0 : clamp(0.5432068 * log(t - 10.0) - 1.1962541, 0.0, 1.0));
    return pow(vec3(r, g, b), vec3(2.2));
}

// Visible glow of hot metal: invisible below ~750 K (Draper point), then rising steeply.
float incandescence(float K) {
    float x = max(0.0, (K - 770.0) / 900.0);
    return x * x * x * 5.0 + x * 0.4;
}
