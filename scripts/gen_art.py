#!/usr/bin/env python3
"""Procedurally generate aurora waveform background art (no external libraries needed).
Outputs smooth dithered PNGs for onboarding/hero cards and store feature graphics.
"""
import math
import os
import random
import struct
import zlib

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))


def write_png(path, width, height, rgb_bytes):
    os.makedirs(os.path.dirname(path), exist_ok=True)

    def chunk(tag, data):
        c = struct.pack(">I", len(data)) + tag + data
        c += struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)
        return c

    raw = bytearray()
    stride = width * 3
    prev = bytes(stride)
    for y in range(height):
        cur = bytes(rgb_bytes[y * stride:(y + 1) * stride])
        raw.append(2)  # Up filter: deltas between rows compress gradients extremely well
        raw.extend(((cur[i] - prev[i]) & 0xFF) for i in range(stride))
        prev = cur
    ihdr = struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0)
    png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr) + chunk(b"IDAT", zlib.compress(bytes(raw), 6)) + chunk(b"IEND", b"")
    with open(path, "wb") as f:
        f.write(png)


def smooth_noise_table(cols, rows, seed):
    rng = random.Random(seed)
    return [[rng.random() for _ in range(cols)] for _ in range(rows)]


def sample_bilinear(table, u, v):
    rows = len(table)
    cols = len(table[0])
    x = max(0.0, min(1.0, u)) * (cols - 1)
    y = max(0.0, min(1.0, v)) * (rows - 1)
    x0, y0 = int(x), int(y)
    x1, y1 = min(cols - 1, x0 + 1), min(rows - 1, y0 + 1)
    tx, ty = x - x0, y - y0
    a = table[y0][x0] * (1 - tx) + table[y0][x1] * tx
    b = table[y1][x0] * (1 - tx) + table[y1][x1] * tx
    return a * (1 - ty) + b * ty


def render(width, height, variant):
    t1 = smooth_noise_table(14, 18, 42 + variant)
    t2 = smooth_noise_table(10, 14, 99 + variant)
    out = bytearray(width * height * 3)
    for y in range(height):
        v = y / (height - 1)
        for x in range(width):
            u = x / (width - 1)
            n1 = sample_bilinear(t1, u * 1.2 + 0.15 * math.sin(v * 3), v)
            n2 = sample_bilinear(t2, u + 0.2 * math.cos(v * 4), v * 1.1)

            # Deep teal -> emerald base
            r = 8 + 10 * n1
            g = 32 + 46 * n1 + 12 * n2
            b = 38 + 40 * n2

            # Mint aurora ribbon 1
            cy1 = 0.34 + 0.12 * math.sin(u * 4.6 + 0.6 + variant) + 0.05 * math.cos(u * 11.0)
            d1 = abs(v - cy1)
            glow1 = math.exp(-(d1 * d1) / 0.0042)
            r += 40 * glow1
            g += 165 * glow1
            b += 140 * glow1

            # Cyan-blue aurora ribbon 2
            cy2 = 0.62 + 0.14 * math.sin(u * 5.2 + 2.1 + variant) + 0.04 * math.cos(u * 9.0)
            d2 = abs(v - cy2)
            glow2 = math.exp(-(d2 * d2) / 0.006)
            r += 18 * glow2
            g += 110 * glow2
            b += 155 * glow2

            # Subtle warm amber accent ribbon 3
            cy3 = 0.78 + 0.08 * math.sin(u * 6.0 + 4.0)
            d3 = abs(v - cy3)
            glow3 = math.exp(-(d3 * d3) / 0.0018)
            r += 150 * glow3
            g += 85 * glow3
            b += 12 * glow3

            # Soft dot particles along ribbons (deterministic grid hash)
            gx, gy = x // 36, y // 36
            h = ((gx * 73856093) ^ (gy * 19349663) ^ (variant * 83492791)) & 0xFF
            if h % 29 == 0:
                px = gx * 36 + (h % 24) + 6
                py = gy * 36 + ((h >> 3) % 24) + 6
                dd = (x - px) ** 2 + (y - py) ** 2
                spark = math.exp(-dd / 5.0) * 0.75
                r += 140 * spark
                g += 170 * spark
                b += 150 * spark

            # Vignette
            vx = (u - 0.5) * 2.0
            vy = (v - 0.5) * 2.0
            vig = 1.0 - 0.28 * min(1.0, (vx * vx + vy * vy) * 0.5)

            # Ordered Bayer dither to avoid AMOLED banding while keeping PNG size compact
            dither = (((x & 1) + (y & 1) * 2) - 1.5) * 0.6
            idx = (y * width + x) * 3
            out[idx] = max(0, min(255, int(r * vig + dither)))
            out[idx + 1] = max(0, min(255, int(g * vig + dither)))
            out[idx + 2] = max(0, min(255, int(b * vig + dither)))
    return bytes(out)


if __name__ == "__main__":
    hero = render(720, 960, 0)
    write_png(os.path.join(ROOT, "app/src/main/res/drawable-nodpi/bg_aurora.png"), 720, 960, hero)
    feat = render(1024, 500, 1)
    write_png(os.path.join(ROOT, "docs/assets/feature_graphic_bg.png"), 1024, 500, feat)
    print("Generated background PNGs.")
