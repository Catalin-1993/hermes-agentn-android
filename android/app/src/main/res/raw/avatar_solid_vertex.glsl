out vec3 vRest;
out vec3 vPlace;
out vec3 vNormal;
out vec3 vShade;
out vec3 vView;
out vec3 vLocal;
out float vSecond;

void main() {
    vec3 rest = atRest();
    mat4x3 m = carried();
    vec3 p = m * vec4(rest, 1.0);
    vec3 n = normalize(mat3(m) * aNormal.xyz);
    vRest = rest;
    vLocal = aNormal.xyz;
    vPlace = p;
    vNormal = n;
    vShade = vec3(1.0, skyAt(p, n), aLook.z);
    vSecond = max(aLook.y * 2.0 - 1.0, 0.0);
    vView = normalize(uEye - p) * mat3(m);
    gl_Position = uCamera * vec4(p, 1.0);
}
