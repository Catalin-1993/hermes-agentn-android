"""Volt: a small robot of white porcelain or graphite, with a face of light."""

import numpy as np

from body import *
from shapes import ball, box, egg, join, length, limb, slope, turned, v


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
    """How much a point of the hand belongs to the first finger, to the middle one, to the thumb and to the outermost one."""
    n = np.degrees(np.arctan2(along[0], -along[1]))
    local = lambda q: turned(q, wrist, z=n) / r
    thumb = lambda q: (1 - ease(length((local(q) - v(-0.25, -1.30, 1.22)) * v(1, 0.75, 1)), 0.55, 0.85)) * ease(local(q)[:, 2], 0.70, 1.0) * ease(-local(q)[:, 1], 0.6, 0.95)
    out = lambda q: ease(-local(q)[:, 1], 1.42, 1.80)
    first = lambda q: out(q) * ease(local(q)[:, 2], 0.24, 0.38) * (1 - thumb(q))
    outer = lambda q: out(q) * ease(-local(q)[:, 2], 0.24, 0.38)
    middle = lambda q: out(q) * (1 - ease(np.abs(local(q)[:, 2]), 0.24, 0.38)) * (1 - thumb(q))
    return first, middle, thumb, outer


def both(f):
    """A part and its mirror image."""
    return (1, f), (-1, lambda p: f(p * v(-1, 1, 1)))


def volt():
    """A small robot of white porcelain with a face of light. It hovers."""
    shoulder, elbow, wrist = v(0.44, 0.93, 0.0), v(0.66, 0.76, 0.0), v(0.86, 0.60, 0.02)
    along = (wrist - elbow) / length(wrist - elbow)
    up = (elbow - shoulder) / length(elbow - shoulder)
    joints = skeleton((0, 0.55, 0), (0, 0.75, 0), (0, 1.10, 0.0), shoulder, elbow, wrist, (0.2, 0.4, 0), (0.2, 0.2, 0), (0.6, 1.53, 0), (0, 1.96, -0.02),
                      (wrist + along * 0.195 + v(0, 0, 0.055), wrist + along * 0.195, wrist + along * 0.12 + v(0, 0, 0.065), wrist + along * 0.195 - v(0, 0, 0.055)))
    body = Body("volt", joints, [0.205, 1.565, 0.535, 0.078, 0.0, 1.375, 0.55, 0.095, 0.0, 0.42, 1.06, 1.10] + [1.50, 0.0, 1.56, 0.50, 0.80, 0.62, 0.33, 0.08, 0.10] + [0, 0, 0, 0, 0, 6])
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
    body.solid(PORCELAIN, HEAD, shell, v(-0.68, 1.0, -0.56), v(0.68, 2.06, 0.60), 0.030, near)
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
    body.turned_on_lathe(DARK, NECK, v(0, 0, 0), up_, ((0.205, 0.985), (0.200, 1.005), (0.170, 1.015), (0.150, 1.022), (0.148, 1.035), (0.162, 1.045), (0.162, 1.056), (0.148, 1.066), (0.148, 1.080), (0.162, 1.090), (0.162, 1.100), (0.148, 1.110), (0.140, 1.160)), closed=False)
    body.solid(PORCELAIN, CHEST, trunk, v(-0.44, 0.26, -0.40), v(0.44, 1.10, 0.40), 0.027, near)
    heart = v(0, 0.795, 0)
    heart[2] = np.interp(0.0, trunk(np.stack([np.zeros(200), np.full(200, 0.795), np.linspace(0.1, 0.5, 200)], -1)), np.linspace(0.1, 0.5, 200))
    out = v(0, 0.07, 1.0)
    body.turned_on_lathe(DARK, CHEST, heart, out, ((0.096, -0.020), (0.096, 0.002), (0.090, 0.010), (0.078, 0.013), (0.068, 0.010), (0.065, 0.0)), closed=False)
    body.turned_on_lathe(LIGHT, CHEST, heart, out, ((0.067, -0.004), (0.064, 0.006), (0.054, 0.013), (0.036, 0.018), (0.014, 0.020)))
    body.turned_on_lathe(DARK, HIPS, v(0, 0, 0), up_, ((0.215, 0.372), (0.205, 0.345), (0.180, 0.330)), closed=False)
    body.turned_on_lathe(LIGHT, HIPS, v(0, 0, 0), -up_, ((0.186, -0.345), (0.184, -0.326), (0.172, -0.314), (0.150, -0.310), (0.080, -0.316), (0.020, -0.318)))
    for f, low, high, cell, material, bones in (
        (lambda p: ball(p, v(0.405, 0.945, 0.0), 0.098), (0.28, 0.82, -0.13), (0.53, 1.07, 0.13), 0.019, DARK, (CHEST, CHEST)),
        (lambda p: limb(p, shoulder + up * 0.05, elbow - up * 0.045, 0.080, 0.070), (0.33, 0.63, -0.12), (0.76, 1.06, 0.12), 0.019, PORCELAIN, (UPPER_R, UPPER_L)),
        (lambda p: ball(p, elbow, 0.074), (0.56, 0.66, -0.10), (0.76, 0.86, 0.10), 0.018, DARK, (FORE_R, FORE_L)),
        (lambda p: limb(p, elbow + along * 0.055, wrist - along * 0.030, 0.076, 0.100), (0.56, 0.44, -0.14), (0.99, 0.86, 0.16), 0.019, PORCELAIN, (FORE_R, FORE_L)),
        (lambda p: hand(p, wrist + along * 0.055, along, 0.092), (0.70, 0.16, -0.18), (1.30, 0.66, 0.24), 0.0155, PORCELAIN, (HAND_R, HAND_L)),
    ):
        for side, g in both(f):
            box_low, box_high = (v(*low), v(*high)) if side > 0 else (v(-high[0], low[1], low[2]), v(-low[0], high[1], high[2]))
            body.solid(material, bones[0] if side > 0 else bones[1], g, box_low, box_high, cell)
            if bones[0] == HAND_R:
                part = body.parts[-1]
                weights = part[4].copy()
                in_hand(weights, part[1], *finger_shares(wrist + along * 0.055, along, 0.092))
                body.parts[-1] = (*part[:4], weights, *part[5:])
    for side, bone in ((1, FORE_R), (-1, FORE_L)):
        flip = v(side, 1, 1)
        body.turned_on_lathe(LIGHT, bone, (wrist + along * 0.050) * flip, along * flip, ((0.078, -0.022), (0.094, -0.018), (0.101, -0.008), (0.101, 0.006), (0.094, 0.016), (0.070, 0.020)), closed=False)
    return body
