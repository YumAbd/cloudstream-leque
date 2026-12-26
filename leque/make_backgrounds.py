#!/usr/bin/env python3
"""Draws the CloudXtream background pictures (no photos, nothing copyrighted) and blurs them.

  python3 leque/make_backgrounds.py

Writes leque/android/res/cx_bg_1.webp (the original mountains, blurred), cx_bg_2.webp (a lake at
night) and cx_bg_3.webp (a pine forest under an aurora). The app picks one at random at start.
cx_bg_kids.webp (bright sky, sun, rainbow and hills) is shown in a Kids profile.
"""
from pathlib import Path
import math
import random

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

W, H = 1920, 1080
OUT = Path(__file__).resolve().parent / "android" / "res"
BLUR = 7


def gradient(stops):
    """Vertical gradient from (position 0..1, (r, g, b)) stops."""
    y = np.linspace(0, 1, H)[:, None]
    img = np.zeros((H, W, 3), dtype=np.float32)
    for c in range(3):
        img[..., c] = np.interp(y, [p for p, _ in stops], [col[c] for _, col in stops])
    return img


def glow(img, cx, cy, radius, color, strength):
    yy, xx = np.mgrid[0:H, 0:W]
    d = np.sqrt((xx - cx) ** 2 + (yy - cy) ** 2) / radius
    a = np.clip(np.exp(-d * d) * strength, 0, 1)[..., None]
    return img * (1 - a) + np.array(color, dtype=np.float32) * a


def stars(img, count, top, rnd):
    for _ in range(count):
        x, y = rnd.randrange(W), rnd.randrange(int(H * top))
        b = rnd.uniform(0.25, 0.8)
        img[y, x] = img[y, x] * (1 - b) + 255 * b
    return img


def ridge(rnd, base, amp, rough):
    xs = np.arange(W)
    y = np.full(W, float(base))
    for octave in range(5):
        f = (octave + 1) ** 1.7 * rough
        phase = rnd.uniform(0, math.tau)
        y += np.sin(xs / W * math.tau * f + phase) * amp / (octave + 1) ** 1.2
    return y


def silhouette(img, top_y, color, alpha=1.0):
    mask = np.arange(H)[:, None] >= top_y[None, :]
    a = (mask * alpha)[..., None]
    return img * (1 - a) + np.array(color, dtype=np.float32) * a


def lake(rnd):
    img = gradient([(0, (6, 10, 28)), (0.35, (18, 30, 70)), (0.55, (62, 52, 110)), (0.62, (110, 80, 120)), (1, (8, 14, 30))])
    img = stars(img, 700, 0.5, rnd)
    img = glow(img, W * 0.32, H * 0.27, 210, (235, 235, 255), 0.55)
    img = glow(img, W * 0.32, H * 0.27, 46, (250, 250, 255), 1.0)
    horizon = int(H * 0.62)
    far = ridge(rnd, horizon - 70, 50, 1.4)
    img = silhouette(img, far, (36, 40, 78))
    near = ridge(rnd, horizon - 20, 34, 2.2)
    img = silhouette(img, near, (20, 24, 52))
    # Water: the sky mirrored, darker, with a moon path.
    sky = img[:horizon][::-1]
    water = sky[: H - horizon] * 0.55 + np.array([4, 8, 20], dtype=np.float32) * 0.45
    img[horizon:] = water
    yy, xx = np.mgrid[horizon:H, 0:W]
    path = np.exp(-((xx - W * 0.32) / (40 + (yy - horizon) * 0.5)) ** 2) * (0.5 + 0.5 * np.sin(yy * 0.9) ** 2)
    img[horizon:] += (path * 70)[..., None]
    return img


def forest(rnd):
    img = gradient([(0, (5, 8, 20)), (0.45, (12, 24, 48)), (0.7, (16, 44, 60)), (1, (6, 14, 20))])
    img = stars(img, 600, 0.6, rnd)
    # Aurora: soft green / teal / violet ribbons.
    xs = np.arange(W)
    for colour, base, amp, width, strength in (
        ((60, 230, 160), 0.30, 60, 70, 0.55), ((70, 200, 230), 0.38, 45, 55, 0.4), ((160, 110, 240), 0.22, 50, 45, 0.3)):
        phase = rnd.uniform(0, math.tau)
        centre = H * base + np.sin(xs / W * math.tau * 1.3 + phase) * amp + np.sin(xs / W * math.tau * 3.1 + phase) * amp * 0.3
        yy = np.arange(H)[:, None]
        a = np.exp(-((yy - centre[None, :]) / width) ** 2) * strength
        a *= 0.55 + 0.45 * np.sin(xs / 210.0 + phase)[None, :] ** 2
        img = img * (1 - a[..., None]) + np.array(colour, dtype=np.float32) * a[..., None]
    # Hills, then rows of pines (darker in front).
    img = silhouette(img, ridge(rnd, H * 0.72, 40, 1.1), (14, 34, 40))
    pil = Image.fromarray(np.clip(img, 0, 255).astype(np.uint8))
    d = ImageDraw.Draw(pil)
    for row, (colour, base, size) in enumerate((((12, 30, 34), 0.78, 70), ((8, 20, 24), 0.86, 105), ((4, 10, 14), 0.95, 150))):
        x = -40
        while x < W + 40:
            h = size * rnd.uniform(0.7, 1.3)
            w = h * 0.42
            y0 = H * base + rnd.uniform(-12, 12)
            for tier in range(4):
                t = tier / 4
                top = y0 - h * (1 - t * 0.78)
                half = w * (0.35 + t * 0.65) / 2
                d.polygon([(x, top), (x - half, top + h * 0.34), (x + half, top + h * 0.34)], fill=colour)
            d.rectangle([x - 3, y0 - 6, x + 3, H], fill=colour)
            x += w * rnd.uniform(0.45, 0.8)
        d.rectangle([0, int(H * base + 10), W, H], fill=colour)
    return np.asarray(pil).astype(np.float32)


def kids(rnd):
    """Kids profile: a bright sky, a smiling sun, a rainbow and green hills."""
    img = gradient([(0, (78, 170, 255)), (0.55, (150, 210, 255)), (0.75, (255, 214, 235)), (1, (120, 210, 140))])
    yy, xx = np.mgrid[0:H, 0:W]
    # Rainbow arc
    cx, cy = W * 0.62, H * 0.95
    r = np.sqrt((xx - cx) ** 2 + (yy - cy) ** 2)
    for i, colour in enumerate(((255, 90, 90), (255, 170, 60), (255, 230, 80), (110, 220, 120), (90, 170, 255), (170, 120, 240))):
        inner = H * 0.62 + i * 26
        band = np.clip(1 - np.abs(r - inner - 13) / 13, 0, 1) * 0.75
        img = img * (1 - band[..., None]) + np.array(colour, dtype=np.float32) * band[..., None]
    img = glow(img, W * 0.16, H * 0.2, 160, (255, 240, 150), 0.7)
    img = glow(img, W * 0.16, H * 0.2, 70, (255, 214, 60), 1.0)
    pil = Image.fromarray(np.clip(img, 0, 255).astype(np.uint8))
    d = ImageDraw.Draw(pil)
    # Clouds
    for cx0, cy0, sc in ((W * 0.38, H * 0.18, 1.0), (W * 0.82, H * 0.12, 0.8), (W * 0.62, H * 0.32, 0.6)):
        for dx, dy, rr in ((0, 0, 60), (55, -25, 70), (115, 0, 58), (55, 15, 62)):
            d.ellipse([cx0 + dx * sc - rr * sc, cy0 + dy * sc - rr * sc, cx0 + dx * sc + rr * sc, cy0 + dy * sc + rr * sc], fill=(255, 255, 255))
    img = np.asarray(pil).astype(np.float32)
    img = silhouette(img, ridge(rnd, H * 0.80, 40, 0.9), (110, 205, 120))
    img = silhouette(img, ridge(rnd, H * 0.88, 30, 1.3), (80, 180, 100))
    return img


def save(img, name):
    pil = img if isinstance(img, Image.Image) else Image.fromarray(np.clip(img, 0, 255).astype(np.uint8))
    pil = pil.convert("RGB").resize((W, H)).filter(ImageFilter.GaussianBlur(BLUR))
    pil.save(OUT / name, "WEBP", quality=72, method=6)
    print(name, (OUT / name).stat().st_size, "bytes")


def main():
    rnd = random.Random(2026)
    # cx_bg_1 is the original mountain picture (kept unblurred in git history as cx_bg_nature.webp).
    if not (OUT / "cx_bg_1.webp").exists():
        save(Image.open(OUT / "cx_bg_nature.webp"), "cx_bg_1.webp")
    save(lake(rnd), "cx_bg_2.webp")
    if not (OUT / "cx_bg_kids.webp").exists():
        save(kids(random.Random(7)), "cx_bg_kids.webp")
    save(forest(rnd), "cx_bg_3.webp")


if __name__ == "__main__":
    main()
