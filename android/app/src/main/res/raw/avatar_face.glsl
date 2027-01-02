/** What the face paints on the fur of the head around p, seen along v (both in the head's own frame); [skin] is how bare it is there. */
struct Face {
    vec3 tint;
    float tinted;
    /** How far hairs lie down here, and the inside of the mouth with its share. */
    float bare;
    vec3 inside;
    float hole;
};

/** Signed distance to the mouth's opening; up and low are its lips over x, -1..1 across. */
float mouthAt(vec2 q, float w, float line, out float x, out float up, out float low) {
    float open = uMouth[0].x, wide = uMouth[0].y, round_ = uMouth[0].z, smile = uMouth[1].y, skew = uMouth[1].z;
    float half_ = w * (1.0 + 0.24 * wide - 0.42 * round_ + 0.16 * max(smile, 0.0) - 0.10 * open);
    x = q.x / half_;
    float k = clamp(1.0 - x * x, 0.0, 1.0);
    float bow = sqrt(k);
    up = w * (smile * 0.50 * (0.62 - k) + skew * 0.22 * x + open * (0.10 + 0.34 * round_) * bow);
    low = up - w * open * (1.12 - 0.12 * wide + 0.30 * round_) * bow;
    float t = line * (0.35 + 0.65 * bow);
    float d = max(q.y - up - t, low - t - q.y);
    return abs(x) > 1.0 ? length(vec2((abs(x) - 1.0) * half_, q.y - up)) - line * 0.35 : d;
}

vec3 mouthInside(vec2 q, vec3 v, float w, float up, float low, float x) {
    // Things in the mouth lie at their own depths behind the lips.
    vec2 slide = -v.xy / max(v.z, 0.25);
    float k = sqrt(clamp(1.0 - x * x, 0.0, 1.0));
    vec3 c = mix(vec3(0.115, 0.018, 0.022), vec3(0.30, 0.055, 0.055), ease(0.0, 1.0, (up - q.y) / max(w * 1.1, 0.01)));
    vec2 t = q + slide * w * 0.45 - vec2(0.0, low + w * (0.02 + 0.42 * uMouth[1].x));
    float tongue = length(t / vec2(w * 0.66, w * 0.46)) - 1.0;
    c = mix(c, vec3(0.62, 0.165, 0.16) * (0.75 + 0.35 * ease(-1.0, 0.2, -tongue)), 1.0 - ease(-0.10, 0.06, tongue));
    vec2 b = q + slide * w * 0.16;
    float teeth = up - w * (0.20 + 0.10 * uMouth[0].w) * k;
    float show = max(uMouth[0].w, 0.85 * ease(0.25, 0.6, uMouth[0].x));
    c = mix(c, vec3(0.86, 0.83, 0.78), show * ease(teeth - 0.004, teeth + 0.004, b.y));
    // The lips keep the light out near their edge.
    c = mix(vec3(0.075, 0.022, 0.020), c, ease(0.03, 0.14, uMouth[0].x));
    return c * (0.55 + 0.45 * ease(0.0, w * 0.35, min(up - q.y, q.y - low)));
}

Face faceAt(vec3 p, vec3 v, float skin) {
    Face f = Face(vec3(0.0), 0.0, 0.0, vec3(0.0), 0.0);
    if (p.z < 0.12 || p.y < uMouthAt.y - 0.35) return f;
    float side = sign(p.x);
    vec3 eye = vec3(uEyeAt.x * side, uEyeAt.yz);
    float r = uEyeAt.w;
    // A little shade where the eye sits in the coat.
    float socket = 1.0 - ease(r * 0.9, r * 1.75, length(p - eye));
    f.bare = 0.75 * (1.0 - ease(r * 0.95, r * 1.6, length(p - eye)));
    f.tint = uColor * vec3(0.52, 0.42, 0.36);
    f.tinted = socket * mix(0.75, 0.35, skin);
    // The brow, a darker tuft that travels with what it feels.
    float tilt = uLook.x * (uLook.x < 0.0 ? 0.5 : 1.0), up = uLids.w;
    vec2 b = p.xy - eye.xy - vec2(-0.012 * side, r * (1.62 + 0.42 * up));
    float a = -side * (0.13 + 0.55 * tilt);
    b = vec2(b.x * cos(a) + b.y * sin(a), -b.x * sin(a) + b.y * cos(a));
    b.y += b.x * b.x * 3.4;
    float along = abs(b.x) / (r * 0.78);
    float brow = (1.0 - ease(0.55, 1.05, along)) * (1.0 - ease(r * 0.09, r * 0.25, abs(b.y))) * (1.0 - skin);
    if (brow > f.tinted) {
        f.tint = uColor.g < 0.15 ? mix(uPale, vec3(dot(uPale, vec3(0.3, 0.6, 0.1))), 0.8) * 1.5 : uColor * vec3(0.27, 0.21, 0.19);
        f.tinted = brow * 0.95;
    }
    // Warm cheeks, warmer with joy.
    vec2 cheek = (p.xy - vec2(uEyeAt.x * 1.62 * side, uEyeAt.y - r * 1.75)) / vec2(r * 1.05, r * 0.72);
    // On bare skin it is painted: smaller, nearer the eye, with an edge.
    vec2 spot = (p.xy - vec2(uEyeAt.x * 1.33 * side, uEyeAt.y - r * 1.30)) / vec2(r * 0.46, r * 0.27);
    float dab = (1.0 - ease(0.75, 1.1, length(spot))) * (0.75 + 0.20 * uLids.z);
    float blush = exp(-dot(cheek, cheek) * 1.3) * (0.24 + 0.40 * uLids.z) * (0.45 + 0.55 * uColor.g) * (1.0 - skin);
    if (blush > f.tinted) {
        f.tint = vec3(0.93, 0.42, 0.36) * (0.18 + 0.82 * sqrt(uColor.r));
        f.tinted = blush;
    }
    if (skin * dab > f.tinted) {
        f.tint = vec3(0.78, 0.17, 0.16);
        f.tinted = skin * dab;
    }
    float x, upper, lower;
    vec2 q = p.xy - uMouthAt.xy;
    float d = mouthAt(q, uMouthAt.w, uMouthAt.w * 0.085, x, upper, lower);
    f.hole = 1.0 - ease(-0.004, 0.004, d);
    f.bare = max(f.bare, 1.0 - ease(0.0, uMouthAt.w * 0.30, d));
    // The lips lie in shade, and a crease runs up from them to the nose.
    float lips = 0.55 * (1.0 - ease(0.0, uMouthAt.w * 0.22, d));
    float crease = (1.0 - ease(0.004, 0.012, abs(q.x))) * ease(upper, upper + 0.01, q.y) * (1.0 - ease(0.085, 0.10, q.y)) * 0.8 * (1.0 - skin);
    if (max(lips, crease) > f.tinted) {
        f.tint = uColor * vec3(0.36, 0.25, 0.20);
        f.tinted = max(lips, crease);
    }
    f.bare = max(f.bare, crease * 0.8);
    f.inside = mouthInside(q, v, uMouthAt.w, upper, lower, x);
    return f;
}
