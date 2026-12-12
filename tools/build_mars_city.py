"""Generate Redvault's Mars templates, original pixel sprites and integration lists."""
from pathlib import Path
import gzip
import json
import random
from PIL import Image, ImageDraw
from build_civilization_structures import encode

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "forge-1.20.1-47.4.29-mdk/src/main/resources"
DATA = RES / "data/immersiveastra"
ASSETS = RES / "assets/immersiveastra"
SHARED = ROOT / ".local-cache/p0/mars"
CITY = "mars_city_redvault"
NS = "immersiveastra:"
MC = NS + "mars_city_"

def dump(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf8")


def make_city():
    # Lower bazaar, four guild workshops, cross bridges and a central surface well.
    palette, blocks, entities = [], {}, []
    def put(x, y, z, key, **props):
        if not (0 <= x <= 46 and 0 <= z <= 46 and 0 <= y <= 23):
            raise ValueError((x, y, z))
        state = {"Name": (8, key if ":" in key else MC + key)}
        if props:
            state["Properties"] = (10, {k: (8, str(v)) for k, v in props.items()})
        if state not in palette:
            palette.append(state)
        blocks[x, y, z] = palette.index(state)

    def local(x, y, z, key):
        pos = [x+.5, float(y), z+.5]
        entities.append({"pos": (9, (6, pos)), "blockPos": (9, (3, [x, y, z])),
                         "nbt": (10, {"id": (8, MC + key if ":" not in key else key),
                                      "PersistenceRequired": (1, 1)})})

    air = "minecraft:air"
    wall = NS + "dense_martian_rock"
    brick = NS + "martian_firebrick"
    grate = NS + "duct_grate"
    panel = NS + "ferric_panel"
    for x in range(47):
        for z in range(47):
            dx, dz = abs(x-23), abs(z-23)
            far, near = max(dx, dz), min(dx, dz)
            arch = 13 - max(0, far - 19)
            for y in range(arch+1):
                k = air
                if y == 0:
                    k = "paver" if near < 5 or far >= 20 else panel
                    if near == 3 or far == 20: k = "channel"
                    if far == 7: k = "salt_mosaic"
                elif far == 23:
                    k = "frieze" if y in (2, 7) else wall
                    if near % 6 == 0: k = "sunstone" if y == 4 else "pillar"
                elif y == arch:
                    k = "sunstone" if near == 0 and far % 6 == 0 else wall
                elif y == arch-1 and (dx == 0 or dz == 0 or near == 4):
                    k = "frieze"
                put(x, y, z, k)
    # Guild courtyards. Local coordinates run outwards from the market.
    for guild, sx, sz in (("grower",-1,-1), ("brinemaster",1,-1),
                          ("ceramist",1,1), ("waymaster",-1,1)):
        cx, cz = 23 + 12*sx, 23 + 12*sz
        def set_at(u, y, v, key, **props): put(cx+sx*u, y, cz+sz*v, key, **props)
        def mob(u, v, key): local(cx+sx*u, 1, cz+sz*v, key)
        trim = {"grower":"awning", "brinemaster":"salt_mosaic",
                "ceramist":"kiln_face", "waymaster":"channel"}[guild]
        for u in range(-7,8):
            for v in range(-7,8):
                edge = max(abs(u),abs(v)) == 7
                corner = min(abs(u),abs(v)) == 7
                if edge:
                    for y in range(1,6):
                        key = "pillar" if corner else brick
                        if not corner and y == 4: key = trim
                        if (abs(u) <= 2 or abs(v) <= 2) and y < 4: continue
                        if y in (2,3) and 3 < min(abs(u),abs(v)) < 6: key = "minecraft:tinted_glass"
                        set_at(u,y,v,key)
                set_at(u,6,v,"frieze" if edge else panel)
                if edge and (abs(u) > 2 and abs(v) > 2):
                    set_at(u,7,v,"sunstone" if corner else trim)
        # Overhead arches divide the public stall from the working area.
        for u in (-5,5):
            for v in (-4,4):
                for y in range(1,6): set_at(u,y,v,"sunstone" if y == 4 else "pillar")
        for u in range(-4,5):
            if abs(u) <= 2: set_at(u,1,-4,trim)
            set_at(u,4,-4,trim if u%2 == 0 else "frieze")
            set_at(u,4,-5,"awning")
        set_at(0,5,-3,"sunstone")
        mob(0,-3,guild)
        mob(-4,0,guild)
        if guild == "grower":
            for u in (-3,-2,2,3):
                for v in range(0,6):
                    set_at(u,0,v,NS+"martian_hydroponic_bed",moisture=4)
                    crop = "martian_lantern_crop" if u<0 else "martian_tuber_crop"
                    set_at(u,1,v,NS+crop,age=7 if v % 2 == 0 else 5)
                    if v%2 == 1: set_at(u,4,v,NS+"martian_grow_lamp")
        elif guild == "brinemaster":
            for u in (-4,4):
                for v in range(1,6):
                    set_at(u,1,v,grate)
                    set_at(u,2,v,"salt_mosaic")
                    if v % 2: set_at(u,3,v,"channel")
            for u in range(-2,3):
                for v in range(2,5): set_at(u,0,v,"minecraft:packed_ice")
            set_at(0,0,1,NS+"martian_hoofprints")
            mob(0,1,NS+"ice_porter")
        elif guild == "ceramist":
            for u in (-3,3):
                for i in range(-1,2):
                    for y in range(1,6):
                        set_at(u+i,y,4,"kiln_face" if i==0 and y==2 else grate if y==4 else brick)
                for y in range(7,12): set_at(u,y,4,grate if y%2 else "pillar")
                for v in range(0,3): set_at(u,1,v,"paver")
            set_at(0,0,2,NS+"martian_hoofprints")
            mob(0,2,NS+"ice_porter")
        else:
            for u in (-5,5):
                for v in (1,2,3,5):
                    set_at(u,1,v,grate)
                    if v % 2: set_at(u,2,v,panel)
            mob(0,3,NS+"ice_pack_beast")
            set_at(3,0,1,NS+"martian_hoofprints")
            mob(3,1,NS+"ice_porter")
        # A small elevated observation kiosk centred over each hall.
        for u in (-3,3):
            for v in (-2,2):
                for y in range(7,10): set_at(u,y,v,"pillar")
        for u in range(-4,5):
            for v in range(-3,4):
                if abs(u) == 4 and abs(v) == 3: continue
                set_at(u,10,v, "sunstone" if u==0 and v==0 else trim)
        set_at(0,7,0,"ledger")
        local(23+sx*8,1,23+sz*2,"warden")

    # Upper gallery encircles the central well and connects all four elevated plazas.
    for x in range(5,42):
        for z in range(5,42):
            dx,dz = abs(x-23),abs(z-23)
            if (dx<=4 and (10 <= dz <=14 or dz<=4)) or (dz<=4 and 10<=dx<=14):
                if max(dx,dz) <= 2: continue
                put(x,6,z, "frieze" if max(dx,dz)==4 or max(dx,dz) in (10,14) else "paver")
                if max(dx,dz) in (10,14): put(x,7,z, "sunstone" if min(dx,dz)==0 else grate)
            if 5<=dx<=9 and dz in (3,4) or 5<=dz<=9 and dx in (3,4):
                put(x,6,z,"paver")
    for x in (20,26):
        for z in (20,26):
            for y in range(1,13): put(x,y,z,"sunstone" if y in (4,9) else "pillar")
    for x in (18,28):
        put(x,1,23,"ledger")
        put(x,0,23,"sunstone")
    for z in (17,29):
        for x in (21,25): put(x,1,z,"sunstone")
    # Two independent shaft ladders. Surface entry aligned to the template centre.
    for x in range(21,26):
        for z in range(21,26):
            for y in range(13,23):
                outer = x in (21,25) or z in (21,25)
                key = ("sunstone" if y in (15,21) else "pillar") if outer else air
                if z in (21,25) and x in (22,23,24) and 16<=y<=19: key=air
                if y==22: key="frieze"
                put(x,y,z,key)
    for x, wall_x, facing in [(22,21,"east"),(24,25,"west")]:
        for y in range(1,19):
            put(wall_x,y,23,"channel" if y%4 else "sunstone")
            put(x,y,23,"minecraft:ladder",facing=facing,waterlogged="false")
        for z in (22,24):
            put(x,15,z,"paver")
            put(x,16,z,air)
        put(x,15,21,"paver")
        put(x,15,25,"paver")
    for z in range(21,26): put(23,15,z,"paver")
    # Open from the middle landings to the gallery at y=7.
    for z in (21,25):
        for x in (22,23,24): put(x,6,z,"paver")
    for ent in entities:
        x,y,z = ent["blockPos"][1][1]
        for dy in range(3):
            assert palette[blocks[x,y+dy,z]]["Name"][1] == air, (x,y,z)
    records = [{"pos": (9,(3,list(pos))), "state": (3,state)} for pos,state in blocks.items()]
    root = {"DataVersion": (3,3465), "size": (9,(3,[47,23,47])), "palette": (9,(10,palette)),
            "blocks": (9,(10,records)), "entities": (9,(10,entities))}
    (DATA / "structures" / (CITY+".nbt")).write_bytes(gzip.compress(bytes([10,0,0])+encode(10,root),mtime=0))
    print("Redvault", len(blocks), "blocks", len(entities), "residents")
    dump(DATA / f"tags/worldgen/biome/has_structure/{CITY}.json", {"values":[
        {"id":"gcyr:martian_wastelands", "required":False},
        {"id":"gcyr:martian_canyon_creek", "required":False}]})
    dump(DATA / f"worldgen/structure/{CITY}.json", {
        "type":"minecraft:jigsaw", "biomes":"#"+NS+"has_structure/"+CITY, "step":"surface_structures",
        "spawn_overrides":{}, "terrain_adaptation":"none", "start_pool":NS+CITY, "size":1,
        "start_height":{"absolute":-15}, "project_start_to_heightmap":"WORLD_SURFACE_WG",
        "max_distance_from_center":48,"use_expansion_hack":False})
    dump(DATA / f"worldgen/structure_set/{CITY}.json", {"structures":[{"structure":NS+CITY,"weight":1}],
         "placement":{"type":"minecraft:random_spread","spacing":40,"separation":22,"salt":18429533,
                      "exclusion_zone":{"other_set":NS+"martian_pumping_station","chunk_count":4}}})
    dump(DATA / f"worldgen/template_pool/{CITY}.json", {"name":NS+CITY,"fallback":"minecraft:empty","elements":[{
        "weight":1,"element":{"element_type":"minecraft:single_pool_element","location":NS+CITY,
                             "processors":"minecraft:empty","projection":"rigid"}}]})

BLOCKS = {
    "ledger":("赤穹城商约簿","Redvault Guild Ledger"),
    "paver":("赤穹城菱纹路砖","Redvault Lozenge Paver"),
    "sunstone":("赤穹城余晖灯","Redvault Afterglow Lamp"),
    "charter":("四行会盟印","Four Guilds Charter"),
    "frieze":("火星陶釉回纹带","Martian Glazed Frieze"),
    "pillar":("赤穹城沟槽柱","Redvault Fluted Pier"),
    "channel":("火星盐水导渠","Martian Brine Channel"),
    "salt_mosaic":("盐花镶砖","Halite Mosaic"),
    "kiln_face":("窑火格栅","Kiln Lattice"),
    "awning":("灯果纤维篷布","Lanternfruit Awning")}
ITEMS = {
    "mark":("赤穹陶币","Redvault Clay Mark"),
    "fruit_case":("灯果周转箱","Lanternfruit Crate"),
    "preserves":("盐渍灯果","Brined Lanternfruit"),
    "amphora":("封釉货瓮","Sealed Trade Amphora")}
ENTITIES = {
    "grower":("穹园社 · 育种师","Dome Gardens · Grower"),
    "brinemaster":("盐井会 · 调卤师","Salt Wells · Brinemaster"),
    "ceramist":("赤窑坊 · 陶师","Red Kilns · Ceramist"),
    "waymaster":("驮运盟 · 行商","Pack Union · Waymaster"),
    "warden":("赤穹巡守机","Redvault Warden")}
MESSAGES = {
    "stamp":("%s 已盖章，集齐进度 %s/4","Endorsed by %s   •   %s/4"),
    "eligible":("四会已签约。手持 %s 枚陶币右击商约簿，可换四块盟印。","All four endorsements acquired. Use %s marks on the ledger for four charter tiles."),
    "alarm":("巡守机已警戒。签章作废，四会暂停交易一分钟。","Wardens alerted. Endorsements revoked. Trade is suspended for one minute."),
    "closed":("四会暂时拒绝交易，请远离巡守机。","Trade is suspended. Keep away from the wardens."),
    "redeemed":("四行会盟印已交付。下轮商约可以开始了。","Charter tiles issued. A new contract is available."),
    "route":("赤穹商路  ·  穹园社用六枚灯果装箱，盐井会收四团雪球调卤，赤窑坊用三团黏土封瓮，驮运盟付八枚陶币。","Redvault route  •  Pack six lanternfruits at the gardens. Bring four snowballs to the wells, then three clay balls to the kilns. Deliver the amphora to the Pack Union for eight marks."),
    "stamps":("已签约 %s/4。待访行会","Endorsements %s/4. Remaining guilds"),
    "satellite":("手持陶币潜行右击火星工人。工程师供应黏土，运冰工供应雪球，账房供应盐薯，检修员供应陶砖。","Sneak-use a mark on Martian workers. Engineers sell clay, porters sell snowballs, factors sell salt tubers and mechanics sell bricks."),
    "warden":("巡守机保护四会成员。可用铜锭修复受损机体。","Wardens defend the four guilds. Repair a damaged unit with copper ingots.")}

def metadata():
    for i, lang in enumerate(("zh_cn","en_us")):
        keys = {}
        for t, collection in (("block",BLOCKS),("item",ITEMS),("entity",ENTITIES)):
            for key, values in collection.items():
                keys[f"{t}.immersiveastra.mars_city_{key}"] = values[i]
        keys.update({"mars_city.immersiveastra."+key:values[i] for key, values in MESSAGES.items()})
        keys["structure.immersiveastra."+CITY] = ("赤穹城","Redvault")[i]
        dump(SHARED / (lang+".json"),keys)
    dump(SHARED / "pickaxe.json", {"values":[MC+key for key in BLOCKS]})
    dump(SHARED / "entities.json", {"values":[MC+key for key in ENTITIES]})
    for key in BLOCKS:
        name = "mars_city_"+key
        model = NS+"block/"+name
        dump(ASSETS / f"blockstates/{name}.json", {"variants":{"":{"model":model}}})
        dump(ASSETS / f"models/item/{name}.json", {"parent":model})
        if key in ("pillar","ledger","kiln_face","frieze","channel"):
            dump(ASSETS / f"models/block/{name}.json", {"parent":"minecraft:block/cube_column",
                 "textures":{"end":NS+"block/mars_city_paver","side":model}})
        else:
            dump(ASSETS / f"models/block/{name}.json", {"parent":"minecraft:block/cube_all","textures":{"all":model}})
        dump(DATA / f"loot_tables/blocks/{name}.json", {"type":"minecraft:block","pools":[{
             "rolls":1,"entries":[{"type":"minecraft:item","name":MC+key}],
             "conditions":[{"condition":"minecraft:survives_explosion"}]}]})
    for key in ITEMS:
        name = "mars_city_"+key
        dump(ASSETS / f"models/item/{name}.json", {"parent":"minecraft:item/generated","textures":{"layer0":NS+"item/"+name}})


# Pixel shapes in the red basalt, chalk, petrol and copper palette shared by all guilds.
ash = "#241e28"
basalt = "#43323a"
red = "#9e4d37"
iron = "#633433"
oxide = "#ba6340"
sand = "#df9761"
gold = "#ffcc76"
cream = "#ffecd0"
aqua = "#75c7bd"
dark = "#27424c"
teal = "#336875"
mint = "#baf3d5"

def canvas(w=32,h=32,bg=None):
    global img,draw
    img = Image.new("RGBA",(w,h),bg)
    draw = ImageDraw.Draw(img)

def rect(x,y,r,b,c): draw.rectangle((x,y,r,b),c)
def line(points,c,w=1): draw.line(points,fill=c,width=w)
def poly(points,c): draw.polygon(points,c)
def rim(x,y,r,b,c): draw.rectangle((x,y,r,b),outline=c)
def diamond(x,y,s,c): poly([(x-s,y),(x,y-s),(x+s,y),(x,y+s)],c)

def slab(x,y,r,b,body,lit,shade):
    rect(x,y,r,b,shade)
    rect(x,y,r-1,b-1,lit)
    rect(x+1,y+1,r-1,b-1,body)

def save(group,key,noise=5):
    rng = random.Random("redvault_"+key)
    for x in range(img.width):
        for y in range(img.height):
            a,b,c,alpha = img.getpixel((x,y))
            if not alpha: continue
            delta = rng.randint(-noise,noise)
            img.putpixel((x,y),tuple(max(0,min(255,v+delta)) for v in [a,b,c]) + (255,))
    path = ASSETS / f"textures/{group}/mars_city_{key}.png"
    path.parent.mkdir(exist_ok=True,parents=True)
    img.save(path)

def terrain_art():
    for key in BLOCKS:
        canvas(bg=ash)
        slab(1,1,30,30,red,sand,iron)
        if key=="paver":
            for x in (0,16):
                for y in (0,16):
                    slab(x,y,x+15,y+15,oxide if x!=y else red,sand,iron)
                    for i,c in ((7,iron),(6,sand),(5,red),(2,oxide)):
                        diamond(x+7,y+7,i,c)
                    rect(x+2,y+3,x+5,y+3,sand)
                    line([(x+11,y+11),(x+10,y+13),(x+12,y+14)],iron)
        elif key=="pillar":
            for i in range(0,32,8):
                slab(i,0,i+7,31,red,sand,iron)
                rect(i+2,2,i+4,29,iron)
                rect(i+2,2,i+2,28,ash)
                rect(i+5,3,i+5,29,oxide)
            for y in [0,28]:
                slab(0,y,31,y+3,basalt,sand,ash)
                for x in (3,11,19,27): rect(x,y+1,x+1,y+2,gold)
        elif key=="frieze":
            for y in [0,24]:
                for x in range(0,32,8):
                    slab(x,y,x+7,y+7,oxide,sand,iron)
                    diamond(x+3,y+3,2,red)
            rect(0,8,31,23,dark)
            for x in range(-8,32,16):
                points = [(x,22),(x,10),(x+12,10),(x+12,18),(x+5,18),(x+5,14),(x+8,14)]
                line(points,ash,4)
                line(points,gold,2)
                line([(x+1,22),(x+16,22)],sand,2)
        elif key=="channel":
            rect(0,2,31,29,iron)
            rect(0,5,31,26,basalt)
            for y in [8,18]:
                rect(0,y-1,31,y+5,ash)
                rect(0,y,31,y+4,teal)
                rect(0,y+1,31,y+2,aqua)
                rect(6,y+1,14,y+1,mint)
            for x in (2,22):
                slab(x,3,x+5,28,oxide,sand,iron)
                for y in (5,23): rect(x+2,y,x+3,y+2,ash)
        elif key=="ledger":
            slab(3,3,28,28,basalt,sand,ash)
            rect(5,6,26,24,dark)
            for y,c in ((8,mint),(12,aqua),(16,gold),(20,sand)):
                rect(7,y,9,y+1,c)
                rect(12,y,18+(y%3)*2,y+1,c)
                rect(24,y,25,y+1,teal)
            rect(7,26,12,27,gold)
            rect(16,26,24,27,teal)
        elif key=="kiln_face":
            slab(2,2,29,29,iron,sand,ash)
            rect(4,4,27,27,ash)
            for x in range(6,28,4):
                for y,c in [(6,red),(9,oxide),(13,sand),(17,gold),(22,cream)]:
                    rect(x,y,x+1,25,c)
            for y in [7,15,23]: slab(3,y,28,y+2,basalt,red,ash)
        elif key=="awning":
            for x in range(0,32,8):
                rect(x,0,x+7,31,red if x%16 else oxide)
                rect(x,0,x+1,31,sand)
                for y in range(0,32,2): line([(x+3,y),(x+6,y)],iron)
            for x in (3,11,19,27):
                for y in [5,25]:
                    diamond(x,y,4,cream)
                    diamond(x,y,2,red)
        elif key=="salt_mosaic":
            for x in [0,16]:
                for y in [0,16]:
                    slab(x,y,x+15,y+15,teal,aqua,dark)
                    diamond(x+7,y+7,7,mint)
                    diamond(x+7,y+7,5,aqua)
                    diamond(x+7,y+7,3,teal)
                    diamond(x+7,y+7,1,cream)
        elif key=="sunstone":
            for size,col in [(13,ash),(12,sand),(10,oxide),(9,gold),(7,cream)]:
                poly([(16-size,16-size//2),(16-size//2,16-size),(15+size//2,16-size),(15+size,16-size//2),
                      (15+size,15+size//2),(15+size//2,15+size),(16-size//2,15+size),(16-size,15+size//2)],col)
            for x in [7,12,18,23]: rect(x,5,x+1,26,iron)
            rect(6,15,25,16,iron)
        elif key=="charter":
            rect(3,3,28,28,dark)
            rim(4,4,27,27,gold)
            for x,y,c in [(10,10,aqua),(21,10,mint),(10,21,oxide),(21,21,gold)]:
                diamond(x,y,5,c)
                diamond(x,y,2,dark)
            diamond(15,15,4,cream)
            diamond(15,15,2,teal)
        save("block",key,8)

def item_art():
    for key in ITEMS:
        canvas()
        if key=="mark":
            for i,c in ((13,ash),(12,sand),(10,iron),(9,oxide),(7,gold),(6,red)):
                draw.ellipse((15-i,15-i,15+i,15+i),fill=c)
            diamond(15,15,5,iron)
            diamond(15,15,4,cream)
            diamond(15,15,2,teal)
            rect(7,6,12,7,cream)
        elif key=="fruit_case":
            rect(3,11,28,26,ash)
            for x,y in [(8,10),(16,8),(23,10),(14,13)]:
                diamond(x,y,5,ash)
                diamond(x,y,4,oxide)
                diamond(x,y,3,gold)
                rect(x,y-2,x+1,y-1,cream)
                line([(x,y-3),(x+1,y-6),(x+3,y-5)],teal,2)
            for y in (13,19):
                slab(4,y,27,y+5,red,sand,iron)
                rect(8,y+2,23,y+3,ash)
            for x in (6,22): slab(x,11,x+3,25,teal,aqua,dark)
        else:
            for i,c in [(0,ash),(2,teal if key=="preserves" else red)]:
                poly([(10+i,5+i),(21-i,5+i),(21-i,9),(26-i,14),(24-i,24-i),(20-i,28-i),
                      (11+i,28-i),(7+i,24-i),(5+i,14),(10+i,9)],c)
            if key=="preserves":
                for x,y in ((12,15),(18,14),(16,20)):
                    diamond(x,y,4,dark)
                    diamond(x,y,3,gold)
                rect(9,13,10,19,mint)
                rect(11,11,12,13,cream)
            else:
                for x in (3,20):
                    for w,c in ((4,ash),(2,sand)):
                        line([(x+3,18),(x,11),(x+2,8),(x+8,12)],c,w)
                rect(7,14,24,18,sand)
                for x in (10,16,22): diamond(x,16,2,teal)
                rect(10,22,21,23,oxide)
                rect(12,25,19,26,sand)
            slab(8,4,23,8,oxide,gold,ash)
            rect(10,8,21,9,sand)
        save("item",key)

def residents():
    for index,key in enumerate(ENTITIES):
        bot = key == "warden"
        primary,accent,light = [(teal,aqua,mint),(dark,"#8ab2d0",cream),
                                 (iron,oxide,gold),("#5b4157","#cb8675",cream),
                                 (basalt,sand,gold)][index]
        canvas(64,64,primary)
        # Wrapped helmet. Face UV starts at (depth,depth).
        d,w = (10,12) if bot else (8,10)
        rect(0,0,44,17,primary)
        rect(0,d+1,43,d+2,accent)
        rect(0,d+6,43,17,ash)
        rect(d,d+1,d+w-1,d+5,ash)
        rect(d+1,d+2,d+w-2,d+4,dark)
        if bot:
            rect(12,13,19,13,gold)
            rect(15,12,16,14,cream)
        else:
            for x in (10,14):
                rect(x,11,x+1,12,aqua)
                rect(x,11,x,11,cream)
            for x in (4,19):
                rect(x,12,x+2,15,ash)
                rect(x,12,x+1,13,sand)
        rect(48,0,63,8,accent)
        rect(48,10,63,15,ash)
        for x in range(50,57,2): rect(x,12,x,14,light if bot else sand)
        # Guild sash and copper fittings.
        x0,y0,x1,y1 = (8,27,21,38) if bot else (6,25,15,35)
        rect(0,19,44,38,primary)
        rect(0,y0,43,y0+1,accent)
        rect(0,y1-2,43,y1-1,iron)
        rect(x0+3,y1-2,x0+5,y1-1,gold)
        for x in [x0,x1-1]: rect(x,y0+1,x+1,y1-3,accent)
        if bot:
            rect(48,16,63,22,ash)
            diamond(51,19,2,teal)
            diamond(51,19,1,mint)
            rect(48,33,63,39,sand)
            rect(48,37,63,38,iron)
        else:
            line([(x0+1,y0+1),(x1-1,y1-3)],iron,2)
            diamond(x0+3,y0+4,2,accent)
            diamond(x0+3,y0+4,1,light)
            rect(40,24,63,36,basalt)
            slab(43,27,50,35,red,sand,iron)
            rect(44,29,49,33,primary)
            for x in range(44,44+2*(index+1),2): rect(x,30,x,32,gold)
        # Joint seals, knees, gloves and soles.
        rect(0,40,47,59,basalt)
        for u,depth in [(0,7 if bot else 5),(25,6 if bot else 5)]:
            y=40+depth
            rect(u,y,u+22,y+5,primary)
            rect(u,y+1,u+22,y+2,accent)
            rect(u,y+6,u+22,y+6,iron)
            rect(u,y+7,u+22,y+8,red if not bot else teal)
            rect(u,y+(11 if bot else 9),u+22,y+11,ash)
            rect(u+depth+1,y+1,u+depth+2,y+2,light)
        save("entity",key,5)


if __name__ == "__main__":
    make_city()
    metadata()
    terrain_art()
    item_art()
    residents()
