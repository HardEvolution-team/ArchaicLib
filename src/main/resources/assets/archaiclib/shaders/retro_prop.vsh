#version 120
// Optional procedural pose for centred, unit-height Z-up humanoids in bind pose.
uniform float humanoid;
uniform float stride;
uniform float aim;
vec2 turn(vec2 p,float a) {
    float c=cos(a), s=sin(a);
    return mat2(c,s,-s,c)*p;
}
void main() {
    vec4 p=gl_Vertex;
    if(humanoid>0.5) {
        float side=sign(p.x);
        if(p.z>0.195 && p.z<0.39 && abs(p.x)>0.105) {
            vec3 shoulder=vec3(side*0.105,0.0,0.30);
            p.xyz-=shoulder;
            p.xz=turn(p.xz,-side*1.40);
            p.yz=turn(p.yz,side<0.0 ? -1.50+aim : stride*0.55);
            p.xyz+=shoulder;
        } else if(p.z<0.0) {
            p.yz=turn(p.yz,-side*stride);
        }
    }
    gl_Position = gl_ModelViewProjectionMatrix*p;
    gl_TexCoord[0] = gl_MultiTexCoord0;
}
