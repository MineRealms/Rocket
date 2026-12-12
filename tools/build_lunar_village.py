"""Build the lunar village template and its original pixel-art assets."""
import json
import math
import random
import struct
import zlib

from build_lunar_ruins import AIR, DATA, NS, Template


RESOURCES = DATA.parents[2]
ASSETS = RESOURCES / "assets" / "immersiveastra"
DATA = DATA.parent
WALL = NS + "rammed_lunar_regolith"
PAVING = NS + "lunar_paving"
PLASTER = NS + "anorthosite_plaster"
LIGHT = NS + "lunar_vein_light"
SOIL = NS + "cultivated_regolith"
GLASS = "minecraft:gray_stained_glass"
STONE = "minecraft:polished_andesite"


def write_json(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, indent=2) + "\n", encoding="utf-8")


def shell(template, x1, z1, x2, z2, wall, door, roof):
    ground = 4
    template.box(x1, 0, z1, x2, ground, z2, PAVING)
    template.box(x1, ground + 1, z1, x2, ground + 4, z2, wall)
    template.box(x1 + 1, ground + 1, z1 + 1, x2 - 1, ground + 4, z2 - 1, AIR)
    template.box(x1, ground + 1, z1, x2, ground + 1, z1, PAVING)
    template.box(x1, ground + 1, z2, x2, ground + 1, z2, PAVING)
    template.box(x1, ground + 1, z1, x1, ground + 1, z2, PAVING)
    template.box(x2, ground + 1, z1, x2, ground + 1, z2, PAVING)
    for x, z in ((x1, z1), (x1, z2), (x2, z1), (x2, z2)):
        template.box(x, ground + 2, z, x, ground + 4, z, PLASTER)
    for x in (x1 + 2, x2 - 2):
        for z in (z1, z2):
            template.box(x, ground + 2, z, x + 1, ground + 3, z, GLASS)
    for z in (z1 + 3, z2 - 3):
        for x in (x1, x2):
            template.box(x, ground + 2, z, x, ground + 3, z + 1, GLASS)
    dx, dz, facing = door
    for y, half in ((5, "lower"), (6, "upper")):
        template.set(dx, y, dz, "minecraft:dark_oak_door", facing=facing, half=half, hinge="left",
                     open="false", powered="false")
    # The Legacy model is taller than a vanilla door when walking through it.
    template.set(dx, 7, dz, AIR)
    template.set(dx, 8, dz, LIGHT)
    template.box(x1, 9, z1, x2, 9, z2, roof)
    template.box(x1 + 1, 10, z1 + 1, x2 - 1, 10, z2 - 1, roof)
    template.set(x1 + 1, 8, z1 + 1, LIGHT)
    template.set(x2 - 1, 8, z2 - 1, LIGHT)


def add_bunk(template, x, z, color):
    template.set(x, 5, z, "minecraft:" + color + "_carpet")
    template.set(x, 5, z - 1, "minecraft:white_carpet")


def cache(template, x, z):
    template.set(x, 5, z, "minecraft:chest", facing="south", type="single", waterlogged="false")
    template.block_entities[x, 5, z] = {
        "id": (8, "minecraft:chest"), "LootTable": (8, NS + "chests/lunar_village_supply"),
    }


def road(template, x1, z1, x2, z2):
    template.box(x1, 1, z1, x2, 4, z2, PAVING)
    template.box(x1, 5, z1, x2, 7, z2, AIR)


def village_template():
    t = Template([43, 13, 39])
    # The broad crossing follows a straight main street with smaller door paths.
    road(t, 19, 2, 23, 21)
    road(t, 20, 21, 22, 27)
    road(t, 2, 18, 40, 21)
    road(t, 15, 15, 26, 23)
    road(t, 14, 9, 19, 10)
    road(t, 23, 10, 27, 11)
    road(t, 13, 28, 15, 29)
    road(t, 14, 21, 15, 28)
    road(t, 26, 27, 29, 28)
    road(t, 26, 21, 27, 28)

    shell(t, 4, 5, 14, 14, WALL, (14, 9, "east"), WALL)
    shell(t, 2, 24, 13, 34, PLASTER, (13, 28, "east"), WALL)
    shell(t, 27, 4, 39, 15, WALL, (27, 10, "west"), PLASTER)
    shell(t, 29, 23, 39, 33, WALL, (29, 27, "west"), WALL)
    shell(t, 15, 27, 25, 37, PLASTER, (21, 27, "north"), PAVING)

    for x, z in ((6, 8), (9, 8), (4, 27), (8, 27), (18, 34), (22, 34)):
        add_bunk(t, x, z, "light_gray" if x % 2 == 0 else "cyan")
    cache(t, 6, 12)
    cache(t, 33, 31)
    cache(t, 17, 35)
    t.set(36, 5, 30, "minecraft:furnace", facing="north", lit="false")
    t.set(37, 5, 30, "minecraft:crafting_table")
    t.set(35, 5, 30, "minecraft:cauldron")

    # Two dry cultivation beds have both harvested crops and young plants.
    for x1, x2, kind in ((29, 32, "dustroot_crop"), (34, 37, "silvermoss_crop")):
        for x in range(x1, x2 + 1):
            for z in range(6, 14):
                if z in (9, 10):
                    continue
                t.set(x, 4, z, SOIL)
                t.set(x, 5, z, NS + kind, age=str(7 if (x + z) % 4 else (x + z) % 6))
    t.box(29, 10, 5, 37, 10, 7, "minecraft:glass")
    t.box(29, 9, 5, 37, 9, 7, AIR)
    t.box(29, 10, 12, 37, 10, 14, "minecraft:glass")
    t.box(29, 9, 12, 37, 9, 14, AIR)
    for x in (29, 32, 35, 37):
        for z in (7, 12):
            t.set(x, 8, z, LIGHT)

    # A regolith obelisk and scattered lamps make the square readable in moonlight.
    t.box(19, 5, 17, 21, 5, 19, STONE)
    t.box(20, 6, 18, 20, 8, 18, PLASTER)
    t.set(20, 9, 18, LIGHT)
    for x, z in ((17, 16), (24, 16), (17, 22), (24, 22), (11, 19), (33, 20), (19, 6), (22, 25)):
        t.set(x, 5, z, WALL)
        t.set(x, 6, z, LIGHT)
    for x, z in ((9, 11), (8, 30), (33, 10), (34, 27), (19, 30), (23, 20)):
        t.mob(x, 5, z, "lunar_villager")
    return t


def worldgen():
    name = "lunar_village"
    village_template().save(name)
    write_json(DATA / "worldgen/structure" / (name + ".json"), {
        "type": "minecraft:jigsaw",
        "biomes": "#" + NS + "has_structure/" + name,
        "step": "surface_structures",
        "spawn_overrides": {},
        "terrain_adaptation": "beard_box",
        "start_pool": NS + name,
        "size": 1,
        "start_height": {"absolute": -4},
        "project_start_to_heightmap": "WORLD_SURFACE_WG",
        "max_distance_from_center": 48,
        "use_expansion_hack": False,
    })
    write_json(DATA / "worldgen/template_pool" / (name + ".json"), {
        "name": NS + name,
        "fallback": "minecraft:empty",
        "elements": [{"weight": 1, "element": {
            "element_type": "minecraft:single_pool_element", "location": NS + name,
            "processors": "minecraft:empty", "projection": "rigid",
        }}],
    })
    write_json(DATA / "worldgen/structure_set" / (name + ".json"), {
        "structures": [{"structure": NS + name, "weight": 1}],
        "placement": {
            "type": "minecraft:random_spread", "spacing": 52, "separation": 32, "salt": 28430197,
            "exclusion_zone": {"other_set": NS + "lunar_mirror_array", "chunk_count": 6},
        },
    })
    write_json(DATA / "tags/worldgen/biome/has_structure" / (name + ".json"), {
        "replace": False,
        "values": [{"id": biome, "required": False} for biome in ("gcyr:lunar_plains", "gcyr:lunar_mare")],
    })


def png(path, pixels):
    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))

    path.parent.mkdir(parents=True, exist_ok=True)
    rows = b"".join(b"\0" + b"".join(bytes(pixel) for pixel in row) for row in pixels)
    path.write_bytes(bytes.fromhex("89504e470d0a1a0a")
                     + chunk(b"IHDR", struct.pack(">IIBBBBB", len(pixels[0]), len(pixels), 8, 6, 0, 0, 0))
                     + chunk(b"IDAT", zlib.compress(rows))
                     + chunk(b"IEND", b""))


def rock(seed, color, contrast, veins=False):
    randomizer = random.Random(seed)
    mineral = [(randomizer.randrange(16), randomizer.randrange(16), randomizer.choice((-1, 1)))
               for _ in range(30)]
    palette = []
    for y in range(16):
        row = []
        for x in range(16):
            # Periodic strata continue across both axes. Every edge uses the same material
            # as the centre, and grains wrap naturally through the adjacent tile.
            phase = math.tau * (x + 3 * y) / 16
            value = contrast * (0.35 * math.sin(phase)
                                + 0.24 * math.cos(math.tau * (2 * x - y) / 16)
                                + 0.15 * math.sin(math.tau * (x - 2 * y) / 16))
            for mx, my, sign in mineral:
                dx = min(abs(x - mx), 16 - abs(x - mx))
                dy = min(abs(y - my), 16 - abs(y - my))
                if dx + dy <= 1:
                    value += sign * contrast * (0.29 if dx + dy == 0 else 0.13)
            if veins and (y - 3 - round(2 * math.sin(x * math.tau / 16))) % 8 == 0:
                row.append((148, 191, 191, 255) if (x + y) % 4 else (202, 225, 204, 255))
            else:
                row.append(tuple(max(0, min(255, round(channel + value))) for channel in color) + (255,))
        palette.append(row)
    return palette


def crop_sprite(stage, moss):
    canvas = [[(0, 0, 0, 0)] * 16 for _ in range(16)]
    green = ((63, 94, 87), (103, 147, 130), (164, 187, 161)) if moss else (
        (67, 77, 71), (109, 139, 120), (162, 179, 143))
    for center, height in ((4, 3 + stage * 2), (8, 4 + stage * 3), (11, 2 + stage * 3)):
        for offset in range(height):
            y = 15 - offset
            canvas[y][center] = green[1] + (255,)
            if offset in (1, 3, 5, 7, 9):
                direction = -1 if offset % 4 == 1 else 1
                canvas[y][center + direction] = green[0] + (255,)
                canvas[y - 1][center + direction * 2] = green[2] + (255,)
        if stage == 3:
            tone = (193, 211, 199, 255) if moss else (185, 151, 116, 255)
            for dx, dy in ((0, 0), (-1, 0), (1, 0), (0, -1)):
                canvas[16 - height + dy][center + dx] = tone
    return canvas


def icon(rows, colors):
    clear = (0, 0, 0, 0)
    canvas = [[clear] * 16 for _ in range(16)]
    left, top = (16 - max(map(len, rows))) // 2, (16 - len(rows)) // 2
    for y, row in enumerate(rows, top):
        for x, char in enumerate(row, left):
            if char != ".":
                canvas[y][x] = colors[char] + (255,)
    return canvas


def models_and_textures():
    stones = {
        "rammed_lunar_regolith": (23, (114, 111, 119), 19, False),
        "lunar_paving": (75, (85, 86, 96), 13, False),
        "anorthosite_plaster": (103, (154, 151, 153), 16, False),
        "lunar_vein_light": (175, (115, 133, 136), 12, True),
        "cultivated_regolith": (227, (115, 97, 96), 23, False),
    }
    for name, style in stones.items():
        png(ASSETS / "textures/block" / (name + ".png"), rock(*style))
        write_json(ASSETS / "blockstates" / (name + ".json"), {"variants": {"": {"model": NS + "block/" + name}}})
        write_json(ASSETS / "models/block" / (name + ".json"), {
            "parent": "minecraft:block/cube_all", "textures": {"all": NS + "block/" + name}})
        write_json(ASSETS / "models/item" / (name + ".json"), {"parent": NS + "block/" + name})
        write_json(DATA / "loot_tables/blocks" / (name + ".json"), {
            "type": "minecraft:block", "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": NS + name}],
                                                   "conditions": [{"condition": "minecraft:survives_explosion"}]}]})
    for crop, moss in (("dustroot_crop", False), ("silvermoss_crop", True)):
        for stage in range(4):
            name = f"{crop}_{stage}"
            png(ASSETS / "textures/block" / (name + ".png"), crop_sprite(stage, moss))
            write_json(ASSETS / "models/block" / (name + ".json"), {
                "parent": "minecraft:block/crop", "render_type": "minecraft:cutout",
                "textures": {"crop": NS + "block/" + name}})
        write_json(ASSETS / "blockstates" / (crop + ".json"), {
            "variants": {f"age={i}": {"model": NS + f"block/{crop}_{(0, 0, 1, 1, 2, 2, 2, 3)[i]}"}
                         for i in range(8)}})
    icons = {
        "dustroot_seeds": (["..o..", ".olo.", "ol.o.", ".o..o", "..olo", "...o."], (154, 125, 102), (219, 183, 138)),
        "silvermoss_spores": (["o.o.o", ".lol.", "ololo", ".olo.", "..o.."], (101, 141, 124), (187, 212, 191)),
        "dustroot": (["..ooo...", ".olllo..", "ooolllo.", ".ollllo.", ".olloo..", "..olo...", "...o...."],
                     (144, 102, 79), (216, 168, 117)),
        "silvermoss": (["..oo..o", ".ololol", "olllloo", ".ollllo", "..oooo."], (83, 134, 127), (156, 204, 186)),
        "moonshade_prism": (["...o...", "..olo..", ".olllo.", "olllloo", ".ollolo", "..olo..", "...o..."],
                            (71, 62, 103), (163, 153, 208)),
        "lunar_echo_whistle": (["....ooo", "...oloo", "..ollo.", ".ollo..", "olo....", "oo....."],
                               (87, 102, 113), (166, 186, 181)),
        "singing_lunar_shard": (["....o.", "...olo", "..oloo", ".oloo.", "oloo..", "oo...."],
                                (92, 112, 129), (173, 203, 209)),
    }
    for name, (rows, dark, light) in icons.items():
        png(ASSETS / "textures/item" / (name + ".png"), icon(rows, {"o": dark, "l": light}))
        write_json(ASSETS / "models/item" / (name + ".json"), {
            "parent": "minecraft:item/generated", "textures": {"layer0": NS + "item/" + name}})
    write_json(ASSETS / "models/item/lunar_villager_spawn_egg.json", {"parent": "minecraft:item/template_spawn_egg"})


if __name__ == "__main__":
    worldgen()
    models_and_textures()
