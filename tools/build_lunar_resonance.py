"""Rebuild the lunar resonance hall, 32-pixel inlays and chime. Requires Pillow."""
import json
import random
from pathlib import Path
from PIL import Image, ImageDraw
from build_lunar_ruins import Template, register, DENSE, PANEL, GLYPH, MIRROR, AIR

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "forge-1.20.1-47.4.29-mdk/src/main/resources"
DATA, ART = (RES / folder / "immersiveastra" for folder in ("data", "assets"))
PARTS = ROOT / ".local-cache/p1/luna"
NS = "immersiveastra:"
HALL = "lunar_resonance_hall"
BELL, INLAY, WAVE = "lunar_chime", "lunar_harmonic_inlay", "lunar_glasswave"
FORK, HEART = "lunar_tuning_fork", "lunar_sounding_table"


CITY, LAB = "lunar_ancient_city", "lunar_alien_laboratory"
TOWER, MAP, SCAN = "lunar_district_relay", "lunar_city_atlas", "lunar_xenobotany_bench"


def dump(path, content):
    path.parent.mkdir(exist_ok=True, parents=True)
    path.write_text(json.dumps(content, ensure_ascii=False, indent=2)+"\n", encoding="utf8")


def messages():
    lines = {
        "block.immersiveastra."+HEART: ("月髓合鸣台", "Lunar Sounding Table"),
        "block.immersiveastra."+FORK: ("月髓音叉", "Lunar Tuning Fork"),
        "block.immersiveastra."+BELL: ("月髓风铃", "Lunar Chime"),
        "block.immersiveastra."+INLAY: ("叠音嵌砖", "Harmonic Inlay"),
        "block.immersiveastra."+WAVE: ("月浪琉璃砖", "Moonwave Glass Tile"),
        "site.immersiveastra."+HALL: ("月髓鸣廊", "Lunar Resonance Hall"),
        "field.immersiveastra.notes."+HALL: (
            "月壤吞没了声音，月岩却能传递震动。工匠把四支音叉嵌入同一圈石梁，拨动其中一支，左右两支也会翻相。村民的回声哨可以隔离余振。",
            "The dust fell silent, but the stone carried a pulse. Four forks share one ring. A strike flips both neighbours. A village echo whistle isolates a single fork."),
        "field.immersiveastra.hint."+HALL: (
            "先调亮廊内四支音叉，再空手启动合鸣台。", "Light all four forks, then activate the table with an empty hand."),
        "progress": ("已亮 %s/4。拨动音叉会切换自身和相邻两支，正对面保持不变。", "%s/4 lit. A strike flips this fork and its two neighbours, leaving the opposite fork alone."),
        "solo": ("已亮 %s/4。回声哨隔离了相邻音叉。", "%s/4 lit. The whistle isolated this fork."),
        "broken": ("合鸣回路不完整，请确认四支音叉与中央合鸣台都在。", "Broken circuit. Check the table and all four forks."),
        "ready": ("四音齐备。空手右击中央合鸣台。", "Four voices aligned. Use the centre table with an empty hand."),
        "record": ("合鸣完成，持行星调查手册右击中央合鸣台抄录。", "Hall tuned. Use your field journal on the table to record it."),
        "complete": ("合鸣台送出四只风铃和一枚鸣月碎晶。用手册记录合鸣。", "Four chimes and one singing shard released. Record the chord in your field journal."),
        "tone": ("风铃音阶 %s/4。空手潜行右击换音，红石通电时鸣响。", "Chime %s/4. Sneak-use with an empty hand to tune. A redstone pulse plays it.")
    }
    lines.update({
        "block.immersiveastra."+TOWER: ("月都街区信标", "Moon City District Relay"),
        "block.immersiveastra."+MAP: ("月都市图台", "Moon City Atlas"),
        "block.immersiveastra."+SCAN: ("月面异植分析台", "Lunar Xenobotany Bench"),
        "site.immersiveastra."+CITY: ("弦月古都", "Crescent Metropolis"),
        "field.immersiveastra.notes."+CITY: (
            "中庭地砖上的四条金线分别延伸到育苗院、铸镜坊、居所与星录库。街区的信标已经重新连通，空中的步道上仍留有补缝机留下的划痕。",
            "Gold lines cross the plaza and lead to the nursery, mirror works, homes and star stacks. The four district relays are online again."),
        "field.immersiveastra.hint."+CITY: ("沿四条对角金线点亮四个街区的信标，再启动市图台。", "Light a relay in each district along the gold diagonals. Then use the atlas."),
        "site.immersiveastra."+LAB: ("月面异星研究所", "Lunar Alien Laboratory"),
        "field.immersiveastra.notes."+LAB: (
            "种质舱的记录显示，灰芽根和银绒苔曾由同一批样本培育。银绒苔依附于细根，储存的水分帮助灰芽根度过漫长月夜。",
            "Dustroot and silvermoss shared a culture bed. Moss filaments clung to the roots and stored moisture through the long lunar night."),
        "field.immersiveastra.hint."+LAB: ("用异植分析台依次分析灰芽根和银绒苔。", "Analyse dustroot, then silvermoss, at the xenobotany bench."),
        "relay": ("街区信标接通。四区全部亮起后，返回中庭市图台。", "Relay online. When all four glow, return to the central atlas."),
        "district": ("已接通 %s/4。沿地面金线进入街区，逐个点亮信标。", "%s/4 online. Follow the inlaid diagonals and activate each relay."),
        "city_ready": ("市图已复原，可用手册记录。", "Atlas restored. Use your journal to record it."),
        "root": ("第一份样本需要灰芽根。查看两侧的培育床。", "First sample required. Find dustroot in a culture bed."),
        "moss": ("根系扫描完毕，下一份样本需要银绒苔。", "Roots scanned. Supply silvermoss next."),
        "studied": ("异植分析完毕，可用手册记录。", "Analysis complete. Use your journal to record it.")
    })
    for n, lang in enumerate(["zh_cn", "en_us"]):
        dump(PARTS / f"{lang}.json", {k if "." in k else "lunar_resonance.immersiveastra."+k: v[n] for k,v in lines.items()})
    dump(PARTS / "pickaxe.json", [NS+k for k in [BELL, INLAY, WAVE, FORK, HEART, TOWER, MAP, SCAN]])


def face(name, on=False):
    # Bluish anorthosite with inlaid warm metal, stepped cyan cathodoluminescent glass.
    image = Image.new("RGB", (32,32))
    draw = ImageDraw.Draw(image)
    ink, rim, slab, bevel = "#191f33", "#394459", "#677185", "#a8b4c5"
    bronze, gold, glint = "#73503d", "#c99254", "#ffe4a5"
    dark, light, core = ("#266079", "#56cddd", "#e1ffff") if on else ("#243344", "#46596f", "#8997ac")
    def line(points, color, width=1):
        draw.line(points, color, width)
    def rect(m, c):
        draw.rectangle((m,m,31-m,31-m), fill=c)
    def diamond(r,c):
        draw.polygon([(15-r,15),(15,15-r),(16,15-r),(16+r,15),(16+r,16),(16,16+r),(15,16+r),(15-r,16)], c)
    for k,col in enumerate((ink,bevel,slab,rim,ink)): rect(k,col)
    line([(1,30),(30,30),(30,1)],rim)
    for x in (2,27):
        for y in (2,27):
            draw.rectangle((x,y,x+2,y+2),bronze)
            draw.rectangle((x,y,x+1,y+1),gold)
            draw.point((x,y),glint)
    if name == INLAY:
        for r,c in ((14,rim),(12,bevel),(11,slab),(10,rim),(9,ink),(7,bronze),(6,gold),(5,ink),(3,slab),(2,bevel)):
            diamond(r,c)
        for i,c in enumerate((bronze,gold,glint,bronze)):
            for a,b in [(0,7),(24,31)]:
                line([(14+i,a),(14+i,b)],c)
                line([(a,14+i),(b,14+i)],c)
    elif name == WAVE:
        rect(3,"#274557")
        for y in (6,14,22):
            for x in range(4,28):
                amp = abs(5-((x-4)%12))
                yy = y + amp - 2
                line([(x,yy),(x,yy+3)],"#38829c")
                line([(x,yy),(x,yy+1)],"#7bd2e1")
                if amp<3: draw.point((x,yy),"#defaff")
        for x,y in [(9,11),(21,11),(9,19),(21,19)]:
            line([(x,y-1),(x,y+1)],glint)
            line([(x-1,y),(x+1,y)],glint)
    elif name == BELL:
        rect(2,bronze)
        for x in range(3,30):
            c = ["#557688","#3b5168","#8aaabb","#56697d"][x%4]
            line([(x,3),(x,28)],c)
        for y in (4,23):
            for i,c in enumerate((ink,gold,glint,bronze,ink)):
                line([(2,y+i),(29,y+i)],c)
        diamond(8,ink)
        diamond(7,gold)
        diamond(6,bronze)
        diamond(5,"#32718b")
        diamond(3,"#76d9ea")
        diamond(2,"#e6ffff")
    elif name == FORK:
        for line_x in (5,23):
            for n,c in enumerate((bronze,gold,glint,bronze)):
                line([(line_x+n,8),(line_x+n,14)],c)
                line([(line_x+n,19),(line_x+n,23)],dark)
        for width,c in [(5,dark),(3,light),(1,core)]:
            line([(11,6),(11,16),(15,20),(16,20),(20,16),(20,6)],c,width)
            line([(15,19),(15,25)],c,width)
            line([(16,19),(16,25)],c,width)
        if on:
            for x in (5,23): draw.rectangle((x,16,x+3,17),core)
    elif name == HEART:
        for d,c in ((12,bronze),(11,gold),(10,glint),(9,bronze),(8,rim),(7,ink)):
            draw.ellipse((15-d,15-d,16+d,16+d),c)
        for a,b in [(2,10),(21,29)]:
            for i,c in enumerate((dark,light,core,dark)):
                line([(14+i,a),(14+i,b)],c)
                line([(a,14+i),(b,14+i)],c)
        diamond(5,light)
        diamond(3,core)
        if not on: diamond(2,ink)
    elif name == TOWER:
        for y in (6,12,18):
            for n,c in enumerate((bronze,gold,glint)):
                line([(6,y+5+n),(15,y+n),(16,y+n),(25,y+5+n)],c)
        line([(15,12),(15,26)],light,4)
        line([(15,12),(15,26)],core,2)
    elif name == MAP:
        diamond(13,gold)
        diamond(11,ink)
        for p,q in [((8,8),(23,23)),((8,23),(23,8))]:
            line([p,q],light,2)
            for x,y in (p,q):
                draw.rectangle((x-2,y-2,x+2,y+2),bronze)
                draw.rectangle((x-1,y-1,x+1,y+1),glint if on else gold)
        diamond(5,core)
        diamond(3,dark)
    elif name == SCAN:
        for x in range(6,26,4):
            line([(x,6),(x,25)],rim)
            line([(6,x),(25,x)],rim)
        for i,col in enumerate((gold,core)):
            for y in range(6,26):
                offset = abs((y-6)%12-6)*2-6
                x = 15 + (offset if i else -offset)
                if not i and y%3==0: line([(15-offset,y),(15+offset,y)],dark)
                line([(x,y),(x+2,y)],col)
    rng = random.Random(name)
    for y in range(32):
        for x in range(32):
            n = rng.randrange(-6,7) + (2 if x+y<32 else -3)
            image.putpixel((x,y),tuple(max(0,min(255,c+n)) for c in image.getpixel((x,y))))
    image.save(ART/"textures/block"/(name+("_on" if on else "")+".png"))
    return image


def bell_model(texture):
    # A standing bronze frame with three tuned bars of unequal lengths.
    parts = []
    def part(x,y,z,u,v,w):
        parts.append({"from":[x,y,z],"to":[u,v,w],"faces":{
            side:{"texture":"#chime","uv":[0,0,16,16]} for side in ["east","north","south","west","up","down"]}})
    part(1,0,2,15,2,14)
    part(1,2,7,3,14,9)
    part(13,2,7,15,14,9)
    part(1,14,5,15,16,11)
    for x,y in [(4,6),(7,3),(10,5)]:
        part(x,12,7,x+1,14,8)
        part(x,y,7,x+2,12,9)
    return {"parent":"minecraft:block/block","textures":{"particle":texture,"chime":texture},"elements":parts}


def assets():
    sheet = Image.new("RGB",(13*32,32))
    i = 0
    for name in [INLAY,WAVE,BELL,FORK,HEART,TOWER,MAP,SCAN]:
        fixed = name in [FORK,HEART,TOWER,MAP,SCAN]
        variants = {}
        for on in ([False,True] if fixed else [False]):
            sheet.paste(face(name,on), (32*i,0))
            i += 1
            model = name+("_on" if on else "")
            texture = NS+"block/"+model
            variants["lit="+str(on).lower() if fixed else ""] = {"model":texture}
            dump(ART/f"models/block/{model}.json", bell_model(texture) if name == BELL else
                 {"parent":"minecraft:block/cube_all", "textures":{"all":texture}})
        dump(ART/f"blockstates/{name}.json", {"variants":variants})
        if not fixed:
            dump(ART/f"models/item/{name}.json", {"parent":NS+"block/"+name})
            dump(DATA/f"loot_tables/blocks/{name}.json",{"type":"minecraft:block","pools":[{"rolls":1,
                 "conditions":[{"condition":"minecraft:survives_explosion"}],
                 "entries":[{"type":"minecraft:item","name":NS+name}]}]})
    sheet.resize((1664,128),Image.Resampling.NEAREST).save(PARTS/"inlays.png")


GOLD, GLASS = NS+INLAY, NS+WAVE
COLUMN, LAMP = NS+"fluted_lunar_pillar", NS+"lunar_lightguide"
WINDOW = "minecraft:tinted_glass"


def access(s, x, z, depth, mark):
    """A narrow lined ladder with a landing, open from both sides on the surface."""
    for y in range(1,depth+4):
        s.box(x-2,y,z-1,x+2,y,z+2,PANEL if y%4 else DENSE)
        s.box(x-1,y,z,x+1,y,z+1,AIR)
        if y < 5 or y > depth:
            s.box(x-1,y,z+2,x+1,y,z+2,AIR)
        if y > depth:
            s.box(x-1,y,z-1,x-1,y,z-1,AIR)
            s.box(x+1,y,z-1,x+1,y,z-1,AIR)
        s.set(x,y,z-1,LAMP if y%5 == 0 else GOLD)
        s.set(x,y,z,"minecraft:ladder",facing="south",waterlogged="false")
    for u in (-1,1):
        s.box(x+u,depth,z,x+u,depth,z+2,GOLD)
        s.box(x+2*u,depth+1,z-1,x+2*u,depth+5,z-1,COLUMN)
        s.set(x+2*u,depth+6,z-1,LAMP)
        if mark == CITY:
            for dy in range(5):
                s.set(x+u*(dy+3),depth+7+dy,z-1,GOLD)
                s.set(x+u*(dy+3),depth+8+dy,z-1,GLASS)
        elif mark == HALL:
            s.box(x+2*u,depth+7,z-1,x+2*u,depth+10,z-1,GLASS)
        else:
            s.box(x+2*u,depth+5,z,x+2*u,depth+5,z+3,GLASS)
    s.box(x-2,depth+4,z-1,x+2,depth+4,z-1,GOLD)
    if mark == LAB:
        s.box(x-2,depth+5,z+2,x+2,depth+5,z+2,GOLD)
        s.box(x,depth+6,z,x,depth+8,z,GLASS)
        s.set(x,depth+9,z,LAMP)


def dome(s, side, height):
    n = side // 2
    for x in range(side):
        for z in range(side):
            a,b = sorted([abs(x-n),abs(z-n)])
            top = height - max(0,b-n+4)
            for y in range(top+1):
                kind = AIR
                if y == 0:
                    kind = DENSE if a<=2 or b==n-2 else PANEL
                    if a==3 or b==n-3: kind=GLYPH
                    if a==0 or a==b: kind=GOLD
                    if a and a+1==b: kind=MIRROR
                elif y == top: kind = GLASS if a==b or a==1 else DENSE
                elif b==n:
                    kind = DENSE if y not in (2,5) else GLYPH
                    if a%5==0: kind = LAMP if y==3 else COLUMN
                elif y == top-1 and a==0:
                    kind = LAMP if b%4==0 else GOLD
                s.set(x,y,z,kind)


def city():
    s = Template([47,33,47])
    dome(s,47,16)
    # A ring road with four hanging bridges. Ladders in each quarter reach the upper gallery.
    for x in range(17,30):
        for z in range(17,30):
            a,b = sorted([abs(x-23), abs(z-23)])
            if b in (4,5,6):
                s.set(x,6,z,GLASS if b==4 or a==1 else PANEL)
            if b==6 and a==5:
                s.box(x,1,z,x,5,z,COLUMN)
                s.set(x,3,z,LAMP)
    for district,(sx,sz) in enumerate([(-1,-1),(1,-1),(1,1),(-1,1)]):
        # Four quarters with two entrances, a clear diagonal and a glazed rooftop loft.
        cx,cz = 23+sx*12,23+sz*12
        def place(u,y,v,key,**props): s.set(cx+sx*u,y,cz+sz*v,key,**props)
        def mob(u,y,v,key): s.mob(cx+sx*u,y,cz+sz*v,key)
        trim = (GLASS,MIRROR,NS+"anorthosite_plaster",GLYPH)[district]
        for u in range(-6,8):
            for v in range(-6,8):
                edge = u in (-6,7) or v in (-6,7)
                gate = min(u,v)==-6 and (abs(max(u,v))<=1 or max(u,v)<=-4)
                if edge:
                    for y in range(1,6):
                        if gate and y<=4: continue
                        key = trim if y in (1,4) else DENSE
                        if y in (2,3) and abs(u+v)%5 in (1,2,3): key=WINDOW
                        place(u,y,v,key)
                if abs(u)>1 or abs(v)>1:
                    place(u,6,v,trim if edge else PANEL)
                if abs(u)<=4 and abs(v)<=4:
                    ring = max(abs(u),abs(v))
                    if ring==4 and min(abs(u),abs(v))>=2:
                        for y in range(7,11): place(u,y,v,COLUMN if abs(u)==abs(v) else WINDOW)
                    place(u,11,v,trim if ring==4 else GLASS if ring==2 else PANEL)
        for u in (-3,3):
            for v in (-3,3):
                if u==v==-3: continue
                for y in range(1,6): place(u,y,v,LAMP if y==3 else COLUMN)
        for y in range(1,8):
            place(5,y,4,GLASS if y==4 else PANEL)
            place(4,y,4,"minecraft:ladder",facing="west" if sx>0 else "east",waterlogged="false")
        for i in range(-6,1): place(i,0,i,GOLD)
        place(0,1,0,NS+TOWER,lit="false")
        for u in (-4,4):
            for v in (-2,-1,0,1,2):
                if district==0:
                    place(u,0,v,NS+"cultivated_regolith")
                    place(u,1,v,NS+("dustroot_crop" if u<0 else "silvermoss_crop"),age="7")
                    place(u,4,v,LAMP if v%2==0 else GLASS)
                elif district==1:
                    place(u,1,v,MIRROR)
                    place(u,2,v,NS+"mirror_dial" if v==0 else GLYPH, **({"facing":"north"} if v==0 else {}))
                elif district==2:
                    place(u,1,v,trim)
                    if v==-2: place(u,2,v,GLASS)
                else:
                    for y in range(1,5): place(u,y,v,GLYPH if y%2 else GOLD)
            place(u,7,1,LAMP)
        if district==2:
            for u in (-2,2):
                place(u,1,4,GLYPH)
                place(u,1,5,PANEL)
                place(u,2,5,trim)
        mob(-2,1,1,"seam_mender" if district!=3 else "mirror_sentry")
        mob(0,7,3,"mirror_sentry" if district==1 else "seam_mender")
    for d in (-1,1):
        for a in range(7,19):
            for b in (-1,0,1):
                s.set(23+d*a,6,23+b,PANEL if b==0 else GOLD)
                s.set(23+b,6,23+d*a,PANEL if b==0 else GOLD)
    # Raised arcade curbs flank the central processional roads. Leave gaps at district gates.
    for dx,dz in ((0,1),(0,-1),(1,0),(-1,0)):
        for side in (-1,1):
            for span in (6,14):
                for i in range(5):
                    x,z = 23+dx*(span+i)+dz*side*3,23+dz*(span+i)+dx*side*3
                    s.set(x,1,z,MIRROR if i in (1,3) else GLYPH)
                    if i==2:
                        s.box(x,2,z,x,4,z,COLUMN)
                        s.set(x,3,z,GLASS)
                        s.set(x,5,z,GOLD)
                    elif i in (0,4): s.set(x,2,z,LAMP)
    for u in (-1,1):
        for v in (-1,1):
            # Crumbling perimeter pylons in the four outer corners.
            for a in range(2,7):
                for b in range(1,2+(a*7)%4):
                    s.set(23+u*(21-a),b,23+v*21,GLYPH if b==2 else DENSE)
                    s.set(23+u*21,b,23+v*(21-a),PANEL if b==2 else DENSE)
    s.set(23,1,23,NS+MAP,lit="false")
    for x,z in ((23,20),(23,26),(20,23),(26,23)):
        s.set(x,1,z,GLASS)
        s.set(x,2,z,GLYPH)
    access(s,23,3,20,CITY)
    return s


def hall():
    s = Template([33,44,33])
    dome(s,33,12)
    # Eight short radial partitions form a processional circuit with four side crypts.
    for sx in (-1,1):
        for sz in (-1,1):
            def place(u,y,v,key): s.set(16+sx*u,y,16+sz*v,key)
            for n in range(3,14):
                for y in range(1,7):
                    if n not in (6,7,8) or y>=5:
                        kind = GLYPH if y==2 else GOLD if y==5 else DENSE
                        place(n,y,3,kind)
                        place(3,y,n,kind)
                place(n,7,3,GLASS)
                place(3,7,n,GLASS)
            for u in (5,12):
                for v in (5,12):
                    for y in range(1,9): place(u,y,v,LAMP if y in (3,8) else COLUMN)
            for u in range(7,11):
                for v in range(7,11):
                    place(u,1,v,GLYPH if (u+v)%2 else GOLD)
            s.set(16+sx*7,1,16+sz*7,NS+FORK,lit="true" if sx==sz else "false")
            place(9,2,9,"minecraft:chiseled_stone_bricks")
            place(9,3,9,LAMP)
            if sx==sz: s.mob(16+sx*6,1,16+sz*9,"lunar_ward")
            else: s.mob(16+sx*6,1,16+sz*9,"mirror_sentry")
    for dx,dz in ((0,1),(0,-1),(1,0),(-1,0)):
        for u in (-2,2):
            x,z = 16+dx*7+dz*u,16+dz*7+dx*u
            s.box(x,1,z,x,6,z,COLUMN)
            s.set(x,4,z,GLASS)
        for u in range(-2,3):
            s.set(16+dx*7+dz*u,7,16+dz*7+dx*u,GOLD)

    s.set(16,1,16,NS+HEART,lit="false")
    access(s,16,2,32,HALL)
    return s


def lab():
    s = Template([31,26,31])
    dome(s,31,10)
    # Opposed culture chambers with lit beds and a central aisle.
    for sign in (-1,1):
        for z in range(4,27):
            for y in range(1,8):
                if abs(z-15)<2 and y<5: continue
                key = COLUMN if z%5==0 else WINDOW if 2<=y<=4 else PANEL
                s.set(15+sign*4,y,z,key)
            for n in (7,11):
                x = 15+sign*n
                if 6<=z<=24 and 2<=abs(z-15)<=7:
                    s.set(x,0,z,NS+"cultivated_regolith")
                    s.set(x,1,z,NS+("dustroot_crop" if sign<0 else "silvermoss_crop"),age="7")
                    s.set(x,4,z,LAMP if z%2 else GLASS)
                    if abs(z-15) in (2,7):
                        s.box(x+sign,1,z,x+sign,4,z,COLUMN)
        for off in (5,25):
            for x in (15+sign*7,15+sign*11):
                for y in range(1,7):
                    s.box(x-1,y,off-1,x+1,y,off+1,GLYPH if y in (1,6) else WINDOW)
                    s.set(x,y,off,GLASS if y%2 else MIRROR)
        s.mob(15+sign*9,1,15,"seam_mender")
        s.set(15+sign*9,1,12,NS+"mirror_dial",facing="south")
        for z in range(9,24):
            s.set(15+sign*2,0,z,GLASS)
            if z%4==0:
                s.box(15+sign*2,1,z,15+sign*2,6,z,COLUMN)
                s.set(15+sign*2,4,z,LAMP)
    s.set(15,1,15,NS+SCAN,lit="false",root="false")
    s.mob(15,1,24,"mirror_sentry")
    access(s,15,3,14,LAB)
    return s


def check(s):
    palette = list(s.palette)
    for entity in s.entities:
        x,y,z = entity["blockPos"][1][1]
        for dy in range(2):
            assert palette[s.blocks[x,y+dy,z]][0] == AIR, (x,y,z)
        assert palette[s.blocks[x,y-1,z]][0] != AIR
    # Verify a two-block-high route from the foot of the surface ladder to each instrument.
    nodes = [NS+k for k in (TOWER,MAP,FORK,HEART,SCAN)]
    def block(x,y,z):
        return palette[s.blocks[x,y,z]][0] if (x,y,z) in s.blocks else None
    def neighbours(x,z):
        return [(x+1,z),(x-1,z),(x,z-1),(x,z+1)]
    x,y,z = next((x,y,z) for x,y,z in s.blocks if y==1 and x==s.size[0]//2 and block(x,y,z)=="minecraft:ladder")
    assert all(block(x,n,z)=="minecraft:ladder" for n in range(1,16))
    stack = [(x,z)]
    reachable = set(stack)
    while stack:
        for a,b in neighbours(*stack.pop()):
            if ((a,b) not in reachable and block(a,1,b)==AIR and block(a,2,b)==AIR
                    and block(a,0,b) not in (None,AIR)):
                stack.append((a,b))
                reachable.add((a,b))
    for x,y,z in s.blocks:
        if block(x,y,z) in nodes:
            assert y==1 and any(q in reachable for q in neighbours(x,z)), (x,y,z,block(x,y,z))
    print("Size",s.size, "walkable cells at entry level",len(reachable),"entities",len(s.entities))
    return s


if __name__ == "__main__":
    messages()
    assets()
    register(CITY, check(city()), -20, "minecraft:empty")
    register(HALL, check(hall()), -32, NS+"lunar_masonry")
    register(LAB, check(lab()), -14, "minecraft:empty")
    dump(DATA/f"worldgen/structure_set/{HALL}.json", {
        "structures":[{"structure": NS+k, "weight":w} for k,w in [(CITY,2),(HALL,3),(LAB,3)]],
        "placement":{"type":"minecraft:random_spread", "spacing":24, "separation":12, "salt":18429562,
                     "exclusion_zone":{"other_set":NS+"lunar_mirror_array", "chunk_count":4}}})
