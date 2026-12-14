"""Build the shared 16 px orbital propulsion inventory art and RCS block models."""
import json
from pathlib import Path

from PIL import Image, ImageDraw


ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "common/src/main/resources/assets/immersiveastra"
INK = "#111823"
GRAPHITE = "#293343"
STEEL = "#54657b"
ALLOY = "#8192a3"
LIGHT = "#cbd4d7"


def save_json(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8")


def canvas():
    image = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    return image, ImageDraw.Draw(image)


def texture(image, name, kind="item"):
    path = ASSETS / "textures" / kind / "orbital_drive" / (name + ".png")
    path.parent.mkdir(parents=True, exist_ok=True)
    image.save(path)


def sprite(image, name):
    texture(image, name)
    save_json(ASSETS / "models/item" / (name + ".json"), {
        "parent": "minecraft:item/generated",
        "textures": {"layer0": "immersiveastra:item/orbital_drive/" + name},
    })


def fission(name, advanced):
    image, d = canvas()
    d.polygon([(1, 11), (1, 14), (4, 15), (10, 9), (13, 9), (15, 6),
               (15, 2), (12, 0), (8, 1), (7, 4)], fill=INK)
    d.polygon([(2, 11), (2, 13), (4, 14), (11, 7), (9, 5)], fill=STEEL)
    d.line([(2, 11), (8, 5), (10, 5)], fill=LIGHT)
    d.line([(4, 13), (10, 7)], fill=GRAPHITE)
    d.polygon([(7, 5), (9, 2), (12, 1), (14, 3), (14, 5), (12, 8),
               (10, 8)], fill=ALLOY)
    d.line([(8, 4), (9, 2), (12, 1)], fill=LIGHT)
    d.polygon([(10, 4), (12, 2), (14, 4), (12, 6)], fill=GRAPHITE)
    d.line([(11, 4), (12, 5), (13, 4)], fill="#ffce61" if advanced else "#9ecf64")
    d.line([(3, 12), (4, 13)], fill="#eaaa4c" if advanced else "#81aab6")
    if advanced:
        d.line([(4, 9), (6, 11)], fill="#ffce61")
        d.line([(6, 7), (8, 9)], fill="#e69341")
        d.point((13, 3), fill="#fff6c9")
    sprite(image, name)


def fusion(name, advanced):
    image, d = canvas()
    tint = "#d97cf4" if advanced else "#57cadd"
    bright = "#f6baff" if advanced else "#a3f8ff"
    d.polygon([(0, 10), (2, 8), (5, 8), (5, 5), (3, 3), (4, 1),
               (7, 2), (10, 0), (12, 1), (12, 3), (15, 4),
               (15, 8), (11, 10), (11, 13), (9, 15), (6, 15),
               (6, 13), (3, 15), (0, 14)], fill=INK)
    d.polygon([(1, 11), (3, 9), (6, 8), (7, 11), (3, 14), (1, 13)], fill=STEEL)
    d.line([(1, 11), (4, 9), (6, 9)], fill=LIGHT)
    d.polygon([(5, 2), (7, 3), (8, 6), (6, 7), (6, 5), (4, 3)], fill=ALLOY)
    d.polygon([(8, 12), (11, 10), (10, 13), (8, 14), (7, 14)], fill=STEEL)
    d.polygon([(7, 6), (10, 2), (11, 2), (11, 4), (14, 5),
               (14, 7), (11, 9), (10, 11), (8, 11)], fill=ALLOY)
    d.line([(7, 7), (10, 4), (11, 4), (13, 5)], fill=LIGHT)
    d.polygon([(8, 7), (10, 5), (12, 5), (13, 6), (10, 9), (8, 9)], fill=INK)
    d.line([(9, 8), (11, 6), (12, 6)], fill=tint)
    d.point((11, 6), fill=bright)
    if advanced:
        d.line([(2, 11), (3, 12), (4, 12)], fill=tint)
        d.line([(8, 13), (9, 12)], fill=tint)
        d.point((5, 3), fill=bright)
    sprite(image, name)


def warp():
    image, d = canvas()
    d.polygon([(1, 12), (2, 9), (6, 6), (6, 3), (9, 0), (13, 0),
               (15, 2), (15, 7), (13, 10), (10, 12), (8, 12),
               (6, 15), (2, 15)], fill=INK)
    d.polygon([(2, 12), (4, 9), (9, 7), (10, 9), (6, 14), (3, 14)], fill=STEEL)
    d.line([(3, 12), (4, 10), (8, 8)], fill=LIGHT)
    d.line([(4, 13), (6, 12), (8, 10)], fill="#41b8b8")
    d.polygon([(7, 3), (9, 1), (13, 1), (14, 3), (14, 7), (12, 10),
               (9, 11), (7, 10)], fill=ALLOY)
    d.polygon([(9, 3), (11, 2), (13, 3), (13, 5), (11, 8), (9, 9), (8, 8)], fill=INK)
    d.line([(8, 4), (10, 2), (12, 2)], fill="#8cf4df")
    d.line([(13, 4), (13, 6), (11, 9), (9, 10)], fill="#42beaa")
    d.line([(10, 7), (12, 5)], fill="#bd86f7")
    d.point((11, 6), fill="#fff1ff")
    sprite(image, "warp_engine")


def cartridge(name, tint, bright, depleted=False, warp_cell=False):
    image, d = canvas()
    d.polygon([(2, 9), (8, 3), (8, 1), (11, 0), (15, 4), (15, 6),
               (13, 8), (7, 14), (4, 15), (0, 11), (0, 10)], fill=INK)
    d.polygon([(3, 9), (9, 3), (13, 7), (6, 13), (4, 14), (1, 11)], fill=STEEL)
    d.line([(2, 10), (9, 3)], fill=LIGHT)
    d.line([(4, 13), (6, 12), (12, 6)], fill=GRAPHITE)
    d.polygon([(3, 9), (8, 4), (11, 7), (6, 12)], fill=tint)
    d.line([(4, 9), (8, 5), (9, 6)], fill=bright)
    d.line([(8, 3), (11, 1), (14, 4), (14, 5), (12, 6)], fill=ALLOY)
    d.line([(9, 3), (11, 2), (12, 3)], fill=LIGHT)
    d.line([(1, 11), (4, 14), (5, 13)], fill=ALLOY)
    if depleted:
        d.line([(7, 7), (8, 8), (9, 7)], fill=INK)
        d.point((5, 9), fill=STEEL)
    if warp_cell:
        d.line([(5, 10), (7, 10), (7, 8), (9, 8), (9, 6)], fill="#b4ffde")
    sprite(image, name)


def liner():
    image, d = canvas()
    d.polygon([(1, 6), (7, 0), (11, 0), (15, 3), (15, 7),
               (10, 14), (6, 15), (2, 12), (0, 8)], fill=INK)
    d.polygon([(2, 6), (7, 1), (11, 1), (14, 4), (13, 7),
               (9, 13), (6, 14), (3, 12), (1, 8)], fill=STEEL)
    d.line([(2, 6), (7, 1), (10, 1)], fill=LIGHT)
    d.line([(4, 9), (10, 3), (12, 4)], fill=ALLOY)
    d.line([(6, 11), (11, 6), (13, 6)], fill=ALLOY)
    d.polygon([(4, 10), (8, 11), (8, 13), (6, 13), (3, 11)], fill=INK)
    d.point((6, 12), fill="#e0a350")
    sprite(image, "drive_nozzle_liner")


def manifold():
    image, d = canvas()
    d.polygon([(1, 3), (4, 1), (8, 4), (11, 2), (15, 4), (15, 8),
               (12, 10), (12, 13), (9, 15), (5, 13), (5, 10), (1, 7)], fill=INK)
    d.polygon([(2, 3), (4, 2), (8, 5), (11, 3), (14, 4), (14, 7),
               (11, 9), (11, 12), (9, 14), (6, 12), (6, 9), (2, 6)], fill=ALLOY)
    d.line([(3, 3), (4, 3), (8, 6), (11, 4), (13, 5)], fill=LIGHT)
    d.line([(3, 6), (8, 9), (8, 12)], fill=STEEL)
    d.line([(9, 7), (12, 5)], fill="#60e1ef")
    d.rectangle((8, 12, 9, 13), fill="#50acbc")
    d.point((3, 5), fill="#2a647f")
    sprite(image, "cryogenic_flow_manifold")


def winding(name, outer, light, accent, ring=False):
    image, d = canvas()
    d.polygon([(6, 1), (10, 0), (13, 1), (15, 4), (15, 8),
               (12, 13), (8, 15), (4, 15), (1, 13), (0, 10), (1, 7)], fill=INK)
    d.polygon([(6, 2), (10, 1), (13, 2), (14, 4), (14, 8),
               (12, 12), (8, 14), (4, 14), (2, 12), (1, 10), (2, 7)], fill=outer)
    d.line([(2, 8), (6, 3), (10, 1), (12, 2)], fill=light)
    d.polygon([(5, 7), (9, 4), (11, 4), (12, 6), (10, 10), (7, 12), (4, 11)], fill=INK)
    d.line([(4, 7), (8, 4), (10, 3), (12, 4)], fill=accent)
    d.line([(5, 12), (8, 12), (11, 9)], fill=accent)
    d.line([(9, 13), (13, 9), (14, 6)], fill=GRAPHITE)
    if ring:
        d.point((3, 7), fill=LIGHT)
        d.point((12, 3), fill=LIGHT)
        d.point((5, 13), fill=LIGHT)
    else:
        d.line([(3, 7), (4, 8)], fill=GRAPHITE)
        d.line([(5, 5), (6, 6)], fill=GRAPHITE)
        d.line([(9, 2), (9, 3)], fill=GRAPHITE)
    sprite(image, name)


def radiator():
    image, d = canvas()
    d.polygon([(1, 0), (4, 0), (14, 5), (15, 8), (13, 14),
               (10, 15), (1, 10), (0, 7)], fill=INK)
    d.polygon([(1, 2), (4, 1), (13, 6), (14, 8), (12, 13),
               (10, 14), (2, 9), (1, 7)], fill=STEEL)
    d.line([(2, 2), (12, 7), (12, 10)], fill=LIGHT)
    for y in (4, 6, 8):
        d.line([(2, y), (10, y + 4)], fill="#ad6681")
    d.line([(3, 2), (3, 8)], fill=ALLOY)
    d.line([(9, 6), (9, 12)], fill=ALLOY)
    d.point((12, 8), fill="#f7a692")
    sprite(image, "expandable_radiator")


def hull_patch():
    image, d = canvas()
    d.polygon([(1, 4), (5, 1), (13, 1), (15, 3), (14, 11), (10, 15),
               (2, 14), (0, 11)], fill=INK)
    d.polygon([(2, 4), (5, 2), (12, 2), (14, 4), (13, 10),
               (9, 14), (3, 13), (1, 10)], fill=ALLOY)
    d.line([(2, 5), (5, 2), (12, 2)], fill=LIGHT)
    d.line([(2, 12), (9, 13), (13, 9)], fill=STEEL)
    d.line([(4, 5), (10, 11)], fill=STEEL)
    d.line([(10, 4), (4, 11)], fill=STEEL)
    d.line([(7, 6), (7, 9)], fill="#facf64")
    d.line([(6, 7), (8, 7)], fill="#facf64")
    for point in [(3, 5), (11, 4), (3, 11), (10, 11)]:
        d.point(point, fill=INK)
    sprite(image, "hull_patch")


def drone():
    image, d = canvas()
    d.polygon([(0, 7), (3, 5), (3, 3), (5, 2), (10, 2), (13, 4),
               (13, 5), (15, 6), (15, 10), (13, 11), (12, 14),
               (10, 14), (9, 12), (6, 12), (5, 14), (3, 14), (2, 11),
               (0, 10)], fill=INK)
    d.polygon([(4, 4), (6, 3), (10, 3), (12, 5), (12, 9),
               (10, 11), (5, 11), (3, 8)], fill=ALLOY)
    d.line([(4, 4), (6, 3), (9, 3)], fill=LIGHT)
    d.rectangle((5, 6, 10, 8), fill=GRAPHITE)
    d.line([(6, 7), (9, 7)], fill="#6de6e9")
    d.line([(1, 8), (2, 7), (3, 8)], fill=STEEL)
    d.line([(13, 7), (14, 7), (14, 9)], fill=STEEL)
    d.line([(3, 11), (4, 13), (5, 12)], fill="#efaa50")
    d.line([(11, 12), (12, 13), (13, 11)], fill="#efaa50")
    sprite(image, "repair_drone")


def thruster(name, tint, bright, electric):
    body, d = canvas()
    d.rectangle((0, 0, 15, 15), fill=GRAPHITE, outline=INK)
    d.rectangle((1, 1, 14, 14), fill=STEEL, outline=ALLOY)
    d.rectangle((3, 3, 12, 12), fill=GRAPHITE, outline=INK)
    d.line([(1, 1), (14, 1)], fill=LIGHT)
    d.line([(1, 14), (14, 14)], fill=INK)
    for point in [(2, 2), (13, 2), (2, 13), (13, 13)]:
        d.point(point, fill=LIGHT)
    d.line([(6, 13), (9, 13)], fill=tint)
    texture(body, name + "_mount", "block")

    face, d = canvas()
    d.rectangle((0, 0, 15, 15), fill=STEEL, outline=GRAPHITE)
    d.line([(1, 1), (14, 1)], fill=ALLOY)
    d.line([(1, 14), (14, 14)], fill=INK)
    if electric:
        for y in (2, 9):
            for x in (2, 9):
                d.rectangle((x, y, x + 4, y + 4), fill=INK, outline=tint)
                d.line([(x + 1, y + 1), (x + 3, y + 1)], fill=bright)
                d.point((x + 2, y + 3), fill=tint)
    else:
        d.polygon([(5, 2), (10, 2), (13, 5), (13, 10), (10, 13),
                   (5, 13), (2, 10), (2, 5)], fill=INK, outline=tint)
        d.line([(3, 5), (5, 3), (10, 3), (12, 5)], fill=bright)
        d.rectangle((5, 5, 10, 10), fill=GRAPHITE, outline=STEEL)
        d.rectangle((6, 6, 9, 9), fill=INK)
    texture(face, name + "_face", "block")

    model = "immersiveastra:block/" + name
    save_json(ASSETS / "blockstates" / (name + ".json"), {"variants": {
        "facing=north": {"model": model},
        "facing=east": {"model": model, "y": 90},
        "facing=south": {"model": model, "y": 180},
        "facing=west": {"model": model, "y": 270},
    }})
    sides = ("north", "south", "east", "west", "up", "down")
    layer = "immersiveastra:block/orbital_drive/" + name
    save_json(ASSETS / "models/block" / (name + ".json"), {
        "parent": "minecraft:block/block",
        "textures": {"particle": "#mount", "mount": layer + "_mount", "face": layer + "_face"},
        "elements": [
            {"from": [2, 2, 12], "to": [14, 14, 16], "faces": {
                side: {"texture": "#mount", "uv": [0, 0, 16, 16]} for side in sides}},
            {"from": [4, 4, 8], "to": [12, 12, 12], "faces": {
                side: {"texture": "#face" if side == "north" else "#mount", "uv": [0, 0, 16, 16]}
                for side in sides if side != "south"}},
        ],
    })
    save_json(ASSETS / "models/item" / (name + ".json"), {"parent": model})


def main():
    fission("fission_engine_mk1", False)
    fission("fission_engine_mk2", True)
    fusion("fusion_engine_mk1", False)
    fusion("fusion_engine_mk2", True)
    warp()
    cartridge("fission_cartridge", "#758a4b", "#cbe384")
    cartridge("fusion_cartridge", "#387892", "#9ae5f7")
    cartridge("warp_cell", "#5a3c86", "#f1a7fa", warp_cell=True)
    cartridge("spent_cartridge", "#353944", "#6a6d71", depleted=True)
    cartridge("drive_cartridge_shell", "#5c626b", "#c9c4b9")
    liner()
    manifold()
    winding("magnetic_confinement_coil", "#7d756f", "#c0c095", "#e4ae52")
    winding("warp_field_ring", "#675583", "#caaff3", "#62dcd5", ring=True)
    radiator()
    hull_patch()
    drone()
    thruster("rcs_chemical", "#bd7a37", "#ffbc60", False)
    thruster("rcs_electric", "#4f9dba", "#9cf5fa", True)


if __name__ == "__main__":
    main()
