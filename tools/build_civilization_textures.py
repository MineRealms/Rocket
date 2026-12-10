"""Draw pixel art for the excavation sites. Requires Pillow."""
from pathlib import Path
from random import Random
from PIL import Image, ImageDraw

OUT = Path(__file__).resolve().parents[1] / "forge-1.20.1-47.4.29-mdk/src/main/resources/assets/immersiveastra/textures"


def save(img, folder, name):
    path = OUT / folder / (name + ".png")
    path.parent.mkdir(parents=True, exist_ok=True)
    img.save(path)


def metal(size, base, seed):
    img = Image.new("RGB", (size, size))
    rand = Random(seed)
    for y in range(size):
        for x in range(size):
            tone = rand.choice((-6, -2, 0, 2, 5))
            img.putpixel((x,y), tuple(max(0,min(255,c+tone)) for c in base))
    return img


for idx, (name, base, trim, glow) in enumerate((
        ("mirror_dial",(42,49,68),"#8f91a8","#a8f1f2"),
        ("pump_valve",(76,57,45),"#be8559","#b4e3b1"),
        ("lunar_archive",(45,45,61),"#9c99b4","#a0ecfa"),
        ("martian_pump",(73,57,46),"#ba8d65","#92dcbe"))):
    for active in ([False,True] if idx>=2 else [False]):
        img = metal(16, base, idx)
        p = ImageDraw.Draw(img)
        p.rectangle((0,0,15,15),outline="#252a31")
        p.line((1,1,14,1),fill=trim)
        for x in (2,13):
            for y in (2,13):
                p.point((x,y),fill=trim)
        if idx==0:
            p.polygon([(8,2),(12,9),(8,12),(4,9)],fill="#606d87",outline=trim)
            p.line([(8,3),(8,10),(5,9)],fill=glow)
        elif idx==1:
            p.ellipse((3,4,12,13),outline=trim,width=2)
            p.line((8,3,8,10),fill=glow,width=2)
            p.point((8,2),fill="#f4e3bc")
        else:
            p.rectangle((3,4,12,11),fill="#16292b",outline=trim)
            p.line((4,8,11,8),fill="#516767")
            p.line([(5,9),(7,7),(8,8),(10,5 if active else 9)],fill=glow if active else "#c89351")
            for x in range(4,12,3): p.point((x,13),fill=glow if active else trim)
        save(img,"block",name+("_active" if active else ""))
    if idx<2:
        img=metal(16,base,idx+20)
        p=ImageDraw.Draw(img)
        p.rectangle((0,0,15,15),outline="#242526")
        p.line((1,2,14,2),fill=trim)
        for i in range(3,13,3): p.line((i,6,i,11),fill="#222c33")
        save(img,"block",("archive_casing","pump_casing")[idx])

for name,base,trim,lens in [
    ("pump_engineer",(56,92,96),"#b78b5d","#ffdf99"),
    ("ice_porter",(118,75,52),"#ddbb88","#8ed5ce"),
    ("ice_factor",(39,84,102),"#c9e0da","#c6fcf2"),
    ("vent_mechanic",(93,64,47),"#c0864e","#ebd38e"),
    ("seam_mender",(87,97,115),"#bcb1a4","#a3edce"),
    ("mirror_sentry",(53,58,84),"#978cb7","#eea573"),
    ("fissure_lurker",(112,60,49),"#9b8870","#f6d579")]:
    img=metal(64,base,name)
    p=ImageDraw.Draw(img)
    for y in (18,25,30,41):
        p.line((1,y,59,y),fill=trim)
        for x in range(2,59,7): p.point((x,y+1),fill="#242a30")
    p.rectangle((7,8,19,11),fill="#262831")
    if name in ("pump_engineer","ice_porter","ice_factor","vent_mechanic"):
        p.rectangle((8,9,13,10),fill=lens)
        p.line((9,12,13,12),fill=trim)
    elif name=="mirror_sentry":
        p.line((8,9,17,9),fill=lens)
        p.point((13,10),fill="white")
    else:
        for x in (8,12,15): p.point((x,9),fill=lens)
    if name == "ice_factor":
        # Pale thermal collar, webbing and the numbered dispatch wallet.
        p.rectangle((0,47,37,56),fill="#a2bfba")
        for x in range(2,37,4): p.line((x,48,x,55),fill="#d2e0d1")
        p.rectangle((38,43,55,51),fill="#70513c",outline="#312e30")
        p.line((40,48,54,48),fill="#cbb281")
    elif name == "vent_mechanic":
        # Pleated air filter cartridges and a dark respirator grille.
        p.rectangle((0,45,16,57),fill="#5c5f5d")
        for y in (48,51,54): p.line((0,y,15,y),fill="#9eaaa3")
        p.rectangle((32,44,49,50),fill="#353635")
        for x in range(34,48,3): p.line((x,46,x,49),fill="#ab906c")
    save(img,"entity",name)

for name in ("optical_standard","ceramic_membrane","survey_reader"):
    img=Image.new("RGBA",(16,16))
    p=ImageDraw.Draw(img)
    if name=="optical_standard":
        p.polygon([(2,9),(9,2),(14,5),(7,14)],fill="#4a5267",outline="#222737")
        p.line([(4,9),(9,4),(12,5),(7,11),(4,9)],fill="#a1e4e3")
        p.line((6,10,10,6),fill="#b3a3cd")
    elif name=="ceramic_membrane":
        p.polygon([(2,4),(12,2),(14,12),(4,14)],fill="#c4ad85",outline="#674f43")
        for y in (5,8,11):
            for x in (5,8,11): p.point((x,y),fill="#6c7066")
    else:
        p.rectangle((3,2,12,14),fill="#526275",outline="#26303a")
        p.rectangle((5,4,10,8),fill="#8bd4ca")
        p.line((5,11,9,11),fill="#d9ad70")
    save(img,"item",name)
