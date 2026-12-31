#version 120
uniform sampler2D diffuse;
uniform float flash;
void main() {
    vec3 rgb = texture2D(diffuse, gl_TexCoord[0].xy).rgb;
    vec3 n = normalize(cross(dFdx(vec3(gl_FragCoord.xy,gl_FragCoord.z*500.0)),dFdy(vec3(gl_FragCoord.xy,gl_FragCoord.z*500.0))));
    float light = 0.72 + 0.48 * max(0.0, dot(n, normalize(vec3(-0.4,0.7,0.6))));
    gl_FragColor = vec4(floor(rgb*light*31.0+0.5)/31.0 + vec3(1.0,0.55,0.15)*flash,1.0);
}
