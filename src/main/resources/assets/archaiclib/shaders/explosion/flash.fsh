#version 330 compatibility
#include "explosion/depth.glsl"
uniform mat4 view;
uniform float exposure;
uniform float glow;
uniform vec3 center;
uniform float lightRadius;
in vec2 uv;
out vec4 fragColor;
// Output is premultiplied: blend ONE, ONE_MINUS_SRC_ALPHA. The veil whites out, the glow adds light.
void main() {
    float vignette = 1.0 - .15 * dot(uv - .5, uv - .5);
    float veil = clamp(exposure * vignette, 0.0, 1.0);
    vec3 color = vec3(1.0, .97, .87) * veil;
    vec4 eye = view * vec4(center, 1.0);
    vec4 clip = projection * eye;
    if (glow > .001 && clip.w > .01) {
        vec2 sourceUv = clip.xy / clip.w * .5 + .5;
        vec2 aspect = vec2(viewport.z / viewport.w, 1.0);
        vec2 d = (uv - sourceUv) * aspect;
        float r = length(d);
        float apparent = clamp(lightRadius * projection[1][1] / max(1.0, -eye.z), .01, 1.5);
        // Occlusion probe at the fireball's own pixel: hidden fireballs give only a faint glow over the horizon.
        float sceneD = texture(sceneDepth, clamp(sourceUv, vec2(.001), vec2(.999))).r;
        float visible = sceneD >= .999999 || fxEyeDepth(sceneD) > -eye.z - lightRadius ? 1.0 : .25;
        visible *= 1.0 - smoothstep(1.0, 1.4, max(abs(sourceUv.x - .5), abs(sourceUv.y - .5)) * 2.0);
        float halo = exp(-r / (apparent * .9 + .02)) * .8 + exp(-r / (apparent * 3.0 + .08)) * .28;
        // Anamorphic streak, as from a camera lens.
        float streak = exp(-abs(d.y) / (apparent * .06 + .003)) * exp(-abs(d.x) / (apparent * 2.5 + .25)) * .16;
        color += (vec3(1.0, .62, .28) * halo + vec3(1.0, .75, .45) * streak) * glow * visible;
    }
    fragColor = vec4(color, veil);
}
