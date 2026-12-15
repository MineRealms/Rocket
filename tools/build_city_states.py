"""Build the Overworld city-state templates and village structure overrides."""
import json
from pathlib import Path

from build_lunar_ruins import AIR, Template

DATA = Path(__file__).resolve().parents[1] / "forge/astra-civilization/src/main/resources/data"
CENTER = 31
GROUND = 5
PALETTES = {
    "plains": ("stone_bricks", "cobblestone", "oak", "bricks"),
    "desert": ("cut_sandstone", "smooth_sandstone", "acacia", "terracotta"),
    "savanna": ("mud_bricks", "packed_mud", "acacia", "red_terracotta"),
    "snowy": ("stone_bricks", "polished_andesite", "spruce", "deepslate_tiles"),
    "taiga": ("mossy_stone_bricks", "cobblestone", "spruce", "dark_oak_planks"),
}


def block(name):
    return "minecraft:" + name


def json_file(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2) + "\n", encoding="utf8")


def door(city, x, z, wood, facing, hinge="left"):
    for y, half in ((6, "lower"), (7, "upper")):
        city.set(x, y, z, block(wood + "_door"), facing=facing, hinge=hinge,
                 half=half, open="false", powered="false")


def resident(city, x, z, role):
    city.entities.append({
        "pos": (9, (6, [x + .5, 6., z + .5])),
        "blockPos": (9, (3, [x, 6, z])),
        "nbt": (10, {"id": (8, "minecraft:villager"), "PersistenceRequired": (1, 1),
                     "ForgeData": (10, {"BandfolkCityRole": (8, role)}),
                     "Bandfolk": (10, {"profession": (8, role), "loyalty": (3, 60)})}),
    })


def city_state(variant, stone, road, wood, roof):
    masonry, paving, rafters, roofing = map(block, (stone, road, wood + "_planks", roof))
    city = Template([63, 18, 63])

    def pave(x1, z1, x2, z2):
        city.box(x1, 4, z1, x2, 5, z2, paving)
        city.box(x1, 6, z1, x2, 9, z2, AIR)

    pave(28, 0, 34, 62)
    pave(0, 28, 62, 34)
    pave(25, 6, 27, 56)
    pave(35, 6, 37, 56)
    pave(24, 24, 38, 38)
    for low, high in ((5, 7), (55, 57)):
        pave(low, 5, high, 57)
        pave(5, low, 57, high)
    for boundary in (3, 59):
        for offset in (-1, 0, 1):
            city.box(3, 1, boundary + offset, 59, 11, boundary + offset, masonry)
            city.box(boundary + offset, 1, 3, boundary + offset, 11, 59, masonry)
        for interval in range(4, 59, 2):
            city.set(interval, 12, boundary, masonry)
            city.set(boundary, 12, interval, masonry)
    for x in (3, 59):
        for z in (3, 59):
            city.box(x - 2, 1, z - 2, x + 2, 14, z + 2, masonry)
            city.box(x - 1, 6, z - 1, x + 1, 13, z + 1, AIR)
            for offset in (-2, 0, 2):
                for side in (-2, 2):
                    city.set(x + offset, 15, z + side, masonry)
                    city.set(x + side, 15, z + offset, masonry)
            city.light(x, 15, z)

    for boundary, inside, face, north_south in ((3, 8, "north", True), (59, 54, "south", True),
                                               (3, 8, "west", False), (59, 54, "east", False)):
        def coords(axis, offset):
            return (offset, axis) if north_south else (axis, offset)

        for offset in (29, 30, 32, 33):
            for axis in range(boundary - 1, boundary + 2):
                x, z = coords(axis, offset)
                pave(x, z, x, z)
                city.set(x, 8, z, rafters)
                city.set(x, 9, z, masonry)
            x, z = coords(boundary, offset)
            door(city, x, z, wood, face, "left" if offset in (29, 32) else "right")
        # The larger gatehouse towers mark all four entrances.
        for offset in (26, 36):
            x, z = coords(boundary, offset)
            city.box(x - 1, 6, z - 1, x + 1, 14, z + 1, masonry)
            city.light(x, 15, z)
        # A stair inside each gate lets defenders reach the curtain wall from the street.
        inward = 1 if boundary == 3 else -1
        for step in range(6):
            x, z = coords(boundary + (7 - step) * inward, 24 if north_south else 27)
            if step > 0:
                city.box(x, 6, z, x, 5 + step, z, masonry)
            city.set(x, 6 + step, z, block(wood + "_stairs"), facing=face,
                     half="bottom", shape="straight", waterlogged="false")
            city.box(x, 7 + step, z, x, 9 + step, z, AIR)
        x, z = coords(inside, 30)
        resident(city, x, z, "WARDEN")

    houses = ((9, 23, 25, "east"), (39, 53, 37, "west"))
    stations = (("composter", "FARMHAND"), ("smithing_table", "TRADER"),
                ("fletching_table", "HAULER"), ("barrel", "TRADER"))
    for x1, x2, street, face in houses:
        for row, z1 in enumerate((8, 18, 36, 46)):
            z2, entrance = z1 + 8, z1 + 4
            dx = x2 if face == "east" else x1
            pave(min(dx, street), entrance, max(dx, street), entrance + 1)
            city.box(x1, 2, z1, x2, 5, z2, masonry)
            city.box(x1, 6, z1, x2, 9, z2, rafters)
            city.box(x1 + 1, 6, z1 + 1, x2 - 1, 9, z2 - 1, AIR)
            for x in (x1, x2):
                for z in (z1, z2):
                    city.box(x, 6, z, x, 9, z, masonry)
            for x in (x1 + 3, x1 + 7, x1 + 11):
                for z in (z1, z2):
                    city.set(x, 7, z, block("glass_pane"))
            door(city, dx, entrance, wood, face)
            for rise in range(4):
                city.box(x1 - 1, 10 + rise, z1 - 1 + rise, x2 + 1, 10 + rise, z2 + 1 - rise, roofing)
            for x in (x1 + 3, x1 + 6, x1 + 9, x1 + 12):
                for z, part in ((z1 + 1, "head"), (z1 + 2, "foot")):
                    city.set(x, 6, z, block("brown_bed"), part=part, facing="north", occupied="false")
            city.light(x1 + 2, 6, z2 - 1)
            station, role = stations[row]
            for x in (x1 + 5, x1 + 10):
                city.set(x, 6, z2 - 1, block(station))
                resident(city, x, entrance, role)
            city.set(x1 + 12, 6, z2 - 1, block("barrel"), facing="up", open="false")

    for x in (6, 54):
        for z in (10, 38):
            city.box(x, 5, z, x + 2, 5, z + 5, block("farmland"), moisture="7")
            city.box(x + 1, 5, z, x + 1, 5, z + 5, block("water"), level="0")
            city.box(x, 6, z, x, 6, z + 5, block("wheat"), age="7")
            city.box(x + 2, 6, z, x + 2, 6, z + 5, block("carrots"), age="7")
            for corner in (z - 1, z + 6):
                city.set(x + 1, 5, corner, paving)

    for x in (27, 35):
        for z in (27, 35):
            city.box(x, 6, z, x, 7, z, masonry)
            city.light(x, 8, z)
            resident(city, x, z + (1 if z < CENTER else -1), "TRADER")
    city.set(CENTER, GROUND, CENTER, block("jigsaw"), orientation="up_north")
    city.block_entities[CENTER, GROUND, CENTER] = {
        "id": (8, "minecraft:jigsaw"), "name": (8, "bandfolk:city_center"),
        "target": (8, "minecraft:empty"), "pool": (8, "minecraft:empty"),
        "final_state": (8, paving), "joint": (8, "rollable"),
    }
    city.save("citystates/" + variant, DATA / "bandfolk/structures")


def build():
    for variant, palette in PALETTES.items():
        city_state(variant, *palette)
        site = "bandfolk:citystates/" + variant
        json_file(DATA / f"bandfolk/worldgen/template_pool/citystates/{variant}.json", {
            "name": site, "fallback": "minecraft:empty",
            "elements": [{"weight": 1, "element": {"element_type": "minecraft:single_pool_element",
                          "location": site, "processors": "minecraft:empty", "projection": "rigid"}}],
        })
        json_file(DATA / f"minecraft/worldgen/structure/village_{variant}.json", {
            "type": "minecraft:jigsaw", "biomes": f"#minecraft:has_structure/village_{variant}",
            "step": "surface_structures", "terrain_adaptation": "beard_box", "spawn_overrides": {},
            "start_pool": site, "start_jigsaw_name": "bandfolk:city_center",
            "start_height": {"absolute": -GROUND}, "project_start_to_heightmap": "WORLD_SURFACE_WG",
            "size": 1, "max_distance_from_center": 48, "use_expansion_hack": False,
        })


if __name__ == "__main__":
    build()
