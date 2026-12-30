uniform float uShells;
uniform float uFur;
/** How the air pushes the fur of each bone, against its movement. */
uniform vec3 uFlow[22];

out vec3 vRest;
out vec3 vLight;
out vec3 vEdge;
out vec4 vLook;
out float vHeight;
out vec3 vView;

void main() {
    float h = uShells > 1.0 ? float(gl_InstanceID) / (uShells - 1.0) : 0.0;
    vec3 rest = atRest();
    mat4x3 m = carried();
    vec3 n = normalize(mat3(m) * aNormal.xyz);
    vec3 comb = mat3(m) * aComb.xyz;
    vec3 flow = uFlow[aBones.x] * aWeights.x + uFlow[aBones.y] * aWeights.y + uFlow[aBones.z] * aWeights.z;
    vec3 lying = comb * 0.62 + flow + vec3(0.0, -0.20, 0.0);
    lying -= n * dot(lying, n);
    float grown = aLook.x * uFur;
    // Each hair rises from the skin and lies over towards its tip.
    vec3 strand = normalize(n * (1.0 - 0.45 * h) + lying * (0.25 + 1.1 * h));
    vec3 p = m * vec4(rest, 1.0) + (n * (h - 0.22 * h * h) + lying * (0.25 * h + 0.55 * h * h)) * grown;

    vec3 v = normalize(uEye - p);
    vec2 light = past(p, n);
    float open = aLook.z * light.y;
    float key = clamp((dot(n, KEY) + 0.42) / 1.42, 0.0, 1.0);
    float tl = dot(strand, KEY);
    float across = sqrt(max(1.0 - tl * tl, 0.0));
    vec3 half_ = normalize(KEY + v);
    float th = dot(strand, half_);
    float sheen = pow(sqrt(max(1.0 - th * th, 0.0)), 22.0) * key;
    vLight = KEY_LIGHT * key * mix(1.0, across, 0.45) * mix(0.10, 1.0, light.x) * 1.18 * mix(0.6, 1.0, aLook.z)
           + around(n.y) * (0.16 + 0.84 * open) * 0.60;
    // Light from behind shines through the tips.
    float grazing = 1.0 - clamp(dot(n, v), 0.0, 1.0);
    float back = pow(grazing, 2.6);
    vEdge = back * h * (vec3(1.0, 1.02, 1.08) * clamp(dot(n, RIM) + 0.45, 0.0, 1.2) + vec3(0.80, 0.88, 1.0) * clamp(dot(n, RIM_LEFT) + 0.35, 0.0, 1.0) * 0.7) * (0.35 + 0.65 * open)
          + KEY_LIGHT * sheen * 0.16 * light.x * h;
    vRest = rest;
    vLook = aLook;
    vHeight = h;
    vView = v * mat3(m);
    gl_Position = uCamera * vec4(p, 1.0);
}
