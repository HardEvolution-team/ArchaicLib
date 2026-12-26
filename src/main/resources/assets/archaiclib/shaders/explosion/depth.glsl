uniform sampler2D sceneDepth;
uniform vec4 viewport;
uniform mat4 projection;
float fxEyeDepth(float depth) {
    return projection[3][2] / (depth * 2.0 - 1.0 + projection[2][2]);
}
float fxSoftDepth(float eyeDepth, float softness) {
    vec2 uv = (gl_FragCoord.xy - viewport.xy) / viewport.zw;
    float d = texture(sceneDepth, uv).r;
    if (d >= .999999) return 1.0;
    return clamp((fxEyeDepth(d) - eyeDepth) / max(.05, softness), 0.0, 1.0);
}
