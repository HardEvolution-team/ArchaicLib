#version 330 compatibility
in vec2 uv; out vec4 result;
uniform sampler2D source, bloom, exposureMap;
uniform vec4 grade;               // brightness, bloom, desaturation, contrast
uniform vec4 lens;                // vignette, aberration, night, blood

vec3 filmic(vec3 c) {             // ACES fit by Stephen Hill
    c = mat3(.59719, .07600, .02840, .35458, .90834, .13383, .04823, .01566, .83777) * c;
    c = (c * (c + .0245786) - .000090537) / (c * (.983729 * c + .4329510) + .238081);
    return clamp(mat3(1.60475, -.10208, -.00327, -.53108, 1.10813, -.07276, -.07367, -.00605, 1.07602) * c, 0., 1.);
}
void main() {
    vec2 e = uv - .5;
    vec2 shift = e * dot(e, e) * .012 * lens.y;
    vec3 c;
    c.r = textureLod(source, uv - shift, 0.).r;
    c.g = textureLod(source, uv, 0.).g;
    c.b = textureLod(source, uv + shift, 0.).b;
    vec3 halo = textureLod(bloom, uv, 0.).rgb;
    c = mix(c, halo, .10 * grade.y) + halo * .035 * grade.y;
    c *= textureLod(exposureMap, vec2(.5), 0.).r * grade.x;
    c *= 1. - lens.x * smoothstep(.10, .62, dot(e * vec2(1.1, 1.), e * vec2(1.1, 1.)) * 1.6);
    float l = dot(c, vec3(.2126, .7152, .0722));
    // Eyes lose colour in the dark; blood and fire keep theirs.
    float hot = smoothstep(.10, .55, (c.r - max(c.g, c.b)) / (c.r + .02));
    // So does the light of coloured lamps and glass.
    float top = max(c.r, max(c.g, c.b)), sat = (top - min(c.r, min(c.g, c.b))) / (top + .02);
    hot = max(hot, smoothstep(.38, .80, sat) * .9);
    float dull = grade.z * mix(.26 + .34 * lens.z * (1. - smoothstep(.02, .30, l)), .06, hot);
    c = mix(c, vec3(l), dull);
    c = .18 * pow(max(c, vec3(0.)) / .18, vec3(1. + .12 * grade.w));
    // The curve bleaches bright colours; a stained window in the sun should stay red or blue.
    c *= 1.35;
    float peak = max(c.r, max(c.g, c.b));
    vec3 pure = c / max(peak, 1.e-5) * filmic(vec3(peak)).g;
    // Fire and lava do turn yellow when they are bright.
    float warm = smoothstep(.04, .18, (c.g - c.b) / max(peak, 1.e-5)) * step(c.g, c.r);
    c = mix(filmic(c), pure, .65 * smoothstep(.30, .80, sat) * (1. - warm));
    l = dot(c, vec3(.2126, .7152, .0722));
    c *= mix(vec3(.90, 1.02, 1.04), vec3(1.035, 1., .94), smoothstep(.05, .65, l));
    result = vec4(pow(clamp(c, 0., 1.), vec3(1. / 2.2)), 1.);
}
