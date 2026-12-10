"""Draw instrument faces and generate vanilla block/item models for the field survey."""
from pathlib import Path
from random import Random
import json
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1] / "forge-1.20.1-47.4.29-mdk/src/main/resources"
ASSETS = ROOT / "assets/immersiveastra"
NS = "immersiveastra:"


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2) + "\n", encoding="utf8")


def face(name, active, lunar):
    base = (74, 76, 88) if lunar else (114, 72, 57)
    rand = Random(name)
    img = Image.new("RGB", (32, 32))
    for y in range(32):
        for x in range(32):
            shade = rand.choice((-7, -3, 0, 3, 5))
            img.putpixel((x,y), tuple(c + shade for c in base))
    p = ImageDraw.Draw(img)
    edge = "#a1a4b0" if lunar else "#ce9575"
    color = ("#b3a8fd" if lunar else "#a9e1cf") if active else ("#948997" if lunar else "#b89c82")
    p.rectangle((1,1,30,30), outline=edge)
    p.rectangle((4,4,27,27), fill="#292c35", outline="#171922")
    for x in (2,29):
        for y in (2,29):
            p.point((x,y),fill="#372f32")
    if name == "cloister_tablet":
        for box in [(6,6,25,25),(10,10,21,21)]:
            p.ellipse(box,outline=color)
        p.polygon([(16,7),(23,19),(9,19)],outline="#a79170")
        p.line([(8,22),(13,20),(15,23),(23,14)],fill=color)
        p.rectangle((15,13,17,16),fill=color)
    elif name == "seismic_recorder":
        for x in range(7,26,4):
            p.line((x,7,x,24),fill="#414851")
        for y in (11,16,21):
            p.line((6,y,25,y),fill="#414851")
        p.line([(6,18),(10,18),(12,14),(14,21),(16,9),(18,17),(22,16),(25,16)],fill=color,width=2)
    elif name == "frost_manifest":
        for y in (8,14,20):
            p.rectangle((7,y,10,y+3),outline=color)
            p.line((13,y,24,y),fill="#b6c6be")
            p.line((13,y+2,20,y+2),fill=color)
    else:
        p.ellipse((6,6,25,25),outline=edge,width=2)
        for polygon in [[(15,15),(12,9),(16,8),(19,11)],[(17,16),(23,13),(24,17),(21,20)],
                        [(16,18),(19,23),(14,24),(12,22)],[(14,17),(9,20),(8,16),(10,13)]]:
            p.polygon(polygon,fill=color)
        p.rectangle((14,14,17,17), fill="#e1cfaa")
    suffix = "_lit" if active else ""
    img.save(ASSETS / f"textures/block/{name}{suffix}.png")
    side = "archive_casing" if lunar else "pump_casing"
    bottom = "dense_lunar_stone" if lunar else "dense_martian_rock"
    write(ASSETS / f"models/block/{name}{suffix}.json", {"parent":"minecraft:block/cube_bottom_top","textures":{
        "side":NS+"block/"+side, "top":NS+"block/"+name+suffix, "bottom":NS+"block/"+bottom}})


if __name__ == "__main__":
    for name in ("cloister_tablet","seismic_recorder","frost_manifest","ventilation_governor"):
        for active in (False,True):
            face(name,active,name in ("cloister_tablet","seismic_recorder"))
        write(ASSETS/f"blockstates/{name}.json",{"variants":{
            "lit=false":{"model":NS+"block/"+name},"lit=true":{"model":NS+"block/"+name+"_lit"}}})
    journal = Image.new("RGBA",(16,16))
    pen = ImageDraw.Draw(journal)
    pen.polygon([(2,4),(10,1),(14,3),(14,12),(6,15),(2,13)],fill="#3d444d")
    pen.polygon([(3,5),(11,2),(13,3),(6,6)],fill="#d4cbb1")
    pen.polygon([(5,6),(14,3),(14,12),(5,15)],fill="#736451")
    pen.line([(6,7),(13,4)],fill="#c4ac7f")
    pen.line([(6,13),(13,10)],fill="#ad9566")
    pen.polygon([(8,9),(10,7),(12,8),(10,10)],fill="#9ed0cd")
    journal.save(ASSETS/"textures/item/field_journal.png")
    write(ASSETS/"models/item/field_journal.json",{"parent":"minecraft:item/generated","textures":{"layer0":NS+"item/field_journal"}})
    write(ROOT/"data/immersiveastra/recipes/field_journal.json",{"type":"minecraft:crafting_shapeless",
          "conditions":[{"type":"forge:mod_loaded","modid":"gcyr"}],
          "ingredients":[{"item":"minecraft:book"},{"item":"minecraft:charcoal"},{"item":"minecraft:paper"}],
          "result":{"item":NS+"field_journal"}})
    instrument = Image.new("RGBA", (32, 32))
    pen = ImageDraw.Draw(instrument)
    pen.polygon([(3,12),(22,4),(28,8),(28,17),(10,26),(3,22)],fill="#493d38",outline="#252c31")
    pen.polygon([(4,12),(22,5),(27,8),(10,16)],fill="#b38e76",outline="#483d3a")
    pen.polygon([(9,17),(26,9),(26,16),(9,24)],fill="#44565b",outline="#27343a")
    for x,y in ((13,16),(16,15),(19,13),(22,12)):
        pen.line((x,y,x,y+2),fill="#c5d6bd")
    pen.ellipse((2,12,10,21),fill="#628d96",outline="#293b45")
    pen.line((4,16,7,14),fill="#c3f1ee")
    pen.line((10,25,26,18),fill="#d2a27d")
    instrument.save(ASSETS/"textures/item/drift_rangefinder.png")
    write(ASSETS/"models/item/drift_rangefinder.json",{"parent":"minecraft:item/generated","textures":{"layer0":NS+"item/drift_rangefinder"}})
    write(ROOT/"data/immersiveastra/recipes/drift_rangefinder.json",{"type":"minecraft:crafting_shaped",
          "conditions":[{"type":"forge:mod_loaded","modid":"gcyr"}],"pattern":[" GL","PCP"],
          "key":{"G":{"item":NS+"ground_optical_glass"},"L":{"item":"minecraft:redstone_torch"},
                 "P":{"item":NS+"ferric_panel"},"C":{"item":"minecraft:compass"}},
          "result":{"item":NS+"drift_rangefinder"}})
