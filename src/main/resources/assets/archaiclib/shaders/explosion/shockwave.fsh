#version 330 compatibility
#include "explosion/noise.glsl"
#include "explosion/depth.glsl"
uniform sampler2D scene;
uniform mat4 view;
uniform vec3 center;
uniform float waveRadius;
uniform float strength;
uniform vec3 lightPosition;
uniform float lightRadius;
uniform float heatStrength;
uniform float age;
uniform float glow;
// Cloud ellipsoid that shades the ground: camera-relative centre, horizontal/vertical radii, darkness.
uniform vec3 cloudCenter;
uniform vec3 cloudShape;
uniform vec3 sunDirection;
uniform vec3 ambientColor;
vec3 fxSurface(vec2 at) {
    float z = fxEyeDepth(texture(sceneDepth, at).r);
    return vec3((at * 2.0 - 1.0) / vec2(projection[0][0], projection[1][1]), -1.0) * z;
}
in vec2 uv;
out vec4 fragColor;
void main() {
    // Ray/sphere tangency, not a screen-aligned circle: perspective remains correct when off axis or inside the shell.
    vec3 ray = normalize(vec3((uv * 2.0 - 1.0) / vec2(projection[0][0], projection[1][1]), -1.0));
    vec3 c = (view * vec4(center, 1.0)).xyz;
    float along = dot(c, ray);
    float impact = length(c - ray * along);
    float thickness = max(1.0, waveRadius * .025);
    float band = exp(-pow((impact - waveRadius) / thickness, 2.0));
    float hit = along - sqrt(max(0.0, waveRadius * waveRadius - impact * impact));
    if (hit < 0.0) hit = along + sqrt(max(0.0, waveRadius * waveRadius - impact * impact));
    float depth = texture(sceneDepth, uv).r;
    float sceneDistance = depth > .999999 ? 1e10 : fxEyeDepth(depth) / max(.001, -ray.z);
    band *= step(0.0, along) * step(0.0, hit) * smoothstep(hit - thickness, hit + thickness, sceneDistance);
    vec2 direction = ray.xy * max(.01, -c.z) - c.xy * max(.01, -ray.z);
    direction /= max(.001, length(direction));
    vec2 offset = direction * band * strength * vec2(viewport.w / viewport.z, 1.0);
    // Refractive hot-air column follows the integrated thermal, tapering above the flame.
    // An ellipsoid intersection gives a volume mask, with scene-depth occlusion on its near face.
    vec3 hot = (view * vec4(lightPosition + vec3(0.0, lightRadius * 1.1, 0.0), 1.0)).xyz;
    vec3 worldRay = transpose(mat3(view)) * ray;
    vec3 worldDelta = transpose(mat3(view)) * hot;
    vec3 radii = max(vec3(1.0), vec3(lightRadius * .85, lightRadius * 2.0, lightRadius * .85));
    vec3 er = worldRay / radii, ec = worldDelta / radii;
    float a = dot(er, er), b = dot(er, ec), discriminant = b * b - a * (dot(ec, ec) - 1.0);
    float hotHit = (b - sqrt(max(0.0, discriminant))) / max(1e-8, a);
    float volume = clamp(discriminant / max(1e-8, a), 0.0, 1.0);
    volume *= step(0.0, discriminant) * step(0.0, b)
            * smoothstep(hotHit - lightRadius * .15, hotHit + lightRadius * .15, sceneDistance);
    vec3 samplePoint = (worldRay * max(0.0, b / max(a, 1e-8)) - worldDelta) / radii;
    vec3 noisePoint = samplePoint * 5.0 - vec3(0.0, age * 2.4, 0.0);
    vec2 ripple = fxVol(noisePoint).ra - .5;
    offset += ripple * heatStrength * volume * vec2(viewport.w / viewport.z, 1.0);
    vec2 halfTexel = .5 / viewport.zw;
    // Chromatic dispersion in the compressed shell: channels refract by slightly different amounts.
    vec3 refracted;
    refracted.r = texture(scene, clamp(uv + offset * 1.3, halfTexel, 1.0 - halfTexel)).r;
    refracted.g = texture(scene, clamp(uv + offset, halfTexel, 1.0 - halfTexel)).g;
    refracted.b = texture(scene, clamp(uv + offset * .7, halfTexel, 1.0 - halfTexel)).b;
    // The fireball lights the surroundings: reconstruct the surface from depth, inverse-square warm light.
    if (glow > .001 && depth < .999999) {
        vec3 surface = ray * sceneDistance;
        vec3 toLamp = (view * vec4(lightPosition + vec3(0.0, lightRadius * .5, 0.0), 1.0)).xyz - surface;
        // Block faces turned to the fireball light up. Take the flatter neighbour on each axis to keep edges clean.
        vec2 px = vec2(1.0 / viewport.z, 0.0), py = vec2(0.0, 1.0 / viewport.w);
        vec3 r = fxSurface(uv + px) - surface, l = surface - fxSurface(uv - px);
        vec3 u = fxSurface(uv + py) - surface, d = surface - fxSurface(uv - py);
        vec3 n = normalize(cross(abs(r.z) < abs(l.z) ? r : l, abs(u.z) < abs(d.z) ? u : d));
        float facing = .25 + .95 * max(0.0, dot(n, normalize(toLamp)));
        float falloff = lightRadius * lightRadius * 2.0 / (dot(toLamp, toLamp) + lightRadius * lightRadius);
        // At night the rendered terrain is almost black; recover some of its albedo so the flash can light it.
        vec3 lit = refracted + .22 * refracted / (max(refracted.r, max(refracted.g, refracted.b)) + .03);
        refracted += lit * vec3(1.7, .85, .35) * min(1.0, glow) * min(1.2, falloff) * facing;
    }
    if (cloudShape.z > .004 && depth < .999999) {
        vec3 o = (worldRay * sceneDistance - cloudCenter) / cloudShape.xyx, s = sunDirection / cloudShape.xyx;
        float nearest = max(0.0, -dot(o, s) / dot(s, s));
        refracted *= 1.0 - cloudShape.z * (1.0 - smoothstep(.35, 1.15, length(o + s * nearest)));
    }
    // Thin Wilson condensation at the pressure front, separate from the slower lifted ground dust.
    float condensation = band * clamp(strength * 9.0, 0.0, .16);
    refracted += band * strength * 1.5 * ambientColor;
    fragColor = vec4(mix(refracted, min(vec3(1.0), ambientColor * 1.15), condensation), 1.0);
}
