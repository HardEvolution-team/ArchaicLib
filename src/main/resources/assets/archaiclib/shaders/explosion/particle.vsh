#version 330 compatibility
layout(location = 0) in vec4 centerSize;
layout(location = 1) in vec4 tintAlpha;
layout(location = 2) in vec4 parameters;
// Sparks: xyz = world velocity (m/s). Gas: xyz = outward normal of the whole cloud. w: particle kind.
layout(location = 3) in vec4 motionKind;
uniform mat4 view;
uniform mat4 projection;
out vec2 local;
out vec4 tint;
out vec4 params;
out vec4 motion;
out vec3 eyePosition;
out float size;
void main() {
    vec2 corner = vec2((gl_VertexID & 1) == 0 ? -1.0 : 1.0, (gl_VertexID & 2) == 0 ? -1.0 : 1.0);
    vec4 eye = view * vec4(centerSize.xyz, 1.0);
    vec3 velocity = mat3(view) * motionKind.xyz;
    float speed = length(velocity.xy);
    if (abs(motionKind.w - 2.0) < .5 && speed > 1e-3) {
        // Spark: a motion-blurred streak with its head at the particle, trailing ~1/25 s of travel.
        vec2 axis = velocity.xy / speed, normal = vec2(-axis.y, axis.x);
        float trail = speed * .04;
        eye.xy += axis * mix(-trail, centerSize.w, corner.x * .5 + .5) + normal * corner.y * centerSize.w;
    } else if (abs(motionKind.w - 9.0) < .5) {
        // Dirt jet: drawn out along its flight; foreshortened when flying at the camera.
        vec2 axis = speed > 1e-3 ? velocity.xy / speed : vec2(0.0, 1.0);
        eye.xy += (axis * corner.x * max(1.0, speed) + vec2(-axis.y, axis.x) * corner.y * .8) * centerSize.w;
    } else {
        // Ground dust is squashed along the world's vertical as seen from the camera; the fragment shader rotates the noise.
        bool flat5 = abs(motionKind.w - 5.0) < .5 || abs(motionKind.w - 8.0) < .5;
        vec2 up = mat3(view)[1].xy;
        vec2 offset = corner * centerSize.w;
        if (flat5) offset -= up * dot(offset, up) * .48;
        eye.xy += offset;
    }
    gl_Position = projection * eye;
    // Large clouds remain visible beyond the vanilla chunk far plane; depth is resolved in the fragment shader.
    gl_Position.z = min(gl_Position.z, gl_Position.w * .999999);
    local = corner; tint = tintAlpha; params = parameters; motion = motionKind;
    eyePosition = eye.xyz; size = centerSize.w;
}
