#version 330 compatibility
in vec2 uv; out vec4 result;
uniform sampler2D source; uniform vec2 texel; uniform float first;
vec3 s(float x, float y) {
    vec3 c = textureLod(source, uv + vec2(x, y) * texel, 0.).rgb;
    return first > .5 ? c / (1. + max(c.r, max(c.g, c.b)) * .25) : c;
}
void main() {
    vec3 c = s(0., 0.) * .125;
    c += (s(-1., -1.) + s(1., -1.) + s(-1., 1.) + s(1., 1.)) * .125;
    c += (s(-2., 0.) + s(2., 0.) + s(0., -2.) + s(0., 2.)) * .0625;
    c += (s(-2., -2.) + s(2., -2.) + s(-2., 2.) + s(2., 2.)) * .03125;
    result = vec4(c, 1.);
}
