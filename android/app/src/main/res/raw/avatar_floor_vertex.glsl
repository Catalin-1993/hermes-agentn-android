/** The shade on the floor under it. */
uniform vec4 uFeet[3];
out vec2 vFloor;

void main() {
    vec2 q = vec2(gl_VertexID & 1, gl_VertexID >> 1) * 2.0 - 1.0;
    vFloor = q * 1.9 + uFeet[2].xy;
    gl_Position = uCamera * vec4(vFloor.x, 0.0, vFloor.y, 1.0);
}
