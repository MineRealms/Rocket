"""Build expedition item sprites and their ordinary crafting/processing data."""
import json
from pathlib import Path
from PIL import Image, ImageDraw

RES = Path(__file__).resolve().parents[1] / "forge-1.20.1-47.4.29-mdk/src/main/resources"
ASSETS = RES / "assets/immersiveastra"
RECIPES = RES / "data/immersiveastra/recipes/expedition"
NS = "immersiveastra:"


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2) + "\n", encoding="utf8")


def recipe(name, data):
    write(RECIPES / (name + ".json"), {"conditions": [{"type": "forge:mod_loaded", "modid": "gcyr"}], **data})


def item(name):
    return {"item": name if ":" in name else NS + name}


def smelt(name, source, result):
    recipe(name, {"type": "minecraft:smelting", "category": "misc", "ingredient": item(source),
                  "result": NS + result, "experience": 0.1, "cookingtime": 200})


def shapeless(name, ingredients, kind="minecraft:crafting_shapeless"):
    recipe(name, {"type": kind, "category": "misc", "ingredients": list(map(item, ingredients)), "result": item(name)})


def sprite(name):
    image = Image.new("RGBA", (16, 16))
    p = ImageDraw.Draw(image)
    if name.endswith("rock_flour"):
        lunar = name.startswith("lunar")
        edge, dark, mid, light = ("#3b3c4b", "#606378", "#858a9c", "#c2c6cb") if lunar else ("#493432", "#864938", "#ad6245", "#e49b61")
        p.polygon([(1,11),(4,8),(6,7),(8,4),(10,4),(12,7),(14,9),(15,12),(12,14),(4,14),(1,13)], fill=dark, outline=edge)
        p.polygon([(3,11),(7,7),(9,5),(11,8),(13,10),(10,12),(5,12)],fill=mid)
        for xy in ((8,6),(7,8),(10,8),(4,10),(10,11),(6,12),(2,14),(14,13)): p.point(xy, fill=light)
    elif name == "sintered_regolith_binder":
        for x,y in ((1,6),(6,7),(4,2)):
            p.polygon([(x,y+3),(x+3,y),(x+7,y+1),(x+8,y+5),(x+4,y+7),(x,y+6)],fill="#7f7060",outline="#433e3d")
            p.line([(x+1,y+3),(x+4,y+1),(x+6,y+2)],fill="#b7a993")
            p.point((x+4,y+4),fill="#594d45")
    elif name in ("ground_optical_glass","etched_resonance_plate"):
        etched = name=="etched_resonance_plate"
        p.polygon([(1,9),(10,2),(15,4),(15,7),(6,14),(1,13)],fill="#473f57" if etched else "#395c67",outline="#302d40")
        p.polygon([(2,9),(10,3),(14,5),(6,11)],fill="#8e849e" if etched else "#8cb9c4")
        p.line([(2,10),(6,12),(14,6)],fill="#d2c6ac" if etched else "#dbf1e7")
        if etched:
            p.line([(4,9),(7,7),(9,8),(12,5)],fill="#4b435c")
            for pt in ((5,8),(9,5),(11,7)): p.point(pt,fill="#f4d491")
        else: p.line((5,8,10,4),fill="#def7ff")
    elif name in ("ferric_head_blank","fired_ferric_head"):
        fired = name=="fired_ferric_head"
        p.polygon([(1,8),(6,3),(10,2),(14,4),(15,8),(12,12),(8,14),(5,13)],fill="#9e6041" if fired else "#947465",outline="#503c38")
        p.polygon([(2,8),(7,4),(11,3),(13,5),(8,9),(5,10)],fill="#ca895a" if fired else "#bfa28d")
        p.rectangle((8,6,10,7),fill="#463734")
        if fired: p.line([(7,12),(9,13),(14,8)],fill="#e5ae73")
    else:
        p.line((3,13,12,4),fill="#34373d",width=4)
        p.line((4,12,12,4),fill="#adb6ae",width=2)
        p.line((6,12,12,6),fill="#675853")
        p.line((1,14,3,12),fill="#bda18a",width=2)
        p.line((9,2,15,7),fill="#37383a",width=3)
        p.line((9,2,15,7),fill="#c28c5f",width=1)
        for xy in ((3,12),(5,10),(7,8)): p.line((xy[0],xy[1],xy[0]+2,xy[1]+1),fill="#4e585b")
    texture = ASSETS / ("textures/item/" + name + ".png")
    texture.parent.mkdir(parents=True, exist_ok=True)
    image.save(texture)
    write(ASSETS / ("models/item/" + name + ".json"),
          {"parent": "minecraft:item/handheld" if name == "core_sampler" else "minecraft:item/generated",
           "textures": {"layer0": NS + "item/" + name}})


if __name__ == "__main__":
    for n in ("core_sampler", "lunar_rock_flour", "martian_rock_flour", "sintered_regolith_binder",
              "ground_optical_glass", "etched_resonance_plate", "ferric_head_blank", "fired_ferric_head"):
        sprite(n)
    recipe("core_sampler", {"type": "minecraft:crafting_shaped", "category": "equipment", "pattern": [" II", " SF", "S  "],
                            "key": {"I": item("minecraft:iron_ingot"), "S": item("minecraft:stick"), "F": item("minecraft:flint")},
                            "result": item("core_sampler")})
    for rock in ("lunar", "martian"):
        smelt("binder_from_" + rock, rock + "_rock_flour", "sintered_regolith_binder")
    shapeless("ground_optical_glass", ["minecraft:glass", "minecraft:flint", "lunar_rock_flour"])
    shapeless("ferric_head_blank", ["ceramic_membrane", "martian_rock_flour", "martian_rock_flour",
                                    "sintered_regolith_binder", "minecraft:clay_ball"], NS + "ferric_mold")
    smelt("fired_ferric_head", "ferric_head_blank", "fired_ferric_head")
    write(RES / "data/forge/loot_modifiers/global_loot_modifiers.json", {"replace": False, "entries": [NS + "expedition/core_sample"]})
    write(RES / "data/immersiveastra/loot_modifiers/expedition/core_sample.json",
          {"type": NS+"core_sample", "conditions": [{"condition":"minecraft:match_tool", "predicate":{"items":[NS+"core_sampler"]}}]})
