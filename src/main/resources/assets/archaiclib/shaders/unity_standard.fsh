#version 120
// Standard (Specular setup) of Unity 2018.2, pass FORWARD, variant
// DIRECTIONAL _EMISSION _SPECULARHIGHLIGHTS_OFF _GLOSSYREFLECTIONS_OFF with black specular and no gloss:
// Disney diffuse + emission. Ambient stands for the light probe of a flat ambient colour.
uniform sampler2D tex, lightmap;
uniform vec4 color;
uniform vec3 emission, ambient, sun, sunDir, point, pointColor, tint;
uniform float cutoff, pointRange;
uniform int fogMode;
varying vec2 uv, light;
varying vec3 eye, normal;

vec3 diffuse(vec3 n, vec3 v, vec3 l, vec3 c) {
    vec3 h = normalize(l + v);
    float nl = clamp(dot(n, l), 0.0, 1.0), lh = clamp(dot(l, h), 0.0, 1.0);
    float f = 2.0 * lh * lh - 0.5;
    float a = 1.0 + f * pow(1.0 - abs(dot(n, v)), 5.0), b = 1.0 + f * pow(1.0 - nl, 5.0);
    return c * (nl * a * b);
}
void main() {
    vec4 t = texture2D(tex, uv);
    if (t.a < cutoff) discard;
    vec3 n = normalize(normal), v = normalize(-eye);
    vec3 lit = (ambient + diffuse(n, v, normalize(sunDir), sun)) * texture2D(lightmap, light).rgb;
    if (pointRange > 0.0) {
        vec3 d = point - eye;
        float r = length(d) / pointRange;
        lit += diffuse(n, v, normalize(d), pointColor) * (clamp((1.0 - r) * 5.0, 0.0, 1.0) / (1.0 + 25.0 * r * r));
    }
    vec3 c = (t.rgb * color.rgb * lit + t.rgb * emission) * tint;
    float fog = 1.0;
    if (fogMode == 9729) fog = (gl_Fog.end - gl_FogFragCoord) * gl_Fog.scale;
    else if (fogMode == 2048) fog = exp(-gl_Fog.density * gl_FogFragCoord);
    else if (fogMode == 2049) fog = exp(-gl_Fog.density * gl_Fog.density * gl_FogFragCoord * gl_FogFragCoord);
    gl_FragColor = vec4(mix(gl_Fog.color.rgb, c, clamp(fog, 0.0, 1.0)), t.a * color.a);
}
