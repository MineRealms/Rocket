"""Build the Overworld city-state templates and village structure overrides."""
import json
from pathlib import Path

from build_lunar_ruins import AIR, Template

DATA = Path(__file__).resolve().parents[1] / "forge/astra-civilization/src/main/resources/data"
SIZE = 87
CENTER = SIZE // 2
WALLS = (3, SIZE - 4)
GROUND = 5
PLOTS = (7, 19, 31, 47, 59, 71)
PALETTES = {
    "plains": ("stone_bricks", "cobblestone", "oak", "bricks", "brick_stairs", "white_terracotta", "green_terracotta"),
    "desert": ("cut_sandstone", "smooth_sandstone", "acacia", "smooth_sandstone", "smooth_sandstone_stairs",
               "terracotta", "orange_terracotta"),
    "savanna": ("mud_bricks", "packed_mud", "acacia", "red_sandstone", "red_sandstone_stairs",
                "yellow_terracotta", "red_terracotta"),
    "snowy": ("stone_bricks", "polished_andesite", "spruce", "deepslate_tiles", "deepslate_tile_stairs",
              "calcite", "light_blue_terracotta"),
    "taiga": ("mossy_stone_bricks", "cobblestone", "spruce", "dark_oak_planks", "dark_oak_stairs",
              "white_terracotta", "brown_terracotta"),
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


def bed(city, x, head, direction, color="brown"):
    foot = head + (1 if direction == "north" else -1)
    for z, part in ((head, "head"), (foot, "foot")):
        city.set(x, 6, z, block(color + "_bed"), part=part, facing=direction, occupied="false")


def street_bin(city, x, z):
    city.set(x, GROUND + 1, z, block("barrel"), facing="up", open="false")
    city.block_entities[x, GROUND + 1, z] = {
        "id": (8, "minecraft:barrel"),
        "CustomName": (8, json.dumps({"translate": "container.bandfolk.street_bin"})),
    }


def window(city, x, z, axis, masonry, lintel, *, timber=True):
    # Structure templates store the pane's shape. Set both arms along its wall.
    north_south = axis == "z"
    connections = dict(north=str(north_south).lower(), south=str(north_south).lower(),
                       west=str(not north_south).lower(), east=str(not north_south).lower())
    for offset in range(2):
        pane_x, pane_z = (x, z + offset) if north_south else (x + offset, z)
        city.set(pane_x, 6, pane_z, masonry)
        city.box(pane_x, 7, pane_z, pane_x, 8, pane_z, block("glass_pane"), **connections)
        city.set(pane_x, 9, pane_z, lintel, **({"axis": axis} if timber else {}))


def roof_profile(city, x1, z1, eave, along_z, stairs, ridge, plaster, beam):
    # Work across the roof in u and along the ridge in v.
    def point(u, y, v):
        return (x1 + u, y, z1 + v) if along_z else (x1 + v, y, z1 + u)

    def line(u, y, v1, v2, material, **state):
        city.box(*point(u, y, v1), *point(u, y, v2), material, **state)

    inward = ("east", "west") if along_z else ("south", "north")
    for rise in range(4):
        y = eave + rise
        for end in (0, 8):
            for u in range(rise + 1, 8 - rise):
                if u == 4:
                    city.set(*point(u, y, end), beam, axis="y")
                elif y == eave:
                    city.set(*point(u, y, end), beam, axis="x" if along_z else "z")
                else:
                    city.set(*point(u, y, end), plaster)
        for u, direction in ((rise, inward[0]), (8 - rise, inward[1])):
            line(u, y, 0, 8, stairs, facing=direction, half="bottom", shape="straight", waterlogged="false")
    line(4, eave + 4, 0, 8, ridge)


def gabled_building(city, x1, z1, kind, palette, enters_from_north, pattern):
    stone, _, wood, roof, roof_stairs, plaster, accent = palette
    masonry, rafters, roofing, roof_steps, infill, color = map(
        block, (stone, wood + "_planks", roof, roof_stairs, plaster, accent))
    beam = block("stripped_" + wood + "_log")
    x2, z2 = x1 + 8, z1 + 8
    mid_x, mid_z = x1 + 4, z1 + 4
    entry = z1 if enters_from_north else z2
    deep_wall = z2 if enters_from_north else z1
    facing = "north" if enters_from_north else "south"
    toward_door = -1 if enters_from_north else 1
    civic = kind not in ("farmhouse", "house")
    if kind == "house":
        infill = block((plaster, accent, "yellow_terracotta", "light_gray_terracotta")[pattern])
        if pattern == 1:
            if wood == "acacia":
                roofing, roof_steps = block("mud_bricks"), block("mud_brick_stairs")
            elif roof == "bricks":
                roofing, roof_steps = block("deepslate_tiles"), block("deepslate_tile_stairs")
            else:
                roofing, roof_steps = block("bricks"), block("brick_stairs")
        elif pattern == 3:
            roofing, roof_steps = rafters, block(wood + "_stairs")
    elif kind in ("market", "bakery", "library", "clinic"):
        infill = block({"market": "yellow_terracotta", "bakery": "orange_terracotta",
                        "library": plaster, "clinic": "white_terracotta"}[kind])

    city.box(x1, 5, z1, x2, 5, z2, rafters)
    city.box(x1, 6, z1, x2, 9, z2, infill)
    city.box(x1 + 1, 6, z1 + 1, x2 - 1, 9, z2 - 1, AIR)
    for z in (z1, z2):
        city.box(x1, 6, z, x2, 6, z, masonry)
        city.box(x1, 9, z, x2, 9, z, beam, axis="x")
    for x in (x1, x2):
        city.box(x, 6, z1, x, 6, z2, masonry)
        city.box(x, 9, z1, x, 9, z2, beam, axis="z")
        for z in (z1, z2):
            city.box(x, 7, z, x, 9, z, beam, axis="y")
        city.box(x, 7, mid_z, x, 9, mid_z, beam, axis="y")
        for z in (z1 + 1, z2 - 2):
            window(city, x, z, "z", masonry, beam)
    for z in (entry, deep_wall):
        for x in (x1 + 1, x2 - 2):
            window(city, x, z, "x", masonry, beam)
    door(city, mid_x, entry, wood, facing)
    for x in (mid_x - 1, mid_x + 1):
        city.box(x, 7, entry, x, 8, entry, beam, axis="y")
    city.box(mid_x - 1, 9, entry, mid_x + 1, 9, entry, color)

    eave = 10 if kind in ("farmhouse", "smithy", "storehouse") else 11 + pattern % 2
    eave = 13 if kind in ("library", "barracks") else eave
    if eave > 10:
        city.box(x1, 10, z1, x2, eave - 1, z2, infill)
        city.box(x1 + 1, 10, z1 + 1, x2 - 1, eave - 1, z2 - 1, AIR)
        for x in (x1, mid_x, x2):
            for z in (z1, z2):
                city.box(x, 10, z, x, eave - 1, z, beam, axis="y")
        for x in (x1, x2):
            city.box(x, 10, mid_z, x, eave - 1, mid_z, beam, axis="y")
        # Project the upper street-facing beam above head height.
        if abs(entry + toward_door - CENTER) > 3:
            city.box(x1, 10, entry + toward_door, x2, 10, entry + toward_door, beam, axis="x")
    along_z = civic or pattern < 2
    roof_profile(city, x1, z1, eave, along_z, roof_steps, roofing, infill, beam)
    if kind in ("farmhouse", "smithy"):
        city.box(x2 - 2, 11, mid_z + 1, x2 - 2, eave + 5, mid_z + 1, masonry)
        city.set(x2 - 2, eave + 6, mid_z + 1, block("stone_brick_wall"))
    if kind in ("market", "clinic", "bakery"):
        stripe = {"market": "green_wool", "clinic": "red_wool", "bakery": "yellow_wool"}[kind]
        for x in range(mid_x - 2, mid_x + 3):
            city.set(x, 9, entry + toward_door, block("white_wool" if x % 2 == mid_x % 2 else stripe))
        city.set(mid_x, 8, entry + toward_door, block("lantern"), hanging="true", waterlogged="false")
    elif pattern in (0, 2):
        for x in (x1 + 2, x2 - 2):
            city.set(x, 6, entry + toward_door, block("potted_fern"))
    city.light(x1 + 1, 6, entry - toward_door)
    city.light(x2 - 1, 6, deep_wall + toward_door)


def desert_building(city, x1, z1, kind, palette, enters_from_north, pattern):
    stone, plaster, wood, _, _, _, accent = palette
    masonry, wall, chiseled, blue, orange = map(block, (
        stone, plaster, "chiseled_sandstone", "blue_terracotta", accent,
    ))
    x2, z2 = x1 + 8, z1 + 8
    mid_x, mid_z = x1 + 4, z1 + 4
    entry, rear = (z1, z2) if enters_from_north else (z2, z1)
    outward = -1 if enters_from_north else 1
    civic = kind not in ("house", "farmhouse")
    deck = (12 if civic else 10) + pattern % 2
    trim = blue if civic or pattern in (0, 3) else orange

    city.box(x1, GROUND, z1, x2, deck, z2, wall)
    city.box(x1 + 1, 6, z1 + 1, x2 - 1, deck - 1, z2 - 1, AIR)
    for x in (x1, x2):
        city.box(x, 6, z1, x, 6, z2, masonry)
        for z in (z1, z2):
            city.box(x, 7, z, x, deck, z, masonry)
            city.set(x, 9, z, chiseled)
        for z in (z1 + 1, z2 - 2):
            window(city, x, z, "z", masonry, masonry, timber=False)
    for z in (z1, z2):
        city.box(x1, 6, z, x2, 6, z, masonry)
        city.box(x1 + 1, 9, z, x2 - 1, 9, z, masonry)
        for x in (x1 + 1, x2 - 2):
            window(city, x, z, "x", masonry, masonry, timber=False)
    door(city, mid_x, entry, wood, "north" if enters_from_north else "south")
    for x, facing in ((mid_x - 1, "east"), (mid_x + 1, "west")):
        city.box(x, 7, entry, x, 8, entry, chiseled)
        city.set(x, 8, entry + outward, block("smooth_sandstone_stairs"),
                 facing=facing, half="top", shape="straight", waterlogged="false")
    city.set(mid_x, 8, entry, chiseled)
    city.box(mid_x - 1, 9, entry, mid_x + 1, 9, entry, trim)

    # Flat roofs have a cut-sandstone cornice and a low parapet with taller corner piers.
    for x in (x1, x2):
        city.box(x, deck, z1, x, deck, z2, masonry)
        city.box(x, deck + 1, z1, x, deck + 1, z2, wall)
        for z in (z1, mid_z, z2):
            city.set(x, deck + 1, z, chiseled)
    for z in (z1, z2):
        city.box(x1, deck, z, x2, deck, z, masonry)
        city.box(x1 + 1, deck + 1, z, x2 - 1, deck + 1, z, wall)
        city.set(mid_x, deck + 1, z, trim)
    for x in (x1, x2):
        for z in (z1, z2):
            city.set(x, deck + 2, z, chiseled)
    if civic:
        city.box(mid_x - 2, deck + 1, mid_z - 2, mid_x + 2, deck + 2, mid_z + 2, wall)
        for x in (mid_x - 2, mid_x + 2):
            city.box(x, deck + 2, mid_z - 1, x, deck + 2, mid_z + 1, trim)
        for z in (mid_z - 2, mid_z + 2):
            city.box(mid_x - 1, deck + 2, z, mid_x + 1, deck + 2, z, trim)
        city.box(mid_x - 2, deck + 3, mid_z - 2, mid_x + 2, deck + 3, mid_z + 2, masonry)
        city.box(mid_x - 1, deck + 4, mid_z - 1, mid_x + 1, deck + 4, mid_z + 1, wall)
    elif pattern in (0, 2):
        for x in (x1 + 1, x2 - 1):
            for z in (mid_z - 1, mid_z + 1):
                city.box(x, deck + 1, z, x, deck + 2, z, block(wood + "_fence"))
        for z in range(mid_z - 1, mid_z + 2):
            city.box(x1 + 1, deck + 3, z, x2 - 1, deck + 3, z, block(wood + "_slab"), type="bottom")

    if kind in ("market", "bakery", "clinic"):
        shade = {"market": "cyan_wool", "bakery": "orange_wool", "clinic": "red_wool"}[kind]
        for x in range(mid_x - 3, mid_x + 4):
            cloth = "white_wool" if (x - mid_x) % 2 else shade
            city.box(x, 9, min(entry + outward, entry + 2 * outward),
                     x, 9, max(entry + outward, entry + 2 * outward), block(cloth))
        for x in (mid_x - 3, mid_x + 3):
            city.box(x, 6, entry + 2 * outward, x, 8, entry + 2 * outward, block(wood + "_fence"))
        city.set(mid_x, 8, entry + outward, block("lantern"), hanging="true", waterlogged="false")
    else:
        for x in (x1 + 2, x2 - 2):
            city.set(x, 6, entry + outward, block("potted_dead_bush" if pattern % 2 else "potted_cactus"))
    city.light(x1 + 1, 6, entry - outward)
    city.light(x2 - 1, 6, rear + outward)


def furnish_building(city, x1, z1, kind, role, enters_from_north):
    x2, z2 = x1 + 8, z1 + 8
    mid_x, mid_z = x1 + 4, z1 + 4
    back = z2 - 1 if enters_from_north else z1 + 1

    if kind in ("farmhouse", "house"):
        bed_direction = "south" if enters_from_north else "north"
        for x in (x1 + 1, x1 + 3, x2 - 3, x2 - 1):
            bed(city, x, back, bed_direction)
        job = "composter" if kind == "farmhouse" else "barrel"
        city.set(x1 + 1, 6, mid_z, block(job))
        city.set(x2 - 1, 6, mid_z, block("barrel"), facing="up", open="false")
        for x in ((x1 + 2, x2 - 2) if kind == "farmhouse" else (mid_x,)):
            resident(city, x, mid_z, role)
        return

    fixtures = {
        "smithy": ("blast_furnace", "anvil", "smithing_table", "grindstone"),
        "market": ("cartography_table", "loom", "barrel", "barrel"),
        "library": ("bookshelf", "lectern", "bookshelf", "bookshelf"),
        "clinic": ("brewing_stand", "cauldron", "barrel", "barrel"),
        "storehouse": ("barrel", "barrel", "chest", "barrel"),
        "stonemason": ("stonecutter", "decorated_pot", "furnace", "barrel"),
        "bakery": ("smoker", "furnace", "barrel", "crafting_table"),
        "barracks": ("fletching_table", "barrel", "target", "smithing_table"),
    }
    for x, fixture in zip((x1 + 2, x1 + 3, x2 - 3, x2 - 2), fixtures[kind]):
        city.set(x, 6, back, block(fixture))
    if kind in ("clinic", "barracks"):
        bed_direction = "south" if enters_from_north else "north"
        bed(city, x1 + 1, mid_z, bed_direction, "white" if kind == "clinic" else "blue")
        bed(city, x2 - 1, mid_z, bed_direction, "white" if kind == "clinic" else "blue")
    resident(city, mid_x, mid_z, role)


def desert_courtyard(city, x, z, masonry):
    # The fountain's waterlogged slabs are enclosed on every side above a solid street grade.
    city.box(x + 2, 6, z + 2, x + 6, 6, z + 6, masonry)
    city.box(x + 3, 6, z + 3, x + 5, 6, z + 5, block("smooth_sandstone_slab"),
             type="bottom", waterlogged="true")
    city.set(x + 4, 6, z + 4, block("chiseled_sandstone"))
    city.set(x + 4, 7, z + 4, block("blue_terracotta"))
    for dx in (2, 6):
        for dz in (2, 6):
            city.set(x + dx, 7, z + dz, block("potted_cactus"))


def city_state(variant, palette, template):
    stone, road, wood, roof, _, _, accent = palette
    masonry, paving, rafters, roofing, color = map(block, (stone, road, wood + "_planks", roof, accent))
    city = Template([SIZE, 23, SIZE])
    desert = variant == "desert"
    build_shell = desert_building if desert else gabled_building

    # The full courtyard is at one grade, including plot margins and wall passages.
    inner_min, inner_max = WALLS[0] + 1, WALLS[1] - 1
    city.box(inner_min, 3, inner_min, inner_max, GROUND, inner_max, paving)
    city.box(inner_min, 6, inner_min, inner_max, 12, inner_max, AIR)

    def pave(x1, z1, x2, z2):
        city.box(x1, 4, z1, x2, 5, z2, paving)
        city.box(x1, 6, z1, x2, 9, z2, AIR)

    pave(CENTER - 3, 0, CENTER + 3, SIZE - 1)
    pave(0, CENTER - 3, SIZE - 1, CENTER + 3)
    for edge in (CENTER - 3, CENTER + 3):
        city.box(edge, GROUND, inner_min + 1, edge, GROUND, inner_max - 1, masonry)
        city.box(inner_min + 1, GROUND, edge, inner_max - 1, GROUND, edge, masonry)
    for x in range(CENTER - 3, CENTER + 4):
        for z in range(CENTER - 3, CENTER + 4):
            if abs(x - CENTER) + abs(z - CENTER) in (0, 2, 5):
                city.set(x, GROUND, z, masonry)
    for boundary in WALLS:
        for offset in (-1, 0, 1):
            city.box(WALLS[0], 1, boundary + offset, WALLS[1], 11, boundary + offset, masonry)
            city.box(boundary + offset, 1, WALLS[0], boundary + offset, 11, WALLS[1], masonry)
        for interval in range(inner_min, WALLS[1], 2):
            city.set(interval, 12, boundary, masonry)
            city.set(boundary, 12, interval, masonry)
        outer = boundary + (-1 if boundary == WALLS[0] else 1)
        for interval in range(10, SIZE - 10, 8):
            if abs(interval - CENTER) < 6:
                continue
            city.box(interval, 6, outer, interval, 11, outer, roofing)
            city.box(outer, 6, interval, outer, 11, interval, roofing)
        inner = boundary + (1 if boundary == WALLS[0] else -1)
        for interval in range(7, SIZE - 7):
            if interval == CENTER - 3:
                continue
            rail = block(wood + "_fence")
            city.set(interval, 12, inner, rail, east="true", west="true")
            city.set(inner, 12, interval, rail, north="true", south="true")
    for x in WALLS:
        for z in WALLS:
            city.box(x - 2, 1, z - 2, x + 2, 14, z + 2, masonry)
            city.box(x - 1, 6, z - 1, x + 1, 13, z + 1, AIR)
            for offset in (-2, 0, 2):
                for side in (-2, 2):
                    city.set(x + offset, 15, z + side, masonry)
                    city.set(x + side, 15, z + offset, masonry)
            city.light(x, 15, z)

    for boundary, face, north_south in ((WALLS[0], "north", True), (WALLS[1], "south", True),
                                       (WALLS[0], "west", False), (WALLS[1], "east", False)):
        def coords(axis, offset):
            return (offset, axis) if north_south else (axis, offset)

        inward = 1 if boundary == WALLS[0] else -1
        for shift in (-2, -1, 1, 2):
            offset = CENTER + shift
            for axis in range(boundary - 1, boundary + 2):
                x, z = coords(axis, offset)
                pave(x, z, x, z)
                city.set(x, 8, z, rafters)
                city.set(x, 9, z, masonry)
            x, z = coords(boundary, offset)
            door(city, x, z, wood, face, "left" if shift in (-2, 1) else "right")
        x, z = coords(boundary - 2 * inward, CENTER)
        city.set(x, 7, z, masonry)
        city.light(x, 8, z)
        # The larger gatehouse towers mark all four entrances.
        for offset in (CENTER - 5, CENTER + 5):
            x, z = coords(boundary, offset)
            cap = 16 if offset < CENTER else 18
            city.box(x - 1, 6, z - 1, x + 1, cap, z + 1, masonry)
            for height in (12, cap - 1):
                outside_x, outside_z = coords(boundary - inward, offset)
                if desert:
                    city.set(outside_x, height, outside_z, block("chiseled_sandstone"))
                    city.set(outside_x, height - 1, outside_z, block("blue_terracotta"))
                else:
                    city.set(outside_x, height, outside_z, block("dark_oak_fence"),
                             north="true", south="true", west="true", east="true")
            for rise in range(3):
                radius = 2 - rise
                city.box(x - radius, cap + rise, z - radius, x + radius, cap + rise, z + radius, roofing)
            city.light(x, cap + 3, z)
        for offset in range(CENTER - 1, CENTER + 2):
            x, z = coords(boundary, offset)
            city.set(x, 10 + (offset == CENTER), z, color)
        # A stair inside each gate lets defenders reach the curtain wall from the street.
        for step in range(6):
            x, z = coords(boundary + (7 - step) * inward, CENTER - 3)
            if step > 0:
                city.box(x, 6, z, x, 5 + step, z, masonry)
            city.set(x, 6 + step, z, block(wood + "_stairs"), facing=face,
                     half="bottom", shape="straight", waterlogged="false")
            city.box(x, 7 + step, z, x, 9 + step, z, AIR)
        x, z = coords(boundary + 5 * inward, CENTER - 1)
        resident(city, x, z, "WARDEN")

    districts = (
        ("garden", "farmhouse", "house", "house", "farmhouse", "garden"),
        ("house", "house", "smithy", "market", "house", "house"),
        ("house", "house", "library", "clinic", "house", "house"),
        ("house", "house", "storehouse", "stonemason", "house", "house"),
        ("house", "house", "bakery", "barracks", "house", "house"),
        ("garden", "farmhouse", "house", "house", "farmhouse", "garden"),
    )
    for row, z in enumerate(PLOTS):
        for column, x in enumerate(PLOTS):
            kind = districts[row][column]
            if kind == "garden":
                if desert:
                    desert_courtyard(city, x, z, masonry)
                else:
                    for dx in (2, 6):
                        for dz in (2, 6):
                            city.set(x + dx, GROUND + 1, z + dz, block("moss_block"))
                            city.set(x + dx, GROUND + 2, z + dz, block("potted_fern"))
                    city.set(x + 4, GROUND + 1, z + 4, masonry)
                    city.light(x + 4, GROUND + 2, z + 4)
                street_bin(city, x + 1, z + 4)
                resident(city, x + 4, z + (1 if desert else 2), "TRADER")
                continue
            role = "FARMHAND" if kind == "farmhouse" else "HAULER" if kind == "house" else "TRADER"
            # Each pair of rows opens onto the same continuous side street.
            plot_x = x + (row % 2 if column != 2 else 0)
            enters_from_north = row % 2 == 1
            pattern = (row + column * 3) % 4
            build_shell(city, plot_x, z, kind, palette, enters_from_north, pattern)
            furnish_building(city, plot_x, z, kind, role, enters_from_north)

    # One planted cell per starting resident. Reserve more soil for growth and
    # keep the three central street columns clear between the irrigation covers.
    for x, water_x, crop in ((CENTER - 3, CENTER - 2, "wheat"), (CENTER + 3, CENTER + 2, "carrots")):
        for z in (*range(13, 38), *range(49, 74)):
            city.set(x, GROUND - 1, z, block("coarse_dirt"))
            city.set(water_x, GROUND, z, block(wood + "_slab"), type="top", waterlogged="true")
            if z in range(14, 25) or z in range(62, 73):
                city.set(x, GROUND, z, block("farmland"), moisture="7")
                city.set(x, GROUND + 1, z, block(crop), age="4")
            else:
                city.set(x, GROUND, z, block("dirt"))

    for x in (CENTER - 3, CENTER + 3):
        for z in (CENTER - 3, CENTER + 3):
            city.set(x, 6, z, masonry)
            city.box(x, 7, z, x, 8, z, block(wood + "_fence"))
            city.light(x, 9, z)
    for x in (CENTER - 3, CENTER + 3):
        for z in range(CENTER - 1, CENTER + 2):
            city.set(x, 6, z, block(wood + "_stairs"), facing="west" if x < CENTER else "east",
                     half="bottom", shape="straight", waterlogged="false")
        for z in (12, 28, SIZE - 29, SIZE - 13):
            street_bin(city, x + (1 if x < CENTER else -1), z)
    # An open canopy frames the civic bell without closing the crossroads.
    column = block("chiseled_sandstone") if desert else block("stripped_" + wood + "_log")
    for x in (CENTER - 1, CENTER + 1):
        for z in (CENTER - 1, CENTER + 1):
            city.set(x, GROUND + 1, z, masonry)
            if desert:
                city.box(x, GROUND + 2, z, x, 10, z, column)
                city.set(x, 9, z, block("blue_terracotta"))
            else:
                city.box(x, GROUND + 2, z, x, 10, z, column, axis="y")
    city.box(CENTER - 2, 11, CENTER - 2, CENTER + 2, 11, CENTER + 2, roofing)
    city.box(CENTER - 1, 12, CENTER - 1, CENTER + 1, 12, CENTER + 1, roofing)
    for z in (CENTER - 2, CENTER + 2):
        city.set(CENTER, 10, z, block("lantern"), hanging="true", waterlogged="false")
    city.set(CENTER, GROUND + 1, CENTER, block("bell"), attachment="floor", facing="north", powered="false")
    city.set(CENTER, GROUND, CENTER, block("jigsaw"), orientation="up_north")
    city.block_entities[CENTER, GROUND, CENTER] = {
        "id": (8, "minecraft:jigsaw"), "name": (8, "bandfolk:city_center"),
        "target": (8, "minecraft:empty"), "pool": (8, "minecraft:empty"),
        "final_state": (8, paving), "joint": (8, "rollable"),
    }
    # Existing starts reference the original template by name, including in partially generated cities.
    city.save(template, DATA / "bandfolk/structures")


def build():
    for variant, palette in PALETTES.items():
        template = f"citystates/fields/{variant}"
        city_state(variant, palette, template)
        site = "bandfolk:citystates/" + variant
        json_file(DATA / f"bandfolk/worldgen/template_pool/citystates/{variant}.json", {
            "name": site, "fallback": "minecraft:empty",
            "elements": [{"weight": 1, "element": {"element_type": "minecraft:single_pool_element",
                          "location": "bandfolk:" + template,
                          "processors": "minecraft:empty", "projection": "rigid"}}],
        })
        json_file(DATA / f"minecraft/worldgen/structure/village_{variant}.json", {
            "type": "minecraft:jigsaw", "biomes": f"#minecraft:has_structure/village_{variant}",
            "step": "surface_structures", "terrain_adaptation": "beard_box", "spawn_overrides": {},
            "start_pool": site, "start_jigsaw_name": "bandfolk:city_center",
            "start_height": {"absolute": -GROUND}, "project_start_to_heightmap": "WORLD_SURFACE_WG",
            "size": 1, "max_distance_from_center": 60, "use_expansion_hack": False,
        })


if __name__ == "__main__":
    build()
