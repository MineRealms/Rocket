"""Generate the two Mars settlements from their architectural floor plans."""
import gzip
import json
from pathlib import Path

from build_civilization_structures import DATA, NS, encode

ROCK = NS + "dense_martian_rock"
PANEL = NS + "ferric_panel"
BRICK = NS + "kiln_brick"
GRATE = NS + "duct_grate"
AIR = "minecraft:air"
LIGHT = "minecraft:ochre_froglight"


class Building:
    def __init__(self):
        self.blocks = {}
        self.residents = []

    def put(self, x, y, z, block, **properties):
        self.blocks[x, y, z] = (block, tuple(sorted(properties.items())))

    def box(self, x1, y1, z1, x2, y2, z2, block):
        for x in range(x1, x2 + 1):
            for y in range(y1, y2 + 1):
                for z in range(z1, z2 + 1):
                    self.put(x, y, z, block)

    def room(self, x1, z1, x2, z2, roof, wall, floor):
        # Keep surrounding caves intact outside the actual building footprint.
        for x in range(x1, x2 + 1):
            for z in range(z1, z2 + 1):
                self.put(x, 0, z, floor)
                for y in range(1, roof):
                    self.put(x, y, z, wall if x in (x1, x2) or z in (z1, z2) else AIR)
                self.put(x, roof, z, ROCK)

    def lamp(self, x, z, roof=5):
        self.put(x, roof, z, LIGHT)
        for dx in (-1, 1):
            self.put(x + dx, roof, z, GRATE)

    def stairs_down(self, x, z, top):
        # A backed ladder and an adjacent clear lane penetrate the roof and overburden.
        for y in range(1, top + 1):
            self.put(x, y, z - 1, BRICK)
            for dx in (-1, 1):
                self.put(x + dx, y, z, PANEL)
            self.put(x, y, z, "minecraft:ladder", facing="south", waterlogged="false")
            self.put(x, y, z + 1, AIR)

    def entity(self, x, z, kind, y=1, age=0):
        self.residents.append((x, y, z, kind, age))

    def write(self, name):
        palette, states, blocks, entities = [], {}, [], []
        for pos, state in self.blocks.items():
            if state not in states:
                states[state] = len(palette)
                block, props = state
                entry = {"Name": (8, block)}
                if props:
                    entry["Properties"] = (10, {k: (8, v) for k, v in props})
                palette.append(entry)
            blocks.append({"pos": (9, (3, list(pos))), "state": (3, states[state])})
        for x, y, z, kind, age in self.residents:
            assert self.blocks[x, y, z][0] == AIR and self.blocks[x, y + 1, z][0] == AIR
            nbt = {"id": (8, NS + kind), "PersistenceRequired": (1, 1)}
            if age:
                nbt["Age"] = (3, age)
            entities.append({"pos": (9, (6, [x + 0.5, float(y), z + 0.5])),
                             "blockPos": (9, (3, [x, y, z])), "nbt": (10, nbt)})
        size = [max(axis) + 1 for axis in zip(*self.blocks)]
        assert max(size) <= 48 and all(min(axis) >= 0 for axis in zip(*self.blocks))
        root = {"DataVersion": (3, 3465), "size": (9, (3, size)), "palette": (9, (10, palette)),
                "blocks": (9, (10, blocks)), "entities": (9, (10, entities))}
        DATA.mkdir(parents=True, exist_ok=True)
        (DATA / (name + ".nbt")).write_bytes(gzip.compress(bytes([10, 0, 0]) + encode(10, root), mtime=0))


def exchange():
    b = Building()
    # Receiving bay with west sorting cells and east cold vault.
    b.room(9, 0, 21, 15, 6, PANEL, BRICK)
    b.room(0, 5, 9, 15, 5, BRICK, PANEL)
    b.room(21, 4, 32, 16, 6, NS+"martian_firebrick", PANEL)
    b.room(11, 15, 20, 24, 5, BRICK, PANEL)
    b.box(9, 1, 9, 9, 3, 11, AIR)
    b.box(21, 1, 8, 21, 3, 10, AIR)
    b.box(14, 1, 15, 16, 3, 15, AIR)
    b.stairs_down(15, 2, 15)
    # Snow-shedding pitched awning; the open southern face leads to the ladder.
    for x in range(11, 20):
        for z in range(0, 6):
            b.put(x, 16 - abs(x - 15) // 2, z, BRICK if z in (0, 5) else PANEL)
    for x in (11, 19):
        for z in (0, 5):
            b.box(x, 7, z, x, 14, z, ROCK)
    for z in (4, 12):
        b.lamp(15, z, 6)
    for x, z in ((4, 10), (15, 20)):
        b.lamp(x, z)
    b.lamp(26, 10, 6)
    # Weighing counter, pallet aisles, and a staffed dispatch desk.
    b.box(12, 1, 9, 14, 1, 9, GRATE)
    b.put(15, 1, 9, NS + "frost_manifest")
    b.box(16, 1, 9, 18, 1, 9, GRATE)
    for z in (7, 13):
        b.box(1, 1, z, 6, 1, z, PANEL)
        for x in (2, 5):
            b.put(x, 2, z, "minecraft:barrel", facing="south" if z == 7 else "north", open="false")
    for x in (24, 28):
        for z in (6, 13):
            b.box(x, 1, z, x + 2, 2, z, GRATE)
            b.put(x + 1, 2, z, "minecraft:ice")
            b.put(x + 1, 3, z, "minecraft:glass")
    # A single sample of compacted frost can be shoveled out for the manifest.
    b.put(24, 2, 13, "minecraft:snow_block")
    for x in (12, 19):
        b.box(x, 1, 17, x, 1, 21, BRICK)
    # The loading trail is at grade. A clear lane connects the prints to the ladder.
    b.box(14, 8, 3, 17, 9, 22, ROCK)
    b.box(14, 10, 3, 17, 13, 22, AIR)
    for step, z in enumerate(range(3, 23, 2)):
        b.put(15 + step % 2, 9, z, NS + "martian_hoofprints")
    b.entity(15, 17, "ice_pack_beast", y=10)
    b.entity(16, 14, "ice_pack_beast", y=10, age=-24000)
    b.entity(15, 8, "ice_porter", y=10)
    b.entity(13, 11, "ice_factor")
    b.entity(25, 10, "ice_porter")
    return b


def ventilation():
    b = Building()
    # Long intake gallery feeds the elevated fan towers through two lined shafts.
    b.room(1, 2, 29, 10, 6, BRICK, ROCK)
    b.room(12, 10, 25, 20, 6, PANEL, BRICK)
    b.room(0, 12, 12, 19, 5, ROCK, PANEL)
    b.room(17, 20, 22, 30, 4, ROCK, BRICK)
    b.box(17, 1, 10, 20, 4, 10, AIR)
    b.box(12, 1, 14, 12, 3, 16, AIR)
    b.box(18, 1, 20, 21, 3, 20, AIR)
    b.stairs_down(15, 5, 17)
    for x, height in ((5, 16), (24, 19)):
        for y in range(6, height):
            b.box(x - 1, y, 5, x + 1, y, 7, ROCK)
            b.put(x, y, 6, AIR)
            b.put(x, y, 5, GRATE if y % 3 == 0 or y >= height - 4 else BRICK)
            if y >= height - 4:
                b.put(x, y, 7, NS+"vent_louver", facing="south", open="false")
        b.box(x - 2, height, 4, x + 2, height, 8, PANEL)
        b.put(x, height, 6, GRATE)
        b.lamp(x, 8, 6)
    for z in (5, 8):
        b.box(6, 0, z, 23, 0, z, GRATE)
    b.box(16, 1, 15, 17, 1, 15, PANEL)
    b.put(19, 1, 15, NS + "ventilation_governor")
    b.put(18, 1, 15, "minecraft:lever", face="floor", facing="north", powered="false")
    for x in (15, 22):
        b.lamp(x, 17, 6)
    b.lamp(6, 16)
    # Maintenance bunks and small lockers on the gallery's west branch.
    for x in (2, 5, 8):
        b.box(x, 1, 13, x + 1, 1, 13, PANEL)
        b.put(x, 2, 13, "minecraft:gray_carpet")
        b.put(x + 1, 2, 13, "minecraft:brown_carpet")
    b.put(2, 1, 18, "minecraft:barrel", facing="north", open="false")
    # Short dead-end prospect drift, kept apart from the normal route to the switch.
    for z in (22, 25, 28):
        for x in (18, 21):
            b.box(x, 1, z, x, 3, z, BRICK)
        b.box(18, 3, z, 21, 3, z, PANEL)
    b.entity(15, 14, "vent_mechanic")
    b.entity(20, 27, "fissure_lurker")
    return b


def write_json(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, indent=2) + "\n", encoding="utf8")


def worldgen(id_, biomes, depth):
    root = DATA.parent
    base = "martian_pumping_station"
    for folder in ("worldgen/template_pool", "worldgen/structure"):
        src = root / folder / (base + ".json")
        obj = json.loads(src.read_text(encoding="utf8").replace(base, id_))
        if folder.endswith("structure"):
            obj["start_height"]["absolute"] = depth
            obj["max_distance_from_center"] = 48
        write_json(root / folder / (id_ + ".json"), obj)
    write_json(root / "tags/worldgen/biome/has_structure" / (id_ + ".json"),
               {"replace": False, "values": [{"id": "gcyr:martian_" + b, "required": False} for b in biomes]})


if __name__ == "__main__":
    for name, build, biomes, depth in (
            ("martian_ice_exchange", exchange, ["polar_caps", "canyon_creek"], -9),
            ("martian_ventilation_works", ventilation, ["wastelands", "canyon_creek"], -11)):
        build().write(name)
        worldgen(name, biomes, depth)
