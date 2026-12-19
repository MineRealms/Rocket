"""Regenerate the two Bandfolk strongholds for Forge 1.20.1 (standard library only)."""
from pathlib import Path
from build_lunar_ruins import AIR, Template

OUT = Path(__file__).resolve().parents[1] / "forge/astra-civilization/src/main/resources/data/bandfolk/structures"
STONE = "bandfolk:fortress_bricks"
TRIM = "minecraft:polished_deepslate"
RIM = "minecraft:deepslate_tiles"
TILE = "minecraft:smooth_stone"
BAR = "minecraft:iron_bars"
LAMP = "minecraft:sea_lantern"
OCHRE = "minecraft:yellow_terracotta"
COPPER = "minecraft:waxed_cut_copper"
GLASS = "minecraft:cyan_stained_glass"
BAY = "minecraft:chiseled_stone_bricks"


def squad(site, positions):
    assert 3 <= len(positions) <= 5
    for x, y, z, *role in positions:
        tags = {"id": (8, "bandfolk:rebel"), "PersistenceRequired": (1, 1)}
        if role:
            tags["RebelStation"] = (8, role[0])
        site.entities.append({"pos": (9, (6, [x+.5, float(y), z+.5])),
                              "blockPos": (9, (3, [x, y, z])), "nbt": (10, tags)})


def finish(site, name):
    states = list(site.palette)
    # Spread roughly the same total supplies over 12 prison or 32 mountain barrels.
    supplies = "rebel_prison_supplies" if name == "rebel_prison" else "rebel_supplies"
    for pos, index in site.blocks.items():
        if states[index][0] == "minecraft:barrel":
            site.block_entities[pos] = {
                "id": (8, "minecraft:barrel"),
                "LootTable": (8, "bandfolk:chests/" + supplies),
            }
    for entry in site.entities:
        x, y, z = entry["blockPos"][1][1]
        role = entry["nbt"][1].get("RebelStation", (8, ""))[1]
        radius = 2 if role in ("yard", "patrol") else 1 if role == "gun" else 0
        for u in range(x-radius, x+radius+1):
            for v in range(z-radius, z+radius+1):
                assert states[site.blocks[u, y-1, v]][0] != AIR
                for h in range(y, y+3):
                    assert states[site.blocks[u, h, v]][0] == AIR, (name, u, h, v)
    # Check that each defender can reach an entrance via connected walkable cells.
    # Stairs can be stepped onto, ladders also permit vertical moves.
    start = (site.size[0] // 2, 5, 0)
    seen, pending = {start}, [start]

    def block(x, y, z):
        return states[site.blocks[x, y, z]][0] if (x, y, z) in site.blocks else AIR

    while pending:
        x, y, z = pending.pop()
        for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1), (0, 0)):
            for dy in (-1, 0, 1):
                u, h, v = x+dx, y+dy, z+dz
                if (u, h, v) in seen or h < 5 or not (0 <= u < site.size[0] and 0 <= v < site.size[2]):
                    continue
                if block(u, h, v) not in (AIR, "minecraft:ladder") or block(u, h+1, v) not in (AIR, "minecraft:ladder"):
                    continue
                if block(u, h-1, v) == AIR and block(u, h, v) != "minecraft:ladder":
                    continue
                seen.add((u, h, v))
                pending.append((u, h, v))
    for entry in site.entities:
        pos = tuple(entry["blockPos"][1][1])
        assert pos in seen, (name, "isolated post", pos)
    site.save(name, OUT)


def workshop_bay(site, x, z, *, rare_roll):
    # The prison_workshop processor replaces these vanilla markers when GT is present.
    site.box(x, 5, z, x+2, 5, z+1, BAY)
    site.set(x+1, 6, z, "minecraft:blast_furnace", facing="north")
    site.box(x, 6, z+1, x, 8, z+1, BAY)
    site.set(x+2, 6, z, COPPER)
    site.set(x+1, 9, z, LAMP)
    if rare_roll:
        site.set(x+1, 6, z+1, "minecraft:lodestone")


def prison():
    s = Template([63, 23, 63])
    b, p = s.box, s.set
    b(0, 0, 0, 62, 3, 62, STONE)
    b(0, 4, 0, 62, 4, 62, TILE)
    b(0, 5, 0, 62, 17, 62, AIR)
    # Two continuous ring galleries. Keep the centre open to the sky.
    for x in range(2, 61):
        for z in range(2, 61):
            d = min(x, z, 62-x, 62-z)
            if d > 14:
                if d in (16, 18) or x in (28, 34) or z in (28, 34):
                    p(x, 4, z, TRIM)
                continue
            p(x, 10, z, TILE)
            p(x, 16, z, STONE)
            if d in (2, 14):
                b(x, 5, z, x, 17, z, STONE)
                for h in (5, 10, 16):
                    p(x, h, z, RIM)
                a = z if x in (2, 14, 48, 60) else x
                if 14 < a < 48:
                    if a % 5 in (0, 1):
                        for y in (7, 13):
                            b(x, y, z, x, y+1, z, BAR if d == 2 else GLASS)
                    if a % 5 == 3:
                        b(x, 5, z, x, 16, z, TRIM)
                    if a % 3:
                        p(x, 18, z, RIM)
            elif d in (3, 13):
                p(x, 16, z, TRIM)
            if x % 6 == 1 and z % 6 == 1:
                for y in (9, 15):
                    p(x, y, z, LAMP)
    # Four roof lookouts with slit windows, copper bands, corner posts and ladders.
    for x in (1, 51):
        for z in (1, 51):
            b(x, 16, z, x+10, 21, z+10, STONE)
            b(x+1, 17, z+1, x+9, 20, z+9, AIR)
            for a in range(1, 10):
                for u, v in ((x+a, z), (x+a, z+10), (x, z+a), (x+10, z+a)):
                    p(u, 17, v, COPPER)
                    if a not in (3, 7):
                        b(u, 18, v, u, 19, v, GLASS)
                    if a % 2:
                        p(u, 22, v, RIM)
            for u in (x, x+10):
                for v in (z, z+10):
                    b(u, 4, v, u, 22, v, TRIM)
                    p(u, 20, v, LAMP)
            door = z+10 if z == 1 else z
            b(x+4, 17, door, x+6, 19, door, AIR)
            b(x+4, 5, z+4, x+4, 20, z+4, TRIM)
            b(x+4, 5, z+5, x+4, 17, z+5, "minecraft:ladder", facing="south", waterlogged="false")
            p(x+5, 20, z+5, LAMP)
    # Gatehouse, elevated bridge over the entrance and three inner gates.
    b(27, 5, 2, 35, 9, 14, AIR)
    for x in (26, 36):
        b(x, 5, 1, x, 16, 14, TRIM)
        b(x, 6, 1, x, 14, 1, COPPER)
        for z in (1, 14):
            p(x, 9, z, LAMP)
        for z in (6, 7, 8):
            b(x, 5, z, x, 7, z, AIR)
            b(x, 11, z, x, 13, z, AIR)
    for z in range(0, 16):
        for x in (28, 34):
            p(x, 4, z, OCHRE if z % 2 else RIM)
    b(27, 10, 1, 35, 10, 1, RIM)
    b(27, 9, 2, 35, 9, 2, BAR)
    b(29, 11, 1, 33, 14, 1, TRIM)
    for x in (30, 32):
        b(x, 12, 1, x, 13, 1, OCHRE)
    b(29, 5, 48, 33, 8, 48, AIR)
    for x in (14, 48):
        b(x, 5, 29, x, 8, 33, AIR)
    # Detention wings. Leave the gallery between the bars and the yard clear.
    for floor in (5, 11):
        for west in (True, False):
            left, right, bars = (3, 9, 9) if west else (53, 59, 53)
            for z in (15, 21, 35, 41):
                b(left, floor, z, right, floor+4, z, STONE)
                b(left, floor, z+6, right, floor+4, z+6, STONE)
                b(bars, floor, z+1, bars, floor+4, z+5, BAR)
                b(bars, floor, z+3, bars, floor+1, z+3, AIR)
                bunk = 4 if west else 58
                b(bunk, floor, z+1, bunk, floor, z+3, "minecraft:spruce_slab", type="bottom")
                p(bunk, floor, z+5, "minecraft:cauldron")
                p(bunk, floor+4, z+3, LAMP)
    # Two staircases off the rear workshops, with real headroom.
    for x in (11, 49):
        b(x, 10, 50, x+2, 10, 55, AIR)
        for i in range(6):
            b(x, 5+i, 50+i, x+2, 5+i, 50+i, "minecraft:polished_deepslate_stairs", facing="south")
    for x in (17, 24, 36, 43):
        for z in (51, 56):
            workshop_bay(s, x, z, rare_roll=z == 56)
        b(x, 11, 57, x+2, 12, 57, "minecraft:bookshelf")
        b(x, 11, 53, x+2, 11, 53, "minecraft:spruce_slab", type="top")
        b(x, 5, 5, x+2, 5, 5, "minecraft:barrel", facing="up")
        b(x, 11, 8, x+2, 11, 8, "minecraft:cartography_table")
    # Fire lane, central emplacement and vehicle bay.
    for i in range(28, 35):
        for x, z in ((28, i), (34, i), (i, 28), (i, 34)):
            p(x, 4, z, OCHRE if i % 2 else RIM)
    for x in (38, 44):
        b(x, 4, 20, x, 4, 29, OCHRE)
    for x in (20, 42):
        for z in (20, 42):
            b(x, 5, z, x, 8, z, TRIM)
            p(x, 9, z, LAMP)
    squad(s, [(31, 5, 31, "gun"), (41, 5, 25, "yard"), (23, 5, 19), (37, 5, 39)])
    squad(s, [(12, 5, 23), (50, 5, 38), (31, 5, 54), (19, 5, 10)])
    squad(s, [(11, 11, 19), (51, 11, 26), (31, 11, 9), (31, 11, 54)])
    finish(s, "rebel_prison")

def mountain():
    s = Template([41, 15, 41])
    b, p = s.box, s.set
    # Only excavate the interior. The roof keeps its natural mountain cover.
    b(0, 0, 0, 40, 4, 40, STONE)
    b(0, 4, 0, 40, 4, 12, TRIM)
    b(0, 5, 0, 40, 14, 12, AIR)
    b(0, 5, 13, 40, 12, 40, STONE)
    b(2, 5, 15, 38, 10, 38, AIR)
    b(2, 4, 15, 38, 4, 38, TILE)
    for x in range(41):
        for z in (2, 10):
            p(x, 4, z, RIM)
        if x % 4 != 0:
            p(x, 4, 6, OCHRE)
    for x in (2, 38):
        for z in (1, 11):
            b(x, 5, z, x, 7, z, RIM)
            p(x, 8, z, LAMP)
    # Three separate firing ports with a rear access gallery.
    for x in (7, 20, 33):
        b(x-4, 5, 12, x+4, 10, 14, TRIM)
        b(x-3, 5, 12, x+3, 8, 14, AIR)
        b(x-4, 9, 11, x+4, 9, 11, COPPER)
        for u in (x-4, x+4):
            b(u, 5, 11, u, 9, 11, STONE)
            p(u, 8, 11, LAMP)
        b(x-2, 4, 12, x+2, 4, 16, RIM)
        p(x, 10, 16, LAMP)
    for x in (14, 26):
        b(x-1, 5, 13, x+1, 8, 14, AIR)
        b(x-1, 4, 13, x+1, 4, 22, OCHRE)
    # Barracks, workshop, map room. Two cross passages connect the rooms.
    b(2, 5, 22, 38, 10, 22, STONE)
    for x in (8, 20, 32):
        b(x-1, 5, 22, x+1, 8, 22, AIR)
        for z in (19, 24, 30, 36):
            p(x, 10, z, LAMP)
    for x in (14, 26):
        b(x, 5, 23, x, 10, 38, STONE)
        b(x, 5, 28, x, 8, 30, AIR)
        b(x, 6, 33, x, 7, 35, GLASS)
    for z in (24, 28, 32, 36):
        b(3, 5, z, 5, 5, z, "minecraft:spruce_slab", type="bottom")
        b(3, 7, z, 5, 7, z, "minecraft:spruce_slab", type="bottom")
        b(11, 5, z, 12, 5, z, "minecraft:barrel", facing="west")
        # Keep the three-wide central aisle and a clear approach to each machine.
        b(38, 5, z-1, 38, 6, z+1, "minecraft:barrel", facing="west")
        for x in (28, 34):
            workshop_bay(s, x, z, rare_roll=z >= 32)
    for z in (23, 34):
        b(27, 5, z, 27, 5, z+3, "minecraft:smithing_table")
    b(17, 5, 33, 23, 5, 35, "minecraft:dark_oak_planks")
    p(20, 5, 34, "minecraft:cartography_table")
    b(16, 5, 38, 24, 7, 38, "minecraft:bookshelf")
    squad(s, [(7, 5, 14, "gun"), (20, 5, 14, "gun"), (33, 5, 14, "gun"), (20, 5, 6, "patrol")])
    squad(s, [(8, 5, 26), (20, 5, 29), (32, 5, 26), (15, 5, 19)])
    finish(s, "mountain_base")


if __name__ == "__main__":
    prison()
    mountain()
