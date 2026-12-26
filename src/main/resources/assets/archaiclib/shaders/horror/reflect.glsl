// What a surface mirrors: the picture itself, else the blocks around, else the sky.
const float GLOSS_FROM = .56, GLOSS_TO = .70;   // mirrors sharper than this are traced for every pixel

vec4 traceScreen(vec3 v, vec3 dir, float rnd) {
    float len = .12 + .02 * -v.z, t = len * (.4 + rnd);
    int count = 20 + int(quality) * 8;
    vec4 c0 = proj * vec4(v, 1.), c1 = proj * vec4(dir, 0.);
    for (int i = 0; i < count; i++) {
        vec3 q = v + dir * t;
        if (q.z > -.06) break;
        vec4 c = c0 + c1 * t;
        vec2 s = c.xy / c.w * .5 + .5;
        if (any(greaterThan(abs(s - .5), vec2(.5)))) break;
        float gap = depthAt(s) - q.z;
        if (gap > 0. && gap < len * 1.6 + .15) {
            float a = t - len, b = t;
            for (int j = 0; j < 5; j++) {
                float m = (a + b) * .5; q = v + dir * m;
                c = proj * vec4(q, 1.); s = c.xy / c.w * .5 + .5;
                if (depthAt(s) > q.z) b = m; else a = m;
            }
            vec2 edge = smoothstep(vec2(.5), vec2(.40), abs(s - .5));
            return vec4(s, edge.x * edge.y, 1.);
        }
        len *= 1.24; t += len;
    }
    return vec4(0.);
}

vec3 reflected(vec3 v, vec3 ray, vec3 n, float sky, float rnd) {
    vec3 r = reflect(ray, n);
    vec4 hit = traceScreen(v + toView(n) * .02, toView(r), rnd);
    if (hit.z > .999) return min(textureLod(lit, hit.xy, 0.).rgb, vec3(8.));
    // What is not on the screen is looked up among the blocks.
    vec3 p = eye + toWorld(v) + n * .03;
    float inside = inVolume(p);
    if (inside > .01) {
        Hit h = traceHit(p, r, 40 + int(quality) * 16);
        if (h.found) return mix(radiance(h, 24), min(textureLod(lit, hit.xy, 0.).rgb, vec3(8.)), hit.z);
        if (h.escaped) sky = mix(sky, 1., inside * step(0., r.y));
    }
    vec3 far1 = (skyBase(vec3(r.x, abs(r.y), r.z)) * .75 + skyAmbient * .08) * sky * sky * hasSky + dimension * .3;
    // Clouds: the mirrored sky itself is often on the screen.
    vec4 c = proj * vec4(toView(r), 1.);
    vec2 s = c.xy / c.w * .5 + .5;
    if (c.w > 0. && all(lessThan(abs(s - .5), vec2(.5))) && isSky(textureLod(depthMap, s, 0.).r)) {
        vec2 edge = smoothstep(vec2(.5), vec2(.35), abs(s - .5));
        far1 = mix(far1, min(textureLod(lit, s, 0.).rgb, vec3(4.)) * sky * sky, edge.x * edge.y);
    }
    if (hit.z > 0.) far1 = mix(far1, min(textureLod(lit, hit.xy, 0.).rgb, vec3(8.)), hit.z);
    return far1;
}
