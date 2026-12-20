"""Draw the IA tandem cartridge clip and its TaCZ Bedrock models. Python 3 + Pillow."""
import json
from pathlib import Path
import re

from PIL import Image


ASSETS = Path(__file__).resolve().parents[1] / "common/src/main/resources/assets/immersiveastra"
ROUND = "depleted_uranium_round"
PALETTE = {
    # Outline, painted metal, bare steel
    "#": "12151f", "0": "212633", "1": "303c4d", "2": "4e6074", "3": "768ea1",
    "4": "a3b9c7", "5": "d6edf1", "6": "f7fffc",
    # Brass
    "a": "532f28", "b": "90512a", "c": "bd7736", "d": "e7a748",
    "e": "ffd87a", "f": "fff3b1",
    # Identification paint
    "i": "284d35", "j": "649337", "k": "a3d945", "l": "d4f562", "m": "f2ffa9",
}


def output(path):
    target = ASSETS / path
    target.parent.mkdir(parents=True, exist_ok=True)
    return target


def slot():
    # The highlights and edge pixels are drawn at final resolution.
    cartridge = (
        (21, "###"), (19, "##54#"), (18, "#4531#"), (17, "#35321#"),
        (16, "#264210#"), (15, "#l13210#"), (14, "#lmj010#"), (13, "#ilklji#"),
        (11, "##dfaikj#"), (10, "#cffebai#"), (9, "#cfefedba#"), (8, "#defedccba#"),
        (7, "#efedcccba#"), (6, "#efedcccba#"), (5, "#efedcccba#"),
        (4, "#efedcccba#"), (3, "#bbfdcccba#"), (2, "#eeabccaba#"),
        (1, "#ffdaabba#"), (1, "#dedcba#"), (2, "#edcbaa#"), (3, "#dcbba#"),
        (4, "#cba#"), (5, "###"),
    )
    clip = (
        (7, "##"), (6, "#24#"), (5, "#204#"), (4, "#2044#"), (4, "#10404#"),
        (4, "##10004#"), (5, "##1jklm4#"), (6, "##100004#"), (7, "##1000m4#"),
        (8, "##100l04#"), (9, "##10k004#"), (10, "##1j0004#"), (11, "##104002#"),
        (12, "##1002#"), (13, "##12#"), (14, "####"),
    )
    icon = Image.new("RGBA", (32, 32))
    for rows, dx, dy in [(cartridge, 0, 1), (cartridge, 6, 7), (clip, 0, 12)]:
        for y, (start, row) in enumerate(rows, dy):
            for x, ink in enumerate(row, dx + start):
                icon.putpixel((x, y), (*bytes.fromhex(PALETTE[ink]), 255))
    icon.save(output(f"textures/ammo/slot/{ROUND}.png"))


# Box UV layout. Each row spans the four side faces, the two caps sit above.
PARTS = {
    "strap": ((0, 0), (10, 5, 1), "2", (
        "3453333333234533333332", "220m000m001220m000m001",
        "1500l0l00411500l0l0041", "11000k0001011000k00010", "0" * 22)),
    "body": ((0, 6), (4, 7, 4), "c", (
        "dfec" * 4, "cedb" * 4, "cfdb" * 4, "cedb" * 4,
        "cddb" * 4, "cddb" * 4, "bccb" * 4)),
    "foot": ((0, 17), (4, 1, 4), "b", ("dfec" * 4,)),
    "neck": ((0, 22), (3, 2, 3), "a", ("dfc" * 4, "ceb" * 4)),
    "band": ((0, 27), (3, 1, 3), "i", ("kmj" * 4,)),
    "core": ((17, 6), (3, 2, 3), "3", ("451" * 4, "341" * 4)),
    "point": ((17, 12), (2, 1, 2), "4", ("53" * 4,)),
    "tip": ((26, 12), (1, 1, 1), "5", ("6543",)),
    "tab": ((17, 16), (1, 5, 4), "2", (
        "34432" * 2, "21110" * 2, "10010" * 2, "10110" * 2, "01110" * 2)),
    "groove": ((17, 26), (3, 1, 3), "a", ("bca" * 4,)),
    "shell": ((23, 1), (1, 3, 1), "b", ("edcb", "dedc", "adca")),
    "mouth": ((28, 1), (1, 1, 1), "a", ("cebc",)),
}


def atlas():
    color = Image.new("RGB", (32, 32), "#212633")
    spec = Image.new("RGBA", (32, 32), (80, 10, 0, 0))
    occupied = set()
    for (u, v), (w, h, d), cap, sides in PARTS.values():
        width = 2 * (w + d)
        assert len(sides) == h and all(len(row) == width for row in sides)
        for y, row in enumerate([cap * width] * d + list(sides), v):
            for x, ink in enumerate(row, u):
                assert (x, y) not in occupied and x < 32 and y < 32
                occupied.add((x, y))
                color.putpixel((x, y), tuple(bytes.fromhex(PALETTE[ink])))
                if ink in "abcdef":
                    spec.putpixel((x, y), (174, 231, 0, 0))
                elif ink in "3456":
                    spec.putpixel((x, y), (153, 230, 0, 0))
    color.save(output(f"textures/ammo/uv/{ROUND}.png"))
    spec.save(output(f"textures/ammo/uv/{ROUND}_s.png"))


def cube(part, x, y, z=0):
    uv, size, *_ = PARTS[part]
    return {"origin": [x - size[0] / 2, y, z - size[2] / 2], "size": size, "uv": uv}


def model(kind, bones):
    # TaCZ dereferences the three bounds offsets when constructing the Bedrock model.
    width, height, center_y = (1.25, 1.5, 0.5) if kind == "ammo" else (0.5, 0.5, 0)
    description = {"identifier": f"geometry.immersiveastra.{kind}.{ROUND}",
                   "texture_width": 32, "texture_height": 32,
                   "visible_bounds_width": width, "visible_bounds_height": height,
                   "visible_bounds_offset": [0, center_y, 0]}
    geometry = {"description": description, "bones": bones}
    data = {"format_version": "1.12.0", "minecraft:geometry": [geometry]}
    pretty = json.dumps(data, indent=2)
    pretty = re.sub(r"\[[\d\s.,-]+\]", lambda m: json.dumps(json.loads(m[0])), pretty)
    output(f"geo_models/{kind}/{ROUND}.json").write_text(pretty + "\n", encoding="utf-8")


def models():
    bones = [{"name": "root", "pivot": [0, 0, 0]}]
    for x, side in [(-2.5, "left"), (2.5, "right")]:
        parts = ("foot", "groove", "body", "neck", "band", "core", "point", "tip")
        cubes = [cube(part, x, y) for part, y in zip(parts, (0, 1, 2, 9, 11, 12, 14, 15))]
        bones.append({"name": side, "parent": "root", "pivot": [x, 0, 0], "cubes": cubes})
    bones.append({"name": "clip", "parent": "root", "pivot": [0, 3, 0],
                  "cubes": [cube("strap", 0, 3, -2.5), cube("strap", 0, 3, 2.5),
                            cube("tab", -5, 3), cube("tab", 5, 3)]})
    for name, pivot in [("fixed", [0, 8, 3]), ("ground", [0, 0, 0]), ("thirdperson_hand", [0, 2, 2])]:
        bones.append({"name": name, "pivot": pivot})
    model("ammo", bones)
    model("shell", [{"name": "shell", "pivot": [0, 0, 0], "rotation": [90, 0, 0],
                     "cubes": [cube("shell", 0, -2), cube("mouth", 0, 1)]}])


if __name__ == "__main__":
    slot()
    atlas()
    models()
