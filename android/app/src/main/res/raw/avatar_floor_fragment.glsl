/** Two feet and the body: place, size, height over the floor. */
uniform vec4 uFeet[3];
uniform vec4 uFloorLight;
in vec2 vFloor;
out vec4 color;

void main() {
    float light = 1.0;
    for (int i = 0; i < 3; i++) {
        float up = max(uFeet[i].w, 0.0), r = uFeet[i].z;
        vec2 d = (vFloor - uFeet[i].xy - vec2(0.18, -0.12) * up) / (r + up * 0.55);
        light *= 1.0 - exp(-dot(d, d) * 1.6) * (i == 2 ? 0.34 : 0.52) / (1.0 + up * 3.0);
    }
    // And the shadow it throws, sharp where it stands and softer further off.
    vec3 spot = vec3(vFloor.x, 0.0, vFloor.y);
    float far = length(vFloor - uFeet[2].xy);
    light *= 1.0 - 0.42 * (1.0 - sunAt(spot + KEY * 0.05, 0.05 + 0.07 * far));
    vec2 rim = (vFloor - uFeet[2].xy) / 1.9;
    float shade = (1.0 - light) * (1.0 - ease(0.35, 0.95, length(rim)));
    vec2 g = (vFloor - uFeet[2].xy) / 0.42;
    float glow = exp(-dot(g, g)) * uFloorLight.a;
    color = vec4(uFloorLight.rgb * glow, shade * 0.62 * (1.0 - glow * 0.6) + glow * 0.30);
}
