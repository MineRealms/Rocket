"""Build the Immersive Astra planetary block and item assets from original pixel art.

Requires Pillow. Run with --check to verify the generated files, or --preview
to make a contact sheet outside the committed resource tree.
"""

import argparse
import csv
import hashlib
import io
import json
import random
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont


ROOT = Path(__file__).resolve().parents[1]
FORGE = ROOT / "forge/src/main/resources"
NEOFORGE = ROOT / "neoforge/src/main/resources"
ASSETS = FORGE / "assets/immersiveastra"
CATALOG = json.loads((ROOT / "tools/planet_content_design.json").read_text(encoding="utf-8-sig"))
BARNARD_NAMES = (
    "墨潮沉积岩", "乳光渗流层", "封孔玄釉砖", "琥珀观察窗", "渗液集取座",
    "相态辨识槽", "墨潮取样签", "未知液相样瓶", "辉纹分离片", "异相记录匣",
)
GLAZING = {"geo_venus_04", "geo_europa_04", "geo_barnarda_c_04", "geo_saturn_rings_01"}
MESH = {"geo_proxima_centauri_b_04", "geo_saturn_rings_04"}
SHOVEL = {"geo_saturn_rings_02", "geo_titan_01"}
FACE_SWATCHES = {
    "geo_barnarda_c_02": ((70, 74, 78), (164, 192, 203), (35, 38, 45)),
    "geo_io_02": ((53, 47, 43), (126, 105, 62), (27, 24, 22)),
    "geo_io_03": ((67, 58, 49), (143, 113, 61), (32, 26, 23)),
    "geo_pluto_02": ((108, 108, 130), (221, 181, 211), (53, 52, 79)),
}
FACES = ("north", "east", "south", "west")


def mix(first, second, amount):
    return tuple(round(start + (end - start) * amount) for start, end in zip(first, second))


def shade(color, amount):
    return tuple(min(255, max(0, channel + amount)) for channel in color)


def palette(spec):
    return tuple(tuple(bytes.fromhex(spec[key])) for key in ("base", "accent", "deep"))


def rng_for(key):
    return random.Random(int.from_bytes(hashlib.sha256(key.encode()).digest()[:8], "big"))


def noise_tile(key, color, roughness=14):
    rng = rng_for(key)
    image = Image.new("RGBA", (32, 32))
    coarse = [[rng.randint(-roughness, roughness) for _ in range(8)] for _ in range(8)]
    for y in range(32):
        for x in range(32):
            rough = coarse[y // 4][x // 4] // 2 + rng.randint(-roughness, roughness) // 2
            image.putpixel((x, y), (*shade(color, rough), 255))
    return image, ImageDraw.Draw(image), rng


def geology(block_id, style, swatch, render):
    base, accent, deep = swatch
    image, draw, rng = noise_tile(block_id, base)
    dark = mix(base, deep, 0.75)
    edge = shade(base, 26)
    ink = mix(base, accent, 0.72)
    glint = shade(accent, 36)
    if style in ("layers", "veins"):
        for center in (4, 13, 24, 30):
            lift = rng.randint(-4, 4)
            points = [(x, center + lift * x // 22 + rng.randint(-1, 1)) for x in range(0, 33, 4)]
            if style == "veins":
                points = [(x, (center + x // 2 + y - center) % 34) for x, y in points]
                for point in points[:-1:2]:
                    x, y = point
                    draw.line((x, y, x + 5, y - 4, x + 7, y - 2), fill=ink)
            draw.line(points, fill=dark, width=3)
            draw.line([(x, y - 1) for x, y in points], fill=ink, width=1)
        if block_id.startswith("geo_titan"):
            draw.line((0, 16, 11, 17, 20, 14, 31, 16), fill=deep, width=3)
    elif style in ("breccia", "vesicles", "crystal"):
        for y in range(-2, 34, 7):
            for x in range(-2, 34, 8):
                x0 = x + rng.randint(-2, 2)
                y0 = y + rng.randint(-2, 2)
                chip = rng.randint(3, 8)
                if style == "vesicles":
                    draw.ellipse((x0, y0, x0 + chip, y0 + chip - 2), fill=deep, outline=dark)
                    draw.line((x0 + 2, y0 + chip - 1, x0 + chip - 1, y0 + chip - 2), fill=edge)
                    continue
                draw.polygon(
                    [(x0, y0 + 2), (x0 + chip // 2, y0 - 2), (x0 + chip, y0 + 1),
                     (x0 + chip - 2, y0 + chip), (x0 + 1, y0 + chip + 1)],
                    fill=mix(base, accent, rng.uniform(0.12, 0.56)), outline=dark,
                )
                draw.line((x0 + 1, y0 + 1, x0 + chip // 2, y0 - 1), fill=ink)
        if style == "crystal":
            draw.line((-1, 27, 6, 21, 11, 23, 18, 12, 24, 12, 32, 4), fill=deep, width=2)
            draw.line((-1, 26, 6, 20, 11, 22, 18, 11, 24, 11, 32, 3), fill=glint)
        elif block_id.startswith(("geo_luna", "geo_asteroid_belt", "geo_ganymede")):
            for x, y in [(1, 6), (7, 12), (14, 15), (20, 22), (24, 23), (30, 29)]:
                draw.line((x, y, x + 3, y - 2, x + 5, y - 1), fill=ink)
    elif style in ("salt", "sand", "rime"):
        if style == "rime":
            for x, y in ((5, 3), (24, 9), (10, 24), (27, 28)):
                for radius in (2, 5, 9):
                    draw.arc((x - radius, y - radius, x + radius, y + radius), 5, 330, fill=ink)
                draw.line((x - 2, y, x + 2, y), fill=glint)
                draw.line((x, y - 2, x, y + 2), fill=glint)
        else:
            for _ in range(155):
                x, y = rng.randrange(32), rng.randrange(32)
                cluster = abs(y - (10 + x // 3 + rng.randint(-4, 6))) < 5
                color = rng.choice((edge, dark, ink)) if cluster else rng.choice((edge, dark))
                draw.line((x, y, x + (1 if cluster else 0), y), fill=color)
                if cluster and style == "salt" and rng.randrange(6) == 0:
                    draw.point((x, y), fill=glint)
    elif style in ("brick", "arch", "glaze", "slats"):
        height = {"brick": 8, "arch": 16, "glaze": 8, "slats": 4}[style]
        for row, y in enumerate(range(0, 32, height)):
            offset = -8 if row % 2 else 0
            draw.line((0, y, 31, y), fill=deep)
            for x in range(offset, 32, 16):
                draw.line((x, y, x, y + height - 1), fill=deep)
                draw.line((x + 1, y + 1, x + 14, y + 1), fill=edge)
                if style == "arch":
                    draw.arc((x + 1, y + 3, x + 14, y + 16), 186, 351, fill=ink)
                    draw.line((x + 2, y + 11, x + 1, y + 15), fill=dark)
                    draw.line((x + 13, y + 11, x + 14, y + 15), fill=dark)
                elif style == "glaze":
                    draw.line((x + 3, y + 3, x + 11, y + 3), fill=ink)
                    draw.line((x + 2, y + 4, x + 7, y + 4), fill=mix(base, ink, 0.4))
                for _ in range(4):
                    mark = x + rng.randint(2, 13)
                    draw.point((mark, y + rng.randint(2, height - 1)), fill=dark)
    elif style == "window":
        draw.rectangle((0, 0, 31, 31), outline=deep, width=2)
        draw.rectangle((3, 3, 28, 28), outline=ink)
        draw.rectangle((5, 5, 26, 26), fill=(*accent, 66))
        draw.line((7, 14, 14, 7), fill=(*glint, 188))
        draw.line((7, 20, 20, 7), fill=(*glint, 123))
        for x, y in ((5, 5), (25, 5), (5, 25), (25, 25)):
            draw.rectangle((x, y, x + 1, y + 1), fill=deep)
    elif style == "mesh":
        for y in range(32):
            for x in range(32):
                crossings = (x + y) % 8 == 0 or (x - y) % 8 == 0
                frame = x in (0, 31) or y in (0, 31)
                color = (*deep, 255) if frame else (*ink, 255) if crossings else (0, 0, 0, 0)
                image.putpixel((x, y), color)
    elif style == "fiber":
        for offset in range(0, 32, 4):
            draw.line((0, offset, 31, offset + 2), fill=dark)
            draw.line((offset, 0, offset - 2, 31), fill=edge)
            for shift in range(0, 32, 8):
                draw.line((offset, shift, offset + 3, shift + 1), fill=ink)
    else:
        draw.rectangle((0, 0, 31, 31), outline=deep)
        draw.line((1, 1, 30, 1, 30, 30), fill=edge)
        if style in ("frame", "impact", "shield", "fold", "interlock"):
            draw.polygon(((2, 2), (7, 2), (29, 24), (29, 29), (24, 29), (2, 7)), fill=dark)
            draw.line((4, 3, 28, 27), fill=ink)
            if style != "fold":
                draw.line((28, 3, 4, 27), fill=ink, width=2)
            if style == "frame":
                draw.rectangle((10, 10, 21, 21), fill=deep, outline=edge, width=2)
            if style == "fold":
                draw.line((14, 2, 14, 29, 17, 29, 17, 2), fill=deep)
        if style in ("laminate", "louver", "wainscot", "deck", "duct", "thermal", "seal"):
            spacing = 8 if style in ("laminate", "wainscot") else 5
            for y in range(4, 29, spacing):
                if style == "deck" and y % 2:
                    continue
                draw.rectangle((3, y, 28, y + 2), fill=dark)
                draw.line((4, y + 3, 27, y + 3), fill=ink if y % 3 == 1 else edge)
            if style in ("wainscot", "duct", "seal"):
                draw.rectangle((13, 2, 18, 29), fill=base, outline=deep)
                draw.line((15, 3, 15, 28), fill=ink)
        if style == "interlock":
            draw.polygon(((7, 12), (12, 12), (12, 7), (19, 7), (19, 12), (24, 12),
                          (24, 19), (19, 19), (19, 24), (12, 24), (12, 19), (7, 19)),
                         fill=base, outline=edge)
        for x, y in ((3, 3), (28, 3), (3, 28), (28, 28)):
            draw.point((x, y), fill=glint)

    if render == "translucent" and style != "window":
        for y in range(32):
            for x in range(32):
                r, g, b, _ = image.getpixel((x, y))
                alpha = 148 + ((x * 11 + y * 7) % 80)
                image.putpixel((x, y), (r, g, b, alpha))
    return image


def workstation(block_id, face, motif, swatch):
    base, accent, deep = swatch
    metal = mix(base, (86, 91, 98), 0.51)
    shadow = mix(deep, (21, 24, 30), 0.50)
    image, draw, _ = noise_tile(block_id + face, metal, 7)
    edge = shade(metal, 32)
    ink = shade(accent, 25)
    low = mix(accent, shadow, 0.57)
    draw.rectangle((0, 0, 31, 31), outline=shadow)
    draw.line((1, 29, 1, 1, 30, 1), fill=edge)
    draw.rectangle((3, 3, 28, 28), fill=shadow, outline=shade(metal, -14))
    for x, y in ((2, 2), (29, 2), (2, 29), (29, 29)):
        draw.point((x, y), fill=ink)

    if face == "bottom":
        draw.rectangle((8, 8, 23, 23), fill=metal, outline=edge)
        draw.line((9, 9, 22, 22), fill=shadow, width=3)
        draw.line((22, 9, 9, 22), fill=shadow, width=3)
    elif face == "side":
        draw.rectangle((6, 6, 25, 25), fill=metal, outline=edge)
        for y in range(8, 24, 4):
            draw.rectangle((7, y, 24, y + 1), fill=shadow)
        draw.line((11, 26, 20, 26), fill=low)
    elif face == "top":
        draw.rectangle((6, 6, 25, 25), fill=metal, outline=edge)
        draw.rectangle((8, 8, 23, 23), fill=shadow, outline=low)
        machine_pattern(draw, motif, edge, ink, low, shadow)
    else:
        draw.rectangle((5, 5, 26, 24), fill=mix(metal, shadow, 0.54), outline=edge)
        machine_pattern(draw, motif, edge, ink, low, shadow)
        draw.line((7, 26, 17, 26), fill=low, width=2)
        for x, fill in ((20, ink), (22, edge), (24, low)):
            draw.point((x, 26), fill=fill)
    return image


def machine_pattern(draw, motif, edge, ink, low, shadow):
    # Diagrams are drawn directly at texture resolution for crisp front and top markings.
    if motif in ("anneal", "scrubber", "exchanger", "buffer", "manifold", "phase"):
        for x in (9, 14, 19):
            draw.rectangle((x, 10, x + 3, 20), fill=low, outline=edge)
        if motif == "anneal":
            draw.arc((9, 6, 22, 12), 180, 359, fill=ink)
            draw.line((8, 21, 23, 21), fill=ink, width=2)
        elif motif == "scrubber":
            draw.line((7, 8, 24, 8, 24, 18, 22, 18), fill=ink, width=2)
        elif motif == "exchanger":
            draw.line((8, 12, 21, 12, 21, 17, 10, 17, 10, 21, 23, 21), fill=ink)
        elif motif == "buffer":
            draw.line((9, 11, 21, 19), fill=ink, width=2)
            draw.line((9, 19, 21, 11), fill=ink, width=2)
        elif motif == "manifold":
            draw.line((9, 15, 23, 15), fill=ink, width=2)
            draw.line((15, 15, 15, 22), fill=edge, width=3)
        else:
            draw.line((8, 18, 12, 12, 16, 18, 20, 12, 24, 18), fill=ink)
    elif motif in ("mirror", "target", "crystallizer", "wheel", "mist_dish", "timed_wheel",
                   "seep", "valve", "winch", "well", "siphon"):
        arc_color = ink if motif in ("target", "mist_dish", "crystallizer") else edge
        draw.ellipse((9, 8, 22, 21), fill=shadow, outline=arc_color, width=2)
        if motif in ("target", "wheel", "timed_wheel"):
            points = ((15, 8), (15, 20), (9, 14), (21, 14))
            if motif == "wheel":
                points += ((11, 10), (19, 18), (11, 18), (19, 10))
            for x, y in points:
                draw.line((15, 14, x, y), fill=ink)
            if motif == "target":
                draw.rectangle((20, 11, 23, 13), fill=shadow)
        elif motif == "mist_dish":
            draw.arc((11, 10, 20, 20), 15, 165, fill=ink)
            draw.line((15, 21, 15, 12), fill=edge)
        elif motif == "crystallizer":
            draw.polygon(((11, 15), (15, 10), (20, 15), (15, 19)), fill=low, outline=ink)
        elif motif == "mirror":
            draw.polygon(((12, 17), (16, 10), (19, 11), (18, 17), (14, 19)), fill=ink)
        elif motif == "valve":
            draw.line((8, 14, 24, 14), fill=ink, width=3)
            draw.line((15, 8, 15, 21), fill=edge, width=2)
        elif motif == "winch":
            for x in range(11, 22, 3):
                draw.line((x, 11, x, 18), fill=ink)
            draw.line((21, 17, 21, 22, 18, 22), fill=low)
        elif motif == "well":
            draw.ellipse((12, 11, 19, 18), outline=ink)
            draw.line((15, 9, 15, 20), fill=low)
        elif motif == "siphon":
            draw.line((10, 15, 10, 10, 20, 10, 20, 19, 16, 19), fill=ink, width=2)
        else:
            draw.polygon(((15, 10), (11, 16), (15, 20), (19, 16)), fill=ink)
    elif motif in ("pan", "chute", "trough", "bed", "splitter", "anchor", "float"):
        slopes = {
            "pan": (8, 17, 12, 17, 12, 14, 16, 14, 16, 11, 23, 11),
            "chute": (9, 10, 14, 10, 14, 13, 18, 13, 18, 17, 23, 17),
            "trough": (8, 10, 12, 18, 19, 18, 23, 10),
            "bed": (8, 15, 9, 20, 22, 20, 23, 15),
            "splitter": (15, 10, 15, 14, 10, 20, 8, 20),
            "anchor": (8, 13, 11, 19, 21, 19, 24, 13),
            "float": (8, 17, 12, 16, 16, 18, 20, 17, 24, 18),
        }
        draw.line(slopes[motif], fill=ink, width=2)
        draw.line((10, 22, 21, 22), fill=edge)
        if motif == "splitter":
            draw.line((15, 14, 21, 20, 23, 20), fill=ink, width=2)
        if motif in ("bed", "anchor", "float"):
            draw.line((15, 10, 15, 16), fill=edge, width=2)
            draw.line((11, 12, 20, 12), fill=low)
    elif motif in ("bell", "light_rack", "drill", "lock", "magnetic", "receiver", "logger", "locker"):
        if motif == "bell":
            draw.polygon([(15, 8), (12, 10), (11, 17), (8, 20), (23, 20), (20, 17), (19, 10)],
                         fill=low, outline=ink)
            draw.line((14, 22, 17, 22), fill=edge)
        elif motif == "light_rack":
            draw.rectangle((9, 9, 22, 20), outline=edge)
            draw.line((15, 9, 15, 20), fill=edge)
            draw.line((11, 11, 11, 18), fill=ink, width=2)
            draw.line((18, 12, 18, 18), fill=low, width=2)
        elif motif == "drill":
            draw.polygon([(12, 8), (19, 8), (19, 14), (15, 21), (12, 14)], fill=low, outline=ink)
            draw.line((12, 12, 19, 10), fill=edge)
            draw.line((12, 15, 19, 13), fill=edge)
        elif motif in ("lock", "locker"):
            draw.rectangle((9, 9, 22, 21), fill=low, outline=edge)
            draw.line((15, 9, 15, 21), fill=shadow, width=2)
            draw.line((12, 13, 12, 17), fill=ink)
            draw.line((18, 13, 18, 17), fill=ink)
            if motif == "lock":
                draw.rectangle((11, 14, 20, 16), fill=shadow, outline=ink)
        elif motif == "magnetic":
            draw.ellipse((9, 13, 12, 16), outline=ink)
            draw.rectangle((18, 13, 22, 16), outline=edge)
            draw.polygon(((15, 9), (13, 12), (17, 12)), outline=ink)
            draw.line((15, 13, 15, 22), fill=low)
        elif motif == "receiver":
            draw.arc((8, 9, 22, 22), 8, 172, fill=ink, width=2)
            draw.line((14, 12, 16, 20, 20, 20), fill=edge)
        else:
            draw.rectangle((8, 10, 23, 19), fill=shadow, outline=edge)
            draw.line((10, 16, 12, 16, 14, 12, 16, 17, 18, 15, 21, 15), fill=ink)
    else:
        raise ValueError(f"Unknown workstation motif {motif}")

def item_sprite(key, style, swatch):
    base, accent, deep = swatch
    outline = mix(deep, (16, 20, 29), 0.64)
    body = mix(base, (91, 100, 115), 0.30)
    light = shade(body, 43)
    shine = shade(accent, 33)
    mid = mix(body, accent, 0.47)
    image = Image.new("RGBA", (32, 32))
    draw = ImageDraw.Draw(image)
    rng = rng_for(key)

    if style in ("vial", "bottle", "canister", "dual_tube", "sleeve"):
        if style == "dual_tube":
            draw.polygon(((4, 19), (20, 5), (26, 5), (29, 9), (28, 17), (13, 29), (6, 29), (3, 25)),
                         fill=body, outline=outline, width=2)
            draw.line((6, 20, 21, 7), fill=shine, width=2)
            draw.line((10, 24, 25, 12), fill=mid, width=3)
            draw.ellipse((3, 21, 11, 29), fill=light, outline=outline, width=2)
            draw.ellipse((8, 17, 16, 25), fill=light, outline=outline, width=2)
            draw.point((7, 25), fill=outline)
            draw.point((12, 21), fill=outline)
            return image
        if style == "sleeve":
            draw.polygon(((7, 23), (19, 5), (24, 3), (29, 7), (28, 14), (15, 28), (9, 29)),
                         fill=body, outline=outline, width=2)
            draw.line((10, 24, 22, 7), fill=shine, width=2)
            draw.line((15, 23, 26, 10), fill=mid, width=3)
            draw.ellipse((18, 4, 28, 12), fill=light, outline=outline, width=2)
            draw.ellipse((21, 6, 26, 10), fill=outline)
            draw.line((10, 20, 16, 25), fill=accent, width=2)
            return image
        if style == "vial":
            draw.polygon(((11, 5), (20, 5), (20, 24), (18, 28), (13, 28), (11, 25)),
                         fill=light, outline=outline, width=2)
            draw.rectangle((13, 13, 18, 24), fill=mid)
            draw.point((16, 14), fill=shine)
            draw.line((14, 9, 14, 24), fill=shine)
            draw.rectangle((10, 3, 21, 8), fill=body, outline=outline, width=2)
            if key == "geo_luna_07":
                for y, color in ((14, accent), (18, body), (22, outline)):
                    draw.line((15, y, 18, y), fill=color)
            elif key == "geo_ceres_07":
                draw.line((12, 5, 19, 5), fill=accent)
                draw.point((16, 19), fill=shine)
                draw.point((18, 22), fill=accent)
                draw.point((16, 24), fill=body)
            elif key == "geo_europa_08":
                draw.line((14, 12, 18, 12), fill=accent)
                draw.line((14, 17, 18, 17), fill=body)
                draw.line((14, 21, 18, 21), fill=accent)
            elif key == "geo_venus_07":
                draw.line((15, 22, 18, 22, 16, 16, 18, 14), fill=accent)
        elif style == "bottle":
            draw.polygon(((12, 7), (19, 7), (19, 11), (24, 15), (24, 25), (21, 28),
                          (10, 28), (7, 25), (7, 15), (12, 11)), fill=light, outline=outline, width=2)
            draw.polygon(((9, 18), (14, 17), (21, 19), (22, 21), (22, 25), (10, 25)), fill=mid)
            draw.line((10, 15, 10, 24), fill=shine)
            draw.rectangle((10, 4, 21, 9), fill=body, outline=outline, width=2)
            if key == "geo_mars_07":
                draw.line((12, 21, 19, 21), fill=accent)
                draw.point((19, 17), fill=shine)
            elif key == "geo_barnarda_c_08":
                draw.polygon(((15, 17), (19, 21), (15, 24), (12, 21)), fill=outline, outline=accent)
                draw.point((15, 21), fill=shine)
        else:
            draw.rounded_rectangle((9, 4, 23, 28), 4, fill=body, outline=outline, width=2)
            draw.rectangle((11, 9, 21, 22), fill=light)
            draw.line((12, 10, 12, 21), fill=shine)
            draw.rectangle((13, 13, 19, 19), fill=mid, outline=outline)
            draw.line((15, 18, 15, 15, 18, 15), fill=shine)
            draw.rectangle((14, 2, 18, 5), fill=accent, outline=outline)
            if key == "krypton_cell":
                draw.line((10, 10, 10, 20), fill=accent, width=2)
                draw.line((22, 10, 22, 20), fill=accent, width=2)
                draw.polygon(((15, 15), (16, 13), (18, 16), (17, 18), (15, 17)), fill=shine)
            elif key == "geo_saturn_rings_09":
                for x, y in ((15, 14), (17, 16), (15, 18), (18, 19)):
                    draw.point((x, y), fill=accent)
    elif style in ("grit", "crystals", "shard", "clock_chip", "prism"):
        if style == "grit":
            draw.polygon(((3, 23), (8, 17), (11, 18), (16, 10), (19, 10), (23, 17),
                          (28, 21), (28, 25), (23, 28), (8, 28)), fill=body, outline=outline, width=2)
            for _ in range(36):
                x, y = rng.randrange(6, 27), rng.randrange(12, 27)
                if image.getpixel((x, y))[:3] in (body, light, mid):
                    draw.point((x, y), fill=rng.choice((light, mid, accent, outline)))
            draw.line((8, 23, 12, 20, 14, 20), fill=mid)
        elif style == "crystals":
            for points in [
                ((5, 23), (7, 12), (12, 8), (15, 14), (13, 24)),
                ((11, 24), (12, 9), (17, 3), (22, 8), (23, 22), (19, 28)),
                ((20, 25), (22, 14), (27, 11), (29, 16), (27, 24)),
            ]:
                draw.polygon(points, fill=mid, outline=outline, width=2)
                draw.line(points[:3], fill=shine)
        elif style == "prism":
            draw.polygon(((4, 20), (21, 5), (27, 6), (29, 11), (11, 27), (5, 26)), fill=mid,
                         outline=outline, width=2)
            draw.line((6, 21, 22, 7, 26, 8), fill=shine, width=2)
            draw.line((9, 24, 25, 10), fill=accent)
        else:
            draw.polygon(((4, 19), (9, 10), (19, 5), (27, 7), (26, 15), (22, 23),
                          (12, 27), (7, 26)), fill=mid, outline=outline, width=2)
            draw.polygon(((6, 19), (12, 14), (19, 15), (23, 20), (14, 25)),
                         fill=body, outline=outline)
            draw.line((7, 17, 10, 11, 19, 7, 25, 8), fill=shine)
            if style == "clock_chip":
                draw.ellipse((11, 11, 21, 21), fill=accent, outline=outline)
                draw.line((16, 13, 16, 16, 19, 16), fill=outline)
            else:
                draw.line((13, 13, 19, 16, 17, 22), fill=light)
    elif style in ("pouch", "sack", "gas_bag", "net_bag"):
        draw.polygon(((8, 5), (23, 5), (25, 10), (27, 23), (24, 27), (7, 27), (4, 23), (6, 12)),
                     fill=body, outline=outline, width=2)
        draw.line((7, 22, 8, 13, 10, 8, 22, 8), fill=light)
        draw.line((9, 11, 23, 11), fill=outline, width=2)
        if style == "gas_bag":
            draw.ellipse((9, 12, 23, 25), fill=mid, outline=accent)
            draw.arc((11, 14, 21, 22), 180, 294, fill=shine)
            draw.rectangle((13, 2, 18, 9), fill=accent, outline=outline)
        elif style == "net_bag":
            for offset in range(8, 26, 4):
                draw.line((offset, 12, min(offset + 4, 24), 24), fill=mid)
                draw.line((offset, 24, min(offset + 4, 24), 12), fill=accent)
        else:
            draw.rectangle((11, 15, 20, 21), fill=mid, outline=outline)
            draw.line((12, 18, 19, 18), fill=shine)
            if style == "sack":
                draw.line((13, 3, 18, 3, 20, 9), fill=accent, width=2)
    elif style in ("ring", "gasket", "diaphragm", "dial", "reel"):
        draw.ellipse((4, 6, 27, 26), fill=body, outline=outline, width=2)
        draw.arc((6, 8, 25, 24), 168, 307, fill=shine, width=2)
        if style in ("ring", "gasket"):
            draw.ellipse((10, 12, 21, 20), fill=(0, 0, 0, 0), outline=outline, width=2)
            if style == "ring":
                for x, y in ((8, 11), (21, 11), (10, 23), (22, 21)):
                    draw.rectangle((x, y, x + 1, y + 1), fill=accent)
            else:
                draw.arc((8, 10, 23, 22), 24, 180, fill=light)
        else:
            draw.ellipse((9, 10, 22, 22), fill=mid, outline=outline)
            if style == "dial":
                draw.line((15, 17, 19, 12), fill=shine, width=2)
                draw.point((15, 17), fill=outline)
            elif style == "diaphragm":
                draw.line((10, 15, 15, 18, 20, 13), fill=shine, width=2)
            else:
                draw.line((17, 14, 12, 14, 12, 18, 19, 18, 19, 22, 15, 22, 13, 27, 6, 27),
                          fill=shine, width=2)
    elif style in ("core_case", "crate", "nursery", "water_box", "file"):
        draw.polygon(((4, 12), (10, 6), (25, 6), (28, 10), (28, 22), (23, 27), (4, 27)),
                     fill=body, outline=outline, width=2)
        draw.polygon(((6, 13), (11, 8), (25, 8), (24, 12)), fill=light, outline=outline)
        draw.rectangle((7, 15, 22, 23), fill=mid, outline=outline)
        if style == "nursery":
            for x in (9, 15, 20):
                draw.line((x, 21, x, 17, x + 2, 16), fill=shine)
        elif style == "water_box":
            draw.polygon(((14, 15), (11, 20), (13, 22), (17, 22), (19, 20), (16, 15)), fill=shine)
        elif style == "file":
            for y, end in ((17, 20), (19, 17), (21, 19)):
                draw.line((9, y, end, y), fill=shine)
            draw.line((10, 5, 20, 5), fill=accent, width=2)
        elif style == "crate":
            draw.line((8, 15, 20, 22), fill=shine)
            draw.line((21, 15, 9, 22), fill=light)
        else:
            draw.rectangle((10, 17, 19, 21), fill=outline)
            draw.line((11, 18, 18, 18), fill=shine)
    elif style in ("cartridge", "laminations", "stack", "exchanger", "ceramic_core"):
        draw.polygon(((4, 15), (12, 7), (26, 7), (28, 12), (28, 20), (20, 26), (4, 26)),
                     fill=body, outline=outline, width=2)
        draw.line((6, 15, 13, 9, 25, 9), fill=shine)
        if style == "stack":
            for y in (14, 18, 22):
                draw.line((6, y + 2, 19, y + 2, 26, y - 2), fill=mid, width=2)
        elif style in ("laminations", "exchanger"):
            for x in range(8, 24, 4):
                draw.line((x, 23, x, 15, x + 4, 11), fill=mid, width=2)
            if style == "exchanger":
                draw.line((7, 17, 23, 17, 23, 20, 12, 20, 12, 24), fill=shine)
        else:
            draw.rectangle((7, 17, 21, 22), fill=outline)
            draw.line((9, 19, 20, 19), fill=shine, width=2)
            draw.line((12, 16, 12, 23), fill=accent)
            draw.line((17, 16, 17, 23), fill=accent)
            if style == "ceramic_core":
                draw.ellipse((19, 10, 26, 18), fill=mid, outline=outline)
                draw.point((22, 13), fill=shine)
    elif style in ("paper", "scroll", "cloth", "card", "tag"):
        if style == "tag":
            points = ((5, 18), (16, 6), (24, 6), (28, 11), (28, 16), (17, 26), (9, 26))
        else:
            points = ((5, 8), (26, 7), (27, 23), (24, 27), (5, 26))
        draw.polygon(points, fill=mid, outline=outline, width=2)
        draw.line(((7, 19), (17, 8), (24, 8)) if style == "tag" else ((7, 10), (24, 9)), fill=shine)
        if style == "cloth":
            for x in range(8, 26, 4):
                draw.line((x, 12, x - 1, 23), fill=light)
            for y in range(13, 25, 4):
                draw.line((8, y, 23, y - 1), fill=accent)
        elif style == "tag":
            draw.ellipse((21, 9, 25, 13), fill=(0, 0, 0, 0), outline=outline)
            draw.line((11, 20, 18, 13), fill=accent, width=2)
        else:
            for y, length in ((13, 12), (16, 14), (19, 9), (22, 11)):
                draw.line((8, y, 8 + length, y - 1), fill=outline if style == "scroll" else body)
            if style in ("paper", "card"):
                draw.rectangle((17, 18, 24, 23), fill=body, outline=outline)
                draw.line((18, 22, 22, 19, 23, 19), fill=shine)
            else:
                draw.line((4, 7, 4, 25, 26, 26), fill=light, width=2)
    elif style in ("ruler", "probe", "seal_strip", "buoy", "antenna"):
        draw.polygon(((4, 24), (22, 5), (26, 5), (29, 8), (28, 12), (10, 29), (6, 29)),
                     fill=body, outline=outline, width=2)
        draw.line((7, 24, 23, 7), fill=shine, width=2)
        if style in ("probe", "buoy"):
            draw.ellipse((15, 7, 26, 18), fill=mid, outline=outline, width=2)
            draw.point((20, 10), fill=shine)
            if style == "buoy":
                draw.line((16, 14, 24, 14), fill=accent, width=2)
        elif style == "seal_strip":
            draw.line((8, 26, 25, 10), fill=mid, width=2)
            draw.line((12, 25, 24, 13), fill=accent)
        elif style == "antenna":
            draw.arc((12, 6, 25, 19), 188, 350, fill=mid, width=2)
            draw.arc((8, 3, 30, 22), 188, 352, fill=shine)
        else:
            for x, y in ((10, 22), (14, 18), (18, 14), (22, 10)):
                draw.line((x, y, x + 2, y + 2), fill=outline)
    elif style in ("plate", "reflector", "chip"):
        draw.polygon(((4, 14), (12, 6), (27, 7), (28, 18), (19, 26), (5, 26)), fill=body,
                     outline=outline, width=2)
        draw.polygon(((7, 14), (13, 8), (25, 9), (24, 16), (18, 21), (7, 21)), fill=mid, outline=light)
        if style == "reflector":
            draw.line((9, 18, 15, 11, 22, 11), fill=shine, width=2)
            draw.line((12, 19, 18, 13), fill=accent)
        elif style == "chip":
            for offset in (0, 3, 6):
                draw.line((10, 22 - offset, 16, 16 - offset, 22, 16 - offset), fill=shine)
        else:
            draw.line((10, 17, 14, 13, 18, 16, 22, 12), fill=outline, width=2)
            draw.line((11, 23, 19, 23), fill=shine)
    elif style == "drive":
        draw.polygon(((3, 22), (8, 17), (12, 17), (12, 10), (19, 5), (23, 5),
                      (28, 8), (28, 16), (24, 22), (19, 22), (15, 26), (7, 27)),
                     fill=body, outline=outline, width=2)
        draw.line((13, 11, 20, 6, 24, 7), fill=shine, width=2)
        draw.polygon(((17, 11), (22, 8), (26, 10), (26, 15), (21, 19), (17, 17)),
                     fill=outline, outline=mid, width=2)
        draw.arc((17, 9, 26, 18), 265, 128, fill=shine, width=2)
        draw.line((7, 22, 13, 20, 13, 24), fill=accent, width=2)
        draw.line((5, 23, 8, 21), fill=shine)
    else:
        raise ValueError(f"Unknown item shape {style}")
    return image


def png_bytes(image):
    output = io.BytesIO()
    image.save(output, format="PNG", compress_level=9)
    return output.getvalue()


def json_bytes(payload):
    return (json.dumps(payload, ensure_ascii=False, indent=2) + "\n").encode()


def output_file(path, data, check):
    if path.exists() and path.read_bytes() == data:
        return
    if check:
        raise ValueError(f"Missing or out of date: {path.relative_to(ROOT)}")
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(data)


def place_id(place, slot):
    return f"geo_{place}_{slot:02d}"


def translations():
    with (ROOT / "docs/research/ia-planet-candidates.csv").open(encoding="utf-8-sig", newline="") as source:
        local = list(csv.DictReader(source))
    if len(local) != (len(CATALOG) - 1) * 10:
        raise ValueError("Unexpected number of planetary CSV candidates")
    english = {}
    chinese = {}
    for group, (place, spec) in enumerate(CATALOG.items(), 1):
        for slot, english_name in enumerate(spec["names"], 1):
            if place == "barnarda_c":
                chinese_name = BARNARD_NAMES[slot - 1]
            else:
                entry = local[(group - 1) * 10 + slot - 1]
                if entry["调研编号"] != f"IA-P{group:02d}-{slot:02d}":
                    raise ValueError(f"Unexpected planetary candidate order: {entry['调研编号']}")
                chinese_name = entry["原创候选名"]
            prefix = "block" if slot <= 6 else "item"
            key = f"{prefix}.immersiveastra.{place_id(place, slot)}"
            english[key] = english_name
            chinese[key] = chinese_name
    if len(english) != 160 or len(set(english.values())) != 160 or len(set(chinese.values())) != 160:
        raise ValueError("Planetary translations must have one unique name per entry")
    return {"en_us": english, "zh_cn": chinese}


def item_models_and_art(block_id, sprite, check):
    model = {"parent": "minecraft:item/generated", "textures": {"layer0": f"immersiveastra:item/{block_id}"}}
    output_file(ASSETS / f"models/item/{block_id}.json", json_bytes(model), check)
    output_file(ASSETS / f"textures/item/{block_id}.png", png_bytes(sprite), check)


def block_models_and_art(block_id, slot, spec, check):
    model_key = f"immersiveastra:block/{block_id}"
    model = {"parent": "minecraft:block/cube_all", "textures": {"all": model_key}}
    state = {"variants": {"": {"model": model_key}}}
    render = None
    if block_id in GLAZING:
        render = "translucent"
    elif block_id in MESH:
        render = "cutout"
    if render:
        model["render_type"] = f"minecraft:{render}"
    swatch = FACE_SWATCHES.get(block_id, palette(spec))
    if slot <= 4:
        sprite = geology(block_id, spec["materials"][slot - 1], swatch, render)
        output_file(ASSETS / f"textures/block/{block_id}.png", png_bytes(sprite), check)
    else:
        surfaces = {}
        for face in ("front", "side", "top", "bottom"):
            face_sprite = workstation(block_id, face, spec["machines"][slot - 5], swatch)
            tex_id = f"{block_id}_{face}"
            output_file(ASSETS / f"textures/block/{tex_id}.png", png_bytes(face_sprite), check)
            surfaces[face] = f"immersiveastra:block/{tex_id}"
            if face == "front":
                sprite = face_sprite
        model = {
            "parent": "minecraft:block/cube",
            "textures": dict(particle=surfaces["side"], north=surfaces["front"], south=surfaces["side"],
                             west=surfaces["side"], east=surfaces["side"], up=surfaces["top"],
                             down=surfaces["bottom"]),
        }
        state = {"variants": {
            f"facing={facing}": {"model": model_key, **({"y": quarter * 90} if quarter else {})}
            for quarter, facing in enumerate(FACES)
        }}
    output_file(ASSETS / f"models/block/{block_id}.json", json_bytes(model), check)
    output_file(ASSETS / f"blockstates/{block_id}.json", json_bytes(state), check)
    output_file(ASSETS / f"models/item/{block_id}.json", json_bytes({"parent": model_key}), check)
    return sprite


def loot(block_ids, check):
    for root, directory in ((FORGE, "loot_tables"), (NEOFORGE, "loot_table")):
        for block_id in block_ids:
            item = {"type": "minecraft:item", "name": f"immersiveastra:{block_id}"}
            pool = {"rolls": 1, "entries": [item], "conditions": [{"condition": "minecraft:survives_explosion"}]}
            table = {"type": "minecraft:block", "pools": [pool]}
            output_file(root / f"data/immersiveastra/{directory}/blocks/{block_id}.json", json_bytes(table), check)


def tool_tags(block_ids, check):
    for root, directory in ((FORGE, "blocks"), (NEOFORGE, "block")):
        for tool in ("pickaxe", "shovel"):
            tag = f"planetary_{tool}"
            values = [f"immersiveastra:{block_id}" for block_id in block_ids
                      if (block_id in SHOVEL) == (tool == "shovel")]
            output_file(root / f"data/immersiveastra/tags/{directory}/{tag}.json",
                        json_bytes({"replace": False, "values": values}), check)
            link = f"#immersiveastra:{tag}"
            vanilla = root / f"data/minecraft/tags/{directory}/mineable/{tool}.json"
            payload = json.loads(vanilla.read_text(encoding="utf-8-sig"))
            if link in payload["values"]:
                continue
            payload["values"].append(link)
            output_file(vanilla, json_bytes(payload), check)


def make_preview(path, sprites):
    scale = 2
    pitch = 34 * scale
    sheet = Image.new("RGB", (156 + pitch * 10, 40 + pitch * len(CATALOG)), (40, 43, 52))
    draw = ImageDraw.Draw(sheet)
    font = ImageFont.load_default()
    for column, title in enumerate(("Stratum", "Stratum", "Masonry", "Finish", "Machine", "Machine",
                                    "Survey", "Sample", "Component", "Result")):
        draw.text((155 + column * pitch, 14), title, font=font, fill=(231, 232, 236))
    for row, place in enumerate(CATALOG):
        draw.text((8, 37 + row * pitch + 24), place.replace("_", " ").title(), font=font, fill=(231, 232, 236))
        for index, sprite in enumerate(sprites[place]):
            pos = 155 + index * pitch, 37 + row * pitch
            image = sprite.resize((32 * scale, 32 * scale), Image.Resampling.NEAREST)
            sheet.paste(image, pos, image)
    path.parent.mkdir(parents=True, exist_ok=True)
    sheet.save(path)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="verify generated assets and data")
    parser.add_argument("--preview", type=Path, help="write a PNG contact sheet")
    parser.add_argument("--translations", type=Path, help="write language entries to a separate directory")
    args = parser.parse_args()
    localized = translations()
    if args.translations:
        for language, entries in localized.items():
            output_file(args.translations / f"planetary_{language}.json", json_bytes(entries), False)

    block_ids = []
    sprites = {}
    for place, spec in CATALOG.items():
        sprites[place] = []
        for slot in range(1, 11):
            asset_id = place_id(place, slot)
            if slot <= 6:
                block_ids.append(asset_id)
                sprite = block_models_and_art(asset_id, slot, spec, args.check)
            else:
                sprite = item_sprite(asset_id, spec["items"][slot - 7], palette(spec))
                item_models_and_art(asset_id, sprite, args.check)
            sprites[place].append(sprite)
    for variant, style in (("drive", "drive"), ("cell", "canister")):
        name = f"krypton_{variant}"
        sprite = item_sprite(name, style, ((79, 80, 132), (195, 175, 249), (36, 35, 66)))
        item_models_and_art(name, sprite, args.check)
    loot(block_ids, args.check)
    tool_tags(block_ids, args.check)
    if args.preview:
        make_preview(args.preview, sprites)
    print(f"{'Checked' if args.check else 'Generated'} {len(block_ids)} blocks, "
          f"{len(CATALOG) * 4} items, and two krypton assets")


if __name__ == "__main__":
    main()
