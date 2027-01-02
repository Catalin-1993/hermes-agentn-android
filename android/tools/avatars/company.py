"""More of the soft ones: Pico, a pigeon with the post; Tex, a cowboy; Fulg, a yeti; Luno, who came down with the night."""

import numpy as np

from body import *
from plush import ALONG, ANKLE, HIP, NECK_Y, claws, eye_in, front_of, leg_of, near, neckerchief, paw, scales, sew, wing
from shapes import ball, box, chain, cut, egg, join, length, limb, shade, slope, surface, turned, v


def worn(body, material, f, low, high, cell, weights, second=None, over=None):
    """Something sewn to fit: cut out of f, and moving as [weights] says of each point."""
    points, faces = surface(f, low, high, cell)
    normals = slope(f, points)
    normals /= np.maximum(length(normals), 1e-9)[:, None]
    under = f if over is None else lambda p: np.minimum(f(p), over(p))
    body.add(material, points, faces, normals, weights(points), second=0.0 if second is None else second(points), open_=0.25 + 0.75 * shade(under, points, normals))


def button(body, head, y, r):
    """A small soft nose."""
    at = v(0, y, front_of(head, 0, y) + 0.30 * r)
    body.solid(NOSE, HEAD, lambda p: egg(p, at, v(1.35, 0.95, 0.90) * r), at - 1.8 * r, at + 1.8 * r, r * 0.24)


def strip(across, along, r):
    """Where both are negative, with edges as round as r."""
    a, b = across + r, along + r
    return length(np.stack([np.maximum(a, 0), np.maximum(b, 0)], -1)) + np.minimum(np.maximum(a, b), 0) - r


def with_trunk(p):
    """Bones of what lies on the trunk: the same as those of the fur beneath."""
    w = np.zeros((len(p), BONES))
    low, high = ease(p[:, 1], 0.42, 0.68), ease(p[:, 1], 0.66, 0.95)
    w[:, HIPS], w[:, SPINE], w[:, CHEST] = 1 - low, low * (1 - high), low * high
    return w


def pico():
    """A pigeon: a round body, a neck that shimmers, a tuft that will not lie down, and a bag with the post."""
    tuft = lambda q: np.minimum(chain(q, (v(0, 1.86, 0.02), v(0.0, 2.02, 0.03), v(0.01, 2.14, 0.11)), (0.050, 0.042, 0.010), 0.02), chain(q, (v(0.02, 1.86, -0.02), v(0.075, 1.99, -0.04), v(0.165, 2.055, -0.06)), (0.046, 0.038, 0.010), 0.02))
    head = lambda q: join(join(egg(q, v(0, 1.48, 0.0), v(0.480, 0.440, 0.450)), egg(q, v(0, 1.17, 0.0), v(0.425, 0.330, 0.390)), 0.20), tuft(q), 0.05)
    muzzle = lambda q: join(egg(q, v(0, 1.37, 0.40), v(0.13, 0.11, 0.08)), egg(q, v(0.19, 1.37, 0.32), v(0.18, 0.13, 0.12)), 0.08)
    torso = lambda q: join(egg(q, v(0, 0.76, 0.01), v(0.440, 0.480, 0.410)), egg(q, v(0, 0.54, 0.04), v(0.470, 0.350, 0.440)), 0.16)
    leg = lambda q: limb(q, v(0.175, 0.34, 0.0), v(0.180, 0.18, 0.0), 0.150, 0.085)
    tail = ((0, 0.46, -0.32), (0, 0.38, -0.52), (0, 0.34, -0.74))
    # The strap goes from one shoulder to the other hip, over the feathers.
    slant = v(0.72, 0.69, 0.0) / length(v(0.72, 0.69, 0.0))
    strap = lambda p: (p - v(0, 0.70, 0)) @ slant
    bag = v(0.285, 0.455, 0.400)

    def colour(s):
        a = np.arctan2(s.p[:, 0], s.p[:, 2])
        tiles = scales(a * 0.45, s.y, 0.125) * near(s.y, 0.72, 0.92) * (1 - s.legs)
        back = ease(np.abs(a), 1.5, 2.1) * near(s.y, 0.80, 1.00)
        dark = np.maximum.reduce([0.30 * tiles, 0.75 * back, s.tails * (0.35 + 0.65 * ease(s.far, 0.5, 0.8)), 0.55 * ease(s.y, 1.90, 2.05)])
        return dark - near(np.abs(s.y - 1.115 - 0.015 * np.sin(a * 9)), 0.025, 0.085) * (1 - s.tails)

    body = sew(
        "pico", head=head, muzzle=muzzle, eye=eye_in(head, 0.205, 1.525, 0.108), mouth=(0.0, 1.335, 0.52, 0.036), ear=(0.20, 1.80, 0.0),
        torso=torso, tail=tail, tail_radii=(0.13, 0.14, 0.085), leg=leg, arm=(0.140, 0.125, 0.112), hand=wing, hand_size=0.150, jaw=0.034, face=(1.49, 0.44), jaw_at=(1.29, 0.50),
        coat=(0.075, 0.14, 1.3, 0.12, 6.0), blocks=(1.40, 0.0, 1.48, 0.44), trunk=(0.84, 0.56, 0.43), cell=0.0265,
        fur=lambda s: (0.95 - 0.50 * s.face - 0.10 * near(s.y, 1.0, 1.1)) * (1 - 0.7 * near(np.abs(strap(s.p)), 0.03, 0.07) * (1 - s.on_head)), second=colour,
        # Low on the neck the green turns to violet.
        skin=lambda s: 0.50 * near(np.abs(s.y - 0.985 - 0.02 * np.sin(s.x * 24)), 0.030, 0.090) * ease(s.z, -0.35, 0.0),
        arm_coat=lambda p, t: (0.90 - 0.30 * ease(t, 0.7, 1.0), np.maximum(0.30 + 0.45 * scales(p[:, 2] + 0.03, -t * 0.9, 0.105), ease(t, 0.60, 0.74))),
        lock=lambda p: ease(p[:, 1], 1.88, 2.02), lock_at=(0, 1.88, 0.0), hanging=(bag[0], bag[1] + 0.16, bag[2]),
        low=v(-0.72, -0.06, -0.92), high=v(0.72, 2.28, 0.72),
    )
    top = front_of(head, 0, 1.43)
    body.tube(HORN, HEAD, (v(0, 1.462, top - 0.050), v(0, 1.432, top + 0.030), v(0, 1.395, top + 0.105), v(0, 1.350, top + 0.135)), (0.030, 0.062, 0.044, 0.005), around=28)
    body.solid(HORN, HEAD, lambda p: egg(p, v(0, 1.372, top + 0.030), v(0.046, 0.026, 0.078)), v(-0.07, 1.33, top - 0.07), v(0.07, 1.42, top + 0.13), 0.0085, jaw=1.0, second=0.30)
    claws(body)
    cloth = lambda p: np.maximum(strip(np.abs(torso(mirrored(p)) - 0.050) - 0.014, np.abs(strap(p)) - 0.032, 0.012), 0.995 * (p[:, 1] - 1.02))
    worn(body, CLOTH, cloth, v(-0.56, 0.16, -0.52), v(0.58, 1.06, 0.56), 0.0150, with_trunk, over=lambda p: torso(mirrored(p)))
    frame = lambda p: turned(p, bag, y=32)
    sack = lambda p: box(frame(p), v(0, 0, 0.055), v(0.130, 0.105, 0.052), 0.030)
    flap = lambda p: box(frame(p), v(0, 0.040, 0.066), v(0.138, 0.076, 0.056), 0.028)
    for f, tint in ((sack, 0.0), (flap, 0.16)):
        body.solid(CLOTH, HANGING_R, f, bag - v(0.20, 0.17, 0.14), bag + v(0.24, 0.17, 0.22), 0.0130, second=tint)
    out = v(np.sin(np.radians(32)), 0, np.cos(np.radians(32)))
    body.turned_on_lathe(BRASS, HANGING_R, bag + out * 0.118 - v(0, 0.012, 0), out, ((0.026, 0.0), (0.026, 0.010), (0.016, 0.016), (0.004, 0.017)), around=24)
    # A letter looks out of it.
    body.solid(WHISKER, HANGING_R, lambda p: box(frame(p), v(-0.015, 0.105, 0.036), v(0.085, 0.066, 0.007), 0.006), bag + v(-0.16, 0.0, -0.12), bag + v(0.16, 0.21, 0.16), 0.0100)
    return body


def tex():
    """A cowboy of short plush: a hat with a feather in its band, a neckerchief, a waistcoat with a star, a belt and boots."""
    head = lambda q: join(egg(q, v(0, 1.49, 0.0), v(0.500, 0.480, 0.470)), egg(q, v(0, 1.25, 0.03), v(0.490, 0.310, 0.430)), 0.20)
    muzzle = lambda q: egg(q, v(0, 1.360, 0.440), v(0.140, 0.085, 0.070))
    torso = lambda q: join(egg(q, v(0, 0.70, -0.01), v(0.400, 0.46, 0.350)), egg(q, v(0, 0.48, 0.02), v(0.440, 0.330, 0.395)), 0.14)
    leg = leg_of(0.95)
    belly = lambda s: near(egg(s.p, v(0, 0.60, 0.38), v(0.22, 0.34, 0.20)), -0.04, 0.09) * (1 - s.on_head)
    body = sew(
        "tex", head=head, muzzle=muzzle, eye=eye_in(head, 0.215, 1.480, 0.094), mouth=(0.0, 1.318, 0.55, 0.062), ear=(0.53, 1.58, -0.02),
        torso=torso, leg=leg, arm=(0.138, 0.126, 0.118), hand_size=0.138, jaw=0.050, face=(1.42, 0.50), jaw_at=(1.275, 0.52),
        coat=(0.058, 0.10, 0.6, 0.9, 9.0), blocks=(1.44, 0.0, 1.50, 0.49), trunk=(0.82, 0.54, 0.41),
        fur=lambda s: np.maximum((1.0 - 0.70 * s.face) * (1 - 0.9 * near(s.y, 0.28, 0.33)) * (1 - 0.9 * ease(s.y, 1.72, 1.79)) * (1 - 0.6 * near(np.abs(s.y - 0.43), 0.05, 0.09)), 0.05),
        second=lambda s: -np.maximum(belly(s), s.face * 0.8), lock_at=(-0.40, 1.89, 0.08), hanging=(0.08, 0.92, 0.40),
        low=v(-0.80, -0.06, -0.60), high=v(0.80, 2.10, 0.72),
    )
    button(body, head, 1.398, 0.040)
    hat(body)
    neckerchief(body, torso, 0.955, 0.372, 0.350, pattern=lambda p: near(length(np.stack([(p[:, 0] / 0.086 + 0.5 * (np.floor(p[:, 1] / 0.062) % 2)) % 1 - 0.5, (p[:, 1] / 0.062) % 1 - 0.5], -1)), 0.13, 0.27) * ease(p[:, 2], 0.2, 0.3))

    # The waistcoat: a shell around the trunk, open in front, without sleeves, a little longer at the back.
    def side(p):
        q = mirrored(p)
        opening = np.where(p[:, 2] > 0, 0.135 + 0.10 * ease(p[:, 1], 0.66, 0.92) + 0.05 * near(p[:, 1], 0.46, 0.58), -1.0)
        return np.maximum.reduce([0.52 - 0.030 * ease(-p[:, 2], 0.0, 0.3) - p[:, 1], opening - q[:, 0], 0.165 - limb(q, v(0.28, 0.84, 0.0), v(0.60, 0.72, 0.0), 0.0, 0.0), p[:, 1] - 0.965])

    vest = lambda p: strip(np.abs(torso(mirrored(p)) - 0.058) - 0.019, side(p), 0.017)
    worn(body, LEATHER, vest, v(-0.56, 0.42, -0.50), v(0.56, 1.02, 0.50), 0.0185, with_trunk, second=lambda p: near(side(p), -0.040, -0.018), over=lambda p: torso(mirrored(p)))
    for s in (1, -1):
        x, y = s * 0.275, 0.615
        z = front_of(torso, x, y) + 0.072
        pocket = lambda p: box(turned(p, v(x, y, z), y=s * 34), v(0, 0, 0), v(0.060, 0.050, 0.016), 0.012)
        worn(body, LEATHER, pocket, v(x - 0.09, y - 0.08, z - 0.08), v(x + 0.09, y + 0.08, z + 0.08), 0.0125, with_trunk, second=lambda p: near(p[:, 1], y + 0.016, y + 0.026))
    star(body, v(-0.262, 0.740, front_of(torso, 0.262, 0.740) + 0.100), v(-0.62, 0.16, 1.0), 0.066, CHEST)

    belt = lambda p: strip(np.abs(torso(mirrored(p)) - 0.040) - 0.022, np.abs(p[:, 1] - 0.430) - 0.046, 0.020)
    worn(body, LEATHER, belt, v(-0.56, 0.34, -0.50), v(0.56, 0.52, 0.52), 0.0200, with_trunk)
    z = front_of(torso, 0, 0.43) + 0.058
    body.turned_on_lathe(BRASS, HIPS, v(0, 0.43, z), v(0, -0.06, 1), ((0.074, 0.0), (0.080, 0.010), (0.074, 0.020), (0.062, 0.015), (0.030, 0.019), (0.004, 0.021)), around=44)

    def boots(p):
        q = mirrored(p)
        shaft = np.maximum(leg(q) - 0.030, q[:, 1] - 0.285 - 0.030 * np.cos(np.arctan2(q[:, 0] - 0.21, q[:, 2]) * 2))
        sole = np.maximum(leg(q * v(1, 0, 1) + v(0, 0.085, 0)) - 0.046, q[:, 1] - 0.055)
        return np.maximum(join(shaft, sole, 0.03), 0.002 - p[:, 1])

    def with_legs(p):
        w = np.zeros((len(p), BONES))
        foot = near(p[:, 1], ANKLE[1] - 0.02, ANKLE[1] + 0.10)
        toes = foot * ease(p[:, 2], 0.10, 0.22)
        for s, l, f, t in ((p[:, 0] > 0, LEG_R, FOOT_R, TOES_R), (p[:, 0] <= 0, LEG_L, FOOT_L, TOES_L)):
            w[s, l], w[s, f], w[s, t] = (1 - foot)[s], (foot - toes)[s], toes[s]
        return w

    worn(body, LEATHER, boots, v(-0.56, -0.03, -0.32), v(0.56, 0.36, 0.48), 0.0230, with_legs, second=lambda p: 0.55 * near(np.abs(p[:, 1] - 0.262 - 0.030 * np.cos(np.arctan2(np.abs(p[:, 0]) - 0.21, p[:, 2]) * 2)), 0.008, 0.020))
    return body


def star(body, at, out, r, bone):
    """A sheriff's star of brass, domed, with five points."""
    out = out / length(out)
    side = np.cross(v(0, 1, 0), out)
    side /= length(side)
    up = np.cross(out, side)
    a = np.arange(40) * 2 * np.pi / 40
    edge = r * (0.50 + 0.50 * np.abs(((a / (2 * np.pi) * 5) % 1) * 2 - 1) ** 1.4)
    ring = -np.sin(a)[:, None] * side + np.cos(a)[:, None] * up
    body.rings(BRASS, bone, [at + ring * (edge * k)[:, None] + out * h for k, h in ((1.0, -0.012), (1.0, 0.004), (0.90, 0.012), (0.45, 0.022), (0.05, 0.026))])


def hat(body):
    """A hat of soft leather: a brim rolled up at the sides, a crown pinched in front, a band, and a feather that sways."""
    def brim(p):
        r = np.sqrt((p[:, 0] / 0.800) ** 2 + (p[:, 2] / 0.700) ** 2)
        rise = 1.790 + 0.250 * np.clip(np.abs(p[:, 0]) - 0.30, 0, 1) ** 1.5 / 0.35 - 0.11 * (p[:, 2] / 0.70) ** 2 * near(np.abs(p[:, 0]), 0.3, 0.7)
        steep = 1.07 * np.sqrt(np.clip(np.abs(p[:, 0]) - 0.30, 0, 1))
        return strip(np.abs(p[:, 1] - rise) / np.sqrt(1 + steep ** 2) - 0.026, (r - 1) * 0.72, 0.025)

    def crown(p):
        t = np.clip((p[:, 1] - 1.76) / 0.46, 0, 1)
        wide, deep = 0.465 - 0.105 * t ** 1.5, 0.440 - 0.060 * t ** 1.5
        around = (np.sqrt((p[:, 0] / wide) ** 2 + ((p[:, 2] + 0.02 * t) / deep) ** 2) - 1) * 0.40
        d = np.maximum(around, p[:, 1] - 2.235 + 0.05 * (p[:, 2] + 0.1))
        q = mirrored(p)
        d = cut(d, egg(p, v(0, 2.300, -0.02), v(0.105, 0.130, 0.420)), 0.10)
        return cut(d, egg(q, v(0.345, 2.235, 0.330), v(0.175, 0.170, 0.160)), 0.10)

    whole = lambda p: np.maximum(join(brim(p), crown(p), 0.055), 1.655 - p[:, 1])
    worn(body, LEATHER, whole, v(-0.90, 1.60, -0.80), v(0.90, 2.36, 0.80), 0.0240, lambda p: np.eye(BONES)[np.full(len(p), HEAD)])
    band = lambda p: strip(np.abs(crown(p) - 0.004) - 0.022, np.abs(p[:, 1] - 1.885) - 0.036, 0.018)
    body.solid(CLOTH, HEAD, band, v(-0.56, 1.80, -0.54), v(0.56, 1.95, 0.54), 0.0180)
    at = v(-0.40, 1.89, 0.08)
    body.tube(CLOTH, LOCK, (at, at + v(-0.060, 0.120, -0.03), at + v(-0.105, 0.260, -0.08), at + v(-0.110, 0.390, -0.17)), (0.012, 0.044, 0.046, 0.005), around=18, flat=0.45, second=0.9)


def fulg():
    """A yeti: all hair, long and straight to the floor, a small open face, and ear muffs, for even he gets cold."""
    head = lambda q: join(egg(q, v(0, 1.53, -0.02), v(0.520, 0.510, 0.470)), egg(q, v(0, 1.20, 0.0), v(0.500, 0.340, 0.430)), 0.20)
    muzzle = lambda q: join(egg(q, v(0, 1.375, 0.420), v(0.200, 0.110, 0.095)), egg(q, v(0.18, 1.40, 0.34), v(0.18, 0.14, 0.13)), 0.08)
    torso = lambda q: join(egg(q, v(0, 0.74, -0.01), v(0.440, 0.48, 0.380)), egg(q, v(0, 0.50, 0.02), v(0.465, 0.350, 0.415)), 0.14)
    face_ = lambda s: near(length((s.q - v(0, 1.455, 0.44)) / v(0.42, 0.260, 0.32)), 0.80, 1.12) * ease(s.z, 0.05, 0.25)
    crown = lambda s: ease(s.y, 1.80, 1.96)
    muffs = lambda s: near(length(s.q - v(0.515, 1.52, -0.02)), 0.16, 0.25)

    def lie(s, lie):
        c = crown(s)
        down = np.stack([s.p[:, 0] * 0.35, np.full(len(s.y), -1.0), s.z * 0.20], -1)
        over = np.stack([s.p[:, 0] * 1.3, np.full(len(s.y), -0.35), np.where(s.z > -0.05, 0.9, -0.8)], -1)
        f = face_(s)
        lie = lie * f[:, None] + down * (1 - f)[:, None]
        return lie * (1 - c)[:, None] + over / length(over)[:, None] * c[:, None]

    shaggy = lambda s: 0.5 + 0.5 * np.sin(s.p[:, 0] * 21 + 2 * np.sin(s.y * 9)) * np.sin(s.y * 15 + s.p[:, 0] * 6)
    body = sew(
        "fulg", head=head, muzzle=muzzle, eye=eye_in(lambda q: head(q) - 0.045, 0.205, 1.500, 0.112), mouth=(0.0, 1.335, 0.53, 0.082), ear=(0.50, 1.52, 0.0),
        torso=torso, leg=leg_of(1.08), arm=(0.150, 0.138, 0.130), hand_size=0.152, jaw=0.060, face=(1.45, 0.46), jaw_at=(1.285, 0.52),
        coat=(0.300, 0.72, 1.8, 1.1, 5.4), blocks=(1.42, 0.0, 1.52, 0.48), trunk=(0.84, 0.55, 0.43),
        fur=lambda s: np.maximum((0.68 + 0.22 * shaggy(s)) * (1 - 0.90 * face_(s)) * (1 - 0.8 * muffs(s)) * (1 - 0.35 * s.legs) * (1 - 0.3 * crown(s)), 0.05), comb=lie,
        second=lambda s: 0.35 * near(shaggy(s), 0.15, 0.55) * (1 - face_(s)) - np.maximum(0.55 * face_(s), 0.45 * ease(shaggy(s), 0.5, 0.9) * (1 - face_(s))),
        arm_coat=lambda p, t: (0.72 - 0.42 * ease(t, 0.62, 0.84), -0.35 * ease(t, 0.72, 0.9)),
        lock=lambda p: ease(p[:, 1], 1.90, 2.04) * near(np.abs(p[:, 0]), 0.20, 0.32), lock_at=(0, 1.92, 0.05),
        low=v(-0.82, -0.06, -0.66), high=v(0.82, 2.22, 0.76),
    )
    button(body, head, 1.425, 0.048)
    for side in (1, -1):
        at = v(side * 0.570, 1.515, -0.02)
        fuzz = lambda p: egg(p, at, v(0.098, 0.172, 0.172)) + 0.010 * np.sin(p[:, 1] * 62) * np.sin(p[:, 2] * 62 + p[:, 0] * 30)
        body.solid(WOOL, HEAD, fuzz, at - v(0.16, 0.22, 0.22), at + v(0.16, 0.22, 0.22), 0.0165)
    arc = [v(np.cos(a) * 0.600, 1.545 + np.sin(a) * 0.555, -0.02) for a in np.linspace(0.16, np.pi - 0.16, 9)]
    body.tube(CLOTH, HEAD, arc, [0.030] * 9, around=16, second=1.0)
    return body


def luno():
    """One smooth shape of night: a plush hood around a polished face, and a moon on his chest."""
    frame = lambda q: turned(q, v(0.290, 1.900, -0.02), z=-26)
    head = lambda q: join(egg(q, v(0, 1.47, -0.01), v(0.520, 0.510, 0.460)), egg(q, v(0, 1.14, 0.0), v(0.505, 0.360, 0.440)), 0.22)
    muzzle = lambda q: egg(q, v(0, 1.455, 0.310), v(0.395, 0.295, 0.185))
    ears = lambda q: egg(frame(q), v(0, 0.02, 0), v(0.100, 0.115, 0.075))
    torso = lambda q: join(egg(q, v(0, 0.78, 0.0), v(0.490, 0.50, 0.420)), egg(q, v(0, 0.52, 0.01), v(0.480, 0.360, 0.425)), 0.16)
    mask = lambda s: near(length((s.q - v(0, 1.455, 0.44)) * v(1 / 0.380, 1 / 0.280, 0)), 0.96, 1.04) * ease(s.z, 0.10, 0.2)
    rim = lambda s: near(np.abs(length((s.q - v(0, 1.455, 0.44)) * v(1 / 0.380, 1 / 0.280, 0)) - 1.12), 0.06, 0.16) * ease(s.z, 0.05, 0.2)
    moon = lambda s: near(length(s.p[:, :2] - np.array([0.0, 0.735])), 0.098, 0.112) * ease(length(s.p[:, :2] - np.array([0.048, 0.765])), 0.082, 0.098) * (s.z > 0)
    body = sew(
        "luno", head=head, muzzle=muzzle, eye=eye_in(lambda q: np.minimum(head(q), muzzle(q)), 0.205, 1.478, 0.108), mouth=(0.0, 1.372, 0.49, 0.050), ears=ears, ear=(0.290, 1.88, -0.02), ear_tip=(0.34, 1.97, -0.02),
        torso=torso, leg=leg_of(0.98), arm=(0.150, 0.140, 0.130), hand_size=0.138, jaw=0.030, face=(1.45, 0.48), jaw_at=(1.325, 0.48),
        coat=(0.070, 0.10, 0.5, 0.6, 9.0), blocks=(1.42, 0.0, 1.50, 0.475), trunk=(0.84, 0.56, 0.44), cell=0.0270,
        fur=lambda s: np.maximum((1 - mask(s)) * (1 - 0.35 * moon(s)), 0.02), skin=mask, second=lambda s: 0.5 * rim(s) * (1 - mask(s)) - moon(s),
        low=v(-0.72, -0.06, -0.62), high=v(0.72, 2.14, 0.70),
    )
    return body


ALL = [pico, tex, fulg, luno]
