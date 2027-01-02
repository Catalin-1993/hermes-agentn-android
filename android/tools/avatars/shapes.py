"""Solid shapes as distance functions, and the surface of one as a mesh. Lengths are in the characters' own units; y is up, z is towards the viewer."""

import numpy as np


def v(*xyz):
    return np.array(xyz, dtype=np.float64)


def length(p):
    return np.sqrt((p * p).sum(-1))


def ball(p, c, r):
    return length(p - c) - r


def egg(p, c, radii):
    """An ellipsoid; close to a true distance near its surface."""
    q = p - c
    k0 = length(q / radii)
    k1 = length(q / (radii * radii))
    return k0 * (k0 - 1.0) / np.maximum(k1, 1e-9)


def limb(p, a, b, ra, rb):
    """A rod from a to b that goes from one thickness to another."""
    pa, ba = p - a, b - a
    h = np.clip((pa @ ba) / (ba @ ba), 0.0, 1.0)
    return length(pa - h[:, None] * ba) - (ra + (rb - ra) * h)


def box(p, c, half, r):
    q = np.abs(p - c) - (half - r)
    return length(np.maximum(q, 0.0)) + np.minimum(q.max(-1), 0.0) - r


def join(a, b, k):
    """Both, melted together over a width of k."""
    h = np.maximum(k - np.abs(a - b), 0.0) / k
    return np.minimum(a, b) - h * h * k * 0.25


def cut(a, b, k):
    """a without b, with a soft edge."""
    h = np.maximum(k - np.abs(a + b), 0.0) / k
    return np.maximum(a, -b) + h * h * k * 0.25


def turned(p, c, x=0.0, y=0.0, z=0.0):
    """p seen from a frame at c that is turned by these degrees, z first."""
    q = p - c
    for angle, i, j in ((y, 2, 0), (x, 1, 2), (z, 0, 1)):
        if angle:
            a = np.radians(angle)
            q = q.copy()
            q[:, i], q[:, j] = q[:, i] * np.cos(a) + q[:, j] * np.sin(a), -q[:, i] * np.sin(a) + q[:, j] * np.cos(a)
    return q


def slope(f, p, e=1e-3):
    g = np.stack([f(p + v(*(e * (i == j) for j in range(3)))) - f(p - v(*(e * (i == j) for j in range(3)))) for i in range(3)], -1)
    return g / (2 * e)


def surface(f, low, high, cell):
    """The surface of f inside a box, as (points, triangles): one point in each cell it passes through, moved onto it."""
    n = np.ceil((high - low) / cell).astype(int) + 1
    axes = [low[i] + np.arange(n[i]) * cell for i in range(3)]
    grid = np.stack(np.meshgrid(*axes, indexing="ij"), -1).reshape(-1, 3)
    d = np.concatenate([f(part) for part in np.array_split(grid, max(1, len(grid) // 200_000))]).reshape(n)
    inside = d < 0
    corners = np.array([[i, j, k] for i in (0, 1) for j in (0, 1) for k in (0, 1)])
    edges = [(a, b) for a in range(8) for b in range(a + 1, 8) if np.abs(corners[a] - corners[b]).sum() == 1]
    m = n - 1
    at = [d[c[0] : c[0] + m[0], c[1] : c[1] + m[1], c[2] : c[2] + m[2]] for c in corners]
    total, count = np.zeros((*m, 3)), np.zeros(m)
    for a, b in edges:
        crosses = (at[a] < 0) != (at[b] < 0)
        t = np.where(crosses, at[a] / np.where(crosses, at[a] - at[b], 1.0), 0.0)
        total += (corners[a] + t[..., None] * (corners[b] - corners[a])) * crosses[..., None]
        count += crosses
    used = count > 0
    number = np.full(m, -1)
    number[used] = np.arange(used.sum())
    where = np.argwhere(used)
    points = low + (where + total[used] / count[used][:, None]) * cell
    faces = []
    for axis in range(3):
        one, two = (axis + 1) % 3, (axis + 2) % 3
        s0 = [slice(1, -1)] * 3
        s0[axis] = slice(0, -1)
        s1 = list(s0)
        s1[axis] = slice(1, None)
        a, b = inside[tuple(s0)], inside[tuple(s1)]
        for flip, hits in ((False, a & ~b), (True, ~a & b)):
            c = np.argwhere(hits)
            if not len(c):
                continue
            for i in (one, two):
                c[:, i] += 1
            back = lambda i, j: number[tuple((c - np.eye(3, dtype=int)[one] * i - np.eye(3, dtype=int)[two] * j).T)]
            quad = [back(1, 1), back(0, 1), back(0, 0), back(1, 0)]
            if flip:
                quad = quad[::-1]
            faces += [np.stack([quad[0], quad[1], quad[2]], -1), np.stack([quad[0], quad[2], quad[3]], -1)]
    faces = np.concatenate(faces)
    # Even out the points, then put them back on the surface.
    for _ in range(4):
        near, share = np.zeros_like(points), np.zeros(len(points))
        for i in range(3):
            for j in (1, 2):
                np.add.at(near, faces[:, i], points[faces[:, (i + j) % 3]])
                np.add.at(share, faces[:, i], 1)
        points = points + 0.5 * (near / share[:, None] - points)
        for _ in range(3):
            g = slope(f, points)
            points = points - g * np.clip(f(points) / np.maximum((g * g).sum(-1), 0.2), -cell, cell)[:, None]
    return points, faces


def shade(f, p, n, reach=0.5):
    """How open the sky is over each point, 0..1, from how near the rest of the shape comes to its normal."""
    dark, weight = np.zeros(len(p)), 1.0
    for h in (0.03, 0.08, 0.16, 0.30, reach):
        dark += weight * np.maximum(h - f(p + n * h), 0.0) / h
        weight *= 0.85
    return np.clip(1.0 - 0.34 * dark, 0.0, 1.0)


def chain(p, path, radii, k=0.0):
    """Rods one after the other through [path], as thick at each place as [radii] says."""
    d = None
    for a, b, ra, rb in zip(path, path[1:], radii, radii[1:]):
        one = limb(p, a, b, ra, rb)
        d = one if d is None else (join(d, one, k) if k else np.minimum(d, one))
    return d


def finer(points, faces, where, f):
    """Splits the triangles in the region [where] says into smaller ones, and puts the new points on the surface of f."""
    inside = where(points)
    a, b = faces, np.roll(faces, -1, 1)
    split = inside[a] & inside[b]
    low, high = np.minimum(a, b)[split], np.maximum(a, b)[split]
    pairs, back = np.unique(np.stack([low, high], -1), axis=0, return_inverse=True)
    middle = np.full(faces.shape, -1)
    middle[split] = len(points) + back.ravel()
    extra = (points[pairs[:, 0]] + points[pairs[:, 1]]) / 2
    for _ in range(3):
        g = slope(f, extra)
        extra = extra - g * (f(extra) / np.maximum((g * g).sum(-1), 0.2))[:, None]
    out = []
    for (i, j, k), (x, y, z) in zip(faces.tolist(), middle.tolist()):
        cuts = (x >= 0) + (y >= 0) + (z >= 0)
        if cuts == 0:
            out.append((i, j, k))
        elif cuts == 3:
            out += [(i, x, z), (x, j, y), (z, y, k), (x, y, z)]
        else:
            # Turned so that the first edge is a split one, and the last is not.
            while not (x >= 0 and z < 0):
                i, j, k, x, y, z = j, k, i, y, z, x
            out += [(i, x, k), (x, j, k)] if y < 0 else [(i, x, k), (x, j, y), (x, y, k)]
    return np.concatenate([points, extra]), np.array(out)
