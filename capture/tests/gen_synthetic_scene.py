#!/usr/bin/env python3
"""Generate a synthetic multi-view image sequence for testing reconstruction.

Renders random textured points on the faces of a box, seen from cameras on a small
arc, so the C++ reconstructor has a known, repeatable input. This stands in for real
photos taken around a stationary object (see docs/architecture/capture-format.md).

Usage:
    python3 gen_synthetic_scene.py <output_dir> [num_views]

Requires: opencv-python, numpy. Not needed to build or run the capture program; it
only produces test inputs.
"""
import os
import sys

import cv2
import numpy as np


def main() -> int:
    if len(sys.argv) < 2:
        print(__doc__)
        return 2
    out = sys.argv[1]
    num_views = int(sys.argv[2]) if len(sys.argv) > 2 else 24
    os.makedirs(out, exist_ok=True)

    rng = np.random.default_rng(0)
    n = 1200
    pts = []
    for _ in range(n):
        face = rng.integers(0, 3)
        a, b = rng.uniform(-0.5, 0.5, 2)
        if face == 0:
            pts.append([a, b, rng.choice([-0.5, 0.5])])
        elif face == 1:
            pts.append([rng.choice([-0.5, 0.5]), a, b])
        else:
            pts.append([a, rng.choice([-0.5, 0.5]), b])
    pts = np.array(pts, dtype=np.float64)
    pts[:, 2] += 3.0

    colors = rng.integers(0, 255, (n, 3)).astype(np.uint8)

    w, h = 960, 720
    f = 1.2 * w
    k = np.array([[f, 0, w / 2], [0, f, h / 2], [0, 0, 1]], dtype=np.float64)

    center = np.array([0.0, 0.0, 3.0])
    for i, ang in enumerate(np.linspace(-0.25, 0.25, num_views)):
        cam_pos = center + np.array([np.sin(ang) * 1.5, 0, -np.cos(ang) * 1.5 + 1.5])
        fwd = center - cam_pos
        fwd /= np.linalg.norm(fwd)
        up = np.array([0, 1.0, 0])
        right = np.cross(up, fwd)
        right /= np.linalg.norm(right)
        up2 = np.cross(fwd, right)
        rot = np.vstack([right, up2, fwd])
        t = -rot @ cam_pos
        rvec, _ = cv2.Rodrigues(rot)
        proj, _ = cv2.projectPoints(pts, rvec, t, k, None)
        img = np.zeros((h, w, 3), np.uint8)
        for p, c in zip(proj.reshape(-1, 2), colors):
            x, y = int(round(p[0])), int(round(p[1]))
            if 0 <= x < w and 0 <= y < h:
                cv2.circle(img, (x, y), 3, tuple(int(v) for v in c), -1)
        cv2.imwrite(os.path.join(out, f"img_{i:03d}.png"), img)

    print(f"wrote {num_views} images to {out}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
