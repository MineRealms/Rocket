"""Build Europa's flooded-world structure template and original pixel textures."""
import gzip
import json
import math
import random
import struct
import zlib
from pathlib import Path

from build_civilization_structures import encode

RESOURCES = Path(__file__).resolve().parents[1] / "forge/src/main/resources"
DATA = RESOURCES / "data/immersiveastra"
ASSETS = RESOURCES / "assets/immersiveastra"
GLASS = "immersiveastra:europa_tempered_glass"


def colony():
    palette, blocks, entities = [], {}, []
    centers = (8, 23, 38)

    def set_block(x, y, z, name, **properties):
        state = {"Name": (8, name if ":" in name else "minecraft:" + name)}
        if properties:
            state["Properties"] = (10, {key: (8, value) for key, value in properties.items()})
        if state not in palette:
            palette.append(state)
        blocks[x, y, z] = palette.index(state)

    def room(x, z):
        return any(abs(x - cx) <= 4 and abs(z - cz) <= 4 for cx in centers for cz in centers)

    def enclosed(x, z):
        return room(x, z) or (
            8 <= x <= 38 and any(abs(z - cz) <= 2 for cz in centers)
        ) or (
            8 <= z <= 38 and any(abs(x - cx) <= 2 for cx in centers)
        ) or (0 <= x < 8 and 21 <= z <= 25)

    for x in range(43):
        for z in range(43):
            if not enclosed(x, z):
                continue
            edge = any(not enclosed(x + dx, z + dz) for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)))
            for y in range(7):
                if y == 0:
                    block = "iron_block" if edge else "immersiveastra:ferric_panel"
                elif y == 6 or edge:
                    rib = y in (1, 5, 6) or (x + z) % 6 == 0
                    block = "iron_block" if (room(x, z) and rib) or x < 5 else GLASS
                else:
                    block = "cave_air"
                set_block(x, y, z, block)

    for cx in centers:
        for cz in centers:
            for dx in (-2, 2):
                for dz in (-2, 2):
                    set_block(cx + dx, 6, cz + dz, "sea_lantern")
            if (cx, cz) != (23, 23):
                set_block(cx - 2, 1, cz - 3, "cyan_bed", part="foot", facing="south", occupied="false")
                set_block(cx - 2, 1, cz - 2, "cyan_bed", part="head", facing="south", occupied="false")
                set_block(cx + 3, 1, cz + 2, "barrel", facing="west", open="false")
                entities.append(inhabitant(cx, cz, "europa_medusan"))

    for x in (13, 18, 28, 33):
        for cz in centers:
            set_block(x, 6, cz, "sea_lantern")
            set_block(cz, 6, x, "sea_lantern")

    for x in (0, 4):
        for y in range(1, 6):
            for z in range(21, 26):
                set_block(x, y, z, "iron_block")
        for y, half in ((1, "lower"), (2, "upper")):
            set_block(x, y, 23, "iron_door", half=half, facing="east", hinge="left",
                      open="false", powered="false")
        set_block(x + 1, 1, 23, "stone_button", face="floor", facing="east", powered="false")
        if x > 0:
            set_block(x - 1, 1, 23, "stone_button", face="floor", facing="east", powered="false")

    # The exterior door button mounts on a steel bracket beside its frame.
    set_block(1, 1, 22, "iron_block")
    set_block(0, 1, 22, "stone_button", face="wall", facing="west", powered="false")
    set_block(23, 1, 26, "lodestone")
    for x in (21, 25):
        set_block(x, 1, 26, "light_blue_candle", candles="3", lit="true", waterlogged="false")
    entities.append(inhabitant(23, 23, "europa_medusan_leader"))
    entries = [{"pos": (9, (3, list(pos))), "state": (3, state)} for pos, state in blocks.items()]
    root = {"DataVersion": (3, 3465), "size": (9, (3, [43, 7, 43])), "palette": (9, (10, palette)),
            "blocks": (9, (10, entries)), "entities": (9, (10, entities))}
    (DATA / "structures/europa_glass_colony.nbt").write_bytes(gzip.compress(b"\x0a\0\0" + encode(10, root), mtime=0))


def inhabitant(x, z, kind):
    return {"pos": (9, (6, [x + .5, 1., z + .5])), "blockPos": (9, (3, [x, 1, z])),
            "nbt": (10, {"id": (8, "immersiveastra:" + kind), "PersistenceRequired": (1, 1)})}


def png(path, width, height, pixel):
    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))
    raw = b"".join(b"\0" + bytes(channel for x in range(width) for channel in pixel(x, y)) for y in range(height))
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">2I5B", width, height, 8, 6, 0, 0, 0))
                     + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))


def textures():
    rng = random.Random(7016)
    colors = {
        "medusan": ((60, 181, 194, 133), (195, 255, 246, 235)),
        "medusan_leader": ((77, 155, 201, 149), (255, 218, 132, 250)),
        "giant_krill": ((174, 63, 78, 255), (242, 143, 122, 255)),
        "super_jellyfish": ((123, 84, 195, 128), (239, 162, 243, 248))
    }
    for name, (main, highlight) in colors.items():
        def scale_pixel(x, y):
            if (x * 3 + y * 2) % 33 <= 2 or (x * 11 + y * 5) % 71 == 0:
                return highlight
            n = rng.choice((-12, -4, 0, 4, 9))
            return tuple(max(0, min(255, c + n)) for c in main[:3]) + (main[3],)
        png(ASSETS / f"textures/entity/europa_{name}.png", 128, 128, scale_pixel)

    def glass(x, y):
        if x - y in (-10, 6, 7):
            return 161, 247, 244, 114
        return 85, 193, 218, 39
    png(ASSETS / "textures/block/europa_tempered_glass.png", 16, 16, glass)

    icons = {
        "brine_pearl": (71, 212, 209),
        "magic_gel": (207, 99, 233),
        "gravity_barrier": (90, 157, 238)
    }
    for name, color in icons.items():
        def pixel(x, y):
            radius = math.hypot(x - 7.5, y - 7.5)
            if radius > 6 or name == "gravity_barrier" and 2.5 < radius < 4.5:
                return 0, 0, 0, 0
            n = -55 if radius > 5 else 48 if x + y < 10 else 0
            return tuple(max(0, min(255, c + n)) for c in color) + (255,)
        png(ASSETS / f"textures/item/europa_{name}.png", 16, 16, pixel)


if __name__ == "__main__":
    colony()
    textures()
