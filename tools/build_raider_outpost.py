"""Generate the interstellar outpost, supplies and two suited raider variants."""
import gzip
from build_civilization_structures import encode
from build_exchange import ART, DATA, NS, sprite, write

BASE = "interstellar_raider_outpost"
POTION = "interstellar_omen_potion"
TROOPS = ("interstellar_raider", "elite_interstellar_raider")


def outpost():
    palette, blocks, crew = [], {}, []

    def put(x, y, z, block, nbt=None, **props):
        assert 0 <= x < 19 and 0 <= y < 15 and 0 <= z < 17
        state = {"Name": (8, "minecraft:" + block)}
        if props:
            state["Properties"] = (10, {k: (8, str(v)) for k, v in props.items()})
        if state not in palette:
            palette.append(state)
        entry = {"pos": (9, (3, [x, y, z])), "state": (3, palette.index(state))}
        if nbt:
            entry["nbt"] = (10, nbt)
        blocks[x, y, z] = entry

    def fill(x0, y0, z0, x1, y1, z1, block):
        for x in range(x0, x1 + 1):
            for y in range(y0, y1 + 1):
                for z in range(z0, z1 + 1):
                    put(x, y, z, block)

    trim, deck, red = "polished_deepslate", "smooth_stone", "red_terracotta"
    lamp, lining, window = "sea_lantern", "polished_blackstone_bricks", "orange_stained_glass"
    # Chamfered deck, strip lighting and a splayed gate.
    for x in range(19):
        for z in range(17):
            a, b = abs(x - 9), abs(z - 8)
            if a + b > 15:
                continue
            edge = a == 9 or b == 8 or a + b == 15
            fill(x, 0, z, x, 1, z, lining)
            put(x, 2, z, trim if edge else deck)
            fill(x, 3, z, x, 9, z, "air")
            if edge and (a > 2 or z < 8):
                put(x, 3, z, trim)
                put(x, 4, z, "iron_bars")
            if a == 2 and z > 7:
                put(x, 2, z, lamp if z % 4 == 0 else "yellow_terracotta")
    for x in (6, 12):
        fill(x, 3, 15, x, 7, 15, trim)
        put(x, 6, 15, lamp)
        put(x, 7, 15, red)
    fill(7, 7, 15, 11, 7, 15, lining)
    fill(8, 7, 15, 10, 7, 15, red)
    # Bunkhouse with a recessed entry, armoured shutters and a roof antenna.
    for x in range(3, 16):
        for z in range(2, 9):
            if x in (3, 15) or z in (2, 8):
                fill(x, 3, z, x, 6, z, trim if x in (3, 7, 11, 15) else "light_gray_concrete")
                put(x, 6, z, red)
                if x in (5, 6, 12, 13) or x in (3, 15) and z in (4, 5, 6):
                    put(x, 4, z, window)
                    put(x, 5, z, window)
            put(x, 7, z, lining)
    fill(8, 3, 8, 10, 5, 8, "air")
    fill(7, 6, 9, 11, 6, 9, trim)
    for x in (5, 9, 13):
        put(x, 7, 5, lamp)
        put(x, 6, 8, lamp)
    for x in (4, 14):
        for z in (3, 5, 7):
            put(x, 3, z, "stripped_dark_oak_wood", axis="x")
    fill(5, 8, 4, 5, 12, 4, "iron_bars")
    fill(4, 10, 4, 6, 10, 4, trim)
    put(5, 13, 4, "redstone_block")
    put(5, 14, 4, "redstone_lamp", lit="true")
    fill(10, 8, 3, 14, 8, 6, "blue_stained_glass")
    for x in (10, 12, 14):
        fill(x, 8, 3, x, 8, 6, "blue_terracotta")
    for x in (2, 16):
        fill(x, 3, 10, x, 5, 10, trim)
        put(x, 6, 10, lamp)
        fill(x-1, 3, 12, x+1, 3, 13, lining)
        put(x, 4, 13, red)
    fill(7, 3, 3, 11, 3, 3, trim)
    put(9, 4, 3, "chest", {"id": (8, "minecraft:chest"), "LootTable": (8, NS + "chests/" + BASE)},
        facing="south", type="single", waterlogged="false")
    for x, z, rank in ((4, 11, 0), (14, 11, 0), (6, 6, 0), (9, 5, 1)):
        assert all(palette[blocks[x, y, z]["state"][1]]["Name"][1] == "minecraft:air" for y in (3, 4))
        crew.append({"blockPos": (9, (3, [x, 3, z])), "pos": (9, (6, [x + .5, 3.0, z + .5])),
                     "nbt": (10, {"id": (8, NS + TROOPS[rank]), "PersistenceRequired": (1, 1)})})
    root = {"DataVersion": (3, 3465), "size": (9, (3, [19, 15, 17])), "palette": (9, (10, palette)),
            "blocks": (9, (10, list(blocks.values()))), "entities": (9, (10, crew))}
    (DATA / "structures" / (BASE + ".nbt")).write_bytes(gzip.compress(bytes([10, 0, 0]) + encode(10, root), mtime=0))


def worldgen():
    key = NS + BASE
    write(DATA / "worldgen/structure" / (BASE + ".json"), {
        "type": "minecraft:jigsaw", "biomes": "#immersiveastra:raider_outposts", "step": "surface_structures",
        "spawn_overrides": {}, "terrain_adaptation": "beard_thin", "start_pool": key, "size": 1,
        "start_height": {"absolute": -3}, "project_start_to_heightmap": "WORLD_SURFACE_WG",
        "use_expansion_hack": False, "max_distance_from_center": 32})
    write(DATA / "worldgen/template_pool" / (BASE + ".json"), {
        "name": key, "fallback": "minecraft:empty", "elements": [{"weight": 1, "element": {
            "element_type": "minecraft:single_pool_element", "location": key,
            "processors": "minecraft:empty", "projection": "rigid"}}]})
    write(DATA / "worldgen/structure_set" / (BASE + ".json"), {
        "structures": [{"structure": key, "weight": 1}],
        "placement": {"type": "minecraft:random_spread", "spacing": 34, "separation": 8, "salt": 68705129,
                      "exclusion_zone": {"other_set": "minecraft:villages", "chunk_count": 6}}})
    tags = DATA / "tags/worldgen/biome"
    worlds = ["luna", "mars", "venus", "mercury", "proxima_centauri_b", "ceres", "io", "europa",
              "ganymede", "enceladus", "titan", "pluto", "barnarda_c"]
    planets = ["#" + NS + "planet_mining/" + name for name in worlds]
    villages = ["#minecraft:has_structure/village_" + name for name in ("plains", "desert", "savanna", "taiga", "snowy")]
    write(tags / "raider_outposts.json", {"values": villages + planets})
    write(tags / "raider_habitats.json", {"values": ["#minecraft:is_overworld"] + planets})
    write(DATA / "forge/biome_modifier/raider_spawns.json", {"type": NS + "raider_spawns"})
    night = ["zombie", "zombie_villager", "husk", "drowned", "skeleton", "stray", "spider", "cave_spider",
             "creeper", "witch", "phantom", "enderman"]
    write(DATA / "tags/entity_types/night_hostiles.json", {"values": ["minecraft:" + i for i in night]})


def loot():
    def item(name, low=1, high=1, weight=1):
        entry = {"type": "minecraft:item", "name": name if ":" in name else "minecraft:" + name, "weight": weight}
        if high > 1:
            entry["functions"] = [{"function": "minecraft:set_count", "count": {
                "type": "minecraft:uniform", "min": low, "max": high}}]
        return entry

    def pool(*items, rolls=1):
        return {"rolls": rolls, "entries": items}

    for name, low in zip(TROOPS, [2, 5]):
        write(DATA / "loot_tables/entities" / (name + ".json"),
              {"type": "minecraft:entity", "pools": [pool(item("emerald", low, low + 2))]})
    write(DATA / "loot_tables/chests" / (BASE + ".json"), {"type": "minecraft:chest", "pools": [
        pool(item(NS + POTION)), pool(item("emerald", 6, 12)),
        pool(item("iron_ingot", 4, 8, 5), item("gold_ingot", 2, 5, 4), item("redstone", 5, 12, 4),
             item("lapis_lazuli", 3, 8, 3), item("golden_carrot", 3, 7, 3), item("ender_pearl", 1, 3, 2),
             item("diamond", 1, 3, 2), item("golden_apple"), rolls=5),
        pool(item("amethyst_shard", 3, 6, 3), item("experience_bottle", 4, 9, 4), item("diamond", 1, 2, 2))]})


def art():
    ink, white = 0x151925, 0xffedc5
    for rank, name in enumerate(TROOPS):
        base, trim, light = (0x4b2038, 0xf6b847, 0xff405d) if rank else (0x333e53, 0xd3582d, 0x61f4e0)

        def suit(r):
            r(0, 0, 64, 64, base)
            r(0, 0, 36, 2, trim)
            r(0, 9, 36, 6, ink)
            r(8, 10, 10, 3, light)
            r(9, 10, 4, 1, white)
            r(12, 12, 2, 3, ink)
            r(48, 10, 12, 6, ink)
            for y in (12, 14):
                r(50, y, 4, 1, trim)
            r(48, 0, 16, 5, trim)
            r(0, 22, 32, 3, ink)
            r(0, 33, 32, 3, ink)
            for i in range(8):
                r(7+i, 25+i, 3, 1, trim)
                if rank:
                    r(13-i, 25+i, 3, 1, trim)
            r(9, 33, 4, 2, white)
            r(40, 24, 23, 12, ink)
            r(45, 28, 5, 2, light)
            for x in (0, 25):
                r(x, 45, 18, 2, trim)
                r(x, 52, 18, 3, ink)
                r(x, 51, 18, 1, trim)
            r(30, 47, 4, 1, light)

        sprite(ART / f"textures/entity/{name}.png", 64, 64, suit)
        write(ART / f"models/item/{name}_spawn_egg.json", {
            "parent": "minecraft:item/generated", "textures": {
                "layer0": NS + "item/frontier/egg", "layer1": NS + "item/frontier/egg_spots"}})

    def flask(r):
        r(5, 0, 6, 7, ink)
        r(6, 0, 4, 2, 0xb76936)
        r(4, 2, 8, 2, 0xe7aa45)
        r(6, 4, 4, 3, 0xa79cb8)
        for y, w in enumerate([4, 5, 6, 6, 6, 6, 6, 5, 4, 3], 6):
            r(8-w, y, 2*w, 1, ink)
            if y < 15:
                r(9-w, y, 2*w-2, 1, 0xe43854 if y < 12 else 0x802047)
        r(4, 7, 2, 2, white)
        r(7, 8, 2, 3, ink)
        r(7, 12, 2, 1, white)

    sprite(ART / f"textures/item/{POTION}.png", 16, 16, flask)
    write(ART / f"models/item/{POTION}.json", {"parent": "minecraft:item/generated", "textures": {"layer0": NS + "item/" + POTION}})
    sprite(ART / "textures/mob_effect/interstellar_omen.png", 18, 18, lambda r: flask(lambda x, y, w, h, c: r(x+1, y+1, w, h, c)))


if __name__ == "__main__":
    outpost()
    worldgen()
    loot()
    art()
