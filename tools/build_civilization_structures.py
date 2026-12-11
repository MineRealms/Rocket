"""Build the rigid site templates as Java Edition structure NBT."""
import gzip
import struct
from pathlib import Path

DATA = Path(__file__).resolve().parents[1] / "forge-1.20.1-47.4.29-mdk/src/main/resources/data/immersiveastra/structures"
NS = "immersiveastra:"


def string(value):
    raw = value.encode("utf8")
    return struct.pack(">H", len(raw)) + raw


def encode(kind, value):
    if kind in (1, 3, 6):
        return struct.pack({1: ">b", 3: ">i", 6: ">d"}[kind], value)
    if kind == 8:
        return string(value)
    if kind == 9:
        child, items = value
        return bytes([child]) + struct.pack(">i", len(items)) + b"".join(encode(child, item) for item in items)
    if kind == 10:
        return b"".join(bytes([tag]) + string(name) + encode(tag, data)
                        for name, (tag, data) in value.items()) + bytes(1)
    raise ValueError(kind)


def site(name, pump):
    palette, blocks, entities = [], {}, []

    def place(x, y, z, block, **properties):
        state = {"Name": (8, block if ":" in block else "minecraft:" + block)}
        if properties:
            state["Properties"] = (10, {k: (8, str(v)) for k, v in properties.items()})
        if state not in palette:
            palette.append(state)
        blocks[x, y, z] = palette.index(state)

    def inhabitant(x, z, kind):
        pos = [x + 0.5, 1.0, z + 0.5]
        entities.append({"pos": (9, (6, pos)), "blockPos": (9, (3, [x, 1, z])),
                         "nbt": (10, {"id": (8, NS + kind), "PersistenceRequired": (1, 1)})})

    wall = NS+("dense_martian_rock" if pump else "dense_lunar_stone")
    floor = NS+("ferric_panel" if pump else "selenic_panel")
    for x in range(15):
        for z in range(15):
            for y in range(7):
                block = "air"
                if y == 0:
                    block = floor
                elif y == 6 or x in (0,14) or z in (0,14):
                    block = wall
                place(x, y, z, block)

    # A roof hatch leads down a continuous ladder fixed to the north wall.
    for y in range(1, 15):
        place(7,y,0,wall)
        for x in (6,8):
            place(x,y,1,wall)
        place(7,y,1,"ladder",facing="south",waterlogged="false")
        if y >= 6:
            place(7,y,2,"air")
    for x in (2,12):
        for z in (3,11):
            for y in range(1,6):
                place(x,y,z, NS+("kiln_brick" if pump else "selenoglyph_tile"))
            place(x,4,z,"ochre_froglight" if pump else NS+"lunar_lightguide")
    for x in range(4,11):
        place(x,0,9,NS+("duct_grate" if pump else "mirror_mosaic"))
    place(7,1,9,NS+("martian_pump" if pump else "lunar_archive"),facing="north",lit="false")
    for x in (4,10):
        place(x,1,9,NS+("pump_valve" if pump else "mirror_dial"),facing="north")

    if pump:
        # The exposed hoist and gantry mark the mouth of the underground works.
        for x in (4,10):
            for y in range(7,13):
                place(x,y,2,NS+"ferric_panel")
            for z in range(2,6):
                place(x,7,z,NS+"dense_martian_rock")
        for x in range(4,11):
            place(x,13,2,NS+"duct_grate")
        for y in range(8,13):
            place(8,y,2,"chain",axis="y",waterlogged="false")
        place(7,1,10,"cauldron")
        for z in range(4,12):
            place(1,2,z,NS+"duct_grate")
            place(13,1,z,"packed_ice")
        for x in (2,3,4):
            place(x,1,13,"barrel",facing="north",open="false")
        # The short bulkhead shields the arrival area from the service tunnel.
        for z in range(3,10):
            for y in range(1,5):
                place(11,y,z,NS+"kiln_brick" if y<3 else "tinted_glass")
        inhabitant(5,6,"pump_engineer")
        inhabitant(3,12,"ice_porter")
        inhabitant(12,7,"fissure_lurker")
    else:
        for x in (3,7,11):
            for y in range(2,5):
                place(x,y,13,NS+"mirror_mosaic" if y==3 else "tinted_glass")
        # Three tilted collector wings survive above the buried archive.
        for x,z,span in ((3,5,3),(11,5,3),(7,11,2)):
            for y in range(7,10):
                place(x,y,z,NS+"dense_lunar_stone")
            for dx in range(-span,span+1):
                height = 10 + abs(dx)//2
                for dz in (-1,0,1):
                    place(x+dx,height,z+dz,NS+"mirror_mosaic_slab",type="bottom",waterlogged="false")
                place(x+dx,height,z,"tinted_glass")
            place(x,12,z,"end_rod",facing="down")
        inhabitant(6,8,"seam_mender")
        inhabitant(11,11,"mirror_sentry")

    records = [{"pos": (9,(3,list(pos))), "state": (3,state)} for pos,state in blocks.items()]
    root = {"DataVersion": (3,3465), "size": (9,(3,[15,15,15])), "palette": (9,(10,palette)),
            "blocks": (9,(10,records)), "entities": (9,(10,entities))}
    DATA.mkdir(parents=True, exist_ok=True)
    (DATA/(name+".nbt")).write_bytes(gzip.compress(bytes([10,0,0])+encode(10,root),mtime=0))


def venus_thermal_station():
    palette, blocks = [], {}

    def place(x, y, z, block, **properties):
        name = block if ":" in block else "minecraft:" + block
        state = {"Name": (8, name)}
        if properties:
            state["Properties"] = (10, {key: (8, value) for key, value in properties.items()})
        if state not in palette:
            palette.append(state)
        blocks[x, y, z] = palette.index(state)

    wall = "polished_blackstone_bricks"
    for x in range(11):
        for z in range(11):
            for y in range(6):
                outer = x in (0, 10) or z in (0, 10)
                place(x, y, z, wall if outer or y in (0, 5) else "air")

    # The surface intake marks the ladder. The vent chamber sits behind an iron bulkhead.
    for y in range(1, 9):
        if y >= 6:
            place(2, y, 0, wall)
            place(3, y, 0, wall)
            place(4, y, 0, wall)
        place(3, y, 1, "ladder", facing="south", waterlogged="false")
    for x in (1, 9):
        for z in (1, 9):
            for y in range(6, 9):
                place(x, y, z, "polished_basalt", axis="y")
            place(x, 9, z, "shroomlight")
            place(x, 10, z, "yellow_stained_glass")
    for x in range(2, 9):
        place(x, 5, 8, "chiseled_polished_blackstone")
        place(x, 1, 4, wall)
        place(x, 2, 4, "glass" if x in (3, 7) else wall)
        for y in (3, 4):
            place(x, y, 4, wall)
    for x in (1, 9):
        for y in range(1, 5):
            place(x, y, 4, wall)
    for y, half in ((1, "lower"), (2, "upper")):
        place(5, y, 4, "iron_door", facing="north", half=half, hinge="left",
              open="false", powered="false")
    for z, facing in ((3, "north"), (5, "south")):
        place(4, 2, z, "stone_button", face="wall", facing=facing, powered="false")
    place(3, 4, 2, "ochre_froglight")
    place(7, 4, 7, "ochre_froglight")
    for x in (3, 7):
        for z in (6, 8):
            place(x, 0, z, "magma_block")
    place(5, 0, 6, NS + "venus_thermal_vent", released="false")

    records = [{"pos": (9, (3, list(pos))), "state": (3, state)} for pos, state in blocks.items()]
    root = {"DataVersion": (3, 3465), "size": (9, (3, [11, 11, 11])), "palette": (9, (10, palette)),
            "blocks": (9, (10, records)), "entities": (9, (10, []))}
    (DATA / "venus_thermal_station.nbt").write_bytes(gzip.compress(bytes([10, 0, 0]) + encode(10, root), mtime=0))



def venus_underground_base():
    palette, blocks, entities = [], {}, []

    def place(x, y, z, block, **properties):
        state = {"Name": (8, block if ":" in block else "minecraft:" + block)}
        if properties:
            state["Properties"] = (10, {key: (8, value) for key, value in properties.items()})
        if state not in palette:
            palette.append(state)
        blocks[x, y, z] = palette.index(state)

    wall = "polished_blackstone_bricks"
    floor = "polished_basalt"
    for x in range(17):
        for z in range(15):
            for y in range(9):
                outer = x in (0, 16) or z in (0, 14)
                block = floor if y == 0 else wall if outer or y == 8 else "air"
                props = {"axis": "y"} if y == 0 else {}
                place(x, y, z, block, **props)

    # Two pillars anchor an open landing deck and the north-wall access shaft.
    for x in range(5, 12):
        for z in range(1, 6):
            place(x, 11, z, wall)
    for x in (5, 11):
        for y in range(12, 16):
            place(x, y, 1, "polished_basalt", axis="y")
        place(x, 16, 1, "ochre_froglight")
    for y in range(1, 16):
        place(8, y, 1, wall)
        place(8, y, 2, "ladder", facing="south", waterlogged="false")
        place(8, y, 3, "air")
    for x in (7, 9):
        for y in range(1, 12):
            place(x, y, 1, wall)
            place(x, y, 2, wall)
    for x in range(5, 12):
        place(x, 11, 5, "smooth_basalt")
    for x, z in ((6, 2), (10, 2), (6, 5), (10, 5)):
        place(x, 12, z, "ochre_froglight")

    # The entrance corridor has a pressure door. The market and bunks are behind the bulkhead.
    for x in range(1, 16):
        for y in range(1, 8):
            if y == 2 and x in (4, 5, 11, 12):
                block = "glass"
            else:
                block = wall
            place(x, y, 6, block)
    for y, half in ((1, "lower"), (2, "upper")):
        place(8, y, 6, "iron_door", facing="north", half=half, hinge="left", open="false", powered="false")
    for z, facing in ((5, "north"), (7, "south")):
        place(9, 2, z, "stone_button", face="wall", facing=facing, powered="false")

    for x in (3, 7, 9, 13):
        for z in (4, 9, 12):
            place(x, 7, z, "ochre_froglight")
    for x in (3, 4, 5, 11, 12, 13):
        place(x, 1, 9, "smooth_basalt")
    for x in (2, 14):
        place(x, 1, 11, "barrel", facing="north", open="false")
        place(x, 1, 12, "yellow_bed", facing="south", occupied="false", part="foot")
        place(x, 1, 13, "yellow_bed", facing="south", occupied="false", part="head")
        place(x, 3, 12, "glass")
    for x in range(7, 10):
        place(x, 1, 13, "magma_block")
        place(x, 2, 13, "glass")
    for x in (4, 12):
        pos = [x + 0.5, 1.0, 10.5]
        entities.append({"pos": (9, (6, pos)), "blockPos": (9, (3, [x, 1, 10])),
                         "nbt": (10, {"id": (8, NS + "venus_resident"), "PersistenceRequired": (1, 1)})})

    records = [{"pos": (9, (3, list(pos))), "state": (3, state)} for pos, state in blocks.items()]
    root = {"DataVersion": (3, 3465), "size": (9, (3, [17, 17, 15])), "palette": (9, (10, palette)),
            "blocks": (9, (10, records)), "entities": (9, (10, entities))}
    (DATA / "venus_underground_base.nbt").write_bytes(gzip.compress(bytes([10, 0, 0]) + encode(10, root), mtime=0))


if __name__ == "__main__":
    site("lunar_mirror_array",False)
    site("martian_pumping_station",True)
    venus_thermal_station()
    venus_underground_base()
