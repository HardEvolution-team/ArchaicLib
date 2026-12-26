#version 330 compatibility
#include "explosion/noise.glsl"
#include "explosion/depth.glsl"
// Smoke, flame and debris in one depth-sorted batch. Output is premultiplied linear-ish HDR; resolve.fsh compresses it.
uniform mat4 view;
uniform vec3 lightPosition;
uniform vec3 lightColor;
uniform float lightRadius;
uniform vec3 sunDirection;
uniform vec3 sunColor;
uniform vec3 ambientColor;
uniform float fogDistance;
in vec2 local;
in vec4 tint;
in vec4 params;
in vec4 motion;
in vec3 eyePosition;
in float size;
out vec4 fragColor;

vec4 flame() {
    float rr = dot(local, local), t = params.w / max(.05, size);
    float c = cos(params.z), s = sin(params.z);
    vec3 q = vec3(mat2(c, s, -s, c) * local * 1.5, params.y + params.w * .5);
    vec3 warp = vec3(fxVol(q * .8).rg, fxVol(q * .8 + 3.1).r) - .5;
    // Turbulence is stretched along the updraught, which draws tongues instead of blobs.
    vec3 tq = q + warp * 1.9 - vec3(0.0, t * .5, 0.0);
    float lobes = fxVol(tq).b, detail = fxVol(tq * 3.7 + warp * 2.0).a * .65 + fxVol(tq * 9.0).a * .35;
    float body = (1.0 - rr) * 1.15 - (1.0 - lobes) * .85 - (1.0 - detail) * .30 + .12;
    if (body <= 0.0) return vec4(0.0);
    float density = 1.0 - exp(-body * 4.5);
    // Dense lobes stay white-hot; thin and folded parts have already cooled to orange, then to soot.
    float temperature = clamp(params.x * (.30 + body * .85 + (lobes - .5) * .5), 0.0, 1.0);
    vec3 emission = fxBlackbody(temperature) * 1.5;
    vec3 soot = vec3(.055, .045, .04) * (ambientColor + sunColor * .5);
    return vec4(emission + soot, 1.0) * density * tint.a;
}

void main() {
    float rr = dot(local, local);
    if (rr >= 1.0 || tint.a <= 0.0) discard;
    int kind = int(motion.w + .5);
    float soft = fxSoftDepth(-eyePosition.z, size * (kind == 7 ? .5 : .8));
    if (soft <= 0.0) discard;
    if (kind == 1) {
        fragColor = flame() * soft;
        if (fragColor.a < .002) discard;
        return;
    }
    vec3 sun = mat3(view) * sunDirection;
    vec3 viewDirection = normalize(eyePosition);
    float sphere = sqrt(1.0 - rr);
    if (kind == 7) {
        // Debris: an angular, opaque, sun-lit fragment rather than a puff.
        float angle = atan(local.y, local.x);
        float outline = .55 + .45 * fxVol(vec3(cos(angle) * 1.7, sin(angle) * 1.7, params.y)).a;
        if (rr > outline * outline) discard;
        vec2 facet = fxVol(vec3(local * 3.0, params.y)).ra - .5;
        vec3 n = normalize(vec3(local + facet, .8));
        vec3 rock = tint.rgb * (ambientColor * (.45 + .3 * n.y) + sunColor * max(0.0, dot(n, sun)) * .9);
        fragColor = vec4(rock, 1.0) * tint.a * soft;
        return;
    }
    // Only the noise is rotated per puff: normals stay in eye space, so the whole cloud agrees on where the sun is.
    float c = cos(params.z), s = sin(params.z);
    mat2 spin = mat2(c, s, -s, c);
    float t = params.w;
    // Dirt jets are quads aligned with their flight: no spin, coarse along the axis and fibrous across it.
    if (kind == 9) spin = mat2(1.0);
    vec3 p = vec3(spin * local * (kind == 9 ? vec2(1.6, 3.4) : vec2(1.9)), sphere * 1.1) + vec3(params.y, params.y * .37, params.y * .21);
    p.y -= t * .06;
    // Domain warping gives curled, sheared wisps instead of round value-noise blobs.
    vec3 warp = vec3(fxVol(p * .75 + vec3(0.0, 0.0, t * .04)).rg, fxVol(p * .75 + vec3(2.7, 8.4, 0.0)).r) - .5;
    vec3 q = p + warp * 2.0;
    float lobes = fxVol(q).b;
    float density = lobes * .74 + fxVol(q * 5.3).a * .15 + fxVol(q * 11.0).a * .11;
    float ragged = kind == 9 ? 1.25 : kind == 5 || kind == 8 ? .95 : .86;
    float column = max(0.0, sphere * 1.05 - (1.0 - density) * ragged);
    float opacity = (1.0 - exp(-column * column * 4.2)) * tint.a;
    if (opacity < .002) discard;
    opacity *= soft;
    // Macro normal: 0 in the core of the cloud .. 1 on its surface.
    vec3 macro = mat3(view) * motion.xyz;
    float surface = min(1.0, length(motion.xyz));
    if (kind == 9) { macro = normalize(macro + .001) * .4; surface = .7; }
    vec3 relief = vec3(local * 1.1 + (transpose(spin) * warp.xy) * 1.5, sphere * .75 + .1);
    vec3 normal = normalize(relief * .75 + macro * 1.25);
    // Self-shadowing: a tap toward the sun through the same warped field, plus the bulk of the cloud in between.
    vec3 step3 = vec3(spin * sun.xy, sun.z);
    float towardSun = fxVol(q + step3 * .45).b;
    float bulk = clamp(.55 - dot(macro, sun) * .75, 0.0, 1.2);
    float shadow = exp(-max(0.0, towardSun - lobes + .12) * 3.0 - bulk * .85);
    float wrap = clamp((dot(normal, sun) + .30) / 1.30, 0.0, 1.0);
    // Silver lining: strong forward scattering through thin edges when looking toward the sun.
    float silver = fxPhase(dot(viewDirection, sun), .72) * .09 * exp(-column * 3.0) * (.3 + .7 * surface);
    float sky = .68 + .37 * dot(normal, mat3(view) * vec3(0.0, 1.0, 0.0));
    // Creases between the lobes and the inside of the cloud receive little sky light.
    float occlusion = mix(.62, 1.0, surface) * smoothstep(.1, .85, density + .15);
    vec3 albedo = tint.rgb * (.72 + density * .5);
    vec3 color = albedo * (ambientColor * sky * occlusion + sunColor * (wrap * shadow * 1.45 + .10)) + sunColor * silver * tint.rgb;
    // Embedded incandescent gas shows through the cracks of the soot crust.
    float cracks = smoothstep(.30, .85, density) * (1.0 - .45 * surface);
    color = mix(color, color * .5, clamp(params.x * 1.5, 0.0, 1.0));
    color += fxBlackbody(params.x * (.05 + 1.15 * density)) * cracks * smoothstep(.12, .45, params.x) * 1.7 * max(1.0, params.x * 2.2);
    // External fireball light: a lit underside plus warm glow transmitted through thin wisps.
    vec3 lamp = (view * vec4(lightPosition, 1.0)).xyz;
    vec3 delta = lamp - eyePosition;
    float attenuation = lightRadius * lightRadius / max(1.0, dot(delta, delta) + lightRadius * lightRadius);
    vec3 lightDirection = delta / max(.001, length(delta));
    float facing = .2 + .8 * max(0.0, dot(normal, lightDirection));
    float through = fxPhase(dot(viewDirection, lightDirection), .55) * .25 * exp(-column * 1.8);
    color += lightColor * tint.rgb * 1.8 * attenuation * (facing * (.25 + sphere * .55) + through);
    // Aerial perspective: distant cloud fades toward the sky colour.
    float haze = 1.0 - exp(-length(eyePosition) / max(16.0, fogDistance * 2.0));
    color = mix(color, ambientColor * 1.1, haze * .5);
    fragColor = vec4(color, 1.0) * opacity;
}
