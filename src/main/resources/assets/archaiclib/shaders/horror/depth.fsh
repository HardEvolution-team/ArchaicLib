#version 330 compatibility
in vec2 uv; out vec4 result;
uniform sampler2D near, far;
uniform mat4 projInv;
uniform vec3 planes;              // near and far plane of the distant terrain, 1 if there is any
// One distance for everything: the world of the game and, where it ends, the far terrain drawn by other mods.
void main() {
    float d = textureLod(near, uv, 0.).r;
    result = vec4(1.e6, 0., 0., 1.);
    if (d < .999999) result.r = 1. / (projInv[2][3] * (d * 2. - 1.) + projInv[3][3]);
    else if (planes.z > .5) {
        d = textureLod(far, uv, 0.).r;
        if (d > 0. && d < 1.) result.rg = vec2(2. * planes.x * planes.y / (planes.y + planes.x - (d * 2. - 1.) * (planes.y - planes.x)), 1.);
    }
}
