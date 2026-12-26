#version 330 compatibility
#include "explosion/noise.glsl"
#include "explosion/depth.glsl"
in vec2 local;
in vec4 tint;
in vec4 params;
in vec3 eyePosition;
in float size;
out vec4 fragColor;
void main() {
    float soft = fxSoftDepth(-eyePosition.z, max(.05, size * .5));
    if (soft <= 0.0 || tint.a <= 0.0) discard;
    // Streak: thin hot core, white at the head and cooling to orange along the tail and with age.
    float along = local.x * .5 + .5;
    float across = exp(-local.y * local.y * 5.0);
    float temperature = mix(.40, 1.0, along * along) * (.55 + .45 * clamp(params.x, 0.0, 1.0));
    vec3 color = fxBlackbody(temperature) * (1.0 + across * 1.5);
    fragColor = vec4(color, across * smoothstep(0.0, .35, along) * tint.a * soft);
}
