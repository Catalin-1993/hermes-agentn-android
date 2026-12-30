#version 300 es
precision highp float;
precision highp int;
precision highp sampler3D;

uniform mat4 uCamera;
uniform vec3 uEye;
/** Rows of the bones' matrices, three to a bone. */
uniform vec4 uBones[66];
/** What stands in the light of the rest: head, trunk, both arms in two parts. Two ends each: place and thickness. */
uniform vec4 uBlocks[12];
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

const vec3 KEY = vec3(-0.408, 0.726, 0.553);
const vec3 KEY_LIGHT = vec3(1.0, 0.965, 0.915);
const vec3 RIM = vec3(0.60, 0.42, -0.68);
const vec3 RIM_LEFT = vec3(-0.74, 0.30, -0.60);

/** The coat's colour: paler where second goes to a half, the second colour where it goes to one. */
vec3 coat(float second) {
    return mix(mix(uColor, mix(uColor, vec3(1.0, 0.95, 0.88), 0.62) * 1.04, min(second * 2.0, 1.0)), uSecond, clamp(second * 2.0 - 1.0, 0.0, 1.0));
}

float ease(float a, float b, float x) {
    float t = clamp((x - a) / (b - a), 0.0, 1.0);
    return t * t * (3.0 - 2.0 * t);
}

/** Light from all around: the sky of a studio above, its warm floor below. */
vec3 around(float up) {
    return mix(vec3(0.42, 0.385, 0.365), vec3(0.80, 0.84, 0.92), clamp(up * 0.5 + 0.5, 0.0, 1.0));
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
