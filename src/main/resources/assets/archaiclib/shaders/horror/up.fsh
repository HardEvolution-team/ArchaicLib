#version 330 compatibility
in vec2 uv; out vec4 result;
uniform sampler2D source, sharp; uniform vec2 texel;
vec3 s(float x, float y) { return textureLod(source, uv + vec2(x, y) * texel, 0.).rgb; }
void main() {
    vec3 c = s(0., 0.) * 4. + (s(1., 0.) + s(-1., 0.) + s(0., 1.) + s(0., -1.)) * 2.;
    c += s(1., 1.) + s(-1., 1.) + s(1., -1.) + s(-1., -1.);
    result = vec4(mix(textureLod(sharp, uv, 0.).rgb, c / 16., .62), 1.);
}
