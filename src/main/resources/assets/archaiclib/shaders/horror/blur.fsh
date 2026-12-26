#version 330 compatibility
#include "horror/common.glsl"
layout(location = 1) out vec4 sunlight;
layout(location = 2) out vec4 lamps;
layout(location = 3) out vec4 way;
uniform sampler2D source, source1, source2, source3;
uniform vec2 texel;
uniform float spread;
void main() {
    vec4 c = textureLod(source, uv, 0.), w0 = textureLod(source3, uv, 0.);
    vec3 s1 = textureLod(source1, uv, 0.).rgb, s2 = textureLod(source2, uv, 0.).rgb;
    float ao = c.r * 2.;
    vec3 a = s1 * 2., b = s2 * 2., d = w0.xyz * 2.;
    float w = 2.;
    bool wide = spread > 1.5;     // The wide pass is only for lamps and bounced light.
    for (int y = -1; y <= 1; y++) for (int x = -1; x <= 1; x++) {
        if (x == 0 && y == 0) continue;
        vec2 t = uv + vec2(x, y) * texel * spread;
        vec4 s = textureLod(source, t, 0.), o = textureLod(source3, t, 0.);
        float k = exp(-abs(s.b - c.b) / (.04 + c.b * .02)) * (abs(o.a - w0.a) < .1 ? 1. : .04);
        if (!wide) {
            ao += s.r * k;
            a += textureLod(source1, t, 0.).rgb * k;
        }
        b += textureLod(source2, t, 0.).rgb * k;
        d += o.xyz * k;
        w += k;
    }
    result = vec4(wide ? c.r : ao / w, c.g, c.b, c.a);
    sunlight = vec4(wide ? s1 : a / w, 1.);
    lamps = vec4(b / w, 1.);
    way = vec4(d / w, w0.a);
}
