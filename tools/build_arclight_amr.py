"""Rebuild the original Arclight AMR art and first-person clips (Python + Pillow + NumPy).

Run from the repository root with py tools/build_arclight_amr.py. The editable
Blockbench file and both TaCZ geometries share one source in Bedrock coordinates.
Only audio events and TaCZ's standard locomotion are supplied by the installed mod.
"""
import base64
import json
import math
import random
import uuid
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "common/src/main/resources"
ART = ROOT / "art/arclight_amr"
ASSETS = RES / "assets/immersiveastra"
GUN = "arclight_amr"
UV = ASSETS / f"textures/gun/uv/{GUN}.png"
ZERO = (0, 0, 0)


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, separators=(",", ":")) + "\n", encoding="utf-8", newline="\n")


def save(path, image):
    path.parent.mkdir(parents=True, exist_ok=True)
    image.save(path)


# A 4 x 4 atlas of 32px swatches. Panel graphics have a separate, bounded UV
# window so stamps never appear stretched over an edge, barrel or end cap.
PALETTE = {
    "void": "#131b25", "carbon": "#242f40", "steel": "#414f61", "edge": "#788995",
    "ash": "#99adb8", "shell": "#d0d9db", "white": "#eef2eb", "rubber": "#212936",
    "flare": "#ed6024", "sun": "#ffbb47", "ice": "#5cf5ec", "teal": "#176776",
    "serial": "#28313c", "badge": "#e6eeeb", "stripe": "#f77e2f", "cell": "#445061",
}
GLYPH = {
    "A": ("010", "101", "111", "101", "101"), "R": ("110", "101", "110", "101", "101"),
    "C": ("111", "100", "100", "100", "111"), "0": ("111", "101", "101", "101", "111"),
    "5": ("111", "100", "111", "001", "111"), "I": ("111", "010", "010", "010", "111"),
}


def tile(material):
    n = list(PALETTE).index(material)
    return n % 4 * 32, n // 4 * 32


def atlas():
    rng = random.Random(502)
    image = Image.new("RGB", (128, 128))
    for mat, colour in PALETTE.items():
        swatch = Image.new("RGB", (32, 32), colour)
        base = swatch.getpixel((0, 0))
        for y in range(32):
            grain = rng.choice([-2, -1, 0, 1, 2])
            for x in range(32):
                d = grain + rng.randint(-3, 3) + (15 - y) // 3
                if mat == "rubber":
                    d += 7 if (x + y) % 6 == 0 else -5 if (x + y) % 6 == 1 else 0
                if mat in ("steel", "edge", "ash", "shell") and rng.random() < .019:
                    d += rng.choice((-14, 16))
                swatch.putpixel((x, y), tuple(max(0, min(255, p + d)) for p in base))
        draw = ImageDraw.Draw(swatch)

        def label(x, y, word, ink):
            for n, c in enumerate(word):
                for row, line in enumerate(GLYPH[c]):
                    for k, bit in enumerate(line):
                        if bit == "1":
                            draw.point((x + 4*n + k, y + row), ink)

        if mat == "serial":
            draw.line((0, 0, 31, 0), "#718292")
            label(2, 2, "ARC", "#eaf3ef")
            draw.line((15, 4, 17, 4), "#f79e45")
            label(19, 2, "05", "#f79e45")
            for x in [2, 4, 5, 7, 10, 11, 13, 14, 16, 19, 20, 24, 25]:
                draw.line((x, 9, x, 10), "#8199ab")
            draw.rectangle((28, 2, 29, 10), "#61d7cd")
        elif mat == "badge":
            # Rising arc around an orange star, over two service ticks.
            draw.polygon([(2, 13), (8, 2), (11, 2), (5, 13)], "#253444")
            draw.polygon([(11, 6), (15, 13), (8, 13)], "#1a6974")
            draw.rectangle((12, 2, 14, 4), "#f6772d")
            label(18, 4, "IA", "#2e3b49")
            draw.line((17, 11, 29, 11), "#5c707c")
            draw.line((17, 13, 21, 13), "#ec6326")
        elif mat == "stripe":
            for x in range(-15, 40, 10):
                draw.polygon([(x, 0), (x+4, 0), (x+18, 31), (x+14, 31)], "#333945")
        elif mat == "cell":
            draw.rectangle((2, 2, 13, 29), "#1f2a39")
            for i in range(5):
                draw.rectangle((4, 5+5*i, 11, 7+5*i), "#55e5d8" if i < 4 else "#ffc456")
        image.paste(swatch, tile(mat))
    return image


def surfaces(texture):
    # LabPBR. Keep relief local to each swatch so a neighbouring tile never
    # influences the normal of a face. Only the inlaid lights have emission.
    spec = np.zeros((128, 128, 4), dtype=np.uint8)
    normal = np.empty_like(spec)
    colour = np.asarray(texture)
    finish = {"void": (45, 9), "carbon": (71, 10), "rubber": (44, 9), "steel": (128, 230),
              "edge": (165, 230), "ash": (108, 11), "ice": (185, 11), "teal": (149, 11)}
    for mat in PALETTE:
        u, v = tile(mat)
        rect = np.s_[v:v+32, u:u+32]
        rgb = colour[rect]
        gloss, f0 = finish.get(mat, (128, 11))
        height = rgb.mean(axis=2)
        grain = np.clip(height-height.mean(), -13, 13)
        sy, sx = np.gradient(grain * (.8 if mat == "rubber" else .22))
        normal[rect] = np.stack((128-sx, 128+sy, 255+np.minimum(grain, 0)*.45,
                                 250+grain*.32), axis=2).round().astype(np.uint8)
        spec[rect] = gloss, f0, 0, 0
        spec[rect][:, :, 0] = (gloss+grain*.5).round().astype(np.uint8)
        if mat in ("ice", "cell"):
            spec[rect][:, :, 3] = np.where(rgb[:, :, 1] > 175, 93, 0)
    save(UV.with_name(GUN+"_s.png"), Image.fromarray(spec))
    save(UV.with_name(GUN+"_n.png"), Image.fromarray(normal))


def face_uv(material, w, h):
    u, v = tile(material)
    mark = {"serial": (32, 12), "badge": (32, 16), "stripe": (25, 30), "cell": (16, 32)}
    if material in mark:
        w, h = mark[material]
    else:
        w, h = [max(2, min(30, round(n * 6))) for n in (w, h)]
        u, v = u + (32-w)//2, v + (32-h)//2
    return {"uv": [u, v], "uv_size": [w, h]}


def vec(coords):
    return [round(s, 5) for s in coords]


bones = {}
detail = set()


def bone(name, parent=None, pivot=ZERO, rotation=ZERO):
    assert name not in bones and (not parent or parent in bones)
    b = bones[name] = {"name": name, "pivot": list(pivot)}
    if parent:
        b["parent"] = parent
    if rotation != ZERO:
        b["rotation"] = list(rotation)
    return name


def block(group, material, centre, size, *, turn=ZERO, panel=None, fine=False):
    x, y, z = size
    assert min(size) > 0, f"Bad {group} box at {centre}"
    uv = {"north": face_uv(material, x, y), "south": face_uv(material, x, y),
          "up": face_uv(material, x, z), "down": face_uv(material, x, z),
          "east": face_uv(panel or material, z, y), "west": face_uv(panel or material, z, y)}
    c = {"origin": vec(p-s/2 for p, s in zip(centre, size)), "size": vec(size), "uv": uv}
    if turn != ZERO:
        c.update(pivot=vec(centre), rotation=list(turn))
    if fine:
        detail.add(id(c))
    bones[group].setdefault("cubes", []).append(c)


def pair(group, material, centre, size, **opts):
    x, y, z = centre
    for sign in [-1, 1]:
        block(group, material, (x*sign, y, z), size, **opts)


def sleeve(group, material, z1, z2, width, y=9.5):
    # Four overlapping prisms form an octagonal cross section. Staggering end
    # faces by 1/100 unit keeps the exposed ends coplanar-free.
    for i in range(4):
        block(group, material, (0, y, (z1+z2)/2), (width, width*.4142, z2-z1-i*.02),
              turn=(0, 0, i*45), fine=i % 2 == 1)


def rig():
    bone("root", pivot=(0, 7, 12))
    bone("gun", "root", (0, 7, 12))
    for hand, x in (("lefthand", -6), ("righthand", 6)):
        # TaCZ replaces these two guide boxes with the current player's arms.
        bone(hand, "root", (x, 19, 0))
        block(bone(hand+"_pos", hand, (0, 8, 0)), "carbon", (x, 14, 0), (4, 12, 4), fine=True)
    bone("constraint", "gun", (0, 9.5, -10))
    bone("scope_pos", "gun", (0, 11.85, 8))
    bone("shell", "gun", (-1.25, 9.6, 4.25))
    bone("camera", pivot=(3.45, 14.15, 20.9))
    bone("views")
    bone("idle_view", "views", (3.45, 14.15, 20.9), (0, 0, -2))
    bone("iron_view", "views", (0, 13.55, 21))
    bone("refit_view", "views", (42, 7.25, -2.5), (0, 89.9, 0))
    bone("refit_scope_view", "views", (15, 13.2, 11.1), (0, 76, 0))
    bone("positioning")
    bone("ground", "positioning", (0, -3, -2.5))
    bone("fixed", "positioning", (0, 6.5, -2.5), (0, 90, 0))
    bone("thirdperson_hand", "positioning", (0, 6.35, 11.1))


def fore_end():
    g = bone("shroud", "gun")
    block(g, "carbon", (0, 9.35, -8), (2.44, 3.06, 14))
    block(g, "steel", (0, 7.74, -8.4), (2.08, .48, 12.6))
    # Set the short fore and aft fairings off with gaps around the spine.
    for z, length, colour in [(-14.05, 1.92, "ash"), (-12.55, .85, "flare"),
                              (-8.54, 6.94, "shell"), (-3.14, 3.48, "white")]:
        block(g, colour, (0, 9.37, z), (2.74, 2.48, length))
        for sign in [-1, 1]:
            for rim in [-1, 1]:
                block(g, colour, (sign*1.16, 9.37+rim*1.195, z), (.59, .35, length-.025),
                      turn=(0, 0, -sign*rim*45), fine=True)
    for i in range(7):
        z = -11.25 + 1.48*i
        pair(g, "void", (1.39, 9.93, z), (.075, .47, 1.03), turn=(11, 0, 0), fine=True)
        pair(g, "edge", (1.43, 9.75, z-.05), (.035, .08, .88), turn=(11, 0, 0), fine=True)
    pair(g, "steel", (1.393, 8.8, -8.56), (.08, .45, 6.47))
    pair(g, "teal", (1.442, 8.83, -8.56), (.046, .19, 5.83), fine=True)
    for z in [-10.86, -10.47, -10.08]:
        pair(g, "ice", (1.48, 8.83, z), (.05, .185, .22), fine=True)
    pair(g, "shell", (1.395, 8.77, -3.2), (.09, 1.02, 2.55), panel="badge", fine=True)
    for z in [-14.35, -13.7, -11.57, -5.42, -4.45, -1.85]:
        pair(g, "steel", (1.389, 8.47, z), (.09, .25, .25), turn=(45, 0, 0), fine=True)
    for i in range(11):
        block(g, "rubber", (0, 7.45, -12.7+i*.83), (2.23, .23, .54), fine=True)
    # Compact folded monopods under the leading edge.
    for sign in [-1, 1]:
        block(g, "steel", (sign*1.05, 7.52, -14.05), (1, 1.58, 1.67))
        block(g, "ash", (sign*1.58, 7.49, -14.04), (.2, .85, .85), turn=(45, 0, 0), fine=True)
        block(g, "carbon", (sign*1.71, 7.49, -14.04), (.09, .56, .56), turn=(45, 0, 0), fine=True)
        block(g, "steel", (sign*1.08, 7.03, -17.1), (.66, .67, 5))
        block(g, "edge", (sign*1.08, 7.03, -20.65), (.48, .49, 2.35))
        block(g, "flare", (sign*1.08, 7.03, -19.54), (.69, .72, .4), fine=True)
        block(g, "rubber", (sign*1.08, 7.03, -22), (.97, 1.27, .72), turn=(-12, 0, 0))
    g = bone("gun_barrel", "gun", (0, 9.5, -15))
    sleeve(g, "steel", -28.9, -14.93, 1.51)
    sleeve(g, "edge", -16.55, -15.05, 2.14)
    sleeve(g, "carbon", -17.1, -16.56, 1.98)
    sleeve(g, "flare", -17.44, -17.1, 1.85)
    sleeve(g, "carbon", -27.82, -26.6, 1.94)
    sleeve(g, "edge", -28.54, -27.83, 2.14)
    for y in [9.34, 9.66]:
        pair(g, "void", (.75, y, -21.97), (.075, .16, 8.37), fine=True)
    # Open side ports, enamel top bridge and a dark recessed muzzle.
    block(g, "carbon", (0, 9.5, -30.96), (1.04, 1.95, 5.04))
    for y in [8.35, 10.65]:
        block(g, "steel", (0, y, -30.96), (3.25, .52, 5.08))
        block(g, "ash", (0, y+.31*(1 if y > 9 else -1), -31), (2.48, .15, 4.89), fine=True)
    for z in [-33.23, -31.75, -30.31, -28.87]:
        pair(g, "edge", (1.35, 9.5, z), (.56, 2, .44), turn=(9, 0, 0))
    block(g, "carbon", (0, 9.5, -33.5), (3.04, 2.47, .42))
    sleeve(g, "edge", -33.96, -33.61, 2.02)
    sleeve(g, "void", -34, -33.8, 1.52)
    bone("muzzle_flash", g, (0, 9.5, -34.07))


def chassis():
    g = bone("receiver", "gun")
    block(g, "carbon", (0, 9.08, 6.77), (2.8, 3.83, 16.35))
    block(g, "edge", (0, 10.95, 6.8), (2.45, .39, 16.75))
    block(g, "steel", (0, 7, 3.8), (2.87, .97, 9.88))
    for z, length, material in [(-.78, 1.23, "flare"), (3.98, 8.12, "shell"),
                                 (8.48, .67, "ash"), (11.46, 4.97, "white"), (14.5, .87, "steel")]:
        pair(g, material, (1.39, 8.43, z), (.39, 2.06, length))
        pair(g, material, (1.39, 10.55, z), (.32, .43, length))
    pair(g, "white", (1.57, 8.42, 11.42), (.085, 1.81, 4.62), panel="badge")
    pair(g, "carbon", (1.6, 8.49, 3.97), (.09, 1.65, 6.18), panel="serial")
    pair(g, "edge", (1.4, 9.87, 10.84), (.18, .74, 8.06))
    pair(g, "void", (1.515, 9.89, 5.26), (.18, .77, 10.28))
    for z in [-.77, .35, 7.52, 8.47, 14.46]:
        pair(g, "steel", (1.61, 8.8, z), (.12, .3, .3), turn=(45, 0, 0), fine=True)
        pair(g, "void", (1.65, 8.8, z), (.095, .16, .16), fine=True)
    for i in range(4):
        pair(g, "carbon", (1.51, 9.89, 11.68+i*.66), (.055, .4, .28), turn=(23, 0, 0), fine=True)

    g = bone("bolt", "gun", (0, 9.89, 4))
    pair(g, "edge", (1.61, 9.89, 3.13), (.095, .57, 5.8))
    block(g, "steel", (2.02, 9.89, 5.36), (1.22, .43, .63))
    block(g, "carbon", (2.67, 9.89, 5.68), (.61, .8, 1.52))
    block(g, "flare", (2.68, 9.89, 6.41), (.62, .76, .19), fine=True)
    block(g, "sun", (-1.68, 9.89, 2.16), (.06, .39, 1.87), fine=True)

    g = bone("rail", "gun")
    block(g, "steel", (0, 11.17, .11), (1.62, .66, 29.97))
    block(g, "carbon", (0, 11.43, .1), (1.19, .46, 29.94))
    for i in range(40):
        block(g, "steel", (0, 11.68, -14.5+i*.75), (1.52, .34, .49), fine=True)
    # Stepped sight guards leave the sight line at x=0 and y=13.55 clear.
    # TaCZ automatically hides the entire "sight" subtree under an attached scope.
    g = bone("sight", "gun")
    for z in [-13.56, 12.52]:
        block(g, "carbon", (0, 11.99, z), (2.03, .55, 1.54))
        block(g, "edge", (0, 12.28, z), (1.75, .25, 1.32))
    pair(g, "steel", (.72, 13.05, -13.56), (.24, 1.46, .73))
    block(g, "carbon", (0, 12.88, -13.56), (.25, 1.09, .42))
    block(g, "carbon", (0, 12.76, 12.52), (1.71, .8, .8))
    pair(g, "carbon", (.51, 13.37, 12.52), (.53, .54, .61))
    pair(g, "edge", (.8, 13.22, 12.52), (.13, .78, .76), fine=True)
    led = bone("sight_illuminated", g)
    pair(led, "ice", (.44, 13.55, 12.794), (.22, .16, .145), fine=True)
    block(led, "sun", (0, 13.4, -13.56), (.16, .34, .44))

    # A recessed well surrounds the removable magazine.
    g = bone("well", "gun")
    pair(g, "ash", (1.37, 6.34, 3.51), (.44, 1.95, 8.57))
    pair(g, "carbon", (1.39, 5.48, 3.51), (.46, .39, 8.73))
    pair(g, "steel", (1.58, 6.4, 3.42), (.09, .66, 6.78), fine=True)
    for z in [-.65, 7.65]:
        block(g, "steel", (0, 6.29, z), (2.79, 2, .59))
    for z in [6.18, 6.57, 6.96]:
        pair(g, "flare", (1.64, 6.4, z), (.05, .62, .2), turn=(18, 0, 0), fine=True)

    mag = bone("magazine", "gun", (0, 3.6, 3.46))
    g = bone("mag_standard", mag, (0, 3.6, 3.46))
    block(g, "steel", (0, 3.17, 3.51), (2.16, 6.93, 7.43))
    block(g, "carbon", (0, -.32, 3.51), (2.49, .73, 7.65))
    block(g, "flare", (0, .21, 3.51), (2.36, .39, 7.59))
    for i in range(3):
        pair(g, "carbon", (1.125, 2.68, .48+i*1.29), (.17, 4.39, .62))
        pair(g, "edge", (1.19, 2.68, .66+i*1.29), (.11, 3.81, .165), fine=True)
    pair(g, "carbon", (1.157, 2.72, 5.65), (.2, 3.85, 1.91), panel="cell")
    block(bone("bullet_in_mag", mag), "sun", (0, 6.73, 3.6), (.73, .6, 6.11), fine=True)

    g = bone("grip", "gun")
    block(g, "steel", (0, 6.83, 11.49), (1.88, 1.16, 6.45))
    block(g, "carbon", (0, 3.86, 12.73), (1.79, 6.47, 2.44), turn=(16, 0, 0))
    pair(g, "rubber", (.91, 3.59, 12.83), (.11, 4.67, 2.01), turn=(16, 0, 0), fine=True)
    block(g, "edge", (0, .94, 13.6), (2, .78, 2.89), turn=(7, 0, 0))
    block(g, "steel", (0, 4.29, 9.71), (.9, .4, 3.65))
    block(g, "steel", (0, 4.99, 8.26), (.86, 1.75, .4), turn=(24, 0, 0))
    block(bone("trigger", g, (0, 6.26, 10.1)), "flare", (0, 5.62, 10.07), (.4, 1.38, .46),
          turn=(17, 0, 0), fine=True)


def stock():
    g = bone("stock", "gun")
    block(g, "steel", (0, 8.89, 20.49), (2.1, 2.39, 11.86))
    block(g, "ash", (0, 8.72, 15.41), (2.95, 3.62, 1.24))
    block(g, "flare", (0, 8.7, 16.34), (2.67, 3.12, .58))
    block(g, "shell", (0, 9.4, 21.54), (2.78, 2.39, 9.61))
    block(g, "rubber", (0, 10.63, 21.62), (2.63, .48, 9.15))
    pair(g, "ash", (1.39, 9.56, 20.93), (.12, .82, 7.37), fine=True)
    pair(g, "carbon", (1.46, 9.56, 20.72), (.06, .41, 6.18), fine=True)
    for z in [18.18, 19.02, 19.86, 20.7, 21.54, 22.38, 23.22]:
        pair(g, "edge", (1.471, 9.56, z), (.09, .25, .17), fine=True)
    block(g, "edge", (0, 6.43, 18.75), (1.89, 1.33, 7.76), turn=(-27, 0, 0))
    block(g, "carbon", (0, 5.07, 24.53), (1.71, 1.39, 6.08))
    block(g, "ash", (0, 5.07, 24.53), (1.85, .89, 4.49), fine=True)
    block(g, "shell", (0, 7.24, 27.26), (2.79, 6.73, 2.12))
    pair(g, "flare", (1.42, 7.25, 27.27), (.1, 5.77, 1.52), panel="stripe")
    block(g, "carbon", (0, 7.16, 28.72), (3.02, 7.68, 1.03))
    block(g, "rubber", (0, 7.18, 29.47), (2.91, 7.41, .55))
    for i in range(9):
        block(g, "steel", (0, 4.19+.75*i, 29.75), (2.53, .21, .1), fine=True)


def track(*frames):
    return {str(round(t, 4)): list(v) for t, v in frames}


def motion(*frames):
    return {channel: track(*[(k[0], k[i]) for k in frames])
            for i, channel in enumerate(("position", "rotation"), 1)}


LEFT = (7.9, -12.45, -6.55), (98, -30, -134)
RIGHT = (-6.8, -14.25, 12.45), (99, 5, -178)


def arm(*frames):
    return {**motion(*frames), "scale": [1, 1.5, 1]}


def clip(length, parts, sounds=(), loop=False):
    result = {"animation_length": length, "bones": parts}
    if sounds:
        result["sound_effects"] = {str(t): {"effect": f"tacz:m107/m107_{event}"} for t, event in sounds}
    if loop:
        result["loop"] = True
    return result


def reload_clip(empty):
    # Both actions follow the same transfer. The left wrist follows the magazine
    # pivot until it seats, then moves up to release the bolt on an empty reload.
    transfer = [
        (.56, ZERO, ZERO), (.75, (0, -.8, 0), ZERO), (.93, (0, -4.1, 0), ZERO),
        (1.17, (1.4, -8.1, -.6), (-12, -8, 6)), (1.4, (3.5, -14, 1), (-25, -14, 10)),
        (1.66, (4.5, -15, -2), (-20, 15, 14)), (1.94, (1.8, -7, -.7), (-9, 4, 5)),
        (2.18, (.16, -3, 0), (-2, 0, 0)), (2.32, (0, -2.7, 0), ZERO),
        (2.48, (0, .14, 0), ZERO), (2.52, ZERO, ZERO)]
    hand = [(0, *LEFT), (.24, (9.3, -14.8, -3.1), (94, -11, -157))]
    for t, (x, y, z), (rx, ry, rz) in transfer:
        hand.append((t, (x+7.65, y-16.25, z+3.55), (rx+100, ry-11, rz-150)))
    duration = 4.25 if empty else 3.2
    root = [(0, ZERO, ZERO), (.31, (1, .7, -1.8), (-8, -7, 17)),
            (.65, (1.6, 1.2, -2.3), (-11, -9, 24)), (1.02, (1.3, .7, -2.1), (-9, -6, 21)),
            (1.63, (1.6, .95, -1.95), (-11, -7, 22)), (2.35, (1.4, .6, -2.1), (-7, -7, 19)),
            (2.48, (1.4, 1.12, -2.3), (-9, -7, 21)), (2.62, (1.4, .81, -2.15), (-8, -6, 19))]
    sounds = [(0, "reload_up"), (.51, "reload_magrelease"), (.76, "reload_magout"),
              (1.33, "reload_arm"), (2.02, "reload_magin_01"), (2.39, "reload_magin_02")]
    parts = {"magazine": motion(*transfer)}
    if empty:
        hand.extend([(2.89, (10.66, -12.8, 7.3), (77, 4, -167)), (3.22, (9, -9.6, 9.6), (88, -8, -165)),
                     (3.43, (9, -9.6, 10), (87, -8, -165)), (3.55, (9.8, -10.7, 7), (92, -16, -148))])
        root.extend([(3.15, (1.6, -.8, -3.5), (-4, -12, 11)), (3.45, (1.4, -.9, -3), (-2, -12, 10)),
                     (3.59, (1.5, -.65, -3.6), (-4, -12, 8))])
        parts["bolt"] = {"position": track((0, (0, 0, 4)), (3.22, (0, 0, 4)), (3.42, (0, 0, 4.4)),
                                             (3.55, ZERO), (3.59, (0, 0, .21)), (3.62, ZERO))}
        sounds.extend([(3.16, "reload_empty_fast_pullbolt"), (3.43, "reload_empty_charge")])
    hand.extend([(duration-.34, (9.65, -14.68, -2.5), (91, -17, -157)), (duration-.07, *LEFT)])
    root.extend([(duration-.16, (-.1, -.2, .13), (1, .65, -2)), (duration, ZERO, ZERO)])
    parts.update(root=motion(*root), lefthand=arm(*hand), righthand=arm((0, *RIGHT)))
    sounds.append((round(duration-.48, 2), "reload_end"))
    return clip(duration, parts, sounds)


def clips():
    rest = {"lefthand": arm((0, *LEFT)), "righthand": arm((0, *RIGHT)),
            "constraint": {"rotation": [.2, .18, .2], "position": [.18, .14, .23]}}
    animations = {
        "static_idle": clip(.1, rest, loop=True),
        "static_bolt_caught": clip(.1, {"bolt": {"position": [0, 0, 4]}}, loop=True),
        "draw": clip(1.05, {
            "root": motion((0, (-4, -12, 5), (-54, -29, -21)), (.28, (-2, -6, 2), (-36, -11, -15)),
                           (.56, (.1, -.6, -1.2), (-8, 1, 4)), (.8, (0, .24, 0), (3, 1, 1)), (1.05, ZERO, ZERO)),
            "righthand": rest["righthand"],
            "lefthand": arm((0, (10, -17, 1), (69, -8, -143)), (.36, (9.8, -15, -4), (88, -21, -155)),
                            (.68, *LEFT))}),
        "put_away": clip(.75, {
            "root": motion((0, ZERO, ZERO), (.2, (.4, -.2, -.2), (-4, 1, 4)),
                           (.45, (-1.5, -4, 1.5), (-24, -9, -6)), (.75, (-5, -14, 5), (-56, -31, -21))),
            "righthand": rest["righthand"],
            "lefthand": arm((0, *LEFT), (.32, (8.4, -13.7, -4.8), (91, -24, -129)),
                            (.68, (11, -18, 1), (70, -11, -166)))}),
        "shoot": clip(.53, {
            "root": motion((0, ZERO, ZERO), (.035, (0, -.44, 1.8), (2.7, -.24, .35)),
                           (.095, (0, -.25, 2.25), (5.7, -.6, .48)), (.22, (0, .22, .45), (1, -.28, .2)),
                           (.33, (0, -.11, -.12), (-.62, .11, -.15)), (.53, ZERO, ZERO)),
            "trigger": {"rotation": track((0, ZERO), (.05, (-12, 0, 0)), (.24, ZERO))},
            "bolt": {"position": track((0, ZERO), (.072, (0, 0, 4)), (.18, ZERO), (.21, (0, 0, .12)), (.24, ZERO))},
            "gun_barrel": {"position": track((0, ZERO), (.06, (0, 0, .87)), (.29, ZERO))},
            "camera": {"rotation": track((0, ZERO), (.04, (.75, .14, -.5)), (.15, (-.28, -.11, .13)), (.4, ZERO))}}),
        "reload_tactical": reload_clip(False), "reload_empty": reload_clip(True),
    }
    for empty in [False, True]:
        yaw = 31 if empty else 40
        animations["inspect_empty" if empty else "inspect"] = clip(3.9, {
            "root": motion((0, ZERO, ZERO), (.51, (2.1, .4, -6.5), (-9, -yaw, 16)),
                           (1.56, (2.5, .62, -6), (-6, -yaw-4, 13)), (1.98, (1, .2, -8), (-2, -12, -8)),
                           (2.52, (1.2, .11, -5.9), (3, 18, -23)), (3.25, (1.5, -.31, -6.5), (6, 22, -18)),
                           (3.76, (-.15, -.2, .28), (-2, 0, 1)), (3.9, ZERO, ZERO)),
            "lefthand": rest["lefthand"], "righthand": rest["righthand"]},
            [(.08, "inspect_01"), (1.85, "inspect_grabrotate"), (3.32, "inspect_end")])
    return animations


def geometry(lod):
    output = []
    for name, b in bones.items():
        if lod and "hand" in name and name != "thirdperson_hand":
            continue
        part = {k: v for k, v in b.items() if k != "cubes"}
        cubes = [c for c in b.get("cubes", []) if not lod or id(c) not in detail]
        if cubes:
            part["cubes"] = cubes
        output.append(part)
    desc = {"identifier": "geometry.arclight_amr" + ("_lod" if lod else ""),
            "texture_width": 128, "texture_height": 128,
            "visible_bounds_width": 6, "visible_bounds_height": 4, "visible_bounds_offset": [0, .5, 0]}
    return {"format_version": "1.12.0", "minecraft:geometry": [{"description": desc, "bones": output}]}


def icon(texture, width, height, tilt=0):
    """Orthographic textured rasterization of our boxes, also used for the HUD silhouette."""
    colours = np.asarray(texture)
    y, z, t = map(math.radians, (16 if tilt else 0, 19 if tilt else 0, tilt))
    right = np.array([math.sin(z), 0, math.cos(z)])
    eye = np.array([math.cos(z)*math.cos(y), math.sin(y), -math.sin(z)*math.cos(y)])
    down = np.cross(eye, right)
    camera = np.stack((right*math.cos(t)-down*math.sin(t), right*math.sin(t)+down*math.cos(t), eye))
    surf = []
    for name, b in bones.items():
        if name.endswith("hand_pos"):
            continue
        for c in b.get("cubes", []):
            extent = np.array(c["size"])
            p = np.array(c["origin"])+extent/2
            a, _, r = map(math.radians, c.get("rotation", ZERO))
            sa, ca, sr, cr = math.sin(a), math.cos(a), math.sin(r), math.cos(r)
            axes = np.array([[cr, sr, 0], [-sr*ca, cr*ca, -sa], [-sr*sa, cr*sa, ca]])
            for idx, (positive, negative) in enumerate((("east", "west"), ("up", "down"), ("south", "north"))):
                sign = 1 if axes[idx] @ eye > 0 else -1
                normal = axes[idx]*sign
                if normal @ eye < .0001:
                    continue
                face = c["uv"][positive if sign > 0 else negative]
                u, v = [(2, 1), (2, 0), (0, 1)][idx]
                centre = p + normal*extent[idx]*.5
                du, dv = axes[u]*extent[u], -axes[v]*extent[v]
                points = np.array([centre-(du+dv)/2, centre+(du-dv)/2, centre+(dv-du)/2, centre+(du+dv)/2])
                light = .79+.18*normal[0]+.35*normal[1]-.13*normal[2]
                surf.append((points @ camera.T, face, light))
    scale = 4 if width < 500 else 1
    size = np.array([width, height])*scale
    low, high = np.min([s[0] for s in surf], (0, 1)), np.max([s[0] for s in surf], (0, 1))
    factor = min((size - 2*scale)/(high-low)[:2])
    pixels = np.zeros((size[1], size[0], 4), dtype=np.uint8)
    depth = np.full(pixels.shape[:2], -np.inf)
    for points, face, light in surf:
        points[:, :2] = (points[:, :2]-(low+high)[:2]/2)*factor + size/2
        x, y = np.floor(points.min(0)[:2]).astype(int)
        right, bottom = np.ceil(points.max(0)[:2]).astype(int)
        a, u, v = points[0], points[1]-points[0], points[2]-points[0]
        yy, xx = np.mgrid[y:bottom, x:right]
        s, t = np.linalg.inv(np.stack([u[:2], v[:2]], 1)) @ np.stack(
            [(xx+.5-a[0]).ravel(), (yy+.5-a[1]).ravel()])
        s, t = s.reshape(xx.shape), t.reshape(xx.shape)
        z = a[2]+s*u[2]+t*v[2]
        mask = (s >= 0) & (t >= 0) & (s < 1) & (t < 1) & (z > depth[yy, xx])
        if not mask.any():
            continue
        xi, yi = xx[mask], yy[mask]
        tx, ty = face["uv"]
        w, h = face["uv_size"]
        rgb = colours[(ty+t[mask]*h).astype(int), (tx+s[mask]*w).astype(int)]
        pixels[yi, xi, :3] = np.clip(rgb*light, 0, 255)
        pixels[yi, xi, 3] = 255
        depth[yi, xi] = z[mask]
    img = Image.fromarray(pixels)
    if not tilt:
        img = img.convert("L").point(lambda c: round(115 + c*.53)).convert("RGBA")
        img.putalpha(Image.fromarray(pixels[:, :, 3]))
    return img.resize((width, height), Image.Resampling.LANCZOS)


def blockbench(animations):
    """Keep an editable, portable .bbmodel with its source texture embedded."""
    def uid(key):
        return str(uuid.uuid5(uuid.NAMESPACE_URL, f"immersiveastra:{GUN}/{key}"))

    def mirror(p):
        return [-p[0], p[1], p[2]]

    def angles(r):
        return [-r[0], -r[1], r[2]]

    groups, elements, outliner, clips_bb = {}, [], [], []
    for name, b in bones.items():
        node = {"name": name, "origin": mirror(b["pivot"]), "uuid": uid(name),
                "rotation": angles(b.get("rotation", ZERO)), "children": [], "isOpen": False}
        groups[name] = node
        branches = groups[b["parent"]]["children"] if "parent" in b else outliner
        branches.append(node)
        for i, c in enumerate(b.get("cubes", [])):
            start = mirror(c["origin"])
            start[0] -= c["size"][0]
            end = [a+b for a, b in zip(start, c["size"])]
            key = f"{name}_{i:03d}"
            faces = {}
            for side, face in c["uv"].items():
                u, v = face["uv"]
                w, h = face["uv_size"]
                uv = [u, v, u+w, v+h]
                if side in ["up", "down"]:
                    uv = [u+w, v+h, u, v]
                faces[side] = {"uv": uv, "texture": 0}
            elements.append({"name": key, "uuid": uid(key), "type": "cube", "box_uv": False,
                             "from": vec(start), "to": vec(end), "origin": mirror(c.get("pivot", b["pivot"])),
                             "rotation": angles(c.get("rotation", ZERO)), "faces": faces})
            node["children"].append(uid(key))

    for clip_name, data in animations.items():
        animators = {}
        for name, channels in data["bones"].items():
            frames = []
            for channel, keys in channels.items():
                if not isinstance(keys, dict):
                    keys = {"0": keys}
                for time, xyz in keys.items():
                    point = dict(zip("xyz", map(str, xyz)))
                    frames.append({"channel": channel, "time": float(time), "data_points": [point],
                                   "uuid": uid(f"{clip_name}/{name}/{channel}/{time}"), "interpolation": "linear"})
            animators[uid(name)] = {"name": name, "type": "bone", "keyframes": frames}
        if "sound_effects" in data:
            frames = [{"channel": "sound", "time": float(t), "data_points": [e],
                       "uuid": uid(f"{clip_name}/fx/{t}")} for t, e in data["sound_effects"].items()]
            animators["effects"] = {"name": "Effects", "type": "effect", "keyframes": frames}
        clips_bb.append({"name": clip_name, "uuid": uid(clip_name), "length": data["animation_length"],
                         "loop": "loop" if data.get("loop") else "once", "animators": animators})

    texture = {"name": UV.name, "id": "0", "uuid": uid("texture"), "mode": "bitmap",
               "width": 128, "height": 128, "uv_width": 128, "uv_height": 128,
               "source": "data:image/png;base64," + base64.b64encode(UV.read_bytes()).decode()}
    return {"meta": {"format_version": "4.10", "model_format": "bedrock", "box_uv": False},
            "name": GUN, "model_identifier": GUN, "visible_box": [6, 4, .5],
            "resolution": {"width": 128, "height": 128}, "elements": elements, "outliner": outliner,
            "textures": [texture], "animations": clips_bb}


def validate(animations):
    data = json.loads((RES / f"data/immersiveastra/data/guns/{GUN}_data.json").read_text(encoding="utf-8"))
    for name in ("draw", "put_away"):
        assert animations[name]["animation_length"] == data[name+"_time"]
    for style in ("empty", "tactical"):
        action = animations["reload_"+style]
        assert action["animation_length"] == data["reload"]["cooldown"][style]
        channel = "bolt" if style == "empty" else "magazine"
        assert max(map(float, action["bones"][channel]["position"])) == data["reload"]["feed"][style]
    for action in animations.values():
        assert action["bones"].keys() <= bones.keys()
    for b in bones.values():
        for c in b.get("cubes", []):
            for face in c["uv"].values():
                for start, size in zip(face["uv"], face["uv_size"]):
                    assert 0 <= start < start+size <= 128 and start % 32 + size <= 32


def main():
    rig()
    fore_end()
    chassis()
    stock()
    animations = clips()
    validate(animations)
    texture = atlas()
    surfaces(texture)
    save(UV, texture)
    save(ASSETS / f"textures/gun/slot/{GUN}.png", icon(texture, 64, 64, 27))
    save(ASSETS / f"textures/gun/hud/{GUN}.png", icon(texture, 384, 128))
    write(ART / f"{GUN}.bbmodel", blockbench(animations))
    write(ASSETS / f"geo_models/gun/{GUN}_geo.json", geometry(False))
    write(ASSETS / f"geo_models/gun/lod/{GUN}.json", geometry(True))
    write(ASSETS / f"animations/{GUN}.animation.json", {"format_version": "1.8.0", "animations": animations})


if __name__ == "__main__":
    main()
