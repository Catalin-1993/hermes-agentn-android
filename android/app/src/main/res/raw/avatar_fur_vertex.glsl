/** One layer of hair over the skin that avatar_skin_vertex.glsl has laid out. */
layout(location = 0) in vec4 aSpot;
layout(location = 1) in vec4 aLit;
layout(location = 2) in vec4 aLie;
layout(location = 3) in vec4 aRest;

uniform float uSpan;
uniform float uShells;
uniform vec4 uCoat;

out vec3 vRest;
out vec3 vLight;
out vec3 vEdge;
out vec4 vLook;
out float vHeight;
out vec3 vView;
out vec3 vSheen;

void main() {
    float h = uShells > 1.0 ? float(gl_InstanceID) / (uShells - 1.0) : 0.0;
    vec3 n = vec3(aLit.xy, 1.0 - abs(aLit.x) - abs(aLit.y));
    if (n.z < 0.0) n.xy = (1.0 - abs(n.yx)) * vec2(n.x < 0.0 ? -1.0 : 1.0, n.y < 0.0 ? -1.0 : 1.0);
    n = normalize(n);
    vec3 lying = aLie.xyz * 2.0;
    float grown = aSpot.w, sun = aLit.z, open = aLit.w;
    // Each hair rises from the skin and lies over towards its tip; long hair lies over sooner.
    float heavy = clamp(uCoat.y - 0.2, 0.0, 1.0) * ease(0.05, 0.16, grown);
    vec3 strand = normalize(n * (1.0 - 0.45 * h) + lying * (0.25 + 1.1 * h));
    vec3 p = aSpot.xyz * uSpan + (n * (h - (0.22 + 0.45 * heavy) * h * h) + lying * (0.25 * h + 0.55 * h * h)) * grown;

    vec3 v = normalize(uEye - p);
    float key = clamp((dot(n, KEY) + 0.42) / 1.42, 0.0, 1.0);
    float tl = dot(strand, KEY);
    float across = sqrt(max(1.0 - tl * tl, 0.0));
    vLight = KEY_LIGHT * key * mix(1.0, across, 0.45) * mix(0.10, 1.0, sun) * 1.42 * mix(0.62, 1.0, open)
           + around(n.y) * (0.16 + 0.84 * open) * 0.66;
    // Light from behind shines through the tips.
    float grazing = 1.0 - clamp(dot(n, v), 0.0, 1.0);
    float back = pow(grazing, 2.6);
    vec3 rim = mix(vec3(1.0), uRoom, 0.6);
    vEdge = back * h * rim * (vec3(1.0, 1.02, 1.08) * clamp(dot(n, RIM) + 0.45, 0.0, 1.2) + vec3(0.80, 0.88, 1.0) * clamp(dot(n, RIM_LEFT) + 0.35, 0.0, 1.0) * 0.7) * (0.35 + 0.65 * open);
    // Two glints run along a hair: a white one from its surface, and one lower down that has been through it.
    vec3 half_ = normalize(KEY + v);
    float first = dot(normalize(strand - n * 0.10), half_), other = dot(normalize(strand + n * 0.22), half_);
    vSheen = vec3(pow(max(1.0 - first * first, 0.0), 14.0), pow(max(1.0 - other * other, 0.0), 5.0), 0.0) * key * mix(0.06, 1.0, sun) * h * ease(0.015, 0.075, grown);
    vRest = aRest.xyz * uSpan;
    vLook = vec4(grown, aLie.w, open, aRest.w);
    vHeight = h;
    // The head's own frame, for what lies behind the lips.
    vView = vec3(dot(v, vec3(uBones[6].x, uBones[7].x, uBones[8].x)), dot(v, vec3(uBones[6].y, uBones[7].y, uBones[8].y)), dot(v, vec3(uBones[6].z, uBones[7].z, uBones[8].z)));
    gl_Position = uCamera * vec4(p, 1.0);
}
