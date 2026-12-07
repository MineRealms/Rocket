"""Reproduce the original 16-frame cylindrical exhaust material (Python standard library)."""

import math
from pathlib import Path
import struct
import zlib


def chunk(kind, data):
    return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))


def build():
    width, frame_height, frames = 128, 128, 16
    pixels = bytearray()
    for frame in range(frames):
        phase = frame * math.tau / frames
        for y in range(frame_height):
            pixels.append(0)
            v = y / (frame_height - 1)
            cells = (.5 + .5 * math.cos(v * 58)) ** 7
            tail = (1 - v) ** 1.45
            for x in range(width):
                angle = x / width * math.tau
                turbulence = (.5 + .22 * math.sin(angle * 5 + v * 41 - phase)
                              + .16 * math.sin(angle * 11 - v * 63 + phase * 2)
                              + .1 * math.sin(angle * 17 + v * 109 - phase * 3))
                density = tail * (.45 + .55 * turbulence) * (.68 + .32 * cells)
                alpha = max(0, min(255, round(density * 255)))
                brightness = round(225 + 30 * cells)
                pixels.extend((brightness, brightness, brightness, alpha))
    image = (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", width,
             frame_height * frames, 8, 6, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(pixels, 9))
             + chunk(b"IEND", b""))
    target = Path(__file__).resolve().parents[1] / "forge-1.20.1-47.4.29-mdk/src/main/resources/assets/immersiveastra/textures/effect/exhaust.png"
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_bytes(image)
    print(f"Generated {target} ({len(image)} bytes)")


if __name__ == "__main__":
    build()
