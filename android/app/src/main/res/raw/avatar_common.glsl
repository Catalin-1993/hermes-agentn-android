#version 300 es
precision highp float;
precision highp int;
precision highp sampler3D;
precision highp sampler2DShadow;

uniform mat4 uCamera;
uniform vec3 uEye;
/** Rows of the bones' matrices, three to a bone. */
uniform vec4 uBones[105];
/** What keeps the sky from the rest: head, trunk, both arms in two parts, both legs. Two ends each: place and thickness. */
uniform vec4 uBlocks[16];
/** What the key light sees, and from where: for the shadows of everything on everything. */
uniform sampler2DShadow uShadow;
uniform mat4 uSun;
/** Where the face is on the head at rest: middle of the right eye and its radius; mouth and its half width. */
uniform vec4 uEyeAt;
uniform vec4 uMouthAt;
/** open, wide, round, teeth; tongue, smile, skew, strength of the glow. */
uniform vec4 uMouth[2];
/** Lids open left and right, joy, how far the brows are up; their tilt; where the eyes look. */
uniform vec4 uLids;
uniform vec4 uLook;
/** The colour of its light or fur, and the second one. */
uniform vec3 uColor;
uniform vec3 uSecond;
/** The colour the coat pales to, that of bare skin, and the two of what it wears. */
uniform vec3 uPale;
uniform vec3 uSkin;
uniform vec3 uCloth;
uniform vec3 uTrim;
/** What the room throws back at it: near white, leaning to the colours of the page it stands on. */
uniform vec3 uRoom;

const vec3 KEY = vec3(-0.408, 0.726, 0.553);
const vec3 KEY_LIGHT = vec3(1.0, 0.965, 0.915);
const vec3 RIM = vec3(0.60, 0.42, -0.68);
const vec3 RIM_LEFT = vec3(-0.74, 0.30, -0.60);

/** The coat's colour: the second one where second goes to one, paler where it goes below nothing. */
vec3 coat(float second) {
    return mix(mix(uColor, uPale, clamp(-second, 0.0, 1.0)), uSecond, clamp(second, 0.0, 1.0));
}

float ease(float a, float b, float x) {
    float t = clamp((x - a) / (b - a), 0.0, 1.0);
    return t * t * (3.0 - 2.0 * t);
}

/** Light from all around: the sky of a studio above, and the room it stands in below. */
vec3 around(float up) {
    return mix(vec3(0.40, 0.375, 0.36) * uRoom * uRoom, vec3(0.80, 0.84, 0.92) * mix(vec3(1.0), uRoom, 0.45), clamp(up * 0.5 + 0.5, 0.0, 1.0));
}

const vec2 SPOTS[12] = vec2[12](
    vec2(-0.326, -0.406), vec2(-0.840, -0.074), vec2(-0.696, 0.457), vec2(-0.203, 0.621), vec2(0.962, -0.195), vec2(0.473, -0.480),
    vec2(0.519, 0.767), vec2(0.185, -0.893), vec2(0.507, 0.064), vec2(0.896, 0.412), vec2(-0.322, -0.933), vec2(-0.792, -0.598));

/** How much of the key light reaches p: 0 in full shadow, 1 in the open. Its edge is [wide] to each side. */
float sunAt(vec3 p, float wide) {
    vec3 s = (uSun * vec4(p, 1.0)).xyz * 0.5 + 0.5;
    if (s.z >= 1.0) return 1.0;
    float reach = wide * length(vec3(uSun[0][0], uSun[1][0], uSun[2][0])) * 0.5;
    float sum = 0.0;
    for (int i = 0; i < 12; i++) sum += textureLod(uShadow, vec3(s.xy + SPOTS[i] * reach, s.z), 0.0);
    return sum / 12.0;
}

/** The studio as a polished thing mirrors it; blur 0 is a mirror. */
vec3 studio(vec3 r, float blur) {
    float soft = 0.02 + blur * 0.55;
    vec3 c = mix(vec3(0.33, 0.33, 0.36), vec3(0.74, 0.77, 0.84), ease(-0.35 - soft, 0.65 + soft, r.y));
    // A large soft window, up to the left, and a strip on the right; two rim lights behind.
    vec2 w = vec2(dot(r, normalize(vec3(0.80, 0.0, 0.59))), r.y - 0.60);
    float front = ease(0.0, 0.25, dot(r, KEY));
    float window = (1.0 - ease(0.34 - soft, 0.34 + soft, abs(w.x))) * (1.0 - ease(0.24 - soft, 0.24 + soft, abs(w.y))) * front;
    float strip = (1.0 - ease(0.07 - soft * 0.5, 0.07 + soft, abs(dot(r, normalize(vec3(-0.55, 0.0, 0.83)))))) * ease(-0.45, -0.1, r.y) * (1.0 - ease(0.45, 0.75, r.y)) * step(0.0, r.x);
    c += vec3(2.3, 2.22, 2.1) * window / (1.0 + 2.4 * blur);
    c += vec3(0.75, 0.82, 0.95) * strip / (1.0 + 2.0 * blur);
    c += vec3(0.9, 0.95, 1.05) * ease(0.80 - soft, 0.95, dot(r, normalize(RIM))) * 0.8;
    c += vec3(0.9, 0.95, 1.05) * ease(0.84 - soft, 0.96, dot(r, normalize(RIM_LEFT))) * 0.6;
    return c;
}

/** From linear light to the screen, with a soft shoulder in the highlights. */
vec3 screen(vec3 c) {
    c = max(c, 0.0);
    c = c * (1.0 + c * 0.16) / (1.0 + c * 0.42) * 1.18;
    return pow(c, vec3(1.0 / 2.2));
}
