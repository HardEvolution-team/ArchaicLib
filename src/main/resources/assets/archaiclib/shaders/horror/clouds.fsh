#version 330 compatibility
#include "horror/common.glsl"
uniform vec2 full;
// Ray march through the cloud slab. rgb = light, a = transmittance.
void main() {
    vec2 uv = tracedUv(full);
    vec3 ray = rayAt(uv);
    float depth = textureLod(depthMap, uv, 0.).r;
    float dist = isSky(depth) ? 1.e6 : length(viewAt(uv));
    float y0 = (172. - eye.y) / ray.y, y1 = (322. - eye.y) / ray.y;
    float a = max(min(y0, y1), 0.), b = min(max(y0, y1), dist);
    if (abs(ray.y) < .012) { a = 0.; b = eye.y > 172. && eye.y < 322. ? min(dist, 1200.) : 0.; }
    if (b <= a || a > 5200. || hasSky < .5) { result = vec4(0., 0., 0., 1.); return; }
    b = min(b, a + 1500.);
    int count = 26 + int(quality) * 12;
    float rnd = dither(), len = (b - a) / float(count);
    float facing = dot(ray, sun);
    float phase = henyey(facing, .80) * .42 + henyey(facing, .22) * .62 + henyey(facing, -.25) * .28;
    vec3 sum = vec3(0.);
    float through = 1., mean = 0., mass = 0.;
    for (int i = 0; i < count && through > .015; i++) {
        float t = a + (float(i) + rnd) * len;
        vec3 p = eye + ray * t;
        float d = cloudDensity(p, true);
        if (d <= .001) continue;
        float shade = 0., stride = 9.;
        vec3 q = p;
        for (int j = 0; j < 5; j++) {
            q += sun * stride;
            shade += cloudDensity(q, j < 2) * stride;
            stride *= 1.65;
        }
        float h = clamp((p.y - 172.) / 150., 0., 1.);
        // Beer's law plus a slower octave standing in for multiple scattering.
        float beam = exp(-shade * .060) + .32 * exp(-shade * .016);
        float powder = 1. - .65 * exp(-d * 5.);
        vec3 light = sunColor * beam * powder * phase * 2.1;
        light += (skyAmbient * .30 + duskColor * .16) * (.18 + .82 * h) * (1. - .45 * d);
        float bolt = weather.z * smoothstep(.35, .8, textureLod(noise3, p / 900. + floor(time * 3.) * .31, 0.).r);
        light += vec3(.75, .85, 1.) * bolt * 1.6;
        float pass = exp(-d * len * .052);
        float part = through * (1. - pass);
        sum += light * part;
        mean += t * part;
        mass += part;
        through *= pass;
    }
    if (mass > .001) {
        // Far clouds sink into the haze.
        float haze = 1. - exp(-mean / mass * .00042);
        sum = mix(sum, skyBase(ray) * (1. - through), haze);
    }
    through = through < .02 ? 0. : through;
    result = vec4(sum, through);
}
