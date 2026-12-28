#version 120
varying vec2 uv, light;
varying vec3 eye, normal;
void main() {
    vec4 p = gl_ModelViewMatrix * gl_Vertex;
    eye = p.xyz;
    normal = gl_NormalMatrix * gl_Normal;
    uv = gl_MultiTexCoord0.xy;
    light = (gl_TextureMatrix[1] * gl_MultiTexCoord1).xy;
    gl_FogFragCoord = length(p.xyz);
    gl_Position = gl_ProjectionMatrix * p;
}
