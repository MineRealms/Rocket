"""Draw the MR optical module from scratch. Run with Python 3 + Pillow before armory_lens.py.
The block JSON is the source of box geometry and material labels. Only UVs and sprite paths change.
"""
import json
import math
from pathlib import Path
from random import Random

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1] / "armory/common/src/main/resources/assets/mrarmory"
BLOCK = ROOT / "textures/block"
DETAIL = ROOT / "textures/entity/optics"
SIZE, PAD = 512, 8
# sRGB, smoothness, reflectance/metal, labPBR emission (255 reserved)
PALETTE = {
    "white": ((211, 219, 222), 144, 12, 0),
    "silver": ((151, 169, 181), 168, 230, 0),
    "dark": ((51, 65, 78), 97, 10, 0),
    "black": ((32, 42, 52), 75, 9, 0),
    "teal": ((31, 175, 192), 188, 12, 58),
    "line": ((17, 101, 125), 167, 12, 12),
    "lamp": ((140, 247, 251), 174, 10, 168),
    "blue": ((29, 124, 173), 208, 14, 45),
    "amber": ((248, 162, 48), 128, 12, 46),
    "accent": ((81, 98, 109), 144, 230, 0),
}
INK, EDGE, ICE = (19, 29, 40), (91, 111, 126), (224, 255, 255)
GOLD = (242, 155, 38)


def tint(c, d):
    return tuple(max(0, min(255, k+d)) for k in c)


def panel(key, w, h):
    if key=="silver" and (w,h)==(15,36):
        return panel(key,h,w).transpose(Image.Transpose.ROTATE_90)
    rgb = PALETTE[key][0]
    img = Image.new("RGB", (w, h), rgb)
    d = ImageDraw.Draw(img)
    x, y = w-1, h-1
    if min(w,h) >= 4:
        d.line([(0,y),(0,0),(x,0)], tint(rgb, 21))
        d.line([(x,0),(x,y),(0,y)], tint(rgb, -30))
    if key in ("lamp", "teal", "blue", "line"):
        for j in range(1,h-1):
            d.line((1,j,x-1,j), tint(rgb, int(21*math.sin(math.pi*j/y))-10))
        if min(w,h) >= 4:
            d.line((1,1,x-1,1), ICE if key=="lamp" else tint(rgb,44))
            for i in range(4,w-1,6):
                d.line((i,1,i,y-1),tint(rgb,-33))
        if key=="teal" and h>=3:
            d.rectangle((w//2-1,1,w//2,y-1),fill=(122,246,250))
    elif key=="amber" and w>=8:
        for i in range(4,w,5):
            d.line((i,0,i-3,y),INK,2)
    elif key=="accent" and h>=20 and w>=5:
        d.rectangle((2,1,x-2,y-1),fill=INK)
        d.line((3,2,3,y-3),(77,194,207))
        for j in (5,y-8):
            d.rectangle((1,j,x-1,j+3),fill=EDGE,outline=INK)
    elif key in ("white","silver","dark","black"):
        if min(w,h)>=8:
            d.rectangle((1,1,x-1,y-1),outline=tint(rgb,-19))
        if min(w,h)>=14:
            for u in (3,x-4):
                for v in (3,y-4):
                    d.rectangle((u,v,u+1,v+1),fill=INK)
                    d.point((u,v+1),fill=EDGE)
                    d.point((u,v+2),fill=tint(rgb,24))
        if key=="white" and w==16 and h==50:
            # Powder-coated upright. Recesses, turquoise ID band and a keyed latch.
            d.rectangle((1,8,x-1,11),fill=(26,88,108))
            d.line((1,8,x-1,8), (57,175,186))
            d.rectangle((5,15,10,33),fill=(157,172,182),outline=EDGE)
            for v in range(17,32,3):
                d.line((6,v,9,v),INK)
                d.line((6,v+1,9,v+1),(232,242,248))
            d.line((1,38,x-1,38),EDGE)
            d.rectangle((5,37,10,41),fill=INK)
            d.rectangle((6,38,9,39),fill=GOLD)
        elif key=="white" and w==40:
            d.line((1,6,x-1,6),EDGE)
            for u in range(5,16,3):
                d.line((u,2,u,4),INK)
            # Pixel stencil UV
            d.rectangle((21,1,32,5),fill=(40,62,78))
            for u in (21,24,26,30):
                d.line((u,2,u,3),ICE)
            d.line((22,4,23,4),ICE)
            d.line((27,4,29,4),ICE)
        elif key=="white" and w==64:
            d.rectangle((38,2,61,11),fill=(66,86,103),outline=INK)
            d.rectangle((39,3,60,10),fill=(103,125,138))
            for u in (2,36):
                d.line((u,3,u,10),EDGE)
        elif key in ("silver","black") and 30<=w<=46 and h in (14,15,36):
            d.rectangle((5,2,x-5,y-2),fill=EDGE,outline=INK)
            for u in range(7,x-5,3):
                d.line((u,3,u,y-3),INK)
                d.line((u+1,3,u+1,y-3),(128,147,161))
        elif key=="silver" and w==16 and h==16:
            d.rectangle((4,4,11,11),outline=EDGE)
        elif key=="dark" and h==8 and w>=60:
            for u in range(4,w-6,12):
                d.rectangle((u,2,u+6,5),fill=INK)
                d.line((u,6,u+6,6),EDGE)
                if u in (4, w-12):
                    d.line((u+1,3,u+5,3),GOLD)
        elif w>=60 and h>=60:
            for i in range(10,min(w,h)//2,16):
                d.rectangle((i,i,x-i,y-i),outline=tint(rgb,-16))
            for u in (6,w//2,x-7):
                d.line((u,1,u,6),INK)
                d.line((u,y-1,u,y-6),INK)
    return grain(img,key)


def grain(img,key):
    rng=Random(f"mr:{key}:{img.size}")
    for y in range(img.height):
        brush=rng.randrange(-3,4) if key in ("silver","accent") else 0
        for x in range(img.width):
            img.putpixel((x,y),tint(img.getpixel((x,y)),brush+rng.randrange(-3,4)))
    return img


def maps(sprite,key):
    # Derive shallow bevel normals from each island independently, never across an atlas seam.
    _, gloss, f0, emission=PALETTE[key]
    normal=Image.new("RGBA",sprite.size)
    spec=Image.new("RGBA",sprite.size)
    lum=sprite.convert("L")
    for y in range(sprite.height):
        for x in range(sprite.width):
            dx=lum.getpixel((max(x-1,0),y))-lum.getpixel((min(x+1,sprite.width-1),y))
            dy=lum.getpixel((x,min(y+1,sprite.height-1)))-lum.getpixel((x,max(0,y-1)))
            normal.putpixel((x,y),(128+int(dx*.18),128+int(dy*.18),255,255))
            spec.putpixel((x,y),(gloss,f0,0,emission if lum.getpixel((x,y))>65 else 0))
    return sprite,normal,spec


def pad(target, tile, x, y):
    w,h=tile.size
    for i,u in enumerate((0,0,w-1)):
        for j,v in enumerate((0,0,h-1)):
            width,height=(w if i==1 else 1),(h if j==1 else 1)
            cut=tile.crop((u,v,u+width,v+height))
            target.paste(cut.resize((w if i==1 else PAD,h if j==1 else PAD),Image.Resampling.NEAREST),
                         (x+(-PAD,0,w)[i],y+(-PAD,0,h)[j]))


def block(name="solar_collector", atlas="optics", data=None, paint=panel):
    file=ROOT/f"models/block/{name}.json"
    if data is None:
        data=json.loads(file.read_text())
    sheet=[Image.new(mode,(SIZE,SIZE),c) for mode,c in
           [("RGB",INK),("RGBA",(128,128,255,255)),("RGBA",(0,0,0,0))]]
    islands={}
    for box in data["elements"]:
        x,y,z=(round(b-a,4) for a,b in zip(box["from"],box["to"]))
        for side,face in box["faces"].items():
            du,dv=(x,y) if side in ("north","south") else (z,y) if side in ("west","east") else (x,z)
            key=face["texture"][1:]
            rect=(key,max(1,round(du*8)),max(1,round(dv*8)))
            islands.setdefault(rect,[]).append(face)
    # Tallest-first shelves, eight pixels of edge extrusion even around the narrow strips.
    rows=[]
    for key,w,h in sorted(islands,key=lambda p:(-p[2],-p[1],p[0])):
        row=next((r for r in rows if r[0]+w+2*PAD<=SIZE),None)
        if row is None:
            row=[0,rows[-1][2] if rows else 0,0]
            row[2]=row[1]+h+2*PAD
            rows.append(row)
        x,y=row[0]+PAD,row[1]+PAD
        row[0]+=w+2*PAD
        assert y+h+PAD<=SIZE, "atlas overflow"
        for output,tile in zip(sheet,maps(paint(key,w,h),key)):
            pad(output,tile,x,y)
        for face in islands[key,w,h]:
            face["uv"]=[k*16/SIZE for k in (x,y,x+w,y+h)]
    for suffix,img in zip(("","_n","_s"),sheet):
        img.save(BLOCK/f"{atlas}{suffix}.png")
    panel("dark",32,32).save(BLOCK/"optics_particle.png")
    for k in data["textures"]:
        data["textures"][k]="mrarmory:block/optics_particle" if k=="particle" else f"mrarmory:block/{atlas}"
    content=json.dumps({"parent":data["parent"],"textures":data["textures"]},indent=2)[:-2]
    content+=',\n  "elements": [\n    '+',\n    '.join(json.dumps(e,separators=(',',':')) for e in data["elements"])+'\n  ]\n}\n'
    file.write_bytes(content.encode())
    print(len(islands),"islands;",rows[-1][2],"rows;",sum(map(len,islands.values())),"faces")


def crown():
    # Seamless 32px swatches. Blender wraps these at the same scale as the housing.
    for key in ("white","dark","lamp","amber"):
        c=PALETTE[key][0]
        im=Image.new("RGB",(32,32),c)
        d=ImageDraw.Draw(im)
        for x in range(0,32,8):
            if key=="lamp":
                d.line((x,0,x,31),(52,191,218))
                d.line((x+1,0,x+1,31),ICE)
            elif key=="amber":
                d.line((x+2,0,x+2,31),tint(c,-34))
            else:
                d.line((x,0,x,31),tint(c,-15))
                d.line((x+1,0,x+1,31),tint(c,11))
                for y in range(4,32,8):
                    d.point((x+4,y),tint(c,-46))
                    d.point((x+4,y+1),tint(c,24))
        grain(im,key).save(DETAIL/f"{key}.png")
    # ModelPart box nets: 10x6x10 and 8x2x6, rendered under a 1/8 pose scale.
    fallback=Image.new("RGB",(64,64),INK)
    for offset,key in [(0,"white"),(24,"dark")]:
        for u,v,w,h in [(10,0,10,10),(20,0,10,10),(0,10,10,6),(10,10,10,6),
                         (20,10,10,6),(30,10,10,6)]:
            fallback.paste(panel(key,w,h),(u,v+offset))
    for u,v,w,h in [(6,0,8,6),(14,0,8,6),(0,6,6,2),(6,6,8,2),(14,6,6,2),(20,6,8,2)]:
        fallback.paste(panel("lamp",w,h),(u,v+48))
    fallback.save(DETAIL/"collar.png")


if __name__ == "__main__":
    BLOCK.mkdir(parents=True,exist_ok=True)
    DETAIL.mkdir(parents=True,exist_ok=True)
    block()
    crown()
