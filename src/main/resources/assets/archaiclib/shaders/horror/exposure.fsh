#version 330 compatibility
in vec2 uv; out vec4 result;
uniform sampler2D source, history; uniform float delta, reset;
// The eye adapts, but only so far: darkness has to stay dark.
void main() {
    float sum = 0., total = 0.;
    for (int y = 0; y < 14; y++) for (int x = 0; x < 14; x++) {
        vec2 p = (vec2(x, y) + .5) / 14.;
        float w = exp(-dot(p - .5, p - .5) * 5.);
        sum += log(max(dot(textureLod(source, p, 0.).rgb, vec3(.2126, .7152, .0722)), .0008)) * w;
        total += w;
    }
    float mean = exp(sum / total);
    float want = clamp(.17 * pow(mean / .17, .34) / mean, .45, 11.);
    float was = textureLod(history, vec2(.5), 0.).r;
    if (reset > .5 || !(was > 0.)) was = want;
    float speed = want < was ? 4.5 : 1.8;
    result = vec4(mix(was, want, 1. - exp(-delta * speed)), 0., 0., 1.);
}
