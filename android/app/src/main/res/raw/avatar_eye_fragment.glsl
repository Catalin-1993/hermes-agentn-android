uniform float uLidsPass;
uniform vec3 uIris;
uniform sampler3D uStrands;
uniform vec2 uGrain;

in vec3 vBall;
in vec3 vRest;
in vec3 vPlace;
in vec3 vNormal;
flat in float vSide;
flat in mat3 vHead;
out vec4 color;

void main() {
    vec3 b = normalize(vBall), n = normalize(vNormal), v = normalize(uEye - vPlace);
    float open = clamp(vSide < 0.0 ? uLids.x : uLids.y, 0.0, 1.3);
    // Lids turn about the line through the corners of the eye, the upper one much further than the lower.
    float angle = atan(b.y - vSide * b.x * uLook.x * 0.35, max(b.z, 0.0001));
    // Shut with joy they meet high and the line arches; otherwise they meet low.
    float shut = mix(-0.40 + 0.45 * b.x * b.x, 0.34 - 1.0 * b.x * b.x, uLids.z);
    float upper = mix(shut, 1.14 + 0.14 * min(uLids.w, 0.0), min(open, 1.15));
    float lower = mix(shut - 0.02, -1.14 + 0.56 * uLids.z, clamp(open, 0.0, 1.0));
    if (b.z < -0.15) discard;
    float edge = min(upper - angle, angle - lower);
    float sun = mix(0.30, 1.0, sunAt(vPlace + n * 0.03 + KEY * 0.05, 0.05));
    if (uLidsPass > 0.5) {
        if (edge > 0.0) discard;
        float key = clamp((dot(n, KEY) + 0.35) / 1.35, 0.0, 1.0);
        // Covered with very short fur, and a dark line of lashes at the edge.
        vec2 nap = texture(uStrands, vRest * uGrain.x * 1.3).rg;
        vec3 c = uColor * mix(vec3(0.62, 0.52, 0.46), vec3(1.02), 1.0 - ease(0.15, 0.75, nap.x)) * (0.86 + 0.2 * nap.y);
        c *= KEY_LIGHT * key * sun + around(n.y) * 0.55;
        c *= mix(0.14, 1.0, ease(0.0, 0.13, -edge)) * mix(0.55, 1.0, ease(0.05, 0.45, b.z));
        color = vec4(screen(c), 1.0);
        return;
    }
    // The eye itself turns where it looks.
    float ax = uLook.y * 0.42, ay = -uLook.z * 0.36;
    vec3 look = normalize(vec3(sin(ax) * cos(ay), sin(ay), cos(ax) * cos(ay)));
    vec3 vh = v * vHead;
    // The iris lies a little under the clear dome, so it is found along the bent ray.
    vec3 into = refract(-vh, b, 0.74);
    vec3 q = normalize(b + into * 0.20);
    float d = acos(clamp(dot(q, look), -1.0, 1.0));
    vec3 white = vec3(0.86, 0.85, 0.83);
    float iris = 1.0 - ease(1.02, 1.12, d);
    float pupil = 1.0 - ease(0.60, 0.72, d);
    vec3 at = q - look * dot(q, look);
    float ray = atan(at.y, at.x);
    float fibre = 0.82 + 0.18 * sin(ray * 38.0 + sin(ray * 11.0) * 2.0);
    // Light gathers on the side of the iris away from where it came in.
    float gather = ease(-0.15, 0.75, -dot(normalize(at + 1e-5), normalize(vec3(-0.45, 0.75, 0.0))) * d * 1.05);
    vec3 col = mix(uIris * 0.20, uIris * 1.55, gather) * fibre * (1.0 - 0.75 * ease(0.86, 1.08, d));
    vec3 c = mix(white, mix(col, vec3(0.006), pupil), iris);
    float key = clamp((dot(n, KEY) + 0.5) / 1.5, 0.0, 1.0);
    c *= key * 0.85 * sun + 0.42;
    // Shade of the lids and of the coat around.
    c *= mix(0.30, 1.0, ease(0.0, 0.34, edge)) * mix(0.45, 1.0, ease(0.15, 0.75, b.z));
    vec3 r = reflect(-v, n);
    float nv = clamp(dot(n, v), 0.0, 1.0);
    c += studio(r, 0.0) * (0.045 + 0.5 * pow(1.0 - nv, 5.0)) * ease(0.0, 0.10, edge);
    // The catch light: the window up to the left, and its small answer below.
    vec3 h = normalize(KEY + vec3(0.0, 0.0, 0.35) + v);
    c += vec3(1.0) * ease(0.952, 0.966, dot(n, h)) * 1.6 * ease(-0.05, 0.05, edge);
    c += vec3(0.75, 0.85, 1.0) * ease(0.990, 0.995, dot(n, normalize(vec3(0.45, -0.30, 0.95) + v))) * 0.55;
    color = vec4(screen(c), 1.0);
}
