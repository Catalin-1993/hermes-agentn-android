uniform sampler3D uStrands;
/** Hairs per unit of length, and how thick they are. */
uniform vec2 uGrain;
/** What the coat's own colour does to light that went through it. */
uniform vec3 uRoot;

in vec3 vRest;
in vec3 vLight;
in vec3 vEdge;
in vec4 vLook;
in float vHeight;
in vec3 vView;
out vec4 color;

void main() {
    float h = vHeight;
    Face face = faceAt(vRest, vView);
    if (h > 0.0 && face.hole > 0.5) discard;
    float bare = max(vLook.w, face.bare);
    vec3 at = vRest * uGrain.x;
    vec2 clump = texture(uStrands, at * 0.17 + 0.31).rg;
    // Hairs lean together in locks, each a little its own way.
    vec3 astray = (vec3(clump.y, clump.x, fract(clump.y * 7.0)) - 0.5) * h * h * 0.16;
    vec2 strand = texture(uStrands, at + astray).rg;
    float tall = (0.50 + 0.50 * strand.y) * (1.0 - 0.94 * bare);
    float reach = h / max(tall, 0.02);
    float thick = uGrain.y * (1.0 - 0.72 * reach * reach);
    float soft = max(fwidth(strand.x) * 0.9, 0.06);
    float alpha = h == 0.0 ? 1.0 : (1.0 - ease(thick - soft, thick + soft, strand.x)) * (1.0 - ease(0.85, 1.0, reach));
    if (alpha < 0.05) discard;

    vec3 base = coat(vLook.y);
    base = mix(base, face.tint, face.tinted) * (0.92 + 0.16 * clump.y);
    // Deep in the coat little light arrives, and what does is warm from passing through hairs.
    float up = clamp(h * 1.2 + bare, 0.0, 1.0);
    vec3 c = mix(base * uRoot, base, up) * vLight * mix(0.40, 1.0, pow(up, 0.7)) * (0.88 + 0.24 * strand.y);
    // Dark hair shines more than light hair does, which also keeps it apart from a dark room.
    c += vEdge * mix(vec3(1.0), sqrt(base), 0.45) * mix(2.3, 0.85, clamp(sqrt(base.g) * 1.1, 0.0, 1.0));
    c = mix(c, face.inside * (0.5 + 0.5 * vLight), face.hole);
    color = vec4(screen(c), alpha);
}
