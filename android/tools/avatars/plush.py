"""The soft ones: Puf, a bear; Miri, a cat; Kit, a fox; Sage, an owl; Bo, a shaggy highland calf."""

import numpy as np

from body import *
from shapes import ball, box, chain, cut, egg, finer, join, length, limb, shade, slope, surface, turned, v

# All of them stand on the same bones, so they share every movement.
SHOULDER, ELBOW, WRIST = v(0.325, 0.925, 0.0), v(0.575, 0.730, 0.0), v(0.785, 0.545, 0.02)
ALONG = (WRIST - ELBOW) / length(WRIST - ELBOW)
HIP, ANKLE, NECK_Y = v(0.20, 0.36, 0.0), v(0.22, 0.12, 0.0), 1.03
# How finely a body is cut. Every layer of hair draws all of it again, so it is no finer than its pattern needs.
CELL = 0.0300


def near(d, a, b):
    """1 inside a distance of a, fading to 0 at b."""
    return 1 - ease(d, a, b)


def paw(q, r, fingers=1.0):
    """A mitten of three soft fingers and a thumb at the front."""
    palm = egg(turned(q, WRIST + ALONG * r * 0.82, z=np.degrees(np.arctan2(ALONG[0], -ALONG[1]))), v(0, 0, 0), v(r * 0.84, r * 1.05, r * 0.98))
    for dz in (-1, 0, 1):
        reach = 2.00 + 0.16 * (dz == 0)
        finger = limb(q, WRIST + ALONG * r * 1.0 + v(0, 0, dz * r * 0.52), WRIST + ALONG * r * reach * fingers + v(0, 0, dz * r * 0.84), r * 0.42, r * 0.36)
        palm = join(palm, finger, r * 0.12)
    thumb = limb(q, WRIST + ALONG * r * 0.35 + v(0, 0, r * 0.55), WRIST + ALONG * r * 0.98 + v(0, 0, r * 1.20), r * 0.40, r * 0.36)
    return join(palm, thumb, r * 0.30)


def wing(q, r):
    """A flat hand of three broad feathers."""
    palm = egg(turned(q, WRIST + ALONG * r * 0.7, z=np.degrees(np.arctan2(ALONG[0], -ALONG[1]))), v(0, 0, 0), v(r * 0.52, r * 1.15, r * 1.20))
    for dz, reach in ((-1, 1.75), (0, 2.15), (1, 1.95)):
        end = WRIST + ALONG * r * reach + v(0, 0, dz * r * 0.95)
        palm = join(palm, limb(q, WRIST + ALONG * r * 0.9 + v(0, 0, dz * r * 0.55), end, r * 0.44, r * 0.26), r * 0.16)
    return join(palm, limb(q, WRIST + v(0, 0, r * 0.7), WRIST + ALONG * r * 0.8 + v(0, 0, r * 1.45), r * 0.34, r * 0.24), r * 0.2)


def fingers_of(r):
    """Where the fingers of a hand this size begin, and how much of a point belongs to each: first, middle, thumb, outermost."""
    root, tip = WRIST + ALONG * r * 0.35 + v(0, 0, r * 0.55), WRIST + ALONG * r * 0.98 + v(0, 0, r * 1.20)
    thumb = lambda p: near(limb(p, root, tip, r * 0.40, r * 0.36), 0.0, 0.04) * ease(p[:, 2] - (p - WRIST) @ ALONG * 0.35, r * 0.55, r * 0.85)
    out = lambda p: ease((p - WRIST) @ ALONG, r * 0.95, r * 1.45) * (1 - thumb(p))
    first = lambda p: out(p) * ease(p[:, 2], r * 0.22, r * 0.40)
    outer = lambda p: out(p) * ease(-p[:, 2], r * 0.22, r * 0.40)
    middle = lambda p: out(p) * (1 - ease(np.abs(p[:, 2]), r * 0.22, r * 0.40))
    at = WRIST + ALONG * r * 1.05
    return (at + v(0, 0, r * 0.5), at, WRIST + ALONG * r * 0.4 + v(0, 0, r * 0.6), at - v(0, 0, r * 0.5)), (first, middle, thumb, outer)


def torso_of(chest=1.0, belly=1.0):
    return lambda q: join(egg(q, v(0, 0.70, -0.01), v(0.385 * chest, 0.46, 0.345 * chest)), egg(q, v(0, 0.50, 0.03), v(0.445 * belly, 0.345, 0.415 * belly)), 0.14)


def leg_of(r=1.0):
    def leg(q):
        foot = egg(q, v(0.232, 0.112, 0.085), v(0.170 * r, 0.114, 0.230))
        for dx in (-0.085, 0.0, 0.085):
            foot = join(foot, ball(q, v(0.238 + dx * r, 0.085, 0.265 - abs(dx) * 0.5), 0.062), 0.05)
        return join(limb(q, v(0.205, 0.36, 0.0), v(0.225, 0.13, 0.01), 0.185 * r, 0.160 * r), foot, 0.08)
    return leg


def no_ears(q):
    return np.full(len(q), 9.0)


class Skin:
    """What is known about each point while its coat is chosen: where it is, and how near the parts are."""

    def __init__(self, p, **d):
        self.p, self.q = p, mirrored(p)
        self.x, self.y, self.z = self.q[:, 0], p[:, 1], p[:, 2]
        self.__dict__.update(d)


def sew(name, *, head, muzzle, eye, mouth, coat, ears=no_ears, ear=(0.42, 1.86, -0.05), ear_tip=None, torso=torso_of(), leg=leg_of(),
        tail=None, tail_radii=None, arm=(0.142, 0.128, 0.122), hand=paw, hand_size=0.142, fur, second=None, skin=None, comb=None, arm_coat=None,
        lock=None, lock_at=(0, 2.0, 0.1), face=(1.45, 0.52), jaw_at=None, jaw=0.075, blocks=(1.48, -0.02, 1.58, 0.57), trunk=(0.82, 0.54, 0.40), hanging=(0.1, 0.92, 0.36), cell=CELL, low=v(-0.80, -0.06, -0.95), high=v(0.80, 2.30, 0.86)):
    """
    Cuts a plush body out of its shapes and fills in all that the app needs to know of it. [fur], [second] and [skin]
    say for a [Skin] how long its hair is, 0..1, how much of the second colour it has, or of the pale one (-), and where it is bare; [coat] is
    the character of the fur: length, how much it hangs, locks, curl, and how fine it may be drawn.
    """
    tail = [np.array(t, float) for t in (tail or ((0, 0.44, -0.36), (0, 0.44, -0.41), (0, 0.44, -0.45)))]
    tail_radii = tail_radii or (0.06, 0.105, 0.07)
    along_tail = np.linspace(0, len(tail) - 1, 4)
    tail_bones = [np.array([np.interp(t, range(len(tail)), [c[i] for c in tail]) for i in range(3)]) for t in along_tail]
    knuckles, shares = fingers_of(hand_size)
    joints = skeleton((0, 0.44, 0), (0, 0.78, 0), (0, NECK_Y + 0.02, -0.02), SHOULDER, ELBOW, WRIST, HIP, ANKLE, ear, tail_bones[0], knuckles, ear_tip, tail_bones[1:3], lock_at, hanging)
    tail_of = lambda p: chain(p, tail, tail_radii, 0.05)

    def whole(p):
        q = mirrored(p)
        trunk_ = join(torso(q), join(join(head(q), muzzle(q), 0.06), ears(q), 0.05), 0.08)
        return np.maximum(join(join(trunk_, leg(q), 0.09), tail_of(p), 0.05), 0.004 - p[:, 1])

    points, faces = surface(whole, low, high, cell)
    # The face is where people look: twice as fine there, and twice again around the mouth, which has to open.
    m = np.array(mouth[:3])
    points, faces = finer(points, faces, lambda p: (p[:, 2] > 0.25) & (length((p - v(0, (eye[1] + m[1]) / 2, 0.45)) / v(0.40, 0.33, 0.45)) < 1), whole)
    points, faces = finer(points, faces, lambda p: (p[:, 2] > 0.25) & (length((p[:, :2] - m[:2] + v(0, 0.03)) / (v(1.9, 1.7) * mouth[3])) < 1), whole)
    normals = slope(whole, points)
    normals /= length(normals)[:, None]
    q = mirrored(points)
    d_head, d_muzzle, d_torso, d_leg, d_tail, d_ear = head(q), muzzle(q), torso(q), leg(q), tail_of(points), ears(q)
    y = points[:, 1]

    # The bones: each part hands over to the next around its joint.
    w = np.zeros((len(points), BONES))
    up = ease(y, NECK_Y - 0.11, NECK_Y + 0.11)
    bend = 1.5 * up * (1 - up)
    legs = ease(np.minimum(d_torso, d_head) - d_leg, -0.02, 0.10) * (1 - ease(y, HIP[1] - 0.10, HIP[1] + 0.12))
    foot = near(y, ANKLE[1] - 0.02, ANKLE[1] + 0.10)
    toes = foot * ease(points[:, 2], 0.10, 0.22)
    tails = ease(np.minimum.reduce([d_torso, d_leg, d_head, d_ear]) - d_tail, -0.03, 0.06) * (points[:, 2] < -0.1)
    low_, high_ = ease(y, 0.42, 0.68), ease(y, 0.66, 0.95)
    rest = (1 - legs) * (1 - tails)
    trunk_ = (1 - up - bend * 0.5) * rest
    w[:, HIPS], w[:, SPINE], w[:, CHEST] = trunk_ * (1 - low_), trunk_ * low_ * (1 - high_), trunk_ * low_ * high_
    w[:, NECK], w[:, HEAD] = bend * rest, (up - bend * 0.5) * rest
    for side, l, t, e in ((points[:, 0] > 0, LEG_R, FOOT_R, TOES_R), (points[:, 0] <= 0, LEG_L, FOOT_L, TOES_L)):
        w[side, l] += (legs * (1 - foot))[side]
        w[side, t] += (legs * (foot - toes))[side]
        w[side, e] += (legs * toes)[side]
    far = np.zeros(len(points))
    best = np.full(len(points), 9.0)
    for i, (a, b) in enumerate(zip(tail, tail[1:])):
        h = np.clip(((points - a) @ (b - a)) / ((b - a) @ (b - a)), 0, 1)
        d = length(points - a - h[:, None] * (b - a))
        far = np.where(d < best, (i + h) / (len(tail) - 1), far)
        best = np.minimum(best, d)
    one, two = ease(far, 0.20, 0.46), ease(far, 0.53, 0.80)
    w[:, TAIL], w[:, TAIL_MIDDLE], w[:, TAIL_END] = tails * (1 - one), tails * one * (1 - two), tails * one * two
    ear_share = ease(join(d_head, d_muzzle, 0.07) - d_ear, -0.02, 0.07) * (y > ear[1] - 0.45) * (y > NECK_Y + 0.2) if ears is not no_ears else np.zeros(len(points))
    a, b = np.array(ear, float), np.array(ear if ear_tip is None else ear_tip, float)
    bent = ease(((q - a) @ (b - a)) / max((b - a) @ (b - a), 1e-9), 0.55, 1.45) if ear_tip is not None else np.zeros(len(points))
    for side, bone, tip in ((points[:, 0] > 0, EAR_R, EAR_TIP_R), (points[:, 0] <= 0, EAR_L, EAR_TIP_L)):
        w[side, bone] = (w[:, HEAD] * ear_share * (1 - bent))[side]
        w[side, tip] = (w[:, HEAD] * ear_share * bent)[side]
    w[:, HEAD] *= 1 - ear_share
    if lock is not None:
        share = np.clip(lock(points), 0, 1)
        w[:, LOCK] = w[:, HEAD] * share
        w[:, HEAD] *= 1 - share

    about = Skin(points, head=d_head, muzzle=d_muzzle, torso=d_torso, leg=d_leg, tail=d_tail, far=far, tails=tails, ear=d_ear, ears=ear_share, bent=bent, legs=legs, on_head=up,
                 pads=near(y, 0.03, 0.09) * legs, face=near(length((points - v(0, *face)) / v(0.50, 0.36, 0.42)), 0.45, 1.10), eye=length(q - np.array(eye[:3])))
    hair = fur(about) * (1 - 0.8 * about.pads) * (1 - 0.70 * near(about.eye, eye[3], eye[3] * 2.1))
    hair = np.clip(hair, 0.05, 1)
    # The fur of the head grows away from the nose, along the tail, and elsewhere down.
    lie = np.tile(v(0, -1, 0.05), (len(points), 1))
    away = points - v(0, m[1] + 0.13, 0.70)
    lie = lie * (1 - up)[:, None] + away / length(away)[:, None] * up[:, None] * 0.8
    tail_way = np.stack([np.interp(far * (len(tail) - 1), range(len(tail)), np.gradient(np.array(tail), axis=0)[:, i]) for i in range(3)], -1)
    lie = lie * (1 - tails)[:, None] + tail_way / np.maximum(length(tail_way), 1e-6)[:, None] * tails[:, None]
    if comb is not None:
        lie = comb(about, lie)
    jy, jz = jaw_at or (m[1] - 0.043, 0.58)
    jaws = near(length((points - v(0, jy, jz)) / v(0.26, 0.15, 0.32)), 0.35, 1.0) * ease(-y, -m[1] - 0.007, -m[1] + 0.053)
    facts = [*eye, *mouth, jaw, 0.60, 1.10, NECK_Y, *blocks, *trunk, 0.13, 0.135, 1, *coat]
    body = Body(name, joints, facts)
    colour = np.clip(second(about), -1, 1) if second else 0.0
    body.add(FUR, points, faces, normals, w, lie, hair, colour, shade(whole, points, normals), np.clip(skin(about), 0, 1) if skin else 0.0, jaw=jaws)

    sleeve = lambda q: join(join(limb(q, SHOULDER, ELBOW, arm[0], arm[1]), limb(q, ELBOW, WRIST, arm[1], arm[2]), 0.05), hand(q, hand_size), 0.08)
    points, faces = surface(sleeve, v(0.14, 0.20, -0.24), v(1.12, 1.12, 0.30), cell * (0.80 if hand is paw else 0.75))
    normals = slope(sleeve, points)
    normals /= length(normals)[:, None]
    a, b, c = SHOULDER, ELBOW, WRIST
    fore = ease(((points - a) @ (b - a)) / ((b - a) @ (b - a)), 0.62, 1.38)
    palm = ease(((points - b) @ (c - b)) / ((c - b) @ (c - b)), 0.72, 1.22)
    # From the shoulder, 0, to the finger tips, 1.
    reach = np.clip(((points - a) @ ALONG) / 0.90, 0, 1)
    hair, colour = (0.95 - 0.42 * ease((points - WRIST) @ ALONG, -0.05, 0.12), 0.0) if arm_coat is None else arm_coat(points, reach)
    # Short on the fingers, or they would be one mitten.
    hair = hair * (1 - 0.45 * ease((points - WRIST) @ ALONG, hand_size * 0.7, hand_size * 1.35))
    for side in (1, -1):
        flip = v(side, 1, 1)
        w = np.zeros((len(points), BONES))
        u, f, h = (UPPER_R, FORE_R, HAND_R) if side > 0 else (UPPER_L, FORE_L, HAND_L)
        w[:, u], w[:, f], w[:, h] = 1 - fore, fore * (1 - palm), fore * palm
        in_hand(w, points * flip, *shares)
        body.add(FUR, points * flip, faces[:, ::side], normals * flip, w, np.tile(ALONG * flip, (len(points), 1)), hair, colour, shade(sleeve, points, normals))
    return body


def front_of(f, x, y, low=0.0, high=0.95):
    """How far forward the surface of f is at x, y."""
    a, b = low, high
    for _ in range(40):
        c = (a + b) / 2
        a, b = (c, b) if f(v(abs(x), y, c)[None])[0] < 0 else (a, c)
    return a


def eye_in(head, x, y, r):
    """An eye set into the head so that about a third of the ball shows."""
    return x, y, front_of(head, x, y) - 0.66 * r, r


def puf():
    """A plush cub: a big round head with a muzzle that stands out of it, a pear of a body, short legs."""
    head = lambda q: join(join(egg(q, v(0, 1.53, -0.02), v(0.635, 0.545, 0.545)), egg(q, v(0.235, 1.33, 0.13), v(0.36, 0.29, 0.36)), 0.18), egg(q, v(0, 1.68, 0.10), v(0.46, 0.34, 0.42)), 0.15)
    muzzle = lambda q: join(egg(q, v(0, 1.322, 0.520), v(0.215, 0.150, 0.165)), egg(q, v(0.074, 1.305, 0.600), v(0.122, 0.102, 0.108)), 0.06)
    frame = lambda q: turned(q, v(0.468, 1.930, -0.06), y=16, z=-36)
    ears = lambda q: cut(egg(frame(q), v(0, 0, 0), v(0.185, 0.190, 0.085)), egg(frame(q), v(0, -0.01, 0.100), v(0.115, 0.120, 0.060)), 0.05)
    inner = lambda s: near(egg(frame(s.q), v(0, -0.01, 0.08), v(0.125, 0.130, 0.08)), -0.02, 0.035) * (s.y > 1.6)
    belly = lambda s: near(egg(s.p, v(0, 0.55, 0.40), v(0.30, 0.31, 0.22)), -0.04, 0.09)
    snout = lambda s: near(s.muzzle, 0.0, 0.085)
    body = sew(
        "puf", head=head, muzzle=muzzle, eye=eye_in(head, 0.236, 1.490, 0.112), mouth=(0.0, 1.262, 0.68, 0.088), ears=ears, ear_tip=(0.52, 2.0, -0.06),
        coat=(0.125, 0.14, 0.9, 0.8, 7.0),
        fur=lambda s: 1.0 - 0.38 * s.face - 0.40 * snout(s) - 0.30 * s.ears - 0.40 * inner(s),
        second=lambda s: inner(s) - np.maximum(snout(s), belly(s)) * (1 - inner(s)),
    )
    z = front_of(lambda q: muzzle(q), 0, 1.392)
    nose = lambda p: join(egg(p, v(0, 1.394, z + 0.004), v(0.072, 0.044, 0.044)), egg(p, v(0, 1.368, z + 0.010), v(0.038, 0.038, 0.034)), 0.03)
    body.solid(NOSE, HEAD, nose, v(-0.12, 1.28, z - 0.08), v(0.12, 1.48, z + 0.09), 0.0085)
    return body


def miri():
    """A cat: a wide head with pointed ears, whiskers, a striped coat, a long tail that says what she thinks, and a knitted scarf."""
    head = lambda q: join(join(egg(q, v(0, 1.52, -0.02), v(0.610, 0.475, 0.510)), egg(q, v(0.255, 1.36, 0.12), v(0.330, 0.240, 0.330)), 0.16), egg(q, v(0, 1.62, 0.10), v(0.45, 0.33, 0.40)), 0.14)
    muzzle = lambda q: join(egg(q, v(0.074, 1.330, 0.515), v(0.118, 0.094, 0.118)), egg(q, v(0, 1.270, 0.480), v(0.110, 0.080, 0.110)), 0.06)
    frame = lambda q: turned(q, v(0.395, 1.840, -0.02), y=20, z=-20)
    flat = v(1.0, 1.0, 2.1)
    ears = lambda q: cut(limb(frame(q) * flat, v(0, 0.02, 0), v(0.030, 0.315, 0), 0.185, 0.030) * 0.72, limb(frame(q) * flat, v(0, 0.02, 0.175), v(0.030, 0.270, 0.10), 0.125, 0.012) * 0.72, 0.03)
    inner = lambda s: near(limb(frame(s.q) * flat, v(0, 0.03, 0.16), v(0.03, 0.25, 0.10), 0.115, 0.015) * 0.72, -0.01, 0.022) * (s.y > 1.72)
    tail = ((0, 0.42, -0.34), (0.10, 0.34, -0.52), (0.34, 0.34, -0.66), (0.56, 0.52, -0.66), (0.62, 0.80, -0.58), (0.56, 1.06, -0.54))

    def stripes(s):
        # Three on the brow, two on each cheek, bands along the back and the tail; the face in front stays clear.
        brow = near(np.abs(s.x - 0.105 * np.round(s.x / 0.105).clip(0, 1)) / (0.012 + 0.10 * np.clip(s.y - 1.66, 0, 1)), 0.7, 1.3) * ease(s.y, 1.66, 1.74) * (s.z > -0.1)
        cheek = near(np.abs(np.sin((s.y - 0.25 * s.x) * 26.0)) / 0.45, 0.6, 1.3) * ease(s.x, 0.44, 0.54) * near(np.abs(s.y - 1.40), 0.10, 0.17) * s.on_head
        back = near(np.abs(np.sin(s.y * 19.0 + 0.5)) / 0.42, 0.6, 1.3) * (1 - s.on_head) * ease(np.abs(s.x) * 1.2 - s.z, 0.20, 0.36) * (1 - s.tails) * (1 - s.legs)
        rings = near(np.abs(np.sin(s.far * 19.0)) / 0.5, 0.6, 1.3) * s.tails
        return np.clip(np.maximum.reduce([brow, cheek, back, np.maximum(rings, ease(s.far, 0.86, 0.94) * s.tails)]), 0, 1)

    pale = lambda s: np.maximum(near(s.muzzle, 0.0, 0.07), near(egg(s.p, v(0, 0.62, 0.38), v(0.25, 0.36, 0.22)), -0.04, 0.09)) * (1 - s.tails)
    under = lambda s: near(np.abs(s.y - 0.975), 0.07, 0.13)
    body = sew(
        "miri", head=head, muzzle=muzzle, eye=eye_in(head, 0.232, 1.505, 0.130), mouth=(0.0, 1.268, 0.60, 0.072), ears=ears, ear=(0.395, 1.83, -0.02), ear_tip=(0.47, 2.00, -0.02),
        torso=torso_of(0.95, 0.94), tail=tail, tail_radii=(0.062, 0.070, 0.074, 0.076, 0.074, 0.060), leg=leg_of(0.92), arm=(0.132, 0.118, 0.112), hand_size=0.134,
        coat=(0.100, 0.14, 0.8, 0.5, 7.5), blocks=(1.47, -0.02, 1.53, 0.52),
        fur=lambda s: np.maximum(1.0 - 0.40 * s.face - 0.45 * near(s.muzzle, 0.0, 0.07) - 0.45 * s.ears - 0.25 * inner(s) + 0.1 * s.tails, 0.1) * (1 - 0.7 * under(s)),
        second=lambda s: (stripes(s) - pale(s) * (1 - stripes(s))) * (1 - inner(s)), skin=inner,
        arm_coat=lambda p, t: (0.92 - 0.42 * ease(t, 0.60, 0.80), near(np.abs(np.sin(t * 17.0)) / 0.42, 0.6, 1.3) * (1 - ease(t, 0.58, 0.64)) * ease(t, 0.15, 0.25) - ease(t, 0.66, 0.74)),
        cell=0.0265, low=v(-0.80, -0.06, -0.86), high=v(0.82, 2.36, 0.78),
    )
    z = front_of(muzzle, 0, 1.372, high=0.9)
    nose = lambda p: join(egg(p, v(0, 1.392, z + 0.004), v(0.046, 0.026, 0.030)), egg(p, v(0, 1.374, z + 0.006), v(0.022, 0.024, 0.022)), 0.02)
    body.solid(NOSE, HEAD, nose, v(-0.08, 1.32, z - 0.07), v(0.08, 1.44, z + 0.07), 0.0065)
    for side in (1, -1):
        for dy, droop, x in ((0.022, 0.05, 0.50), (-0.002, -0.01, 0.52), (-0.026, -0.07, 0.48)):
            root = v(side * 0.115, 1.335 + dy, 0.590)
            body.tube(WHISKER, HEAD, (root, root + v(side * 0.17, droop * 0.55 + 0.012, 0.05), root + v(side * (x - 0.12), droop, -0.03)), (0.0042, 0.0032, 0.0010), around=5)
    scarf(body, 0.985, 0.345, 0.310, 0.084)
    return body


def scarf(body, y, wide, deep, r):
    """A scarf in rib knit, once around the neck, with its two ends hanging in front."""
    def round_(p):
        t = np.arctan2(p[:, 2] / deep, p[:, 0] / wide)
        ring = np.stack([np.cos(t) * wide, np.full(len(p), y) + 0.018 * np.sin(t * 2 + 0.6) - 0.030 * np.clip(np.sin(t), 0, 1), np.sin(t) * deep], -1)
        d = p - ring
        out = np.cos(t) * d[:, 0] + np.sin(t) * d[:, 2]
        about = np.arctan2(d[:, 1], out)
        return np.sqrt(out ** 2 + (d[:, 1] / 1.12) ** 2) - r - 0.0085 * np.cos(about * 9 + t * 2.0) - 0.0025 * np.cos(t * 92)

    low, high = v(-wide - r - 0.05, y - r * 1.5 - 0.05, -deep - r - 0.05), v(wide + r + 0.05, y + r * 1.5 + 0.05, deep + r + 0.05)
    points, faces = surface(round_, low, high, 0.0155)
    normals = slope(round_, points)
    normals /= length(normals)[:, None]
    w = np.zeros((len(points), BONES))
    w[:, NECK], w[:, CHEST] = 0.35, 0.65
    body.add(WOOL, points, faces, normals, w, second=0.0, open_=shade(round_, points, normals) * 0.55 + 0.45 * (0.5 + 0.5 * np.clip(normals[:, 1] * 0.4 + 0.8, 0, 1)))
    for side, bone, top, end in ((1, HANGING_R, v(0.095, y - 0.05, deep + 0.075), v(0.165, y - 0.43, deep + 0.155)), (-1, HANGING_L, v(-0.03, y - 0.05, deep + 0.090), v(-0.085, y - 0.33, deep + 0.160))):
        way = (end - top) / length(end - top)
        across = np.cross(way, v(0, 0, 1))
        across /= length(across)
        out = np.cross(across, way)

        def strip(p):
            q = np.stack([(p - top) @ across, (p - top) @ way, (p - top) @ out], -1)
            half = length(end - top) / 2
            return box(q, v(0, half, 0), v(0.078, half, 0.027), 0.026) - 0.0065 * np.cos(q[:, 0] * 2 * np.pi / 0.032) * (np.abs(q[:, 0]) < 0.075) - 0.0015 * np.cos(q[:, 1] * 170)

        mid, reach = (top + end) / 2, length(end - top) / 2 + 0.12
        points, faces = surface(strip, mid - reach, mid + reach, 0.0135)
        normals = slope(strip, points)
        normals /= length(normals)[:, None]
        t = (points - top) @ way / length(end - top)
        w = np.zeros((len(points), BONES))
        w[:, bone] = ease(t, -0.05, 0.35)
        w[:, CHEST] = 1 - w[:, bone]
        body.add(WOOL, points, faces, normals, w, second=np.maximum(near(np.abs(t - 0.84), 0.030, 0.045), near(np.abs(t - 0.70), 0.030, 0.045)), open_=0.92)
        for k in np.linspace(-0.062, 0.062, 6):
            root = end + across * k - way * 0.01
            body.tube(WOOL, bone, (root, root + way * 0.035 + out * 0.004, root + way * 0.066), (0.0105, 0.0100, 0.0070), around=8)
    knot = lambda p: egg(p, v(0.030, y - 0.045, deep + 0.092), v(0.088, 0.072, 0.052)) - 0.006 * np.cos((p[:, 0] + p[:, 1] * 0.4) * 190)
    body.solid(WOOL, CHEST, knot, v(-0.11, y - 0.17, deep - 0.01), v(0.17, y + 0.08, deep + 0.20), 0.0145)


def kit():
    """A fox: a narrow snout, cheeks that end in points, large ears, a brush of a tail as big as he is, dark socks and a neckerchief."""
    ruff = lambda q: limb(q, v(0.36, 1.37, 0.06), v(0.640, 1.275, 0.01), 0.200, 0.035)
    head = lambda q: join(join(egg(q, v(0, 1.53, -0.03), v(0.570, 0.480, 0.500)), ruff(q), 0.16), egg(q, v(0, 1.63, 0.08), v(0.42, 0.32, 0.40)), 0.14)
    muzzle = lambda q: join(limb(q, v(0, 1.365, 0.38), v(0, 1.322, 0.655), 0.172, 0.078), egg(q, v(0.045, 1.305, 0.600), v(0.080, 0.070, 0.095)), 0.08)
    frame = lambda q: turned(q, v(0.345, 1.850, -0.02), y=22, z=-17)
    flat = v(1.0, 1.0, 2.1)
    ears = lambda q: cut(limb(frame(q) * flat, v(0, 0.0, 0), v(0.030, 0.400, 0), 0.190, 0.028) * 0.72, limb(frame(q) * flat, v(0, 0.01, 0.18), v(0.030, 0.340, 0.10), 0.130, 0.012) * 0.72, 0.03)
    inner = lambda s: near(limb(frame(s.q) * flat, v(0, 0.02, 0.16), v(0.03, 0.32, 0.10), 0.120, 0.014) * 0.72, -0.01, 0.022) * (s.y > 1.74)
    tail = ((0, 0.42, -0.32), (0.10, 0.36, -0.50), (0.34, 0.40, -0.66), (0.60, 0.62, -0.68), (0.76, 0.94, -0.60), (0.74, 1.26, -0.54))
    mask = lambda s: near(s.y - 0.22 * np.maximum(s.x - 0.12, 0) - 1.335, 0.0, 0.06) * s.on_head * ease(s.z, -0.15, 0.05)
    chest = lambda s: near(egg(s.p, v(0, 0.66, 0.36), v(0.24, 0.42, 0.24)), -0.04, 0.08) * (1 - s.tails) * (1 - s.on_head)
    cloth = lambda s: near(np.abs(s.y - 0.97), 0.07, 0.14)

    def colour(s):
        dark = np.maximum(s.ears * ease(s.bent, 0.35, 0.75) * (1 - inner(s)), near(s.y, 0.16, 0.27) * ease(s.legs, 0.2, 0.6))
        light = np.maximum.reduce([mask(s) * (1 - s.ears), chest(s) * (1 - s.legs), ease(s.far + 0.03 * np.sin(s.p[:, 0] * 60 + s.y * 40), 0.70, 0.80) * s.tails, inner(s)])
        return dark - light * (1 - dark)

    body = sew(
        "kit", head=head, muzzle=muzzle, eye=eye_in(head, 0.222, 1.515, 0.122), mouth=(0.0, 1.262, 0.66, 0.066), ears=ears, ear=(0.345, 1.84, -0.02), ear_tip=(0.43, 2.05, -0.02),
        torso=torso_of(0.94, 0.93), tail=tail, tail_radii=(0.060, 0.085, 0.140, 0.185, 0.170, 0.035), leg=leg_of(0.92), arm=(0.132, 0.118, 0.110), hand_size=0.134,
        coat=(0.150, 0.18, 1.0, 0.9, 7.0), blocks=(1.47, -0.03, 1.54, 0.50), jaw_at=(1.225, 0.60),
        fur=lambda s: np.maximum(0.72 - 0.34 * s.face - 0.34 * near(s.muzzle, 0.0, 0.07) - 0.20 * s.ears + 0.28 * ease(s.far, 0.10, 0.35) * s.tails + 0.28 * near(ruff(s.q), 0.0, 0.05) * s.on_head + 0.25 * chest(s), 0.08) * (1 - 0.75 * cloth(s)),
        second=colour, arm_coat=lambda p, t: (0.66 - 0.28 * ease(t, 0.60, 0.80), ease(t + 0.02 * np.sin(p[:, 2] * 50), 0.44, 0.56)),
        cell=0.0280, low=v(-0.84, -0.06, -0.98), high=v(1.02, 2.42, 0.80),
    )
    z = front_of(muzzle, 0, 1.345, high=0.95)
    nose = lambda p: join(egg(p, v(0, 1.368, z - 0.006), v(0.058, 0.040, 0.044)), egg(p, v(0, 1.344, z + 0.004), v(0.028, 0.030, 0.026)), 0.03)
    body.solid(NOSE, HEAD, nose, v(-0.09, 1.28, z - 0.09), v(0.09, 1.44, z + 0.07), 0.0075)
    neckerchief(body, torso_of(0.94, 0.93), 0.955)
    return body


def neckerchief(body, torso, y, wide=0.362, deep=0.345, pattern=None):
    """A cloth folded to a triangle and tied at the neck: a roll around it, the point of it on the chest, and a knot with two ends."""

    def roll(p):
        t = np.arctan2(p[:, 2] / deep, p[:, 0] / wide)
        ring = np.stack([np.cos(t) * wide, y + 0.030 - 0.055 * np.clip(np.sin(t), 0, 1), np.sin(t) * deep], -1)
        d = p - ring
        out = np.cos(t) * d[:, 0] + np.sin(t) * d[:, 2]
        about = np.arctan2(d[:, 1], out)
        return np.sqrt(out ** 2 + (d[:, 1] / 1.25) ** 2) - 0.052 - 0.0060 * np.cos(about * 3 + t * 5.0) - 0.003 * np.cos(about * 5 - t * 9)

    low, high = v(-0.42, y - 0.14, -0.40), v(0.42, y + 0.12, 0.40)
    w = np.zeros((1, BONES))
    w[0, NECK], w[0, CHEST] = 0.3, 0.7
    hem = lambda p: near(np.abs(p[:, 1] - (y - 0.345) - np.abs(p[:, 0]) * 1.02 - 0.050), 0.008, 0.026)
    print_ = hem if pattern is None else lambda p: np.maximum(hem(p), pattern(p))
    for f, a, b, cell, band in (
        (roll, low, high, 0.0150, None),
        (lambda p: np.maximum(np.maximum(np.abs(torso(mirrored(p)) - 0.120 - 0.012 * np.cos(p[:, 0] * 26 + 0.6) * ease(y - p[:, 1], 0.02, 0.16)) - 0.0115, (y - 0.345) + np.abs(p[:, 0]) * 1.02 - p[:, 1]), np.maximum(p[:, 1] - y - 0.02, 0.05 - p[:, 2])), v(-0.42, y - 0.42, 0.0), v(0.42, y + 0.06, 0.62), 0.0125, print_),
        (lambda p: egg(p, v(0.0, y - 0.030, deep + 0.055), v(0.050, 0.044, 0.040)) - 0.003 * np.cos(p[:, 0] * 190), v(-0.09, y - 0.11, deep - 0.02), v(0.09, y + 0.05, deep + 0.13), 0.0110, None),
    ):
        points, faces = surface(f, a, b, cell)
        normals = slope(f, points)
        normals /= np.maximum(length(normals), 1e-9)[:, None]
        body.add(CLOTH, points, faces, normals, np.repeat(w, len(points), 0), second=band(points) if band else 0.0, open_=0.35 + 0.65 * shade(lambda p: np.minimum(torso(mirrored(p)), f(p)), points, normals))
    for side, bone in ((1, HANGING_R), (-1, HANGING_L)):
        top = v(side * 0.030, y - 0.035, deep + 0.070)
        body.tube(CLOTH, bone, (top, top + v(side * 0.065, -0.025, 0.050), top + v(side * 0.115, -0.080, 0.085), top + v(side * 0.140, -0.140, 0.095)), (0.018, 0.034, 0.036, 0.006), around=14, flat=0.5, open_=0.9)


def scales(x, y, size):
    """Rows of feathers that lie over one another like tiles, each with a darker edge."""
    row = np.floor(y / size)
    u = (x / size + 0.5 * (row % 2)) % 1.0 - 0.5
    t = y / size - row
    return near(np.abs(length(np.stack([u * 1.15, t - 0.92], -1)) - 0.62), 0.05, 0.16) * near(t, 0.55, 0.8)


def claws(body):
    """Two feet of three toes each."""
    for side, foot, toes in ((1, FOOT_R, TOES_R), (-1, FOOT_L, TOES_L)):
        for turn in (-0.55, 0.0, 0.55):
            way = v(np.sin(turn + 0.12 * side), 0, np.cos(turn + 0.12 * side))
            a = v(side * 0.185, 0.055, 0.02)
            t = body.tube(HORN, toes, (a, a + way * 0.10 + v(0, 0.012, 0), a + way * 0.20, a + way * 0.255 + v(0, -0.036, 0)), (0.046, 0.046, 0.040, 0.008), around=16)
            part = body.parts[-1]
            w = part[4].copy()
            share = ease(part[1][:, 2], 0.06, 0.14)
            w[:, toes], w[:, foot] = share, 1 - share
            body.parts[-1] = (*part[:4], w, part[5], part[6], 0.9 * ease((part[1] - a) @ way, 0.17, 0.24), *part[8:])
        body.tube(HORN, foot, (v(side * 0.180, 0.18, 0.0), v(side * 0.184, 0.11, 0.01), v(side * 0.186, 0.052, 0.01), v(side * 0.187, 0.045, -0.08)), (0.046, 0.044, 0.048, 0.010), around=16)


def sage():
    """An owl: no neck to speak of, a pale face around large eyes, a beak, feathers instead of fur and fingers, round glasses and a bow tie."""
    head = lambda q: join(egg(q, v(0, 1.50, -0.01), v(0.575, 0.500, 0.500)), egg(q, v(0, 1.30, 0.03), v(0.50, 0.34, 0.45)), 0.16)
    disc = lambda q: egg(q, v(0.205, 1.490, 0.400), v(0.235, 0.250, 0.120))
    muzzle = lambda q: join(disc(q), egg(q, v(0, 1.40, 0.46), v(0.10, 0.14, 0.08)), 0.07)
    frame = lambda q: turned(q, v(0.330, 1.870, 0.02), y=10, z=-34)
    ears = lambda q: limb(frame(q) * v(1, 1, 1.5), v(0, 0, 0), v(0.02, 0.240, -0.02), 0.120, 0.016) * 0.8
    torso = lambda q: join(egg(q, v(0, 0.74, -0.01), v(0.430, 0.48, 0.380)), egg(q, v(0, 0.50, 0.03), v(0.430, 0.330, 0.400)), 0.16)

    def leg(q):
        return limb(q, v(0.175, 0.34, 0.0), v(0.180, 0.17, 0.0), 0.165, 0.110)

    belly = lambda s: near(egg(s.p, v(0, 0.62, 0.36), v(0.30, 0.42, 0.24)), -0.05, 0.07)
    face_ = lambda s: near(s.muzzle, 0.005, 0.045)
    edge = lambda s: near(np.abs(s.muzzle - 0.060), 0.008, 0.030) * s.on_head * ease(s.z, 0.1, 0.25)
    tail = ((0, 0.46, -0.30), (0, 0.34, -0.46), (0, 0.24, -0.60))

    def colour(s):
        a = np.arctan2(s.p[:, 0], s.p[:, 2])
        tiles = scales(a * 0.42, s.y, 0.115) * (1 - s.on_head) * (1 - s.legs)
        dark = np.maximum.reduce([0.75 * tiles * (1 - 0.35 * belly(s)), edge(s) * 0.9, s.ears * ease(s.bent, 0.2, 0.7), near(length((s.q - v(0, 1.80, 0.38)) * v(1.5, 0.7, 1)), 0.07, 0.15)])
        light = np.maximum.reduce([face_(s), belly(s) * (1 - tiles), s.legs * 0.8])
        return dark - light * (1 - dark)

    body = sew(
        "sage", head=head, muzzle=muzzle, eye=eye_in(lambda q: np.minimum(head(q), muzzle(q)), 0.205, 1.500, 0.150), mouth=(0.0, 1.318, 0.56, 0.036), ears=ears, ear=(0.330, 1.86, 0.02), ear_tip=(0.42, 1.99, 0.0),
        torso=torso, tail=tail, tail_radii=(0.12, 0.10, 0.045), leg=leg, arm=(0.125, 0.110, 0.100), hand=wing, hand_size=0.140, jaw=0.034, face=(1.49, 0.50), jaw_at=(1.27, 0.55),
        coat=(0.082, 0.16, 1.5, 0.15, 5.0), blocks=(1.44, 0.0, 1.50, 0.50), trunk=(0.84, 0.54, 0.41),
        fur=lambda s: 0.95 - 0.55 * face_(s) - 0.10 * s.ears + 0.05 * s.tails, second=colour,
        arm_coat=lambda p, t: (0.90 - 0.30 * ease(t, 0.7, 1.0), 0.8 * scales(p[:, 2] + 0.03, -t * 0.9, 0.095) + 0.6 * ease(t, 0.86, 1.0)),
        cell=0.0255, low=v(-0.72, -0.06, -0.80), high=v(0.72, 2.30, 0.76),
    )
    f = lambda q: np.minimum(head(q), muzzle(q))
    top = front_of(f, 0, 1.40)
    body.tube(HORN, HEAD, (v(0, 1.445, top - 0.035), v(0, 1.405, top + 0.040), v(0, 1.345, top + 0.078), v(0, 1.285, top + 0.052)), (0.022, 0.054, 0.042, 0.004), around=28, second=0.0)
    lower = lambda p: egg(p, v(0, 1.312, top + 0.022), v(0.040, 0.028, 0.056))
    body.solid(HORN, HEAD, lower, v(-0.06, 1.26, top - 0.08), v(0.06, 1.35, top + 0.09), 0.0085, jaw=1.0, second=0.35)
    spectacles(body, f, 0.205, 1.500, 0.172)
    claws(body)
    bow(body, torso, 0.985)
    return body


def spectacles(body, face, x, y, r):
    """Two round rims of brass with real glass, a bridge, and sides that go back past the eyes."""
    z = front_of(face, x, y) + 0.085
    for side in (1, -1):
        out = v(side * 0.20, -0.04, 1.0)
        at = v(side * x, y, z)
        ring = [(r + 0.0125 * np.cos(a), 0.0125 * np.sin(a)) for a in np.linspace(0, 2 * np.pi, 13)]
        body.turned_on_lathe(BRASS, HEAD, at, out, ring, around=72, closed=False)
        body.turned_on_lathe(GLASS, HEAD, at, out, [(r * k, 0.030 * (1 - k * k)) for k in np.linspace(0.985, 0.03, 9)], around=48)
        n = out / length(out)
        edge = at + np.cross(v(0, 1, 0), n) / length(np.cross(v(0, 1, 0), n)) * side * r
        body.tube(BRASS, HEAD, (edge, edge + v(side * 0.045, 0.012, -0.03), edge + v(side * 0.105, 0.015, -0.16), edge + v(side * 0.120, 0.0, -0.36)), (0.011, 0.010, 0.009, 0.008), around=10)
    a = x - r
    body.tube(BRASS, HEAD, (v(-a * 1.02, y + 0.030, z + 0.012), v(-a * 0.4, y + 0.056, z + 0.030), v(a * 0.4, y + 0.056, z + 0.030), v(a * 1.02, y + 0.030, z + 0.012)), (0.010, 0.010, 0.010, 0.010), around=10)


def bow(body, torso, y):
    """A bow tie, a little full of itself."""
    z = front_of(torso, 0, y) + 0.085
    knot = lambda p: box(p, v(0, y, z + 0.022), v(0.036, 0.042, 0.034), 0.026)
    body.solid(CLOTH, CHEST, knot, v(-0.07, y - 0.08, z - 0.05), v(0.07, y + 0.08, z + 0.09), 0.0105)
    for side, bone in ((1, HANGING_R), (-1, HANGING_L)):
        def half(p):
            q = turned(p * v(side, 1, 1), v(0.0, y, z), y=14)
            spread = np.clip(q[:, 0] / 0.185, 0, 1)
            tall, thick = 0.028 + 0.072 * spread ** 0.8, 0.022 + 0.026 * np.sin(spread * np.pi * 0.85)
            folds = 0.006 * np.cos(q[:, 1] / tall * 7.0) * (1 - spread)
            return np.maximum(np.maximum(length(np.stack([np.maximum(np.abs(q[:, 1]) - tall + thick, 0), q[:, 2]], -1)) - thick - folds, q[:, 0] - 0.185), -q[:, 0]) * 0.8 - 0.006

        low, high = v(-0.03, y - 0.15, z - 0.12), v(0.25, y + 0.15, z + 0.10)
        if side < 0:
            low, high = v(-high[0], low[1], low[2]), v(-low[0], high[1], high[2])
        body.solid(CLOTH, bone, half, low, high, 0.0115, second=0.0)
        part = body.parts[-1]
        p = part[1]
        dots = near(length(np.stack([(np.abs(p[:, 0]) / 0.080 + 0.05) % 1 - 0.5, ((p[:, 1] - y) / 0.090 + 0.5 * (np.floor(np.abs(p[:, 0]) / 0.080 + 0.05) % 2)) % 1 - 0.5], -1)), 0.17, 0.27)
        body.parts[-1] = (*part[:7], dots, *part[8:])


def bo():
    """A highland calf: a broad bare muzzle, small horns, ears that stick out sideways, and hair that hangs to his knees and into his eyes."""
    head = lambda q: join(join(egg(q, v(0, 1.55, -0.03), v(0.545, 0.500, 0.500)), egg(q, v(0.20, 1.36, 0.12), v(0.320, 0.260, 0.340)), 0.18), egg(q, v(0, 1.90, 0.08), v(0.27, 0.15, 0.26)), 0.16)
    muzzle = lambda q: join(egg(q, v(0, 1.305, 0.485), v(0.262, 0.168, 0.205)), egg(q, v(0.105, 1.330, 0.560), v(0.150, 0.120, 0.130)), 0.08)
    frame = lambda q: turned(q, v(0.47, 1.715, -0.05), y=8, z=-104)
    flat = v(1.0, 1.0, 1.9)
    ears = lambda q: cut(chain(frame(q) * flat, (v(0, 0, 0), v(0.0, 0.17, 0), v(0.02, 0.33, 0)), (0.070, 0.118, 0.035), 0.03) * 0.75, limb(frame(q) * flat, v(0, 0.07, 0.13), v(0.01, 0.24, 0.10), 0.075, 0.030) * 0.75, 0.03)
    inner = lambda s: near(limb(frame(s.q) * flat, v(0, 0.08, 0.11), v(0.01, 0.23, 0.09), 0.068, 0.028) * 0.75, -0.01, 0.02) * (s.x > 0.5)
    bare = lambda s: near(s.muzzle, 0.0, 0.055) * ease(s.z, 0.42, 0.52)
    crown = lambda s: ease(s.y, 1.72, 1.84) * s.on_head * (1 - s.ears)
    tail = ((0, 0.52, -0.33), (0.03, 0.46, -0.50), (0.05, 0.30, -0.56), (0.06, 0.15, -0.55))
    under = lambda s: near(np.abs(s.y - 0.985), 0.03, 0.08)

    def lie(s, lie):
        # From a whorl on top the fringe falls forward over the brow, and the rest of the coat straight down.
        c = crown(s)
        over = np.stack([s.p[:, 0] * 0.55, np.full(len(s.y), -0.55), np.where(s.z > -0.10, 1.0, -0.6)], -1)
        over /= length(over)[:, None]
        down = np.stack([s.p[:, 0] * 0.25, np.full(len(s.y), -1.0), s.z * 0.15], -1)
        side = s.on_head * (1 - c) * ease(s.x, 0.30, 0.44) * (1 - s.ears)
        lie = lie * (1 - side)[:, None] + down * side[:, None]
        out = np.stack([np.sign(s.p[:, 0]) * 0.8, np.full(len(s.y), -0.7), np.zeros(len(s.y))], -1)
        lie = lie * (1 - s.ears)[:, None] + out * s.ears[:, None]
        return lie * (1 - c)[:, None] + over * c[:, None]

    def hair(s):
        front = s.face * (1 - crown(s))
        return np.maximum((0.58 + 0.42 * crown(s) + 0.10 * s.ears) * (1 - 0.72 * front) * (1 - 0.92 * bare(s)) * (1 - 0.5 * s.on_head * near(s.x, 0.30, 0.44) * (1 - crown(s))), 0.02) * (1 - 0.6 * under(s)) * (1 - 0.6 * inner(s)) * (1 - 0.8 * near(length((s.p - v(0, 0.84, 0.42)) * v(1, 0.75, 1)), 0.11, 0.20))

    body = sew(
        "bo", head=head, muzzle=muzzle, eye=eye_in(head, 0.240, 1.535, 0.112), mouth=(0.0, 1.232, 0.64, 0.092), ears=ears, ear=(0.50, 1.70, -0.05), ear_tip=(0.68, 1.66, -0.05),
        torso=torso_of(1.0, 0.98), tail=tail, tail_radii=(0.045, 0.040, 0.050, 0.060), leg=leg_of(1.0), hand_size=0.142, face=(1.47, 0.52),
        coat=(0.330, 0.66, 1.7, 1.6, 5.6), blocks=(1.49, -0.02, 1.60, 0.54), jaw_at=(1.19, 0.58),
        fur=hair, comb=lie, skin=lambda s: np.maximum(bare(s), inner(s) * 0.8),
        second=lambda s: near(s.y, 0.11, 0.17) * s.legs - 0.55 * crown(s) * near(s.p[:, 1] + s.p[:, 0], 1.9, 2.6) * 0.6 - 0.45 * near(egg(s.p, v(0, 0.55, 0.40), v(0.26, 0.40, 0.22)), -0.04, 0.09),
        arm_coat=lambda p, t: (0.60 - 0.36 * ease(t, 0.62, 0.86), ease(t, 0.90, 0.98)),
        lock=lambda p: ease(p[:, 1], 1.84, 1.98) * near(np.abs(p[:, 0]), 0.24, 0.34), lock_at=(0, 1.86, 0.10), hanging=(0.0, 0.90, 0.40),
        low=v(-1.02, -0.06, -0.86), high=v(1.02, 2.24, 0.82),
    )
    for side in (1, -1):
        for x, y in ((0.085, 1.368),):
            z = front_of(muzzle, x, y)
            body.solid(NOSE, HEAD, lambda p: egg(turned(p * v(side, 1, 1), v(x, y, z - 0.004), z=28), v(0, 0, 0), v(0.030, 0.019, 0.016)), v(min(side * x - 0.05, side * x + 0.05), y - 0.05, z - 0.05), v(side * x + 0.05, y + 0.05, z + 0.05), 0.0065)
        path = (v(side * 0.265, 1.895, -0.04), v(side * 0.420, 1.935, -0.03), v(side * 0.575, 1.985, 0.00), v(side * 0.675, 2.095, 0.04), v(side * 0.690, 2.225, 0.07))
        t = body.tube(HORN, HEAD, path, (0.072, 0.066, 0.054, 0.036, 0.006), around=28)
        part = body.parts[-1]
        tip = ease(part[1][:, 1] + np.abs(part[1][:, 0]) * 0.25, 2.18, 2.34)
        body.parts[-1] = (*part[:7], tip, *part[8:])
    collar(body, 0.985)
    return body


def collar(body, y):
    """A strap of leather with a bell on it."""
    wide, deep = 0.365, 0.335

    def strap(p):
        t = np.arctan2(p[:, 2] / deep, p[:, 0] / wide)
        ring = np.stack([np.cos(t) * wide, y - 0.045 * np.clip(np.sin(t), 0, 1), np.sin(t) * deep], -1)
        d = p - ring
        return box(np.stack([np.cos(t) * d[:, 0] + np.sin(t) * d[:, 2], d[:, 1], np.zeros(len(p))], -1), v(0, 0, 0), v(0.017, 0.042, 1.0), 0.014)

    body.solid(CLOTH, CHEST, strap, v(-0.44, y - 0.13, -0.41), v(0.44, y + 0.08, 0.41), 0.0145)
    at = v(0, y - 0.070, deep + 0.150)
    down = v(0, -1.0, 0.10)
    body.turned_on_lathe(BRASS, HANGING_R, at, down, ((0.108, 0.168), (0.113, 0.162), (0.108, 0.150), (0.092, 0.120), (0.080, 0.080), (0.070, 0.040), (0.052, 0.014), (0.026, 0.002), (0.004, -0.001)), around=44, closed=True)
    body.solid(DARK, HANGING_R, lambda p: ball(p, at + down * 0.165, 0.034), at - v(0.06, 0.24, 0.05), at + v(0.06, -0.10, 0.08), 0.0105)
    body.turned_on_lathe(BRASS, HANGING_R, at + v(0, 0.012, 0), v(1, 0, 0), [(0.026 + 0.008 * np.cos(a), 0.008 * np.sin(a)) for a in np.linspace(0, 2 * np.pi, 9)], around=24, closed=False)


ALL = [puf, miri, kit, sage, bo]
