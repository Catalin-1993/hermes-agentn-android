/** 2 porcelain, 3 dark, 4 screen, 5 light, 6 metal, 7 wool, 8 smooth cloth, 9 nose, 10 horn, 11 glass, 12 whisker, 13 brass, 14 leather. */
uniform int uMaterial;

in vec3 vRest;
in vec3 vPlace;
in vec3 vNormal;
in vec3 vShade;
/** x: the key light that arrives here; y: the sky past the rest of the body; z: past its own folds. */
vec3 shade;
in vec3 vView;
in vec3 vLocal;
in float vSecond;
out vec4 color;

vec3 glossy(vec3 n, vec3 v, vec3 base, float rough, float f0, float coat) {
    float open = shade.z * shade.y;
    float key = clamp(dot(n, KEY), 0.0, 1.0);
    float wrap = clamp((dot(n, KEY) + 0.25) / 1.25, 0.0, 1.0);
    vec3 c = base * (KEY_LIGHT * mix(key, wrap, 0.6) * mix(0.12, 1.0, shade.x) * 1.0 + around(n.y) * open * 0.62);
    float nv = clamp(dot(n, v), 0.0, 1.0);
    float fresnel = f0 + (1.0 - f0) * pow(1.0 - nv, 5.0);
    vec3 r = reflect(-v, n);
    c += studio(r, rough) * fresnel * coat * (0.25 + 0.75 * open) * mix(0.55, 1.0, shade.x);
    return c;
}

/** A fine seam where two shells meet, d away from here: dark in the gap, a glint on its lip. */
vec3 seam(vec3 c, float d) {
    float w = 0.0045;
    return c * mix(0.30, 1.0, ease(w * 0.5, w * 1.6, abs(d))) + vec3(0.10) * (1.0 - ease(w, w * 2.2, abs(d - w * 1.9)));
}

/** The face of light on the dark glass, a little behind its surface. */
vec3 shining() {
    vec2 slide = -vView.xy / max(vView.z, 0.3) * 0.030;
    vec2 p = vRest.xy + slide;
    vec2 toward = uLook.yz * vec2(0.055, -0.045);
    float side = p.x < toward.x ? -1.0 : 1.0;
    float r = uEyeAt.w;
    float lid = side < 0.0 ? uLids.x : uLids.y;
    vec2 e = p - vec2(uEyeAt.x * side, uEyeAt.y) - toward;
    float a = side * uLook.x * 0.30;
    e = vec2(e.x * cos(a) + e.y * sin(a), -e.x * sin(a) + e.y * cos(a));
    // An upright pill; joy pushes its floor up into an arch, sleep closes it to a line.
    float tall = r * 1.28 * clamp(lid, 0.0, 1.25);
    vec2 half_ = vec2(r * 0.80, max(tall, r * 0.13));
    float round_ = min(half_.x, half_.y);
    vec2 q = abs(e) - (half_ - round_);
    float eye = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - round_;
    // With joy it bends into an arch, open or shut.
    float joy = ease(0.30, 0.85, uLids.z);
    vec2 g = vec2(abs(e.x), e.y + r * 0.42);
    vec2 tip = vec2(0.94, 0.34) * r * 0.80;
    float arch = (g.y * tip.x > g.x * tip.y ? abs(length(g) - r * 0.80) : length(g - tip)) - r * 0.235;
    eye = mix(eye, arch, joy);
    // The brow's shadow cuts the top of the eye when it frowns.
    float cutTop = e.y - r * (1.35 + 0.5 * min(uLids.w, 0.0) + joy) + side * e.x * -uLook.x * 0.5;
    float soft = max(0.024 - abs(eye - cutTop), 0.0) / 0.024;
    eye = max(eye, cutTop) + soft * soft * 0.006 * (1.0 - ease(0.0, 0.04, abs(eye)));
    float x, up, low;
    float mouth = mouthAt(p - uMouthAt.xy, uMouthAt.w, uMouthAt.w * 0.115, x, up, low);
    float inner = mouthAt(p - uMouthAt.xy, uMouthAt.w, -uMouthAt.w * 0.02, x, up, low);
    vec3 light = mix(uColor, vec3(1.0), 0.62);
    float aa = fwidth(p.y) * 0.8 + 0.0015;
    vec3 c = light * (1.0 - ease(-aa, aa, eye)) * 1.5;
    c += uColor * exp(-max(eye, 0.0) * 17.0) * 0.36;
    float lips = (1.0 - ease(-aa, aa, mouth));
    float hollow = (1.0 - ease(-aa, aa, inner)) * ease(0.05, 0.14, uMouth[0].x);
    c += light * lips * (1.0 - hollow) * 1.45 + uColor * hollow * 0.22;
    float open = uMouth[0].x;
    vec2 oval = vec2(uMouthAt.w * (1.05 - 0.40 * uMouth[0].z), uMouthAt.w * (0.10 + 0.55 * open));
    vec2 m = p - uMouthAt.xy + vec2(0.0, uMouthAt.w * 0.45 * open);
    float around_ = length(vec2(max(abs(m.x) - max(oval.x - oval.y, 0.0), 0.0), m.y)) - oval.y;
    c += uColor * exp(-max(around_, 0.0) * 20.0) * 0.22;
    vec2 cheek = (p - vec2(uEyeAt.x * 1.52 * side, uEyeAt.y - r * 1.95)) / vec2(r * 0.62, r * 0.20);
    c += uColor * (1.0 - ease(0.7, 1.1, length(cheek))) * (0.10 + 0.55 * uLids.z);
    return c * (0.82 + 0.30 * uMouth[1].w);
}

void main() {
    vec3 n = normalize(vNormal), v = normalize(uEye - vPlace);
    shade = vec3(sunAt(vPlace + n * 0.022 + KEY * 0.014, 0.026), vShade.yz);
    vec3 c;
    if (uMaterial == 2) {
        c = glossy(n, v, uSecond, 0.20, 0.045, 1.0);
        c += uSecond * vec3(0.80, 0.88, 1.0) * clamp((dot(n, normalize(vec3(0.85, 0.15, 0.25))) + 0.3) / 1.3, 0.0, 1.0) * 0.16;
        if (vRest.y > 1.05) c = seam(c, vRest.z + 0.17 + 0.10 * (vRest.y - 1.5));
        else if (abs(vRest.x) < 0.45) c = seam(c, vRest.y - 0.585 + 0.10 * vRest.z);
        c += vec3(0.75, 0.85, 1.0) * pow(1.0 - clamp(dot(n, v), 0.0, 1.0), 3.0) * clamp(dot(n, RIM) + 0.3, 0.0, 1.0) * 0.5;
    } else if (uMaterial == 3) {
        c = glossy(n, v, vec3(0.030, 0.033, 0.040), 0.45, 0.04, 1.0);
    } else if (uMaterial == 4) {
        c = vec3(0.004, 0.006, 0.010) + shining();
        float nv = clamp(dot(n, v), 0.0, 1.0);
        c += studio(reflect(-v, n), 0.10) * (0.030 + 0.75 * pow(1.0 - nv, 5.0));
    } else if (uMaterial == 5) {
        float nv = clamp(dot(n, v), 0.0, 1.0);
        c = mix(uColor * 0.80, mix(uColor, vec3(1.0), 0.52) * 1.35, pow(nv, 2.2)) * (0.75 + 0.45 * uMouth[1].w);
    } else if (uMaterial == 6) {
        c = studio(reflect(-v, n), 0.30) * vec3(0.72, 0.74, 0.78) * (0.3 + 0.7 * shade.z);
    } else if (uMaterial == 7 || uMaterial == 8) {
        // Cloth has no shine of its own; its fuzz catches the light at the edge, wool more than smooth cloth.
        vec3 base = mix(uCloth, uTrim, vSecond);
        float wool = uMaterial == 7 ? 1.0 : 0.4;
        float open = shade.z * shade.y, wrap = clamp((dot(n, KEY) + 0.35) / 1.35, 0.0, 1.0);
        c = base * (KEY_LIGHT * wrap * mix(0.12, 1.0, shade.x) * 1.10 + around(n.y) * open * 0.66);
        float edge = pow(1.0 - clamp(dot(n, v), 0.0, 1.0), 2.2);
        c += sqrt(base) * edge * (0.14 + 0.22 * wool) * (0.3 + 0.7 * open) * mix(0.4, 1.0, shade.x);
    } else if (uMaterial == 10) {
        // Light goes a little way into horn before it comes back.
        c = glossy(n, v, mix(uTrim, uTrim * vec3(0.34, 0.27, 0.24), vSecond), 0.36, 0.045, 1.0);
        c += uTrim * uTrim * 0.16 * clamp(1.0 - abs(dot(n, KEY)), 0.0, 1.0);
    } else if (uMaterial == 11) {
        float nv = clamp(dot(n, v), 0.0, 1.0), rim = pow(1.0 - nv, 4.0);
        vec3 shine = studio(reflect(-v, n), 0.02) * (0.012 + 0.60 * rim);
        float veil = 0.35 * rim;
        color = vec4(screen(shine), veil + max(shine.r, max(shine.g, shine.b)) * 0.7);
        return;
    } else if (uMaterial == 12) {
        c = mix(vec3(0.85), uPale, 0.5) * (KEY_LIGHT * (0.45 + 0.35 * shade.x) + around(n.y) * 0.3);
    } else if (uMaterial == 13) {
        c = studio(reflect(-v, n), 0.24) * vec3(0.92, 0.62, 0.26) * (0.25 + 0.75 * shade.z * shade.y) * mix(0.6, 1.0, shade.x) + vec3(0.10, 0.06, 0.02);
    } else if (uMaterial == 14) {
        // Worn leather: uneven in colour and shine, in the coat's second colour or that of the skin.
        float worn = 0.5 + 0.5 * sin(vRest.x * 31.0 + 2.1 * sin(vRest.y * 23.0 + vRest.z * 9.0)) * sin(vRest.z * 27.0 + 1.7 * sin(vRest.x * 19.0));
        c = glossy(n, v, mix(uSecond, uSkin, vSecond) * mix(0.82, 1.18, worn), mix(0.62, 0.48, worn), 0.040, 0.40);
    } else {
        c = glossy(n, v, uSkin * 0.10 + vec3(0.030, 0.018, 0.016), 0.30, 0.05, 1.15);
    }
    color = vec4(screen(c), 1.0);
}
