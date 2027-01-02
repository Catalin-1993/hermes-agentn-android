/** The body as the key light sees it, the coat counted in by half its length. */
uniform vec4 uCoat;

void main() {
    mat4x3 m = carried();
    vec3 n = normalize(mat3(m) * aNormal.xyz);
    gl_Position = uSun * vec4(m * vec4(atRest(), 1.0) + n * aLook.x * uCoat.x * 0.45, 1.0);
}
