"""Build the two original rigid site templates as Java Edition structure NBT."""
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

    wall = "cut_red_sandstone" if pump else "polished_basalt"
    floor = "waxed_weathered_cut_copper" if pump else "polished_deepslate"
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
                place(x,y,z, "waxed_cut_copper" if pump else "chiseled_deepslate")
            place(x,4,z,"ochre_froglight" if pump else "pearlescent_froglight")
    for x in range(4,11):
        place(x,0,9,"waxed_copper_block" if pump else "smooth_quartz")
    place(7,1,9,NS+("martian_pump" if pump else "lunar_archive"),facing="north",lit="false")
    for x in (4,10):
        place(x,1,9,NS+("pump_valve" if pump else "mirror_dial"),facing="north")

    if pump:
        # The exposed hoist and gantry mark the mouth of the underground works.
        for x in (4,10):
            for y in range(7,13):
                place(x,y,2,"waxed_weathered_cut_copper")
            for z in range(2,6):
                place(x,7,z,"cut_red_sandstone")
        for x in range(4,11):
            place(x,13,2,"waxed_exposed_cut_copper")
        for y in range(8,13):
            place(8,y,2,"chain",axis="y",waterlogged="false")
        place(7,1,10,"cauldron")
        for z in range(4,12):
            place(1,2,z,"waxed_exposed_copper")
            place(13,1,z,"packed_ice")
        for x in (2,3,4):
            place(x,1,13,"barrel",facing="north",open="false")
        # The short bulkhead shields the arrival area from the service tunnel.
        for z in range(3,10):
            for y in range(1,5):
                place(11,y,z,"red_sandstone" if y<3 else "tinted_glass")
        inhabitant(5,6,"pump_engineer")
        inhabitant(3,12,"ice_porter")
        inhabitant(12,7,"fissure_lurker")
    else:
        for x in (3,7,11):
            for y in range(2,5):
                place(x,y,13,"amethyst_block" if y==3 else "tinted_glass")
        # Three tilted collector wings survive above the buried archive.
        for x,z,span in ((3,5,3),(11,5,3),(7,11,2)):
            for y in range(7,10):
                place(x,y,z,"polished_basalt")
            for dx in range(-span,span+1):
                height = 10 + abs(dx)//2
                for dz in (-1,0,1):
                    place(x+dx,height,z+dz,"smooth_quartz_slab",type="bottom",waterlogged="false")
                place(x+dx,height,z,"tinted_glass")
            place(x,12,z,"end_rod",facing="down")
        inhabitant(6,8,"seam_mender")
        inhabitant(11,11,"mirror_sentry")

    records = [{"pos": (9,(3,list(pos))), "state": (3,state)} for pos,state in blocks.items()]
    root = {"DataVersion": (3,3465), "size": (9,(3,[15,15,15])), "palette": (9,(10,palette)),
            "blocks": (9,(10,records)), "entities": (9,(10,entities))}
    DATA.mkdir(parents=True, exist_ok=True)
    (DATA/(name+".nbt")).write_bytes(gzip.compress(bytes([10,0,0])+encode(10,root),mtime=0))


if __name__ == "__main__":
    site("lunar_mirror_array",False)
    site("martian_pumping_station",True)
