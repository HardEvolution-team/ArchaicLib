#version 330 compatibility
#include "horror/common.glsl"
uniform sampler2D lit;
uniform float reflections;
uniform vec2 full;
#include "horror/reflect.glsl"
// Blurred reflections of damp surfaces. rgb = what is mirrored, a = 1 where there is something.
void main() {
    vec2 uv = tracedUv(full);
    result = vec4(0.);
    float depth = textureLod(depthMap, uv, 0.).r, much = textureLod(lit, uv, 0.).a;
    if (isSky(depth) || much <= .03 || much >= GLOSS_TO || reflections < .01) return;
    vec3 v = viewPos(uv, depth), ray = rayAt(uv);
    float dist = length(v);
    if (dist > 60.) return;
    vec4 nw = normalAt(uv, v);
    float rnd = dither();
    vec2 s = gl_FragCoord.xy + mod(frame, 128.) * vec2(5.588, 3.117);
    vec3 m = normalize(nw.xyz + (vec3(hash12(s), hash12(s.yx + 41.7), rnd) - .5) * .16 * (1. - much));
    float fres = mix(.035, 1., pow(1. - max(dot(-ray, m), 0.), 5.));
    if (clamp(fres * much * reflections, 0., 1.) * (1. - smoothstep(40., 60., dist)) < .004) return;
    result = vec4(reflected(v, ray, m, lightAt(eye + ray * dist + nw.xyz * .5).x, rnd), 1.);
    if (any(isnan(result))) result = vec4(0.);
}
