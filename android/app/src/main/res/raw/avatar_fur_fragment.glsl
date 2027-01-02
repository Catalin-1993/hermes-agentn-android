uniform sampler3D uStrands;
/** Hairs per unit of length, and how thick they are. */
uniform vec2 uGrain;
/** What the coat's own colour does to light that went through it. */
uniform vec3 uRoot;
uniform vec4 uCoat;

in vec3 vRest;
in vec3 vLight;
in vec3 vEdge;
in vec4 vLook;
in float vHeight;
in vec3 vView;
in vec3 vSheen;
out vec4 color;

void main() {
    float h = vHeight;
    Face face = faceAt(vRest, vView, vLook.w);
    if (h > 0.0 && face.hole > 0.5) discard;
    float bare = max(vLook.w, face.bare);
    vec3 at = vRest * uGrain.x;
    // Hairs lean together in locks, each a little its own way, and the locks wind as they go out.
    vec2 clump = texture(uStrands, at * 0.17 + 0.31).rg;
    vec2 tuft = texture(uStrands, at * 0.052 + 0.67).rg;
    float wind = (clump.y * 6.28) + h * uCoat.w;
    vec3 astray = (vec3(clump.y, clump.x, fract(clump.y * 7.0)) - 0.5) * 0.16;
    astray += vec3(cos(wind), sin(wind), cos(wind + 2.1)) * uCoat.w * 0.016;
    vec2 strand = texture(uStrands, at + astray * h * h * uCoat.z).rg;
    // No two hairs are as long as each other: a soft undercoat, and a few long ones standing out of it.
    float guard = ease(0.80, 0.95, strand.y);
    float tall = (0.50 + 0.32 * strand.y + 0.18 * guard) * (0.80 + 0.20 * ease(0.1, 0.6, 1.0 - tuft.x)) * (1.0 - 0.94 * bare);
    tall *= 1.0 - 0.30 * uCoat.z * ease(0.35, 0.75, clump.x);
    float reach = h / max(tall, 0.02);
    float thick = uGrain.y * (1.0 - 0.74 * reach * reach) * (1.0 - 0.22 * guard);
    float soft = max(fwidth(strand.x) * 0.9, 0.06);
    float alpha = h == 0.0 ? 1.0 : (1.0 - ease(thick - soft, thick + soft, strand.x)) * (1.0 - ease(0.82, 1.0, reach));
    if (alpha < 0.05) discard;

    vec3 base = mix(coat(vLook.y), uSkin, clamp(vLook.w * 1.6, 0.0, 1.0));
    base = mix(base, face.tint, face.tinted) * (0.90 + 0.14 * clump.y + 0.10 * tuft.y);
    // Deep in the coat little light arrives, and what does is warm from passing through hairs.
    float up = clamp(h * 1.55 + bare, 0.0, 1.0);
    vec3 c = mix(base * uRoot, base, up) * vLight * mix(0.36, 1.0, pow(up, 0.7)) * (0.86 + 0.28 * strand.y);
    // Dark hair shines more than light hair does, which also keeps it apart from a dark room.
    vec3 hue = sqrt(base);
    c += vEdge * mix(vec3(1.0), hue, 0.45) * mix(2.3, 0.85, clamp(hue.g * 1.1, 0.0, 1.0));
    c += (vSheen.x * (0.3 + 1.1 * strand.y) * vec3(0.30, 0.29, 0.28) + vSheen.y * hue * base * 0.42) * (1.0 - bare) * (0.35 + 0.65 * vLook.z);
    c = mix(c, face.inside * (0.5 + 0.5 * vLight), face.hole);
    color = vec4(screen(c), alpha);
}
