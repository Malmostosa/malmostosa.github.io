"""Turns the embroidered mascot in the user's garment photo into a clean line drawing (SVG strokes).

The photo is too low-res to trace outlines, so this finds the centre line of every
thread (thinning) and redraws it as an even stroke, like a pen drawing.

Usage: python3 tools/vectorize_mascot.py <garment photo> <out.json>
Writes {"w", "h", "paths": [svg path d, ...], "silhouette": d} in a 0..W coordinate space.
"""
import json
import sys

import cv2
import numpy as np

SRC, OUT = sys.argv[1], sys.argv[2]
SCALE = 4

img = cv2.imread(SRC)[800:1110, 120:360]          # embroidered mascot panel (BGR)
img = cv2.resize(img, None, fx=SCALE, fy=SCALE, interpolation=cv2.INTER_CUBIC)
b, g, r = [c.astype(np.float32) for c in cv2.split(img)]
pink = np.clip((r - np.maximum(g, b) * 1.1 - 12) * 1.9, 0, 255).astype(np.uint8)
pink = cv2.GaussianBlur(pink, (0, 0), SCALE * 0.7)
_, mask = cv2.threshold(pink, 100, 255, cv2.THRESH_BINARY)
mask = cv2.morphologyEx(mask, cv2.MORPH_CLOSE, np.ones((5, 5), np.uint8))
ys, xs = np.nonzero(mask)
X0, Y0 = xs.min() - 10, ys.min() - 10
mask = mask[Y0:ys.max() + 10, X0:xs.max() + 10]
H, W = mask.shape


def thin(img):
    """Zhang-Suen thinning, vectorised."""
    s = (img > 0).astype(np.uint8)
    while True:
        changed = False
        for step in (0, 1):
            p = np.pad(s, 1)
            P2, P3, P4, P5 = p[:-2, 1:-1], p[:-2, 2:], p[1:-1, 2:], p[2:, 2:]
            P6, P7, P8, P9 = p[2:, 1:-1], p[2:, :-2], p[1:-1, :-2], p[:-2, :-2]
            nb = [P2, P3, P4, P5, P6, P7, P8, P9]
            B = sum(nb)
            A = sum(((nb[i] == 0) & (nb[(i + 1) % 8] == 1)).astype(np.uint8) for i in range(8))
            if step == 0:
                c = (P2 * P4 * P6 == 0) & (P4 * P6 * P8 == 0)
            else:
                c = (P2 * P4 * P8 == 0) & (P2 * P6 * P8 == 0)
            kill = (s == 1) & (B >= 2) & (B <= 6) & (A == 1) & c
            if kill.any():
                s[kill] = 0
                changed = True
        if not changed:
            return s


sk = thin(mask)
pts = set(zip(*np.nonzero(sk)))
RING = [(-1, 0), (-1, 1), (0, 1), (1, 1), (1, 0), (1, -1), (0, -1), (-1, -1)]  # clockwise
nbrs = lambda p: [(p[0] + dy, p[1] + dx) for dy, dx in RING if (p[0] + dy, p[1] + dx) in pts]


def crossings(p):
    """0->1 transitions around p: 1 = end, 2 = line (also on staircase corners), 3+ = real junction."""
    ring = [(p[0] + dy, p[1] + dx) in pts for dy, dx in RING]
    return sum(1 for i in range(8) if not ring[i] and ring[(i + 1) % 8])


nodes = {p for p in pts if crossings(p) != 2}
visited, lines = set(), []


def walk(start, first):
    line, prev, cur = [start, first], start, first
    while cur not in nodes:
        visited.add(cur)
        cand = [q for q in nbrs(cur) if q != prev and q not in visited and q not in line[-3:]]
        if not cand:
            break
        # prefer the orthogonal step, so staircases are followed, not cut into spurs
        cand.sort(key=lambda q: abs(q[0] - cur[0]) + abs(q[1] - cur[1]))
        prev, cur = cur, cand[0]
        line.append(cur)
    return line


for n in nodes:
    for q in nbrs(n):
        if q not in visited and q not in nodes:
            lines.append(walk(n, q))
for p in list(pts):  # closed loops with no node
    if p not in visited and p not in nodes:
        q = [x for x in nbrs(p) if x not in visited]
        if q:
            visited.add(p)
            lines.append([p] + walk(p, q[0])[1:])


def to_d(line):
    arr = np.array([[x, y] for y, x in line], dtype=np.float32).reshape(-1, 1, 2)
    p = cv2.approxPolyDP(arr, 1.4, False)[:, 0, :]
    if len(p) < 2:
        return ""
    if len(p) == 2:
        return f"M{p[0][0]:.0f},{p[0][1]:.0f}L{p[1][0]:.0f},{p[1][1]:.0f}"
    d = f"M{p[0][0]:.0f},{p[0][1]:.0f}"
    for i in range(1, len(p) - 1):
        m = (p[i] + p[i + 1]) / 2
        d += f"Q{p[i][0]:.0f},{p[i][1]:.0f} {m[0]:.0f},{m[1]:.0f}"
    return d + f"L{p[-1][0]:.0f},{p[-1][1]:.0f}"


MIN_LEN = 10  # drop thinning spurs
paths = [to_d(l) for l in lines if len(l) >= MIN_LEN]
paths = [d for d in paths if d]
# filled silhouette, so the drawing can sit on top of other elements like a sticker
sil = cv2.dilate(mask, np.ones((15, 15), np.uint8))
sil = cv2.morphologyEx(sil, cv2.MORPH_CLOSE, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (61, 61)))
cs, _ = cv2.findContours(sil, cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_NONE)
outline = cv2.approxPolyDP(max(cs, key=cv2.contourArea), 2.0, True)[:, 0, :]
silhouette = "M" + "L".join(f"{x},{y}" for x, y in outline) + "Z"
json.dump({"w": W, "h": H, "paths": paths, "silhouette": silhouette}, open(OUT, "w"))
print(OUT, W, H, len(paths), "paths")
