"""Build the orbital living quarters. From the repo root:

    python tools/build_habitat_furniture.py

Requires Pillow. Coordinates are sixteenths of a block; the working side is
north (-Z). Both loaders read these files directly from common resources.
"""
import json
import math
from itertools import product
from pathlib import Path
from random import Random

from PIL import Image, ImageDraw


ASSETS = Path(__file__).resolve().parents[1] / "common/src/main/resources/assets/immersiveastra"
BLOCK = "immersiveastra:block/"
TILES = ASSETS / "textures/block/hab"

# Finish: base pigment, LabPBR smoothness and F0. Anodised, painted and
# stainless surfaces share the cool grey ramp of the wall terminals.
FINISH = {
    "porcelain": ("e6e9e3", 142, 11),
    "shell": ("c8d4d7", 111, 11),
    "aluminium": ("95a8b5", 149, 231),
    "chrome": ("bfd4dc", 188, 230),
    "slate": ("465a6b", 100, 11),
    "rubber": ("212e3b", 57, 9),
    "cyan": ("389ca8", 112, 11),
    "saffron": ("ee9a36", 115, 11),
    "red": ("d54e40", 140, 11),
    "green": ("42c795", 140, 11),
    "ice": ("b9eee9", 173, 11),
    "lens": ("fff5ce", 164, 11),
    "cloth": ("32858d", 31, 7),
    "oak": ("dec29a", 90, 10),
    "glass": ("142939", 190, 12),
    "leaf": ("478852", 53, 9),
    "shoot": ("91bc51", 58, 10),
    "soil": ("4f3934", 43, 8),
    "berry": ("df5438", 108, 10),
    "coffee": ("693929", 161, 10),
    "rice": ("fff0ca", 59, 9),
    "salmon": ("ee894c", 91, 10),
    "amethyst": ("9355db", 191, 12),
}
SNOW, INK, STEEL, EDGE = "#edf5f1", "#1b2c3c", "#566e7d", "#9aafba"
GOLD, MINT, BLUE = "#ffaf48", "#7ff3d3", "#289eae"


def tint(rgb, change):
    return tuple(max(0, min(255, c + change)) for c in rgb)


def surface(name):
    """Each material occupies one complete tile; no cross-sprite mip bleed."""
    colour, _, f0 = FINISH[name]
    base = tuple(bytes.fromhex(colour))
    rng = Random(name)
    tile = Image.new("RGB", (32, 32))
    for y in range(32):
        grain = rng.randint(-5, 5) if f0 >= 230 else 0
        for x in range(32):
            d = grain + rng.randint(-4, 4)
            if name == "cloth":
                d += (8, -3, -9, 2)[(x + y) % 4]
            elif name == "rubber":
                d += 4 if (x - y) % 4 == 0 else 0
            elif name in ("rice", "soil", "leaf", "shoot"):
                d += rng.randint(-16, 16)
            elif name == "salmon":
                d += 32 if (x - y // 2) % 4 == 0 else -5
            elif name in ("chrome", "amethyst", "ice"):
                d += (21, 12, -7, -10, -3, 9, 8, 17)[(x - y // 4) % 8]
            elif name == "oak":
                d += (3, 2, -4, 0, 1, -3, 2, 1)[y % 8]
            tile.putpixel((x, y), tint(base, d))
    return tile


def frame(d, bounds, top, bottom):
    x, y, xx, yy = bounds
    d.line((x, yy, x, y, xx, y), top)
    d.line((xx, y, xx, yy, x, yy), bottom)


def bolt(d, x, y):
    d.rectangle((x, y, x + 1, y + 1), STEEL)
    d.point((x, y), INK)
    d.point((x + 1, y + 1), SNOW)


def decal(name, base):
    img = surface(base)
    d = ImageDraw.Draw(img)
    if name in ("hatch", "door", "vent", "panel", "manifest", "split"):
        frame(d, (0, 0, 31, 31), SNOW, "#8799a6")
        for x in (2, 28):
            for y in (2, 28):
                bolt(d, x, y)
    if name == "hatch":
        frame(d, (5, 5, 26, 26), STEEL, SNOW)
        frame(d, (6, 6, 25, 25), EDGE, EDGE)
        for y in (9, 12, 15):
            d.rectangle((9, y, 22, y + 1), INK)
            d.line((9, y + 1, 22, y + 1), STEEL)
            d.line((9, y + 2, 22, y + 2), SNOW)
        d.rectangle((9, 21, 14, 22), BLUE)
        d.line((17, 21, 22, 21), STEEL)
    elif name == "panel":
        d.line((1, 23, 30, 23), EDGE)
        d.line((1, 24, 30, 24), SNOW)
        for x in (6, 24):
            d.line((x, 2, x, 6), EDGE)
            d.line((x + 1, 2, x + 1, 6), SNOW)
    elif name == "door":
        # Bay 03 stencil; the pull and louvres are separate solid parts.
        d.rectangle((2, 6, 29, 15), "#367f93")
        d.rectangle((1, 6, 3, 15), GOLD)
        for x, rows in [(6, ("1111", "1001", "1001", "1001", "1001", "1111")),
                        (12, ("1111", "0001", "0111", "0001", "0001", "1111"))]:
            for y, row in enumerate(rows):
                for i, bit in enumerate(row):
                    if bit == "1":
                        d.point((x + i, y + 8), SNOW)
        d.line((19, 9, 25, 9), "#90c8ce")
        d.line((19, 11, 22, 11), "#90c8ce")
    elif name == "vent":
        for y in range(6, 27, 4):
            d.rectangle((5, y, 26, y + 1), INK)
            d.line((6, y + 1, 25, y + 1), STEEL)
            d.line((5, y + 2, 26, y + 2), SNOW)
    elif name == "split":
        d.rectangle((1, 17, 30, 21), "#3b8996")
        d.line((1, 22, 30, 22), SNOW)
        for x in (5, 9):
            d.polygon([(x, 17), (x + 1, 17), (x + 3, 21), (x + 2, 21)], SNOW)
        d.line((23, 25, 27, 25), STEEL)
    elif name == "manifest":
        d.rectangle((5, 8, 26, 22), SNOW)
        d.rectangle((5, 8, 26, 10), GOLD)
        for x in (7, 8, 10, 12, 13, 14, 17, 19):
            d.line((x, 13, x, 17), INK)
        d.line((7, 19, 14, 19), STEEL)
        d.polygon([(21, 17), (23, 13), (25, 17)], STEEL)
        d.line((23, 16, 23, 19), STEEL)
        d.line((6, 25, 15, 25), STEEL)
    elif name == "quilt":
        frame(d, (0, 0, 31, 31), "#77b9b9", "#185564")
        for x in (4, 26):
            d.line((x, 0, x, 31), "#205e6e")
            d.line((x + 1, 0, x + 1, 31), "#56a1a5")
        for i in range(2, 31, 3):
            d.point((2, i), "#9bc9c6")
            d.point((29, i), "#9bc9c6")
        d.rectangle((12, 4, 19, 5), "#295e69")
        d.line((13, 4, 18, 4), "#9bc9c6")
    elif name == "tread":
        for i in range(1, 32, 3):
            d.line((0, i, 31, i), "#556272")
            d.line((0, i + 1, 31, i + 1), "#121d27")
    elif name == "cook":
        frame(d, (0, 0, 31, 31), STEEL, INK)
        for r, col in [(11, EDGE), (9, "#e07844"), (7, GOLD), (5, "#944733")]:
            d.ellipse((15 - r, 13 - r, 15 + r, 13 + r), outline=col)
        d.line((13, 13, 17, 13), EDGE)
        d.line((15, 11, 15, 15), EDGE)
        for x in range(6, 26, 3):
            d.rectangle((x, 27, x + 1, 28), GOLD if x < 18 else STEEL)
        d.ellipse((26, 26, 29, 29), outline=MINT)
    elif name == "drain":
        frame(d, (0, 0, 31, 31), STEEL, "#dbe3e6")
        d.ellipse((11, 11, 20, 20), fill=STEEL, outline=SNOW)
        d.ellipse((12, 12, 19, 19), fill=INK, outline=EDGE)
        for i in (14, 17):
            d.line((i, 13, i, 18), EDGE)
            d.line((13, i, 18, i), EDGE)
    elif name == "display":
        # Two independent scopes: orbital track, then load and pulse traces.
        for x in range(2, 32, 4):
            d.line((x, 6, x, 26), "#20394c")
        for y in range(7, 27, 4):
            d.line((1, y, 30, y), "#20394c")
        d.rectangle((0, 0, 31, 3), "#21526b")
        d.line((2, 1, 8, 1), MINT)
        d.line((10, 1, 13, 1), SNOW)
        d.line((27, 1, 29, 1), GOLD)
        d.ellipse((4, 9, 14, 21), fill="#256180", outline="#54cbd9")
        d.arc((6, 9, 12, 21), 75, 260, fill="#4296aa")
        d.line((1, 20, 7, 19, 14, 14, 17, 10), SNOW)
        d.rectangle((12, 13, 13, 14), GOLD)
        for x, length in enumerate((8, 11, 6)):
            y = 7 + 3 * x
            d.line((19, y, 29, y), STEEL)
            d.line((19, y, 18 + length, y), GOLD if x == 2 else MINT)
        d.line((18, 21, 20, 21, 22, 17, 24, 24, 26, 19, 28, 21, 30, 21), MINT)
        for x in (2, 8, 14, 20, 26):
            d.rectangle((x, 28, x + 3, 29), "#5cbdc6" if x < 19 else STEEL)
    elif name == "keys":
        for i in range(5):
            for j in range(7):
                x, y = 2 + j * 4, 2 + i * 6
                c = GOLD if j == 6 else BLUE if j == 0 else "#b6c4c8"
                if i == 4 and 1 < j < 5:
                    continue
                end = x + (14 if i == 4 and j == 1 else 2)
                d.rectangle((x, y, end, y + 3), c)
                d.line((x, y, end, y), SNOW)
                d.line((x, y + 3, end, y + 3), STEEL)
    elif name == "meter":
        frame(d, (0, 0, 31, 31), STEEL, INK)
        for i in range(6):
            y = 3 + i * 4
            d.rectangle((3, y, 18, y + 1), MINT if i > 1 else STEEL)
        for x in (22, 24, 26, 28):
            d.line((x, 6, x, 24), GOLD if x == 24 else EDGE)
        d.line((3, 28, 28, 28), STEEL)
    elif name == "pod":
        for x in (6, 15, 24):
            for y in (8, 22):
                d.ellipse((x - 4, y - 4, x + 4, y + 4), fill=INK, outline=EDGE)
                d.ellipse((x - 2, y - 2, x + 2, y + 2), fill="#583e32")
    elif name == "switch":
        for x, col in ((1, "#c04438"), (24, "#258f68")):
            d.rectangle((x, 3, x + 6, 28), col)
        d.ellipse((2, 12, 6, 19), outline=SNOW)
        d.rectangle((26, 12, 27, 19), SNOW)
    elif name == "meal":
        for x, y in ((5, 7), (9, 22), (22, 23), (20, 6), (16, 17), (28, 12)):
            d.line((x, y, x + 2, y + 1), "#40734c", width=2)
    else:
        raise ValueError(name)
    return img


DECALS = {
    "hatch": "shell", "panel": "shell", "door": "porcelain", "vent": "aluminium",
    "split": "porcelain", "manifest": "shell", "quilt": "cloth", "tread": "rubber",
    "cook": "glass", "drain": "aluminium", "display": "glass", "keys": "rubber",
    "meter": "glass", "pod": "slate", "switch": "rubber", "meal": "rice",
}


def save_tile(name):
    base = DECALS.get(name, name)
    img = decal(name, base) if name in DECALS else surface(base)
    rgb, smoothness, f0 = FINISH[base]
    mean = sum(bytes.fromhex(rgb)) // 3
    normal = Image.new("RGBA", img.size)
    spec = Image.new("RGBA", img.size)

    def grain(x, y):
        delta = sum(img.getpixel((x % 32, y % 32))) // 3 - mean
        return max(-14, min(14, delta))

    for y in range(32):
        for x in range(32):
            bump = grain(x, y)
            dx = grain(x - 1, y) - grain(x + 1, y)
            dy = grain(x, y + 1) - grain(x, y - 1)
            if base == "glass":
                dx = dy = bump = 0
            normal.putpixel((x, y), (128 + dx // 2, 128 + dy // 2,
                                      255 + min(0, bump), 249 + bump // 3))
            r, g, b = img.getpixel((x, y))
            glow = {"lens": 208, "ice": 62, "amethyst": 34}.get(name, 0)
            if name in ("display", "meter") and g > 145:
                glow = 113
            if name == "cook" and r > 190 and g < 190:
                glow = 75
            spec.putpixel((x, y), (smoothness + bump, f0, 0, glow))
    for suffix, output in (("", img), ("_s", spec), ("_n", normal)):
        output.save(TILES / (name + suffix + ".png"), compress_level=9)


def save_json(path, data):
    target = ASSETS / (path + ".json")
    target.parent.mkdir(exist_ok=True, parents=True)
    with target.open("w", encoding="utf-8", newline="\n") as stream:
        json.dump(data, stream, separators=(",", ":"))
        stream.write("\n")


# Direction, normal axis, high end, horizontal and vertical UV axes.
FACES = {"north": (2, 0, 0, 1), "east": (0, 1, 2, 1), "south": (2, 1, 0, 1),
         "west": (0, 0, 2, 1), "up": (1, 1, 0, 2), "down": (1, 0, 0, 2)}


class Model:
    def __init__(self):
        self.parts = []

    def __call__(self, material, x, y, z, xx, yy, zz, **overrides):
        low, high = [x, y, z], [xx, yy, zz]
        assert all(-3 <= a < b <= 16 for a, b in zip(low, high))
        assert overrides.keys() <= FACES.keys()
        self.parts.append((low, high, material, overrides))

    def covered(self, low, high, axis, end, u, v):
        plane = (low, high)[end][axis]
        for a, b, _, _ in self.parts:
            if ((a, b)[1 - end][axis] == plane and a[u] <= low[u] and b[u] >= high[u]
                    and a[v] <= low[v] and b[v] >= high[v]):
                return True
        return False

    def write(self, name, particle):
        parts = []
        materials = {particle}
        for low, high, material, overrides in self.parts:
            faces = {}
            for side, (axis, end, u, v) in FACES.items():
                if self.covered(low, high, axis, end, u, v):
                    continue
                mat = overrides.get(side, material)
                materials.add(mat)
                if mat in DECALS:
                    uv = [0, 0, 16, 16]
                else:
                    # Preserve the 32 px/m density on narrow struts and gaskets.
                    uv = [low[u], low[v] + 3 if low[v] < 0 else low[v],
                          high[u], high[v] + 3 if low[v] < 0 else high[v]]
                face = {"texture": "#" + mat, "uv": uv}
                if side == "up" and mat in DECALS:
                    face["rotation"] = 180
                if (low, high)[end][axis] == end * 16 and min(low) >= 0:
                    face["cullface"] = side
                faces[side] = face
            if faces:
                parts.append({"from": low, "to": high, "faces": faces})
        textures = {k: BLOCK + "hab/" + k for k in sorted(materials)}
        textures["particle"] = "#" + particle
        save_json("models/block/" + name, {"parent": "minecraft:block/block",
                                          "textures": textures, "elements": parts})
        return materials


def chair(b):
    # Deck clamps, telescoping carrier and tensioned fabric back.
    for x in (2, 12):
        b("rubber", x, 0, 2, x + 2, .6, 15)
        b("aluminium", x, .6, 2.5, x + 2, 1.25, 14.5)
        for z in (3, 11):
            b("slate", x + .25, 1.25, z, x + 1.75, 4.5, z + 2)
            b("chrome", x + .25, 2, z - .25, x + 1.75, 3, z)
    b("slate", 2, 4.5, 2, 14, 5.5, 15)
    b("shell", 2, 5.5, 2, 14, 6, 15)
    b("cloth", 3, 6, 2, 13, 7, 12, up="quilt")
    b("slate", 2, 6, 13.5, 14, 15.5, 15, south="panel")
    b("shell", 2, 15.5, 13.5, 14, 16, 15)
    b("cloth", 3, 7, 12, 13, 13, 13.5, north="quilt")
    b("rubber", 3, 13, 12.5, 13, 13.5, 13.5)
    b("cloth", 3, 13.5, 12, 13, 16, 13.5)
    for x in (2, 13):
        b("shell", x, 6, 12, x + 1, 16, 13.5)
        b("aluminium", x, 6, 4, x + 1, 9, 5.5)
        b("aluminium", x, 6, 10, x + 1, 9, 12)
        b("saffron", x, 7, 3.7, x + 1, 8, 4)
    for x in (1, 13):
        b("rubber", x, 9, 3, x + 2, 10, 12)


def table(b):
    # Ends of both top laminates run flush so adjacent units join.
    b("rubber", 2, 0, 3, 14, .5, 13)
    b("aluminium", 2, .5, 3, 14, 1, 13, up="panel")
    b("slate", 5, 1, 5, 11, 2.5, 11)
    b("shell", 5.5, 2.5, 5.5, 10.5, 9, 10.5)
    for z in (5, 10.5):
        b("aluminium", 7, 2.5, z, 9, 9, z + .5)
    b("cyan", 5, 9, 5, 11, 9.5, 11)
    b("slate", 5, 9.5, 5, 11, 10, 11)
    b("aluminium", 5, 10, 5, 11, 11, 11)
    b("slate", 0, 11, 0, 16, 11.5, 16)
    b("porcelain", 0, 11.5, 0, 16, 12, 16)
    b("oak", 0, 12, 0, 16, 13, 16)


def locker(b):
    b("shell", 0, 0, 2, 16, 16, 16, south="hatch", up="panel", west="panel", east="panel")
    b("slate", 0, 0, 1.5, 16, 16, 2)
    for x in (0, 15):
        b("aluminium", x, 0, 0, x + 1, 16, 1.5)
    for y in (0, 15):
        b("shell", 1, y, 0, 15, y + 1, 1.5)
    b("porcelain", 1.25, 1.25, .75, 14.75, 14.75, 1.5, north="door")
    for y in (3, 11):
        b("slate", 13.5, y, .25, 14.75, y + 2, .75)
        b("chrome", 13.75, y + .25, 0, 14.5, y + 1.75, .25)
    b("rubber", 2.25, 4.5, .5, 4.5, 11.5, .75)
    for y in (5, 9):
        b("aluminium", 2.75, y, .25, 4, y + 1, .5)
    b("chrome", 2.75, 5, 0, 4, 10, .25)
    b("green", 3, 10.5, .3, 3.75, 11, .5)
    for y in (2.75, 3.75, 4.75):
        b("slate", 6, y, .5, 12.5, y + .5, .75)
        b("aluminium", 6, y + .5, .25, 12.5, y + .75, .75)


def handle(b, x, y, width, z=.25):
    for pos in (x, x + width - .75):
        b("slate", pos, y, z, pos + .75, y + .625, z + .5)
    b("chrome", x, y, z - .25, x + width, y + .625, z)


def cabinet(b, top, accent):
    b("rubber", .5, 0, 1, 15.5, 1, 15.5)
    b("shell", 0, 1, 1.5, 16, top - 1, 16, west="panel", east="panel", south="hatch")
    b("slate", 0, 1, 1.25, 16, top - 1, 1.5)
    for x in (0, 15):
        b("aluminium", x, 1, .5, x + 1, top - 1, 1.25)
    b(accent, 0, top - 1, 0, 16, top - .75, 16)
    b("aluminium", 0, top - .75, 0, 16, top - .5, 16)


def sink(b):
    # The basin is open down to the drain tile.
    cabinet(b, 9, "cyan")
    for x in (1.25, 8.125):
        b("porcelain", x, 1.25, .75, x + 6.625, 7.75, 1.25)
        handle(b, x + 1.25, 6, 4)
    b("chrome", 0, 8.5, 0, 16, 9, 16, up="drain")
    for z, zz in ((0, 2), (12, 16)):
        b("shell", 0, 9, z, 16, 12, zz, up="chrome", north="aluminium" if z else "porcelain")
    for x in (0, 14):
        b("aluminium", x, 9, 2, x + 2, 12, 12, up="chrome")
    b("slate", 6, 12, 12.5, 10, 12.5, 15)
    b("chrome", 7.25, 12.5, 13, 8.75, 15, 14.5)
    b("chrome", 7.25, 15, 9, 8.75, 16, 14.5)
    b("rubber", 7.375, 14.5, 9, 8.625, 15, 10.25)
    for x, side in ((6, "red"), (9, "cyan")):
        b("chrome", x, 12.5, 13, x + 1, 13.5, 14)
        b(side, x, 13.5, 12.5, x + 1, 14, 14.5)


def galley(b):
    cabinet(b, 11, "saffron")
    b("aluminium", 1.25, 1.25, .75, 14.75, 3, 1.25, north="vent")
    b("porcelain", 1.25, 3.25, .75, 14.75, 8.25, 1.25)
    b("rubber", 2.75, 3.75, .5, 13.25, 6.5, .75)
    b("glass", 3.25, 4.25, .375, 12.75, 6, .5)
    b("slate", 4, 4.5, .25, 12, 4.75, .375)
    handle(b, 2.5, 7, 11)
    b("slate", 1.25, 8.5, .75, 14.75, 9.75, 1.25)
    b("glass", 6, 8.625, .5, 10, 9.625, .75)
    for x in (6.5, 7.25, 8, 8.75):
        b("ice" if x < 8 else "slate", x, 8.875, .375, x + .5, 9.375, .5)
    for x in (2.5, 4, 11, 12.5):
        b("chrome", x, 8.625, .25, x + 1, 9.625, .75, north="slate")
        b("saffron", x + .375, 9.125, .125, x + .625, 9.625, .25)
    b("porcelain", 0, 10.5, 0, 16, 11.75, 16)
    b("rubber", 1, 11.75, 1, 15, 12, 15, up="cook")


def meal(b):
    # Placed in air above the table. The retention lip starts at table Y=13.
    b("aluminium", 1, -3, 2, 15, -2.5, 14)
    for z in (2, 13.5):
        b("chrome", 1, -2.5, z, 15, -2, z + .5)
    for x in (1, 14.5):
        b("chrome", x, -2.5, 2.5, x + .5, -2, 13.5)
    b("porcelain", 2, -2.5, 3, 9.75, -2, 12)
    b("rice", 2.5, -2, 3.5, 9.25, -1, 9, up="meal")
    b("salmon", 3.5, -1, 4.5, 8.5, 0, 8)
    b("salmon", 5, 0, 5, 8, .5, 7.5)
    b("shoot", 6.5, .5, 5.5, 7.5, 1, 6.5)
    for x, y, mat in ((2.5, -.5, "leaf"), (4.5, .25, "shoot"), (6.5, 0, "berry")):
        b(mat, x, -2, 9.5, x + 1.875, y, 11.75)
    b("slate", 11, -2.5, 8.5, 14, -2, 11.5)
    b("porcelain", 11, -2, 8.5, 14, 1.5, 11.5, up="coffee")
    for z in (8.5, 11):
        b("porcelain", 11, 1.5, z, 14, 2, z + .5)
    for x in (11, 13.5):
        b("porcelain", x, 1.5, 9, x + .5, 2, 11)
    for y in (-1, .5):
        b("cyan", 10, y, 9.5, 11, y + .5, 10.5)
    b("cyan", 10, -.5, 9.5, 10.5, .5, 10.5)
    for x in (10.75, 13):
        b("chrome", x, -2.5, 3, x + .5, -2, 6.5)
        b("chrome", x - .375, -2.5, 6.5, x + .875, -1.875, 8)


def divider(b):
    # Double skin with a continuous wayfinding stripe and protected edge rails.
    b("slate", 0, 0, 7, 16, 16, 9)
    for z in (6.25, 9):
        b("shell", .75, 1, z, 15.25, 15.5, z + .75, north="split", south="split")
    for x in (0, 15.25):
        b("aluminium", x, 0, 6, x + .75, 16, 7)
        b("aluminium", x, 0, 9, x + .75, 16, 10)
    for z in (6, 9):
        b("rubber", .75, 0, z, 15.25, 1, z + 1)
        b("aluminium", .75, 15.5, z, 15.25, 16, z + 1)


def lamp(b):
    b("rubber", 3, 0, 4, 13, .5, 14)
    b("slate", 3.5, .5, 4.5, 12.5, 1.5, 13.5)
    b("shell", 4, 1.5, 5, 12, 1.75, 11)
    b("green", 6, 1.75, 6, 7.5, 2, 7)
    b("slate", 8, 1.75, 6, 10, 2, 7)
    b("aluminium", 6, 1.5, 11, 10, 3.5, 13.5)
    for x in (6.25, 8.75):
        b("chrome", x, 3.5, 11.5, x + 1, 10, 13)
    b("rubber", 7.75, 3.5, 12, 8.25, 10, 12.5)
    b("slate", 6, 10, 11, 10, 12, 13)
    for x in (6, 9.5):
        b("saffron", x, 10.5, 13, x + .5, 11.5, 13.5)
    b("shell", 3, 11, 2, 13, 12.5, 11)
    b("slate", 4, 12.5, 3, 12, 13, 10, up="vent")
    b("lens", 3.75, 10, 2.5, 12.25, 11, 10)
    for x in (3, 12.25):
        b("aluminium", x, 10, 2, x + .75, 11, 10.5)


def planter(b, stage):
    b("rubber", .5, 0, .5, 15.5, .75, 15.5)
    b("shell", 0, .75, .75, 16, 4.5, 16, west="panel", east="panel")
    b("slate", 0, .75, .5, 16, 4.5, .75)
    b("porcelain", 0, 4.5, 0, 16, 5.25, 16, up="pod")
    for x in (0, 15):
        b("aluminium", x, 5.25, 1, x + 1, 6, 15)
    for z in (0, 15):
        b("cyan", 0, 5.25, z, 16, 6, z + 1)
    for x in (1, 12):
        b("porcelain", x, 1.25, 0, x + 3, 4, .5)
    for i in range(4):
        b("ice" if i <= stage else "rubber", 5 + i * 1.5, 2, 0, 6 + i * 1.5, 3, .5)
    if stage == 0:
        return
    for i, x in enumerate((3.75, 8.25, 12.75)):
        for j, z in enumerate((4.75, 11.75)):
            h = (0, 7, 10, 13)[stage] + ((i + j) % 3) * .5
            b("leaf", x - .375, 5.25, z - .375, x + .375, h, z + .375)
            for k in range(stage):
                y = h - 1 - 2.25 * k
                tint = "shoot" if k == 0 else "leaf"
                span = 1.5 if stage == 1 else 2
                if (i + j + k) % 2 == 0:
                    b(tint, x - span, y, z - .75, x - .375, y + .5, z + .75)
                    b(tint, x + .375, y + .25, z - .75, x + span, y + .875, z + .75)
                    if stage > 1:
                        b(tint, x - span, y + .5, z - .625, x - 1.25, y + 1, z + .625)
                else:
                    b(tint, x - 1, y, z - span, x + 1, y + .75, z - .375)
                    b(tint, x - .75, y + .5, z + .375, x + .75, y + 1, z + span)
            if stage == 3:
                b("shoot", x - .75, h, z - .75, x + .75, h + 1, z + .75)
                b("berry", x - .75, h - 4.5, z - 2, x + .75, h - 3.25, z - .375)


def lab_bench(b):
    cabinet(b, 10, "cyan")
    for y in (1.25, 5.25):
        b("porcelain", 1.25, y, .75, 9.75, y + 3.5, 1.25)
        handle(b, 3, y + 1.75, 5)
    b("slate", 10, 1.25, .75, 14.75, 8.75, 1.25, north="vent")
    b("glass", 10.5, 5, .25, 14.25, 8.25, .75, north="meter")
    b("porcelain", 0, 9.5, 0, 16, 11, 16)
    # Three capped reagents, plus an isolated sample stand.
    b("slate", 2, 11, 10, 9, 11.75, 15)
    for x in (2, 8.5):
        b("aluminium", x, 11.75, 10.25, x + .5, 14, 14.75)
    for z in (10.25, 13.5):
        b("chrome", 2.5, 13, z, 8.5, 13.5, z + .75)
    for x, colour in ((3, "cyan"), (5, "green"), (7, "saffron")):
        b(colour, x, 11.75, 11.5, x + 1, 14, 13)
        b("ice", x, 14, 11.5, x + 1, 15, 13)
        b("slate", x - .25, 15, 11.25, x + 1.25, 15.5, 13.25)
    b("rubber", 10, 11, 7, 14, 11.5, 11)
    b("aluminium", 10.25, 11.5, 7.25, 13.75, 12, 10.75)
    b("amethyst", 10.5, 12, 7.5, 13.5, 14, 10.5)
    b("amethyst", 11, 14, 8, 13, 15.5, 10)
    b("ice", 11, 12.5, 7.375, 11.375, 13.75, 7.5)
    b("chrome", 11, 15.5, 8, 13, 16, 10)


def terminal(b):
    cabinet(b, 8, "cyan")
    b("aluminium", 1.25, 1.25, .75, 14.75, 6.75, 1.25, north="vent")
    b("rubber", 4, 2, .375, 12, 6, .75)
    b("shell", 4.5, 2.5, .125, 11.5, 5.5, .375)
    b("slate", 5, 4, 0, 10, 4.5, .125)
    b("green", 10.25, 4, 0, 11, 4.5, .125)
    b("shell", 0, 7.5, 0, 16, 9, 16)
    b("rubber", 2, 9, 1, 14, 9.5, 8)
    b("slate", 2.25, 9.5, 1.25, 11, 10, 7.75, up="keys")
    for i in range(3):
        b(("saffron", "green", "ice")[i], 11.5, 9.5, 1.5 + 2 * i, 13.5, 10, 3 + 2 * i)
    b("aluminium", 4, 9, 11, 12, 10, 14)
    b("shell", 1, 10, 9.5, 15, 16, 14, south="hatch")
    b("slate", 3, 11, 14, 13, 15, 15, south="vent")
    b("rubber", 1.5, 10.5, 9.25, 14.5, 15.5, 9.5)
    b("glass", 2, 10.75, 9, 12, 15.25, 9.25, north="display")
    b("glass", 12.5, 10.75, 9, 14, 15.25, 9.25, north="meter")


def crate(b):
    b("slate", 2, 1.5, 1.5, 14, 14.5, 14.5)
    for x in (0, 14):
        for z in (0, 14.5):
            b("aluminium", x, 1.5, z, x + 2, 14.5, z + 1.5)
        b("shell", x, 1.5, 1.5, x + 2, 14.5, 14.5, east="panel", west="panel")
    for y in (0, 14.5):
        b("slate", 0, y, 0, 16, y + 1.5, 16, up="panel" if y else "slate")
    for z in (.75, 14.5):
        b("shell", 2, 2, z, 14, 14, z + .75, north="manifest", south="manifest")
    for x in (2.5, 12):
        b("saffron", x, 2, 15.25, x + 1.5, 14, 16)
        for y, yy in ((2, 9), (12, 14)):
            b("saffron", x, y, 0, x + 1.5, yy, .75)
        b("rubber", x - .25, 9, 0, x + 1.75, 12, .75)
    b("rubber", 5, 11.5, .5, 11, 13.5, .75)
    b("aluminium", 5.5, 12, 0, 10.5, 13, .5)


def switch(b, powered):
    b("rubber", 2, 0, 3, 14, .75, 13)
    b("aluminium", 2.5, .75, 3.5, 13.5, 2.25, 12.5)
    b("slate", 3, 2.25, 4, 13, 3, 12, up="switch")
    for x, active, col in ((3.25, powered, "green"), (10.75, not powered, "red")):
        b(col if active else "rubber", x, 1, 3, x + 2, 2, 3.5)
    b("chrome", 5.75, 3, 5.5, 10.25, 4, 10.5)
    b("rubber", 6, 4, 6, 10, 5, 10)
    x = 5 if powered else 7
    b("slate", x, 5, 6.5, x + 4, 6, 9.5)
    b("green" if powered else "red", x, 6, 6.5, x + 4, 7, 9.5)
    x += 0.5 if powered else 3
    b("porcelain", x, 5.5, 6, x + .5, 7, 6.5)


def ladder(b):
    for x in (1, 13):
        for y, yy in ((0, 3), (4, 11), (12, 16)):
            b("aluminium", x, y, 13, x + 2, yy, 15)
        for y in (1, 13):
            b("slate", x - 1, y, 15, x + 3, y + 2, 16)
        for y in (3, 11):
            b("saffron", x, y, 13, x + 2, y + 1, 15)
    for y in (1, 5, 9, 13):
        b("chrome", 3, y, 13.5, 13, y + 1, 15)
        b("rubber", 4, y + 1, 13.5, 12, y + 1.25, 15, up="tread")
        for x in (3, 12):
            b("slate", x, y, 13, x + 1, y + 1, 13.5)


def icon(parts, pitch, yaw):
    # Project the actual geometry so asymmetric and below-origin models
    # have the same inventory margins as a full cube.
    p, y = map(math.radians, (pitch, yaw))
    points = []
    for low, high, _, _ in parts:
        for x, h, z in product(*zip(low, high)):
            u = (x - 8) * math.cos(y) + (z - 8) * math.sin(y)
            v = (h - 8) * math.cos(p) + math.sin(p) * ((x - 8) * math.sin(y) - (z - 8) * math.cos(y))
            points.append((u, v))
    spans = [(min(coords), max(coords)) for coords in zip(*points)]
    scale = round(14.5 / max(b - a for a, b in spans), 3)
    center = [round(-(a + b) * scale / 2, 3) for a, b in spans]
    return {"rotation": [pitch, yaw, 0], "scale": [scale] * 3, "translation": center + [0]}


def generate():
    TILES.mkdir(parents=True, exist_ok=True)
    textures = set()
    for build in (chair, table, locker, sink, galley, meal, divider, lamp, planter, lab_bench,
                  terminal, crate, switch, ladder):
        name = "hab_" + build.__name__
        variants = {}
        states = {planter: range(4), switch: (False, True)}.get(build, (None,))
        for state in states:
            b = Model()
            key, file = "", name
            if state is None:
                build(b)
            else:
                build(b, state)
                prop = "stage" if build is planter else "powered"
                key = "," + prop + "=" + str(state).lower()
                if state:
                    file += "_" + str(state).lower()
            particle = {chair: "cloth", table: "oak", ladder: "aluminium", switch: "slate",
                        crate: "slate", meal: "porcelain"}.get(build, "shell")
            textures.update(b.write(file, particle))
            for i, face in enumerate(("north", "east", "south", "west")):
                variants["facing=" + face + key] = {"model": BLOCK + file, "y": i * 90}
        save_json("blockstates/" + name, {"variants": variants})
        angles = {meal: (48, 155), switch: (36, 154), lamp: (25, 146), ladder: (15, 162),
                  divider: (15, 155), table: (26, 144), galley: (38, 150), sink: (34, 150)}
        view = {"gui": icon(b.parts, *angles.get(build, (25, 150)))}
        if build is meal:
            view.update({"ground": {"translation": [0, 6, 0], "scale": [.4] * 3},
                         "fixed": {"translation": [0, 4, 0], "scale": [.6] * 3}})
        parent = name + ("_3" if build is planter else "")
        save_json("models/item/" + name, {"parent": BLOCK + parent, "display": view})
    for tile in sorted(textures):
        save_tile(tile)
    print(f"Generated 14 fixtures with {len(textures)} albedo, normal and specular sets.")


if __name__ == "__main__":
    generate()
