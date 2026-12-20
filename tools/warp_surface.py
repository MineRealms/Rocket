"""Generate IA's original warp plant sprites. Run from the repository root with Pillow."""
from PIL import Image, ImageDraw
from pathlib import Path
from random import Random
import json

ROOT = Path("common/src/main/resources/assets/immersiveastra")
def save(name, obj):
    name.parent.mkdir(exist_ok=True, parents=True)
    name.write_text(json.dumps(obj,indent=2)+"\n",encoding="utf8")
def sprite(name,im):
    dest=ROOT/"textures"/(name+".png")
    dest.parent.mkdir(exist_ok=True,parents=True)
    rng=Random(name)
    for x in range(im.width):
        for y in range(im.height):
            r,g,b,a=im.getpixel((x,y))
            n=rng.randrange(-5,5)
            if a: im.putpixel((x,y),(*(max(0,min(255,c+n)) for c in (r,g,b)),a))
    im.save(dest)
def panel(x,y,r,b,c):
    d.rectangle((x,y,r,b),"#202938")
    d.rectangle((x+1,y+1,r-1,b-1),c)
    d.line((x+1,b-1,x+1,y+1,r-1,y+1),"#d2e0e6")
    d.line((x+1,b-1,r-1,b-1,r-1,y+1),"#435364")
def ring(cx,cy,r,fill):
    d.regular_polygon((cx,cy,r),8,22.5,fill=fill,outline="#172438")
white="#a7b5bf"
cyan="#70edff"
gold="#cd8244"
dark="#34465b"
blocks=["warp_pillar","warp_node","warp_cooler","warp_coil"]
for key in blocks+["warp_controller"]:
    im=Image.new("RGBA",(32,32));d=ImageDraw.Draw(im)
    panel(0,0,31,31,white)
    panel(3,3,28,28,dark)
    if key=="warp_pillar":
        for x in [4,12,20]:
            panel(x,2,x+7,29,white)
            d.line((x+4,4,x+4,27),dark,2)
            d.line((x+4,8,x+4,23),cyan)
        for y in [5,24]: d.rectangle((2,y,29,y+1),dark)
    elif key=="warp_cooler":
        for y in range(5,26,3):
            d.line((5,y,26,y),"#101825",2)
            d.line((6,y+1,25,y+1),"#85929a")
        for x in [8,22]:d.line((x,5,x,26),gold,2)
    elif key=="warp_coil":
        for y in range(5,27,3):
            d.line((4,y,27,y),gold,2)
            d.line((4,y,27,y),"#f7b976")
        for x in [7,20]:panel(x,2,x+4,29,white)
    else:
        for r,c in zip([13,11,9,7,5],[white,gold,dark,cyan,"#25607a"]):ring(16,16,r,c)
        if key=="warp_controller":
            d.rectangle((6,9,25,22),"#112131")
            for x,n in enumerate([6,9,7,10]):d.rectangle((9+x*4,20-n,10+x*4,20),cyan)
        else: d.rectangle((14,14,17,17),"#fcffff")
    for x in [2,29]:
        for y in [2,29]:d.point((x,y),"#293141")
    sprite("block/"+key,im)
    if key in blocks:
        save(ROOT/f"models/block/{key}.json",{"parent":"minecraft:block/cube_all","textures":{"all":"immersiveastra:block/"+key}})
        save(ROOT/f"models/item/{key}.json",{"parent":"immersiveastra:block/"+key})
        save(ROOT/f"blockstates/{key}.json",{"variants":{"":{"model":"immersiveastra:block/"+key}}})
seals=["field_seal_"+n for n in ["thaumcraft","astralsorcery","botania","pollution","gtca","gtnn"]]
for i,key in enumerate(["phase_substrate","magnetic_shield_pack","phase_cartridge","raw_field_core"]+seals):
    im=Image.new("RGBA",(32,32));d=ImageDraw.Draw(im)
    if i==0:
        for y in (12,8,4):
            panel(3,y,28,y+14,dark)
            for x in range(6,26,4):d.line((x,y+3,x,y+10,x+2,y+12),gold,2)
    if i==1:
        panel(4,5,27,26,white)
        panel(7,8,24,23,dark)
        for x in [9,15,21]:d.line((x,10,x,21),cyan,2)
        d.rectangle((3,13,28,17),"#7c8a9d")
    if i==2:
        panel(8,3,23,28,dark)
        for x in [10,15,20]:d.rectangle((x,8,x+2,22),cyan)
        for y in (3,22):
            panel(6,y,25,y+6,white)
            d.line((10,y+3,21,y+3),gold,2)
    if i>=3:
        c=[cyan,"#d08ff2","#91beff","#71e798","#da78a4","#ffad43","#ec7352"][i-3]
        for r,v in zip([15,13,11,9,7],[dark,white,dark,gold,c]):ring(16,16,r,v)
        if i>3:
            d.regular_polygon((16,16,5),i-1,fill=dark)
            for k in range(i-4):d.point((12+2*k,4),c)
        else:d.rectangle((14,14,17,17),"white")
    sprite("item/"+key,im)
    save(ROOT/f"models/item/{key}.json",{"parent":"minecraft:item/generated","textures":{"layer0":"immersiveastra:item/"+key}})
for i,(name,color) in enumerate([("porcelain","#c3cdd3"),("basalt","#394956"),("inductor","#c77c43"),("plasma","#8df4ff")]):
    im=Image.new("RGBA",(64,64),color);d=ImageDraw.Draw(im)
    if i<3:
        for y in range(0,64,16 if i<2 else 4):
            d.line((0,y,63,y),["#96a6b1","#202e39","#8d4e2a"][i])
            d.line((0,y+1,63,y+1),["#e4edf3","#55677a","#f0b375"][i])
        if i<2:
            for x in (0,31,63):
                d.line((x,0,x,63),"#73818d" if not i else "#172533")
                for y in (3,13,35,45):d.point((x+2,y),dark)
    sprite("entity/warp/"+name,im)
for name,color in (("sheath",(64,208,255,48)),("core",(224,255,255,255))):
    sprite("entity/warp/"+name,Image.new("RGBA",(16,16),color))

for tier,accent,light in [('iv','#c58e4e','#63ebff'),('luv','#808ccc','#acfdff')]:
    im=Image.new('RGBA',(128,128))
    d=ImageDraw.Draw(im)
    for i,c in enumerate((white,dark,accent,light)):
        y=i*32
        d.rectangle((0,y,127,y+31),c)
        if i==3:
            for x in range(0,128,4):d.line((x,y,x,y+31),'#e1ffff')
            continue
        for x in range(0,128,16):
            d.line((x,y,x,y+31),'#5f6a76')
            d.line((x+1,y,x+1,y+31),'#9aabb4')
            for off in (2,12,18,28):
                d.point((x+3,y+off),'#2f414b')
                d.point((x+13,y+off),'#2f414b')
        for off in (0,15,16,31):
            d.line((0,y+off,127,y+off),'#46515b')
    im.save(Path('armory/common/src/main/resources/assets/mrarmory/textures/entity/optics')/('deck_'+tier+'.png'))
