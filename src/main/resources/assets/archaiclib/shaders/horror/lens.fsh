#version 330 compatibility
in vec2 uv; out vec4 result;
uniform sampler2D source; uniform vec2 pixel; uniform float grain, frame, sharpness, smoothing;
float l(vec3 c) { return dot(c, vec3(.299, .587, .114)); }
vec3 at(vec2 o) { return textureLod(source, uv + o * pixel, 0.).rgb; }
float hash(vec2 p) { vec3 h = fract(p.xyx * .1031); h += dot(h, h.yzx + 33.33); return fract((h.x + h.y) * h.z); }
// Edge smoothing, light sharpening of what is not an edge, film grain.
void main() {
    vec3 m = at(vec2(0.));
    vec3 cn = at(vec2(0., 1.)), cs = at(vec2(0., -1.)), ce = at(vec2(1., 0.)), cw = at(vec2(-1., 0.));
    float nw = l(at(vec2(-1., 1.))), ne = l(at(vec2(1., 1.))), sw = l(at(vec2(-1., -1.))), se = l(at(vec2(1., -1.)));
    float lm = l(m), lo = min(lm, min(min(nw, ne), min(sw, se))), hi = max(lm, max(max(nw, ne), max(sw, se)));
    vec3 col = m;
    if (smoothing > 0. && hi - lo > max(.045, hi * .16)) {
        vec2 d = vec2(sw + se - nw - ne, nw + sw - ne - se);
        d = vec2(-d.x, d.y) * vec2(-1., 1.);
        float r = 1. / (min(abs(d.x), abs(d.y)) + max((nw + ne + sw + se) * .03125, .0078));
        d = clamp(d * r, -6., 6.);
        vec3 a = .5 * (at(d * (1. / 3. - .5)) + at(d * (2. / 3. - .5)));
        vec3 b = a * .5 + .25 * (at(d * -.5) + at(d * .5));
        float lb = l(b);
        col = lb < lo || lb > hi ? a : b;
    } else {
        vec3 around = (cn + cs + ce + cw) * .25;
        col = clamp(m + (m - around) * .55 * sharpness, min(m, min(min(cn, cs), min(ce, cw))) - .01, max(m, max(max(cn, cs), max(ce, cw))) + .01);
    }
    vec2 g = gl_FragCoord.xy + mod(frame, 97.) * vec2(37.7, 71.3);
    float n = hash(g) + hash(g + 19.7) - 1.;
    float lum = l(col);
    col += n * grain * .055 * (1. - .6 * lum) * smoothstep(-.02, .12, lum);
    result = vec4(col + (hash(g + 5.) - .5) / 255., 1.);
}
