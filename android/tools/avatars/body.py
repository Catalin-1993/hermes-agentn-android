"""What every body is put together in: its bones, its parts, and the file the app reads."""

import struct
from pathlib import Path

import numpy as np

from shapes import length, shade, slope, surface, v

OUT = Path(__file__).resolve().parents[2] / "app/src/main/res/raw"
(HIPS, CHEST, HEAD, UPPER_L, FORE_L, HAND_L, UPPER_R, FORE_R, HAND_R, LEG_L, FOOT_L, LEG_R, FOOT_R, EAR_L, EAR_R, TAIL,
 INDEX_L, FINGERS_L, THUMB_L, INDEX_R, FINGERS_R, THUMB_R, SPINE, NECK, EAR_TIP_L, EAR_TIP_R, TAIL_MIDDLE, TAIL_END,
 TOES_L, TOES_R, OUTER_L, OUTER_R, LOCK, HANGING_L, HANGING_R) = range(35)
BONES = 35
FUR, _, PORCELAIN, DARK, SCREEN, LIGHT, METAL, WOOL, CLOTH, NOSE, HORN, GLASS, WHISKER, BRASS, LEATHER = range(15)
SPAN = 4.0


def ease(x, a, b):
    t = np.clip((x - a) / (b - a), 0.0, 1.0)
    return t * t * (3 - 2 * t)


def mirrored(p):
    """p with both sides folded onto the right one."""
    q = p.copy()
    q[:, 0] = np.abs(q[:, 0])
    return q


def smooth(t, values):
    """The values at 0, 1, 2... joined by a curve without corners (Catmull-Rom), at t."""
    values = np.asarray(values, float)
    i = np.clip(t.astype(int), 0, len(values) - 2)
    f = t - i
    at = lambda k: values[np.clip(i + k, 0, len(values) - 1)]
    a, b, c, d = at(-1), at(0), at(1), at(2)
    return b + 0.5 * f * (c - a + f * (2 * a - 5 * b + 4 * c - d + f * (3 * (b - c) + d - a)))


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

    def tube(self, material, bone, path, radii, around=20, flat=1.0, **more):
        """A rod along a path through [path], as thick at each place as [radii] says; [flat] squeezes it along z. Both ends close."""
        path, radii = np.asarray(path, float), np.asarray(radii, float)
        t = np.linspace(0, len(path) - 1, max(len(path) * 7, 8))
        centre = np.stack([smooth(t, path[:, i]) for i in range(3)], -1)
        r = np.maximum(smooth(t, radii), 1e-4)
        way = np.gradient(centre, axis=0)
        way /= length(way)[:, None]
        side = np.cross(way[0], v(0, 0, 1) if abs(way[0][2]) < 0.9 else v(0, 1, 0))
        rows, a = [], np.arange(around) * 2 * np.pi / around
        for c, w, q in zip(centre, way, r):
            side = side - w * (side @ w)
            side /= length(side)
            up = np.cross(w, side)
            rows.append(c + (np.cos(a)[:, None] * side + np.sin(a)[:, None] * up) * q * v(1, 1, flat))
        rows = [np.repeat(rows[0].mean(0)[None], around, 0) + (rows[0] - rows[0].mean(0)) * 0.05, *rows]
        self.rings(material, bone, rows, **more)
        return t

    def rings(self, material, bone, rows, closed=True, open_=1.0, **more):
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
        self.add(material, points, faces, normals, bone, open_=open_, **more)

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
        index, start, parts, rows, furry = [], 0, [], [], 0
        # Furry points first: the app moves those ahead of drawing them.
        self.parts.sort(key=lambda part: part[0])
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
            row["a"] = np.stack([byte(fur), byte(second * 0.5 + 0.5), byte(open_), byte(skin)], -1)
            first = sum(len(i) for i in index) * 3
            if parts and parts[-1][0] == material:
                parts[-1] = (material, parts[-1][1], parts[-1][2] + len(faces) * 3)
            else:
                parts.append((material, first, len(faces) * 3))
            index.append(faces + start)
            rows.append(row)
            start += len(points)
            furry += len(points) * (material == FUR)
        rows, index = np.concatenate(rows), np.concatenate(index).astype("<u2")
        assert len(rows) < 65536, len(rows)
        data = struct.pack("<4s6I", b"HAV2", len(rows), index.size, len(parts), len(self.joints), len(self.facts), furry)
        data += np.asarray(self.facts, "<f4").tobytes() + np.asarray(self.joints, "<f4").tobytes()
        data += b"".join(struct.pack("<3I", *part) for part in parts) + rows.tobytes() + index.tobytes()
        OUT.mkdir(parents=True, exist_ok=True)
        (OUT / f"avatar_{self.name}.bin").write_bytes(data)
        print(f"{self.name}: {len(rows)} points, {index.size // 3} triangles, {len(data) // 1024} KB")


def skeleton(hips, chest, head, shoulder, elbow, wrist, hip, ankle, ear, tail, knuckles, ear_tip=None, tail_more=None, lock=(0, 2.0, 0.1), hanging=(0.1, 0.92, 0.36)):
    """
    Where the bones begin. [knuckles]: of the first finger, of the middle one, of the thumb and of the outermost one, on
    the right. Whatever a body does not have begins where the part it would hang on does.
    """
    flip = lambda p: (-p[0], p[1], p[2])
    first, middle, thumb, outer = (tuple(k) for k in knuckles)
    hips, chest, head = np.array(hips, float), np.array(chest, float), np.array(head, float)
    ear_tip = ear if ear_tip is None else ear_tip
    tail_more = (tail, tail) if tail_more is None else tail_more
    toes = (ankle[0] + 0.01, 0.06, ankle[2] + 0.15)
    return [hips, chest, head, flip(shoulder), flip(elbow), flip(wrist), shoulder, elbow, wrist, flip(hip), flip(ankle), hip, ankle, flip(ear), ear, tail,
            flip(first), flip(middle), flip(thumb), first, middle, thumb, hips * 0.45 + chest * 0.55, head - v(0, 0.10, 0), flip(ear_tip), ear_tip, *tail_more,
            flip(toes), toes, flip(outer), outer, lock, flip(hanging), hanging]


def in_hand(weights, points, first, middle, thumb, outer):
    """Hands the points of each hand on to its fingers, by how near each of them is."""
    q = mirrored(points)
    for side, hand_, bones in ((points[:, 0] > 0, HAND_R, (INDEX_R, FINGERS_R, THUMB_R, OUTER_R)), (points[:, 0] <= 0, HAND_L, (INDEX_L, FINGERS_L, THUMB_L, OUTER_L))):
        for near, bone in zip((first, middle, thumb, outer), bones):
            share = near(q) * side * weights[:, hand_]
            weights[:, bone] += share
            weights[:, hand_] -= share
