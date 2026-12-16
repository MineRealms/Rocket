"""Original industrial instrument skins. Run armory_optics.py first for the shared solar textures."""
from PIL import ImageDraw
from armory_optics import block, panel, PALETTE, INK, EDGE, GOLD, ICE

PALETTE.update({
    "glass": ((26,72,89),200,10,40),
    "mark": ((221,226,226),130,12,0),
    "grille": ((63,77,83),100,12,0),
    "violet": ((95,75,133),118,12,0),
})


def instrument(advanced):
    def paint(k,w,h):
        image=panel(k,w,h)
        d=ImageDraw.Draw(image)
        if k=="glass" and min(w,h)>=12:
            # Concentric faceted reflections in the blue glass.
            for i,c in enumerate([INK,(55,70,84),(110,135,148),INK,(16,50,69),
                                  (23,112,136),(43,178,184),(31,83,124),(20,44,80)]):
                r=int(i*min(w,h)/24)
                d.ellipse((r,r,w-1-r,h-1-r),fill=c)
            d.ellipse((w*.27,h*.21,w*.45,h*.35),fill=ICE)
            d.point((w*.53,h*.42),ICE)
        if k=="grille" and min(w,h)>6:
            for y in range(3,h-3,4):
                d.rectangle((2,y,w-3,y+1),fill=INK)
                d.line((2,y+2,w-3,y+2),fill=(141,153,163))
        if k=="mark" and w>=24 and h>=8:
            d.rectangle((1,1,w-2,h-2), fill=INK)
            c=(190,164,255) if advanced else GOLD
            d.rectangle((2,2,4,h-3),fill=c)
            word=["10001010001","10001010001","10001010001","10000101010","11101100100"] if advanced else [
                "111010001","010010001","010010001","010001010","111000100"]
            for y,row in enumerate(word):
                for x,b in enumerate(row):
                    if b=='1':d.point((x+7,y+h//2-2),ICE)
        return image
    return paint


def model():
    return dict(parent="minecraft:block/block",textures=dict(particle=""),elements=[])


def add(data,key,lo,hi,**skins):
    faces={}
    for face in ("north","south","east","west","up","down"):
        paint=skins.get(face,key)
        data["textures"][paint]=""
        faces[face]={"texture":"#"+paint}
    data["elements"].append({"from":lo,"to":hi,"faces":faces})


def array_base():
    data=model()
    add(data,"dark",[0,0,0],[16,16,16],up="silver",north="grille",south="grille")
    block("uv_heliostat","solar_base",data,instrument(False))


def housing(advanced):
    data=model()
    def box(k,*v,**skins):
        add(data,k,v[:3],v[3:],**skins)
    trim="violet" if advanced else "amber"
    box("dark",1,0,1,15,1,15)
    box("silver",1.5,1,1.5,14.5,2,14.5)
    box("black",2,2,2,14,3,14)
    box("dark",2.5,3,2.5,13.5,4,13.5)
    box("white",3,4,3,13,5,13)
    for x in (1.5,13):
        for z in (1.5,13):
            box("dark",x,2,z,x+1.5,2.5,z+1.5)
            box("silver",x+.25,2.5,z+.25,x+1.25,2.75,z+1.25)
    for x in (2,11.5):
        box("dark",x,4.5,5,x+2.5,10.5,11)
        box("white",x+.25,5,4.75,x+2.25,10.25,11.25)
        box(trim,x+.25,5.75,4.5,x+2.25,6.25,4.75)
        box("silver",x+.25,10.25,5,x+2.25,11,11)
    for x in (1.25,13.75):
        box("black",x,6.75,6,x+1,10.75,10)
        box("silver",x+.125,7.25,6.5,x+.875,10.25,9.5)
    box("black",4.5,6,2.5,11.5,12.5,14.5,south="grille")
    box("white",4,6.5,3,12,12.5,13.5,east="grille",west="grille")
    box("silver",4.25,12.5,3.25,11.75,13.25,13.25,up="grille")
    for x in (4,11):
        box("white",x,12.5,3,x+1,13.75,13.5)
        box(trim,x,13.75,4,x+1,14,6)
    box("dark",4.5,6.25,2,11.5,12.5,2.5)
    box("silver",5,6.75,1.75,11,12,2)
    if advanced:
        box("black",5.25,7.75,1.5,8.25,10.75,1.75,north="glass")
        box("dark",8.5,7.75,1.5,10.75,10.75,1.75,north="grille")
        box("black",8.75,8,1.25,10.5,9.75,1.5,north="glass")
        box("violet",5.25,11,1.5,10.75,11.5,1.75)
        box("white",6,13.25,8,10,14.5,11.5)
        box("dark",6.25,13.5,7.75,9.75,14.25,8,north="lamp")
    else:
        box("black",6,7.5,1.5,10,11.5,1.75,north="glass")
    box("dark",6.25,4,2.75,9.75,5.25,3,north="mark")
    for x in (4.75,10.75):
        box("teal",x,4.25,2.75,x+.5,4.75,3)
    box("dark",5,6,13.5,11,8,15,south="mark")
    for x in (5,10):
        box("silver",x,9,14.5,x+1,12,15)
    block("luv_laser_cannon" if advanced else "laser_cannon",
          "luv_instrument" if advanced else "iv_instrument",data,instrument(advanced))


if __name__=="__main__":
    array_base()
    housing(False)
    housing(True)
