"""Build the Bandfolk research outpost and its original pixel art."""

import gzip
import json
import struct
import zlib

from build_civilization_structures import DATA, encode

RESOURCES = DATA.parents[2]
TEXTURES = RESOURCES / "assets/bandfolk/textures"


def build_outpost():
    blocks = {}
    entities = []

    def block(x, y, z, name, data=None, **properties):
        blocks[x, y, z] = name, tuple(sorted(properties.items())), data

    def box(x1, y1, z1, x2, y2, z2, name):
        for x in range(x1, x2 + 1):
            for y in range(y1, y2 + 1):
                for z in range(z1, z2 + 1):
                    block(x, y, z, name)

    def floor(x1, z1, x2, z2, bottom, top, wall):
        box(x1, bottom, z1, x2, top, z2, wall)
        box(x1 + 1, bottom + 1, z1 + 1, x2 - 1, top - 1, z2 - 1, "air")

    def ladder(x, z):
        for y in range(1, 9):
            block(x, y, z - 1, "polished_deepslate")
            block(x, y, z, "ladder", facing="south", waterlogged="false")
            block(x, y, z + 1, "air")

    def cabinet(x, y, z, name, vanilla_loot):
        block(x, y, z, "barrel", {
            "id": (8, "minecraft:barrel"),
            "CustomName": (8, json.dumps({"translate": f"outpost.bandfolk.{name}"})),
            "LootTable": (8, "minecraft:chests/" + vanilla_loot),
        }, facing="south", open="false")

    # B1. Trial cell and archive, connected by a three-wide service corridor.
    floor(1, 2, 27, 21, 0, 6, "deepslate_tiles")
    box(16, 1, 3, 16, 5, 20, "polished_deepslate")
    box(16, 1, 10, 16, 3, 12, "air")
    box(4, 1, 4, 11, 1, 7, "waxed_exposed_cut_copper")
    box(19, 1, 16, 24, 2, 16, "bookshelf")
    box(19, 1, 19, 25, 1, 19, "bookshelf")
    cabinet(7, 1, 6, "trial_supplies", "pillager_outpost")
    cabinet(23, 1, 7, "archive", "simple_dungeon")
    cabinet(25, 1, 7, "archive", "simple_dungeon")
    # Surface. Guardroom on the west, loading aisle in the center, laboratory to the east.
    floor(0, 0, 28, 22, 7, 13, "polished_andesite")
    box(1, 7, 1, 27, 7, 21, "smooth_stone")
    for partition in (9, 19):
        box(partition, 8, 1, partition, 12, 21, "deepslate_bricks")
        box(partition, 8, 9, partition, 10, 12, "air")
    box(12, 8, 0, 16, 10, 0, "air")
    box(28, 8, 13, 28, 10, 15, "air")
    box(0, 8, 18, 0, 10, 20, "air")
    for z in (4, 8, 15):
        box(0, 10, z, 0, 11, z + 1, "light_gray_stained_glass")
    for z in (4, 8, 18):
        box(28, 10, z, 28, 11, z + 1, "cyan_stained_glass")
    for x in (3, 7, 21, 25):
        box(x, 10, 0, x + 1, 11, 0, "cyan_stained_glass")
    for x in range(11, 18):
        block(x, 7, 1, "yellow_terracotta" if x % 2 else "black_terracotta")
    box(20, 8, 5, 26, 8, 5, "smooth_stone")
    block(23, 8, 5, "cartography_table")
    block(26, 8, 5, "brewing_stand")
    cabinet(4, 8, 8, "trial_supplies", "pillager_outpost")
    cabinet(24, 8, 16, "trial_supplies", "pillager_outpost")
    # The western shaft exits into a side door, separate from the central route.
    ladder(14, 16)
    ladder(2, 18)
    for x, z in ((5, 4), (5, 14), (14, 6), (14, 19), (23, 6), (23, 16)):
        block(x, 12, z, "sea_lantern")
    for x, z in ((7, 5), (8, 13), (13, 17), (20, 6), (23, 14), (24, 19)):
        block(x, 5, z, "sea_lantern")
    for x in (2, 9, 19, 26):
        box(x, 13, 1, x, 13, 21, "deepslate_brick_slab")
    for x, y, z in ((5, 8, 4), (22, 8, 15), (8, 1, 12), (23, 1, 13)):
        assert blocks[x, y, z][0] == blocks[x, y + 1, z][0] == "air"
        entities.append({
            "pos": (9, (6, [x + 0.5, float(y), z + 0.5])),
            "blockPos": (9, (3, [x, y, z])),
            "nbt": (10, {"id": (8, "bandfolk:rebel"), "PersistenceRequired": (1, 1)}),
        })

    palette, states, serialized = [], {}, []
    for pos, (name, properties, data) in sorted(blocks.items()):
        state = (name, properties)
        if state not in states:
            states[state] = len(palette)
            entry = {"Name": (8, f"minecraft:{name}")}
            if properties:
                entry["Properties"] = (10, {key: (8, val) for key, val in properties})
            palette.append(entry)
        entry = {"pos": (9, (3, list(pos))), "state": (3, states[state])}
        if data:
            entry["nbt"] = (10, data)
        serialized.append(entry)
    root = {
        "DataVersion": (3, 3465),
        "size": (9, (3, [29, 14, 23])),
        "palette": (9, (10, palette)),
        "blocks": (9, (10, serialized)),
        "entities": (9, (10, entities)),
    }
    out = RESOURCES / "data/bandfolk/structures/frontier_research_outpost.nbt"
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_bytes(gzip.compress(bytes([10, 0, 0]) + encode(10, root), mtime=0))


def pixels(width, height):
    image = bytearray(width * height * 4)

    def rect(x, y, w, h, color):
        for row in range(y, y + h):
            for col in range(x, x + w):
                offset = (row * width + col) * 4
                image[offset:offset + 4] = bytes((*color, 255))

    def save(file):
        def chunk(kind, data):
            return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))

        header = struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0)
        rows = b"".join(bytes(1) + image[y * width * 4:(y + 1) * width * 4] for y in range(height))
        file.parent.mkdir(parents=True, exist_ok=True)
        file.write_bytes(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header)
                         + chunk(b"IDAT", zlib.compress(rows)) + chunk(b"IEND", b""))

    return rect, save


def draw_textures():
    rect, save = pixels(64, 64)
    charcoal = (36, 42, 46)
    textile = (65, 72, 80)
    orange = (232, 142, 63)

    def cuboid(u, v, w, h, d, color):
        for x, y, width, height, shade in (
            (u+d, v, w, d, 12), (u+d+w, v, w, d, -6),
            (u, v+d, d, h, -6), (u+d, v+d, w, h, 0),
            (u+d+w, v+d, d, h, -4), (u+2*d+w, v+d, w, h, -8),
        ):
            rect(x, y, width, height, tuple(max(0, min(255, c + shade)) for c in color))

    cuboid(0, 0, 8, 8, 8, charcoal)
    rect(9, 10, 6, 2, orange)
    rect(10, 12, 4, 3, textile)
    rect(11, 13, 2, 1, charcoal)
    cuboid(16, 16, 8, 12, 4, textile)
    rect(20, 21, 8, 3, charcoal)
    rect(21, 22, 6, 1, orange)
    rect(20, 28, 8, 2, charcoal)
    for u, v in ((40, 16), (32, 48)):
        cuboid(u, v, 4, 12, 4, textile)
        rect(u, v + 6, 16, 2, orange)
        rect(u, v + 12, 16, 4, charcoal)
    for u, v in ((0, 16), (16, 48)):
        cuboid(u, v, 4, 12, 4, charcoal)
        rect(u, v + 12, 16, 2, textile)
    save(TEXTURES / "entity/rebel.png")

    rect, save = pixels(18, 18)
    rect(2, 5, 14, 9, (45, 103, 84))
    rect(4, 3, 10, 13, (45, 103, 84))
    rect(5, 5, 8, 9, (103, 222, 170))
    rect(6, 7, 2, 4, (247, 239, 186))
    rect(9, 7, 3, 2, (247, 239, 186))
    rect(9, 10, 3, 1, (247, 239, 186))
    save(TEXTURES / "mob_effect/hiring_right.png")


if __name__ == "__main__":
    build_outpost()
    draw_textures()
