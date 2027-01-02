/** How the air pushes the fur of each bone, against its movement. */
uniform vec3 uFlow[35];
/** The coat: its longest hair, how much that hangs, how it gathers in locks, and how those curl. */
uniform vec4 uCoat;

/**
 * Every point of the coat as it stands in this picture, worked out once and kept: the many layers of hair are
 * then grown from it with next to no work. Packed in sixteen bits a number: place and length of the hair; the
 * normal, and the light and sky that arrive; where the hair lies and the second colour; the place at rest and bare skin.
 */
flat out uvec4 oFirst;
flat out uvec4 oLast;

vec2 folded(vec3 n) {
    n /= abs(n.x) + abs(n.y) + abs(n.z);
    return n.z >= 0.0 ? n.xy : (1.0 - abs(n.yx)) * vec2(n.x < 0.0 ? -1.0 : 1.0, n.y < 0.0 ? -1.0 : 1.0);
}

void main() {
    vec3 rest = atRest();
    mat4x3 m = carried();
    vec3 n = normalize(mat3(m) * aNormal.xyz);
    vec3 p = m * vec4(rest, 1.0);
    vec3 flow = uFlow[aBones.x] * aWeights.x + uFlow[aBones.y] * aWeights.y + uFlow[aBones.z] * aWeights.z + uFlow[aBones.w] * aWeights.w;
    vec3 lying = mat3(m) * aComb.xyz * 0.62 + flow + vec3(0.0, -uCoat.y, 0.0);
    lying -= n * dot(lying, n);
    float grown = aLook.x * uCoat.x;
    vec3 tip = p + n * (0.026 + 0.45 * grown);
    float sun = sunAt(tip + KEY * 0.030, 0.060);
    float sky = aLook.z * skyAt(p, n);
    oFirst = uvec4(packSnorm2x16(p.xy / uSpan), packSnorm2x16(vec2(p.z / uSpan, grown)), packSnorm2x16(folded(n)), packSnorm2x16(vec2(sun, sky)));
    oLast = uvec4(packSnorm2x16(lying.xy * 0.5), packSnorm2x16(vec2(lying.z * 0.5, aLook.y * 2.0 - 1.0)), packSnorm2x16(rest.xy / uSpan), packSnorm2x16(vec2(rest.z / uSpan, aLook.w)));
    gl_Position = vec4(0.0);
}
