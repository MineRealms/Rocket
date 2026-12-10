"""Generate the original 32px planetary masonry textures and vanilla block resources."""
import json
from math import cos, sin, tau
from pathlib import Path
from random import Random

from PIL import Image, ImageDraw

RES = Path(__file__).resolve().parents[1] / "forge-1.20.1-47.4.29-mdk/src/main/resources"
NS = "immersiveastra"
ASSETS = RES / "assets" / NS
DATA = RES / "data" / NS
GCYR = [{"type": "forge:mod_loaded", "modid": "gcyr"}]
MOON = ("dense_lunar_stone", "selenic_panel", "selenoglyph_tile", "mirror_mosaic")
MARS = ("dense_martian_rock", "ferric_panel", "kiln_brick", "duct_grate")


def write(folder, name, data):
    path = folder / (name + ".json")
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2) + "\n", encoding="utf8")


def grain(base, seed, relief):
    rng = Random(seed)
    image = Image.new("RGB", (32, 32))
    for y in range(32):
        for x in range(32):
            bedding = cos(tau * y / 16 + sin(tau * x / 32)) + sin(tau * (x + y) / 16)
            shade = round(bedding * relief + rng.uniform(-relief, relief))
            image.putpixel((x, y), tuple(value + shade for value in base))
    return image


def inclusion(draw, origin, highlight, shadow):
    x, y = origin
    draw.line((x - 1, y + 1, x + 2, y), fill=shadow)
    draw.line((x, y, x + 1, y - 1), fill=highlight)


def roche(lunar):
    image = grain((92, 93, 104) if lunar else (131, 66, 49), int(lunar) + 83, 6)
    p = ImageDraw.Draw(image)
    for x, y in ((2, 6), (15, 3), (9, 18), (25, 13), (21, 26)):
        inclusion(p, (x, y), "#949498" if lunar else "#ae7254", "#494952" if lunar else "#633d38")
    return image


def jointed(lunar, joined):
    image = grain((103, 110, 119) if lunar else (137, 80, 58), 14 if lunar else 52, 3)
    p = ImageDraw.Draw(image)
    seam = "#3d4752" if lunar else "#633e32"
    rim = "#99a1a7" if lunar else "#ad7757"
    for strip in (8, 24):
        p.line((3, strip, 14, strip), fill="#737e86" if lunar else "#915741")
        p.line((18, strip + 1, 25, strip + 1), fill="#5f6770" if lunar else "#824b37")
    # Masks use local UV directions clockwise from the top edge.
    edges = (((0, 0, 31, 0), (0, 1, 31, 1)), ((31, 0, 31, 31), (30, 0, 30, 31)),
             ((0, 31, 31, 31), (0, 30, 31, 30)), ((0, 0, 0, 31), (1, 0, 1, 31)))
    for edge, (outer, inner) in enumerate(edges):
        if not joined & (1 << edge):
            p.line(inner, fill=rim)
    for edge, (outer, _) in enumerate(edges):
        if not joined & (1 << edge):
            p.line(outer, fill=seam)
    for top, side, x, y in ((0, 3, 3, 3), (0, 1, 28, 3), (2, 3, 3, 28), (2, 1, 28, 28)):
        if not joined & ((1 << top) | (1 << side)):
            p.point((x, y), fill=seam)
    return image


def ornament(name):
    if name == "selenoglyph_tile":
        image = grain((75, 79, 94), 6, 3)
        p = ImageDraw.Draw(image)
        p.rectangle((0, 0, 31, 31), outline="#454853")
        p.rectangle((2, 2, 29, 29), outline="#697080")
        for dx, dy in ((1, 1), (0, 0)):
            ink = "#93979b" if dx else "#3c4352"
            p.line([(6+dx, 18+dy), (13+dx, 11+dy), (17+dx, 15+dy), (24+dx, 8+dy)], fill=ink)
            p.line([(9+dx, 22+dy), (13+dx, 18+dy), (18+dx, 23+dy), (24+dx, 17+dy)], fill=ink)
        for x, y in ((6, 18), (13, 11), (24, 8), (18, 23)):
            p.point((x, y), fill="#b8ae9a")
    elif name == "mirror_mosaic":
        image = grain((61, 74, 87), 35, 2)
        p = ImageDraw.Draw(image)
        # Offset hexagons span texture boundaries in both axes.
        shades = ("#839098","#9b9ea4","#74868e","#89969d")
        for row in range(-1,5):
            for col in range(-1,5):
                x, y = col*8 + (row%2)*4, row*8
                p.polygon([(x+3,y),(x+7,y+2),(x+7,y+5),(x+4,y+7),(x,y+6),(x,y+2)],
                          fill=shades[(row+col)%4])
                p.line([(x,y+2),(x+3,y),(x+6,y+2)],fill="#b4bfba")
                p.line((x+2,y+5,x+5,y+3),fill="#9faeaf")
    elif name == "kiln_brick":
        image = grain((135, 71, 50), 28, 5)
        p = ImageDraw.Draw(image)
        for row in range(4):
            y = row*8
            p.line((0,y,31,y),fill="#553a34")
            p.line((0,y+1,31,y+1),fill="#a16749")
            for x in range((row%2)*8,32,16):
                p.line((x,y,x,y+7),fill="#644339")
                p.point((x+2,y+2),fill="#b67250")
    else:
        image = grain((84, 72, 68), 28, 4)
        p = ImageDraw.Draw(image)
        p.rectangle((1,1,30,30),outline="#9c775e")
        for y in range(5,28,5):
            p.rectangle((4,y,27,y+2),fill="#302e30")
            p.line((5,y+3,26,y+3),fill="#88705c")
        for x in (3,28):
            for y in (3,28):
                p.point((x,y),fill="#c1956e")
    return image


def model(name, image):
    path = ASSETS / "textures/block" / (name + ".png")
    path.parent.mkdir(parents=True, exist_ok=True)
    image.save(path)
    write(ASSETS / "models/block", name, {"parent":"minecraft:block/cube_all","textures":{"all":NS+":block/"+name}})


def generate():
    for family, raw in ((MOON,"lunar_stone"), (MARS,"martian_rock")):
        dense = family[0]
        for index, name in enumerate(family):
            key = NS + ":" + name
            if index == 1:
                for mask in range(16):
                    model(name if mask == 0 else f"{name}_join_{mask}", jointed(family == MOON, mask))
            else:
                model(name, roche(family == MOON) if index == 0 else ornament(name))
            write(ASSETS / "blockstates", name, {"variants":{"":{"model":NS+":block/"+name}}})
            write(ASSETS / "models/item", name, {"parent":NS+":block/"+name})
            write(DATA / "loot_tables/blocks", name, {"type":"minecraft:block","pools":[
                {"rolls":1,"conditions":[{"condition":"minecraft:survives_explosion"}],
                 "entries":[{"type":"minecraft:item","name":key}]}]})
            if index == 0:
                recipe = {"type":"minecraft:crafting_shaped","category":"building","pattern":["SS","SS"],
                          "key":{"S":[{"item":"gcyr:"+raw},{"item":"gcyr:cobbled_"+raw}]},"result":{"item":key,"count":2}}
            else:
                recipe = {"type":"minecraft:stonecutting","ingredient":{"item":NS+":"+dense},"result":key,"count":1}
            write(DATA / "recipes/site_masonry", name, dict(conditions=GCYR, **recipe))
    slab = "mirror_mosaic_slab"
    key = NS + ":" + slab
    texture = NS + ":block/mirror_mosaic"
    for suffix, parent in (("", "slab"), ("_top","slab_top")):
        write(ASSETS / "models/block", slab+suffix, {"parent":"minecraft:block/"+parent,
              "textures":{side:texture for side in ("side","top","bottom")}})
    write(ASSETS / "models/item", slab, {"parent":NS+":block/"+slab})
    write(ASSETS / "blockstates", slab, {"variants": {
        "type="+kind:{"model":loc} for kind,loc in
        (("bottom",NS+":block/"+slab),("top",NS+":block/"+slab+"_top"),("double",texture))}})
    write(DATA / "loot_tables/blocks", slab, {"type":"minecraft:block","pools":[{"rolls":1,
        "entries":[{"type":"minecraft:item","name":key, "functions":[{"function":"minecraft:set_count","count":2,
            "conditions":[{"condition":"minecraft:block_state_property","block":key,"properties":{"type":"double"}}]},
            {"function":"minecraft:explosion_decay"}]}]}]})
    write(DATA / "recipes/site_masonry", slab, {"conditions":GCYR,"type":"minecraft:stonecutting",
        "ingredient":{"item":NS+":mirror_mosaic"},"result":key,"count":2})
    write(DATA / "tags/blocks", "site_masonry", {"replace":False,"values":[NS+":"+n for n in MOON+MARS+(slab,)]+["#"+NS+":site_fittings"]})


if __name__ == "__main__":
    generate()
