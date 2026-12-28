#version 330 compatibility
// machine parts, many places of one model; lit like the fixed pipeline does it
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec2 aTex;
layout(location = 2) in vec3 aNormal;
layout(location = 3) in vec4 iRow0;
layout(location = 4) in vec4 iRow1;
layout(location = 5) in vec4 iRow2;
layout(location = 6) in vec2 iMove;
layout(location = 7) in vec4 iColor;
layout(location = 8) in vec2 iLight;
layout(location = 9) in vec4 aColor;
out vec2 tex, lightTex;
out vec4 tint;
out float far;

void main() {
    vec4 p = vec4(aPos, 1.0);
    vec4 eye = gl_ModelViewMatrix * vec4(dot(iRow0, p), dot(iRow1, p), dot(iRow2, p), 1.0);
    vec3 n = normalize(gl_NormalMatrix * vec3(dot(iRow0.xyz, aNormal), dot(iRow1.xyz, aNormal), dot(iRow2.xyz, aNormal)));
    vec3 light = gl_LightModel.ambient.rgb;
    for (int i = 0; i < 2; i++)
        light += gl_LightSource[i].ambient.rgb + gl_LightSource[i].diffuse.rgb * max(0.0, dot(n, normalize(gl_LightSource[i].position.xyz)));
    // parts that shine by themselves have 1024 added to their light
    bool lit = iLight.x < 1024.0;
    vec4 base = iColor * aColor;
    tint = vec4(lit ? min(base.rgb * light, 1.0) : base.rgb, base.a);
    tex = aTex + iMove;
    lightTex = (gl_TextureMatrix[1] * vec4(iLight.x - (lit ? 0.0 : 1024.0), iLight.y, 0.0, 1.0)).xy;
    far = length(eye.xyz);
    gl_Position = gl_ProjectionMatrix * eye;
}
