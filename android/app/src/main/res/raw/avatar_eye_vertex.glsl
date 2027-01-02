/** A ball for each eye, drawn as it is and once more, larger, for its lids. */
layout(location = 0) in vec3 aBall;
uniform float uLidsPass;

out vec3 vBall;
out vec3 vRest;
out vec3 vPlace;
out vec3 vNormal;
flat out float vSide;
flat out mat3 vHead;

void main() {
    float side = gl_InstanceID == 0 ? -1.0 : 1.0;
    vec4 a = uBones[6], b = uBones[7], c = uBones[8];
    mat3 turn = mat3(vec3(a.x, b.x, c.x), vec3(a.y, b.y, c.y), vec3(a.z, b.z, c.z));
    vec3 rest = vec3(uEyeAt.x * side, uEyeAt.yz) + aBall * uEyeAt.w * (1.0 + 0.045 * uLidsPass);
    vec3 p = turn * rest + vec3(a.w, b.w, c.w);
    vBall = aBall;
    vRest = rest;
    vPlace = p;
    vNormal = turn * aBall;
    vSide = side;
    vHead = turn;
    gl_Position = uCamera * vec4(p, 1.0);
}
