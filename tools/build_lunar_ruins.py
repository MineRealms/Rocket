"""Generate the lunar civilization sites. Run from any working directory."""
import gzip
import json

from build_civilization_structures import DATA, NS, encode

DENSE = NS + "dense_lunar_stone"
PANEL = NS + "selenic_panel"
GLYPH = NS + "selenoglyph_tile"
MIRROR = NS + "mirror_mosaic"
AIR = "minecraft:air"


class Template:
    def __init__(self, size):
        self.size = size
        self.blocks = {}
        self.entities = []
        self.block_entities = {}
        self.palette = {}

    def set(self, x, y, z, block, **properties):
        assert all(0 <= n < bound for n, bound in zip((x, y, z), self.size)), (x, y, z)
        state = block, tuple(sorted(properties.items()))
        self.blocks[x, y, z] = self.palette.setdefault(state, len(self.palette))

    def box(self, x1, y1, z1, x2, y2, z2, block, **properties):
        for y in range(y1, y2 + 1):
            for z in range(z1, z2 + 1):
                for x in range(x1, x2 + 1):
                    self.set(x, y, z, block, **properties)

    def hall(self, x1, z1, x2, z2, roof, wall):
        self.box(x1, 0, z1, x2, roof, z2, wall)
        self.box(x1 + 1, 1, z1 + 1, x2 - 1, roof - 1, z2 - 1, AIR)
        self.box(x1, 0, z1, x2, 0, z2, DENSE)

    def shaft(self, x, z, top):
        # Open at the top. The ladder's back wall also marks the shaft in regolith.
        self.box(x-1, 1, z-1, x+1, top, z-1, DENSE)
        for side in (x-1, x+1):
            self.box(side, 1, z, side, top-1, z+1, PANEL)
        self.box(x, 1, z, x, top, z, "minecraft:ladder", facing="south", waterlogged="false")
        self.box(x, 1, z+1, x, top+1, z+1, AIR)
        self.box(x, 1, z+2, x, 3, z+2, AIR)

    def light(self, x, y, z, soul=False):
        self.set(x, y, z, "minecraft:soul_lantern" if soul else "minecraft:lantern",
                 hanging="false", waterlogged="false")

    def lectern(self, x, y, z, facing, title, pages):
        self.set(x, y, z, "minecraft:lectern", facing=facing, has_book="true", powered="false")
        book = {"id": (8, "minecraft:written_book"), "Count": (1, 1), "tag": (10, {
            "title": (8, title), "author": (8, "Luna"), "pages": (9, (8, [
                json.dumps({"text": page}, ensure_ascii=False) for page in pages]))})}
        self.block_entities[x, y, z] = {"id": (8, "minecraft:lectern"), "Book": (10, book), "Page": (3, 0)}

    def mob(self, x, y, z, mob):
        self.entities.append({"pos": (9, (6, [x+0.5, float(y), z+0.5])),
                              "blockPos": (9, (3, [x, y, z])),
                              "nbt": (10, {"id": (8, NS+mob), "PersistenceRequired": (1, 1)})})

    def save(self, name, directory=DATA):
        palette = []
        for block, properties in self.palette:
            state = {"Name": (8, block)}
            if properties:
                state["Properties"] = (10, {key: (8, value) for key, value in properties})
            palette.append(state)
        records = [{"pos": (9, (3, list(pos))), "state": (3, index)} for pos, index in self.blocks.items()]
        for record, pos in zip(records, self.blocks):
            if pos in self.block_entities:
                record["nbt"] = (10, self.block_entities[pos])
        root = {"DataVersion": (3, 3465), "size": (9, (3, self.size)), "palette": (9, (10, palette)),
                "blocks": (9, (10, records)), "entities": (9, (10, self.entities))}
        path = directory / (name + ".nbt")
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(gzip.compress(bytes([10, 0, 0])+encode(10, root), mtime=0))


def cloister():
    s = Template([35, 18, 31])
    # The three aisles share a transept but have distinct finishes. Only their
    # occupied volume displaces moon rock; the nave does not clear a surface box.
    s.hall(3, 4, 11, 24, 5, DENSE)
    s.hall(23, 4, 31, 24, 5, DENSE)
    s.hall(11, 2, 23, 28, 7, PANEL)
    s.hall(3, 16, 31, 22, 5, PANEL)
    s.box(13, 1, 16, 21, 4, 22, AIR)
    for x in (7, 27):
        for z in (16, 22):
            s.box(x-1, 1, z, x+1, 3, z, AIR)
        for z in (7, 12, 20):
            s.box(x-2, 1, z, x-2, 2, z, GLYPH)
            s.light(x-2, 3, z, True)
            s.box(x+2, 1, z, x+2, 1, z+1, DENSE)
        # Abstract phase chart opposite the excavated niches.
        for i in range(5):
            s.set(x-2+i, 2+(i%2), 4, MIRROR if i%2 else GLYPH)
    for z in (6, 11, 16, 22, 26):
        for x in (13, 21):
            s.box(x, 1, z, x, 4, z, NS+"fluted_lunar_pillar", axis="y")
            s.set(x, 3, z, GLYPH)
            s.set(x + (1 if x == 13 else -1), 5, z, DENSE)
        s.box(15, 6, z, 19, 6, z, GLYPH)
    s.box(14, 1, 4, 20, 1, 8, PANEL)
    s.set(17, 2, 7, NS+"cloister_tablet")
    for x in (15, 19):
        for z in (5, 8):
            s.set(x, 1, z, "minecraft:chiseled_stone_bricks")
            s.light(x, 2, z, True)
    for z in range(9, 25, 2):
        s.set(17, 0, z, GLYPH)
    # North-facing descent opens into the southeast corner of the nave.
    s.shaft(17, 24, 13)
    for x in (13, 21):
        s.box(x, 8, 22, x+1, 12, 23, DENSE)
        s.box(x, 12, 22, x+1, 12, 23, GLYPH)
    for dx, height in ((-5, 10), (-4, 12), (-3, 14), (-2, 15), (-1, 16), (0, 16),
                       (1, 16), (2, 15), (3, 14), (4, 12), (5, 10)):
        # A crescent above the sunken sanctuary.
        s.box(17+dx, height, 8, 17+dx, height+1, 9, MIRROR)
        if abs(dx) == 5:
            s.box(17+dx, 8, 8, 17+dx, height-1, 9, DENSE)
    s.mob(8, 1, 10, "seam_mender")
    s.mob(19, 1, 10, "lunar_ward")
    return s


def array():
    s = Template([41, 19, 25])
    # Two separated accelerometer vaults flank the readout gallery. Their
    # shielded conduits also form a continuous, traversable east-west passage.
    s.hall(1, 6, 10, 16, 5, DENSE)
    s.hall(30, 6, 39, 16, 5, DENSE)
    s.hall(9, 9, 31, 13, 4, PANEL)
    s.hall(14, 3, 26, 21, 5, PANEL)
    for x in (9, 10, 14, 26, 30, 31):
        s.box(x, 1, 10, x, 3, 12, AIR)
    for x in (5, 35):
        s.box(x-1, 1, 10, x+1, 1, 12, GLYPH)
        s.box(x, 2, 11, x, 4, 11, MIRROR)
        for z in (8, 14):
            s.light(x, 1, z)
        # Triangular, fork-tipped towers are recognizable across a mare plain.
        for dx in (-3, 3):
            s.box(x+dx, 6, 10, x+dx, 10, 12, DENSE)
            step = 1 if dx < 0 else -1
            s.box(x+dx+step, 10, 10, x+dx+step, 12, 12, GLYPH)
        s.box(x-2, 12, 10, x+2, 12, 12, PANEL)
        for dx in (-2, 2):
            s.box(x+dx, 13, 11, x+dx, 17, 11, DENSE)
            s.set(x+dx, 18, 11, MIRROR)
        s.box(x-1, 13, 11, x+1, 13, 11, MIRROR)
    for x in range(9, 32):
        s.set(x, 0, 11, GLYPH)
    s.set(20, 1, 11, NS+"seismic_recorder")
    # A wall graph along the vault, readable from the center of the room.
    for i, height in enumerate((1, 2, 1, 3, 4, 2, 1, 3, 1)):
        s.box(16+i, 1, 3, 16+i, height, 3, MIRROR)
    for x in (16, 24):
        for z in (5, 15):
            s.set(x, 1, z, DENSE)
            s.light(x, 2, z)
    s.shaft(20, 17, 11)
    s.mob(17, 1, 8, "seam_mender")
    s.mob(34, 1, 13, "mirror_sentry")
    return s


def scriptorium():
    s = Template([33, 17, 29])
    # A shallow east-west processional hall links the scribe cells with a
    # stepped, sunken inscription court. A raised roof comb casts the phase marks.
    s.hall(2, 4, 13, 22, 5, DENSE)
    s.hall(12, 2, 28, 23, 7, PANEL)
    s.hall(5, 20, 26, 27, 5, PANEL)
    for x in (12, 13):
        s.box(x, 1, 10, x, 3, 13, AIR)
    for x in (8, 20):
        s.box(x-1, 1, 20, x+1, 3, 23, AIR)
    # Three copying cells share a central aisle; each has a stone writing bench.
    for z in (7, 12, 17):
        s.box(3, 1, z-1, 6, 3, z-1, DENSE)
        s.box(3, 1, z+1, 5, 1, z+1, GLYPH)
        s.light(3, 2, z+1, True)
    s.lectern(7, 1, 15, "east", "Shadow Rubbings", [
        "月影抄本\n\n初刻留空，次刻留弯，末刻成圆。沿三幅拓印穿过抄写室，石碑立于月相墙前。",
        "Shadow rubbings\n\nBlank, crescent, disc. Pass the three impressions and find the tablet in the eastern court.",
        "抄录时，调查手册执于主手，神秘探测器执于副手。\n\nCopy with the journal in one hand and the thaumometer in the other."])
    for i, x in enumerate((15, 20, 25)):
        for dx in (-1, 0, 1):
            for dy in (-1, 0, 1):
                if abs(dx)+abs(dy) <= 1 and dx <= i-1:
                    s.set(x+dx, 4+dy, 2, MIRROR)
        s.box(x-1, 1, 4, x+1, 1, 5, GLYPH)
    s.set(20, 2, 4, NS+"cloister_tablet", lit="false", annex="true")
    for x in (17, 23):
        s.set(x, 1, 7, "minecraft:chiseled_stone_bricks")
        s.light(x, 2, 7, True)
    for z in (8, 13, 18):
        s.box(25, 1, z, 26, 1, z+1, DENSE)
        s.light(26, 2, z)
    s.shaft(15, 23, 12)
    for x, height in ((13, 11), (16, 13), (19, 15), (22, 12), (25, 10)):
        s.box(x, 8, 11, x+1, height, 12, DENSE)
        s.box(x, height, 11, x+1, height, 12, GLYPH)
    s.mob(10, 1, 8, "seam_mender")
    return s


def beacon_foundry():
    s = Template([37, 19, 29])
    # A long work floor terminates under an open-ended optical test truss.
    # The distribution racks and calibration console sit on opposite sides.
    s.hall(2, 6, 33, 20, 6, PANEL)
    s.hall(8, 19, 21, 26, 5, DENSE)
    s.box(11, 1, 19, 15, 3, 20, AIR)
    for x in range(4, 32):
        for z in (10, 15):
            s.set(x, 0, z, GLYPH if x % 4 == 0 else PANEL)
    for x in (5, 9, 13):
        s.box(x, 1, 7, x, 3, 8, DENSE)
        s.set(x, 2, 8, MIRROR)
    for x in (5, 16, 30):
        for z in (9, 18):
            s.set(x, 1, z, DENSE)
            s.light(x, 2, z)
    s.box(19, 1, 7, 29, 1, 9, PANEL)
    s.set(24, 2, 8, NS+"lunar_archive", facing="south", lit="false", annex="true")
    for x in (21, 27):
        s.set(x, 2, 8, NS+"mirror_dial", facing="south")
    s.lectern(18, 1, 12, "west", "Line Acceptance", [
        "校准工单\n\n将两只定向盘都转向档案台，复核光路，再操作中台。每座装调场只配发一枚光学校准件。",
        "Acceptance test\n\nPoint both dials inward. Operate the archive to withdraw this bench's single optical standard."])
    s.shaft(17, 22, 12)
    # Two straddling gantries support a longitudinal, stepped alignment rail.
    for x in (8, 27):
        for z in (8, 17):
            s.box(x, 7, z, x+1, 13, z+1, DENSE)
            s.box(x, 13, z, x+1, 14, z+1, GLYPH)
        s.box(x, 14, 8, x+1, 14, 18, PANEL)
    for x in range(7, 30):
        s.set(x, 15, 12, MIRROR if x % 4 == 0 else DENSE)
    s.box(13, 13, 12, 14, 14, 12, GLYPH)
    s.box(21, 12, 12, 22, 14, 12, GLYPH)
    s.mob(11, 1, 13, "seam_mender")
    s.mob(30, 1, 14, "mirror_sentry")
    return s


def write_json(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, indent=2)+"\n", encoding="utf8")


def register(name, structure, depth, processors):
    structure.save(name)
    data = DATA.parent
    write_json(data/"tags/worldgen/biome/has_structure"/(name+".json"), {
        "replace": False, "values": [{"id": "gcyr:"+biome, "required": False} for biome in ("lunar_mare", "lunar_plains")]})
    write_json(data/"worldgen/structure"/(name+".json"), {
        "type": "minecraft:jigsaw", "biomes": "#"+NS+"has_structure/"+name, "step": "surface_structures",
        "spawn_overrides": {}, "terrain_adaptation": "none", "start_pool": NS+name, "size": 1,
        "start_height": {"absolute": depth}, "project_start_to_heightmap": "WORLD_SURFACE_WG",
        "max_distance_from_center": 48, "use_expansion_hack": False})
    write_json(data/"worldgen/template_pool"/(name+".json"), {"name": NS+name, "fallback": "minecraft:empty",
        "elements": [{"weight": 1, "element": {"element_type": "minecraft:single_pool_element", "location": NS+name,
                                               "processors": processors, "projection": "rigid"}}]})


if __name__ == "__main__":
    write_json(DATA.parent/"worldgen/processor_list/lunar_masonry.json",
               {"processors": [{"processor_type": NS+"lunar_masonry"}]})
    register("lunar_occult_cloister", cloister(), -7, NS+"lunar_masonry")
    register("lunar_interferometer", array(), -5, "minecraft:empty")
    register("lunar_shadow_scriptorium", scriptorium(), -6, NS+"lunar_masonry")
    register("lunar_beacon_foundry", beacon_foundry(), -5, "minecraft:empty")
