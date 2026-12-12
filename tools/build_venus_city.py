"""Build Venus Glaze Hall, matching 32px art and data pack content."""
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
SHARED = ROOT / ".local-cache/p1/venus"
SITE = "venus_glaze_hall"
NS = "immersiveastra:"
V = NS + "venus_"
BLOCKS = {
    "flue": ("金星导热烟道", "Venusian Flue"),
    "glaze_inlay": ("孔雀釉嵌砖", "Peacock Glaze Inlay"),
    "fireclay": ("金星耐火砖", "Venusian Firebrick"),
    "iris_lamp": ("金星虹膜灯", "Venusian Iris Lamp"),
    "glaze_kiln": ("金星地热釉窑", "Venusian Glaze Kiln"),
}
ITEMS = {
    "frit": ("金星熔釉料", "Venusian Glaze Frit"),
    "echo_glass": ("声纹琉璃", "Echo Glass"),
    "well_probe": ("深井探针", "Well Sounder"),
}
HINTS = {
    "cold": ("窑底四邻需埋导热烟道，金星外另需在窑正下方放岩浆块。修好后右击复燃。", "Set four flues around the block beneath the kiln. Outside Venus use magma for that block. Use again to restart."),
    "empty": ("向金星居民换取熔釉料，投入窑中。", "Trade with Venus residents for glaze frit and load it into the kiln."),
    "firing": ("烧制中。窑口转青后右击出窑，出示矿廊通行印可另领嵌砖。", "Firing. Collect when teal. Present a well pass for a bonus inlay."),
    "finished": ("声纹琉璃已出窑。与指南针合成深井探针。", "Echo glass cooled. Craft with a compass for a well sounder."),
    "planet": ("深井探针仅响应金星井室。", "The sounder responds only to wells on Venus."),
    "silent": ("80 格内未听见井室回声，试试沿洞穴继续前进。", "No well echoes within 80 blocks. Try moving farther through the caves."),
    "echo": ("%1$s 回声来自 X %2$s，Y %3$s，Z %4$s", "%1$s echo at X %2$s, Y %3$s, Z %4$s"),
}

ALTARS = {
    "amber_altar": ("采光教团誓坛", "Amber Synod Altar"),
    "jade_altar": ("镍环卫团誓坛", "Nickel Watch Altar"),
    "vigil_altar": ("双誓圣坛", "Vigil of Two Oaths"),
}
MOBS = {
    "ash_oracle": ("烬眼谕灵", "Ash Oracle"),
    "chime_crawler": ("鸣骸爬兽", "Chime Crawler"),
}
ITEMS["hushed_cinder"]=("息烬","Hushed Cinder")
HINTS.update({
    "amber": ("献上一片声纹琉璃加入采光教团，将替换当前誓约。", "Offer echo glass to join the Amber Synod, replacing your current oath."),
    "jade": ("献上一片声纹琉璃加入镍环卫团，将替换当前誓约。", "Offer echo glass to join the Nickel Watch, replacing your current oath."),
    "gather": ("已入采光教团。将息烬交给采光师换取夜视祝福。", "Sworn to the Amber Synod. Offer a hushed cinder to a Light Gatherer for night vision."),
    "guard": ("已入镍环卫团。将息烬交给井口巡卫换取抗性祝福。", "Sworn to the Nickel Watch. Offer a hushed cinder to a Well Patrol for resistance."),
    "light": ("采光教团已见证你的誓约。夜视祝福持续两分钟。", "Oath witnessed by the Amber Synod. Night vision for two minutes."),
    "shield": ("镍环卫团已见证你的誓约。抗性祝福持续两分钟。", "Oath witnessed by the Nickel Watch. Resistance for two minutes."),
    "vigil": ("请先获得两派见证，再向双誓圣坛出示矿廊通行印。", "Earn both orders' blessings and present a well pass."),
    "occupied": ("圣坛附近还有烬眼谕灵或鸣骸爬兽。", "An Ash Oracle or Chime Crawler still haunts the altar."),
    "reward": ("双誓已成。收下圣城的八盏虹膜灯。", "Both oaths witnessed. Take eight iris lamps from the temple city."),
    "done": ("两派已共同见证你的誓约。", "Both orders have witnessed your oaths."),
})

def dump(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf8")

def data():
    for i, name in enumerate(("zh_cn","en_us")):
        strings = {f"structure.immersiveastra.{SITE}":("琉璃圣城","City of Echo Glass")[i]}
        for category, entries in (("block",BLOCKS), ("item",ITEMS)):
            strings.update({f"{category}.immersiveastra.venus_{k}":v[i] for k,v in entries.items()})
        strings.update({f"glaze.immersiveastra.{k}":v[i] for k,v in HINTS.items()})
        strings.update({f"block.immersiveastra.venus_{k}":v[i] for k,v in ALTARS.items()})
        for k,v in MOBS.items():
            strings[f"entity.immersiveastra.venus_{k}"]=v[i]
            strings[f"item.immersiveastra.venus_{k}_spawn_egg"]=v[i]+("刷怪蛋" if i==0 else " Spawn Egg")
        dump(SHARED / f"{name}.json",strings)
    dump(SHARED / "pickaxe.json", [V+k for k in BLOCKS])
    feeds = {"voucher": (V+"exchange_voucher",1,2,6), "tuber": (NS+"martian_baked_tuber",6,1,4),
             "berry": (NS+"proxima_dusk_berry",8,1,4)}
    dump(DATA / "tags/items/venus_glaze_inputs.json", {"values":[v[0] for v in feeds.values()]})
    for name,(feed,price,amount,uses) in feeds.items():
        dump(DATA / f"venus_trades/glaze_{name}.json", {"input":feed, "input_count":price,
            "output":V+"frit", "output_count":amount, "daily_uses":uses})
    for product, (base,count) in {"well_probe":("minecraft:compass",1),"glaze_inlay":(V+"fireclay",4),
                                   "iris_lamp":("minecraft:glowstone_dust",1)}.items():
        dump(DATA / f"recipes/venus_{product}.json", {"type":"minecraft:crafting_shapeless",
             "ingredients":[{"item":V+"echo_glass"}]+[{"item":base}]*count,
             "result":{"item":V+product,"count":count}})
    for key in MOBS:
        dump(ASSETS/f"models/item/venus_{key}_spawn_egg.json",{"parent":"minecraft:item/template_spawn_egg"})
        dump(DATA/f"forge/biome_modifier/venus_{key}.json", {"type":"forge:add_spawns",
             "biomes":"#"+NS+"venus_cave_biomes","spawners":{"type":V+key,"weight":2,"minCount":1,"maxCount":1}})
    for key in BLOCKS | ALTARS:
        name = "venus_"+key
        kiln = key == "glaze_kiln"
        variants = {}
        for stage in range(4 if kiln else 1):
            variant = name + (f"_{stage}" if kiln else "")
            ref = NS+"block/"+variant
            variants[f"stage={stage}" if kiln else ""] = {"model":ref}
            dump(ASSETS/f"models/block/{variant}.json",{"parent":"minecraft:block/cube_all","textures":{"all":ref}})
        dump(ASSETS/f"blockstates/{name}.json",{"variants":variants})
        if key in ALTARS: continue
        dump(ASSETS/f"models/item/{name}.json",{"parent":next(iter(variants.values()))["model"]})
        pools = [{"rolls":1,"entries":[{"type":"minecraft:item","name":NS+name}],
                  "conditions":[{"condition":"minecraft:survives_explosion"}]}]
        if kiln:
            for stage in [1,2,3]:
                pools.append({"rolls":1,"entries":[{"type":"minecraft:item","name":V+("echo_glass" if stage==3 else "frit")}],
                              "conditions":[{"condition":"minecraft:block_state_property","block":NS+name,
                                             "properties":{"stage":str(stage)}},{"condition":"minecraft:survives_explosion"}]})
        dump(DATA/f"loot_tables/blocks/{name}.json",{"type":"minecraft:block","pools":pools})
    for key in ITEMS:
        dump(ASSETS/f"models/item/venus_{key}.json",{"parent":"minecraft:item/generated","textures":{"layer0":NS+"item/venus_"+key}})


def hall():
    palette, blocks, entities = [], {}, []
    def put(x,y,z,key,**props):
        assert -16<=x<=40 and -16<=z<=40 and 0<=y<=18
        state = {"Name":(8,key if ":" in key else V+key)}
        if props:
            state["Properties"]=(10,{k:(8,str(v)) for k,v in props.items()})
        if state not in palette: palette.append(state)
        blocks[x,y,z]=palette.index(state)
    air = "minecraft:air"
    trim = NS+"well_frieze"
    tile = NS+"well_tile"
    # Barrel-vaulted crossing with four alcoves and two independent kilns.
    for x in range(25):
        for z in range(25):
            a,b=abs(x-12),abs(z-12)
            e,i=max(a,b),min(a,b)
            if e+i>20: continue
            roof=9-max(0,i-3)//2-max(0,e-9)
            for y in range(roof+1):
                w=air
                if y==0:
                    w=tile if e<=4 or i<3 else "fireclay"
                    if i==3 or e==10: w="glaze_inlay"
                    if e in [5,10] and i==0: w="iris_lamp"
                elif y==roof: w=trim if i==2 or e in (3,9) else "fireclay"
                elif e==12 or e+i==20:
                    w=trim if y in (1,4) else tile
                    if i in (0,6) and y==3: w="iris_lamp"
                    if i in (1,2) and y==2: w="glaze_inlay"
                elif a in [4,9] and b in [4,9]:
                    w=trim if y in (1,5) else "iris_lamp" if y==3 else "fireclay"
                elif y==roof-1 and (a in (4,9) or b in (4,9)): w="glaze_inlay"
                put(x,y,z,w)
    for cx in (6,18):
        for dx,dz in ((1,0),(-1,0),(0,1),(0,-1)):
            put(cx+dx,0,12+dz,"flue")
        put(cx,1,12,"glaze_kiln",stage=0)
        for dz in (-2,2):
            for y in range(1,6):
                put(cx,y,12+dz,"iris_lamp" if y==4 else "flue")
            put(cx,5,12+dz//2,"glaze_inlay")
        put(cx,5,12,"iris_lamp")
        for z in (5,19):
            for x in range(cx-1,cx+2):
                put(x,1,z,"glaze_inlay" if x!=cx else "minecraft:barrel", **({"facing":"up","open":"false"} if x==cx else {}))
    for x in (10,14):
        for z,head,facing in [(2,1,"north"),(22,23,"south")]:
            for part,dz in [("foot",z),("head",head)]:
                put(x,1,dz,"minecraft:orange_bed",facing=facing,part=part,occupied="false")
        for z in (6,18):
            entities.append({"pos":(9,(6,[x+.5,1.,z+.5])),"blockPos":(9,(3,[x,1,z])),
                             "nbt":(10,{"id":(8,V+"resident"),"PersistenceRequired":(1,1)})})
    # The two ladders are mounted on solid ribs and end above the surface lip.
    for x in range(10,15):
        for z in range(10,15):
            for y in range(8,19):
                a,b=abs(x-12),abs(z-12)
                w=air
                if max(a,b)==2:
                    w="iris_lamp" if y in (10,15) else "fireclay"
                    if y in (14,15,16,17) and b==2 and a<2: w=air
                    if y==18: w="glaze_inlay"
                put(x,y,z,w)
    for x,wall,facing in ((11,10,"east"),(13,14,"west")):
        for y in range(1,18):
            put(wall,y,12,"flue" if y%4 else "iris_lamp")
            put(x,y,12,"minecraft:ladder",facing=facing,waterlogged="false")
        for z in (10,11,13,14): put(x,13,z,"glaze_inlay")
    for z in (10,11,12,13,14): put(12,13,z,"fireclay")
    # Center coordinates stay fixed as the three vaulted sanctuaries and cloister grow around the crossing.
    def mob(x,z,kind):
        entities.append({"pos":(9,(6,[x+.5,1.,z+.5])),"blockPos":(9,(3,[x,1,z])),
                         "nbt":(10,{"id":(8,NS+kind),"PersistenceRequired":(1,1)})})
    for sx,sz,altar,accent,attendant in (
        (-1,0,"amber_altar",NS+"prism_glass","light_gatherer"),
        (1,0,"jade_altar",NS+"well_conduit","well_patrol"),
        (0,-1,"vigil_altar",NS+"chant_brick",None),
        (0,1,None,"glaze_inlay","venus_resident")):
        def point(u,v):
            return 12+sx*u+sz*v,12+sz*u-sx*v
        def set_at(u,y,v,k,**props):
            x,z=point(u,v)
            put(x,y,z,k,**props)
        for u in range(12,29):
            for v in range(-10,11):
                d,b=abs(u-20),abs(v)
                if u==12 and b>7 or d+b>15: continue
                roof=11-max(0,b-4)-max(0,d-5)
                for y in range(roof+1):
                    if y==0:
                        k=accent if b in (2,8) or d==6 else "fireclay" if b<2 else tile
                    elif y==roof:
                        k="iris_lamp" if b==0 and d%3==0 else trim if b in (1,5) else tile
                    elif d==8 or b==10 or d+b==15:
                        k=trim if y in (1,5) else "fireclay"
                        if b==0 and y==4: k="iris_lamp"
                        if y in (2,3,4) and (b in (2,5) or d in (2,5)): k=accent
                        if u==12 and b<=1 and y<=4: k=air
                    elif d in (0,5) and b==5:
                        k=accent if y in (2,6) else "iris_lamp" if y==4 else trim
                    elif y>=roof-2 and (d in (0,5) or b==5):
                        k=accent if y==roof-1 else trim
                    elif u in (16,19) and b in (2,3) and y==1: k=tile
                    else: k=air
                    set_at(u,y,v,k)
        if altar:
            for du in range(-2,3):
                for dv in range(-2,3):
                    set_at(23+du,1,dv,trim if abs(du)+abs(dv)>2 else accent)
            set_at(23,2,0,altar)
            for i in [-1,1]:
                for y in range(2,7):
                    set_at(25,y,i*2,"iris_lamp" if y==5 else accent)
                for v in range(3): set_at(25,7,i*v,trim)
                if attendant:
                    mob(*point(18,i*3),attendant)
                else:
                    mob(*point(22,i*3),"venus_ash_oracle")
                    mob(*point(17,i*3),"venus_chime_crawler")
        else:
            for i in (-1,1):
                for u in (17,21,25):
                    set_at(u,1,6*i,"minecraft:barrel",facing="up",open="false")
                    set_at(u,2,6*i,"glaze_inlay")
                mob(*point(22,i*3),"venus_resident")
                for z,part in [(26,"foot"),(27,"head")]:
                    set_at(z,1,2*i,"minecraft:orange_bed",facing="south",part=part,occupied="false")
    # Structure NBT uses positive local coordinates, including for entities.
    for ent in entities:
        x,y,z = ent["blockPos"][1][1]
        assert all(palette[blocks[x,y+i,z]]["Name"][1]==air for i in (0,1))
        ent["blockPos"][1][1][0]+=16
        ent["blockPos"][1][1][2]+=16
        ent["pos"][1][1][0]+=16
        ent["pos"][1][1][2]+=16
    records=[{"pos":(9,(3,[x+16,y,z+16])),"state":(3,k)} for (x,y,z),k in blocks.items()]
    cutaway(palette,blocks)
    print("Glaze City",len(blocks),"blocks",len(entities),"inhabitants")

    root={"DataVersion":(3,3465),"size":(9,(3,[57,19,57])),"palette":(9,(10,palette)),
          "blocks":(9,(10,records)),"entities":(9,(10,entities))}
    (DATA/f"structures/{SITE}.nbt").write_bytes(gzip.compress(bytes([10,0,0])+encode(10,root),mtime=0))
    dump(DATA/f"worldgen/structure/{SITE}.json",{"type":"minecraft:jigsaw","biomes":"#"+NS+"has_structure/venus_underground_base",
         "step":"surface_structures","spawn_overrides":{},"terrain_adaptation":"none","start_pool":NS+SITE,
         "size":1,"start_height":{"absolute":-14},"project_start_to_heightmap":"WORLD_SURFACE_WG",
         "max_distance_from_center":56,"use_expansion_hack":False})
    dump(DATA/f"worldgen/structure_set/{SITE}.json",{"structures":[{"structure":NS+SITE,"weight":1}],
         "placement":{"type":"minecraft:random_spread","spacing":32,"separation":14,"salt":81123426,
                      "exclusion_zone":{"other_set":NS+"venus_underground_base","chunk_count":3}}})
    dump(DATA/f"worldgen/template_pool/{SITE}.json",{"name":NS+SITE,"fallback":"minecraft:empty","elements":[{
        "weight":1,"element":{"element_type":"minecraft:single_pool_element","location":NS+SITE,
                            "processors":"minecraft:empty","projection":"rigid"}}]})

INK="#160f22"
PLUM="#302037"
SLATE="#523349"
OXIDE="#864044"
COPPER="#b36243"
SIENNA="#de8947"
GOLD="#ffbe57"
CREAM="#ffeda3"
DEEP="#153345"
SEA="#176264"
JADE="#30a98e"
ICE="#86f5bf"
PEARL="#e0ffed"
VIOLET="#6a3e81"
PINK="#e574bb"
MAUVE="#a25198"
LILAC="#ffcbf2"
MINT=[DEEP,SEA,JADE,ICE,PEARL]
FIRE=[OXIDE,COPPER,SIENNA,GOLD,CREAM]
MAGIC=[PLUM,VIOLET,MAUVE,PINK,LILAC]
def art():
    sprites=[]
    def save(img,folder,name):
        img.save(ASSETS/f"textures/{folder}/venus_{name}.png")
        sprites.append(img)
    def diamond(d,cx,cy,r,col):
        d.polygon([(cx-r,cy),(cx,cy-r),(cx+r,cy),(cx,cy+r)],col)
    def iris(d,cx,cy,r,colors):
        for i,c in enumerate((INK,colors[2],colors[0],colors[1])):
            diamond(d,cx,cy,r-i,c)
        for i,c in enumerate((INK,colors[3],colors[4])):
            diamond(d,cx,cy,r//2-i,c)
        d.line((cx,cy-r//3,cx,cy+r//3),INK)
        d.point((cx-1,cy-2),colors[4])

    def block(key,stage=0):
        img=Image.new("RGB",(32,32),INK)
        d=ImageDraw.Draw(img)
        rng=random.Random(511)
        def bevel(box,body,high,low):
            x,y,X,Y=box
            d.rectangle(box,body)
            d.line((x,Y,x,y,X,y),high)
            d.line((x,Y,X,Y,X,y),low)
        def bolts():
            for x in (3,26):
                for y in (3,26):
                    bevel((x,y,x+2,y+2),SIENNA,CREAM,OXIDE)
        if key=="fireclay":
            for row in range(4):
                for x in range(-8*(row%2),32,16):
                    y=row*8
                    bevel((x,y,x+14,y+6),rng.choice([SLATE,OXIDE]),COPPER,PLUM)
                    for _ in range(7):
                        px=x+rng.randint(1,12)
                        py=y+rng.randint(1,5)
                        d.line((px,py,px+1,py),rng.choice([OXIDE,SLATE,COPPER]))
                    d.point((x+1,y+1),SIENNA)
        elif key=="flue":
            bevel((1,1,30,30),SLATE,COPPER,PLUM)
            for x in (4,11,18,25):
                bevel((x-1,3,x+3,28),INK,PLUM,SIENNA)
                d.line((x+1,5,x+1,26),GOLD)
                d.line((x+1,10,x+1,21),CREAM)
            for y in (4,24):
                bevel((1,y,30,y+3),OXIDE,SIENNA,PLUM)
                d.line((2,y+1,29,y+1),COPPER)
            bolts()
        elif key=="glaze_inlay":
            bevel((0,0,31,31),SEA,JADE,DEEP)
            for x in (0,31):
                for y in (0,31):
                    for r,c in [(14,DEEP),(12,SIENNA),(11,OXIDE),(9,INK),(7,JADE),(4,ICE)]:
                        diamond(d,x,y,r,c)
            for r,c in [(15,INK),(14,GOLD),(13,COPPER),(12,DEEP),(9,JADE),(8,SEA),(5,INK),(3,ICE),(1,PEARL)]:
                diamond(d,15,15,r,c)
        elif key=="glaze_kiln":
            colors=([PLUM,SLATE,OXIDE,COPPER,SIENNA],FIRE,[COPPER,SIENNA,GOLD,CREAM,PEARL],MINT)[stage]
            bevel((1,1,30,30),SLATE,SIENNA,PLUM)
            bevel((3,3,28,28),PLUM,COPPER,INK)
            for i,c in enumerate([COPPER,SIENNA,OXIDE,INK,colors[0],colors[1]]):
                d.rounded_rectangle((5+i,5+i,26-i,22-i),radius=8-i,fill=c)
            d.rectangle((9,16,22,21),colors[0])
            for x in range(10,23,2):
                y=13+rng.randrange(2,6)
                d.rectangle((x,y-3,x+1,20),colors[2])
                d.rectangle((x,y,x+1,20),colors[3])
            for x in (8,13,18,23):
                d.rectangle((x,12,x+1,21),INK)
                d.point((x,12),SIENNA)
            for j in range(3):
                d.rectangle((7+j*6,24,11+j*6,26),colors[3] if stage>j else INK)
            bolts()
        else:
            colors={"amber_altar":FIRE,"jade_altar":MINT,"vigil_altar":MAGIC,"iris_lamp":FIRE}[key]
            bevel((1,1,30,30),colors[0],SIENNA,PLUM)
            for r,c in [(14,INK),(13,COPPER),(12,colors[1]),(11,colors[3]),(10,colors[2])]:
                d.ellipse((15-r,15-r,16+r,16+r),fill=c)
            for x in (3,27):
                for y in (3,27): diamond(d,x,y,2,colors[3])
            if key=="iris_lamp":
                for r,c in [(10,GOLD),(8,CREAM),(6,PEARL),(3,CREAM)]:
                    diamond(d,15,15,r,c)
                for x in (4,25):
                    d.rectangle((x,10,x+2,21),PLUM)
            else:
                iris(d,15,15,11,colors)
                if key=="vigil_altar":
                    diamond(d,15,4,3,GOLD)
                    diamond(d,15,27,3,ICE)
        save(img,"block",key+("_"+str(stage) if key=="glaze_kiln" else ""))
    for key in BLOCKS | ALTARS:
        for stage in range(4 if key=="glaze_kiln" else 1):
            block(key,stage)
    for key in ITEMS:
        img=Image.new("RGBA",(32,32))
        d=ImageDraw.Draw(img)
        if key=="well_probe":
            for i,c in enumerate((INK,COPPER,CREAM,OXIDE,INK,SEA,DEEP)):
                d.ellipse((3+i,5+i,28-i,30-i),c)
            d.rectangle((12,1,19,6),INK)
            d.rectangle((13,2,18,5),SIENNA)
            d.rectangle((15,3,16,4),PLUM)
            for p in [(15,9),(23,17),(15,25),(8,17)]: diamond(d,*p,1,GOLD)
            d.polygon([(11,23),(13,15),(21,11),(18,19)],ICE)
            d.polygon([(11,23),(13,15),(18,19)],SIENNA)
            diamond(d,15,17,2,CREAM)
        elif key=="frit":
            for x,y in [(10,15),(14,12),(21,15),(15,17),(9,19),(22,19)]:
                for r,c in [(5,INK),(4,OXIDE),(3,SIENNA),(2,GOLD)]:
                    diamond(d,x,y,r,c)
                d.point((x-1,y-2),CREAM)
            for i,c in enumerate((INK,COPPER,SLATE,PLUM)):
                d.polygon([(2+i,18+i),(29-i,18+i),(23-i,28-i),(8+i,28-i)],c)
            d.rectangle((4,19,27,20),GOLD)
            diamond(d,15,23,3,SIENNA)
            diamond(d,15,23,2,ICE)
        else:
            colors=MINT if key=="echo_glass" else MAGIC
            for i,c in enumerate((INK,colors[2],colors[0],colors[1])):
                d.polygon([(6+i,23-i),(5+i,12),(19,2+i),(26-i,8+i),(24-i,21-i),(12,29-i)],c)
            d.polygon([(6,12),(19,3),(12,14),(9,23)],colors[3])
            d.polygon([(19,3),(25,9),(19,16)],colors[2])
            d.line((10,20,20,11,22,18,14,25),colors[4],2)
            if key=="hushed_cinder":
                iris(d,16,16,8,FIRE)
                for x,y in ((3,6),(10,4),(28,22),(6,28)): diamond(d,x,y,1,PINK)
            else:
                for x,y in ((7,9),(22,21)): diamond(d,x,y,2,PEARL)
        save(img,"item",key)
    for key in MOBS:
        oracle=key=="ash_oracle"
        colors=MAGIC if oracle else FIRE
        trim=MINT if oracle else MAGIC
        img=Image.new("RGBA",(128,128))
        d=ImageDraw.Draw(img)
        def face(x,y,w,h,part,side):
            # 32 texels per block. Never bleed bevels through adjacent UV islands.
            x,y,w,h=x*2,y*2,w*2,h*2
            tile=Image.new("RGB",(w,h),INK)
            brush=ImageDraw.Draw(tile)
            X,Y=w-1,h-1
            u,v=w//2,h//2
            brush.rectangle((0,0,X,Y),colors[0],outline=INK)
            brush.line((1,Y-1,1,1,X-1,1),colors[2])
            brush.line((2,Y-1,X-1,Y-1,X-1,2),PLUM)
            if part in ("core","mask"):
                for row in range(3,h-2,4):
                    brush.line((2,row,u,row+2,X-2,row),colors[1],2)
                    brush.point((u,row+1),colors[2])
                if part=="mask" and side==1:
                    iris(brush,u-1,v-1,6,trim)
                elif part=="core" and side in (0,2,3):
                    iris(brush,u-1,v-1,7,trim)
                    for i in (2,X-3):
                        brush.rectangle((i,2,i+1,4),GOLD)
                        brush.rectangle((i,Y-4,i+1,Y-2),COPPER)
                else:
                    diamond(brush,u-1,v-1,min(u,v)-3,trim[0])
                    diamond(brush,u-1,v-1,2,trim[2])
            elif part=="limb":
                brush.line((u,2,u,Y-2),trim[1],2)
                for t in (4,7,14):
                    brush.line((1,t-1,u,t+1,X-1,t-1),colors[3])
                brush.rectangle((1,Y-3,X-1,Y-1),trim[2])
                brush.line((2,Y-3,X-2,Y-3),trim[4])
            elif part=="thorn":
                for t in range(1,h-1):
                    brush.line((1,t,X-1,t),trim[max(0,4-t//4)])
                brush.line((0,4,X,4),GOLD)
            else:
                for t in range(2,h-1,4):
                    brush.line((1,t-1,u,t+1,X-1,t-1),trim[2],2)
                    brush.point((1,t-1),trim[4])
            img.paste(tile,(x,y))
        for part,x,y,w,h,z in [("core",0,0,10,10,8),("mask",0,18,6,6,6),
                               ("limb",24,18,4,12,4),("thorn",36,0,2,10,2),("fin",40,18,2,9,6)]:
            face(x+z,y,w,z,part,4)
            face(x+z+w,y,w,z,part,5)
            for side,width in enumerate((z,w,z,w)):
                face(x,y+z,width,h,part,side)
                x+=width
        img=img.crop((0,0,128,128))
        save(img,"entity",key)
    sheet=Image.new("RGB",(768,640),"#141119")
    for n,img in enumerate(sprites[:15]):
        patch=img.convert("RGBA").resize((130,130),Image.Resampling.NEAREST)
        sheet.paste(patch,(13+152*(n%5),13+152*(n//5)),patch)
    for n,img in enumerate(sprites[15:]):
        patch=img.crop((0,0,112,68)).resize((280,170),Image.Resampling.NEAREST)
        sheet.paste(patch,(52+384*n,464),patch)
    path=ROOT/"docs/validation/frontier-p1/venus.png"
    path.parent.mkdir(parents=True,exist_ok=True)
    sheet.save(path)

def cutaway(palette,blocks):
    """Render the y=0..3 cutaway directly from template entries, without launching a client."""
    from functools import lru_cache
    from PIL import ImageFont
    if not Path("C:/Windows/Fonts/msyh.ttc").exists():
        return
    page=Image.new("RGB",(1800,1232),"#16121e")
    d=ImageDraw.Draw(page)
    def text(x,y,label,size,color,bold=False,anchor="lt"):
        font=ImageFont.truetype("C:/Windows/Fonts/msyh"+("bd" if bold else "")+".ttc",size)
        d.text((x,y),label,fill=color,font=font,anchor=anchor)
    visible={}
    for p,idx in blocks.items():
        x,y,z=p
        key=palette[idx]["Name"][1].split(":")[1]
        if key in ("air","ladder") or y>3: continue
        visible[p]=key
    @lru_cache(None)
    def face(key,side):
        if key=="venus_glaze_kiln": key+="_0"
        if key in ("orange_bed","barrel"):
            tex=Image.new("RGB",(32,32),OXIDE if key=="barrel" else SIENNA)
            art=ImageDraw.Draw(tex)
            art.rectangle((0,0,31,31),outline=INK,width=3)
            if key=="orange_bed": art.rectangle((4,4,27,12),CREAM)
            else:
                for y in (6,23): art.rectangle((2,y,29,y+2),SLATE)
        else:
            tex=Image.open(ASSETS/f"textures/block/{key}.png").convert("RGB").resize((32,32),Image.Resampling.NEAREST)
        shade=(1,.60,.82)[side]
        tex=tex.point(lambda v:int(v*shade)).convert("RGBA")
        if side==0:
            return tex.transform((40,20),Image.Transform.AFFINE,(.8,1.6,-16,-.8,1.6,16))
        return tex.transform((20,31),Image.Transform.AFFINE,
                   (1.6,0,0,.8,1.6,-16) if side==1 else (1.6,0,0,-.8,1.6,0))
    def xy(x,y,z): return 900+(x-z)*20,587+(x+z-24)*10-y*20
    for x,y,z in sorted(visible,key=lambda p:(sum(p),p[1])):
        k=visible[x,y,z]
        X,Y=xy(x,y,z)
        for s,n,xx,yy in [(1,(x+1,y,z),X,Y+10),(2,(x,y,z+1),X-20,Y+10),(0,(x,y+1,z),X-20,Y)]:
            if n not in visible:
                im=face(k,s)
                page.paste(im,(xx,yy),im)
    text(66,42,"琉璃圣城",49,CREAM,True)
    text(68,108,"金星  /  地下领地     ·     57 × 19 × 57",23,"#c89784")
    text(1734,48,"CITY OF ECHO GLASS",29,ICE,True,"rt")
    text(1734,99,"结构模板剖面    ·    隐去穹顶、梯井与生物",22,"#ac97be",False,"rt")
    def pin(x,y,z,ax,ay,title,subtitle,col,right=False):
        X,Y=xy(x,y,z)
        d.line((X,Y+9,X,ay,ax,ay),col,2)
        d.ellipse((X-6,Y+3,X+6,Y+15),fill=col,outline=INK,width=2)
        anchor="rt" if right else "lt"
        text(ax,ay-53,title,32,col,True,anchor)
        text(ax,ay+15,subtitle,21,"#d2c6d9",False,anchor)
    pin(-11,2,12,64,230,"采光誓殿","声纹琉璃  ·  夜视祝福",GOLD)
    pin(12,2,-11,1736,230,"双誓圣坛","烬眼谕灵  ·  鸣骸爬兽",PINK,True)
    pin(12,1,34,64,982,"南侧居廊","居民贸易  ·  地下储藏",SIENNA)
    pin(35,2,12,1736,982,"镍环誓殿","声纹琉璃  ·  抗性祝福",ICE,True)
    d.line((66,1080,1734,1080),"#4b3149",2)
    for n,(key,label,sub) in enumerate([("frit","熔釉料","以凭证或星球作物交易"),("echo_glass","声纹琉璃","中央窑厅烧制"),
                                       ("hushed_cinder","息烬","向本派见证者献礼"),("well_probe","深井探针","寻找附近已加载的井室")]):
        x=68+n*430
        im=Image.open(ASSETS/f"textures/item/venus_{key}.png").resize((84,84),Image.Resampling.NEAREST)
        page.paste(im,(x,1113),im)
        text(x+104,1120,label,27,CREAM,True)
        text(x+104,1165,sub,21,"#bda9c4")
    page.save(ROOT/"docs/validation/frontier-p1/venus-city.png")

if __name__=="__main__":
    data()
    art()
    hall()
