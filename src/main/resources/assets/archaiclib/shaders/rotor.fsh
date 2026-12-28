#version 330 compatibility
uniform sampler2D Blocks;
uniform sampler2D Light;
uniform int FogMode;
in vec2 tex, lightTex;
in vec4 tint;
in float far;

void main() {
    vec4 c = texture(Blocks, tex) * tint;
    if (c.a <= 0.1) discard;
    c.rgb *= texture(Light, lightTex).rgb;
    if (FogMode != 0) {
        float d = gl_Fog.density * far;
        float f = FogMode == 9729 ? (gl_Fog.end - far) * gl_Fog.scale : FogMode == 2048 ? exp(-d) : exp(-d * d);
        c.rgb = mix(gl_Fog.color.rgb, c.rgb, clamp(f, 0.0, 1.0));
    }
    gl_FragColor = c;
}
