"""Paint the four original 64x64 humanoid work shirts on the standard cuboid UVs."""
from pathlib import Path
from PIL import Image, ImageDraw

OUT = Path(__file__).resolve().parents[1] / "forge-1.20.1-47.4.29-mdk/src/main/resources/assets/bandfolk/textures/entity"
COLORS = {"trader": (55, 65, 115), "farmhand": (73, 101, 58), "hauler": (157, 88, 49),
          "warden": (115, 51, 54), "lord": (44, 108, 92)}


def shade(c, delta):
    return tuple(max(0, min(255, v + delta)) for v in c)


def draw(job, shirt):
    image = Image.new("RGBA", (64, 64))
    pen = ImageDraw.Draw(image)
    skin, hair, trousers, boot = (187, 139, 102), (67, 49, 43), (62, 65, 66), (65, 51, 43)

    def box(u, v, w, h, d, color):
        for x, y, width, height, delta in [(u+d,v,w,d,6),(u+d+w,v,w,d,-7),
                                           (u,v+d,d,h,-6),(u+d,v+d,w,h,0),
                                           (u+d+w,v+d,d,h,-4),(u+2*d+w,v+d,w,h,-8)]:
            pen.rectangle((x,y,x+width-1,y+height-1), fill=shade(color,delta))
    box(0,0,8,8,8,skin)
    pen.rectangle((8,0,23,7), fill=hair)
    pen.rectangle((0,8,31,9), fill=hair)
    pen.rectangle((24,10,31,14), fill=hair)
    for x in (1,2,18,19): pen.line((x,9,x,12), fill=hair)
    for x in (9,13):
        pen.line((x,11,x+1,11),fill="#5d483c"); pen.point((x+1,12),fill="#373735")
    pen.line((11,14,13,14),fill="#94684f")
    box(16,16,8,12,4,shirt)
    pen.line((21,20,23,23,26,20),fill=shade(shirt,42))
    pen.line((23,23,23,29),fill=shade(shirt,-16))
    pen.line((16,30,39,30),fill="#55483d")
    pen.rectangle((25,24,27,26),fill=shade(shirt,15))
    for u,v in ((40,16),(32,48)):
        box(u,v,4,12,4,skin)
        pen.rectangle((u,v+4,u+15,v+9),fill=shirt)
        pen.line((u,v+9,u+15,v+9),fill=shade(shirt,23))
    for u,v in ((0,16),(16,48)):
        box(u,v,4,12,4,trousers)
        pen.rectangle((u,v+13,u+15,v+15), fill=boot)
        pen.line((u,v+13,u+15,v+13),fill="#6e5a46")
    if job == "lord":
        gold = (226, 176, 74)
        pen.rectangle((0, 8, 31, 9), fill=gold)
        pen.rectangle((10, 7, 13, 8), fill=gold)
        pen.point((11, 8), fill="#69dbc3")
        pen.line((20, 20, 27, 27), fill=gold, width=2)
        pen.rectangle((22, 28, 25, 30), fill="#b37738")
    image.save(OUT / f"hand_{job}.png")

if __name__ == "__main__":
    OUT.mkdir(parents=True,exist_ok=True)
    for job, color in COLORS.items(): draw(job,color)
