"""Mars courtyard habitat and root-cellar farm with an underground packing line."""
from build_martian_settlements import AIR, BRICK, GRATE, NS, PANEL, ROCK, Building, worldgen
FIREBRICK = NS + "martian_firebrick"
LIGHT = NS + "martian_grow_lamp"


def ceiling_lamp(building, x, z):
    building.put(x, 5, z, LIGHT)
    for dx in (-1, 1):
        building.put(x + dx, 5, z, GRATE)


def hatch(building, x, z, surface):
    """A four-sided lining through overburden; two unobstructed cells to climb out."""
    for y in range(7, surface + 1):
        building.put(x - 1, y, z + 1, ROCK)
        building.put(x + 1, y, z + 1, ROCK)
        building.put(x, y, z + 2, BRICK)
    building.stairs_down(x, z, surface + 3)


def habitat():
    b = Building()
    # Four residential suites share a central court, mess and maintenance workshop.
    b.room(10, 8, 28, 29, 8, FIREBRICK, PANEL)
    for x in (0, 28):
        for z in (8, 19):
            b.room(x, z, x + 10, z + 10, 5, BRICK, ROCK)
    b.room(13, 1, 25, 8, 5, PANEL, BRICK)
    b.room(12, 29, 26, 37, 5, PANEL, BRICK)
    b.box(17, 1, 8, 20, 4, 8, AIR)
    b.box(17, 1, 29, 20, 4, 29, AIR)
    hatch(b, 19, 4, 15)
    for edge in (10, 28):
        for z in (12, 23):
            b.box(edge, 1, z, edge, 3, z + 2, AIR)
            b.box(edge, 4, z, edge, 4, z + 2, GRATE)

    for x in (0, 28):
        for z in (8, 19):
            # Mars has bed_works=false. Recessed padded berths cannot explode on use.
            for dx in (2, 6):
                b.box(x + dx, 1, z + 2, x + dx + 1, 1, z + 2, BRICK)
                b.put(x + dx, 2, z + 2, "minecraft:light_gray_carpet")
                b.put(x + dx + 1, 2, z + 2, "minecraft:orange_carpet")
            b.put(x + 5, 1, z + 8, "minecraft:barrel", facing="north", open="false")
            ceiling_lamp(b, x + 5, z + 5)
            b.put(x + 5, 3, z + 10, NS+"vent_louver", facing="north", open="false")

    # Green patches, built-in seats and guide strips around a central tall gathering hall.
    for x in (13, 24):
        for z in (12, 23):
            b.box(x, 1, z, x, 5, z, ROCK)
            b.put(x, 4, z, LIGHT)
            b.box(x, 6, z, x + 1, 6, z, GRATE)
    for x in (16, 21):
        b.box(x, 1, 16, x, 1, 20, BRICK)
    b.box(18, 0, 10, 19, 0, 28, BRICK)
    b.put(18, 1, 26, NS + "ventilation_governor", lit="false", annex="true")
    b.put(19, 1, 26, "minecraft:lever", face="floor", facing="east", powered="false")

    # Shared canteen has working cooking and crafting stations.
    b.box(13, 1, 35, 24, 1, 35, FIREBRICK)
    b.put(15, 1, 35, "minecraft:smoker", facing="north", lit="false")
    b.put(23, 1, 35, "minecraft:crafting_table")
    for x in (15, 22):
        b.box(x, 1, 31, x + 1, 1, 31, PANEL)
    ceiling_lamp(b, 19, 33)
    # A broad square collar, fins and a lighted transom distinguish the surface refuge.
    for x in (16, 22):
        b.box(x, 6, 3, x, 18, 3, BRICK)
    b.box(16, 18, 3, 22, 18, 3, GRATE)
    b.put(19, 18, 3, LIGHT)
    ceiling_lamp(b, 17, 6)
    b.entity(17, 24, "vent_mechanic")
    b.entity(25, 32, "vent_mechanic")
    return b


def cellar():
    b = Building()
    # A single track connects the greenhouse loading bays to the dispatch room.
    b.room(2, 12, 35, 19, 5, BRICK, PANEL)
    b.room(3, 0, 16, 12, 5, ROCK, BRICK)
    b.room(19, 0, 33, 12, 5, ROCK, BRICK)
    b.room(2, 19, 15, 31, 5, FIREBRICK, PANEL)
    b.room(20, 19, 33, 30, 5, PANEL, ROCK)
    for x in (7, 23):
        b.box(x, 1, 12, x + 2, 3, 12, AIR)
        b.box(x, 1, 19, x + 2, 3, 19, AIR)
    hatch(b, 28, 25, 17)

    # Farmland remains hydrated by covered, waterlogged bottom-slab channels.
    # Dedicated grow lights are low enough to sustain crops without skylight.
    for left, crop in ((3, "carrots"), (19, "potatoes")):
        for x in (left + 3, left + 9):
            for z in range(3, 10):
                b.put(x, 0, z, "minecraft:stone_slab", type="bottom", waterlogged="true")
                for dx in (-1, 1):
                    b.put(x + dx, 0, z, "minecraft:farmland", moisture="7")
                    b.put(x + dx, 1, z, "minecraft:" + crop, age=str(3 + (x + z + dx) % 5))
            for z in (4, 8):
                b.put(x, 4, z, LIGHT)
                b.put(x, 5, z, GRATE)
        b.put(left + 1, 1, 10, "minecraft:composter", level="0")

    for x in range(3, 34):
        b.put(x, 1, 16, "minecraft:rail", shape="east_west", waterlogged="false")
    for x in (5, 14, 23, 32):
        ceiling_lamp(b, x, 15)
    for z in (23, 28):
        b.box(4, 1, z, 12, 1, z, BRICK)
        for x in (5, 11):
            b.put(x, 2, z, "minecraft:barrel", facing="up", open="false")
    b.put(6, 1, 20, "minecraft:hopper", facing="east", enabled="true")
    b.put(7, 1, 20, "minecraft:barrel", facing="up", open="false")
    b.put(10, 1, 21, NS + "frost_manifest", lit="false", annex="true")
    b.put(11, 1, 21, "minecraft:snow_block")
    ceiling_lamp(b, 8, 25)
    ceiling_lamp(b, 24, 24)

    # Low sawtooth intake hoods mark the farm. Keep the south side of the shaft open.
    for x in (23, 32):
        b.box(x, 6, 22, x + 1, 18, 22, FIREBRICK)
        b.put(x, 18, 22, NS + "vent_louver", facing="south", open="false")
    b.box(23, 19, 22, 33, 19, 22, GRATE)
    b.entity(10, 24, "ice_factor")
    b.entity(8, 15, "ice_porter")
    b.entity(11, 14, "ice_pack_beast")
    b.entity(14, 14, "ice_pack_beast", age=-24000)
    return b


if __name__ == "__main__":
    for name, build, biomes, depth in (
            ("martian_courtyard_habitat", habitat, ["wastelands", "canyon_creek"], -13),
            ("martian_root_cellar", cellar, ["polar_caps", "canyon_creek"], -15)):
        build().write(name)
        worldgen(name, biomes, depth)
