"""Seamless, low-contrast base-color grain for the 3D asset builders."""

from math import floor
from random import Random
from struct import pack
from zlib import compress, crc32


TILE_SIZE = 256
TILE_METRES = 4
GRAIN = {
    "mineral": (1.35, 1.48, 0.32),
    "metal": (1.0, 1.1, 0.20),
    "ceramic": (0.82, 0.84, 0.19),
    "carbon": (0.75, 0.74, 0.20),
    "fabric": (1.0, 0.94, 0.22),
}


def planar_uv(point, normal):
    """Keep texel density in metres across faces of different sizes."""
    plane = max(range(3), key=lambda axis: abs(normal[axis]))
    return tuple(point[axis] / TILE_METRES for axis in range(3) if axis != plane)


def _grid(rng, size):
    return [[rng.uniform(-1, 1) for _ in range(size)] for _ in range(size)]


def _sample(grid, x, y):
    size = len(grid)
    x, y = x * size / TILE_SIZE, y * size / TILE_SIZE
    i, j = floor(x), floor(y)
    u, v = x - i, y - j
    u, v = u * u * (3 - 2 * u), v * v * (3 - 2 * v)
    next_i, next_j = (i + 1) % size, (j + 1) % size
    top = grid[j][i] * (1 - u) + grid[j][next_i] * u
    bottom = grid[next_j][i] * (1 - u) + grid[next_j][next_i] * u
    return top * (1 - v) + bottom * v


def _chunk(kind, data):
    return pack(">I", len(data)) + kind + data + pack(">I", crc32(kind + data))


def albedo_png(path, rgb, finish):
    """Write an RGB tile using sRGB channel values from 0 to 1."""
    rng = Random(crc32(path.stem.encode("utf-8")))
    fine, grain, broad = GRAIN[finish]
    grain_grid, broad_grid = _grid(rng, 64), _grid(rng, 24)
    data = bytearray()
    for y in range(TILE_SIZE):
        data.append(0)
        for x in range(TILE_SIZE):
            shade = (fine * rng.uniform(-1, 1) + grain * _sample(grain_grid, x, y)
                     + broad * _sample(broad_grid, x, y))
            data.extend(max(0, min(255, round(channel * 255 + shade))) for channel in rgb)
    header = pack(">2I5B", TILE_SIZE, TILE_SIZE, 8, 2, 0, 0, 0)
    path.write_bytes(b"\x89PNG\r\n\x1a\n" + _chunk(b"IHDR", header)
                     + _chunk(b"IDAT", compress(data, 9)) + _chunk(b"IEND", b""))
