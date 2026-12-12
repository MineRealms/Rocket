"""Create planetary fittings and their normal Minecraft models, recipes and drops."""
from PIL import ImageDraw
from build_site_materials import ASSETS, DATA, GCYR, NS, grain, model, write

FITTINGS = ("lunar_lightguide", "fluted_lunar_pillar", "martian_firebrick", "vent_louver", "martian_grow_lamp")


def texture(name, image):
    image.save(ASSETS / "textures/block" / (name + ".png"))


def lightguide():
    image = grain((77, 85, 98), 35, 3)
    p = ImageDraw.Draw(image)
    for a in (5, 21):
        p.line((0,a+2,31,a+2),fill="#263840",width=4)
        p.line((0,a+1,31,a+1),fill="#79babd",width=2)
        p.line((0,a+1,31,a+1),fill="#c1ebe4")
    p.polygon([(9,16),(16,9),(23,16),(16,23)],fill="#4b6270",outline="#242d35")
    p.polygon([(11,16),(16,11),(21,16),(16,21)],fill="#acf2e1",outline="#76b8bc")
    p.line((13,16,17,12),fill="#edfff6")
    return image


def pillar():
    side = grain((102,104,114), 27, 4)
    p = ImageDraw.Draw(side)
    for x in (3,11,19,27):
        p.rectangle((x,0,x+2,31),fill="#505460")
        p.line((x+3,0,x+3,31),fill="#858792")
    end = grain((98,101,111), 38, 4)
    p = ImageDraw.Draw(end)
    for n in (1,5,10):
        p.rectangle((n,n,31-n,31-n),outline="#555965")
        p.line((n+1,30-n,30-n,30-n),fill="#838591")
    texture("fluted_lunar_pillar_side",side)
    texture("fluted_lunar_pillar_end",end)
    write(ASSETS/"models/block","fluted_lunar_pillar",{"parent":"minecraft:block/cube_column",
          "textures":{"side":NS+":block/fluted_lunar_pillar_side","end":NS+":block/fluted_lunar_pillar_end"}})


def firebrick():
    image = grain((166,107,75), 92, 5)
    p = ImageDraw.Draw(image)
    for row in range(2):
        y = row*16
        p.rectangle((0,y,31,y+1),fill="#6e5043")
        p.line((0,y+2,31,y+2),fill="#c3936a")
        for x in range(-16+row*8,32,16):
            p.line((x,y,x,y+15),fill="#725144")
            for dx,dy in ((6,5),(9,10),(4,12)):
                p.point((x+dx,y+dy),fill="#896747")
    return image


def grow_lamp():
    lens = grain((129, 78, 55), 87, 4)
    p = ImageDraw.Draw(lens)
    p.rectangle((1,1,30,30), outline="#494245")
    p.rectangle((3,3,28,28), fill="#564641", outline="#d59767")
    for x in (5,11,17,23):
        p.rectangle((x,5,x+3,26), fill="#d99669")
        p.line((x+1,6,x+1,25), fill="#fff1be", width=2)
    for x in (2,29):
        for y in (2,29):
            p.point((x,y), fill="#dbc1a2")
    side = grain((120,71,55), 46, 4)
    p = ImageDraw.Draw(side)
    for y in (1,27):
        p.rectangle((0,y,31,y+2), fill="#5c4740")
        p.line((0,y+2,31,y+2), fill="#cd9569")
    for x in range(3,31,5):
        p.rectangle((x,9,x+2,22), fill="#51433f")
        p.line((x+1,10,x+1,21), fill="#e4a877")
    texture("martian_grow_lamp_lens", lens)
    texture("martian_grow_lamp_side", side)
    end = NS + ":block/martian_grow_lamp_lens"
    write(ASSETS/"models/block", "martian_grow_lamp", {"parent":"minecraft:block/cube_bottom_top",
          "textures":{"side":NS+":block/martian_grow_lamp_side","bottom":end,"top":end}})


def louver():
    image = grain((112,89,79), 66, 3)
    p = ImageDraw.Draw(image)
    for y in range(0,32,8):
        p.line((0,y,31,y),fill="#846e5b")
        p.line((0,y+1,31,y+1),fill="#a08468")
    for x in (3,13,21,29):
        p.rectangle((x,3,x+1,4),fill="#5d5550")
    texture("vent_louver",image)
    views = {}
    for opened in (False,True):
        which = "vent_louver" + ("_open" if opened else "")
        boxes = [(0,0,6,2,16,10),(14,0,6,16,16,10),(2,0,6,14,2,10),(2,14,6,14,16,10)]
        if opened:
            boxes.extend((2,y,5,14,y+1,11) for y in (3,7,11))
        else:
            boxes.extend((2,y,6,14,y+4,10) for y in (2,6,10))
        elements = [{"from":list(b[:3]),"to":list(b[3:]),"faces":{
            f:{"texture":"#plate"} for f in ("up","down","north","south","west","east")}} for b in boxes]
        write(ASSETS/"models/block",which,{"parent":"minecraft:block/block","textures":{"plate":NS+":block/vent_louver",
              "particle":NS+":block/vent_louver"},"elements":elements})
        for angle,facing in enumerate(("north","east","south","west")):
            views[f"facing={facing},open={str(opened).lower()}"]={"model":NS+":block/"+which,"y":angle*90}
    return views


def generate():
    model("lunar_lightguide",lightguide())
    model("martian_firebrick",firebrick())
    pillar()
    grow_lamp()
    louvers = louver()
    for name in FITTINGS:
        key = NS+":"+name
        block_model = NS+":block/"+name
        views = {"":{"model":block_model}}
        if name == "fluted_lunar_pillar":
            views = {"axis=y":{"model":block_model},"axis=x":{"model":block_model,"x":90,"y":90},
                     "axis=z":{"model":block_model,"x":90}}
        elif name == "vent_louver":
            views = louvers
        write(ASSETS/"blockstates",name,{"variants":views})
        write(ASSETS/"models/item",name,{"parent":block_model})
        write(DATA/"loot_tables/blocks",name,{"type":"minecraft:block","pools":[{"rolls":1,
              "conditions":[{"condition":"minecraft:survives_explosion"}],"entries":[{"type":"minecraft:item","name":key}]}]})
    ingredients = {
        "lunar_lightguide": ("dense_lunar_stone","ground_optical_glass","sintered_regolith_binder"),
        "martian_firebrick": ("dense_martian_rock","dense_martian_rock","sintered_regolith_binder"),
        "vent_louver": ("duct_grate","fired_ferric_head","dense_martian_rock"),
    }
    for name, inputs in ingredients.items():
        write(DATA/"recipes/site_masonry",name,{"conditions":GCYR,"type":"minecraft:crafting_shapeless",
              "category":"building","ingredients":[{"item":NS+":"+i} for i in inputs],
              "result":{"item":NS+":"+name,"count":2 if name=="martian_firebrick" else 1}})
    write(DATA/"recipes/site_masonry","martian_grow_lamp",{"conditions":GCYR,"type":"minecraft:crafting_shapeless",
          "category":"building","ingredients":[{"item":NS+":ferric_panel"},{"item":NS+":ground_optical_glass"},
          {"item":"minecraft:glowstone_dust"}],"result":{"item":NS+":martian_grow_lamp","count":1}})
    write(DATA/"recipes/site_masonry","fluted_lunar_pillar",{"conditions":GCYR,"type":"minecraft:stonecutting",
          "ingredient":{"item":NS+":dense_lunar_stone"},"result":NS+":fluted_lunar_pillar","count":1})
    write(DATA/"tags/blocks","site_fittings",{"replace":False,"values":[NS+":"+n for n in FITTINGS]})


if __name__ == "__main__":
    generate()
