"""Builds the 3D bodies of the living avatars into app/src/main/res/raw/avatar_*.bin.

    python3 android/tools/avatars/build.py [puf volt]

Needs numpy. Every body is modelled standing with its arms held out, and carries what the app's renderer
(ui/agents/AvatarRenderer.kt) asks of it: for each point its bones, which way its fur lies and how long it is, and how
much light reaches it. Bones are numbered as in AvatarRig.kt, materials as in avatar_solid_fragment.glsl.
"""

import struct
import sys
from pathlib import Path

import numpy as np

from shapes import ball, box, cut, egg, join, length, limb, shade, slope, surface, turned, v

OUT = Path(__file__).resolve().parents[2] / "app/src/main/res/raw"
(HIPS, CHEST, HEAD, UPPER_L, FORE_L, HAND_L, UPPER_R, FORE_R, HAND_R, LEG_L, FOOT_L, LEG_R, FOOT_R, EAR_L, EAR_R, TAIL,
 INDEX_L, FINGERS_L, THUMB_L, INDEX_R, FINGERS_R, THUMB_R) = range(22)
BONES = 22
FUR, SKIN, PORCELAIN, DARK, SCREEN, LIGHT, METAL, GLASS, RING, NOSE = range(10)
SPAN = 4.0


def ease(x, a, b):
    t = np.clip((x - a) / (b - a), 0.0, 1.0)
    return t * t * (3 - 2 * t)


def mirrored(p):
    """p with both sides folded onto the right one."""
    q = p.copy()
    q[:, 0] = np.abs(q[:, 0])
    return q


class Body:
    def __init__(self, name, joints, facts):
        self.name, self.joints, self.facts, self.parts = name, joints, facts, []

    def add(self, material, points, faces, normals, weights, comb=None, fur=0.0, second=0.0, open_=1.0, skin=0.0, jaw=0.0):
        n = len(points)
        full = lambda x: np.broadcast_to(np.asarray(x, dtype=np.float64), (n,))
        if comb is None:
            comb = np.tile(v(0, -1, 0), (n, 1))
        if np.isscalar(weights):
            w = np.zeros((n, BONES))
            w[:, weights] = 1
            weights = w
        self.parts.append((material, points, faces, normals, weights, comb, full(fur), full(second), full(open_), full(skin), full(jaw)))

    def solid(self, material, bone, f, low, high, cell, near=None, **more):
        points, faces = surface(f, low, high, cell)
        normals = slope(f, points)
        normals /= length(normals)[:, None]
        self.add(material, points, faces, normals, bone, open_=shade(near or f, points, normals), **more)

    def rings(self, material, bone, rows, closed=True, open_=1.0):
        """A smooth skin over rows of points that lie around one another; the last row closes to a point if [closed]."""
        rows = np.asarray(rows)
        m, n = rows.shape[:2]
        points = rows.reshape(-1, 3)
        if closed:
            points = np.concatenate([points, rows[-1].mean(0)[None]])
        i, j = (x.ravel() for x in np.meshgrid(np.arange(m - 1), np.arange(n), indexing="ij"))
        a, b, c, d = i * n + j, i * n + (j + 1) % n, (i + 1) * n + (j + 1) % n, (i + 1) * n + j
        faces = np.concatenate([np.stack([a, b, c], -1), np.stack([a, c, d], -1)])
        if closed:
            k = np.arange(n)
            faces = np.concatenate([faces, np.stack([(m - 1) * n + k, (m - 1) * n + (k + 1) % n, np.full(n, m * n)], -1)])
        face = np.cross(points[faces[:, 1]] - points[faces[:, 0]], points[faces[:, 2]] - points[faces[:, 0]])
        normals = np.zeros_like(points)
        for k in range(3):
            np.add.at(normals, faces[:, k], face)
        normals /= np.maximum(length(normals), 1e-12)[:, None]
        self.add(material, points, faces, normals, bone, open_=open_)

    def turned_on_lathe(self, material, bone, centre, axis, profile, around=56, closed=True, open_=1.0):
        """What a lathe makes: the profile's radius and height, from the outside in, about an axis."""
        axis = axis / length(axis)
        side = np.cross(axis, v(0, 0, 1) if abs(axis[2]) < 0.9 else v(0, 1, 0))
        side /= length(side)
        up = np.cross(axis, side)
        t = np.arange(around) * 2 * np.pi / around
        circle = np.cos(t)[:, None] * side + np.sin(t)[:, None] * up
        self.rings(material, bone, [centre + circle * r + axis * h for r, h in profile], closed, open_)

    def write(self):
        index, start, parts, rows = [], 0, [], []
        for material, points, faces, normals, weights, comb, fur, second, open_, skin, jaw in self.parts:
            top = np.argsort(-weights, 1)[:, :4]
            w = np.take_along_axis(weights, top, 1)
            w = np.round(w / w.sum(1, keepdims=True) * 255).astype(int)
            w[:, 0] += 255 - w.sum(1)
            comb = comb - normals * (comb * normals).sum(-1)[:, None]
            comb = comb / np.maximum(length(comb), 1e-6)[:, None]
            row = np.zeros(len(points), dtype=[("p", "<i2", 4), ("n", "i1", 4), ("c", "i1", 4), ("b", "u1", 4), ("w", "u1", 4), ("a", "u1", 4)])
            byte = lambda x: np.round(np.clip(x, 0, 1) * 255).astype(np.uint8)
            row["p"][:, :3] = np.round(points / SPAN * 32767)
            row["n"][:, :3] = np.round(normals * 127)
            row["n"][:, 3] = np.round(np.clip(jaw, 0, 1) * 127)
            row["c"][:, :3] = np.round(comb * 127)
            row["b"], row["w"] = top, w
            row["a"] = np.stack([byte(fur), byte(second), byte(open_), byte(skin)], -1)
            first = sum(len(i) for i in index) * 3
            if parts and parts[-1][0] == material:
                parts[-1] = (material, parts[-1][1], parts[-1][2] + len(faces) * 3)
            else:
                parts.append((material, first, len(faces) * 3))
            index.append(faces + start)
            rows.append(row)
            start += len(points)
        rows, index = np.concatenate(rows), np.concatenate(index).astype("<u2")
        assert len(rows) < 65536, len(rows)
        data = struct.pack("<4s5I", b"HAV1", len(rows), index.size, len(parts), len(self.joints), len(self.facts))
        data += np.asarray(self.facts, "<f4").tobytes() + np.asarray(self.joints, "<f4").tobytes()
        data += b"".join(struct.pack("<3I", *part) for part in parts) + rows.tobytes() + index.tobytes()
        OUT.mkdir(parents=True, exist_ok=True)
        (OUT / f"avatar_{self.name}.bin").write_bytes(data)
        print(f"{self.name}: {len(rows)} points, {index.size // 3} triangles, {len(data) // 1024} KB")


def skeleton(hips, chest, neck, shoulder, elbow, wrist, hip, ankle, ear, tail, knuckles):
    """Where the bones begin. [knuckles]: of the first finger, of the others and of the thumb, on the right."""
    flip = lambda p: (-p[0], p[1], p[2])
    right = [tuple(k) for k in knuckles]
    return [hips, chest, neck, flip(shoulder), flip(elbow), flip(wrist), shoulder, elbow, wrist, flip(hip), flip(ankle), hip, ankle, flip(ear), ear, tail, *map(flip, right), *right]


def limbs(p, joints, torso, leg, neck, soft=0.07):
    """The bones of a plush trunk with its head and legs."""
    w = np.zeros((len(p), BONES))
    up = ease(p[:, 1], joints[HIPS][1], joints[CHEST][1] + 0.25)
    head = ease(p[:, 1], neck - soft * 1.6, neck + soft * 1.6)
    q = mirrored(p)
    legs = ease(torso(q) - leg(q), -0.02, 0.10) * (1 - ease(p[:, 1], joints[LEG_R][1] - 0.10, joints[LEG_R][1] + 0.12))
    foot = ease(-p[:, 1], -joints[FOOT_R][1] - 0.10, -joints[FOOT_R][1] + 0.02)
    w[:, HIPS], w[:, CHEST], w[:, HEAD] = (1 - up) * (1 - head) * (1 - legs), up * (1 - head) * (1 - legs), head
    for side, l, t in ((p[:, 0] > 0, LEG_R, FOOT_R), (p[:, 0] <= 0, LEG_L, FOOT_L)):
        w[side, l] += (legs * (1 - foot))[side]
        w[side, t] += (legs * foot)[side]
    return w, legs


def arm_bones(p, joints, sides):
    """The bones of an arm that is sewn on: each part hands over to the next around its joint."""
    w = np.zeros((len(p), BONES))
    q = mirrored(p)
    a, b, c = (np.array(joints[i]) for i in (UPPER_R, FORE_R, HAND_R))
    fore = ease(((q - a) @ (b - a)) / ((b - a) @ (b - a)), 0.62, 1.38)
    hand_ = ease(((q - b) @ (c - b)) / ((c - b) @ (c - b)), 0.72, 1.22)
    for side, u, f, h in ((sides > 0, UPPER_R, FORE_R, HAND_R), (sides <= 0, UPPER_L, FORE_L, HAND_L)):
        w[side, u] = (1 - fore)[side]
        w[side, f] = (fore * (1 - hand_))[side]
        w[side, h] = (fore * hand_)[side]
    return w


def paw(q, wrist, along, r):
    """A soft mitten with a thumb at the front."""
    side = np.cross(along, v(0, 0, 1))
    tip = wrist + along * r * 1.05
    f = egg(turned(q, tip, z=np.degrees(np.arctan2(along[0], -along[1]))), v(0, 0, 0), v(r * 0.86, r * 1.12, r * 0.98))
    thumb = limb(q, wrist + along * r * 0.35 + v(0, 0, r * 0.55), wrist + along * r * 0.95 + v(0, 0, r * 1.12) - side * 0, r * 0.38, r * 0.34)
    return join(f, thumb, r * 0.35)


def in_hand(weights, points, wrist, along, r, first, others, thumb):
    """Hands the points of each hand on to its fingers, by how near each of them is."""
    q = mirrored(points)
    for side, hand_, bones in ((points[:, 0] > 0, HAND_R, (INDEX_R, FINGERS_R, THUMB_R)), (points[:, 0] <= 0, HAND_L, (INDEX_L, FINGERS_L, THUMB_L))):
        for near, bone in zip((first, others, thumb), bones):
            share = near(q) * side * weights[:, hand_]
            weights[:, bone] += share
            weights[:, hand_] -= share


def puf():
    """A plush cub: a big round head with a small muzzle, a pear of a body, short legs."""
    shoulder, elbow, wrist = v(0.325, 0.925, 0.0), v(0.575, 0.730, 0.0), v(0.785, 0.545, 0.02)
    along = (wrist - elbow) / length(wrist - elbow)
    joints = skeleton((0, 0.44, 0), (0, 0.70, 0), (0, 1.03, -0.02), shoulder, elbow, wrist, (0.20, 0.36, 0), (0.22, 0.12, 0.0), (0.42, 1.86, -0.05), (0, 0.44, -0.40),
                      (wrist + along * 0.15, wrist + along * 0.15, wrist + along * 0.05 + v(0, 0, 0.08)))
    eye = v(0.236, 1.490, 0.462)
    head = lambda q: join(join(egg(q, v(0, 1.53, -0.02), v(0.635, 0.545, 0.545)), egg(q, v(0.235, 1.33, 0.13), v(0.36, 0.29, 0.36)), 0.18), egg(q, v(0, 1.68, 0.10), v(0.46, 0.34, 0.42)), 0.15)
    muzzle = lambda q: join(egg(q, v(0, 1.325, 0.490), v(0.215, 0.150, 0.150)), egg(q, v(0.078, 1.300, 0.545), v(0.125, 0.105, 0.105)), 0.06)
    ear_frame = lambda q: turned(q, v(0.468, 1.930, -0.06), y=16, z=-36)
    ears = lambda q: cut(egg(ear_frame(q), v(0, 0, 0), v(0.185, 0.190, 0.085)), egg(ear_frame(q), v(0, -0.01, 0.100), v(0.115, 0.120, 0.060)), 0.05)
    torso = lambda q: join(egg(q, v(0, 0.70, -0.01), v(0.385, 0.46, 0.345)), egg(q, v(0, 0.50, 0.03), v(0.445, 0.345, 0.415)), 0.14)
    arm = lambda q: join(join(limb(q, shoulder, elbow, 0.142, 0.128), limb(q, elbow, wrist, 0.128, 0.122), 0.05), paw(q, wrist, along, 0.142), 0.08)
    leg = lambda q: join(limb(q, v(0.205, 0.36, 0.0), v(0.225, 0.13, 0.01), 0.185, 0.160), egg(q, v(0.232, 0.112, 0.085), v(0.170, 0.114, 0.230)), 0.08)
    scut = lambda p: ball(p, v(0, 0.44, -0.425), 0.105)

    def whole(p):
        q = mirrored(p)
        trunk = join(torso(q), join(join(head(q), muzzle(q), 0.06), ears(q), 0.05), 0.08)
        return np.maximum(join(join(trunk, leg(q), 0.09), scut(p), 0.05), 0.004 - p[:, 1])

    points, faces = surface(whole, v(-0.78, -0.06, -0.72), v(0.78, 2.26, 0.80), 0.030)
    normals = slope(whole, points)
    normals /= length(normals)[:, None]
    q = mirrored(points)
    neck = joints[HEAD][1]
    weights, legs = limbs(points, joints, lambda x: np.minimum(torso(x), head(x)), leg, neck)
    ear = ease(join(head(q), muzzle(q), 0.07), 0.015, 0.09) * (points[:, 1] > 1.62)
    for side, bone in ((points[:, 0] > 0, EAR_R), (points[:, 0] <= 0, EAR_L)):
        weights[side, bone] = (weights[:, HEAD] * ear)[side]
    weights[:, HEAD] *= 1 - ear
    near_muzzle = 1 - ease(muzzle(q), 0.0, 0.085)
    inner_ear = (1 - ease(egg(ear_frame(q), v(0, -0.01, 0.08), v(0.125, 0.130, 0.08)), -0.02, 0.035)) * (points[:, 1] > 1.6)
    belly = 1 - ease(egg(points, v(0, 0.55, 0.40), v(0.30, 0.31, 0.22)), -0.04, 0.09)
    pads = (1 - ease(points[:, 1], 0.03, 0.09)) * legs
    face = 1 - ease(length((points - v(0, 1.45, 0.52)) / v(0.50, 0.36, 0.42)), 0.45, 1.10)
    fur = 1.0 - 0.38 * face - 0.36 * near_muzzle - 0.30 * ear - 0.40 * inner_ear - 0.8 * pads
    fur *= 1 - 0.70 * (1 - ease(length(q - eye), 0.10, 0.21))
    fur = np.clip(fur, 0.12, 1)
    # The fur of the head grows away from the nose, on the arms along them, elsewhere down.
    comb = np.tile(v(0, -1, 0.05), (len(points), 1))
    away = points - v(0, 1.40, 0.66)
    h = weights[:, HEAD] + weights[:, EAR_L] + weights[:, EAR_R]
    comb = comb * (1 - h)[:, None] + away / length(away)[:, None] * h[:, None]
    jaw = (1 - ease(length((points - v(0, 1.225, 0.55)) / v(0.26, 0.15, 0.32)), 0.35, 1.0)) * ease(-points[:, 1], -1.275, -1.215)
    body = Body("puf", joints, [*eye, 0.102, 0.0, 1.268, 0.62, 0.084, 0.075, 0.60, 1.10, neck] + [1.48, -0.02, 1.58, 0.57, 0.82, 0.54, 0.40, 0.13, 0.135])
    # The second colour: a paler muzzle and belly (up to 0.5), warm ears (to 1).
    second = np.clip(0.5 * np.maximum(near_muzzle, belly) + inner_ear, 0, 1)
    body.add(FUR, points, faces, normals, weights, comb, fur, second, shade(whole, points, normals), jaw=jaw)
    root, tip = wrist + along * 0.05 + v(0, 0, 0.078), wrist + along * 0.135 + v(0, 0, 0.16)
    thumb = lambda p: (1 - ease(limb(p, root, tip, 0.054, 0.048), 0.0, 0.05)) * ease(p[:, 2], 0.09, 0.13)
    points, faces = surface(arm, v(0.14, 0.24, -0.20), v(1.06, 1.12, 0.26), 0.028)
    normals = slope(arm, points)
    normals /= length(normals)[:, None]
    fur = 0.95 - 0.38 * ease((points - wrist) @ along, -0.05, 0.12)
    for side in (1, -1):
        flip = v(side, 1, 1)
        weights = arm_bones(points * flip, joints, np.full(len(points), side))
        in_hand(weights, points * flip, wrist, along, 0.142, lambda p: np.zeros(len(p)), lambda p: ease((p - wrist) @ along, 0.10, 0.21) * (1 - thumb(p)), thumb)
        body.add(FUR, points * flip, faces[:, ::side], normals * flip, weights, np.tile(along * flip, (len(points), 1)), fur, 0.0, shade(arm, points, normals))
    nose = lambda p: join(egg(p, v(0, 1.398, 0.632), v(0.066, 0.040, 0.040)), egg(p, v(0, 1.375, 0.634), v(0.034, 0.036, 0.034)), 0.03)
    body.solid(NOSE, HEAD, nose, v(-0.11, 1.30, 0.55), v(0.11, 1.47, 0.72), 0.010)
    return body


def hand(q, wrist, along, r):
    """A palm, three full fingers a little bent, and a thumb. The palm looks at the body, the thumb to the front."""
    n = np.degrees(np.arctan2(along[0], -along[1]))
    l = turned(q, wrist, z=n)
    f = egg(l, v(0, -0.95 * r, 0), v(0.62 * r, 1.0 * r, 0.92 * r))
    for i in (-1, 0, 1):
        root = v(-0.02 * r, -1.55 * r, i * 0.56 * r)
        mid = v(-0.10 * r, -2.15 * r - 0.10 * r * (i == 0), i * 0.68 * r)
        tip = v(-0.38 * r, -2.60 * r - 0.14 * r * (i == 0), i * 0.72 * r)
        f = join(f, join(limb(l, root, mid, 0.34 * r, 0.32 * r), limb(l, mid, tip, 0.32 * r, 0.29 * r), 0.05 * r), 0.16 * r)
    thumb = join(limb(l, v(-0.05 * r, -0.75 * r, 0.70 * r), v(-0.22 * r, -1.20 * r, 1.22 * r), 0.36 * r, 0.33 * r), limb(l, v(-0.22 * r, -1.20 * r, 1.22 * r), v(-0.40 * r, -1.72 * r, 1.36 * r), 0.33 * r, 0.30 * r), 0.05 * r)
    return join(f, thumb, 0.22 * r)


def finger_shares(wrist, along, r):
    """How much a point of the hand belongs to the first finger, to the other two and to the thumb."""
    n = np.degrees(np.arctan2(along[0], -along[1]))
    local = lambda q: turned(q, wrist, z=n) / r
    thumb = lambda q: (1 - ease(length((local(q) - v(-0.25, -1.30, 1.22)) * v(1, 0.75, 1)), 0.55, 0.85)) * ease(local(q)[:, 2], 0.70, 1.0) * ease(-local(q)[:, 1], 0.6, 0.95)
    out = lambda q: ease(-local(q)[:, 1], 1.42, 1.80)
    first = lambda q: out(q) * ease(local(q)[:, 2], 0.24, 0.38) * (1 - thumb(q))
    others = lambda q: out(q) * (1 - ease(local(q)[:, 2], 0.24, 0.38)) * (1 - thumb(q))
    return first, others, thumb


def both(f):
    """A part and its mirror image."""
    return (1, f), (-1, lambda p: f(p * v(-1, 1, 1)))


def volt():
    """A small robot of white porcelain with a face of light. It hovers."""
    shoulder, elbow, wrist = v(0.44, 0.93, 0.0), v(0.66, 0.76, 0.0), v(0.86, 0.60, 0.02)
    along = (wrist - elbow) / length(wrist - elbow)
    up = (elbow - shoulder) / length(elbow - shoulder)
    joints = skeleton((0, 0.55, 0), (0, 0.75, 0), (0, 1.10, 0.0), shoulder, elbow, wrist, (0.2, 0.4, 0), (0.2, 0.2, 0), (0.6, 1.53, 0), (0, 1.96, -0.02),
                      (wrist + along * 0.195 + v(0, 0, 0.055), wrist + along * 0.195 - v(0, 0, 0.025), wrist + along * 0.12 + v(0, 0, 0.065)))
    body = Body("volt", joints, [0.205, 1.565, 0.535, 0.078, 0.0, 1.375, 0.55, 0.095, 0.0, 0.42, 1.06, 1.10] + [1.50, 0.0, 1.56, 0.50, 0.80, 0.62, 0.33, 0.08, 0.10])
    shell = lambda p: join(box(p, v(0, 1.53, 0.0), v(0.605, 0.455, 0.47), 0.385), egg(p, v(0, 1.50, 0.0), v(0.615, 0.44, 0.50)), 0.05)

    def visor(inset, lift, scale=1.0, around=144):
        """The outline of the face panel, drawn in by [inset] and raised by [lift] over the front of the head."""
        half, r = np.array([0.505 - inset, 0.352 - inset]), max(0.285 - inset, 0.05)
        t = (np.arange(around) + 0.5) * 2 * np.pi / around
        way = np.stack([np.cos(t), np.sin(t)], -1)
        far = np.ones(around)
        for _ in range(60):
            d = np.abs(way * far[:, None]) - (half - r)
            far -= np.sqrt((np.maximum(d, 0) ** 2).sum(-1)) + np.minimum(d.max(-1), 0) - r
        points = np.concatenate([way * far[:, None] * scale + v(0, 1.505), np.full((around, 1), 0.70)], -1)
        for _ in range(60):
            points[:, 2] -= shell(points)
        n = slope(shell, points)
        return points + n / length(n)[:, None] * lift

    trunk = lambda p: join(egg(p, v(0, 0.76, 0), v(0.375, 0.28, 0.32)), egg(p, v(0, 0.58, 0), v(0.30, 0.27, 0.265)), 0.20)
    near = lambda p: np.minimum(shell(p), trunk(p))
    body.solid(PORCELAIN, HEAD, shell, v(-0.68, 1.0, -0.56), v(0.68, 2.06, 0.60), 0.040, near)
    # The face: a dark frame let into the head and a dome of glass in it, both following its curve.
    body.rings(DARK, HEAD, [visor(i, l) for i, l in ((-0.012, -0.010), (-0.010, 0.004), (-0.002, 0.012), (0.012, 0.014), (0.024, 0.010), (0.030, -0.004))], closed=False)
    body.rings(SCREEN, HEAD, [visor(i, l) for i, l in ((0.026, -0.004), (0.028, 0.010), (0.036, 0.020), (0.050, 0.028), (0.070, 0.033))] + [visor(0.070, 0.033 + 0.012 * (1 - k * k), k) for k in np.linspace(0.92, 0.06, 13)])
    for side, bone in ((1, EAR_R), (-1, EAR_L)):
        at, out = v(0.585 * side, 1.53, 0.0), v(side, 0, 0)
        body.turned_on_lathe(PORCELAIN, bone, at, out, ((0.200, 0.0), (0.206, 0.030), (0.200, 0.052), (0.184, 0.064), (0.160, 0.067), (0.138, 0.064), (0.132, 0.056)), closed=False)
        body.turned_on_lathe(LIGHT, bone, at, out, ((0.134, 0.050), (0.131, 0.062), (0.122, 0.067), (0.112, 0.066), (0.104, 0.060), (0.102, 0.050)), closed=False)
        body.turned_on_lathe(DARK, bone, at, out, ((0.103, 0.050), (0.101, 0.060), (0.092, 0.066), (0.060, 0.070), (0.025, 0.071)))
    up_ = v(0, 1, 0)
    body.turned_on_lathe(METAL, TAIL, v(0, 1.955, -0.02), up_, ((0.090, 0.010), (0.088, 0.024), (0.070, 0.036), (0.040, 0.044), (0.022, 0.060), (0.017, 0.100), (0.015, 0.180), (0.014, 0.215)), closed=False)
    body.turned_on_lathe(LIGHT, TAIL, v(0, 2.185, -0.02), up_, [(0.056 * np.sin(a), 0.056 * np.cos(a)) for a in np.linspace(np.pi * 0.97, 0.03, 18)], around=36)
    body.turned_on_lathe(DARK, CHEST, v(0, 0, 0), up_, ((0.205, 0.985), (0.200, 1.005), (0.170, 1.015), (0.150, 1.022), (0.148, 1.035), (0.162, 1.045), (0.162, 1.056), (0.148, 1.066), (0.148, 1.080), (0.162, 1.090), (0.162, 1.100), (0.148, 1.110), (0.140, 1.160)), closed=False)
    body.solid(PORCELAIN, CHEST, trunk, v(-0.44, 0.26, -0.40), v(0.44, 1.10, 0.40), 0.036, near)
    heart = v(0, 0.795, 0)
    heart[2] = np.interp(0.0, trunk(np.stack([np.zeros(200), np.full(200, 0.795), np.linspace(0.1, 0.5, 200)], -1)), np.linspace(0.1, 0.5, 200))
    out = v(0, 0.07, 1.0)
    body.turned_on_lathe(DARK, CHEST, heart, out, ((0.096, -0.020), (0.096, 0.002), (0.090, 0.010), (0.078, 0.013), (0.068, 0.010), (0.065, 0.0)), closed=False)
    body.turned_on_lathe(LIGHT, CHEST, heart, out, ((0.067, -0.004), (0.064, 0.006), (0.054, 0.013), (0.036, 0.018), (0.014, 0.020)))
    body.turned_on_lathe(DARK, HIPS, v(0, 0, 0), up_, ((0.215, 0.372), (0.205, 0.345), (0.180, 0.330)), closed=False)
    body.turned_on_lathe(LIGHT, HIPS, v(0, 0, 0), -up_, ((0.186, -0.345), (0.184, -0.326), (0.172, -0.314), (0.150, -0.310), (0.080, -0.316), (0.020, -0.318)))
    for f, low, high, cell, material, bones in (
        (lambda p: ball(p, v(0.405, 0.945, 0.0), 0.098), (0.28, 0.82, -0.13), (0.53, 1.07, 0.13), 0.024, DARK, (CHEST, CHEST)),
        (lambda p: limb(p, shoulder + up * 0.05, elbow - up * 0.045, 0.080, 0.070), (0.33, 0.63, -0.12), (0.76, 1.06, 0.12), 0.024, PORCELAIN, (UPPER_R, UPPER_L)),
        (lambda p: ball(p, elbow, 0.074), (0.56, 0.66, -0.10), (0.76, 0.86, 0.10), 0.022, DARK, (FORE_R, FORE_L)),
        (lambda p: limb(p, elbow + along * 0.055, wrist - along * 0.030, 0.076, 0.100), (0.56, 0.44, -0.14), (0.99, 0.86, 0.16), 0.024, PORCELAIN, (FORE_R, FORE_L)),
        (lambda p: hand(p, wrist + along * 0.055, along, 0.092), (0.70, 0.16, -0.18), (1.30, 0.66, 0.24), 0.020, PORCELAIN, (HAND_R, HAND_L)),
    ):
        for side, g in both(f):
            box_low, box_high = (v(*low), v(*high)) if side > 0 else (v(-high[0], low[1], low[2]), v(-low[0], high[1], high[2]))
            body.solid(material, bones[0] if side > 0 else bones[1], g, box_low, box_high, cell)
            if bones[0] == HAND_R:
                part = body.parts[-1]
                weights = part[4].copy()
                in_hand(weights, part[1], wrist, along, 0.092, *finger_shares(wrist + along * 0.055, along, 0.092))
                body.parts[-1] = (*part[:4], weights, *part[5:])
    for side, bone in ((1, FORE_R), (-1, FORE_L)):
        flip = v(side, 1, 1)
        body.turned_on_lathe(LIGHT, bone, (wrist + along * 0.050) * flip, along * flip, ((0.078, -0.022), (0.094, -0.018), (0.101, -0.008), (0.101, 0.006), (0.094, 0.016), (0.070, 0.020)), closed=False)
    return body


if __name__ == "__main__":
    makers = {"puf": puf, "volt": volt}
    for name in sys.argv[1:] or makers:
        makers[name]().write()
