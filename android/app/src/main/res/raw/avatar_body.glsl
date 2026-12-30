/** Everything a point of the body has in common, whatever it is made of. */
layout(location = 0) in vec4 aPoint;
layout(location = 1) in vec4 aNormal;
layout(location = 2) in vec4 aComb;
layout(location = 3) in uvec4 aBones;
layout(location = 4) in vec4 aWeights;
/** Length of the fur, share of the second colour, open sky, bare skin. */
layout(location = 5) in vec4 aLook;

uniform float uSpan;
/** Breath in the chest and how far the jaw hangs. */
uniform vec2 uBreath;
/** Where the soft belly has swung to. */
uniform vec3 uBelly;

const int GROUP[22] = int[22](1, 1, 0, 2, 2, 2, 3, 3, 3, 1, 1, 1, 1, 0, 0, 1, 2, 2, 2, 3, 3, 3);

mat4x3 bone(int i) {
    vec4 a = uBones[i * 3], b = uBones[i * 3 + 1], c = uBones[i * 3 + 2];
    return mat4x3(vec3(a.x, b.x, c.x), vec3(a.y, b.y, c.y), vec3(a.z, b.z, c.z), vec3(a.w, b.w, c.w));
}

mat4x3 carried() {
    return bone(int(aBones.x)) * aWeights.x + bone(int(aBones.y)) * aWeights.y + bone(int(aBones.z)) * aWeights.z + bone(int(aBones.w)) * aWeights.w;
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
    return p;
}

vec4 groups() {
    vec4 g = vec4(0.0);
    g[GROUP[int(aBones.x)]] += aWeights.x;
    g[GROUP[int(aBones.y)]] += aWeights.y;
    g[GROUP[int(aBones.z)]] += aWeights.z;
    g[GROUP[int(aBones.w)]] += aWeights.w;
    return g;
}

/** x: how much of the key light arrives, y: how much of the light from around, past the other parts of the body. */
vec2 past(vec3 p, vec3 n) {
    vec4 own = groups();
    vec2 light = vec2(1.0);
    for (int i = 0; i < 6; i++) {
        vec3 a = uBlocks[i * 2].xyz, ba = uBlocks[i * 2 + 1].xyz - a, pa = p - a;
        float r = uBlocks[i * 2].w;
        int group = i < 2 ? i : 2 + (i - 2) / 2;
        float other = 1.0 - clamp(own[group] * 1.6, 0.0, 1.0);
        if (other <= 0.0 || r <= 0.0) continue;
        float baba = dot(ba, ba);
        float h = clamp(dot(pa, ba) / baba, 0.0, 1.0);
        vec3 d = pa - ba * h;
        float l = max(length(d), r * 0.9);
        float near = 1.0 - clamp(max(0.0, dot(-d, n) * 0.8 + l * 0.2) * r * r / (l * l * l), 0.0, 1.0);
        light.y *= mix(1.0, max(near, 0.22), other);
        float ld = dot(pa, KEY), lb = dot(KEY, ba), ab = dot(pa, ba);
        vec2 t = vec2(-ld * baba + lb * ab, ab - ld * lb) / max(baba - lb * lb, 1e-4);
        t = vec2(max(t.x, 1e-3), clamp(t.y, 0.0, 1.0));
        float away = length(a + ba * t.y - p - KEY * t.x) - r;
        float s = clamp(2.6 * away / t.x + 0.5, 0.0, 1.0);
        light.x *= mix(1.0, s * s * (3.0 - 2.0 * s), other);
    }
    return light;
}
