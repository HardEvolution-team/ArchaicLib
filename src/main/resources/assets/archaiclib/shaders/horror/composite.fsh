#version 330 compatibility
#include "horror/common.glsl"
uniform sampler2D lit, fogMap;
uniform sampler2D mask;           // half resolution: a = 0 where water may be seen, g = 0 where glass may
uniform sampler2D gloss;          // half resolution: blurred reflections of damp surfaces
uniform float reflections;

#include "horror/reflect.glsl"

// Church windows of the Gothic pack, see relief.glsl.
uniform usampler3D stuff;
uniform sampler2DArray paints, reliefs;
uniform sampler2D kinds;
uniform float windows;
uniform vec3 eyeBlock, eyeIn;

// Colour of the picture where the ray meets the glass, a = how much of it is lead. n becomes the normal of the relief.
vec4 leaded(vec3 ray, float t, inout vec3 n) {
    vec3 q = eyeIn + ray * t;
    ivec3 cell = ivec3(eyeBlock) + ivec3(floor(q - n * .1));
    int code = int(texelFetch(stuff, cell & MASK, 0).r);
    ivec2 row = ivec2((abs(n.y) > .5 ? n.y < 0. ? 0 : 1 : abs(n.z) > .5 ? n.z < 0. ? 2 : 3 : n.x < 0. ? 4 : 5) * 4, code);
    vec4 kind = texelFetch(kinds, row, 0);
    if (code == 0 || kind.x < .5) return vec4(-1.);
    vec3 across = abs(n.y) > .5 ? vec3(1., 0., 0.) : vec3(n.z, 0., -n.x), down = abs(n.y) > .5 ? vec3(0., 0., n.y) : vec3(0., -1., 0.);
    vec4 lies = texelFetch(kinds, row + ivec2(1, 0), 0);
    vec3 a = across * lies.x + down * lies.y, d = across * lies.z + down * lies.w;
    float lod = max(log2(1024. * t * length(rayAt(uv + vec2(0., pixel.y)) - ray) / sqrt(max(-dot(ray, n), .05))), 0.);
    vec3 at = vec3(dot(q, a), dot(q, d), kind.x - 1.);
    vec4 b = textureLod(reliefs, at, max(lod - 1., 0.));
    n = normalize(n + (a * (b.x * 2. - 1.) + d * (b.y * 2. - 1.)) * .4);
    return vec4(textureLod(paints, at, lod).rgb, smoothstep(.72, .90, b.a));
}

vec3 waves(vec3 p, float calm) {
    vec2 a = p.xz * .11 + time * vec2(.021, .013), b = p.xz * .37 - time * vec2(.03, .047);
    vec2 e = vec2(.012, 0.);
    float h0 = textureLod(noise3, vec3(a, time * .02), 0.).r + .4 * textureLod(noise3, vec3(b, time * .05), 0.).g;
    float hx = textureLod(noise3, vec3(a + e.xy, time * .02), 0.).r + .4 * textureLod(noise3, vec3(b + e.xy, time * .05), 0.).g;
    float hz = textureLod(noise3, vec3(a + e.yx, time * .02), 0.).r + .4 * textureLod(noise3, vec3(b + e.yx, time * .05), 0.).g;
    return normalize(vec3((h0 - hx) * (.9 + weather.x), 1., (h0 - hz) * (.9 + weather.x)) * vec3(calm, 1., calm));
}

void main() {
    vec4 base = textureLod(lit, uv, 0.);
    vec3 col = base.rgb;
    float depth = textureLod(depthMap, uv, 0.).r;
    bool sky = isSky(depth);
    vec3 v = viewPos(uv, depth), ray = rayAt(uv);
    float dist = sky ? 3000. : length(v), rnd = dither();
    vec3 n; float t = -1.;
    vec2 mt = 1.3 / vec2(textureSize(mask, 0));
    vec2 clear1 = textureLod(mask, uv, 0.).ga * textureLod(mask, uv + mt, 0.).ga * textureLod(mask, uv - mt, 0.).ga
            * textureLod(mask, uv + vec2(mt.x, -mt.y), 0.).ga * textureLod(mask, uv - vec2(mt.x, -mt.y), 0.).ga;
    float pane = -1.; vec3 gn, tint;
    if (clear1.y < .999) t = findWater(ray, dist, n);
    if (clear1.x < .999) pane = findGlass(ray, t > 0. ? t : dist, gn, tint);
    if (t > 0.) {
        vec3 d = ray * t, p = eye + d;
        float sl = lightAt(p + n * .6).x, bl = lightAt(p + n * .6).y;
        float calm = 1. / (1. + t * .05);
        if (n.y > .5) n = waves(p, calm);
        // Black water: what lies below drowns within a couple of blocks.
        float deep = max(dist - t, 0.);
        vec3 murk = vec3(.010, .020, .018) * (skyAmbient * sl * sl + sunColor * .15 * sl) + blockGlow(p + n * .6, bl) * .006;
        col = mix(murk, gray(col) * vec3(.46, .62, .54), exp(-deep * .75));
        float fres = .025 + .975 * pow(1. - max(dot(-ray, n), 0.), 5.);
        vec3 wv = toView(d);
        col = mix(col, reflected(wv, ray, n, sl, rnd), fres);
        vec3 h = normalize(sun - ray);
        float glint = pow(max(dot(n, h), 0.), 900.);
        if (glint > .002) col += sunColor * glint * 1.6 * sl * step(.001, sun.y) * traceLight(p + n * .1 + (vec3(rnd, 0., hash12(gl_FragCoord.xy)) - .5) * .7, sun, 1.e9, 32);
    } else if (!sky && base.a > 2.5 && reflections > .01) {       // Far lakes and seas.
        n = waves(eye + ray * dist, 1. / (1. + dist * .02));
        float fres = .025 + .975 * pow(1. - max(dot(-ray, n), 0.), 5.);
        col = mix(col, reflected(v, ray, n, 1., rnd), fres * reflections);
    } else if (!sky && base.a > .03 && reflections > .01 && dist < 60.) {
        bool metal = base.a > 1.;
        base.a = metal ? base.a - 1. : base.a;
        vec4 nw = normalAt(uv, v);
        vec3 m = nw.xyz + (vec3(hash12(gl_FragCoord.xy + frame), hash12(gl_FragCoord.yx + frame * 1.7), rnd) - .5) * .16 * (1. - base.a);
        m = normalize(m);
        float fres = mix(metal ? .55 : .035, 1., pow(1. - max(dot(-ray, m), 0.), 5.));
        float much = clamp(fres * base.a * reflections, 0., 1.) * (1. - smoothstep(40., 60., dist));
        if (much > .008) {      // Less than that nobody sees, and rays are not free.
            vec3 image;
            // Sharp mirrors are traced here, blurred ones come from the smaller picture.
            float sharp = metal ? 1. : smoothstep(GLOSS_FROM, GLOSS_TO, base.a);
            if (sharp < 1.) {
                vec2 size = vec2(textureSize(gloss, 0)), f = uv * size - .5, b0 = (floor(f) + .5) / size; f = fract(f);
                vec4 sum = vec4(0.);
                for (int i = 0; i < 4; i++) {
                    vec2 o = vec2(i & 1, i >> 1), at = b0 + o / size;
                    vec4 c = textureLod(gloss, at, 0.);
                    float z = textureLod(mask, at, 0.).b;
                    sum += vec4(c.rgb, 1.) * (c.a + 1.e-4) * (mix(1. - f.x, f.x, o.x) * mix(1. - f.y, f.y, o.y) + .01) / (.01 + abs(z - dist) / dist);
                }
                image = sum.rgb / sum.a;
            }
            if (sharp > 0.) {
                vec3 exact = reflected(v, ray, m, lightAt(eye + ray * dist + nw.xyz * .5).x, rnd);
                image = sharp < 1. ? mix(image, exact, sharp) : exact;
            }
            if (metal) image *= mix(vec3(1.), col / max(max(col.r, max(col.g, col.b)), 1.e-4), .8);
            col = mix(col, image, much);
        }
    }
    // Depth aware upscale of the fog.
    vec2 size = vec2(textureSize(fogMap, 0)), f = uv * size - .5, b0 = (floor(f) + .5) / size; f = fract(f);
    vec4 fog = vec4(0.); float total = 0., dref = min(dist, 200.);
    for (int i = 0; i < 4; i++) {
        vec2 o = vec2(i & 1, i >> 1), at = b0 + o / size;
        float dd = textureLod(depthMap, at, 0.).r;
        float z = isSky(dd) ? 200. : min(length(viewPos(at, dd)), 200.);
        float w = (mix(1. - f.x, f.x, o.x) * mix(1. - f.y, f.y, o.y) + .01) / (.03 + abs(z - dref) / dref);
        fog += textureLod(fogMap, at, 0.) * w; total += w;
    }
    fog /= total;
    if (pane > 0.) {
        // The fog behind the glass is seen through it, only the rest lies before it.
        float near = pow(max(fog.a, 1.e-3), clamp(pane / dref, 0., 1.));
        vec3 before = fog.rgb * (1. - near) / max(1. - fog.a, 1.e-3), behind = (fog.rgb - before) / near;
        behind = max(behind, vec3(0.));
        fog.a = max(fog.a, 1.e-3) / near;
        vec3 flat_n = gn;
        vec4 lead = windows > .5 ? leaded(ray, pane, gn) : vec4(-1.);
        vec3 d = ray * pane, p = eye + d + flat_n * .04;
        vec2 l = lightAt(p + flat_n * .5);
        float strong = lead.a >= 0. ? .85 : .45;
        if (sky) behind *= tint * mix(vec3(1.), tint, .5); else col *= mix(vec3(1.), tint, strong);
        if (!sky) behind *= mix(vec3(1.), tint, strong);
        col = col * fog.a + behind;
        fog = vec4(before, near);
        // Coloured glass is lit from inside by whatever shines on it, from either side.
        float dye = 1. - min(tint.r, min(tint.g, tint.b));
        vec3 body = skyAmbient * l.x * l.x * hasSky * .5 + blockGlow(p + flat_n * .5, l.y) * .35;
        // Every piece of glass has its own density.
        if (lead.a >= 0.) col *= clamp(gray(lead.rgb) * 7., .45, 1.5);
        if (hasSky > .5 && sun.y > .01 && l.x > .1) body += sunColor * (.25 + .5 * pow(max(dot(ray, sun), 0.), 6.))
                * traceLight(p + (vec3(rnd, hash12(gl_FragCoord.xy), hash12(gl_FragCoord.yx)) - .5) * .1, sun, 1.e9, 32);
        col += tint * body * dye * .10;
        float fres = .04 + .96 * pow(1. - max(dot(-ray, gn), 0.), 5.);
        col = mix(col, reflected(toView(d), ray, gn, l.x, rnd), fres * reflections);
        if (lead.a > 0.) {
            vec3 light = skyAmbient * l.x * l.x * hasSky + blockGlow(p + flat_n * .5, l.y);
            if (hasSky > .5 && dot(flat_n, sun) > 0. && l.x > .1) light += sunColor * max(dot(gn, sun), 0.) * traceLight(p + flat_n * .02, sun, 1.e9, 32);
            col = mix(col, lead.rgb * light, lead.a);
        }
        col += sunColor * pow(max(dot(flat_n, normalize(sun - ray)), 0.), 1200.) * 3. * l.x * step(.001, sun.y);
    }
    col = col * fog.a + fog.rgb;
    result = vec4(max(min(col, vec3(60.)), vec3(0.)), 1.);
    if (any(isnan(result))) result = vec4(0., 0., 0., 1.);
}
