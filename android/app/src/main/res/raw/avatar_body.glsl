/** Everything a point of the body has in common, whatever it is made of. */
layout(location = 0) in vec4 aPoint;
layout(location = 1) in vec4 aNormal;
layout(location = 2) in vec4 aComb;
layout(location = 3) in uvec4 aBones;
layout(location = 4) in vec4 aWeights;
/** Length of the fur, share of the second colour (a half is none of it, less is the pale one), open sky, bare skin. */
layout(location = 5) in vec4 aLook;

uniform float uSpan;
/** Breath in the chest and how far the jaw hangs. */
uniform vec2 uBreath;
/** Where the soft belly has swung to. */
uniform vec3 uBelly;

/** How much of the face is flesh that gives: 0 for a face of glass. */
uniform float uFlesh;

/** Which thing a bone belongs to: head, trunk, the arms, the legs. What it wears goes with the trunk. */
const int GROUP[35] = int[35](1, 1, 0, 2, 2, 2, 3, 3, 3, 4, 4, 5, 5, 0, 0, 1, 2, 2, 2, 3, 3, 3, 1, 0, 0, 0, 1, 1, 4, 5, 2, 3, 0, 1, 1);

mat4x3 bone(int i) {
    vec4 a = uBones[i * 3], b = uBones[i * 3 + 1], c = uBones[i * 3 + 2];
    return mat4x3(vec3(a.x, b.x, c.x), vec3(a.y, b.y, c.y), vec3(a.z, b.z, c.z), vec3(a.w, b.w, c.w));
}

mat4x3 carried() {
    return bone(int(aBones.x)) * aWeights.x + bone(int(aBones.y)) * aWeights.y + bone(int(aBones.z)) * aWeights.z + bone(int(aBones.w)) * aWeights.w;
}

/** What the face does to the flesh around p: cheeks that rise with a smile, lips that part and round, a mouth with room in it. */
vec3 flesh(vec3 p) {
    vec2 q = p.xy - uMouthAt.xy;
    if (p.z < 0.15 || dot(q, q) > 0.30) return vec3(0.0);
    float w = uMouthAt.w, side = p.x < 0.0 ? -1.0 : 1.0;
    float smile = clamp(uMouth[1].y, -1.0, 1.2), open = uMouth[0].x, round_ = uMouth[0].z;
    float glad = max(max(smile - 0.45, 0.0) * 0.9, uLids.z);
    vec3 by = vec3(0.0);
    vec2 cheek = (p.xy - vec2(side * (abs(uEyeAt.x) * 0.55 + w * 1.35), mix(uMouthAt.y, uEyeAt.y, 0.34))) / vec2(0.135, 0.105);
    by += vec3(side * 0.010, 0.026, 0.034) * glad * exp(-dot(cheek, cheek));
    vec2 corner = (q - vec2(side * w * 1.15, 0.0)) / (w * 0.8);
    by += vec3(side * 0.10, 0.16, -0.10) * w * smile * exp(-dot(corner, corner));
    // Rounded lips come forward; stretched ones lie back against the teeth.
    float x, up, low;
    float d = mouthAt(q, w, w * 0.085, x, up, low);
    float lips = exp(-pow((d - w * 0.16) / (w * 0.22), 2.0));
    by.z += w * lips * (0.10 + 0.34 * round_ * (0.35 + open) - 0.06 * uMouth[0].y);
    // Inside them the face goes in.
    by.z -= w * 1.25 * (1.0 - ease(-w * 0.34, w * 0.01, d)) * ease(0.02, 0.45, open);
    return by;
}

vec3 atRest() {
    vec3 p = aPoint.xyz * uSpan;
    // The chin goes down with the jaw and a little back.
    p += vec3(0.0, -1.0, -0.25) * aNormal.w * uBreath.y;
    // A breath widens the chest, front more than back.
    float chest = exp(-dot((p - vec3(0.0, 0.80, 0.05)) * vec3(1.7, 2.6, 1.7), (p - vec3(0.0, 0.80, 0.05)) * vec3(1.7, 2.6, 1.7)));
    p += aNormal.xyz * chest * uBreath.x;
    vec3 soft = (p - vec3(0.0, 0.52, 0.16)) * vec3(2.1, 2.6, 2.1);
    p += uBelly * exp(-dot(soft, soft)) * (1.0 - aNormal.w);
    if (uFlesh > 0.0) p += flesh(p) * uFlesh;
    return p;
}

/** How much of the light from around arrives past the other parts of the body. */
float skyAt(vec3 p, vec3 n) {
    float own[6] = float[6](0.0, 0.0, 0.0, 0.0, 0.0, 0.0);
    own[GROUP[int(aBones.x)]] += aWeights.x;
    own[GROUP[int(aBones.y)]] += aWeights.y;
    own[GROUP[int(aBones.z)]] += aWeights.z;
    own[GROUP[int(aBones.w)]] += aWeights.w;
    float sky = 1.0;
    for (int i = 0; i < 8; i++) {
        vec3 a = uBlocks[i * 2].xyz, ba = uBlocks[i * 2 + 1].xyz - a, pa = p - a;
        float r = uBlocks[i * 2].w;
        int group = i < 2 ? i : 2 + (i - 2) / 2;
        float other = 1.0 - clamp(own[group] * 1.6, 0.0, 1.0);
        if (other <= 0.0 || r <= 0.0) continue;
        vec3 d = pa - ba * clamp(dot(pa, ba) / max(dot(ba, ba), 1e-5), 0.0, 1.0);
        float l = max(length(d), r * 0.9);
        float near = 1.0 - clamp(max(0.0, dot(-d, n) * 0.8 + l * 0.2) * r * r / (l * l * l), 0.0, 1.0);
        sky *= mix(1.0, max(near, 0.22), other);
    }
    // The floor keeps some of it from whatever is close above.
    return sky * mix(0.55, 1.0, ease(-0.05, 0.42, p.y + n.y * 0.12));
}
