#version 120
// Shared vertex stage of the electrical effects: geometry is built on the CPU (camera-facing ribbons,
// billboards, tubes); per vertex: uv (texcoord 0), extra (texcoord 1: seed / age / temperature), colour.
varying vec2 uv;
varying vec2 extra;
varying vec4 col;
varying vec3 viewPos;
void main() {
    uv = gl_MultiTexCoord0.xy;
    extra = gl_MultiTexCoord1.xy;
    col = gl_Color;
    vec4 vp = gl_ModelViewMatrix * gl_Vertex;
    viewPos = vp.xyz;
    gl_Position = gl_ProjectionMatrix * vp;
}
