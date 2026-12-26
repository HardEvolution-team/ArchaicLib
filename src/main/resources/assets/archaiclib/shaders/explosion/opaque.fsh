#version 330 compatibility
uniform sampler2D scene;
void main() {
    // Alpha is the remaining transmission: whatever lies behind contributes less than a visible step.
    if (texelFetch(scene, ivec2(gl_FragCoord.xy), 0).a > 0.006) discard;
    gl_FragDepth = 0.0;
}
