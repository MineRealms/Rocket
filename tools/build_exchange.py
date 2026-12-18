"""Rebuild the original Martian exchange, blocks, sprites and suit textures (stdlib only)."""
from pathlib import Path
import gzip
import json
import struct
import zlib

from build_civilization_structures import encode

RES = Path(__file__).resolve().parents[1] / "forge/src/main/resources"
DATA = RES / "data/immersiveastra"
ART = RES / "assets/immersiveastra"
NS = "immersiveastra:"
NAME = "interstellar_exchange"


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf8")


def build():
    palette, blocks, entities = [], {}, []
    white, gold, light = NS + "exchange_white_bricks", "gold_block", "sea_lantern"
    trim, pane, floor = "polished_deepslate", "cyan_stained_glass", "smooth_quartz"

    def put(x, y, z, name, nbt=None, **props):
        assert 0 <= x < 33 and 0 <= z < 33 and 0 <= y < 25
        state = {"Name": (8, name if ":" in name else "minecraft:" + name)}
        if props:
            state["Properties"] = (10, {k: (8, str(v)) for k, v in props.items()})
        if state not in palette:
            palette.append(state)
        record = {"state": (3, palette.index(state)), "pos": (9, (3, [x, y, z]))}
        if nbt:
            record["nbt"] = (10, nbt)
        blocks[x, y, z] = record

    def staff(x, y, z, kind):
        assert all(palette[blocks[x, y + dy, z]["state"][1]]["Name"][1] == "minecraft:air" for dy in range(2))
        entities.append({"blockPos": (9, (3, [x, y, z])), "pos": (9, (6, [x + .5, y + .05, z + .5])),
                         "nbt": (10, {"id": (8, NS + kind), "PersistenceRequired": (1, 1),
                                      "Tags": (9, (8, ["astra_exchange_staff"]))})})

    def sign(x, y, z, lines, rot=8):
        messages = [json.dumps({"text": text, "bold": i == 0}, ensure_ascii=False) for i, text in enumerate(lines)]
        assert len(messages) == 4
        text = (10, {"messages": (9, (8, messages)), "color": (8, "black")})
        put(x, y, z, "birch_sign", {"id": (8, "minecraft:sign"), "is_waxed": (1, 1),
                                    "front_text": text, "back_text": text}, rotation=rot, waterlogged="false")

    # Foundation and sealed lower vault. At ground level a gold compass rose marks the central atrium.
    for x in range(33):
        for z in range(33):
            dx, dz = abs(x - 16), abs(z - 16)
            ring = max(dx, dz)
            for y in range(25):
                block = "air"
                if y < 7:
                    if y == 0 or ring >= 13:
                        block = white
                    elif y == 1:
                        block = gold if ring in (4, 10) else light if x % 6 == z % 6 == 1 else trim
                    elif ring == 12 and (y in (2, 6) or (x + z) % 4 == 0):
                        block = light if y == 5 else "chiseled_quartz_block"
                elif y == 7:
                    block = trim if ring in (14, 16) else floor
                    if dx == 4 or dz == 4 or dx + dz == 6:
                        block = "yellow_terracotta"
                    if dx + dz == 4 or ring == 1:
                        block = "oxidized_copper"
                    if (x - 1) % 6 == (z - 1) % 6 == 0:
                        block = light
                elif ring == 14 and y <= 21:
                    along = dz if dx == 14 else dx
                    if y in (13, 20):
                        block = trim
                    elif y in (8, 14, 15, 21) or along % 5 in (0, 4):
                        block = white
                    else:
                        block = pane
                    if z == 2 and dx <= 2 and y <= 12:
                        block = "air"
                elif y == 14 and ring < 14 and ring >= 4:
                    block = trim if ring in (4, 12) else light if dx % 5 == dz % 5 == 0 else floor
                elif y == 21 and ring < 14:
                    block = pane if ring < 6 else gold if ring == 6 else light if dx % 5 == dz % 5 == 0 else white
                elif y in (13, 21) and ring == 15:
                    block = white
                elif y == 22 and ring in (6, 14):
                    block = "cut_copper" if ring == 6 else white
                elif y == 15 and ring == 4:
                    block = "cyan_stained_glass"
                put(x, y, z, block)

    # Art deco pilasters, stepped pediment and suspended lantern.
    for i in (3, 7, 12, 20, 25, 29):
        for x, z in ((i, 1), (i, 31), (1, i), (31, i)):
            for y in range(8, 23):
                put(x, y, z, gold if y in (12, 19) else light if y in (9, 16)
                    else white if y in (8, 13, 14, 20, 21, 22) else "quartz_pillar")
    for x in range(11, 22):
        for y in range(13, 16 + min(4, 5 - abs(x - 16))):
            put(x, y, 1, trim if y > 13 else white)
    for x in range(14, 19):
        for y in range(14, 19):
            d = abs(x - 16) + abs(y - 16)
            if d <= 2:
                put(x, y, 0, gold if d == 2 else "emerald_block" if d else light)
    for y in range(16, 21):
        put(16, y, 16, gold if y % 2 else light)
    for x, z in ((15, 16), (17, 16), (16, 15), (16, 17)):
        put(x, 16, z, light)
    for x in (10, 22):
        for z in (10, 22):
            for y in list(range(8, 14)) + list(range(15, 21)):
                put(x, y, z, gold if y in (12, 19) else light if y in (9, 16) else "quartz_pillar")

    for x, lines in [(8, ["星际交易所", "禁止抢劫", "违规全场通缉", "持续四十分钟"]),
                     (11, ["安全须知", "持械三秒报警", "射箭开枪即通缉", "禁止攻击员工"]),
                     (21, ["严禁施工", "禁止破坏放置", "禁架枪禁倒桶", "禁止饮用药水"]),
                     (24, ["开箱或开电梯", "全场通缉四十分钟", "守卫分层执勤", "通缉期间禁售"])]:
        put(x, 8, 0, trim)
        sign(x, 9, 0, lines)

    # Private booths, two independent stairs, counters and the elevated reception desk.
    for flip in (False, True):
        def side(x):
            return 32 - x if flip else x

        for x in range(3, 10):
            for y in range(8, 13):
                put(side(x), y, 10, white if y in (8, 12) else "blue_stained_glass")
        for z in range(3, 11):
            for y in range(8, 13):
                if z not in (6, 7) or y > 10:
                    put(side(9), y, z, white if y in (8, 12) else "blue_stained_glass")
        put(side(4), 8, 4, light)
        put(side(4), 8, 9, light)
        for n in range(7):
            for x in range(5, 8):
                for y in range(8, 8 + n):
                    put(side(x), y, 14 + n, white)
                put(side(x), 8 + n, 14 + n, "quartz_stairs", facing="south", half="bottom",
                    shape="straight", waterlogged="false")
                for y in range(9 + n, 16):
                    put(side(x), y, 14 + n, "air")
            for x in (4, 8):
                put(side(x), 9 + n, 14 + n, pane)
        for z in (6, 11, 24):
            for x in range(5, 9):
                put(side(x), 15, z, NS + "exchange_lottery" if x == 7 else "polished_blackstone")
            put(side(6), 16, z, light)
        sign(side(7), 16, 6, ["每抽八绿宝石", "55% 零返还", "30% 返四颗", "13% 返二十四"])
        sign(side(7), 16, 11, ["大奖概率 2%", "返一百二十八", "盈亏自负", "禁用诅咒币"])
        for z in (12, 17):
            for x in range(10, 14):
                put(side(x), 8, z, "dark_prismarine")
            put(side(10), 9, z, light)
            staff(side(12), 8, z + 1, "interstellar_trader")
        staff(side(6), 8, 24, "exchange_guard")
        staff(side(12), 8, 5, "exchange_guard")
        staff(side(11), 15, 14, "exchange_guard")
        staff(side(11), 2, 19, "exchange_guard")
        # Reception, upper lift approach and vault flank. Old sites use the same six posts.
        staff(side(12), 9, 27, "exchange_guard")
        staff(side(12), 15, 24, "exchange_guard")
        staff(side(12), 2, 11, "exchange_guard")

    for x in range(11, 22):
        for z in range(24, 30):
            put(x, 8, z, white)
        put(x, 8, 23, "quartz_stairs", facing="south", half="bottom", shape="straight", waterlogged="false")
        if x not in (11, 21):
            put(x, 9, 25, gold if x in (12, 20) else trim)
    staff(14, 9, 26, "interstellar_banker")
    staff(18, 9, 26, "interstellar_banker")
    put(16, 9, 28, NS + "exchange_key_chest")
    put(16, 7, 16, NS + "exchange_core")
    for y in (1, 14):
        for x in range(14, 19):
            for z in range(23, 28):
                put(x, y, z, gold if max(abs(x - 16), abs(z - 25)) == 2 else trim)
        put(16, y, 25, NS + "exchange_lift")
    sign(14, 15, 25, ["金库专梯", "手持本所钥匙", "原地等三十秒", "启动全场通缉"])
    sign(14, 2, 25, ["返回二层", "无需钥匙", "原地等三十秒", "启动全场通缉"])
    for x in range(14, 19):
        for z in range(9, 14):
            put(x, 2, z, "emerald_block" if x in (14, 18) or z in (9, 13) else trim)
    put(16, 3, 11, NS + "exchange_vault")
    sign(14, 3, 13, ["金库重地", "开箱全场通缉", "绿宝石被诅咒", "死亡时会消失"])
    root = {"DataVersion": (3, 3465), "size": (9, (3, [33, 25, 33])), "palette": (9, (10, palette)),
            "blocks": (9, (10, list(blocks.values()))), "entities": (9, (10, entities))}
    (DATA / "structures" / (NAME + ".nbt")).write_bytes(gzip.compress(bytes([10, 0, 0]) + encode(10, root), mtime=0))
    print(NAME, len(blocks), "blocks,", len(entities), "staff")
    for kind in ("structure", "structure_set", "template_pool"):
        directory = DATA / "worldgen" / kind
        ref = (directory / "mars_city_redvault.json").read_text(encoding="utf8")
        data = json.loads(ref.replace("immersiveastra:mars_city_redvault", NS + NAME))
        if kind == "structure":
            data["start_height"]["absolute"] = -7
        elif kind == "structure_set":
            data["placement"].update(spacing=30, separation=15, salt=81423621,
                                     exclusion_zone={"other_set": NS + "mars_city_redvault", "chunk_count": 5})
        write(directory / (NAME + ".json"), data)



def sprite(path, width, height, draw):
    """Write a small RGB(A) game sprite directly from a grid of pixel rectangles."""
    grid = [[0 for _ in range(width)] for _ in range(height)]

    def rect(x, y, w, h, color):
        for row in grid[y:y+h]:
            row[x:x+w] = [color] * w

    draw(rect)
    raw = b"".join(b"\0" + b"".join(struct.pack(">I", (c << 8) | (255 if c else 0)) for c in row) for row in grid)

    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))

    # Keep the authored colour masks separate from the generated LabPBR maps.
    source = RES.parents[3] / "art/frontier" / path.parent.name / path.name
    if source.is_file():
        path = source
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0))
                     + chunk(b"IDAT", zlib.compress(raw)) + chunk(b"IEND", b""))


def resources():
    ink, brass, glint, cyan = 0x1b2534, 0xd59843, 0xffe999, 0x64f4ef

    def draw_tile(kind):
        def tile(box):
            if kind == "white_bricks":
                box(0, 0, 16, 16, 0xc4ccd2)
                for row in range(4):
                    for j in range(2):
                        for u in range(7):
                            x = (row * 4 + u + j * 8) % 16
                            box(x, row * 4, 1, 3, 0xf4f3ee if (row + j) % 2 else 0xecefeb)
                            box(x, row * 4, 1, 1, 0xfffefa)
                return
            box(0, 0, 16, 16, ink)
            box(1, 1, 14, 14, 0x48586a)
            box(2, 2, 12, 12, 0x233245)
            for x in (1, 14):
                for y in (1, 14):
                    box(x, y, 1, 1, glint)
            if kind in ("key_chest", "vault"):
                box(1, 2, 14, 4, 0x80603d if kind == "key_chest" else 0x1b6963)
                box(1, 7, 14, 1, brass)
                for x in (2, 12):
                    box(x, 1, 2, 14, brass)
                    box(x, 2, 1, 12, glint)
                box(6, 5, 4, 6, glint)
                box(7, 6, 2, 3, ink)
                box(7, 8, 1, 2, ink)
                if kind == "vault":
                    box(5, 12, 6, 1, cyan)
            elif kind == "lottery":
                box(2, 3, 12, 8, brass)
                for i, c in enumerate((0x42bc72, 0xd24151, 0x43a8ec)):
                    x = 3 + i * 4
                    box(x, 4, 3, 6, 0xfffbe8)
                    box(x, 6, 3, 2, c)
                    box(x + 1, 5, 1, 4, c)
                box(6, 12, 4, 1, glint)
            else:
                for i in range(5):
                    for side in (-1, 1):
                        box(7 - i, 7 + side * (5 - i), 2 + 2 * i, 2, cyan if side < 0 else brass)
                        if i > 1:
                            box(9 - i, 7 + side * (5 - i), 2 * i - 2, 2, ink)
        return tile

    for suffix in ("white_bricks", "core", "vault", "lottery", "lift", "key_chest"):
        key = "exchange_" + suffix
        sprite(ART / f"textures/block/{key}.png", 16, 16, draw_tile(suffix))
        write(ART / f"blockstates/{key}.json", {"variants": {"": {"model": NS + "block/" + key}}})
        write(ART / f"models/block/{key}.json", {"parent": "minecraft:block/cube_all",
                                                "textures": {"all": NS + "block/" + key}})
    write(ART / "models/item/exchange_white_bricks.json", {"parent": NS + "block/exchange_white_bricks"})

    def key(r):
        r(1, 6, 14, 3, 0x84513b)
        r(2, 6, 12, 2, glint)
        r(10, 8, 2, 3, brass)
        r(13, 8, 2, 4, brass)
        r(1, 4, 6, 7, brass)
        r(2, 5, 4, 5, glint)
        r(3, 6, 2, 3, 0x17726e)
        r(3, 6, 1, 2, cyan)

    def warrant(r):
        r(1, 2, 16, 14, ink)
        r(2, 3, 14, 12, 0xb3263c)
        r(3, 4, 12, 10, 0xf1473c)
        r(8, 5, 2, 5, glint)
        r(8, 11, 2, 2, glint)

    sprite(ART / "textures/item/exchange_key.png", 16, 16, key)
    sprite(ART / "textures/mob_effect/interstellar_wanted.png", 18, 18, warrant)
    write(ART / "models/item/exchange_key.json", {"parent": "minecraft:item/generated",
                                                 "textures": {"layer0": NS + "item/exchange_key"}})

    def suit(cloth, edge, visor):
        def draw(r):
            r(0, 0, 64, 64, cloth)
            r(0, 0, 36, 2, edge)
            r(0, 9, 36, 6, ink)
            r(8, 10, 10, 4, 0x152439)
            r(9, 10, 8, 1, visor)
            r(9, 11, 2, 1, 0xf3fcfb)
            r(16, 12, 1, 1, visor)
            r(48, 10, 12, 6, ink)
            r(50, 13, 4, 1, edge)
            r(48, 0, 16, 5, edge)
            r(0, 25, 32, 1, edge)
            r(0, 33, 32, 3, ink)
            r(10, 26, 2, 8, edge)
            r(9, 33, 4, 2, brass)
            r(13, 27, 2, 2, visor)
            r(40, 24, 23, 12, ink)
            r(45, 28, 5, 1, edge)
            for x in (0, 25):
                r(x, 45, 18, 2, edge)
                r(x, 52, 18, 3, ink)
                r(x, 51, 18, 1, edge)
            r(30, 47, 4, 1, visor)
        return draw

    for name, colors in [("interstellar_trader", (0x157575, brass, cyan)),
                         ("exchange_guard", (0x303f56, 0xd24b39, 0xffab58)),
                         ("ceres_black_marketeer", (0x382844, 0x8b6299, 0xc3ff68))]:
        sprite(ART / f"textures/entity/{name}.png", 64, 64, suit(*colors))
        write(ART / f"models/item/{name}_spawn_egg.json", {"parent": "minecraft:item/template_spawn_egg"})


if __name__ == "__main__":
    build()
    resources()
